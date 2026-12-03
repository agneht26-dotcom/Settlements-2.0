/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 *
 * Ported from TongDaWay's AStarPathfinder (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod) and modified for Settlements 2 in 2026.
 * S2: no Minecraft types; the cost charged on the move to the neighbour (TongDaWay charged the current node's); the grade
 * along each move against the class's maximum (docs/ROADS.md §3, after Galin et al. 2010) instead of a climb cost, so
 * switchbacks come by themselves; 32 directions (Galin's k=3 masks) instead of 8, with a turn cost on the incoming
 * direction (the direction is part of the state); a weighted heuristic and a node cap; collision-free keys; a coarse
 * search and then a fine one in a corridor round it (HPA*-style) instead of one search on an 8-block grid.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A road's line over the land between two points (docs/ROADS.md §3): the horizontal alignment, before smoothing. */
public final class Route {
   /**
    * What the land costs besides its slope: a factor on a move's cost at x, z (1 on open land, 0.5 on a road of this class
    * or better, so roads bundle; infinite where no road may go, a settlement's ground). The two ends are always allowed.
    */
   @FunctionalInterface
   public interface Cost {
      double factor(double x, double z);

      /**
       * The factor for a search on cells `step` blocks apart: the coarse search (one sample a move of up to 48 blocks)
       * may be let through what the fine one is not (a village's lots, dear), so its line can go where the fine search
       * then finds the way between them (PlanCost).
       */
      default double factor(double x, double z, double step) {
         return this.factor(x, z);
      }

      /**
       * 1m.72 (the user's pick "A: Keep width off lots"): the factor where a road's paving, `half` blocks either side of
       * its middle, must keep off what roads never pave (a settlement's lots, PlanCost.clearance); `half` 0, its middle
       * only (as factor(x, z, step)).
       */
      default double factor(double x, double z, double step, double half) {
         return this.factor(x, z, step);
      }

      Cost OPEN = (x, z) -> 1.0;
   }

   /** The 32 directions of Galin's k=3 masks: every (a, b) with max(|a|, |b|) <= 3 and no common factor. */
   static final int[][] DIRS;
   /** The turn (radians) from one direction to another, worked out once (the search did two atan2 a move). */
   static final double[][] ANGLE;

   static {
      List<int[]> d = new ArrayList<>();
      for (int a = -3; a <= 3; a++) {
         for (int b = -3; b <= 3; b++) {
            if ((a != 0 || b != 0) && gcd(Math.abs(a), Math.abs(b)) == 1) {
               d.add(new int[]{a, b});
            }
         }
      }

      DIRS = d.toArray(new int[0][]);
      ANGLE = new double[DIRS.length][DIRS.length];
      for (int i = 0; i < DIRS.length; i++) {
         for (int k = 0; k < DIRS.length; k++) {
            double a = Math.atan2(DIRS[i][1], DIRS[i][0]);
            double b = Math.atan2(DIRS[k][1], DIRS[k][0]);
            ANGLE[i][k] = Math.abs(Math.IEEEremainder(b - a, 2.0 * Math.PI));
         }
      }
   }

   /**
    * The user, 2026-11-13 ("the road planning was too slow"): a search keeps each move's cost from a cell by direction
    * (Search.memo), worked out once, not again each time the cell is reached by another direction (a cell is a state
    * per incoming direction, up to 33). The same costs, the same routes; false on this thread: worked out each time (the
    * test comparing the two).
    */
   static final ThreadLocal<Boolean> MEMO = ThreadLocal.withInitial(() -> true);
   /** The memo's blocks: 2^MEMO_BITS cells a side, allocated as the search reaches them. */
   static final int MEMO_BITS = 5;

   /** Blocks between cells of the coarse search and of the fine one. */
   static final double COARSE = 16.0;
   static final double FINE = 4.0;
   /** 1m.72: a road's paving need not keep off lots within this of its ends (Search.half, Smooth.of). */
   public static final double END_FREE = 16.0;
   /** The fine search keeps within this many blocks of the coarse line. */
   static final double CORRIDOR = 64.0;
   /** Most states a search opens before it gives up (no route). */
   static final int CAP = 1_500_000;
   /**
    * 1h.16: the search round the bands a road's dear route crossed opens at most this many (a third): where it fails the
    * dear route stays, so a long failing search only costs time.
    */
   static final int ROUND_CAP = CAP / 3;
   /** How a search ended (LIST-40 1n.16): a route found; its cap of states opened; no way left in its box. */
   public static final int FOUND = 0;
   public static final int CAPPED = 1;
   public static final int SHUT = 2;
   /** The heuristic's weight (1: the cheapest route; above 1 a weighted search wanders a few percent off a straight line). */
   static final double HEURISTIC = 1.0;
   /** A turn of θ radians costs this times θ² times the cell size. */
   static final double TURN = 1.5;
   /** A turn sharper than this (radians) is not taken in one move. */
   static final double SHARPEST = 2.4;
   /** Each block over water costs this much more (a bridge), and going onto water this once. */
   static final double WATER = 6.0;
   // (100 since step 6, was 40: every crossing is now a town bridge, 11 or more over the water on ramps 16 or more long
   // at each bank (R19-R22), so a road keeps to one bank of a winding brook rather than bridge it again and again.)
   static final double WATER_ONCE = 100.0;
   /**
    * Water with no land within this many blocks is too wide to bridge (6e, the user's pick of 2026-11-11: a road goes round
    * wide water where it can, and ends at the shore where it cannot; 1m.40, the user, 2026-11-20: "dont connect them if
    * the river is wider than 256 blocks, so change the max bridge length to 256", was 64): closed to a road, so it
    * crosses only where the water narrows to 2 x WIDE (256) or less.
    */
   static final double WIDE = 128.0;

   private Route() {
   }

   private static int gcd(int a, int b) {
      return b == 0 ? a : gcd(b, a % b);
   }

   /**
    * The route from one point to the other for a road of this class, or an empty list when there is none (the land
    * closed off, or too far for the cap): a coarse search, then a fine one in a corridor round it (the coarse line kept if
    * the fine one fails). Points are {x, z}, from first, to last.
    */
   public static List<double[]> find(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost) {
      List<double[]> round = find(land, from, to, cls, cost, false, false);
      // (Up a cliff, a gorge's head-wall: no way round in the box, so again in a wider one, the user's 2026-11-19 list,
      // 1m.10, "roads trying top climp over a cliff like terrain, they shouldnt do that": a road came up a gorge and
      // climbed its 150-block head-wall on a column of fill, the gorge's mouth outside the box.)
      if (!round.isEmpty() && cliff(land, round, cls)) {
         List<double[]> wide = find(land, from, to, cls, cost, false, false, CAP, CLIFF_PAD);
         if (!wide.isEmpty() && !cliff(land, wide, cls)) {
            round = wide;
         }
      }

      // (No way round the wide water: across it all the same; RoadMerge then ends the road at each shore, WideWater.)
      return round.isEmpty() ? find(land, from, to, cls, cost, true, false) : round;
   }

   /** A route's cliff: CLIFF_RISE times its class's grade over CLIFF_RUN blocks of it on dry land. */
   static final double CLIFF_RUN = 24.0;
   static final double CLIFF_RISE = 4.0;
   /** The box's margin round the ends for the search again past a cliff. */
   static final double CLIFF_PAD = 1024.0;

   /** Whether the route climbs or drops a cliff (CLIFF_RISE times the grade over CLIFF_RUN, not over water). */
   static boolean cliff(TerrainSource land, List<double[]> route, RoadClass cls) {
      int n = route.size();
      double[] h = new double[n];
      double[] along = new double[n];
      boolean[] wet = new boolean[n];
      for (int i = 0; i < n; i++) {
         double[] p = route.get(i);
         h[i] = land.height(p[0], p[1]);
         wet[i] = land.water(p[0], p[1]);
         along[i] = i == 0 ? 0.0 : along[i - 1] + Fast.hypot(p[0] - route.get(i - 1)[0], p[1] - route.get(i - 1)[1]);
      }

      int j = 0;
      for (int i = 0; i < n; i++) {
         while (j < n - 1 && along[j] - along[i] < CLIFF_RUN) {
            j++;
         }

         double run = along[j] - along[i];
         if (run <= 0.0 || wet[i] || wet[j]) {
            continue;
         }

         if (Math.abs(h[j] - h[i]) > CLIFF_RISE * cls.maxGrade * Math.max(run, CLIFF_RUN)) {
            return true;
         }
      }

      return false;
   }

   private static List<double[]> find(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, boolean fineOnly) {
      return find(land, from, to, cls, cost, across, fineOnly, CAP);
   }

   /**
    * One search, coarse then fine (the coarse line kept where the fine fails, unless `fineOnly`), across wide water or
    * not, each opening at most `cap` states (RoadPlan's two tries, 1h.16).
    */
   static List<double[]> find(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, boolean fineOnly, int cap) {
      return find(land, from, to, cls, cost, across, fineOnly, cap, 256.0);
   }

   /** The same, the box `minPad` at least round the ends. */
   static List<double[]> find(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, boolean fineOnly, int cap,
      double minPad) {
      return find(land, from, to, cls, cost, across, fineOnly, cap, minPad, null);
   }

   /** The same, `ended` (when given) told how its coarse search ended: FOUND, CAPPED or SHUT (LIST-40 1n.16, RoadPlan's log). */
   static List<double[]> find(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, boolean fineOnly, int cap,
      double minPad, int[] ended) {
      double d = Fast.hypot(to[0] - from[0], to[1] - from[1]);
      double pad = Math.max(minPad, d * 0.5);
      double[] box = {Math.min(from[0], to[0]) - pad, Math.min(from[1], to[1]) - pad, Math.max(from[0], to[0]) + pad, Math.max(from[1], to[1]) + pad};
      Search search = new Search(land, cls, cost, COARSE, box, null, from, to, across, cap);
      List<double[]> coarse = search.run();
      if (ended != null) {
         ended[0] = search.ended;
      }

      if (coarse.isEmpty()) {
         return coarse;
      }

      return fine(land, from, to, cls, cost, across, fineOnly, cap, coarse);
   }

   /**
    * The fine search in a corridor round a coarser line (that line kept where it fails, unless `fineOnly`), its loops cut
    * and its long spans split (RouteSpan).
    */
   private static List<double[]> fine(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, boolean fineOnly, int cap,
      List<double[]> coarse) {
      List<double[]> fine = split(land, from, to, cls, cost, across, cap, coarse, SPLITS);
      if (fine.isEmpty() && fineOnly) {
         return fine;
      }

      return RouteSpan.cut(unloop(fine.isEmpty() ? coarse : fine, land, cls, cost), land, cls, cost, across);
   }

   /**
    * LIST-40's batch (the 1024 test world's one-gate capital, the user's pick "Keep working first",
    * docs/picks/capital-suburb-road-2026-11-28.json): a village's lane round the capital to its one gate road's end, 1700
    * blocks, opened the fine search's CAP of states (and 8 times it) in the corridor round its coarse line, and kept the
    * coarse line, paved over 38 points of the capital's suburb lots; searched from the gate road's end out, the way was
    * found in 27 ms. A fine search that gives up at its cap is searched again from its far end (the route turned round),
    * and where that gives up too, split at its coarse line's middle and each half searched so, SPLITS times over at most;
    * a half that fails, the whole fails as before. Searches that find their way: as before. RouteSplitTest: 2 roads on
    * the coarse line and 38 points deep in a lot, 0 and 0; that world's roads routed in 7.2 s, 3.5 before. Per-thread
    * switch for the tests (off: as before; RoadPlan's routing threads take their caller's).
    */
   public static final ThreadLocal<Boolean> SPLIT_ON = ThreadLocal.withInitial(() -> true);
   /** How many times a capped fine search is halved at most (two: four pieces). */
   static final int SPLITS = 2;
   /** A coarse line shorter than this (blocks) is not halved. */
   static final double SPLIT_LEAST = 256.0;

   /** The fine search in a corridor round `coarse`, from the far end and halved where it gives up at its cap (SPLIT_ON); empty where it fails. */
   private static List<double[]> split(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, boolean across, int cap,
      List<double[]> coarse, int depth) {
      Search search = new Search(land, cls, cost, FINE, corridor(coarse), coarse, from, to, across, cap);
      List<double[]> fine = search.run();
      if (!fine.isEmpty() || search.ended != CAPPED || !SPLIT_ON.get()) {
         return fine;
      }

      // (From its far end first: the way into a suburb's lanes to a gate road's end there is found far sooner from inside
      // out, 27 ms where the search in gave up at 8 times its cap. A road has no way round: the same route back.)
      Search back = new Search(land, cls, cost, FINE, corridor(coarse), coarse, to, from, across, cap);
      List<double[]> backward = back.run();
      if (!backward.isEmpty()) {
         List<double[]> out = new ArrayList<>(backward);
         Collections.reverse(out);
         return out;
      }

      if (back.ended != CAPPED || depth <= 0 || coarse.size() < 3) {
         return fine;
      }

      double[] cum = new double[coarse.size()];
      for (int i = 1; i < coarse.size(); i++) {
         cum[i] = cum[i - 1] + Fast.hypot(coarse.get(i)[0] - coarse.get(i - 1)[0], coarse.get(i)[1] - coarse.get(i - 1)[1]);
      }

      double total = cum[cum.length - 1];
      if (total < SPLIT_LEAST) {
         return fine;
      }

      int m = 1;
      for (int i = 1; i < coarse.size() - 1; i++) {
         if (Math.abs(cum[i] - total / 2.0) < Math.abs(cum[m] - total / 2.0)) {
            m = i;
         }
      }

      double[] mid = coarse.get(m);
      List<double[]> a = split(land, from, mid, cls, cost, across, cap, coarse.subList(0, m + 1), depth - 1);
      if (a.isEmpty()) {
         return a;
      }

      List<double[]> b = split(land, mid, to, cls, cost, across, cap, coarse.subList(m, coarse.size()), depth - 1);
      if (b.isEmpty()) {
         return b;
      }

      List<double[]> out = new ArrayList<>(a);
      out.addAll(b.subList(1, b.size()));
      return out;
   }

   /** The box {minX, minZ, maxX, maxZ} CORRIDOR round a line's points. */
   private static double[] corridor(List<double[]> line) {
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] p : line) {
         box[0] = Math.min(box[0], p[0] - CORRIDOR);
         box[1] = Math.min(box[1], p[1] - CORRIDOR);
         box[2] = Math.max(box[2], p[0] + CORRIDOR);
         box[3] = Math.max(box[3], p[1] + CORRIDOR);
      }

      return box;
   }

   /** LIST-40 1n.16: the rough search's cells, blocks across (a sixteenth of the coarse search's states over a box). */
   static final double ROUGH = 64.0;

   /**
    * LIST-40 1n.16 (the game's log of 2026-11-26, "319 roads between 351 settlements planned ...; 7 not found"): a road
    * whose coarse search across wide water opened its CAP of states and gave up was lost, though a way was there: a
    * bridge's cost over water makes the search open all the land round before it crosses a long stretch of sea, and a
    * long road's box holds more states than the cap (a lane of the wet test world, 3090 blocks across the sea, needed four
    * times the cap). Such a road is searched again on cells ROUGH blocks across over the same box, then on COARSE ones in a
    * corridor round that line, then finely as find() does; across wide water (RoadMerge ends it at each shore where no
    * bridge reaches, 6e). `ended` gets how the rough search ended. Empty where it fails too.
    */
   static List<double[]> rough(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, int[] ended) {
      double d = Fast.hypot(to[0] - from[0], to[1] - from[1]);
      double pad = Math.max(256.0, d * 0.5);
      double[] box = {Math.min(from[0], to[0]) - pad, Math.min(from[1], to[1]) - pad, Math.max(from[0], to[0]) + pad, Math.max(from[1], to[1]) + pad};
      Search search = new Search(land, cls, cost, ROUGH, box, null, from, to, true, CAP);
      List<double[]> line = search.run();
      ended[0] = search.ended;
      if (line.isEmpty()) {
         return line;
      }

      List<double[]> coarse = new Search(land, cls, cost, COARSE, corridor(line), line, from, to, true, CAP).run();
      return fine(land, from, to, cls, cost, true, false, CAP, coarse.isEmpty() ? line : coarse);
   }

   /** A route coming back within LOOP of a point it passed LOOP_ARC or more (and LOOP_RATIO times the gap) before is cut there. */
   static final double LOOP = 20.0;
   static final double LOOP_ARC = 24.0;
   static final double LOOP_RATIO = 3.0;

   /**
    * A route's loops and out-and-back spikes cut out: where it comes back within LOOP of a point it passed much earlier,
    * the straight way between them instead, if that way is open (no closed cell along it) and no steeper than the class's
    * grade (so a switchback's legs are never cut through). Seen in 4d's 4096 runs: a road starting at the end of a town's
    * way first rode the way back toward the town (half price) and turned round, a spike, or on a royal road a small circle
    * under the turn limit.
    */
   static List<double[]> unloop(List<double[]> route, TerrainSource land, RoadClass cls, Cost cost) {
      if (route.size() < 4) {
         return route;
      }

      List<double[]> out = new ArrayList<>(route);
      boolean cut = true;
      while (cut) {
         cut = false;
         double[] arc = new double[out.size()];
         for (int k = 1; k < out.size(); k++) {
            arc[k] = arc[k - 1] + Fast.hypot(out.get(k)[0] - out.get(k - 1)[0], out.get(k)[1] - out.get(k - 1)[1]);
         }

         search:
         for (int i = 0; i < out.size() - 2; i++) {
            double[] a = out.get(i);
            // (The farthest point back near this one: the whole loop at once.)
            for (int j = out.size() - 1; j > i + 1; j--) {
               double[] b = out.get(j);
               double gap = Fast.hypot(b[0] - a[0], b[1] - a[1]);
               double along = arc[j] - arc[i];
               if (gap < LOOP && along >= LOOP_ARC && along >= LOOP_RATIO * gap && open(a, b, land, cls, cost)) {
                  out.subList(i + 1, j).clear();
                  cut = true;
                  break search;
               }
            }
         }
      }

      return out;
   }

   /**
    * Whether the straight way between two points is open to a road: no closed cell along it, no steeper than its grade
    * (and a block: over a gap of a few blocks one block's rise is no switchback, the 4096 run's lane spike by 1210, -3221).
    */
   private static boolean open(double[] a, double[] b, TerrainSource land, RoadClass cls, Cost cost) {
      double gap = Fast.hypot(b[0] - a[0], b[1] - a[1]);
      if (Math.abs(land.height(b[0], b[1]) - land.height(a[0], a[1])) > cls.maxGrade * gap + 1.0) {
         return false;
      }

      int n = Math.max(1, (int)Math.ceil(gap / 2.0));
      for (int k = 0; k <= n; k++) {
         double f = cost.factor(a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n, FINE, cls.width / 2.0);
         if (Double.isInfinite(f) || Double.isNaN(f)) {
            return false;
         }
      }

      return true;
   }

   /**
    * A whole road from one point to the other: the route, smoothed to its class's curves, with its heights (the ends at
    * startY and endY; NaN for their ground). Null when there is no route.
    */
   public static RoadLine road(TerrainSource land, double[] from, double[] to, RoadClass cls, Cost cost, double startY, double endY) {
      List<double[]> route = find(land, from, to, cls, cost);
      return route.isEmpty() ? null : Profile.straight(Smooth.of(route, cls), land, cls, startY, endY);
   }

   /** One A* search on a grid of cells `step` apart over a box (in a corridor round `corridor`'s line when it is given). */
   static final class Search {
      final TerrainSource land;
      final RoadClass cls;
      final Cost cost;
      final double step;
      final double x0;
      final double z0;
      final int w;
      final int h;
      final double[] height;
      final byte[] wet;
      /** Per cell: 0 not known, 1 not wide water, 2 wide (no land within WIDE). */
      final byte[] wide;
      /** Wide water open (no way round it was found). */
      final boolean across;
      final boolean[] inside;
      final double[] from;
      final double[] to;
      /** Most states it opens (CAP, or ROUND_CAP). */
      final int cap;
      /** How run() ended: FOUND, CAPPED (it opened `cap` states) or SHUT (no way left in its box). */
      int ended = FOUND;
      /** Each move's cost from a cell by direction, by blocks of cells (NaN: not worked out yet); null: not kept (MEMO). */
      final double[][] memo;
      final int memoH;

      Search(TerrainSource land, RoadClass cls, Cost cost, double step, double[] box, List<double[]> corridor, double[] from, double[] to, boolean across, int cap) {
         this.cap = cap;
         this.land = land;
         this.cls = cls;
         this.cost = cost;
         this.step = step;
         this.x0 = box[0];
         this.z0 = box[1];
         this.w = Math.max(2, (int)Math.ceil((box[2] - box[0]) / step) + 1);
         this.h = Math.max(2, (int)Math.ceil((box[3] - box[1]) / step) + 1);
         this.height = new double[this.w * this.h];
         java.util.Arrays.fill(this.height, Double.NaN);
         this.wet = new byte[this.w * this.h];
         this.wide = new byte[this.w * this.h];
         this.across = across;
         this.inside = corridor == null ? null : this.stamp(corridor);
         this.from = from;
         this.to = to;
         this.memoH = (this.h >> MEMO_BITS) + 1;
         this.memo = MEMO.get() ? new double[((this.w >> MEMO_BITS) + 1) * this.memoH][] : null;
      }

      /** move(), kept per cell and direction (the goal is the search's own: the same cost each time). */
      private double moveCost(int i, int j, int d, int goal) {
         if (this.memo == null) {
            return this.move(i, j, d, goal);
         }

         int b = (i >> MEMO_BITS) * this.memoH + (j >> MEMO_BITS);
         double[] m = this.memo[b];
         if (m == null) {
            m = new double[(DIRS.length << MEMO_BITS) << MEMO_BITS];
            java.util.Arrays.fill(m, Double.NaN);
            this.memo[b] = m;
         }

         int mask = (1 << MEMO_BITS) - 1;
         int k = ((i & mask) << MEMO_BITS | j & mask) * DIRS.length + d;
         double v = m[k];
         if (Double.isNaN(v)) {
            v = this.move(i, j, d, goal);
            m[k] = v;
         }

         return v;
      }

      /** The cells within CORRIDOR of the line (squares stamped along it every half a coarse cell). */
      private boolean[] stamp(List<double[]> line) {
         boolean[] in = new boolean[this.w * this.h];
         int r = (int)Math.ceil(CORRIDOR / this.step);
         for (int k = 1; k < line.size(); k++) {
            double[] a = line.get(k - 1);
            double[] b = line.get(k);
            int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / (COARSE * 0.5)));
            for (int s = 0; s <= n; s++) {
               double x = a[0] + (b[0] - a[0]) * s / n;
               double z = a[1] + (b[1] - a[1]) * s / n;
               int ci = (int)Math.round((x - this.x0) / this.step);
               int cj = (int)Math.round((z - this.z0) / this.step);
               for (int i = Math.max(0, ci - r); i <= Math.min(this.w - 1, ci + r); i++) {
                  for (int j = Math.max(0, cj - r); j <= Math.min(this.h - 1, cj + r); j++) {
                     in[i * this.h + j] = true;
                  }
               }
            }
         }

         return in;
      }

      private double hAt(int i, int j) {
         int c = i * this.h + j;
         double v = this.height[c];
         if (Double.isNaN(v)) {
            v = this.land.height(this.x0 + i * this.step, this.z0 + j * this.step);
            this.height[c] = v;
         }

         return v;
      }

      private boolean wetAt(int i, int j) {
         int c = i * this.h + j;
         if (this.wet[c] == 0) {
            this.read(c, i, j);
         }

         return this.wet[c] == 2;
      }

      /** 1 dry, 2 water, 3 barren (LIST-41 1o.14: TerrainSource.barren, a frozen ocean's icebergs, ice spikes, mushroom fields). */
      private void read(int c, int i, int j) {
         double x = this.x0 + i * this.step;
         double z = this.z0 + j * this.step;
         this.wet[c] = (byte)(this.land.barrenLand(x, z) ? 3 : this.land.water(x, z) ? 2 : 1);
      }

      /** Whether cell (i, j) is barren ground: no road crosses it, no bridge spans it (1o.14, the user: "no roads on this biome"). */
      private boolean barrenAt(int i, int j) {
         int c = i * this.h + j;
         if (this.wet[c] == 0) {
            this.read(c, i, j);
         }

         return this.wet[c] == 3;
      }

      /** Whether a wet cell's water is wide: no land within WIDE on 16 bearings (every 8 blocks out). */
      private boolean wideAt(int i, int j) {
         int c = i * this.h + j;
         if (this.wide[c] == 0) {
            this.wide[c] = 2;
            double x = this.x0 + i * this.step;
            double z = this.z0 + j * this.step;
            dry:
            for (int b = 0; b < 16; b++) {
               double a = b * Math.PI / 8.0;
               for (double r = 8.0; r <= WIDE; r += 8.0) {
                  if (!this.land.water(x + Math.cos(a) * r, z + Math.sin(a) * r)) {
                     this.wide[c] = 1;
                     break dry;
                  }
               }
            }
         }

         return this.wide[c] == 2;
      }

      /**
       * 1m.72: how far either side of its middle the road's paving must keep off a settlement's lots at x, z: half its
       * width, but nothing within END_FREE of its ends (where it meets a town's gate road or a village's street, between
       * their lots).
       */
      private double half(double x, double z) {
         return Fast.hypot(x - this.from[0], z - this.from[1]) < END_FREE || Fast.hypot(x - this.to[0], z - this.to[1]) < END_FREE ? 0.0 : this.cls.width / 2.0;
      }

      /** The cost of the move from cell (i, j) by direction d, or infinity where it may not go. */
      private double move(int i, int j, int d, int goal) {
         int[] dir = DIRS[d];
         int n = Math.max(Math.abs(dir[0]), Math.abs(dir[1]));
         double sub = this.step * Fast.hypot(dir[0], dir[1]) / n;
         int ti = i + dir[0];
         int tj = j + dir[1];
         double mx = this.x0 + (i + dir[0] * 0.5) * this.step;
         double mz = this.z0 + (j + dir[1] * 0.5) * this.step;
         double f = ti * this.h + tj == goal ? 1.0 : this.cost.factor(mx, mz, this.step, this.half(mx, mz));
         if (Double.isInfinite(f) || Double.isNaN(f)) {
            return Double.POSITIVE_INFINITY;
         }

         // (A long move closed anywhere along it is closed: one sample at its middle let a fine move clip a lot's corner.)
         for (int k = 1; k < n; k++) {
            double gx = this.x0 + (i + dir[0] * (double)k / n) * this.step;
            double gz = this.z0 + (j + dir[1] * (double)k / n) * this.step;
            double g = this.cost.factor(gx, gz, this.step, this.half(gx, gz));
            if (Double.isInfinite(g) || Double.isNaN(g)) {
               return Double.POSITIVE_INFINITY;
            }
         }

         // The grade from end to end of the move (its points between are read from the nearest cell, a k=3 move's fall
         // between cells: taken one by one they split an even climb into a steep step and a flat one, which the squared
         // cost overprices, and the router shunned the gentle diagonal legs of a switchback).
         double h0 = this.hAt(i, j);
         double h1 = this.hAt(ti, tj);
         double length = sub * n;
         double g = Math.abs(h1 - h0) / length / this.cls.maxGrade;
         double total = length * (1.0 + 6.0 * g * g);
         if (g > 1.0) {
            // (Steeper than the class allows: a cutting, a bank or a bridge. Not forbidden, so a route is always found,
            // but dear enough that the road winds round or zigzags up instead.)
            total += length * (25.0 * (g - 1.0) + 60.0 * (g - 1.0) * (g - 1.0));
         }

         boolean wasWet = this.wetAt(i, j);
         for (int k = 1; k <= n; k++) {
            int si = (int)Math.round(i + dir[0] * (double)k / n);
            int sj = (int)Math.round(j + dir[1] * (double)k / n);
            if (this.barrenAt(si, sj) && (ti * this.h + tj != goal)) {
               return Double.POSITIVE_INFINITY;
            }

            boolean wetHere = this.wetAt(si, sj);
            if (wetHere && !this.across && this.wideAt(si, sj)) {
               return Double.POSITIVE_INFINITY;
            }

            if (wetHere || wasWet) {
               // Over water: a bridge.
               total += sub * WATER + (wetHere && !wasWet ? WATER_ONCE : 0.0);
            } else if (k < n) {
               // A hump or a hollow the straight move would cut through or bank over.
               double off = Math.abs(this.hAt(si, sj) - (h0 + (h1 - h0) * k / n));
               if (off > 1.0) {
                  total += sub * 2.0 * (off - 1.0);
               }
            }

            wasWet = wetHere;
         }

         return total * f;
      }

      List<double[]> run() {
         int si = this.clampI((int)Math.round((this.from[0] - this.x0) / this.step));
         int sj = this.clampJ((int)Math.round((this.from[1] - this.z0) / this.step));
         int gi = this.clampI((int)Math.round((this.to[0] - this.x0) / this.step));
         int gj = this.clampJ((int)Math.round((this.to[1] - this.z0) / this.step));
         int start = si * this.h + sj;
         int goal = gi * this.h + gj;
         int dirs = DIRS.length + 1;
         // (A state is a cell and the direction it was entered by, DIRS.length for the start: keys cell * dirs + d.)
         // (Each state's cheapest cost so far and the state it came from: a table of primitives, not boxed maps; the
         // same lookups, so the same route.)
         States best = new States();
         Open open = new Open();
         long s0 = (long)start * dirs + DIRS.length;
         best.put(s0, 0.0, -1L);
         open.add(this.heur(si, sj, gi, gj), 0.0, s0);
         int opened = 0;
         while (!open.isEmpty()) {
            open.poll();
            long key = open.key;
            double g = open.g;
            if (g > best.best(key)) {
               continue;
            }

            int cell = (int)(key / dirs);
            int inDir = (int)(key % dirs);
            if (cell == goal) {
               return this.path(best, key, dirs);
            }

            if (++opened > this.cap) {
               this.ended = CAPPED;
               return List.of();
            }

            int i = cell / this.h;
            int j = cell % this.h;
            for (int d = 0; d < DIRS.length; d++) {
               int ti = i + DIRS[d][0];
               int tj = j + DIRS[d][1];
               if (ti < 0 || tj < 0 || ti >= this.w || tj >= this.h) {
                  continue;
               }

               int next = ti * this.h + tj;
               if (this.inside != null && !this.inside[next] && next != goal) {
                  continue;
               }

               double turn = 0.0;
               if (inDir < DIRS.length) {
                  double t = ANGLE[inDir][d];
                  if (t > SHARPEST) {
                     continue;
                  }

                  turn = TURN * t * t * this.step;
               }

               double c = this.moveCost(i, j, d, goal);
               if (Double.isInfinite(c)) {
                  continue;
               }

               long nk = (long)next * dirs + d;
               double ng = g + c + turn;
               if (ng < best.best(nk)) {
                  best.put(nk, ng, key);
                  open.add(ng + this.heur(ti, tj, gi, gj), ng, nk);
               }
            }
         }

         this.ended = SHUT;
         return List.of();
      }

      private int clampI(int i) {
         return Math.max(0, Math.min(this.w - 1, i));
      }

      private int clampJ(int j) {
         return Math.max(0, Math.min(this.h - 1, j));
      }

      private double heur(int i, int j, int gi, int gj) {
         return HEURISTIC * this.step * Fast.hypot(gi - i, gj - j);
      }

      /** The cells back from the goal, as points, with the exact two ends. */
      private List<double[]> path(States came, long key, int dirs) {
         List<double[]> out = new ArrayList<>();
         long k = key;
         while (k >= 0L) {
            int cell = (int)(k / dirs);
            out.add(new double[]{this.x0 + (cell / this.h) * this.step, this.z0 + (cell % this.h) * this.step});
            k = came.came(k);
         }

         Collections.reverse(out);
         if (out.size() == 1) {
            out.add(out.get(0));
         }

         out.set(0, this.from.clone());
         out.set(out.size() - 1, this.to.clone());
         return out;
      }
   }

   /**
    * The open states, cheapest first (by f, the cost so far and the heuristic): java.util.PriorityQueue's binary heap,
    * sift for sift, so equal costs come out in the same order (the same routes), on primitives instead of an array a
    * state. poll() leaves the state taken in key and g.
    */
   static final class Open {
      private double[] f = new double[1 << 12];
      private double[] gs = new double[1 << 12];
      private long[] keys = new long[1 << 12];
      private int size;
      long key;
      double g;

      boolean isEmpty() {
         return this.size == 0;
      }

      void add(double f, double g, long key) {
         if (this.size == this.f.length) {
            this.f = java.util.Arrays.copyOf(this.f, this.size * 2);
            this.gs = java.util.Arrays.copyOf(this.gs, this.size * 2);
            this.keys = java.util.Arrays.copyOf(this.keys, this.size * 2);
         }

         int k = this.size++;
         while (k > 0) {
            int parent = k - 1 >>> 1;
            if (Double.compare(f, this.f[parent]) >= 0) {
               break;
            }

            this.set(k, parent);
            k = parent;
         }

         this.f[k] = f;
         this.gs[k] = g;
         this.keys[k] = key;
      }

      void poll() {
         this.key = this.keys[0];
         this.g = this.gs[0];
         int n = --this.size;
         if (n <= 0) {
            return;
         }

         double xf = this.f[n];
         double xg = this.gs[n];
         long xk = this.keys[n];
         int k = 0;
         int half = n >>> 1;
         while (k < half) {
            int child = (k << 1) + 1;
            int right = child + 1;
            if (right < n && Double.compare(this.f[child], this.f[right]) > 0) {
               child = right;
            }

            if (Double.compare(xf, this.f[child]) <= 0) {
               break;
            }

            this.set(k, child);
            k = child;
         }

         this.f[k] = xf;
         this.gs[k] = xg;
         this.keys[k] = xk;
      }

      private void set(int to, int from) {
         this.f[to] = this.f[from];
         this.gs[to] = this.gs[from];
         this.keys[to] = this.keys[from];
      }
   }

   /**
    * A search's states (keys 0 and up): each one's cheapest cost so far and the state it came from, in one open-addressed
    * table of primitives (the boxed HashMaps took nearly half a search's time, the move costs kept).
    */
   static final class States {
      private long[] keys = new long[1 << 12];
      private double[] best = new double[1 << 12];
      private long[] came = new long[1 << 12];
      /** 64 less the table's bits: a slot from the key's hash's top bits, as many as the table has (it grows). */
      private int shift = 64 - 12;
      private int size;

      States() {
         java.util.Arrays.fill(this.keys, -1L);
      }

      private int slot(long key) {
         int mask = this.keys.length - 1;
         int s = (int)(key * 0x9E3779B97F4A7C15L >>> this.shift) & mask;
         while (this.keys[s] != key && this.keys[s] != -1L) {
            s = s + 1 & mask;
         }

         return s;
      }

      /** The cheapest cost found to the state, Double.MAX_VALUE if none. */
      double best(long key) {
         int s = this.slot(key);
         return this.keys[s] == key ? this.best[s] : Double.MAX_VALUE;
      }

      /** The state it came from, -1 for the start (or one not reached). */
      long came(long key) {
         int s = this.slot(key);
         return this.keys[s] == key ? this.came[s] : -1L;
      }

      void put(long key, double cost, long from) {
         int s = this.slot(key);
         if (this.keys[s] != key) {
            if (++this.size * 2 > this.keys.length) {
               this.grow();
               s = this.slot(key);
            }

            this.keys[s] = key;
         }

         this.best[s] = cost;
         this.came[s] = from;
      }

      private void grow() {
         long[] k = this.keys;
         double[] b = this.best;
         long[] c = this.came;
         this.keys = new long[k.length * 2];
         this.best = new double[k.length * 2];
         this.came = new long[k.length * 2];
         this.shift--;
         java.util.Arrays.fill(this.keys, -1L);
         for (int i = 0; i < k.length; i++) {
            if (k[i] != -1L) {
               int s = this.slot(k[i]);
               this.keys[s] = k[i];
               this.best[s] = b[i];
               this.came[s] = c[i];
            }
         }
      }
   }
}
