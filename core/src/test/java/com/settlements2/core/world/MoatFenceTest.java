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
 * The user's screenshot, 2026-10-14 17:25 (asked, "moat fence gaps"): on a slanting stretch of a moat its fence's posts
 * met only at their corners, gaps a villager slips through. Every post of a moat's fence meets another side to side.
 */
class MoatFenceTest {
   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   @Test
   void moatFencesAreUnbroken() {
      int moats = 0;
      int posts = 0;
      int corners = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            if (!build.walls.moat) {
               continue;
            }

            moats++;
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
            Set<Long> fence = new HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (k.material() == Material.TIMBER_RAIL) {
                        fence.add(key(k.x(), k.y(), k.z()));
                     }
                  }
               }
            }

            for (long f : fence) {
               int x = (int)(f >> 40);
               int y = (int)((f >> 20) & 0xFFFFF);
               int z = (int)(f & 0xFFFFF);
               if (z >= 0x80000) {
                  z -= 0x100000;
               }

               boolean side = false;
               boolean corner = false;
               for (int dy = -1; dy <= 1; dy++) {
                  for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     side |= fence.contains(key(x + n[0], y + dy, z + n[1]));
                  }

                  for (int[] n : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                     corner |= fence.contains(key(x + n[0], y + dy, z + n[1]));
                  }
               }

               posts++;
               if (corner && !side) {
                  corners++;
                  if (where.length() < 600) {
                     where.append(" ").append(x).append(",").append(y).append(",").append(z);
                  }
               }
            }
         }
      }

      System.out.println("MoatFenceTest: " + moats + " moats, " + posts + " fence posts, " + corners + " meeting another only at a corner" + where);
      assertTrue(moats >= 2, moats + " moats");
      // (A few where the fence ends at a street or a gate's way, which stay open.)
      assertTrue(corners <= posts / 100, corners + " of " + posts + " fence posts meeting another only at a corner:" + where);
   }
}
