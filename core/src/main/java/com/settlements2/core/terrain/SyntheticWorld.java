/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/**
 * A whole world of synthetic land for the atlas (M4): plains, hills and a few mountains, seas and lakes where the land
 * dips under sea level, and rivers winding along the valleys of a second noise. Deterministic; for tests and
 * previews (in game the world generator is read instead).
 */
public final class SyntheticWorld implements TerrainSource {
   private static final int SEA = 63;
   private final Noise continent;
   private final Noise hills;
   private final Noise rivers;
   private final Noise detail;

   public SyntheticWorld(long seed) {
      this.continent = new Noise(seed);
      this.hills = new Noise(seed * 31 + 1);
      this.rivers = new Noise(seed * 31 + 2);
      this.detail = new Noise(seed * 31 + 3);
   }

   @Override
   public int seaLevel() {
      return SEA;
   }

   /** Woodland where a slow noise is high, about half the land (M8's bandit hideouts in the tests). */
   @Override
   public boolean forest(double x, double z) {
      return this.detail.fbm(x / 400.0 + 31.0, z / 400.0 - 17.0, 3, 0.5) > 0.0;
   }

   /** The sea: water where the land itself lies well under the sea level (not a river's bed, nor a shallow lake). */
   @Override
   public boolean ocean(double x, double z) {
      return this.land(x, z) < SEA - 6.0;
   }

   private double land(double x, double z) {
      double c = this.continent.fbm(x / 2400.0, z / 2400.0, 4, 0.5);
      double h = this.hills.fbm(x / 500.0, z / 500.0, 5, 0.5);
      double mountains = Math.max(0.0, this.hills.fbm(x / 1400.0 + 70.0, z / 1400.0, 3, 0.5) - 0.15);
      return SEA + 4.0 + c * 60.0 + h * 14.0 * (0.5 + Math.max(0.0, c) * 2.0) + mountains * 160.0 + this.detail.fbm(x / 60.0, z / 60.0, 3, 0.5) * 1.5;
   }

   /** 0 on a river's line, growing away from it. */
   private double river(double x, double z) {
      double warp = this.detail.fbm(x / 900.0 + 13.0, z / 900.0, 2, 0.5) * 300.0;
      return Math.abs(this.rivers.fbm((x + warp) / 1800.0, (z - warp) / 1800.0, 3, 0.5));
   }

   @Override
   public double height(double x, double z) {
      double land = this.land(x, z);
      double r = this.river(x, z);
      if (land > SEA + 1.0 && r < 0.035) {
         // Banks eased down to the river; the bed below the sea.
         double t = r / 0.035;
         if (t < 0.25) {
            return SEA - 2.0 - (1.0 - t / 0.25) * 2.0;
         }

         double e = (t - 0.25) / 0.75;
         double eased = e * e * (3.0 - 2.0 * e);
         return SEA + 1.0 + (land - SEA - 1.0) * eased;
      }

      return land;
   }

   @Override
   public double waterSurface(double x, double z) {
      return this.height(x, z) < SEA ? SEA : Double.NaN;
   }
}
