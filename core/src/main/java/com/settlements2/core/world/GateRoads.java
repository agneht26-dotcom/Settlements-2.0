/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * R10 (docs/ROADS.md §10, step 1 of §11.4; the user: "make the current path end 100 blocks after the outer gates then
 * connect the upcoming roads to that new end of the current paths, but make sure all the structures outside the walls
 * still gets paths connected by the settlements path system"; pick "Farm track",
 * docs/picks/roads-step1-gate-roads-2026-11-11.json). A walled town's roads out (watabou's, from each outer gate to the
 * edge of its land, 400-900 blocks) end {@link #END} blocks past the gate: there Settlements 2.0: Roads joins its road
 * to the town's. Past that the old line goes on as a lane, a narrow worn farm track, only as far as the last thing
 * outside the walls that needs it (a farm, mill, pasture or outside landmark fronting it, a hamlet's way or a lane
 * joining it), then stops. Roads not from an outer gate (the hamlets' ways) are left as they are.
 */
public final class GateRoads {
   /** Blocks of road past the outer gate (R10). */
   public static final double END = 100.0;
   /** A gate road's end is this near its gate. */
   private static final double AT_GATE = 10.0;
   /** A lot (its outline) this near the line fronts it. */
   private static final double FRONTS = 8.0;
   /** A way's end this near the line joins it. */
   private static final double JOINS = 3.0;
   /** The track runs this far past the last thing on it (to its gate or way, not just level with it). */
   private static final double PAST = 6.0;
   /** Steps along the line, looking for dry ground to end on. */
   private static final double STEP = 2.0;
   /**
    * The 36th list's 1h.12: a road carried over a river goes on this far past the far bank (dry ground there), so its
    * bridge's ramp comes down on the land and the road between the towns joins it beyond. As far as the longest ramp a
    * stone bridge can have (StreetLayout: its deck up to 19 over the water, a level landing past the bank and the ramp a
    * block down every RAMP_RUN, at most RAMP_MAX and the landing): 16 left a planned town's bridge ending on its deck at
    * the road's end, a step where the road went on.
    */
   static final double BANK = StreetLayout.RAMP_MAX + 20.0;
   /** 1h.12: water this far across at least along a road is a river to bridge (a puddle or a wet column is not). */
   static final double RIVER = 3.0;
   /** 1h.12: and this far across at most: StreetLayout bridges water up to 64 across (wider is left unbridged). */
   static final double SPAN = 60.0;

   /** Tests only: the roads left as watabou made them, on this thread (for comparing). */
   public static final ThreadLocal<Boolean> OFF = ThreadLocal.withInitial(() -> false);

   private GateRoads() {
   }

   /** The roads after the trim, and the farm tracks to add to the lanes. */
   public record Trimmed(List<List<double[]>> roads, List<List<double[]>> tracks) {
   }

   /**
    * The town's roads ended {@link #END} past its outer gates, each from its gate outward (the last point the end the
    * road network joins), and the tracks on to the outlying things. {@code water} says where the ground is wet (an end
    * is moved on to dry ground, never left in a river).
    */
   public static Trimmed trim(List<List<double[]>> roads, List<CityPlan.Wall> walls, List<CityPlan.Plot> plots, List<List<double[]>> lanes,
      BiPredicate<Double, Double> water) {
      return trim(roads, walls, plots, lanes, water, List.of(), false);
   }

   /**
    * As above; with `bridge` (the 36th list's 1h.12, the user: "atleast 1 bridge should be built for towns, market towns,
    * city and capital, even if its not a river sided or split settlement", and their picks "a bridge in any capital, city,
    * town, market town if they are near a river" and "River within its fields: a river inside the town's land or its
    * fields; a road from the nearest gate over it on a stone bridge"): when none of its `streets` nor its roads as
    * trimmed crosses water, the road out that reaches a river soonest past its gate goes on over it, BANK past the far
    * bank, and the town's bridge is built where it crosses (StreetLayout, as on every road over water).
    */
   public static Trimmed trim(List<List<double[]>> roads, List<CityPlan.Wall> walls, List<CityPlan.Plot> plots, List<List<double[]>> lanes,
      BiPredicate<Double, Double> water, List<List<double[]>> streets, boolean bridge) {
      List<CityPlan.Wall> outer = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
            outer.add(w);
         }
      }

      if (OFF.get() || outer.isEmpty()) {
         return new Trimmed(roads, List.of());
      }

      // The roads from an outer gate, each turned to run from its gate; the others (hamlet ways) as they are.
      List<List<double[]>> fromGate = new ArrayList<>();
      List<List<double[]>> others = new ArrayList<>();
      for (List<double[]> road : roads) {
         List<double[]> r = road.size() < 2 ? null : fromGate(road, outer);
         if (r == null) {
            others.add(road);
         } else {
            fromGate.add(r);
         }
      }

      // What is outside the walls and may need a way: the lots, and the ends of the other ways.
      List<List<double[]>> outside = new ArrayList<>();
      for (CityPlan.Plot q : plots) {
         if (q.outline() != null && q.outline().size() >= 3 && !insideAny(outer, centroid(q.outline()))) {
            outside.add(q.outline());
         }
      }

      List<double[]> ends = new ArrayList<>();
      for (List<List<double[]>> set : List.of(others, lanes)) {
         for (List<double[]> way : set) {
            if (way.size() >= 2) {
               ends.add(way.get(0));
               ends.add(way.get(way.size() - 1));
            }
         }
      }

      // Where each road out ends (dry ground END past its gate); with `bridge`, one carried over a river (1h.12).
      double[] cuts = new double[fromGate.size()];
      for (int k = 0; k < fromGate.size(); k++) {
         List<double[]> r = fromGate.get(k);
         double[] cum = cumulative(r);
         double length = cum[cum.length - 1];
         cuts[k] = dry(r, cum, Math.min(END, length), length, water);
      }

      if (bridge) {
         boolean any = false;
         for (List<double[]> st : streets) {
            any |= st.size() >= 2 && wet(st, cumulative(st), 0.0, cumulative(st)[st.size() - 1], water);
         }

         for (List<double[]> r : others) {
            any |= r.size() >= 2 && wet(r, cumulative(r), 0.0, cumulative(r)[r.size() - 1], water);
         }

         for (int k = 0; k < fromGate.size() && !any; k++) {
            List<double[]> r = fromGate.get(k);
            any = wet(r, cumulative(r), 0.0, cuts[k], water);
         }

         int best = -1;
         double soonest = Double.MAX_VALUE;
         double over = 0.0;
         for (int k = 0; k < fromGate.size() && !any; k++) {
            List<double[]> r = fromGate.get(k);
            double[] cum = cumulative(r);
            double[] river = river(r, cum, cuts[k], cum[cum.length - 1], water);
            if (river != null && river[0] < soonest) {
               soonest = river[0];
               over = Math.min(cum[cum.length - 1], river[1] + BANK);
               best = k;
            }
         }

         if (best >= 0) {
            cuts[best] = over;
         }
      }

      List<List<double[]>> out = new ArrayList<>(others);
      List<List<double[]>> tracks = new ArrayList<>();
      for (int k = 0; k < fromGate.size(); k++) {
         List<double[]> r = fromGate.get(k);
         double[] cum = cumulative(r);
         double length = cum[cum.length - 1];
         // The farthest along this road that something outside the walls needs it.
         double far = 0.0;
         for (List<double[]> lot : outside) {
            double best = Double.MAX_VALUE;
            double at = 0.0;
            for (double[] v : lot) {
               double[] pr = project(r, cum, v[0], v[1]);
               if (pr[0] < best) {
                  best = pr[0];
                  at = pr[1];
               }
            }

            if (best <= FRONTS) {
               far = Math.max(far, at);
            }
         }

         for (double[] e : ends) {
            double[] pr = project(r, cum, e[0], e[1]);
            if (pr[0] <= JOINS) {
               far = Math.max(far, pr[1]);
            }
         }

         double cut = cuts[k];
         out.add(cut(r, cum, 0.0, cut));
         if (far + PAST > cut + STEP) {
            double stop = dry(r, cum, Math.min(length, far + PAST), length, water);
            tracks.add(cut(r, cum, cut, stop));
         }
      }

      return new Trimmed(out, tracks);
   }

   /** Whether a lane of the plan is a farm track: it starts where one of the plan's roads ends (as trim makes them). */
   public static boolean isTrack(CityPlan plan, List<double[]> lane) {
      if (lane.size() < 2) {
         return false;
      }

      double[] s = lane.get(0);
      for (List<double[]> r : plan.roads()) {
         if (r.size() >= 2) {
            double[] e = r.get(r.size() - 1);
            if (e[0] == s[0] && e[1] == s[1]) {
               return true;
            }
         }
      }

      return false;
   }

   /** The road turned to start at an outer gate (its end within AT_GATE of one), or null if neither end is at one. */
   private static List<double[]> fromGate(List<double[]> road, List<CityPlan.Wall> outer) {
      for (int end = 0; end < 2; end++) {
         double[] e = end == 0 ? road.get(0) : road.get(road.size() - 1);
         for (CityPlan.Wall w : outer) {
            for (double[] g : w.gates()) {
               if (Fast.hypot(e[0] - g[0], e[1] - g[1]) <= AT_GATE) {
                  List<double[]> r = new ArrayList<>(road);
                  if (end == 1) {
                     java.util.Collections.reverse(r);
                  }

                  return r;
               }
            }
         }
      }

      return null;
   }

   private static boolean insideAny(List<CityPlan.Wall> walls, double[] p) {
      for (CityPlan.Wall w : walls) {
         if (Shapes.inside(w.line(), p[0], p[1])) {
            return true;
         }
      }

      return false;
   }

   private static double[] centroid(List<double[]> ring) {
      double x = 0.0;
      double z = 0.0;
      for (double[] v : ring) {
         x += v[0];
         z += v[1];
      }

      return new double[]{x / ring.size(), z / ring.size()};
   }

   /** The distance along the line at each of its points. */
   static double[] cumulative(List<double[]> line) {
      double[] cum = new double[line.size()];
      for (int i = 1; i < line.size(); i++) {
         cum[i] = cum[i - 1] + Fast.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
      }

      return cum;
   }

   /** {distance from the line, how far along it the nearest point is}. */
   static double[] project(List<double[]> line, double[] cum, double x, double z) {
      double best = Double.MAX_VALUE;
      double at = 0.0;
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
         double d = Fast.hypot(a[0] + t * dx - x, a[1] + t * dz - z);
         if (d < best) {
            best = d;
            at = cum[i - 1] + t * Math.sqrt(l2);
         }
      }

      return new double[]{best, at};
   }

   /** The point this far along the line. */
   static double[] at(List<double[]> line, double[] cum, double s) {
      for (int i = 1; i < line.size(); i++) {
         if (cum[i] >= s) {
            double seg = cum[i] - cum[i - 1];
            double t = seg == 0.0 ? 0.0 : (s - cum[i - 1]) / seg;
            double[] a = line.get(i - 1);
            double[] b = line.get(i);
            return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
         }
      }

      return line.get(line.size() - 1).clone();
   }

   /** Whether the line is over water anywhere from a to b along it. */
   static boolean wet(List<double[]> line, double[] cum, double a, double b, BiPredicate<Double, Double> water) {
      for (double t = a; t <= b; t += STEP) {
         double[] p = at(line, cum, t);
         if (water.test(p[0], p[1])) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1h.12: {where along the line from s a river starts, where its far bank is} (a run of water RIVER across at least
    * with dry ground BANK on past it before the line's end), or null if the line meets none.
    */
   static double[] river(List<double[]> line, double[] cum, double s, double length, BiPredicate<Double, Double> water) {
      double from = -1.0;
      for (double t = s; t <= length; t += STEP) {
         double[] p = at(line, cum, t);
         boolean w = water.test(p[0], p[1]);
         if (w && from < 0.0) {
            from = t;
         } else if (!w && from >= 0.0) {
            if (t - from >= RIVER && t - from <= SPAN && t + BANK <= length && !wet(line, cum, t, t + BANK, water)) {
               return new double[]{from, t};
            }

            from = -1.0;
         }
      }

      return null;
   }

   /** The first place from s on (to the line's end) on dry ground, or s if there is none. */
   private static double dry(List<double[]> line, double[] cum, double s, double length, BiPredicate<Double, Double> water) {
      for (double t = s; t <= length; t += STEP) {
         double[] p = at(line, cum, t);
         if (!water.test(p[0], p[1])) {
            return t;
         }
      }

      return s;
   }

   /** The line from a to b along it (both ends interpolated). */
   static List<double[]> cut(List<double[]> line, double[] cum, double a, double b) {
      List<double[]> out = new ArrayList<>();
      out.add(at(line, cum, a));
      for (int i = 0; i < line.size(); i++) {
         if (cum[i] > a && cum[i] < b) {
            out.add(line.get(i));
         }
      }

      out.add(at(line, cum, b));
      return out;
   }
}
