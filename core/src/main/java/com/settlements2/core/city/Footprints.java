/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;

/** Small geometry for building footprints: point in polygon, overlaps, moving, and points to test the ground at. */
public final class Footprints {
   private Footprints() {
   }

   /** Even-odd test. */
   public static boolean inside(List<Point> poly, double x, double y) {
      boolean in = false;
      for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
         Point a = poly.get(i);
         Point b = poly.get(j);
         if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) {
            in = !in;
         }
      }

      return in;
   }

   /** Whether two simple polygons overlap (a corner of one inside the other, or two edges crossing). */
   public static boolean overlap(List<Point> p, List<Point> q) {
      for (Point v : p) {
         if (inside(q, v.x, v.y)) {
            return true;
         }
      }

      for (Point v : q) {
         if (inside(p, v.x, v.y)) {
            return true;
         }
      }

      for (int i = 0; i < p.size(); i++) {
         Point a = p.get(i);
         Point b = p.get((i + 1) % p.size());
         for (int j = 0; j < q.size(); j++) {
            if (cross(a, b, q.get(j), q.get((j + 1) % q.size()))) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean cross(Point a, Point b, Point c, Point d) {
      double d1 = orient(c, d, a);
      double d2 = orient(c, d, b);
      double d3 = orient(a, b, c);
      double d4 = orient(a, b, d);
      return (d1 > 0) != (d2 > 0) && (d3 > 0) != (d4 > 0) && d1 != 0 && d2 != 0 && d3 != 0 && d4 != 0;
   }

   private static double orient(Point a, Point b, Point c) {
      return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
   }

   /** A copy moved by (dx, dy). */
   public static Polygon moved(Polygon p, double dx, double dy) {
      Polygon out = new Polygon();
      for (Point v : p) {
         out.add(new Point(v.x + dx, v.y + dy));
      }

      return out;
   }

   /** A copy scaled by f about its centre. */
   public static Polygon scaled(Polygon p, double f) {
      Point c = p.center();
      Polygon out = new Polygon();
      for (Point v : p) {
         out.add(new Point(c.x + (v.x - c.x) * f, c.y + (v.y - c.y) * f));
      }

      return out;
   }

   /**
    * Where to test the ground under a footprint: its corners, points along its sides at most `step` apart and its
    * centre, all pushed out by `margin` from the centre (so nothing stands right at the water's edge).
    */
   public static List<Point> samples(Polygon p, double step, double margin) {
      Point c = p.center();
      List<Point> out = new ArrayList<>();
      out.add(c);
      for (int i = 0; i < p.size(); i++) {
         Point a = p.get(i);
         Point b = p.get((i + 1) % p.size());
         int n = Math.max(1, (int)Math.ceil(Point.distance(a, b) / step));
         for (int k = 0; k < n; k++) {
            double t = (double)k / n;
            double x = a.x + (b.x - a.x) * t;
            double y = a.y + (b.y - a.y) * t;
            double dx = x - c.x;
            double dy = y - c.y;
            double len = Fast.hypot(dx, dy);
            out.add(len < 1e-9 ? new Point(x, y) : new Point(x + dx / len * margin, y + dy / len * margin));
         }
      }

      return out;
   }
}
