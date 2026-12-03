/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import java.util.ArrayList;
import java.util.List;

/**
 * The 36th list's 1h.17, 1h.20, 1h.21 and 1h.22 (the user's answer, docs/picks/list36-doubts-2026-11-12.json: "By road
 * class: royal roads hedges both sides; trade roads hedges and fences by turns; villages' lanes fences now and then;
 * pillagers' tracks fences now and then with an ominous banner on some; hamlets' tracks none"): what stands along each side
 * of a road, just past its verge. The edge is the first cells out from the road whose neighbour toward it lies inside the
 * verge, so a fence or a hedge runs joined block to block on a slanting road too. Laid out in runs of RUN points along the
 * road: a royal road's hedges unbroken, a trade road's a hedge run then a fence run, a lane's and a pillagers' track's a
 * fence run one run in FENCE_ONE_IN, a banner on the middle post of one such pillagers' run in BANNER_ONE_IN. None within
 * END_GAP points of a road's ends (the towns, the junctions), by a bridge, on or by another road. Worked out from the roads
 * alone, so a column is the same whichever chunk asks; the builder leaves out those on a town's ground, on water, high on a
 * bank or where something stands.
 */
public final class RoadEdges {
   /** What stands at an edge column: a hedge (leaves), a fence post, or a fence post with an ominous banner on it. */
   public enum Kind {
      HEDGE,
      FENCE,
      BANNER
   }

   /** An edge column at x, z: its kind, its road's height beside it, `face` the way toward the road (0 north to 3 west). */
   public record Edge(int x, int z, Kind kind, double y, int face) {
   }

