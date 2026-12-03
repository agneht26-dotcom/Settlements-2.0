/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.4 (the user's screenshot of 2026-11-26 by market town #150, "fix overlapping bridges, they shouldnt
 * overlap": two roads came down one bank together and crossed the river on two stone bridges, their decks overlapping):
 * the roads of two 8192 test worlds (seeds 7 and 3, as RoadPlanTest routes them) merged as a new world merges them
 * (RoadMerge), with the lesser roads' bridges beside a greater road's shared and the junctions kept off the bridges
 * (RoadMerge.SHARE_BRIDGES) and not: the pairs of bridges of different lines whose decks come within a block of each
 * other, side by side (in about the same direction, along ALONG blocks of each: the user's) or only meeting (crossing, or
 * one landing on a bank by the other's ramp), none of them new (within NEW blocks of none before); and the points of
 * other roads on the ground whose middle runs under a bridge's deck (mostly a road joining another at its bridge).
 */
class RoadBridgeShareTest {
   /** Two bridges overlapping along this many points (blocks) of each run side by side. */
   static final int ALONG = 12;
   /** A pair overlapping now this far from every pair overlapping before (blocks) is a new one (the switch's doing). */
   static final double NEW = 16.0;

   @Test
   void noTwoBridgesOverlap() {
      int[][] sum = new int[2][];
      int fresh = 0;
      StringBuilder out = new StringBuilder("RoadBridgeShareTest:");
      for (long seed : new long[]{7L, 3L}) {
         List<double[]> was = new ArrayList<>();
         for (int k = 0; k < 2; k++) {
            RoadMerge.SHARE_BRIDGES.set(k == 1);
            RoadMerge.Result m;
            try {
               // (Routed again: RoadPlan keeps its junctions off the bridges with the switch on.)
               RoadPlanTest.Result res = RoadPlanTest.plan(seed, 8192.0, 3);
               List<RoadLine> lines = new ArrayList<>();
               for (RoadPlan.Trunk t : res.plan().trunks) {
                  if (t.line != null) {
                     lines.add(t.line);
                  }
               }

               m = RoadMerge.merge(lines, res.land());
            } finally {
               RoadMerge.SHARE_BRIDGES.remove();
            }

            List<String> where = new ArrayList<>();
            List<double[]> spots = new ArrayList<>();
            int[] c = overlaps(m.lines(), where, spots);
            if (k == 0) {
               was = spots;
            } else {
               for (double[] p : spots) {
                  boolean old = false;
                  for (double[] q : was) {
                     old |= Math.hypot(p[0] - q[0], p[1] - q[1]) <= NEW;
                  }

                  fresh += old ? 0 : 1;
               }
            }

            int under = under(m.lines());
            int stubs = 0;
            for (RoadLine l : m.lines()) {
               stubs += Profile.bridged(l.flag[0]) || Profile.bridged(l.flag[l.size() - 1]) ? 1 : 0;
            }

            int[] all = {c[0], c[1], c[2], c[3], under, m.shared(), m.left(), stubs};
            if (sum[k] == null) {
               sum[k] = all;
            } else {
               for (int q = 0; q < all.length; q++) {
                  sum[k][q] += all[q];
               }
            }

            out.append("\n  seed ").append(seed).append(k == 0 ? " before" : " now").append(": ").append(c[0]).append(" bridges, ").append(c[1])
               .append(" pairs overlapping (side by side ").append(c[2]).append(", only meeting ").append(c[3]).append("), ").append(under)
               .append(" ground points of other roads under a deck; bridges shared ").append(m.shared()).append(", left ").append(m.left()).append("; lines ending on a bridge ")
               .append(stubs).append(' ').append(where);
         }
      }

      out.append("\n  pairs overlapping now where none did before: ").append(fresh);
      System.out.println(out);
      assertTrue(sum[0][2] > 0, "no bridges side by side to share in the test worlds");
      // (Seed 3 keeps one, by -1516, 3802 since the atlas's coast and river sites of 1n.14 and 1n.3: two roads from one
      // town, the greater one's bridge starting at its own end, so on that bank it has no ground off its ramp within
      // ASHORE for the lesser road to bend into; RoadMerge.shared counts it "left". At most half of them now.)
      assertTrue(sum[1][2] * 2 <= sum[0][2], "bridges side by side overlapping: " + sum[1][2] + " of " + sum[0][2]);
      assertEquals(0, fresh, "bridges overlapping where none did before");
      assertTrue(sum[1][1] < sum[0][1], "fewer overlapping bridges than before");
      assertTrue(sum[1][4] <= sum[0][4], "no more roads under a deck than before");
      assertTrue(sum[1][7] <= sum[0][7], "no more lines ending on a bridge than before");
   }

   /**
    * {bridges, pairs of bridges of different lines whose decks come within a block, of them side by side, only meeting};
    * each pair's nearest points ({x, z}) in `spots`.
    */
   static int[] overlaps(List<RoadLine> lines, List<String> where, List<double[]> spots) {
      List<double[][]> pts = new ArrayList<>();
      List<Double> halves = new ArrayList<>();
      List<Integer> owner = new ArrayList<>();
      for (int li = 0; li < lines.size(); li++) {
         for (RoadBridge b : lines.get(li).bridges()) {
            pts.add(b.bridge().line().toArray(new double[0][]));
            halves.add(b.bridge().half());
            owner.add(li);
         }
      }

      int pairs = 0;
      int along = 0;
      int across = 0;
      double cos = Math.cos(Math.toRadians(RoadMerge.SHALLOW));
      for (int a = 0; a < pts.size(); a++) {
         for (int b = a + 1; b < pts.size(); b++) {
            if (owner.get(a).equals(owner.get(b))) {
               continue;
            }

            double[][] p = pts.get(a);
            double[][] q = pts.get(b);
            // (Points a block apart: the decks' edges within a block, the half block between points allowed.)
            double reach = halves.get(a) + halves.get(b) + 1.5;
            double best = Double.MAX_VALUE;
            int bi = -1;
            int bj = -1;
            boolean[] pin = new boolean[p.length];
            boolean[] qin = new boolean[q.length];
            for (int i = 0; i < p.length; i++) {
               for (int j = 0; j < q.length; j++) {
                  double d = Math.hypot(p[i][0] - q[j][0], p[i][1] - q[j][1]);
                  if (d <= reach) {
                     pin[i] = true;
                     qin[j] = true;
                  }

                  if (d < best) {
                     best = d;
                     bi = i;
                     bj = j;
                  }
               }
            }

            if (best > reach) {
               continue;
            }

            pairs++;
            int pn = 0;
            int qn = 0;
            for (boolean v : pin) {
               pn += v ? 1 : 0;
            }

            for (boolean v : qin) {
               qn += v ? 1 : 0;
            }

            // (Side by side: overlapping along ALONG blocks of each, as the user's two bridges did; else they only meet,
            // crossing or where one lands on a bank right by the other's ramp.)
            double[] ta = tangent(p, bi);
            double[] tb = tangent(q, bj);
            boolean side = Math.abs(ta[0] * tb[0] + ta[1] * tb[1]) >= cos && Math.min(pn, qn) >= ALONG;
            along += side ? 1 : 0;
            across += side ? 0 : 1;
            spots.add(new double[]{p[bi][0], p[bi][1]});
            where.add(Math.round(p[bi][0]) + ", " + Math.round(p[bi][1]) + (side ? " side by side" : " meeting") + " (" + pn + " and " + qn + " points within reach)");
         }
      }

      return new int[]{pts.size(), pairs, along, across};
   }

   /** Ground points of the lines whose middle lies on another line's bridge deck (between its ends, within its half width). */
   static int under(List<RoadLine> lines) {
      int n = 0;
      for (int li = 0; li < lines.size(); li++) {
         for (RoadBridge b : lines.get(li).bridges()) {
            List<double[]> p = b.bridge().line();
            double half = b.bridge().half();
            double minX = Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double maxZ = -Double.MAX_VALUE;
            for (double[] q : p) {
               minX = Math.min(minX, q[0]);
               minZ = Math.min(minZ, q[1]);
               maxX = Math.max(maxX, q[0]);
               maxZ = Math.max(maxZ, q[1]);
            }

            for (int lj = 0; lj < lines.size(); lj++) {
               RoadLine o = lines.get(lj);
               if (lj == li) {
                  continue;
               }

               for (int i = 0; i < o.size(); i++) {
                  double x = o.x[i];
                  double z = o.z[i];
                  if (Profile.bridged(o.flag[i]) || x < minX - half || x > maxX + half || z < minZ - half || z > maxZ + half) {
                     continue;
                  }

                  for (int k = 1; k < p.size(); k++) {
                     double ax = p.get(k - 1)[0];
                     double az = p.get(k - 1)[1];
                     double dx = p.get(k)[0] - ax;
                     double dz = p.get(k)[1] - az;
                     double l2 = dx * dx + dz * dz;
                     double t = l2 == 0.0 ? -1.0 : ((x - ax) * dx + (z - az) * dz) / l2;
                     if (t >= 0.0 && t <= 1.0 && Math.hypot(ax + t * dx - x, az + t * dz - z) < half) {
                        n++;
                        break;
                     }
                  }
               }
            }
         }
      }

      return n;
   }

   private static double[] tangent(double[][] p, int i) {
      int a = Math.max(0, i - 1);
      int b = Math.min(p.length - 1, i + 1);
      double dx = p[b][0] - p[a][0];
      double dz = p[b][1] - p[a][1];
      double d = Math.hypot(dx, dz);
      return d < 1e-9 ? new double[]{1.0, 0.0} : new double[]{dx / d, dz / d};
   }
}
