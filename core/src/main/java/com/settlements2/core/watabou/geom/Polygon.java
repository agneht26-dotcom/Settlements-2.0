/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/**
 * A polygon as a list of shared, mutable points (watabou's Polygon abstract over Array&lt;Point&gt;). Lookups such
 * as indexOf compare points by identity.
 */
public final class Polygon extends ArrayList<Point> {
   private static final double DELTA = 0.000001;

   public Polygon() {
   }

   public Polygon(Collection<Point> vertices) {
      super(vertices);
   }

   public static Polygon of(Point... points) {
      Polygon p = new Polygon();
      for (Point point : points) {
         p.add(point);
      }

      return p;
   }

   /** Moves each vertex to the matching vertex of p (the points themselves stay shared). */
   public void set(List<Point> p) {
      for (int i = 0; i < p.size(); i++) {
         this.get(i).set(p.get(i));
      }
   }

   public Point last() {
      return this.get(this.size() - 1);
   }

   /** Signed area. */
   public double square() {
      Point v1 = this.last();
      Point v2 = this.get(0);
      double s = v1.x * v2.y - v2.x * v1.y;
      for (int i = 1; i < this.size(); i++) {
         v1 = v2;
         v2 = this.get(i);
         s += v1.x * v2.y - v2.x * v1.y;
      }

      return s * 0.5;
   }

   public double perimeter() {
      double[] len = {0.0};
      this.forEdge((v0, v1) -> len[0] += Point.distance(v0, v1));
      return len[0];
   }

   /** 1.00 for a circle, 0.79 for a square, 0.60 for a triangle. */
   public double compactness() {
      double p = this.perimeter();
      return 4.0 * Math.PI * this.square() / (p * p);
   }

   /** Average of the vertices (a fast approximation of the centroid). */
   public Point center() {
      Point c = new Point();
      for (Point v : this) {
         c.addEq(v);
      }

      c.scaleEq(1.0 / this.size());
      return c;
   }

   public Point centroid() {
      double[] acc = {0.0, 0.0, 0.0};
      this.forEdge((v0, v1) -> {
         double f = GeomUtils.cross(v0.x, v0.y, v1.x, v1.y);
         acc[2] += f;
         acc[0] += (v0.x + v1.x) * f;
         acc[1] += (v0.y + v1.y) * f;
      });
      double s6 = 1.0 / (3.0 * acc[2]);
      return new Point(s6 * acc[0], s6 * acc[1]);
   }

   /** Identity lookup (ArrayList.contains would also use identity, since Point does not override equals). */
   public boolean containsPoint(Point v) {
      return this.indexOf(v) != -1;
   }

   public void forEdge(BiConsumer<Point, Point> f) {
      int len = this.size();
      for (int i = 0; i < len; i++) {
         f.accept(this.get(i), this.get((i + 1) % len));
      }
   }

   /** Like forEdge, without the closing edge. */
   public void forSegment(BiConsumer<Point, Point> f) {
      for (int i = 0; i < this.size() - 1; i++) {
         f.accept(this.get(i), this.get(i + 1));
      }
   }

   public void offset(Point p) {
      for (Point v : this) {
         v.offset(p.x, p.y);
      }
   }

   public void rotate(double a) {
      double cosA = Math.cos(a);
      double sinA = Math.sin(a);
      for (Point v : this) {
         double vx = v.x * cosA - v.y * sinA;
         double vy = v.y * cosA + v.x * sinA;
         v.setTo(vx, vy);
      }
   }

   public boolean isConvexVertexi(int i) {
      int len = this.size();
      Point v0 = this.get((i + len - 1) % len);
      Point v1 = this.get(i);
      Point v2 = this.get((i + 1) % len);
      return GeomUtils.cross(v1.x - v0.x, v1.y - v0.y, v2.x - v1.x, v2.y - v1.y) > 0.0;
   }

