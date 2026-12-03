/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.Territory;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * "A castle wall with no castle: the plan has no citadel plot" (the game's log, 2026-11-11: capital 0 of the hold world, its
 * castle 1100 from its site; market town 11 on dry land): CityPlan.within drops a plot not wholly in the site's territory
 * but keeps every wall, so a citadel lot past the territory's edge goes and its castle's wall stands empty.
 */
class CitadelCutTest {
   @Test
   void castleWallKeepsItsCastle() {
      CastleWalls.prebuiltHere(true);
      try {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 1);
         CityPlan whole = settled.blocks();
         double far = 0.0;
         for (CityPlan.Plot p : whole.plots()) {
            if ("citadel".equals(p.landmark())) {
               for (double[] q : p.outline()) {
                  far = Math.max(far, Math.hypot(q[0], q[1]));
               }
            }
         }

         assertTrue(far > 0.0, "the town has a citadel lot");
         // (Its territory ending just short of the citadel lot's far corner, as a neighbour's share of the land can.)
         Territory t = Territory.alone(0, 0, far + CityPlan.CLIP_MARGIN - 4.0);
         BuildPlan build = BuildPlan.of(settled.blocks(t), settled.land());
         System.out.println("CitadelCutTest: citadel lot reaches " + (int)far + ", territory " + (int)t.reach() + ": " + build.castles().size() + " castles, alone "
            + build.castleWallsAlone());
         assertTrue(build.castleWallsAlone().isEmpty(), "no castle wall without its castle: " + build.castleWallsAlone());
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
