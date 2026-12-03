/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * WideWater after 1m.40 (bridges up to 256): an unbridged stretch of water longer than a bay's bank (Profile.BAY_SPAN) is
 * cut, the road ending on its shores; a bridged one of any length up to SPAN is kept; a bay's bank is kept.
 */
class WideWaterTest {
   /** A road along x from 0 to 399, water for x in [100, 100 + wide), its points over it `flag`. */
   static RoadLine line(int wide, byte flag) {
      int n = 400;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] g = new double[n];
      byte[] f = new byte[n];
      for (int i = 0; i < n; i++) {
         x[i] = i + 0.5;
         y[i] = 64.0;
         g[i] = 64.0;
         f[i] = i >= 100 && i < 100 + wide ? flag : Profile.GROUND;
      }

      return new RoadLine(RoadClass.TRADE, x, z, y, g, f);
   }

   static TerrainSource water(int wide) {
      return new TerrainSource() {
         public double height(double x, double z) {
            return 64.0;
         }

         public int seaLevel() {
            return 62;
         }

         public double waterSurface(double x, double z) {
            return x >= 100.0 && x < 100.0 + wide ? 63.0 : Double.NaN;
         }
      };
   }

   @Test
   void unbridgedWaterOverABaysBankIsCut() {
      assertEquals(2, WideWater.cut(List.of(line(100, Profile.GROUND)), water(100)).size(), "100 unbridged: cut");
      assertEquals(1, WideWater.cut(List.of(line(40, Profile.GROUND)), water(40)).size(), "a 40 bay's bank: kept");
      assertEquals(1, WideWater.cut(List.of(line(200, Profile.WATER)), water(200)).size(), "a 200 bridge: kept");
   }
}
