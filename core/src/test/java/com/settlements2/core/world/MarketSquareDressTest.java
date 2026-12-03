/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.MarketLayout;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;

/**
 * The market square redone from the user's Gemini pictures (2026-11-16, MarketLayout and MarketDress): towns and cities
 * planned, each market square's stalls checked as the planner leaves them and as the builder reads them: 8 x 8 pads in rows
 * (two rows back to back with an alley, the next pair across an aisle), each with a front its corners name and a walk of
 * three blocks in front of it inside the square; the centrepiece in the square's middle, off every pad; a lane left round
 * the square's edge (no stall, no piece nearer than the edging, the streets' mouths and the houses' doors on it); and every
 * stall's front reachable on foot from the square's edge round the pads, the fountain and the other pieces (no pens or well-house since 2026-11-16, the user's word).
 */
class MarketSquareDressTest {
   private static final GeometryFactory F = new GeometryFactory();

   @Test
   void plannedSquaresAreDressedAndWalkable() {
      int markets = 0;
      int gridded = 0;
      int centres = 0;
      List<String> bad = new ArrayList<>();
      List<String> each = new ArrayList<>();
      Object[][] towns = {{Tier.MARKET_TOWN, 3}, {Tier.TOWN, 1}, {Tier.TOWN, 4}, {Tier.CITY, 1}, {Tier.CITY, 2}, {Tier.CAPITAL, 1}};
      for (Object[] t : towns) {
         Tier tier = (Tier)t[0];
         int seed = (Integer)t[1];
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
         for (CityPlan.Plot plot : plan.plots()) {
            if (!"market".equals(plot.landmark()) || plot.sheds().isEmpty()) {
               continue;
            }

            markets++;
            String name = tier.id + " " + seed;
            MarketDress dress = MarketDress.of(plot.outline(), plot.sheds());
            Polygon sq = MarketLayout.polygon(plot.outline());
            List<int[]> pads = new ArrayList<>();
            boolean grid = true;
            for (int k = 0; k < plot.sheds().size(); k++) {
               List<double[]> shed = plot.sheds().get(k);
               double[] b = Shapes.box(shed);
               int x = (int)Math.round(b[0]);
               int z = (int)Math.round(b[1]);
               int w = (int)Math.round(b[2]) - x;
               int d = (int)Math.round(b[3]) - z;
               if (w != 8 || d != 8) {
                  bad.add(name + ": a pad " + w + " x " + d);
               }

               int f = MarketLayout.front(shed);
               grid &= f >= 0;
               pads.add(new int[]{x, z, dress.front(k)});
            }

            // (A square whose stalls stand in the single row round its edge, in the lane, is no grid: the planner keeps it when
            // it has more stalls than the rows would.)
            org.locationtech.jts.geom.Geometry inner = sq.buffer(-(MarketLayout.EDGE - 0.5));
            for (int[] p : pads) {
               grid &= inner.covers(MarketLayout.box(p[0], p[1], p[0] + 8, p[1] + 8));
            }

            if (Math.abs(sq.getArea()) >= 1500.0 && plot.sheds().size() < 2) {
               bad.add(name + ": " + plot.sheds().size() + " stall on a square of " + Math.round(sq.getArea()) + " blocks");
            }

            gridded += grid ? 1 : 0;
            MarketLayout.Result again = MarketLayout.lay(plot.outline());            each.add(name + " (layout again: " + again.pads().size() + " pads, centre " + again.half() + ") " + plot.sheds().size() + " pads, " + Math.round(sq.getArea()) + " sq, " + (grid ? "rows" : "single row") + ", centre "
               + (dress.centre() != null) + ", " + dress.props().size() + " pieces");
            if (!grid) {
               continue;
            }

            centres += dress.centre() != null ? 1 : 0;
            check(name, sq, pads, dress, bad);
         }
      }

      System.out.println("MarketSquareDressTest: " + markets + " markets, " + gridded + " in rows, " + centres + " with a fountain; "
         + bad.size() + " faults " + bad.subList(0, Math.min(12, bad.size())) + "; " + each);
      assertTrue(markets >= 4, markets + " markets");
      assertTrue(gridded >= 2, gridded + " markets in rows: " + each);
      assertTrue(centres >= 1, "no centrepiece: " + each);
      assertTrue(bad.isEmpty(), bad.toString());
   }

