/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.27, spot 2 (the user's 2026-11-19 list, "roads not connecting to the wall gates"; in the save two royal roads ended in
 * a town's outer fields at its hamlets' ways' ends, no paving on to a gate): a walled town offers the roads between
 * settlements only its gate roads' far ends to start at (RoadPlan.starts), where GateStretch paves on to the gate.
 */
class GateStartTest {
   @Test
   void walledTownsStartRoadsAtGateRoadsOnly() {
      int[] off = new int[2];
      int[] on = new int[2];
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kinds[seed - 1], seed, 1000.0), 0, 0, tier, seed).blocks();
            List<List<double[]>> gates = GateStretch.gateRoads(plan);
            for (int k = 0; k < 2; k++) {
               RoadPlan.GATE_STARTS.set(k == 1);
               try {
                  for (double[] s : RoadPlan.starts(plan)) {
                     boolean gate = false;
                     for (List<double[]> g : gates) {
                        gate |= g.get(g.size() - 1) == s;
                     }

                     (k == 1 ? on : off)[gate ? 0 : 1]++;
                  }
               } finally {
                  RoadPlan.GATE_STARTS.remove();
               }
            }
         }
      }

      System.out.println("GateStartTest: starts at gate roads / elsewhere, before " + off[0] + "/" + off[1] + ", now " + on[0] + "/" + on[1]);
      assertTrue(off[1] > 0, "(before, some starts were not at gate roads)");
      assertEquals(0, on[1], "every start of a walled town at a gate road");
      assertEquals(off[0], on[0], "every gate road still offered");
   }
}
