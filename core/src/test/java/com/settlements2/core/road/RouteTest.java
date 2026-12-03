/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Roads step 2 (docs/ROADS.md §11.4): a road's route, curves and heights. It keeps its class's grade (bridges apart),
 * winds up a slope too steep for it in switchbacks, runs straight over flat land, goes round a settlement's ground and
 * bridges a river. Each case is drawn into build/claude/renders/roads/ (the land, the road, and its height against the
 * ground below) to be looked at.
 */
class RouteTest {
   /** The quantised heights may step half a block more than the grade over a window. */
   static final int WINDOW = 8;

   private static TerrainSource land(java.util.function.DoubleBinaryOperator height, java.util.function.BiPredicate<Double, Double> wet) {
      return new TerrainSource() {
         public double height(double x, double z) {
            return height.applyAsDouble(x, z);
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return wet.test(x, z) ? 64.0 : Double.NaN;
         }
      };
   }

   /** Rise over WINDOW blocks, on the stretches that are not bridges. */
   private static double steepestOnGround(RoadLine r) {
      double worst = 0.0;
      for (int i = WINDOW; i < r.size(); i++) {
         boolean bridge = false;
         for (int k = i - WINDOW; k <= i; k++) {
            bridge |= Profile.bridged(r.flag[k]);
         }

         if (!bridge) {
            worst = Math.max(worst, Math.abs(r.y[i] - r.y[i - WINDOW]));
         }
      }

      return worst;
   }

