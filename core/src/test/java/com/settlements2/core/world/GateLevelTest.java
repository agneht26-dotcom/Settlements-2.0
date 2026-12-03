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
 * The user's answers of 2026-10-15 (HANDOFF §3 item 0r): at a gate sunk into a slope "the stair ramp from it is starting
 * with 1 block and a stair making it not walkable": the ground was level with the gate's floor only 4 blocks out from the
 * wall's line, inside the gatehouse (which reaches 5.5), so the first step up stood where no stair is laid. Now the
 * ground just past the gatehouse, on both sides, is level with the gate's floor. Towns and cities on hills.
 */
class GateLevelTest {
   @Test
   void groundPastTheGatehouseIsLevelWithTheGate() {
      int sides = 0;
      int level = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 4, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (WallLayout.Gate g : build.walls.gates) {
               if (g.kind() != WallLayout.Kind.STONE) {
                  continue;
               }

               for (int s : new int[]{1, -1}) {
                  double x = g.x() - g.dz() * 6.5 * s;
                  double z = g.z() + g.dx() * 6.5 * s;
                  if (!build.ground.covers(x, z) || build.ground.kind(x, z) == GroundPlan.WATER) {
                     continue;
                  }

                  sides++;
                  level += Math.abs(Math.round(build.ground.target(x, z)) - g.floor()) <= 0 ? 1 : 0;
               }
            }
         }
      }

      System.out.println("GateLevelTest: " + sides + " gate sides, " + level + " level with the gate's floor 6.5 out");
      assertTrue(sides >= 20, sides + " gate sides");
      assertTrue(level >= sides * 0.9, level + " of " + sides + " level");
   }
}
