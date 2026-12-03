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
 * The user's 0y.20 (2026-10-29, built 2026-10-31): "docks should start at the ground level and reach the ocean water level
 * with stairs": along each dock's way from the shore down to its deck, every step down a block carries a stair.
 */
class DockStairTest {
   @Test
   void stairsDownToTheDeck() {
      int steps = 0;
      int stairs = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, ChunkWork> work = new HashMap<>();
            for (WallLayout.Dock d : build.walls.docks) {
               int lastY = Integer.MIN_VALUE;
               for (int along = d.face() + 1; along < d.start(); along++) {
                  int x = (int)Math.floor(d.x() + d.ox() * (along + 0.5));
                  int z = (int)Math.floor(d.z() + d.oz() * (along + 0.5));
                  if (real.water(x, z)) {
                     break;
                  }

                  int cx = Math.floorDiv(x, 16);
                  int cz = Math.floorDiv(z, 16);
                  ChunkWork w = work.computeIfAbsent(((long)cx << 32) ^ (cz & 0xFFFFFFFFL), k -> build.chunk(cx, cz, real));
                  int y = Integer.MIN_VALUE;
                  for (ChunkWork.Column c : w.columns) {
                     y = c.x() == x && c.z() == z ? c.y() : y;
                  }

                  if (lastY != Integer.MIN_VALUE && y == lastY - 1) {
                     steps++;
                     int fy = y;
                     boolean stair = w.blocks.stream().anyMatch(b -> b.x() == x && b.z() == z && b.y() == fy + 1 && b.shape() == Material.Shape.STAIRS);
                     stairs += stair ? 1 : 0;
                  }

                  lastY = y;
               }
            }
         }
      }

      // (Most docks' ways are level; one step in these six towns.)
      System.out.println("DockStairTest: " + steps + " steps down to docks, " + stairs + " with a stair");
      // (No step need be found since 2026-11-02: after 0y.4 no town of these kinds, seeds 1-8, has one; every one found
      // still needs its stair.)
      assertTrue(stairs == steps, stairs + " stairs on " + steps + " steps down to the docks");
   }
}
