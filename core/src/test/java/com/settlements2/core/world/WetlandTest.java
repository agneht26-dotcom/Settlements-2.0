/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The user's twenty-first list, item 31 (2026-10-15: "setltlements in swamps have water flwing throught the
 * settlements"; a capital over a shallow wetland, 12023 171 7527): ponds the plan did not see, under a town's levelled
 * ground, are filled wherever they lie, the strips between lots and streets too (left, their water flooded the
 * streets round them). A plains town with a pond block two deep about one block in eleven.
 */
class WetlandTest {
   static boolean pond(int x, int z) {
      return Math.floorMod(x * 7 + z * 13, 11) == 0;
   }

   @Test
   void pondsUnderTheTownAreFilled() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) {
            int h = (int)Math.round(terrain.height(x + 0.5, z + 0.5));
            return pond(x, z) && !terrain.water(x + 0.5, z + 0.5) ? h - 2 : h;
         }

         public boolean water(int x, int z) {
            return pond(x, z) || terrain.water(x + 0.5, z + 0.5);
         }
      };

      int[] b = build.bounds();
      int ponds = 0;
      int filled = 0;
      int between = 0;
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            Map<Long, ChunkWork.Column> columns = new HashMap<>();
            for (ChunkWork.Column c : work.columns) {
               columns.put(GateStepTest.key(c.x(), 0, c.z()), c);
            }

            for (int x = cx * 16; x < cx * 16 + 16; x++) {
               for (int z = cz * 16; z < cz * 16 + 16; z++) {
                  double px = x + 0.5;
                  double pz = z + 0.5;
                  if (!pond(x, z) || terrain.water(px, pz) || !build.ground.covers(px, pz) || build.ground.weight(px, pz) < 0.99) {
                     continue;
                  }

                  byte kind = build.ground.kind(px, pz);
                  if (kind != GroundPlan.STREET && kind != GroundPlan.LOT) {
                     continue;
                  }

                  ChunkWork.Column c = columns.get(GateStepTest.key(x, 0, z));
                  ponds++;
                  filled += c != null && c.fill() ? 1 : 0;
                  between += c != null && c.fill() && c.top() == Material.NATURAL ? 1 : 0;
               }
            }
         }
      }

      System.out.println("WetlandTest: " + ponds + " pond blocks under the town, " + filled + " filled (" + between + " between lots and streets)");
      assertTrue(ponds > 1000, ponds + " pond blocks");
      assertTrue(filled == ponds, filled + " of " + ponds + " pond blocks filled");
      // (Before the fix the blocks between were left: their water flooded the streets.)
      assertTrue(between >= 20, between + " pond blocks between lots and streets filled");
   }
}
