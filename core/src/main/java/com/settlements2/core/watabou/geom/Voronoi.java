/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Incremental Delaunay triangulation (Bowyer-Watson) and its dual Voronoi regions, as in the original. */
public final class Voronoi {
   public final List<Triangle> triangles = new ArrayList<>();
   public final List<Point> points = new ArrayList<>();
   public final List<Point> frame;
   private Map<Point, Region> regions;
   private boolean regionsDirty;

   public Voronoi(double minx, double miny, double maxx, double maxy) {
      Point c1 = new Point(minx, miny);
      Point c2 = new Point(minx, maxy);
      Point c3 = new Point(maxx, miny);
      Point c4 = new Point(maxx, maxy);
      this.frame = List.of(c1, c2, c3, c4);
      this.points.addAll(this.frame);
      this.triangles.add(new Triangle(c1, c2, c3));
      this.triangles.add(new Triangle(c2, c3, c4));
      this.regionsDirty = true;
   }

   /** Adds a point and updates the triangles. */
   public void addPoint(Point p) {
      List<Triangle> toSplit = new ArrayList<>();
      for (Triangle tr : this.triangles) {
         if (Point.distance(p, tr.c) < tr.r) {
            toSplit.add(tr);
         }
      }

      if (toSplit.isEmpty()) {
         return;
      }

      this.points.add(p);
      List<Point> a = new ArrayList<>();
      List<Point> b = new ArrayList<>();
      for (Triangle t1 : toSplit) {
         boolean e1 = true;
         boolean e2 = true;
         boolean e3 = true;
         for (Triangle t2 : toSplit) {
            if (t2 != t1) {
               // Triangles with a common edge have it going opposite ways.
               if (e1 && t2.hasEdge(t1.p2, t1.p1)) {
                  e1 = false;
               }

               if (e2 && t2.hasEdge(t1.p3, t1.p2)) {
                  e2 = false;
               }

               if (e3 && t2.hasEdge(t1.p1, t1.p3)) {
                  e3 = false;
               }

               if (!(e1 || e2 || e3)) {
                  break;
               }
            }
         }

         if (e1) {
            a.add(t1.p1);
            b.add(t1.p2);
         }

         if (e2) {
            a.add(t1.p2);
            b.add(t1.p3);
         }

         if (e3) {
            a.add(t1.p3);
            b.add(t1.p1);
         }
      }

      int index = 0;
      int guard = 0;
      do {
         this.triangles.add(new Triangle(p, a.get(index), b.get(index)));
         index = a.indexOf(b.get(index));
      } while (index > 0 && ++guard < 100000);

      this.triangles.removeAll(toSplit);
      this.regionsDirty = true;
   }

   private Region buildRegion(Point p) {
      Region r = new Region(p);
      for (Triangle tr : this.triangles) {
         if (tr.p1 == p || tr.p2 == p || tr.p3 == p) {
            r.vertices.add(tr);
         }
      }

      return r.sortVertices();
   }

   public Map<Point, Region> regions() {
      if (this.regionsDirty || this.regions == null) {
         this.regions = new LinkedHashMap<>();
         this.regionsDirty = false;
         for (Point p : this.points) {
            this.regions.put(p, this.buildRegion(p));
         }
      }

      return this.regions;
   }

   /** Whether none of a triangle's corners is a frame point. */
   private boolean isReal(Triangle tr) {
      return !(this.frame.contains(tr.p1) || this.frame.contains(tr.p2) || this.frame.contains(tr.p3));
   }

   public List<Triangle> triangulation() {
      List<Triangle> out = new ArrayList<>();
      for (Triangle t : this.triangles) {
         if (this.isReal(t)) {
            out.add(t);
         }
      }

      return out;
   }

   /** The regions whose every corner is real, in the order of the points. */
   public List<Region> partitioning() {
      List<Region> result = new ArrayList<>();
      Map<Point, Region> regions = this.regions();
      for (Point p : this.points) {
         Region r = regions.get(p);
         boolean real = true;
         for (Triangle v : r.vertices) {
            if (!this.isReal(v)) {
               real = false;
               break;
            }
         }

         if (real) {
            result.add(r);
         }
      }

      return result;
   }

