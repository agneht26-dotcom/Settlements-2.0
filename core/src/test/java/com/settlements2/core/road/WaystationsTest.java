/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.RealGround;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Roads step 9 (docs/ROADS.md §11.17): the roadside inns along a royal road, about every 1000 blocks, clear of the
 * towns' land, of other roads and of water; each an inn, a stable, four houses, a well and seven fields round a lane
 * off the road, every lot off the road's verge; built by the towns' builder with our own templates (an inn's, the
 * village stable's, the well's); the same roads always give the same inns.
 */
class WaystationsTest {
   /** Flat at 64 with a pond north of the road at x 1100 (a waystation's land there would be wet). */
   static final TerrainSource LAND = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 64.0;
      }

      @Override
      public int seaLevel() {
         return 62;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Math.hypot(x - 1100.0, z - 90.0) < 70.0 ? 63.0 : Double.NaN;
      }
   };

   /**
    * LIST-39 1k.15 (the user: "i couldnt find any road side inns"; none in their world, 970 places turned down by a bridge
    * in the 4096 smoke since every brook is bridged, 1j.2): a royal road over a brook 3 wide: the places turned down by
    * its bridge are only those within OFF_SHORT of it, not OFF_BRIDGE.
    */
   @Test
   void aBrookKeepsInnsOffOnlyAShortWay() {
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) {
            return x >= 1000.0 && x < 1003.0 ? 61.0 : 64.0;
         }

         public int seaLevel() {
            return 62;
         }

         public double waterSurface(double x, double z) {
            return x >= 1000.0 && x < 1003.0 ? 63.0 : Double.NaN;
         }
      };
      List<double[]> pts = new java.util.ArrayList<>();
      for (int x = 0; x <= 2400; x++) {
         pts.add(new double[]{x, 0.5});
      }

      RoadLine royal = Profile.of(pts, land, RoadClass.ROYAL, Double.NaN, Double.NaN);
      int bridged = 0;
      int wet = 0;
      for (int i = 0; i < royal.size(); i++) {
         bridged += Profile.bridged(royal.flag[i]) ? 1 : 0;
         wet += royal.flag[i] == Profile.WATER ? 1 : 0;
      }

      assertTrue(wet > 0 && wet < Waystations.LONG_BRIDGE, "a brook: " + wet);
      Waystations.WHY.set(0, 0);
      Waystations.of(List.of(royal), land, box -> true);
      int byBridge = Waystations.WHY.get(0);
      System.out.println("WaystationsTest: brook bridge " + bridged + " points, " + byBridge + " places turned down by it");
      assertTrue(byBridge <= 2 * (int)Math.ceil((2.0 * Waystations.OFF_SHORT + bridged) / Waystations.STEP) + 2, "turned down by the brook's bridge: " + byBridge);
   }

   @Test
   void innsAlongARoyalRoad() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {3400, 0}});
      // (A trade road across it at x 1700: no inn's land on it.)
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{1700, -900}, {1700, 900}});
      List<RoadLine> roads = List.of(royal, trade);
      // (A town's land west of x 300.)
      List<Waystations.Site> sites = Waystations.of(roads, LAND, box -> box[0] > 300.0);
      assertTrue(sites.size() >= 3 && sites.size() <= 4, "inns " + sites.size());
      assertEquals(sites, Waystations.of(roads, LAND, box -> box[0] > 300.0), "the same roads, the same inns");
      for (int i = 0; i < sites.size(); i++) {
         Waystations.Site s = sites.get(i);
         double[] box = s.box();
         assertTrue(box[0] > 300.0, "off the town's land: " + s);
         assertTrue(box[0] > 1700.0 + 6.0 || box[2] < 1700.0 - 6.0, "off the trade road: " + s);
         for (int j = 0; j < i; j++) {
            assertTrue(Math.hypot(sites.get(j).x() - s.x(), sites.get(j).z() - s.z()) >= Waystations.INN_APART * 0.5, "apart: " + s);
         }

         CityPlan plan = Waystations.plan(s);
         assertEquals("hamlet", plan.tier());
         Map<String, Integer> kinds = new TreeMap<>();
         double edge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
         for (CityPlan.Plot p : plan.plots()) {
            kinds.merge(p.landmark() != null ? p.landmark() : p.use(), 1, Integer::sum);
            for (double[] q : p.outline()) {
               assertTrue(Math.abs(q[1]) >= edge - 1e-6, "every lot off the road's verge: " + p.use() + " " + p.landmark() + " at " + q[0] + " " + q[1]);
               assertTrue(!LAND.water(q[0], q[1]), "dry: " + s);
            }
         }

         assertEquals(Map.of("field", 7, "house", 4, "inn", 1, "stable", 1, "well", 1), kinds, "a waystation's lots");
         // (Its lane from the verge out, square to the road.)
         List<double[]> lane = plan.streets().get(0);
         assertTrue(Math.abs(Math.abs(lane.get(0)[1]) - (edge - 1.0)) < 0.5, "the lane from the road's verge: " + lane.get(0)[1]);
         assertTrue(Math.abs(lane.get(0)[0] - lane.get(1)[0]) < 1e-6, "square to the road");
      }

      // (None on the pond's side by x 1100: its land would be wet.)
      for (Waystations.Site s : sites) {
         double[] box = s.box();
         assertTrue(!(box[0] < 1100.0 && box[2] > 1100.0 && box[3] > 20.0), "not on the pond: " + s);
      }
   }

   /** LIST-38 1j.8 (the user, 2026-11-14: "do the same for road side inns"): the inn hamlet's own paths part coarse dirt, about a third. */
   @Test
   void innPathsPartCoarseDirt() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      Waystations.Site s = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true).get(0);
      BuildPlan build = BuildPlan.of(Waystations.plan(s), RoadMergeTest.FLAT);
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return 63;
         }

         @Override
         public boolean water(int x, int z) {
            return false;
         }
      };
      double[] box = s.box();
      int path = 0;
      int coarse = 0;
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               path += c.top() == com.settlements2.core.world.Material.DIRT_PATH ? 1 : 0;
               coarse += c.top() == com.settlements2.core.world.Material.YARD_COARSE ? 1 : 0;
            }
         }
      }

      System.out.println("WaystationsTest: inn paths " + path + " dirt path, " + coarse + " coarse dirt");
      assertTrue(path + coarse > 20, "the inn has paths: " + (path + coarse));
      assertTrue(coarse > 0 && coarse * 6 > path + coarse && coarse * 2 < path + coarse * 2, "about a third coarse: " + coarse + " of " + (path + coarse));
   }

   /**
    * The inn's stable is the smallest stable template there is (the 38th list's 1j.9, "use a smaller version of the stable if
    * available on the roadside inn"): the village form, 33 by 39 blocks; the town's is 41 by 47 and no other form exists.
    */
   @Test
   void stableIsTheSmallest() {
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms("stable");
      double[] smallest = rooms[rooms.length - 1];
      assertEquals(smallest[0] * smallest[1], Waystations.STABLE[0] * Waystations.STABLE[1], 1e-6,
         "the waystation's stable room is the smallest form's: " + java.util.Arrays.deepToString(rooms) + " vs " + java.util.Arrays.toString(Waystations.STABLE));
   }

   /**
    * Every landmark of an inn site takes the houses' roof of the village look (the 38th list's 1j.10, the pick "Climate's
    * village look"): marked Prebuilt.VILLAGE, never the town's look.
    */
   @Test
   void innSiteTemplatesTakeTheVillageRoof() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      Waystations.Site s = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true).get(0);
      BuildPlan build = BuildPlan.of(Waystations.plan(s), RoadMergeTest.FLAT);
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return 63;
         }

         @Override
         public boolean water(int x, int z) {
            return false;
         }
      };
      double[] box = s.box();
      int marked = 0;
      List<String> bare = new ArrayList<>();
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            for (ChunkWork.Template t : build.chunk(cx, cz, real).templates) {
               if (t.id().endsWith(com.settlements2.core.world.Prebuilt.VILLAGE)) {
                  marked++;
               } else if (com.settlements2.core.world.RoofLook.applies(t.id()) && !t.id().contains("well_")) {
                  bare.add(t.id());
               }

               assertTrue(!t.id().contains(com.settlements2.core.world.Prebuilt.TOWN), "no town look at an inn: " + t.id());
            }
         }
      }

      assertTrue(marked > 0, "the inn and the stable carry the village roof");
      assertTrue(bare.isEmpty(), "templates of the inn site left in their own roof: " + bare);
   }

   @Test
   void builtWithOurTemplates() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      List<Waystations.Site> sites = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true);
      // (Spaced over the network from near the road's ends: two on a 1200-block road.)
      assertTrue(sites.size() >= 1 && sites.size() <= 2, "inns on a 1200-block road: " + sites.size());
      Waystations.Site s = sites.get(0);
      BuildPlan build = BuildPlan.of(Waystations.plan(s), RoadMergeTest.FLAT);
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return 63;
         }

         @Override
         public boolean water(int x, int z) {
            return false;
         }
      };
      double[] box = s.box();
      Map<String, Integer> templates = new TreeMap<>();
      int blocks = 0;
      int crops = 0;
      List<int[]> onRoad = new ArrayList<>();
      double edge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Template t : work.templates) {
               String id = t.id().replaceAll("#.*", "").replaceAll("^.*:", "").replaceAll("_(cold|hot|normal)$", "");
               templates.merge(id, 1, Integer::sum);
            }

            for (ChunkWork.Block b : work.blocks) {
               blocks++;
               crops += b.material().name().startsWith("CROP") ? 1 : 0;
               if (Math.abs(b.z() + 0.5) < edge - 0.5 && b.y() > 64) {
                  onRoad.add(new int[]{b.x(), b.y(), b.z()});
               }
            }
         }
      }

      System.out.println("WAYSTATION " + s + " templates " + templates + " blocks " + blocks + " crops " + crops);
      assertTrue(templates.keySet().stream().anyMatch(id -> id.startsWith("inn_")), "an inn: " + templates);
      assertTrue(templates.containsKey("stable_village"), "the village stable: " + templates);
      assertTrue(templates.containsKey("well"), "a well: " + templates);
      assertTrue(crops > 400, "its fields sown: " + crops);
      assertTrue(blocks > 3000, "its houses: " + blocks);
      assertTrue(onRoad.isEmpty(), "nothing over the road's paving and verge: " + onRoad.size() + (onRoad.isEmpty() ? "" : " " + java.util.Arrays.toString(onRoad.get(0))));
   }

   /**
    * The 36th list's screenshots 1h.34/1h.35 ("wat is this empty space for"): by a slanting royal road (the user's ran
    * about 42 degrees off the compass) the hamlet stands square to the compass, set back from the road with its lane run
    * on to it, and its inn, its stable and both its wells are their templates (they stood unbuilt and paved, the inn's lot
    * one huge building), with nothing over the road's paving and verge.
    */
   @Test
   void squareToTheCompassByASlantingRoad() {
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return 63;
         }

         @Override
         public boolean water(int x, int z) {
            return false;
         }
      };
      double edge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
      for (double deg : new double[]{0.0, 20.0, 42.0, 45.0, 70.0, 135.0}) {
         double a = Math.toRadians(deg);
         double ex = 1600.0 * Math.cos(a);
         double ez = 1600.0 * Math.sin(a);
         RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {ex, ez}});
         List<Waystations.Site> sites = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true);
         assertTrue(!sites.isEmpty(), deg + " degrees: no inn");
         Waystations.Site s = sites.get(0);
         assertTrue(Math.abs(s.vx()) == 1.0 && s.vz() == 0.0 || s.vx() == 0.0 && Math.abs(s.vz()) == 1.0, "square to the compass: " + s);
         assertEquals(s, Waystations.decode(Waystations.encode(List.of(s), List.of(), 5L), 5L).sites().get(0), "saved and read back");
         BuildPlan build = BuildPlan.of(Waystations.plan(s), RoadMergeTest.FLAT);
         double[] box = s.box();
         Map<String, Integer> templates = new TreeMap<>();
         java.util.Set<String> seen = new java.util.HashSet<>();
         List<int[]> onRoad = new ArrayList<>();
         for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
            for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Template t : work.templates) {
                  String id = t.id().replaceAll("#.*", "").replaceAll("^.*:", "").replaceAll("_(cold|hot|normal)$", "");
                  if (seen.add(id + " " + t.x() + " " + t.z())) {
                     templates.merge(id.startsWith("inn_") ? "inn" : id, 1, Integer::sum);
                  }
               }

               for (ChunkWork.Block b : work.blocks) {
                  double across = Math.abs(-Math.sin(a) * (b.x() + 0.5) + Math.cos(a) * (b.z() + 0.5));
                  double along = Math.cos(a) * (b.x() + 0.5) + Math.sin(a) * (b.z() + 0.5);
                  if (across < edge - 0.5 && along > 0.0 && along < 1600.0 && b.y() > 64) {
                     onRoad.add(new int[]{b.x(), b.y(), b.z()});
                  }
               }
            }
         }

         System.out.println("WAYSTATION slant " + deg + " " + s + " templates " + templates);
         assertEquals(1, templates.getOrDefault("inn", 0), deg + " degrees, the inn: " + templates);
         assertEquals(1, templates.getOrDefault("stable_village", 0), deg + " degrees, the stable: " + templates);
         assertEquals(1, templates.getOrDefault("well", 0), deg + " degrees, the well: " + templates);
         assertTrue(onRoad.isEmpty(), deg + " degrees, nothing over the road: " + onRoad.size() + (onRoad.isEmpty() ? "" : " " + java.util.Arrays.toString(onRoad.get(0))));
      }
   }

   @Test
   void onlyTheLotsThatFit() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      Waystations.Site s = Waystations.of(List.of(royal), RoadMergeTest.FLAT, box -> true).get(0);
      assertEquals(Waystations.ALL, Waystations.keep(s, RoadMergeTest.FLAT, box -> true), "all fit on open land");
      // (A town's ground over one side of the frame (u over 8; a house lot's middle is 11 off the lane): that side's houses and fields left out.)
      long keep = Waystations.keep(s, RoadMergeTest.FLAT, b -> s.frame((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)[0] < 8.0);
      assertTrue(keep != -1L, "enough left");
      Map<String, Integer> kinds = new TreeMap<>();
      for (CityPlan.Plot p : Waystations.plan(s, keep).plots()) {
         kinds.merge(p.landmark() != null ? p.landmark() : p.use(), 1, Integer::sum);
      }

      assertEquals(1, kinds.get("inn"), "the inn always: " + kinds);
      assertEquals(1, kinds.get("stable"), "the stable always: " + kinds);
      assertEquals(2, kinds.get("house"), "one side's houses: " + kinds);
      assertEquals(4, kinds.get("field"), "the fields clear of it: " + kinds);
      // (Only the nearest houses: the lane ends past them.)
      long near = Waystations.CORE | 1L << 1 | 1L << 5;
      List<double[]> lane = Waystations.plan(s, near).streets().get(0);
      double end = s.frame(lane.get(1)[0], lane.get(1)[1])[1];
      assertTrue(end < Waystations.LANE_END - 20.0 && Math.abs(end - Waystations.laneEnd(near)) < 1e-6, "the lane shortened: " + end);
      assertEquals(4, Waystations.plan(s, near).plots().size(), "inn, stable, two houses: " + Waystations.plan(s, near).plots().size());
      // (Too few left: none built.)
      assertEquals(-1L, Waystations.keep(s, RoadMergeTest.FLAT, b -> s.frame((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0)[1] < 60.0), "no fields: none");
   }

   @Test
   void travellersCampsByTheRoads() {
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {2400, 0}});
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 600}, {3400, 600}});
      List<RoadLine> roads = List.of(trade, royal);
      List<Waystations.Site> inns = Waystations.of(roads, RoadMergeTest.FLAT, box -> true);
      List<Waystations.Camp> camps = Waystations.camps(roads, RoadMergeTest.FLAT, box -> true, inns);
      assertEquals(camps, Waystations.camps(roads, RoadMergeTest.FLAT, box -> true, inns), "the same roads, the same camps");
      int onTrade = 0;
      for (Waystations.Camp c : camps) {
         int[] box = c.box();
         onTrade += box[3] < 300 ? 1 : 0;
         assertEquals(64, c.base(), "on the land: " + c);
         assertEquals(com.settlements2.core.world.Camps.CAMP_ALONG * com.settlements2.core.world.Camps.CAMP_DEEP, (box[2] - box[0] + 1) * (box[3] - box[1] + 1), "its size: " + c);
         for (Waystations.Site i : inns) {
            assertTrue(Math.hypot(i.x() - c.x(), i.z() - c.z()) >= Waystations.CAMP_OFF_INN, "off the inns: " + c);
         }

         Map<String, Integer> kinds = new TreeMap<>();
         for (int cx = Math.floorDiv(box[0], 16); cx <= Math.floorDiv(box[2], 16); cx++) {
            for (int cz = Math.floorDiv(box[1], 16); cz <= Math.floorDiv(box[3], 16); cz++) {
               for (ChunkWork.Block b : com.settlements2.core.world.Camps.travellers(c.x(), c.z(), c.way(), c.base(), cx * 16, cz * 16)) {
                  kinds.merge(b.material().name(), 1, Integer::sum);
                  assertTrue(b.x() >= box[0] && b.x() <= box[2] && b.z() >= box[1] && b.z() <= box[3], "inside its box: " + c);
                  assertTrue(b.x() >= cx * 16 && b.x() < cx * 16 + 16 && b.z() >= cz * 16 && b.z() < cz * 16 + 16, "in its chunk");
                  for (RoadLine l : roads) {
                     assertTrue(l.nearest(b.x() + 0.5, b.z() + 0.5, RoadChunk.half(l.cls) + RoadChunk.verge(l.cls) + 1.0) == null, "off the road: " + c);
                  }
               }
            }
         }

         assertEquals(1, kinds.get("FIRE_BASKET"), "a campfire: " + kinds);
         assertTrue(kinds.getOrDefault("TENT_CLOTH", 0) > 150, "three tents: " + kinds);
         assertTrue(kinds.getOrDefault("BARREL", 0) >= 5 && kinds.getOrDefault("CHEST", 0) >= 3, "a few chests and barrels: " + kinds);
         assertEquals(3, kinds.get("HAY"), "hay: " + kinds);
      }

      // (The trade road of 2400 two, about 1500 apart; none on the royal road: the user's "Fewer, ~1500".)
      assertEquals(2, onTrade, "camps on the trade road: " + camps);
      assertEquals(onTrade, camps.size(), "none on the royal road: " + camps);
      // (Saved with the world and read back the same; another atlas's or a broken array reads as none.)
      long[] saved = Waystations.encode(inns, camps, 77L);
      Waystations.Saved back = Waystations.decode(saved, 77L);
      assertEquals(inns, back.sites(), "inns read back");
      assertEquals(camps, back.camps(), "camps read back");
      assertEquals(null, Waystations.decode(saved, 78L), "another atlas");
      assertEquals(null, Waystations.decode(java.util.Arrays.copyOf(saved, saved.length - 1), 77L), "broken");
      Waystations.Camp low = new Waystations.Camp(-3000, -12, 3, -40);
      assertEquals(List.of(low), Waystations.decode(Waystations.encode(List.of(), List.of(low), 1L), 1L).camps(), "below zero");
   }
}
