/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's LM-1 (pick of 2026-10-31, "Same kind 200 apart"): two landmarks of a kind at least 200 blocks apart, but at
 * least one of each kind inside the walls (that one may stand nearer an earlier one outside).
 */
class LandmarkSpreadTest {
   private static final Set<String> SPREAD = Set.of("guild_hall", "tavern", "barracks", "granary", "bathhouse", "wizard_tower", "town_hall");

   @Test
   void sameKindsSpreadApart() {
      int pairs = 0;
      int kinds = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2L, 1000.0);
         CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 2L).blocks();
         CityPlan.Wall outer = plan.walls().stream().filter(w -> "outer".equals(w.kind())).findFirst().orElse(null);
         Map<String, List<double[]>> at = new HashMap<>();
         for (CityPlan.Plot p : plan.plots()) {
            if (p.footprint() != null && p.landmark() != null && SPREAD.contains(p.landmark())) {
               at.computeIfAbsent(p.landmark(), k -> new ArrayList<>()).add(Shapes.centre(p.footprint()));
            }
         }

         for (var e : at.entrySet()) {
            kinds++;
            List<double[]> all = e.getValue();
            boolean inside = outer == null || all.stream().anyMatch(c -> Shapes.inside(outer.line(), c[0], c[1]));
            assertTrue(inside, tier + ": no " + e.getKey() + " inside the walls");
            for (int a = 0; a < all.size(); a++) {
               for (int b = a + 1; b < all.size(); b++) {
                  pairs++;
                  double d = Math.hypot(all.get(a)[0] - all.get(b)[0], all.get(a)[1] - all.get(b)[1]);
                  // (Measured lot to lot; the plan measures the lots' street fronts: a little slack. Or the one inside
                  // beside one outside.)
                  boolean oneIn = outer != null && Shapes.inside(outer.line(), all.get(a)[0], all.get(a)[1]) != Shapes.inside(outer.line(), all.get(b)[0], all.get(b)[1]);
                  assertTrue(d >= 180.0 || oneIn, tier + ": two " + e.getKey() + "s " + Math.round(d) + " blocks apart");
               }
            }
         }
      }

      System.out.println("LandmarkSpreadTest: " + kinds + " kinds, " + pairs + " pairs of a kind");
   }
}
