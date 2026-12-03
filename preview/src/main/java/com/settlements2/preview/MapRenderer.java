/*
 * Settlements 2 - preview renderer. Draws a planned city the way watabou's CityMap does (TownGeneratorOS, GPL-3.0).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou. Modified for Settlements 2 in 2026: written in Java.
 * Licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.wards.Castle;
import com.settlements2.core.watabou.wards.Ward;
import com.settlements2.core.watabou.wards.WardType;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Renders a Model to an image in map style. */
public final class MapRenderer {
   /** The original's palettes: paper, light, medium, dark. */
   public record Palette(int paper, int light, int medium, int dark) {
      public static final Palette DEFAULT = new Palette(0xccc5b8, 0x99948a, 0x67635c, 0x1a1917);
      public static final Palette COLOUR = new Palette(0xfff2c8, 0xd6a36e, 0x869a81, 0x4c5950);
      public static final Palette ANCIENT = new Palette(0xccc5a3, 0xa69974, 0x806f4d, 0x342414);
      public static final Palette INK = new Palette(0xcccac2, 0x9a979b, 0x6c6974, 0x130f26);
   }

   private static final double NORMAL_STROKE = 0.3;
   private static final double THICK_STROKE = 1.8;

   private final Palette palette;
   private final boolean labels;
   /** Patch outlines (red, by ring), river vertices (blue) and gates (green) on top, for diagnosis. */
   public boolean debug;

   public MapRenderer(Palette palette, boolean labels) {
      this.palette = palette;
      this.labels = labels;
   }

   public BufferedImage render(Model model, int size) {
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setColor(new Color(this.palette.paper));
      g.fillRect(0, 0, size, size);
      double extent = Math.max(10.0, model.cityRadius) * 1.15;
      double scale = size / (2.0 * extent);
      g.translate(size / 2.0, size / 2.0);
      g.scale(scale, scale);
      this.draw(g, model);
      if (this.labels) {
         g.setFont(new Font(Font.SERIF, Font.BOLD, 4));
         g.setColor(new Color(this.palette.dark));
         for (Patch patch : model.patches) {
            String label = patch.ward == null ? null : patch.ward.getLabel();
            if (label != null && patch.withinCity) {
               Point c = patch.shape.centroid();
               g.drawString(label, (float)(c.x - label.length()), (float)c.y);
            }
         }
      }

      g.dispose();
      return img;
   }

   /**
    * The city drawn at block scale (one model unit = `unit` blocks) over the terrain of the square of half-size
    * `extent` blocks round 0, 0, with the site analysis on top when given.
    */
   public BufferedImage renderOnTerrain(Model model, com.settlements2.core.terrain.TerrainSource terrain, com.settlements2.core.terrain.SiteAnalysis analysis,
      int size, double extent, double unit) {
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      new TerrainRenderer(this.palette).paint(img, terrain, 0.0, 0.0, extent);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      double scale = size / (2.0 * extent);
      g.translate(size / 2.0, size / 2.0);
      g.scale(scale, scale);
      if (analysis != null) {
         java.awt.Stroke saved = g.getStroke();
         new TerrainRenderer(this.palette).overlay(g, analysis);
         g.setStroke(saved);
      }

      if (model != null) {
         g.scale(unit, unit);
         this.draw(g, model);
      }

      g.dispose();
      return img;
   }

   /** S2: a city planned on a site, drawn over its land (extent: half the shown square, in blocks round the city). */
   public BufferedImage renderOnSite(Model model, int size, double extent) {
      com.settlements2.core.city.Site site = model.site;
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      new TerrainRenderer(this.palette).paint(img, site.terrain, site.cx, site.cz, extent);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      double scale = size / (2.0 * extent);
      g.translate(size / 2.0, size / 2.0);
      g.scale(scale * site.unit, scale * site.unit);
      this.draw(g, model);
      g.dispose();
      return img;
   }

