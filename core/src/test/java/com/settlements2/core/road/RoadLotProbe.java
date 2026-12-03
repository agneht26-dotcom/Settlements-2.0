/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.Shapes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 1m.72 (the user's screenshots of 2026-11-20, "roads are broken and obstructed by structures": a road between
 * settlements broken where it passes a capital's countryside landmarks): the roads routed with every plan known, as a new
 * world routes them, and the blocks of their paved width (RoadClass.width) that fall on a settlement's lot (which the roads
 * never pave: BuildPlan.roadGround), by the lot's kind and how far the road's middle line is from it.
 * `castleBench -Ps2.bench=roadlots[,HALF,SEED]`.
 */
@Tag("bench")
class RoadLotProbe {
   private static String json(List<double[]> l) {
      StringBuilder sb = new StringBuilder("[");
      for (double[] p : l) {
         sb.append(sb.length() == 1 ? "" : ",").append("[").append(Math.round(p[0] * 10.0) / 10.0).append(",").append(Math.round(p[1] * 10.0) / 10.0).append("]");
      }

      return sb.append("]").toString();
   }

   @Test
   void roadLots() {
      String[] a = System.getProperty("s2.bench", "").split(",");
      if (!"roadlots".equals(a[0])) {
         return;
      }

      double half = a.length > 1 ? Double.parseDouble(a[1]) : 1024.0;
      long seed = a.length > 2 ? Long.parseLong(a[2]) : 7L;
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas atlas = Atlas.plan(land, seed, o);
      CityPlan[] plans = new CityPlan[atlas.sites.size()];
      com.settlements2.core.world.GroundPlan[] grounds = new com.settlements2.core.world.GroundPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         var built = com.settlements2.core.world.BuildPlan.of(settlement.blocks(atlas.territory(s)), settlement.land(), s.moat(), atlas.territory(s));
         plans[s.id()] = built.plan;
         grounds[s.id()] = built.ground;
      });
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      FutureGround future = new FutureGround(land, java.util.Arrays.asList(grounds));
      RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, future);
      int blocks = 0;
      int onLots = 0;
      java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
      java.util.Map<String, Integer> middles = new java.util.TreeMap<>();
      int shown = 0;
      List<double[]> spots = new ArrayList<>();
      java.util.Map<String, Integer> fromEnds = new java.util.TreeMap<>();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            continue;
         }

         // (Whether its route is the coarse search's anywhere: points 16 apart where the fine search failed.)
         double gap = 0.0;
         for (int i = 0; i + 1 < t.route.size(); i++) {
            gap = Math.max(gap, Math.hypot(t.route.get(i + 1)[0] - t.route.get(i)[0], t.route.get(i + 1)[1] - t.route.get(i)[1]));
         }

         int before = onLots;
         double hw = t.cls.width / 2.0;
         for (int i = 0; i + 1 < t.line.size(); i++) {
            double x0 = t.line.x[i];
            double z0 = t.line.z[i];
            double dx = t.line.x[i + 1] - x0;
            double dz = t.line.z[i + 1] - z0;
            double len = Math.hypot(dx, dz);
            if (len < 1e-9) {
               continue;
            }

            for (double s = 0.0; s < len; s += 1.0) {
               double cx = x0 + dx * s / len;
               double cz = z0 + dz * s / len;
               for (double side = -hw + 0.5; side <= hw - 0.5; side += 1.0) {
                  double px = cx - dz / len * side;
                  double pz = cz + dx / len * side;
                  blocks++;
                  String hit = null;
                  for (int k = 0; k < plans.length && hit == null; k++) {
                     if (plans[k] == null || !grounds[k].covers(px, pz) || grounds[k].kind(px, pz) != com.settlements2.core.world.GroundPlan.LOT) {
                        continue;
                     }

                     for (CityPlan.Plot p : plans[k].plots()) {
                        if (p.outline() != null && p.outline().size() >= 3 && Shapes.inside(p.outline(), px, pz)) {
                           hit = atlas.sites.get(k).tier().id + " " + p.use() + (p.landmark() != null ? "/" + p.landmark() : "") + " " + p.ward();
                           break;
                        }
                     }

                     hit = hit == null ? atlas.sites.get(k).tier().id + " (lot ground)" : hit;
                  }

                  if (hit != null) {
                     double end = Math.min(Math.hypot(px - t.route.get(0)[0], pz - t.route.get(0)[1]),
                        Math.hypot(px - t.route.get(t.route.size() - 1)[0], pz - t.route.get(t.route.size() - 1)[1]));
                     fromEnds.merge(end < Route.END_FREE ? "a <16" : end < 40.0 ? "b 16-40" : "c 40+", 1, Integer::sum);
                     onLots++;
                     kinds.merge(hit, 1, Integer::sum);
                     middles.merge(Math.abs(side) < 1.0 ? "middle" : Math.abs(side) < hw - 1.0 ? "inner" : "edge", 1, Integer::sum);
                     spots.add(new double[]{px, pz});

                     if (shown++ < 0) {
                        System.out.println("RoadLotProbe: " + t.cls + " road at " + (int)px + ", " + (int)pz + " (" + String.format("%.1f", side) + " off its middle) on " + hit);
                     }
                  }
               }
            }
         }

         if (onLots > before || gap > 18.0) {
            System.out.println("RoadLotProbe: " + t.cls + " road " + t.road + " " + (int)t.from[0] + "," + (int)t.from[1] + " to " + (int)t.to[0] + "," + (int)t.to[1]
               + ": " + (onLots - before) + " on lots; route's widest gap " + Math.round(gap) + (gap > 18.0 ? " (coarse)" : "") + "; near " + t.near + " why " + t.why);
         }
      }

      System.out.println("RoadLotProbe: blocks on lots by distance from the road's ends " + fromEnds);

      // (A picture's data round the spot with the most paved blocks on lots within 30: every lot near, the roads' lines
      // and widths.)
      double[] pick = null;
      int most = 0;
      for (double[] p : spots) {
         int here = 0;
         for (double[] q : spots) {
            here += Math.abs(p[0] - q[0]) < 30.0 && Math.abs(p[1] - q[1]) < 30.0 ? 1 : 0;
         }

         if (here > most) {
            most = here;
            pick = p;
         }
      }

      // (Where they are: a spot each 40 apart, with how many there.)
      List<double[]> centres = new ArrayList<>();
      for (double[] p : spots) {
         boolean seen = false;
         for (double[] c : centres) {
            if (Math.hypot(p[0] - c[0], p[1] - c[1]) < 40.0) {
               c[2]++;
               seen = true;
               break;
            }
         }

         if (!seen) {
            centres.add(new double[]{p[0], p[1], 1.0});
         }
      }

      for (double[] c : centres) {
         System.out.println("RoadLotProbe: spot " + (int)c[0] + "," + (int)c[1] + ": " + (int)c[2]);
      }

      // (Or round a spot asked for: the fourth argument, X:Z.)
      if (a.length > 3) {
         String[] xz = a[3].split(":");
         pick = new double[]{Double.parseDouble(xz[0]), Double.parseDouble(xz[1])};
      }

      if (pick != null) {
         StringBuilder sb = new StringBuilder("{\"at\":[" + pick[0] + "," + pick[1] + "],\"plots\":[");
         boolean first = true;
         for (CityPlan pl : plans) {
            for (CityPlan.Plot p : pl == null ? List.<CityPlan.Plot>of() : pl.plots()) {
               if (p.outline() == null || p.outline().size() < 3 || Math.hypot(Shapes.centre(p.outline())[0] - pick[0], Shapes.centre(p.outline())[1] - pick[1]) > 140.0) {
                  continue;
               }

               sb.append(first ? "" : ",").append("{\"use\":\"").append(p.use()).append("\",\"landmark\":").append(p.landmark() == null ? "null" : "\"" + p.landmark() + "\"")
                  .append(",\"outline\":").append(json(p.outline())).append(",\"footprint\":").append(p.footprint() == null ? "null" : json(p.footprint())).append("}");
               first = false;
            }
         }

         sb.append("],\"roads\":[");
         first = true;
         for (RoadPlan.Trunk t : plan.trunks) {
            if (t.line != null) {
               List<double[]> pts = new ArrayList<>();
               for (int i = 0; i < t.line.size(); i++) {
                  pts.add(new double[]{t.line.x[i], t.line.z[i]});
               }

               sb.append(first ? "" : ",").append("{\"width\":").append(t.cls.width).append(",\"line\":").append(json(pts)).append("}");
               first = false;
            }
         }

         sb.append("],\"ways\":[");
         first = true;
         for (CityPlan pl : plans) {
            for (List<List<double[]>> set : pl == null ? List.<List<List<double[]>>>of() : List.of(pl.streets(), pl.roads(), pl.lanes())) {
               for (List<double[]> w : set) {
                  sb.append(first ? "" : ",").append(json(w));
                  first = false;
               }
            }
         }

         try {
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("user.dir"), "build", "roadlots.json"), sb.append("]}").toString());
         } catch (java.io.IOException e) {
            throw new RuntimeException(e);
         }
      }

      System.out.println("RoadLotProbe " + (int)half + " " + seed + ": " + atlas.sites.size() + " sites, " + plan.trunks.length + " roads; " + onLots + " of " + blocks
         + " paved blocks on a lot; by where across the road " + middles + "; by lot " + kinds);
   }
}
