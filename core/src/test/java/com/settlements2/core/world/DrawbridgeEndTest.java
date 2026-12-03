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
 * The user's 0w.19 and 0w.21 (LIST-25, 2026-10-18): "moat settlements drawbridge ramp generating with 2 blocks hight
 * leading to not walkable by mobs", "ramps not connecting properly to the moat settlement drabridges". Off each end of
 * a moat town's drawbridge deck the ground (or what stands on it) is at most a block off the deck.
 */
class DrawbridgeEndTest {
   @Test
   void drawbridgesMeetTheGround() {
      int ends = 0;
      int steps = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed : new int[]{3, 4, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land(), true);
               if (!build.walls.moat) {
                  continue;
               }

               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               Map<Long, Integer> deck = new HashMap<>();
               Set<Long> wet = new HashSet<>();
               Map<Long, Integer> top = new HashMap<>();
               int[] b = build.bounds();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Column c : work.columns) {
                        top.merge(key(c.x(), c.z()), c.y(), Math::max);
                     }

                     for (ChunkWork.Block k : work.blocks) {
                        long p = key(k.x(), k.z());
                        if (k.material() == Material.WATER) {
                           wet.add(p);
                        } else if (k.material() == Material.DOCK) {
                           deck.put(p, k.y());
                        }
                     }

                     for (ChunkWork.Block k : work.blocks) {
                        // (What one walks on: solid blocks, not rails, lanterns or anything over head height.)
                        Material m = k.material();
                        if (m != Material.WATER && m != Material.TIMBER_RAIL && m != Material.LANTERN && m != Material.AIR) {
                           top.merge(key(k.x(), k.z()), k.y(), (a, n) -> n > a && n <= a + 2 ? n : a);
                        }
                     }
                  }
               }

               for (Map.Entry<Long, Integer> e : deck.entrySet()) {
                  if (!wet.contains(e.getKey())) {
                     continue;
                  }

                  int x = (int)(e.getKey() >> 32);
                  int z = e.getKey().intValue();
                  for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     long n = key(x + d[0], z + d[1]);
                     if (deck.containsKey(n) || wet.contains(n) || !top.containsKey(n)) {
                        continue;
                     }

                     ends++;
                     int diff = top.get(n) - e.getValue();
                     if (Math.abs(diff) > 1) {
                        steps++;
                        if (where.length() < 600) {
                           where.append(" ").append(tier).append(" ").append(kind).append(" ").append(seed).append(" ").append(x + d[0]).append(",")
                              .append(z + d[1]).append(" ").append(diff > 0 ? "+" : "").append(diff);
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("DrawbridgeEndTest: " + steps + " of " + ends + " deck ends a step of 2 or more:" + where);
      assertTrue(ends >= 20, ends + " deck ends");
      assertTrue(steps == 0, steps + " of " + ends + " deck ends with a step of 2 or more:" + where);
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
