/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import org.junit.jupiter.api.Test;

/** No settlement is smaller than its tier allows, on any kind of land (PLAN §4.1). */
class TierSizeTest {
   private static final SettlementPlanner PLANNER = SettlementPlanner.builtIn();
   private static final Kind[] KINDS = {Kind.PLAINS, Kind.RIVER, Kind.HILLS, Kind.COAST, Kind.HILLTOP, Kind.LAKESIDE};

   private static int buildings(SettlementPlanner.Settlement s) {
      return s.city() != null ? s.city().model().buildingCount() : s.village().buildings();
   }

   private static void check(Tier tier, int seeds) {
      for (Kind kind : KINDS) {
         for (long seed = 1; seed <= seeds; seed++) {
            long s = seed * 7919L + tier.ordinal() * 1000L;
            int n = buildings(PLANNER.plan(new SyntheticTerrain(kind, s, 900.0), 0, 0, tier, s));
            assertTrue(n >= tier.minBuildings, tier + " on " + kind + " seed " + s + ": " + n + " buildings, fewer than " + tier.minBuildings);
         }
      }
   }

   @Test
   void hamletsAndVillages() {
      check(Tier.HAMLET, 4);
      check(Tier.VILLAGE, 3);
   }

   @Test
   void marketTownsAndTowns() {
      check(Tier.MARKET_TOWN, 2);
      check(Tier.TOWN, 2);
   }

   @Test
   void citiesAndCapitals() {
      check(Tier.CITY, 1);
      check(Tier.CAPITAL, 1);
   }
}
