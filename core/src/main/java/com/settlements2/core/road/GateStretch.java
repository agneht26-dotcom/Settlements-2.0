/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Shapes;
import java.util.ArrayList;
import java.util.List;

/**
 * The 36th list's 1h.37 (the user's pick "Big road to the gate", docs/picks/list36-screenshots-2026-11-12.json): where a
 * road between settlements meets a town's gate road (GateRoads: from an outer gate out to END blocks past it, the road
 * joining at its far end), that gate road takes the incoming road's paving and width all the way to the gate, and the
 * outside buildings' paths join it as they joined the dirt way.
 *
 * A stretch per joined gate road, of the greatest class ending on it (royal or trade; a lane or a track is no wider than
 * the town's own dirt way, which stays), from that road's end along the gate road to WALL_GAP short of the wall (the
 * gatehouse, the drawbridge and the moat are the town's). Its heights are the land as it will be (FutureGround) in whole
 * blocks, smoothed a little; its points over water are left to the town (no paving, no bridge of the road's). On the
 * town's own ground RoadChunk only re-tops it at the town's height, never on a lot, the water or anything built
 * (RoadChunk.Town); out on the open land it is built as any road. It is no road of its own: no inns, camps, lamps,
 * milestones, signs or boards along it (RoadLine.gate), the welcome board staying where the road meets the gate road.
 */
public final class GateStretch {
   /** A road's end this near a gate road's far end joins it. */
   static final double JOIN = 4.0;
   /** A gate road starts this near its gate (GateRoads.AT_GATE). */
   static final double AT_GATE = 10.0;
   /** The stretch stops this far from the outer wall's line. */
   static final double WALL_GAP = 3.0;
   /** Heights averaged over this many points either side. */
   static final int SMOOTH = 2;

   private GateStretch() {
   }

   /** The stretches of every planned town: each town's joined gate roads (plans may hold nulls). */
   public static List<RoadLine> all(Iterable<CityPlan> plans, List<RoadLine> lines, TerrainSource ground) {
      List<RoadLine> out = new ArrayList<>();
      for (CityPlan plan : plans) {
         if (plan != null) {
            out.addAll(of(plan, lines, ground));
         }
      }

      return out;
   }