   public boolean isConvexVertex(Point v1) {
      Point v0 = this.prev(v1);
      Point v2 = this.next(v1);
      return GeomUtils.cross(v1.x - v0.x, v1.y - v0.y, v2.x - v1.x, v2.y - v1.y) > 0.0;
   }

   public boolean isConvex() {
      for (Point v : this) {
         if (!this.isConvexVertex(v)) {
            return false;
         }
      }

      return true;
   }

   public Point smoothVertexi(int i, double f) {
      Point v = this.get(i);
      int len = this.size();
      Point prev = this.get((i + len - 1) % len);
      Point next = this.get((i + 1) % len);
      return new Point((prev.x + v.x * f + next.x) / (2.0 + f), (prev.y + v.y * f + next.y) / (2.0 + f));
   }

   public Point smoothVertex(Point v, double f) {
      Point prev = this.prev(v);
      Point next = this.next(v);
      return new Point(prev.x + v.x * f + next.x, prev.y + v.y * f + next.y).scale(1.0 / (2.0 + f));
   }

   public Point smoothVertex(Point v) {
      return this.smoothVertex(v, 1.0);
   }

   /**
    * The original's "minimal distance from any vertex" - which, as written there, always returns the distance to the
    * first vertex. Kept as it is: the ward placement and patch trimming were tuned with it.
    */
   public double distance(Point p) {
      Point v0 = this.get(0);
      double d = Point.distance(v0, p);
      return d;
   }

   /** The real minimal distance from any vertex to p (the fixed version of distance). */
   public double minVertexDistance(Point p) {
      double d = Double.MAX_VALUE;
      for (Point v : this) {
         d = Math.min(d, Point.distance(v, p));
      }

      return d;
   }

   public Polygon smoothVertexEq(double f) {
      int len = this.size();
      Point v1 = this.get(len - 1);
      Point v2 = this.get(0);
      Polygon result = new Polygon();
      for (int i = 0; i < len; i++) {
         Point v0 = v1;
         v1 = v2;
         v2 = this.get((i + 1) % len);
         result.add(new Point((v0.x + v1.x * f + v2.x) / (2.0 + f), (v0.y + v1.y * f + v2.y) / (2.0 + f)));
      }

      return result;
   }

   public Polygon filterShort(double threshold) {
      int i = 1;
      Point v0 = this.get(0);
      Point v1;
      Polygon result = new Polygon();
      result.add(v0);
      do {
         do {
            v1 = this.get(i++);
         } while (Point.distance(v0, v1) < threshold && i < this.size());

         result.add(v0 = v1);
      } while (i < this.size());

      return result;
   }

   /**
    * Insets one edge (given by its first vertex) by d. Not very reliable, but usually works (better for convex
    * vertices than concave ones); keeps the number of vertices.
    */
   public void inset(Point p1, double d) {
      int i1 = this.indexOf(p1);
      int i0 = i1 > 0 ? i1 - 1 : this.size() - 1;
      Point p0 = this.get(i0);
      int i2 = i1 < this.size() - 1 ? i1 + 1 : 0;
      Point p2 = this.get(i2);
      int i3 = i2 < this.size() - 1 ? i2 + 1 : 0;
      Point p3 = this.get(i3);
      Point v0 = p1.subtract(p0);
      Point v1 = p2.subtract(p1);
      Point v2 = p3.subtract(p2);
      double cos = v0.dot(v1) / v0.length() / v1.length();
      double z = v0.x * v1.y - v0.y * v1.x;
      double t = d / Math.sqrt(1.0 - cos * cos);
      if (z > 0.0) {
         t = Math.min(t, v0.length() * 0.99);
      } else {
         t = Math.min(t, v1.length() * 0.5);
      }

      t *= Math.signum(z);
      this.set(i1, p1.subtract(v0.norm(t)));
      cos = v1.dot(v2) / v1.length() / v2.length();
      z = v1.x * v2.y - v1.y * v2.x;
      t = d / Math.sqrt(1.0 - cos * cos);
      if (z > 0.0) {
         t = Math.min(t, v2.length() * 0.99);
      } else {
         t = Math.min(t, v1.length() * 0.5);
      }

      this.set(i2, p2.add(v2.norm(t)));
   }

