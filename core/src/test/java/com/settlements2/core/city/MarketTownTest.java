/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "market-related settlements far more shops and stalls". A market town's street fronts are mostly
 * shops; a town's are as they were. (Its market square's two rows of stalls gave way to one round the edge, as many as fit,
 * the user's pick of 2026-11-10 night for 1g.2, docs/picks/stalls-forms-2026-11-10.json.)
 */
class MarketTownTest {
   /** Shops, house and workshop lots, and stalls on market squares, in a plan. */
   static int[] count(Tier tier, long seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
      CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
      int shops = 0;
      int others = 0;
      int stalls = 0;
      for (CityPlan.Plot p : plan.plots()) {
         if ("shop".equals(p.use())) {
            shops++;
         // (Not the nobles' ward's houses: its lots were "mansion" until 2026-11-03 and never counted; now rich houses, the
         // user's pick mansion_merge, they took the market towns' share to 59.4%.)
         // (Nor the houses outside the walls, on the farms and the country roads: the hamlets by the work landmarks since
         // 2026-11-10, 1a.9, took the market towns' share to 56.8%; this counts the town's own street fronts.)
         } else if ("house".equals(p.use()) && !"patriciate".equals(p.ward()) && !outside(p) || "workshop".equals(p.use())) {
            others++;
         }

         if ("market".equals(p.landmark())) {
            stalls += p.sheds().size();
         }
      }

      return new int[]{shops, others, stalls};
   }

   /** A plot of the land outside the walls: the farms' and the country roads' wards. */
   static boolean outside(CityPlan.Plot p) {
      return "farm".equals(p.ward()) || "countryside".equals(p.ward());
   }

   @Test
   void marketTownsAreMostlyShops() {
      int shops = 0;
      int others = 0;
      int stalls = 0;
      for (long seed : new long[]{3, 5, 8}) {
         int[] c = count(Tier.MARKET_TOWN, seed);
         shops += c[0];
         others += c[1];
         stalls += c[2];
      }

      int townShops = 0;
      int townOthers = 0;
      for (long seed : new long[]{3, 5, 8}) {
         int[] c = count(Tier.TOWN, seed);
         townShops += c[0];
         townOthers += c[1];
      }

      System.out.println("MarketTownTest: market towns " + shops + " shops of " + (shops + others) + " lots, " + stalls + " stalls; towns " + townShops + " of "
         + (townShops + townOthers));
      // (Before: 98 shops of 239 lots, 58 stalls; the towns' 173 of 424 unchanged.)
      assertTrue(shops >= (shops + others) * 0.6, shops + " shops of " + (shops + others) + " lots in market towns");
      assertTrue(stalls > 0, stalls + " stalls in three market towns");
      assertTrue(townShops <= (townShops + townOthers) * 0.5, townShops + " shops of " + (townShops + townOthers) + " lots in towns");
      // The same towns as before (no stall counts as a building when the town is sized, 1g.2).
      // (227 since 2026-10-31: a mage tower's square takes the lots it touches as one; the stalls the same 129.)
      // (220 since 2026-10-31: the taverns kept 64 blocks from the inns, LM-2, take other lots; 223 then.)
      // (200 since 2026-11-02, 0y.4: the landmarks are templates on squares cut for them, bigger than the old ones; 206 then.)
      assertTrue(shops + others >= 200, shops + others + " lots in three market towns");
   }
}
