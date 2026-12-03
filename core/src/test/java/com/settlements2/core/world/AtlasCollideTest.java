/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.69 (the user's screenshot of 2026-11-20, "missing walls and structures on a settlement": a market town grown 420
 * blocks long, past the land it shared with a village, lost its ward's lots and its east wall; their picks "make it so
 * that never collide ... any colliding settlement should generate only the highest tier" and "Middle"):
 * <ul>
 * <li>an atlas at the config's most (density 3): no two sites closer than Atlas.collide;</li>
 * <li>the highest tier wins whichever was placed first: a village before a market town too near it is left out, not the
 * town;</li>
 * <li>the town that stood longest on the 10 kinds of land (COAST seed 3, its walls 606 from its site, 2026-11-20) and that
 * land's market town keep their walls within Tier.wallReach (and their towers' width).</li>
 * </ul>
 * New worlds only: a saved atlas keeps its sites.
 */
class AtlasCollideTest {
   @Test
   void noSitesCollide() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      o.density = 3.0;
      List<Atlas.Site> sites = Atlas.plan(land, 11L, o).sites;
      int close = 0;
      for (int i = 0; i < sites.size(); i++) {
         for (int j = i + 1; j < sites.size(); j++) {
            Atlas.Site a = sites.get(i);
            Atlas.Site b = sites.get(j);
            if (Math.hypot(a.x() - b.x(), a.z() - b.z()) < Atlas.collide(a.tier(), b.tier()) - 1e-6) {
               close++;
               System.out.println("AtlasCollideTest: " + a + " and " + b + " collide");
            }
         }
      }

      java.util.Map<Tier, Integer> count = new java.util.EnumMap<>(Tier.class);
      for (Atlas.Site s : sites) {
         count.merge(s.tier(), 1, Integer::sum);
      }

      System.out.println("AtlasCollideTest: " + sites.size() + " sites at density 3 " + count + ", " + close + " colliding");
      assertTrue(sites.size() > 20, "only " + sites.size() + " sites");
      assertEquals(0, close, close + " pairs of sites collide");
   }

   @Test
   void highestTierWins() {
      // (A village placed first 560 from a market town placed after it: closer than they may stand, 597. The user's village
      // 138 stood 632 from market town 45, which is planned shorter there now, Tier.wallReach.)
      Atlas.Site village = new Atlas.Site(0, Tier.VILLAGE, 560.0, 6.0, 1L, Tier.VILLAGE.reach, false);
      Atlas.Site town = new Atlas.Site(1, Tier.MARKET_TOWN, 0.0, 0.0, 2L, Tier.MARKET_TOWN.reach, false);
      Atlas.Site far = new Atlas.Site(2, Tier.HAMLET, 0.0, 2000.0, 3L, Tier.HAMLET.reach, false);
      assertTrue(560.0 < Atlas.collide(Tier.MARKET_TOWN, Tier.VILLAGE), "they collide: " + Atlas.collide(Tier.MARKET_TOWN, Tier.VILLAGE));
      List<Atlas.Site> left = Atlas.outranked(List.of(village, town, far));
      System.out.println("AtlasCollideTest: market town and village need " + (int)Atlas.collide(Tier.MARKET_TOWN, Tier.VILLAGE) + ", left " + left);
      assertEquals(List.of(town, far), left, "the village left out, the town and the far hamlet kept");
   }

   @Test
   void wallsWithinTheirReach() {
      for (Tier tier : List.of(Tier.TOWN, Tier.MARKET_TOWN)) {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 3, tier.reach * 1.5);
         CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, tier, 3).blocks();
         double far = 0.0;
         for (CityPlan.Wall w : plan.walls()) {
            for (double[] p : w.line()) {
               far = Math.max(far, Math.hypot(p[0], p[1]));
            }

            for (double[] p : w.towers()) {
               far = Math.max(far, Math.hypot(p[0], p[1]));
            }
         }

         System.out.println("AtlasCollideTest: " + tier.id + " COAST 3 walls reach " + (int)far + " of " + (int)tier.wallReach() + ", " + plan.plots().size() + " lots");
         assertTrue(far > 0.0, tier.id + " has walls");
         assertTrue(far <= tier.wallReach() + 8.0, tier.id + "'s walls reach " + (int)far + ", past " + (int)tier.wallReach());
      }
   }
}
