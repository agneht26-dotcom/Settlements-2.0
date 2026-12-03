/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The castle towers' stairs seen inside (the user's 30th list, 1b.9: "castle tower spiral stairs are messed up now, it
 * looks like theres 2 versions of the stairs"): each tower of a market-town or town castle cut through its middle, the
 * near half left out, from the cut side, both ways (across z and across x). Built from the castle's own code, as the
 * templates are exported. `./gradlew :core:castleBench --tests "*TowerCutBench" -Ps2.bench=town-polygon-temperate,...`
 * (tier-shape[-small]-climate) -> `build/claude/renders/tower-cut/`: each tower cut both ways, its ground storey close
 * (`-low`), its layers as text (`.txt`) and its stair's runs (STAIRRUNS lines).
 */
@Tag("bench")
class TowerCutBench {
   @Test
   void towers() throws Exception {
      String words = System.getProperty("s2.bench", "");
      if (words.isBlank() || !words.contains("-")) {
         words = "town-polygon-temperate";
      }

      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "tower-cut");
      dir.mkdirs();
      for (String at : words.split(",")) {
         String[] p = at.trim().split("-");
         // (tier-shape[-small]-climate, as the templates are named; the small ones on land 60 across at most, CastleExport's.)
         Style.Climate climate = Style.Climate.valueOf(p[p.length - 1].toUpperCase());
         BuildPlan build = CastleTemplateTest.planned(Tier.byId(p[0]), p[1], 1, climate, true, at.contains("-small-") ? 60 : null);
         CastleShell s = build.castles().get(0).shell;
         List<BufferedImage> tiles = new ArrayList<>();
         List<String> captions = new ArrayList<>();
         int n = 0;
         for (PolygonCastle.Tower t : s.c.towers) {
            int r = (int)Math.ceil(t.r()) + 2;
            int cx = (int)Math.floor(t.x());
            int cz = (int)Math.floor(t.z());
            List<ChunkWork.Block> got = s.blocks(cx - r, cz - r, cx + r, cz + r);
            int lo = Integer.MAX_VALUE;
            int hi = Integer.MIN_VALUE;
            for (ChunkWork.Block b : got) {
               if (Math.hypot(b.x() + 0.5 - t.x(), b.z() + 0.5 - t.z()) <= t.r() + 1.0) {
                  lo = Math.min(lo, b.y());
                  hi = Math.max(hi, b.y());
               }
            }

            if (lo > hi) {
               continue;
            }

            // (Its layers as text, from the top: stairs by the way they climb ^ > v <, a stair upside down a b c d, slabs _,
            // upper slabs ~, other blocks by a letter of the legend, . air inside the ring.)
            java.util.Map<Long, ChunkWork.Block> byPlace = new java.util.HashMap<>();
            for (ChunkWork.Block b : got) {
               byPlace.put(((long)b.y() << 40) ^ ((long)(b.x() & 0xfffff) << 20) ^ (b.z() & 0xfffff), b);
            }

            // (Its stair's runs: the stair blocks inside the tower (steps, landings, the blocks under them) in groups that
            // touch; one stair round the wall is one group.)
            java.util.Set<Long> stairs = new java.util.HashSet<>();
            for (ChunkWork.Block b : got) {
               boolean step = b.shape() == Material.Shape.STAIRS || b.shape() == Material.Shape.STAIRS_TOP || b.material() == Material.STAIR;
               if (step && Math.hypot(b.x() + 0.5 - t.x(), b.z() + 0.5 - t.z()) <= t.r() - 0.8) {
                  stairs.add(((long)b.y() << 40) ^ ((long)(b.x() & 0xfffff) << 20) ^ (b.z() & 0xfffff));
               }
            }

            java.util.Set<Long> seen = new java.util.HashSet<>();
            List<int[]> groups = new ArrayList<>();
            for (long k0 : stairs) {
               if (!seen.add(k0)) {
                  continue;
               }

               java.util.ArrayDeque<Long> todo = new java.util.ArrayDeque<>(List.of(k0));
               int size = 0;
               int gLo = Integer.MAX_VALUE;
               int gHi = Integer.MIN_VALUE;
               while (!todo.isEmpty()) {
                  long k = todo.poll();
                  size++;
                  int y = (int)(k >> 40);
                  int x = (int)(((k >> 20) & 0xfffff) << 12) >> 12;
                  int z = (int)((k & 0xfffff) << 12) >> 12;
                  gLo = Math.min(gLo, y);
                  gHi = Math.max(gHi, y);
                  for (int dy = -1; dy <= 1; dy++) {
                     for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                           long q = ((long)(y + dy) << 40) ^ ((long)((x + dx) & 0xfffff) << 20) ^ ((z + dz) & 0xfffff);
                           if (stairs.contains(q) && seen.add(q)) {
                              todo.add(q);
                           }
                        }
                     }
                  }
               }

               groups.add(new int[]{size, gLo - s.c.floor, gHi - s.c.floor});
            }

