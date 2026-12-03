/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The performance pass's "Wall lookup index" (the user's pick, 2026-11-25): ChunkLayout.walled answers its far points from
 * the walls' grid (WallIndex) just as it did testing every piece. Walled towns, cities and capitals; chunks across each,
 * points up to seven chunks round them (the far ones past the near window), with and without a tower of their own.
 */
class WallIndexTest {
   private static final RealGround GROUND = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 63;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   @Test
   void sameAnswersAsEveryPiece() {
      int[] left = new int[1];
      this.compare(null, left);
   }

   /** The same with a river running north-south through each town's middle: its towers over the river left out. */
   @Test
   void sameAnswersWithTowersInARiver() {
      int[] left = new int[1];
      this.compare(new double[1], left);
      System.out.println("WallIndexTest: " + left[0] + " chunks with towers left out over the river");
      assertTrue(left[0] > 0, "chunks with towers left out over the river");
   }

   /** river: null for dry land, else a one-element holder for the river's x (set per town). */
   private void compare(double[] river, int[] left) {
      int points = 0;
      int far = 0;
      int walledFar = 0;
      long fast = 0L;
      long slow = 0L;
      for (String tier : new String[]{"town", "city", "capital"}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            WallLayout walls = build.walls;
            if (walls.pieces.isEmpty()) {
               continue;
            }

            double x0 = Double.MAX_VALUE;
            double z0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE;
            double z1 = -Double.MAX_VALUE;
            for (WallLayout.Piece p : walls.pieces) {
               x0 = Math.min(x0, Math.min(p.ax(), p.bx()));
               z0 = Math.min(z0, Math.min(p.az(), p.bz()));
               x1 = Math.max(x1, Math.max(p.ax(), p.bx()));
               z1 = Math.max(z1, Math.max(p.az(), p.bz()));
            }

            RealGround ground = GROUND;
            if (river != null) {
               double rx = (x0 + x1) / 2.0;
               ground = new RealGround() {
                  @Override
                  public int ground(int x, int z) {
                     return 63;
                  }

                  @Override
                  public boolean water(int x, int z) {
                     return this.river(x, z);
                  }

                  @Override
                  public boolean river(int x, int z) {
                     return Math.abs(x + 0.5 - rx) <= 4.0;
                  }
               };
            }

            Random random = new Random(seed * 31L + tier.hashCode());
            for (int cx = Math.floorDiv((int)x0 - 48, 16); cx <= Math.floorDiv((int)x1 + 48, 16); cx += 3) {
               for (int cz = Math.floorDiv((int)z0 - 48, 16); cz <= Math.floorDiv((int)z1 + 48, 16); cz += 3) {
                  ChunkLayout on = new ChunkLayout(build, cx, cz, ground);
                  ChunkLayout off = new ChunkLayout(build, cx, cz, ground);
                  for (int k = 0; k < 120; k++) {
                     double px = Math.floor(cx * 16 - 112 + random.nextDouble() * 240) + 0.5;
                     double pz = Math.floor(cz * 16 - 112 + random.nextDouble() * 240) + 0.5;
                     WallLayout.Tower own = k % 4 == 0 && !walls.towers.isEmpty() ? walls.towers.get(random.nextInt(walls.towers.size())) : null;
                     long t0 = System.nanoTime();
                     boolean a = on.walled(px, pz, own);
                     long t1 = System.nanoTime();
                     ChunkLayout.WALL_INDEX.set(false);
                     boolean b;
                     try {
                        b = off.walled(px, pz, own);
                     } finally {
                        ChunkLayout.WALL_INDEX.set(true);
                     }

                     long t2 = System.nanoTime();
                     assertEquals(b, a, tier + " " + seed + " chunk " + cx + "," + cz + " at " + px + "," + pz);
                     points++;
                     boolean isFar = px < cx * 16 - 44 || px > cx * 16 + 60 || pz < cz * 16 - 44 || pz > cz * 16 + 60;
                     if (isFar) {
                        far++;
                        walledFar += a ? 1 : 0;
                        fast += t1 - t0;
                        slow += t2 - t1;
                     }
                  }

                  left[0] += on.riverTowers.isEmpty() ? 0 : 1;
               }
            }
         }
      }

      System.out.println("WallIndexTest: " + points + " points, " + far + " far (" + walledFar + " under a wall, tower or moat); far points "
         + slow / Math.max(1, far) + " ns each testing every piece, " + fast / Math.max(1, far) + " ns from the grid");
      assertTrue(far > 1000, "far points: " + far);
      assertTrue(walledFar > 50, "far points under the walls: " + walledFar);
   }
}
