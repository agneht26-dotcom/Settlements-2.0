/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * A capital's arena levels only its oval's ground (the user's answer of 2026-11-18 to their colosseum screenshot of
 * 2026-11-03, "Ease corners into land"; Countryside.cornersCut): its lot is an octagon (GroundPlan levels lots by their outline), the box's corners left
 * to the open ground round it, and its template still placed.
 */
class ArenaCornerTest {
   @Test
   void arenaCornersLeftToTheLand() {
      int arenas = 0;
      for (int seed = 5; seed < 9 && arenas == 0; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CAPITAL, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!"arena".equals(plot.landmark())) {
               continue;
            }

            arenas++;
            double[] box = Shapes.box(plot.outline());
            // (Each corner of the lot's box is outside the lot: left to the land.)
            for (double[] c : new double[][]{{box[0] + 1.0, box[1] + 1.0}, {box[2] - 1.0, box[1] + 1.0}, {box[2] - 1.0, box[3] - 1.0}, {box[0] + 1.0, box[3] - 1.0}}) {
               assertTrue(!Shapes.inside(plot.outline(), c[0], c[1]), "seed " + seed + ": the lot's corner " + c[0] + ", " + c[1] + " is cut off");
            }

            // (Its template laid by the chunk under its middle.)
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            boolean placed = false;
            for (int cx = Math.floorDiv((int)box[0], 16); cx <= Math.floorDiv((int)box[2], 16) && !placed; cx++) {
               for (int cz = Math.floorDiv((int)box[1], 16); cz <= Math.floorDiv((int)box[3], 16) && !placed; cz++) {
                  placed = build.chunk(cx, cz, real).templates.stream().anyMatch(t -> String.valueOf(t.id()).contains("arena"));
               }
            }

            assertTrue(placed, "seed " + seed + ": the arena's template placed");
            System.out.println("ArenaCornerTest: seed " + seed + " arena lot " + plot.outline().size() + " corners, box " + (int)(box[2] - box[0]) + " x "
               + (int)(box[3] - box[1]) + ", template placed " + placed);
         }
      }

      assertTrue(arenas > 0, "no capital with an arena");
   }
}