   /** A town's outer and palisade walls' lines. */
   public static List<List<double[]>> walls(CityPlan plan) {
      List<List<double[]>> walls = new ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
            walls.add(w.line());
         }
      }

      return walls;
   }

   /** A town's gate roads: its roads out of an outer or palisade gate, each from its gate outward. */
   public static List<List<double[]>> gateRoads(CityPlan plan) {
      List<double[]> gates = new ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
            gates.addAll(w.gates());
         }
      }

      List<List<double[]>> out = new ArrayList<>();
      for (List<double[]> road : plan.roads()) {
         if (road.size() >= 2 && near(gates, road.get(0), AT_GATE)) {
            out.add(road);
         }
      }

      return out;
   }

   /**
    * One town's stretches: its gate roads that a royal or trade road (of `lines`) ends on, at their far end or (1m.27,
    * GateCut: a road cut where it came back past the gate road) anywhere along them, from there to the gate.
    */
   public static List<RoadLine> of(CityPlan plan, List<RoadLine> lines, TerrainSource ground) {
      List<List<double[]>> walls = walls(plan);
      List<RoadLine> out = new ArrayList<>();
      if (walls.isEmpty()) {
         return out;
      }

      for (List<double[]> road : gateRoads(plan)) {
         RoadClass best = null;
         double[] from = null;
         int seg = -1;
         for (RoadLine l : lines) {
            if (l.gate || l.size() < 2) {
               continue;
            }

            for (int k : new int[]{0, l.size() - 1}) {
               double[] p = onLine(l.x[k], l.z[k], road);
               if (p[2] <= JOIN && (best == null || l.cls.ordinal() < best.ordinal())) {
                  best = l.cls;
                  from = new double[]{l.x[k], l.z[k]};
                  seg = (int)p[3];
               }
            }
         }

         if (best == RoadClass.ROYAL || best == RoadClass.TRADE) {
            RoadLine s = stretch(road, from, seg, walls, best, ground);
            if (s != null) {
               out.add(s);
            }
         }
      }

      return out;
   }

   /**
    * The stretch from the joining road's end `from` (beside the gate road's segment `seg`) along the gate road (from its
    * gate out) back toward the gate, a point a block, its last point the last one WALL_GAP clear of the walls; null when
    * too short. Only the gate road's points from that segment in: never out to its far end and back.
    */
   static RoadLine stretch(List<double[]> road, double[] from, int seg, List<List<double[]>> walls, RoadClass cls, TerrainSource ground) {
      List<double[]> path = new ArrayList<>();
      path.add(from);
      for (int i = Math.min(seg, road.size() - 1); i >= 0; i--) {
         double[] p = road.get(i);
         double[] last = path.get(path.size() - 1);
         if (Fast.hypot(p[0] - last[0], p[1] - last[1]) > 0.5) {
            path.add(p);
         }
      }

      List<double[]> pts = new ArrayList<>();
      double carry = 0.0;
      outer:
      for (int i = 1; i < path.size(); i++) {
         double[] a = path.get(i - 1);
         double[] b = path.get(i);
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         double t = carry;
         for (; t < len; t += 1.0) {
            double x = a[0] + (b[0] - a[0]) * t / len;
            double z = a[1] + (b[1] - a[1]) * t / len;
            if (!clear(walls, x, z)) {
               break outer;
            }

            pts.add(new double[]{x, z});
         }

         carry = t - len;
      }

      if (pts.size() < 2) {
         return null;
      }

      int n = pts.size();
      double[] x = new double[n];
      double[] z = new double[n];
      double[] h = new double[n];
      double[] y = new double[n];
      byte[] flag = new byte[n];
      for (int i = 0; i < n; i++) {
         x[i] = pts.get(i)[0];
         z[i] = pts.get(i)[1];
         h[i] = ground.height(x[i], z[i]);
         // (Over water the town's: no paving and no bridge of the road's, RoadChunk and RoadBridge leave it.)
         flag[i] = ground.water(x[i], z[i]) ? Profile.WATER : Profile.GROUND;
      }

      for (int i = 0; i < n; i++) {
         double sum = 0.0;
         int count = 0;
         for (int j = Math.max(0, i - SMOOTH); j <= Math.min(n - 1, i + SMOOTH); j++) {
            sum += h[j];
            count++;
         }

         y[i] = Math.round(sum / count);
      }

      return new RoadLine(cls, x, z, y, h, flag, true);
   }

   /** Whether a point is outside every wall and WALL_GAP clear of its line. */
   static boolean clear(List<List<double[]>> walls, double x, double z) {
      for (List<double[]> w : walls) {
         if (Shapes.inside(w, x, z) || Shapes.edge(x, z, w) < WALL_GAP) {
            return false;
         }
      }

      return true;
   }

   /** The nearest point of a polyline to (x, z): {x, z, its distance, the segment's index, the length along to it}. */
   static double[] onLine(double x, double z, List<double[]> line) {
      double[] best = {line.get(0)[0], line.get(0)[1], Fast.hypot(line.get(0)[0] - x, line.get(0)[1] - z), 0.0, 0.0};
      double run = 0.0;
      for (int i = 0; i + 1 < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get(i + 1);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double l2 = dx * dx + dz * dz;
         double u = l2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
         double px = a[0] + u * dx;
         double pz = a[1] + u * dz;
         double d = Fast.hypot(px - x, pz - z);
         if (d < best[2]) {
            best = new double[]{px, pz, d, i, run + u * Math.sqrt(l2)};
         }

         run += Math.sqrt(l2);
      }

      return best;
   }

   private static boolean near(List<double[]> points, double[] p, double r) {
      for (double[] q : points) {
         if (Fast.hypot(q[0] - p[0], q[1] - p[1]) <= r) {
            return true;
         }
      }

      return false;
   }
}
