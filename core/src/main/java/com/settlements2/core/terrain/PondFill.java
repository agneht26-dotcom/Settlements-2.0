/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import com.settlements2.core.Fast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Another terrain with a settlement's small ponds and lakes filled in (user, 2026-10-13: "if the water body near the
 * bigger settlement is small, just fill the water body instead"). The water round the site is read on a grid; every
 * body of water that lies wholly within `radius` of the site (not the sea, not a river running through) and is no
 * larger than `maxArea` square blocks reads as dry land at its water level. The planner then lays town over it, and
 * the builder fills the water in. Small bodies close together are taken as one (a narrow river read every eight
 * blocks is a broken line): it is filled only if compact.
 */
public final class PondFill implements TerrainSource {
   private static final double STEP = 8.0;
   private final TerrainSource source;
   private final double minX;
   private final double minZ;
   private final int n;
   /** For each grid point, the water level it is filled to, or NaN where nothing is filled. */
   private final float[] filled;
   private final int ponds;

   private PondFill(TerrainSource source, double x, double z, double radius, double maxArea) {
      this.source = source;
      this.n = (int)Math.ceil(radius * 2.0 / STEP) + 1;
      this.minX = x - radius;
      this.minZ = z - radius;
      int count = this.n * this.n;
      boolean[] wet = new boolean[count];
      for (int i = 0; i < this.n; i++) {
         for (int j = 0; j < this.n; j++) {
            wet[i * this.n + j] = source.water(this.minX + i * STEP, this.minZ + j * STEP);
         }
      }

      this.filled = new float[count];
      Arrays.fill(this.filled, Float.NaN);
      // The bodies of water as read (eight ways): their cells, size, level, and whether they reach the circle's edge.
      int[] body = new int[count];
      Arrays.fill(body, -1);
      List<int[]> cellsOf = new ArrayList<>();
      List<Double> levels = new ArrayList<>();
      List<Boolean> opens = new ArrayList<>();
      for (int s0 = 0; s0 < count; s0++) {
         if (!wet[s0] || body[s0] >= 0) {
            continue;
         }

         int id = cellsOf.size();
         List<Integer> cells = new ArrayList<>();
         boolean open = false;
         double level = -Double.MAX_VALUE;
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         queue.add(s0);
         body[s0] = id;
         while (!queue.isEmpty()) {
            int c = queue.poll();
            cells.add(c);
            int i = c / this.n;
            int j = c % this.n;
            double px = this.minX + i * STEP;
            double pz = this.minZ + j * STEP;
            open |= Fast.hypot(px - x, pz - z) > radius - STEP || i == 0 || j == 0 || i == this.n - 1 || j == this.n - 1;
            level = Math.max(level, source.waterSurface(px, pz));
            for (int a = Math.max(0, i - 1); a <= Math.min(this.n - 1, i + 1); a++) {
               for (int b = Math.max(0, j - 1); b <= Math.min(this.n - 1, j + 1); b++) {
                  if (wet[a * this.n + b] && body[a * this.n + b] < 0) {
                     body[a * this.n + b] = id;
                     queue.add(a * this.n + b);
                  }
               }
            }
         }

         cellsOf.add(cells.stream().mapToInt(Integer::intValue).toArray());
         levels.add(level);
         opens.add(open);
      }

      // Small bodies a sample apart are chained (a narrow river read every eight blocks is a broken line of small
      // bodies): a chain is filled only if it is compact (under 48 blocks across), small and inside the circle. A
      // small pond beside the sea or a big lake is still filled; the big water never is.
      int bodies = cellsOf.size();
      int maxCells = (int)Math.floor(maxArea / (STEP * STEP));
      int[] chain = new int[bodies];
      for (int b = 0; b < bodies; b++) {
         chain[b] = b;
      }

      for (int b = 0; b < bodies; b++) {
         if (cellsOf.get(b).length > maxCells) {
            continue;
         }

         for (int c : cellsOf.get(b)) {
            int i = c / this.n;
            int j = c % this.n;
            for (int a = Math.max(0, i - 2); a <= Math.min(this.n - 1, i + 2); a++) {
               for (int k = Math.max(0, j - 2); k <= Math.min(this.n - 1, j + 2); k++) {
                  int o = body[a * this.n + k];
                  if (o >= 0 && o != b && cellsOf.get(o).length <= maxCells) {
                     union(chain, b, o);
                  }
               }
            }
         }
      }

      java.util.Map<Integer, List<Integer>> chains = new java.util.HashMap<>();
      for (int b = 0; b < bodies; b++) {
         if (cellsOf.get(b).length <= maxCells) {
            chains.computeIfAbsent(find(chain, b), k -> new ArrayList<>()).add(b);
         }
      }

      int found = 0;
      for (List<Integer> members : chains.values()) {
         int area = 0;
         boolean open = false;
         int i0 = Integer.MAX_VALUE;
         int i1 = Integer.MIN_VALUE;
         int j0 = Integer.MAX_VALUE;
         int j1 = Integer.MIN_VALUE;
         for (int b : members) {
            area += cellsOf.get(b).length;
            open |= opens.get(b);
            for (int c : cellsOf.get(b)) {
               i0 = Math.min(i0, c / this.n);
               i1 = Math.max(i1, c / this.n);
               j0 = Math.min(j0, c % this.n);
               j1 = Math.max(j1, c % this.n);
            }
         }

         double across = Math.max(i1 - i0, j1 - j0) * STEP;
         if (open || area > maxCells || across >= 48.0) {
            continue;
         }

         for (int b : members) {
            found++;
            for (int c : cellsOf.get(b)) {
               this.filled[c] = levels.get(b).floatValue();
            }
         }
      }

      this.ponds = found;
   }

