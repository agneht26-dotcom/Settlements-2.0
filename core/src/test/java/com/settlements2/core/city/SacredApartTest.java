/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Churches, chapels and cathedrals as one kind, none within 350 blocks of another (the user, 2026-10-29, 0y.23), measured
 * between their buildings; every town and up keeps at least one. Towns, cities and capitals, plains, seeds 1-3.
 */
class SacredApartTest {
   @Test
   void sacredBuildingsStand350Apart() {
      CityPlanner planner = CityPlanner.builtIn();
      StringBuilder seen = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (long seed = 1; seed <= 3; seed++) {
            var m = planner.plan(new SyntheticTerrain(Kind.PLAINS, seed, 900.0), 0, 0, tier, seed, planner.recipe("concentric")).model();
            List<double[]> at = new ArrayList<>();
            for (Lot lot : m.fabric.lots) {
               if (lot.use == Lot.Use.LANDMARK && ("church".equals(lot.landmark) || "chapel".equals(lot.landmark) || "cathedral".equals(lot.landmark))) {
                  var c = (lot.footprint != null ? lot.footprint : lot.shape).centroid();
                  at.add(new double[]{c.x * 2.75, c.y * 2.75});
               }
            }

            seen.append(" ").append(tier).append(seed).append(":").append(at.size());
            assertTrue(!at.isEmpty(), tier + " seed " + seed + " has no church");
            for (int i = 0; i < at.size(); i++) {
               for (int j = i + 1; j < at.size(); j++) {
                  double d = Math.hypot(at.get(i)[0] - at.get(j)[0], at.get(i)[1] - at.get(j)[1]);
                  assertTrue(d >= 350.0, tier + " seed " + seed + ": two churches " + (int)d + " blocks apart");
               }
            }
         }
      }

      System.out.println("SacredApartTest: churches, chapels and cathedrals per plan" + seen);
   }
}
