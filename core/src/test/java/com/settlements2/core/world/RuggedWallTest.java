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
 * The 39th list's 1k.24 (the user's screenshot "the walls shouldnt step like that, it shouldnt even make walls on such
 * rugged terrain", 2026-11-14: a town wall climbing a mountainside in steps of four to six): on rugged land, the same
 * towns' walls laid with the 1k.24 rules (WallLayout.RUGGED_ON: no wall over rugged ground, a cliff's parapet stepping a
 * block at most) off and on; on, far fewer tall steps (neighbouring parapet pieces two or more apart in height), most of
 * the wall kept.
 */
class RuggedWallTest {
   @Test
   void noTallWallStepsOnRuggedGround() {
      int[] steps = new int[2];
      double[] length = new double[2];
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP,
            SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.RIDGE_SPUR}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (int on = 0; on < 2; on++) {
                  WallLayout.RUGGED_ON.set(on == 1);
                  try {
                     WallLayout walls = WallLayout.of(build.plan, build.ground, terrain, null);
                     WallLayout.Piece last = null;
                     for (WallLayout.Piece p : walls.pieces) {
                        length[on] += Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
                        if (last != null && last.kind() == p.kind() && Math.hypot(last.bx() - p.ax(), last.bz() - p.az()) < 0.6
                           && p.half() == 1.0 && last.half() == 1.0 && Math.abs(last.top() - p.top()) >= 2) {
                           steps[on]++;
                        }

                        last = p;
                     }
                  } finally {
                     WallLayout.RUGGED_ON.remove();
                  }
               }
            }
         }
      }

      System.out.println("RuggedWallTest: tall parapet steps " + steps[0] + " -> " + steps[1] + ", wall length " + Math.round(length[0]) + " -> "
         + Math.round(length[1]));
      assertTrue(steps[1] <= steps[0] / 2, "tall steps " + steps[0] + " -> " + steps[1]);
      assertTrue(length[1] >= length[0] * 0.8, "wall length " + length[0] + " -> " + length[1]);
   }
}
