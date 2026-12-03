/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 39th list's 1k.21 (the user's screenshots "settlement wall bridge failing to generate proeperly", 2026-11-14: in the
 * save a wall span's tower on the bank stood as a fragment, the span ending at it): the real river (Free TerraForged's)
 * may run wider than the plan's land shows; with it WIDE blocks wider here, every span's shore towers stand on the bank,
 * cut flat at the water (ChunkLayout.inRiver left them out; the river kept open, RiverWallTest).
 */
class SpanShoreTowerTest {
   static final int WIDE = 4;

   @Test
   void spanTowersStandWhereTheRiverIsWider() {
      int spans = 0;
      int cols = 0;
      int open = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.RIVER_BEND}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public boolean water(int x, int z) {
                     for (int dx = -WIDE; dx <= WIDE; dx += WIDE) {
                        for (int dz = -WIDE; dz <= WIDE; dz += WIDE) {
                           if (terrain.water(x + dx + 0.5, z + dz + 0.5)) {
                              return true;
                           }
                        }
                     }

                     return false;
                  }

                  public boolean river(int x, int z) { return this.water(x, z); }

                  public int ground(int x, int z) {
                     int h = (int)Math.round(terrain.height(x + 0.5, z + 0.5));
                     return this.water(x, z) && !terrain.water(x + 0.5, z + 0.5) ? h - 6 : h;
                  }
               };
               for (WallLayout.Span s : build.walls.spans) {
                  spans++;
                  for (double[] e : new double[][]{{s.ax(), s.az()}, {s.bx(), s.bz()}}) {
                     WallLayout.Tower t = null;
                     for (WallLayout.Tower w : build.walls.towers) {
                        t = Math.hypot(w.x() - e[0], w.z() - e[1]) <= 1.0 ? w : t;
                     }

                     if (t == null) {
                        continue;
                     }

                     Set<Long> high = new HashSet<>();
                     int r = (int)Math.ceil(t.radius());
                     for (int cx = Math.floorDiv((int)t.x() - r, 16); cx <= Math.floorDiv((int)t.x() + r, 16); cx++) {
                        for (int cz = Math.floorDiv((int)t.z() - r, 16); cz <= Math.floorDiv((int)t.z() + r, 16); cz++) {
                           ChunkWork w = build.chunk(cx, cz, real);
                           for (ChunkWork.Block k : w.blocks) {
                              if (k.y() >= s.water() + 4) {
                                 high.add((long)k.x() << 32 ^ (k.z() & 0xffffffffL));
                              }
                           }

                           for (ChunkWork.Column k : w.columns) {
                              if (k.y() >= s.water() + 4) {
                                 high.add((long)k.x() << 32 ^ (k.z() & 0xffffffffL));
                              }
                           }
                        }
                     }

                     int here = 0;
                     int miss = 0;
                     for (int x = (int)Math.floor(t.x() - t.radius()); x <= t.x() + t.radius(); x++) {
                        for (int z = (int)Math.floor(t.z() - t.radius()); z <= t.z() + t.radius(); z++) {
                           if (Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) > t.radius() - 0.5 || real.river(x, z)) {
                              continue;
                           }

                           here++;
                           miss += high.contains((long)x << 32 ^ (z & 0xffffffffL)) ? 0 : 1;
                        }
                     }

                     cols += here;
                     open += miss;
                     if (miss > 0) {
                        System.out.println("SpanShoreTowerTest " + tier + " " + kind + " " + seed + " tower " + Math.round(t.x()) + "," + Math.round(t.z()) + " r " + t.radius() + ": " + miss + " of " + here + " columns unbuilt, water " + s.water());
                     }
                  }
               }
            }
         }
      }

      System.out.println("SpanShoreTowerTest: " + spans + " spans, " + open + " of " + cols + " dry shore-tower columns unbuilt");
      assertTrue(spans > 0, "no span");
      assertTrue(open == 0, open + " of " + cols + " dry shore-tower columns unbuilt");
   }
}
