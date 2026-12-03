/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Another terrain read once on a grid (every `step` blocks) and then looked up: heights between the samples are
 * interpolated, water is taken from the nearest sample. In game every lookup of the world generator computes a noise
 * column, and a capital's plan asks for over a million, so the plan reads the land through this. The grid is read
 * lazily, a tile of 32 x 32 samples at a time, and kept. Safe to call from several threads.
 */
public final class RasterTerrain implements TerrainSource {
   private static final int TILE = 32;
   private final TerrainSource source;
   private final double step;
   private final ConcurrentHashMap<Long, float[]> tiles = new ConcurrentHashMap<>();

   public RasterTerrain(TerrainSource source, double step) {
      this.source = source;
      this.step = step;
   }

   public TerrainSource source() {
      return this.source;
   }

   /** Samples read so far (both the ground and the water at each). */
   public int samples() {
      return this.tiles.size() * TILE * TILE;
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

   /** Read from the source block by block, not from the grid (a mouth is narrower than a step; LIST-40 1n.6). */
   @Override
   public boolean caveMouth(double x, double z, double land) {
      return this.source.caveMouth(x, z, land);
   }

   @Override
   public double height(double x, double z) {
      double gx = x / this.step;
      double gz = z / this.step;
      int i = (int)Math.floor(gx);
      int j = (int)Math.floor(gz);
      double fx = gx - i;
      double fz = gz - j;
      double a = this.sample(i, j, 0);
      double b = this.sample(i + 1, j, 0);
      double c = this.sample(i, j + 1, 0);
      double d = this.sample(i + 1, j + 1, 0);
      return (a * (1.0 - fx) + b * fx) * (1.0 - fz) + (c * (1.0 - fx) + d * fx) * fz;
   }

   @Override
   public double waterSurface(double x, double z) {
      double w = this.sample((int)Math.round(x / this.step), (int)Math.round(z / this.step), 1);
      return w < -1e8 ? Double.NaN : w;
   }

   @Override
   public double fineWaterSurface(double x, double z) {
      return this.source.fineWaterSurface(x, z);
   }

   @Override
   public double openWaterSurface(double x, double z) {
      return this.source.openWaterSurface(x, z);
   }

   /**
    * Reads every tile over the square [x0, x1] x [z0, z1] now, several at once (in game each sample computes noise
    * columns, so a big plan's land is read in parallel before it is planned).
    */
   public void prefetch(double x0, double z0, double x1, double z1) {
      int ti0 = Math.floorDiv((int)Math.floor(x0 / this.step), TILE);
      int ti1 = Math.floorDiv((int)Math.ceil(x1 / this.step), TILE);
      int tj0 = Math.floorDiv((int)Math.floor(z0 / this.step), TILE);
      int tj1 = Math.floorDiv((int)Math.ceil(z1 / this.step), TILE);
      java.util.List<long[]> todo = new java.util.ArrayList<>();
      for (int ti = ti0; ti <= ti1; ti++) {
         for (int tj = tj0; tj <= tj1; tj++) {
            todo.add(new long[]{ti, tj});
         }
      }

      todo.parallelStream().forEach(t -> {
         int ti = (int)t[0];
         int tj = (int)t[1];
         this.tiles.computeIfAbsent(key(ti, tj), key -> this.read(ti, tj));
      });
   }

   /** Ground (k = 0) or water surface (k = 1, a large negative number for none) at grid point i, j. */
   private float sample(int i, int j, int k) {
      int ti = Math.floorDiv(i, TILE);
      int tj = Math.floorDiv(j, TILE);
      float[] tile = this.tiles.computeIfAbsent(key(ti, tj), key -> this.read(ti, tj));
      int li = i - ti * TILE;
      int lj = j - tj * TILE;
      return tile[(li * TILE + lj) * 2 + k];
   }

   /**
    * A tile's key (the CPU planning pass, the user's pick of 2026-11-25, "Land tile lookup fix"): its two numbers with
    * their bits mixed. The plain (ti << 32) ^ tj hashed as ti ^ tj, so the tiles on a diagonal shared a bucket, and once
    * eight did, every lookup there went through a tree bin's comparisons (a reflection check each: about a tenth of a
    * capital's planning). Multiplying by an odd number keeps every tile's key its own (RasterTileKeyTest).
    */
   static long key(int ti, int tj) {
      return (((long)ti << 32) ^ (tj & 0xffffffffL)) * 0x9E3779B97F4A7C15L;
   }

   private float[] read(int ti, int tj) {
      float[] tile = new float[TILE * TILE * 2];
      for (int li = 0; li < TILE; li++) {
         for (int lj = 0; lj < TILE; lj++) {
            double x = (ti * TILE + li) * this.step;
            double z = (tj * TILE + lj) * this.step;
            double[] hw = this.source.sample(x, z);
            tile[(li * TILE + lj) * 2] = (float)hw[0];
            tile[(li * TILE + lj) * 2 + 1] = Double.isNaN(hw[1]) ? -1e9f : (float)hw[1];
         }
      }

      return tile;
   }
}
