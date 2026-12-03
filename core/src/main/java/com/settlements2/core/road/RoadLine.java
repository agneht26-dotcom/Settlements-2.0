/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 *
 * In place of TongDaWay's CurveRoute geometry (hello_luckyhuang, GPL-3.0): S2's own, no NBT or BlockPos, a grid index
 * over the segments instead of rebuilding the curve and scanning every column (docs/ROADS.md §11.3).
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A planned road: its points a block apart with their heights (half blocks), the land under each and what each is
 * (Profile's GROUND, BRIDGE or WATER), and an index over its segments so a chunk finds the stretch crossing it at once.
 */
public final class RoadLine {
   /** Index cells this many blocks across. */
   static final int CELL = 16;

   public final RoadClass cls;
   public final double[] x;
   public final double[] z;
   public final double[] y;
   public final double[] ground;
   public final byte[] flag;
   /**
    * A town's gate road paved as the road joining it (GateStretch, the 36th list's 1h.37): built, but no road of its
    * own (no inns, camps, lamps, milestones, signs or boards along it), and on the town's ground it only re-tops.
    */
   public final boolean gate;
   private final Map<Long, List<Integer>> index = new HashMap<>();
   /** Its bridges, worked out once when first asked for (RoadBridge.of: from the line alone). */
   private volatile List<RoadBridge> bridges;

   public RoadLine(RoadClass cls, double[] x, double[] z, double[] y, double[] ground, byte[] flag) {
      this(cls, x, z, y, ground, flag, false);
   }

   public RoadLine(RoadClass cls, double[] x, double[] z, double[] y, double[] ground, byte[] flag, boolean gate) {
      this.gate = gate;
      this.cls = cls;
      this.x = x;
      this.z = z;
      this.y = y;
      this.ground = ground;
      this.flag = flag;
      for (int i = 1; i < x.length; i++) {
         int ax = Math.floorDiv((int)Math.floor(Math.min(x[i - 1], x[i])), CELL);
         int bx = Math.floorDiv((int)Math.floor(Math.max(x[i - 1], x[i])), CELL);
         int az = Math.floorDiv((int)Math.floor(Math.min(z[i - 1], z[i])), CELL);
         int bz = Math.floorDiv((int)Math.floor(Math.max(z[i - 1], z[i])), CELL);
         for (int cx = ax; cx <= bx; cx++) {
            for (int cz = az; cz <= bz; cz++) {
               this.index.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(i);
            }
         }
      }
   }

   private static long key(int cx, int cz) {
      return (long)cx << 32 | cz & 0xFFFFFFFFL;
   }

   public int size() {
      return this.x.length;
   }

   /** Its bridges (step 6b), in order along it. */
   public List<RoadBridge> bridges() {
      List<RoadBridge> b = this.bridges;
      if (b == null) {
         b = List.copyOf(RoadBridge.of(this));
         this.bridges = b;
      }

      return b;
   }

   /** Its length in blocks. */
   public double length() {
      double l = 0.0;
      for (int i = 1; i < this.x.length; i++) {
         l += Fast.hypot(this.x[i] - this.x[i - 1], this.z[i] - this.z[i - 1]);
      }

      return l;
   }

   /** The segments (by their end's index) within r of the box [minX, maxX] x [minZ, maxZ]. */
   public List<Integer> segments(double minX, double minZ, double maxX, double maxZ, double r) {
      List<Integer> out = new ArrayList<>();
      java.util.Set<Integer> seen = new java.util.HashSet<>();
      for (int cx = Math.floorDiv((int)Math.floor(minX - r), CELL); cx <= Math.floorDiv((int)Math.floor(maxX + r), CELL); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(minZ - r), CELL); cz <= Math.floorDiv((int)Math.floor(maxZ + r), CELL); cz++) {
            List<Integer> in = this.index.get(key(cx, cz));
            if (in != null) {
               for (int i : in) {
                  if (seen.add(i)) {
                     out.add(i);
                  }
               }
            }
         }
      }

      return out;
   }

   /**
    * {distance, index of the nearer end of the nearest segment, the road's height there, x and z of the nearest point on
    * the line} for a point, within r; null beyond.
    */
   public double[] nearest(double px, double pz, double r) {
      if (this.x.length == 1) {
         // (A road of one point, no segments: two settlements' lands meet where it would run, RoadPlan.)
         double d = Fast.hypot(this.x[0] - px, this.z[0] - pz);
         return d <= r ? new double[]{d, 0, this.y[0], this.x[0], this.z[0]} : null;
      }

      double best = Double.MAX_VALUE;
      double[] out = null;
      for (int i : this.segments(px, pz, px, pz, r)) {
         double ax = this.x[i - 1];
         double az = this.z[i - 1];
         double dx = this.x[i] - ax;
         double dz = this.z[i] - az;
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (pz - az) * dz) / l2));
         double d = Fast.hypot(ax + t * dx - px, az + t * dz - pz);
         if (d < best && d <= r) {
            best = d;
            out = new double[]{d, t < 0.5 ? i - 1 : i, this.y[i - 1] + (this.y[i] - this.y[i - 1]) * t, ax + t * dx, az + t * dz};
         }
      }

      return out;
   }

   /** Most rise over any `span` blocks along it (bridges included), for the tests. */
   public double steepest(int span) {
      double worst = 0.0;
      for (int i = span; i < this.y.length; i++) {
         worst = Math.max(worst, Math.abs(this.y[i] - this.y[i - span]) / span);
      }

      return worst;
   }
}
