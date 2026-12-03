/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.30 (the user 2026-11-14: animal pens with no shepherd's farmstead near them; their picks of
 * 2026-11-15, "None without a hub" and "count butcher's yard as hub as well"): every pen of a village, a market town, a
 * town, a city and a capital stands round a hub, a shepherd's farmstead or a butcher's, within PEN_HUB_NEAR (and a
 * little for the pen's own size). With the old pens near the wall and without.
 */
class PenHubOnlyTest {
   @Test
   void noPensAwayFromAHub() {
      int[] before = this.count(true);
      int[] after = this.count(false);
      System.out.println("PenHubOnlyTest: pens " + before[0] + " (" + before[1] + " away from a hub) with pens by the wall, " + after[0] + " ("
         + after[1] + " away) without; settlements with a hub " + after[2] + " of " + after[3]);
      assertTrue(after[1] == 0, after[1] + " pens away from a hub");
      assertTrue(after[0] > 0, "no pens at all");
   }

   /** {pens, pens away from a hub, settlements with a hub, settlements}. */
   private int[] count(boolean hubless) {
      Countryside.HUBLESS_PENS.set(hubless);
      int[] n = new int[4];
      try {
         for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain.Kind kind = seed == 2 ? SyntheticTerrain.Kind.HILLS : SyntheticTerrain.Kind.PLAINS;
               // (The old pens on a map a block bigger: PlanCache keys a plan by its terrain, not the switch.)
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, hubless ? 1001.0 : 1000.0);
               CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
               List<double[]> hubs = new ArrayList<>();
               List<double[]> pens = new ArrayList<>();
               for (CityPlan.Plot p : plan.plots()) {
                  if ("shepherd".equals(p.landmark()) || "butcher".equals(p.landmark())) {
                     hubs.add(Shapes.centre(p.footprint() != null ? p.footprint() : p.outline()));
                  } else if ("pasture".equals(p.use())) {
                     pens.add(Shapes.centre(p.outline()));
                  }
               }

               n[3]++;
               n[2] += hubs.isEmpty() ? 0 : 1;
               for (double[] c : pens) {
                  n[0]++;
                  double best = Double.MAX_VALUE;
                  for (double[] h : hubs) {
                     best = Math.min(best, Math.hypot(c[0] - h[0], c[1] - h[1]));
                  }

                  n[1] += best > Countryside.PEN_HUB_NEAR + 24.0 ? 1 : 0;
               }
            }
         }
      } finally {
         Countryside.HUBLESS_PENS.remove();
      }

      return n;
   }
}
