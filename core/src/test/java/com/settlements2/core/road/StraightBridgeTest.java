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
 * Every road bridge one straight line (1m.44, the user's list of 2026-11-20: "bridges of all type shouldnt curve, they
 * should be a line, could be diagonal or straight but a line"): a road whose corner falls on a river (Smooth's arc there)
 * gets its bridge laid straight from the foot of one ramp to the foot of the other, still high over all the water, its
 * ends where they were; a straight road's bridge is left as it was.
 */
class StraightBridgeTest {
   /** A river 60 wide (x 285 to 345), land at 70, the water's surface 64. */
   private static final TerrainSource RIVER = new TerrainSource() {
      public double height(double x, double z) {
         return Math.abs(x - 315.0) < 30.0 ? 58.0 : 70.0;
      }

      public int seaLevel() {
         return 63;
      }

      public double waterSurface(double x, double z) {
         return Math.abs(x - 315.0) < 30.0 ? 64.0 : Double.NaN;
      }
   };

   private static double worst(RoadLine r) {
      double worst = 0.0;
      int i = 0;
      while (i < r.size()) {
         if (!Profile.bridged(r.flag[i])) {
            i++;
            continue;
         }

         int j = i;
         while (j + 1 < r.size() && Profile.bridged(r.flag[j + 1])) {
            j++;
         }

         worst = Math.max(worst, Profile.bent(r, i, j));
         i = j + 1;
      }

      return worst;
   }

   @Test
   void aCornerOverTheRiverIsBridgedStraight() {
      // (The road turns 21 degrees in the river's middle: its arc, and the bridge with it, curved.)
      List<double[]> line = Smooth.of(List.of(new double[]{0.0, 0.0}, new double[]{315.0, 0.0}, new double[]{630.0, 120.0}), RoadClass.TRADE);
      RoadLine curved = Profile.of(line, RIVER, RoadClass.TRADE, Double.NaN, Double.NaN);
      assertTrue(worst(curved) > 2.0, "the case is a curved bridge: " + worst(curved));
      RoadLine r = Profile.straight(line, RIVER, RoadClass.TRADE, Double.NaN, Double.NaN);
      assertTrue(worst(r) <= Profile.BENT, "the bridge one straight line: its points within " + worst(r) + " of the line between its ends");
      int wet = 0;
      int high = 0;
      for (int i = 0; i < r.size(); i++) {
         if (RIVER.water(r.x[i], r.z[i])) {
            wet++;
            high += r.flag[i] == Profile.WATER && r.y[i] >= 64.0 + com.settlements2.core.world.StreetLayout.UNDER ? 1 : 0;
         }
      }

      assertTrue(wet > 0 && high == wet, "over all the water, high: " + high + " of " + wet);
      assertEquals(0.0, r.x[0]);
      assertEquals(630.0, r.x[r.size() - 1]);
      assertEquals(120.0, r.z[r.size() - 1]);
      assertEquals(1, RoadBridge.of(r).size(), "one bridge");
      System.out.println("straight bridge: bent " + worst(curved) + " -> " + worst(r) + ", " + curved.size() + " -> " + r.size() + " points");
   }

   @Test
   void aStraightRoadsBridgeIsLeftAsItWas() {
      List<double[]> line = Smooth.of(List.of(new double[]{0.0, 10.0}, new double[]{630.0, 10.0}), RoadClass.TRADE);
      RoadLine a = Profile.of(line, RIVER, RoadClass.TRADE, Double.NaN, Double.NaN);
      RoadLine b = Profile.straight(line, RIVER, RoadClass.TRADE, Double.NaN, Double.NaN);
      assertEquals(a.size(), b.size());
      for (int i = 0; i < a.size(); i++) {
         assertEquals(a.x[i], b.x[i]);
         assertEquals(a.y[i], b.y[i]);
      }
   }
}
