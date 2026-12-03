/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.StreetLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoublePredicate;
import org.junit.jupiter.api.Test;

/**
 * Roads step 6b (docs/ROADS.md §11.15): a road's bridges as town stone bridges, from its saved line alone. A brook's
 * bridge is one arch from bank to bank; a river 40 wide gets a navigation arch with piers; every point over the water is
 * under an arch or on a pier; the same bridges come from the line as saved and read back. Over the 2048 atlas of
 * RoadPlanTest, every road's bridges are worked out and checked the same way.
 */
class RoadBridgeTest {
   static RoadLine road(double ground, DoublePredicate wet, int length, RoadClass cls) {
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) {
            return wet.test(x) ? ProfileTest.SURFACE - 3.0 : ground;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return wet.test(x) ? ProfileTest.SURFACE : Double.NaN;
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= length; x++) {
         line.add(new double[]{x, 0.0});
      }

      return Profile.of(line, land, cls, Double.NaN, Double.NaN);
   }

   /** Points over the water under no arch and on no pier (a dam). */
   private static int blocked(RoadBridge b) {
      int n = 0;
      for (int k = 0; k < b.bridge().line().size(); k++) {
         if (b.wet(k) && b.bridge().arch(k) == null && b.bridge().pier(k) == null) {
            n++;
         }
      }

      return n;
   }

   @Test
   void aBrookIsOneArch() {
      // (A trade road's: a lane's or a track's is timber, 1h.19.)
      RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0, 400, RoadClass.TRADE);
      List<RoadBridge> bridges = r.bridges();
      assertEquals(1, bridges.size(), "one bridge");
      RoadBridge b = bridges.get(0);
      StreetLayout.Bridge br = b.bridge();
      System.out.println("RoadBridgeTest brook: points " + b.from() + " to " + b.to() + ", deck " + br.deck() + ", water " + br.water() + " (" + br.waterFrom()
         + " to " + br.waterTo() + "), surface " + b.surface() + ", arches " + br.arches().size() + ", piers " + br.piers().size() + ", half " + br.half());
      assertEquals(ProfileTest.SURFACE, b.surface(), 1e-9, "the surface from the saved ground");
      assertEquals(3, br.water());
      assertEquals(1, br.arches().size(), "one arch from bank to bank");
      assertEquals(0, br.piers().size(), "no piers in a brook");
      assertEquals(0, blocked(b), "the brook flows under the arch");
      StreetLayout.Arch arch = br.arches().get(0);
      // (One big arch, the user's 0y.25; 6f, the user's "ramps starting from further away": the deck level a few points
      // over each bank, the arch widened over them to a half circle, its crown CROWN under the deck: about UNDER over the
      // water, was 4.)
      System.out.println("RoadBridgeTest brook arch: " + arch + ", its top over the water's middle " + arch.top((br.waterFrom() + br.waterTo()) / 2.0));
      assertTrue(arch.top((br.waterFrom() + br.waterTo()) / 2.0) >= b.surface() + 7.0, "a tall arch over the brook: " + arch);
      assertTrue(arch.from() < br.waterFrom() && arch.to() > br.waterTo(), "springing from the banks: " + arch);
   }

   @Test
   void lanesAndTracksCrossStreamsOnTimber() {
      // The 36th list's 1h.19 (the user's pick "Lanes and hamlet tracks (trade and royal roads keep stone arches)"): a lane
      // and a track over a brook 3 wide and a stream 7 wide on a timber trestle, its deck a boat's height and a block over
      // the water, no arches, no level landing; over 8 wide, and a trade or royal road over the brook, stone arches.
      for (RoadClass cls : new RoadClass[]{RoadClass.LANE, RoadClass.TRACK}) {
         for (int wide : new int[]{3, 7}) {
            RoadLine r = road(66.0, x -> x >= 200.0 && x < 200.0 + wide, 400, cls);
            assertEquals(1, r.bridges().size(), cls + " over " + wide + ": one bridge");
            RoadBridge b = r.bridges().get(0);
            StreetLayout.Bridge br = b.bridge();
            System.out.println("RoadBridgeTest timber " + cls + " over " + wide + ": points " + b.from() + " to " + b.to() + ", deck " + br.deck() + " (surface "
               + b.surface() + "), kind " + br.kind() + ", arches " + br.arches().size() + ", half " + br.half());
            assertEquals(StreetLayout.TIMBER, br.kind(), cls + " over " + wide + ": timber");
            assertEquals(0, br.arches().size(), "no arches");
            assertEquals(0, br.piers().size(), "no piers");
            assertEquals(wide, br.water());
            assertEquals(b.surface() + StreetLayout.SMALL_UNDER + 1, br.deck(), cls + " over " + wide + ": its deck a boat's height and a block over the water");
         }

         RoadLine wider = road(66.0, x -> x >= 200.0 && x < 208.0, 400, cls);
         assertEquals(StreetLayout.STONE, wider.bridges().get(0).bridge().kind(), cls + " over 8: stone");
         assertTrue(wider.bridges().get(0).bridge().arches().size() >= 1, cls + " over 8: arched");
      }

      for (RoadClass cls : new RoadClass[]{RoadClass.TRADE, RoadClass.ROYAL, RoadClass.PILLAGER}) {
         RoadLine r = road(66.0, x -> x >= 200.0 && x < 203.0, 400, cls);
         assertEquals(StreetLayout.STONE, r.bridges().get(0).bridge().kind(), cls + " over a brook: stone");
      }

      // A lane over a ravine 30 deep with a brook 4 wide at its foot (Profile.cliffBridges' span, high over the water):
      // stone, never a trestle 30 high.
      TerrainSource ravine = new TerrainSource() {
         public double height(double x, double z) {
            return x >= 212.0 && x < 216.0 ? 37.0 : x >= 200.0 && x < 230.0 ? 40.0 : 70.0;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return x >= 212.0 && x < 216.0 ? 40.0 : Double.NaN;
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= 400; x++) {
         line.add(new double[]{x, 0.0});
      }

      RoadLine r = Profile.of(line, ravine, RoadClass.LANE, Double.NaN, Double.NaN);
      for (RoadBridge b : r.bridges()) {
         System.out.println("RoadBridgeTest lane ravine: points " + b.from() + " to " + b.to() + ", deck " + b.bridge().deck() + ", surface " + b.surface() + ", kind "
            + b.bridge().kind());
         assertTrue(b.bridge().kind() == StreetLayout.STONE || b.bridge().deck() - b.surface() <= RoadBridge.TIMBER_HIGHEST, "no timber trestle high over a ravine");
      }
   }

   @Test
   void aRiverHasANavigationArch() {
      RoadLine r = road(66.0, x -> x >= 300.0 && x < 340.0, 700, RoadClass.ROYAL);
      RoadBridge b = r.bridges().get(0);
      StreetLayout.Bridge br = b.bridge();
      double widest = 0.0;
      for (StreetLayout.Arch a : br.arches()) {
         widest = Math.max(widest, a.span());
      }

      System.out.println("RoadBridgeTest river 40: arches " + br.arches().size() + " (widest " + (int)widest + "), piers " + br.piers().size() + ", half " + br.half()
         + ", blocked " + blocked(b));
      assertTrue(widest >= 16, "a navigation arch 16 or wider over water 24+: " + widest);
      assertTrue(br.piers().size() >= 2, "piers either side of it");
      assertEquals(0, blocked(b), "every point over the water under an arch or on a pier");
      assertEquals(RoadChunk.half(RoadClass.ROYAL) + 1.0, br.half(), 1e-9, "wider by half a block a side per 16 of water");
   }

   @Test
   void aRavineIsAViaduct() {
      // Step 6d: a dry ravine 30 wide and 30 deep (Profile.cliffBridges spans it edge to edge): arches over the land on
      // piers, the way along its floor left open under them.
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) {
            return x >= 200.0 && x < 230.0 ? 40.0 : 70.0;
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
      List<double[]> line = new ArrayList<>();
      for (int x = 0; x <= 400; x++) {
         line.add(new double[]{x, 0.0});
      }

      RoadLine r = Profile.of(line, land, RoadClass.TRADE, Double.NaN, Double.NaN);
      assertEquals(1, r.bridges().size(), "one bridge over the ravine");
      RoadBridge b = r.bridges().get(0);
      StreetLayout.Bridge br = b.bridge();
      int open = 0;
      for (int k = 0; k < br.line().size(); k++) {
         double x = br.line().get(k)[0];
         if (x >= 200.0 && x < 230.0 && br.pier(k) == null && br.arch(k) != null && br.arch(k).top(k) >= 40.0 + 3.0) {
            open++;
         }
      }

      System.out.println("RoadBridgeTest ravine: points " + b.from() + " to " + b.to() + ", deck " + br.deck() + ", water " + br.water() + ", arches " + br.arches().size()
         + ", piers " + br.piers().size() + ", open over the floor " + open + " of 30");
      assertEquals(0, br.water(), "no water");
      assertTrue(br.arches().size() >= 1, "arched over the ravine");
      assertTrue(open >= 15, "the ravine's floor open under its arches: " + open);
   }

   @Test
   void theSameFromTheSavedLine() {
      RoadLine r = road(66.0, x -> x >= 300.0 && x < 340.0 || x >= 500.0 && x < 504.0, 700, RoadClass.TRADE);
      RoadLine saved = RoadStore.saved(List.of(r)).get(0);
      assertEquals(r.bridges().size(), saved.bridges().size());
      for (int i = 0; i < r.bridges().size(); i++) {
         assertEquals(r.bridges().get(i).bridge().arches(), saved.bridges().get(i).bridge().arches(), "bridge " + i + "'s arches");
      }
   }

   @Test
   void everyBridgeOfAWorldsRoads() {
      RoadPlanTest.Result r = RoadPlanTest.plan(7L, 2048.0, 8);
      List<RoadLine> routed = new ArrayList<>();
      for (RoadPlan.Trunk t : r.plan().trunks) {
         if (t != null && t.line != null) {
            routed.add(t.line);
         }
      }

      List<RoadLine> lines = RoadStore.saved(RoadMerge.merge(routed, r.land()).lines());
      int bridges = 0;
      int wet = 0;
      int blocked = 0;
      int arches = 0;
      int longest = 0;
      int timber = 0;
      long t0 = System.nanoTime();
      for (RoadLine l : lines) {
         for (RoadBridge b : l.bridges()) {
            bridges++;
            wet += b.bridge().water() > 0 ? 1 : 0;
            // (A timber trestle has no arches: its deck on posts, the water open under it, 1h.19.)
            boolean trestle = b.bridge().kind() == StreetLayout.TIMBER;
            timber += trestle ? 1 : 0;
            blocked += trestle ? 0 : blocked(b);
            arches += b.bridge().arches().size();
            longest = Math.max(longest, b.to() - b.from() + 1);
            // Its run whole: the points either side are on the ground.
            assertTrue(b.from() == 0 || !Profile.bridged(l.flag[b.from() - 1]));
            assertTrue(b.to() == l.size() - 1 || !Profile.bridged(l.flag[b.to() + 1]));
         }
      }

      long ms = (System.nanoTime() - t0) / 1_000_000L;
      System.out.println("RoadBridgeTest 2048: " + lines.size() + " lines, " + bridges + " bridges (" + wet + " over water, " + timber + " timber), " + arches + " arches, longest " + longest
         + " points, " + blocked + " points over the water blocked, in " + ms + " ms");
      assertEquals(0, blocked, "every point over the water under an arch or on a pier");
   }
}
