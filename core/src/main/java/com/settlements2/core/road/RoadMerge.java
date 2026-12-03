/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 *
 * After TongDaWay's RoadMerger (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod; modified for Settlements 2 in 2026): S2: on our RoadLines (points a block apart) instead of its
 * curve segments, the lesser road cut (class first, then length), the kept pieces as lines of their own (docs/ROADS.md
 * §11.12, step 4d).
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Roads that run side by side (two roads routed on their own, along the same valley or out of the same town) become one
 * road there: where a lesser road (a lower class, or as high and shorter) runs within CLOSE of a greater one, at about
 * the same height and in about the same direction, for TOGETHER blocks or more, it is not built; where it comes up to
 * the greater road and where it leaves it, it bends into it (a short curve onto the other's middle), so travellers follow
 * one road, not two beside each other. Roads crossing at a steeper angle are crossroads, left as they are. Two roads
 * crossing the same water side by side cross on the greater one's bridge (LIST-40 1n.4, SHARE_BRIDGES). Worked out from
 * the finished lines alone, so a world's roads read back on a later start merge the same.
 */
public final class RoadMerge {
   /** Roads whose middles come this close (blocks) run together... */
   static final double CLOSE = 10.0;
   /** ...at about the same height... */
   static final double SAME_HEIGHT = 3.0;
   /** ...and in about the same direction (degrees)... */
   static final double SHALLOW = 35.0;
   /** ...for at least this long (blocks). */
   static final double TOGETHER = 32.0;
   /**
    * Between two stretches cut, a run of the lesser road that strays off the greater one no further than this (blocks),
    * for at most BRIDGE blocks, is cut too: else it is left as a short loop beside the greater road with a bend at each end
    * (4d's run at 4096). Never at a road's own end (its end may be the only way to a town's gate road).
    */
   static final double WIDE = 24.0;
   static final double BRIDGE = 96.0;
   /** How far past the other road's middle a bend runs (so the pavings overlap). */
   static final double OVERLAP = 2.0;
   /** The points are looked up on cells this many blocks across. */
   static final int CELL = 16;
   /**
    * LIST-40 1n.4 (the user's screenshot of 2026-11-26 by market town #150, "fix overlapping bridges, they shouldnt
    * overlap"): two roads routed down one bank together crossed the river on two stone bridges side by side, their decks
    * overlapping, and parted on the far bank: a bridge's points had no partner here (a bridge's deck stands high on its
    * ramps, a bend is laid on the ground), so the lesser road kept its own bridge. Now a lesser road's bridge with a
    * greater road's bridge beside it (middles within SHARE, at a slant of 60 degrees at most, at any height) is not built:
    * the lesser road is cut from a ground point before its bridge to one after, each beside a ground point of that greater
    * road, and bends into it there, so both cross on the greater road's one bridge. And a junction is kept off the bridge
    * of the road it lies on (RoadPlan.snap): a road joining there ran under its deck. Per-thread switch for the tests
    * (off: as before; RoadPlan reads it as it is made).
    */
   public static final ThreadLocal<Boolean> SHARE_BRIDGES = ThreadLocal.withInitial(() -> true);
   /** 1n.4: bridges whose middles come this close share one: the two widest decks (a royal road's long bridge, 6.5 each side) and a block. */
   static final double SHARE = 14.0;
   /** 1n.4: a bend onto a greater road beside a shared bridge meets it this many points (blocks) at least off its ramp. */
   static final int CLEAR = (int)Math.ceil(OVERLAP) + 1;
   /**
    * 1n.4: on each bank a lesser road's ground point may be this far from the greater road's to bend into it there (more
    * than WIDE: two bridges side by side may land apart, as two lanes did 28 blocks apart in seed 3's 8192 world).
    */
   static final double ASHORE = 32.0;
   /**
    * Which points of a greater road a lesser one's may be beside: on the ground at about its height, on a bridge at any
    * height, or on the ground at about its height at least CLEAR points off a bridge's ramp (1n.4).
    */
   private static final int ON_GROUND = 0;
   private static final int ON_BRIDGE = 1;
   private static final int ON_CLEAR = 2;

   /**
    * The roads to build: the kept pieces of every road and the bends, what was merged, and where each stretch merged starts
    * ({x, z}); `shared` the lesser roads' bridges left out for the greater road's beside them, `left` those kept as no
    * ground was found beside the greater road on both banks (1n.4).
    */
   public record Result(List<RoadLine> lines, int stretches, int bends, double cut, List<double[]> spots, int shared, int left) {
   }

   private RoadMerge() {
   }

   public static Result merge(List<RoadLine> given, TerrainSource land) {
      // (1n.4's switch, read on the calling thread.)
      boolean share = SHARE_BRIDGES.get();
      int[] bridges = new int[2];
      // (6e: no road across water wider than a town bridge; one that found no way round ends at each shore.)
      List<RoadLine> roads = WideWater.cut(given, land);
      int n = roads.size();
      double[] length = new double[n];
      for (int k = 0; k < n; k++) {
         length[k] = roads.get(k).length();
      }

      // The greater roads first (class, then the longer; then the order given, so the result never changes).
      Integer[] order = new Integer[n];
      for (int k = 0; k < n; k++) {
         order[k] = k;
      }

      Arrays.sort(order, (a, b) -> {
         int c = Integer.compare(roads.get(a).cls.ordinal(), roads.get(b).cls.ordinal());
         if (c != 0) {
            return c;
         }

         c = Double.compare(length[b], length[a]);
         return c != 0 ? c : Integer.compare(a, b);
      });
      RoadLine[] line = new RoadLine[n];
      double[][] tx = new double[n][];
      double[][] tz = new double[n][];
      boolean[][] gap = new boolean[n][];
      for (int r = 0; r < n; r++) {
         line[r] = roads.get(order[r]);
         int size = line[r].size();
         tx[r] = new double[size];
         tz[r] = new double[size];
         gap[r] = new boolean[size];
         for (int i = 0; i < size; i++) {
            int a = Math.max(0, i - 1);
            int b = Math.min(size - 1, i + 1);
            double dx = line[r].x[b] - line[r].x[a];
            double dz = line[r].z[b] - line[r].z[a];
            double d = Fast.hypot(dx, dz);
            tx[r][i] = d < 1e-9 ? 0.0 : dx / d;
            tz[r][i] = d < 1e-9 ? 0.0 : dz / d;
         }
      }

      // Each road's points go on the grid once it is done: a road is only looked at against the greater ones.
      Map<Long, List<int[]>> grid = new HashMap<>();
      double cos = Math.cos(Math.toRadians(SHALLOW));
      int stretches = 0;
      double cut = 0.0;
      List<RoadLine> bends = new ArrayList<>();
      List<double[]> spots = new ArrayList<>();
      for (int r = 0; r < n; r++) {
         RoadLine l = line[r];
         int size = l.size();
         int[][] partner = new int[size][];
         if (r > 0) {
            for (int i = 0; i < size; i++) {
               // (Never on a bridge, this road's or the other's: a bridge's deck stands high on its ramps, and a bend's
               // heights run straight from one road to the other, laid on the ground; step 6. Two bridges side by side
               // are shared below, 1n.4, the bends on the ground beyond them.)
               partner[i] = Profile.bridged(l.flag[i]) ? null : near(l.x[i], l.z[i], l.y[i], tx[r][i], tz[r][i], grid, line, tx, tz, gap, cos, CLOSE);
            }
         }

         // The stretches running together ({first, last} points)...
         List<int[]> together = new ArrayList<>();
         int i = 0;
         while (i < size) {
            if (partner[i] == null) {
               i++;
               continue;
            }

            int j = i;
            while (j + 1 < size && partner[j + 1] != null) {
               j++;
            }

            if (along(l, i, j) >= TOGETHER) {
               together.add(new int[]{i, j});
            }

            i = j + 1;
         }

         // (1n.4: round each of its bridges beside a greater road's bridge, however short, joined with the stretches it
         // meets: both roads cross on the greater one's bridge.)
         if (share && r > 0) {
            together.addAll(shared(l, r, partner, grid, line, tx, tz, gap, land, bridges));
            together.sort((p, q) -> Integer.compare(p[0], q[0]));
            List<int[]> joined = new ArrayList<>();
            for (int[] t : together) {
               int[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
               if (last != null && t[0] <= last[1] + 1) {
                  last[1] = Math.max(last[1], t[1]);
               } else {
                  joined.add(t);
               }
            }

            together = joined;
         }

         // ...joined across a short run that strays off but stays near (see WIDE).
         double loose = Math.cos(Math.toRadians(60.0));
         for (int k = together.size() - 1; k > 0; k--) {
            int a = together.get(k - 1)[1] + 1;
            int b = together.get(k)[0] - 1;
            boolean near = along(l, a - 1, b + 1) <= BRIDGE;
            for (int q = a; near && q <= b; q++) {
               near = !Profile.bridged(l.flag[q]) && near(l.x[q], l.z[q], l.y[q], tx[r][q], tz[r][q], grid, line, tx, tz, gap, loose, WIDE) != null;
            }

            if (near) {
               together.get(k - 1)[1] = together.get(k)[1];
               together.remove(k);
            }
         }

         for (int[] t : together) {
            // (A bend starts on the ground: where this road's own bridge ends right before the stretch, the stretch a
            // point shorter.)
            if (t[0] > 0 && Profile.bridged(l.flag[t[0] - 1]) && t[0] < t[1]) {
               t[0]++;
            }

            if (t[1] < size - 1 && Profile.bridged(l.flag[t[1] + 1]) && t[1] > t[0]) {
               t[1]--;
            }

            i = t[0];
            int j = t[1];
            double along = along(l, i, j);
            Arrays.fill(gap[r], i, j + 1, true);
            stretches++;
            cut += along;
            spots.add(new double[]{l.x[i], l.z[i]});
            // Into the other road where this one comes up to it, and out of it where it leaves.
            if (i > 0) {
               RoadLine b = bend(l, i - 1, tx[r][i - 1], tz[r][i - 1], partner[i], line, tx, tz, land);
               if (b != null) {
                  bends.add(b);
               }
            }

            if (j < size - 1) {
               RoadLine b = bend(l, j + 1, -tx[r][j + 1], -tz[r][j + 1], partner[j], line, tx, tz, land);
               if (b != null) {
                  bends.add(b);
               }
            }
         }

         for (int k = 0; k < size; k++) {
            grid.computeIfAbsent(cell(l.x[k], l.z[k]), c -> new ArrayList<>()).add(new int[]{r, k});
         }
      }

      // The kept pieces, each a line of its own, in the order the roads were given; then the bends.
      List<RoadLine> out = new ArrayList<>();
      int[] rank = new int[n];
      for (int r = 0; r < n; r++) {
         rank[order[r]] = r;
      }

      for (int k = 0; k < n; k++) {
         int r = rank[k];
         int size = line[r].size();
         int a = 0;
         while (a < size) {
            if (gap[r][a]) {
               a++;
               continue;
            }

            int b = a;
            while (b + 1 < size && !gap[r][b + 1]) {
               b++;
            }

            if (b == a && size > 1) {
               // (One point left between two merged stretches, or at an end: nothing to build.)
               a = b + 1;
               continue;
            }

            out.add(a == 0 && b == size - 1 ? line[r] : piece(line[r], a, b));
            a = b + 1;
         }
      }

      out.addAll(bends);
      // (LIST-41 1o.3: a road ending on another at another height is graded onto it, RoadJoins.)
      return new Result(RoadJoins.grade(out), stretches, bends.size(), cut, spots, bridges[0], bridges[1]);
   }

   /**
    * 1n.4: the stretches ({first, last} points) to cut round each bridge of the lesser road `l` (rank r) with a greater
    * road's bridge beside it (middles within SHARE, at a slant of 60 degrees at most): from a ground point before it beside a
    * ground point of that greater road to one after it (ashore), their bends' ends set in `partner`. `count` gets
    * {shared, left}: a bridge with none such on a bank is left as it was.
    */
   private static List<int[]> shared(RoadLine l, int r, int[][] partner, Map<Long, List<int[]>> grid, RoadLine[] line, double[][] tx, double[][] tz,
      boolean[][] gap, TerrainSource land, int[] count) {
      List<int[]> out = new ArrayList<>();
      int size = l.size();
      // (As loose as the strays': two bridges meeting at a slant on a bank overlap too, and the bends' checks below keep
      // the ones the lesser road cannot leave for.)
      double cos = Math.cos(Math.toRadians(60.0));
      int a = 0;
      while (a < size) {
         if (!Profile.bridged(l.flag[a])) {
            a++;
            continue;
         }

         int b = a;
         while (b + 1 < size && Profile.bridged(l.flag[b + 1])) {
            b++;
         }

         int[] by = null;
         for (int k = a; k <= b && by == null; k++) {
            by = near(l.x[k], l.z[k], l.y[k], tx[r][k], tz[r][k], grid, line, tx, tz, gap, cos, SHARE, ON_BRIDGE, -1);
         }

         if (by != null) {
            int[] before = ashore(l, r, a - 1, -1, by[0], grid, line, tx, tz, gap, land);
            int[] after = before == null ? null : ashore(l, r, b + 1, 1, by[0], grid, line, tx, tz, gap, land);
            if (after != null) {
               partner[before[0]] = new int[]{before[1], before[2]};
               partner[after[0]] = new int[]{after[1], after[2]};
               out.add(new int[]{before[0], after[0]});
               count[0]++;
            } else {
               count[1]++;
            }
         }

         a = b + 1;
      }

      return out;
   }

   /**
    * 1n.4: from point `from` of a lesser road (rank r), stepping `step` (-1 back, 1 on) away from its bridge, the first
    * ground point k within BRIDGE blocks beside a ground point of greater road `rank` at about its height, off its ramps
    * (within ASHORE, in about its direction, as the strays) whose bend from the point past it (k + step) onto that road
    * runs toward the bridge (not back on itself) over dry land: {k, rank, the greater road's point}; null where there is
    * none. It walks on across another bridge of its only where that one too has a bridge of the greater road beside it.
    */
   private static int[] ashore(RoadLine l, int r, int from, int step, int rank, Map<Long, List<int[]>> grid, RoadLine[] line, double[][] tx, double[][] tz,
      boolean[][] gap, TerrainSource land) {
      double loose = Math.cos(Math.toRadians(60.0));
      double walked = 0.0;
      for (int k = from; k >= 0 && k < l.size() && k + step >= 0 && k + step < l.size() && walked <= BRIDGE; k += step) {
         if (k != from) {
            walked += Fast.hypot(l.x[k] - l.x[k - step], l.z[k] - l.z[k - step]);
         }

         if (Profile.bridged(l.flag[k])) {
            if (near(l.x[k], l.z[k], l.y[k], tx[r][k], tz[r][k], grid, line, tx, tz, gap, loose, SHARE, ON_BRIDGE, rank) == null) {
               return null;
            }

            continue;
         }

         int e = k + step;
         if (Profile.bridged(l.flag[e])) {
            continue;
         }

         // (The bend runs OVERLAP on along the greater road: off its ramp, laid on the ground. The nearest point off the
         // ramp: where the two bridges land apart, the greater road's point nearest is where its ramp ends.)
         int[] p = near(l.x[k], l.z[k], l.y[k], tx[r][k], tz[r][k], grid, line, tx, tz, gap, loose, ASHORE, ON_CLEAR, rank);
         if (p == null) {
            continue;
         }

         RoadLine o = line[p[0]];
         // (Heading from e toward the stretch cut: the bend must run on that way to the greater road, not turn back.)
         double ux = -step * tx[r][e];
         double uz = -step * tz[r][e];
         if ((o.x[p[1]] - l.x[e]) * ux + (o.z[p[1]] - l.z[e]) * uz <= 0.0) {
            continue;
         }

         RoadLine b = bend(l, e, ux, uz, p, line, tx, tz, land);
         if (b != null && wet(b, land)) {
            continue;
         }

         return new int[]{k, p[0], p[1]};
      }

      return null;
   }

   /** Whether point i of a line is within CLEAR points of a bridged one (1n.4). */
   private static boolean ramp(RoadLine o, int i) {
      for (int q = Math.max(0, i - CLEAR); q <= Math.min(o.size() - 1, i + CLEAR); q++) {
         if (Profile.bridged(o.flag[q])) {
            return true;
         }
      }

      return false;
   }

   /** Whether any point of a line is over water (1n.4: a bend is laid on the ground). */
   private static boolean wet(RoadLine b, TerrainSource land) {
      for (int k = 0; k < b.size(); k++) {
         if (land.water(b.x[k], b.z[k])) {
            return true;
         }
      }

      return false;
   }

   /** Blocks along a line from point a to point b. */
   private static double along(RoadLine l, int a, int b) {
      double d = 0.0;
      for (int k = Math.max(0, a); k < Math.min(l.size() - 1, b); k++) {
         d += Fast.hypot(l.x[k + 1] - l.x[k], l.z[k + 1] - l.z[k]);
      }

      return d;
   }

   /** {rank, point} of the nearest point of a greater road, not cut itself, within `radius`, level and alongside; or null. */
   private static int[] near(double x, double z, double y, double ux, double uz, Map<Long, List<int[]>> grid, RoadLine[] line, double[][] tx, double[][] tz,
      boolean[][] gap, double cos, double radius) {
      return near(x, z, y, ux, uz, grid, line, tx, tz, gap, cos, radius, ON_GROUND, -1);
   }

   /**
    * As above, `on` the ground (at about the height y), a bridge (at any height) or the ground off a ramp (ON_CLEAR) (1n.4),
    * of the road of rank `rank` only (-1 any).
    */
   private static int[] near(double x, double z, double y, double ux, double uz, Map<Long, List<int[]>> grid, RoadLine[] line, double[][] tx, double[][] tz,
      boolean[][] gap, double cos, double radius, int on, int rank) {
      int[] best = null;
      double bestD = radius * radius;
      int cx = Math.floorDiv((int)Math.floor(x), CELL);
      int cz = Math.floorDiv((int)Math.floor(z), CELL);
      int reach = (int)Math.ceil(radius / CELL);
      for (int dx = -reach; dx <= reach; dx++) {
         for (int dz = -reach; dz <= reach; dz++) {
            List<int[]> here = grid.get(key(cx + dx, cz + dz));
            if (here == null) {
               continue;
            }

            for (int[] p : here) {
               if (rank >= 0 && p[0] != rank) {
                  continue;
               }

               RoadLine o = line[p[0]];
               double ex = o.x[p[1]] - x;
               double ez = o.z[p[1]] - z;
               double d = ex * ex + ez * ez;
               boolean bridged = Profile.bridged(o.flag[p[1]]);
               if (d >= bestD || gap[p[0]][p[1]] || bridged != (on == ON_BRIDGE) || on != ON_BRIDGE && Math.abs(o.y[p[1]] - y) > SAME_HEIGHT
                  || Math.abs(tx[p[0]][p[1]] * ux + tz[p[0]][p[1]] * uz) < cos || on == ON_CLEAR && ramp(o, p[1])) {
                  continue;
               }

               bestD = d;
               best = p;
            }
         }
      }

      return best;
   }

   /**
    * A short curve from point `from` of a road (heading ux, uz: toward the stretch cut) onto the other road at `onto`: it
    * arrives half-way between its own way there and the other road's, and runs OVERLAP past the other's middle. Its
    * heights run from the one to the other; the land under it read.
    */
   private static RoadLine bend(RoadLine l, int from, double ux, double uz, int[] onto, RoadLine[] line, double[][] tx, double[][] tz, TerrainSource land) {
      RoadLine o = line[onto[0]];
      double ax = l.x[from];
      double az = l.z[from];
      double bx = o.x[onto[1]];
      double bz = o.z[onto[1]];
      double dx = bx - ax;
      double dz = bz - az;
      double len = Fast.hypot(dx, dz);
      if (len < 1.0) {
         return null;
      }

      double vx = dx / len;
      double vz = dz / len;
      double kx = tx[onto[0]][onto[1]];
      double kz = tz[onto[0]][onto[1]];
      if (kx * vx + kz * vz < 0.0) {
         kx = -kx;
         kz = -kz;
      }

      double mx = vx + kx;
      double mz = vz + kz;
      double m = Fast.hypot(mx, mz);
      mx = m < 1e-6 ? vx : mx / m;
      mz = m < 1e-6 ? vz : mz / m;
      double sx = Fast.hypot(ux, uz) < 1e-6 ? vx : ux;
      double sz = Fast.hypot(ux, uz) < 1e-6 ? vz : uz;
      // A cubic from A (leaving along s) to B (arriving along m), then OVERLAP straight on.
      double p1x = ax + sx * len / 3.0;
      double p1z = az + sz * len / 3.0;
      double p2x = bx - mx * len / 3.0;
      double p2z = bz - mz * len / 3.0;
      int steps = Math.max(2, (int)Math.ceil(len));
      int extra = (int)Math.ceil(OVERLAP);
      int size = steps + 1 + extra;
      double[] x = new double[size];
      double[] z = new double[size];
      double[] y = new double[size];
      double[] ground = new double[size];
      byte[] flag = new byte[size];
      double ay = l.y[from];
      double by = o.y[onto[1]];
      for (int k = 0; k <= steps; k++) {
         double t = k / (double)steps;
         double u = 1.0 - t;
         x[k] = u * u * u * ax + 3 * u * u * t * p1x + 3 * u * t * t * p2x + t * t * t * bx;
         z[k] = u * u * u * az + 3 * u * u * t * p1z + 3 * u * t * t * p2z + t * t * t * bz;
         y[k] = Math.round((ay + (by - ay) * t) * 2.0) / 2.0;
      }

      for (int k = 1; k <= extra; k++) {
         x[steps + k] = bx + mx * OVERLAP * k / extra;
         z[steps + k] = bz + mz * OVERLAP * k / extra;
         y[steps + k] = Math.round(by * 2.0) / 2.0;
      }

      for (int k = 0; k < size; k++) {
         ground[k] = land.height(x[k], z[k]);
         flag[k] = Profile.GROUND;
      }

      return new RoadLine(l.cls, x, z, y, ground, flag);
   }

   /** Points a to b (inclusive) of a line, as a line of their own. */
   static RoadLine piece(RoadLine l, int a, int b) {
      return new RoadLine(l.cls, Arrays.copyOfRange(l.x, a, b + 1), Arrays.copyOfRange(l.z, a, b + 1), Arrays.copyOfRange(l.y, a, b + 1),
         Arrays.copyOfRange(l.ground, a, b + 1), Arrays.copyOfRange(l.flag, a, b + 1));
   }

   private static long cell(double x, double z) {
      return key(Math.floorDiv((int)Math.floor(x), CELL), Math.floorDiv((int)Math.floor(z), CELL));
   }

   private static long key(int cx, int cz) {
      return (long)cx << 32 | cz & 0xFFFFFFFFL;
   }
}
