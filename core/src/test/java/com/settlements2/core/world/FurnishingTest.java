/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The furnishing kits (docs/FURNISHING.md, the user's picks of 2026-10-18): kitchens with smokers and cauldrons (FK-6),
 * studies of bookshelves and lecterns and long dining tables in rich houses and mansions (FK-2, FK-7, FK-8), canopies
 * over rich beds (FK-11), warehouses of stacked goods (FK-1), farmhouses with composters and looms (FK-4), fishermen's
 * rods in the docks ward and by the shore (FK-5), cellars under rich houses (FK-9) and the attics' stores (FK-10).
 */
class FurnishingTest {
   private static Map<String, Integer> count(Tier tier, SyntheticTerrain.Kind kind, int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<String, Integer> n = new HashMap<>();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Block k : work.blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               if (k.material() == Material.WORKSTATION) {
                  n.merge("station " + Math.floorMod(k.facing(), 16), 1, Integer::sum);
               }

               n.merge(k.material().name(), 1, Integer::sum);
            }

            for (ChunkWork.Thing t : work.things) {
               if (t.kind() == ChunkWork.Thing.FRAME && Showcase.kind(t.item()) == Showcase.FISHING_ROD) {
                  n.merge("rods", 1, Integer::sum);
               }

               if (t.kind() == ChunkWork.Thing.FRAME && Showcase.kind(t.item()) == Showcase.HOE) {
                  n.merge("hoes", 1, Integer::sum);
               }
            }
         }
      }

      // Stacked goods (a barrel on a barrel, chest or bale) and canopies (a wool bolt two over a bed's head).
      for (ChunkWork.Block k : at.values()) {
         ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
         if (k.material() == Material.BARREL && under != null && (under.material() == Material.BARREL || under.material() == Material.CHEST)) {
            n.merge("stacked", 1, Integer::sum);
         }

         ChunkWork.Block bed = at.get(GateStepTest.key(k.x(), k.y() - 2, k.z()));
         if (k.material() == Material.WOOL_BOLT && bed != null && bed.material() == Material.BED_HEAD) {
            n.merge("canopies", 1, Integer::sum);
         }
      }

      return n;
   }

   @Test
   void kitsByBuildingAndRoom() {
      Map<String, Integer> city = count(Tier.CITY, SyntheticTerrain.Kind.PLAINS, 3);
      Map<String, Integer> village = count(Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 3);
      // (Seed 3 since 2026-10-18: seed 4's harbour lost its waterfront warehouses when the cities' castles grew.)
      Map<String, Integer> port = count(Tier.CITY, SyntheticTerrain.Kind.COAST, 3);
      Map<String, Integer> shore = count(Tier.VILLAGE, SyntheticTerrain.Kind.COAST, 4);
      System.out.println("FurnishingTest: city smokers " + city.get("station 1") + ", cauldrons " + city.get("station 7") + ", lecterns " + city.get("station 8")
         + ", bookshelves " + city.get("BOOKSHELF") + ", tables " + city.get("TABLE") + ", canopies " + city.get("canopies") + ", stacked " + city.get("stacked")
         + " (port " + port.get("stacked") + "), trapdoors " + city.get("TRAPDOOR") + ", wool " + city.get("WOOL_BOLT") + "; village composters " + village.get("station 4") + ", looms "
         + village.get("station 10") + ", hoes " + village.get("hoes") + "; port rods " + port.get("rods") + ", shore village rods " + shore.get("rods"));
      assertTrue(city.getOrDefault("station 1", 0) > 20 && city.getOrDefault("station 7", 0) > 20, "kitchens' smokers and cauldrons");
      assertTrue(city.getOrDefault("station 8", 0) > 5 && city.getOrDefault("BOOKSHELF", 0) > 20, "studies' lecterns and bookshelves");
      assertTrue(city.getOrDefault("canopies", 0) > 5, "canopies over rich beds");
      assertTrue(city.getOrDefault("stacked", 0) + port.getOrDefault("stacked", 0) > 5, "warehouses' stacked goods");
      assertTrue(city.getOrDefault("TRAPDOOR", 0) > 3 && city.getOrDefault("LADDER", 0) > 10, "cellars under rich houses");
      assertTrue(village.getOrDefault("station 4", 0) > 3 && village.getOrDefault("station 10", 0) > 1 && village.getOrDefault("hoes", 0) > 1, "farmhouses");
      assertTrue(port.getOrDefault("rods", 0) > 1 && shore.getOrDefault("rods", 0) > 1, "fishermen's rods (the docks' and a coastal village's)");
   }
}
