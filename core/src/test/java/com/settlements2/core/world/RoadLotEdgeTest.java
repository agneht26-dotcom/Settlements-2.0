/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * 1m.26 (the user: "the road's own blocks should take priority here"): a road may pave a plain lot's outer
 * BuildPlan.ROAD_EDGE blocks away from its building; never a building's ground, a template lot or a lot's middle.
 */
class RoadLotEdgeTest {
   @Test
   void roadsTakeOnlyPlainLotsEdges() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1200.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, 1);
      BuildPlan b = BuildPlan.of(settled.blocks(), settled.land());
      int taken = 0;
      int kept = 0;
      for (int p = 0; p < b.plan.plots().size(); p++) {
         CityPlan.Plot plot = b.plan.plots().get(p);
         double[] box = Shapes.box(plot.outline());
         boolean template = plot.landmark() != null && Prebuilt.has(plot.landmark());
         for (int x = (int)Math.floor(box[0]); x <= box[2]; x++) {
            for (int z = (int)Math.floor(box[1]); z <= box[3]; z++) {
               if (!Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || !b.ground.covers(x + 0.5, z + 0.5) || b.ground.kind(x + 0.5, z + 0.5) != GroundPlan.LOT) {
                  continue;
               }

               boolean off = b.roadKeepsOff(x, z);
               if (!off) {
                  taken++;
                  assertTrue(!template, "a template lot's ground taken: " + plot.landmark() + " at " + x + "," + z);
                  assertTrue(!b.inBuilding(x, z), "a building's ground taken at " + x + "," + z);
               } else {
                  kept++;
               }
            }
         }
      }

      System.out.println("RoadLotEdgeTest: lot cells a road may pave " + taken + ", kept " + kept);
      assertTrue(taken > 0 && kept > taken, "some edges, most kept: " + taken + " of " + (taken + kept));
   }
}
