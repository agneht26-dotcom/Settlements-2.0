/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.32/1h.33/1h.38 (the user's pick "band + worn apron, but band 3 blocks of mixing"): the two scenes of
 * the mock-ups (tools/claude/road_blend_mockup.py, docs/previews/road-blend/) from RoadChunk's own columns: a royal road
 * running into a settlement's ground (its street, a lot beside), and one passing a house's lot and the street round it.
 * The band: never a lot touched; every change on the settlement's ground a re-top; the land's top coming into the road's
 * paving only within the band, the road's paving going onto the street only within its column; some of both. The worn
 * funnel where the road runs into the street: worn re-tops there, the street's own path kept in its middle. Drawn top
 * down into core/build/claude/renders/roads/road-blend.png.
 */
class RoadBlendTest {
   /** The scenes' ground: the "into" settlement from x 0 on (|z| <= 20) with a lot; the "beside" house lot and its street. */
   static int town(int x, int z) {
      if (x >= 8 && x <= 20 && z >= 5 && z <= 15 || x >= -10 && x <= 10 && z >= 44 && z <= 52) {
         return RoadChunk.KEPT;
      }

      if (x >= 0 && x <= 60 && Math.abs(z) <= 20 || x >= -14 && x <= 14 && z >= 40 && z <= 57) {
         return RoadChunk.STREET;
      }

      return RoadChunk.FREE;
   }

   /** The settlements' ways: the "into" settlement's path on the road's line, the house's path down to the road. */
   static final List<List<double[]>> WAYS = List.of(List.of(new double[]{60.0, 0.0}, new double[]{12.0, 0.0}),
      List.of(new double[]{-0.5, 52.0}, new double[]{-0.5, 55.0}));

   static final RoadChunk.Land FLAT = new RoadChunk.Land() {
      @Override
      public int ground(int x, int z) {
         return 64;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   static RoadLine straight(double x0, double x1, double z) {
      int n = (int)Math.round(x1 - x0) + 1;
      double[] x = new double[n];
      double[] zs = new double[n];
      double[] y = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = x0 + i;
         zs[i] = z;
         y[i] = 64.0;
      }

      return new RoadLine(RoadClass.ROYAL, x, zs, y, y.clone(), new byte[n]);
   }

   static Map<Long, RoadChunk.Column> columns(List<RoadLine> lines, int minX, int minZ, int maxX, int maxZ) {
      Map<Long, RoadChunk.Column> cols = new HashMap<>();
      RoadChunk.Town town = RoadBlendTest::town;
      RoadChunk.Owner owner = (x, z) -> town(x, z) >= RoadChunk.STREET;
      for (int cx = Math.floorDiv(minX, 16); cx <= Math.floorDiv(maxX, 16); cx++) {
         for (int cz = Math.floorDiv(minZ, 16); cz <= Math.floorDiv(maxZ, 16); cz++) {
            for (RoadChunk.Column c : RoadChunk.chunk(lines, cx, cz, FLAT, owner, town, owner, WAYS, null, null)) {
               cols.put(key(c.x(), c.z()), c);
            }
         }
      }

      return cols;
   }

   static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   /** The distance from a column to the nearest column on the other side of the settlement's edge (owned or not). */
   static double across(int x, int z) {
      boolean mine = town(x, z) >= RoadChunk.STREET;
      double best = Double.MAX_VALUE;
      for (int a = -4; a <= 4; a++) {
         for (int b = -4; b <= 4; b++) {
            if (town(x + a, z + b) >= RoadChunk.STREET != mine) {
               best = Math.min(best, Math.hypot(a, b));
            }
         }
      }

      return best;
   }

   /** Whether a column lies in the "into" scene's worn funnel: the road's line enters the street at x 0 (seam x -0.5). */
   static boolean inFunnel(int x, int z) {
      return x >= -3 && x < 8 && Math.abs(z + 0.5) <= 6.0;
   }

   /** Whether a column lies in the "beside" scene's worn fan: the house's path (x -1 to 0) meeting the road at z 56.5. */
   static boolean inFan(int x, int z) {
      return x >= -4 && x <= 3 && z >= 50 && z <= 56;
   }

   @Test
   void bandAndFunnel() throws Exception {
      List<RoadLine> lines = List.of(straight(-80.0, 12.0, 0.0), straight(-80.0, 80.0, 60.0));
      int minX = -64;
      int minZ = -24;
      int maxX = 47;
      int maxZ = 71;
      Map<Long, RoadChunk.Column> cols = columns(lines, minX, minZ, maxX, maxZ);
      int kept = 0;
      int land = 0;
      int paved = 0;
      int worn = 0;
      int fan = 0;
      for (RoadChunk.Column c : cols.values()) {
         int t = town(c.x(), c.z());
         kept += t == RoadChunk.KEPT ? 1 : 0;
         if (t == RoadChunk.STREET) {
            assertTrue(c.retop(), "a street changed only by re-topping at " + c.x() + " " + c.z());
            if (inFunnel(c.x(), c.z())) {
               // (The funnel: worn, the settlement's own path left in its middle from PATH_KEEP in.)
               assertTrue(!(Math.abs(c.z() + 0.5) <= RoadChunk.PATH_HALF && c.x() + 1.0 >= RoadChunk.PATH_KEEP), "the path kept at " + c.x() + " " + c.z());
               worn++;
            } else if (inFan(c.x(), c.z()) && across(c.x(), c.z()) >= RoadChunk.BAND_TOWN + 0.5) {
               fan++;
            } else {
               assertTrue(across(c.x(), c.z()) < RoadChunk.BAND_TOWN + 0.5, "the road's paving on the street only in the band at " + c.x() + " " + c.z());
               paved++;
            }
         } else if (c.kind() == RoadChunk.PAVED && c.top() == RoadChunk.Top.LAND) {
            // (A royal road's paving is never the land's top but in the band.)
            assertTrue(across(c.x(), c.z()) < RoadChunk.BAND_ROAD + 0.5, "the land's top in the paving only in the band at " + c.x() + " " + c.z());
            land++;
         }
      }

      System.out.println("road blend: " + land + " paving columns the land's top, " + paved + " street columns the road's, " + worn
         + " street columns worn in the funnel, " + fan + " in the side path's fan; " + kept + " on a lot");
      assertEquals(0, kept, "no lot touched");
      assertTrue(land > 10 && paved > 5 && worn > 10 && fan > 4, "both sides mixed, the funnel and the fan worn: " + land + ", " + paved + ", " + worn + ", " + fan);
      draw(cols, minX, minZ, maxX, maxZ, new File("build/claude/renders/roads/road-blend.png"));
   }

   /**
    * LIST-38 1j.21 (the user: "road side inns are not connecting to the road very well, fix that."; the inn's wide dirt path
    * ended at a stone-brick lip and a one-block drop onto the road): where the house's path meets the road from the side on
    * land a block higher than the road, with the planned land 9 below the road across from it (a retaining wall's case;
    * low on both sides it is a causeway on banks since 1m.8, RoadChunk.CAUSEWAY, with no wall): no kerb or bank in
    * the path's mouth, the ground at the road's height by the road's edge, and no step of more than a block between
    * neighbouring columns along the path's line.
    */
   @Test
   void aSideWaysMouthJoinsTheRoadLevel() {
      RoadChunk.Land high = new RoadChunk.Land() {
         @Override
         public int ground(int x, int z) {
            return z <= 54 ? 65 : 64;
         }

         @Override
         public boolean water(int x, int z) {
            return false;
         }
      };
      com.settlements2.core.terrain.TerrainSource low = new com.settlements2.core.terrain.TerrainSource() {
         @Override
         public double height(double x, double z) {
            return z > 60.0 ? 55.0 : 64.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
      List<RoadLine> lines = List.of(straight(-80.0, 80.0, 60.0));
      RoadChunk.Town town = RoadBlendTest::town;
      RoadChunk.Owner owner = (x, z) -> town(x, z) >= RoadChunk.STREET;
      Map<Long, RoadChunk.Column> cols = new HashMap<>();
      for (int cx = -2; cx <= 1; cx++) {
         for (int cz = 2; cz <= 4; cz++) {
            for (RoadChunk.Column c : RoadChunk.chunk(lines, cx, cz, high, owner, town, owner, WAYS, null, low)) {
               cols.put(key(c.x(), c.z()), c);
            }
         }
      }

      // (The scene does make retaining walls beside the mouth, or the test proves nothing.)
      int walls = 0;
      for (RoadChunk.Column c : cols.values()) {
         walls += c.kind() == RoadChunk.KERB && Math.abs(c.x() + 0.5) > 5.0 ? 1 : 0;
      }

      Map<String, Integer> kinds = new java.util.TreeMap<>();
      for (RoadChunk.Column c : cols.values()) {
         if (Math.abs(c.x() + 0.5) > 5.0) {
            kinds.merge(c.kind() + (c.z() < 60 ? "n" : "s") + c.y(), 1, Integer::sum);
         }
      }

      assertTrue(walls > 10, "retaining walls beside the mouth: " + walls + " " + kinds);
      for (int x = -3; x <= 2; x++) {
         int last = Integer.MIN_VALUE;
         for (int z = 50; z <= 58; z++) {
            RoadChunk.Column c = cols.get(key(x, z));
            int y = c != null ? c.y() : high.ground(x, z);
            assertTrue(c == null || c.kind() != RoadChunk.KERB && c.kind() != RoadChunk.BANK, "no kerb or bank in the mouth at " + x + " " + z);
            assertTrue(last == Integer.MIN_VALUE || Math.abs(y - last) <= 1, "no step over a block at " + x + " " + z + ": " + last + " to " + y);
            last = y;
         }

         RoadChunk.Column at = cols.get(key(x, 56));
         assertEquals(64, at != null ? at.y() : high.ground(x, 56), "at the road's edge the road's height at " + x + " 56");
      }
   }

   /** The settlement's own top where the road leaves it: its path on the road's line and the house's path, grass, the lots. */
   static Color townTop(int x, int z) {
      int t = town(x, z);
      if (t == RoadChunk.KEPT) {
         return new Color(160, 120, 70);
      }

      if (t == RoadChunk.STREET && (x >= 0 && Math.abs(z + 0.5) <= 2.0 || x >= -1 && x <= 0 && z > 52)) {
         return new Color(150, 120, 70);
      }

      return new Color(95, 140, 60);
   }

   static Color top(RoadChunk.Top t, int x, int z) {
      return switch (t) {
         case STONE_BRICKS -> new Color(140, 140, 140);
         case CRACKED_STONE_BRICKS -> new Color(125, 125, 125);
         case MOSSY_STONE_BRICKS -> new Color(110, 125, 95);
         case COBBLESTONE, MOSSY_COBBLESTONE -> new Color(115, 115, 115);
         case ANDESITE -> new Color(160, 160, 155);
         case GRAVEL -> new Color(135, 125, 120);
         case COARSE_DIRT -> new Color(115, 80, 55);
         case DIRT_PATH -> new Color(150, 120, 70);
         default -> new Color(95, 140, 60);
      };
   }

   static void draw(Map<Long, RoadChunk.Column> cols, int minX, int minZ, int maxX, int maxZ, File out) throws Exception {
      int px = 6;
      BufferedImage img = new BufferedImage((maxX - minX + 1) * px, (maxZ - minZ + 1) * px, BufferedImage.TYPE_INT_RGB);
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            RoadChunk.Column c = cols.get(key(x, z));
            Color col = c == null ? town(x, z) == RoadChunk.FREE ? top(RoadChunk.Top.LAND, x, z) : townTop(x, z)
               : c.top() == RoadChunk.Top.LAND ? town(x, z) == RoadChunk.FREE ? top(RoadChunk.Top.LAND, x, z) : townTop(x, z) : top(c.top(), x, z);
            for (int a = 0; a < px; a++) {
               for (int b = 0; b < px; b++) {
                  img.setRGB((x - minX) * px + a, (z - minZ) * px + b, col.getRGB());
               }
            }
         }
      }

      out.getParentFile().mkdirs();
      javax.imageio.ImageIO.write(img, "png", out);
   }
}