   public Polygon insetAll(double[] d) {
      Polygon p = new Polygon(this);
      for (int i = 0; i < p.size(); i++) {
         if (d[i] != 0.0) {
            p.inset(p.get(i), d[i]);
         }
      }

      return p;
   }

   public void insetEq(double d) {
      for (int i = 0; i < this.size(); i++) {
         this.inset(this.get(i), d);
      }
   }

   /**
    * Insets all edges by their own distances. Fairly reliable for convex and concave vertices if all distances are
    * equal; changes the number of vertices.
    */
   public Polygon buffer(double[] d) {
      // A polygon (probably invalid) of the offset edges.
      Polygon q = new Polygon();
      int[] i = {0};
      this.forEdge((v0, v1) -> {
         double dd = d[i[0]++];
         if (dd == 0.0) {
            q.add(v0);
            q.add(v1);
         } else {
            Point v = v1.subtract(v0);
            Point n = v.rotate90().norm(dd);
            q.add(v0.add(n));
            q.add(v1.add(n));
         }
      });

      // Made valid by cutting it where it intersects itself: every edge against every other, the intersection added
      // twice (for one edge and for the other).
      boolean wasCut;
      int lastEdge = 0;
      do {
         wasCut = false;
         int n = q.size();
         for (int a = lastEdge; a < n - 2; a++) {
            lastEdge = a;
            Point p11 = q.get(a);
            Point p12 = q.get(a + 1);
            double x1 = p11.x;
            double y1 = p11.y;
            double dx1 = p12.x - x1;
            double dy1 = p12.y - y1;
            for (int b = a + 2; b < (a > 0 ? n : n - 1); b++) {
               Point p21 = q.get(b);
               Point p22 = b < n - 1 ? q.get(b + 1) : q.get(0);
               double x2 = p21.x;
               double y2 = p21.y;
               double dx2 = p22.x - x2;
               double dy2 = p22.y - y2;
               Point in = GeomUtils.intersectLines(x1, y1, dx1, dy1, x2, y2, dx2, dy2);
               if (in != null && in.x > DELTA && in.x < 1.0 - DELTA && in.y > DELTA && in.y < 1.0 - DELTA) {
                  Point pn = new Point(x1 + dx1 * in.x, y1 + dy1 * in.x);
                  q.add(b + 1, pn);
                  q.add(a + 1, pn);
                  wasCut = true;
                  break;
               }
            }

            if (wasCut) {
               break;
            }
         }
      } while (wasCut);

      // Every part of it checked: the biggest is the result.
      List<Integer> regular = new ArrayList<>();
      for (int k = 0; k < q.size(); k++) {
         regular.add(k);
      }

      Polygon bestPart = null;
      double bestPartSq = Double.NEGATIVE_INFINITY;
      while (!regular.isEmpty()) {
         List<Integer> indices = new ArrayList<>();
         int start = regular.get(0);
         int k = start;
         int guard = 0;
         do {
            indices.add(k);
            regular.remove((Integer)k);
            int next = (k + 1) % q.size();
            Point v = q.get(next);
            int next1 = q.indexOf(v);
            if (next1 == next) {
               next1 = q.lastIndexOf(v);
            }

            k = next1 == -1 ? next : next1;
         } while (k != start && ++guard < 100000);

         Polygon p = new Polygon();
         for (int idx : indices) {
            p.add(q.get(idx));
         }

         double s = p.square();
         if (s > bestPartSq) {
            bestPart = p;
            bestPartSq = s;
         }
      }

      return bestPart;
   }

   public Polygon bufferEq(double d) {
      double[] all = new double[this.size()];
      java.util.Arrays.fill(all, d);
      return this.buffer(all);
   }

