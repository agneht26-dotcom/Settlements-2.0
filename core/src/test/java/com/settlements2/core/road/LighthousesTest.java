/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.7 (the user's pick "Headlands": a ridge or headland with the sea on three sides, at least 1000 blocks
 * apart, a track from the nearest road): on a made-up coast (the mainland west of x 0 at 70, the sea east of it at 63
 * over a bed at 50; two peninsulas 60 wide running 200 east at z 0 and z 700, an island at 600, -600 and a lake on the
 * mainland), a road along x -100: a lighthouse near each peninsula's tip facing the land (west), none on the straight
 * coast, the island or by the lake; one only at the default spacing, both at 500; none with them off.
 */
class LighthousesTest {
   static final int SEA = 63;

   /** Whether x, z is land on the made-up coast. */
   static boolean dry(double x, double z) {
      if (Math.hypot(x + 300.0, z - 300.0) < 40.0) {
         return false;
      }

      if (x < 0.0) {
         return true;
      }

      for (double pz : new double[]{0.0, 700.0}) {
         if (x <= 200.0 && Math.abs(z - pz) <= 30.0) {
            return true;
         }
      }

      return Math.hypot(x - 600.0, z + 600.0) < 60.0;
   }

   static final TerrainSource COAST = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return dry(x, z) ? 70.0 : 50.0;
      }

      @Override
      public int seaLevel() {
         return SEA;
      }

      @Override
      public double waterSurface(double x, double z) {
         return dry(x, z) ? Double.NaN : SEA;
      }

      @Override
      public boolean ocean(double x, double z) {
         return !dry(x, z) && Math.hypot(x + 300.0, z - 300.0) >= 40.0;
      }
   };

   static final RoadLine ROAD = RoadMergeTest.line(RoadClass.TRADE, 71.0, new double[][]{{-100, -900}, {-100, 1200}});

   @Test
   void aLighthouseOnEachHeadland() {
      RoadOptions near = RoadOptions.decode(RoadOptions.DEFAULT.encode() + ";lighthouseApart=500");
      Lighthouses.Found found = Lighthouses.find(COAST, List.of(ROAD), b -> true, near, 7L);
      System.out.println("LighthousesTest: " + found.tried() + " places tried, " + found.headlands() + " headlands, sites " + found.sites());
      // (The two peninsulas' tips come first, the most sea round; the plain shore between fills the spacing after them, 1j.11.)
      assertTrue(found.sites().size() >= 2, "one on each peninsula");
      for (Lighthouses.Site s : found.sites().subList(0, 2)) {
         assertTrue(s.x() >= 100 && s.x() <= 200 - Lighthouses.HALF, "near the tip, on the peninsula: " + s);
         assertTrue(Math.abs(s.z()) <= 8 || Math.abs(s.z() - 700) <= 8, "in the peninsula's middle: " + s);
         assertEquals(3, s.way(), "facing the land, west: " + s);
         // (Its plot dry, and its track's start on the peninsula.)
         int[] b = s.box();
         for (int x = b[0]; x <= b[2]; x += 2) {
            for (int z = b[1]; z <= b[3]; z += 2) {
               assertTrue(dry(x, z), "its plot and lane on land: " + s + " at " + x + ", " + z);
            }
         }

         double[] door = s.door();
         assertTrue(door[0] < s.x() - Lighthouses.HALF, "its door's lane runs west: " + s);
      }

      // (The straight coast, the island and the lake: none.)
      assertNotNull(Lighthouses.headland(COAST, -24.0, -300.0), "a plot at a straight shore has the sea on one side: a place, though not the best");
      assertNull(Lighthouses.headland(COAST, -60.0, -300.0), "a plot well back from the shore: too little sea");
      assertNull(Lighthouses.headland(COAST, 600.0, -600.0), "an island: no way in");
      assertNull(Lighthouses.headland(COAST, -300.0, 220.0), "by a lake: not the sea");
      assertNull(Lighthouses.headland(COAST, 30.0, 0.0), "the peninsula's root: land on half its sides");
      assertNotNull(Lighthouses.headland(COAST, 168.0, 0.0), "the tip");

      // (At the default spacing only one; switched off none; the same found every time.)
      Lighthouses.Found apart = Lighthouses.find(COAST, List.of(ROAD), b -> true, RoadOptions.DEFAULT, 7L);
      assertEquals(172, apart.sites().get(0).x(), "the tip first");
      for (int a = 0; a < apart.sites().size(); a++) {
         for (int c = a + 1; c < apart.sites().size(); c++) {
            assertTrue(Math.hypot(apart.sites().get(a).x() - apart.sites().get(c).x(), apart.sites().get(a).z() - apart.sites().get(c).z()) >= 1000.0,
               "at least 1000 apart (the other peninsula, 700 off, is left out)");
         }
      }
      assertEquals(apart.sites(), Lighthouses.find(COAST, List.of(ROAD), b -> true, RoadOptions.DEFAULT, 7L).sites(), "the same every time");
      assertEquals(found.sites(), Lighthouses.find(COAST, List.of(ROAD), b -> true, near, 7L, 4).sites(), "the same on four threads");
      RoadOptions off = RoadOptions.decode(RoadOptions.DEFAULT.encode() + ";lighthouses=false");
      assertTrue(Lighthouses.find(COAST, List.of(ROAD), b -> true, off, 7L).sites().isEmpty(), "switched off");
      // (Where the towns' ground or a structure lies: none; too far from a road: none.)
      assertTrue(Lighthouses.find(COAST, List.of(ROAD), b -> false, near, 7L).sites().isEmpty(), "not free");
      RoadLine far = RoadMergeTest.line(RoadClass.TRADE, 71.0, new double[][]{{-1000, -900}, {-1000, 1200}});
      assertTrue(Lighthouses.find(COAST, List.of(far), b -> true, near, 7L).sites().isEmpty(), "900 from the road: too far");

      // (Saved and read back.)
      assertEquals(found.sites(), Lighthouses.decode(Lighthouses.encode(found.sites())), "read back as saved");
      assertTrue(Lighthouses.decode(new int[0]).isEmpty() && Lighthouses.decode(null).isEmpty(), "none saved");

      // (`/s2 roads lighthouses` finds them, 1h.18's command.)
      List<RoadFinds.Found> got = RoadFinds.of(RoadFinds.What.of("lighthouses"), List.of(ROAD), List.of(), List.of(), List.of(), List.of(), found.sites());
      assertEquals(found.sites().size(), got.size(), "/s2 roads lighthouses");
      assertEquals("lighthouse", got.get(0).name());
      assertEquals(RoadFinds.What.LIGHTHOUSE, RoadFinds.What.of("lighthouse"));
   }

   /**
    * LIST-38 1j.11 (the user: "no light house spawned even thought there wer many occasions wer roads met an ocean."): a
    * plain straight shore, far from the origin as the user's world is (x -205000, z 550000), a road along it: a lighthouse
    * where it meets the sea, facing the land.
    */
   @Test
   void aPlainShoreFarFromTheOriginGetsOne() {
      final double ox = -205000.0;
      final double oz = 550000.0;
      TerrainSource shore = new TerrainSource() {
         private boolean dry(double x, double z) {
            return x < ox;
         }

         @Override
         public double height(double x, double z) {
            return this.dry(x, z) ? 68.0 : 50.0;
         }

         @Override
         public int seaLevel() {
            return SEA;
         }

         @Override
         public double waterSurface(double x, double z) {
            return this.dry(x, z) ? Double.NaN : SEA;
         }

         @Override
         public boolean ocean(double x, double z) {
            return !this.dry(x, z);
         }
      };
      RoadLine road = RoadMergeTest.line(RoadClass.TRADE, 69.0, new double[][]{{ox - 150, oz - 500}, {ox - 150, oz + 500}});
      Lighthouses.Found found = Lighthouses.find(shore, List.of(road), b -> true, RoadOptions.DEFAULT, 5L);
      assertTrue(!found.sites().isEmpty(), "a road 150 from a plain shore gets a lighthouse: " + found.tried() + " places, " + found.headlands() + " headlands");
      assertEquals(3, found.sites().get(0).way(), "facing the land, west");
   }

   @Test
   void itsPlanIsTheLighthouseAndItsLane() {
      Lighthouses.Site s = new Lighthouses.Site(150, 0, 3, 11L);
      CityPlan p = Lighthouses.plan(s);
      assertEquals(1, p.plots().size(), "one plot");
      CityPlan.Plot plot = p.plots().get(0);
      assertEquals("lighthouse", plot.landmark());
      double[] box = com.settlements2.core.world.Shapes.box(plot.footprint());
      // (Facing west: its front along z as wide as Landmarks' room; DEPTH back from it, its templates' 23 and a block round,
      // 1k.37; it was a SIDE square.)
      assertEquals(Lighthouses.SIDE, (int)Math.round(box[3] - box[1]), "its plot's front as wide as Landmarks' room");
      assertEquals(Lighthouses.DEPTH, (int)Math.round(box[2] - box[0]), "and DEPTH deep");
      // (Its front on the west side, its lane from there to its door, 6 out.)
      for (double[] f : plot.front()) {
         assertEquals(box[0], f[0], 1e-9, "its front on the land's side");
      }

      List<double[]> lane = p.streets().get(0);
      assertEquals(box[0] - 1.0 + 0.5, lane.get(0)[0], 1.0, "its lane from its front");
      assertEquals(s.door()[0], lane.get(lane.size() - 1)[0], 1e-9, "to its door");
      assertTrue(Lighthouses.meets(List.of(s), new double[]{140, -2, 145, 2}, 0.0), "an inn's box on it meets it");
      assertTrue(!Lighthouses.meets(List.of(s), new double[]{300, 300, 320, 320}, 16.0), "one far off does not");
   }
}
