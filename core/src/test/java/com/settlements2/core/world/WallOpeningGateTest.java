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
 * LIST-41 1o.13 (the user: "missing gates, fix that"; a wide gap in a town wall between two towers, a street running through,
 * no gatehouse): wherever a street or road crosses a settlement's outer wall line, a gate of the built wall stands there
 * (the wall is open there, over rugged ground or a cliff; a stretch of wall left out over rugged ground or a cliff took its planned gate with it).
 */
class WallOpeningGateTest {
   @Test
   void everyStreetThroughTheWallHasAGate() {
      int crossings = 0;
      int bare = 0;
      StringBuilder where = new StringBuilder();
      java.util.Map<String, Integer> reasons = new java.util.TreeMap<>();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int variant = 0; variant < 5; variant++) {
            for (int seed = 1; seed <= 3; seed++) {
               TerrainSource terrain = variant == 0 ? new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0)
                  : variant == 1 ? new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0)
                  : GateTowerHeightTest.slope(variant == 2 ? 0.12 : variant == 3 ? 0.25 : 0.4, seed);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (CityPlan.Wall w : build.plan.walls()) {
                  if (!"outer".equals(w.kind()) || w.line() == null) {
                     continue;
                  }

                  List<List<double[]>> ways = new ArrayList<>(build.plan.streets());
                  ways.addAll(build.plan.roads());
                  for (List<double[]> way : ways) {
                     for (int i = 0; i + 1 < way.size(); i++) {
                        for (int j = 0; j < w.line().size(); j++) {
                           double[] p = cross(way.get(i), way.get(i + 1), w.line().get(j), w.line().get((j + 1) % w.line().size()));
                           if (p == null) {
                              continue;
                           }

                           crossings++;
                           boolean gate = false;
                           for (WallLayout.Gate g : build.walls.gates) {
                              gate |= Math.hypot(g.x() - p[0], g.z() - p[1]) <= g.half() + 2.0;
                           }

                           if (!gate) {
                              bare++;
                              boolean wall = build.walls.onWall(p[0], p[1]);
                              boolean span = false;
                              for (WallLayout.Span sp : build.walls.spans) {
                                 span |= Shapes.segment(p[0], p[1], new double[]{sp.ax(), sp.az()}, new double[]{sp.bx(), sp.bz()}) <= sp.half() + 1.0;
                              }

                              String why = wall ? "on built wall" : span ? "river span" : "unbuilt";
                              for (double[] g : w.gates()) {
                                 if (Math.hypot(g[0] - p[0], g[1] - p[1]) <= 6.0) {
                                    why += " planned gate " + Math.round(Math.hypot(g[0] - p[0], g[1] - p[1]));
                                 }
                              }

                              reasons.merge(why, 1, Integer::sum);
                              if (wall) {
                                 double[] first = way.get(0);
                                 double[] last = way.get(way.size() - 1);
                                 boolean ends = Math.hypot(first[0] - p[0], first[1] - p[1]) < 2.0 || Math.hypot(last[0] - p[0], last[1] - p[1]) < 2.0;
                                 reasons.merge("WALLED " + tier.id + (ends ? " street ends at the wall" : " street passes through"), 1, Integer::sum);
                                 // (A street that just ends at the wall stays a dead end; one that runs on through it gets a postern, the
                                 // user's pick "Gate where it carries on", 2026-12-02.)
                                 if (ends) {
                                    bare--;
                                    continue;
                                 }
                              }
                              if (where.length() < 1200) {
                                 where.append(String.format(" %s%d/%d:%.0f,%.0f", tier.id, variant, seed, p[0], p[1]));
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("WallOpeningGateTest: " + crossings + " street crossings of an outer wall, " + bare + " without a gate " + reasons + ":" + where);
      assertTrue(crossings > 20, crossings + " crossings");
      assertTrue(bare == 0, bare + " of " + crossings + " street crossings without a gate " + reasons + ":" + where);
   }

   /** Where the segments a-b and c-d cross, or null. */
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
