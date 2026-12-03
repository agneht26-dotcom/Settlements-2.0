/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.List;

/**
 * A road that comes back past its own gate road cut there (the user's 2026-11-19 list, 1m.27, "royal roads not connecting
 * properly top the wall gates"; in the save a royal road started at a gate road's far end, 100 blocks out and 44 above the
 * gate on a hill, ran down and round a hairpin for 300 blocks and came back 30 blocks past the gate, crossing its own gate
 * road 40 blocks out, unpaved on the town's ground, while the gate stretch climbed the hill to its start): where a road's
 * line, after a detour more than DETOUR times the gate road it skips and SLACK, passes within TOUCH of that gate road on
 * dry ground and at the ground's level (no bridge or bank), outside the wall, it starts there instead, on the gate road;
 * GateStretch then paves the gate road from there to the gate. The last such place along it, so all of the loop goes.
 */
public final class GateCut {
   /** The line this near the gate road passes it. */
   static final double TOUCH = 6.0;
   /** At most this far above or below the ground there (not on a bridge or a bank). */
   static final double LEVEL = 1.0;
   /** The part cut off this many times longer than the gate road skipped, and SLACK more. */
   static final double DETOUR = 2.0;
   static final double SLACK = 20.0;
   /** Per-thread switch for tests (on in the world). */
   public static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);

   private GateCut() {
   }

   /** A route cut: its new points (the first on the gate road), and the index of the old route's first point kept. */
   public record Cut(List<double[]> route, int from) {
   }

   /**
    * The route (its line `line`) cut where it comes back past the gate road whose far end it starts at, or null (not
    * starting at one, or no such place). `gateRoads` each run from a gate outward; `walls` the town's outer walls.
    */
   public static Cut cut(List<double[]> route, RoadLine line, List<List<double[]>> gateRoads, List<List<double[]>> walls) {
      if (!ON.get() || route.size() < 2 || line == null || line.size() < 2) {
         return null;
      }

      double[] s = route.get(0);
      List<double[]> road = null;
      for (List<double[]> r : gateRoads) {
         double[] e = r.get(r.size() - 1);
         if (r.size() >= 2 && Fast.hypot(e[0] - s[0], e[1] - s[1]) <= GateStretch.JOIN) {
            road = r;
            break;
         }
      }

      if (road == null) {
         return null;
      }

      double total = 0.0;
      for (int i = 1; i < road.size(); i++) {
         total += Fast.hypot(road.get(i)[0] - road.get(i - 1)[0], road.get(i)[1] - road.get(i - 1)[1]);
      }

      double[] runAt = new double[line.size()];
      for (int i = 1; i < line.size(); i++) {
         runAt[i] = runAt[i - 1] + Fast.hypot(line.x[i] - line.x[i - 1], line.z[i] - line.z[i - 1]);
      }

      for (int i = line.size() - 1; i > 0; i--) {
         if (line.flag[i] != Profile.GROUND || Math.abs(line.y[i] - line.ground[i]) > LEVEL) {
            continue;
         }

         double[] p = GateStretch.onLine(line.x[i], line.z[i], road);
         if (p[2] > TOUCH || !GateStretch.clear(walls, p[0], p[1]) || runAt[i] <= DETOUR * (total - p[4]) + SLACK) {
            continue;
         }

         // (The route's point nearest the line's there, of those not much before it along the route: a loop may pass
         // the same place earlier.)
         int j = -1;
         double bd = Double.MAX_VALUE;
         double run = 0.0;
         for (int q = 0; q < route.size(); q++) {
            if (q > 0) {
               run += Fast.hypot(route.get(q)[0] - route.get(q - 1)[0], route.get(q)[1] - route.get(q - 1)[1]);
            }

            double d = Fast.hypot(route.get(q)[0] - line.x[i], route.get(q)[1] - line.z[i]);
            if (run >= runAt[i] - 30.0 && d < bd) {
               bd = d;
               j = q;
            }
         }

         if (j < 1 || j >= route.size() - 1) {
            return null;
         }

         List<double[]> out = new ArrayList<>();
         out.add(new double[]{p[0], p[1]});
         for (int q = j; q < route.size(); q++) {
            out.add(route.get(q));
         }

         return new Cut(out, j);
      }

      return null;
   }
}
