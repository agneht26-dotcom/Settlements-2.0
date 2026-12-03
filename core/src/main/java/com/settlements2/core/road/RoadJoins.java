/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.List;

/**
 * LIST-41 1o.3 (the user: "here a big road splitting into smaller one, but the eleveation change needs a ramp or something":
 * a dirt lane leaving a stone road 2 or 3 blocks lower, a sandstone step between them): a road's heights are its own, graded
 * for its class over the land (Profile), so a lane or track that ends on a greater road met it at the land's height, not the
 * road's, which may stand on fill or in a cut. Where a road ends on another of its class or a greater (a T-junction, within
 * JOIN blocks of the other's line), its last stretch is graded onto the other road's height: its own profile and the rise or
 * fall to the other road spread evenly over RUN blocks (a quarter block a block or less, half blocks as slabs), in the road's
 * own surface. Never over a bridge or its ramps, never on the other road, and the roads' ends at settlements are untouched.
 */
public final class RoadJoins {
   /** A road's end this near the line of another joins it. */
   static final double JOIN = 3.0;
   /** A rise or fall of less than this (blocks) is left as it is. */
   static final double LEAST = 0.5;
   /** The grade runs this many blocks of the road for each block of rise or fall, at least MIN_RUN and at most MAX_RUN. */
   static final double PER_BLOCK = 4.0;
   static final double MIN_RUN = 8.0;
   static final double MAX_RUN = 32.0;
   /** Per-thread switch for the tests (on in the world; read as the roads are merged). */
   public static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);

   private RoadJoins() {
   }

   /** The lines with each T-junction end graded onto the road it ends on (new lines for those changed; the others as given). */
   public static List<RoadLine> grade(List<RoadLine> lines) {
      List<RoadLine> out = new ArrayList<>(lines);
      if (!ON.get()) {
         return out;
      }

      for (int i = 0; i < out.size(); i++) {
         RoadLine l = out.get(i);
         if (l.gate || l.size() < 6) {
            continue;
         }

         double[] y = null;
         for (int e = 0; e < 2; e++) {
            int end = e == 0 ? 0 : l.size() - 1;
            if (Profile.bridged(l.flag[end])) {
               continue;
            }

            double[] to = parent(lines, i, l.x[end], l.z[end]);
            if (to == null) {
               continue;
            }

            double[] now = y == null ? l.y : y;
            double dy = to[0] - now[end];
            if (Math.abs(dy) < LEAST) {
               continue;
            }

            double run = Math.max(MIN_RUN, Math.min(MAX_RUN, Math.ceil(Math.abs(dy) * PER_BLOCK)));
            if (y == null) {
               y = l.y.clone();
            }

            double walked = 0.0;
            int step = e == 0 ? 1 : -1;
            for (int k = end; k >= 0 && k < l.size(); k += step) {
               if (k != end) {
                  walked += Fast.hypot(l.x[k] - l.x[k - step], l.z[k] - l.z[k - step]);
               }

               if (walked >= run || Profile.bridged(l.flag[k])) {
                  break;
               }

               y[k] = Math.round((y[k] + dy * (1.0 - walked / run)) * 2.0) / 2.0;
            }
         }

         if (y != null) {
            out.set(i, new RoadLine(l.cls, l.x, l.z, y, l.ground, l.flag, l.gate));
         }
      }

      return out;
   }

   /**
    * The height of the road a road's end at x, z (line `self`) ends on: the greatest class of the other lines (not a gate
    * road's) with a segment within JOIN of it and the end not one of that line's own ends; the nearest of them. Null where
    * there is none, or the other road is on a bridge there.
    */
   private static double[] parent(List<RoadLine> lines, int self, double x, double z) {
      RoadLine mine = lines.get(self);
      double[] best = null;
      int rank = Integer.MAX_VALUE;
      for (int j = 0; j < lines.size(); j++) {
         RoadLine o = lines.get(j);
         if (j == self || o.gate || o.cls.ordinal() > mine.cls.ordinal() || o.size() < 2) {
            continue;
         }

         double[] n = o.nearest(x, z, JOIN);
         if (n == null) {
            continue;
         }

         int at = (int)n[1];
         // (Along its own line, not at its end: two pieces meeting end to end are one road, not a junction.)
         if (at < 2 || at > o.size() - 3 || Profile.bridged(o.flag[at])) {
            continue;
         }

         int c = o.cls.ordinal();
         if (c < rank || c == rank && n[0] < best[1]) {
            rank = c;
            best = new double[]{n[2], n[0]};
         }
      }

      return best;
   }
}
