/*
 * Settlements 2 - preview: terrain under the maps. Licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Paints land (paper tinted by height, shaded from the north-west, contour lines) and water, in map style. */
public final class TerrainRenderer {
   private final MapRenderer.Palette palette;

   public TerrainRenderer(MapRenderer.Palette palette) {
      this.palette = palette;
   }

   /** Fills the image with the terrain of the square of half-size `extent` blocks round (cx, cz). */
   public void paint(BufferedImage img, TerrainSource terrain, double cx, double cz, double extent) {
      int size = img.getWidth();
      double per = 2.0 * extent / size;
      int sea = terrain.seaLevel();
      Color paper = new Color(this.palette.paper());
      for (int py = 0; py < size; py++) {
         for (int px = 0; px < size; px++) {
            double x = cx - extent + px * per;
            double z = cz - extent + py * per;
            double h = terrain.height(x, z);
            int rgb;
            if (terrain.water(x, z)) {
               double depth = terrain.waterDepth(x, z);
               double t = Math.min(1.0, depth / 12.0);
               rgb = mix(0x9cbcb0, 0x6d9a97, t);
            } else {
               // Light from the north-west.
               double hx = terrain.height(x + per, z) - terrain.height(x - per, z);
               double hz = terrain.height(x, z + per) - terrain.height(x, z - per);
               double shade = Math.max(-0.35, Math.min(0.35, -(hx + hz) / (2.0 * per) * 0.9));
               double elev = Math.max(0.0, Math.min(1.0, (h - sea) / 70.0));
               int base = mix(paper.getRGB() & 0xffffff, 0xd8c79a, elev * 0.8);
               rgb = shade >= 0 ? mix(base, 0xffffff, shade * 0.6) : mix(base, 0x6b5a3e, -shade);
               // Contours every 4 blocks, stronger every 16.
               double hRight = terrain.height(x + per, z);
               double hDown = terrain.height(x, z + per);
               for (int interval : new int[]{16, 4}) {
                  boolean line = Math.floor(h / interval) != Math.floor(hRight / interval) || Math.floor(h / interval) != Math.floor(hDown / interval);
                  if (line) {
                     rgb = mix(rgb, 0x8a7a58, interval == 16 ? 0.45 : 0.18);
                     break;
                  }
               }
            }

            img.setRGB(px, py, rgb);
         }
      }
   }

   /** Draws the analysis on top (in block coordinates, the graphics already transformed): rivers' centre lines, peaks. */
   public void overlay(Graphics2D g, SiteAnalysis a) {
      g.setColor(new Color(0x1f4f7f));
      g.setStroke(new BasicStroke(6.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      for (SiteAnalysis.River river : a.rivers) {
         Path2D.Double p = new Path2D.Double();
         for (int k = 0; k < river.line().size(); k++) {
            double[] q = river.line().get(k);
            if (k == 0) {
               p.moveTo(q[0], q[1]);
            } else {
               p.lineTo(q[0], q[1]);
            }
         }

         g.draw(p);
      }

      g.setColor(new Color(0x8b2e1e));
      for (SiteAnalysis.Peak peak : a.peaks.subList(0, Math.min(5, a.peaks.size()))) {
         Path2D.Double tri = new Path2D.Double();
         double s = 22.0;
         tri.moveTo(peak.x(), peak.z() - s);
         tri.lineTo(peak.x() - s * 0.9, peak.z() + s * 0.6);
         tri.lineTo(peak.x() + s * 0.9, peak.z() + s * 0.6);
         tri.closePath();
         g.fill(tri);
      }
   }

   static int mix(int a, int b, double t) {
      int ar = a >> 16 & 255;
      int ag = a >> 8 & 255;
      int ab = a & 255;
      int br = b >> 16 & 255;
      int bg = b >> 8 & 255;
      int bb = b & 255;
      return (int)(ar + (br - ar) * t) << 16 | (int)(ag + (bg - ag) * t) << 8 | (int)(ab + (bb - ab) * t);
   }
}
