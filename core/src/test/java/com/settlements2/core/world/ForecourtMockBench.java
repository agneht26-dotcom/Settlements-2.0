/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The way up to a castle's gate in blocks (the user's 30th list, 1b.7: "the way leading to castle should have gardens,
 * hedges and fountains"; they asked for a visual reference of the three styles): a castle's front (its wall, two round
 * gate towers, the gate over a short stair) and, before it down to a town street, A a hedged avenue with a fountain at its
 * foot, B a parade square round a big fountain, C knot gardens on two terraces. Mock-ups only, for the choice.
 * `./gradlew :core:castleBench --tests "*ForecourtMockBench"` -> `build/claude/renders/forecourt/`.
 */
@Tag("bench")
class ForecourtMockBench {
   /** Width (x) and depth (z): the castle's front at z 0 to 6, the town street at the far end. */
   private static final int W = 45;
   private static final int D = 52;
   private static final int MID = 22;

   @Test
   void mocks() throws IOException {
      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "forecourt");
      dir.mkdirs();
      String[] names = {"a-avenue", "b-square", "c-terraces"};
      String[] captions = {"A. Hedged avenue and a fountain", "B. Parade square", "C. Garden terraces"};
      java.util.List<BufferedImage> tiles = new java.util.ArrayList<>();
      for (int k = 0; k < 3; k++) {
         BenchPicture p = new BenchPicture(0, -3, 0, W, 20, D, Style.Climate.TEMPERATE);
         ground(p);
         front(p);
         switch (k) {
            case 0 -> avenue(p);
            case 1 -> square(p);
            default -> terraces(p);
         }
         street(p);
         BufferedImage img = p.isoFine(0, 30, 2);
         tiles.add(img);
         ImageIO.write(BenchPicture.captioned(img, captions[k] + " (from the town's side)"), "png", new File(dir, names[k] + ".png"));
         ImageIO.write(BenchPicture.captioned(p.isoFine(1, 30, 2), captions[k] + " (from the other side)"), "png", new File(dir, names[k] + "-v1.png"));
      }
      ImageIO.write(BenchPicture.sheet(tiles, java.util.List.of(captions), 3, "The way up to the castle gate (1b.7)"), "png", new File(dir, "sheet.png"));
   }

   // ------------------------------------------------------------------------------------------------ the common parts

   private static void ground(BenchPicture p) {
      for (int x = 0; x < W; x++) {
         for (int z = 0; z < D; z++) {
            p.set(x, -3, z, Material.FILL);
            p.set(x, -2, z, Material.FILL);
            p.set(x, -1, z, Material.GRASS);
         }
      }
   }

   /** The castle's front: a wall 3 thick on a plinth, crenellated, two round towers by the gate, the gate over a stair. */
   private static void front(BenchPicture p) {
      for (int x = 0; x < W; x++) {
         for (int z = 0; z < 7; z++) {
            for (int y = 0; y <= 2; y++) {
               p.set(x, y, z, Material.WALL);
            }
         }
         for (int z = 2; z < 5; z++) {
            for (int y = 3; y <= 10; y++) {
               p.set(x, y, z, Material.WALL);
            }
         }
         if (x % 2 == 0) {
            p.set(x, 11, 4, Material.WALL);
         }
      }
      for (int c : new int[]{MID - 7, MID + 7}) {
         for (int x = c - 5; x <= c + 5; x++) {
            for (int z = 0; z <= 10; z++) {
               double r = Math.hypot(x - c + 0.0, z - 5.0);
               for (int y = 0; y <= 13 && r <= 4.6; y++) {
                  p.set(x, y, z, r > 3.6 || y <= 2 || y == 13 ? Material.WALL : Material.AIR);
               }
               if (r > 3.6 && r <= 4.6 && ((x + z) % 2 == 0)) {
                  p.set(x, 14, z, Material.WALL);
               }
            }
         }
         p.set(c, 9, 10, Material.WALL_BANNER, Material.Shape.FULL, (14 << 2) | 2);
         p.set(c, 8, 10, Material.WALL_BANNER, Material.Shape.FULL, (14 << 2) | 2);
      }
      // (The gate: an arch 5 wide through the wall and between the towers, its floor at 3, a portcullis drawn up.)
      for (int x = MID - 2; x <= MID + 2; x++) {
         for (int z = 0; z <= 10; z++) {
            for (int y = 3; y <= 7; y++) {
               boolean arch = y == 7 && Math.abs(x - MID) == 2;
               if (!arch) {
                  p.set(x, y, z, Material.AIR);
               }
            }
            p.set(x, 2, z, Material.YARD_PAVING);
         }
         p.set(x, 8, 10, Material.PORTCULLIS);
      }
      // (The stair down to the forecourt, lanterns at its head.)
      for (int s = 0; s < 3; s++) {
         for (int x = MID - 3; x <= MID + 3; x++) {
            p.set(x, 2 - s, 11 + s, Material.STAIR, Material.Shape.STAIRS, 2);
            for (int y = -1; y < 2 - s; y++) {
               p.set(x, y, 11 + s, Material.WALL);
            }
         }
      }
      p.set(MID - 4, 3, 10, Material.LANTERN);
      p.set(MID + 4, 3, 10, Material.LANTERN);
   }

   /** The town street across the far end. */
   private static void street(BenchPicture p) {
      for (int x = 0; x < W; x++) {
         for (int z = D - 7; z < D; z++) {
            p.set(x, -1, z, Material.COBBLE);
         }
      }
   }

   /** Flowers (in the mock-up a dyed carpet: red, yellow, pink, white, purple by place). */
   private static void flower(BenchPicture p, int x, int y, int z) {
      int[] dyes = {14, 4, 6, 0, 2};
      p.set(x, y, z, Material.CARPET, Material.Shape.FULL, dyes[Math.floorMod(x * 3 + z * 7, dyes.length)]);
   }

   private static void tree(BenchPicture p, int x, int y, int z, int r) {
      for (int t = 0; t < 3; t++) {
         p.set(x, y + t, z, Material.GARDEN_LOG);
      }
      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            for (int dy = 0; dy <= r; dy++) {
               if (dx * dx + dz * dz + (dy - 1) * (dy - 1) <= r * r + 1 && !(dx == 0 && dz == 0 && dy < 1)) {
                  if (p.at(x + dx, y + 2 + dy, z + dz) == null) {
                     p.set(x + dx, y + 2 + dy, z + dz, Material.GARDEN_LEAVES, Material.Shape.FULL, Garden.ACACIA);
                  }
               }
            }
         }
      }
   }

   /** A round basin: a stone rim (a slab's height over the ground), water in it, a two-tier spout in the middle. */
   private static void fountain(BenchPicture p, int cx, int y, int cz, double r) {
      for (int x = (int)(cx - r - 1); x <= cx + r + 1; x++) {
         for (int z = (int)(cz - r - 1); z <= cz + r + 1; z++) {
            double d = Math.hypot(x - cx, z - cz);
            if (d <= r + 0.5) {
               boolean rim = d > r - 0.5;
               p.set(x, y - 1, z, rim ? Material.YARD_PAVING : Material.WATER);
               if (rim) {
                  p.set(x, y, z, Material.WALL, Material.Shape.SLAB, -1);
               }
            }
         }
      }
      p.set(cx, y, cz, Material.WALL);
      p.set(cx, y + 1, cz, Material.WALL);
      p.set(cx, y + 2, cz, Material.WATER);
      for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         p.set(cx + o[0], y + 1, cz + o[1], Material.WALL, Material.Shape.SLAB, -1);
      }
   }

   private static void hedge(BenchPicture p, int x0, int x1, int z0, int z1, int y, int high) {
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            for (int t = 0; t < high; t++) {
               p.set(x, y + t, z, Material.FIELD_HEDGE);
            }
         }
      }
   }

   private static void lamp(BenchPicture p, int x, int y, int z) {
      p.set(x, y, z, Material.LAMP_FOOT);
      p.set(x, y + 1, z, Material.LAMP_POST);
      p.set(x, y + 2, z, Material.LANTERN);
   }

   private static void pave(BenchPicture p, int x0, int x1, int z0, int z1, Material m) {
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            p.set(x, -1, z, m);
         }
      }
   }

   // ------------------------------------------------------------------------------------------------ the three styles

   /** A: a walk 7 wide from the stair to the street, hedges 2 high each side, trees beyond, lamps, a fountain at its foot. */
   private static void avenue(BenchPicture p) {
      pave(p, MID - 3, MID + 3, 14, D - 8, Material.YARD_PAVING);
      for (int z = 15; z <= D - 16; z++) {
         boolean gap = (z - 15) % 9 == 8;
         if (!gap) {
            hedge(p, MID - 5, MID - 4, z, z, 0, 2);
            hedge(p, MID + 4, MID + 5, z, z, 0, 2);
         }
      }
      for (int z = 17; z <= D - 16; z += 6) {
         tree(p, MID - 8, 0, z, 2);
         tree(p, MID + 8, 0, z, 2);
         lamp(p, MID - 3, 0, z + 3);
         lamp(p, MID + 3, 0, z + 3);
      }
      // (The round place at the foot, the fountain in it, flower beds round.)
      for (int x = MID - 9; x <= MID + 9; x++) {
         for (int z = D - 17; z <= D - 8; z++) {
            if (Math.hypot(x - MID, z - (D - 12)) <= 8.5) {
               p.set(x, -1, z, Material.YARD_PAVING);
            }
         }
      }
      fountain(p, MID, 0, D - 12, 3.5);
      for (int x = 0; x < W; x++) {
         for (int z = 15; z <= D - 9; z++) {
            if (Math.abs(x - MID) >= 12 && Math.abs(x - MID) <= 13 && (x + z) % 3 == 0) {
               flower(p, x, 0, z);
            }
         }
      }
   }

   /** B: a paved square before the stair, a big fountain in its middle, flower beds in low hedges along its sides, benches. */
   private static void square(BenchPicture p) {
      pave(p, 4, W - 5, 14, D - 8, Material.YARD_PAVING);
      fountain(p, MID, 0, 28, 5.5);
      for (int side : new int[]{-1, 1}) {
         int x0 = side < 0 ? 5 : W - 9;
         // (The bed: 4 wide, a low hedge round, flowers in it, a tree at each end.)
         hedge(p, x0, x0 + 3, 16, 16, 0, 1);
         hedge(p, x0, x0 + 3, D - 10, D - 10, 0, 1);
         hedge(p, x0, x0, 16, D - 10, 0, 1);
         hedge(p, x0 + 3, x0 + 3, 16, D - 10, 0, 1);
         for (int z = 17; z < D - 10; z++) {
            p.set(x0 + 1, -1, z, Material.GRASS);
            p.set(x0 + 2, -1, z, Material.GRASS);
            if (z % 2 == 0) {
               flower(p, x0 + 1, 0, z);
            } else {
               flower(p, x0 + 2, 0, z);
            }
         }
         tree(p, x0 + 1, 0, 14, 2);
         tree(p, x0 + 1, 0, D - 8, 2);
         // (Benches facing the fountain, lamps between.)
         int bx = side < 0 ? x0 + 5 : x0 - 2;
         for (int z : new int[]{21, 34}) {
            for (int t = 0; t < 3; t++) {
               p.set(bx, 0, z + t, Material.STAIR_WOOD, Material.Shape.STAIRS, side < 0 ? 3 : 1);
            }
         }
         lamp(p, bx, 0, 28);
      }
      lamp(p, MID - 8, 0, 18);
      lamp(p, MID + 8, 0, 18);
      lamp(p, MID - 8, 0, 38);
      lamp(p, MID + 8, 0, 38);
   }

   /** C: two terraces down from the gate, a knot garden of low hedges on each side of each, the stair down the middle. */
   private static void terraces(BenchPicture p) {
      // (The upper terrace's top at 1 (z 14 to 25), the lower's at 0 (z 26 to 36), the ground beyond; a wall at each front
      // with a slab parapet.)
      int[][] levels = {{14, 25, 1}, {26, 36, 0}};
      for (int[] lv : levels) {
         for (int x = 0; x < W; x++) {
            for (int z = lv[0]; z <= lv[1]; z++) {
               for (int y = -1; y < lv[2]; y++) {
                  p.set(x, y, z, Material.FILL);
               }
               p.set(x, lv[2], z, Material.GRASS);
            }
            for (int y = -1; y <= lv[2]; y++) {
               p.set(x, y, lv[1], Material.WALL);
            }
            if (x % 2 == 0) {
               p.set(x, lv[2] + 1, lv[1], Material.WALL, Material.Shape.SLAB, -1);
            }
         }
      }
      // (The stair from the gate on down the middle: a walk on each terrace, a step down at each wall.)
      for (int x = MID - 3; x <= MID + 3; x++) {
         p.set(x, 1, 13, Material.YARD_PAVING);
         for (int z = 14; z <= 24; z++) {
            p.set(x, 1, z, Material.YARD_PAVING);
         }
         p.set(x, 1, 25, Material.STAIR, Material.Shape.STAIRS, 2);
         p.set(x, 2, 25, Material.AIR);
         for (int z = 26; z <= 35; z++) {
            p.set(x, 0, z, Material.YARD_PAVING);
         }
         p.set(x, 0, 36, Material.STAIR, Material.Shape.STAIRS, 2);
         p.set(x, 1, 36, Material.AIR);
         pave(p, x, x, 37, D - 8, Material.YARD_PAVING);
      }
      // (A knot each side on each terrace: a square of low hedge, its diagonals and a ring, flowers in the gaps, gravel round.)
      for (int[] lv : levels) {
         int y = lv[2] + 1;
         for (int side : new int[]{-1, 1}) {
            int x0 = side < 0 ? 3 : MID + 6;
            int x1 = side < 0 ? MID - 6 : W - 4;
            int z0 = lv[0] + 1;
            int z1 = lv[1] - 2;
            for (int x = x0 - 1; x <= x1 + 1; x++) {
               for (int z = z0 - 1; z <= z1 + 1; z++) {
                  p.set(x, y - 1, z, Material.GRAVEL);
               }
            }
            for (int x = x0; x <= x1; x++) {
               for (int z = z0; z <= z1; z++) {
                  double u = (x - x0) / (double)(x1 - x0);
                  double v = (z - z0) / (double)(z1 - z0);
                  double ring = Math.hypot((u - 0.5) * (x1 - x0), (v - 0.5) * (z1 - z0));
                  boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                  boolean diag = Math.abs(u - v) < 0.07 || Math.abs(u + v - 1) < 0.07;
                  boolean round = Math.abs(ring - 2.6) < 0.55;
                  p.set(x, y - 1, z, Material.GRASS);
                  if (edge || diag || round) {
                     p.set(x, y, z, Material.FIELD_HEDGE);
                  } else if ((x + 2 * z) % 3 == 0) {
                     flower(p, x, y, z);
                  }
               }
            }
         }
         lamp(p, MID - 4, y, lv[1] - 1);
         lamp(p, MID + 4, y, lv[1] - 1);
      }
      // (At the foot, where the cross walk meets the stair: the fountain, trees at the walk's ends.)
      for (int x = 3; x < W - 3; x++) {
         for (int z = 39; z <= 43; z++) {
            p.set(x, -1, z, Material.YARD_PAVING);
         }
      }
      fountain(p, MID, 0, 41, 2.5);
      tree(p, 4, 0, 41, 2);
      tree(p, W - 5, 0, 41, 2);
   }
}
