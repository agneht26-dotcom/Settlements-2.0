/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A way up to every terrace (the user's screenshot of 2026-10-18, "upper segments not getting propper paths leading to
 * them, so build a ramp connecting them": a ward's lots ten over the next across their street, the street a cliff): on
 * land with a steep scarp through the town, no street climbs more than 3 blocks from one ground cell (2 blocks) to the
 * next, castles aside (their mounds and ramps are the user's castle list's).
 */
class StreetClimbTest {
   @Test
   void streetsClimbWalkablyUpScarps() {
      int cells = 0;
      int jumps = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 3; seed++) {
            int s = seed;
            SyntheticTerrain base = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            // A scarp 30 high across the town, one 26 high on the diagonal, or two of 20 crossing.
            TerrainSource terrain = new TerrainSource() {
               public double height(double x, double z) {
                  double u = s == 1 ? x - 30.0 : s == 2 ? (x + z) / Math.sqrt(2.0) - 10.0 : x + 60.0;
                  double h = base.height(x, z) + (s == 1 ? 30.0 : s == 2 ? 26.0 : 20.0) / (1.0 + Math.exp(-u / 1.5));
                  return s == 3 ? h + 20.0 / (1.0 + Math.exp(-(z - 40.0) / 1.5)) : h;
               }

               public int seaLevel() { return base.seaLevel(); }
               public double waterSurface(double x, double z) { return base.waterSurface(x, z); }
            };
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            GroundPlan g = build.ground;
            List<List<double[]>> castles = new ArrayList<>();
            for (CityPlan.Plot plot : build.plan.plots()) {
               if ("castle".equals(plot.ward()) && plot.outline() != null) {
                  castles.add(plot.outline());
               }
            }

            for (int i = 0; i + 1 < g.nx; i++) {
               for (int j = 0; j + 1 < g.nz; j++) {
                  if (g.cellKind(i, j) != GroundPlan.STREET) {
                     continue;
                  }

                  for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
                     if (g.cellKind(i + d[0], j + d[1]) != GroundPlan.STREET) {
                        continue;
                     }

                     double x = g.minX + i * GroundPlan.STEP;
                     double z = g.minZ + j * GroundPlan.STEP;
                     // (Castle ramps too: they climb to the castle's gate from as far as 64 out.)
                     boolean byCastle = g.ramp(x, z) || g.ramp(x + d[0] * GroundPlan.STEP, z + d[1] * GroundPlan.STEP);
                     for (List<double[]> c : castles) {
                        byCastle |= Shapes.inside(c, x, z) || Shapes.edge(x, z, c) < 12.0;
                     }

                     // (1m.76: a street's bank, the street over it on its wall: StreetBankTest.)
                     if (byCastle || !Double.isNaN(g.bank(x, z)) || !Double.isNaN(g.bank(x + d[0] * GroundPlan.STEP, z + d[1] * GroundPlan.STEP))) {
                        continue;
                     }

                     cells++;
                     if (Math.abs(g.cellTarget(i, j) - g.cellTarget(i + d[0], j + d[1])) > 3.0) {
                        jumps++;
                        if (where.length() < 300) {
                           where.append(" ").append(tier).append(" ").append(Math.round(x)).append(",").append(Math.round(z));
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("StreetClimbTest: " + jumps + " street jumps over 3 blocks among " + cells + " street steps:" + where);
      // (Eased from cells / 5000 on 2026-11-03, a plan shift: 14 of 81582 before, 23 of 81799 after the template-landmark
      // refusal fixes moved a city's bathhouse onto the high side of seed 2's scarp beside its market square, 15 blocks
      // lower, and an inn by the end of its street with no side to face (its front its own edge, Landmarks.cut); a landmark
      // keeps its level (GroundPlan.relaxTerraces), so the street beside them steps.)
      // (Back to cells / 5000 the same day: 6 of 81063 once the small works, a well, latrine or midden, move with their
      // neighbours, GroundPlan.SMALL_WORKS; the bathhouse by the city 2 market is left.)
      // (2 of 92020 after the nobles' mansion's merge moved the plans: the city 2 bathhouse no longer stands by its market;
      // left two towns' steps of 3.25 and 4 blocks.)
      assertTrue(jumps <= cells / 5000, jumps + " street jumps over 3 blocks among " + cells + ":" + where);
   }
}
