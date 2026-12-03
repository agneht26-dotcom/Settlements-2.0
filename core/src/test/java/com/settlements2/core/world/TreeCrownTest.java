/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * Wild trees' crowns off the streets and lots (the smoke run of 2026-11-14: 461 columns of a market town's streets and
 * lots under the crowns of trees from just off its edge): GroundPlan.builtWithin finds every street and lot block within
 * the reach, so a tree it lets stand (Decoration.CROWN_REACH) has none under its crown.
 */
class TreeCrownTest {
   @Test
   void noStreetOrLotUnderALetTreesCrown() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.LAKESIDE, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.MARKET_TOWN, 3);
      GroundPlan g = BuildPlan.of(settled.blocks(), settled.land()).ground;
      int[] b = g.bounds();
      int r = 5;
      int let = 0;
      int felled = 0;
      int ring = 0;
      for (int x = b[0]; x <= b[2]; x += 3) {
         for (int z = b[1]; z <= b[3]; z += 3) {
            boolean built = g.kind(x, z) != GroundPlan.NATURAL && g.kind(x, z) != GroundPlan.FARM;
            boolean near = g.builtWithin(x, z, r);
            assertTrue(!built || near, "on the town's own ground at " + x + " " + z);
            if (near) {
               felled++;
               ring += built ? 0 : 1;
               continue;
            }

            let++;
            for (int dx = -r; dx <= r; dx++) {
               for (int dz = -r; dz <= r; dz++) {
                  if (dx * dx + dz * dz <= r * r) {
                     byte k = g.kind(x + dx, z + dz);
                     assertTrue(k == GroundPlan.NATURAL || k == GroundPlan.FARM, "a tree let stand at " + x + " " + z + " over the town's ground at " + (x + dx) + " " + (z + dz));
                  }
               }
            }
         }
      }

      System.out.println("TreeCrownTest: " + let + " spots a tree may stand, " + felled + " not (" + ring + " of them in the ring round the town's ground)");
      assertTrue(let > 0 && ring > 0, "both kinds of spot");
   }
}
