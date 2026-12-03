/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.BiPredicate;

/**
 * Every building outside a walled town's wall joined to an outer gate by a dirt path (LIST-40 1n.5, the user's "i still see
 * alot of structures with no dirt path connecting them to the wall gates, fix that"; New World (110), market town #135).
 * OutsideLinks (1m.28) joined a lot to the nearest way, whatever that way was: a field track, a hamlet's lane or a road cut
 * short, none of which led to a gate, and it gave up on a lot whose straight lane crossed water or another building, or
 * lay past LINK_MAX. Here the ways that do reach a gate (through each other, within TOUCH, and the gate's own way) are
 * worked out, and every building outside the wall that stands more than NEAR from them gets a lane to them: found over a
 * grid of the land outside the wall (water, other buildings and the wall's inside shut; fields dear to cross), all from
 * the gates' ways at once, so a lane's way is the cheapest to a gate and a later lot's lane runs into an earlier one's.
 * Lanes are dirt paths, as the other lanes.
 */
final class GateLanes {
   /** Two ways touch when a point of one is this near the other (blocks). */
   static final double TOUCH = 3.0;
   /** A way reaches a gate when it passes this near it. */
   static final double GATE_NEAR = 8.0;
   /** A lot this near a gate's way is served (its door path joins it, as OutsideLinks.NEAR). */
   static final double NEAR = OutsideLinks.NEAR;
   /** The grid's cell, blocks. */
   static final double CELL = 3.0;
   /** How far the grid reaches past the lots and ways it is laid for (blocks). */
   static final double MARGIN = 40.0;
   /** A field's cell costs this many times an open one. */
   static final double FIELD_COST = 3.0;
   /** How far from its footprint a lot's lane starts (blocks): its first cell outside the building's room. */
   static final double START_REACH = 9.0;
   /** Each block a lane's start lies from its lot's front (the door's side) weighs this much against its way to a gate. */
   static final double FRONT_PULL = 4.0;

   /** 1o.10: per-thread switch for tests (on in the world): a lane's corners are rounded where the ground round them is clear. */
   public static final ThreadLocal<Boolean> SMOOTH = ThreadLocal.withInitial(() -> true);
   /** 1o.10: how far a smoothed piece keeps from a building, the wall's foot and the water (blocks). */
   static final double CLEAR = 1.6;
   /** 1o.10: how many times the corners are cut (Chaikin), each cut a quarter of the way along each leg. */
   static final int ROUNDS = 4;
   static final double CUT = 0.25;

   private GateLanes() {
   }

   /**
    * 1o.10 (the user: "the dirt paths coming from the gates are really angular right now, i want u to smooth them to curves
    * wenever posible(no going over other structures)"): Chaikin's corner cutting, ROUNDS times: each corner replaced by the two
    * points a quarter of the way back along its legs, so a right angle becomes a curve. A corner whose cut would leave the cut
    * line on a building, the wall or water (`blocked`, sampled every block) keeps its sharp turn. The ends stay put.
    */
   static List<double[]> smooth(List<double[]> line, BiPredicate<Double, Double> blocked) {
      List<double[]> cur = line;
      for (int round = 0; round < ROUNDS && cur.size() >= 3; round++) {
         List<double[]> out = new ArrayList<>();
         out.add(cur.get(0));
         for (int i = 1; i + 1 < cur.size(); i++) {
            double[] a = cur.get(i - 1);
            double[] v = cur.get(i);
            double[] b = cur.get(i + 1);
            double la = Fast.hypot(a[0] - v[0], a[1] - v[1]);
            double lb = Fast.hypot(b[0] - v[0], b[1] - v[1]);
            double turn = Math.abs(Math.atan2((v[0] - a[0]) * (b[1] - v[1]) - (v[1] - a[1]) * (b[0] - v[0]),
               (v[0] - a[0]) * (b[0] - v[0]) + (v[1] - a[1]) * (b[1] - v[1])));
            if (turn < 0.1 || la < 1.0 || lb < 1.0) {
               out.add(v);
               continue;
            }

            double[] p = {v[0] + (a[0] - v[0]) * CUT, v[1] + (a[1] - v[1]) * CUT};
            double[] q = {v[0] + (b[0] - v[0]) * CUT, v[1] + (b[1] - v[1]) * CUT};
            int n = Math.max(1, (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1])));
            boolean clear = true;
            for (int k = 0; k <= n && clear; k++) {
               clear = !blocked.test(p[0] + (q[0] - p[0]) * k / n, p[1] + (q[1] - p[1]) * k / n);
            }

            if (clear) {
               out.add(p);
               out.add(q);
            } else {
               out.add(v);
            }
         }