   private static int find(int[] parent, int a) {
      while (parent[a] != a) {
         parent[a] = parent[parent[a]];
         a = parent[a];
      }

      return a;
   }

   private static void union(int[] parent, int a, int b) {
      parent[find(parent, a)] = find(parent, b);
   }

   /** The land round (x, z) with the water bodies of at most `maxArea` square blocks within `radius` filled in. */
   public static PondFill of(TerrainSource source, double x, double z, double radius, double maxArea) {
      return new PondFill(source, x, z, radius, maxArea);
   }

   /** How many ponds were filled. */
   public int ponds() {
      return this.ponds;
   }

   /** The level a point is filled to, or NaN (the nearest grid point decides, as water does on the planner's grid). */
   private float level(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      if (i < 0 || j < 0 || i >= this.n || j >= this.n) {
         return Float.NaN;
      }

      return this.filled[i * this.n + j];
   }

   @Override
   public double height(double x, double z) {
      float l = this.level(x, z);
      double h = this.source.height(x, z);
      return Float.isNaN(l) ? h : Math.max(h, l);
   }

   @Override
   public int seaLevel() {
      return this.source.seaLevel();
   }

   @Override
   public boolean forest(double x, double z) {
      return this.source.forest(x, z);
   }

   @Override
   public int climate(double x, double z) {
      return this.source.climate(x, z);
   }

   @Override
   public boolean ocean(double x, double z) {
      return this.source.ocean(x, z);
   }

   @Override
   public boolean beach(double x, double z) {
      return this.source.beach(x, z);
   }

   @Override
   public boolean riverWater(double x, double z) {
      return this.source.riverWater(x, z);
   }

   @Override
   public boolean frozenOcean(double x, double z) {
      return this.source.frozenOcean(x, z);
   }

   @Override
   public boolean swamp(double x, double z) {
      return this.source.swamp(x, z);
   }

   @Override
   public boolean wetland(double x, double z) {
      return this.source.wetland(x, z);
   }

   @Override
   public boolean barren(double x, double z) {
      return this.source.barren(x, z);
   }

   @Override
   public boolean cold(double x, double z) {
      return this.source.cold(x, z);
   }

   @Override
   public double waterSurface(double x, double z) {
      return Float.isNaN(this.level(x, z)) ? this.source.waterSurface(x, z) : Double.NaN;
   }

   @Override
   public double fineWaterSurface(double x, double z) {
      return Float.isNaN(this.level(x, z)) ? this.source.fineWaterSurface(x, z) : Double.NaN;
   }

   @Override
   public double openWaterSurface(double x, double z) {
      return this.source.openWaterSurface(x, z);
   }

   /** None in a filled pond (LIST-40 1n.6: it is land at the pond's level there, no mouth under it is asked for). */
   @Override
   public boolean caveMouth(double x, double z, double land) {
      return Float.isNaN(this.level(x, z)) && this.source.caveMouth(x, z, land);
   }

   @Override
   public double[] sample(double x, double z) {
      float l = this.level(x, z);
      if (Float.isNaN(l)) {
         return this.source.sample(x, z);
      }

      return new double[]{Math.max(this.source.height(x, z), l), Double.NaN};
   }
}
