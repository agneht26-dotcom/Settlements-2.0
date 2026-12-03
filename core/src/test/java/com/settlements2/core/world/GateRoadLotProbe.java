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

/** Probe (1m.27): building plots standing on a town's road out of an outer gate (its first GateRoads.END blocks), by kind. */
class GateRoadLotProbe {
   @Test
   void lotsOnGateRoads() {
      Map<String, Integer> on = new TreeMap<>();
      StringBuilder out = new StringBuilder("GateRoadLotProbe:" + System.lineSeparator());
      int roads = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY,
         SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain.Kind kind = kinds[seed - 1];
            CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed).blocks();
            List<double[]> gates = new ArrayList<>();
            for (CityPlan.Wall w : plan.walls()) {
               if ("outer".equals(w.kind()) || "palisade".equals(w.kind())) {
                  gates.addAll(w.gates());
               }
            }

            for (List<double[]> r : plan.roads()) {
               if (r.size() < 2) {
                  continue;
               }

               boolean fromGate = false;
               for (double[] g : gates) {
                  fromGate |= Math.hypot(g[0] - r.get(0)[0], g[1] - r.get(0)[1]) < 10.0;
               }

               if (!fromGate) {
                  continue;
               }

               roads++;
               double along = 0.0;
               java.util.Set<CityPlan.Plot> hit = new java.util.HashSet<>();
               for (int i = 1; i < r.size() && along < GateRoads.END; i++) {
                  double[] a = r.get(i - 1);
                  double[] b = r.get(i);
                  double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
                  for (double s = 0.0; s < len; s += 1.0) {
                     double x = a[0] + (b[0] - a[0]) * s / len;
                     double z = a[1] + (b[1] - a[1]) * s / len;
                     for (CityPlan.Plot p : plan.plots()) {
                        if (p.footprint() != null && p.footprint().size() >= 3 && !hit.contains(p) && Shapes.inside(p.footprint(), x, z)) {
                           hit.add(p);
                           String k = p.use() + "/" + p.landmark() + "/" + p.ward();
                           on.merge(k, 1, Integer::sum);
                           out.append(String.format("  %s %s%d: %s at %.0f,%.0f, %.0f along%n", tier.id, kind, seed, k, x, z, along + s));
                        }
                     }
                  }

                  along += len;
               }
            }
         }
      }

      out.append("gate roads ").append(roads).append(", footprints on them: ").append(on);
      System.out.println(out);
   }
}
