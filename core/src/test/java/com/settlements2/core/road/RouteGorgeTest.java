/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * No road up a gorge's head-wall (the user's 2026-11-19 list, 1m.10, "roads trying top climp over a cliff like terrain,
 * they shouldnt do that"; in the save a road came up a narrow gorge and climbed its 150-block head-wall on a stone
 * column): a road from a gorge's floor to the plateau beside its head goes out by the gorge's mouth and up the slope.
 */
class RouteGorgeTest {
   static final int WINDOW = 8;

   /** A plateau at 214 falling at 1 in 4 to 64 from z 400 to 1000; a gorge 24 wide from z 0 on, its floor at 64. */
   static final TerrainSource GORGE = new TerrainSource() {
      public double height(double x, double z) {
         double slope = 214.0 - Math.max(0.0, Math.min(150.0, (z - 400.0) * 0.25));
         return Math.abs(x) < 12.0 && z > 0.0 ? 64.0 : slope;
      }

      public int seaLevel() {
         return 63;
      }

      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   @Test
   void outByTheMouthNotUpTheHeadWall() {
      RoadLine r = Route.road(GORGE, new double[]{0.0, 200.0}, new double[]{0.0, -100.0}, RoadClass.LANE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(r);
      double worst = 0.0;
      double fill = 0.0;
      for (int i = 0; i < r.size(); i++) {
         if (!Profile.bridged(r.flag[i])) {
            fill = Math.max(fill, Math.abs(r.y[i] - r.ground[i]));
         }
      }

      for (int i = WINDOW; i < r.size(); i++) {
         worst = Math.max(worst, Math.abs(r.ground[i] - r.ground[i - WINDOW]));
      }

      StringBuilder off = new StringBuilder();
      for (int i = 0; i < r.size(); i += 4) {
         if (Math.abs(r.y[i] - r.ground[i]) > 4.0) {
            off.append(String.format(" [%d,%d y%.0f g%.0f f%d]", (int)r.x[i], (int)r.z[i], r.y[i], r.ground[i], r.flag[i]));
         }
      }

      System.out.println("RouteGorgeTest off ground:" + off + " ends " + (int)r.x[0] + "," + (int)r.z[0] + " y" + r.y[0] + " / " + (int)r.x[r.size() - 1] + ","
         + (int)r.z[r.size() - 1] + " y" + r.y[r.size() - 1]);
      System.out.println("RouteGorgeTest: " + (int)r.length() + " long, steepest ground under it " + worst + " over " + WINDOW + ", most fill " + fill);
      assertTrue(fill <= 12.0, "a column of fill under the road or a deep cut: " + fill);
   }
}
