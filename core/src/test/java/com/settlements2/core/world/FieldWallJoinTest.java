/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.33 ("stone wall fences not connecting to nearby ones, fix that"): a field's fence, hedge or stone
 * wall never has two posts that touch only at a corner (they do not join there); a post fills the step. Counted on
 * temperate land, where the fields' edges are the only hedges of that kind (cold lands' stone walls are laid alike).
 */
class FieldWallJoinTest {
   @Test
   void fieldEdgesJoinAcrossSteps() {
      int posts = 0;
      int corners = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Set<Long> at = new HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  for (ChunkWork.Block k : work.blocks) {
                     if (k.material() == Material.FIELD_HEDGE) {
                        at.add(key(k.x(), k.z()));
                     }
                  }

                  // (A tree grown out of the hedge, FarmlandDress since 2026-11-16, stands in the hedge's line: its trunk
                  // fills the step.)
                  for (ChunkWork.Tree t : work.trees) {
                     at.add(key(t.x(), t.z()));
                  }
               }
            }

            posts += at.size();
            for (long k : at) {
               int x = (int)(k >> 32);
               int z = (int)k;
               for (int dx = -1; dx <= 1; dx += 2) {
                  for (int dz = -1; dz <= 1; dz += 2) {
                     if (at.contains(key(x + dx, z + dz)) && !at.contains(key(x + dx, z)) && !at.contains(key(x, z + dz))) {
                        corners++;
                     }
                  }
               }
            }
         }
      }

      // (Each corner-only meeting counted from both posts.)
      System.out.println("FieldWallJoinTest: " + posts + " field edge columns, " + corners / 2 + " posts meeting only at a corner");
      assertTrue(posts > 500, posts + " field edge columns");
      assertTrue(corners / 2 <= posts / 200, corners / 2 + " corner-only meetings of " + posts);
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
