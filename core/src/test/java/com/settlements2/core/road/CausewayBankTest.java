/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Style;
import org.junit.jupiter.api.Test;

/**
 * A road raised over flat land (a causeway: the user's 2026-11-19 list, 1m.8, "wierd transittion between 2 roads"; in the
 * save a royal road came down from a town on a hill on 14 blocks of fill with sheer stone faces both sides) stands on
 * banks sloping 1 in 1 to the land, not between upright stone walls: no kerb column more than KERB_STEP high where the
 * land falls away on both sides; a road along a slope keeps its low retaining wall (the user's RD-1 pick).
 */
class CausewayBankTest {
   static TerrainSource flat(double h) {
      return new TerrainSource() {
         public double height(double x, double z) {
            return h;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
   }

   static RoadLine raised(double y, double ground) {
      int n = 201;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] ys = new double[n];
      double[] g = new double[n];
      byte[] f = new byte[n];
      for (int i = 0; i < n; i++) {
         x[i] = i;
         ys[i] = y;
         g[i] = ground;
      }

      return new RoadLine(RoadClass.ROYAL, x, z, ys, g, f);
   }

   @Test
   void causewayBanksNotWalls() {
      TerrainSource land = flat(64.0);
      java.util.List<RoadLine> lines = java.util.List.of(raised(76.0, 64.0));
      RoadChunk.Land ground = RoadChunkTest.land(land);
      RoadChunk.Climates climates = (x, z) -> Style.Climate.TEMPERATE;
      int walls = 0;
      int banks = 0;
      int lowest = Integer.MAX_VALUE;
      for (int z = -40; z <= 40; z++) {
         RoadChunk.Column c = RoadChunk.column(lines, 100, z, ground, climates, land);
         if (c == null) {
            continue;
         }

         if (c.kind() == RoadChunk.KERB && c.y() - c.from() >= RoadChunk.KERB_STEP) {
            walls++;
         }

         if (c.kind() == RoadChunk.BANK) {
            banks++;
            lowest = Math.min(lowest, c.y());
         }
      }

      System.out.println("CausewayBankTest: " + walls + " stone faces, " + banks + " bank columns, lowest bank top " + lowest);
      assertTrue(walls == 0, "stone faces on a causeway: " + walls);
      assertTrue(banks >= 20 && lowest <= 66, "banks down to the land: " + banks + ", lowest " + lowest);
   }
}
