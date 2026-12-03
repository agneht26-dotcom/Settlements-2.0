/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The streams the plan's land missed (the user's pick of 2026-11-02 after 0y.15, "Keep streams open": lots and yards
 * are not filled over a stream, it runs through town between them, houses moved off it). In game the plan reads the
 * land every 8 blocks, so a stream narrower than that is missed or broken. Where a street's, road's or lane's line
 * crosses water read block by block (TerrainSource.fineWaterSurface) that the coarse land reads as dry, the water is
 * traced from there (and from where a building stands in it) block by block, as far as it runs within the town (at
 * most CAP blocks): its cells are never filled
 * (ChunkLayout.column) and no house stands on them (BuildPlan.offStreams).
 */
final class Streams {
   /** The most blocks of water traced in one settlement (a stream 5 wide through a capital is about 8000). */
   static final int CAP = 30000;
   /**
    * How far the water is traced through water the coarse land saw too (blocks): across the pieces of a stream it read
    * (an 8-block square round each wet sample, crossed slantwise in up to 16), not along a whole river.
    */
   static final int RUN = 24;
   /** How far past the plan's lots and lines the water is traced (blocks). */
   static final double MARGIN = 16.0;

   private Streams() {
   }

   /** A body of water at least this long (or running out of the town) is a stream; shorter, a pond (PondFill's 48). */
   static final double LONG = 48.0;

   /** The stream cells (x << 32 ^ z) of a plan on `terrain`. */
   static Set<Long> find(CityPlan plan, TerrainSource terrain) {
      Set<Long> out = new HashSet<>();
      double[] box = box(plan);
      if (box == null) {
         return out;
      }

      List<long[]> seeds = new java.util.ArrayList<>();
      for (List<List<double[]>> set : List.of(plan.streets(), plan.roads(), plan.lanes())) {
         for (List<double[]> line : set) {
            for (int i = 1; i < line.size(); i++) {
               double[] a = line.get(i - 1);
               double[] b = line.get(i);
               int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
               for (int k = 0; k <= n; k++) {
                  int x = (int)Math.floor(a[0] + (b[0] - a[0]) * k / n);
                  int z = (int)Math.floor(a[1] + (b[1] - a[1]) * k / n);
                  if (wet(terrain, x, z)) {
                     seeds.add(new long[]{x, z, 0});
                  }
               }
            }
         }
      }

      // (And where a building's corners, sides' middles or middle stand in water: a stream no street crosses.)
      for (CityPlan.Plot p : plan.plots()) {
         List<double[]> f = p.footprint();
         if (f == null || f.size() < 3) {
            continue;
         }

         double[] mid = Shapes.centre(f);
         seed(terrain, seeds, mid[0], mid[1]);
         for (int i = 0; i < f.size(); i++) {
            double[] a = f.get(i);
            double[] b = f.get((i + 1) % f.size());
            seed(terrain, seeds, a[0] + (mid[0] - a[0]) * 0.1, a[1] + (mid[1] - a[1]) * 0.1);
            seed(terrain, seeds, (a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0);
         }
      }

      // Each body of water from where a line crosses it, traced four ways through the water read block by block;
      // through water the coarse land saw too at most RUN blocks from water it missed (the stream's pieces it did read,
      // not a whole river). Each block keeps the shortest run it was reached by, traced on again when reached by a
      // shorter one. A body that runs LONG or more, or out of the town, is a stream; a shorter one a pond (filled).
      java.util.Map<Long, Long> runs = new java.util.HashMap<>();
      int traced = 0;
      for (long[] seed : seeds) {
         Long had = runs.get(key((int)seed[0], (int)seed[1]));
         if (had != null && had <= seed[2] || traced >= CAP) {
            continue;
         }

         Set<Long> body = new HashSet<>();
         double[] span = {seed[0], seed[1], seed[0], seed[1]};
         boolean edge = false;
         ArrayDeque<long[]> queue = new ArrayDeque<>();
         queue.add(seed);
         runs.put(key((int)seed[0], (int)seed[1]), seed[2]);
         body.add(key((int)seed[0], (int)seed[1]));
         while (!queue.isEmpty() && traced < CAP) {
            long[] c = queue.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int x = (int)c[0] + d[0];
               int z = (int)c[1] + d[1];
               long run = terrain.water(x + 0.5, z + 0.5) ? c[2] + 1 : 0;
               Long was = runs.get(key(x, z));
               if (run > RUN || was != null && was <= run) {
                  continue;
               }

               if (x < box[0] || z < box[1] || x > box[2] || z > box[3]) {
                  edge |= wet(terrain, x, z);
                  continue;
               }

               runs.put(key(x, z), run);
               if (wet(terrain, x, z)) {
                  traced++;
                  body.add(key(x, z));
                  span[0] = Math.min(span[0], x);
                  span[1] = Math.min(span[1], z);
                  span[2] = Math.max(span[2], x);
                  span[3] = Math.max(span[3], z);
                  queue.add(new long[]{x, z, run});
               } else {
                  runs.put(key(x, z), -1L); // dry: never again
               }
            }
         }

         if (edge || Fast.hypot(span[2] - span[0], span[3] - span[1]) >= LONG) {
            out.addAll(body);
         }
      }

      return out;
   }

