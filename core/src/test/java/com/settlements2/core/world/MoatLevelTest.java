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

/** User, 2026-10-14: "moat water should be same height, while still being 2 blocks under ground level and 8 blocks in width". */
class MoatLevelTest {
   @Test
   void aMoatsWaterIsOneLevelUnderTheGround() {
      int moats = 0;
      for (long seed = 1; seed <= 4; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         if (!build.walls.moat) {
            continue;
         }

         RealGround real = new RealGround() {
            @Override
            public int ground(int x, int z) {
               return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
            }

            @Override
            public boolean water(int x, int z) {
               return terrain.water(x + 0.5, z + 0.5);
            }
         };
         moats++;
         int[] b = build.bounds();
         int lo = Integer.MAX_VALUE;
         int hi = Integer.MIN_VALUE;
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               Map<Long, ChunkWork.Column> columns = new HashMap<>();
               for (ChunkWork.Column c : work.columns) {
                  columns.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c);
               }

               // The top block of the water over each moat column (on its gravel bed).
               Map<Long, Integer> surface = new HashMap<>();
               for (ChunkWork.Block k : work.blocks) {
                  ChunkWork.Column c = columns.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                  if (k.material() == Material.WATER && c != null && c.top() == Material.GRAVEL) {
                     surface.merge(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y(), Math::max);
                  }
               }

               for (int y : surface.values()) {
                  lo = Math.min(lo, y);
                  hi = Math.max(hi, y);
               }
            }
         }

         assertTrue(lo <= hi, "seed " + seed + ": a moat with no water");
         assertTrue(hi == lo, "seed " + seed + ": the moat's water stands from " + lo + " to " + hi);
         assertTrue(hi == build.walls.moatLevel, "seed " + seed + ": the water at " + hi + ", the moat's level " + build.walls.moatLevel);
      }

      assertTrue(moats >= 1, "no city with a moat to look at");
   }
}
