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
 * The user's 0w.22 (LIST-25, 2026-10-18): "floating fences around moats". On plains and hills, every post of a moat
 * town's moat fence stands on something: the ground, or a block under it.
 */
class MoatFloatTest {
   @Test
   void moatFencesStandOnSomething() {
      int posts = 0;
      int floating = 0;
      StringBuilder where = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land(), true);
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Set<Long> solid = new HashSet<>();
            Set<Long> rails = new HashSet<>();
            Map<Long, Integer> ground = new HashMap<>();
            Set<Long> wet = new HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  Set<Long> gravel = new HashSet<>();
                  for (ChunkWork.Column c : work.columns) {
                     ground.put(col(c.x(), c.z()), c.y());
                     if (c.top() == Material.GRAVEL) {
                        gravel.add(col(c.x(), c.z()));
                     }
                  }

                  for (ChunkWork.Block k : work.blocks) {
                     (k.material() == Material.TIMBER_RAIL ? rails : solid).add(key(k.x(), k.y(), k.z()));
                     if (k.material() == Material.WATER && gravel.contains(col(k.x(), k.z()))) {
                        wet.add(col(k.x(), k.z()));
                     }
                  }
               }
            }

            for (long r : rails) {
               int x = (int)(r >> 40);
               int y = (int)((r >> 20) & 0xFFFFF);
               int z = (int)(r & 0xFFFFF);
               z = z >= 0x80000 ? z - 0x100000 : z;
               // (The moat's fence only: rails within two blocks of its water over its gravel bed, not a balcony's or a bridge's further off.)
               boolean byMoat = false;
               for (int dx = -2; dx <= 2; dx++) {
                  for (int dz = -2; dz <= 2; dz++) {
                     byMoat |= wet.contains(col(x + dx, z + dz));
                  }
               }

               if (!byMoat) {
                  continue;
               }

               Integer g = ground.get(col(x, z));
               int under = g != null ? g : real.ground(x, z);
               boolean held = under >= y - 1 || solid.contains(key(x, y - 1, z)) || rails.contains(key(x, y - 1, z));
               posts++;
               if (!held) {
                  floating++;
                  if (where.length() < 300) {
                     where.append(' ').append(x).append(',').append(y).append(',').append(z).append(" (ground ").append(under).append(", ").append(kind).append(' ').append(seed).append(')');
                  }
               }
            }
         }
      }

      System.out.println("MoatFloatTest: " + floating + " of " + posts + " moat fence blocks over nothing:" + where);
      assertTrue(posts > 100, posts + " fence blocks");
      assertTrue(floating == 0, floating + " floating:" + where);
   }

   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   private static long col(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
