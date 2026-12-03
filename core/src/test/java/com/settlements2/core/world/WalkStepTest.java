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
 * User, 2026-10-14 (screenshots at 13555 169 7886 and 13586 166 7871): the wall walk "steps up whole blocks beside a
 * tower", with no stairs. Where two blocks of the walk side by side differ by one, the lower has a stair up (or is raised
 * level with it); by two, a block and a stair over it, its other neighbours a stair up to it; on hills and in mountain
 * valleys, towns and cities.
 */
class WalkStepTest {
   @Test
   void theWallWalkClimbsByStairs() {
      int steps = 0;
      int bare = 0;
      StringBuilder where = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               Set<Long> chunks = new HashSet<>();
               for (WallLayout.Piece p : build.walls.pieces) {
                  if (p.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
                  for (double t = 0.0; t <= len; t += 4.0) {
                     double x = p.ax() + (p.bx() - p.ax()) * t / Math.max(1e-9, len);
                     double z = p.az() + (p.bz() - p.az()) * t / Math.max(1e-9, len);
                     chunks.add(GateStepTest.col(Math.floorDiv((int)Math.floor(x), 16), Math.floorDiv((int)Math.floor(z), 16)));
                  }
               }

               Map<Long, ChunkWork.Block> at = new HashMap<>();
               Map<Long, Integer> walk = new HashMap<>();
               for (long k : chunks) {
                  int cx = (int)(k >> 32);
                  int cz = (int)k;
                  for (ChunkWork.Block b : build.chunk(cx, cz, real).blocks) {
                     at.put(GateStepTest.key(b.x(), b.y(), b.z()), b);
                     if (b.material() == Material.WALKWAY && b.shape() == Material.Shape.FULL && !inTower(build, b.x(), b.z())) {
                        walk.merge(GateStepTest.col(b.x(), b.z()), b.y(), Math::max);
                     }
                  }
               }

               for (Map.Entry<Long, Integer> e : walk.entrySet()) {
                  int x = (int)(e.getKey() >> 32);
                  int z = (int)(long)e.getKey();
                  int top = e.getValue();
                  for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     Integer high = walk.get(GateStepTest.col(x + n[0], z + n[1]));
                     if (high == null || high - top < 1 || high - top > 2) {
                        continue;
                     }

                     steps++;
                     ChunkWork.Block one = at.get(GateStepTest.key(x, top + 1, z));
                     ChunkWork.Block two = at.get(GateStepTest.key(x, top + 2, z));
                     // (A step of one: a stair, or the lower walk raised a block under a step of two beside it, level.)
                     boolean joined = high - top == 1 ? one != null && (one.shape() == Material.Shape.STAIRS || one.material() == Material.WALL && one.shape() == Material.Shape.FULL)
                        : one != null && one.shape() == Material.Shape.FULL && two != null && two.shape() == Material.Shape.STAIRS;
                     if (!joined) {
                        bare++;
                        if (where.length() < 1200) {
                           where.append(String.format("%n  %s %s/%d: %d up at %d %d %d", kind, tier, seed, high - top, x, top, z));
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("WalkStepTest: " + steps + " steps of the wall walk, " + bare + " without stairs" + where);
      assertTrue(steps >= 20, steps + " steps of the wall walk");
      assertTrue(bare <= steps / 50, bare + " of " + steps + " steps of the wall walk without stairs:" + where);
   }

   private static boolean inTower(BuildPlan build, int x, int z) {
      for (WallLayout.Tower t : build.walls.towers) {
         if (Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.radius() + 0.5) {
            return true;
         }
      }

      return false;
   }
}
