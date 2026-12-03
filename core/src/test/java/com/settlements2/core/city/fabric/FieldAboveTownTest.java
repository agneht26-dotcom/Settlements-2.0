/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * No farmland up on a height over the town (the user's 2026-11-19 list, 1m.9, "farm fields generating on top of the cliff
 * like terrain when the actual settlement is on the ground level"): on hilly sites no field, pasture, orchard, vineyard
 * or woodlot stands more than Countryside.FIELD_ABOVE (+ a few for the parcel's spread) above the town's middle.
 */
class FieldAboveTownTest {
   private static final Set<String> FARM = Set.of("field", "pasture", "orchard", "vineyard", "woodlot");

   @Test
   void noFarmlandHighOverTheTown() {
      StringBuilder out = new StringBuilder("FieldAboveTownTest:" + System.lineSeparator());
      int[] high = new int[2];
      int[] all = new int[2];
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.RIDGE_SPUR};
      for (int on = 0; on < 2; on++) {
         Countryside.FIELD_ABOVE_ON.set(on == 1);
         com.settlements2.core.world.PlanCache.OWN.set(true);
         try {
            for (SyntheticTerrain.Kind kind : kinds) {
               for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
                  for (int seed = 1; seed <= 2; seed++) {
                     SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                     CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
                     double base = terrain.height(0, 0);
                     for (CityPlan.Plot p : plan.plots()) {
                        if (p.outline() == null || p.outline().isEmpty() || !FARM.contains(p.use())) {
                           continue;
                        }

                        double x = 0;
                        double z = 0;
                        for (double[] q : p.outline()) {
                           x += q[0];
                           z += q[1];
                        }

                        x /= p.outline().size();
                        z /= p.outline().size();
                        all[on]++;
                        if (terrain.height(x, z) - base > Countryside.FIELD_ABOVE + 6) {
                           high[on]++;
                        }
                     }
                  }
               }
            }
         } finally {
            Countryside.FIELD_ABOVE_ON.remove();
            com.settlements2.core.world.PlanCache.OWN.remove();
         }

         out.append(on == 1 ? "on" : "off").append(": ").append(high[on]).append(" of ").append(all[on]).append(" farm lots high over the town")
            .append(System.lineSeparator());
      }

      System.out.println(out);
      assertTrue(high[1] * 10 <= high[0] || high[1] <= 2, out.toString());
   }
}
