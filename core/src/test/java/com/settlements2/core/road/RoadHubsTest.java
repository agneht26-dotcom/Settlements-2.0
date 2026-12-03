/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.15 (the user's picks "plaza, sign posts, lamps, well but only on royal and trade roads" and
 * TongDaWay's roofed open pavilion on the middle of the junction): a hub where a trade road joins a royal road's middle,
 * centred on the junction at the road's height; none where a lane joins, by a bridge, near a town's end of a road, on a
 * steep junction or within APART of another; a signpost at each road's mouth onto the plaza, a lamp at each corner, and
 * no other piece (a junction's signpost and lamp, a royal road's lamps) on it; the same roads give the same hubs.
 */
class RoadHubsTest {
   @Test
   void hubsWhereRoyalAndTradeRoadsMeet() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      // (A trade road joining at x 200: a hub. Another at x 250, within APART of it: none.)
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{200, 0}, {200, 300}});
      RoadLine near = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{250, 0}, {250, -300}});
      // (A lane joining at x 500: none.)
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{500, 0}, {500, 300}});
      // (A trade road joining at x 700 by a bridge on the royal road: none.)
      RoadLine bridged = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{700, 0}, {700, 300}});
      for (int i = 0; i < royal.size(); i++) {
         if (royal.x[i] >= 702 && royal.x[i] <= 712) {
            royal.flag[i] = Profile.BRIDGE;
         }
      }

      // (A trade road joining at x 900 whose other road ends 30 blocks off in the open, a town's end: none.)
      RoadLine townEnd = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{900, 0}, {900, 300}});
      RoadLine stub = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{930, 300}, {930, 20}});
      // (A trade road joining at x 1100 climbing away steeply on the plaza: none.)
      RoadLine steep = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{1100, 0}, {1100, 300}});
      for (int i = 0; i < steep.size(); i++) {
         steep.y[i] = 64.0 + Math.min(20.0, i * 0.5);
      }

      List<RoadLine> lines = List.of(royal, trade, near, lane, bridged, townEnd, stub, steep);
      List<RoadHubs.Hub> hubs = RoadHubs.of(lines);
      assertEquals(hubs, RoadHubs.of(lines), "the same again");
      assertEquals(1, hubs.size(), "one hub: " + hubs);
      RoadHubs.Hub h = hubs.get(0);
      assertEquals(200.0, h.midX(), 1.0, "on the junction: " + h);
      assertEquals(0.0, h.midZ(), 1.0, "on the junction: " + h);
      assertEquals(64, h.y(), "at the road's height");
      assertEquals(RoadClass.ROYAL, h.cls(), "paved as the road met");

      // Its pieces: a signpost at each of the three mouths (the royal road's two, the trade road's), off the roads and
      // the pavilion; a lamp at each corner (none on a road).
      List<RoadFurniture.Piece> mine = RoadHubs.pieces(lines, h);
      long posts = mine.stream().filter(p -> p.kind() == RoadFurniture.Kind.SIGNPOST).count();
      long lamps = mine.stream().filter(p -> p.kind() == RoadFurniture.Kind.LAMP).count();
      assertEquals(3, posts, "a signpost at each mouth: " + mine);
      assertEquals(4, lamps, "a lamp at each corner: " + mine);
      for (RoadFurniture.Piece p : mine) {
         assertTrue(h.on(p.x(), p.z(), 0.0), "on the plaza: " + p);
         assertTrue(!RoadHubs.under(h, p.x(), p.z()), "not under the pavilion: " + p);
         for (RoadLine l : lines) {
            assertNull(l.nearest(p.x() + 0.5, p.z() + 0.5, RoadChunk.half(l.cls)), "off the roads' paving: " + p);
         }
      }

      // Every lamp, milestone and junction signpost: the hub's own on the plaza and none else; the junction's signpost
      // and lamp not built off it either; the other junctions keep theirs.
      List<RoadFurniture.Piece> all = RoadFurniture.of(lines);
      for (RoadFurniture.Piece p : all) {
         if (h.on(p.x(), p.z(), 1.0)) {
            assertTrue(mine.contains(p), "only the hub's own on its plaza: " + p);
         }
      }

      assertTrue(all.containsAll(mine), "the hub's pieces with the rest");
      long junctionPosts = all.stream().filter(p -> p.kind() == RoadFurniture.Kind.SIGNPOST && !mine.contains(p)
         && Math.abs(p.toX() - 200.0) < RoadFurniture.JUNCTION_SHIFT + 2 && Math.abs(p.toZ()) < 8.0).count();
      assertEquals(0, junctionPosts, "no junction signpost of its own by the hub");
      assertTrue(all.stream().anyMatch(p -> p.kind() == RoadFurniture.Kind.SIGNPOST && Math.abs(p.toX() - 500.0) < 20.0),
         "the lane's junction keeps its signpost");
   }

   /** A crossroads (two trade roads joining a royal road from both sides at one place): one hub, four mouths. */
   @Test
   void crossroads() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 70.0, new double[][]{{-300, 0}, {300, 0}});
      RoadLine north = RoadMergeTest.line(RoadClass.TRADE, 70.0, new double[][]{{0, 0}, {0, -300}});
      RoadLine south = RoadMergeTest.line(RoadClass.TRADE, 70.0, new double[][]{{0, 0}, {40, 300}});
      List<RoadLine> lines = List.of(royal, north, south);
      List<RoadHubs.Hub> hubs = RoadHubs.of(lines);
      assertEquals(1, hubs.size(), "one hub: " + hubs);
      RoadHubs.Hub h = hubs.get(0);
      assertEquals(70, h.y());
      List<RoadFurniture.Piece> mine = RoadHubs.pieces(lines, h);
      assertEquals(4, mine.stream().filter(p -> p.kind() == RoadFurniture.Kind.SIGNPOST).count(), "four mouths: " + mine);
      assertNull(RoadHubs.at(hubs, 0.0, 40.0, 1.0), "the plaza's reach");
   }
}
