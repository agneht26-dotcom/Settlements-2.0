/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.operation.overlayng.OverlayNG;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;

/** The planner's polygons to and from JTS, and the few JTS operations the fabric uses, made safe. */
public final class Geo {
   /** Fixed precision (1/1000 of a model unit) keeps JTS robust on the cut lines. */
   public static final GeometryFactory F = new GeometryFactory(new PrecisionModel(1000.0));
   /**
    * The CPU planning pass's quick shape tests (the user's pick of 2026-11-25, "Faster site search";
    * docs/perf/profiles-2026-11-25.md): Countryside.openSite asks prepared shapes (JTS's PreparedGeometry: the same
    * answers, indexed), and blocked() and Landmarks.cut skip lots whose box lies clear (apart). Off: the plain tests, for
    * the test that compares them (PlanSameTest).
    */
   public static final ThreadLocal<Boolean> QUICK = ThreadLocal.withInitial(() -> true);

   private Geo() {
   }

   public static Geometry of(List<Point> poly) {
      if (poly.size() < 3) {
         return F.createPolygon();
      }

      Coordinate[] c = new Coordinate[poly.size() + 1];
      for (int i = 0; i < poly.size(); i++) {
         Point p = poly.get(i);
         c[i] = new Coordinate(p.x, p.y);
         F.getPrecisionModel().makePrecise(c[i]);
      }

      c[poly.size()] = new Coordinate(c[0]);
      try {
         LinearRing ring = F.createLinearRing(c);
         Geometry g = F.createPolygon(ring);
         return g.isValid() ? g : g.buffer(0.0);
      } catch (IllegalArgumentException e) {
         return F.createPolygon();
      }
   }

   /**
    * The polygons of a geometry, counter-clockwise. The planner's polygons have no holes, so one with a hole (a field
    * round a windmill, a lot round a square) is cut in two across the hole, until none is left.
    */
   public static List<Polygon> polygons(Geometry g) {
      List<Polygon> out = new ArrayList<>();
      polygons(g, out, 0);
      return out;
   }

   private static void polygons(Geometry g, List<Polygon> out, int depth) {
      for (int i = 0; i < g.getNumGeometries(); i++) {
         Geometry part = g.getGeometryN(i);
         if (part instanceof org.locationtech.jts.geom.Polygon p && !p.isEmpty()) {
            if (p.getNumInteriorRing() > 0 && depth < 8) {
               // Across the first hole, through its middle, at right angles to the polygon's longer side.
               org.locationtech.jts.geom.Envelope e = p.getEnvelopeInternal();
               Coordinate h = p.getInteriorRingN(0).getCentroid().getCoordinate();
               Geometry left;
               Geometry right;
               if (e.getWidth() >= e.getHeight()) {
                  left = F.toGeometry(new org.locationtech.jts.geom.Envelope(e.getMinX() - 1.0, h.x, e.getMinY() - 1.0, e.getMaxY() + 1.0));
                  right = F.toGeometry(new org.locationtech.jts.geom.Envelope(h.x, e.getMaxX() + 1.0, e.getMinY() - 1.0, e.getMaxY() + 1.0));
               } else {
                  left = F.toGeometry(new org.locationtech.jts.geom.Envelope(e.getMinX() - 1.0, e.getMaxX() + 1.0, e.getMinY() - 1.0, h.y));
                  right = F.toGeometry(new org.locationtech.jts.geom.Envelope(e.getMinX() - 1.0, e.getMaxX() + 1.0, h.y, e.getMaxY() + 1.0));
               }

               polygons(intersection(p, left), out, depth + 1);
               polygons(intersection(p, right), out, depth + 1);
               continue;
            }

            Coordinate[] c = p.getExteriorRing().getCoordinates();
            Polygon poly = new Polygon();
            for (int k = 0; k < c.length - 1; k++) {
               poly.add(new Point(c[k].x, c[k].y));
            }

            if (poly.square() < 0.0) {
               java.util.Collections.reverse(poly);
            }

            if (poly.size() >= 3) {
               out.add(poly);
            }
         }
      }
   }

