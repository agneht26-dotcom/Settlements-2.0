/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The countryside round the terraced acropolis (the user's 29th list, 1a.29: "the other side of acropolis is just tree
 * farms, is it supposed to be like that?"): each acropolis planned on a hilltop, its lots from above coloured by use
 * over the ground's height, and per side (north, east, south, west of the middle) the area of each use outside the
 * outer wall. `./gradlew :core:castleBench --tests "*AcropolisCountryRender"` ->
 * `build/claude/renders/acropolis-country/` (country.txt lists the areas).
 */
@Tag("bench")
class AcropolisCountryRender {
   static final Map<String, Color> COLOURS = Map.of("field", new Color(220, 200, 90), "pasture", new Color(150, 210, 110), "woodlot",
      new Color(30, 110, 40), "orchard", new Color(200, 120, 160), "vineyard", new Color(130, 60, 140), "landmark", new Color(200, 60, 40), "house",
      new Color(120, 80, 50));

   static double area(List<double[]> poly) {
      double a = 0;
      for (int i = 0; i < poly.size(); i++) {
         double[] u = poly.get(i);
         double[] v = poly.get((i + 1) % poly.size());
         a += u[0] * v[1] - v[0] * u[1];
      }

      return Math.abs(a) / 2.0;
   }

   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         File dir = new File("build/claude/renders/acropolis-country");
         dir.mkdirs();
         CityPlanner planner = CityPlanner.builtIn();
         StringBuilder report = new StringBuilder();
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (long seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLTOP, seed, 900.0);
               CityPlanner.Planned p = planner.plan(terrain, 0, 0, tier, seed, planner.recipe("acropolis"));
               CityPlan plan = CityPlan.of(p);
               CityPlan.Wall outer = null;
               for (CityPlan.Wall wall : plan.walls()) {
                  outer = "outer".equals(wall.kind()) ? wall : outer;
               }

               double cx = plan.centreX();
               double cz = plan.centreZ();
               double reach = 50;
               for (CityPlan.Plot q : plan.plots()) {
                  for (double[] v : q.outline()) {
                     reach = Math.max(reach, Math.max(Math.abs(v[0] - cx), Math.abs(v[1] - cz)));
                  }
               }

               int half = (int)Math.ceil(reach) + 10;
               int scale = half > 400 ? 1 : 2;
               BufferedImage img = new BufferedImage(2 * half * scale, 2 * half * scale, BufferedImage.TYPE_INT_RGB);
               double lo = Double.MAX_VALUE;
               double hi = -Double.MAX_VALUE;
               for (int x = -half; x < half; x += 4) {
                  for (int z = -half; z < half; z += 4) {
                     double h = terrain.height(cx + x, cz + z);
                     lo = Math.min(lo, h);
                     hi = Math.max(hi, h);
                  }
               }

               for (int x = 0; x < 2 * half * scale; x++) {
                  for (int z = 0; z < 2 * half * scale; z++) {
                     double wx = cx - half + x / (double)scale;
                     double wz = cz - half + z / (double)scale;
                     int g = (int)(60 + 150 * (terrain.height(wx, wz) - lo) / Math.max(1, hi - lo));
                     img.setRGB(x, z, terrain.ocean(wx, wz) ? 0x3060c0 : new Color(g, g, g).getRGB());
                  }
               }

               Graphics2D gr = img.createGraphics();
               Map<String, double[]> sides = new TreeMap<>();
               for (CityPlan.Plot q : plan.plots()) {
                  Polygon poly = new Polygon();
                  for (double[] v : q.outline()) {
                     poly.addPoint((int)Math.round((v[0] - cx + half) * scale), (int)Math.round((v[1] - cz + half) * scale));
                  }

                  String use = "tree_farm".equals(q.landmark()) ? "tree_farm" : q.use();
                  Color col = "tree_farm".equals(use) ? new Color(0, 60, 20) : COLOURS.getOrDefault(use, new Color(170, 170, 200));
                  gr.setColor(col);
                  gr.fillPolygon(poly);
                  double[] c = Shapes.centre(q.outline());
                  if (outer != null && !Shapes.inside(outer.line(), c[0], c[1])) {
                     double dx = c[0] - cx;
                     double dz = c[1] - cz;
                     int side = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
                     sides.computeIfAbsent(use, k -> new double[4])[side] += area(q.outline());
                  }
               }

               for (CityPlan.Wall wall : plan.walls()) {
                  Polygon poly = new Polygon();
                  for (double[] v : wall.line()) {
                     poly.addPoint((int)Math.round((v[0] - cx + half) * scale), (int)Math.round((v[1] - cz + half) * scale));
                  }

                  gr.setColor("outer".equals(wall.kind()) ? Color.BLACK : Color.RED);
                  gr.setStroke(new BasicStroke(2f));
                  gr.drawPolygon(poly);
               }

               gr.dispose();
               String at = tier.id + "-" + seed + (p.fallback() ? "-fellback-" + p.recipe().id : "");
               ImageIO.write(img, "png", new File(dir, at + ".png"));
               report.append(at).append(" (outside the outer wall, square blocks: N E S W; ground ").append(Math.round(lo)).append("..")
                  .append(Math.round(hi)).append(")\n");
               for (Map.Entry<String, double[]> e : sides.entrySet()) {
                  double[] s = e.getValue();
                  report.append(String.format("  %-10s %7.0f %7.0f %7.0f %7.0f%n", e.getKey(), s[0], s[1], s[2], s[3]));
               }
            }
         }

         java.nio.file.Files.writeString(new File(dir, "country.txt").toPath(), report);
         System.out.println("ACROPOLISCOUNTRY\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
