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
 * The pens round the shepherd's farmstead (the user's 34th list, 1f.7, "generate butcher or animal related workshop
 * first, it should be outside ... and then only generate like 6 animal pens nearby"; their pick "Shepherd's only"): round
 * a town with a shepherd's farmstead every pen's middle within Countryside.PEN_HUB_NEAR of one (a little slack for the
 * pens' shapes, and the farmstead's lot trimmed to its template after them), PEN_HUB of them at most each, and pens round most of them.
 */
class PenHubTest {
   @Test
   void pensRoundTheShepherd() {
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      List<String> wrong = new ArrayList<>();
      int towns = 0;
      int hubs = 0;
      int pens = 0;
      int served = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[(seed - 1) % 3], seed, 1000.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            List<double[]> shepherds = new ArrayList<>();
            List<double[]> pastures = new ArrayList<>();
            for (CityPlan.Plot p : plan.plots()) {
               if ("shepherd".equals(p.landmark()) || "butcher".equals(p.landmark())) { // (a butcher's a hub too, 1k.30)
                  shepherds.add(Shapes.centre(p.footprint() != null ? p.footprint() : p.outline()));
               } else if ("pasture".equals(p.use())) {
                  pastures.add(Shapes.centre(p.outline()));
               }
            }

            if (shepherds.isEmpty()) {
               continue;
            }

            towns++;
            hubs += shepherds.size();
            pens += pastures.size();
            int[] round = new int[shepherds.size()];
            for (double[] c : pastures) {
               int best = -1;
               double bestD = Double.MAX_VALUE;
               for (int h = 0; h < shepherds.size(); h++) {
                  double d = Math.hypot(c[0] - shepherds.get(h)[0], c[1] - shepherds.get(h)[1]);
                  if (d < bestD) {
                     bestD = d;
                     best = h;
                  }
               }

               round[best]++;
               if (bestD > Countryside.PEN_HUB_NEAR + 24.0) {
                  wrong.add(tier + " " + seed + ": a pen " + Math.round(bestD) + " from the nearest shepherd's");
               }
            }

            for (int h = 0; h < round.length; h++) {
               served += round[h] > 0 ? 1 : 0;
               if (round[h] > Countryside.PEN_HUB * 3 / 2) { // (half as many again where it snows)
                  wrong.add(tier + " " + seed + ": " + round[h] + " pens round one shepherd's");
               }
            }
         }
      }

      System.out.println("PenHubTest: " + towns + " towns, " + hubs + " shepherds' farmsteads (" + served + " with pens), " + pens + " pens");
      wrong.stream().limit(20).forEach(w -> System.out.println("PenHubTest " + w));
      assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + wrong.stream().limit(8).toList());
      assertTrue(towns >= 8, towns + " towns with a shepherd's");
      assertTrue(served * 3 >= hubs * 2, served + " of " + hubs + " shepherds' farmsteads with pens");
      assertTrue(pens >= hubs * 3, pens + " pens round " + hubs + " shepherds' farmsteads");
   }
}
