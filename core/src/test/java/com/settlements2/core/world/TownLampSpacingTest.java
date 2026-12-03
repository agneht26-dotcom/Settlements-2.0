/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.31 (the user's answer of 2026-11-14: "no another lamppost withing 8 block radius for within the
 * settlements"): a planned settlement's street lamps stand at least StreetLayout.LAMP_SPACE apart.
 */
class TownLampSpacingTest {
   @Test
   void streetLampsEightApart() {
      int lamps = 0, close = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         List<StreetLayout.Lamp> l = BuildPlan.of(settled.blocks(), settled.land()).streets.lamps;
         lamps += l.size();
         for (int i = 0; i < l.size(); i++) {
            for (int j = i + 1; j < l.size(); j++) {
               close += Math.hypot(l.get(i).x() - l.get(j).x(), l.get(i).z() - l.get(j).z()) < StreetLayout.LAMP_SPACE ? 1 : 0;
            }
         }
      }

      System.out.println("TownLampSpacingTest: " + lamps + " street lamps, " + close + " pairs nearer than " + StreetLayout.LAMP_SPACE);
      assertTrue(lamps > 0 && close == 0, close + " street lamp pairs nearer than 8 blocks of " + lamps);
   }
}