   @Test
   void switchbacksUpASlopeTooSteep() {
      // A face rising 1 in 2 for 240 blocks (120 high), flat below and above.
      TerrainSource slope = land((x, z) -> 64.0 + Math.max(0.0, Math.min(120.0, z * 0.5)), (x, z) -> false);
      double[] from = {0.0, -60.0};
      double[] to = {0.0, 300.0};
      RoadLine r = Route.road(slope, from, to, RoadClass.LANE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(r);
      draw("switchbacks", slope, r, -600, -100, 600, 340);
      double straight = Math.hypot(to[0] - from[0], to[1] - from[1]);
      double climb = steepestOnGround(r);
      System.out.println("RouteTest switchbacks: " + (int)r.length() + " long (straight " + (int)straight + "), steepest " + climb + " over " + WINDOW
         + ", tightest curve " + (int)Smooth.tightest(xz(r), 3));
      // Up 120 at 1 in 4 needs 480 blocks of road at least: it must wind (the straight way is 360).
      assertTrue(r.length() >= 480.0, "the lane winds up: " + (int)r.length());
      assertTrue(climb <= RoadClass.LANE.maxGrade * WINDOW + 1.0, "within the lane's grade: " + climb);
      assertTrue(Math.abs(r.y[r.size() - 1] - 184.0) < 1.0 && Math.abs(r.y[0] - 64.0) < 1.0, "it gets to the top");
   }

   @Test
   void straightOverFlatLandAndRoundASettlement() {
      TerrainSource flat = land((x, z) -> 70.0, (x, z) -> false);
      double[] from = {0.0, 0.0};
      double[] to = {800.0, 0.0};
      RoadLine r = Route.road(flat, from, to, RoadClass.ROYAL, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(r);
      assertTrue(r.length() <= 800.0 * 1.02, "straight: " + (int)r.length());
      // A town's ground of 120 across in the way.
      Route.Cost town = (x, z) -> Math.hypot(x - 400.0, z) < 120.0 ? Double.POSITIVE_INFINITY : 1.0;
      RoadLine round = Route.road(flat, from, to, RoadClass.ROYAL, town, Double.NaN, Double.NaN);
      assertNotNull(round);
      draw("round-a-town", flat, round, -50, -300, 850, 300);
      double closest = Double.MAX_VALUE;
      for (int i = 0; i < round.size(); i++) {
         closest = Math.min(closest, Math.hypot(round.x[i] - 400.0, round.z[i]));
      }

      System.out.println("RouteTest flat: " + (int)r.length() + " straight, round the town " + (int)round.length() + ", closest " + (int)closest
         + ", tightest curve " + (int)Smooth.tightest(xz(round), 3));
      // (The route keeps off the town's ground; its curves may cut a few blocks into the edge.)
      assertTrue(closest >= 120.0 - RoadClass.ROYAL.minRadius * 0.25, "round the town, not through it: " + (int)closest);
      assertTrue(Smooth.tightest(xz(round), 3) >= RoadClass.ROYAL.minRadius * 0.7, "royal curves");
   }

   /**
    * Roads step 6e (the user's pick of 2026-11-11: round wide water where it can, else the road ends at each shore; 1m.40,
    * 2026-11-20: bridges up to 256, was 64): a river 300 wide with a neck 40 wide is crossed at the neck, on a bridge; a
    * river 300 wide everywhere is crossed all the same (no way round) and cut there (WideWater, in RoadMerge) into two
    * roads ending on its shores; a river 200 wide is bridged.
    */
   @Test
   void wideWaterRoundOrEndsAtTheShore() {
      java.util.function.BiPredicate<Double, Double> necked = (x, z) -> Math.abs(x - 300.0) < (z >= 280.0 && z <= 360.0 ? 20.0 : 150.0);
      TerrainSource neck = land((x, z) -> necked.test(x, z) ? 58.0 : 70.0, necked);
      RoadLine r = Route.road(neck, new double[]{0.0, 0.0}, new double[]{600.0, 0.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(r);
      draw("wide-neck", neck, r, -50, -150, 650, 500);
      int run = 0;
      int longest = 0;
      for (int i = 0; i < r.size(); i++) {
         run = neck.water(r.x[i], r.z[i]) ? run + 1 : 0;
         longest = Math.max(longest, run);
      }

      assertTrue(longest > 0 && longest <= Profile.SPAN, "crossed at the neck: " + longest + " over water");
      assertTrue(RoadMerge.merge(List.of(r), neck).lines().size() == 1, "not cut");

      java.util.function.BiPredicate<Double, Double> wide = (x, z) -> Math.abs(x - 300.0) < 150.0;
      TerrainSource river = land((x, z) -> wide.test(x, z) ? 58.0 : 70.0, wide);
      RoadLine w = Route.road(river, new double[]{0.0, 0.0}, new double[]{600.0, 0.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(w, "a route found across all the same");
      List<RoadLine> cut = WideWater.cut(List.of(w), river);
      assertTrue(cut.size() == 2, "cut into two: " + cut.size());
      RoadLine west = cut.get(0);
      RoadLine east = cut.get(1);
      double westEnd = west.x[west.size() - 1];
      double eastStart = east.x[0];
      System.out.println("RouteTest: wide river cut, the west piece ends at x " + westEnd + ", the east starts at x " + eastStart);
      assertTrue(westEnd < 150.0 && westEnd > 140.0 && eastStart > 450.0 && eastStart < 460.0, "each ends on its shore: " + westEnd + ", " + eastStart);
      assertTrue(west.x[0] < 5.0 && east.x[east.size() - 1] > 595.0, "the rest of the road kept");

      java.util.function.BiPredicate<Double, Double> mid = (x, z) -> Math.abs(x - 300.0) < 100.0;
      TerrainSource broad = land((x, z) -> mid.test(x, z) ? 58.0 : 70.0, mid);
      RoadLine m = Route.road(broad, new double[]{0.0, 0.0}, new double[]{600.0, 0.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(m, "a 200-wide river crossed");
      assertEquals(1, WideWater.cut(List.of(m), broad).size(), "a 200-wide river bridged, not cut");
   }

   /**
    * 1h.16 (the 4096 hold run of 2026-11-13: the search round the bands, kept from wide water, failed on 29 of 154
    * roads): a river 300 wide everywhere, and a band closed to the road (dear for the coarse search, as RoadPlan's) on
    * its straight way before it. Kept from wide water there is no way at all; let across it, as RoadPlan lets a road whose
    * dear route had to, the search goes round the band and over the river.
    */
   @Test
   void aWayRoundABandAcrossWideWater() {
      java.util.function.BiPredicate<Double, Double> wide = (x, z) -> Math.abs(x - 450.0) < 150.0;
      TerrainSource river = land((x, z) -> wide.test(x, z) ? 58.0 : 70.0, wide);
      java.util.function.BiPredicate<Double, Double> band = (x, z) -> Math.abs(x - 150.0) < 40.0 && Math.abs(z) < 60.0;
      Route.Cost closed = new Route.Cost() {
         @Override
         public double factor(double x, double z) {
            return this.factor(x, z, Route.FINE);
         }

         @Override
         public double factor(double x, double z, double step) {
            return !band.test(x, z) ? 1.0 : step > Route.FINE ? PlanCost.LOT_COARSE : Double.POSITIVE_INFINITY;
         }
      };
      double[] from = {0.0, 0.0};
      double[] to = {800.0, 0.0};
      assertTrue(Route.find(river, from, to, RoadClass.TRADE, closed, false, true, Route.ROUND_CAP).isEmpty(), "kept from wide water: no way");
      List<double[]> round = Route.find(river, from, to, RoadClass.TRADE, closed, true, true, Route.ROUND_CAP);
      assertTrue(!round.isEmpty(), "across it: a way");
      int in = 0;
      boolean over = false;
      for (double[] p : round) {
         in += band.test(p[0], p[1]) ? 1 : 0;
         over |= wide.test(p[0], p[1]);
      }

      assertEquals(0, in, "none of it in the band");
      assertTrue(over, "over the river");
      System.out.println("RouteTest: round a band and over wide water: " + round.size() + " points, " + in + " in the band");
   }

   /**
    * The user, 2026-11-13 ("the road planning was too slow, i didnt generate a world"): a search keeps each move's cost
    * from a cell by direction (Route.MEMO) and its states in a table of primitives; the routes are the same, point for
    * point, as worked out move by move each time: up a slope too steep, round a closed band, across and round wide
    * water, and a search that fails at its cap.
    */
   @Test
   void theSameRoutesWithTheMovesKept() {
      TerrainSource slope = land((x, z) -> 64.0 + Math.max(0.0, Math.min(120.0, z * 0.5)) + 6.0 * Math.sin(x / 37.0), (x, z) -> false);
      java.util.function.BiPredicate<Double, Double> necked = (x, z) -> Math.abs(x - 300.0) < (z >= 280.0 && z <= 360.0 ? 20.0 : 50.0);
      TerrainSource neck = land((x, z) -> necked.test(x, z) ? 58.0 : 70.0 + 4.0 * Math.cos(z / 23.0), necked);
      java.util.function.BiPredicate<Double, Double> band = (x, z) -> Math.abs(x - 150.0) < 40.0 && Math.abs(z) < 60.0;
      Route.Cost closed = new Route.Cost() {
         @Override
         public double factor(double x, double z) {
            return this.factor(x, z, Route.FINE);
         }

         @Override
         public double factor(double x, double z, double step) {
            return !band.test(x, z) ? (Math.floorMod((int)Math.floor(x / 48.0) + (int)Math.floor(z / 48.0), 3) == 0 ? 1.4 : 1.0)
               : step > Route.FINE ? PlanCost.LOT_COARSE : Double.POSITIVE_INFINITY;
         }
      };
      Object[][] cases = {
         {"switchbacks", slope, new double[]{0.0, -60.0}, new double[]{40.0, 300.0}, RoadClass.LANE, Route.Cost.OPEN, false, false, Route.CAP},
         {"round a band", neck, new double[]{0.0, 0.0}, new double[]{600.0, 20.0}, RoadClass.TRADE, closed, false, true, Route.ROUND_CAP},
         {"across", neck, new double[]{0.0, 0.0}, new double[]{600.0, 0.0}, RoadClass.ROYAL, closed, true, false, Route.CAP},
         {"failing at its cap", neck, new double[]{0.0, 0.0}, new double[]{600.0, 0.0}, RoadClass.TRADE, closed, false, true, 20_000},
      };
      for (Object[] c : cases) {
         List<double[]>[] got = new List[2];
         long[] ms = new long[2];
         for (int k = 0; k < 2; k++) {
            Route.MEMO.set(k == 0);
            try {
               long t0 = System.nanoTime();
               got[k] = Route.find((TerrainSource)c[1], (double[])c[2], (double[])c[3], (RoadClass)c[4], (Route.Cost)c[5], (Boolean)c[6], (Boolean)c[7], (Integer)c[8]);
               ms[k] = (System.nanoTime() - t0) / 1_000_000L;
            } finally {
               Route.MEMO.remove();
            }
         }

         System.out.println("RouteTest kept moves, " + c[0] + ": " + got[0].size() + " points in " + ms[0] + " ms, worked out each time " + got[1].size() + " in " + ms[1] + " ms");
         assertEquals(got[1].size(), got[0].size(), c[0] + ": points");
         for (int i = 0; i < got[0].size(); i++) {
            assertEquals(got[1].get(i)[0], got[0].get(i)[0], 0.0, c[0] + ": point " + i);
            assertEquals(got[1].get(i)[1], got[0].get(i)[1], 0.0, c[0] + ": point " + i);
         }
      }
   }

   @Test
   void bridgesARiverAndKeepsTheGradeOverHills() {
      // A river 30 wide across the way.
      TerrainSource river = land((x, z) -> Math.abs(x - 300.0) < 15.0 ? 58.0 : 70.0 + 0.0 * z, (x, z) -> Math.abs(x - 300.0) < 15.0);
      RoadLine r = Route.road(river, new double[]{0.0, 0.0}, new double[]{600.0, 40.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      assertNotNull(r);
      draw("river", river, r, -50, -200, 650, 240);
      int bridged = 0;
      int wet = 0;
      for (int i = 0; i < r.size(); i++) {
         if (river.water(r.x[i], r.z[i])) {
            wet++;
            bridged += r.flag[i] == Profile.WATER && r.y[i] >= 64.0 + com.settlements2.core.world.StreetLayout.UNDER + com.settlements2.core.world.StreetLayout.CROWN ? 1 : 0;
         }
      }

      assertTrue(wet > 0 && bridged == wet, "the river bridged above the water: " + bridged + " of " + wet);
      // Hills (synthetic, 900 across): a trade road keeps its grade.
      SyntheticTerrain hills = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 900.0);
      long t0 = System.nanoTime();
      RoadLine h = Route.road(hills, new double[]{-350.0, -300.0}, new double[]{380.0, 320.0}, RoadClass.TRADE, Route.Cost.OPEN, Double.NaN, Double.NaN);
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      assertNotNull(h);
      draw("hills", hills, h, -450, -400, 480, 420);
      double climb = steepestOnGround(h);
      double off = 0.0;
      for (int i = 0; i < h.size(); i++) {
         if (h.flag[i] == Profile.GROUND) {
            off = Math.max(off, Math.abs(h.y[i] - h.ground[i]));
         }
      }

      System.out.println("RouteTest hills: " + (int)h.length() + " long in " + ms + " ms, steepest " + climb + " over " + WINDOW + ", most cut/fill " + off
         + ", river bridged " + bridged + " of " + wet);
      assertTrue(climb <= RoadClass.TRADE.maxGrade * WINDOW + 1.0, "within the trade road's grade: " + climb);
      assertTrue(ms < 20_000L, "routed in " + ms + " ms");
   }

   private static List<double[]> xz(RoadLine r) {
      List<double[]> out = new java.util.ArrayList<>();
      for (int i = 0; i < r.size(); i++) {
         out.add(new double[]{r.x[i], r.z[i]});
      }

      return out;
   }

   /** The land (grey by height, blue water), the road (red, yellow on bridges), and below it its heights against the ground. */
   private static void draw(String name, TerrainSource land, RoadLine r, int x0, int z0, int x1, int z1) {
      int s = 2;
      int w = (x1 - x0) / s;
      int hMap = (z1 - z0) / s;
      int hProfile = 160;
      BufferedImage img = new BufferedImage(w, hMap + hProfile, BufferedImage.TYPE_INT_RGB);
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (int i = 0; i < r.size(); i++) {
         lo = Math.min(lo, Math.min(r.y[i], r.ground[i]));
         hi = Math.max(hi, Math.max(r.y[i], r.ground[i]));
      }

      for (int px = 0; px < w; px++) {
         for (int pz = 0; pz < hMap; pz++) {
            double x = x0 + px * s;
            double z = z0 + pz * s;
            if (land.water(x, z)) {
               img.setRGB(px, pz, 0x3060B0);
            } else {
               int g = (int)Math.max(30, Math.min(230, 40 + (land.height(x, z) - 50.0) * 1.3));
               img.setRGB(px, pz, g << 16 | g << 8 | g);
            }
         }
      }

      Graphics2D gr = img.createGraphics();
      for (int i = 1; i < r.size(); i++) {
         gr.setColor(Profile.bridged(r.flag[i]) ? Color.YELLOW : Color.RED);
         gr.drawLine((int)((r.x[i - 1] - x0) / s), (int)((r.z[i - 1] - z0) / s), (int)((r.x[i] - x0) / s), (int)((r.z[i] - z0) / s));
      }

      gr.setColor(new Color(20, 20, 20));
      gr.fillRect(0, hMap, w, hProfile);
      double span = Math.max(8.0, hi - lo);
      for (int i = 1; i < r.size(); i++) {
         int ax = (int)((long)(i - 1) * (w - 1) / Math.max(1, r.size() - 1));
         int bx = (int)((long)i * (w - 1) / Math.max(1, r.size() - 1));
         gr.setColor(new Color(120, 160, 90));
         gr.drawLine(ax, hMap + hProfile - 10 - (int)((r.ground[i - 1] - lo) / span * (hProfile - 20)), bx,
            hMap + hProfile - 10 - (int)((r.ground[i] - lo) / span * (hProfile - 20)));
         gr.setColor(Profile.bridged(r.flag[i]) ? Color.YELLOW : Color.RED);
         gr.drawLine(ax, hMap + hProfile - 10 - (int)((r.y[i - 1] - lo) / span * (hProfile - 20)), bx,
            hMap + hProfile - 10 - (int)((r.y[i] - lo) / span * (hProfile - 20)));
      }

      gr.dispose();
      try {
         File out = new File("build/claude/renders/roads/" + name + ".png");
         out.getParentFile().mkdirs();
         javax.imageio.ImageIO.write(img, "png", out);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }
}
