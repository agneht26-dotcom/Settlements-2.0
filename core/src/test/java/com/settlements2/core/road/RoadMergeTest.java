/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Roads step 4d (docs/ROADS.md §11.12): a lane that runs beside a trade road for 200 blocks is not built there and bends
 * into the trade road where it comes up to it and where it leaves; a road crossing at a right angle, and a lane beside it
 * 20 blocks higher, are left as they are; the same roads always merge the same. On flat land at 64.
 */
class RoadMergeTest {
   static final TerrainSource FLAT = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 64.0;
      }

      @Override
      public int seaLevel() {
         return 62;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   @Test
   void sideBySideRoadsBecomeOne() {
      RoadLine trade = line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {400, 0}});
      RoadLine lane = line(RoadClass.LANE, 64.0, new double[][]{{0, 60}, {100, 6}, {300, 6}, {400, 60}});
      RoadLine across = line(RoadClass.LANE, 64.0, new double[][]{{200, -100}, {200, 100}});
      RoadLine high = line(RoadClass.TRACK, 84.0, new double[][]{{150, -80}, {150, -5}, {260, -5}, {260, -80}});
      List<RoadLine> roads = List.of(lane, trade, across, high);
      RoadMerge.Result r = RoadMerge.merge(roads, FLAT);

      assertEquals(1, r.stretches(), "one stretch merged");
      assertEquals(2, r.bends(), "a bend in and a bend out");
      assertTrue(r.cut() > 150.0 && r.cut() < 230.0, "the stretch beside the trade road cut: " + r.cut());
      assertTrue(r.lines().contains(trade) && r.lines().contains(across) && r.lines().contains(high), "the others as they were");
      assertSame(trade, r.lines().get(r.lines().indexOf(trade)));

      // No lane is built beside the trade road along the stretch (the bends are at its ends).
      int beside = 0;
      List<RoadLine> bends = r.lines().subList(r.lines().size() - r.bends(), r.lines().size());
      for (RoadLine l : r.lines()) {
         if (l == trade || l == across || l == high || bends.contains(l)) {
            continue;
         }

         for (int i = 0; i < l.size(); i++) {
            beside += l.x[i] > 130 && l.x[i] < 270 && Math.abs(l.z[i]) < RoadMerge.CLOSE ? 1 : 0;
         }
      }

      assertEquals(0, beside, "lane points beside the trade road");
      // Each bend starts at the end of a kept piece of the lane and ends on the trade road's middle (within the overlap).
      for (RoadLine b : bends) {
         assertEquals(RoadClass.LANE, b.cls);
         double[] start = {b.x[0], b.z[0]};
         boolean onPiece = false;
         for (RoadLine l : r.lines()) {
            if (l.cls == RoadClass.LANE && l != across && !bends.contains(l)) {
               onPiece |= Math.hypot(l.x[0] - start[0], l.z[0] - start[1]) < 1e-9 || Math.hypot(l.x[l.size() - 1] - start[0], l.z[l.size() - 1] - start[1]) < 1e-9;
            }
         }

         assertTrue(onPiece, "the bend starts at a kept piece's end: " + start[0] + ", " + start[1]);
         assertTrue(Math.abs(b.z[b.size() - 1]) <= RoadMerge.OVERLAP + 0.5, "the bend ends on the trade road: " + b.z[b.size() - 1]);
         assertTrue(b.length() < 30.0, "a short bend: " + b.length());
      }

      // The same again.
      RoadMerge.Result again = RoadMerge.merge(roads, FLAT);
      assertEquals(r.lines().size(), again.lines().size());
      for (int k = 0; k < r.lines().size(); k++) {
         assertEquals(r.lines().get(k).size(), again.lines().get(k).size());
         assertEquals(r.lines().get(k).x[0], again.lines().get(k).x[0], 0.0);
      }
   }

   /**
    * A lane that strays 15 off the trade road for about 40 blocks between two stretches beside it is cut along the whole
    * (one stretch, a bend in and a bend out, no loop left beside the trade road); one that strays 45 off is left between
    * two stretches (two of them, four bends).
    */
   @Test
   void aShortStrayIsCutWithTheStretches() {
      RoadLine trade = line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {600, 0}});
      RoadLine near = line(RoadClass.LANE, 64.0, new double[][]{{0, 60}, {100, 6}, {200, 6}, {215, 15}, {245, 15}, {260, 6}, {400, 6}, {500, 60}});
      RoadMerge.Result r = RoadMerge.merge(List.of(trade, near), FLAT);
      assertEquals(1, r.stretches(), "the stray cut with the stretches");
      assertEquals(2, r.bends(), "a bend in and a bend out");
      RoadLine far = line(RoadClass.LANE, 64.0, new double[][]{{0, 60}, {100, 6}, {200, 6}, {225, 45}, {245, 45}, {270, 6}, {400, 6}, {500, 60}});
      RoadMerge.Result f = RoadMerge.merge(List.of(trade, far), FLAT);
      assertEquals(2, f.stretches(), "a far stray left between two stretches");
      assertEquals(4, f.bends(), "two bends each");
   }

   /** A river 21 blocks across (x 190 to 210, its surface at 62) in flat land at 64. */
   static final TerrainSource RIVER = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return x >= 190.0 && x <= 210.0 ? 58.0 : 64.0;
      }

      @Override
      public int seaLevel() {
         return 62;
      }

      @Override
      public double waterSurface(double x, double z) {
         return x >= 190.0 && x <= 210.0 ? 62.0 : Double.NaN;
      }
   };

   /**
    * LIST-40 1n.4 (the user's screenshot of 2026-11-26, "fix overlapping bridges, they shouldnt overlap"): a lane coming
    * down the bank 6 blocks beside a trade road crossed the river on a bridge of its own, its deck against the trade road's
    * (the lane's bridge had no partner, so the stretches beside the trade road stopped at each ramp). Now it crosses on the
    * trade road's bridge: one bridge, the lane cut from the ground before the bridge to the ground after, its bends on dry
    * ground off the ramps, no kept piece ending on a bridge; the same where the lane parts from the trade road right after
    * the far bank. Off (SHARE_BRIDGES), the two bridges as before.
    */
   @Test
   void bridgesSideBySideBecomeOne() {
      RoadLine trade = bridged(line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {400, 0}}), 174, 226);
      for (double[][] corners : new double[][][]{{{0, 60}, {120, 6}, {280, 6}, {400, 60}}, {{0, 60}, {120, 6}, {232, 6}, {300, 90}}}) {
         RoadLine lane = bridged(line(RoadClass.LANE, 64.0, corners), 176, 224);
         List<RoadLine> roads = List.of(lane, trade);
         RoadMerge.SHARE_BRIDGES.set(false);
         RoadMerge.Result before;
         try {
            before = RoadMerge.merge(roads, RIVER);
         } finally {
            RoadMerge.SHARE_BRIDGES.remove();
         }

         RoadMerge.Result r = RoadMerge.merge(roads, RIVER);
         assertEquals(2, bridges(before.lines()), "two bridges as before");
         assertEquals(1, bridges(r.lines()), "one bridge");
         assertEquals(1, r.shared(), "the lane's bridge shared");
         assertEquals(1, r.stretches(), "one stretch round the bridge");
         assertEquals(2, r.bends(), "a bend in and a bend out");
         List<RoadLine> bends = r.lines().subList(r.lines().size() - r.bends(), r.lines().size());
         for (RoadLine l : r.lines()) {
            assertTrue(!Profile.bridged(l.flag[0]) && !Profile.bridged(l.flag[l.size() - 1]), "a line ending on a bridge: " + l.x[0] + " to " + l.x[l.size() - 1]);
            if (bends.contains(l)) {
               for (int i = 0; i < l.size(); i++) {
                  assertTrue(!RIVER.water(l.x[i], l.z[i]), "a bend over the water at " + l.x[i]);
                  assertTrue(l.x[i] < 174 - RoadMerge.OVERLAP || l.x[i] > 226 + RoadMerge.OVERLAP, "a bend on the trade road's ramp at " + l.x[i]);
               }

               assertTrue(l.length() < 30.0, "a short bend: " + l.length());
            }
         }
      }
   }

   /** The roads' bridges in all. */
   private static int bridges(List<RoadLine> lines) {
      int n = 0;
      for (RoadLine l : lines) {
         n += l.bridges().size();
      }

      return n;
   }

   /**
    * The line's points from x = a to b made a bridge as Profile makes them over RIVER: over the water WATER, its deck at
    * 70, its ground the surface and a block; the ramps BRIDGE, rising from the land to the deck.
    */
   private static RoadLine bridged(RoadLine l, double a, double b) {
      for (int i = 0; i < l.size(); i++) {
         double x = l.x[i];
         if (x < a || x > b) {
            continue;
         }

         boolean wet = RIVER.water(x, l.z[i]);
         l.flag[i] = wet ? Profile.WATER : Profile.BRIDGE;
         l.ground[i] = wet ? 63.0 : 64.0;
         l.y[i] = wet ? 70.0 : 64.0 + 6.0 * Math.min(1.0, Math.min(x - a, b - x) / (190.0 - a));
      }

      return l;
   }

   /** A road through the corners, its points a block apart, all at one height. */
   static RoadLine line(RoadClass cls, double y, double[][] corners) {
      List<double[]> pts = new ArrayList<>();
      pts.add(corners[0]);
      for (int c = 1; c < corners.length; c++) {
         double[] a = corners[c - 1];
         double[] b = corners[c];
         int n = (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]));
         for (int k = 1; k <= n; k++) {
            pts.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
         }
      }

      int size = pts.size();
      double[] x = new double[size];
      double[] z = new double[size];
      double[] ys = new double[size];
      double[] ground = new double[size];
      byte[] flag = new byte[size];
      for (int i = 0; i < size; i++) {
         x[i] = pts.get(i)[0];
         z[i] = pts.get(i)[1];
         ys[i] = y;
         ground[i] = 64.0;
      }

      return new RoadLine(cls, x, z, ys, ground, flag);
   }
}
