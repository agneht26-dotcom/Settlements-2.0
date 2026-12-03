/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Polygon;

/**
 * The 39th list's 1k.3, the user's "change the shape of the inner most wall from square to pentagon for pillager citadel
 * settlements": a citadel's innermost wall (its warlord's fort's stone wall) is a closed regular pentagon (five corners
 * about 108 degrees, sides alike) with its gate on it, the fort's and every other building inside it keeping
 * PillagerPlanner.FORT_IN (14 blocks, the rule the square kept) off its line, and no lot's footprint across it. Citadels on
 * plains and hills, seeds 1 to 3, the map 1001 across (no plan shared with another test); `core/build/citadel-pentagon.txt`.
 */
class CitadelPentagonTest {
   private static final GeometryFactory GF = new GeometryFactory();

   private static Polygon poly(List<double[]> pts) {
      Coordinate[] c = new Coordinate[pts.size() + 1];
      for (int i = 0; i < pts.size(); i++) {
         c[i] = new Coordinate(pts.get(i)[0], pts.get(i)[1]);
      }

      c[pts.size()] = c[0];
      return GF.createPolygon(c);
   }

   @Test
   void fortWallIsAPentagon() throws Exception {
      int citadels = 0;
      int withFort = 0;
      int pentagons = 0;
      double worstAngle = 0.0;
      double worstSide = 0.0;
      double minMargin = Double.MAX_VALUE;
      int crossings = 0;
      int gatesOn = 0;
      int towers5 = 0;
      int inside = 0;
      StringBuilder report = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1001.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITADEL, seed);
            CityPlan plan = settled.blocks();
            citadels++;
            boolean fort = plan.plots().stream().anyMatch(p -> p.landmark() != null && p.landmark().contains("warlords_fort"));
            List<CityPlan.Wall> rings = plan.walls().stream().filter(w -> "ring".equals(w.kind())).toList();
            if (!fort) {
               report.append(String.format("  %s %d: no fort%n", kind, seed));
               continue;
            }

            withFort++;
            assertTrue(rings.size() == 1, kind + " " + seed + ": " + rings.size() + " ring walls");
            CityPlan.Wall wall = rings.get(0);
            List<double[]> line = wall.line();
            boolean five = line.size() == 5;
            pentagons += five ? 1 : 0;
            assertTrue(five, kind + " " + seed + ": the fort's wall has " + line.size() + " corners");
            towers5 += wall.towers().size() == 5 ? 1 : 0;
            double minSide = Double.MAX_VALUE;
            double maxSide = 0.0;
            double angle = 0.0;
            for (int i = 0; i < 5; i++) {
               double[] p = line.get((i + 4) % 5);
               double[] q = line.get(i);
               double[] r = line.get((i + 1) % 5);
               double side = Math.hypot(r[0] - q[0], r[1] - q[1]);
               minSide = Math.min(minSide, side);
               maxSide = Math.max(maxSide, side);
               double a1 = Math.atan2(p[1] - q[1], p[0] - q[0]);
               double a2 = Math.atan2(r[1] - q[1], r[0] - q[0]);
               double deg = Math.abs(Math.toDegrees(a1 - a2));
               deg = deg > 180.0 ? 360.0 - deg : deg;
               worstAngle = Math.max(worstAngle, Math.abs(deg - 108.0));
               angle = Math.max(angle, Math.abs(deg - 108.0));
            }

            worstSide = Math.max(worstSide, maxSide / minSide - 1.0);
            assertTrue(angle < 1.0, kind + " " + seed + ": corner angle off 108 by " + angle);
            assertTrue(maxSide / minSide < 1.02, kind + " " + seed + ": sides " + minSide + " to " + maxSide);
            Polygon pent = poly(line);
            LineString edge = pent.getExteriorRing();
            for (double[] g : wall.gates()) {
               double d = edge.distance(GF.createPoint(new Coordinate(g[0], g[1])));
               gatesOn += d < 1e-6 ? 1 : 0;
               assertTrue(d < 1e-6, kind + " " + seed + ": gate off the wall by " + d);
            }

            for (CityPlan.Plot p : plan.plots()) {
               List<double[]> shape = p.footprint() != null && p.footprint().size() >= 3 ? p.footprint()
                  : p.outline() != null && p.outline().size() >= 3 && !"yard".equals(p.use()) ? p.outline() : null;
               if (shape == null) {
                  continue;
               }

               Geometry g = poly(shape).buffer(0);
               if (g.getBoundary().intersects(edge)) {
                  crossings++;
                  report.append(String.format("  %s %d: lot %s %s crosses the wall%n", kind, seed, p.use(), p.landmark()));
                  continue;
               }

               boolean in = pent.contains(g);
               if (in && p.landmark() != null && p.footprint() != null) {
                  inside++;
                  minMargin = Math.min(minMargin, g.distance(edge));
                  report.append(String.format("    %s %d: %s %.1f off the wall%n", kind, seed, p.landmark(), g.distance(edge)));
               }
            }

            report.append(String.format("  %s %d: pentagon side %.1f..%.1f, %d towers, %d gate(s)%n", kind, seed, minSide, maxSide, wall.towers().size(),
               wall.gates().size()));
         }
      }

      report.insert(0, String.format("%d citadels, %d with a fort, %d pentagons (%d with 5 towers), %d gates on the wall, worst corner %.3f deg off 108, "
         + "sides differ by %.4f at most, %d buildings inside holding %.1f blocks off the wall at least, %d lots across it%n", citadels, withFort, pentagons, towers5,
         gatesOn, worstAngle, worstSide, inside, minMargin, crossings));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "citadel-pentagon.txt"), report);
      System.out.print("CitadelPentagonTest " + report);
      assertTrue(withFort > 0, "no citadel with a fort: " + report);
      assertTrue(crossings == 0, report.toString());
      assertTrue(minMargin >= 14.0, "buildings too near the wall: " + report);
   }
}
