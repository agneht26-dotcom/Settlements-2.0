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
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The nobles' long slanting houses (FabricTest after 1g.18, for the user's choice): the longest ones of a few towns
 * drawn from their blocks as built, with a plan of the lot, the house as it is (red) and the house shortened to under 16
 * along its slant from the back (green). `./gradlew :core:castleBench --tests "*RichSlantRender"` ->
 * `build/claude/renders/rich-slant/`.
 */
@Tag("bench")
class RichSlantRender {
   /** {along, across, slant degrees, front u (the street end along the long axis), dx, dz} of a footprint. */
   static double[] measure(CityPlan.Plot p) {
      List<double[]> fp = p.footprint();
      double best = -1;
      double dx = 1;
      double dz = 0;
      for (int i = 0; i < fp.size(); i++) {
         double[] a = fp.get(i);
         double[] b = fp.get((i + 1) % fp.size());
         double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
         if (l > best) {
            best = l;
            dx = (b[0] - a[0]) / l;
            dz = (b[1] - a[1]) / l;
         }
      }

      double lo1 = 1e9, hi1 = -1e9, lo2 = 1e9, hi2 = -1e9;
      for (double[] v : fp) {
         lo1 = Math.min(lo1, v[0] * dx + v[1] * dz);
         hi1 = Math.max(hi1, v[0] * dx + v[1] * dz);
         lo2 = Math.min(lo2, -v[0] * dz + v[1] * dx);
         hi2 = Math.max(hi2, -v[0] * dz + v[1] * dx);
      }

      double slant = Math.toDegrees(Math.abs(Math.IEEEremainder(Math.atan2(dz, dx), Math.PI / 2.0)));
      // The street end: the end of the long axis nearer the lot's front.
      double fu = (lo1 + hi1) / 2.0;
      if (p.front() != null && !p.front().isEmpty()) {
         double mx = 0, mz = 0;
         for (double[] v : p.front()) {
            mx += v[0];
            mz += v[1];
         }

         double mu = (mx * dx + mz * dz) / p.front().size();
         fu = Math.abs(mu - lo1) < Math.abs(mu - hi1) ? lo1 : hi1;
      }

      return new double[]{hi1 - lo1, hi2 - lo2, slant, fu, dx, dz, lo1, hi1};
   }

   /** The footprint cut to `keep` along its long axis from its street end (Sutherland-Hodgman against one line). */
   static List<double[]> shortened(List<double[]> fp, double[] m, double keep) {
      double dx = m[4];
      double dz = m[5];
      boolean fromLow = m[3] == m[6];
      double limit = fromLow ? m[6] + keep : m[7] - keep;
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < fp.size(); i++) {
         double[] a = fp.get(i);
         double[] b = fp.get((i + 1) % fp.size());
         double ua = a[0] * dx + a[1] * dz;
         double ub = b[0] * dx + b[1] * dz;
         boolean ina = fromLow ? ua <= limit : ua >= limit;
         boolean inb = fromLow ? ub <= limit : ub >= limit;
         if (ina) {
            out.add(a);
         }

         if (ina != inb) {
            double t = (limit - ua) / (ub - ua);
            out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
         }
      }

