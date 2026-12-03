/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Roads step 7's furniture drawn block by block for the user (the rule to render and judge each structure): the royal
 * road's lamp (RoadFurniture.lamp's own blocks), a milestone, a junction's signpost and lamp, and the three looks offered
 * for the blank welcome board. Each beside a short piece of road, seen from the south-east; the blocks as boxes of their
 * real sizes (fences 4/16 wide, walls 8/16, signs 2/16 thick). `./gradlew :core:castleBench --tests "*RoadFurnitureRender"`;
 * into build/claude/renders/roads/furniture.png.
 */
@Tag("bench")
class RoadFurnitureRender {
   /** A box in blocks, its colour. */
   record Box(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
   }

   static final int S = 36;
   static final int GRASS = 0x6d9b3c;
   static final int ROAD = 0x8c8c8c;
   static final int GRAVEL = 0x8b847d;
   static final int PATH = 0x9c7f48;
   static final int STONE = 0x858585;
   static final int CHISELED = 0xa8a8a8;
   static final int WALLSTONE = 0x777777;
   static final int DARK_OAK = 0x45301d;
   static final int SPRUCE = 0x6e4f30;
   static final int BOARD = 0x8a6a42;
   static final int CHAIN = 0x3b3f48;
   static final int LANTERN = 0xf0b84a;

   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/roads");
      dir.mkdirs();
      List<BufferedImage> panels = new ArrayList<>();
      panels.add(panel(lamp(), "Royal road lamp, every ~32 (the towns' T-20)"));
      panels.add(panel(milestone(), "Milestone (royal 256, trade 512), blank sign"));
      panels.add(panel(junction(), "Junction: signpost (blank) + lamp across"));
      panels.add(panel(gateBoard(), "Welcome 1: gate board (two posts, rail, hanging sign)"));
      panels.add(panel(noticeBoard(), "Welcome 2: notice board (planks, 3 signs, slab roof)"));
      panels.add(panel(pillarBoard(), "Welcome 3: stone pillar with an arm and hanging sign"));
      int w = panels.get(0).getWidth();
      int h = panels.get(0).getHeight();
      BufferedImage all = new BufferedImage(w * 3, h * 2, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = all.createGraphics();
      for (int i = 0; i < panels.size(); i++) {
         g.drawImage(panels.get(i), i % 3 * w, i / 3 * h, null);
      }

      g.dispose();
      ImageIO.write(all, "png", new File(dir, "furniture.png"));
      System.out.println("ROADFURNITURE drawn into " + new File(dir, "furniture.png").getAbsolutePath());
   }

   /** A royal road (7 wide along x, z -3 to 3) with grass beside it; y 0 the ground's top block. */
   private static List<Box> road(int width, int rgb, int from, int to) {
      List<Box> out = new ArrayList<>();
      int half = width / 2;
      for (int x = from; x <= to; x++) {
         for (int z = -half - 2; z <= half + 5; z++) {
            out.add(new Box(x, -1, z, x + 1, 0, z + 1, Math.abs(z) <= half ? rgb : GRASS));
         }
      }

      return out;
   }

   /** The lamp as RoadFurniture builds it, beside a royal road: its post just off the paving, the arm over the edge. */
   private static List<Box> lamp() {
      List<Box> out = road(7, ROAD, 0, 6);
      RoadFurniture.Piece p = new RoadFurniture.Piece(RoadFurniture.Kind.LAMP, 4, 4, 4.5, 0.0, -1.0, 0);
      for (ChunkWork.Block b : RoadFurniture.lamp(p, -1, -1)) {
         out.addAll(of(b, b.x() == 4 && b.z() == 4 ? 0 : 1));
      }

      return out;
   }

   /** A block of the lamp as a box: the arm's fence joined to the cap (toward +z, the post). */
   private static List<Box> of(ChunkWork.Block b, int armSide) {
      List<Box> out = new ArrayList<>();
      int x = b.x();
      int y = b.y();
      int z = b.z();
      Material m = b.material();
      if (m == Material.LAMP_FOOT) {
         out.add(new Box(x, y, z, x + 1, y + 1, z + 1, STONE));
      } else if (m == Material.LAMP_PILLAR || m == Material.LAMP_CAP) {
         out.add(post(x, y, z, DARK_OAK));
      } else if (m == Material.LAMP_POST) {
         out.add(post(x, y, z, DARK_OAK));
         out.addAll(bars(x, y, z, 0, 1, DARK_OAK));
      } else if (m == Material.CHAIN) {
         out.add(new Box(x + 7 / 16.0, y, z + 7 / 16.0, x + 9 / 16.0, y + 1, z + 9 / 16.0, CHAIN));
      } else if (m == Material.LANTERN_HANGING) {
         out.add(new Box(x + 5 / 16.0, y + 1 / 16.0, z + 5 / 16.0, x + 11 / 16.0, y + 8 / 16.0, z + 11 / 16.0, LANTERN));
         out.add(new Box(x + 6 / 16.0, y + 8 / 16.0, z + 6 / 16.0, x + 10 / 16.0, y + 1, z + 10 / 16.0, CHAIN));
      }

      return out;
   }

