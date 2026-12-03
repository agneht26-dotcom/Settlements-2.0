/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.GroundPlan;
import java.awt.Color;
import java.awt.image.BufferedImage;

/**
 * M4: the ground plan seen from above. Three panels: the land as it is, the land as shaped (both hill-shaded, with
 * height bands), and the cut (red) and fill (blue) between them, with the plan's lots and walls outlined.
 */
public final class GroundRenderer {
   private GroundRenderer() {
   }

   public static BufferedImage render(CityPlan plan, GroundPlan ground, TerrainSource terrain, int size) {
      // The view: the town (its lots that are not farmland) and a margin.
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Plot p : plan.plots()) {
         if (!GroundPlan.farmland(p.use())) {
            for (double[] v : p.outline()) {
               b[0] = Math.min(b[0], v[0]);
               b[1] = Math.min(b[1], v[1]);
               b[2] = Math.max(b[2], v[0]);
               b[3] = Math.max(b[3], v[1]);
            }
         }
      }

      double cx = (b[0] + b[2]) / 2.0;
      double cz = (b[1] + b[3]) / 2.0;
      double half = Math.max(b[2] - b[0], b[3] - b[1]) / 2.0 + 40.0;
      double scale = 2.0 * half / size;
      BufferedImage img = new BufferedImage(size * 3, size, BufferedImage.TYPE_INT_RGB);
      double[][] before = new double[size][size];
      double[][] after = new double[size][size];
      boolean[][] wet = new boolean[size][size];
      for (int px = 0; px < size; px++) {
         for (int pz = 0; pz < size; pz++) {
            double x = cx - half + px * scale;
            double z = cz - half + pz * scale;
            double n = terrain.height(x, z);
            before[px][pz] = n;
            wet[px][pz] = terrain.water(x, z);
            double w = ground.covers(x, z) ? ground.weight(x, z) : 0.0;
            after[px][pz] = w <= 0.0 ? n : Math.round(n + (ground.target(x, z) - n) * w);
         }
      }

      // Numbers: cut and fill where the land is shaped, and the steps between neighbouring columns there.
      int[] cut = new int[6];
      int[] steps = new int[5];
      double worst = 0.0;
      for (int px = 0; px + 1 < size; px++) {
         for (int pz = 0; pz + 1 < size; pz++) {
            double x = cx - half + px * scale;
            double z = cz - half + pz * scale;
            if (wet[px][pz] || !ground.covers(x, z) || ground.weight(x, z) < 0.999) {
               continue;
            }

            double d = Math.abs(after[px][pz] - before[px][pz]);
            worst = Math.max(worst, d);
            cut[d < 1 ? 0 : d < 4 ? 1 : d < 8 ? 2 : d < 16 ? 3 : d < 32 ? 4 : 5]++;
            if (scale <= 1.0 && !wet[px + 1][pz]) {
               int st = (int)Math.abs(after[px + 1][pz] - after[px][pz]);
               steps[Math.min(4, st)]++;
            }
         }
      }

      System.out.printf("shaped columns: cut or fill <1: %d, 1-3: %d, 4-7: %d, 8-15: %d, 16-31: %d, 32+: %d (worst %.0f)%n", cut[0], cut[1], cut[2], cut[3],
         cut[4], cut[5], worst);
      if (scale <= 1.0) {
         System.out.printf("steps between neighbouring columns: 0: %d, 1: %d, 2: %d, 3: %d, 4+: %d%n", steps[0], steps[1], steps[2], steps[3], steps[4]);
      }

      for (int px = 0; px < size; px++) {
         for (int pz = 0; pz < size; pz++) {
            img.setRGB(px, pz, shade(before, wet, px, pz, size, scale));
            img.setRGB(size + px, pz, shade(after, wet, px, pz, size, scale));
            double d = after[px][pz] - before[px][pz];
            int rgb;
            if (wet[px][pz]) {
               rgb = 0x6f9ea0;
            } else if (Math.abs(d) < 0.5) {
               rgb = 0xf2ead8;
            } else if (d < 0) {
               double t = Math.min(1.0, -d / 16.0);
               rgb = mix(0xf2ead8, 0xc0392b, 0.25 + t * 0.75);
            } else {
               double t = Math.min(1.0, d / 16.0);
               rgb = mix(0xf2ead8, 0x2e6fb5, 0.25 + t * 0.75);
            }

            img.setRGB(size * 2 + px, pz, rgb);
         }
      }

      // The plan's lots and walls over the shaped land and the cut-and-fill map.
      java.awt.Graphics2D g = img.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      for (int panel = 1; panel <= 2; panel++) {
         java.awt.geom.AffineTransform at = new java.awt.geom.AffineTransform();
         at.translate(panel * size, 0);
         at.scale(1.0 / scale, 1.0 / scale);
         at.translate(-(cx - half), -(cz - half));
         java.awt.Graphics2D gg = (java.awt.Graphics2D)g.create();
         gg.transform(at);
         gg.setStroke(new java.awt.BasicStroke((float)(scale * 0.8)));
         gg.setColor(new Color(0, 0, 0, 70));
         for (CityPlan.Plot p : plan.plots()) {
            if (!GroundPlan.farmland(p.use())) {
               gg.draw(path(p.outline(), true));
            }
         }

         gg.setStroke(new java.awt.BasicStroke((float)(scale * 2.0)));
         gg.setColor(new Color(40, 40, 40, 200));
         for (CityPlan.Wall w : plan.walls()) {
            gg.draw(path(w.line(), true));
         }

         gg.dispose();
      }

      g.dispose();
      return img;
   }

   private static java.awt.geom.Path2D path(java.util.List<double[]> pts, boolean closed) {
      java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
      for (int i = 0; i < pts.size(); i++) {
         if (i == 0) {
            p.moveTo(pts.get(i)[0], pts.get(i)[1]);
         } else {
            p.lineTo(pts.get(i)[0], pts.get(i)[1]);
         }
      }

      if (closed) {
         p.closePath();
      }

      return p;
   }

   /** Hill shading from the north-west, with a band every 4 blocks of height. */
   private static int shade(double[][] h, boolean[][] wet, int px, int pz, int size, double scale) {
      if (wet[px][pz]) {
         return 0x6f9ea0;
      }

      int x0 = Math.max(0, px - 1);
      int x1 = Math.min(size - 1, px + 1);
      int z0 = Math.max(0, pz - 1);
      int z1 = Math.min(size - 1, pz + 1);
      double dx = (h[x1][pz] - h[x0][pz]) / ((x1 - x0) * scale);
      double dz = (h[px][z1] - h[px][z0]) / ((z1 - z0) * scale);
      double light = Math.max(0.0, Math.min(1.0, 0.75 - (dx + dz) * 0.9));
      double band = ((int)Math.floor(h[px][pz] / 4.0) & 1) == 0 ? 0.0 : 0.04;
      int base = mix(0xd9cfa6, 0x8f9f6a, Math.max(0.0, Math.min(1.0, (h[px][pz] - 60.0) / 60.0)));
      return mix(0x2b2b2b, base, Math.max(0.0, Math.min(1.0, light + 0.25 - band)));
   }

   private static int mix(int a, int b, double t) {
      int r = (int)(((a >> 16) & 255) * (1.0 - t) + ((b >> 16) & 255) * t);
      int gg = (int)(((a >> 8) & 255) * (1.0 - t) + ((b >> 8) & 255) * t);
      int bb = (int)((a & 255) * (1.0 - t) + (b & 255) * t);
      return r << 16 | gg << 8 | bb;
   }
}
