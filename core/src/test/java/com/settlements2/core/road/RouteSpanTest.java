/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.43 (RouteSpan): a road that would go a long way round a gorge is cut across it and bridged; one too wide for a
 * bridge (Profile.SPAN) is gone round; a route round something that is no gap is left as it was.
 */
class RouteSpanTest {
   /** Flat land at 80 with a gorge 40 deep, `width` wide across x from 500, its ends at z = +-`reach`. */
   static TerrainSource gorge(double width, double reach) {
      return new TerrainSource() {
         public double height(double x, double z) {
            return Math.abs(x - 500.0) < width / 2.0 && Math.abs(z) < reach ? 40.0 : 80.0;
         }

         public int seaLevel() {
            return 20;
         }

         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
   }

   static RoadLine road(TerrainSource land, boolean on) {
      RouteSpan.ON.set(on);
      try {
         return Route.road(land, new double[]{0.0, 0.0}, new double[]{1000.0, 0.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      } finally {
         RouteSpan.ON.remove();
      }
   }

   static double farthest(RoadLine r) {
      double far = 0.0;
      for (int i = 0; i < r.x.length; i++) {
         far = Math.max(far, Math.abs(r.z[i]));
      }

      return far;
   }

   /** Where the road crosses x = 500, the nearest to z = 0. */
   static double crossing(RoadLine r) {
      double best = Double.MAX_VALUE;
      for (int i = 1; i < r.x.length; i++) {
         if ((r.x[i - 1] - 500.0) * (r.x[i] - 500.0) <= 0.0) {
            best = Math.min(best, Math.abs(r.z[i]));
         }
      }

      return best;
   }

   /** The road's points over the gorge's floor away from its ends (by 50: a road rounding an end clips it), and how many are not bridged. */
   static int[] overFloor(RoadLine r, double width, double reach) {
      int over = 0;
      int bare = 0;
      for (int i = 0; i < r.x.length; i++) {
         if (Math.abs(r.x[i] - 500.0) < width / 2.0 - 2.0 && Math.abs(r.z[i]) < reach - 50.0) {
            over++;
            if (!Profile.bridged(r.flag[i])) {
               bare++;
            }
         }
      }

      return new int[]{over, bare};
   }

   @Test
   void aGorgeIsBridgedNotGoneRound() {
      TerrainSource land = gorge(120.0, 400.0);
      RoadLine before = road(land, false);
      RoadLine after = road(land, true);
      int[] floor = overFloor(after, 120.0, 400.0);
      String line = "gorge 120: crossing at z " + (int)crossing(before) + " -> " + (int)crossing(after) + ", farthest off the line "
         + (int)farthest(before) + " -> " + (int)farthest(after) + ", points over the floor " + floor[0] + " (not bridged " + floor[1] + ")";
      assertTrue(crossing(before) > 350.0, "(went round before) " + line);
      assertTrue(crossing(after) < 100.0, "across now " + line);
      assertTrue(floor[0] > 50 && floor[1] == 0, "bridged over the whole floor " + line);
   }

   @Test
   void aGorgeTooWideIsGoneRound() {
      TerrainSource land = gorge(300.0, 400.0);
      RoadLine r = road(land, true);
      int[] floor = overFloor(r, 300.0, 400.0);
      assertTrue(crossing(r) > 350.0, "round: " + (int)crossing(r));
      assertEquals(0, floor[0], "not over the floor");
   }

   @Test
   void noGapLeavesTheRoute() {
      TerrainSource flat = gorge(0.0, 0.0);
      Route.Cost town = (x, z) -> Math.abs(x - 500.0) < 60.0 && Math.abs(z) < 300.0 ? Double.POSITIVE_INFINITY : 1.0;
      RouteSpan.ON.set(false);
      List<double[]> off;
      try {
         off = Route.find(flat, new double[]{0.0, 0.0}, new double[]{1000.0, 0.0}, RoadClass.TRADE, town);
      } finally {
         RouteSpan.ON.remove();
      }

      List<double[]> on = Route.find(flat, new double[]{0.0, 0.0}, new double[]{1000.0, 0.0}, RoadClass.TRADE, town);
      assertEquals(off.size(), on.size());
      for (int i = 0; i < on.size(); i++) {
         assertEquals(off.get(i)[0], on.get(i)[0]);
         assertEquals(off.get(i)[1], on.get(i)[1]);
      }
   }

   @Test
   void gapsReadsTheLine() {
      double[] a = {200.0, 0.0};
      double[] b = {800.0, 0.0};
      List<double[][]> one = RouteSpan.gaps(a, b, gorge(120.0, 400.0), Route.Cost.OPEN, false);
      assertEquals(1, one.size());
      assertEquals(440.0, one.get(0)[1][0], 1.5, "the near bank");
      assertEquals(560.0, one.get(0)[2][0], 1.5, "the far bank");
      assertTrue(RouteSpan.gaps(a, b, gorge(0.0, 0.0), Route.Cost.OPEN, false).isEmpty(), "no gap");
      assertTrue(RouteSpan.gaps(a, b, gorge(300.0, 400.0), Route.Cost.OPEN, false).isEmpty(), "too wide");
      Route.Cost closed = (x, z) -> Math.abs(x - 500.0) < 10.0 ? Double.POSITIVE_INFINITY : 1.0;
      assertTrue(RouteSpan.gaps(a, b, gorge(120.0, 400.0), closed, false).isEmpty(), "closed under the bridge");
   }
}
