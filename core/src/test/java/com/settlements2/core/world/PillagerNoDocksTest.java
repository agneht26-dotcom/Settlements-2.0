/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/** LIST-38 1j.12 (the user 2026-11-14): "only pirate coves should get any version of docks, there should be none in other pilager settlements." */
class PillagerNoDocksTest {
   @Test
   void onlyCovesHaveDocksAndShips() {
      int coveShips = 0;
      for (Tier tier : Tier.values()) {
         if (!tier.pillager) {
            continue;
         }

         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            if (tier == Tier.COVE) {
               coveShips += build.ships.size();
            } else {
               assertEquals(0, build.walls.docks.size(), tier + " " + seed + ": docks");
               assertEquals(0, build.ships.size(), tier + " " + seed + ": ships");
            }
         }
      }

      assertTrue(coveShips > 0, "the coves keep their ships");
   }
}
