/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * A way to every building outside a walled town's wall (the user's 2026-11-19 list, 1m.28, "theres not even a path coming
 * from the settlements connecting to the structures near the gates"; in the save a town's paved road out of its gate ended
 * 67 blocks out and the cottages beyond had their own paths, none to it; of 688 buildings outside the walls of six test
 * towns and cities 205 stood more than NEAR from any road, lane or street): a lane, a worn farm track as GateRoads lays,
 * from each such lot's edge to the nearest way outside the wall, straight, never across the wall, water or another
 * building, at most LINK_MAX long. The nearest lots first, so a lane laid serves its neighbours too.
 */
public final class OutsideLinks {
   static final double NEAR = 12.0;
   static final double LINK_MAX = 160.0;
   /** How many ways (each at its nearest point) are tried before a lot is left as it is. */
   static final int TRIES = 6;
   /** Per-thread switch for tests (on in the world). */
   public static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);

   /** LIST-40 1n.5: per-thread switch for tests (on in the world): a lot counts as served only by a way that reaches an outer gate. */
   public static final ThreadLocal<Boolean> GATES = ThreadLocal.withInitial(() -> true);

   private OutsideLinks() {
   }

   /** The lanes to add: one from each building outside the outer wall more than NEAR from any way. None in an unwalled place. */
   public static List<List<double[]>> link(List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, List<List<double[]>> roads, List<List<double[]>> lanes,
      List<List<double[]>> streets, BiPredicate<Double, Double> water) {
      List<List<double[]>> made = new ArrayList<>();
      List<double[]> outer = null;
      double wide = -1.0;
      for (CityPlan.Wall w : walls) {
         if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
            double[] b = Shapes.box(w.line());
            if (b[2] - b[0] > wide) {
               wide = b[2] - b[0];
               outer = w.line();
            }
         }
      }

      if (!ON.get() || outer == null) {
         return made;
      }

      List<List<double[]>> ways = new ArrayList<>();
      for (List<List<double[]>> group : List.of(roads, lanes, streets)) {
         for (List<double[]> w : group) {
            if (w.size() >= 2) {
               ways.add(w);
            }
         }
      }

      List<CityPlan.Plot> built = new ArrayList<>();
      List<double[]> boxes = new ArrayList<>();
      for (CityPlan.Plot p : plots) {
         if (p.footprint() != null && p.footprint().size() >= 3) {
            built.add(p);
            boxes.add(Shapes.box(p.footprint()));
         }
      }

      List<CityPlan.Plot> far = new ArrayList<>();
      List<Double> gaps = new ArrayList<>();
      for (CityPlan.Plot p : built) {
         double[] b = Shapes.box(p.footprint());
         if (p.outline() == null || p.outline().size() < 3 || Shapes.inside(outer, (b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)) {
            continue;
         }

         double d = gap(p.outline(), ways);
         if (d > NEAR) {
            far.add(p);
            gaps.add(d);
         }
      }

      List<Integer> order = new ArrayList<>();
      for (int i = 0; i < far.size(); i++) {
         order.add(i);
      }

      order.sort(Comparator.comparingDouble(gaps::get));
      for (int i : order) {
         CityPlan.Plot p = far.get(i);
         if (gap(p.outline(), ways) <= NEAR) {
            continue; // (a lane laid for a neighbour passes it)
         }

         double[] b = Shapes.box(p.outline());
         double mx = (b[0] + b[2]) / 2.0;
         double mz = (b[1] + b[3]) / 2.0;
         // The ways' nearest points outside the wall, the nearest first.
         List<double[]> targets = new ArrayList<>();
         for (List<double[]> w : ways) {
            double[] t = nearest(mx, mz, w);
            if (t != null && !Shapes.inside(outer, t[0], t[1]) && Shapes.edge(t[0], t[1], outer) > 2.0) {
               targets.add(t);
            }
         }

         targets.sort(Comparator.comparingDouble(t -> Fast.hypot(t[0] - mx, t[1] - mz)));
         for (int k = 0; k < Math.min(TRIES, targets.size()); k++) {
            double[] t = targets.get(k);
            double[] s = nearestOnRing(t[0], t[1], p.outline());
            double len = Fast.hypot(t[0] - s[0], t[1] - s[1]);
            if (len > LINK_MAX || len < 1.0) {
               continue;
            }

            if (clear(s, t, p, built, boxes, outer, water)) {
               List<double[]> lane = List.of(s, t);
               made.add(lane);
               ways.add(lane);
               break;
            }
         }
      }

      // LIST-40 1n.5: then every building outside the wall to a gate, by lanes found round water and buildings (GateLanes).
      if (GATES.get()) {
         List<double[]> gates = new ArrayList<>();
         for (CityPlan.Wall w : walls) {
            if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
               gates.addAll(w.gates());
            }
         }

         made.addAll(GateLanes.lay(plots, outer, gates, ways, water));
      }

      return made;
   }

   /** The nearest a lot's outline comes to any way (0 where a way runs into it). */
   static double gap(List<double[]> outline, List<List<double[]>> ways) {
      double best = Double.MAX_VALUE;
      for (double[] q : outline) {
         for (List<double[]> w : ways) {
            best = Math.min(best, Shapes.polyline(q[0], q[1], w));
         }
      }

      for (List<double[]> w : ways) {
         for (double[] q : w) {
            if (Shapes.inside(outline, q[0], q[1])) {
               return 0.0;
            }
         }
      }

      return best;
   }

   /** The straight lane s-t: dry, outside the wall, through no building but its own lot's (every block along it). */
   private static boolean clear(double[] s, double[] t, CityPlan.Plot self, List<CityPlan.Plot> built, List<double[]> boxes, List<double[]> outer,
      BiPredicate<Double, Double> water) {
      double len = Fast.hypot(t[0] - s[0], t[1] - s[1]);
      int n = Math.max(1, (int)Math.ceil(len));
      for (int i = 0; i <= n; i++) {
         double x = s[0] + (t[0] - s[0]) * i / n;
         double z = s[1] + (t[1] - s[1]) * i / n;
         if (Shapes.inside(outer, x, z) || water != null && water.test(x, z)) {
            return false;
         }

         for (int k = 0; k < built.size(); k++) {
            double[] b = boxes.get(k);
            CityPlan.Plot q = built.get(k);
            if (q != self && x >= b[0] - 1.0 && x <= b[2] + 1.0 && z >= b[1] - 1.0 && z <= b[3] + 1.0 && Shapes.inside(q.footprint(), x, z)) {
               return false;
            }
         }
      }

      return true;
   }

   /** The nearest point of a polyline to (x, z). */
   static double[] nearest(double x, double z, List<double[]> line) {
      double[] best = null;
      double bd = Double.MAX_VALUE;
      for (int i = 0; i + 1 < line.size(); i++) {
         double[] p = onSegment(x, z, line.get(i), line.get(i + 1));
         double d = Fast.hypot(p[0] - x, p[1] - z);
         if (d < bd) {
            bd = d;
            best = p;
         }
      }

      return best;
   }

   /** The nearest point of a closed ring to (x, z). */
   static double[] nearestOnRing(double x, double z, List<double[]> ring) {
      List<double[]> closed = new ArrayList<>(ring);
      closed.add(ring.get(0));
      return nearest(x, z, closed);
   }

   private static double[] onSegment(double x, double z, double[] a, double[] b) {
      double dx = b[0] - a[0];
      double dz = b[1] - a[1];
      double l2 = dx * dx + dz * dz;
      double u = l2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
      return new double[]{a[0] + u * dx, a[1] + u * dz};
   }
}
