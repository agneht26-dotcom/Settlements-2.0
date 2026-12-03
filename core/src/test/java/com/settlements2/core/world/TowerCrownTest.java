/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.20 (the user: "missing blocks on some of the wall gate towers"; in their save the holes are the crenel gaps of a
 * roofed tower's parapet, closed in under the roof's eaves, sky through them): the two courses of a roofed tower's parapet
 * (the ring on its corbels, over its top floor) are a whole ring; the crenels are left to the towers with no roof over them.
 * Towers of capitals and cities on plains, hills and a slope.
 */
class TowerCrownTest {
   @Test
   void roofedTowersHaveASolidParapetUnderTheirRoofs() {
      int[] before = this.measure(false);
      int[] after = this.measure(true);
      System.out.println("TowerCrownTest: " + after[0] + " roofed towers, " + after[1] + " parapet blocks; missing " + before[2] + " before, " + after[2] + " now");
      assertTrue(after[0] > 5, after[0] + " roofed towers");
      assertTrue(before[2] > 0, "the check finds nothing without the fix");
      assertTrue(after[2] == 0, after[2] + " of " + after[1] + " parapet blocks under roofs missing");
   }

   /**
    * An open tower's crenels, walked round its ring in order: every merlon and every gap two blocks long, or three where
    * the ring's count leaves spare blocks. Towers of radius 2.5 to 8, their middles anywhere in a block. The sector rules
    * before (24 sectors of any radius; then sectors of the ring's length) left runs of one block and four.
    */
   @Test
   void openTowersHaveEvenCrenels() {
      int rings = 0;
      int[] bad = new int[3];
      for (int r2 = 5; r2 <= 16; r2++) {
         double r = r2 / 2.0;
         for (int fx = 0; fx < 8; fx++) {
            for (int fz = 0; fz < 8; fz++) {
               double tx = 100.0 + fx / 8.0;
               double tz = -40.0 + fz / 8.0;
               int[] ring = ChunkLayout.crownRing(tx, tz, r);
               int n = ring[3];
               int[][] at = new int[n][];
               for (int ax = 0; ax < ring[2]; ax++) {
                  for (int az = 0; az < ring[2]; az++) {
                     int k = ring[4 + ax * ring[2] + az];
                     if (k >= 0) {
                        at[k] = new int[]{ring[0] + ax, ring[1] + az};
                     }
                  }
               }

               rings++;
               int sectors = Math.max(8, 2 * (int)Math.round(Math.PI * (r + 0.5) / 2.0));
               for (int rule = 0; rule < 3; rule++) {
                  boolean[] merlon = new boolean[n];
                  for (int k = 0; k < n; k++) {
                     double a = Math.atan2(at[k][1] + 0.5 - tz, at[k][0] + 0.5 - tx) + Math.PI;
                     merlon[k] = rule == 2 ? ChunkLayout.crownRun(k, n) % 2 == 0
                        : (int)Math.floor(a / (2.0 * Math.PI) * (rule == 0 ? 24 : sectors)) % 2 == 0;
                  }

                  bad[rule] += uneven(merlon) ? 1 : 0;
               }
            }
         }
      }

      System.out.println("TowerCrownTest: " + rings + " open tower rings; uneven crenels with 24 sectors " + bad[0] + ", with the ring's sectors " + bad[1] + ", now " + bad[2]);
      assertTrue(bad[0] > 0 && bad[1] > 0, "the check finds nothing on the old rules");
      assertTrue(bad[2] == 0, bad[2] + " of " + rings + " rings with a merlon or gap of one block or four");
   }

   /** Whether a ring's runs, read round it, have one of a length other than two or three. */
   private static boolean uneven(boolean[] merlon) {
      int n = merlon.length;
      int start = 0;
      while (start < n && merlon[start] == merlon[(start + n - 1) % n]) {
         start++;
      }

      if (start == n) {
         return true;
      }

      int len = 0;
      for (int i = 0; i < n; i++) {
         int k = (start + i) % n;
         if (i > 0 && merlon[k] != merlon[(k + n - 1) % n]) {
            if (len < 2 || len > 3) {
               return true;
            }

            len = 0;
         }

         len++;
      }

      return len < 2 || len > 3;
   }

   /** Roofed towers, parapet blocks and gaps, with the fix on or off. */
   private int[] measure(boolean fix) {
      ChunkLayout.CROWN_FIX.set(fix);
      try {
         return this.count();
      } finally {
         ChunkLayout.CROWN_FIX.remove();
      }
   }

   private int[] count() {
      int roofed = 0;
      int ring = 0;
      int gaps = 0;
      for (Tier tier : new Tier[]{Tier.CAPITAL, Tier.CITY}) {
         for (int variant = 0; variant < 3; variant++) {
            for (int seed = 1; seed <= 2; seed++) {
               TerrainSource terrain = variant == 0 ? new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0)
                  : variant == 1 ? new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0) : GateTowerHeightTest.slope(0.12, seed);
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
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        if (k.material() != Material.AIR) {
                           at.add(GateStepTest.key(k.x(), k.y(), k.z()));
                        }
                     }
                  }
               }

               for (WallLayout.Tower t : build.walls.towers) {
                  if (t.kind() != WallLayout.Kind.STONE || !t.roof() || t.radius() < 2.5) {
                     continue;
                  }

                  // (A flat-topped tower has no roof course, its crenels stay.)
                  boolean cone = false;
                  for (int x = (int)Math.floor(t.x() - t.radius() - 2); x <= (int)Math.ceil(t.x() + t.radius() + 2) && !cone; x++) {
                     for (int z = (int)Math.floor(t.z() - t.radius() - 2); z <= (int)Math.ceil(t.z() + t.radius() + 2); z++) {
                        cone |= at.contains(GateStepTest.key(x, t.top() + 3, z)) && Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) > t.radius() + 0.5;
                     }
                  }

                  if (!cone) {
                     continue;
                  }

                  roofed++;
                  for (int x = (int)Math.floor(t.x() - t.radius() - 2); x <= (int)Math.ceil(t.x() + t.radius() + 2); x++) {
                     for (int z = (int)Math.floor(t.z() - t.radius() - 2); z <= (int)Math.ceil(t.z() + t.radius() + 2); z++) {
                        double d = Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
                        // (The corbel ring: a block of the top floor stands where the parapet's foot is.)
                        if (d <= t.radius() || d > t.radius() + 1.0 || !at.contains(GateStepTest.key(x, t.top(), z))) {
                           continue;
                        }

                        // (Where a wall's own walk runs into the ring, the wall's top and its merlons stand, not the tower's parapet.)
                        boolean wall = false;
                        for (WallLayout.Piece p : build.walls.pieces) {
                           wall |= Shapes.segment(x + 0.5, z + 0.5, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= p.half() + 0.5;
                        }

                        if (wall) {
                           continue;
                        }

                        for (int y = t.top() + 1; y <= t.top() + 2; y++) {
                           ring++;
                           if (!at.contains(GateStepTest.key(x, y, z))) {
                              gaps++;
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return new int[]{roofed, ring, gaps};
   }
}
