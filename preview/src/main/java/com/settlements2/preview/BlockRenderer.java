/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;

/**
 * M4: what the mod will build, block by block, seen from above: every chunk of the settlement laid out as in game
 * (on the synthetic land), each column coloured by its topmost block and shaded by height.
 */
public final class BlockRenderer {
   private static final Map<Material, Integer> COLOURS = new EnumMap<>(Material.class);

   static {
      COLOURS.put(Material.NATURAL, 0x7fa65a);
      COLOURS.put(Material.GRASS, 0x8fb866);
      COLOURS.put(Material.FILL, 0x8b6f47);
      COLOURS.put(Material.DIRT_PATH, 0xb59b6a);
      COLOURS.put(Material.GRAVEL, 0x9f9a92);
      COLOURS.put(Material.COBBLE, 0x7f7f7f);
      COLOURS.put(Material.PAVING, 0xb7b2a8);
      COLOURS.put(Material.FOUNDATION, 0x8a8278);
      COLOURS.put(Material.FOUNDATION_LANDMARK, 0xa89a86);
      COLOURS.put(Material.MARKER, 0xa0582d);
      COLOURS.put(Material.MARKER_LANDMARK, 0xd4af37);
      COLOURS.put(Material.MARKER_SHED, 0x8b6b45);
      COLOURS.put(Material.WALL, 0x55565a);
      COLOURS.put(Material.WALKWAY, 0x86878b);
      COLOURS.put(Material.WALL_DARK, 0x3f4045);
      COLOURS.put(Material.LADDER, 0x9b7a4a);
      COLOURS.put(Material.PORTCULLIS, 0x5a5a5a);
      COLOURS.put(Material.ROOF, 0x4a3426);
      COLOURS.put(Material.ROOF_DARK, 0x3a3a40);
      COLOURS.put(Material.WORKSTATION, 0x8a6a3a);
      COLOURS.put(Material.BANNER, 0xb02e26);
      COLOURS.put(Material.FLAG_CLOTH, 0xb02e26);
      COLOURS.put(Material.WALL_BANNER, 0xb02e26);
      COLOURS.put(Material.WALL_MOSSY, 0x6f7f62);
      COLOURS.put(Material.HOUSE_FLOOR, 0x6b5030);
      COLOURS.put(Material.HOUSE_WALL, 0x7a7a7a);
      COLOURS.put(Material.HOUSE_UPPER, 0xd8cfa8);
      COLOURS.put(Material.HOUSE_POST, 0x3d2a18);
      COLOURS.put(Material.WINDOW, 0xa8c8d8);
      COLOURS.put(Material.CHIMNEY, 0x96543c);
      COLOURS.put(Material.CAMPFIRE, 0xe07020);
      COLOURS.put(Material.BED_HEAD, 0xb02e26);
      COLOURS.put(Material.BED_FOOT, 0xe0e0e0);
      COLOURS.put(Material.CHEST, 0x9a6a2e);
      COLOURS.put(Material.FURNACE, 0x707070);
      COLOURS.put(Material.CRAFTING_TABLE, 0x8a5a2e);
      COLOURS.put(Material.BARREL, 0x7a5232);
      COLOURS.put(Material.TABLE, 0x6b4f2e);
      COLOURS.put(Material.TABLE_TOP, 0x6b4f2e);
      COLOURS.put(Material.LANTERN_HANGING, 0xe8c060);
      COLOURS.put(Material.HOUSE_WALL_RICH, 0x8a8a8a);
      COLOURS.put(Material.HOUSE_UPPER_RICH, 0x6b4f2e);
      COLOURS.put(Material.HOUSE_POST_RICH, 0x2e2010);
      COLOURS.put(Material.ROOF_EDGE, 0x3a2a18);
      COLOURS.put(Material.ROOF_LOG, 0x3d2a18);
      COLOURS.put(Material.ROOF_LOG_RICH, 0x2e2010);
      COLOURS.put(Material.ROOF_LOG_POOR, 0x6d5532);
      COLOURS.put(Material.ROOF_LOG_SHOP, 0xa0824d);
      COLOURS.put(Material.HOUSE_WALL_POOR, 0x6a6a6a);
      COLOURS.put(Material.VINE, 0x3f7a2a);
      COLOURS.put(Material.BUSH, 0x4a8a30);
      COLOURS.put(Material.ROOF_FINIAL, 0x2f2118);
      COLOURS.put(Material.LIGHTNING_ROD, 0xc06a4a);
      COLOURS.put(Material.CELLAR_FLOOR, 0x7a797a);
      COLOURS.put(Material.COBWEB, 0xe4e4e4);
      COLOURS.put(Material.RETAINING, 0x6e6a64);
      COLOURS.put(Material.PALISADE, 0x6b4f2f);
      COLOURS.put(Material.PALISADE_TIP, 0x4a3520);
      COLOURS.put(Material.PILLAGER_STAKE, 0x3e2b18);
      COLOURS.put(Material.PILLAGER_SPIKE, 0x2f2112);
      COLOURS.put(Material.PILLAGER_SPIKE_BAR, 0x8a8c8e);
      COLOURS.put(Material.OMINOUS_BANNER, 0xe8e8e8);
      COLOURS.put(Material.TENT_CLOTH, 0xb8473c);
      COLOURS.put(Material.COUNTER, 0x6b4f2e);
      COLOURS.put(Material.TIDE, 0x66705a);
      COLOURS.put(Material.BARNACLE, 0xc9c2b4);
      COLOURS.put(Material.BRIDGE, 0x9c8f7a);
      COLOURS.put(Material.BRIDGE_RAIL, 0x6f6658);
      COLOURS.put(Material.LAMP_POST, 0x2b2b2b);
      COLOURS.put(Material.LANTERN, 0xffd34d);
      COLOURS.put(Material.DOCK, 0xa8824f);
      COLOURS.put(Material.DOCK_POST, 0x5e4426);
      COLOURS.put(Material.GATE_LEAF, 0x9a7444);
      COLOURS.put(Material.DOOR_LOWER, 0x4a3420);
      COLOURS.put(Material.DOOR_UPPER, 0x4a3420);
      COLOURS.put(Material.GATE_FRAME, 0x4e3a24);
      COLOURS.put(Material.TIMBER, 0x8a6a3e);
      COLOURS.put(Material.TIMBER_POST, 0x6b5233);
      COLOURS.put(Material.TIMBER_RAIL, 0x6b5233);
      COLOURS.put(Material.STAIR, 0x6a6b70);
      COLOURS.put(Material.STAIR_WOOD, 0x9a7a4c);
      COLOURS.put(Material.STEP, 0x8d8e92);
      COLOURS.put(Material.STEP_WOOD, 0x9a7a4c);
      COLOURS.put(Material.BUTTRESS_LOG, 0x4e3a24);
      COLOURS.put(Material.FARMLAND, 0x6b4a2b);
      COLOURS.put(Material.HAY, 0xd8b93c);
      COLOURS.put(Material.WATER, 0x3f76e4);
      COLOURS.put(Material.CROP, 0xc9b24a);
   }

