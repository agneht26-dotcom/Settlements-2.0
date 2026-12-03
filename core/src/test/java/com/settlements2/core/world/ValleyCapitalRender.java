/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The mountain valley's capital (RoughLandTest's, seed 3), for the user's choice after the 2026-11-11 batch run: since 1g.18
 * the town grew (2849 to 4940 lots) and its castle went up the mountain's side, 43 over the town's mean. From above, the
 * land's height shaded, the lots, the walls and the castle's ward (red), and the castle with the land round it as built.
 * `./gradlew :core:castleBench --tests "*ValleyCapitalRender"` -> `core/build/claude/renders/valley-capital/now-*.png` (a
 * copy run on older code with TAG changed, beside it).
 */
@Tag("bench")
class ValleyCapitalRender {
   private static final String TAG = "now";

   @Test
   void render() throws Exception {
      String tag = TAG;
      File dir = new File("build/claude/renders/valley-capital");
      dir.mkdirs();
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.MOUNTAIN_VALLEY, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CAPITAL, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      GroundPlan g = build.ground;
      List<CityPlan.Plot> plots = build.plan.plots();
      double sum = 0;
      int n = 0;
      for (int p = 0; p < plots.size(); p++) {
         int t = g.terrace(p);
         if (t != Integer.MIN_VALUE) {
            sum += t;
            n++;
         }
      }

      double mean = sum / Math.max(1, n);
      CityPlan.Ward castle = null;
      for (CityPlan.Ward w : build.plan.wards()) {
         if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3) {
            castle = w;
         }
      }

      double[] c = castle == null ? new double[]{0, 0} : Shapes.centre(castle.outline());
      double ch = castle == null ? Double.NaN : g.target(c[0], c[1]);
      String what = plots.size() + " lots, town " + Math.round(mean) + " high, castle " + (castle == null ? "none" : Math.round(ch) + " (+" + Math.round(ch - mean) + ") at " + Math.round(c[0]) + ", " + Math.round(c[1]));
      System.out.println("ValleyCapitalRender " + tag + ": " + what);

      // From above: 2 blocks a pixel over the plan's bounds.
      int[] b = build.bounds();
      int s = 2;
      int pw = (b[2] - b[0]) / s + 1;
      int pd = (b[3] - b[1]) / s + 1;
      BufferedImage map = new BufferedImage(pw, pd, BufferedImage.TYPE_INT_RGB);
      double lo = 1e9;
      double hi = -1e9;
      for (int i = 0; i < pw; i++) {
         for (int j = 0; j < pd; j++) {
            double h = terrain.height(b[0] + i * s, b[1] + j * s);
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
         }
      }

      for (int i = 0; i < pw; i++) {
         for (int j = 0; j < pd; j++) {
            double x = b[0] + i * s;
            double z = b[1] + j * s;
            double h = terrain.height(x, z);
            int rgb;
            if (terrain.water(x, z)) {
               rgb = 0x4f7fc4;
            } else {
               double f = (h - lo) / Math.max(1.0, hi - lo);
               int r = (int)(110 + 120 * f);
               int gg = (int)(150 + 60 * f - 40 * f * f);
               int bb = (int)(90 + 140 * f * f);
               double shade = 1.0 + 0.06 * (terrain.height(x - s, z - s) - h);
               shade = Math.max(0.6, Math.min(1.25, shade));
               rgb = (clamp(r * shade) << 16) | (clamp(gg * shade) << 8) | clamp(bb * shade);
            }

            map.setRGB(i, j, rgb);
         }
      }

      Graphics2D gr = map.createGraphics();
      gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gr.setColor(new Color(238, 226, 200, 150));
      for (CityPlan.Plot p : plots) {
         gr.fillPolygon(poly(p.outline(), b, s));
      }

      gr.setColor(new Color(50, 45, 40));
      gr.setStroke(new BasicStroke(2f));
      for (WallLayout.Piece p : build.walls.pieces) {
         gr.drawLine((int)((p.ax() - b[0]) / s), (int)((p.az() - b[1]) / s), (int)((p.bx() - b[0]) / s), (int)((p.bz() - b[1]) / s));
      }

      if (castle != null) {
         gr.setColor(new Color(200, 30, 30, 120));
         gr.fillPolygon(poly(castle.outline(), b, s));
         gr.setColor(new Color(200, 30, 30));
         gr.setStroke(new BasicStroke(3f));
         gr.drawPolygon(poly(castle.outline(), b, s));
      }

      gr.setColor(Color.BLACK);
      gr.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
      gr.drawString("land " + Math.round(lo) + " (green) to " + Math.round(hi) + " (pale); castle ward red", 8, pd - 10);
      gr.dispose();
      ImageIO.write(map, "png", new File(dir, tag + "-map.png"));

      List<BufferedImage> tiles = new ArrayList<>();
      List<String> captions = new ArrayList<>();
      tiles.add(BenchPicture.scaled(map, 700));
      captions.add(tag + ": from above (" + what + ")");
      if (castle != null) {
         // The castle and 40 blocks round it as built, from two corners.
         double x0 = 1e9, z0 = 1e9, x1 = -1e9, z1 = -1e9;
         for (double[] v : castle.outline()) {
            x0 = Math.min(x0, v[0]);
            z0 = Math.min(z0, v[1]);
            x1 = Math.max(x1, v[0]);
            z1 = Math.max(z1, v[1]);
         }

         int bx0 = (int)Math.floor(x0) - 40;
         int bz0 = (int)Math.floor(z0) - 40;
         int bw = (int)Math.ceil(x1 - x0) + 80;
         int bd = (int)Math.ceil(z1 - z0) + 80;
         double low = 1e9;
         for (int x = bx0; x < bx0 + bw; x += 4) {
            for (int z = bz0; z < bz0 + bd; z += 4) {
               low = Math.min(low, terrain.height(x, z));
            }
         }

         int y0 = (int)Math.floor(low) - 4;
         int top = (int)Math.ceil(Math.max(ch, mean)) + 50;
         BenchPicture pic = new BenchPicture(bx0, y0, bz0, bw, top - y0, bd, Style.Climate.TEMPERATE);
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int cx = Math.floorDiv(bx0, 16); cx <= Math.floorDiv(bx0 + bw, 16); cx++) {
            for (int cz = Math.floorDiv(bz0, 16); cz <= Math.floorDiv(bz0 + bd, 16); cz++) {
               pic.lay(build.chunk(cx, cz, real));
            }
         }

         for (int v : new int[]{0, 2}) {
            BufferedImage img = pic.iso(v, 10000, 3);
            ImageIO.write(img, "png", new File(dir, tag + "-castle-view" + v + ".png"));
            tiles.add(BenchPicture.scaled(img, 700));
            captions.add(tag + ": the castle and 40 blocks round it, view " + v);
         }
      }

      ImageIO.write(BenchPicture.sheet(tiles, captions, 3, "Mountain valley capital (seed 3): " + tag), "png", new File(dir, tag + "-sheet.png"));
   }

   private static int clamp(double v) {
      return Math.max(0, Math.min(255, (int)Math.round(v)));
   }

   private static Polygon poly(List<double[]> pts, int[] b, int s) {
      Polygon poly = new Polygon();
      for (double[] v : pts) {
         poly.addPoint((int)Math.round((v[0] - b[0]) / s), (int)Math.round((v[1] - b[1]) / s));
      }

      return poly;
   }
}