   /** Points (a block each) in a run of hedge or fence. */
   static final int RUN = 10;
   /** No edge this many points from a road's ends. */
   static final int END_GAP = 12;
   /** A lane's or a pillagers' track's fence: one run in so many. */
   static final int FENCE_ONE_IN = 4;
   /** A pillagers' fence run with a banner on its middle post: one in so many. */
   static final int BANNER_ONE_IN = 3;
   /** A hedge turns this many blocks along a path that joins a hedged road (LIST-38 1j.24). */
   static final int TURN = 5;
   /** A bridge's points this near keep the edge off. */
   static final int OFF_BRIDGE = 3;
   /** The eight cells round one. */
   static final int[][] AROUND = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};

   private RoadEdges() {
   }

   /** How far from its line a road's edge stands: past its paving and verge. */
   static double off(RoadClass cls) {
      return RoadChunk.half(cls) + RoadChunk.verge(cls) + 0.5;
   }

   /** The edge columns of chunk cx, cz (lines: the roads near it, or all). */
   public static List<Edge> in(List<RoadLine> lines, int cx, int cz) {
      return in(lines, cx, cz, RoadOptions.world());
   }

   /** As above by these settings: none with the hedges and fences switched off (1h.10). */
   public static List<Edge> in(List<RoadLine> lines, int cx, int cz, RoadOptions opts) {
      List<Edge> out = new ArrayList<>();
      if (!opts.edges()) {
         return out;
      }

      int x0 = cx * 16;
      int z0 = cz * 16;
      for (int x = x0; x < x0 + 16; x++) {
         for (int z = z0; z < z0 + 16; z++) {
            Edge e = at(lines, x, z);
            if (e != null) {
               out.add(e);
            }
         }
      }

      return out;
   }

   /**
    * The edge at column x, z, or null: the road's own, else a hedge turned along a path that joins a hedged road (LIST-38
    * 1j.24, the user, 2026-11-14: "the hedges of a road should extend like 5 blocks around the connected path if theres
    * enough space").
    */
   static Edge at(List<RoadLine> lines, int x, int z) {
      Edge own = own(lines, x, z);
      return own != null ? own : turned(lines, x, z);
   }

   /**
    * A hedge turned along a path: the first cell out each side of a lower road whose end meets a road with hedges there
    * (a royal road, a trade road's hedge run), from the hedged road's own edge line out TURN blocks along the path; none
    * on or by any other road. Null where there is none.
    */
   static Edge turned(List<RoadLine> lines, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (RoadLine o : lines) {
         int n = o.size();
         if (o.gate || n < 2 || o.cls == RoadClass.ROYAL) {
            continue;
         }

         double off = off(o.cls);
         double[] q = o.nearest(px, pz, off + 1.0);
         if (q == null || q[0] < off) {
            continue;
         }

         boolean first = false;
         for (int[] w : AROUND) {
            first |= o.nearest(px + w[0], pz + w[1], off - 1e-6) != null;
         }

         int k = (int)q[1];
         if (!first) {
            continue;
         }

         // (The path's end this column is by, and the hedged road that end meets.)
         int end = k < n / 2 ? 0 : n - 1;
         RoadLine host = hedged(lines, o, end);
         if (host == null) {
            continue;
         }

         // (Within TURN blocks of the hedged road's own edge line, and not nearer the road than that.)
         double[] h = host.nearest(px, pz, off(host.cls) + TURN);
         if (h == null || Math.abs(end - k) > off(host.cls) + TURN + 2.0) {
            continue;
         }

         boolean free = true;
         for (int b = Math.max(0, k - OFF_BRIDGE); b <= Math.min(n - 1, k + OFF_BRIDGE); b++) {
            free &= !Profile.bridged(o.flag[b]);
         }

         // (Free ground: clear of every other road's paving, verge and half a block, the hedged road's included.)
         for (RoadLine p : lines) {
            if (p != o && p.nearest(px, pz, RoadChunk.half(p.cls) + RoadChunk.verge(p.cls) + 0.5) != null) {
               free = false;
            }
         }

         if (!free) {
            continue;
         }

         double dx = q[3] - px;
         double dz = q[4] - pz;
         int face = Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
         return new Edge(x, z, Kind.HEDGE, q[2], face);
      }

      return null;
   }

   /** The road with hedges at the end of path `o` (its point `end`): a higher class, royal or a trade road in a hedge run. */
   private static RoadLine hedged(List<RoadLine> lines, RoadLine o, int end) {
      for (RoadLine h : lines) {
         if (h == o || h.gate || h.cls.ordinal() >= o.cls.ordinal() || h.cls != RoadClass.ROYAL && h.cls != RoadClass.TRADE) {
            continue;
         }

         double[] m = h.nearest(o.x[end], o.z[end], RoadChunk.half(h.cls) + RoadChunk.verge(h.cls) + 3.0);
         if (m != null && (h.cls == RoadClass.ROYAL || (int)m[1] / RUN % 2 == 0)) {
            return h;
         }
      }

      return null;
   }

   /** The road's own edge at column x, z, or null. */
   private static Edge own(List<RoadLine> lines, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      // (Its road: the nearest whose edge could be here.)
      RoadLine road = null;
      double[] near = null;
      for (RoadLine l : lines) {
         if (l.gate) {
            continue;
         }

         double[] q = l.nearest(px, pz, off(l.cls) + 1.5);
         if (q != null && (near == null || q[0] < near[0])) {
            road = l;
            near = q;
         }
      }

      if (road == null || near[0] < off(road.cls)) {
         return null;
      }

      // (The first cell out: a neighbour toward the road, side or corner, inside the verge: on a slanting road the cells
      // touching it by a corner too, so the edge steps side to side and a fence's posts join.)
      boolean first = false;
      for (int[] w : AROUND) {
         first |= road.nearest(px + w[0], pz + w[1], off(road.cls) - 1e-6) != null;
      }

      int k = (int)near[1];
      int n = road.size();
      if (!first || k < END_GAP || k > n - 1 - END_GAP) {
         return null;
      }

      for (int b = Math.max(0, k - OFF_BRIDGE); b <= Math.min(n - 1, k + OFF_BRIDGE); b++) {
         if (Profile.bridged(road.flag[b])) {
            return null;
         }
      }

      // (Clear of every other road: its paving, verge and a block, a gate road's too.)
      for (RoadLine o : lines) {
         if (o != road && o.nearest(px, pz, RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5) != null) {
            return null;
         }
      }

      int run = k / RUN;
      long h = hash(road, run);
      Kind kind;
      switch (road.cls) {
         case ROYAL -> kind = Kind.HEDGE;
         case TRADE -> kind = run % 2 == 0 ? Kind.HEDGE : Kind.FENCE;
         // (A village's and a hamlet's road, one kind since 1k.18: "fences and hedges from time to time alternating on each
         // side": a run in FENCE_ONE_IN, on one side only, the sides and the fence and hedge taking turns run by run.)
         case LANE, TRACK -> {
            int side = (near[3] - px) * (road.z[Math.min(n - 1, k + 1)] - road.z[Math.max(0, k - 1)])
               - (near[4] - pz) * (road.x[Math.min(n - 1, k + 1)] - road.x[Math.max(0, k - 1)]) > 0.0 ? 1 : 0;
            long nth = h / FENCE_ONE_IN;
            kind = Math.floorMod(h, FENCE_ONE_IN) != 0 || Math.floorMod(nth, 2) != side ? null
               : Math.floorMod(nth / 2, 2) == 0 ? Kind.FENCE : Kind.HEDGE;
         }
         case PILLAGER -> kind = Math.floorMod(h, FENCE_ONE_IN) != 0 ? null
            : Math.floorMod(h / FENCE_ONE_IN, BANNER_ONE_IN) == 0 && k % RUN == RUN / 2 ? Kind.BANNER : Kind.FENCE;
         default -> kind = null;
      }

      if (kind == null) {
         return null;
      }

      double dx = near[3] - px;
      double dz = near[4] - pz;
      int face = Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
      return new Edge(x, z, kind, near[2], face);
   }

   /** A run's number of a road: from the road's first point (the same road, the same runs). */
   private static long hash(RoadLine l, int run) {
      long h = Double.doubleToLongBits(l.x[0]) * 0x9E3779B97F4A7C15L ^ Double.doubleToLongBits(l.z[0]) * 0xC2B2AE3D27D4EB4FL ^ run * 0x165667B19E3779F9L;
      h ^= h >>> 29;
      h *= 0xBF58476D1CE4E5B9L;
      return (h ^ h >>> 32) & 0x7fffffffL;
   }
}
