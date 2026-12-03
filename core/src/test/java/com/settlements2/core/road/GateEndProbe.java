/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.world.Shapes;
import java.util.List;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Probe (1m.27, spot 2: royal roads ending in a town's outer fields with no gate stretch): the walled towns' road ends the
 * road network starts at (PlanCost.ends: every plan road's far end) that are not gate roads' (GateStretch.gateRoads: from
 * an outer or palisade gate), where those roads start, and how far out their ends lie.
 */
@Disabled("a probe (plans capitals, no assertion): run by hand")
class GateEndProbe {
   @Test
   void endsNotOfGateRoads() {
      StringBuilder out = new StringBuilder("GateEndProbe:" + System.lineSeparator());
      int all = 0;
      int gate = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY,
         SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain.Kind kind = kinds[seed - 1];
            CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed).blocks();
            List<List<double[]>> walls = GateStretch.walls(plan);
            if (walls.isEmpty()) {
               out.append(String.format("  %s %s%d: no outer wall%n", tier.id, kind, seed));
               continue;
            }

            List<List<double[]>> gates = GateStretch.gateRoads(plan);
            for (List<double[]> road : plan.roads()) {
               if (road.size() < 2) {
                  continue;
               }

               all++;
               if (gates.contains(road)) {
                  gate++;
                  continue;
               }

               double[] a = road.get(0);
               double[] b = road.get(road.size() - 1);
               double len = 0.0;
               for (int i = 1; i < road.size(); i++) {
                  len += Math.hypot(road.get(i)[0] - road.get(i - 1)[0], road.get(i)[1] - road.get(i - 1)[1]);
               }

               double nearGate = Double.MAX_VALUE;
               for (var w : plan.walls()) {
                  for (double[] g : w.gates()) {
                     nearGate = Math.min(nearGate, Math.hypot(g[0] - a[0], g[1] - a[1]));
                  }
               }

               out.append(String.format("  %s %s%d: not a gate road: start (%.0f,%.0f) %s, %.0f from a gate, %.0f from the wall; end %.0f from the wall; %.0f long%n",
                  tier.id, kind, seed, a[0], a[1], Shapes.inside(walls.get(0), a[0], a[1]) ? "inside" : "outside", nearGate,
                  Shapes.edge(a[0], a[1], walls.get(0)), Shapes.edge(b[0], b[1], walls.get(0)), len));
            }
         }
      }

      out.append("roads ").append(all).append(", gate roads ").append(gate);
      System.out.println(out);
   }
}
