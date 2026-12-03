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
 * The 2026-11-19 list's 1m.35 (the user: "larger pillager settlements have way more tents, so reduce their number and
 * replace them with the procedural houses, and other pillager structures like barracks"; their pick "Half; houses + 1
 * barracks"): a fortress's and a citadel's tents about halved, more dark houses, a barracks more.
 */
class PillagerTentsTest {
   @Test
   void halfTheTents() {
      int tents = 0;
      int houses = 0;
      int barracks = 0;
      StringBuilder rows = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CITADEL, Tier.FORTRESS}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, 1, 1000.0), 0.0, 0.0, tier, 1).blocks();
            int t = 0;
            int h = 0;
            int b = 0;
            for (CityPlan.Plot p : plan.plots()) {
               t += "tent".equals(p.use()) || "ger".equals(p.use()) ? 1 : 0;
               h += "house".equals(p.use()) && Houses.PILLAGER.equals(p.ward()) ? 1 : 0;
               b += p.landmark() != null && p.landmark().startsWith("pillager_barracks") ? 1 : 0;
            }

            rows.append(String.format("%n%s %s: %d tents, %d dark houses, %d barracks", tier, kind, t, h, b));
            tents += t;
            houses += h;
            barracks += b;
         }
      }

      System.out.println("PillagerTentsTest:" + rows);
      // (Before 1m.35: 1280 + 1243 tents in the two citadels, 425 + 470 in the fortresses, 3418; dark houses 37 + 51 + 26 + 12,
      // 126; the citadel's barracks in its fort, a fortress's one.)
      assertTrue(tents <= 3418 * 0.55, tents + " tents" + rows);
      assertTrue(houses > 126, houses + " dark houses" + rows);
      assertTrue(barracks >= 6, barracks + " barracks" + rows);
   }
}
