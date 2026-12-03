/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Style;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1m.78 (the user's screenshot of 2026-11-20 at -197669, 544840: "there should be blending or dithering when the road
 * biome changes"; their pick of 2026-11-23, C, docs/picks/road-blend-2026-11-23.json): where a road's climate changes its
 * paving is dithered over about 24 blocks, each block's climate read up to RoadChunk.BLEND off it, not cut in a line.
 */
class RoadClimateBlendTest {
   private static final RoadChunk.Land FLAT = new RoadChunk.Land() {
      @Override
      public int ground(int px, int pz) {
         return 70;
      }

      @Override
      public boolean water(int px, int pz) {
         return false;
      }
   };

   private static final Set<RoadChunk.Top> HOT = Set.of(RoadChunk.Top.SANDSTONE, RoadChunk.Top.BIRCH_PLANKS, RoadChunk.Top.SMOOTH_SANDSTONE);

   @Test
   void pavingDitheredWhereTheClimateChanges() {
      int n = 800;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] g = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = 1000.5 + (i - n / 2.0);
         z[i] = 1000.5;
         y[i] = 70.0;
         g[i] = 70.0;
      }

      List<RoadLine> lines = List.of(new RoadLine(RoadClass.ROYAL, x, z, y, g, new byte[n]));
      // (Temperate west of x 1000, hot from it.)
      RoadChunk.Climates climates = (px, pz) -> px < 1000 ? Style.Climate.TEMPERATE : Style.Climate.HOT;
      int[] hot = new int[121];
      int[] all = new int[121];
      for (int px = 940; px <= 1060; px++) {
         for (int pz = 998; pz <= 1002; pz++) {
            RoadChunk.Column c = RoadChunk.column(lines, px, pz, FLAT, climates, null);
            if (c != null && c.kind() == RoadChunk.PAVED) {
               all[px - 940]++;
               hot[px - 940] += HOT.contains(c.top()) ? 1 : 0;
            }
         }
      }

      int westHot = 0;
      int eastTemperate = 0;
      int nearWestHot = 0;
      int nearEastTemperate = 0;
      StringBuilder row = new StringBuilder();
      for (int i = 0; i < 121; i++) {
         int px = 940 + i;
         int off = px - 1000;
         row.append(all[i] == 0 ? ' ' : hot[i] == 0 ? 't' : hot[i] == all[i] ? 'h' : 'm');
         if (off < -RoadChunk.BLEND) {
            westHot += hot[i];
         } else if (off >= RoadChunk.BLEND) {
            eastTemperate += all[i] - hot[i];
         } else if (off < 0) {
            nearWestHot += hot[i];
         } else {
            nearEastTemperate += all[i] - hot[i];
         }
      }

      System.out.println("RoadClimateBlendTest (x 940..1060; t temperate, h hot, m both): [" + row + "]; hot blocks in the 12 west of the change "
         + nearWestHot + ", temperate in the 12 east " + nearEastTemperate);
      assertTrue(westHot == 0 && eastTemperate == 0, "pure paving beyond BLEND either side: west hot " + westHot + ", east temperate " + eastTemperate);
      assertTrue(nearWestHot >= 5 && nearEastTemperate >= 5, "both pavings mixed either side of the change: " + nearWestHot + ", " + nearEastTemperate);
   }
}
