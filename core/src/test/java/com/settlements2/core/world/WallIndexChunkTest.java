/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The performance pass's "Wall lookup index" (the user's pick, 2026-11-25), whole chunks: the river cities and capitals of
 * WallSpanTest, every chunk round their river spans built with the index and without it, block for block the same.
 */
class WallIndexChunkTest {
   @Test
   void sameChunksWithAndWithoutTheIndex() {
      int chunksSeen = 0;
      int blocksSeen = 0;
      StringBuilder diff = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Set<Long> chunks = new HashSet<>();
            for (WallLayout.Span s : build.walls.spans) {
               double len = Math.hypot(s.bx() - s.ax(), s.bz() - s.az());
               for (double t = -12.0; t <= len + 13.0; t += 4.0) {
                  int x = (int)Math.floor(s.ax() + (s.bx() - s.ax()) / len * t);
                  int z = (int)Math.floor(s.az() + (s.bz() - s.az()) / len * t);
                  for (int dx = -1; dx <= 1; dx++) {
                     for (int dz = -1; dz <= 1; dz++) {
                        chunks.add(((long)(Math.floorDiv(x, 16) + dx) << 32) ^ ((Math.floorDiv(z, 16) + dz) & 0xffffffffL));
                     }
                  }
               }
            }

            for (long c : chunks) {
               int cx = (int)(c >> 32);
               int cz = (int)c;
               List<String> on = list(build.chunk(cx, cz, real));
               ChunkLayout.WALL_INDEX.set(false);
               List<String> off;
               try {
                  off = list(build.chunk(cx, cz, real));
               } finally {
                  ChunkLayout.WALL_INDEX.set(true);
               }

               chunksSeen++;
               blocksSeen += off.size();
               if (!on.equals(off) && diff.length() < 2000) {
                  Set<String> a = new HashSet<>(on);
                  Set<String> b = new HashSet<>(off);
                  List<String> onlyOn = new ArrayList<>();
                  List<String> onlyOff = new ArrayList<>();
                  for (String k : a) if (!b.contains(k)) onlyOn.add(k);
                  for (String k : b) if (!a.contains(k)) onlyOff.add(k);
                  diff.append(" ").append(tier).append(" ").append(seed).append(" chunk ").append(cx).append(",").append(cz)
                     .append(" on ").append(on.size()).append(" off ").append(off.size())
                     .append(" onlyOn ").append(onlyOn.subList(0, Math.min(4, onlyOn.size())))
                     .append(" onlyOff ").append(onlyOff.subList(0, Math.min(4, onlyOff.size())));
               }
            }
         }
      }

      System.out.println("WallIndexChunkTest: " + chunksSeen + " chunks, " + blocksSeen + " blocks;" + diff);
      assertTrue(chunksSeen > 100, chunksSeen + " chunks");
      assertEquals("", diff.toString());
   }

   private static List<String> list(ChunkWork work) {
      List<String> out = new ArrayList<>();
      for (ChunkWork.Block k : work.blocks) {
         out.add(k.x() + "," + k.y() + "," + k.z() + "=" + k.material() + "/" + k.toString().hashCode());
      }

      return out;
   }
}
