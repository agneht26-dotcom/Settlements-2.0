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
 * LIST-41 1o.13, the leftover streets (the user's pick "Gate where it carries on", 2026-12-02): a street that runs on
 * through a town's outer wall on both sides has a gate there (a small one, a postern, where none is planned); one that
 * just ends at the wall stays a dead end. The market towns and towns of WallOpeningGateTest that had such streets.
 */
class PosternTest {
   /** {tier index, terrain variant, seed} of the settlements whose streets ran on through a whole stretch of wall. */
   private static final int[][] CASES = {{0, 0, 1}, {0, 3, 2}, {1, 0, 3}, {1, 2, 3}};

   @Test
   void streetsThatRunOnThroughTheWallHaveAGate() {
      int[] before = this.faults(false);
      int[] after = this.faults(true);
      System.out.println("PosternTest: " + after[0] + " street crossings through the outer walls; without a gate " + before[1] + " before, " + after[1] + " now");
      assertTrue(before[1] > 0, "the check finds nothing without the posterns");
      assertTrue(after[1] == 0, after[1] + " of " + after[0] + " crossings without a gate:" + why);
   }

   /** Crossings of a street that runs on through the outer wall, and those with no gate by them. */
   private final StringBuilder why = new StringBuilder();

   private int[] faults(boolean posterns) {
      WallLayout.POSTERNS.set(posterns);
      // (Plans made afresh: the cache would give the first pass's walls to the second.)
      PlanCache.OWN.set(true);
      int through = 0;
      why.setLength(0);
      int bare = 0;
      try {
         for (int[] c : CASES) {
            Tier tier = c[0] == 0 ? Tier.MARKET_TOWN : Tier.TOWN;
            int variant = c[1];
            int seed = c[2];
            TerrainSource terrain = variant == 0 ? new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0)
               : GateTowerHeightTest.slope(variant == 2 ? 0.12 : 0.25, seed);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            List<List<double[]>> ways = new ArrayList<>(build.plan.streets());
            ways.addAll(build.plan.roads());
            for (CityPlan.Wall w : build.plan.walls()) {
               if (!"outer".equals(w.kind()) || w.line() == null) {
                  continue;
               }

               for (List<double[]> way : ways) {
                  for (int i = 0; i + 1 < way.size(); i++) {
                     for (int j = 0; j < w.line().size(); j++) {
                        double[] p = cross(way.get(i), way.get(i + 1), w.line().get(j), w.line().get((j + 1) % w.line().size()));
                        if (p == null || !build.walls.onWall(p[0], p[1])) {
                           continue;
                        }

                        double[] first = way.get(0);
                        double[] last = way.get(way.size() - 1);
                        if (Math.hypot(first[0] - p[0], first[1] - p[1]) < 2.0 || Math.hypot(last[0] - p[0], last[1] - p[1]) < 2.0) {
                           continue;
                        }

                        through++;
                        boolean gate = false;
                        for (WallLayout.Gate g : build.walls.gates) {
                           gate |= Math.hypot(g.x() - p[0], g.z() - p[1]) <= g.half() + 2.0;
                        }

                        bare += gate ? 0 : 1;
                        if (!gate && posterns) {
                           double nearest = 1e9;
                           for (WallLayout.Gate g : build.walls.gates) {
                              nearest = Math.min(nearest, Math.hypot(g.x() - p[0], g.z() - p[1]));
                           }

                           double plan = 1e9;
                           for (double[] g : w.gates()) {
                              plan = Math.min(plan, Math.hypot(g[0] - p[0], g[1] - p[1]));
                           }

                           why.append(String.format(" case%d %.0f,%.0f nearest gate %.1f, planned %.1f, %d gates, wall line %d, kind %s", c[0] * 10 + c[1], p[0], p[1], nearest, plan, build.walls.gates.size(), w.line().size(), w.kind()));
                        }
                     }
                  }
               }
            }
         }
      } finally {
         WallLayout.POSTERNS.remove();
         PlanCache.OWN.remove();
      }

      return new int[]{through, bare};
   }

   private static double[] cross(double[] a, double[] b, double[] c, double[] d) {
      double rx = b[0] - a[0];
      double rz = b[1] - a[1];
      double sx = d[0] - c[0];
      double sz = d[1] - c[1];
      double den = rx * sz - rz * sx;
      if (Math.abs(den) < 1e-9) {
         return null;
      }

      double t = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / den;
      double u = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / den;
      return t >= 0.0 && t <= 1.0 && u >= 0.0 && u <= 1.0 ? new double[]{a[0] + t * rx, a[1] + t * rz} : null;
   }
}
