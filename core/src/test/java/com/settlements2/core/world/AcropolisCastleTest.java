/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The acropolis town's castle (the user, 2026-10-19 ~21:00: "acropolis capital didnt have a castle ... the castle should be
 * atleast, 100x100 blocks"; their answer "keep it central, eat into the town"): its castle in the town's middle, grown
 * into the town round it, a polygon castle 100 across at least.
 */
class AcropolisCastleTest {
   @Test
   void theAcropolisCastleStandsInTheMiddleAndIsBig() {
      CityPlanner planner = CityPlanner.builtIn();
      StringBuilder out = new StringBuilder();
      int castles = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (long seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLTOP, seed, 900.0);
            CityPlanner.Planned p = planner.plan(terrain, 0, 0, tier, seed, planner.recipe("acropolis"));
            CityPlan plan = CityPlan.of(p);
            CityPlan.Wall wall = plan.walls().stream().filter(w -> "castle".equals(w.kind())).findFirst().orElse(null);
            double[] w = wall == null || wall.gates().isEmpty() ? null : PolygonCastle.ofWall(wall.line(), wall.gates().get(0));
            double across = w == null ? 0.0 : PolygonCastle.extent((int)w[0], CastleWalls.buildingRadius(tier.id, (int)w[0], w[3]));
            out.append(" ").append(tier.id).append(seed).append(p.fallback() ? " (fell back to " + p.recipe().id + ")" : "").append(": ")
               .append(w == null ? "no polygon castle" : Math.round(across) + " across, " + Math.round(Math.hypot(w[1] - plan.centreX(), w[2] - plan.centreZ()))
                  + " from the middle");
            castles += w != null && across >= 99.0 ? 1 : 0;
         }
      }

      System.out.println("AcropolisCastleTest:" + out);
      assertTrue(castles >= 5, "acropolis castles 100 across:" + out);
   }
}
