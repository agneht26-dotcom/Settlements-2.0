/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.15 (the user: "core : redo windwill placement system completely, it should spawn in the middle of the fields
 * surrounded by fields, right now its jsut spawning somewere (generate me visual referance to confirm)"; their pick "A:
 * middle of the fields"): over market towns, towns, cities and villages on plains and hills, how much of the ring a few
 * blocks beyond each mill's yard is crops, before (Countryside.MILL_MIDDLE off) and after, and that every mill has a cart
 * track joined to a way. Writes a top view of one town before and after to core/build/windmill-1n15-*.png.
 */
class WindmillMiddleTest {
   record Mill(double cx, double cz, double half, List<double[]> outline) {
   }

   static boolean in(List<double[]> ring, double x, double z) {
      boolean inside = false;
      for (int i = 0, j = ring.size() - 1; i < ring.size(); j = i++) {
         double[] a = ring.get(i);
         double[] b = ring.get(j);
         if ((a[1] > z) != (b[1] > z) && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) {
            inside = !inside;
         }
      }

      return inside;
   }

   static boolean crop(CityPlan plan, double x, double z) {
      for (CityPlan.Plot p : plan.plots()) {
         if (("field".equals(p.use()) || "orchard".equals(p.use()) || "vineyard".equals(p.use())) && in(p.outline(), x, z)) {
            return true;
         }
      }

      return false;
   }

   static double near(List<double[]> way, double x, double z) {
      double best = Double.MAX_VALUE;
      for (int i = 1; i < way.size(); i++) {
         double[] a = way.get(i - 1);
         double[] b = way.get(i);
         double vx = b[0] - a[0];
         double vz = b[1] - a[1];
         double l2 = vx * vx + vz * vz;
         double t = l2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * vx + (z - a[1]) * vz) / l2));
         best = Math.min(best, Math.hypot(x - a[0] - vx * t, z - a[1] - vz * t));
      }

      return best;
   }

   static List<Mill> mills(CityPlan plan) {
      List<Mill> out = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         if ("windmill".equals(p.landmark()) && p.footprint() != null && p.footprint().size() >= 3) {
            double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (double[] v : p.footprint()) {
               b[0] = Math.min(b[0], v[0]);
               b[1] = Math.min(b[1], v[1]);
               b[2] = Math.max(b[2], v[0]);
               b[3] = Math.max(b[3], v[1]);
            }

            out.add(new Mill((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, Math.max(b[2] - b[0], b[3] - b[1]) / 2.0, p.outline()));
         }
      }

      return out;
   }

   /** The share of crops on three rings 4, 8 and 12 blocks beyond the yard (2 blocks beyond the footprint). */
   static double share(CityPlan plan, Mill m) {
      int all = 0;
      int in = 0;
      for (double ring : new double[]{4.0, 8.0, 12.0}) {
         double h = m.half + 2.0 + ring;
         for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8.0 + 0.2;
            double dx = Math.cos(a);
            double dz = Math.sin(a);
            double s = h / Math.max(Math.abs(dx), Math.abs(dz));
            all++;
            in += crop(plan, m.cx + dx * s, m.cz + dz * s) ? 1 : 0;
         }
      }

      return (double)in / all;
   }

   /** Whether a lane of the plan runs from the mill's lot to another way of the plan. */
   static boolean tracked(CityPlan plan, Mill m) {
      List<List<double[]>> ways = new ArrayList<>(plan.roads());
      ways.addAll(plan.streets());
      ways.addAll(plan.lanes());
      for (List<double[]> lane : plan.lanes()) {
         if (lane.size() < 2) {
            continue;
         }

         for (int end = 0; end < 2; end++) {
            double[] s = lane.get(end == 0 ? 0 : lane.size() - 1);
            double[] t = lane.get(end == 0 ? lane.size() - 1 : 0);
            // (One end on the mill's lot, within a block or two of its edge; the other on another way.)
            if (near(m.outline, s[0], s[1]) > 3.0 && !in(m.outline, s[0], s[1])) {
               continue;
            }

            for (List<double[]> way : ways) {
               if (way != lane && near(way, t[0], t[1]) <= 3.0) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   static void draw(CityPlan plan, Mill centre, File to) throws Exception {
      int span = 360;
      int px = 3;
      BufferedImage img = new BufferedImage(span * px, span * px, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new Color(0x7d9f5f));
      g.fillRect(0, 0, img.getWidth(), img.getHeight());
      for (CityPlan.Plot p : plan.plots()) {
         boolean field = "field".equals(p.use()) || "orchard".equals(p.use()) || "vineyard".equals(p.use());
         g.setColor(field ? new Color(0xd9b45a) : "pasture".equals(p.use()) ? new Color(0x93b36f) : "windmill".equals(p.landmark()) ? new Color(0xb03030) : new Color(0x8a5a44));
         g.fill(poly(p.outline(), centre, span, px));
      }

      g.setColor(new Color(0x6b4a2b));
      for (List<List<double[]>> ways : List.of(plan.roads(), plan.streets(), plan.lanes())) {
         for (List<double[]> w : ways) {
            for (int i = 1; i < w.size(); i++) {
               g.drawLine((int)((w.get(i - 1)[0] - centre.cx + span / 2.0) * px), (int)((w.get(i - 1)[1] - centre.cz + span / 2.0) * px),
                  (int)((w.get(i)[0] - centre.cx + span / 2.0) * px), (int)((w.get(i)[1] - centre.cz + span / 2.0) * px));
            }
         }
      }

      g.dispose();
      to.getParentFile().mkdirs();
      javax.imageio.ImageIO.write(img, "png", to);
   }

   static java.awt.Polygon poly(List<double[]> ring, Mill centre, int span, int px) {
      java.awt.Polygon p = new java.awt.Polygon();
      for (double[] v : ring) {
         p.addPoint((int)((v[0] - centre.cx + span / 2.0) * px), (int)((v[1] - centre.cz + span / 2.0) * px));
      }

      return p;
   }

   @Test
   void windmillsStandInTheMiddleOfTheFieldsWithACartTrack() throws Exception {
      SettlementPlanner planner = SettlementPlanner.builtIn();
      double[] sum = new double[2];
      int[] mills = new int[2];
      int[] tracks = new int[2];
      StringBuilder lines = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (long seed = 1; seed <= 2; seed++) {
               for (int pass = 0; pass < 2; pass++) {
                  Countryside.MILL_MIDDLE.set(pass == 1);
                  CityPlan plan;
                  try {
                     plan = planner.plan(new SyntheticTerrain(kind, seed, 900.0), 0, 0, tier, seed).blocks();
                  } finally {
                     Countryside.MILL_MIDDLE.set(true);
                  }

                  List<Mill> found = mills(plan);
                  StringBuilder one = new StringBuilder();
                  for (Mill m : found) {
                     double s = share(plan, m);
                     boolean t = tracked(plan, m);
                     sum[pass] += s;
                     mills[pass]++;
                     tracks[pass] += t ? 1 : 0;
                     one.append(String.format(" %.2f%s", s, t ? "T" : "-"));
                  }

                  lines.append(String.format("%s %s %d %s:%s%n", tier.id, kind, seed, pass == 1 ? "after " : "before", one));
                  if (tier == Tier.CITY && kind == SyntheticTerrain.Kind.PLAINS && seed == 2 && !found.isEmpty()) {
                     draw(plan, found.get(0), new File("build/windmill-1n15-" + (pass == 1 ? "after" : "before") + ".png"));
                  }
               }
            }
         }
      }

      System.out.println("WindmillMiddleTest per settlement (crop share of the ring round each mill, T = a track joined to a way):\n" + lines);
      System.out.println(String.format("WindmillMiddleTest: before %d mills, crop share %.3f, %d with a track; after %d mills, crop share %.3f, %d with a track",
         mills[0], sum[0] / Math.max(1, mills[0]), tracks[0], mills[1], sum[1] / Math.max(1, mills[1]), tracks[1]));
      assertTrue(mills[1] > 0, "mills are planned");
      assertTrue(sum[1] / mills[1] > sum[0] / Math.max(1, mills[0]) + 0.1, "more crops round the mills than before");
      assertEquals(mills[1], tracks[1], "every mill has a track joined to a way");
   }
}