   private static void seed(TerrainSource terrain, List<long[]> seeds, double x, double z) {
      int bx = (int)Math.floor(x);
      int bz = (int)Math.floor(z);
      if (wet(terrain, bx, bz)) {
         seeds.add(new long[]{bx, bz, 0});
      }
   }

   static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private static boolean wet(TerrainSource terrain, int x, int z) {
      return !Double.isNaN(terrain.openWaterSurface(x + 0.5, z + 0.5));
   }

   /** The plan's lots and lines, MARGIN round. */
   private static double[] box(CityPlan plan) {
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Plot p : plan.plots()) {
         grow(box, Shapes.box(p.outline()));
      }

      for (List<List<double[]>> set : List.of(plan.streets(), plan.roads(), plan.lanes())) {
         for (List<double[]> line : set) {
            if (!line.isEmpty()) {
               grow(box, Shapes.box(line));
            }
         }
      }

      if (box[0] > box[2]) {
         return null;
      }

      return new double[]{box[0] - MARGIN, box[1] - MARGIN, box[2] + MARGIN, box[3] + MARGIN};
   }

   private static void grow(double[] box, double[] b) {
      box[0] = Math.min(box[0], b[0]);
      box[1] = Math.min(box[1], b[1]);
      box[2] = Math.max(box[2], b[2]);
      box[3] = Math.max(box[3], b[3]);
   }

   /**
    * A terrain whose block-by-block water is read once a point (the streams, the bridges and their shared crossings read
    * the same lines): everything else as `source` gives it.
    */
   static TerrainSource cached(TerrainSource source) {
      // (Keyed by the point as asked: the same lines are walked at the same points.)
      ConcurrentHashMap<List<Double>, Double> fine = new ConcurrentHashMap<>();
      ConcurrentHashMap<List<Double>, Double> open = new ConcurrentHashMap<>();
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return source.height(x, z);
         }

         @Override
         public int seaLevel() {
            return source.seaLevel();
         }

         @Override
         public double waterSurface(double x, double z) {
            return source.waterSurface(x, z);
         }

         @Override
         public double[] sample(double x, double z) {
            return source.sample(x, z);
         }

         @Override
         public double fineWaterSurface(double x, double z) {
            return fine.computeIfAbsent(java.util.List.of(x, z), k -> source.fineWaterSurface(x, z));
         }

         @Override
         public double openWaterSurface(double x, double z) {
            return open.computeIfAbsent(java.util.List.of(x, z), k -> source.openWaterSurface(x, z));
         }

         @Override
         public boolean forest(double x, double z) {
            return source.forest(x, z);
         }

         @Override
         public int climate(double x, double z) {
            return source.climate(x, z);
         }

         @Override
         public boolean ocean(double x, double z) {
            return source.ocean(x, z);
         }

         @Override
         public boolean beach(double x, double z) {
            return source.beach(x, z);
         }

         @Override
         public boolean riverWater(double x, double z) {
            return source.riverWater(x, z);
         }

         @Override
         public boolean frozenOcean(double x, double z) {
            return source.frozenOcean(x, z);
         }

         @Override
         public boolean barren(double x, double z) {
            return source.barren(x, z);
         }

         @Override
         public boolean cold(double x, double z) {
            return source.cold(x, z);
         }

         @Override
         public double slope(double x, double z, double step) {
            return source.slope(x, z, step);
         }

         @Override
         public double waterDepth(double x, double z) {
            return source.waterDepth(x, z);
         }

         // (LIST-40 1n.6: the plan's cave mouths, Caves.find, are read through this.)
         @Override
         public boolean caveMouth(double x, double z, double land) {
            return source.caveMouth(x, z, land);
         }
      };
   }
}
