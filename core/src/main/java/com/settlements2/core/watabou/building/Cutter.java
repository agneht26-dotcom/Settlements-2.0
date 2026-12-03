/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

import com.settlements2.core.watabou.geom.GeomUtils;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;

public final class Cutter {
   private Cutter() {
   }

   public static List<Polygon> bisect(Polygon poly, Point vertex, double ratio, double angle, double gap) {
      Point next = poly.next(vertex);
      Point p1 = GeomUtils.interpolate(vertex, next, ratio);
      Point d = next.subtract(vertex);
      double cosB = Math.cos(angle);
      double sinB = Math.sin(angle);
      double vx = d.x * cosB - d.y * sinB;
      double vy = d.y * cosB + d.x * sinB;
      Point p2 = new Point(p1.x - vy, p1.y + vx);
      return poly.cut(p1, p2, gap);
   }

   public static List<Polygon> radial(Polygon poly, Point center, double gap) {
      Point c = center == null ? poly.centroid() : center;
      List<Polygon> sectors = new ArrayList<>();
      poly.forEdge((v0, v1) -> {
         Polygon sector = Polygon.of(c, v0, v1);
         if (gap > 0.0) {
            sector = sector.shrink(new double[]{gap / 2.0, 0.0, gap / 2.0});
         }

         sectors.add(sector);
      });
      return sectors;
   }

   public static List<Polygon> semiRadial(Polygon poly, Point center, double gap) {
      Point c;
      if (center == null) {
         Point centroid = poly.centroid();
         c = poly.min(v -> Point.distance(v, centroid));
      } else {
         c = center;
      }

      double g = gap / 2.0;
      List<Polygon> sectors = new ArrayList<>();
      poly.forEdge((v0, v1) -> {
         if (v0 != c && v1 != c) {
            Polygon sector = Polygon.of(c, v0, v1);
            if (g > 0.0) {
               double[] d = {poly.findEdge(c, v0) == -1 ? g : 0.0, 0.0, poly.findEdge(v1, c) == -1 ? g : 0.0};
               sector = sector.shrink(d);
            }

            sectors.add(sector);
         }
      });
      return sectors;
   }

   /** Peels strips of the given thickness off every side (shortest sides first): a ring of buildings round a court. */
   public static List<Polygon> ring(Polygon poly, double thickness) {
      record Slice(Point p1, Point p2, double len) {
      }

      List<Slice> slices = new ArrayList<>();
      poly.forEdge((v1, v2) -> {
         Point v = v2.subtract(v1);
         Point n = v.rotate90().norm(thickness);
         slices.add(new Slice(v1.add(n), v2.add(n), v.length()));
      });
      slices.sort((s1, s2) -> Double.compare(s1.len(), s2.len()));
      List<Polygon> peel = new ArrayList<>();
      Polygon p = poly;
      for (Slice slice : slices) {
         List<Polygon> halves = p.cut(slice.p1(), slice.p2());
         p = halves.get(0);
         if (halves.size() == 2) {
            peel.add(halves.get(1));
         }
      }

      return peel;
   }
}
