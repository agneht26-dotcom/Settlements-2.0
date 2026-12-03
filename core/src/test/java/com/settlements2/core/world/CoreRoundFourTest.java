/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Core work's fourth round: big houses roofed as a double pile, never a giant pyramid (the user's screenshot at
 * 12731 296 9482, HANDOFF §3 item 0u.3); churchyards by chapels too (0t.32; the cathedrals' are still to come).
 */
class CoreRoundFourTest {
   @Test
   void doublePilesAndChurchyards() {
      int big = 0;
      int tall = 0;
      int yards = 0;
      int churches = 0;
      int cathedrals = 0;
      int cathedralYards = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };

         // The churchyards: a cemetery lot touching each church, chapel and cathedral.
         List<CityPlan.Plot> cemeteries = new ArrayList<>();
         for (CityPlan.Plot plot : build.plan.plots()) {
            if ("cemetery".equals(plot.use())) {
               cemeteries.add(plot);
            }
         }

         for (CityPlan.Plot plot : build.plan.plots()) {
            String kind = plot.landmark();
            if (!"church".equals(kind) && !"chapel".equals(kind) && !"cathedral".equals(kind)) {
               continue;
            }

            boolean yard = false;
            for (CityPlan.Plot c : cemeteries) {
               for (double[] q : c.outline()) {
                  yard |= Shapes.edge(q[0], q[1], plot.outline()) < 0.6;
               }
            }

            churches++;
            yards += yard ? 1 : 0;
            cathedrals += "cathedral".equals(kind) ? 1 : 0;
            cathedralYards += "cathedral".equals(kind) && yard ? 1 : 0;
         }

         // The roofs of the big near-square houses (a city only: the capital's take long to build).
         if (tier != Tier.CITY) {
            continue;
         }

         List<double[]> outer = null;
         for (CityPlan.Wall wall : build.plan.walls()) {
            outer = "outer".equals(wall.kind()) ? wall.line() : outer;
         }

         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!Houses.builds(plot) || plot.landmark() != null || build.moatPlots.contains(p) || build.ground.terrace(p) == Integer.MIN_VALUE) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            int w = (int)Math.ceil(box[2]) - (int)Math.floor(box[0]);
            int l = (int)Math.ceil(box[3]) - (int)Math.floor(box[1]);
            if (Math.abs(w - l) > 2 || Math.min(w, l) <= Houses.PILE_SPAN + 1) {
               continue;
            }

            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;
            for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (Houses.roofing(k.material()) && Shapes.inside(plot.footprint(), k.x() + 0.5, k.z() + 0.5)) {
                        low = Math.min(low, k.y());
                        high = Math.max(high, k.y());
                     }
                  }
               }
            }

            if (low == Integer.MAX_VALUE) {
               continue;
            }

            // (Measured from the eaves: the top storey's ceiling; a shop's canopy below it is roofing too.)
            boolean out = outer != null && !Shapes.inside(outer, (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0);
            int eaves = build.ground.terrace(p) + (out ? 1 : Math.max(1, Math.min(3, plot.storeys()))) * Houses.STOREY;
            big++;
            tall += high - eaves > 7 ? 1 : 0;
         }
      }

      System.out.println("CoreRoundFourTest: " + big + " big near-square houses, " + tall + " with a roof over 7 above the eaves; churchyards " + yards + " of "
         + churches + " (cathedrals " + cathedralYards + " of " + cathedrals + ")");
      assertTrue(big > 0 && tall == 0, tall + " of " + big + " big near-square houses roofed as a giant pyramid");
      // (Since 0y.23, churches 350 apart, a plan may hold its cathedral only, whose graves lie in its own grounds, not on a
      // cemetery lot: GraveyardTest counts those.)
      assertTrue(churches == cathedrals || yards > 0, "no church or chapel has a churchyard");
   }
}
