/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.10 (the user: "the dirt paths coming from the gates are really angular right now, i want u to smooth them to
 * curves wenever posible(no going over other structures)"; capital #1): GateLanes rounds each corner of its lanes where the
 * ground round it is clear. On synthetic towns, plans with and without the rounding: the same lanes, each starting and ending
 * where it did (within a few blocks), the sharpest turn between steps of two blocks smaller, and no more lane points on a
 * building's footprint than before.
 */
class GateLaneSmoothTest {
   @Test
   void lanesAreRoundedAndClearOfBuildings() {
      double[] sharp = new double[2];
      int[] corners = new int[2];
      int[] lanes = new int[2];
      int[] onBuildings = new int[2];
      double ends = 0.0;
      PlanCache.OWN.set(true);
      try {
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 4; seed++) {
               SyntheticTerrain.Kind kind = seed % 2 == 0 ? SyntheticTerrain.Kind.HILLS : SyntheticTerrain.Kind.PLAINS;
               List<List<List<double[]>>> by = new ArrayList<>();
               for (int on = 0; on < 2; on++) {
                  GateLanes.SMOOTH.set(on == 1);
                  SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                  CityPlan base = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
                  CityPlan plan = BuildPlan.of(base, terrain).plan;
                  by.add(plan.lanes());
                  for (List<double[]> lane : plan.lanes()) {
                     if (lane.size() < 3) {
                        continue;
                     }

                     lanes[on]++;
                     double worst = worstTurn(lane);
                     sharp[on] += worst;
                     corners[on] += worst > Math.toRadians(60.0) ? 1 : 0;
                     for (double[] q : sample(lane, 1.0)) {
                        for (CityPlan.Plot p : plan.plots()) {
                           if (GateLanes.served(p) && Shapes.inside(p.footprint(), q[0], q[1])) {
                              onBuildings[on]++;
                              break;
                           }
                        }
                     }
                  }
               }

               assertEquals(by.get(0).size(), by.get(1).size(), tier.id + "-" + seed + ": the same number of lanes");
               for (int k = 0; k < by.get(0).size(); k++) {
                  List<double[]> a = by.get(0).get(k);
                  List<double[]> b = by.get(1).get(k);
                  double[] a0 = a.get(0);
                  double[] b0 = b.get(0);
                  double[] a1 = a.get(a.size() - 1);
                  double[] b1 = b.get(b.size() - 1);
                  ends = Math.max(ends, Math.max(Math.hypot(a0[0] - b0[0], a0[1] - b0[1]), Math.hypot(a1[0] - b1[0], a1[1] - b1[1])));
               }
            }
         }
      } finally {
         GateLanes.SMOOTH.remove();
         PlanCache.OWN.remove();
      }

      System.out.println("GateLaneSmoothTest: lanes with a corner " + lanes[0] + " -> " + lanes[1] + ", mean sharpest turn per lane "
         + String.format("%.0f", Math.toDegrees(sharp[0] / lanes[0])) + " -> " + String.format("%.0f", Math.toDegrees(sharp[1] / lanes[1])) + " degrees, lanes with a turn over 60: "
         + corners[0] + " -> " + corners[1] + ", lane points on a building " + onBuildings[0] + " -> " + onBuildings[1] + ", ends moved at most " + String.format("%.1f", ends));
      assertTrue(lanes[0] >= 20, "lanes with corners " + lanes[0]);
      assertTrue(sharp[1] / lanes[1] < sharp[0] / lanes[0] * 0.75, "mean sharpest turn per lane");
      assertTrue(corners[1] < corners[0] * 0.6, "lanes with a turn over 60 degrees " + corners[0] + " -> " + corners[1]);
      assertTrue(onBuildings[1] <= onBuildings[0], "lane points on a building " + onBuildings[0] + " -> " + onBuildings[1]);
      // (A lane that ran into an earlier lane's line ends on its rounded line now, within GateLanes' 6 blocks of the grid cell it ran into,
      // and that cell lay a few blocks off the lane's old end.)
      assertTrue(ends < 10.0, "a lane's end moved " + ends);
   }

   /** The points along a lane every `step` blocks. */
   static List<double[]> sample(List<double[]> lane, double step) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i + 1 < lane.size(); i++) {
         double[] a = lane.get(i);
         double[] b = lane.get(i + 1);
         int n = Math.max(1, (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / step));
         for (int k = 0; k < n; k++) {
            out.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
         }
      }

      out.add(lane.get(lane.size() - 1));
      return out;
   }

   /** The largest turn (radians) between successive chords of 2 blocks along a lane. */
   static double worstTurn(List<double[]> lane) {
      List<double[]> pts = sample(lane, 0.5);
      // (Every fourth point: chords of 2 blocks.)
      List<double[]> c = new ArrayList<>();
      for (int i = 0; i < pts.size(); i += 4) {
         c.add(pts.get(i));
      }

      double worst = 0.0;
      for (int i = 1; i + 1 < c.size(); i++) {
         double ax = c.get(i)[0] - c.get(i - 1)[0];
         double az = c.get(i)[1] - c.get(i - 1)[1];
         double bx = c.get(i + 1)[0] - c.get(i)[0];
         double bz = c.get(i + 1)[1] - c.get(i)[1];
         worst = Math.max(worst, Math.abs(Math.atan2(ax * bz - az * bx, ax * bx + az * bz)));
      }

      return worst;
   }
}
