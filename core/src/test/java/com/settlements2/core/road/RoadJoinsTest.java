/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.3 (the user: "here a big road splitting into smaller one, but the eleveation change needs a ramp or something":
 * a dirt lane leaving a stone road 2 or 3 blocks lower, a sandstone step between them): where a lane or track branches from a
 * road at another height, the join is graded so it is walkable: the lane ends at the road's height, and rises at most a block
 * a block along it. On a made-up flat road and lane (the lane 3 blocks lower), and on the made-up worlds' merged roads.
 */
class RoadJoinsTest {
   /** The T-junction ends of the lines: {line, end} where a lesser road's end lies within JOIN of a greater road's line. */
   static List<double[]> joins(List<RoadLine> lines) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < lines.size(); i++) {
         RoadLine l = lines.get(i);
         if (l.gate || l.size() < 6) {
            continue;
         }

         for (int e = 0; e < 2; e++) {
            int end = e == 0 ? 0 : l.size() - 1;
            double best = Double.NaN;
            int rank = Integer.MAX_VALUE;
            for (int j = 0; j < lines.size(); j++) {
               RoadLine o = lines.get(j);
               if (j == i || o.gate || o.cls.ordinal() > l.cls.ordinal() || o.size() < 2) {
                  continue;
               }

               double[] n = o.nearest(l.x[end], l.z[end], RoadJoins.JOIN);
               if (n == null || (int)n[1] < 2 || (int)n[1] > o.size() - 3 || Profile.bridged(o.flag[(int)n[1]]) || Profile.bridged(l.flag[end])) {
                  continue;
               }

               if (o.cls.ordinal() < rank) {
                  rank = o.cls.ordinal();
                  best = n[2];
               }
            }

            if (!Double.isNaN(best)) {
               out.add(new double[]{i, end, best});
            }
         }
      }

      return out;
   }

   /** {junction ends, ends off the road's height by more than half a block, the greatest rise of a block along the lane's last 40 blocks}. */
   static double[] measure(List<RoadLine> lines) {
      double[] out = new double[3];
      for (double[] j : joins(lines)) {
         RoadLine l = lines.get((int)j[0]);
         int end = (int)j[1];
         out[0]++;
         out[1] += Math.abs(l.y[end] - j[2]) > 0.5 ? 1 : 0;
         int step = end == 0 ? 1 : -1;
         for (int k = end; k + step >= 0 && k + step < l.size() && Math.abs(k - end) < 40; k += step) {
            if (!Profile.bridged(l.flag[k]) && !Profile.bridged(l.flag[k + step])) {
               double run = Math.hypot(l.x[k + step] - l.x[k], l.z[k + step] - l.z[k]);
               out[2] = Math.max(out[2], run < 1e-6 ? 0.0 : Math.abs(l.y[k + step] - l.y[k]) / Math.max(1.0, run));
            }
         }
      }

      return out;
   }

   @Test
   void aLaneEndingOnAHigherRoadIsGradedOntoIt() {
      RoadLine road = RoadMergeTest.line(RoadClass.TRADE, 68.0, new double[][]{{0, 0}, {400, 0}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 65.0, new double[][]{{200, 300}, {200, 0}});
      List<RoadLine> raw = List.of(road, lane);
      double[] before;
      RoadJoins.ON.set(false);
      try {
         before = measure(RoadMerge.merge(raw, RoadMergeTest.FLAT).lines());
      } finally {
         RoadJoins.ON.set(true);
      }

      List<RoadLine> lines = RoadMerge.merge(raw, RoadMergeTest.FLAT).lines();
      double[] now = measure(lines);
      System.out.println("RoadJoinsTest: flat: ends " + now[0] + ", off the road's height " + now[1] + " (was " + before[1] + "), steepest " + now[2]);
      assertTrue(before[0] == 1.0 && before[1] == 1.0, "the lane met the road 3 blocks low before: " + before[0] + " ends, " + before[1] + " off");
      assertTrue(now[0] == 1.0 && now[1] == 0.0, "the lane ends at the road's height: " + now[1] + " of " + now[0] + " ends off");
      assertTrue(now[2] <= 1.0, "no step over a block along the lane: " + now[2]);
   }

   @Test
   void everyJoinOnTheMadeUpWorldsRisesAtMostABlockABlock() {
      double ends = 0.0;
      double off = 0.0;
      double wasOff = 0.0;
      double steepest = 0.0;
      for (long seed : new long[]{1, 2, 3, 4, 5, 6, 7, 8}) {
         RoadPlanTest.Result res = RoadPlanTest.plan(seed, 2048.0, 4);
         List<RoadLine> routed = new ArrayList<>();
         for (RoadPlan.Trunk t : res.plan().trunks) {
            if (t.line != null) {
               routed.add(t.line);
            }
         }

         RoadJoins.ON.set(false);
         try {
            wasOff += measure(RoadMerge.merge(routed, res.land()).lines())[1];
         } finally {
            RoadJoins.ON.set(true);
         }

         double[] m = measure(RoadMerge.merge(routed, res.land()).lines());
         ends += m[0];
         off += m[1];
         steepest = Math.max(steepest, m[2]);
      }

      System.out.println("RoadJoinsTest: made-up worlds: " + ends + " junction ends, " + off + " off their road's height (was " + wasOff + "), steepest rise a block " + steepest);
      assertTrue(ends > 10, "junction ends: " + ends);
      assertTrue(off == 0.0, off + " junction ends off their road's height (was " + wasOff + ")");
      assertTrue(steepest <= 1.0, "a rise of " + steepest + " a block along a lane's join");
   }
}
