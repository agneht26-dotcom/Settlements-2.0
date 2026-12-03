/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 *
 * The straightening is ported from TongDaWay's PathSmoother (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod) and modified for Settlements 2 in 2026: its
 * Douglas-Peucker pass. S2: on double points; TongDaWay's two Chaikin corner cuts (at most 20 blocks) replaced by a
 * circular arc at each corner of at least the class's radius (docs/ROADS.md §3: royal 24, trade 16, lane 10, track 6),
 * as tight as the corner's legs allow where they are short (a switchback's hairpin); resampled every block.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A route made into a road's line: straight where it can be, curved at its corners, a point every block. */
public final class Smooth {
   /** Points closer than this to the line between their neighbours are dropped (grid steps and small wiggles). */
   static final double TOLERANCE = 3.0;

   private Smooth() {
   }

   /** 1m.72: whether a road's paving `half` either side of x, z keeps off what roads never pave (a settlement's lots). */
   @FunctionalInterface
   public interface Clear {
      boolean clear(double x, double z, double half);
   }

   /** 1m.72: the tighter corners tried where the road's own would take its paving over a lot: this part of its radius. */
   static final double TIGHT = 1.0 / 3.0;

   /**
    * 1m.72 (the user's pick "A: Keep width off lots": a curve cut a town's corner, its paving over the lots and a
    * house): as of(route, cls), unless its paving reaches lots (`clear`; not within Route.END_FREE of its ends) more than
    * the route's own does: then straightened to a block and curved at TIGHT of its radius, and failing that the route
    * itself, a point every block.
    */
   public static List<double[]> of(List<double[]> route, RoadClass cls, Clear clear) {
      List<double[]> out = of(route, cls);
      if (clear == null || route.size() < 2) {
         return out;
      }

      int off = squeezed(out, route, cls, clear);
      if (off == 0) {
         return out;
      }

      List<double[]> raw = ends(resample(route, 1.0), route);
      int own = squeezed(raw, route, cls, clear);
      if (off <= own) {
         return out;
      }

      List<double[]> tight = ends(resample(arcs(straighten(route, 1.0), cls.minRadius * TIGHT), 1.0), route);
      return squeezed(tight, route, cls, clear) <= own ? tight : raw;
   }

   /** How many of the line's points past END_FREE from the route's ends bring its paving onto a lot. */
   private static int squeezed(List<double[]> line, List<double[]> route, RoadClass cls, Clear clear) {
      double[] a = route.get(0);
      double[] b = route.get(route.size() - 1);
      int n = 0;
      for (double[] p : line) {
         if (Fast.hypot(p[0] - a[0], p[1] - a[1]) >= Route.END_FREE && Fast.hypot(p[0] - b[0], p[1] - b[1]) >= Route.END_FREE
            && !clear.clear(p[0], p[1], cls.width / 2.0)) {
            n++;
         }
      }

      return n;
   }

   /** The line with the route's ends kept exactly. */
   private static List<double[]> ends(List<double[]> line, List<double[]> route) {
      List<double[]> out = new java.util.ArrayList<>(line);
      out.set(0, route.get(0).clone());
      out.set(out.size() - 1, route.get(route.size() - 1).clone());
      return out;
   }

   /** The road's line, a point every block, both ends kept exactly. */
   public static List<double[]> of(List<double[]> route, RoadClass cls) {
      if (route.size() < 2) {
         return route;
      }

      List<double[]> corners = straighten(route, TOLERANCE);
      List<double[]> curved = arcs(corners, cls.minRadius);
      List<double[]> out = resample(curved, 1.0);
      out.set(0, route.get(0).clone());
      out.set(out.size() - 1, route.get(route.size() - 1).clone());
      return out;
   }

   /** Douglas-Peucker: the points that stand off the line between the kept ones by more than the tolerance. */
   static List<double[]> straighten(List<double[]> path, double tolerance) {
      int n = path.size();
      if (n < 3) {
         return new ArrayList<>(path);
      }

      boolean[] keep = new boolean[n];
      keep[0] = true;
      keep[n - 1] = true;
      Deque<int[]> stack = new ArrayDeque<>();
      stack.push(new int[]{0, n - 1});
      double tol2 = tolerance * tolerance;
      while (!stack.isEmpty()) {
         int[] range = stack.pop();
         int a = range[0];
         int b = range[1];
         double ax = path.get(a)[0];
         double az = path.get(a)[1];
         double dx = path.get(b)[0] - ax;
         double dz = path.get(b)[1] - az;
         double len2 = dx * dx + dz * dz;
         double worst = -1.0;
         int at = -1;
         for (int i = a + 1; i < b; i++) {
            double px = path.get(i)[0] - ax;
            double pz = path.get(i)[1] - az;
            double d2;
            if (len2 < 1.0E-6) {
               d2 = px * px + pz * pz;
            } else {
               double cross = px * dz - pz * dx;
               d2 = cross * cross / len2;
            }

            if (d2 > worst) {
               worst = d2;
               at = i;
            }
         }

         if (at >= 0 && worst > tol2) {
            keep[at] = true;
            stack.push(new int[]{a, at});
            stack.push(new int[]{at, b});
         }
      }

      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         if (keep[i]) {
            out.add(path.get(i));
         }
      }

