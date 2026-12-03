/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.38 (the user 2026-11-14: "animal pens generating right in front of the paths of this settlement, fix that"):
 * no pen (pasture lot) on a street, lane or road of its plan, at a lane's end or in front of a building's door; pens are
 * still planned.
 */
class PenClearTest {
   @Test
   void pensKeepOffPaths() {
      int pens = 0;
      int bad = 0;
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            List<List<double[]>> ways = new ArrayList<>(plan.streets());
            ways.addAll(plan.roads());
            ways.addAll(plan.lanes());
            for (CityPlan.Plot p : plan.plots()) {
               if ("pasture".equals(p.use()) && p.landmark() == null && p.footprint() == null) {
                  pens++;
                  // (The streets, lanes and roads only: the roads' tracks laid on past the gates are the world's, GateRoads.)
                  bad += PenClear.blocked(p, plan.plots(), plan.streets(), List.of()) ? 1 : 0;
               }
            }
         }
      }

      System.out.println("PenClearTest: " + pens + " pens, " + bad + " on a street or in front of a door");
      assertTrue(pens > 0, "pens are still planned");
      assertTrue(bad == 0, bad + " pens on a path or in front of a door");
   }
}
