/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoublePredicate;
import org.junit.jupiter.api.Test;

/**
 * Roads step 6c (docs/ROADS.md §11.15): the road bridges' blocks (BridgeChunk). A royal road over a river 40 wide and a
 * brook 3 wide, a trade road over a brook, lanes and a track on timber trestles (1h.19), and a trade road running slantwise over a river 20 wide: nothing outside the chunk
 * asked for; the deck over every point over the water; the water open under the arches (nothing between the water and
 * the arch's opening); the walk clear over the deck. Drawn from the emitted blocks, side on and end on, into
 * core/build/claude/renders/roads/bridge-*.png, to be judged.
 */
class BridgeChunkTest {
   static final double SURFACE = ProfileTest.SURFACE;

   /** A line from (0, z0) running (dx, dz) a block a step for `length`, over flat land at `ground` with water where `wet`. */
   private static RoadLine road(double ground, DoublePredicate wet, int length, RoadClass cls, double z0, double dx, double dz) {
      TerrainSource land = terrain(ground, wet, dx, dz, z0);
      List<double[]> line = new ArrayList<>();
      for (int s = 0; s <= length; s++) {
         line.add(new double[]{s * dx, z0 + s * dz});
      }

      return Profile.of(line, land, cls, Double.NaN, Double.NaN);
   }

   /** The land: the water where `wet` says of the distance along the line's way (a river square across it). */
   private static TerrainSource terrain(double ground, DoublePredicate wet, double dx, double dz, double z0) {
      return new TerrainSource() {
         public double height(double x, double z) {
            return wet.test(x * dx + (z - z0) * dz) ? SURFACE - 3.0 : ground;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return wet.test(x * dx + (z - z0) * dz) ? SURFACE : Double.NaN;
         }
      };
   }

