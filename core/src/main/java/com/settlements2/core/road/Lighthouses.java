/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The 36th list's 1h.7 (the user: "we can also reuse light house structure and use them on ridges that is surrounded by
 * oceans"; their pick of 2026-11-13, docs/picks/list36-roads-2026-11-13.json, "Headlands: every ridge or headland with
 * sea on three sides, at least 1000 blocks apart, a track from the nearest road"): ChatGPT's coastal lighthouse (the
 * towns' waterfront landmark, its 31-block template; the harbour one stays the cities') on the headlands near the roads.
 *
 * A headland is dry land (its whole plot dry and fairly level) from which RAYS rays out to REACH find the sea (an ocean
 * biome's water, not a lake or a river) on SEA_MIN or more, the rest on land, together (the neck to the mainland) and at
 * least one running on land all the way (no island: the track must reach it). Places are tried every STEP blocks within
 * TRACK_MAX of a road, the best first (the most sea round, then the nearest the tip), each APART (the setting) from the
 * others and clear of the towns' land (`free`). Its door faces the neck, where its track comes in (RoadPlan.spur).
 */
public final class Lighthouses {
   /**
    * A lighthouse: its plot's middle x, z, `way` the way from it toward the land (0 north, -z; 1 east, +x; 2 south, +z; 3
    * west, -x), its door and its lane's side, and its seed.
    */
   public record Site(int x, int z, int way, long seed) {
      /** Its plot's box {minX, minZ, maxX, maxZ}, its lane's end with it. */
      public int[] box() {
         int[] w = WAYS[this.way];
         int out = HALF + LANE;
         return new int[]{this.x - HALF + Math.min(0, w[0] * out), this.z - HALF + Math.min(0, w[1] * out), this.x + HALF + Math.max(0, w[0] * out),
            this.z + HALF + Math.max(0, w[1] * out)};
      }

      /** Where its track starts: its lane's end, out from its door. */
      public double[] door() {
         int[] w = WAYS[this.way];
         return new double[]{this.x + 0.5 + w[0] * (HALF + LANE), this.z + 0.5 + w[1] * (HALF + LANE)};
      }
   }

   /** The plot's side: the coastal template's 31 and a block round (Landmarks' room for a "lighthouse", 33). */
   public static final int SIDE = 33;
   static final int HALF = SIDE / 2;
   /**
    * The plot's depth back from its front (the template's 23 and a block round): the 39th list's 1k.37, the user's "trim
    * the extra area around lighthouse structures"; it was the whole SIDE square, a third of it bare grass on the sea's side.
    */
   public static final int DEPTH = 25;
   /** Its lane, from its door out to its track. */
   static final int LANE = 6;
   /** Places tried this many blocks apart; round each one by the sea, a headland looked for FINE apart. */
   static final double STEP = 24.0;
   static final double FINE = 8.0;
   /** The best headland first: the most sea round it, then the nearest its tip; ties by place, so every start finds the same. */
   static final java.util.Comparator<double[]> BEST = (a, b) -> a[2] != b[2] ? Double.compare(b[2], a[2]) : a[3] != b[3] ? Double.compare(a[3], b[3])
      : a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]);
   /** Rays round a place, and how far each looks for the sea. */
   static final int RAYS = 16;
   static final double REACH = 96.0;
   static final double RAY_STEP = 4.0;
   /**
    * "Sea on three sides": this many of the RAYS find the sea. (LIST-38 1j.11, the user: "no light house spawned even thought
    * there wer many occasions wer roads met an ocean." Was 11 of 16, three quarters: the 4096 hold run found 22 headlands in
    * 132249 places and the user's world none worth the name; now 6, a plain shore with the sea round a bay or a point
    * counts, the headlands still first (BEST: the most sea round).)
    */
   static final int SEA_MIN = 6;
   /** Its plot's land at most this many blocks from its highest to its lowest. */
   static final double ROUGH = 10.0;
   /** The land dry this far round its plot (its shaped ground fades out there); the sea looked for past it. */
   static final int SHORE = 6;
   /** No road (but its own track) within this many blocks of its plot. */
   static final double ROAD_GAP = 8.0;
   /** At least this many blocks apart, by default ("at least 1000 blocks apart", the user's pick). */
   public static final int APART = 1000;
   /** At most this many blocks from a road (its track). */
   public static final double TRACK_MAX = 600.0;
   /** The four ways, as RoadFurniture's. */
   static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /**
    * Why places were turned down, for the log (the 4096 hold run of 2026-11-13 found no headland in 132249 places): 0 not
    * by the sea (the sea on fewer than two of the four ways), 1 its middle wet or low, 2 its plot or shore wet, 3 rough,
    * 4 the sea on too few rays, 5 the sea all round (an island), 6 the land in more than one arc, 7 no ray on land all the
    * way, 8 a headland; the rays meeting water: 9 the sea there, 10 an ocean biome only a little further out (the water
    * by the shore read as a beach or the land's biome), 11 other water (a lake or a river).
    */
   public static final java.util.concurrent.atomic.AtomicLongArray WHY = new java.util.concurrent.atomic.AtomicLongArray(12);
   /** Past the water first met, an ocean biome looked for this far out, OUT_STEP apart. */
   static final double OUT = 24.0;
   static final double OUT_STEP = 8.0;

   private Lighthouses() {
   }

   /** What `find` found: the lighthouses, and how many places it tried and found headlands. */
   public record Found(List<Site> sites, int tried, int headlands) {
   }

   /** The lighthouses near these roads, by the settings' spacing (none with them switched off). */
   public static Found find(TerrainSource land, List<RoadLine> lines, Predicate<int[]> free, RoadOptions opts, long seed) {
      return find(land, lines, free, opts, seed, 1);
   }

   /**
    * As find above, the places looked at on `threads` threads (on one, the 4096 hold run of 2026-11-13 took 22 s over
    * its 132249 places, four times that at 8192); the same sites whatever the number.
    */
   public static Found find(TerrainSource land, List<RoadLine> lines, Predicate<int[]> free, RoadOptions opts, long seed, int threads) {
      List<Site> out = new ArrayList<>();
      if (!opts.lighthouses() || lines.isEmpty()) {
         return new Found(out, 0, 0);
      }

      // (The places tried: on a grid, within TRACK_MAX of a road, by cells of the grid marked from the roads' points.)
      java.util.Set<Long> near = new java.util.HashSet<>();
      int reach = (int)Math.ceil(TRACK_MAX / STEP);
      for (RoadLine l : lines) {
         for (int k = 0; k < l.size(); k += 8) {
            int ci = (int)Math.floor(l.x[k] / STEP);
            int cj = (int)Math.floor(l.z[k] / STEP);
            for (int i = ci - reach; i <= ci + reach; i++) {
               for (int j = cj - reach; j <= cj + reach; j++) {
                  if ((i - ci) * (i - ci) + (j - cj) * (j - cj) <= reach * reach) {
                     near.add((long)i << 32 | j & 0xFFFFFFFFL);
                  }
               }
            }
         }
      }

      List<Long> cells = new ArrayList<>(near);
      java.util.Collections.sort(cells);
      // (Each place on its own, BATCH at a time from a shared count, its result kept in its own slot: the same order on
      // any number of threads.)
      double[][] at = new double[cells.size()][];
      java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
      run(() -> {
         for (int k = next.getAndAdd(BATCH); k < cells.size(); k = next.getAndAdd(BATCH)) {
            for (int i = k; i < Math.min(cells.size(), k + BATCH); i++) {
               at[i] = best(land, cells.get(i));
            }
         }
      }, threads);
      List<double[]> found = new ArrayList<>();
      for (double[] h : at) {
         if (h != null) {
            found.add(h);
         }
      }

      found.sort(BEST);
      for (double[] h : found) {
         int x = (int)Math.floor(h[0]);
         int z = (int)Math.floor(h[1]);
         boolean apart = true;
         for (Site s : out) {
            apart &= Fast.hypot(s.x() - x, s.z() - z) >= opts.lighthouseApart();
         }

         Site s = new Site(x, z, (int)h[4], seed ^ ((long)x * 0x9E3779B97F4A7C15L + z));
         if (apart && free.test(s.box()) && clear(lines, s.box(), ROAD_GAP)) {
            out.add(s);
         }
      }

      return new Found(out, cells.size(), found.size());
   }

   /** Places looked at by each thread at a time. */
   private static final int BATCH = 64;

   /**
    * The best headland at a grid place c (its cell i << 32 | j) and round it, or null: a quick look first, the sea on
    * two of the four ways; then a headland looked for at it and round it, FINE apart, the best kept (a 60-wide peninsula
    * fits a plot only within 8 of its middle, between two places).
    */
   private static double[] best(TerrainSource land, long c) {
      double x = ((int)(c >> 32) + 0.5) * STEP;
      double z = ((int)c + 0.5) * STEP;
      if (coastal(land, x, z) < 1) {
         return null;
      }

      double[] best = null;
      for (double ox = -FINE; ox <= FINE; ox += FINE) {
         for (double oz = -FINE; oz <= FINE; oz += FINE) {
            double[] h = headland(land, x + ox, z + oz);
            if (h != null && (best == null || BEST.compare(h, best) < 0)) {
               best = h;
            }
         }
      }

      return best;
   }

   /** The work run on `threads` threads (here on one), each running it whole, till all are done. */
   private static void run(Runnable work, int threads) {
      if (threads <= 1) {
         work.run();
         return;
      }

      java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
         Thread t = new Thread(r, "Settlements2-lighthouses");
         t.setDaemon(true);
         return t;
      });
      try {
         List<java.util.concurrent.Future<?>> all = new ArrayList<>();
         for (int t = 0; t < threads; t++) {
            all.add(pool.submit(work));
         }

         for (java.util.concurrent.Future<?> f : all) {
            f.get();
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new IllegalStateException("the lighthouse search stopped", e);
      } catch (java.util.concurrent.ExecutionException e) {
         throw new IllegalStateException("the lighthouse search failed", e.getCause());
      } finally {
         pool.shutdownNow();
      }
   }

   /** Whether no point of these roads lies within `gap` of a box {minX, minZ, maxX, maxZ}. */
   static boolean clear(List<RoadLine> lines, int[] b, double gap) {
      for (RoadLine l : lines) {
         for (int k = 0; k < l.size(); k++) {
            if (l.x[k] >= b[0] - gap && l.x[k] <= b[2] + 1 + gap && l.z[k] >= b[1] - gap && l.z[k] <= b[3] + 1 + gap) {
               return false;
            }
         }
      }

      return true;
   }

   /**
    * The headland at x, z: {x, z, rays finding the sea, the sea's mean distance along them, the way to the land}, or null
    * where it is none (wet, rough, too little sea round it, an island, or its land on more than one side).
    */
   static double[] headland(TerrainSource land, double x, double z) {
      int sea = land.seaLevel();
      // (A quick look first: the sea on two of the four ways, or no ray of the sixteen would find it on eleven.)
      if (coastal(land, x, z) < 1) {
         WHY.incrementAndGet(0);
         return null;
      }

      if (land.unfit(x, z) || land.height(x, z) < sea + 1.0) {
         WHY.incrementAndGet(1);
         return null;
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double dx = -HALF - SHORE; dx <= HALF + SHORE; dx += 4.0) {
         for (double dz = -HALF - SHORE; dz <= HALF + SHORE; dz += 4.0) {
            if (land.unfit(x + dx, z + dz)) {
               WHY.incrementAndGet(2);
               return null;
            }

            if (Math.abs(dx) <= HALF && Math.abs(dz) <= HALF) {
               double y = land.height(x + dx, z + dz);
               lo = Math.min(lo, y);
               hi = Math.max(hi, y);
            }
         }
      }

      if (hi - lo > ROUGH || lo < sea + 1.0) {
         WHY.incrementAndGet(3);
         return null;
      }

      boolean[] wet = new boolean[RAYS];
      int found = 0;
      int open = 0;
      double far = 0.0;
      double lx = 0.0;
      double lz = 0.0;
      for (int r = 0; r < RAYS; r++) {
         double a = 2.0 * Math.PI * r / RAYS;
         double ux = Math.cos(a);
         double uz = Math.sin(a);
         double d = seaAlong(land, x, z, ux, uz);
         if (d >= 0.0) {
            wet[r] = true;
            found++;
            far += d;
         } else {
            lx += ux;
            lz += uz;
            open += d == -1.0 ? 1 : 0;
         }
      }

      // (The land rays together, one arc: the sea on the rest; and one at least on land to REACH, the way in.)
      int changes = 0;
      for (int r = 0; r < RAYS; r++) {
         changes += wet[r] != wet[(r + 1) % RAYS] ? 1 : 0;
      }

      int why = found < SEA_MIN ? 4 : found == RAYS ? 5 : changes != 2 ? 6 : open == 0 ? 7 : 8;
      WHY.incrementAndGet(why);
      if (why != 8) {
         return null;
      }

      int way = Math.abs(lx) >= Math.abs(lz) ? lx > 0.0 ? 1 : 3 : lz > 0.0 ? 2 : 0;
      return new double[]{x, z, found, far / found, way};
   }

   /** On how many of the four ways from x, z the sea is met within REACH. */
   private static int coastal(TerrainSource land, double x, double z) {
      int n = 0;
      for (int[] w : WAYS) {
         n += seaAlong(land, x, z, w[0], w[1]) >= 0.0 ? 1 : 0;
      }

      return n;
   }

   /**
    * How far along a ray from x, z (from its shore past the plot's edge) the sea is first met, or -1 where the ray runs on
    * land to REACH, -2 where it meets other water first (a lake or a river: not the sea's side). The water first met is
    * the sea where it, or the water up to OUT past it, lies in an ocean biome (by the shore the biome may be a beach's).
    */
   private static double seaAlong(TerrainSource land, double x, double z, double ux, double uz) {
      for (double d = HALF + SHORE; d <= REACH; d += RAY_STEP) {
         double px = x + ux * d;
         double pz = z + uz * d;
         if (land.water(px, pz)) {
            if (land.ocean(px, pz)) {
               WHY.incrementAndGet(9);
               return d;
            }

            for (double o = OUT_STEP; o <= OUT; o += OUT_STEP) {
               double qx = px + ux * o;
               double qz = pz + uz * o;
               if (land.water(qx, qz) && land.ocean(qx, qz)) {
                  WHY.incrementAndGet(10);
                  return d;
               }
            }

            WHY.incrementAndGet(11);
            return -2.0;
         }
      }

      return -1.0;
   }

   /**
   * A lighthouse's plan: the lighthouse's plot (Landmarks' "lighthouse", a SIDE square, its front to the land) and its
   * lane out from its door, LANE long, where its track begins. Tier "hamlet", as the roadside inns'.
   */
   public static CityPlan plan(Site s) {
      int[] w = WAYS[s.way()];
      double x0 = s.x() - HALF;
      double z0 = s.z() - HALF;
      double x1 = s.x() + HALF + 1.0;
      double z1 = s.z() + HALF + 1.0;
      // (DEPTH back from its front, on the land's side; the rest of its square, toward the sea, the land as it lies.)
      switch (s.way()) {
         case 0 -> z1 = z0 + DEPTH;
         case 1 -> x0 = x1 - DEPTH;
         case 2 -> z0 = z1 - DEPTH;
         default -> x1 = x0 + DEPTH;
      }

      List<double[]> foot = List.of(new double[]{x0, z0}, new double[]{x1, z0}, new double[]{x1, z1}, new double[]{x0, z1});
      List<double[]> outline = List.of(new double[]{x0 - 1.0, z0 - 1.0}, new double[]{x1 + 1.0, z0 - 1.0}, new double[]{x1 + 1.0, z1 + 1.0},
         new double[]{x0 - 1.0, z1 + 1.0});
      // (The front: the plot's edge on the land's side, its corners in order along it.)
      List<double[]> front = switch (s.way()) {
         case 0 -> List.of(new double[]{x0, z0}, new double[]{x1, z0});
         case 1 -> List.of(new double[]{x1, z0}, new double[]{x1, z1});
         case 2 -> List.of(new double[]{x1, z1}, new double[]{x0, z1});
         default -> List.of(new double[]{x0, z1}, new double[]{x0, z0});
      };
      CityPlan.Plot plot = new CityPlan.Plot("landmark", "lighthouse", null, 1, "farm", outline, front, "none", foot, List.of());
      double mx = s.x() + 0.5;
      double mz = s.z() + 0.5;
      List<double[]> lane = List.of(new double[]{mx + w[0] * (HALF + 1.0), mz + w[1] * (HALF + 1.0)}, s.door());
      return new CityPlan("settlements2:lighthouse", "hamlet", mx, mz, 2.75, List.of(), List.of(lane), List.of(), List.of(), List.of(), List.of(), List.of(plot),
         List.of(), List.of(), List.of());
   }

   /** Whether a box {minX, minZ, maxX, maxZ} meets one of these lighthouses' (the inns and camps keep off them). */
   public static boolean meets(List<Site> sites, double[] b, double gap) {
      for (Site s : sites) {
         int[] o = s.box();
         if (b[0] - gap <= o[2] && b[2] + gap >= o[0] && b[1] - gap <= o[3] && b[3] + gap >= o[1]) {
            return true;
         }
      }

      return false;
   }

   /** The sites as numbers to save with the world: x, z, way, then the seed's halves, per site. */
   public static int[] encode(List<Site> sites) {
      int[] out = new int[sites.size() * 5];
      for (int k = 0; k < sites.size(); k++) {
         Site s = sites.get(k);
         out[k * 5] = s.x();
         out[k * 5 + 1] = s.z();
         out[k * 5 + 2] = s.way();
         out[k * 5 + 3] = (int)(s.seed() >>> 32);
         out[k * 5 + 4] = (int)s.seed();
      }

      return out;
   }

   public static List<Site> decode(int[] data) {
      List<Site> out = new ArrayList<>();
      for (int k = 0; data != null && k + 4 < data.length; k += 5) {
         out.add(new Site(data[k], data[k + 1], data[k + 2], (long)data[k + 3] << 32 | data[k + 4] & 0xFFFFFFFFL));
      }

      return out;
   }
}
