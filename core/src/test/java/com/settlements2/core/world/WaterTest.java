/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.PondFill;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** M4, the user's water fixes (2026-10-13): small ponds filled, parts across water bridged, docks at shore walls. */
class WaterTest {
   /** Flat land at 70 with water (bed 58, surface 62) where `wet` says. */
   private static TerrainSource land(java.util.function.BiPredicate<Double, Double> wet) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return wet.test(x, z) ? 58.0 : 70.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return wet.test(x, z) ? 62.0 : Double.NaN;
         }
      };
   }

   private static List<double[]> rect(double x0, double z0, double x1, double z1) {
      return List.of(new double[]{x0, z0}, new double[]{x1, z0}, new double[]{x1, z1}, new double[]{x0, z1});
   }

   /** House lots 10 x 16 in rows along z, each with a footprint, over [x0, x1] x [z0, z1]. */
   private static List<CityPlan.Plot> lots(double x0, double z0, double x1, double z1) {
      List<CityPlan.Plot> out = new ArrayList<>();
      for (double x = x0; x + 10 <= x1; x += 10) {
         for (double z = z0; z + 16 <= z1; z += 20) {
            out.add(new CityPlan.Plot("house", null, null, 2, "craftsmen", rect(x, z, x + 10, z + 16), null, "street", rect(x + 2, z + 2, x + 8, z + 9),
               List.of()));
         }
      }

      return out;
   }

   private static CityPlan plan(List<CityPlan.Wall> walls, List<CityPlan.Plot> plots) {
      return new CityPlan("test", "town", 0, 0, 2.75, walls, List.of(), List.of(), List.of(), List.of(), List.of(), plots, List.of(), List.of(), List.of());
   }

   @Test
   void smallPondsAreFilledAndLargeWaterIsNot() {
      TerrainSource pond = land((x, z) -> Math.hypot(x - 40, z) < 18 || x > 400);
      PondFill filled = PondFill.of(pond, 0, 0, 300, 2500);
      assertEquals(1, filled.ponds());
      assertFalse(filled.water(40, 0), "the pond is filled");
      assertEquals(62.0, filled.height(40, 0), 1e-9);
      assertTrue(filled.water(420, 0), "the sea beyond the circle is not");
      // A pond larger than the limit stays.
      assertEquals(0, PondFill.of(pond, 0, 0, 300, 400).ponds());
      // A narrow river (five blocks, read every eight: a broken line of wet samples) is never filled.
      TerrainSource river = land((x, z) -> Math.abs(x - 0.3 * z - 17.0) < 2.5);
      PondFill none = PondFill.of(river, 0, 0, 300, 100000);
      assertEquals(0, none.ponds(), "the river is not a pond");
      // A small pond a few blocks from the sea is still filled; the sea is not.
      TerrainSource shore = land((x, z) -> x > 200 || Math.hypot(x - 180, z) < 7);
      PondFill beside = PondFill.of(shore, 0, 0, 300, 2500);
      assertFalse(beside.water(180, 0), "the pond by the sea is filled");
      assertTrue(beside.water(240, 0), "the sea is not");
   }

   @Test
   void waterUnderTheTownIsFilledWhenShallow() {
      // The plan thinks it is land (it read the land coarsely); the world has a small, shallow pond.
      TerrainSource dry = land((x, z) -> false);
      TerrainSource wet = land((x, z) -> Math.hypot(x - 30, z - 30) < 6);
      BuildPlan build = BuildPlan.of(plan(List.of(), lots(0, 0, 80, 80)), dry);
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(wet.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return wet.water(x + 0.5, z + 0.5);
         }
      };
      int filled = 0;
      for (int cx = 0; cx < 5; cx++) {
         for (int cz = 0; cz < 5; cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               filled += c.fill() ? 1 : 0;
               assertTrue(c.fill() || !real.water(c.x(), c.z()));
            }
         }
      }

      assertTrue(filled > 50, filled + " columns filled");
   }

   @Test
   void streetsSideBySideShareOneBridge() {
      // User, 2026-10-13: "more than one wall connecting the gates to the next shore": two streets fanning out from
      // a gate each had a bridge over the river, eleven blocks apart. Now the second is led over the first one's.
      TerrainSource channel = land((x, z) -> x > 100 && x < 120);
      List<double[]> first = List.of(new double[]{60, 50}, new double[]{160, 50});
      List<double[]> second = List.of(new double[]{60, 52}, new double[]{90, 60}, new double[]{130, 62}, new double[]{160, 70});
      List<double[]> far = List.of(new double[]{60, 150}, new double[]{160, 150});
      CityPlan plan = new CityPlan("test", "town", 0, 0, 2.75, List.of(), List.of(first, second, far), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of(), List.of());
      BuildPlan build = BuildPlan.of(plan, channel);
      // Two crossings are left (the pair's, and the one far off), and every bridge of the pair lies on the first street.
      int near = 0;
      for (StreetLayout.Bridge b : build.streets.bridges) {
         boolean pair = b.line().get(0)[1] < 100.0;
         near += pair ? 1 : 0;
         for (double[] q : b.line()) {
            // (Over the channel itself, x 100 to 120: the ramps on the banks may follow the second street, 2026-10-17, now
            // the bridges stand higher.)
            assertTrue(!pair || q[0] <= 100.5 || q[0] >= 119.5 || Math.abs(q[1] - 50.0) < 1.0, "a bridge of its own beside the first: at " + q[0] + ", " + q[1]);
         }
      }

      // (Both streets of the pair give the bridge: the same one twice.)
      assertTrue(near >= 2, "the pair of streets has a bridge: " + near);
      // The second street still reaches both banks: it goes by the first one's crossing.
      List<double[]> led = build.plan.streets().get(1);
      assertTrue(led.size() > second.size(), "the second street is led to the first one's bridge");
      assertEquals(160.0, led.get(led.size() - 1)[0], 1e-9, "and still ends where it did");
   }

   @Test
   void townAcrossWaterIsBridged() {
      // Lots on both sides of a channel 20 blocks wide.
      TerrainSource channel = land((x, z) -> x > 100 && x < 120);
      List<CityPlan.Plot> plots = new ArrayList<>(lots(0, 0, 100, 120));
      plots.addAll(lots(120, 0, 220, 120));
      BuildPlan build = BuildPlan.of(plan(List.of(), plots), channel);
      assertEquals(1, build.plan.streets().size(), "one link across the channel");
      assertFalse(build.streets.bridges.isEmpty(), "the link has a bridge");
   }

   @Test
   void bridgesStandRaisedWithRamps() {
      // User, 2026-10-13: "the bridges connecting the part of the settlement to the nearby shore should be raised with
      // a ramp like in TongDaWay bridges". Low banks (64) by a channel 20 wide (water at 62): the deck six above it.
      TerrainSource low = new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return x > 100 && x < 120 ? 58.0 : 64.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return x > 100 && x < 120 ? 62.0 : Double.NaN;
         }
      };
      List<CityPlan.Plot> plots = new ArrayList<>(lots(0, 0, 100, 120));
      plots.addAll(lots(120, 0, 220, 120));
      BuildPlan build = BuildPlan.of(plan(List.of(), plots), low);
      assertFalse(build.streets.bridges.isEmpty(), "the link has a bridge");
      StreetLayout.Bridge b = build.streets.bridges.get(0);
      assertTrue(b.deck() >= 62 + 6, "the deck stands six above the water: " + b.deck());
      double[] h = b.heights();
      assertTrue(h[0] < b.deck() - 2 && h[h.length - 1] < b.deck() - 2, "ramps down at both ends: " + h[0] + " .. " + h[h.length - 1]);
      for (int i = 1; i < h.length; i++) {
         // (1m.44, the user's pick "Short ramps with steps": where a ramp is short its foot climbs in stone stair steps, a
         // whole block a point; nothing steeper.)
         double rise = Math.abs(h[i] - h[i - 1]);
         boolean stair = Math.abs(rise - 1.0) < 1e-6 && Math.abs(h[i] - Math.rint(h[i])) < 1e-6 && Math.abs(h[i - 1] - Math.rint(h[i - 1])) < 1e-6;
         assertTrue(rise <= 1.0 / StreetLayout.RAMP_RUN + 1e-6 || stair, "a ramp steeper than a block in 1.5 at " + i + " (not a stair step): " + h[i - 1] + " > " + h[i]);
      }
   }

   @Test
   void wallsAlongWaterGetADock() {
      // A walled town whose east wall runs along a channel 12 blocks wide (narrow enough that the wall is built).
      TerrainSource channel = land((x, z) -> x > 203 && x < 215);
      List<double[]> line = new ArrayList<>(rect(0, 0, 200, 200));
      List<Boolean> sections = new ArrayList<>(Collections.nCopies(4, true));
      CityPlan.Wall wall = new CityPlan.Wall("outer", line, sections, List.of(), List.of(new double[]{0, 100}));
      BuildPlan build = BuildPlan.of(plan(List.of(wall), lots(20, 20, 180, 180)), channel);
      assertEquals(1, build.walls.docks.size(), "a dock on the shore wall");
      WallLayout.Dock d = build.walls.docks.get(0);
      assertTrue(d.ox() > 0.9, "the dock points out over the water");
      assertTrue(d.deck() >= 63, "the deck is above the water");
      assertEquals(2, build.walls.gates.size(), "the land gate and the water gate");
   }
}