   /** A rectangle, an irregular six-sided square and a small one, laid out on their own. */
   @Test
   void layoutsOfShapes() {
      double[][][] shapes = {
         {{0, 0}, {76, 0}, {76, 46}, {0, 46}},
         {{0, 8}, {30, 0}, {64, 4}, {72, 30}, {40, 52}, {6, 40}},
         {{0, 0}, {34, 0}, {34, 28}, {0, 28}},
         {{0, 0}, {100, 0}, {100, 60}, {0, 60}}};
      List<String> bad = new ArrayList<>();
      StringBuilder each = new StringBuilder();
      for (int s = 0; s < shapes.length; s++) {
         List<double[]> outline = new ArrayList<>();
         for (double[] v : shapes[s]) {
            outline.add(v);
         }

         MarketLayout.Result r = MarketLayout.lay(outline);
         each.append(" shape ").append(s).append(": ").append(r.pads().size()).append(" pads, centre ").append(r.half());
         List<List<double[]>> sheds = new ArrayList<>();
         List<int[]> pads = new ArrayList<>();
         for (MarketLayout.Pad p : r.pads()) {
            List<double[]> shed = new ArrayList<>();
            for (double[] v : MarketLayout.rect(p.x(), p.z(), p.x() + 8, p.z() + 8, p.front())) {
               shed.add(v);
            }

            sheds.add(shed);
            pads.add(new int[]{p.x(), p.z(), p.front()});
            if (MarketLayout.front(shed) != p.front()) {
               bad.add("shape " + s + ": a pad's corners name front " + MarketLayout.front(shed) + ", not " + p.front());
            }
         }

         if (s != 2) {
            assertTrue(r.pads().size() >= 6, "shape " + s + ": " + r.pads().size() + " pads");
         }

         MarketDress dress = MarketDress.of(outline, sheds);
         check("shape " + s, MarketLayout.polygon(outline), pads, dress, bad);
      }

      System.out.println("MarketSquareDressTest shapes:" + each + "; " + bad.size() + " faults " + bad.subList(0, Math.min(12, bad.size())));
      assertTrue(bad.isEmpty(), bad.toString());
   }

