/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Roads step 4b (docs/ROADS.md §11.12): a road between settlements routed with a settlement's plan known (PlanCost)
 * starts at the end of one of its roads (a town's gate road, a village's road) and crosses to the far side of its land
 * without standing on a lot or inside the walls, on the settlement's own ways where it can. A village and a town on hills
 * and by a river; drawn into build/claude/renders/roads/plancost-*.png (closed red, its ways yellow, the road orange).
 */
class PlanCostTest {
   @Test
   void roadsCrossASettlementBetweenItsLots() {
      List<String> out = new ArrayList<>();
      int bad = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, 3, 900.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3).blocks();
            int[] b = bounds(plan);
            PlanCost cost = PlanCost.of(plan, b);
            // From the far end of its farthest road, to as far on the other side.
            double[] from = null;
            double fromD = -1.0;
            List<List<double[]>> ways = !plan.roads().isEmpty() ? plan.roads() : !plan.streets().isEmpty() ? plan.streets() : plan.lanes();
            for (List<double[]> road : ways) {
               for (double[] end : new double[][]{road.get(0), road.get(road.size() - 1)}) {
                  double d = Math.hypot(end[0] - plan.centreX(), end[1] - plan.centreZ());
                  if (d > fromD) {
                     fromD = d;
                     from = end;
                  }
               }
            }

            double reach = Math.max(b[2] - b[0], b[3] - b[1]) * 0.5 + 64.0;
            double[] to = {plan.centreX() - (from[0] - plan.centreX()) / fromD * reach, plan.centreZ() - (from[1] - plan.centreZ()) / fromD * reach};
            Route.Cost c = new Route.Cost() {
               @Override
               public double factor(double x, double z) {
                  return cost.factor(x, z, PlanCost.CELL);
               }

               @Override
               public double factor(double x, double z, double step) {
                  return cost.factor(x, z, step);
               }
            };
            long t0 = System.nanoTime();
            RoadLine line = Route.road(terrain, from, to, RoadClass.TRADE, c, Double.NaN, Double.NaN);
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            int closed = 0;
            int clipped = 0;
            StringBuilder spots = new StringBuilder();
            int cheap = 0;
            int farm = 0;
            if (line != null) {
               for (int i = 0; i < line.size(); i++) {
                  double x = line.x[i];
                  double z = line.z[i];
                  if (cost.closed(x, z)) {
                     clipped++;
                  }

                  // (Deep in a lot: closed 4 blocks off on every side too. The smoothing's arcs cut a corner by up to
                  // about 7 blocks, so a road's middle may clip a lot's edge beside its own ways; step 5 lays it.)
                  if (cost.closed(x, z) && cost.closed(x + 4, z) && cost.closed(x - 4, z) && cost.closed(x, z + 4) && cost.closed(x, z - 4)) {
                     closed++;
                     // (Where along it: blocks from its start and from its end.)
                     if (closed <= 3) {
                        spots.append(' ').append(i).append('/').append(line.size() - 1 - i);
                     }
                  }

                  cheap += cost.at(line.x[i], line.z[i]) == PlanCost.CHEAP ? 1 : 0;
                  farm += cost.at(line.x[i], line.z[i]) == PlanCost.FARM ? 1 : 0;
               }
            }

