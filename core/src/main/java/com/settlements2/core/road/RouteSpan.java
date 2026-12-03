/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;

/**
 * 1m.43 (the user's 2026-11-19 list; their pick of 2026-11-20, "Its method, our look": Abridged's way of finding a
 * crossing, two banks of about one height with a gap between, our own bridges; docs/ABRIDGED-RESEARCH.md): a found route
 * that goes well round (DETOUR) between two of its points is looked at along the straight line between them; every gap
 * on that line Profile would bridge (Profile.gapEnd, the same rule: a drop of CLIFF, the far bank within SAME_SIDE of
 * the near one's height within SPAN, only lower between) with dry banks, open (no closed cell, Route.Cost) and no wide
 * water (Route.WIDE) unless the road may cross it, is a crossing. With one to GAPS of them, the route between the two
 * points becomes: a search to the first gap's near bank, straight over it, a search on to the next, ..., to the second
 * point; kept when it is SAVE shorter. Done on the found route, as its loops are cut (Route.unloop), not as moves in the
 * search. The leg searches are run with this pass off.
 */
final class RouteSpan {
   /** The route between two points is looked at when it is at least this many times their straight distance... */
   static final double DETOUR = 1.2;
   /** ...and this many blocks more. */
   static final double SLACK = 40.0;
   /** The longest straight line looked along. */
   static final double LONGEST = 2048.0;
   /** Route points looked at about this many blocks apart. */
   static final double STRIDE = 32.0;
   /** At most this many lines are read from the land per route. */
   static final int LINES = 6;
   /** At most this many new routes are searched per route. */
   static final int TRIES = 2;
   /** At most this many gaps on one line (more: rough land, not a crossing). */
   static final int GAPS = 3;
   /** The road runs straight this many blocks onto a bridge either end. */
   static final int APPROACH = 8;
   /** A new route is kept when it is this much shorter (a part of the old one's length, and SLACK). */
   static final double SAVE = 0.1;
   /** Per-thread switch for tests and for the leg searches (on in the world). */
   static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);

   private RouteSpan() {
   }

   static List<double[]> cut(List<double[]> route, TerrainSource land, RoadClass cls, Route.Cost cost, boolean across) {
      if (!ON.get() || route.size() < 3) {
         return route;
      }

      int n = route.size();
      double[] arc = arc(route);
      List<Integer> at = new ArrayList<>();
      at.add(0);
      for (int k = 1; k < n - 1; k++) {
         if (arc[k] - arc[at.get(at.size() - 1)] >= STRIDE) {
            at.add(k);
         }
      }

      at.add(n - 1);
      List<double[]> candidates = new ArrayList<>();
      for (int p = 0; p < at.size(); p++) {
         for (int q = p + 1; q < at.size(); q++) {
            int i = at.get(p);
            int j = at.get(q);
            double along = arc[j] - arc[i];
            double straight = dist(route.get(i), route.get(j));
            if (straight <= LONGEST && along >= DETOUR * straight + SLACK) {
               candidates.add(new double[]{along - straight, i, j});
            }
         }
      }

      candidates.sort((a, b) -> Double.compare(b[0], a[0]));
      int tries = 0;
      for (int c = 0; c < Math.min(LINES, candidates.size()) && tries < TRIES; c++) {
         int i = (int)candidates.get(c)[1];
         int j = (int)candidates.get(c)[2];
         List<double[][]> gaps = gaps(route.get(i), route.get(j), land, cost, across);
         if (gaps == null || gaps.isEmpty()) {
            continue;
         }

         tries++;
         List<double[]> middle = splice(route.get(i), route.get(j), gaps, land, cls, cost, across);
         double old = arc[j] - arc[i];
         if (middle != null && length(middle) <= old - SAVE * old - SLACK) {
            List<double[]> out = new ArrayList<>(route.subList(0, i));
            out.addAll(middle);
            out.addAll(route.subList(j + 1, n));
            return out;
         }
      }

      return route;
   }

   /**
    * The crossings on the straight line from a to b, each {near approach, near bank, far bank, far approach}; null when
    * there are more than GAPS.
    */
   static List<double[][]> gaps(double[] a, double[] b, TerrainSource land, Route.Cost cost, boolean across) {
      int m = (int)Math.ceil(dist(a, b));
      if (m < 4) {
         return List.of();
      }

      double dx = (b[0] - a[0]) / m;
      double dz = (b[1] - a[1]) / m;
      double[] ground = new double[m + 1];
      boolean[] wet = new boolean[m + 1];
      for (int k = 0; k <= m; k++) {
         double x = a[0] + dx * k;
         double z = a[1] + dz * k;
         double water = land.fineWaterSurface(x, z);
         wet[k] = !Double.isNaN(water);
         ground[k] = wet[k] ? Math.max(land.height(x, z), water + 1.0) : land.height(x, z);
      }

      List<double[][]> out = new ArrayList<>();
      int k = APPROACH;
      while (k < m - APPROACH) {
         int e = Profile.gapEnd(ground, k);
         if (e < 0 || e > m - APPROACH || wet[k] || wet[e] || !crossing(a, dx, dz, k, e, ground, wet, land, cost, across)) {
            k++;
            continue;
         }

         if (out.size() == GAPS) {
            return null;
         }

         out.add(new double[][]{{a[0] + dx * (k - APPROACH), a[1] + dz * (k - APPROACH)}, {a[0] + dx * k, a[1] + dz * k},
            {a[0] + dx * e, a[1] + dz * e}, {a[0] + dx * (e + APPROACH), a[1] + dz * (e + APPROACH)}});
         k = e + APPROACH;
      }

      return out;
   }

   /** Whether gap k..e is open, without wide water (unless across), its approaches level with its banks. */
   private static boolean crossing(double[] a, double dx, double dz, int k, int e, double[] ground, boolean[] wet, TerrainSource land,
      Route.Cost cost, boolean across) {
      for (int s = 0; s < APPROACH; s++) {
         if (wet[k - s] || wet[e + s] || Math.abs(ground[k - s] - ground[k]) > Profile.SAME_SIDE || Math.abs(ground[e + s] - ground[e]) > Profile.SAME_SIDE) {
            return false;
         }
      }

      for (int s = k - APPROACH; s <= e + APPROACH; s++) {
         double x = a[0] + dx * s;
         double z = a[1] + dz * s;
         double f = cost.factor(x, z, Route.FINE);
         if (Double.isInfinite(f) || Double.isNaN(f) || wet[s] && !across && wide(land, x, z)) {
            return false;
         }
      }

      return true;
   }

   /** The new way from a to b over the gaps: searched legs between the crossings, straight over each; null when a leg fails. */
   private static List<double[]> splice(double[] a, double[] b, List<double[][]> gaps, TerrainSource land, RoadClass cls, Route.Cost cost,
      boolean across) {
      List<double[]> out = new ArrayList<>();
      double[] from = a;
      boolean was = ON.get();
      ON.set(false);
      try {
         for (int g = 0; g <= gaps.size(); g++) {
            double[] to = g < gaps.size() ? gaps.get(g)[0] : b;
            if (dist(from, to) > 1.0) {
               List<double[]> leg = Route.find(land, from, to, cls, cost, across, false, Route.ROUND_CAP);
               if (leg.isEmpty()) {
                  return null;
               }

               if (!out.isEmpty() && dist(out.get(out.size() - 1), leg.get(0)) < 0.5) {
                  leg = leg.subList(1, leg.size());
               }

               out.addAll(leg);
            } else if (out.isEmpty()) {
               out.add(from);
            }

            if (g < gaps.size()) {
               double[][] gap = gaps.get(g);
               out.add(gap[1]);
               out.add(gap[2]);
               out.add(gap[3]);
               from = gap[3];
            }
         }
      } finally {
         ON.set(was);
      }

      return out;
   }

   static double[] arc(List<double[]> route) {
      double[] arc = new double[route.size()];
      for (int k = 1; k < route.size(); k++) {
         arc[k] = arc[k - 1] + dist(route.get(k), route.get(k - 1));
      }

      return arc;
   }

   static double length(List<double[]> route) {
      return route.size() < 2 ? 0.0 : arc(route)[route.size() - 1];
   }

   private static double dist(double[] a, double[] b) {
      return Fast.hypot(b[0] - a[0], b[1] - a[1]);
   }

   /** Whether the water at x, z is wide (Route.Search's rule: no land within Route.WIDE on 16 bearings). */
   private static boolean wide(TerrainSource land, double x, double z) {
      for (int d = 0; d < 16; d++) {
         double angle = d * Math.PI / 8.0;
         for (double r = 8.0; r <= Route.WIDE; r += 8.0) {
            if (!land.water(x + Math.cos(angle) * r, z + Math.sin(angle) * r)) {
               return false;
            }
         }
      }

      return true;
   }
}
