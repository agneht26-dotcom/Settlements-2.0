/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.27 (the user's 2026-11-19 list, "royal roads not connecting properly top the wall gates"): a road starting at its gate
 * road's far end that loops round and comes back past that gate road starts there instead (GateCut), only where it passes
 * on dry ground at the ground's level; the gate stretch from such a join runs from there to the gate only (no double-back
 * out to the far end); and a gate road a road joins half way gets no spur of its own (RoadPlan.joins).
 */
class GateCutTest {
   /** The town's wall: a square west of x -2, its gate at (-2, 0); the gate road from there east to (100, 0). */
   static final List<List<double[]>> WALLS = List.of(List.of(new double[]{-60, -30}, new double[]{-2, -30}, new double[]{-2, 30},
      new double[]{-60, 30}));
   static final List<double[]> GATE_ROAD = List.of(new double[]{-2, 0}, new double[]{40, 0}, new double[]{100, 0});

   /** A route from the far end north, west, then south across the gate road at x 40 and on south. */
   static List<double[]> loop() {
      List<double[]> r = new ArrayList<>();
      for (int z = 0; z <= 60; z += 4) {
         r.add(new double[]{100, z});
      }

      for (int x = 96; x >= 40; x -= 4) {
         r.add(new double[]{x, 60});
      }

      for (int z = 56; z >= -100; z -= 4) {
         r.add(new double[]{40, z});
      }

      return r;
   }

   /** Its line, a point a block; `fill` above the ground, or water, within `band` of the gate road at x 40. */
   static RoadLine line(List<double[]> route, double fill, boolean water, double band) {
      List<double[]> pts = new ArrayList<>();
      for (int i = 1; i < route.size(); i++) {
         double[] a = route.get(i - 1);
         double[] b = route.get(i);
         double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
         for (double t = 0; t < len; t += 1.0) {
            pts.add(new double[]{a[0] + (b[0] - a[0]) * t / len, a[1] + (b[1] - a[1]) * t / len});
         }
      }

      pts.add(route.get(route.size() - 1));
      int n = pts.size();
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] h = new double[n];
      byte[] flag = new byte[n];
      for (int i = 0; i < n; i++) {
         x[i] = pts.get(i)[0];
         z[i] = pts.get(i)[1];
         h[i] = 64.0;
         boolean on = Math.abs(x[i] - 40) < 0.5 && Math.abs(z[i]) <= band;
         y[i] = on ? 64.0 + fill : 64.0;
         flag[i] = on && water ? Profile.WATER : Profile.GROUND;
      }

      return new RoadLine(RoadClass.ROYAL, x, z, y, h, flag);
   }

   @Test
   void loopCutWhereItCrossesTheGateRoad() {
      List<double[]> route = loop();
      GateCut.Cut c = GateCut.cut(route, line(route, 0.0, false, 0.0), List.of(GATE_ROAD), WALLS);
      assertNotNull(c, "a loop back over its gate road is cut");
      double[] s = c.route().get(0);
      assertEquals(40.0, s[0], 0.01);
      assertEquals(0.0, s[1], 0.01);
      for (double[] p : c.route()) {
         assertTrue(p[1] <= 6.0, "the loop north is gone: " + p[0] + "," + p[1]);
      }
   }

   @Test
   void noCutOnABankOrOverWater() {
      List<double[]> route = loop();
      assertNull(GateCut.cut(route, line(route, 5.0, false, 7.0), List.of(GATE_ROAD), WALLS), "on a bank 5 up: no cut");
      assertNull(GateCut.cut(route, line(route, 0.0, true, 7.0), List.of(GATE_ROAD), WALLS), "over water: no cut");
   }

   @Test
   void noCutWhenTheRoadSimplyFollowsTheGateRoad() {
      // (From the far end in along the gate road to x 60, then away south: no detour.)
      List<double[]> route = new ArrayList<>();
      for (int x = 100; x >= 60; x -= 4) {
         route.add(new double[]{x, 0});
      }

      for (int z = -4; z >= -100; z -= 4) {
         route.add(new double[]{60, z});
      }

      assertNull(GateCut.cut(route, line(route, 0.0, false, 0.0), List.of(GATE_ROAD), WALLS));
   }

   @Test
   void noCutAwayFromAGateRoad() {
      List<double[]> route = new ArrayList<>(loop());
      route.remove(0);
      route.remove(0);
      assertNull(GateCut.cut(route, line(route, 0.0, false, 0.0), List.of(GATE_ROAD), WALLS), "not starting at the far end");
   }

   @Test
   void stretchFromAJoinHalfWayRunsToTheGateOnly() {
      TerrainSource flat = new TerrainSource() {
         public double height(double x, double z) {
            return 64.0;
         }

         public int seaLevel() {
            return 62;
         }

         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
      double[] from = {40.0, -1.0};
      int seg = (int)GateStretch.onLine(from[0], from[1], GATE_ROAD)[3];
      RoadLine s = GateStretch.stretch(GATE_ROAD, from, seg, WALLS, RoadClass.ROYAL, flat);
      assertNotNull(s);
      for (int i = 0; i < s.size(); i++) {
         assertTrue(s.x[i] <= 40.5, "never out past the join toward the far end: " + s.x[i]);
         if (i > 0) {
            assertTrue(s.x[i] <= s.x[i - 1] + 1e-6, "always toward the gate");
         }
      }

      assertTrue(s.x[s.size() - 1] < 5.0, "reaches the gate (WALL_GAP short): " + s.x[s.size() - 1]);
   }

   @Test
   void aGateRoadJoinedHalfWayNeedsNoSpur() {
      List<double[]> route = loop();
      GateCut.Cut c = GateCut.cut(route, line(route, 0.0, false, 0.0), List.of(GATE_ROAD), WALLS);
      RoadLine cut = line(c.route(), 0.0, false, 0.0);
      assertTrue(RoadPlan.joins(GATE_ROAD, List.of(cut)), "the cut road joins the gate road");
      assertTrue(!RoadPlan.leaves(GATE_ROAD.get(GATE_ROAD.size() - 1), List.of(cut)), "(its far end is left)");
   }
}