   /**
    * Insets all edges by their own distances; cannot outset. Works very well for convex polygons, less so for concave
    * ones; the result is convex.
    */
   public Polygon shrink(double[] d) {
      Polygon[] q = {new Polygon(this)};
      int[] i = {0};
      this.forEdge((v1, v2) -> {
         double dd = d[i[0]++];
         if (dd > 0.0) {
            Point v = v2.subtract(v1);
            Point n = v.rotate90().norm(dd);
            q[0] = q[0].cut(v1.add(n), v2.add(n), 0.0).get(0);
         }
      });
      return q[0];
   }

   public Polygon shrinkEq(double d) {
      double[] all = new double[this.size()];
      java.util.Arrays.fill(all, d);
      return this.shrink(all);
   }

   /** Cuts a peel of width d along one edge (given by its first vertex). */
   public Polygon peel(Point v1, double d) {
      int i1 = this.indexOf(v1);
      int i2 = i1 == this.size() - 1 ? 0 : i1 + 1;
      Point v2 = this.get(i2);
      Point v = v2.subtract(v1);
      Point n = v.rotate90().norm(d);
      return this.cut(v1.add(n), v2.add(n), 0.0).get(0);
   }

   /** Leaves only n vertices, dropping the ones that matter least. */
   public void simplify(int n) {
      int len = this.size();
      while (len > n) {
         int result = 0;
         double min = Double.POSITIVE_INFINITY;
         Point b = this.get(len - 1);
         Point c = this.get(0);
         for (int i = 0; i < len; i++) {
            Point a = b;
            b = c;
            c = this.get((i + 1) % len);
            double measure = Math.abs(a.x * (b.y - c.y) + b.x * (c.y - a.y) + c.x * (a.y - b.y));
            if (measure < min) {
               result = i;
               min = measure;
            }
         }

         this.remove(result);
         len--;
      }
   }

   /** Index of the edge a-b (a then b), or -1. */
   public int findEdge(Point a, Point b) {
      int index = this.indexOf(a);
      return index != -1 && this.get((index + 1) % this.size()) == b ? index : -1;
   }

   public Point next(Point a) {
      return this.get((this.indexOf(a) + 1) % this.size());
   }

   public Point prev(Point a) {
      return this.get((this.indexOf(a) + this.size() - 1) % this.size());
   }

   public Point vector(Point v) {
      return this.next(v).subtract(v);
   }

   public Point vectori(int i) {
      return this.get(i == this.size() - 1 ? 0 : i + 1).subtract(this.get(i));
   }

   /** Shares an edge with another polygon. */
   public boolean borders(Polygon another) {
      int len1 = this.size();
      int len2 = another.size();
      for (int i = 0; i < len1; i++) {
         int j = another.indexOf(this.get(i));
         if (j != -1) {
            Point next = this.get((i + 1) % len1);
            if (next == another.get((j + 1) % len2) || next == another.get((j + len2 - 1) % len2)) {
               return true;
            }
         }
      }

      return false;
   }

   /** {minX, minY, maxX, maxY}. */
   public double[] bounds() {
      double[] r = {this.get(0).x, this.get(0).y, this.get(0).x, this.get(0).y};
      for (Point v : this) {
         r[0] = Math.min(r[0], v.x);
         r[1] = Math.min(r[1], v.y);
         r[2] = Math.max(r[2], v.x);
         r[3] = Math.max(r[3], v.y);
      }

      return r;
   }

   public List<Polygon> split(Point p1, Point p2) {
      return this.spliti(this.indexOf(p1), this.indexOf(p2));
   }

   public List<Polygon> spliti(int i1, int i2) {
      if (i1 > i2) {
         int t = i1;
         i1 = i2;
         i2 = t;
      }

      Polygon a = new Polygon(this.subList(i1, i2 + 1));
      Polygon b = new Polygon(this.subList(i2, this.size()));
      b.addAll(this.subList(0, i1 + 1));
      return List.of(a, b);
   }