   /** A fence post. */
   private static Box post(double x, double y, double z, int rgb) {
      return new Box(x + 6 / 16.0, y, z + 6 / 16.0, x + 10 / 16.0, y + 1, z + 10 / 16.0, rgb);
   }

   /** A fence's two bars from block x, y, z toward its neighbour dx, dz (half way to it and on). */
   private static List<Box> bars(double x, double y, double z, int dx, int dz, int rgb) {
      List<Box> out = new ArrayList<>();
      for (double[] h : new double[][]{{6 / 16.0, 9 / 16.0}, {12 / 16.0, 15 / 16.0}}) {
         double ax = x + 7 / 16.0;
         double az = z + 7 / 16.0;
         double bx = ax + 2 / 16.0 + dx;
         double bz = az + 2 / 16.0 + dz;
         out.add(new Box(Math.min(ax, bx), y + h[0], Math.min(az, bz), Math.max(ax, bx), y + h[1], Math.max(az, bz), rgb));
      }

      return out;
   }

   /** A standing sign at x, y, z, its board across x (facing along z) or across z (facing along x). */
   private static List<Box> standing(double x, double y, double z, boolean acrossX, int rgb) {
      List<Box> out = new ArrayList<>();
      out.add(new Box(x + 7 / 16.0, y, z + 7 / 16.0, x + 9 / 16.0, y + 9 / 16.0, z + 9 / 16.0, rgb));
      out.add(acrossX ? new Box(x, y + 7 / 16.0, z + 7 / 16.0, x + 1, y + 1 + 3 / 16.0, z + 9 / 16.0, BOARD)
         : new Box(x + 7 / 16.0, y + 7 / 16.0, z, x + 9 / 16.0, y + 1 + 3 / 16.0, z + 1, BOARD));
      return out;
   }

   /** A hanging sign under the block above x, y, z, its board across z (facing along x). */
   private static List<Box> hanging(double x, double y, double z) {
      List<Box> out = new ArrayList<>();
      out.add(new Box(x + 7 / 16.0, y + 10 / 16.0, z + 3 / 16.0, x + 9 / 16.0, y + 1, z + 4 / 16.0, CHAIN));
      out.add(new Box(x + 7 / 16.0, y + 10 / 16.0, z + 12 / 16.0, x + 9 / 16.0, y + 1, z + 13 / 16.0, CHAIN));
      out.add(new Box(x + 7 / 16.0, y, z + 1 / 16.0, x + 9 / 16.0, y + 10 / 16.0, z + 15 / 16.0, BOARD));
      return out;
   }

   /** A milestone past a trade road's verge: chiseled stone bricks, a stone brick wall post, a blank sign facing the road. */
   private static List<Box> milestone() {
      List<Box> out = road(5, GRAVEL, 0, 6);
      out.add(new Box(4, 0, 4, 5, 1, 5, CHISELED));
      out.add(new Box(4 + 4 / 16.0, 1, 4 + 4 / 16.0, 4 + 12 / 16.0, 2, 4 + 12 / 16.0, WALLSTONE));
      out.addAll(standing(4, 2, 4, true, SPRUCE));
      return out;
   }

   /** A lane joining a trade road from the south: the signpost in that corner facing the crossing, the lamp across. */
   private static List<Box> junction() {
      List<Box> out = road(5, GRAVEL, 0, 10);
      for (int x = 4; x <= 6; x++) {
         for (int z = 3; z <= 6; z++) {
            out.add(new Box(x, -1, z, x + 1, 0, z + 1, PATH));
         }
      }

      out.add(post(9, 0, 4, SPRUCE));
      out.addAll(standing(9, 1, 4, true, SPRUCE));
      RoadFurniture.Piece p = new RoadFurniture.Piece(RoadFurniture.Kind.LAMP, 5, -4, 5.5, 0.0, -1.0, 2);
      for (ChunkWork.Block b : RoadFurniture.lamp(p, -1, -1)) {
         List<Box> bs = of(b, 0);
         if (b.material() == Material.LAMP_POST) {
            bs = new ArrayList<>(List.of(post(b.x(), b.y(), b.z(), DARK_OAK)));
            bs.addAll(bars(b.x(), b.y(), b.z(), 0, -1, DARK_OAK));
         }

         out.addAll(bs);
      }

      return out;
   }

