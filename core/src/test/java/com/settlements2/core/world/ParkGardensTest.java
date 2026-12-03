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
 * LIST-38 1j.34 (the user 2026-11-14: "explain these empty areas", a ~100 x 80 bare paved plaza): a park ward is its
 * groves as gardens with trees, the paths between them paved, not one paved plaza (a capital's walled park was 4248
 * blocks of street ground on no lot, BarePlazaProbe).
 */
class ParkGardensTest {
   @Test
   void parksAreGardensWithTrees() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CAPITAL, 2);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      int gardens = 0;
      int trees = 0;
      for (CityPlan.Plot q : build.plan.plots()) {
         if (!"park".equals(q.ward())) {
            continue;
         }

         assertTrue("garden".equals(q.use()), "a park's lot is a garden: " + q.use());
         gardens++;
         for (double[] t : build.plan.trees()) {
            trees += Shapes.inside(q.outline(), t[0], t[1]) ? 1 : 0;
         }
      }

      int paved = 0;
      int cells = 0;
      for (CityPlan.Ward w : build.plan.wards()) {
         if (!"park".equals(w.type())) {
            continue;
         }

         double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (double[] p : w.outline()) {
            box[0] = Math.min(box[0], p[0]);
            box[1] = Math.min(box[1], p[1]);
            box[2] = Math.max(box[2], p[0]);
            box[3] = Math.max(box[3], p[1]);
         }

         for (double x = box[0]; x <= box[2]; x += 2.0) {
            for (double z = box[1]; z <= box[3]; z += 2.0) {
               if (Shapes.inside(w.outline(), x, z) && build.ground.covers(x, z) && !build.ground.ramp(x, z)) {
                  cells++;
                  paved += build.ground.kind(x, z) == GroundPlan.STREET ? 1 : 0;
               }
            }
         }
      }

      System.out.println("ParkGardensTest: " + gardens + " gardens in the parks, " + trees + " trees, paved " + paved + " of " + cells + " cells");
      assertTrue(gardens > 0 && trees >= gardens, gardens + " gardens, " + trees + " trees");
      assertTrue(cells > 0 && paved * 2 < cells, "a park mostly paved: " + paved + " of " + cells);
   }
}
