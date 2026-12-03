/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The pirate coves' second stage (the user's picks of 2026-10-17, docs/COVES.md): on a coast with a steep hill behind the
 * beach, the cave carved into it with the treasure the captain's map leads to (PC-8), the pier with its boats (PC-3),
 * the wreck in the shallows (PC-2) and the boardwalk (PC-10).
 */
class CoveStageBTest {
   /** Sea east of x = 40 (its bed at 56, its surface at 62), a flat beach, a hill rising steeply west of x = 0. */
   private static final TerrainSource COAST = new TerrainSource() {
      public double height(double x, double z) {
         return x > 40.0 ? 56.0 : x >= 0.0 ? 64.0 : 64.0 + Math.min(24.0, -x * 0.9);
      }

      public int seaLevel() {
         return 63;
      }

      public double waterSurface(double x, double z) {
         return x > 40.0 ? 62.0 : Double.NaN;
      }
   };

   @Test
   void caveTreasurePierWreck() {
      var settled = SettlementPlanner.builtIn().plan(COAST, 20, 0, Tier.COVE, 7);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(COAST.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return COAST.water(x + 0.5, z + 0.5); }
      };
      Map<String, Integer> pieces = new HashMap<>();
      int[] chest = null;
      for (CityPlan.Plot p : build.plan.plots()) {
         pieces.merge(p.use(), 1, Integer::sum);
         if ("cavechest".equals(p.use())) {
            double[] box = Shapes.box(p.footprint());
            chest = new int[]{(int)Math.floor(box[0]), (int)Math.floor(box[1])};
         }
      }

      int carved = 0;
      int lanterns = 0;
      int treasure = 0;
      int aimed = 0;
      int boats = 0;
      int wreck = 0;
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Block k : work.blocks) {
               // (Carved: air under the hill's surface.)
               carved += k.material() == Material.AIR && k.y() < real.ground(k.x(), k.z()) ? 1 : 0;
               lanterns += k.material() == Material.LANTERN_HANGING && k.x() < 0 ? 1 : 0;
               treasure += k.material() == Material.LOOT_CHEST && chest != null && k.x() == chest[0] && k.z() == chest[1] ? 1 : 0;
               wreck += k.material() == Material.WRECK ? 1 : 0;
            }

            for (ChunkWork.Thing t : work.things) {
               boats += t.kind() == ChunkWork.Thing.BOAT ? 1 : 0;
            }

            for (ChunkWork.TreasureMap map : work.maps) {
               aimed += chest != null && map.tx() == chest[0] && map.tz() == chest[1] ? 1 : 0;
            }
         }
      }

      System.out.println("CoveStageBTest: pieces " + new java.util.TreeMap<>(pieces) + "; carved " + carved + ", lanterns in the hill " + lanterns
         + ", treasure " + treasure + ", maps to it " + aimed + ", boats " + boats + ", wreck timber " + wreck);
      assertTrue(pieces.getOrDefault("cave", 0) == 1 && chest != null, "no cave in the hill: " + pieces);
      assertTrue(carved > 60 && lanterns >= 2, carved + " blocks carved, " + lanterns + " lanterns");
      assertTrue(treasure == 1 && aimed == 1, treasure + " treasure chests, " + aimed + " maps to it");
      assertTrue(pieces.getOrDefault("stash", 0) == 0, "a buried stash as well as the cave");
      assertTrue(pieces.getOrDefault("pier", 0) == 1 && boats >= 1, "the pier and its boats: " + pieces + ", " + boats);
      assertTrue(pieces.getOrDefault("wreck", 0) == 1 && wreck > 30, "the wreck: " + wreck + " blocks");
   }
}
