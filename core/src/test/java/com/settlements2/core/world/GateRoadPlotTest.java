/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.wards.Ward;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1k.28 (the user's pick of 2026-11-16, "Yes, 5.5 blocks"): the plots outside a gate kept off the roads out of town, so a
 * royal road (9 wide) taking over the gate road (GateStretch) is not narrowed or cut by them. Counts the plots within
 * REACH (a royal road's half) of a gate road with Ward's set-back off and on; on, they are far fewer.
 */
class GateRoadPlotTest {
   static final double REACH = 4.5;

   @Test
   void plotsKeepOffTheGateRoads() {
      StringBuilder out = new StringBuilder();
      int[] tot = new int[4];
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS}) {
            for (int seed : new int[]{3, 5}) {
               int[] r = new int[4];
               for (int on = 0; on < 2; on++) {
                  Ward.ROAD_KEEP_ON.set(on == 1);
                  try {
                     SyntheticTerrain terrain = new SyntheticTerrain(land, seed, 1001.0);
                     var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
                     CityPlan plan = settled.blocks();
                     BuildPlan build = BuildPlan.of(plan, settled.land());
                     List<List<double[]>> gate = new ArrayList<>();
                     for (List<double[]> l : plan.roads()) {
                        if (gateRoad(build, l)) {
                           gate.add(l);
                        }
                     }
                     int near = 0;
                     for (CityPlan.Plot p : plan.plots()) {
                        if (near(p, gate)) {
                           near++;
                        }
                     }
                     r[on * 2] = near;
                     r[on * 2 + 1] = plan.plots().size();
                  } finally {
                     Ward.ROAD_KEEP_ON.remove();
                  }
               }
               for (int i = 0; i < 4; i++) {
                  tot[i] += r[i];
               }
               out.append(String.format("%s %s %d: plots near a gate road %d of %d -> %d of %d%n", tier, land, seed, r[0], r[1], r[2], r[3]));
            }
         }
      }
      out.append(String.format("total: %d of %d -> %d of %d%n", tot[0], tot[1], tot[2], tot[3]));
      System.out.println("GateRoadPlotProbe:\n" + out);
   }

   static boolean near(CityPlan.Plot p, List<List<double[]>> roads) {
      for (List<double[]> r : roads) {
         for (int i = 0; i + 1 < r.size(); i++) {
            double[] a = r.get(i);
            double[] b = r.get(i + 1);
            int n = (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]));
            for (int k = 0; k <= n; k++) {
               double x = a[0] + (b[0] - a[0]) * k / Math.max(1, n);
               double z = a[1] + (b[1] - a[1]) * k / Math.max(1, n);
               if (inside(p.outline(), x, z) || edge(p.outline(), x, z) < REACH) {
                  return true;
               }
            }
         }
      }
      return false;
   }

   static boolean gateRoad(BuildPlan build, List<double[]> r) {
      for (WallLayout.Gate g : build.walls.gates) {
         if (!GateApproachTest.outer(build, g)) {
            continue;
         }
         for (double[] e : new double[][]{r.get(0), r.get(r.size() - 1)}) {
            if (Math.hypot(e[0] - g.x(), e[1] - g.z()) <= 12) {
               return true;
            }
         }
      }
      return false;
   }

   static boolean inside(List<double[]> poly, double x, double z) {
      boolean in = false;
      for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
         double[] a = poly.get(i);
         double[] b = poly.get(j);
         if ((a[1] > z) != (b[1] > z) && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) {
            in = !in;
         }
      }
      return in;
   }

   static double edge(List<double[]> poly, double x, double z) {
      double best = Double.MAX_VALUE;
      for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
         double[] a = poly.get(j);
         double[] b = poly.get(i);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double l = dx * dx + dz * dz;
         double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / l));
         best = Math.min(best, Math.hypot(x - a[0] - t * dx, z - a[1] - t * dz));
      }
      return best;
   }
}
