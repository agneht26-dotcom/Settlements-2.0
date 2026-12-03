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
 * The 38th list's 1j.28 ("no terrain smoothing here": two buildings at the bottom of a flat pit cut 30+ blocks into a snowy
 * mountain; the user's pick "Move if deep, else terrace"): on steep synthetic land no levelled lot lies more than
 * GroundPlan.CUT_MAX (and a block for rounding) under the highest ground of its own outline.
 */
class LotCutDepthTest {
   @Test
   void noLotIsCutDeepIntoTheLand() {
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.RIDGE_SPUR, SyntheticTerrain.Kind.HILLTOP,
         SyntheticTerrain.Kind.HILLS};
      int lots = 0;
      int deep = 0;
      int shallowCuts = 0;
      double worst = 0.0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : kinds) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               CityPlan plan = BuildPlan.of(settled.blocks(), settled.land()).plan;
               GroundPlan ground = GroundPlan.of(plan, terrain);
               // (Nor a lot on a citadel's ground, the castle ward's (CastleSpare's): GroundPlan.spareAtCitadel stands it at the
               // citadel's level, the castle's own cut, on purpose; since 1m.77 its demesne fields reach the steep ends of it.)
               java.util.List<java.util.List<double[]>> citadels = new java.util.ArrayList<>();
               for (CityPlan.Plot q : plan.plots()) {
                  if ("citadel".equals(q.landmark()) && q.outline() != null && q.outline().size() >= 3) {
                     citadels.add(q.outline());
                  }
               }

               for (int p = 0; p < plan.plots().size(); p++) {
                  CityPlan.Plot plot = plan.plots().get(p);
                  int level = ground.terrace(p);
                  // (Not the castle's: its mound is cut on purpose, and dropped the castle was not built, smoke core1114e.)
                  if (level == Integer.MIN_VALUE || plot.outline() == null || plot.outline().size() < 3 || "castle".equals(plot.ward()) || "citadel".equals(plot.landmark())) {
                     continue;
                  }

                  double[] mid = Shapes.centre(plot.outline());
                  if (citadels.stream().anyMatch(o -> Shapes.inside(o, mid[0], mid[1]))) {
                     continue;
                  }

                  double[] b = Shapes.box(plot.outline());
                  double top = -Double.MAX_VALUE;
                  for (double x = b[0]; x <= b[2]; x += 2.0) {
                     for (double z = b[1]; z <= b[3]; z += 2.0) {
                        if (Shapes.inside(plot.outline(), x, z) && !terrain.water(x, z)) {
                           top = Math.max(top, terrain.height(x, z));
                        }
                     }
                  }

                  if (top == -Double.MAX_VALUE) {
                     continue;
                  }

                  lots++;
                  double cut = top - level;
                  worst = Math.max(worst, cut);
                  shallowCuts += cut > 3.0 ? 1 : 0;
                  if (cut > GroundPlan.CUT_MAX + 1.0) {
                     deep++;
                     System.out.printf("LotCutDepthTest: %s %s seed %d: %s cut %.1f%n", tier, kind, seed, plot.use() + " " + plot.landmark(), cut);
                  }
               }
            }
         }
      }

      System.out.printf("LotCutDepthTest: %d levelled lots, %d cut more than 3 (terraced), %d deeper than %.0f; deepest %.1f%n", lots, shallowCuts, deep,
         GroundPlan.CUT_MAX, worst);
      assertTrue(lots > 0);
      assertTrue(deep == 0, deep + " lots cut deeper than " + GroundPlan.CUT_MAX);
   }
}
