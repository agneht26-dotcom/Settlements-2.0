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
 * User, 2026-10-14: "some wall tower roof on high terrain generating inside he tower", and (asked, their pick) towers
 * standing like tall pillars where a wall climbs a mountain. Every stone tower stands over the wall pieces it is built
 * on, and not much more: TOWER_RISE over the highest of them (a gatehouse's a block more).
 */
class TowerHeightTest {
   @Test
   void towersStandJustOverTheirWalls() {
      int towers = 0;
      StringBuilder bad = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (WallLayout.Tower t : build.walls.towers) {
                  if (t.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  int high = Integer.MIN_VALUE;
                  for (WallLayout.Piece p : build.walls.pieces) {
                     if (Shapes.segment(t.x(), t.z(), new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= t.radius() + p.half() + 0.5) {
                        high = Math.max(high, p.top());
                     }
                  }

                  if (high == Integer.MIN_VALUE) {
                     continue;
                  }

                  towers++;
                  if (t.top() <= high || t.top() > high + WallLayout.TOWER_RISE + 2) {
                     bad.append(String.format("%n  %s %s/%d: the tower at %.0f, %.0f tops at %d, its walls at %d", kind, tier, seed, t.x(), t.z(), t.top(), high));
                  }
               }
            }
         }
      }

      System.out.println("TowerHeightTest: " + towers + " towers" + (bad.length() > 0 ? bad.toString().split("\n").length - 1 + " off" : ""));
      assertTrue(towers >= 40, towers + " towers");
      assertTrue(bad.length() == 0, "towers off their walls' height:" + (bad.length() > 2000 ? bad.substring(0, 2000) : bad));
   }
}
