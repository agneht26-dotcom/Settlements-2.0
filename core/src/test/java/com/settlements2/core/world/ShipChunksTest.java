/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Every chunk a ship's box meets is built and holds the ship's template (1m.46, the user's list of 2026-11-20: "ships are
 * still not generating properly"): a chunk out at sea with nothing of the town's but a ship's part counted as empty
 * (ChunkWork.isEmpty knew only columns, blocks, castles and trees), so the game skipped it and the ship was missing or cut
 * off at the chunk's edge (city #22's brigantine, planned 46 blocks past its jetty's end, was not in the user's world at
 * all). The same for a village's boats past its jetty.
 */
class ShipChunksTest {
   private static RealGround real(SyntheticTerrain terrain) {
      return new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
   }

   @Test
   void everyChunkOfAShipIsBuilt() {
      int ships = 0;
      int chunks = 0;
      int onlyShip = 0;
      List<String> missing = new ArrayList<>();
      Object[][] runs = {
         {Tier.TOWN, SyntheticTerrain.Kind.COAST}, {Tier.CITY, SyntheticTerrain.Kind.COAST}, {Tier.CAPITAL, SyntheticTerrain.Kind.COAST},
         {Tier.CITY, SyntheticTerrain.Kind.ISLAND}, {Tier.TOWN, SyntheticTerrain.Kind.LAKESIDE}
      };
      for (Object[] run : runs) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)run[1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)run[0], seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = real(terrain);
            for (Ships.Ship s : build.ships) {
               if (!Ships.SLOOP.equals(s.kind()) && !Ships.BRIGANTINE.equals(s.kind()) && !Ships.GALLEON.equals(s.kind())) {
                  continue;
               }

               ships++;
               for (int cx = Math.floorDiv(s.x(), 16); cx <= Math.floorDiv(s.x() + s.w() - 1, 16); cx++) {
                  for (int cz = Math.floorDiv(s.z(), 16); cz <= Math.floorDiv(s.z() + s.d() - 1, 16); cz++) {
                     chunks++;
                     ChunkWork work = build.chunk(cx, cz, real);
                     boolean here = work.templates.stream().anyMatch(t -> t.prebuilt() && t.id().startsWith(Prebuilt.of(s.kind(), build.style.climate()).get(0).id())
                        && t.x() == s.x() && t.z() == s.z());
                     if (work.columns.isEmpty() && work.blocks.isEmpty() && work.castles.isEmpty() && work.trees.isEmpty()) {
                        onlyShip++;
                     }

                     if (!here || work.isEmpty()) {
                        missing.add(run[0] + "-" + run[1] + seed + " " + s.kind() + " chunk " + cx + "," + cz + (here ? " (counted empty)" : " (no template)"));
                     }
                  }
               }
            }
         }
      }

      System.out.println("ship chunks: " + ships + " ships over " + chunks + " chunks, " + onlyShip + " with only the ship; missing " + missing);
      assertTrue(ships > 0, "ships were planned");
      assertTrue(missing.isEmpty(), "chunks a ship meets that the game would skip or leave without it: " + missing);
   }

   @Test
   void aChunkWithOnlyAThingOrTemplateIsNotEmpty() {
      ChunkWork work = new ChunkWork(0, 0);
      assertTrue(work.isEmpty());
      work.templates.add(ChunkWork.Template.prebuilt("settlements2_prebuilt:pirate_sloop_normal" + Ships.TOWN + "3", 0, 63, 0, 0, 9, 21));
      assertTrue(!work.isEmpty(), "a ship's part alone is work");
      ChunkWork boat = new ChunkWork(0, 0);
      boat.things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, 3, 63, 4, 0, 0));
      assertTrue(!boat.isEmpty(), "a boat alone is work");
   }
}