            StringBuilder gs = new StringBuilder();
            for (int[] g : groups) {
               gs.append(String.format(" [%d blocks, %d..%d]", g[0], g[1], g[2]));
            }

            System.out.println(String.format("STAIRRUNS %s tower %d role %d r %.1f %s%s: %d run(s)%s", at, n, t.role(), t.r(), t.round() ? "round" : "square",
               t.lookout() ? " lookout" : "", groups.size(), gs));
            java.util.Map<Material, Character> legend = new java.util.LinkedHashMap<>();
            StringBuilder text = new StringBuilder();
            for (int y = hi; y >= lo; y--) {
               StringBuilder layer = new StringBuilder();
               boolean any = false;
               for (int z = cz - r; z <= cz + r; z++) {
                  for (int x = cx - r; x <= cx + r; x++) {
                     ChunkWork.Block b = byPlace.get(((long)y << 40) ^ ((long)(x & 0xfffff) << 20) ^ (z & 0xfffff));
                     boolean in = Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.r() + 1.0;
                     char ch;
                     if (b == null) {
                        ch = in ? '.' : ' ';
                     } else if (b.shape() == Material.Shape.STAIRS || b.shape() == Material.Shape.STAIRS_TOP) {
                        any = true;
                        int f = Math.max(0, b.facing()) & 3;
                        ch = b.shape() == Material.Shape.STAIRS ? "^>v<".charAt(f) : "abcd".charAt(f);
                     } else if (b.shape() == Material.Shape.SLAB) {
                        ch = '_';
                     } else if (b.shape() == Material.Shape.SLAB_TOP) {
                        ch = '~';
                     } else {
                        ch = legend.computeIfAbsent(b.material(), m -> (char)('A' + legend.size()));
                     }

                     layer.append(ch);
                  }

                  layer.append('\n');
               }

               text.append("y ").append(y - s.c.floor).append(any ? " (stairs)" : "").append('\n').append(layer);
            }

            StringBuilder key = new StringBuilder("legend:");
            legend.forEach((m, ch) -> key.append(' ').append(ch).append('=').append(m));
            java.nio.file.Files.writeString(new File(dir, at + "-t" + n + ".txt").toPath(), String.format("tower %d role %d r %.1f %s%n%s%n%s", n, t.role(), t.r(),
               t.round() ? "round" : "square", key, text));

            for (int cut = 0; cut < 2; cut++) {
               // (cut 0: the half z >= cz, seen from -z; cut 1: the half x >= cx, seen from -x.)
               BenchPicture pic = cut == 0 ? new BenchPicture(cx - r, lo, cz, 2 * r + 1, hi - lo + 2, r + 1, climate)
                  : new BenchPicture(cx, lo, cz - r, r + 1, hi - lo + 2, 2 * r + 1, climate);
               for (ChunkWork.Block b : got) {
                  boolean kept = cut == 0 ? b.z() >= cz : b.x() >= cx;
                  if (kept && Math.hypot(b.x() + 0.5 - t.x(), b.z() + 0.5 - t.z()) <= t.r() + 1.0 && b.y() >= lo && b.y() <= hi) {
                     pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
                  }
               }

               String caption = String.format("%s tower %d (role %d, r %.1f, %s%s) at %d %d, %s", at, n, t.role(), t.r(), t.round() ? "round" : "square",
                  t.lookout() ? ", lookout" : "", cx, cz, cut == 0 ? "cut across z, from -z" : "cut across x, from -x");
               BufferedImage img = pic.isoFine(cut == 0 ? 2 : 1, Integer.MAX_VALUE, 4);
               // (And its ground storey close: from its floor to 10 over it.)
               int floor = s.c.floor;
               BenchPicture low = cut == 0 ? pic.crop(cx - r, floor, cz, 2 * r + 1, 11, r + 1) : pic.crop(cx, floor, cz - r, r + 1, 11, 2 * r + 1);
               ImageIO.write(BenchPicture.captioned(low.isoFine(cut == 0 ? 2 : 1, Integer.MAX_VALUE, 12), caption + ", the ground storey"), "png",
                  new File(dir, at + "-t" + n + "-" + (cut == 0 ? "z" : "x") + "-low.png"));
               ImageIO.write(BenchPicture.captioned(img, caption), "png", new File(dir, at + "-t" + n + "-" + (cut == 0 ? "z" : "x") + ".png"));
               tiles.add(img);
               captions.add("t" + n + (cut == 0 ? " z" : " x") + " role " + t.role());
            }

            n++;
         }

         if (!tiles.isEmpty()) {
            ImageIO.write(BenchPicture.sheet(tiles, captions, 6, at + ": towers cut open (1b.9)"), "png", new File(dir, at + "-sheet.png"));
         }
      }
   }
}
