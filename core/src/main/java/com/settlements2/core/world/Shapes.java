/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import java.util.List;

/** Geometry on the plan's block-space outlines (lists of {x, z}). */
public final class Shapes {
   private Shapes() {
   }

   /** Point in polygon (even-odd). */
   public static boolean inside(List<double[]> poly, double x, double z) {
      boolean in = false;
      int n = poly.size();
      for (int i = 0, j = n - 1; i < n; j = i++) {
         double[] a = poly.get(i);
         double[] b = poly.get(j);
         if (a[1] > z != b[1] > z && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) {
            in = !in;
         }
      }

      return in;
   }

   /** {minX, minZ, maxX, maxZ} of a list of points. */
   public static double[] box(List<double[]> points) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] p : points) {
         b[0] = Math.min(b[0], p[0]);
         b[1] = Math.min(b[1], p[1]);
         b[2] = Math.max(b[2], p[0]);
         b[3] = Math.max(b[3], p[1]);
      }

      return b;
   }

   /** Distance from (x, z) to the segment a-b. */
   public static double segment(double x, double z, double[] a, double[] b) {
      double dx = b[0] - a[0];
      double dz = b[1] - a[1];
      double len2 = dx * dx + dz * dz;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / len2));
      return Fast.hypot(x - (a[0] + dx * t), z - (a[1] + dz * t));
   }

   /** Distance from (x, z) to an open polyline. */
   public static double polyline(double x, double z, List<double[]> line) {
      double best = Double.MAX_VALUE;
      for (int i = 1; i < line.size(); i++) {
         best = Math.min(best, segment(x, z, line.get(i - 1), line.get(i)));
      }

      return best;
   }

   /** Distance from (x, z) to the edge of a closed polygon. */
   public static double edge(double x, double z, List<double[]> poly) {
      double best = Double.MAX_VALUE;
      for (int i = 0; i < poly.size(); i++) {
         best = Math.min(best, segment(x, z, poly.get(i), poly.get((i + 1) % poly.size())));
      }

      return best;
   }

   /**
    * Whether a point on a polygon's edge has room inside it (LIST-38 1j.36, a lot's hedge): at least three of the eight ways
    * out from it (axes and diagonals), 3.5 blocks, end inside the polygon. A narrow sliver's edge has two (along it).
    */
   public static boolean roomInside(List<double[]> poly, double x, double z) {
      int in = 0;
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if ((dx != 0 || dz != 0) && inside(poly, x + dx * 3.5, z + dz * 3.5)) {
               in++;
            }
         }
      }

      return in >= 3;
   }

   /** The middle of a polygon's points. */
   public static double[] centre(List<double[]> poly) {
      double x = 0.0;
      double z = 0.0;
      for (double[] p : poly) {
         x += p[0];
         z += p[1];
      }

      return new double[]{x / poly.size(), z / poly.size()};
   }
}
