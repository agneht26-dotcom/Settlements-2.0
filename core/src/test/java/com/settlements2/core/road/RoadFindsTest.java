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
 * The 36th list's 1h.18 (`/s2 roads <what>`, the user's "find hubs, signs, road bridges etc."): the words it takes, and
 * on a small network the hub where a trade road meets a royal road, its signposts (named as a hub's) and the other
 * junctions', the royal road's milestones, a trade road's stone bridge and a lane's timber trestle (named by kind, length,
 * water and road), the inns and camps given; the nearest first.
 */
class RoadFindsTest {
   @Test
   void theWords() {
      assertEquals(RoadFinds.What.BRIDGE, RoadFinds.What.of("bridges"));
      assertEquals(RoadFinds.What.BRIDGE, RoadFinds.What.of("Bridge"));
      assertEquals(RoadFinds.What.INN, RoadFinds.What.of("inn"));
      assertEquals(RoadFinds.What.SIGNPOST, RoadFinds.What.of("signposts"));
      assertNull(RoadFinds.What.of("castle"));
   }

   @Test
   void findsOnASmallNetwork() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{200, 0}, {200, 300}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{700, 0}, {700, 300}});
      List<RoadLine> lines = List.of(royal, trade, lane);
      List<RoadHubs.Hub> hubs = RoadHubs.of(lines);
      List<RoadFurniture.Piece> pieces = RoadFurniture.of(lines);
      List<Waystations.Site> inns = List.of(new Waystations.Site(400, 40, 1, 0, 0, 1, 1L, 0.0));
      List<Waystations.Camp> camps = List.of(new Waystations.Camp(900, -30, 0, 64), new Waystations.Camp(100, -30, 0, 64));

      List<RoadFinds.Found> h = RoadFinds.of(RoadFinds.What.HUB, lines, hubs, pieces, inns, camps);
      System.out.println("RoadFindsTest hubs: " + h);
      assertEquals(1, h.size(), "one hub");
      assertEquals(200.0, h.get(0).x(), 1.0);
      assertEquals("hub on a royal road", h.get(0).name());

      List<RoadFinds.Found> posts = RoadFinds.of(RoadFinds.What.SIGNPOST, lines, hubs, pieces, inns, camps);
      System.out.println("RoadFindsTest signposts: " + posts);
      long atHub = posts.stream().filter(f -> f.name().equals("signpost at a hub")).count();
      assertEquals(3, atHub, "the hub's three: " + posts);
      assertTrue(posts.stream().anyMatch(f -> f.name().equals("signpost at a junction") && Math.abs(f.x() - 700.0) < 20.0), "the lane's junction: " + posts);

      List<RoadFinds.Found> miles = RoadFinds.of(RoadFinds.What.MILESTONE, lines, hubs, pieces, inns, camps);
      System.out.println("RoadFindsTest milestones: " + miles);
      assertTrue(miles.size() >= 2, "milestones along the royal road: " + miles);

      // Bridges: a trade road's over a brook 3 wide (stone), a lane's (timber, 1h.19).
      RoadLine stone = RoadBridgeTest.road(66.0, x -> x >= 200.0 && x < 203.0, 400, RoadClass.TRADE);
      RoadLine timber = RoadBridgeTest.road(66.0, x -> x >= 200.0 && x < 203.0, 400, RoadClass.LANE);
      List<RoadFinds.Found> b = RoadFinds.of(RoadFinds.What.BRIDGE, List.of(stone, timber), List.of(), List.of(), List.of(), List.of());
      System.out.println("RoadFindsTest bridges: " + b);
      assertEquals(2, b.size(), "a bridge each: " + b);
      assertTrue(b.get(0).name().startsWith("stone bridge, ") && b.get(0).name().endsWith(", over water 3 wide, on a trade road"), b.get(0).name());
      assertTrue(b.get(1).name().startsWith("timber trestle, ") && b.get(1).name().endsWith(", on a lane"), b.get(1).name());
      assertEquals(201.0, b.get(0).x(), 15.0, "at the bridge's middle");

      List<RoadFinds.Found> i = RoadFinds.of(RoadFinds.What.INN, lines, hubs, pieces, inns, camps);
      assertEquals(List.of(new RoadFinds.Found(RoadFinds.What.INN, "roadside inn", 400, 40)), i);
      List<RoadFinds.Found> c = RoadFinds.nearest(RoadFinds.of(RoadFinds.What.CAMP, lines, hubs, pieces, inns, camps), 0.0, 0.0, 5);
      assertEquals(2, c.size());
      assertEquals(100.5, c.get(0).x(), 1e-9, "the nearest first: " + c);
      assertEquals(1, RoadFinds.nearest(c, 0.0, 0.0, 1).size());
   }
}