      return out;
   }

   /**
    * Each inner corner replaced by an arc of the given radius tangent to both legs (a point every block along it), or as
    * big a one as fits in half of each leg.
    */
   static List<double[]> arcs(List<double[]> corners, double radius) {
      if (corners.size() < 3) {
         return corners;
      }

      List<double[]> out = new ArrayList<>();
      out.add(corners.get(0));
      for (int i = 1; i + 1 < corners.size(); i++) {
         double[] p = corners.get(i - 1);
         double[] c = corners.get(i);
         double[] q = corners.get(i + 1);
         double ix = c[0] - p[0];
         double iz = c[1] - p[1];
         double ox = q[0] - c[0];
         double oz = q[1] - c[1];
         double li = Fast.hypot(ix, iz);
         double lo = Fast.hypot(ox, oz);
         if (li < 1.0E-6 || lo < 1.0E-6) {
            out.add(c);
            continue;
         }

         ix /= li;
         iz /= li;
         ox /= lo;
         oz /= lo;
         double turn = Math.acos(Math.max(-1.0, Math.min(1.0, ix * ox + iz * oz)));
         if (turn < 1.0E-3) {
            out.add(c);
            continue;
         }

         double tangent = Math.min(radius * Math.tan(turn / 2.0), Math.min(li, lo) * 0.5);
         double r = tangent / Math.tan(turn / 2.0);
         double[] a = {c[0] - ix * tangent, c[1] - iz * tangent};
         double[] b = {c[0] + ox * tangent, c[1] + oz * tangent};
         // The centre on the inside of the turn, r from a along the leg's normal.
         double side = Math.signum(ix * oz - iz * ox);
         double nx = -iz * side;
         double nz = ix * side;
         double cx = a[0] + nx * r;
         double cz = a[1] + nz * r;
         double from = Math.atan2(a[1] - cz, a[0] - cx);
         double to = Math.atan2(b[1] - cz, b[0] - cx);
         double sweep = Math.IEEEremainder(to - from, 2.0 * Math.PI);
         int n = Math.max(1, (int)Math.ceil(Math.abs(sweep) * r));
         for (int k = 0; k <= n; k++) {
            double t = from + sweep * k / n;
            out.add(new double[]{cx + Math.cos(t) * r, cz + Math.sin(t) * r});
         }
      }

      out.add(corners.get(corners.size() - 1));
      return out;
   }

   /** The line with a point every `spacing` blocks along it (the last at its end). */
   static List<double[]> resample(List<double[]> line, double spacing) {
      List<double[]> out = new ArrayList<>();
      out.add(line.get(0).clone());
      double carry = 0.0;
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         double s = spacing - carry;
         while (s <= len) {
            double t = s / len;
            out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
            s += spacing;
         }

         carry = len - (s - spacing);
      }

      double[] last = line.get(line.size() - 1);
      double[] tail = out.get(out.size() - 1);
      if (Fast.hypot(last[0] - tail[0], last[1] - tail[1]) > spacing * 0.3) {
         out.add(last.clone());
      } else {
         out.set(out.size() - 1, last.clone());
      }

      return out;
   }

   /** The tightest curve along a line (the circumradius of each three points `span` apart), for the tests. */
   public static double tightest(List<double[]> line, int span) {
      double best = Double.MAX_VALUE;
      for (int i = span; i + span < line.size(); i++) {
         double[] a = line.get(i - span);
         double[] b = line.get(i);
         double[] c = line.get(i + span);
         double ab = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         double bc = Fast.hypot(c[0] - b[0], c[1] - b[1]);
         double ca = Fast.hypot(a[0] - c[0], a[1] - c[1]);
         double area2 = Math.abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]));
         if (area2 > 1.0E-9) {
            best = Math.min(best, ab * bc * ca / (2.0 * area2));
         }
      }

      return best;
   }
}
