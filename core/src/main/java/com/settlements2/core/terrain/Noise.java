/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/** Deterministic 2D gradient noise (Perlin-style) and fractal sums of it, for synthetic terrain. */
public final class Noise {
   private final int[] perm = new int[512];

   public Noise(long seed) {
      int[] p = new int[256];
      for (int i = 0; i < 256; i++) {
         p[i] = i;
      }

      long s = seed ^ 0x5DEECE66DL;
      for (int i = 255; i > 0; i--) {
         s = s * 6364136223846793005L + 1442695040888963407L;
         int j = (int)Math.floorMod(s >>> 33, (long)(i + 1));
         int t = p[i];
         p[i] = p[j];
         p[j] = t;
      }

      for (int i = 0; i < 512; i++) {
         this.perm[i] = p[i & 255];
      }
   }

   private static double fade(double t) {
      return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
   }

   private static double grad(int hash, double x, double y) {
      return switch (hash & 7) {
         case 0 -> x + y;
         case 1 -> -x + y;
         case 2 -> x - y;
         case 3 -> -x - y;
         case 4 -> x;
         case 5 -> -x;
         case 6 -> y;
         default -> -y;
      };
   }

   /** Noise in about -1..1. */
   public double noise(double x, double y) {
      int xi = (int)Math.floor(x);
      int yi = (int)Math.floor(y);
      double xf = x - xi;
      double yf = y - yi;
      xi &= 255;
      yi &= 255;
      int aa = this.perm[this.perm[xi] + yi];
      int ab = this.perm[this.perm[xi] + yi + 1];
      int ba = this.perm[this.perm[xi + 1] + yi];
      int bb = this.perm[this.perm[xi + 1] + yi + 1];
      double u = fade(xf);
      double v = fade(yf);
      double x1 = lerp(grad(aa, xf, yf), grad(ba, xf - 1.0, yf), u);
      double x2 = lerp(grad(ab, xf, yf - 1.0), grad(bb, xf - 1.0, yf - 1.0), u);
      return lerp(x1, x2, v) * 0.7071;
   }

   /** Fractal sum: octaves of noise at doubling frequency and the given persistence, in about -1..1. */
   public double fbm(double x, double y, int octaves, double persistence) {
      double sum = 0.0;
      double amp = 1.0;
      double norm = 0.0;
      double f = 1.0;
      for (int i = 0; i < octaves; i++) {
         sum += this.noise(x * f, y * f) * amp;
         norm += amp;
         amp *= persistence;
         f *= 2.0;
      }

      return sum / norm;
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }
}