            String where = tier.id + " " + kind;
            out.add(where + ": " + plan.plots().size() + " lots, " + plan.roads().size() + " roads, " + plan.streets().size() + " streets, " + plan.lanes().size() + " lanes; " + (line == null ? "NO ROUTE" : Math.round(line.length()) + " blocks, " + closed + " points deep in a lot or inside the walls" + spots + " (" + clipped + " on a lot's edge), "
               + cheap + " on its own ways, " + farm + " across farm lots") + " (" + ms + " ms)");
            bad += line == null || closed > 0 ? 1 : 0;
            draw(plan, cost, b, line, from, to, "plancost-" + tier.id + "-" + kind.name().toLowerCase() + ".png");
         }
      }

      String summary = String.join("\n", out);
      System.out.println("PlanCostTest:\n" + summary);
      try {
         File f = new File("build/claude/renders/roads/plancost.txt");
         f.getParentFile().mkdirs();
         java.nio.file.Files.writeString(f.toPath(), summary + System.lineSeparator());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      assertTrue(bad == 0, "roads deep in lots or not found:\n" + summary);
   }

   static int[] bounds(CityPlan plan) {
      double[] r = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      List<List<double[]>> all = new ArrayList<>(plan.roads());
      all.addAll(plan.lanes());
      for (CityPlan.Plot p : plan.plots()) {
         all.add(p.outline());
      }

      for (List<double[]> l : all) {
         for (double[] v : l) {
            r[0] = Math.min(r[0], v[0]);
            r[1] = Math.min(r[1], v[1]);
            r[2] = Math.max(r[2], v[0]);
            r[3] = Math.max(r[3], v[1]);
         }
      }

      return new int[]{(int)Math.floor(r[0]) - 16, (int)Math.floor(r[1]) - 16, (int)Math.ceil(r[2]) + 16, (int)Math.ceil(r[3]) + 16};
   }

   private static void draw(CityPlan plan, PlanCost cost, int[] b, RoadLine line, double[] from, double[] to, String name) {
      double minX = Math.min(b[0], Math.min(from[0], to[0])) - 32;
      double minZ = Math.min(b[1], Math.min(from[1], to[1])) - 32;
      double maxX = Math.max(b[2], Math.max(from[0], to[0])) + 32;
      double maxZ = Math.max(b[3], Math.max(from[1], to[1])) + 32;
      double s = Math.max(1.0, Math.max(maxX - minX, maxZ - minZ) / 1200.0);
      int w = (int)((maxX - minX) / s);
      int h = (int)((maxZ - minZ) / s);
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      for (int px = 0; px < w; px++) {
         for (int pz = 0; pz < h; pz++) {
            double x = minX + (px + 0.5) * s;
            double z = minZ + (pz + 0.5) * s;
            byte k = cost.at(x, z);
            img.setRGB(px, pz, k == PlanCost.CLOSED ? 0xB05A50 : k == PlanCost.CHEAP ? 0xE8D070 : k == PlanCost.FARM ? 0xA8B868 : 0x7A9A6A);
         }
      }

      Graphics2D g = img.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new Color(60, 40, 30, 120));
      for (CityPlan.Plot p : plan.plots()) {
         java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
         for (int i = 0; i < p.outline().size(); i++) {
            double[] v = p.outline().get(i);
            if (i == 0) {
               path.moveTo((v[0] - minX) / s, (v[1] - minZ) / s);
            } else {
               path.lineTo((v[0] - minX) / s, (v[1] - minZ) / s);
            }
         }

         path.closePath();
         g.draw(path);
      }

      if (line != null) {
         g.setColor(new Color(240, 120, 20));
         g.setStroke(new BasicStroke((float)Math.max(2.0, 5.0 / s)));
         java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
         for (int i = 0; i < line.size(); i++) {
            if (i == 0) {
               path.moveTo((line.x[i] - minX) / s, (line.z[i] - minZ) / s);
            } else {
               path.lineTo((line.x[i] - minX) / s, (line.z[i] - minZ) / s);
            }
         }

         g.draw(path);
      }

      g.setColor(Color.BLUE);
      g.fillOval((int)((from[0] - minX) / s) - 5, (int)((from[1] - minZ) / s) - 5, 10, 10);
      g.fillOval((int)((to[0] - minX) / s) - 5, (int)((to[1] - minZ) / s) - 5, 10, 10);
      g.dispose();
      try {
         File f = new File("build/claude/renders/roads/" + name);
         f.getParentFile().mkdirs();
         javax.imageio.ImageIO.write(img, "png", f);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }
}
