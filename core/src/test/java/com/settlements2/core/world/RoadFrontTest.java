/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/** User, 2026-10-14: "the paths should connect to the front of the outer gates not the side". */
class RoadFrontTest {
   @Test
   void roadsLeaveTheOuterGatesStraightOut() {
      int roads = 0;
      for (long seed = 1; seed <= 4; seed++) {
         var terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
         CityPlan plan = BuildPlan.of(settled.blocks(), settled.land()).plan;
         for (CityPlan.Wall w : plan.walls()) {
            if (!"outer".equals(w.kind())) {
               continue;
            }

            for (double[] g : w.gates()) {
               double[] u = WallLayout.tangent(w.line(), g);
               for (List<double[]> road : plan.roads()) {
                  if (road.size() < 2) {
                     continue;
                  }

                  for (int end = 0; end < 2; end++) {
                     double[] a = end == 0 ? road.get(0) : road.get(road.size() - 1);
                     double[] b = end == 0 ? road.get(1) : road.get(road.size() - 2);
                     if (Math.hypot(a[0] - g[0], a[1] - g[1]) > 10.0) {
                        continue;
                     }

                     roads++;
                     // The road's first stretch runs across the wall (within 20 degrees of square to it).
                     double len = Math.max(1e-9, Math.hypot(b[0] - a[0], b[1] - a[1]));
                     double along = Math.abs(((b[0] - a[0]) * u[0] + (b[1] - a[1]) * u[1]) / len);
                     assertTrue(along <= Math.sin(Math.toRadians(20.0)), "seed " + seed + ": the road at the gate " + (int)g[0] + ", " + (int)g[1] + " leaves along the wall");
                  }
               }
            }
         }
      }

      assertTrue(roads >= 4, roads + " roads at outer gates");
   }
}
