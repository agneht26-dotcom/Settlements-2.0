/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The 38th list's 1j.37 ("wind mills should generate on places that have enough flat terrain to spawn crop fields"): on
 * steep and rolling synthetic land, no windmill stands without flat, dry ground for crops in the ring round its cleared
 * square (read from the terrain itself, not from the planner's site).
 */
class WindmillFlatTest {
   @Test
   void millsStandOnFlatFieldLand() {
      int mills = 0;
      double least = 1.0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.RIDGE_SPUR,
         SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.PLAINS};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : kinds) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (CityPlan.Plot plot : build.plan.plots()) {
                  if (!"windmill".equals(plot.landmark()) || plot.footprint() == null) {
                     continue;
                  }

                  mills++;
                  double[] b = Shapes.box(plot.footprint());
                  // (Its cleared square: its footprint and MILL_OWN + MILL_OPEN round it.)
                  double x0 = b[0] - 7.0, z0 = b[1] - 7.0, x1 = b[2] + 7.0, z1 = b[3] + 7.0;
                  double h0 = terrain.height((x0 + x1) / 2.0, (z0 + z1) / 2.0);
                  int all = 0;
                  int flat = 0;
                  double ring = Countryside.MILL_FLAT_RING;
                  for (double x = x0 - ring; x <= x1 + ring; x += 4.0) {
                     for (double z = z0 - ring; z <= z1 + ring; z += 4.0) {
                        if (x >= x0 && x <= x1 && z >= z0 && z <= z1) {
                           continue;
                        }

                        all++;
                        if (!terrain.water(x, z) && Math.abs(terrain.height(x, z) - h0) <= Countryside.MILL_FLAT_RISE) {
                           flat++;
                        }
                     }
                  }

                  double share = (double)flat / all;
                  least = Math.min(least, share);
                  System.out.printf("WindmillFlatTest: %s %s seed %d: flat share %.2f%n", tier, kind, seed, share);
               }
            }
         }
      }

      System.out.println("WindmillFlatTest: " + mills + " mills, least flat share " + least);
      // (A little under the planner's own bar: its samples sit on its own grid.)
      assertTrue(mills == 0 || least >= Countryside.MILL_FLAT_SHARE - 0.15, "a mill with only " + least + " of its ring flat");
   }
}
