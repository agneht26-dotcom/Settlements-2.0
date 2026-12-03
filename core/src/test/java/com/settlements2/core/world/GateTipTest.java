/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.9 (the user, 2026-11-26: "roads connecting to wall gates should connect at the tip or the wall pathway, not
 * onto the wall"; the drawn reference's "Fixed"): a road out of an outer gate leaves it straight along the gate's level
 * path, out past the path's tip, before it turns (BuildPlan.frontRoads, TO_TIP). Measured on the roads from the outer
 * gates as the build lays them (frontRoads, then clearGateRoads): the most a road strays sideways from the gate's way
 * straight out before the tip of its path and IN_LINE past it; and the lots and buildings its new start clears.
 */
class GateTipTest {
   @Test
   void roadsLeaveTheGatesAlongTheirPaths() {
      int[][] count = new int[2][2];
      int[] lots = new int[2];
      int[] homes = new int[2];
      int plans = 0;
      java.util.Map<String, Integer> lost = new java.util.TreeMap<>();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 2; seed++) {
            for (SyntheticTerrain.Kind kind : kinds) {
               CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed).blocks();
               plans++;
               for (int k = 0; k < 2; k++) {
                  BuildPlan.TO_TIP.set(k == 1);
                  try {
                     CityPlan laid = BuildPlan.clearGateRoads(BuildPlan.frontRoads(plan));
                     lots[k] += laid.plots().size();
                     int h = (int)laid.plots().stream().filter(p -> p.footprint() != null && p.footprint().size() >= 3).count();
                     homes[k] += h;
                     lost.merge(tier.id, k == 0 ? h : -h, Integer::sum);
                     for (List<double[]> road : laid.roads()) {
                        double stray = stray(laid, road);
                        if (!Double.isNaN(stray)) {
                           count[k][stray <= 1.5 ? 0 : 1]++;
                        }
                     }
                  } finally {
                     BuildPlan.TO_TIP.remove();
                  }
               }
            }
         }
      }

      System.out.println("GateTipTest: roads out of the gates straight to the path's tip / not, before " + count[0][0] + "/" + count[0][1]
         + ", now " + count[1][0] + "/" + count[1][1] + "; lots " + lots[0] + " -> " + lots[1] + ", buildings " + homes[0] + " -> " + homes[1]
         + " in " + plans + " settlements; buildings left out by tier (4 plans each) " + lost);
      assertTrue(count[1][0] + count[1][1] >= 20, "too few gate roads: " + (count[1][0] + count[1][1]));
      assertTrue(count[1][0] > count[0][0], "more roads straight out to their paths' tips than before");
      assertTrue(count[1][1] * 10 <= count[1][0] + count[1][1], "at most one road in ten not straight out: " + count[1][1]);
      // (The buildings in a straightened start's way are left out, their lots yards: 1m.71's pick, "the few lots still in
      // its way left as grass". About one a gate road, 61 of 9114 in these 16.)
      assertTrue(homes[0] - homes[1] <= 2 * (count[1][0] + count[1][1]), "at most two buildings a gate road given up for the straighter starts: "
         + (homes[0] - homes[1]));
   }

   /**
    * How far a road from an outer gate strays sideways from the gate's way out, from the gate to a block short of where
    * frontRoads (TO_TIP on) turns it (NaN: not from an outer gate).
    */
   static double stray(CityPlan plan, List<double[]> road) {
      if (road.size() < 2) {
         return Double.NaN;
      }

      double[] s = road.get(0);
      for (CityPlan.Wall w : plan.walls()) {
         if (!"outer".equals(w.kind()) || w.line().size() < 3) {
            continue;
         }

         for (double[] g : w.gates()) {
            if (Math.hypot(s[0] - g[0], s[1] - g[1]) > 1.0) {
               continue;
            }

            double[] u = WallLayout.tangent(w.line(), g);
            double nx = -u[1];
            double nz = u[0];
            if (Shapes.inside(w.line(), g[0] + nx * 3.0, g[1] + nz * 3.0)) {
               nx = -nx;
               nz = -nz;
            }

            Boolean was = BuildPlan.TO_TIP.get();
            BuildPlan.TO_TIP.set(true);
            double straight = BuildPlan.frontRun(plan.tier(), w, u) - 1.0;
            BuildPlan.TO_TIP.set(was);
            double[] cum = GateRoads.cumulative(road);
            double most = 0.0;
            for (double t = 0.0; t <= Math.min(straight, cum[cum.length - 1]); t += 1.0) {
               double[] q = GateRoads.at(road, cum, t);
               double out = (q[0] - g[0]) * nx + (q[1] - g[1]) * nz;
               if (out > straight) {
                  break;
               }

               most = Math.max(most, Math.abs(-(q[0] - g[0]) * nz + (q[1] - g[1]) * nx));
            }

            return most;
         }
      }

      return Double.NaN;
   }
}
