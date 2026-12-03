/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.11 (the user: "roads not connecting to wall gates, fix that", a walled town by the sea: the road along the shore
 * ended short of its gate, the gate's own path running on to the beach): a walled town whose plan has roads of its own but none
 * out of a gate (a gate by the sea gets no road) offers the roads between settlements its outer gates' fronts to start at, not
 * its streets' far ends inside the wall (as a town with no road at all did, LIST-40 1n.1).
 */
class GateFrontStartTest {
   @Test
   void aWalledTownWithNoGateRoadStartsRoadsAtItsGates() {
      int checked = 0;
      for (int seed = 1; seed <= 6 && checked < 2; seed++) {
         CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0), 0, 0, Tier.TOWN, seed).blocks();
         if (GateStretch.walls(plan).isEmpty() || GateStretch.gateRoads(plan).isEmpty()) {
            continue;
         }

         // (The same town with its roads out of the gates taken away, a way inside its walls left.)
         List<List<double[]>> roads = new ArrayList<>();
         List<List<double[]>> gateRoads = GateStretch.gateRoads(plan);
         for (List<double[]> r : plan.roads()) {
            if (!gateRoads.contains(r)) {
               roads.add(r);
            }
         }

         roads.add(List.of(new double[]{plan.centreX(), plan.centreZ()}, new double[]{plan.centreX() + 12.0, plan.centreZ()}));
         CityPlan bare = new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(), roads,
            plan.bridges(), plan.wards(), plan.quarters(), plan.plots(), plan.lanes(), plan.squares(), plan.trees());
         assertTrue(GateStretch.gateRoads(bare).isEmpty(), "no gate road left");
         List<double[]> fronts = RoadPlan.gateFronts(bare);
         assertFalse(fronts.isEmpty(), "a gate to start at");
         List<double[]> starts = RoadPlan.starts(bare);
         System.out.println("GateFrontStartTest: town " + seed + ": " + starts.size() + " starts, " + fronts.size() + " gate fronts");
         assertTrue(starts.size() == fronts.size(), "the starts are the gates' fronts: " + starts.size() + " of " + fronts.size());
         for (double[] s : starts) {
            boolean front = false;
            for (double[] f : fronts) {
               front |= Math.hypot(s[0] - f[0], s[1] - f[1]) < 1e-6;
            }

            assertTrue(front, "a start at a gate's front");
         }

         checked++;
      }

      assertTrue(checked > 0, "no walled town with a gate road to take away");
   }
}
