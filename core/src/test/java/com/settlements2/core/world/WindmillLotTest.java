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
 * The 35th list's 1g.15 ("why is there empty space near windmills, fix that"): a windmill's footprint is its template's
 * size and a little (Prebuilt.rooms), not the old 48 x 52 to 66 x 70 that left a bare square of grass round the mill, and
 * its template still fits it.
 */
class WindmillLotTest {
   @Test
   void millsFillTheirLots() {
      int mills = 0;
      int set = 0;
      double worst = 0.0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed % 2], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!"windmill".equals(plot.landmark()) || plot.footprint() == null) {
                  continue;
               }

               mills++;
               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               double[] box = Shapes.box(plot.footprint());
               double area = (box[2] - box[0]) * (box[3] - box[1]);
               if (placed != null && placed.isPresent()) {
                  set++;
                  Prebuilt.Placed w = placed.get();
                  double share = area / (w.w() * w.d());
                  worst = Math.max(worst, share);
                  System.out.printf("WindmillLotTest: %s seed %d: footprint %.0f x %.0f, mill %d x %d (%.2f)%n", tier, seed, box[2] - box[0],
                     box[3] - box[1], w.w(), w.d(), share);
               } else {
                  System.out.printf("WindmillLotTest: %s seed %d: footprint %.0f x %.0f, NO MILL%n", tier, seed, box[2] - box[0], box[3] - box[1]);
               }
            }
         }
      }

      System.out.println("WindmillLotTest: " + set + " of " + mills + " mills set, the footprint at most " + worst + " times the mill");
      assertTrue(mills >= 3, mills + " windmills");
      assertTrue(set == mills, set + " of " + mills + " windmills set");
      assertTrue(worst < 1.6, "a mill's footprint " + worst + " times its template");
   }
}
