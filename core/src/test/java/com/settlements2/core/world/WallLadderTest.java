/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.25 (the user's screenshot of 2026-11-14, 21:13: "when wall segments go more than 2 blocks higher
 * than the surrounding wall segments, add a ladders there"): on walled towns on a hilltop, in a mountain valley and on a ridge, wherever the walk beside a column of
 * the walk stands three or more blocks higher, a ladder climbs from it.
 */
class WallLadderTest {
   @Test
   void aLadderWhereTheWalkStepsThreeOrMore() {
      int steps = 0, laddered = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.MOUNTAIN_VALLEY,
         SyntheticTerrain.Kind.RIDGE_SPUR}) {
         SyntheticTerrain terrain = new SyntheticTerrain(kind, 2, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 2);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         // The walk's top (WALKWAY) per column and the ladders, in the chunks the walls cross.
         Set<Long> chunks = new HashSet<>();
         for (WallLayout.Piece p : build.walls.pieces) {
            if (p.kind() == WallLayout.Kind.STONE) {
               chunks.add(key(Math.floorDiv((int)Math.floor(p.ax()), 16), Math.floorDiv((int)Math.floor(p.az()), 16)));
               chunks.add(key(Math.floorDiv((int)Math.floor(p.bx()), 16), Math.floorDiv((int)Math.floor(p.bz()), 16)));
            }
         }

         Map<Long, Integer> walk = new HashMap<>();
         Set<Long> ladders = new HashSet<>();
         for (long k : chunks) {
            ChunkWork work = build.chunk((int)(k >> 32), (int)k, real);
            for (ChunkWork.Block b : work.blocks) {
               if (b.material() == Material.WALKWAY) {
                  walk.merge(key(b.x(), b.z()), b.y(), Math::max);
               } else if (b.material() == Material.LADDER) {
                  ladders.add(key3(b.x(), b.y(), b.z()));
               }
            }
         }

         for (var e : walk.entrySet()) {
            int x = (int)(e.getKey() >> 32);
            int z = (int)(long)e.getKey();
            int y = e.getValue();
            boolean high = false;
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               Integer o = walk.get(key(x + n[0], z + n[1]));
               high |= o != null && o - y > 2;
            }

            if (high) {
               steps++;
               laddered += ladders.contains(key3(x, y + 1, z)) ? 1 : 0;
            }
         }
      }

      System.out.println("WallLadderTest: " + steps + " walk columns under a step of three or more, " + laddered + " with a ladder");
      assertTrue(steps == 0 || laddered >= steps * 0.9, laddered + " of " + steps + " steps of three or more with a ladder");
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private static long key3(int x, int y, int z) {
      return (((long)x & 0x3ffffff) << 38) ^ (((long)y & 0xfff) << 26) ^ ((long)z & 0x3ffffff);
   }
}
