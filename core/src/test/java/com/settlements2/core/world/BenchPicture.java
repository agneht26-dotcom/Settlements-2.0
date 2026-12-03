/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The castle workbench's renderer (Castles v2, W1; the user's rule of 2026-10-20, memory `render-and-evaluate`): a box
 * of blocks as the code emits them (the ground's columns, then every block in order, air carving, and the entities and
 * signs set in it), drawn as an isometric picture from any of the four corners, cut off above a height (a floor's
 * cutaway), or as a top-down plan cut at a height. Each material is coloured as its block in the game in the settlement's
 * climate (side and top), from `bench-colours.tsv` (made by `tools/claude/BenchColours.java` from the mod's palette and
 * the game's textures); beds, banners, flags and carpets in their dye, iron doors in iron.
 * <p>
 * Two scales. The whole castle: a block a cube. A close look (`isoFine`, `planFine`; the user, 2026-10-20: "looks like
 * ur rendered doesn't render block entities", "when working on a room zoom into that room"): each block four by four by
 * four small cells in its shape (slabs, stairs, doors and panes and bars as panels, fences and walls as posts joined to
 * their neighbours, beds, chests, carpets and plates low, lanterns, candles, pots and buttons small, plants crossed), and
 * the entities and signs in it (armour stands, horses, paintings, item frames, wall signs).
 */
final class BenchPicture {
   /** The colours by climate and material: a block's side and its top; -1 where the table has none (drawn magenta). */
   private static final int[][] SIDE = new int[3][Material.values().length];
   private static final int[][] TOP = new int[3][Material.values().length];
   private static final int MISSING = 0xff00ff;
   private static final int BACKGROUND = 0xeae6dc;
   /** Small things that hide nothing behind them: their neighbours' faces are drawn. */
   private static final Set<Material> THIN = Set.of(Material.LANTERN_HANGING, Material.LANTERN, Material.CHAIN, Material.CANDLE, Material.CARPET,
      Material.TORCH, Material.WALL_BANNER, Material.BANNER, Material.LADDER, Material.FLOWER_POT, Material.BUTTON, Material.TABLE_TOP, Material.VINE,
      Material.BOX_FLOWER, Material.CROP, Material.LILY_PAD, Material.WALL_HEAD, Material.FLAG_CLOTH, Material.TRAPDOOR, Material.SHEET, Material.ROOF_FINIAL,
      Material.LIGHTNING_ROD, Material.COBWEB);
   /** The shapes of the close look. */
   private static final int CUBE = 0;
   private static final int POST = 1;
   private static final int WALLPOST = 2;
   private static final int PANE = 3;
   private static final int PANEL = 4;
   private static final int ON_FACE = 5;
   private static final int LOW = 6;
   private static final int HALF = 7;
   private static final int CHEST = 8;
   private static final int SMALL = 9;
   private static final int HANGING = 10;
   private static final int PLANT = 11;
   private static final int BUTTON = 12;
   private static final Set<Material> POSTS = EnumSet.of(Material.TABLE, Material.FIELD_FENCE, Material.TIMBER_RAIL, Material.LAMP_POST, Material.LAMP_PILLAR,
      Material.LAMP_CAP, Material.ROOF_FINIAL, Material.TENT_POLE, Material.PALISADE_TIP, Material.BALCONY_GATE, Material.CHAIN,
      Material.LIGHTNING_ROD);
   private static final Set<Material> WALLS = EnumSet.of(Material.PARAPET, Material.BRIDGE_RAIL, Material.SACRED_YARD_WALL, Material.BANK_RAIL);
   private static final Set<Material> PANES = EnumSet.of(Material.WINDOW, Material.PORTCULLIS, Material.SACRED_GLASS);
   /** Panels on the side away from their facing (doors, ladders, wall banners, shutters) and on the side of it (vines). */
   private static final Set<Material> PANELS = EnumSet.of(Material.DOOR_LOWER, Material.DOOR_UPPER, Material.LADDER, Material.WALL_BANNER, Material.SHUTTER,
      Material.WINDOW_SHUTTER, Material.BOX_FRONT, Material.SHEET, Material.BUNK_END_LOWER, Material.BUNK_END_UPPER, Material.BUNK_RAIL);
   private static final Set<Material> LOWS = EnumSet.of(Material.CARPET, Material.TABLE_TOP, Material.LILY_PAD);
   private static final Set<Material> HALVES = EnumSet.of(Material.BED_HEAD, Material.BED_FOOT, Material.CAMPFIRE, Material.FIRE_BASKET);
   private static final Set<Material> CHESTS = EnumSet.of(Material.CHEST, Material.LOOT_CHEST, Material.SUPPLY_CHEST);
   private static final Set<Material> SMALLS = EnumSet.of(Material.LANTERN, Material.FLOWER_POT, Material.CANDLE, Material.TORCH, Material.WALL_HEAD,
      Material.BELL, Material.SACRED_CANDLE);
   private static final Set<Material> PLANTS = EnumSet.of(Material.CROP, Material.BOX_FLOWER, Material.GARDEN_PLANT);
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   static {
      for (int[] a : SIDE) {
         Arrays.fill(a, -1);
      }

      for (int[] a : TOP) {
         Arrays.fill(a, -1);
      }

      try (InputStream in = BenchPicture.class.getResourceAsStream("bench-colours.tsv");
         BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
         for (String line = r.readLine(); line != null; line = r.readLine()) {
            if (line.startsWith("#") || line.isBlank()) {
               continue;
            }

            String[] f = line.split("\t");
            int m = Material.valueOf(f[0]).ordinal();
            int c = Style.Climate.valueOf(f[1]).ordinal();
            SIDE[c][m] = Integer.parseInt(f[3], 16);
            TOP[c][m] = Integer.parseInt(f[4], 16);
         }
      } catch (IOException e) {
         throw new IllegalStateException(e);
      }
   }

   final int x0;
   final int y0;
   final int z0;
   final int w;
   final int h;
   final int d;
   final Style.Climate climate;
   /** Each block: its material's ordinal plus one, 0 for air. */
   private final short[] cell;
   /** Each block's colour from its facing: a dye's plus one (beds, banners, flags), IRON (an iron door), 0 its material's. */
   private final byte[] tint;
   /** Each block's shape (Material.Shape's ordinal) and the way it faces (0 north to 3 west, -1 none). */
   private final byte[] shape;
   private final byte[] face;
   /** The entities and signs in the box. */
   final List<ChunkWork.Thing> things = new ArrayList<>();
   final List<ChunkWork.Board> boards = new ArrayList<>();
   private static final int IRON = 17;
   /** The sixteen dyes' wool colours, white to black. */
   private static final int[] DYES = {0xe9ecec, 0xf07613, 0xbd44b3, 0x3aafd9, 0xf8c527, 0x70b919, 0xed8dac, 0x3e4447, 0x8e8e86, 0x158991, 0x792aac,
      0x35399d, 0x724728, 0x546d1b, 0xa12722, 0x141519};

   /** An empty box [x0, x0 + w) x [y0, y0 + h) x [z0, z0 + d). */
   BenchPicture(int x0, int y0, int z0, int w, int h, int d, Style.Climate climate) {
      this.x0 = x0;
      this.y0 = y0;
      this.z0 = z0;
      this.w = w;
      this.h = h;
      this.d = d;
      this.climate = climate;
      this.cell = new short[w * h * d];
      this.tint = new byte[w * h * d];
      this.shape = new byte[w * h * d];
      this.face = new byte[w * h * d];
   }

   private int index(int x, int y, int z) {
      int i = x - this.x0;
      int j = y - this.y0;
      int k = z - this.z0;
      return i < 0 || j < 0 || k < 0 || i >= this.w || j >= this.h || k >= this.d ? -1 : (j * this.d + k) * this.w + i;
   }

   private boolean inside(int x, int y, int z) {
      return this.index(x, y, z) >= 0;
   }

   void set(int x, int y, int z, Material m) {
      this.set(x, y, z, m, Material.Shape.FULL, -1);
   }

   /** A block with its shape and facing (the facing carries the colour of beds, banners and flags and the iron of iron doors). */
   void set(int x, int y, int z, Material m, Material.Shape s, int facing) {
      int i = this.index(x, y, z);
      if (i < 0) {
         return;
      }

      this.cell[i] = (short)(m == Material.AIR ? 0 : m.ordinal() + 1);
      int t = 0;
      if (facing >= 0) {
         t = switch (m) {
            case BED_HEAD, BED_FOOT, WALL_BANNER -> (facing >> 2 & 15) + 1;
            case FLAG_CLOTH, CARPET, TENT_CLOTH -> (facing & 15) + 1;
            case DOOR_LOWER, DOOR_UPPER -> (facing & Material.DOOR_IRON) != 0 ? IRON : 0;
            // (A garden's leaves by the tree: an azalea's lime, a spruce's or an acacia's green; a cherry's pink.)
            case GARDEN_LEAVES -> facing == Garden.AZALEA ? 6 : facing == Garden.SPRUCE || facing == Garden.ACACIA ? 14 : 0;
            default -> 0;
         };
      }

      this.tint[i] = (byte)t;
      this.shape[i] = (byte)s.ordinal();
      // (A bunk's end board, an open door: its leaf on the side of its facing, the hinge's way round, 0z.26.)
      boolean end = m == Material.BUNK_END_LOWER || m == Material.BUNK_END_UPPER;
      this.face[i] = (byte)(facing < 0 ? -1 : end ? ((facing & Material.HINGE_RIGHT) != 0 ? facing + 3 : facing + 1) & 3 : facing & 3);
   }

   /** The earth taken off (fill, grass, the land's surface): a part under the ground seen on its own. */
   void clearEarth() {
      for (int i = 0; i < this.cell.length; i++) {
         int m = this.cell[i] - 1;
         if (m == Material.FILL.ordinal() || m == Material.GRASS.ordinal() || m == Material.NATURAL.ordinal()) {
            this.cell[i] = 0;
         }
      }
   }

   /** The material at a block, null for air or outside the box. */
   Material at(int x, int y, int z) {
      int i = this.index(x, y, z);
      return i < 0 || this.cell[i] == 0 ? null : Material.values()[this.cell[i] - 1];
   }

   /** A part of the box, all its height: x0, z0 and its width and depth. */
   BenchPicture crop(int cx0, int cz0, int cw, int cd) {
      return this.crop(cx0, this.y0, cz0, cw, this.h, cd);
   }

   /** A part of the box: its corner and its width, height and depth, with the entities and signs in it. */
   BenchPicture crop(int cx0, int cy0, int cz0, int cw, int ch, int cd) {
      BenchPicture out = new BenchPicture(cx0, cy0, cz0, cw, ch, cd, this.climate);
      for (int x = cx0; x < cx0 + cw; x++) {
         for (int y = cy0; y < cy0 + ch; y++) {
            for (int z = cz0; z < cz0 + cd; z++) {
               int i = this.index(x, y, z);
               if (i >= 0) {
                  int o = out.index(x, y, z);
                  out.cell[o] = this.cell[i];
                  out.tint[o] = this.tint[i];
                  out.shape[o] = this.shape[i];
                  out.face[o] = this.face[i];
               }
            }
         }
      }

      for (ChunkWork.Thing t : this.things) {
         if (out.inside(t.x(), t.y(), t.z())) {
            out.things.add(t);
         }
      }

      for (ChunkWork.Board b : this.boards) {
         if (out.inside(b.x(), b.y(), b.z())) {
            out.boards.add(b);
         }
      }

      return out;
   }

   /** Whether any block stands between heights y and y1. */
   boolean any(int y, int y1) {
      for (int k = Math.max(y, this.y0); k <= Math.min(y1, this.y0 + this.h - 1); k++) {
         int from = (k - this.y0) * this.d * this.w;
         for (int i = from; i < from + this.d * this.w; i++) {
            if (this.cell[i] != 0) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether the colour table has a material in a climate. */
   static boolean coloured(Material m, Style.Climate climate) {
      return m == Material.AIR || SIDE[climate.ordinal()][m.ordinal()] >= 0;
   }

   /** Lays a chunk's work in: its columns' ground (the top and a few blocks of fill under it), then its blocks in order, its entities and signs. */
   void lay(ChunkWork work) {
      for (ChunkWork.Column c : work.columns) {
         this.ground(c.x(), c.z(), c.y(), c.top());
      }

      for (ChunkWork.Block b : work.blocks) {
         this.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
      }

      for (ChunkWork.Thing t : work.things) {
         if (this.inside(t.x(), t.y(), t.z())) {
            this.things.add(t);
         }
      }

      for (ChunkWork.Board b : work.boards) {
         if (this.inside(b.x(), b.y(), b.z())) {
            this.boards.add(b);
         }
      }
   }

   /** A column's ground: its top at y and fill under it, and nothing over it. */
   void ground(int x, int z, int y, Material top) {
      for (int k = this.y0; k < this.y0 + this.h; k++) {
         this.set(x, k, z, k == y ? top : k < y && k >= y - 4 ? Material.FILL : Material.AIR);
      }
   }

   private int colour(int m, boolean top) {
      int c = (top ? TOP : SIDE)[this.climate.ordinal()][m];
      return c < 0 ? MISSING : c;
   }

   /** A block's colour, its tint's where it has one. */
   private int colour(int i, int m, boolean top) {
      int t = this.tint[i];
      return t == IRON ? 0xc4c4c4 : t > 0 ? DYES[t - 1] : this.colour(m, top);
   }

   private static int shade(int rgb, double f) {
      int r = (int)Math.min(255, Math.round(((rgb >> 16) & 255) * f));
      int g = (int)Math.min(255, Math.round(((rgb >> 8) & 255) * f));
      int b = (int)Math.min(255, Math.round((rgb & 255) * f));
      return (r << 16) | (g << 8) | b;
   }

   /** Whether a block hides the face of its neighbour. */
   private boolean opaque(Material m) {
      return m != null && !THIN.contains(m);
   }

   /**
    * The isometric picture seen from a corner (`view` 0: from the south-east, the +x and +z faces seen; 1 south-west; 2
    * north-west; 3 north-east), everything over `cut` taken off (the cut blocks' tops darker), at `a` pixels a block's half
    * width (even).
    */
   BufferedImage iso(int view, int cut, int a) {
      int hh = Math.max(0, Math.min(this.h, cut - this.y0 + 1));
      int n = this.w * hh * this.d;
      int[] top = new int[n];
      int[] side = new int[n];
      boolean[] solid = new boolean[n];
      for (int y = 0; y < hh; y++) {
         for (int z = 0; z < this.d; z++) {
            for (int x = 0; x < this.w; x++) {
               int i = (y * this.d + z) * this.w + x;
               Material m = this.at(this.x0 + x, this.y0 + y, this.z0 + z);
               if (m == null) {
                  continue;
               }

               boolean cutTop = y == hh - 1 && this.opaque(this.at(this.x0 + x, this.y0 + y + 1, this.z0 + z));
               top[i] = 0xff000000 | shade(this.colour(i, m.ordinal(), true), cutTop ? 0.62 : 1.0);
               side[i] = 0xff000000 | this.colour(i, m.ordinal(), false);
               solid[i] = this.opaque(m);
            }
         }
      }

      return paint(this.w, hh, this.d, top, side, solid, view, a, a >= 6 ? 1 : 0);
   }

   /**
    * The close look: the same isometric picture at a quarter block's scale, each block in its shape and the entities and
    * signs drawn, at `a` pixels a small cell's half width (even).
    */
   BufferedImage isoFine(int view, int cut, int a) {
      int[][] fine = this.fine(cut);
      int hh = Math.max(0, Math.min(this.h, cut - this.y0 + 1));
      boolean[] solid = new boolean[fine[0].length];
      for (int i = 0; i < solid.length; i++) {
         solid[i] = fine[0][i] != 0;
      }

      return paint(this.w * 4, hh * 4, this.d * 4, fine[0], fine[1], solid, view, a, 4);
   }

   /**
    * Paints a grid of cells (top and side colours, 0 for none; `solid`: hides its neighbours' faces) as seen from a corner,
    * far to near, at `a` pixels a cell's half width, trimmed to what is drawn. `grid`: faint lines every so many cells (0
    * none), so blocks show in a close look.
    */
   private static BufferedImage paint(int w, int h, int d, int[] top, int[] side, boolean[] solid, int view, int a, int grid) {
      int uu = view % 2 == 0 ? w : d;
      int vv = view % 2 == 0 ? d : w;
      int width = (uu + vv) * a;
      int height = (uu + vv) * a / 2 + h * a + a;
      int[] px = new int[width * height];
      Arrays.fill(px, BACKGROUND);
      // The sprite of one cell: 0 nothing, 1 its top, 2 its left (+v) face, 3 its right (+u) face.
      int s = 2 * a;
      byte[] mask = new byte[s * s];
      for (int j = 0; j < s; j++) {
         for (int i = 0; i < s; i++) {
            double x = i + 0.5;
            double y = j + 0.5;
            if (Math.abs(x - a) / a + Math.abs(y - a / 2.0) / (a / 2.0) <= 1.0) {
               mask[j * s + i] = 1;
            } else if (x < a && y >= a / 2.0 + x / 2.0 && y <= 1.5 * a + x / 2.0) {
               mask[j * s + i] = 2;
            } else if (x >= a && y >= a - (x - a) / 2.0 && y <= 2.0 * a - (x - a) / 2.0) {
               mask[j * s + i] = 3;
            }
         }
      }

      int top1 = h - 1;
      // Far to near: by u + v + y.
      for (int sum = 0; sum <= uu + vv + top1; sum++) {
         for (int y = 0; y <= top1 && y <= sum; y++) {
            for (int u = Math.max(0, sum - y - (vv - 1)); u < uu && u <= sum - y; u++) {
               int v = sum - y - u;
               int[] xz = unrotate(view, w, d, u, v);
               int i = (y * d + xz[1]) * w + xz[0];
               if (top[i] == 0) {
                  continue;
               }

               boolean showTop = y == top1 || !solid[i + w * d];
               int[] l = unrotate(view, w, d, u, v + 1);
               int[] r = unrotate(view, w, d, u + 1, v);
               boolean showLeft = v + 1 >= vv || !solid[(y * d + l[1]) * w + l[0]];
               boolean showRight = u + 1 >= uu || !solid[(y * d + r[1]) * w + r[0]];
               if (!showTop && !showLeft && !showRight) {
                  continue;
               }

               int cTop = top[i] & 0xffffff;
               int cLeft = shade(side[i] & 0xffffff, 0.68);
               int cRight = shade(side[i] & 0xffffff, 0.84);
               // (The faint lines: round every cell in a block's picture, round every block in a close look.)
               boolean[] lines = {grid == 1 || grid > 1 && u % grid == grid - 1, grid == 1 || grid > 1 && v % grid == grid - 1,
                  grid == 1 || grid > 1 && y % grid == 0, grid == 1 || grid > 1 && u % grid == 0, grid == 1 || grid > 1 && v % grid == 0};
               int ox = (u - v - 1) * a + vv * a;
               int oy = (u + v) * a / 2 + (top1 - y) * a;
               for (int j = 0; j < s; j++) {
                  int py = oy + j;
                  if (py < 0 || py >= height) {
                     continue;
                  }

                  for (int k = 0; k < s; k++) {
                     int f = mask[j * s + k];
                     int pxX = ox + k;
                     if (f == 0 || pxX < 0 || pxX >= width) {
                        continue;
                     }

                     int c;
                     if (f == 1 && showTop) {
                        c = cTop;
                     } else if (f == 2 && showLeft) {
                        c = cLeft;
                     } else if (f == 3 && showRight) {
                        c = cRight;
                     } else {
                        continue;
                     }

                     if (grid > 0 && edge(f, k, j, a, lines)) {
                        c = shade(c, 0.86);
                     }

                     px[py * width + pxX] = c;
                  }
               }
            }
         }
      }

      // (Trimmed to what is drawn, a margin round it: the sky over the box's far corner left off.)
      int bx0 = width;
      int by0 = height;
      int bx1 = -1;
      int by1 = -1;
      for (int y = 0; y < height; y++) {
         for (int x = 0; x < width; x++) {
            if (px[y * width + x] != BACKGROUND) {
               bx0 = Math.min(bx0, x);
               bx1 = Math.max(bx1, x);
               by0 = Math.min(by0, y);
               by1 = Math.max(by1, y);
            }
         }
      }

      if (bx1 < 0) {
         return new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
      }

      bx0 = Math.max(0, bx0 - 12);
      by0 = Math.max(0, by0 - 12);
      bx1 = Math.min(width - 1, bx1 + 12);
      by1 = Math.min(height - 1, by1 + 12);
      BufferedImage img = new BufferedImage(bx1 - bx0 + 1, by1 - by0 + 1, BufferedImage.TYPE_INT_RGB);
      img.setRGB(0, 0, bx1 - bx0 + 1, by1 - by0 + 1, px, by0 * width + bx0, width);
      return img;
   }

   /**
    * Whether a sprite pixel lies on a rim of its face where a line is drawn: the top's near edges (down-right at the cell's
    * +u end, down-left at its +v end), a side's foot (where a cell starts in height) and its far upright (where it starts in
    * u, for the left side, or in v, for the right). `lines`: {u ends, v ends, y starts, u starts, v starts} there.
    */
   private static boolean edge(int f, int i, int j, int a, boolean[] lines) {
      double x = i + 0.5;
      double y = j + 0.5;
      if (f == 1) {
         return lines[0] && x >= a && y > a / 2.0 + (2.0 * a - x) / 2.0 - 1.0 || lines[1] && x < a && y > a / 2.0 + x / 2.0 - 1.0;
      }

      if (f == 2) {
         return lines[2] && y > 1.5 * a + x / 2.0 - 1.0 || lines[3] && x < 1.0;
      }

      return lines[2] && y > 2.0 * a - (x - a) / 2.0 - 1.0 || lines[4] && x > 2.0 * a - 1.0;
   }

   /** A view's u, v back to a grid's x, z (w across, d deep). */
   private static int[] unrotate(int view, int w, int d, int u, int v) {
      return switch (view) {
         case 0 -> new int[]{u, v};
         case 1 -> new int[]{w - 1 - v, u};
         case 2 -> new int[]{w - 1 - u, d - 1 - v};
         default -> new int[]{v, d - 1 - u};
      };
   }

   /**
    * The box at a quarter block's scale up to `cut`: {top colours, side colours} of every small cell (0 for none), each
    * block in its shape, then the entities and signs.
    */
   private int[][] fine(int cut) {
      int hh = Math.max(0, Math.min(this.h, cut - this.y0 + 1));
      int fw = this.w * 4;
      int fd = this.d * 4;
      int[] top = new int[fw * hh * 4 * fd];
      int[] side = new int[top.length];
      for (int y = 0; y < hh; y++) {
         for (int z = 0; z < this.d; z++) {
            for (int x = 0; x < this.w; x++) {
               int bi = (y * this.d + z) * this.w + x;
               if (this.cell[bi] == 0) {
                  continue;
               }

               Material m = Material.values()[this.cell[bi] - 1];
               boolean cutTop = y == hh - 1 && this.opaque(this.at(this.x0 + x, this.y0 + y + 1, this.z0 + z));
               int ct = 0xff000000 | shade(this.colour(bi, m.ordinal(), true), cutTop ? 0.62 : 1.0);
               int cs = 0xff000000 | this.colour(bi, m.ordinal(), false);
               int kind = kind(m);
               int f = this.face[bi];
               Material.Shape sh = Material.Shape.values()[this.shape[bi]];
               boolean[] arms = new boolean[4];
               if (kind == POST || kind == WALLPOST || kind == PANE) {
                  for (int k = 0; k < 4; k++) {
                     Material o = this.at(this.x0 + x + WAYS[k][0], this.y0 + y, this.z0 + z + WAYS[k][1]);
                     int ok = o == null ? -1 : kind(o);
                     arms[k] = o != null && (ok == CUBE && this.opaque(o) || (kind == PANE ? ok == PANE : ok == POST || ok == WALLPOST));
                  }
               }

               for (int j = 0; j < 4; j++) {
                  for (int k = 0; k < 4; k++) {
                     for (int i = 0; i < 4; i++) {
                        if (filled(kind, sh, m, f, arms, i, j, k)) {
                           int fi = ((y * 4 + j) * fd + z * 4 + k) * fw + x * 4 + i;
                           top[fi] = ct;
                           side[fi] = cs;
                        }
                     }
                  }
               }
            }
         }
      }

      int[][] grid = {top, side};
      for (ChunkWork.Thing t : this.things) {
         this.thing(grid, t, hh);
      }

      for (ChunkWork.Board b : this.boards) {
         // (A sign on the wall behind its place, half a block high: planks.)
         int wall = (b.facing() + 2) % 4;
         for (int j = 1; j <= 2; j++) {
            for (int q = 0; q < 4; q++) {
               this.panel(grid, hh, b.x(), b.y(), b.z(), wall, q, j, 0xff8a6a40);
            }
         }
      }

      return grid;
   }

   /** The close look's shape of a material. */
   private static int kind(Material m) {
      return POSTS.contains(m) ? POST : WALLS.contains(m) ? WALLPOST : PANES.contains(m) ? PANE : PANELS.contains(m) ? PANEL : m == Material.VINE ? ON_FACE
         : LOWS.contains(m) ? LOW : HALVES.contains(m) ? HALF : CHESTS.contains(m) ? CHEST : SMALLS.contains(m) ? SMALL
         : m == Material.LANTERN_HANGING ? HANGING : PLANTS.contains(m) ? PLANT : m == Material.BUTTON ? BUTTON : CUBE;
   }

   /** Whether small cell i, j, k (x, up, z, 0 to 3) of a block is filled, by its shape, facing (-1 none) and joined sides. */
   private static boolean filled(int kind, Material.Shape sh, Material m, int f, boolean[] arms, int i, int j, int k) {
      boolean mid = i >= 1 && i <= 2 && k >= 1 && k <= 2;
      return switch (kind) {
         case POST, WALLPOST, PANE -> {
            if (mid) {
               yield true;
            }

            if (kind == POST && (j == 0 || j == 3 || m == Material.CHAIN || m == Material.ROOF_FINIAL)) {
               yield false;
            }

            if (kind == WALLPOST && j == 3) {
               yield false;
            }

            yield arms[0] && i >= 1 && i <= 2 && k < 1 || arms[2] && i >= 1 && i <= 2 && k > 2 || arms[1] && k >= 1 && k <= 2 && i > 2
               || arms[3] && k >= 1 && k <= 2 && i < 1;
         }
         // (A door, a ladder, a banner, a shutter: a panel on the side away from the way it faces.)
         case PANEL -> f < 0 ? k == 0 : f == 0 ? k == 3 : f == 1 ? i == 0 : f == 2 ? k == 0 : i == 3;
         case ON_FACE -> f < 0 ? k == 0 : f == 0 ? k == 0 : f == 1 ? i == 3 : f == 2 ? k == 3 : i == 0;
         case LOW -> j == 0;
         case HALF -> j < 2;
         case CHEST -> j < 3 && i < 4 && k < 4;
         case SMALL -> mid && (m == Material.TORCH ? j < 3 : m == Material.CANDLE ? j == 0 : j < 2);
         case HANGING -> mid && (j == 1 || j == 2);
         case PLANT -> (i == k || i == 3 - k) && j < 3;
         case BUTTON -> j >= 1 && j <= 2 && (f == 0 || f == 2 ? i >= 1 && i <= 2 && k == (f == 0 ? 3 : 0) : k >= 1 && k <= 2 && i == (f == 1 ? 0 : 3));
         default -> switch (sh) {
            case SLAB -> j < 2;
            case SLAB_TOP -> j >= 2;
            case STAIRS -> j < 2 || half(f, i, k);
            case STAIRS_TOP -> j >= 2 || half(f, i, k);
            default -> true;
         };
      };
   }

   /** Whether a small cell lies in a block's half toward a way (a stair's high back). */
   private static boolean half(int f, int i, int k) {
      return f < 0 || (f == 0 ? k < 2 : f == 1 ? i >= 2 : f == 2 ? k >= 2 : i < 2);
   }

   /** Sets a small cell (block x, y, z; small i, j, k) of the close look, when in the box and under the cut. */
   private void put(int[][] grid, int hh, int x, int y, int z, int i, int j, int k, int rgb) {
      int fx = (x - this.x0) * 4 + i;
      int fy = (y - this.y0) * 4 + j;
      int fz = (z - this.z0) * 4 + k;
      int fw = this.w * 4;
      int fd = this.d * 4;
      if (fx < 0 || fz < 0 || fy < 0 || fx >= fw || fz >= fd || fy >= hh * 4) {
         return;
      }

      int fi = (fy * fd + fz) * fw + fx;
      grid[0][fi] = rgb;
      grid[1][fi] = rgb;
   }

   /** A panel's small cell on the side `wall` (0 north to 3 west) of a block: q across the side, j up. */
   private void panel(int[][] grid, int hh, int x, int y, int z, int wall, int q, int j, int rgb) {
      int i = wall == 1 ? 3 : wall == 3 ? 0 : q;
      int k = wall == 0 ? 0 : wall == 2 ? 3 : q;
      this.put(grid, hh, x, y, z, i, j, k, rgb);
   }

   /** An entity in the close look: an armour stand, a horse (or another beast), a painting, an item frame. */
   private void thing(int[][] grid, ChunkWork.Thing t, int hh) {
      int f = Math.floorMod(t.facing(), 4);
      int[] along = WAYS[f];
      int[] across = WAYS[(f + 1) % 4];
      int cx = (t.x() - this.x0) * 4 + 2;
      int cz = (t.z() - this.z0) * 4 + 2;
      int by = (t.y() - this.y0) * 4;
      switch (t.kind()) {
         case ChunkWork.Thing.STAND -> {
            // A post with shoulders, in iron armour, two blocks high.
            int iron = 0xffb8b8b8;
            for (int j = 0; j < 8; j++) {
               for (int a = -1; a <= 0; a++) {
                  for (int b = -1; b <= 0; b++) {
                     this.fineAt(grid, hh, cx + a, by + j, cz + b, j >= 6 ? 0xffcfcfcf : iron);
                  }
               }
            }

            // (Its shoulders across the way it looks.)
            boolean acrossX = across[0] != 0;
            for (int c = -2; c <= 1; c++) {
               for (int b = -1; b <= 0; b++) {
                  for (int j = 4; j <= 5; j++) {
                     this.fineAt(grid, hh, cx + (acrossX ? c : b), by + j, cz + (acrossX ? b : c), iron);
                  }
               }
            }
         }
         case ChunkWork.Thing.ANIMAL -> {
            // A horse: a body on four legs, its neck and head forward; another beast a smaller body.
            boolean horse = t.item() == ChunkWork.Thing.HORSE;
            int coat = horse ? 0xff2a2420 : t.item() == ChunkWork.Thing.COW ? 0xff3a2a20 : t.item() == ChunkWork.Thing.CHICKEN ? 0xffe8e8e0 : 0xffe0e0d8;
            int from = horse ? -3 : -1;
            int to = horse ? 2 : 1;
            int low = horse ? 3 : 1;
            int high = horse ? 5 : 2;
            for (int a = from; a <= to; a++) {
               for (int c = -1; c <= 0; c++) {
                  for (int j = 0; j <= high; j++) {
                     boolean body = j >= low;
                     boolean leg = (a == from || a == to) && j < low;
                     if (body || leg) {
                        this.fineAt(grid, hh, cx + along[0] * a + across[0] * c, by + j, cz + along[1] * a + across[1] * c, coat);
                     }
                  }
               }
            }

            if (horse) {
               for (int a = 3; a <= 4; a++) {
                  for (int c = -1; c <= 0; c++) {
                     for (int j = 5; j <= 7; j++) {
                        if (a == 3 || j >= 6) {
                           this.fineAt(grid, hh, cx + along[0] * a + across[0] * c, by + j, cz + along[1] * a + across[1] * c, coat);
                        }
                     }
                  }
               }
            }
         }
         case ChunkWork.Thing.PAINTING, ChunkWork.Thing.FRAME -> {
            // On the wall behind its place: a painting a block's panel (a frame round a picture), a frame a small one.
            int wall = (f + 2) % 4;
            boolean painting = t.kind() == ChunkWork.Thing.PAINTING;
            for (int q = 0; q < 4; q++) {
               for (int j = 0; j < 4; j++) {
                  boolean rim = q == 0 || q == 3 || j == 0 || j == 3;
                  if (painting) {
                     this.panel(grid, hh, t.x(), t.y(), t.z(), wall, q, j, rim ? 0xff7a5a34 : 0xff5a7e9a);
                  } else if (!rim) {
                     this.panel(grid, hh, t.x(), t.y(), t.z(), wall, q, j, 0xff8b5a2b);
                  }
               }
            }
         }
         default -> {
         }
      }
   }

   /** Sets a small cell by its place in the close look's grid. */
   private void fineAt(int[][] grid, int hh, int fx, int fy, int fz, int rgb) {
      int fw = this.w * 4;
      int fd = this.d * 4;
      if (fx < 0 || fz < 0 || fy < 0 || fx >= fw || fz >= fd || fy >= hh * 4) {
         return;
      }

      int fi = (fy * fd + fz) * fw + fx;
      grid[0][fi] = rgb;
      grid[1][fi] = rgb;
   }

   /**
    * The top-down plan cut at `cut` (north up), looking down to `low`: each column's highest block, the cut ones (walls
    * standing through the cut) dark, the deeper ones fading; nothing there, pale. `p` pixels a block.
    */
   BufferedImage plan(int cut, int low, int p) {
      BufferedImage img = new BufferedImage(this.w * p, this.d * p, BufferedImage.TYPE_INT_RGB);
      int[] px = new int[this.w * p * this.d * p];
      for (int i = 0; i < this.w; i++) {
         for (int k = 0; k < this.d; k++) {
            int c = 0xf4f1ea;
            for (int y = cut; y >= low; y--) {
               Material m = this.at(this.x0 + i, y, this.z0 + k);
               if (m == null) {
                  continue;
               }

               int rgb = this.colour(this.index(this.x0 + i, y, this.z0 + k), m.ordinal(), true);
               boolean through = y == cut && this.opaque(this.at(this.x0 + i, y + 1, this.z0 + k));
               c = through ? shade(rgb, 0.42) : shade(rgb, Math.max(0.5, 1.0 - 0.07 * (cut - y)));
               break;
            }

            for (int a = 0; a < p; a++) {
               for (int b = 0; b < p; b++) {
                  px[(k * p + b) * this.w * p + i * p + a] = c;
               }
            }
         }
      }

      img.setRGB(0, 0, this.w * p, this.d * p, px, 0, this.w * p);
      return img;
   }

   /**
    * The close look's plan: as `plan`, at a quarter block's scale with the blocks in their shapes and the entities and
    * signs, `p` pixels a small cell, a faint line round every block.
    */
   BufferedImage planFine(int cut, int low, int p) {
      int[][] fine = this.fine(cut);
      int hh = Math.max(0, Math.min(this.h, cut - this.y0 + 1));
      int fw = this.w * 4;
      int fd = this.d * 4;
      int fLow = Math.max(0, (low - this.y0) * 4);
      BufferedImage img = new BufferedImage(fw * p, fd * p, BufferedImage.TYPE_INT_RGB);
      int[] px = new int[fw * p * fd * p];
      for (int i = 0; i < fw; i++) {
         for (int k = 0; k < fd; k++) {
            int c = 0xf4f1ea;
            for (int y = hh * 4 - 1; y >= fLow; y--) {
               int rgb = fine[0][(y * fd + k) * fw + i];
               if (rgb == 0) {
                  continue;
               }

               boolean through = y == hh * 4 - 1;
               c = through ? shade(rgb & 0xffffff, 0.42) : shade(rgb & 0xffffff, Math.max(0.5, 1.0 - 0.02 * (hh * 4 - 1 - y)));
               break;
            }

            for (int a = 0; a < p; a++) {
               for (int b = 0; b < p; b++) {
                  boolean line = i % 4 == 0 && a == 0 || k % 4 == 0 && b == 0;
                  px[(k * p + b) * fw * p + i * p + a] = line ? shade(c, 0.88) : c;
               }
            }
         }
      }

      img.setRGB(0, 0, fw * p, fd * p, px, 0, fw * p);
      return img;
   }

   /** A picture scaled down to a width (smoothly). */
   static BufferedImage scaled(BufferedImage img, int width) {
      int height = Math.max(1, img.getHeight() * width / img.getWidth());
      BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.drawImage(img, 0, 0, width, height, null);
      g.dispose();
      return out;
   }

   /** A picture with a caption over it. */
   static BufferedImage captioned(BufferedImage img, String caption) {
      int bar = 26;
      BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight() + bar, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setColor(new Color(0x2b2622));
      g.fillRect(0, 0, out.getWidth(), bar);
      g.drawImage(img, 0, bar, null);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0xf0e6d0));
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
      g.drawString(caption, 8, 18);
      g.dispose();
      return out;
   }

   /** Pictures side by side in rows of `across`, each with its caption. */
   static BufferedImage sheet(List<BufferedImage> tiles, List<String> captions, int across, String title) {
      int tw = 0;
      int th = 0;
      for (BufferedImage t : tiles) {
         tw = Math.max(tw, t.getWidth());
         th = Math.max(th, t.getHeight() + 22);
      }

      int rows = (tiles.size() + across - 1) / across;
      int head = 34;
      BufferedImage out = new BufferedImage(Math.max(1, across * (tw + 8) + 8), head + rows * (th + 8) + 8, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setColor(new Color(0xd8d2c4));
      g.fillRect(0, 0, out.getWidth(), out.getHeight());
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2622));
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
      g.drawString(title, 10, 24);
      g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
      for (int t = 0; t < tiles.size(); t++) {
         int x = 8 + (t % across) * (tw + 8);
         int y = head + (t / across) * (th + 8);
         g.drawString(captions.get(t), x + 2, y + 15);
         g.drawImage(tiles.get(t), x, y + 22, null);
      }

      g.dispose();
      return out;
   }
}