   /** A failed attempt: the land, every patch (inner ones filled by ring) and the river corners. */
   public BufferedImage renderAttempt(Model model, int size, double extent, String why) {
      com.settlements2.core.city.Site site = model.site;
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      new TerrainRenderer(this.palette).paint(img, site.terrain, site.cx, site.cz, extent);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(Color.BLACK);
      g.drawString(why, 8, 16);
      double scale = size / (2.0 * extent);
      g.translate(size / 2.0, size / 2.0);
      g.scale(scale * site.unit, scale * site.unit);
      Color[] byRing = {new Color(0xd02020), new Color(0xd08020), new Color(0x9020d0), new Color(0x2080d0)};
      for (Patch patch : model.patches) {
         if (patch.withinCity || patch.ring >= 0) {
            Color c = patch == model.citadel ? Color.BLACK : patch.ring >= 0 ? byRing[patch.ring % byRing.length] : Color.GRAY;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 70));
            g.fill(path(patch.shape, true));
         }

         g.setStroke(new BasicStroke(0.2f));
         g.setColor(patch.water ? new Color(0x2050ff) : new Color(0x404040));
         g.draw(path(patch.shape, true));
      }

      g.setColor(new Color(0x0030ff));
      for (Point v : model.riverVertices) {
         g.fill(new Ellipse2D.Double(v.x - 0.6, v.y - 0.6, 1.2, 1.2));
      }

      g.dispose();
      return img;
   }

   /** S2: a village or hamlet over its land: fields, roads, the green, plots and houses, the palisade. */
   public BufferedImage renderVillage(com.settlements2.core.city.village.VillagePlan plan, int size, double extent) {
      com.settlements2.core.city.Site site = plan.site;
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      new TerrainRenderer(this.palette).paint(img, site.terrain, site.cx, site.cz, extent);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      double scale = size / (2.0 * extent);
      g.translate(size / 2.0, size / 2.0);
      g.scale(scale * site.unit, scale * site.unit);
      this.drawLots(g, plan.fabric);
      for (List<Point> road : plan.roads) {
         Path2D p = path(road, false);
         g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(new Color(this.palette.medium));
         g.draw(p);
         g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(new Color(this.palette.paper));
         g.draw(p);
      }

      if (plan.green != null) {
         g.setColor(plan.form == com.settlements2.core.city.village.VillagePlan.Form.GREEN ? new Color(0xd6e2ad) : new Color(this.palette.paper));
         g.fill(path(plan.green, true));
      }

      for (com.settlements2.core.city.fabric.Lot lot : plan.fabric.lots) {
         List<Polygon> parts = new ArrayList<>(lot.sheds);
         if (lot.footprint != null && lot.use != com.settlements2.core.city.fabric.Lot.Use.LANDMARK) {
            parts.add(lot.footprint);
         }

         for (Polygon b : parts) {
            Path2D p = path(b, true);
            g.setColor(new Color(this.palette.light));
            g.fill(p);
            g.setColor(new Color(this.palette.dark));
            g.setStroke(new BasicStroke((float)NORMAL_STROKE));
            g.draw(p);
         }
      }

      this.drawLandmarks(g, plan.fabric);
      g.setColor(new Color(0x7f9c5a));
      for (Point t : plan.fabric.trees) {
         g.fill(new Ellipse2D.Double(t.x - 0.5, t.y - 0.5, 1.0, 1.0));
      }

      if (plan.palisade != null) {
         g.setColor(new Color(0x6b4f33));
         g.setStroke(new BasicStroke(0.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{0.8f, 0.3f}, 0f));
         g.draw(path(plan.palisade, true));
         g.setColor(new Color(this.palette.paper));
         for (Point gate : plan.palisadeGates) {
            g.fill(new Ellipse2D.Double(gate.x - 1.0, gate.y - 1.0, 2.0, 2.0));
         }
      }

      g.dispose();
      return img;
   }

   /** S2: lots of a fabric - gardens, courtyards, fields, churchyards tinted; plot lines; squares and trees. */
   private void drawLots(Graphics2D g, com.settlements2.core.city.fabric.Fabric fabric) {
      Color garden = new Color(0xdfe3b8);
      Color court = new Color(0xeee3c4);
      Color line = new Color(0xc9b48f);
      for (com.settlements2.core.city.fabric.Lot lot : fabric.lots) {
         Path2D p = path(lot.shape, true);
         Color fill = switch (lot.use) {
            case GARDEN, VACANT -> garden;
            case COURTYARD, YARD -> court;
            case CEMETERY -> new Color(0xc9d3ae);
            case PASTURE -> new Color(0xdbe6b4);
            case ORCHARD -> new Color(0xcfdca0);
            case VINEYARD -> new Color(0xd3cf9c);
            case FIELD -> fieldColour(lot.crop);
            default -> null;
         };
         if (fill != null) {
            // Softened towards the paper, so the town stays the thing to look at.
            Color paper = new Color(this.palette.paper);
            double k = lot.use == com.settlements2.core.city.fabric.Lot.Use.FIELD || lot.use == com.settlements2.core.city.fabric.Lot.Use.PASTURE ? 0.55 : 0.0;
            g.setColor(new Color((int)(fill.getRed() * (1 - k) + paper.getRed() * k), (int)(fill.getGreen() * (1 - k) + paper.getGreen() * k),
               (int)(fill.getBlue() * (1 - k) + paper.getBlue() * k)));
            g.fill(p);
         }

         boolean open = switch (lot.use) {
            case FIELD, PASTURE, ORCHARD, VINEYARD -> true;
            default -> false;
         };
         g.setColor(open ? new Color(0xd6c89a) : line);
         g.setStroke(new BasicStroke((float)(NORMAL_STROKE * 0.6)));
         g.draw(p);
         if (lot.use == com.settlements2.core.city.fabric.Lot.Use.ORCHARD || lot.use == com.settlements2.core.city.fabric.Lot.Use.VINEYARD) {
            // Rows of trees or vines.
            g.setColor(new Color(0x9fb878));
            double[] b = boxOf(lot.shape);
            for (double x = b[0]; x < b[2]; x += 1.2) {
               for (double y = b[1]; y < b[3]; y += 1.2) {
                  if (com.settlements2.core.city.Footprints.inside(lot.shape, x, y)) {
                     g.fill(new Ellipse2D.Double(x - 0.3, y - 0.3, 0.6, 0.6));
                  }
               }
            }
         }
      }

      // Squares where main streets meet, and trees.
      g.setColor(new Color(this.palette.paper));
      for (Polygon sq : fabric.squares) {
         g.fill(path(sq, true));
      }

      g.setColor(new Color(0x7f9c5a));
      for (Point t : fabric.trees) {
         g.fill(new Ellipse2D.Double(t.x - 0.5, t.y - 0.5, 1.0, 1.0));
      }
   }

   /** S2: landmark buildings over the ordinary ones. */
   private void drawLandmarks(Graphics2D g, com.settlements2.core.city.fabric.Fabric fabric) {
      for (com.settlements2.core.city.fabric.Lot lot : fabric.lots) {
         if (lot.use != com.settlements2.core.city.fabric.Lot.Use.LANDMARK || lot.footprint == null
            || "citadel".equals(lot.landmark) || "cathedral".equals(lot.landmark)) {
            continue;
         }

         Path2D p = path(lot.footprint, true);
         g.setColor("wizard_tower".equals(lot.landmark) || "mage_tower".equals(lot.landmark) ? new Color(0x8a6fb0) : "librarian".equals(lot.landmark) ? new Color(0x6a4a8a) : "farmer".equals(lot.landmark) || "shepherd".equals(lot.landmark) ? new Color(0x9a7a40) : "arena".equals(lot.landmark) ? new Color(0xc9a46a) : new Color(0xb07a4a));
         g.fill(p);
         g.setColor(new Color(this.palette.dark));
         g.setStroke(new BasicStroke((float)(NORMAL_STROKE * 2.0)));
         g.draw(p);
      }
   }

   private void draw(Graphics2D g, Model model) {
      // S2: the lots (gardens and courtyards tinted, plot lines faint) under the buildings.
      if (model.fabric != null) {
         this.drawLots(g, model.fabric);
      }

      for (Polygon road : model.roads) {
         this.drawRoad(g, road);
      }

      for (Patch patch : model.patches) {
         Ward ward = patch.ward;
         if (ward == null) {
            continue;
         }

         WardType type = ward.type();
         switch (type) {
            case CASTLE -> this.drawBuilding(g, ward.geometry, this.palette.light, this.palette.dark, NORMAL_STROKE * 2.0);
            case CATHEDRAL -> this.drawBuilding(g, ward.geometry, this.palette.light, this.palette.dark, NORMAL_STROKE);
            case PARK -> {
               // S2: a park's lawns and groves in green, so they never read as water.
               g.setColor(this.palette == Palette.COLOUR ? new Color(0xb9cf8e) : new Color(this.palette.medium));
               for (Polygon grove : ward.geometry) {
                  g.fill(path(grove, true));
               }
            }
            case COUNTRYSIDE, WATER -> {
            }
            default -> {
               for (Polygon building : ward.geometry) {
                  Path2D p = path(building, true);
                  g.setColor(new Color(this.palette.light));
                  g.fill(p);
                  g.setColor(new Color(this.palette.dark));
                  g.setStroke(new BasicStroke((float)NORMAL_STROKE));
                  g.draw(p);
               }
            }
         }
      }

      // S2: the landmarks over the ordinary buildings: darker, heavier outline; wizard towers tinted.
      if (model.fabric != null) {
         this.drawLandmarks(g, model.fabric);
      }

      // S2: bridges - the streets and roads where they cross water.
      if (model.site != null) {
         for (Polygon artery : model.arteries) {
            for (int i = 1; i < artery.size(); i++) {
               Point a = artery.get(i - 1);
               Point b = artery.get(i);
               Point m = new Point((a.x + b.x) / 2.0, (a.y + b.y) / 2.0);
               if (model.riverVertices.contains(a) || model.riverVertices.contains(b) || model.site.water(m)) {
                  this.drawBridge(g, a, b);
               }
            }
         }
      }

      // S2: every ring, the outer one first.
      for (CurtainWall w : model.walls()) {
         this.drawWall(g, w, false);
      }

      if (model.citadel != null && model.citadel.ward instanceof Castle castle) {
         this.drawWall(g, castle.wall, true);
      }

      if (this.debug && model.site != null) {
         // Buildings standing on water, in red.
         g.setColor(new Color(0xff0000));
         for (Patch patch : model.patches) {
            if (patch.ward == null) {
               continue;
            }

            for (Polygon b : patch.ward.geometry) {
               boolean wet = false;
               for (Point v : com.settlements2.core.city.Footprints.samples(b, 0.7, 0.0)) {
                  wet |= model.site.water(v);
               }

               if (wet) {
                  g.fill(path(b, true));
               }
            }
         }
      }

      if (this.debug) {
         Color[] byRing = {new Color(0xd02020), new Color(0xd08020), new Color(0x9020d0), new Color(0x2080d0)};
         g.setStroke(new BasicStroke(0.15f));
         for (Patch patch : model.patches) {
            g.setColor(patch.water ? new Color(0x2050ff) : patch.ring >= 0 ? byRing[patch.ring % byRing.length] : new Color(0x808080));
            g.draw(path(patch.shape, true));
         }

         g.setColor(new Color(0x00c0c0));
         for (List<double[]> river : model.rivers) {
            Path2D line = new Path2D.Double();
            line.moveTo(river.get(0)[0], river.get(0)[1]);
            for (double[] p : river) {
               line.lineTo(p[0], p[1]);
            }

            g.draw(line);
         }

         g.setColor(new Color(0x0030ff));
         for (Point v : model.riverVertices) {
            g.fill(new Ellipse2D.Double(v.x - 0.5, v.y - 0.5, 1.0, 1.0));
         }

         if (!model.axis.isEmpty()) {
            g.setColor(new Color(0xff00ff));
            double[] a = model.axis.get(0);
            double[] b = model.axis.get(model.axis.size() - 1);
            g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
         }

         g.setColor(new Color(0x00a000));
         for (Point v : model.gates) {
            g.fill(new Ellipse2D.Double(v.x - 0.8, v.y - 0.8, 1.6, 1.6));
         }
      }
   }

   private static Color fieldColour(String crop) {
      if (crop == null) {
         return new Color(0xe6dca0);
      }

      return switch (crop) {
         case "wheat" -> new Color(0xeadb98);
         case "barley" -> new Color(0xe2d6a2);
         case "potatoes" -> new Color(0xd9d2a6);
         case "carrots" -> new Color(0xe8cf98);
         case "beetroots" -> new Color(0xdcc8a0);
         case "flax" -> new Color(0xd3dcb0);
         default -> new Color(0xd8dfa8);
      };
   }

   private static double[] boxOf(List<Point> p) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point v : p) {
         b[0] = Math.min(b[0], v.x);
         b[1] = Math.min(b[1], v.y);
         b[2] = Math.max(b[2], v.x);
         b[3] = Math.max(b[3], v.y);
      }

      return b;
   }

   private void drawRoad(Graphics2D g, Polygon road) {
      g.setStroke(new BasicStroke((float)(Ward.MAIN_STREET + NORMAL_STROKE), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(this.palette.medium));
      g.draw(path(road, false));
      g.setStroke(new BasicStroke((float)(Ward.MAIN_STREET - NORMAL_STROKE), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(this.palette.paper));
      g.draw(path(road, false));
   }

   private void drawBridge(Graphics2D g, Point a, Point b) {
      Line2D line = new Line2D.Double(a.x, a.y, b.x, b.y);
      g.setColor(new Color(this.palette.dark));
      g.setStroke(new BasicStroke((float)(Ward.MAIN_STREET + NORMAL_STROKE * 3.0), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      g.draw(line);
      g.setColor(new Color(this.palette.paper));
      g.setStroke(new BasicStroke((float)(Ward.MAIN_STREET), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      g.draw(line);
   }

   private void drawWall(Graphics2D g, CurtainWall wall, boolean large) {
      g.setColor(new Color(this.palette.dark));
      g.setStroke(new BasicStroke((float)THICK_STROKE, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
      // S2: the built line (on the bank where the plan runs along a river or shore), only its own sections.
      List<Point> line = wall.line();
      List<Boolean> sections = wall.lineSections();
      if (!sections.contains(false)) {
         g.draw(path(line, true));
      } else {
         int len = line.size();
         int start = sections.indexOf(false);
         List<Point> run = new ArrayList<>();
         for (int k = 1; k <= len; k++) {
            int i = (start + k) % len;
            if (sections.get(i)) {
               if (run.isEmpty()) {
                  run.add(line.get(i));
               }

               run.add(line.get((i + 1) % len));
            } else if (!run.isEmpty()) {
               g.draw(path(run, false));
               run = new ArrayList<>();
            }
         }

         if (!run.isEmpty()) {
            g.draw(path(run, false));
         }
      }

      for (Point gate0 : wall.gates) {
         if (wall.drowned(gate0)) {
            continue;
         }

         Point gate = wall.builtPosition(gate0);
         Point dir = wall.shape.next(gate0).subtract(wall.shape.prev(gate0));
         dir.normalize(THICK_STROKE * 1.5);
         g.setStroke(new BasicStroke((float)(THICK_STROKE * 2.0), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
         g.draw(new Line2D.Double(gate.x - dir.x, gate.y - dir.y, gate.x + dir.x, gate.y + dir.y));
      }

      double r = THICK_STROKE * (large ? 1.5 : 1.0);
      for (Point t0 : wall.towers) {
         if (wall.drowned(t0)) {
            continue;
         }

         Point t = wall.builtPosition(t0);
         g.fill(new Ellipse2D.Double(t.x - r, t.y - r, r * 2.0, r * 2.0));
      }

      // S2: where the wall stops at a river or the sea.
      for (Point t : wall.bankTowers) {
         g.fill(new Ellipse2D.Double(t.x - r * 1.2, t.y - r * 1.2, r * 2.4, r * 2.4));
      }
   }

   private void drawBuilding(Graphics2D g, List<Polygon> blocks, int fill, int line, double thickness) {
      g.setColor(new Color(line));
      g.setStroke(new BasicStroke((float)(thickness * 2.0), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
      for (Polygon block : blocks) {
         g.draw(path(block, true));
      }

      g.setColor(new Color(fill));
      for (Polygon block : blocks) {
         g.fill(path(block, true));
      }
   }

   private static Path2D path(List<Point> points, boolean closed) {
      Path2D.Double p = new Path2D.Double();
      for (int i = 0; i < points.size(); i++) {
         Point v = points.get(i);
         if (i == 0) {
            p.moveTo(v.x, v.y);
         } else {
            p.lineTo(v.x, v.y);
         }
      }

      if (closed) {
         p.closePath();
      }

      return p;
   }
}
