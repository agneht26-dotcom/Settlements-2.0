/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.StreetLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoublePredicate;
import org.junit.jupiter.api.Test;

/**
 * Roads step 6a (docs/ROADS.md §11.15; R19-R22): every water crossing up to Profile.SPAN wide (256 since 1m.40) is a town bridge. Its deck stands
 * UNDER (more over wider water) and CROWN over the water, on ramps a block every RAMP_RUN from each bank, its points over
 * the water WATER and its ramps BRIDGE, exempt from the class's grade. A brook 3 wide gets a bridge about 30 long; a ramp
 * meeting a road's held end comes down to it steeper; two streams close together are one bridge, its deck level between. Each case is drawn
 * (its heights against the ground) into build/claude/renders/roads/profile-*.png.
 */
class ProfileTest {
   /** The water's surface in these lands (the bed 3 under it). */
   static final double SURFACE = 64.0;

   /** Flat land at `ground` along x, water where `wet` says, a road's points a block apart from x 0 to `length`. */
   private static RoadLine road(double ground, DoublePredicate wet, int length, RoadClass cls, double startY, double endY) {
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) {
            return wet.test(x) ? SURFACE - 3.0 : ground;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return wet.test(x) ? SURFACE : Double.NaN;
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= length; x++) {
         line.add(new double[]{x, 0.0});
      }