   private static RoadChunk.Land land(TerrainSource t) {
      return new RoadChunk.Land() {
         public int ground(int x, int z) {
            return (int)Math.floor(t.height(x + 0.5, z + 0.5));
         }

         public boolean water(int x, int z) {
            return t.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** Every block of the bridges over the chunks from cx0..cx1, cz0..cz1, each chunk asked alone. */
   private static Map<Long, ChunkWork.Block> build(List<RoadLine> lines, TerrainSource t, int cx0, int cx1, int cz0, int cz1, int[] outside) {
      Map<Long, ChunkWork.Block> all = new HashMap<>();
      for (int cx = cx0; cx <= cx1; cx++) {
         for (int cz = cz0; cz <= cz1; cz++) {
            for (BridgeChunk.Laid laid : BridgeChunk.chunk(lines, cx, cz, land(t), (x, z) -> false, (x, z) -> Style.Climate.TEMPERATE)) {
               for (ChunkWork.Block b : laid.blocks()) {
                  if (Math.floorDiv(b.x(), 16) != cx || Math.floorDiv(b.z(), 16) != cz) {
                     outside[0]++;
                  }

                  all.put(key(b.x(), b.y(), b.z()), b);
               }
            }
         }
      }

      return all;
   }

   static long key(int x, int y, int z) {
      return ((long)x & 0x3FFFFFL) << 42 | ((long)z & 0x3FFFFFL) << 20 | (long)y & 0xFFFFFL;
   }

   private static ChunkWork.Block at(Map<Long, ChunkWork.Block> all, int x, int y, int z) {
      return all.get(key(x, y, z));
   }

   @Test
   void royalRoadOverARiverAndABrook() {
      DoublePredicate wet = s -> s >= 300.0 && s < 340.0 || s >= 500.0 && s < 503.0;
      TerrainSource t = terrain(66.0, wet, 1.0, 0.0, 0.5);
      RoadLine r = road(66.0, wet, 700, RoadClass.ROYAL, 0.5, 1.0, 0.0);
      int[] outside = {0};
      Map<Long, ChunkWork.Block> all = build(List.of(r), t, -1, 44, -2, 1, outside);
      draw("royal-river", r, t, all, 240, 380, 0);
      draw("royal-brook", r, t, all, 470, 535, 0);
      end("royal-river", r, t, all, 320);
      end("royal-pier", r, t, all, pierAt(r));
      assertEquals(0, outside[0], "blocks outside the chunk asked for");
      check(r, t, all);
   }

   /**
    * LIST-39 1k.20 (the user's screenshots of 2026-11-14: every road bridge in a settlement's territory built as its two
    * bank ends): a royal road over a river 40 wide on a town's ground, the river the town's WATER ground, the banks its
    * NATURAL ground and a lot beside the road. Only the streets and lots are left to the town: the deck over every point
    * over the water.
    */
   @Test
   void aBridgeOverATownsWater() {
      DoublePredicate wet = s -> s >= 300.0 && s < 340.0;
      TerrainSource t = terrain(66.0, wet, 1.0, 0.0, 0.5);
      RoadLine r = road(66.0, wet, 700, RoadClass.ROYAL, 0.5, 1.0, 0.0);
      java.util.function.IntBinaryOperator kind = (x, z) -> wet.test(x + 0.5) ? com.settlements2.core.world.GroundPlan.WATER
         : z >= 8 ? com.settlements2.core.world.GroundPlan.LOT : com.settlements2.core.world.GroundPlan.NATURAL;
      Map<Long, ChunkWork.Block> all = new HashMap<>();
      int[] lotBlocks = {0};
      for (int cx = -1; cx <= 44; cx++) {
         for (int cz = -2; cz <= 1; cz++) {
            RoadChunk.Owner owner = (x, z) -> BridgeChunk.leftToTown((byte)kind.applyAsInt(x, z));
            for (BridgeChunk.Laid laid : BridgeChunk.chunk(List.of(r), cx, cz, land(t), owner, (x, z) -> Style.Climate.TEMPERATE)) {
               for (ChunkWork.Block b : laid.blocks()) {
                  all.put(key(b.x(), b.y(), b.z()), b);
                  lotBlocks[0] += kind.applyAsInt(b.x(), b.z()) == com.settlements2.core.world.GroundPlan.LOT ? 1 : 0;
               }
            }
         }
      }

      assertEquals(0, lotBlocks[0], "nothing of the bridge on the town's lot");
      check(r, t, all);
      assertTrue(!BridgeChunk.leftToTown(com.settlements2.core.world.GroundPlan.WATER), "the town's water is the bridge's");
   }

   @Test
   void aTradeRoadOverABrook() {
      // (Was a lane's: a lane's is timber now, 1h.19.)
      DoublePredicate wet = s -> s >= 100.0 && s < 103.0;
      TerrainSource t = terrain(66.0, wet, 1.0, 0.0, 0.5);
      RoadLine r = road(66.0, wet, 200, RoadClass.TRADE, 0.5, 1.0, 0.0);
      int[] outside = {0};
      Map<Long, ChunkWork.Block> all = build(List.of(r), t, -1, 13, -1, 0, outside);
      draw("trade-brook", r, t, all, 75, 128, 0);
      assertEquals(0, outside[0]);
      check(r, t, all);
   }

   @Test
   void timberTrestles() {
      // The 36th list's 1h.19: a lane over a stream 7 wide and a track over a brook 3 wide, and a slantwise lane over 5, on
      // timber trestles: a plank deck over every point over the water, posts down to the bed and beams, a fence along both
      // edges with lanterns, no stone; the walk clear; the water open under the deck between the posts.
      Object[][] cases = {{RoadClass.LANE, 7, 1.0, 0.0, "lane"}, {RoadClass.TRACK, 3, 1.0, 0.0, "track"}, {RoadClass.LANE, 5, Math.sqrt(0.5), Math.sqrt(0.5), "lane-slant"}};
      for (Object[] c : cases) {
         RoadClass cls = (RoadClass)c[0];
         int wide = (Integer)c[1];
         double dx = (Double)c[2];
         double dz = (Double)c[3];
         DoublePredicate wet = s -> s >= 100.0 && s < 100.0 + wide;
         TerrainSource t = terrain(66.0, wet, dx, dz, 0.5);
         RoadLine r = road(66.0, wet, 200, cls, 0.5, dx, dz);
         assertEquals(com.settlements2.core.world.StreetLayout.TIMBER, r.bridges().get(0).bridge().kind(), c[4] + ": timber");
         int[] outside = {0};
         Map<Long, ChunkWork.Block> all = build(List.of(r), t, -1, 13, -1, 13, outside);
         if (dz == 0.0) {
            draw("timber-" + c[4], r, t, all, 75, 128, 0);
            end("timber-" + c[4], r, t, all, 100 + wide / 2);
         }

         assertEquals(0, outside[0], c[4] + ": blocks outside the chunk asked for");
         Map<Material, Integer> count = new HashMap<>();
         for (ChunkWork.Block b : all.values()) {
            count.merge(b.material(), 1, Integer::sum);
         }

         int wetPoints = 0;
         int decked = 0;
         for (int i = 0; i < r.size(); i++) {
            if (r.flag[i] != Profile.WATER) {
               continue;
            }

            wetPoints++;
            int x = (int)Math.floor(r.x[i]);
            int z = (int)Math.floor(r.z[i]);
            int top = (int)Math.floor(r.y[i]);
            ChunkWork.Block deck = at(all, x, top, z);
            decked += deck != null && deck.material() == Material.DOCK ? 1 : 0;
            assertTrue(at(all, x, top + 2, z) == null || at(all, x, top + 2, z).material() == Material.AIR, c[4] + ": the walk clear over the deck at " + x + ", " + z);
            assertTrue(at(all, x, (int)Math.floor(SURFACE), z) == null || at(all, x, (int)Math.floor(SURFACE), z).material() == Material.DOCK_POST,
               c[4] + ": nothing but posts in the water at " + x + ", " + z);
         }

         System.out.println("BridgeChunkTest timber " + c[4] + ": " + wetPoints + " points over the water, " + decked + " decked; " + count);
         assertEquals(wetPoints, decked, c[4] + ": the plank deck over every point over the water");
         assertEquals(0, count.getOrDefault(Material.BRIDGE, 0) + count.getOrDefault(Material.BRIDGE_RAIL, 0) + count.getOrDefault(Material.LAMP_POST, 0),
            c[4] + ": no stone");
         assertTrue(count.getOrDefault(Material.DOCK_POST, 0) > 0, c[4] + ": posts");
         assertTrue(count.getOrDefault(Material.BEAM, 0) > 0, c[4] + ": beams");
         assertTrue(count.getOrDefault(Material.TIMBER_RAIL, 0) > 0, c[4] + ": a fence along its edges");
         assertTrue(count.getOrDefault(Material.LANTERN, 0) > 0, c[4] + ": lanterns");
      }
   }

   @Test
   void aSlantwiseTradeRoad() {
      double c = Math.sqrt(0.5);
      DoublePredicate wet = s -> s >= 150.0 && s < 170.0;
      TerrainSource t = terrain(66.0, wet, c, c, 0.5);
      RoadLine r = road(66.0, wet, 300, RoadClass.TRADE, 0.5, c, c);
      int[] outside = {0};
      Map<Long, ChunkWork.Block> all = build(List.of(r), t, -1, 14, -1, 14, outside);
      assertEquals(0, outside[0]);
      check(r, t, all);
   }

   /** The x of the middle of the first pier standing in the water. */
   private static int pierAt(RoadLine r) {
      for (RoadBridge b : r.bridges()) {
         for (int[] p : b.bridge().piers()) {
            int k = (p[0] + p[1]) / 2;
            if (b.wet(k)) {
               return (int)Math.floor(b.bridge().line().get(k)[0]);
            }
         }
      }

      return 0;
   }

   /** The deck over every point over the water, the water open under the arches, the walk clear. */
   private static void check(RoadLine r, TerrainSource t, Map<Long, ChunkWork.Block> all) {
      int wetPoints = 0;
      int decked = 0;
      int open = 0;
      int shut = 0;
      for (int i = 0; i < r.size(); i++) {
         if (r.flag[i] != Profile.WATER) {
            continue;
         }

         wetPoints++;
         int x = (int)Math.floor(r.x[i]);
         int z = (int)Math.floor(r.z[i]);
         int top = (int)Math.floor(r.y[i]);
         ChunkWork.Block deck = at(all, x, top, z);
         decked += deck != null && deck.material() == Material.BRIDGE ? 1 : 0;
         assertTrue(at(all, x, top + 2, z) == null || at(all, x, top + 2, z).material() == Material.AIR, "the walk clear over the deck at " + x + ", " + z);
         // Under the arches the water and a block over it open.
         for (RoadBridge b : r.bridges()) {
            if (i < b.from() || i > b.to()) {
               continue;
            }

            int k = i - b.from();
            // (Where the opening rises 2 or more over the water: an arch springs from the water at its piers' faces.)
            if (b.bridge().arch(k) != null && b.bridge().pier(k) == null && b.bridge().arch(k).top(k) >= b.surface() + 2.0) {
               boolean clear = at(all, x, b.surface(), z) == null && at(all, x, b.surface() + 1, z) == null;
               open += clear ? 1 : 0;
               shut += clear ? 0 : 1;
            }
         }
      }

      System.out.println("BridgeChunkTest " + r.cls + ": " + wetPoints + " points over the water, " + decked + " decked; under the arches " + open + " open, " + shut + " shut");
      assertEquals(wetPoints, decked, "the deck over every point over the water");
      assertEquals(0, shut, "the water open under the arches");
   }

   /** Side on (looking north, the nearest block of each column x, y over z), 6 pixels a block. */
   private static void draw(String name, RoadLine r, TerrainSource t, Map<Long, ChunkWork.Block> all, int fromX, int toX, int unused) {
      int s = 6;
      int y0 = 56;
      int y1 = 92;
      int w = (toX - fromX) * s;
      int h = (y1 - y0) * s;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      for (int x = fromX; x < toX; x++) {
         for (int y = y0; y < y1; y++) {
            Color c = new Color(200, 225, 245);
            for (int z = -8; z <= 8; z++) {
               ChunkWork.Block b = at(all, x, y, z);
               if (b != null && b.material() != Material.AIR) {
                  c = color(b);
                  break;
               }
            }

            if (c.getRed() == 200 && c.getGreen() == 225) {
               double ground = t.height(x + 0.5, 0.5);
               c = y <= ground ? new Color(120, 95, 60) : t.water(x + 0.5, 0.5) && y <= SURFACE ? new Color(60, 100, 200) : c;
            }

            g.setColor(c);
            g.fillRect((x - fromX) * s, (y1 - 1 - y) * s, s, s);
         }
      }

      g.dispose();
      save(name, img);
   }

   /** End on (looking along the road at x), a slice, 12 pixels a block. */
   private static void end(String name, RoadLine r, TerrainSource t, Map<Long, ChunkWork.Block> all, int x) {
      int s = 12;
      int y0 = 56;
      int y1 = 92;
      int w = 17 * s;
      int h = (y1 - y0) * s;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      for (int z = -8; z <= 8; z++) {
         for (int y = y0; y < y1; y++) {
            ChunkWork.Block b = at(all, x, y, z);
            Color c = b != null && b.material() != Material.AIR ? color(b)
               : t.water(x + 0.5, z + 0.5) && y <= SURFACE ? new Color(60, 100, 200) : y <= t.height(x + 0.5, z + 0.5) ? new Color(120, 95, 60) : new Color(200, 225, 245);
            g.setColor(c);
            g.fillRect((z + 8) * s, (y1 - 1 - y) * s, s, s);
         }
      }

      g.dispose();
      save(name + "-end", img);
   }

   private static Color color(ChunkWork.Block b) {
      return switch (b.material()) {
         case BRIDGE -> b.shape() == Material.Shape.SLAB ? new Color(170, 170, 170) : b.shape() == Material.Shape.STAIRS_TOP ? new Color(110, 110, 110)
            : new Color(140, 140, 140);
         case BRIDGE_RAIL -> new Color(80, 80, 80);
         case LANTERN -> new Color(255, 210, 60);
         case LAMP_POST -> new Color(90, 60, 30);
         case STAIR_WOOD -> new Color(150, 110, 60);
         case DOCK -> b.shape() == Material.Shape.SLAB ? new Color(200, 160, 100) : new Color(170, 130, 75);
         case DOCK_POST -> new Color(95, 65, 35);
         case BEAM -> new Color(120, 85, 45);
         case TIMBER_RAIL -> new Color(70, 50, 25);
         default -> Color.MAGENTA;
      };
   }

   private static void save(String name, BufferedImage img) {
      try {
         File dir = new File("build/claude/renders/roads");
         dir.mkdirs();
         javax.imageio.ImageIO.write(img, "png", new File(dir, "bridge-" + name + ".png"));
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }
   }
}
