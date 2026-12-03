/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.5 (the user: "i still see alot of structures with no dirt path connecting them to the wall gates, fix that"):
 * every structure outside the walls reaches an outer gate by a dirt path. Measured on the plan the build lays (BuildPlan.of:
 * its roads, lanes and streets after frontRoads, clearGateRoads and the rest): the ways form a graph (two touch within
 * TOUCH blocks), the gates' ways are its roots, and a building outside the wall is joined when its lot comes within
 * NEAR_DOOR (the door path's reach) of a way in a gate's component.
 */
class GateLinkTest {
   static final double TOUCH = 3.0;
   static final double NEAR_DOOR = 12.0;

   @Test
   void outsideReachGates() {
      StringBuilder out = new StringBuilder("GateLinkTest:" + System.lineSeparator());
      int[] lost = new int[2];
      for (int on = 0; on < 2; on++) {
         OutsideLinks.GATES.set(on == 1);
         PlanCache.OWN.set(true);
         Map<String, Integer> cut = new TreeMap<>();
         int all = 0;
         int n = 0;
         SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
            for (int seed = 1; seed <= 4; seed++) {
               SyntheticTerrain.Kind kind = kinds[seed % 2];
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               CityPlan base = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
               CityPlan plan = BuildPlan.of(base, terrain).plan;
               List<double[]> outer = null;
               List<double[]> gates = new ArrayList<>();
               for (CityPlan.Wall w : plan.walls()) {
                  if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
                     gates.addAll(w.gates());
                     if (outer == null || Shapes.box(w.line())[2] - Shapes.box(w.line())[0] > Shapes.box(outer)[2] - Shapes.box(outer)[0]) {
                        outer = w.line();
                     }
                  }
               }

               if (outer == null) {
                  continue;
               }

               List<List<double[]>> ways = new ArrayList<>();
               for (List<List<double[]>> g : List.of(plan.roads(), plan.lanes(), plan.streets())) {
                  for (List<double[]> w : g) {
                     if (w.size() >= 2) {
                        ways.add(w);
                     }
                  }
               }

               boolean[] joined = joined(ways, gates);
               n++;
               for (CityPlan.Plot p : plan.plots()) {
                  if (p.footprint() == null || p.footprint().size() < 3 || p.outline() == null || p.outline().size() < 3) {
                     continue;
                  }

                  String u = p.use();
                  if (BuildPlan.FARM_USES.contains(u) || "garden".equals(u) || "yard".equals(u) || "courtyard".equals(u) || "vacant".equals(u)) {
                     continue;
                  }

                  double[] b = Shapes.box(p.footprint());
                  if (Shapes.inside(outer, (b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)) {
                     continue;
                  }

                  all++;
                  double best = Double.MAX_VALUE;
                  double any = Double.MAX_VALUE;
                  for (double[] q : p.outline()) {
                     for (List<double[]> w : ways) {
                        any = Math.min(any, Shapes.polyline(q[0], q[1], w));
                     }
                  }

                  for (int i = 0; i < ways.size(); i++) {
                     if (!joined[i]) {
                        continue;
                     }

                     for (double[] q : p.outline()) {
                        best = Math.min(best, Shapes.polyline(q[0], q[1], ways.get(i)));
                     }
                  }

                  if (best > NEAR_DOOR) {
                     String k = u + "/" + p.landmark() + (any <= NEAR_DOOR ? "/onIsland" : "/noWay");
                     cut.merge(k, 1, Integer::sum);
                     if (on == 1 && cut.get(k) <= 3) {
                        out.append(String.format("  %s %s%d: %s at %.0f,%.0f, %.0f from a gate way, any %.0f, inBase %b, faces %s ward %s, baseWays %.0f, nBaseLanes %d, nLanes %d%n", tier.id, kind, seed, k, (b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, best, any, base.plots().stream().anyMatch(q -> q.footprint() == p.footprint() || q.outline() == p.outline()), p.faces(), p.ward(), baseGap(base, p), base.lanes().size(), plan.lanes().size()));
                     }
                  }
               }
            }
         }

         OutsideLinks.GATES.remove();
         PlanCache.OWN.remove();
         int sum = cut.values().stream().mapToInt(Integer::intValue).sum();
         lost[on] = sum;
         out.append(on == 1 ? "after" : "before").append(": settlements ").append(n).append(", outside structures ").append(all).append(", with no way to a gate: ")
            .append(sum).append(" ").append(cut).append(System.lineSeparator());
      }

      System.out.println(out);
      try {
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "gatelink.txt"), out);
      } catch (java.io.IOException e) {
         // (the printed lines are enough)
      }

      org.junit.jupiter.api.Assertions.assertTrue(lost[1] * 100 <= lost[0] * 30, out.toString());
   }

   static double baseGap(CityPlan base, CityPlan.Plot p) {
      double best = Double.MAX_VALUE;
      for (List<List<double[]>> g : List.of(base.roads(), base.lanes(), base.streets())) {
         for (List<double[]> w : g) {
            for (double[] q : p.outline()) {
               if (w.size() >= 2) {
                  best = Math.min(best, Shapes.polyline(q[0], q[1], w));
               }
            }
         }
      }

      return best;
   }

   /** Which ways are in a component that touches a gate (a way's points within TOUCH of another way, or of a gate within 8). */
   static boolean[] joined(List<List<double[]>> ways, List<double[]> gates) {
      int n = ways.size();
      boolean[] seen = new boolean[n];
      java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
      for (int i = 0; i < n; i++) {
         for (double[] g : gates) {
            if (Shapes.polyline(g[0], g[1], ways.get(i)) <= 8.0) {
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

      return seen;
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
}
