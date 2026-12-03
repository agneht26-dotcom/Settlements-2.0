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
 * The user's screenshot, 2026-10-14 15:12: inside a tower, a walk's door two blocks over the floor, out of reach. Right
 * inside every door of a tower there is something to stand on at the door's own floor (a floor, or the top of steps).
 */
class TowerStepTest {
   static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   @Test
   void everyTowerDoorCanBeReachedFromInside() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int doors = 0;
      int raised = 0;
      StringBuilder bad = new StringBuilder();
      // (Mountain valleys too: doors three and more over a floor, user, 2026-10-14 16:00.)
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY})
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            Set<Long> chunks = new HashSet<>();
            for (WallLayout.Tower t : build.walls.towers) {
               for (int a = -1; a <= 1; a++) {
                  for (int b = -1; b <= 1; b++) {
                     int cx = Math.floorDiv((int)Math.floor(t.x()), 16) + a;
                     int cz = Math.floorDiv((int)Math.floor(t.z()), 16) + b;
                     if (chunks.add(((long)cx << 32) ^ (cz & 0xffffffffL))) {
                        for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                           at.put(key(k.x(), k.y(), k.z()), k);
                        }
                     }
                  }
               }
            }

            for (ChunkWork.Block k : at.values()) {
               if (k.material() != Material.DOOR_LOWER) {
                  continue;
               }

               int f = k.facing() & 3;
               int ix = k.x() - dirs[f][0];
               int iz = k.z() - dirs[f][1];
               for (WallLayout.Tower t : build.walls.towers) {
                  if (t.radius() < 2.5 || Math.hypot(ix + 0.5 - t.x(), iz + 0.5 - t.z()) >= t.radius() - 1.0) {
                     continue;
                  }

                  doors++;
                  ChunkWork.Block under = at.get(key(ix, k.y() - 1, iz));
                  if (under == null) {
                     bad.append("\n  ").append(tier).append("/").append(seed).append(": nothing to stand on inside the door at ").append(k.x()).append(" ")
                        .append(k.y()).append(" ").append(k.z());
                  } else if (under.shape() == Material.Shape.STAIRS || under.material() == Material.LADDER) {
                     raised++;
                  }
               }
            }
         }
      }

      System.out.println("TowerStepTest: " + doors + " tower doors, " + raised + " reached by steps" + bad);
      assertTrue(doors >= 40, doors + " tower doors");
      assertTrue(bad.length() == 0, "tower doors out of reach:" + bad);
   }
}