      return Profile.of(line, land, cls, startY, endY);
   }

   /** The first and last points flagged as a bridge (ramps and all) around index `at`: {from, to}. */
   private static int[] bridge(RoadLine r, int at) {
      int a = at;
      while (a > 0 && Profile.bridged(r.flag[a - 1])) {
         a--;
      }

      int b = at;
      while (b < r.size() - 1 && Profile.bridged(r.flag[b + 1])) {
         b++;
      }

      return new int[]{a, b};
   }

   private static int count(RoadLine r, byte flag) {
      int n = 0;
      for (byte f : r.flag) {
         n += f == flag ? 1 : 0;
      }

      return n;
   }

   /** The steepest step between neighbouring points from..to. */
   private static double steepest(RoadLine r, int from, int to) {
      double worst = 0.0;
      for (int i = Math.max(1, from); i <= to; i++) {
         worst = Math.max(worst, Math.abs(r.y[i] - r.y[i - 1]));
      }

      return worst;
   }

   /**
    * LIST-38 1j.2 (the user: "bridges should only spawn if theres a water to cross."): land the coarse read calls water for
    * 10 blocks that block by block is dry (the plan's land is read every few blocks): no bridge there; a real brook
    * beside it keeps its bridge.
    */
   @Test
   void noBridgeWhereTheWaterIsOnlyTheCoarseReads() {
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) {
            return x >= 600.0 && x < 603.0 ? SURFACE - 3.0 : 66.0;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return x >= 200.0 && x < 210.0 || x >= 600.0 && x < 603.0 ? SURFACE : Double.NaN;
         }

         public double fineWaterSurface(double x, double z) {
            return x >= 600.0 && x < 603.0 ? SURFACE : Double.NaN;
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= 800; x++) {
         line.add(new double[]{x, 0.0});
      }

      RoadLine r = Profile.of(line, land, RoadClass.TRADE, Double.NaN, Double.NaN);
      for (int x = 150; x <= 260; x++) {
         assertTrue(!Profile.bridged(r.flag[x]), "no bridge over dry land at " + x);
      }

      assertEquals(3, count(r, Profile.WATER), "the real brook's bridge stays");
      assertEquals(Profile.WATER, r.flag[601]);
   }

   /**
    * 1m.11 (the user's "bridges ... on roads too close to water, but it servers no purpose", their pick "Low embankment"):
    * a road along a shore clipping a bay 20 long (the sea on one side all the way out, dry land two blocks off on the
    * other) gets no bridge, its points at the water's surface and a block; a brook it crosses keeps its bridge.
    */
   @Test
   void aBayAlongTheShoreGetsNoBridge() {
      TerrainSource land = new TerrainSource() {
         boolean wet(double x, double z) {
            // (The sea north of z 6; the bay; a brook straight across; a river 8 wide running into the sea slantwise, 45
            // degrees, crossing the road at x 500 to 511.)
            return z >= 6.0 || x >= 200.0 && x < 220.0 && z >= -1.0 || x >= 400.0 && x < 403.0 || Math.abs((x - 505.0) + z) < 5.7;
         }

         public double height(double x, double z) {
            return this.wet(x, z) ? SURFACE - 3.0 : 66.0;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return this.wet(x, z) ? SURFACE : Double.NaN;
         }

         public double fineWaterSurface(double x, double z) {
            return this.waterSurface(x, z);
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= 600; x++) {
         line.add(new double[]{x, 0.0});
      }

      RoadLine r = Profile.of(line, land, RoadClass.TRADE, Double.NaN, Double.NaN);
      for (int x = 180; x <= 240; x++) {
         assertTrue(!Profile.bridged(r.flag[x]), "no bridge along the bay at " + x);
      }

      for (int x = 200; x < 220; x++) {
         assertTrue(r.y[x] <= SURFACE + 2.0, "on a low bank over the bay at " + x + ": " + r.y[x]);
      }

      assertEquals(Profile.WATER, r.flag[401], "the brook crossed keeps its bridge");
      assertEquals(Profile.WATER, r.flag[505], "the river running slantwise into the sea keeps its bridge");
   }

   @Test
   void aBrookGetsATownBridge() {
      // A brook 3 wide, the land 2 over the water: deck UNDER + CROWN over it, ramps back to the land. (A trade road's: a
      // lane's or a track's is a timber trestle, lower, 1h.19: timberOnALane.)
      RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0, 400, RoadClass.TRADE, Double.NaN, Double.NaN);
      draw("brook", r);
      int[] span = bridge(r, 201);
      int length = span[1] - span[0] + 1;
      double deck = SURFACE + StreetLayout.UNDER + StreetLayout.CROWN;
      System.out.println("ProfileTest brook: WATER " + count(r, Profile.WATER) + ", bridge " + span[0] + " to " + span[1] + " (" + length + " long), deck " + r.y[201]
         + ", steepest ramp step " + steepest(r, span[0], span[1]));
      assertEquals(3, count(r, Profile.WATER), "the brook's points marked WATER");
      for (int x = 200; x < 203; x++) {
         assertEquals(Profile.WATER, r.flag[x], "over the water at " + x);
         assertEquals(deck, r.y[x], 1e-9, "the deck UNDER + CROWN over the water");
      }

      // (6f: the deck level 8 more each side, so its one arch can be a half circle under it.)
      assertTrue(length >= 38 && length <= 50, "a 3-wide brook's bridge is about 43 long: " + length);
      // Ramps: never steeper than a block in RAMP_RUN (half-block rounding aside), down to the land at each end.
      assertTrue(steepest(r, span[0], span[1]) <= 1.0 / StreetLayout.RAMP_RUN + 0.5 + 1e-9, "ramp steps");
      assertTrue(Math.abs(r.y[span[0] - 1] - 66.0) <= 1.0 && Math.abs(r.y[span[1] + 1] - 66.0) <= 1.0, "the ramps' feet on the land");
      // Off the bridge the road keeps its grade and lies on the land.
      assertTrue(steepest(r, 1, span[0] - 1) <= RoadClass.TRADE.maxGrade + 0.5 + 1e-9 && steepest(r, span[1] + 1, r.size() - 1) <= RoadClass.TRADE.maxGrade + 0.5 + 1e-9,
         "the road's grade off the bridge");
   }

   @Test
   void timberOnALane() {
      // 1h.19: a lane over a brook 3 wide on a timber trestle, its deck SMALL_UNDER and a block over the water, no level
      // landing (shorter than a stone bridge's), its ramps no steeper and their feet on the land.
      RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0, 400, RoadClass.LANE, Double.NaN, Double.NaN);
      int[] span = bridge(r, 201);
      int length = span[1] - span[0] + 1;
      System.out.println("ProfileTest timber lane: bridge " + span[0] + " to " + span[1] + " (" + length + " long), deck " + r.y[201]);
      for (int x = 200; x < 203; x++) {
         assertEquals(SURFACE + StreetLayout.SMALL_UNDER + 1, r.y[x], 1e-9, "the trestle's deck over the water at " + x);
      }

      assertTrue(length < 38, "no level landing: " + length);
      assertTrue(steepest(r, span[0], span[1]) <= 1.0 / StreetLayout.RAMP_RUN + 0.5 + 1e-9, "ramp steps");
      assertTrue(Math.abs(r.y[span[0] - 1] - 66.0) <= 1.0 && Math.abs(r.y[span[1] + 1] - 66.0) <= 1.0, "the ramps' feet on the land");
   }

   @Test
   void widerWaterAHigherDeck() {
      // A river 40 wide: UNDER and a block per UNDER_PER of water (13), CROWN over that.
      RoadLine r = road(66.0, x -> x >= 300.0 && x < 340.0, 700, RoadClass.ROYAL, Double.NaN, Double.NaN);
      draw("river40", r);
      int under = Math.min(StreetLayout.UNDER_MAX, StreetLayout.UNDER + 40 / StreetLayout.UNDER_PER);
      int[] span = bridge(r, 320);
      System.out.println("ProfileTest river 40: deck " + r.y[320] + ", bridge " + (span[1] - span[0] + 1) + " long, WATER " + count(r, Profile.WATER));
      assertEquals(40, count(r, Profile.WATER));
      assertEquals(SURFACE + under + StreetLayout.CROWN, r.y[320], 1e-9);
      assertTrue(steepest(r, span[0], span[1]) <= 1.0 / StreetLayout.RAMP_RUN + 0.5 + 1e-9, "ramp steps");
   }

   @Test
   void highBanksKeepTheirHeight() {
      // Banks 20 over the water: the deck at the banks' height, no ramps.
      RoadLine r = road(84.0, x -> x >= 200.0 && x < 210.0, 400, RoadClass.TRADE, Double.NaN, Double.NaN);
      System.out.println("ProfileTest high banks: deck " + r.y[205] + ", BRIDGE " + count(r, Profile.BRIDGE));
      assertEquals(84.0, r.y[205], 1e-9);
      assertTrue(count(r, Profile.BRIDGE) <= 4, "no ramps over high banks: " + count(r, Profile.BRIDGE));
   }

   @Test
   void aRampMeetingAHeldEndComesDownToIt() {
      // A brook 6 blocks from a road's end held at the land's height: the ramp comes down to the end, steeper.
      RoadLine r = road(66.0, x -> x >= 6.0 && x < 9.0, 200, RoadClass.TRADE, 66.0, Double.NaN);
      draw("held", r);
      System.out.println("ProfileTest held end: " + r.y[0] + " " + r.y[1] + " " + r.y[2] + " ... deck " + r.y[7] + ", steepest " + steepest(r, 0, 7));
      assertEquals(66.0, r.y[0], 1e-9, "the held end keeps its height");
      assertEquals(SURFACE + StreetLayout.UNDER + StreetLayout.CROWN, r.y[7], 1e-9, "the deck over the brook");
      // From the held points to the deck evenly (steeper than RAMP_RUN, no wall of a step).
      double rise = r.y[6] - r.y[2];
      assertTrue(rise > 0.0 && steepest(r, 3, 6) <= rise / 3.0 + 0.5 + 1e-9, "an even ramp from the held end: " + steepest(r, 3, 6));
   }

   @Test
   void twoStreamsShareTheirRamps() {
      // Two brooks 12 apart: the ramps between meet, and the deck holds level between (one bridge over both).
      RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0 || x >= 215.0 && x < 218.0, 400, RoadClass.TRADE, Double.NaN, Double.NaN);
      draw("twin", r);
      double low = Double.MAX_VALUE;
      for (int x = 203; x < 215; x++) {
         assertTrue(Profile.bridged(r.flag[x]), "between the brooks on the bridge at " + x);
         low = Math.min(low, r.y[x]);
      }

      System.out.println("ProfileTest twin brooks: lowest between " + low + ", steepest " + steepest(r, 190, 230));
      assertEquals(SURFACE + StreetLayout.UNDER + StreetLayout.CROWN, low, 1e-9, "one level deck over both brooks: " + low);
      assertTrue(steepest(r, 190, 230) <= 1.0 / StreetLayout.RAMP_RUN + 0.5 + 1e-9, "ramp steps");
   }

   /**
    * Two brooks 4 apart, nearer than a brook bridge's landing (6f): both bridged, every point over the water WATER (the
    * landing past the first stopped short of the second, which it had flagged a ramp: the second was then not built, the
    * 4096 run's 41 unbridged crossings beside a bridge), the land between on the bridge.
    */
   @Test
   void brooksNearerThanTheLandingAreBothBridged() {
      for (int gap : new int[]{1, 2, 4, 7}) {
         int second = 203 + gap;
         RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0 || x >= second && x < second + 3, 400, RoadClass.LANE, Double.NaN, Double.NaN);
         assertEquals(6, count(r, Profile.WATER), "both brooks' points WATER, " + gap + " apart");
         for (int x = 200; x < second + 3; x++) {
            assertTrue(Profile.bridged(r.flag[x]), "on the bridge at " + x + ", " + gap + " apart");
         }

         assertTrue(steepest(r, 180, 240) <= 1.0 / StreetLayout.RAMP_RUN + 0.5 + 1e-9, "ramp steps, " + gap + " apart: " + steepest(r, 180, 240));
      }
   }

   /** Heights along the road (yellow on a bridge, red on the ground), the ground grey, the water blue; 4 pixels a block. */
   private static void draw(String name, RoadLine r) {
      int w = r.size() * 2;
      int h = 240;
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setColor(new Color(235, 235, 225));
      g.fillRect(0, 0, w, h);
      for (int i = 0; i < r.size(); i++) {
         int px = i * 2;
         g.setColor(r.flag[i] == Profile.WATER ? new Color(70, 110, 200) : Color.GRAY);
         int gy = (int)Math.round(h - (r.ground[i] - 40.0) * 4.0);
         g.fillRect(px, gy, 2, h - gy);
         g.setColor(Profile.bridged(r.flag[i]) ? new Color(220, 170, 0) : Color.RED);
         g.fillRect(px, (int)Math.round(h - (r.y[i] - 40.0) * 4.0) - 2, 2, 3);
      }

      g.dispose();
      try {
         File dir = new File("build/claude/renders/roads");
         dir.mkdirs();
         javax.imageio.ImageIO.write(img, "png", new File(dir, "profile-" + name + ".png"));
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }
   }
}
