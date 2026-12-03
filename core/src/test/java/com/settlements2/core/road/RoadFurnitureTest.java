/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Roads step 7 (docs/ROADS.md §11.16): a royal road has the towns' lamps every 32 blocks on alternating sides, their arms
 * toward the road, and milestones every 256 on its right; a trade road milestones every 512 and no lamps; lanes and
 * tracks neither; none on a bridge or by another road; the T-20's blocks; the same roads always give the same pieces.
 */
class RoadFurnitureTest {
   @Test
   void lampsAndMilestonesAlongTheRoads() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {640, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 300}, {1100, 300}});
      // (A lane ending short of the royal road: no junction, but no lamp on it.)
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{200, -150}, {200, -9}});
      // (A bridge on the royal road from x 400 to 440: the ramps and deck flagged.)
      for (int i = 0; i < royal.size(); i++) {
         if (royal.x[i] >= 400 && royal.x[i] <= 440) {
            royal.flag[i] = royal.x[i] >= 410 && royal.x[i] <= 430 ? Profile.WATER : Profile.BRIDGE;
         }
      }

      List<RoadLine> roads = List.of(royal, trade, lane);
      List<RoadFurniture.Piece> pieces = RoadFurniture.of(roads);
      List<RoadFurniture.Piece> lamps = new ArrayList<>();
      List<RoadFurniture.Piece> miles = new ArrayList<>();
      for (RoadFurniture.Piece p : pieces) {
         if (p.kind() == RoadFurniture.Kind.LAMP) {
            lamps.add(p);
         } else if (p.kind() == RoadFurniture.Kind.MILESTONE) {
            miles.add(p);
         }

         assertTrue(p.kind() != RoadFurniture.Kind.SIGNPOST, "no junction here: " + p);
      }

      // Lamps: by the royal road about every 16 (40 places on 640, less the bridge's and the lane's), sides alternating;
      // and by the trade road (1k.19: every 16 on both).
      long onTrade = lamps.stream().filter(p -> Math.abs(p.toZ() - 300.0) < 1e-6).count();
      lamps.removeIf(p -> Math.abs(p.toZ() - 300.0) < 1e-6);
      // (And the lane's own, every 32 since 1k.18.)
      lamps.removeIf(p -> Math.abs(p.toZ()) > 1e-6);
      assertTrue(onTrade >= 55 && onTrade <= 69, "lamps by the trade road, 1100 long: " + onTrade);
      assertTrue(lamps.size() >= 30 && lamps.size() <= 40, "lamps " + lamps.size());
      int flips = 0;
      for (int k = 0; k < lamps.size(); k++) {
         RoadFurniture.Piece p = lamps.get(k);
         assertTrue(Math.abs(p.toZ()) < 1e-6, "a lamp by the royal road: " + p);
         double d = Math.abs(p.z() + 0.5);
         assertTrue(d > RoadChunk.half(RoadClass.ROYAL) + 0.4 && d < RoadChunk.half(RoadClass.ROYAL) + 2.0, "just off the paving: " + p);
         assertEquals(p.z() > 0 ? 0 : 2, p.arm(), "the arm toward the road: " + p);
         assertTrue(p.x() <= 398 || p.x() >= 442, "none by the bridge: " + p);
         assertTrue(Math.abs(p.x() + 0.5 - 200) > RoadChunk.half(RoadClass.LANE) + RoadChunk.verge(RoadClass.LANE) + 1.0 || p.z() > 0, "none on the lane: " + p);
         if (k > 0) {
            flips += Math.signum(p.z() + 0.5) != Math.signum(lamps.get(k - 1).z() + 0.5) ? 1 : 0;
            double gap = p.x() - lamps.get(k - 1).x();
            assertTrue(gap >= RoadFurniture.LAMP_SPACE && gap <= 60, "lamps apart " + gap);
         }
      }

      assertTrue(flips >= lamps.size() - 4, "alternating sides: " + flips + " of " + (lamps.size() - 1));
      // Milestones: the royal road's at 128 and 384 on its right (+x way: right is +z), the trade road's at 256 and 768.
      List<Integer> royalMiles = new ArrayList<>();
      List<Integer> tradeMiles = new ArrayList<>();
      for (RoadFurniture.Piece p : miles) {
         (Math.abs(p.toZ()) < 1e-6 ? royalMiles : tradeMiles).add(p.x());
         assertTrue(p.z() + 0.5 > p.toZ(), "on the right: " + p);
         double d = p.z() + 0.5 - p.toZ();
         assertTrue(d > RoadChunk.half(RoadClass.TRADE) + 0.4, "past the paving: " + p);
      }

      assertEquals(2, royalMiles.size(), "royal milestones " + royalMiles);
      assertTrue(Math.abs(royalMiles.get(0) - 128) <= RoadFurniture.SHIFT + 1 && Math.abs(royalMiles.get(1) - 384) <= RoadFurniture.SHIFT + 1, "" + royalMiles);
      assertEquals(2, tradeMiles.size(), "trade milestones " + tradeMiles);
      assertTrue(Math.abs(tradeMiles.get(0) - 256) <= RoadFurniture.SHIFT + 1 && Math.abs(tradeMiles.get(1) - 768) <= RoadFurniture.SHIFT + 1, "" + tradeMiles);

      // Each in its own chunk's list once.
      int found = 0;
      for (RoadFurniture.Piece p : pieces) {
         found += RoadFurniture.in(pieces, Math.floorDiv(p.x(), 16), Math.floorDiv(p.z(), 16)).contains(p) ? 1 : 0;
      }

      assertEquals(pieces.size(), found);
      assertEquals(pieces, RoadFurniture.of(roads), "the same again");
   }

   /**
    * Step 7b (R18): a lane ending on a trade road's middle gets a signpost in the corner it comes in from, clear of both
    * roads and facing the crossing, and a lamp across the road; a second lane joining 10 further on adds none; a
    * pillagers' track's junction none (its BEWARE sign is its post).
    */
   @Test
   void aJunctionGetsASignpostAndALamp() {
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {400, 0}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{200, 150}, {200, 1}});
      RoadLine next = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{210, 150}, {210, 1}});
      RoadLine track = RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{100, -150}, {100, -1}});
      List<RoadFurniture.Piece> pieces = RoadFurniture.of(List.of(trade, lane, next, track));
      List<RoadFurniture.Piece> posts = new ArrayList<>();
      List<RoadFurniture.Piece> lamps = new ArrayList<>();
      for (RoadFurniture.Piece p : pieces) {
         if (p.kind() == RoadFurniture.Kind.SIGNPOST) {
            posts.add(p);
         } else if (p.kind() == RoadFurniture.Kind.LAMP) {
            lamps.add(p);
         }
      }

      assertEquals(1, posts.size(), "one signpost: " + posts);
      RoadFurniture.Piece post = posts.get(0);
      assertTrue(post.z() > 0, "in the corner the lane comes from: " + post);
      assertTrue(Math.abs(post.x() + 0.5 - 200) <= RoadFurniture.JUNCTION_SHIFT + 1, "by the junction: " + post);
      double laneReach = RoadChunk.half(RoadClass.LANE) + RoadChunk.verge(RoadClass.LANE) + 1.5;
      assertTrue(Math.abs(post.x() + 0.5 - 200) > laneReach && Math.abs(post.x() + 0.5 - 210) > laneReach, "clear of the lanes: " + post);
      assertTrue(post.z() + 0.5 > RoadChunk.half(RoadClass.TRADE) + RoadChunk.verge(RoadClass.TRADE), "past the trade road's verge: " + post);
      assertEquals(200.0, post.toX(), 1.0, "facing the crossing");
      assertEquals(0.0, post.toZ(), 1e-6);

      // (Since 1k.19 the trade road has its own lamps every 16: the junction's lamp is left where one of them stands
      // within LAMP_NEAR, so a lamp lights the junction, its own or the road's.)
      assertTrue(lamps.stream().anyMatch(l -> Math.abs(l.x() + 0.5 - 200) <= RoadFurniture.JUNCTION_SHIFT + 1), "a lamp by the junction: " + lamps);
      for (RoadFurniture.Piece p : pieces) {
         // (The trade road's end at 0 offers its welcome board's and its town lamp's places out to about 110.)
         assertTrue(Math.abs(p.x() + 0.5 - 100) > 20 || p.kind() != RoadFurniture.Kind.SIGNPOST, "no signpost at the pillagers' junction: " + p);
      }
   }

   /**
    * Step 7c (the user's pick "Gate board"): a board at each road's end not on another road, on the right of the
    * traveller coming in, facing them, its far posts away from the road; one where two roads end together; none where a
    * lane ends on a road's middle.
    */
   @Test
   void aWelcomeBoardWhereARoadEnds() {
      RoadLine a = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {300, 0}});
      RoadLine b = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{300, 200}, {300, 0}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{150, 150}, {150, 1}});
      List<RoadFurniture.Piece> all = RoadFurniture.of(List.of(a, b, lane));
      List<RoadFurniture.Piece> boards = new ArrayList<>();
      java.util.Set<String> ends = new java.util.HashSet<>();
      for (RoadFurniture.Piece p : all) {
         // (The first place offered for each road end: the one built where its posts are off the town.)
         if (p.kind() == RoadFurniture.Kind.WELCOME && ends.add(p.toX() + "," + p.toZ())) {
            boards.add(p);
            assertTrue(RoadFurniture.chosen(all, p, q -> true), "the first place is chosen when all are free");
         }
      }

      // Further places offered along the road, the first free one chosen (here: the town covers the first's posts).
      RoadFurniture.Piece first = boards.get(0);
      RoadFurniture.Piece second = null;
      for (RoadFurniture.Piece p : all) {
         if (second == null && p.kind() == RoadFurniture.Kind.WELCOME && p.toX() == first.toX() && p.toZ() == first.toZ() && !p.equals(first)) {
            second = p;
         }
      }

      assertTrue(second != null, "a further place offered");
      final RoadFurniture.Piece taken = first;
      assertTrue(RoadFurniture.chosen(all, second, q -> !q.equals(taken)) && !RoadFurniture.chosen(all, first, q -> !q.equals(taken)), "the next one chosen");
      assertEquals(4, boards.size(), "a board at 0,0, at 300,0 (one for both roads), at 300,200 and the lane's far end: " + boards);
      RoadFurniture.Piece east = null;
      for (RoadFurniture.Piece p : boards) {
         assertTrue(Math.hypot(p.toX() - 150, p.toZ() - 1) > 1.0, "none at the lane's junction: " + p);
         if (Math.hypot(p.toX() - 300, p.toZ()) < 1e-6) {
            east = p;
         }

         // Its posts past the verge of its road, clear of it.
         for (int k = 0; k <= RoadFurniture.BOARD; k++) {
            int x = p.x() + RoadFurniture.WAYS[p.span()][0] * k;
            int z = p.z() + RoadFurniture.WAYS[p.span()][1] * k;
            for (RoadLine l : List.of(a, b, lane)) {
               assertTrue(l.nearest(x + 0.5, z + 0.5, RoadChunk.half(l.cls) + RoadChunk.verge(l.cls) + 0.4) == null, "post " + k + " clear of the roads: " + p);
            }
         }
      }

      // Coming in east along the first road to 300, 0: on the right (south, +z), facing back west, its posts on southward.
      assertTrue(east != null, "a board at 300, 0");
      assertTrue(east.z() > 0 && Math.abs(east.x() + 0.5 - (300 - RoadFurniture.WELCOME_IN)) <= RoadFurniture.SHIFT + 1 || east.x() > 300,
         "beside the road coming in: " + east);
      assertEquals(east.x() > 300 ? 2 : 3, east.arm(), "facing the traveller: " + east);
      assertEquals(RoadFurniture.of(List.of(a, b, lane)), RoadFurniture.of(List.of(a, b, lane)), "the same again");
   }

   /**
    * The 36th list's 1h.40 (the rest of R5): a lamp at each end of a bridge of a lane and a track, on the right of the
    * traveller going onto it, past the ramp's foot (none on a pillagers' track); a lamp across the road from each welcome
    * board, offered as the board is; a lamp each side of a town's gate road past the gate's kept way; a lamp each side
    * of a roadside inn's lane, clear of the lane; one by a travellers' camp, on its side, outside it.
    */
   @Test
   void lampsByBridgesTownsGatesInnsAndCamps() {
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{0, 0}, {300, 0}});
      RoadLine track = RoadMergeTest.line(RoadClass.TRACK, 64.0, new double[][]{{0, 100}, {300, 100}});
      RoadLine pillager = RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{0, 200}, {300, 200}});
      for (RoadLine l : List.of(lane, track, pillager)) {
         for (int i = 0; i < l.size(); i++) {
            if (l.x[i] >= 100 && l.x[i] <= 120) {
               l.flag[i] = l.x[i] >= 105 && l.x[i] <= 115 ? Profile.WATER : Profile.BRIDGE;
            }
         }
      }

      // (A town's gate road paved as the trade road joining it: from the joining end at 600, 0 to the gate at 600, -100.)
      RoadLine made = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{600, 0}, {600, -100}});
      RoadLine gate = new RoadLine(RoadClass.TRADE, made.x, made.z, made.y, made.ground, made.flag, true);
      List<RoadLine> roads = List.of(lane, track, pillager, gate);
      List<RoadFurniture.Piece> all = RoadFurniture.of(roads);
      int[] bridgeLamps = new int[3];
      for (RoadFurniture.Piece p : all) {
         // (Lamps along the lane and the track since 1k.18, every 32; none along the pillagers' track or the gate road.)
         assertTrue(p.kind() != RoadFurniture.Kind.LAMP || Math.round(p.toZ() / 100.0) < 2 && p.toX() < 590, "no lamps along the pillagers' track or the gate road: " + p);
         if (p.kind() == RoadFurniture.Kind.BRIDGE_LAMP) {
            int row = (int)Math.round(p.toZ() / 100.0);
            assertTrue(row < 2, "none by the pillagers' bridge: " + p);
            bridgeLamps[row]++;
            // (Onto the bridge at 100 going east: on the right, +z; onto it at 120 going west: on the line's left, -z.)
            boolean before = p.x() < 110;
            assertTrue(before ? p.x() >= 90 && p.x() <= 98 : p.x() >= 122 && p.x() <= 130, "just past a ramp's foot: " + p);
            assertTrue(before == p.z() + 0.5 > p.toZ(), "on the right going onto it: " + p);
            assertTrue(Math.abs(p.z() + 0.5 - p.toZ()) < RoadChunk.half(RoadClass.LANE) + 2.0, "just off the paving: " + p);
         }

         if (p.kind() != RoadFurniture.Kind.GATE_LAMP) {
            assertTrue(Math.abs(p.x() - 600) > 10 || p.z() > -1, "nothing else on the gate road: " + p);
         }
      }

      assertEquals(2, bridgeLamps[0], "the lane's bridge, a lamp at each end");
      assertEquals(2, bridgeLamps[1], "the track's bridge, a lamp at each end");

      // The town's lamp across from the board where the lane ends at 300, 0 (coming in east: the board on the right, +z).
      RoadFurniture.Piece town = null;
      for (RoadFurniture.Piece p : all) {
         if (town == null && p.kind() == RoadFurniture.Kind.TOWN_LAMP && Math.abs(p.toX() - 300) < 1e-6 && Math.abs(p.toZ()) < 1e-6) {
            town = p;
         }
      }

      assertTrue(town != null, "a town lamp offered at the lane's end");
      assertTrue(town.z() < 0 && town.x() >= 300 - RoadFurniture.WELCOME_IN - RoadFurniture.SHIFT - 1 && town.x() < 300, "across from the board: " + town);
      assertTrue(RoadFurniture.chosen(all, town, q -> true), "the first place chosen when all are free");

      // The gate road's lamps: each side, first offered GATE_ON[0] out from the gate, past its kept way (14 off the wall).
      for (int span : new int[]{1, 3}) {
         RoadFurniture.Piece first = null;
         int places = 0;
         for (RoadFurniture.Piece p : all) {
            if (p.kind() == RoadFurniture.Kind.GATE_LAMP && p.span() == span) {
               places++;
               first = first == null ? p : first;
            }
         }

         assertEquals(RoadFurniture.GATE_ON.length, places, "places offered on side " + span);
         assertTrue(first.z() + 100 >= 14 && first.z() + 100 <= RoadFurniture.GATE_ON[0] + 4, "out from the gate: " + first);
         assertTrue(Math.abs(first.x() + 0.5 - 600) < RoadChunk.half(RoadClass.TRADE) + 2.0, "beside the gate road: " + first);
         assertTrue(RoadFurniture.chosen(all, first, q -> true), "its first place chosen when all are free");
         final RoadFurniture.Piece taken = first;
         assertTrue(!RoadFurniture.chosen(all, first, q -> !q.equals(taken)), "the next one where the town covers it");
      }

      // An inn north of a royal road (its frame's foot at the verge, x 300) and a camp south of a trade road.
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 400}, {600, 400}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 800}, {600, 800}});
      double verge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
      Waystations.Site inn = new Waystations.Site(300.0, 400.0 - verge, 1.0, 0.0, 0.0, -1.0, 1L, 0.0);
      int edge = (int)Math.ceil(800 + RoadChunk.half(RoadClass.TRADE) + RoadChunk.verge(RoadClass.TRADE)) + Waystations.CAMP_GAP;
      Waystations.Camp camp = new Waystations.Camp(300, edge, 0, 64);
      List<RoadLine> both = List.of(royal, trade);
      // (Against no other lamps first: the royal road's own every 32 may stand near and take an inn's place.)
      List<RoadFurniture.Piece> side = RoadFurniture.roadside(both, List.of(), List.of(inn), List.of(camp));
      int inns = 0;
      int camps = 0;
      for (RoadFurniture.Piece p : side) {
         if (p.kind() == RoadFurniture.Kind.INN_LAMP) {
            inns++;
            assertTrue(p.z() + 0.5 < 400 && p.z() + 0.5 > 400 - verge, "on the inn's side, off the paving: " + p);
            assertTrue(Math.abs(p.x() + 0.5 - 300) > Waystations.LANE_HALF + 1.0 && Math.abs(p.x() + 0.5 - 300) <= RoadFurniture.INN_FLANK + RoadFurniture.JUNCTION_SHIFT + 1,
               "beside the lane, clear of it: " + p);
         } else {
            assertEquals(RoadFurniture.Kind.CAMP_LAMP, p.kind());
            camps++;
            int[] box = camp.box();
            assertTrue(p.z() + 0.5 > 800 && p.z() < box[1], "on the camp's side of the road, outside it: " + p);
            assertTrue(!camp.fronts(p.x(), p.z()) && Math.abs(p.x() + 0.5 - 310.5) <= 10 + Waystations.Camp.CLEAR + 2 + RoadFurniture.JUNCTION_SHIFT + 1, "by its end, not before it (1k.32): " + p);
         }
      }

      assertEquals(2, inns, "a lamp each side of the inn's lane: " + side);
      assertEquals(1, camps, "a lamp by the camp: " + side);
      // Against the roads' own lamps: none within LAMP_NEAR of one, and the same again.
      List<RoadFurniture.Piece> own = RoadFurniture.of(both);
      for (RoadFurniture.Piece p : RoadFurniture.roadside(both, own, List.of(inn), List.of(camp))) {
         assertTrue(!RoadFurniture.lit(own, p), "not by another lamp: " + p);
      }

      assertEquals(RoadFurniture.roadside(both, own, List.of(inn), List.of(camp)), RoadFurniture.roadside(both, own, List.of(inn), List.of(camp)), "the same again");
      assertEquals(all, RoadFurniture.of(roads), "the same again");
   }

   @Test
   void theTownLampBesideTheRoad() {
      RoadFurniture.Piece p = new RoadFurniture.Piece(RoadFurniture.Kind.LAMP, 10, 5, 10.5, 0.0, 64.0, 0);
      assertEquals(64, RoadFurniture.floor(p, 63));
      assertEquals(66, RoadFurniture.floor(p, 66), "on a bank above the road");
      assertEquals(-1, RoadFurniture.floor(p, 60), "an embankment too high");
      RoadFurniture.Piece slab = new RoadFurniture.Piece(RoadFurniture.Kind.LAMP, 10, 5, 10.5, 0.0, 64.5, 0);
      assertEquals(65, RoadFurniture.floor(slab, 63), "a block more by a half step");

      List<ChunkWork.Block> b = RoadFurniture.lamp(p, 62, 64);
      assertTrue(b.contains(new ChunkWork.Block(10, 63, 5, Material.LAMP_FOOT)), "built up from the ground");
      assertTrue(b.contains(new ChunkWork.Block(10, 65, 5, Material.LAMP_FOOT)));
      assertTrue(b.contains(new ChunkWork.Block(10, 66, 5, Material.LAMP_PILLAR)) && b.contains(new ChunkWork.Block(10, 68, 5, Material.LAMP_PILLAR)));
      assertTrue(b.contains(new ChunkWork.Block(10, 69, 5, Material.LAMP_CAP)));
      assertTrue(b.contains(new ChunkWork.Block(10, 69, 4, Material.LAMP_POST)), "the arm toward the road (north)");
      assertTrue(b.contains(new ChunkWork.Block(10, 68, 4, Material.CHAIN)) && b.contains(new ChunkWork.Block(10, 67, 4, Material.LANTERN_HANGING)));
      assertEquals(10, b.size());
   }
}