   /**
    * Whether polygon `p` (its points as given, before of() rounds them to the thousandth) lies clear of `g`'s box by more
    * than the rounding, so of(p) cannot touch g: a quick test before building the shape and asking JTS (QUICK). False when
    * in doubt (and when QUICK is off).
    */
   public static boolean apart(List<Point> p, Geometry g) {
      if (p.size() < 3 || g.isEmpty() || !QUICK.get()) {
         return false;
      }

      double x0 = Double.MAX_VALUE;
      double y0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      double y1 = -Double.MAX_VALUE;
      for (Point q : p) {
         x0 = Math.min(x0, q.x);
         y0 = Math.min(y0, q.y);
         x1 = Math.max(x1, q.x);
         y1 = Math.max(y1, q.y);
      }

      org.locationtech.jts.geom.Envelope e = g.getEnvelopeInternal();
      double tol = 0.002;
      return x1 < e.getMinX() - tol || x0 > e.getMaxX() + tol || y1 < e.getMinY() - tol || y0 > e.getMaxY() + tol;
   }

   /** The outline of the largest part of a geometry, its holes filled (a ring of houses round a green), or null. */
   public static Polygon outline(Geometry g) {
      Geometry best = null;
      for (int i = 0; i < g.getNumGeometries(); i++) {
         if (g.getGeometryN(i) instanceof org.locationtech.jts.geom.Polygon p && !p.isEmpty() && (best == null || p.getArea() > best.getArea())) {
            best = p;
         }
      }

      return best == null ? null : largest(F.createPolygon(((org.locationtech.jts.geom.Polygon)best).getExteriorRing().getCoordinates()));
   }

   /** The largest polygon of a geometry, or null. */
   public static Polygon largest(Geometry g) {
      Polygon best = null;
      for (Polygon p : polygons(g)) {
         if (best == null || Math.abs(p.square()) > Math.abs(best.square())) {
            best = p;
         }
      }

      return best;
   }

   /** Overlays by JTS's robust OverlayNG (snapping where plain noding fails); an empty result if even that fails. */
   public static Geometry intersection(Geometry a, Geometry b) {
      return overlay(a, b, OverlayNG.INTERSECTION);
   }

   public static Geometry difference(Geometry a, Geometry b) {
      return overlay(a, b, OverlayNG.DIFFERENCE);
   }

   public static Geometry union(Geometry a, Geometry b) {
      return overlay(a, b, OverlayNG.UNION);
   }

   private static Geometry overlay(Geometry a, Geometry b, int op) {
      // Empty inputs answered directly: an overlay with an empty operand can come back as a mixed collection,
      // which every later overlay refuses.
      if (a.isEmpty() || b.isEmpty()) {
         return switch (op) {
            case OverlayNG.UNION -> a.isEmpty() ? polygonal(b) : polygonal(a);
            case OverlayNG.DIFFERENCE -> polygonal(a);
            default -> F.createPolygon();
         };
      }

      try {
         return polygonal(OverlayNGRobust.overlay(a, b, op));
      } catch (RuntimeException e) {
         return op == OverlayNG.INTERSECTION ? F.createPolygon() : polygonal(a);
      }
   }

   /** Only the areas of a geometry (lines and points from touching edges dropped), as one (multi)polygon. */
   public static Geometry polygonal(Geometry g) {
      if (g instanceof org.locationtech.jts.geom.Polygon || g instanceof org.locationtech.jts.geom.MultiPolygon) {
         return g;
      }

      List<org.locationtech.jts.geom.Polygon> parts = new ArrayList<>();
      for (int i = 0; i < g.getNumGeometries(); i++) {
         Geometry part = g.getGeometryN(i);
         if (part instanceof org.locationtech.jts.geom.Polygon p && !p.isEmpty()) {
            parts.add(p);
         } else if (part instanceof org.locationtech.jts.geom.MultiPolygon mp) {
            for (int k = 0; k < mp.getNumGeometries(); k++) {
               parts.add((org.locationtech.jts.geom.Polygon)mp.getGeometryN(k));
            }
         }
      }

      return parts.isEmpty() ? F.createPolygon() : parts.size() == 1 ? parts.get(0) : F.createMultiPolygon(parts.toArray(new org.locationtech.jts.geom.Polygon[0]));
   }

   /** A quadrilateral from four points. */
   public static Geometry quad(Point a, Point b, Point c, Point d) {
      Polygon p = new Polygon();
      p.add(a);
      p.add(b);
      p.add(c);
      p.add(d);
      return of(p);
   }
}