   public List<Region> neighbours(Region r1) {
      List<Region> out = new ArrayList<>();
      for (Region r2 : this.regions().values()) {
         if (r1.borders(r2)) {
            out.add(r2);
         }
      }

      return out;
   }

   /** Moves the given seeds to the centres of their regions (Lloyd) and builds it again. */
   public static Voronoi relax(Voronoi voronoi, List<Point> toRelax) {
      List<Region> regions = voronoi.partitioning();
      List<Point> points = new ArrayList<>(voronoi.points);
      points.removeAll(voronoi.frame);
      if (toRelax == null) {
         toRelax = voronoi.points;
      }

      for (Region r : regions) {
         if (toRelax.contains(r.seed)) {
            points.remove(r.seed);
            points.add(r.center());
         }
      }

      return build(points);
   }

   public static Voronoi build(List<Point> vertices) {
      double minx = 1e10;
      double miny = 1e10;
      double maxx = -1e9;
      double maxy = -1e9;
      for (Point v : vertices) {
         minx = Math.min(minx, v.x);
         miny = Math.min(miny, v.y);
         maxx = Math.max(maxx, v.x);
         maxy = Math.max(maxy, v.y);
      }

      double dx = (maxx - minx) * 0.5;
      double dy = (maxy - miny) * 0.5;
      Voronoi voronoi = new Voronoi(minx - dx / 2, miny - dy / 2, maxx + dx / 2, maxy + dy / 2);
      for (Point v : vertices) {
         voronoi.addPoint(v);
      }

      return voronoi;
   }

   public static final class Triangle {
      public final Point p1;
      public final Point p2;
      public final Point p3;
      /** Circumcentre and circumradius. */
      public final Point c;
      public final double r;

      public Triangle(Point p1, Point p2, Point p3) {
         double s = (p2.x - p1.x) * (p2.y + p1.y) + (p3.x - p2.x) * (p3.y + p2.y) + (p1.x - p3.x) * (p1.y + p3.y);
         this.p1 = p1;
         // Counter-clockwise.
         this.p2 = s > 0 ? p2 : p3;
         this.p3 = s > 0 ? p3 : p2;
         // The circumcentre (the standard formula; the original's form divides by a difference that can be zero).
         double ax = p1.x;
         double ay = p1.y;
         double bx = p2.x;
         double by = p2.y;
         double cx = p3.x;
         double cy = p3.y;
         double d = 2.0 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by));
         double a2 = ax * ax + ay * ay;
         double b2 = bx * bx + by * by;
         double c2 = cx * cx + cy * cy;
         double ux = (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d;
         double uy = (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d;
         this.c = new Point(ux, uy);
         this.r = Point.distance(this.c, p1);
      }

      public boolean hasEdge(Point a, Point b) {
         return this.p1 == a && this.p2 == b || this.p2 == a && this.p3 == b || this.p3 == a && this.p1 == b;
      }
   }

   public static final class Region {
      public final Point seed;
      public final List<Triangle> vertices = new ArrayList<>();

      public Region(Point seed) {
         this.seed = seed;
      }

      /**
       * Sorts the corners round the seed. The original's comparator orders by half-plane then cross product; this
       * gives the same cyclic order (counter-clockwise, starting at 90 degrees) with a consistent comparator.
       */
      public Region sortVertices() {
         this.vertices.sort((v1, v2) -> Double.compare(this.key(v1), this.key(v2)));
         return this;
      }

      private double key(Triangle t) {
         double a = Math.atan2(t.c.y - this.seed.y, t.c.x - this.seed.x) - Math.PI / 2.0;
         a %= Math.PI * 2.0;
         return a < 0.0 ? a + Math.PI * 2.0 : a;
      }

      public Point center() {
         Point c = new Point();
         for (Triangle v : this.vertices) {
            c.addEq(v.c);
         }

         c.scaleEq(1.0 / this.vertices.size());
         return c;
      }

      public boolean borders(Region r) {
         int len1 = this.vertices.size();
         int len2 = r.vertices.size();
         for (int i = 0; i < len1; i++) {
            int j = r.vertices.indexOf(this.vertices.get(i));
            if (j != -1) {
               return this.vertices.get((i + 1) % len1) == r.vertices.get((j + len2 - 1) % len2);
            }
         }

         return false;
      }
   }
}