      return out;
   }

   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/rich-slant");
      dir.mkdirs();
      List<BufferedImage> tiles = new ArrayList<>();
      List<String> captions = new ArrayList<>();
      int shown = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2 && shown < 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int bestP = -1;
            double bestLen = 0;
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot q = build.plan.plots().get(p);
               if (!Houses.builds(q) || q.footprint() == null || q.ward() == null || !q.ward().toLowerCase().contains("patric")) {
                  continue;
               }

               double[] m = measure(q);
               if (m[0] >= 16.0 && m[2] > 8.0 && m[0] > bestLen) {
                  bestLen = m[0];
                  bestP = p;
               }
            }

            if (bestP < 0) {
               continue;
            }

            shown++;
            CityPlan.Plot q = build.plan.plots().get(bestP);
            double[] m = measure(q);
            double x0 = 1e9, z0 = 1e9, x1 = -1e9, z1 = -1e9;
            for (double[] v : q.outline()) {
               x0 = Math.min(x0, v[0]);
               z0 = Math.min(z0, v[1]);
               x1 = Math.max(x1, v[0]);
               z1 = Math.max(z1, v[1]);
            }

            int bx0 = (int)Math.floor(x0) - 10;
            int bz0 = (int)Math.floor(z0) - 10;
            int bw = (int)Math.ceil(x1 - x0) + 20;
            int bd = (int)Math.ceil(z1 - z0) + 20;
            int base = build.ground.terrace(bestP);
            BenchPicture pic = new BenchPicture(bx0, base - 6, bz0, bw, 34, bd, Style.Climate.TEMPERATE);
            for (int cx = Math.floorDiv(bx0, 16); cx <= Math.floorDiv(bx0 + bw, 16); cx++) {
               for (int cz = Math.floorDiv(bz0, 16); cz <= Math.floorDiv(bz0 + bd, 16); cz++) {
                  pic.lay(build.chunk(cx, cz, real));
               }
            }

            String name = tier.id + seed;
            String what = Math.round(m[0]) + " x " + Math.round(m[1]) + " blocks, " + Math.round(m[2]) + " deg off the world";
            for (int v : new int[]{0, 2}) {
               BufferedImage img = pic.isoFine(v, 10000, 6);
               ImageIO.write(img, "png", new File(dir, name + "-view" + v + ".png"));
               tiles.add(BenchPicture.scaled(img, 620));
               captions.add(name + ": a noble's house as built now (" + what + "), view " + v);
            }

            BufferedImage plan = this.plan(q, m, bx0, bz0, bw, bd, 6);
            ImageIO.write(plan, "png", new File(dir, name + "-plan.png"));
            tiles.add(BenchPicture.scaled(plan, 620));
            captions.add(name + ": from above: lot (grey), house now (red), shortened to 15 (green)");
            System.out.println("RICHSLANT " + name + " plot " + bestP + " " + what + " at " + Math.round(x0) + "," + Math.round(z0));
         }
      }

      ImageIO.write(BenchPicture.sheet(tiles, captions, 3, "Long slanting noble houses: now, and shortened to under 16 along the slant"), "png",
         new File(dir, "sheet.png"));
   }

   private BufferedImage plan(CityPlan.Plot q, double[] m, int bx0, int bz0, int bw, int bd, int s) {
      BufferedImage img = new BufferedImage(bw * s, bd * s, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new Color(0x9db87a));
      g.fillRect(0, 0, img.getWidth(), img.getHeight());
      // The world's block grid, to show the slant against it.
      g.setColor(new Color(0x8aa56a));
      for (int x = 0; x <= bw; x += 4) {
         g.drawLine(x * s, 0, x * s, img.getHeight());
      }

      for (int z = 0; z <= bd; z += 4) {
         g.drawLine(0, z * s, img.getWidth(), z * s);
      }

      fill(g, q.outline(), bx0, bz0, s, new Color(0xc9c2b2));
      if (q.front() != null && q.front().size() >= 2) {
         g.setColor(new Color(0x6b5a45));
         g.setStroke(new BasicStroke(5f));
         for (int i = 0; i + 1 < q.front().size(); i++) {
            double[] a = q.front().get(i);
            double[] b = q.front().get(i + 1);
            g.drawLine((int)((a[0] - bx0) * s), (int)((a[1] - bz0) * s), (int)((b[0] - bx0) * s), (int)((b[1] - bz0) * s));
         }
      }

      fill(g, q.footprint(), bx0, bz0, s, new Color(200, 60, 50, 170));
      List<double[]> cut = shortened(q.footprint(), m, 15.0);
      java.awt.Polygon poly = new java.awt.Polygon();
      for (double[] v : cut) {
         poly.addPoint((int)Math.round((v[0] - bx0) * s), (int)Math.round((v[1] - bz0) * s));
      }

      g.setColor(new Color(40, 150, 60));
      g.setStroke(new BasicStroke(4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{10f, 6f}, 0f));
      g.drawPolygon(poly);
      g.setColor(new Color(0x2b2622));
      g.drawString("street (brown edge)", 6, img.getHeight() - 8);
      g.dispose();
      return img;
   }

   private static void fill(Graphics2D g, List<double[]> pts, int bx0, int bz0, int s, Color c) {
      java.awt.Polygon poly = new java.awt.Polygon();
      for (double[] v : pts) {
         poly.addPoint((int)Math.round((v[0] - bx0) * s), (int)Math.round((v[1] - bz0) * s));
      }

      g.setColor(c);
      g.fillPolygon(poly);
   }
}
