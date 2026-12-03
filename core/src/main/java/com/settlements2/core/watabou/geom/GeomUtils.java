/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

public final class GeomUtils {
   private GeomUtils() {
   }

   /** Parameters (t1 along the first line, t2 along the second) of the intersection, or null if parallel. */
   public static Point intersectLines(double x1, double y1, double dx1, double dy1, double x2, double y2, double dx2, double dy2) {
      double d = dx1 * dy2 - dy1 * dx2;
      if (d == 0.0) {
         return null;
      }

      double t2 = (dy1 * (x2 - x1) - dx1 * (y2 - y1)) / d;
      double t1 = dx1 != 0.0 ? (x2 - x1 + dx2 * t2) / dx1 : (y2 - y1 + dy2 * t2) / dy1;
      return new Point(t1, t2);
   }

   public static Point interpolate(Point p1, Point p2, double ratio) {
      Point d = p2.subtract(p1);
      return new Point(p1.x + d.x * ratio, p1.y + d.y * ratio);
   }

   public static Point interpolate(Point p1, Point p2) {
      return interpolate(p1, p2, 0.5);
   }

   public static double scalar(double x1, double y1, double x2, double y2) {
      return x1 * x2 + y1 * y2;
   }

   public static double cross(double x1, double y1, double x2, double y2) {
      return x1 * y2 - y1 * x2;
   }

   public static double distance2line(double x1, double y1, double dx1, double dy1, double x0, double y0) {
      return (dx1 * y0 - dy1 * x0 + (y1 + dy1) * x1 - (x1 + dx1) * y1) / Math.sqrt(dx1 * dx1 + dy1 * dy1);
   }
}
