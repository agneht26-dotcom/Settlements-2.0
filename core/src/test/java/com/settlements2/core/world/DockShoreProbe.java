/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pictures for the user's question on curving shores (dock wiring step 2, 2026-11-13: "i dont understand, needs visual
 * referance"): the planned towns' docks seen from above, the house, quay, fingers and slips as DockSlips lays them,
 * each slip green where its water is deep enough and red where it lies on the bank; beside it (A) the slips on the bank
 * dropped and (B) today's jetty. `build/claude/dock-shore/`. Run: `gradlew :core:castleProbe --tests "*.DockShoreProbe"`.
 */
@Tag("probe")
class DockShoreProbe {
   private static final int SCALE = 6;
   private static final Color LAND = new Color(0x7a9a4a);
   private static final Color WATER = new Color(0x2f5f9e);
   private static final Color SHALLOW = new Color(0x5b8fd0);
   private static final Color HOUSE = new Color(0x6b4a2b);
   private static final Color PLANK = new Color(0xd2ad6e);
   private static final Color JETTY = new Color(0x8a8a8a);
   private static final Color OK = new Color(0x3cdc3c);
   private static final Color BAD = new Color(0xff3030);

   @Test
   void shores() throws Exception {
      File out = new File("../build/claude/dock-shore");
      out.mkdirs();
      int fits = 0;
      int short_ = 0;
      Object[][] runs = {
         {SyntheticTerrain.Kind.RIVER, Tier.TOWN}, {SyntheticTerrain.Kind.RIVER, Tier.CITY}, {SyntheticTerrain.Kind.COAST, Tier.TOWN},
         {SyntheticTerrain.Kind.COAST, Tier.CITY}, {SyntheticTerrain.Kind.RIVER, Tier.VILLAGE}
      };
      for (Object[] run : runs) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)run[0], seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)run[1], seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (int i = 0; i < build.walls.docks.size(); i++) {
               WallLayout.Dock d = build.walls.docks.get(i);
               if (Math.abs(d.ox()) + Math.abs(d.oz()) != 1.0 || d.ox() != Math.rint(d.ox()) || d.oz() != Math.rint(d.oz())) {
                  continue;
               }

               double wx = d.x() + d.ox() * (d.start() + 1.5);
               double wz = d.z() + d.oz() * (d.start() + 1.5);
               int width = d.river();
               boolean river = width > 0;
               if (!d.main() && !river && !terrain.ocean(wx, wz)
                  && SiteAnalysis.of(terrain, wx, wz, DockSlips.KIND_REACH, DockSlips.KIND_STEP).waterAt(wx, wz) == SiteAnalysis.WaterKind.RIVER) {
                  river = true;
                  width = DockSlips.across(d, terrain);
               }

               if (!d.main() && !river) {
                  continue;
               }

               DockSlips s = DockSlips.of(settled.blocks().tier(), settled.blocks().archetype(), river ? width : 0);
               if (s == null || river && 4 * s.reach() > width) {
                  continue;
               }

               // (Pushed out to where the house's water rows are water, the slips not minded.)
               int first = Integer.MIN_VALUE;
               for (int push = 0; push <= DockSlips.MAX_PUSH && first == Integer.MIN_VALUE; push++) {
                  if (houseOnWater(s, d, terrain, d.start() - s.landRows() + push) && (!river || 4 * (push + s.reach()) <= width)) {
                     first = d.start() - s.landRows() + push;
                  }
               }

               if (first == Integer.MIN_VALUE) {
                  continue;
               }

               boolean[] ok = new boolean[s.slips.size()];
               boolean all = true;
               for (int k = 0; k < ok.length; k++) {
                  ok[k] = slipOk(s, s.slips.get(k), d, terrain, first);
                  all &= ok[k];
               }

               // (Short: no push out makes every slip fit, as DockSlips.place finds it.)
               boolean none = s.fit(i, d, terrain, river, width) == null;
               if (!all && !none) {
                  continue;
               }

               if (all && fits >= 2 || !all && short_ >= 4) {
                  continue;
               }

               String name = run[0] + " " + run[1] + " seed " + seed + " dock " + i + (river ? " (river " + width + " wide)" : " (sea)");
               draw(new File(out, (all ? "fits-" : "short-") + (all ? fits : short_) + ".png"), name, s, d, terrain, first, ok, all);
               System.out.println("dock shore: " + (all ? "fits " : "short ") + name);
               if (all) {
                  fits++;
               } else {
                  short_++;
               }
            }
         }
      }
   }

   private static boolean houseOnWater(DockSlips s, WallLayout.Dock d, SyntheticTerrain terrain, int first) {
      for (int r = s.landRows(); r < s.house.depth; r++) {
         for (int c = -s.house.half(); c <= s.house.half(); c++) {
            if (!terrain.water(DockSlips.cellX(d, first + r, c) + 0.5, DockSlips.cellZ(d, first + r, c) + 0.5)) {
               return false;
            }
         }
      }

      return true;
   }

   private static boolean slipOk(DockSlips s, DockSlips.Slip slip, WallLayout.Dock d, SyntheticTerrain terrain, int first) {
      int deep = s.boats ? 1 : slip.width() >= DockSlips.GALLEON_SLIP ? 4 : 3;
      int edge = first + s.house.quayTo + 1;
      int wet = 0;
      int all = 0;
      for (int r = edge; r < edge + s.fingerLength(); r++) {
         for (int c = slip.lo(); c <= slip.hi(); c++) {
            all++;
            wet += terrain.waterDepth(DockSlips.cellX(d, r, c) + 0.5, DockSlips.cellZ(d, r, c) + 0.5) >= deep ? 1 : 0;
         }
      }

      return wet >= all * DockSlips.SLIP_WET;
   }

   /** Three panels: as planned, (A) the slips on the bank dropped, (B) today's jetty. */
   private static void draw(File file, String name, DockSlips s, WallLayout.Dock d, SyntheticTerrain terrain, int first, boolean[] ok, boolean all)
      throws Exception {
      int r0 = Math.min(0, first) - 4;
      int r1 = first + Math.max(s.house.depth, s.house.quayTo + 1 + s.fingerLength()) + 6;
      int a0 = -54;
      int a1 = 54;
      int pw = (a1 - a0 + 1) * SCALE;
      int ph = (r1 - r0 + 1) * SCALE;
      int head = 46;
      int panels = all ? 1 : 3;
      BufferedImage img = new BufferedImage(Math.max(1100, panels * pw + (panels - 1) * 12), ph + head + 30, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, img.getWidth(), img.getHeight());
      g.setColor(Color.BLACK);
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
      g.drawString(name + (all ? ": every slip fits" : ": a slip lands on the bank"), 6, 18);
      // (Which slips each side keeps under A: out from the house to the first on the bank.)
      boolean[] keep = new boolean[ok.length];
      for (int side : new int[]{1, -1}) {
         boolean going = true;
         for (int k = 0; k < ok.length; k++) {
            if (s.slips.get(k).side() == side) {
               going &= ok[k];
               keep[k] = going;
            }
         }
      }

      String[] titles = all ? new String[]{"The finger quay: 2 slips a side"}
         : new String[]{"As planned: 2 slips a side (red = on the bank)", "A: drop the red slips, keep the rest", "B: no dock house, today's jetty"};
      for (int p = 0; p < panels; p++) {
         int x0 = p * (pw + 12);
         int y0 = head;
         g.setColor(Color.BLACK);
         g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
         g.drawString(titles[p], x0 + 4, y0 - 8);
         for (int r = r0; r <= r1; r++) {
            for (int a = a0; a <= a1; a++) {
               double x = DockSlips.cellX(d, r, a) + 0.5;
               double z = DockSlips.cellZ(d, r, a) + 0.5;
               g.setColor(!terrain.water(x, z) ? LAND : terrain.waterDepth(x, z) >= 3.0 ? WATER : SHALLOW);
               g.fillRect(x0 + (a - a0) * SCALE, y0 + (r - r0) * SCALE, SCALE, SCALE);
            }
         }

         if (p == 2) {
            // Today's jetty from the gate out to its end.
            fill(g, x0, y0, r0, a0, 0, d.length(), (int)-Math.floor(d.half()), (int)Math.floor(d.half()), JETTY);
            continue;
         }

         boolean dropped = p == 1;
         int edge = first + s.house.quayTo + 1;
         int[] reachSide = {s.house.half(), -s.house.half()};
         for (int k = 0; k < s.fingers.size(); k++) {
            DockSlips.Finger f = s.fingers.get(k);
            if (dropped && !keep[k]) {
               continue;
            }

            fill(g, x0, y0, r0, a0, edge, edge + f.length() - 1, f.lo(), f.hi(), PLANK);
            if (f.side() > 0) {
               reachSide[0] = Math.max(reachSide[0], f.hi());
            } else {
               reachSide[1] = Math.min(reachSide[1], f.lo());
            }
         }

         // The quay along the house's sides out to the last finger, the house itself, the walk from the shore.
         fill(g, x0, y0, r0, a0, first + s.house.quayFrom, first + s.house.quayTo, reachSide[1], reachSide[0], PLANK);
         fill(g, x0, y0, r0, a0, 0, first, (int)-Math.floor(d.half()), (int)Math.floor(d.half()), JETTY);
         fill(g, x0, y0, r0, a0, first, first + s.house.depth - 1, -s.house.half(), s.house.half(), HOUSE);
         g.setStroke(new BasicStroke(2.5f));
         for (int k = 0; k < s.slips.size(); k++) {
            DockSlips.Slip slip = s.slips.get(k);
            if (dropped && !keep[k]) {
               continue;
            }

            g.setColor(ok[k] ? OK : BAD);
            g.drawRect(x0 + (slip.lo() - a0) * SCALE + 1, y0 + (edge - r0) * SCALE + 1, slip.width() * SCALE - 2, s.fingerLength() * SCALE - 2);
         }
      }

      g.setColor(Color.DARK_GRAY);
      g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
      g.drawString("Seen from above, the land at the top. Green: land; blue: water (light: under 3 deep); brown: the dock house; tan: quay and fingers; "
         + "grey: the jetty; boxes: the slips where ships or boats lie.", 6, img.getHeight() - 10);
      g.dispose();
      ImageIO.write(img, "png", file);
   }

   private static void fill(Graphics2D g, int x0, int y0, int r0, int a0, int ra, int rb, int lo, int hi, Color c) {
      g.setColor(c);
      g.fillRect(x0 + (lo - a0) * SCALE, y0 + (ra - r0) * SCALE, (hi - lo + 1) * SCALE, (rb - ra + 1) * SCALE);
   }

   /**
    * The user's sketch (2026-11-13): the house straight at the shore, each wing along its own shore (DockWings); the
    * fingers (1) straight out like the house, ships in the slips, or (2) square to the shore, boats only.
    * `build/claude/dock-shore/wings-*.png`.
    */
   /**
    * The finger quays as the chunks build them (ChunkLayout.dockHouse, docks, dockWings), seen from above, 4 px a block:
    * the top block of each column (planks brown, posts and bollards dark, walls grey, water blue, land green), the
    * house's box outlined. `build/claude/dock-shore/drawn-*.png`.
    */
   @Test
   void drawn() throws Exception {
      File out = new File("../build/claude/dock-shore");
      out.mkdirs();
      Object[][] cases = {{SyntheticTerrain.Kind.COAST, Tier.CITY, 4}, {SyntheticTerrain.Kind.COAST, Tier.TOWN, 3}, {SyntheticTerrain.Kind.COAST, Tier.CITY, 1},
         {SyntheticTerrain.Kind.COAST, Tier.TOWN, 1}};
      int n = 0;
      for (Object[] c : cases) {
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)c[0], (int)c[2], 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)c[1], (int)c[2]);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         DockSlips.Place p = build.walls.finger;
         if (p == null) {
            continue;
         }

         WallLayout.Dock d = build.walls.docks.get(p.dock());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] box = p.box(d);
         int x0 = Math.min(box[0], (int)Math.floor(d.x())) - 6;
         int z0 = Math.min(box[1], (int)Math.floor(d.z())) - 6;
         int x1 = Math.max(box[2], (int)Math.ceil(d.x())) + 6;
         int z1 = Math.max(box[3], (int)Math.ceil(d.z())) + 6;
         int s = 4;
         java.awt.image.BufferedImage img = new java.awt.image.BufferedImage((x1 - x0 + 1) * s, (z1 - z0 + 1) * s, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.util.Map<Long, Integer> topY = new java.util.HashMap<>();
         java.util.Map<Long, Material> topM = new java.util.HashMap<>();
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column k : work.columns) {
                  long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
                  topY.put(key, k.y());
                  topM.put(key, k.top());
               }

               for (ChunkWork.Block k : work.blocks) {
                  long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
                  if (k.material() != Material.AIR && k.material() != Material.WATER && k.y() >= topY.getOrDefault(key, Integer.MIN_VALUE)) {
                     topY.put(key, k.y());
                     topM.put(key, k.material());
                  }
               }
            }
         }

         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               long key = ((long)x << 32) ^ (z & 0xffffffffL);
               Material m = topM.get(key);
               int y = topY.getOrDefault(key, real.ground(x, z));
               int rgb;
               if (m == Material.DOCK) {
                  rgb = 0xA0784A;
               } else if (m == Material.DOCK_POST || m == Material.LAMP_POST || m == Material.TIMBER_RAIL) {
                  rgb = 0x4A3420;
               } else if (m == Material.STAIR_WOOD) {
                  rgb = 0xC8A070;
               } else if (m != null && m.name().contains("WALL") || m != null && (m.name().contains("STONE") || m.name().contains("BRICK"))) {
                  rgb = 0x8C8C8C;
               } else if (real.water(x, z) && y < 64) {
                  rgb = 0x3A6EC8;
               } else if (m == Material.DIRT_PATH) {
                  rgb = 0xB49A5A;
               } else {
                  rgb = 0x5E9A44;
               }

               if (x >= p.x() && x < p.x() + p.w() && z >= p.z() && z < p.z() + p.d() && (x == p.x() || x == p.x() + p.w() - 1 || z == p.z() || z == p.z() + p.d() - 1)) {
                  rgb = 0xE04040;
               }

               for (int i = 0; i < s; i++) {
                  for (int j = 0; j < s; j++) {
                     img.setRGB((x - x0) * s + i, (z - z0) * s + j, rgb);
                  }
               }
            }
         }

         ImageIO.write(img, "png", new File(out, "drawn-" + n++ + ".png"));
         System.out.println("drawn-" + (n - 1) + ": " + c[0] + " " + c[1] + " seed " + c[2] + ", house " + p.slips().house + " at " + p.x() + "," + p.z());
      }
   }

   @Test
   void wings() throws Exception {
      File out = new File("../build/claude/dock-shore");
      out.mkdirs();
      Object[][] cases = {{SyntheticTerrain.Kind.COAST, Tier.CITY, 4}, {SyntheticTerrain.Kind.COAST, Tier.TOWN, 3}, {SyntheticTerrain.Kind.COAST, Tier.CITY, 1}};
      int n = 0;
      for (Object[] c : cases) {
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)c[0], (int)c[2], 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)c[1], (int)c[2]);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (int i = 0; i < build.walls.docks.size(); i++) {
            WallLayout.Dock d = build.walls.docks.get(i);
            if (!d.main()) {
               continue;
            }

            DockSlips s = DockSlips.of(settled.blocks().tier(), settled.blocks().archetype(), 0);
            int first = d.start() - s.landRows();
            var wings = DockWings.of(s, d, first, terrain);
            String name = c[0] + " " + c[1] + " seed " + c[2] + " main dock (sea)";
            drawWings(new File(out, "wings-" + n++ + ".png"), name, s, d, terrain, first, wings);
            for (DockWings.Wing w : wings) {
               System.out.println("dock wings: " + name + " side " + w.side() + ": quay " + w.quay().size() + " columns, " + w.slips().size() + " slips "
                  + w.slips().stream().map(q -> q.ok() ? "ok" : "shallow").toList());
            }
         }
      }
   }

   private static void drawWings(File file, String name, DockSlips s, WallLayout.Dock d, SyntheticTerrain terrain, int first, java.util.List<DockWings.Wing> wings)
      throws Exception {
      int sc = 5;
      int r0 = first - 32;
      int r1 = first + s.house.depth + s.fingerLength() + 40;
      int a0 = -62;
      int a1 = 62;
      int pw = (a1 - a0 + 1) * sc;
      int ph = (r1 - r0 + 1) * sc;
      int head = 50;
      BufferedImage img = new BufferedImage(Math.max(900, pw), ph + head + 46, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, img.getWidth(), img.getHeight());
      g.setColor(Color.BLACK);
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
      g.drawString(name + ": the house straight at the shore, each wing along its own shore", 6, 18);
      String[] titles = {"As built (the user's pick, mixed): straight with ships where a wing runs square, slanting with boats where not"};
      for (int p = 0; p < 1; p++) {
         int x0 = p * (pw + 14);
         int y0 = head;
         g.setColor(Color.BLACK);
         g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
         g.drawString(titles[p], x0 + 4, y0 - 8);
         g.setClip(x0, y0, pw, ph);
         for (int r = r0; r <= r1; r++) {
            for (int a = a0; a <= a1; a++) {
               double x = DockSlips.cellX(d, r, a) + 0.5;
               double z = DockSlips.cellZ(d, r, a) + 0.5;
               g.setColor(!terrain.water(x, z) ? LAND : terrain.waterDepth(x, z) >= 3.0 ? WATER : SHALLOW);
               g.fillRect(x0 + (a - a0) * sc, y0 + (r - r0) * sc, sc, sc);
            }
         }

         // The walk from the gate, the wings' quays, the house.
         box(g, x0, y0, sc, r0, a0, 0, first, (int)-Math.floor(d.half()), (int)Math.floor(d.half()), JETTY);
         for (DockWings.Wing w : wings) {
            for (DockWings.Column c : w.quay()) {
               box(g, x0, y0, sc, r0, a0, c.from(), c.to(), c.across(), c.across(), PLANK);
            }
         }

         box(g, x0, y0, sc, r0, a0, first, first + s.house.depth - 1, -s.house.half(), s.house.half(), HOUSE);
         // (Its doors onto the wings: a yellow mark each side.)
         g.setColor(Color.YELLOW);
         int doorRow = first + s.house.quayTo;
         g.fillRect(x0 + (-s.house.half() - a0) * sc, y0 + (doorRow - r0) * sc, sc, sc);
         g.fillRect(x0 + (s.house.half() - a0) * sc, y0 + (doorRow - r0) * sc, sc, sc);
         for (DockWings.Wing w : wings) {
            for (DockWings.Piece f : w.fingers()) {
               box(g, x0, y0, sc, r0, a0, f.from(), f.from() + f.length() - 1, f.lo(), f.hi(), PLANK);
            }

            for (DockWings.Piece q : w.slips()) {
               g.setStroke(new BasicStroke(2.0f));
               g.setColor(q.ok() ? OK : BAD);
               g.drawRect(x0 + (q.lo() - a0) * sc + 1, y0 + (q.from() - r0) * sc + 1, (q.hi() - q.lo() + 1) * sc - 2, q.length() * sc - 2);
               // A ship's hull in it: a brigantine (15 by 46) where it fits, else a sloop (13 by 34).
               int wide = q.hi() - q.lo() + 1;
               int hw = wide >= 15 ? 15 : wide >= 13 ? 13 : 0;
               int hl = hw == 15 ? 46 : 34;
               if (hw > 0 && q.ok()) {
                  int lo = q.lo() + (wide - hw) / 2;
                  g.setColor(new Color(0x3b2412));
                  g.setStroke(new BasicStroke(2.5f));
                  g.drawRoundRect(x0 + (lo - a0) * sc, y0 + (q.from() + 1 - r0) * sc, hw * sc, hl * sc, 3 * sc, 6 * sc);
               }
            }

            for (DockWings.Slant f : w.slantFingers()) {
               quad(g, x0, y0, sc, r0, a0, f.across(), f.row(), f.across() + f.ua() * f.width(), f.row() + f.ur() * f.width(), f.na() * f.length(),
                  f.nr() * f.length(), PLANK, true);
            }

            for (DockWings.Slant q : w.slantSlips()) {
               quad(g, x0, y0, sc, r0, a0, q.across() + q.ua() * 0.6, q.row() + q.ur() * 0.6, q.across() + q.ua() * (q.width() - 0.6),
                  q.row() + q.ur() * (q.width() - 0.6), q.na() * q.length(), q.nr() * q.length(), q.ok() ? OK : BAD, false);
               // Two rowing boats in it.
               for (double at : new double[]{0.35, 0.7}) {
                  double ta = q.width() * at;
                  double ba = q.across() + q.ua() * ta + q.na() * 4;
                  double br = q.row() + q.ur() * ta + q.nr() * 4;
                  quad(g, x0, y0, sc, r0, a0, ba - q.ua() * 0.7, br - q.ur() * 0.7, ba + q.ua() * 0.7, br + q.ur() * 0.7, q.na() * 3, q.nr() * 3,
                     new Color(0x5a3a1a), true);
               }
            }
         }

         g.setClip(null);
      }

      g.setColor(Color.DARK_GRAY);
      g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
      g.drawString("Seen from above, land at the top. Green: land; blue: water; brown: the dock house (yellow: its side doors onto the wings); tan: the quay along", 6,
         img.getHeight() - 26);
      g.drawString("the shore and the fingers; grey: the walk from the gate; boxes: the slips (green: deep enough); dark outlines: a ship's hull in a slip, half of it past the fingers.",
         6, img.getHeight() - 10);
      g.dispose();
      ImageIO.write(img, "png", file);
   }

   private static void box(Graphics2D g, int x0, int y0, int sc, int r0, int a0, int ra, int rb, int lo, int hi, Color c) {
      g.setColor(c);
      g.fillRect(x0 + (Math.min(lo, hi) - a0) * sc, y0 + (Math.min(ra, rb) - r0) * sc, (Math.abs(hi - lo) + 1) * sc, (Math.abs(rb - ra) + 1) * sc);
   }

   /** A slanted box: from the segment (a1, r1)-(a2, r2) out by (da, dr); filled or outlined. */
   private static void quad(Graphics2D g, int x0, int y0, int sc, int r0, int a0, double a1, double r1, double a2, double r2, double da, double dr, Color c,
      boolean fill) {
      Path2D.Double path = new Path2D.Double();
      path.moveTo(x0 + (a1 - a0) * sc, y0 + (r1 - r0) * sc);
      path.lineTo(x0 + (a2 - a0) * sc, y0 + (r2 - r0) * sc);
      path.lineTo(x0 + (a2 + da - a0) * sc, y0 + (r2 + dr - r0) * sc);
      path.lineTo(x0 + (a1 + da - a0) * sc, y0 + (r1 + dr - r0) * sc);
      path.closePath();
      g.setColor(c);
      if (fill) {
         g.fill(path);
      } else {
         g.setStroke(new BasicStroke(2.0f));
         g.draw(path);
      }
   }
}