   /** Option 1: two spruce posts three apart, a fence rail over them, a blank hanging sign under the middle. */
   private static List<Box> gateBoard() {
      List<Box> out = road(5, GRAVEL, 0, 6);
      for (int y = 0; y < 2; y++) {
         out.add(post(3, y, 4, SPRUCE));
         out.add(post(3, y, 6, SPRUCE));
      }

      for (int z = 4; z <= 6; z++) {
         out.add(post(3, 2, z, SPRUCE));
         if (z < 6) {
            out.addAll(bars(3, 2, z, 0, 1, SPRUCE));
         }
      }

      out.addAll(hanging(3, 1, 5));
      return out;
   }

   /** Option 2: two dark oak posts, a 3-wide spruce plank board on them with three blank signs, a spruce slab roof. */
   private static List<Box> noticeBoard() {
      List<Box> out = road(5, GRAVEL, 0, 6);
      out.add(post(3, 0, 4, DARK_OAK));
      out.add(post(3, 0, 6, DARK_OAK));
      for (int z = 4; z <= 6; z++) {
         out.add(new Box(3, 1, z, 4, 3, z + 1, SPRUCE));
         out.add(new Box(4, 1 + 4 / 16.0, z + 1 / 16.0, 4 + 2 / 16.0, 1 + 12 / 16.0, z + 15 / 16.0, BOARD));
         out.add(new Box(3 - 0.2, 3, z, 4 + 0.2, 3.5, z + 1, 0x5d4228));
      }

      return out;
   }

   /** Option 3: a stone brick pillar with a chiseled top, a fence arm out from it, a blank hanging sign under the arm. */
   private static List<Box> pillarBoard() {
      List<Box> out = road(5, GRAVEL, 0, 6);
      out.add(new Box(3, 0, 4, 4, 1, 5, STONE));
      out.add(new Box(3, 1, 4, 4, 2, 5, STONE));
      out.add(new Box(3, 2, 4, 4, 3, 5, CHISELED));
      out.add(post(3, 2, 5, SPRUCE));
      out.addAll(bars(3, 2, 5, 0, -1, SPRUCE));
      out.addAll(hanging(3, 1, 5));
      return out;
   }

   /** The boxes seen from the south-east (from +x, +z, above), far ones first, with a caption. */
   private static BufferedImage panel(List<Box> boxes, String caption) {
      int w = 600;
      int h = 520;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new Color(0xdde6ee));
      g.fillRect(0, 0, w, h);
      List<Box> sorted = new ArrayList<>(boxes);
      sorted.sort(Comparator.comparingDouble((Box b) -> b.x0() + b.x1() + b.z0() + b.z1()).thenComparingDouble(b -> b.y0()));
      double ox = w / 2.0 - 0.5 * S;
      double oy = h * 0.40;
      for (Box b : sorted) {
         face(g, ox, oy, new double[][]{{b.x0(), b.y1(), b.z0()}, {b.x1(), b.y1(), b.z0()}, {b.x1(), b.y1(), b.z1()}, {b.x0(), b.y1(), b.z1()}}, b.rgb(), 1.0);
         face(g, ox, oy, new double[][]{{b.x1(), b.y0(), b.z0()}, {b.x1(), b.y1(), b.z0()}, {b.x1(), b.y1(), b.z1()}, {b.x1(), b.y0(), b.z1()}}, b.rgb(), 0.78);
         face(g, ox, oy, new double[][]{{b.x0(), b.y0(), b.z1()}, {b.x1(), b.y0(), b.z1()}, {b.x1(), b.y1(), b.z1()}, {b.x0(), b.y1(), b.z1()}}, b.rgb(), 0.6);
      }

      g.setColor(Color.BLACK);
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
      g.drawString(caption, 10, h - 12);
      g.dispose();
      return img;
   }

   private static void face(Graphics2D g, double ox, double oy, double[][] pts, int rgb, double shade) {
      Polygon poly = new Polygon();
      for (double[] p : pts) {
         double sx = ox + (p[0] - p[2]) * S * 0.866;
         double sy = oy + (p[0] + p[2]) * S * 0.5 - p[1] * S;
         poly.addPoint((int)Math.round(sx), (int)Math.round(sy));
      }

      Color c = new Color(rgb);
      g.setColor(new Color((int)(c.getRed() * shade), (int)(c.getGreen() * shade), (int)(c.getBlue() * shade)));
      g.fillPolygon(poly);
      g.setColor(new Color(0, 0, 0, 60));
      g.setStroke(new BasicStroke(0.6f));
      g.drawPolygon(poly);
   }
}
