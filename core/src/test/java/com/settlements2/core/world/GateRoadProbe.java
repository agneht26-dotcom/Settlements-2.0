/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 1m.71 (the user's screenshot of 2026-11-20, "road connecting to wall gates are broken and obstructed by structures":
 * the capital's road out of its south gate squeezed between houses outside the wall): along each of a town's roads, its
 * first GateRoads.END blocks from an outer gate, every block whose middle stands in a lot that is not a field (or in a
 * building's footprint), with the lot. `castleBench -Ps2.bench=gateroads,TIER,SEED[,KIND]`.
 */
@Tag("bench")
class GateRoadProbe {
   private static final Set<String> FIELDS = Set.of("field", "orchard", "pasture", "vineyard");

   @Test
   void gateRoads() {
      String[] a = System.getProperty("s2.bench", "").split(",");
      if (!"gateroads".equals(a[0])) {
         return;
      }

      SyntheticTerrain.Kind kind = a.length > 3 ? SyntheticTerrain.Kind.valueOf(a[3]) : SyntheticTerrain.Kind.PLAINS;
      for (String t : (a.length > 1 ? a[1] : "capital").split("[+]")) {
         for (String sd : (a.length > 2 ? a[2] : "1").split("[+]")) {
            this.probe(Tier.byId(t), Integer.parseInt(sd), kind);
         }
      }
   }

   /** The lots (fields aside) within ROAD + 0.5 of the line's blocks GATE_FRONT to END from its start: plain ones into `plain`, landmarks into `land`. */
   private static void hits(CityPlan plan, List<double[]> line, java.util.Set<Integer> plain, java.util.Set<Integer> land) {
      double[] cum = GateRoads.cumulative(line);
      for (double t = BuildPlan.GATE_FRONT; t <= Math.min(GateRoads.END, cum[cum.length - 1]); t += 1.0) {
         double[] q = GateRoads.at(line, cum, t);
         for (int i = 0; i < plan.plots().size(); i++) {
            CityPlan.Plot p = plan.plots().get(i);
            if (com.settlements2.core.world.GroundPlan.farmland(p.use()) || p.outline() == null || p.outline().size() < 3) {
               continue;
            }

            double e = Shapes.edge(q[0], q[1], p.outline());
            if (Shapes.inside(p.outline(), q[0], q[1]) || e < 3.0) {
               (p.landmark() != null ? land : plain).add(i);
            }
         }
      }
   }

   private static String pt(double[] p) {
      return "[" + Math.round(p[0] * 10.0) / 10.0 + "," + Math.round(p[1] * 10.0) / 10.0 + "]";
   }

   private static String line(List<double[]> l) {
      StringBuilder sb = new StringBuilder("[");
      for (double[] p : l) {
         sb.append(sb.length() == 1 ? "" : ",").append(pt(p));
      }

      return sb.append("]").toString();
   }

   private void probe(Tier tier, int seed, SyntheticTerrain.Kind kind) {
      SyntheticTerrain land = new SyntheticTerrain(kind, seed, tier.reach * 1.5);
      var settlement = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
      // (As the world builds it: BuildPlan.frontRoads turns each road out straight from its gate's front first.)
      CityPlan plan = Boolean.getBoolean("s2.probe.raw") ? settlement.blocks() : BuildPlan.clearGateRoads(BuildPlan.frontRoads(settlement.blocks()));
      int samples = 0;
      int inLots = 0;
      int inFootprints = 0;
      java.util.Map<String, Integer> uses = new java.util.TreeMap<>();
      int[] hist = new int[5];
      java.util.Map<String, Integer> lotUses = new java.util.TreeMap<>();
      java.util.Map<String, Integer> wardHits = new java.util.TreeMap<>();
      List<double[]> gates = new java.util.ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         if ("outer".equals(w.kind()) || "palisade".equals(w.kind())) {
            gates.addAll(w.gates());
         }
      }

      int gateRoads = 0;
      for (List<double[]> road : plan.roads()) {
         // (Only the roads from an outer gate: the hamlets' ways are in the list too.)
         double atGate = Double.MAX_VALUE;
         for (double[] g : gates) {
            atGate = Math.min(atGate, Math.hypot(g[0] - road.get(0)[0], g[1] - road.get(0)[1]));
         }

         if (atGate > 12.0) {
            continue;
         }

         gateRoads++;
         double run = 0.0;
         for (int i = 0; i + 1 < road.size() && run < GateRoads.END; i++) {
            double[] p = road.get(i);
            double[] q = road.get(i + 1);
            double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
            for (double t = 0.0; t < len && run + t < GateRoads.END; t += 1.0) {
               double x = p[0] + (q[0] - p[0]) * t / len;
               double z = p[1] + (q[1] - p[1]) * t / len;
               samples++;
               double near = Double.MAX_VALUE;
               String what = null;
               for (CityPlan.Plot lot : plan.plots()) {
                  List<double[]> shape = lot.footprint() != null ? lot.footprint() : lot.outline();
                  if (FIELDS.contains(lot.use()) || shape == null || shape.size() < 3) {
                     continue;
                  }

                  // (The road's middle line from the building (or the lot, where it has none): negative inside it.)
                  double e = Shapes.edge(x, z, shape);
                  double d = Shapes.inside(shape, x, z) ? -e : e;
                  if (d < near) {
                     near = d;
                     what = lot.use() + (lot.landmark() != null ? "/" + lot.landmark() : "") + " " + lot.ward() + (lot.footprint() == null ? " (lot)" : "");
                  }
               }

               // (And the nearest lot outline of any use, and any ward building: what the road's 2.5 half-width meets.)
               double lotNear = Double.MAX_VALUE;
               String lotWhat = null;
               for (CityPlan.Plot lot : plan.plots()) {
                  if (lot.outline() == null || lot.outline().size() < 3) {
                     continue;
                  }

                  double e = Shapes.edge(x, z, lot.outline());
                  double d = Shapes.inside(lot.outline(), x, z) ? -e : e;
                  if (d < lotNear) {
                     lotNear = d;
                     lotWhat = lot.use() + (lot.landmark() != null ? "/" + lot.landmark() : "") + " " + lot.ward();
                  }
               }

               if (lotNear < 2.5) {
                  lotUses.merge(lotWhat, 1, Integer::sum);
               }

               for (CityPlan.Ward w : plan.wards()) {
                  for (List<double[]> bld : w.buildings()) {
                     if (bld.size() >= 3) {
                        double e = Shapes.edge(x, z, bld);
                        double d = Shapes.inside(bld, x, z) ? -e : e;
                        if (d < 2.5) {
                           wardHits.merge(w.type(), 1, Integer::sum);
                        }
                     }
                  }
               }

               int bin = near < 0.0 ? 0 : near < 1.5 ? 1 : near < 3.0 ? 2 : near < 5.0 ? 3 : 4;
               hist[bin]++;
               if (near < 1.5) {
                  inLots++;
                  uses.merge(what, 1, Integer::sum);
                  if (inLots <= 12 && (near < 0.0 || inLots <= 4)) {
                     System.out.println("GateRoadProbe: road " + plan.roads().indexOf(road) + " at " + (int)x + ", " + (int)z + " (" + (int)(run + t)
                        + " from its start) " + String.format("%.1f", near) + " from " + what + "'s building; road from " + (int)road.get(0)[0] + ", "
                        + (int)road.get(0)[1]);
                  }
               }
            }

            run += len;
         }
      }

      // (Options for 1m.71: the lots (not fields, not landmarks) a road's first END blocks past the gate's cleared strip
      // (GATE_FRONT) come within ROAD + 0.5 of: as frontRoads lays them now, and rejoining the planned road at once.)
      CityPlan raw = settlement.blocks();
      java.util.Set<Integer> now = new java.util.TreeSet<>();
      java.util.Set<Integer> rejoin = new java.util.TreeSet<>();
      java.util.Set<Integer> landNow = new java.util.TreeSet<>();
      java.util.Set<Integer> landRejoin = new java.util.TreeSet<>();
      StringBuilder dump = new StringBuilder();
      for (List<double[]> road : raw.roads()) {
         double[] g = null;
         for (double[] q : gates) {
            if (Math.hypot(q[0] - road.get(0)[0], q[1] - road.get(0)[1]) <= 10.0) {
               g = q;
            }
         }

         if (g == null) {
            continue;
         }

         List<double[]> fr = BuildPlan.frontRoads(new CityPlan(raw.archetype(), raw.tier(), raw.centreX(), raw.centreZ(), raw.unit(), raw.walls(), raw.streets(),
            List.of(road), raw.bridges(), raw.wards(), raw.quarters(), raw.plots(), raw.lanes(), raw.squares(), raw.trees())).roads().get(0);
         hits(raw, fr, now, landNow);
         // (Rejoined: the gate, FRONT out, then the planned road from its point nearest that, on.)
         double[] front = fr.size() > 1 ? fr.get(1) : road.get(0);
         double[] cum = GateRoads.cumulative(road);
         double bestD = Double.MAX_VALUE;
         double bestS = 0.0;
         for (double t = 0.0; t <= Math.min(60.0, cum[cum.length - 1]); t += 1.0) {
            double[] q = GateRoads.at(road, cum, t);
            double d = Math.hypot(q[0] - front[0], q[1] - front[1]) + 0.25 * t;
            if (Math.hypot(q[0] - g[0], q[1] - g[1]) >= BuildPlan.FRONT && d < bestD) {
               bestD = d;
               bestS = t;
            }
         }

         List<double[]> rj = new java.util.ArrayList<>();
         rj.add(g);
         rj.add(front);
         rj.addAll(GateRoads.cut(road, cum, bestS, cum[cum.length - 1]));
         java.util.Set<Integer> mineNow = new java.util.TreeSet<>();
         java.util.Set<Integer> mineRejoin = new java.util.TreeSet<>();
         hits(raw, fr, mineNow, mineNow);
         hits(raw, rj, mineRejoin, mineRejoin);
         hits(raw, rj, rejoin, landRejoin);
         dump.append(dump.length() == 0 ? "" : ",\n").append("{\"gate\":").append(pt(g)).append(",\"raw\":").append(line(road)).append(",\"front\":")
            .append(line(fr)).append(",\"rejoin\":").append(line(rj)).append(",\"hitNow\":").append(mineNow).append(",\"hitRejoin\":").append(mineRejoin)
            .append("}");
      }

      StringBuilder plots = new StringBuilder();
      for (CityPlan.Plot p : plan.plots()) {
         plots.append(plots.length() == 0 ? "" : ",\n").append("{\"use\":\"").append(p.use()).append("\",\"landmark\":")
            .append(p.landmark() == null ? "null" : "\"" + p.landmark() + "\"").append(",\"outline\":").append(line(p.outline())).append(",\"footprint\":")
            .append(p.footprint() == null ? "null" : line(p.footprint())).append("}");
      }

      StringBuilder walls = new StringBuilder();
      for (CityPlan.Wall w : raw.walls()) {
         walls.append(walls.length() == 0 ? "" : ",").append("{\"kind\":\"").append(w.kind()).append("\",\"line\":").append(line(w.line())).append("}");
      }

      StringBuilder ways = new StringBuilder();
      for (List<List<double[]>> set : List.of(raw.streets(), raw.lanes())) {
         for (List<double[]> l : set) {
            ways.append(ways.length() == 0 ? "" : ",").append(line(l));
         }
      }

      try {
         java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("user.dir"), "build", "gateroads-" + tier.id + "-" + seed + ".json"),
            "{\"gates\":[" + dump + "],\n\"plots\":[" + plots + "],\n\"walls\":[" + walls + "],\n\"ways\":[" + ways + "]}");
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }

      int lots = 0;
      for (CityPlan.Plot p : raw.plots()) {
         lots += !com.settlements2.core.world.GroundPlan.farmland(p.use()) && p.landmark() == null ? 1 : 0;
      }

      System.out.println("GateRoadProbe: " + tier.id + " " + seed + " lots the gate roads cross past the gate strip (of " + lots + " plain lots): now " + now.size()
         + " + " + landNow.size() + " landmarks; rejoining at once " + rejoin.size() + " + " + landRejoin.size() + " landmarks");
      System.out.println("GateRoadProbe: " + tier.id + " " + kind + " " + seed + ": " + gateRoads + " gate roads of " + plan.roads().size() + ", " + samples + " blocks of their first "
         + (int)GateRoads.END + "; the middle line from the nearest building: inside " + hist[0] + ", <1.5 " + hist[1] + ", <3 " + hist[2] + ", <5 " + hist[3]
         + ", farther " + hist[4] + "; within 1.5 of " + uses + "; lot outlines within 2.5: " + lotUses + "; ward buildings within 2.5: " + wardHits);
   }
}