   /** The checks on one square: pads apart, fronts inside, the lane kept, the centrepiece clear, every front reachable. */
   private static void check(String name, Polygon sq, List<int[]> pads, MarketDress dress, List<String> bad) {
      org.locationtech.jts.geom.Envelope env = sq.getEnvelopeInternal();
      int gx = (int)Math.floor(env.getMinX());
      int gz = (int)Math.floor(env.getMinY());
      int gw = (int)Math.ceil(env.getMaxX()) - gx;
      int gd = (int)Math.ceil(env.getMaxY()) - gz;
      // 0 free, 1 a pad, 2 a piece, 3 outside the square.
      int[][] cell = new int[gw][gd];
      double[][] edge = new double[gw][gd];
      for (int x = 0; x < gw; x++) {
         for (int z = 0; z < gd; z++) {
            org.locationtech.jts.geom.Point p = F.createPoint(new Coordinate(gx + x + 0.5, gz + z + 0.5));
            if (!sq.contains(p)) {
               cell[x][z] = 3;
            } else {
               edge[x][z] = sq.getExteriorRing().distance(p);
            }
         }
      }

      for (int i = 0; i < pads.size(); i++) {
         int[] p = pads.get(i);
         for (int j = i + 1; j < pads.size(); j++) {
            int[] q = pads.get(j);
            int gapX = Math.max(p[0] - (q[0] + 8), q[0] - (p[0] + 8));
            int gapZ = Math.max(p[1] - (q[1] + 8), q[1] - (p[1] + 8));
            if (Math.max(gapX, gapZ) < MarketLayout.SIDE_GAP) {
               bad.add(name + ": two stalls " + Math.max(gapX, gapZ) + " apart");
            }
         }

         for (int x = p[0]; x < p[0] + 8; x++) {
            for (int z = p[1]; z < p[1] + 8; z++) {
               if (x - gx < 0 || z - gz < 0 || x - gx >= gw || z - gz >= gd || cell[x - gx][z - gz] == 3) {
                  bad.add(name + ": a stall out of its square");
               } else {
                  cell[x - gx][z - gz] = 1;
                  if (edge[x - gx][z - gz] < MarketLayout.EDGE - 0.5) {
                     bad.add(name + ": a stall in the lane at the houses' fronts");
                  }
               }
            }
         }
      }

      for (MarketDress.Prop pc : dress.props()) {
         boolean lamp = MarketDress.LAMP.equals(pc.kind()) || MarketDress.HITCH.equals(pc.kind());
         for (int x = pc.x(); x < pc.x() + pc.w(); x++) {
            for (int z = pc.z(); z < pc.z() + pc.d(); z++) {
               if (x - gx < 0 || z - gz < 0 || x - gx >= gw || z - gz >= gd || cell[x - gx][z - gz] == 3) {
                  bad.add(name + ": a " + pc.kind() + " out of its square");
               } else {
                  if (cell[x - gx][z - gz] == 1) {
                     bad.add(name + ": a " + pc.kind() + " on a stall's pad");
                  }

                  cell[x - gx][z - gz] = 2;
                  if (edge[x - gx][z - gz] < (lamp ? 2.0 : MarketLayout.EDGE - 0.5)) {
                     bad.add(name + ": a " + pc.kind() + " too near the houses' fronts");
                  }
               }
            }
         }
      }

      if (dress.centre() != null) {
         boolean found = false;
         for (MarketDress.Prop pc : dress.props()) {
            found |= MarketDress.FOUNTAIN.equals(pc.kind());
         }

         if (!found) {
            bad.add(name + ": a centre with no centrepiece");
         }
      }

      // Every stall's front reachable on foot from the square's edge (the cells within 2 blocks of it, which are free).
      boolean[][] seen = new boolean[gw][gd];
      ArrayDeque<int[]> queue = new ArrayDeque<>();
      for (int x = 0; x < gw; x++) {
         for (int z = 0; z < gd; z++) {
            if (cell[x][z] == 0 && edge[x][z] < 2.0) {
               seen[x][z] = true;
               queue.add(new int[]{x, z});
            }
         }
      }

      int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      while (!queue.isEmpty()) {
         int[] c = queue.poll();
         for (int[] d : dirs) {
            int nx = c[0] + d[0];
            int nz = c[1] + d[1];
            if (nx >= 0 && nz >= 0 && nx < gw && nz < gd && !seen[nx][nz] && cell[nx][nz] == 0) {
               seen[nx][nz] = true;
               queue.add(new int[]{nx, nz});
            }
         }
      }

      for (int[] p : pads) {
         int[] s = MarketLayout.step(p[2]);
         // The cell before the middle of its front.
         int fx = (p[2] % 2 == 0 ? p[0] + 4 : s[0] > 0 ? p[0] + 8 : p[0] - 1) - gx;
         int fz = (p[2] % 2 == 1 ? p[1] + 4 : s[1] > 0 ? p[1] + 8 : p[1] - 1) - gz;
         if (fx < 0 || fz < 0 || fx >= gw || fz >= gd || !seen[fx][fz]) {
            bad.add(name + ": a stall's front not reachable (" + p[0] + "," + p[1] + " facing " + p[2] + ")");
         }

         // Its front strip lies in the square and free of every pad.
         for (int a = 1; a <= MarketLayout.FRONT_WALK; a++) {
            int x = (p[2] % 2 == 0 ? p[0] + 4 : s[0] > 0 ? p[0] + 7 + a : p[0] - a) - gx;
            int z = (p[2] % 2 == 1 ? p[1] + 4 : s[1] > 0 ? p[1] + 7 + a : p[1] - a) - gz;
            if (x < 0 || z < 0 || x >= gw || z >= gd || cell[x][z] == 3 || cell[x][z] == 1) {
               bad.add(name + ": a stall's front walk blocked");
               break;
            }
         }
      }
   }
}
