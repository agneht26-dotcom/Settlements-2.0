/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The user's 0y.45 (2026-11-02: "let people know which is workshop and shop on signboards"): every shop's and workshop's
 * board says which it is, and so do ChatGPT's trade templates' signs (Houses.tradeKind, by the trade on their first line).
 */
class TradeSignTest {
   @Test
   void boardsSayShopOrWorkshop() {
      assertEquals("Shop", Houses.tradeKind("MAP_SHOP"));
      assertEquals("Shop", Houses.tradeKind("GROCER"));
      assertEquals("Workshop", Houses.tradeKind("CARPENTER"));
      assertEquals("Workshop", Houses.tradeKind("Weaver"));
      assertNull(Houses.tradeKind("Tavern"));
      // (The later trade templates' own sign names, 2026-11-12.)
      assertEquals("Shop", Houses.tradeKind("ARMOUR"));
      assertEquals("Shop", Houses.tradeKind("FRESH FISH"));
      assertEquals("Shop", Houses.tradeKind("BAKERY"));
      assertEquals("Shop", Houses.tradeKind("WEAPONS"));
      assertEquals("Workshop", Houses.tradeKind("ARMOURER"));
      assertEquals("Workshop", Houses.tradeKind("FISHER_HOUSE"));
      assertEquals("Workshop", Houses.tradeKind("TANNERY"));

      var settled = SettlementPlanner.builtIn().plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 900.0), 0, 0, Tier.TOWN, 1);
      int shops = 0;
      int workshops = 0;
      for (var plot : settled.blocks().plots()) {
         if (plot.landmark() != null || !("shop".equals(plot.use()) || "workshop".equals(plot.use()))) {
            continue;
         }

         var lines = Houses.board(plot);
         String last = lines.get(lines.size() - 1);
         assertEquals("shop".equals(plot.use()) ? "Shop" : "Workshop", last, lines.toString());
         assertTrue(lines.size() <= 4 && lines.stream().allMatch(t -> t.length() <= 15), lines.toString());
         shops += "Shop".equals(last) ? 1 : 0;
         workshops += "Workshop".equals(last) ? 1 : 0;
      }

      assertTrue(shops > 10 && workshops > 10, shops + " shops, " + workshops + " workshops");
   }
}
