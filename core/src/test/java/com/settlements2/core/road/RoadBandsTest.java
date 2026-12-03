/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Style;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.13 (the user, 2026-11-16: "there shouldnt be any cobblestone on the middle part of the road for royal
 * and trade roads, u could use the cracked and mossy variants of the stone bricks tho, normal and cracked variant in the
 * center, mossy on the edges and cobble stone and its variants on the outer part"): royal and trade roads laid straight
 * (along x, along z and at 45 degrees), the paving counted by its distance across the road.
 */
class RoadBandsTest {
   private static final double MARGIN = 0.06;

   @Test
   void defaultWidths() {
      assertEquals(9, RoadOptions.DEFAULT.royalWidth());
      assertEquals(7, RoadOptions.DEFAULT.tradeWidth());
      assertEquals(9, RoadOptions.DEFAULT.width(RoadClass.ROYAL));
      assertEquals(7, RoadOptions.DEFAULT.width(RoadClass.TRADE));
   }

   @Test
   void royalAndTradeInBands() {
      for (RoadClass cls : new RoadClass[] {RoadClass.ROYAL, RoadClass.TRADE}) {
         for (double[] dir : new double[][] {{1, 0}, {0, 1}, {Math.sqrt(0.5), Math.sqrt(0.5)}}) {
            this.check(cls, dir[0], dir[1]);
         }
      }
   }

   /**
    * 1m.65 (the user, 2026-11-20: "sandstone in the middle, then birch planks and then sand on borders", plain bands; then
    * smooth sandstone borders): a hot land's royal and trade roads, straight and at 45 degrees, are a sandstone centre,
    * birch plank sides and smooth sandstone borders, every column; a cold and a hot land's verges are all the land's own
    * top (no path spots in the snow or on the sand), a temperate one's not. Also writes build/claude/road-palette.tsv, a straight stretch of each in a cold and a hot land with
    * its verges and the land round it (kind, top, snow kept off), for tools/claude/road_palette_render.py.
    */
   @Test
   void hotLandsInBands() throws IOException {
      for (RoadClass cls : new RoadClass[] {RoadClass.ROYAL, RoadClass.TRADE}) {
         for (double[] dir : new double[][] {{1, 0}, {0, 1}, {Math.sqrt(0.5), Math.sqrt(0.5)}}) {
            int w = RoadOptions.DEFAULT.width(cls);
            double half = w / 2.0;
            String name = cls + " hot, direction " + dir[0] + "," + dir[1];
            Map<RoadChunk.Top, Integer>[] bands = bands(cls, Style.Climate.HOT, dir[0], dir[1], half);
            System.out.println("RoadBandsTest " + name + ": centre " + bands[0] + " edge " + bands[1] + " outer " + bands[2]);
            RoadChunk.Top[] want = {RoadChunk.Top.SANDSTONE, RoadChunk.Top.BIRCH_PLANKS, RoadChunk.Top.SMOOTH_SANDSTONE};
            for (int b = 0; b < 3; b++) {
               int total = bands[b].values().stream().mapToInt(Integer::intValue).sum();
               assertTrue(total > 100, name + " band " + b + " columns " + total);
               assertEquals(Map.of(want[b], total), bands[b], name + " band " + b);
            }
         }
      }

      for (Style.Climate climate : Style.Climate.values()) {
         RoadChunk.Climates climates = (px, pz) -> climate;
         List<RoadLine> lines = List.of(line(RoadClass.ROYAL, 0.0, 1.0));
         Map<RoadChunk.Top, Integer> verge = new EnumMap<>(RoadChunk.Top.class);
         for (int px = 980; px <= 1020; px++) {
            for (int pz = 900; pz < 1100; pz++) {
               RoadChunk.Column c = RoadChunk.column(lines, px, pz, FLAT, climates, null);
               if (c != null && c.kind() == RoadChunk.VERGE) {
                  verge.merge(c.top(), 1, Integer::sum);
               }
            }
         }

         System.out.println("RoadBandsTest verge " + climate + ": " + verge);
         int total = verge.values().stream().mapToInt(Integer::intValue).sum();
         assertTrue(total > 200, climate + " verge columns " + total);
         if (climate == Style.Climate.TEMPERATE) {
            assertTrue(verge.getOrDefault(RoadChunk.Top.DIRT_PATH, 0) > 0, "temperate verges keep their path spots");
         } else {
            assertEquals(Map.of(RoadChunk.Top.LAND, total), verge, climate + " verges are the land's own top");
         }
      }

      StringBuilder out = new StringBuilder();
      for (Style.Climate climate : new Style.Climate[] {Style.Climate.COLD, Style.Climate.HOT}) {
         for (RoadClass cls : new RoadClass[] {RoadClass.ROYAL, RoadClass.TRADE}) {
            List<RoadLine> lines = List.of(line(cls, 0.0, 1.0));
            RoadChunk.Climates climates = (px, pz) -> climate;
            for (int px = 1000 - 9; px <= 1000 + 9; px++) {
               for (int pz = 990; pz < 1018; pz++) {
                  RoadChunk.Column c = RoadChunk.column(lines, px, pz, FLAT, climates, null);
                  out.append(climate).append('\t').append(cls).append('\t').append(px - 1000).append('\t').append(pz - 990).append('\t')
                     .append(c == null ? "none" : String.valueOf(c.kind())).append('\t').append(c == null ? "LAND" : c.top()).append('\t')
                     .append(c != null && c.snowFree()).append('\n');
               }
            }
         }
      }

      Path p = Path.of("build", "claude", "road-palette.tsv");
      Files.createDirectories(p.getParent());
      Files.writeString(p, out.toString(), StandardCharsets.UTF_8);
   }

   private static final RoadChunk.Land FLAT = new RoadChunk.Land() {
      @Override
      public int ground(int px, int pz) {
         return 70;
      }

      @Override
      public boolean water(int px, int pz) {
         return false;
      }
   };

   /** A straight road of `cls` 800 long through (1000.5, 1000.5) along (dx, dz), at the land's height. */
   private static RoadLine line(RoadClass cls, double dx, double dz) {
      int n = 800;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] g = new double[n];
      for (int i = 0; i < n; i++) {
         double t = i - n / 2.0;
         x[i] = 1000.5 + dx * t;
         z[i] = 1000.5 + dz * t;
         y[i] = 70.0;
         g[i] = 70.0;
      }

      return new RoadLine(cls, x, z, y, g, new byte[n]);
   }

   /** The paved columns' tops round the middle of a straight road, by band: {centre, edge, outer} (clear of the band edges). */
   @SuppressWarnings("unchecked")
   private static Map<RoadChunk.Top, Integer>[] bands(RoadClass cls, Style.Climate climate, double dx, double dz, double half) {
      List<RoadLine> lines = List.of(line(cls, dx, dz));
      RoadChunk.Climates climates = (px, pz) -> climate;
      Map<RoadChunk.Top, Integer>[] out = new Map[] {new EnumMap<>(RoadChunk.Top.class), new EnumMap<>(RoadChunk.Top.class), new EnumMap<>(RoadChunk.Top.class)};
      for (int px = 880; px < 1120; px++) {
         for (int pz = 880; pz < 1120; pz++) {
            RoadChunk.Column c = RoadChunk.column(lines, px, pz, FLAT, climates, null);
            if (c == null || c.kind() != RoadChunk.PAVED) {
               continue;
            }

            double d = Math.abs((px + 0.5 - 1000.5) * dz - (pz + 0.5 - 1000.5) * dx);
            int b = d < 1.5 - MARGIN ? 0 : d > 1.5 + MARGIN && d < half - 1.0 - MARGIN ? 1 : d > half - 1.0 + MARGIN && d < half + 0.51 ? 2 : -1;
            if (b >= 0) {
               out[b].merge(c.top(), 1, Integer::sum);
            }
         }
      }

      return out;
   }

   private void check(RoadClass cls, double dx, double dz) {
      int w = RoadOptions.DEFAULT.width(cls);
      double half = w / 2.0;
      int n = 800;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] g = new double[n];
      for (int i = 0; i < n; i++) {
         double t = i - n / 2.0;
         x[i] = 1000.5 + dx * t;
         z[i] = 1000.5 + dz * t;
         y[i] = 70.0;
         g[i] = 70.0;
      }

      List<RoadLine> lines = new ArrayList<>();
      lines.add(new RoadLine(cls, x, z, y, g, new byte[n]));
      RoadChunk.Land land = new RoadChunk.Land() {
         @Override
         public int ground(int px, int pz) {
            return 70;
         }

         @Override
         public boolean water(int px, int pz) {
            return false;
         }
      };
      RoadChunk.Climates climates = (px, pz) -> Style.Climate.TEMPERATE;
      Map<RoadChunk.Top, Integer> centre = new EnumMap<>(RoadChunk.Top.class);
      Map<RoadChunk.Top, Integer> edge = new EnumMap<>(RoadChunk.Top.class);
      Map<RoadChunk.Top, Integer> outer = new EnumMap<>(RoadChunk.Top.class);
      double widest = 0.0;
      // The band edges across the road, from the centre line: the centre's half width and where the outer row starts.
      double centreHalf = 1.5;
      double outerFrom = half - 1.0;
      for (int px = 880; px < 1120; px++) {
         for (int pz = 880; pz < 1120; pz++) {
            RoadChunk.Column c = RoadChunk.column(lines, px, pz, land, climates, null);
            if (c == null || c.kind() != RoadChunk.PAVED) {
               continue;
            }

            double d = Math.abs((px + 0.5 - 1000.5) * dz - (pz + 0.5 - 1000.5) * dx);
            widest = Math.max(widest, d);
            if (d < centreHalf - MARGIN) {
               centre.merge(c.top(), 1, Integer::sum);
            } else if (d > centreHalf + MARGIN && d < outerFrom - MARGIN) {
               edge.merge(c.top(), 1, Integer::sum);
            } else if (d > outerFrom + MARGIN && d < half + 0.51) {
               outer.merge(c.top(), 1, Integer::sum);
            }
         }
      }

      String name = cls + " " + w + " wide, direction " + dx + "," + dz;
      System.out.println("RoadBandsTest " + name + ": centre " + centre + " edge " + edge + " outer " + outer + " widest " + widest);
      assertTrue(widest <= half + 0.51, name + " paved to " + widest);
      int cTotal = centre.values().stream().mapToInt(Integer::intValue).sum();
      assertTrue(cTotal > 200, name + " centre columns " + cTotal);
      for (RoadChunk.Top t : centre.keySet()) {
         assertTrue(t == RoadChunk.Top.STONE_BRICKS || t == RoadChunk.Top.CRACKED_STONE_BRICKS, name + " centre has " + t);
      }

      double cracked = centre.getOrDefault(RoadChunk.Top.CRACKED_STONE_BRICKS, 0) / (double)cTotal;
      assertTrue(cracked > 0.10 && cracked < 0.30, name + " centre cracked share " + cracked);
      int eTotal = edge.values().stream().mapToInt(Integer::intValue).sum();
      assertTrue(eTotal > 200, name + " edge columns " + eTotal);
      for (RoadChunk.Top t : edge.keySet()) {
         assertTrue(t == RoadChunk.Top.MOSSY_STONE_BRICKS || t == RoadChunk.Top.STONE_BRICKS || t == RoadChunk.Top.CRACKED_STONE_BRICKS,
            name + " edge has " + t);
      }

      assertTrue(edge.getOrDefault(RoadChunk.Top.MOSSY_STONE_BRICKS, 0) > eTotal * 0.7, name + " edge is mostly mossy bricks");
      int oTotal = outer.values().stream().mapToInt(Integer::intValue).sum();
      assertTrue(oTotal > 100, name + " outer columns " + oTotal);
      for (RoadChunk.Top t : outer.keySet()) {
         assertTrue(t == RoadChunk.Top.COBBLESTONE || t == RoadChunk.Top.MOSSY_COBBLESTONE || t == RoadChunk.Top.ANDESITE, name + " outer has " + t);
      }

      assertTrue(outer.getOrDefault(RoadChunk.Top.COBBLESTONE, 0) > oTotal * 0.5, name + " outer is mostly cobblestone");
   }
}
