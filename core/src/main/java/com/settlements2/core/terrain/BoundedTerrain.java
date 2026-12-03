/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/**
 * Another terrain, read only inside a square: a point outside is read at the nearest point of the square. A city's
 * outer Voronoi cells reach thousands of blocks beyond anything that is built, and in game each far-off lookup reads
 * a whole tile of noise columns; their land is never built (the plan is cut to its territory), so the edge's land
 * stands in for it.
 */
public final class BoundedTerrain implements TerrainSource {
   private final TerrainSource source;
   private final double minX;
   private final double minZ;
   private final double maxX;
   private final double maxZ;

   public BoundedTerrain(TerrainSource source, double minX, double minZ, double maxX, double maxZ) {
      this.source = source;
      this.minX = minX;
      this.minZ = minZ;
      this.maxX = maxX;
      this.maxZ = maxZ;
   }

   /** The land within the square an analysis covers. */
   public static BoundedTerrain over(TerrainSource source, SiteAnalysis analysis) {
      double size = (analysis.n - 1) * analysis.step;
      return new BoundedTerrain(source, analysis.minX, analysis.minZ, analysis.minX + size, analysis.minZ + size);
   }

   private double x(double x) {
      return Math.max(this.minX, Math.min(this.maxX, x));
   }

   private double z(double z) {
      return Math.max(this.minZ, Math.min(this.maxZ, z));
   }

   @Override
   public double height(double x, double z) {
      return this.source.height(this.x(x), this.z(z));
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
      return this.source.waterSurface(this.x(x), this.z(z));
   }

   @Override
   public double fineWaterSurface(double x, double z) {
      return this.source.fineWaterSurface(this.x(x), this.z(z));
   }

   @Override
   public double openWaterSurface(double x, double z) {
      return this.source.openWaterSurface(this.x(x), this.z(z));
   }

   @Override
   public double[] sample(double x, double z) {
      return this.source.sample(this.x(x), this.z(z));
   }

   /** Within the square only (LIST-40 1n.6): past its edge the land is the edge's, and no cave is read there. */
   @Override
   public boolean caveMouth(double x, double z, double land) {
      return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ && this.source.caveMouth(x, z, land);
   }
}