   /** Cuts it along the line p1-p2 into two halves (left first), with a gap between them; or a copy of it whole. */
   public List<Polygon> cut(Point p1, Point p2, double gap) {
      double x1 = p1.x;
      double y1 = p1.y;
      double dx1 = p2.x - x1;
      double dy1 = p2.y - y1;
      int len = this.size();
      int edge1 = 0;
      double ratio1 = 0.0;
      int edge2 = 0;
      double ratio2 = 0.0;
      int count = 0;
      for (int i = 0; i < len; i++) {
         Point v0 = this.get(i);
         Point v1 = this.get((i + 1) % len);
         double x2 = v0.x;
         double y2 = v0.y;
         double dx2 = v1.x - x2;
         double dy2 = v1.y - y2;
         Point t = GeomUtils.intersectLines(x1, y1, dx1, dy1, x2, y2, dx2, dy2);
         if (t != null && t.y >= 0.0 && t.y <= 1.0) {
            switch (count) {
               case 0 -> {
                  edge1 = i;
                  ratio1 = t.x;
               }
               case 1 -> {
                  edge2 = i;
                  ratio2 = t.x;
               }
               default -> {
               }
            }

            count++;
         }
      }

      if (count == 2) {
         Point point1 = p1.add(p2.subtract(p1).scale(ratio1));
         Point point2 = p1.add(p2.subtract(p1).scale(ratio2));
         Polygon half1 = new Polygon(this.subList(edge1 + 1, edge2 + 1));
         half1.add(0, point1);
         half1.add(point2);
         Polygon half2 = new Polygon(this.subList(edge2 + 1, this.size()));
         half2.addAll(this.subList(0, edge1 + 1));
         half2.add(0, point2);
         half2.add(point1);
         if (gap > 0.0) {
            half1 = half1.peel(point2, gap / 2.0);
            half2 = half2.peel(point1, gap / 2.0);
         }

         Point v = this.vectori(edge1);
         return GeomUtils.cross(dx1, dy1, v.x, v.y) > 0.0 ? List.of(half1, half2) : List.of(half2, half1);
      }

      return List.of(new Polygon(this));
   }

   public List<Polygon> cut(Point p1, Point p2) {
      return this.cut(p1, p2, 0.0);
   }

   /** Inverse-distance weights of the vertices for p. */
   public double[] interpolate(Point p) {
      double sum = 0.0;
      double[] dd = new double[this.size()];
      for (int i = 0; i < this.size(); i++) {
         double d = 1.0 / Point.distance(this.get(i), p);
         sum += d;
         dd[i] = d;
      }

      for (int i = 0; i < dd.length; i++) {
         dd[i] /= sum;
      }

      return dd;
   }

   public Point min(ToDoubleFunction<Point> f) {
      Point result = this.get(0);
      double min = f.applyAsDouble(result);
      for (int i = 1; i < this.size(); i++) {
         double m = f.applyAsDouble(this.get(i));
         if (m < min) {
            result = this.get(i);
            min = m;
         }
      }

      return result;
   }

   public Point max(ToDoubleFunction<Point> f) {
      Point result = this.get(0);
      double max = f.applyAsDouble(result);
      for (int i = 1; i < this.size(); i++) {
         double m = f.applyAsDouble(this.get(i));
         if (m > max) {
            result = this.get(i);
            max = m;
         }
      }

      return result;
   }

   public static Polygon rect(double w, double h) {
      return of(new Point(-w / 2, -h / 2), new Point(w / 2, -h / 2), new Point(w / 2, h / 2), new Point(-w / 2, h / 2));
   }

   public static Polygon regular(int n, double r) {
      Polygon p = new Polygon();
      for (int i = 0; i < n; i++) {
         double a = (double)i / n * Math.PI * 2.0;
         p.add(new Point(r * Math.cos(a), r * Math.sin(a)));
      }

      return p;
   }

   public static Polygon circle(double r) {
      return regular(16, r);
   }

   // Identity semantics for the list itself: two polygons with equal points are still different patches' shapes.
   @Override
   public boolean equals(Object o) {
      return this == o;
   }

   @Override
   public int hashCode() {
      return System.identityHashCode(this);
   }
}
