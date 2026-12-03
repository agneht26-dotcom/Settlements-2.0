/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * LIST-39 1k.20 (the user's screenshots of 2026-11-14 evening: "none of the bridges i saw was generating properly"; every
 * road bridge built as its two bank ends with nothing between): every road bridge built on the planned land, chunk by
 * chunk as the game builds them, and each point over the water whose deck column got no block counted. For the smoke
 * run's log; the worst bridge's points are written out to make a test of.
 */
public final class BridgeCheck {
   private BridgeCheck() {
   }

   /** The counts: bridges, those over water, points over water, points with no deck, bridges with any; and the worst's dump. */
   public record Result(int bridges, int wet, int points, int bare, int broken, String worst) {
      @Override
      public String toString() {
         return String.format(Locale.ROOT, "%d road bridges, %d over water: %d points over the water, %d of them with no deck, on %d bridges",
            this.bridges, this.wet, this.points, this.bare, this.broken);
      }
   }

   public static Result check(List<RoadLine> lines, TerrainSource land) {
      RoadChunk.Land ground = new RoadChunk.Land() {
         public int ground(int x, int z) {
            return (int)Math.floor(land.height(x + 0.5, z + 0.5));
         }

         public boolean water(int x, int z) {
            return land.water(x + 0.5, z + 0.5);
         }
      };
      int bridges = 0;
      int wet = 0;
      int points = 0;
      int bare = 0;
      int broken = 0;
      int worstBare = 0;
      String worst = "";
      for (RoadLine l : lines) {
         for (RoadBridge rb : l.bridges()) {
            bridges++;
            if (rb.bridge().water() <= 0) {
               continue;
            }

            wet++;
            List<double[]> line = rb.bridge().line();
            double minX = Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double maxZ = -Double.MAX_VALUE;
            for (double[] p : line) {
               minX = Math.min(minX, p[0]);
               minZ = Math.min(minZ, p[1]);
               maxX = Math.max(maxX, p[0]);
               maxZ = Math.max(maxZ, p[1]);
            }

            Set<Long> solid = new HashSet<>();
            List<RoadLine> one = List.of(l);
            for (int cx = (int)Math.floor((minX - 8.0) / 16.0); cx <= (int)Math.floor((maxX + 8.0) / 16.0); cx++) {
               for (int cz = (int)Math.floor((minZ - 8.0) / 16.0); cz <= (int)Math.floor((maxZ + 8.0) / 16.0); cz++) {
                  for (BridgeChunk.Laid laid : BridgeChunk.chunk(one, cx, cz, ground, (x, z) -> false, (x, z) -> Style.Climate.TEMPERATE)) {
                     for (ChunkWork.Block b : laid.blocks()) {
                        if (b.material() != Material.AIR) {
                           solid.add(key(b.x(), b.y(), b.z()));
                        }
                     }
                  }
               }
            }

            int mine = 0;
            for (int k = rb.from(); k <= rb.to(); k++) {
               if (l.flag[k] != Profile.WATER) {
                  continue;
               }

               points++;
               int top = (int)Math.floor(l.y[k]);
               if (!solid.contains(key((int)Math.floor(l.x[k]), top, (int)Math.floor(l.z[k])))) {
                  mine++;
               }
            }

            bare += mine;
            broken += mine > 0 ? 1 : 0;
            if (mine > worstBare) {
               worstBare = mine;
               worst = dump(l, rb, land);
            }
         }
      }

      return new Result(bridges, wet, points, bare, broken, worst);
   }

   /** The bridge's points, 16 past each end: x z y ground flag, and the land's height, water and fine water there. */
   static String dump(RoadLine l, RoadBridge rb, TerrainSource land) {
      StringBuilder s = new StringBuilder();
      StreetLayoutDump.append(s, rb);
      for (int k = Math.max(0, rb.from() - 16); k <= Math.min(l.size() - 1, rb.to() + 16); k++) {
         s.append(String.format(Locale.ROOT, "%.2f %.2f %.3f %.3f %d %.3f %.3f %.3f%n", l.x[k], l.z[k], l.y[k], l.ground[k], l.flag[k],
            land.height(l.x[k], l.z[k]), land.waterSurface(l.x[k], l.z[k]), land.fineWaterSurface(l.x[k], l.z[k])));
      }

      return s.toString();
   }

   static long key(int x, int y, int z) {
      return ((long)x & 0x3FFFFFL) << 42 | ((long)z & 0x3FFFFFL) << 20 | (long)y & 0xFFFFFL;
   }

   /** The bridge's own numbers, for the dump's head. */
   static final class StreetLayoutDump {
      static void append(StringBuilder s, RoadBridge rb) {
         var b = rb.bridge();
         s.append(String.format(Locale.ROOT, "# cls bridge from %d to %d, surface %d, deck %d, half %.1f, water %d (%d..%d), %d arches, %d piers%n",
            rb.from(), rb.to(), rb.surface(), b.deck(), b.half(), b.water(), b.waterFrom(), b.waterTo(), b.arches().size(), b.piers().size()));
         for (var a : b.arches()) {
            s.append("# arch ").append(a).append('\n');
         }

         for (int[] p : b.piers()) {
            s.append("# pier ").append(p[0]).append("..").append(p[1]).append('\n');
         }
      }
   }
}
