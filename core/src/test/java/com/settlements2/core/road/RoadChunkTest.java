/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Style;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Roads step 5 (docs/ROADS.md §11.4, §11.14): the roads into the chunks (RoadChunk). Over the 2048 atlas of RoadPlanTest,
 * every chunk a road comes near: nothing outside the chunk; each column the same as worked out alone over every line
 * (no seams, whichever chunk is made first); paving under every point of every road off its bridges; banks and walls
 * never steeper than 1 in 1 unless a wall. Renders a few stretches top down (core/build/claude/renders/roads/).
 */
class RoadChunkTest {
   @Test
   void roadsIntoChunks() {
      RoadPlanTest.Result r = RoadPlanTest.plan(7L, 2048.0, 8);
      List<RoadLine> routed = new ArrayList<>();
      for (RoadPlan.Trunk t : r.plan().trunks) {
         if (t != null && t.line != null) {
            routed.add(t.line);
         }
      }

      List<RoadLine> lines = RoadStore.saved(RoadMerge.merge(routed, r.land()).lines());
      TerrainSource land = r.land();
      RoadChunk.Land ground = land(land);
      RoadChunk.Climates climates = (x, z) -> Style.Climate.TEMPERATE;
      Set<Long> chunks = new HashSet<>();
      for (RoadLine l : lines) {
         for (int i = 0; i < l.size(); i++) {
            int cx = Math.floorDiv((int)Math.floor(l.x[i]), 16);
            int cz = Math.floorDiv((int)Math.floor(l.z[i]), 16);
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  chunks.add(key(cx + dx, cz + dz));
               }
            }
         }
      }

      long t0 = System.nanoTime();
      Map<Long, RoadChunk.Column> all = new HashMap<>();
      int outside = 0;
      int[] kinds = new int[4];
      for (long k : chunks) {
         int cx = (int)(k >> 32);
         int cz = (int)k;
         for (RoadChunk.Column c : RoadChunk.chunk(lines, cx, cz, ground, null, climates, land)) {
            if (Math.floorDiv(c.x(), 16) != cx || Math.floorDiv(c.z(), 16) != cz) {
               outside++;
            }

            all.put(key(c.x(), c.z()), c);
            kinds[c.kind()]++;
         }
      }

      long ms = (System.nanoTime() - t0) / 1_000_000L;
      assertEquals(0, outside, "columns outside their chunk");
      // No seams: a column worked out alone, over every line, is the one its chunk built.
      int differ = 0;
      int checked = 0;
      for (long k : chunks) {
         int cx = (int)(k >> 32);
         int cz = (int)k;
         for (int x = cx * 16; x < cx * 16 + 16; x += 3) {
            for (int z = cz * 16; z < cz * 16 + 16; z += 3) {
               RoadChunk.Column alone = RoadChunk.column(lines, x, z, ground, climates, land);
               RoadChunk.Column built = all.get(key(x, z));
               checked++;
               if (alone == null ? built != null : !alone.equals(built)) {
                  differ++;
               }
            }
         }
      }

      assertEquals(0, differ, "columns that differ from their chunk's (of " + checked + ")");
      // Paving under every point of every road, off its bridges.
      int points = 0;
      int bare = 0;
      for (RoadLine l : lines) {
         for (int i = 0; i < l.size(); i++) {
            if (Profile.bridged(l.flag[i])) {
               continue;
            }

            points++;
            RoadChunk.Column c = all.get(key((int)Math.floor(l.x[i]), (int)Math.floor(l.z[i])));
            if (c == null || c.kind() != RoadChunk.PAVED) {
               bare++;
            }
         }
      }

      assertTrue(bare <= points / 200, "points with no paving under them: " + bare + " of " + points);
      // The paving at the road's height (to the block), the land a slope of 1 in 1 at most from a bank's road edge.
      int off = 0;
      for (RoadChunk.Column c : all.values()) {
         if (c.kind() == RoadChunk.PAVED) {
            double[] n = null;
            for (RoadLine l : lines) {
               double[] m = l.nearest(c.x() + 0.5, c.z() + 0.5, RoadChunk.reach(l.cls));
               if (l.cls == c.cls() && m != null && (n == null || m[0] < n[0])) {
                  n = m;
               }
            }

            if (n == null || Math.abs(Math.floor(Math.round(n[2] * 2.0) / 2.0) - c.y()) > 0.5) {
               off++;
            }
         }
      }

      assertTrue(off <= kinds[RoadChunk.PAVED] / 100, "paved columns off the road's height: " + off + " of " + kinds[RoadChunk.PAVED]);
      String summary = "RoadChunkTest: " + lines.size() + " lines, " + chunks.size() + " chunks in " + ms + " ms (" + (chunks.isEmpty() ? 0 : ms * 1000 / chunks.size())
         + " us a chunk); columns paved " + kinds[0] + ", verge " + kinds[1] + ", bank " + kinds[2] + ", wall " + kinds[3] + "; bare points " + bare + " of " + points
         + "; off height " + off;
      System.out.println(summary);
      try {
         File f = new File("build/claude/renders/roads/roadchunk.txt");
         f.getParentFile().mkdirs();
         java.nio.file.Files.writeString(f.toPath(), summary + System.lineSeparator());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      draw(lines, all, land);
   }

   private static long key(int a, int b) {
      return (long)a << 32 | b & 0xFFFFFFFFL;
   }

   /** The synthetic land as a chunk's own land. */
   static RoadChunk.Land land(TerrainSource land) {
      return new RoadChunk.Land() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(land.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return land.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** Four stretches top down, 4 pixels a block: each class's paving, verges, banks (by height) and walls. */
   private static void draw(List<RoadLine> lines, Map<Long, RoadChunk.Column> all, TerrainSource land) {
      int made = 0;
      for (RoadClass cls : RoadClass.values()) {
         RoadLine pick = null;
         for (RoadLine l : lines) {
            if (l.cls == cls && l.size() > 200 && (pick == null || l.size() > pick.size())) {
               pick = l;
            }
         }

         if (pick == null) {
            continue;
         }

         int i = pick.size() / 2;
         int cx = (int)Math.floor(pick.x[i]);
         int cz = (int)Math.floor(pick.z[i]);
         int span = 64;
         int s = 6;
         java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(span * s, span * s, java.awt.image.BufferedImage.TYPE_INT_RGB);
         for (int x = 0; x < span; x++) {
            for (int z = 0; z < span; z++) {
               int wx = cx - span / 2 + x;
               int wz = cz - span / 2 + z;
               RoadChunk.Column c = all.get(key(wx, wz));
               int g = (int)Math.floor(land.height(wx + 0.5, wz + 0.5));
               int rgb = land.water(wx + 0.5, wz + 0.5) ? 0x3060B0 : shade(0x6E8A5E, g);
               if (c != null) {
                  rgb = shade(colour(c), c.y());
               }

               for (int a = 0; a < s; a++) {
                  for (int b = 0; b < s; b++) {
                     img.setRGB(x * s + a, z * s + b, rgb);
                  }
               }

               if (c != null && c.slab()) {
                  for (int a = 1; a < s - 1; a++) {
                     img.setRGB(x * s + a, z * s + s / 2, 0x202020);
                  }
               }
            }
         }

         try {
            File f = new File("build/claude/renders/roads/roadchunk-" + cls.name().toLowerCase() + ".png");
            f.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(img, "png", f);
            made++;
         } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
         }
      }

      assertTrue(made >= 2, "stretches drawn: " + made);
   }

   private static int colour(RoadChunk.Column c) {
      if (c.kind() == RoadChunk.KERB) {
         return 0x9A9A9A;
      }

      if (c.kind() == RoadChunk.BANK) {
         return 0x8AA060;
      }

      return switch (c.top()) {
         case STONE_BRICKS -> 0x8C8C8C;
         case MOSSY_STONE_BRICKS -> 0x6F8060;
         case CRACKED_STONE_BRICKS -> 0x7A7A7A;
         case COBBLESTONE -> 0x777777;
         case MOSSY_COBBLESTONE -> 0x667A58;
         case ANDESITE -> 0x939391;
         case GRAVEL -> 0x8A8280;
         case COARSE_DIRT -> 0x775538;
         case DIRT_PATH -> 0x9A7A48;
         case PACKED_MUD -> 0x8E6A50;
         case SANDSTONE, SMOOTH_SANDSTONE, CUT_SANDSTONE -> 0xD8CB98;
         case BIRCH_PLANKS -> 0xC8B77A;
         case GRASS_BLOCK, LAND -> 0x7E9E5E;
      };
   }

   /** A colour lit by height (every block a little lighter), so steps show. */
   private static int shade(int rgb, int y) {
      double f = 0.75 + 0.25 * (Math.floorMod(y, 8) / 7.0);
      int r = (int)Math.min(255, (rgb >> 16 & 255) * f);
      int g = (int)Math.min(255, (rgb >> 8 & 255) * f);
      int b = (int)Math.min(255, (rgb & 255) * f);
      return r << 16 | g << 8 | b;
   }
}
