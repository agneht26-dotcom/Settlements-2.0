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
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Core work's sixth round: the major landmarks together (a guild hall by the town hall: the user's 0t.21), the same
 * landmarks apart (0t.20).
 */
class CoreRoundSixTest {
   @Test
   void majorLandmarksTogetherAndKindsApart() {
      int cities = 0;
      int near = 0;
      double closestGuilds = Double.POSITIVE_INFINITY;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            double[] hall = null;
            List<double[]> guilds = new ArrayList<>();
            for (CityPlan.Plot plot : plan.plots()) {
               if (plot.footprint() == null) {
                  continue;
               }

               double[] c = Shapes.centre(plot.footprint());
               hall = "town_hall".equals(plot.landmark()) && hall == null ? c : hall;
               if ("guild_hall".equals(plot.landmark())) {
                  guilds.add(c);
               }
            }

            if (hall == null || guilds.isEmpty()) {
               continue;
            }

            cities++;
            double best = Double.POSITIVE_INFINITY;
            for (double[] g : guilds) {
               best = Math.min(best, Math.hypot(g[0] - hall[0], g[1] - hall[1]));
            }

            near += best <= 120.0 ? 1 : 0;
            for (int i = 0; i < guilds.size(); i++) {
               for (int j = i + 1; j < guilds.size(); j++) {
                  closestGuilds = Math.min(closestGuilds, Math.hypot(guilds.get(i)[0] - guilds.get(j)[0], guilds.get(i)[1] - guilds.get(j)[1]));
               }
            }
         }
      }

      System.out.println("CoreRoundSixTest: " + near + " of " + cities + " cities with a guild hall within 120 blocks of the town hall; guild halls at least "
         + Math.round(closestGuilds) + " blocks apart");
      assertTrue(cities > 0 && near >= cities - 1, near + " of " + cities + " cities with a guild hall by the town hall");
      assertTrue(closestGuilds >= 60.0, "two guild halls " + Math.round(closestGuilds) + " blocks apart");
   }
}
