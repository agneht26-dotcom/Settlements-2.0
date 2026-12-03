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

/** `/s2 here` (LIST-38 1j.34/1j.35): BuildPlan.here names the lot, its use and its building where a house stands. */
class HereTest {
   @Test
   void namesTheLotAndItsBuilding() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.LAKESIDE, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      int named = 0;
      for (CityPlan.Plot q : build.plan.plots()) {
         if (q.footprint() == null || q.footprint().size() < 3) {
            continue;
         }

         double cx = 0.0;
         double cz = 0.0;
         for (double[] p : q.footprint()) {
            cx += p[0] / q.footprint().size();
            cz += p[1] / q.footprint().size();
         }

         if (!Shapes.inside(q.footprint(), cx, cz)) {
            continue;
         }

         String line = build.here(cx, cz);
         assertTrue(line.contains("lot " + q.use()) && line.contains("(on its footprint)"), line + " for a " + q.use());
         if (++named >= 20) {
            break;
         }
      }

      assertTrue(named >= 5, "lots with buildings named: " + named);
      String far = build.here(100000.0, 100000.0);
      assertTrue(far.contains("off its ground") && far.contains("on no lot"), far);
      System.out.println("HereTest: " + named + " lots named, e.g. " + build.here(build.plan.centreX(), build.plan.centreZ()));
   }
}
