/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * A capital its land cannot hold is planned a size smaller (capital 1 of the roads' 4096 world, -1222, -63, 2026-11-11:
 * "Too little land" 142 times, no city, a royal road to empty land; the user's pick of 2026-11-12, "Both"): on a round
 * island 320 blocks across a capital comes back a city, on one of 400 it stays a capital (about 12 s a plan; measured
 * 2026-11-12: 260 gives a town, 200 nothing, since 1m.3 a smaller town or a village). Since 1m.69's wall cap (2026-11-21,
 * Tier.WALL_SHARE 0.75) a capital fits in less: measured 2026-11-23, a capital on 240 stays one, on 200 is a city; a market
 * town on 60 stays one, on 50 is a village (were 320 and 90).
 */
class SmallerCapitalTest {
   /** Flat land 70 high in a circle `r` round 0, 0; sea round it. */
   static TerrainSource island(double r) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return Math.hypot(x, z) < r ? 70.0 : 50.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Math.hypot(x, z) < r ? Double.NaN : 63.0;
         }
      };
   }

   @Test
   void capitalOnTooLittleLandIsACity() {
      SettlementPlanner.Settlement s = SettlementPlanner.builtIn().plan(island(200.0), 0, 0, Tier.CAPITAL, 11L);
      assertEquals(Tier.CITY, s.tier(), "a capital on a small island planned as a city");
      assertNotNull(s.city(), "the city's plan");
      assertEquals(Tier.CITY, SettlementPlanner.smaller(Tier.CAPITAL));
      assertEquals(Tier.TOWN, SettlementPlanner.smaller(Tier.CITY));
      assertEquals(Tier.MARKET_TOWN, SettlementPlanner.smaller(Tier.TOWN));
      assertEquals(Tier.VILLAGE, SettlementPlanner.smaller(Tier.MARKET_TOWN));
      assertEquals(null, SettlementPlanner.smaller(Tier.VILLAGE), "a village is not made smaller");
   }

   /** 1m.3: a market town on land too small for any walled town is planned as a village, not left empty. */
   @Test
   void marketTownOnTooLittleLandIsAVillage() {
      SettlementPlanner.Settlement s = SettlementPlanner.builtIn().plan(island(50.0), 0, 0, Tier.MARKET_TOWN, 11L);
      assertEquals(Tier.VILLAGE, s.tier(), "a market town on a tiny island planned as a village");
   }

   @Test
   void capitalWithRoomStaysACapital() {
      assertEquals(Tier.CAPITAL, SettlementPlanner.builtIn().plan(island(400.0), 0, 0, Tier.CAPITAL, 11L).tier());
   }
}