         out.add(cur.get(cur.size() - 1));
         cur = out;
      }

      return cur;
   }

   /** The lanes to add so that every outside building reaches a gate (none where there is no outer wall gate). */
   static List<List<double[]>> lay(List<CityPlan.Plot> plots, List<double[]> outer, List<double[]> gates, List<List<double[]>> ways,
      BiPredicate<Double, Double> water) {
      List<List<double[]>> made = new ArrayList<>();
      if (gates.isEmpty()) {
         return made;
      }

      List<List<double[]>> joined = joined(ways, gates);
      List<CityPlan.Plot> castles = new ArrayList<>();
      for (CityPlan.Plot p : plots) {
         if (castle(p) && p.outline() != null && p.outline().size() >= 3) {
            castles.add(p);
         }
      }

      // (Not the castles, nor the castle wards' houses standing on a castle's land: those have their castle's way, and a lane
      // from them over the castle's mound and lawn on the land's own level stood 6 to 12 under the castle's terrace,
      // LotStreetStepTest's steep towns 0 -> 22 and 6 -> 32 steps of 6+, a lane begun behind them cut their doors' paths,
      // StructureDoorPathTest 20 of 487, 2026-11-29.)
      List<CityPlan.Plot> lots = new ArrayList<>();
      for (CityPlan.Plot p : plots) {
         if (served(p) && !castle(p) && !onCastle(p, castles) && !Shapes.inside(outer, mid(p)[0], mid(p)[1]) && OutsideLinks.gap(p.outline(), joined) > NEAR) {
            lots.add(p);
         }
      }

      if (lots.isEmpty() || joined.isEmpty()) {
         return made;
      }

      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Plot p : lots) {
         double[] b = Shapes.box(p.outline());
         box[0] = Math.min(box[0], b[0]);
         box[1] = Math.min(box[1], b[1]);
         box[2] = Math.max(box[2], b[2]);
         box[3] = Math.max(box[3], b[3]);
      }

      double ox = box[0] - MARGIN;
      double oz = box[1] - MARGIN;
      int w = (int)Math.ceil((box[2] + MARGIN - ox) / CELL) + 1;
      int h = (int)Math.ceil((box[3] + MARGIN - oz) / CELL) + 1;
      // 0 unknown, 1 open, 2 shut, 3 field
      byte[] state = new byte[w * h];
      for (CityPlan.Plot p : plots) {
         List<double[]> ring = p.footprint() != null && p.footprint().size() >= 3 ? p.footprint() : p.outline();
         if (ring == null || ring.size() < 3) {
            continue;
         }

         boolean field = BuildPlan.FARM_USES.contains(p.use());
         if (!field && !served(p)) {
            continue;
         }

         // (A castle's whole land shut, its mound and lawn: see the lots above.)
         if (castle(p) && p.outline() != null && p.outline().size() >= 3) {
            double[] cb = Shapes.box(p.outline());
            for (int cz = Math.max(0, (int)Math.floor((cb[1] - 2.0 - oz) / CELL)); cz <= Math.min(h - 1, (int)Math.ceil((cb[3] + 2.0 - oz) / CELL)); cz++) {
               for (int cx = Math.max(0, (int)Math.floor((cb[0] - 2.0 - ox) / CELL)); cx <= Math.min(w - 1, (int)Math.ceil((cb[2] + 2.0 - ox) / CELL)); cx++) {
                  if (Shapes.inside(p.outline(), ox + cx * CELL, oz + cz * CELL) || Shapes.edge(ox + cx * CELL, oz + cz * CELL, p.outline()) < 1.5) {
                     state[cz * w + cx] = 2;
                  }
               }
            }
         }

         double[] b = Shapes.box(ring);
         int x0 = Math.max(0, (int)Math.floor((b[0] - 2.0 - ox) / CELL));
         int x1 = Math.min(w - 1, (int)Math.ceil((b[2] + 2.0 - ox) / CELL));
         int z0 = Math.max(0, (int)Math.floor((b[1] - 2.0 - oz) / CELL));
         int z1 = Math.min(h - 1, (int)Math.ceil((b[3] + 2.0 - oz) / CELL));
         for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
               double x = ox + cx * CELL;
               double z = oz + cz * CELL;
               if (field) {
                  if (state[cz * w + cx] == 0 && Shapes.inside(ring, x, z)) {
                     state[cz * w + cx] = 3;
                  }
               } else if (Shapes.inside(ring, x, z) || Shapes.inside(ring, x + 1.5, z + 1.5) || Shapes.inside(ring, x - 1.5, z - 1.5)
                  || Shapes.inside(ring, x + 1.5, z - 1.5) || Shapes.inside(ring, x - 1.5, z + 1.5)) {
                  state[cz * w + cx] = 2;
               }
            }
         }
      }

      for (int i = 0; i < state.length; i++) {
         if (state[i] == 0 || state[i] == 3) {
            double x = ox + (i % w) * CELL;
            double z = oz + (i / w) * CELL;
            if (Shapes.inside(outer, x, z) || Shapes.edge(x, z, outer) < 2.0 || water != null && water.test(x, z)) {
               state[i] = 2;
            } else if (state[i] == 0) {
               state[i] = 1;
            }
         }
      }

      double[] dist = new double[w * h];
      int[] from = new int[w * h];
      Arrays.fill(dist, Double.MAX_VALUE);
      Arrays.fill(from, -2);
      PriorityQueue<double[]> open = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
      for (List<double[]> way : joined) {
         for (int i = 0; i + 1 < way.size(); i++) {
            double[] a = way.get(i);
            double[] b = way.get(i + 1);
            int n = Math.max(1, (int)Math.ceil(Fast2.len(a, b) / 1.5));
            for (int k = 0; k <= n; k++) {
               int cx = (int)Math.round((a[0] + (b[0] - a[0]) * k / n - ox) / CELL);
               int cz = (int)Math.round((a[1] + (b[1] - a[1]) * k / n - oz) / CELL);
               if (cx >= 0 && cx < w && cz >= 0 && cz < h && state[cz * w + cx] != 2 && dist[cz * w + cx] > 0.0) {
                  dist[cz * w + cx] = 0.0;
                  from[cz * w + cx] = -1;
                  open.add(new double[]{0.0, cz * w + cx});
               }
            }
         }
      }

      while (!open.isEmpty()) {
         double[] top = open.poll();
         int i = (int)top[1];
         if (top[0] > dist[i]) {
            continue;
         }

         int cx = i % w;
         int cz = i / w;
         for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
               int nx = cx + dx;
               int nz = cz + dz;
               if ((dx == 0 && dz == 0) || nx < 0 || nx >= w || nz < 0 || nz >= h) {
                  continue;
               }

               int j = nz * w + nx;
               if (state[j] == 2) {
                  continue;
               }

               if (dx != 0 && dz != 0 && (state[cz * w + nx] == 2 || state[nz * w + cx] == 2)) {
                  continue; // (no squeezing past a shut corner)
               }

               double d = top[0] + CELL * (dx != 0 && dz != 0 ? 1.414 : 1.0) * (state[j] == 3 ? FIELD_COST : 1.0);
               if (d < dist[j]) {
                  dist[j] = d;
                  from[j] = i;
                  open.add(new double[]{d, j});
               }
            }
         }
      }

      // 1o.10: where a smoothed piece of a lane may not run: water, the wall's inside and its foot, and a block either side of
      // every building (a served lot's footprint; a castle's land).
      List<List<double[]>> rings = new ArrayList<>();
      for (CityPlan.Plot p : plots) {
         if (served(p)) {
            rings.add(castle(p) ? p.outline() : p.footprint());
         }
      }

      BiPredicate<Double, Double> blocked = (x, z) -> {
         if (Shapes.inside(outer, x, z) || Shapes.edge(x, z, outer) < 2.0 || water != null && water.test(x, z)) {
            return true;
         }

         for (List<double[]> r : rings) {
            double[] b = Shapes.box(r);
            if (x > b[0] - CLEAR && x < b[2] + CLEAR && z > b[1] - CLEAR && z < b[3] + CLEAR && (Shapes.inside(r, x, z) || Shapes.edge(x, z, r) < CLEAR)) {
               return true;
            }
         }

         return false;
      };

      // The lots the cheapest way to a gate is shortest for first: their lanes are the trunks the farther ones run into.
      List<double[]> order = new ArrayList<>();
      for (int k = 0; k < lots.size(); k++) {
         int s = start(lots.get(k), state, dist, w, h, ox, oz);
         if (s >= 0) {
            order.add(new double[]{dist[s], k, s});
         }
      }

      order.sort(Comparator.comparingDouble(a -> a[0]));
      boolean[] laid = new boolean[w * h];
      List<List<double[]>> reached = new ArrayList<>(joined);
      for (double[] o : order) {
         CityPlan.Plot p = lots.get((int)o[1]);
         if (OutsideLinks.gap(p.outline(), reached) <= NEAR) {
            continue; // (a lane laid for a neighbour passes it)
         }

         List<double[]> line = new ArrayList<>();
         int i = (int)o[2];
         boolean ranInto = false;
         while (i >= 0) {
            line.add(new double[]{ox + (i % w) * CELL, oz + (i / w) * CELL});
            boolean end = from[i] == -1 || laid[i];
            ranInto = laid[i];
            laid[i] = true;
            i = end ? -2 : from[i];
         }

         if (line.isEmpty()) {
            continue;
         }

         double[] s = OutsideLinks.nearestOnRing(line.get(0)[0], line.get(0)[1], p.outline());
         line.add(0, s);
         List<double[]> lane = simplify(line);
         if (SMOOTH.get()) {
            // (1o.10: the end that ran into an earlier lane's grid cell is put on that lane's smoothed line, so the two still meet.)
            if (lane.size() >= 2 && ranInto) {
               double[] e = lane.get(lane.size() - 1);
               double[] best = null;
               double bd = 6.0;
               for (List<double[]> m : made) {
                  double[] q = OutsideLinks.nearest(e[0], e[1], m);
                  if (q != null && Fast.hypot(q[0] - e[0], q[1] - e[1]) < bd) {
                     bd = Fast.hypot(q[0] - e[0], q[1] - e[1]);
                     best = q;
                  }
               }

               if (best != null) {
                  lane = new ArrayList<>(lane);
                  lane.set(lane.size() - 1, best);
               }
            }

            lane = smooth(lane, blocked);
         }

         if (lane.size() >= 2) {
            made.add(lane);
            reached.add(lane);
         }
      }

      return made;
   }

   /** Whether a plot is a castle's (its citadel): reached by its own castle way, its land kept clear of lanes. */
   static boolean castle(CityPlan.Plot p) {
      return "citadel".equals(p.landmark());
   }

   /** Whether a lot stands on a castle's land (a castle ward's house within its citadel's lot). */
   static boolean onCastle(CityPlan.Plot p, List<CityPlan.Plot> castles) {
      double[] m = mid(p);
      for (CityPlan.Plot c : castles) {
         if (c != p && Shapes.inside(c.outline(), m[0], m[1])) {
            return true;
         }
      }

      return false;
   }

   /** Whether a plot is a building to be reached (not a field, garden, yard, courtyard or vacant lot). */
   static boolean served(CityPlan.Plot p) {
      String u = p.use();
      return p.footprint() != null && p.footprint().size() >= 3 && p.outline() != null && p.outline().size() >= 3 && !BuildPlan.FARM_USES.contains(u)
         && !"garden".equals(u) && !"yard".equals(u) && !"courtyard".equals(u) && !"vacant".equals(u);
   }

   private static double[] mid(CityPlan.Plot p) {
      double[] b = Shapes.box(p.footprint());
      return new double[]{(b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0};
   }

   /** The cell a lot's lane starts at: the cheapest to a gate among the open cells within START_REACH of its footprint. */
   private static int start(CityPlan.Plot p, byte[] state, double[] dist, int w, int h, double ox, double oz) {
      double[] b = Shapes.box(p.footprint());
      int x0 = Math.max(0, (int)Math.floor((b[0] - START_REACH - ox) / CELL));
      int x1 = Math.min(w - 1, (int)Math.ceil((b[2] + START_REACH - ox) / CELL));
      int z0 = Math.max(0, (int)Math.floor((b[1] - START_REACH - oz) / CELL));
      int z1 = Math.min(h - 1, (int)Math.ceil((b[3] + START_REACH - oz) / CELL));
      int best = -1;
      double bc = Double.MAX_VALUE;
      double[] front = p.front() != null && p.front().size() >= 2 ? Shapes.centre(p.front()) : null;
      for (int cz = z0; cz <= z1; cz++) {
         for (int cx = x0; cx <= x1; cx++) {
            int i = cz * w + cx;
            if (state[i] == 2 || dist[i] == Double.MAX_VALUE) {
               continue;
            }

            double x = ox + cx * CELL;
            double z = oz + cz * CELL;
            double away = Shapes.edge(x, z, p.footprint());
            if (away > START_REACH) {
               continue;
            }

            // (Toward its front, the door's side: the cheapest cell round it began many a lane behind the house, its door
            // with no path to it, StructureDoorPathTest's castle-ward houses outside the wall, 2026-11-29.)
            double c = dist[i] + away + (front == null ? 0.0 : FRONT_PULL * Fast.hypot(x - front[0], z - front[1]));
            if (c < bc) {
               bc = c;
               best = i;
            }
         }
      }

      return best;
   }

   /** The ways in a component that touches a gate. */
   static List<List<double[]>> joined(List<List<double[]>> ways, List<double[]> gates) {
      int n = ways.size();
      boolean[] seen = new boolean[n];
      ArrayDeque<Integer> q = new ArrayDeque<>();
      for (int i = 0; i < n; i++) {
         for (double[] g : gates) {
            if (Shapes.polyline(g[0], g[1], ways.get(i)) <= GATE_NEAR) {
               seen[i] = true;
               q.add(i);
               break;
            }
         }
      }

      while (!q.isEmpty()) {
         int i = q.poll();
         for (int j = 0; j < n; j++) {
            if (!seen[j] && touch(ways.get(i), ways.get(j))) {
               seen[j] = true;
               q.add(j);
            }
         }
      }

      List<List<double[]>> out = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         if (seen[i]) {
            out.add(ways.get(i));
         }
      }

      return out;
   }

   private static boolean touch(List<double[]> a, List<double[]> b) {
      for (double[] p : a) {
         if (Shapes.polyline(p[0], p[1], b) <= TOUCH) {
            return true;
         }
      }

      for (double[] p : b) {
         if (Shapes.polyline(p[0], p[1], a) <= TOUCH) {
            return true;
         }
      }

      return false;
   }

   /** A polyline with the points that lie within a block of the line past them dropped (Douglas-Peucker, 1 block). */
   static List<double[]> simplify(List<double[]> line) {
      boolean[] keep = new boolean[line.size()];
      keep[0] = true;
      keep[line.size() - 1] = true;
      ArrayDeque<int[]> todo = new ArrayDeque<>();
      todo.add(new int[]{0, line.size() - 1});
      while (!todo.isEmpty()) {
         int[] r = todo.poll();
         double far = 0.0;
         int at = -1;
         for (int i = r[0] + 1; i < r[1]; i++) {
            double d = Shapes.segment(line.get(i)[0], line.get(i)[1], line.get(r[0]), line.get(r[1]));
            if (d > far) {
               far = d;
               at = i;
            }
         }

         if (at >= 0 && far > 1.0) {
            keep[at] = true;
            todo.add(new int[]{r[0], at});
            todo.add(new int[]{at, r[1]});
         }
      }

      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < line.size(); i++) {
         if (keep[i]) {
            out.add(line.get(i));
         }
      }

      return out;
   }

   private static final class Fast2 {
      static double len(double[] a, double[] b) {
         return Fast.hypot(b[0] - a[0], b[1] - a[1]);
      }
   }
}
