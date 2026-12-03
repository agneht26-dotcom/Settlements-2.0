/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.Territory;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.GroundPlan;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * M4: a stretch of the world as the mod plans it: every settlement whose reach touches the view, each cut to its
 * territory, over the land. The territories' edges are drawn thin, so the shared fields between neighbours show.
 */
public final class WorldRenderer {
   private WorldRenderer() {
   }

   public static BufferedImage render(TerrainSource terrain, Atlas atlas, double cx, double cz, double half, int size) {
      double scale = 2.0 * half / size;
      double x0 = cx - half;
      double z0 = cz - half;
      List<Atlas.Site> shown = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         if (s.touches(x0, z0, x0 + 2.0 * half, z0 + 2.0 * half)) {
            shown.add(s);
         }
      }

      Map<Integer, CityPlan> plans = new ConcurrentHashMap<>();
      shown.parallelStream().forEach(s -> plans.put(s.id(),
         SettlementPlanner.builtIn().plan(terrain, s.x(), s.z(), s.tier(), s.seed()).blocks(atlas.territory(s))));
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      int[] owner = new int[size * size];
      List<Territory> territories = new ArrayList<>();
      for (Atlas.Site s : shown) {
         territories.add(atlas.territory(s));
      }

      for (int px = 0; px < size; px++) {
         for (int pz = 0; pz < size; pz++) {
            double x = x0 + (px + 0.5) * scale;
            double z = z0 + (pz + 0.5) * scale;
            double h = terrain.height(x, z);
            int rgb;
            if (terrain.water(x, z)) {
               rgb = 0x5b84c4;
            } else {
               double e = terrain.height(x + scale, z) - h;
               double f = Math.max(0.75, Math.min(1.2, 1.0 - e / scale * 0.8));
               double k = Math.max(0.0, Math.min(1.0, (h - 63.0) / 90.0));
               int r = (int)((0x9c + (0xd8 - 0x9c) * k) * f);
               int g = (int)((0xb8 + (0xd0 - 0xb8) * k) * f);
               int b = (int)((0x7c + (0xc0 - 0x7c) * k) * f);
               rgb = Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
            }

            img.setRGB(px, pz, rgb);
            owner[px * size + pz] = -1;
            for (int t = 0; t < territories.size(); t++) {
               if (territories.get(t).owns(x, z, 0.0)) {
                  owner[px * size + pz] = t;
                  break;
               }
            }
         }
      }

      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.scale(1.0 / scale, 1.0 / scale);
      g.translate(-x0, -z0);
      for (Atlas.Site s : shown) {
         CityPlan plan = plans.get(s.id());
         for (CityPlan.Plot p : plan.plots()) {
            boolean farm = GroundPlan.farmland(p.use());
            g.setColor(switch (p.use()) {
               case "field" -> new Color(0xe3d38f);
               case "orchard" -> new Color(0xa9c47a);
               case "pasture" -> new Color(0xc7dc9a);
               case "vineyard" -> new Color(0xb9a27c);
               default -> farm ? new Color(0xd8cf9a) : new Color(0xf0e6cc);
            });
            g.fill(path(p.outline(), true));
         }

         g.setStroke(new BasicStroke((float)(scale * 0.6)));
         g.setColor(new Color(0xb39a6a));
         for (List<double[]> r : plan.roads()) {
            g.draw(path(r, false));
         }

         g.setColor(new Color(0x9a9a9a));
         for (List<double[]> st : plan.streets()) {
            g.draw(path(st, false));
         }

         g.setColor(new Color(0x7a4e2d));
         for (CityPlan.Plot p : plan.plots()) {
            if (p.footprint() != null) {
               g.fill(path(p.footprint(), true));
            }
         }

         g.setStroke(new BasicStroke((float)Math.max(4.0, scale * 1.2)));
         g.setColor(new Color(0x3a3a3a));
         for (CityPlan.Wall w : plan.walls()) {
            g.draw(path(w.line(), true));
         }
      }

      g.dispose();
      // The territories' edges.
      for (int px = 1; px < size; px++) {
         for (int pz = 1; pz < size; pz++) {
            int o = owner[px * size + pz];
            if (o != owner[(px - 1) * size + pz] || o != owner[px * size + pz - 1]) {
               img.setRGB(px, pz, 0x8a3b2e);
            }
         }
      }

      Graphics2D l = img.createGraphics();
      l.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      l.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, size / 80)));
      for (Atlas.Site s : shown) {
         int px = (int)((s.x() - x0) / scale);
         int pz = (int)((s.z() - z0) / scale);
         l.setColor(Color.BLACK);
         l.fillOval(px - 3, pz - 3, 6, 6);
         String label = s.tier().id.replace('_', ' ');
         l.setColor(new Color(255, 255, 255, 200));
         l.drawString(label, px + 6, pz - 4);
         l.setColor(new Color(0x202020));
         l.drawString(label, px + 5, pz - 5);
      }

      l.dispose();
      System.out.printf("%d settlements in view, %d plots%n", shown.size(), plans.values().stream().mapToInt(p -> p.plots().size()).sum());
      return img;
   }

   private static Path2D path(List<double[]> points, boolean closed) {
      Path2D.Double p = new Path2D.Double();
      for (int i = 0; i < points.size(); i++) {
         double[] v = points.get(i);
         if (i == 0) {
            p.moveTo(v[0], v[1]);
         } else {
            p.lineTo(v[0], v[1]);
         }
      }

      if (closed) {
         p.closePath();
      }

      return p;
   }
}