   private BlockRenderer() {
   }

   /** The land as it is, for previews: the ground at each column's middle, water where the terrain has it. */
   public static RealGround real(TerrainSource terrain) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** Renders the square of blocks [x0, x0 + span) x [z0, z0 + span) at `px` pixels per block. */
   public static BufferedImage render(BuildPlan plan, TerrainSource terrain, int x0, int z0, int span, int px) {
      RealGround real = real(terrain);
      int[] height = new int[span * span];
      int[] colour = new int[span * span];
      for (int i = 0; i < span; i++) {
         for (int j = 0; j < span; j++) {
            int x = x0 + i;
            int z = z0 + j;
            boolean wet = real.water(x, z);
            height[i * span + j] = wet ? (int)Math.round(terrain.waterSurface(x + 0.5, z + 0.5)) : real.ground(x, z);
            colour[i * span + j] = wet ? 0x5f8fa8 : 0x7fa65a;
         }
      }

      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x0 + span - 1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z0 + span - 1, 16); cz++) {
            ChunkWork work = plan.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               int i = c.x() - x0;
               int j = c.z() - z0;
               if (i >= 0 && j >= 0 && i < span && j < span) {
                  height[i * span + j] = c.y();
                  colour[i * span + j] = COLOURS.getOrDefault(c.top(), 0xff00ff);
               }
            }

            for (ChunkWork.Block bl : work.blocks) {
               int i = bl.x() - x0;
               int j = bl.z() - z0;
               if (i >= 0 && j >= 0 && i < span && j < span && bl.y() >= height[i * span + j] && bl.material() != Material.AIR) {
                  height[i * span + j] = bl.y();
                  int rgb = COLOURS.getOrDefault(bl.material(), 0xff00ff);
                  colour[i * span + j] = bl.shape() == Material.Shape.FULL ? rgb : mix(rgb, 0xffffff, 0.25);
               }
            }
         }
      }

      BufferedImage img = new BufferedImage(span * px, span * px, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < span; i++) {
         for (int j = 0; j < span; j++) {
            int h = height[i * span + j];
            int left = i > 0 ? height[(i - 1) * span + j] : h;
            int up = j > 0 ? height[i * span + j - 1] : h;
            double light = 0.82 + Math.max(-0.35, Math.min(0.35, (h - left + h - up) * 0.07));
            int rgb = shade(colour[i * span + j], light);
            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB(i * px + a, j * px + b, rgb);
               }
            }
         }
      }

      return img;
   }

   /**
    * A gate seen from outside the wall, face on: every block from the ground up within `half` blocks either side of
    * its middle, the nearest to the viewer drawn, the farther darker.
    */
   public static BufferedImage gate(BuildPlan plan, TerrainSource terrain, com.settlements2.core.world.WallLayout.Gate g, double outX, double outZ, int half,
      int px) {
      RealGround real = real(terrain);
      int gx = (int)Math.floor(g.x());
      int gz = (int)Math.floor(g.z());
      int y0 = g.floor() - 2;
      int rows = 22;
      int cols = half * 2 + 1;
      Map<Long, Material> blocks = new java.util.HashMap<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (int cx = Math.floorDiv(gx - half - 12, 16); cx <= Math.floorDiv(gx + half + 12, 16); cx++) {
         for (int cz = Math.floorDiv(gz - half - 12, 16); cz <= Math.floorDiv(gz + half + 12, 16); cz++) {
            if (!seen.add(((long)cx << 32) ^ (cz & 0xFFFFFFFFL))) {
               continue;
            }

            ChunkWork work = plan.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               for (int y = c.y() - 3; y <= c.y(); y++) {
                  blocks.put(key(c.x(), y, c.z()), c.top());
               }
            }

            for (ChunkWork.Block bl : work.blocks) {
               if (bl.material() != Material.AIR) {
                  blocks.put(key(bl.x(), bl.y(), bl.z()), bl.material());
               } else {
                  blocks.remove(key(bl.x(), bl.y(), bl.z()));
               }
            }
         }
      }

      // Looking in from outside, square to the wall: each column a line of sight across the wall, from 10 blocks out
      // to 10 in, `half` blocks either side of the gate's middle (left to right as seen).
      double rx = outZ;
      double rz = -outX;
      BufferedImage img = new BufferedImage(cols * px, rows * px, BufferedImage.TYPE_INT_RGB);
      for (int c = 0; c < cols; c++) {
         for (int r = 0; r < rows; r++) {
            int y = y0 + rows - 1 - r;
            int rgb = 0xa9c8e0;
            for (int d = 0; d <= 80; d++) {
               double t = 10.0 - d * 0.25;
               double sx = g.x() + outX * t - rx * (c - half);
               double sz = g.z() + outZ * t - rz * (c - half);
               int x = (int)Math.floor(sx);
               int z = (int)Math.floor(sz);
               Material m = blocks.get(key(x, y, z));
               if (m == null && y <= real.ground(x, z)) {
                  m = Material.NATURAL;
               }

               if (m != null) {
                  double f = 1.0 - 0.006 * d;
                  rgb = m == Material.DOOR_LOWER || m == Material.DOOR_UPPER ? shade(0x3f2814, f) : shade(COLOURS.getOrDefault(m, 0xff00ff), f);
                  break;
               }
            }

            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  boolean edge = a == 0 || b == 0;
                  img.setRGB(c * px + a, r * px + b, edge ? shade(rgb, 0.8) : rgb);
               }
            }
         }
      }

      return img;
   }

   /**
    * A cut straight down through the build along a line: from (x, z) along (dx, dz), `from` to `to` blocks, seen from
    * the side: the land (or the shaped ground), water, and every block the build puts there.
    */
   public static BufferedImage section(BuildPlan plan, TerrainSource terrain, double x, double z, double dx, double dz, int from, int to, int px) {
      RealGround real = real(terrain);
      int n = to - from + 1;
      int[] cx = new int[n];
      int[] cz = new int[n];
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      Map<Long, Material> blocks = new java.util.HashMap<>();
      Map<Long, Integer> floors = new java.util.HashMap<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      java.util.Set<Long> cut = new java.util.HashSet<>();
      for (int t = 0; t < n; t++) {
         cut.add(((long)(int)Math.floor(x + dx * (from + t)) << 32) ^ ((int)Math.floor(z + dz * (from + t)) & 0xFFFFFFFFL));
      }

      int tallest = Integer.MIN_VALUE;
      for (int t = 0; t < n; t++) {
         cx[t] = (int)Math.floor(x + dx * (from + t));
         cz[t] = (int)Math.floor(z + dz * (from + t));
         long chunk = ((long)Math.floorDiv(cx[t], 16) << 32) ^ (Math.floorDiv(cz[t], 16) & 0xFFFFFFFFL);
         if (seen.add(chunk)) {
            ChunkWork work = plan.chunk(Math.floorDiv(cx[t], 16), Math.floorDiv(cz[t], 16), real);
            for (ChunkWork.Column c : work.columns) {
               floors.put(((long)c.x() << 32) ^ (c.z() & 0xFFFFFFFFL), c.y());
               blocks.put(key(c.x(), c.y(), c.z()), c.top());
            }

            for (ChunkWork.Block b : work.blocks) {
               blocks.put(key(b.x(), b.y(), b.z()), b.material());
               if (cut.contains(((long)b.x() << 32) ^ (b.z() & 0xFFFFFFFFL))) {
                  tallest = Math.max(tallest, b.y());
               }
            }
         }

         int ground = floors.getOrDefault(((long)cx[t] << 32) ^ (cz[t] & 0xFFFFFFFFL), real.ground(cx[t], cz[t]));
         lo = Math.min(lo, Math.min(ground, real.ground(cx[t], cz[t])));
         hi = Math.max(hi, ground);
      }

      int y0 = lo - 3;
      // (As tall as what it cuts: a castle's ranges and roofs stand forty and more over the ground.)
      int rows = Math.max(hi - lo + 16, tallest == Integer.MIN_VALUE ? 0 : tallest - y0 + 4);
      BufferedImage img = new BufferedImage(n * px, rows * px, BufferedImage.TYPE_INT_RGB);
      for (int t = 0; t < n; t++) {
         int ground = floors.getOrDefault(((long)cx[t] << 32) ^ (cz[t] & 0xFFFFFFFFL), real.ground(cx[t], cz[t]));
         boolean wet = real.water(cx[t], cz[t]);
         int surface = wet ? (int)Math.round(terrain.waterSurface(cx[t] + 0.5, cz[t] + 0.5)) - 1 : Integer.MIN_VALUE;
         for (int r = 0; r < rows; r++) {
            int y = y0 + rows - 1 - r;
            Material m = blocks.get(key(cx[t], y, cz[t]));
            int rgb;
            if (m != null && m != Material.AIR) {
               rgb = m == Material.DOOR_LOWER || m == Material.DOOR_UPPER ? 0x3f2814 : COLOURS.getOrDefault(m, 0xff00ff);
            } else if (y <= ground) {
               rgb = y == ground ? 0x7fa65a : 0x8b6f47;
            } else if (y <= surface) {
               rgb = 0x5f8fa8;
            } else {
               rgb = 0xa9c8e0;
            }

            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB(t * px + a, r * px + b, a == 0 || b == 0 ? shade(rgb, 0.85) : rgb);
               }
            }
         }
      }

      return img;
   }

   /**
    * A wall seen from the water (0k.22, barnacles): along x, z + t * (dx, dz) for t from `from` to `to`, looking in along
    * (nx, nz) from `back` blocks out, each block the first built one met within `deep` blocks; water and air where none.
    */
   public static BufferedImage elevation(BuildPlan plan, TerrainSource terrain, int x, int z, int dx, int dz, int nx, int nz, int y0, int rows, int from,
      int to, int back, int deep, int px) {
      RealGround real = real(terrain);
      Map<Long, Material> blocks = new java.util.HashMap<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      int n = to - from + 1;
      for (int t = from; t <= to; t++) {
         for (int d = -back; d <= deep; d++) {
            int bx = x + dx * t + nx * d;
            int bz = z + dz * t + nz * d;
            long chunk = ((long)Math.floorDiv(bx, 16) << 32) ^ (Math.floorDiv(bz, 16) & 0xFFFFFFFFL);
            if (seen.add(chunk)) {
               for (ChunkWork.Block b : plan.chunk(Math.floorDiv(bx, 16), Math.floorDiv(bz, 16), real).blocks) {
                  blocks.put(key(b.x(), b.y(), b.z()), b.material());
               }
            }
         }
      }

      BufferedImage img = new BufferedImage(n * px, rows * px, BufferedImage.TYPE_INT_RGB);
      int sea = plan.seaTop(x - nx, z - nz);
      for (int t = from; t <= to; t++) {
         for (int r = 0; r < rows; r++) {
            int y = y0 + rows - 1 - r;
            int rgb = y <= sea ? 0x5f8fa8 : 0xa9c8e0;
            for (int d = -back; d <= deep; d++) {
               int bx = x + dx * t + nx * d;
               int bz = z + dz * t + nz * d;
               Material m = blocks.get(key(bx, y, bz));
               if (m != null && m != Material.AIR && m != Material.WATER) {
                  rgb = shade(COLOURS.getOrDefault(m, 0xff00ff), 1.0 - 0.08 * Math.max(0, d));
                  break;
               }

               if (y <= real.ground(bx, bz) && !real.water(bx, bz)) {
                  rgb = 0x8b6f47;
                  break;
               }
            }

            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB((t - from) * px + a, r * px + b, a == 0 || b == 0 ? shade(rgb, 0.85) : rgb);
               }
            }
         }
      }

      return img;
   }

   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   private static int shade(int rgb, double f) {
      int r = (int)Math.max(0, Math.min(255, ((rgb >> 16) & 255) * f));
      int g = (int)Math.max(0, Math.min(255, ((rgb >> 8) & 255) * f));
      int b = (int)Math.max(0, Math.min(255, (rgb & 255) * f));
      return r << 16 | g << 8 | b;
   }

   private static int mix(int a, int b, double t) {
      int r = (int)(((a >> 16) & 255) * (1.0 - t) + ((b >> 16) & 255) * t);
      int g = (int)(((a >> 8) & 255) * (1.0 - t) + ((b >> 8) & 255) * t);
      int bb = (int)((a & 255) * (1.0 - t) + (b & 255) * t);
      return r << 16 | g << 8 | bb;
   }
}
