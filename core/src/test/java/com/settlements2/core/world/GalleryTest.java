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
 * Walls at a river (BR-12, the user's pick of 2026-10-17, after their screenshot of 2026-10-15 "wierd shaped bridge, walls
 * shouldnt make or turn into bridges"; before, their twelfth list's item 6 had a timber gallery carry the wall across):
 * where a wall meets a river the plan did not see, it stops at the banks, open over the water for boats, its last blocks
 * on each bank raised into a turret. River towns and cities, the water read as a river's.
 */
class GalleryTest {
   @Test
   void wallsStopAtRivers() {
      int crossing = 0;
      int open = 0;
      int turrets = 0;
      int banked = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 4}) {
            // Planned on plains; in the world a river the plan did not see (as Free TerraForged's are not) runs north to
            // south through the middle, 12 wide and 4 deep.
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)) - (Math.abs(x) < 6 ? 4 : 0); }
               public boolean water(int x, int z) { return Math.abs(x) < 6; }
               public boolean river(int x, int z) { return Math.abs(x) < 6; }
            };
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  }
               }
            }

            for (WallLayout.Piece p : build.walls.pieces) {
               // The middle of each piece over the river: nothing from the water up to its walk.
               int x = (int)Math.floor((p.ax() + p.bx()) / 2.0);
               int z = (int)Math.floor((p.az() + p.bz()) / 2.0);
               if (Math.abs(x) >= 4 || p.kind() != WallLayout.Kind.STONE) {
                  continue;
               }

               crossing++;
               boolean free = true;
               for (int k = real.ground(x, z) + 1; k <= p.top() + 2; k++) {
                  free &= at.get(GateStepTest.key(x, k, z)) == null;
               }

               open += free ? 1 : 0;
               // A turret on a bank: the wall's line where it leaves the water (x = 6 or -7), raised over the walk. (Only
               // where the piece reaches a bank and is stone to its top: a timber-topped wall, a later kind, has no stone
               // turret, and a piece lying wholly over the water between two towers leaves the turrets to its neighbours.)
               if (p.timber() > 0 || Math.abs(p.ax()) < 6.0 && Math.abs(p.bx()) < 6.0) {
                  continue;
               }

               banked++;
               double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
               boolean turret = false;
               for (double t = 0.0; t <= len && !turret; t += 0.5) {
                  int tx = (int)Math.floor(p.ax() + (p.bx() - p.ax()) * t / len);
                  int tz = (int)Math.floor(p.az() + (p.bz() - p.az()) * t / len);
                  if (tx >= 6 && tx <= 8 || tx <= -7 && tx >= -9) {
                     ChunkWork.Block high = at.get(GateStepTest.key(tx, p.top() + 3, tz));
                     turret |= high != null && high.material() == Material.WALL_DARK;
                  }
               }

               turrets += turret ? 1 : 0;
            }
         }
      }

      System.out.println("GalleryTest: " + crossing + " wall pieces over the river, " + open + " open over the water, " + turrets + " of " + banked
         + " stone pieces reaching a bank with a turret on it");
      assertTrue(crossing >= 4 && open == crossing, open + " of " + crossing + " pieces over the river open");
      assertTrue(banked >= 3 && turrets >= banked * 0.75, turrets + " of " + banked + " with a turret on a bank");
   }
}
