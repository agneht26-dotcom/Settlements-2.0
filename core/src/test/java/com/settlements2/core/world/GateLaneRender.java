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
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.10: plan views from above of the lanes outside a town's wall, without (red) and with (blue) the rounding of their
 * corners (GateLanes.SMOOTH), over the buildings' footprints (grey), the castle's land (dark grey), the walls (black) and the
 * water's edge is not drawn; the window is round the lane with the most sharp corners.
 * `./gradlew :core:castleBench --tests "*GateLaneRender"` -> `build/claude/renders/gate-lanes/`.
 */
@Tag("bench")
class GateLaneRender {
   static final int PX = 7;
   static final int HALF = 70;

   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/gate-lanes");
      dir.mkdirs();
      PlanCache.OWN.set(true);
      CastleWalls.prebuiltHere(true);
      try {
         Object[][] towns = {{Tier.CAPITAL, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2}, {Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 3},
            {Tier.CAPITAL, SyntheticTerrain.Kind.HILLS, 4}};
         for (Object[] t : towns) {
            Tier tier = (Tier)t[0];
            SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)t[1];
            int seed = (Integer)t[2];
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            CityPlan[] plans = new CityPlan[2];
            for (int on = 0; on < 2; on++) {
               GateLanes.SMOOTH.set(on == 1);
               plans[on] = BuildPlan.of(SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks(), terrain).plan;
            }

            int[] at = null;
            int most = -1;
            for (List<double[]> lane : plans[0].lanes()) {
               int sharp = 0;
               for (int i = 1; i + 1 < lane.size(); i++) {
                  double[] a = lane.get(i - 1);
                  double[] v = lane.get(i);
                  double[] b = lane.get(i + 1);
                  double turn = Math.abs(Math.atan2((v[0] - a[0]) * (b[1] - v[1]) - (v[1] - a[1]) * (b[0] - v[0]), (v[0] - a[0]) * (b[0] - v[0]) + (v[1] - a[1]) * (b[1] - v[1])));
                  sharp += turn > Math.toRadians(40.0) ? 1 : 0;
               }

               if (sharp > most) {
                  most = sharp;
                  double[] m = lane.get(lane.size() / 2);
                  at = new int[]{(int)Math.round(m[0]), (int)Math.round(m[1])};
               }
            }

            int size = 2 * HALF * PX;
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0xe8e4d8));
            g.fillRect(0, 0, size, size);
            for (CityPlan.Plot p : plans[0].plots()) {
               List<double[]> ring = p.footprint() != null && p.footprint().size() >= 3 ? p.footprint() : p.outline();
               if (ring == null || ring.size() < 3) {
                  continue;
               }

               boolean field = BuildPlan.FARM_USES.contains(p.use());
               g.setColor(GateLanes.castle(p) ? new Color(0x8a8a8a) : field ? new Color(0xd9d09a) : GateLanes.served(p) ? new Color(0x777777) : new Color(0xc9d6b0));
               g.fill(path(ring, at));
            }

            g.setStroke(new BasicStroke(3.0f));
            g.setColor(Color.BLACK);
            for (CityPlan.Wall w : plans[0].walls()) {
               if (w.line().size() >= 3) {
                  g.draw(path(w.line(), at));
               }
            }

            for (int on = 0; on < 2; on++) {
               g.setStroke(new BasicStroke(on == 0 ? 6.0f : 3.0f));
               g.setColor(on == 0 ? new Color(0xd02020) : new Color(0x2040d0));
               for (List<double[]> lane : plans[on].lanes()) {
                  Path2D path = new Path2D.Double();
                  for (int i = 0; i < lane.size(); i++) {
                     double x = (lane.get(i)[0] - at[0] + HALF) * PX;
                     double z = (lane.get(i)[1] - at[1] + HALF) * PX;
                     if (i == 0) {
                        path.moveTo(x, z);
                     } else {
                        path.lineTo(x, z);
                     }
                  }

                  g.draw(path);
               }
            }

            g.dispose();
            String name = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
            ImageIO.write(BenchPicture.captioned(img, name + " lanes, red before, blue after rounding; window at " + at[0] + "," + at[1]), "png", new File(dir, name + ".png"));
         }
      } finally {
         GateLanes.SMOOTH.remove();
         PlanCache.OWN.remove();
         CastleWalls.prebuiltHere(false);
      }
   }

   private static Path2D path(List<double[]> ring, int[] at) {
      Path2D path = new Path2D.Double();
      for (int i = 0; i < ring.size(); i++) {
         double x = (ring.get(i)[0] - at[0] + HALF) * PX;
         double z = (ring.get(i)[1] - at[1] + HALF) * PX;
         if (i == 0) {
            path.moveTo(x, z);
         } else {
            path.lineTo(x, z);
         }
      }

      path.closePath();
      return path;
   }
}
