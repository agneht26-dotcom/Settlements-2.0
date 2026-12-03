/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.15 and 1o.17 (the user: "road un-necesorily splits and rejoins, fix that", "the village is on the rightside, but
 * the road split from the left side, needing to cross, fix that": in the user's world a village's lane ran 130 blocks along
 * the royal road it joins, crossed it and joined it 700 blocks from the village): a lane that joins a road at a junction
 * leaves it where it needs to turn off. On the made-up worlds: no lane runs beside its parent road (within RoadMerge.CLOSE
 * and a couple of blocks) for more than RoadMerge.TOGETHER blocks, past the first stretch by its junction, and no lane
 * crosses its parent road but at its junction.
 */
class LaneParentTest {
   /** The first stretch (blocks along the lane from its junction) that may run beside or across the parent: the junction's own bend. */
   static final double APPROACH = 24.0;
   static final double BESIDE = RoadMerge.CLOSE + 2.0;

   /**
    * {lanes looked at, points beside a greater road, the most points of one lane, crossings, lanes crossing}: over the roads as built
    * (merged: a stretch running within RoadMerge.CLOSE of its road for TOGETHER blocks is already one road with it), each lane
    * line's points beside another line of its class or a greater one, off the first APPROACH blocks from either end.
    */
   static int[] measure(long seed) {
      RoadPlanTest.Result res = RoadPlanTest.plan(seed, 2048.0, 4);
      List<RoadLine> routed = new java.util.ArrayList<>();
      for (RoadPlan.Trunk t : res.plan().trunks) {
         if (t.line != null) {
            routed.add(t.line);
         }
      }

      List<RoadLine> lines = RoadMerge.merge(routed, res.land()).lines();
      int[] out = new int[5];
      for (int li = 0; li < lines.size(); li++) {
         RoadLine lane = lines.get(li);
         if (lane.cls != RoadClass.LANE || lane.size() < 3) {
            continue;
         }

         out[0]++;
         int beside = 0;
         int crossings = 0;
         double[] along = new double[lane.size()];
         for (int i = 1; i < lane.size(); i++) {
            along[i] = along[i - 1] + Math.hypot(lane.x[i] - lane.x[i - 1], lane.z[i] - lane.z[i - 1]);
         }

         double total = along[lane.size() - 1];
         for (int i = 0; i < lane.size(); i++) {
            if (along[i] <= APPROACH || total - along[i] <= APPROACH) {
               continue;
            }

            boolean near = false;
            boolean cross = false;
            for (int pj = 0; pj < lines.size(); pj++) {
               RoadLine parent = lines.get(pj);
               if (pj == li || parent.gate || parent.cls.ordinal() > RoadClass.LANE.ordinal()) {
                  continue;
               }

               near |= parent.nearest(lane.x[i], lane.z[i], BESIDE) != null;
               cross |= i > 0 && crosses(parent, lane.x[i - 1], lane.z[i - 1], lane.x[i], lane.z[i]);
            }

            beside += near ? 1 : 0;
            crossings += cross ? 1 : 0;
         }

         out[1] += beside;
         out[2] = Math.max(out[2], beside);
         out[3] += crossings;
         out[4] += crossings > 0 ? 1 : 0;
      }

      return out;
   }

   /** Whether the segment (ax, az)-(bx, bz) crosses a segment of the line. */
   static boolean crosses(RoadLine l, double ax, double az, double bx, double bz) {
      double r = Math.hypot(bx - ax, bz - az) + 2.0;
      for (int i = 1; i < l.size(); i++) {
         if (Math.abs(l.x[i] - ax) > r + 2.0 && Math.abs(l.x[i - 1] - ax) > r + 2.0 || Math.abs(l.z[i] - az) > r + 2.0 && Math.abs(l.z[i - 1] - az) > r + 2.0) {
            continue;
         }

         double d1 = side(ax, az, bx, bz, l.x[i - 1], l.z[i - 1]);
         double d2 = side(ax, az, bx, bz, l.x[i], l.z[i]);
         double d3 = side(l.x[i - 1], l.z[i - 1], l.x[i], l.z[i], ax, az);
         double d4 = side(l.x[i - 1], l.z[i - 1], l.x[i], l.z[i], bx, bz);
         if (d1 * d2 < 0.0 && d3 * d4 < 0.0) {
            return true;
         }
      }

      return false;
   }

   private static double side(double ax, double az, double bx, double bz, double px, double pz) {
      return (bx - ax) * (pz - az) - (bz - az) * (px - ax);
   }

   @Test
   void lanesLeaveTheirRoadWhereTheyTurnOff() {
      int worst = 0;
      int lanes = 0;
      int crossing = 0;
      StringBuilder log = new StringBuilder();
      for (long seed : new long[]{1, 2, 3, 4, 5, 6, 7, 8}) {
         RoadPlan.JOIN_NEAR.set(false);
         int[] was;
         try {
            was = measure(seed);
         } finally {
            RoadPlan.JOIN_NEAR.set(true);
         }

         int[] now = measure(seed);
         log.append("seed ").append(seed).append(": lanes ").append(now[0]).append(", points beside the parent ").append(now[1]).append(" (was ")
            .append(was[1]).append("), the most of one lane ").append(now[2]).append(" (was ").append(was[2]).append("), lanes crossing the parent ").append(now[4])
            .append(" (was ").append(was[4]).append(")\n");
         lanes += now[0];
         worst = Math.max(worst, now[2]);
         crossing += now[4];
      }

      System.out.println("LaneParentTest:\n" + log);
      assertTrue(lanes > 10, "lanes joining roads: " + lanes);
      assertTrue(worst <= RoadMerge.TOGETHER, "a lane runs " + worst + " blocks beside its parent road\n" + log);
      assertTrue(crossing == 0, crossing + " lanes cross their parent road\n" + log);
   }
}
