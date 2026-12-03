/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.19 and 1k.31 (the user 2026-11-14: "lamp posts for royal and trade roads every 16 blocks
 * alternating on sides"; "lamp posts too close to eachother, this happens within settlements and near road hubs too",
 * their answer: none within 8 blocks of another, none within 16 of a hub, whose signpost has its lamps).
 */
class LampSpacingTest {
   @Test
   void lampsEvery16OnRoyalAndTradeRoadsApartAndOffHubs() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{200, 0}, {200, 600}});
      RoadLine lone = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 1000}, {1200, 1000}});
      List<RoadLine> lines = List.of(royal, trade, lone);
      List<RoadFurniture.Piece> all = RoadFurniture.of(lines, RoadOptions.DEFAULT);
      List<RoadHubs.Hub> hubs = RoadHubs.of(lines, RoadOptions.DEFAULT);
      Set<RoadFurniture.Piece> own = new HashSet<>();
      for (RoadHubs.Hub h : hubs) {
         own.addAll(RoadHubs.pieces(lines, h));
      }

      int onLone = 0, close = 0, byHub = 0;
      List<RoadFurniture.Piece> lamps = all.stream().filter(p -> p.kind().lamp() && !p.kind().offered()).toList();
      for (int i = 0; i < lamps.size(); i++) {
         RoadFurniture.Piece p = lamps.get(i);
         onLone += p.kind() == RoadFurniture.Kind.LAMP && Math.abs(p.z() - 1000) < 8 ? 1 : 0;
         for (int j = i + 1; j < lamps.size(); j++) {
            close += Math.hypot(p.x() - lamps.get(j).x(), p.z() - lamps.get(j).z()) < RoadFurniture.LAMP_SPACE ? 1 : 0;
         }

         if (!own.contains(p) && RoadHubs.at(hubs, p.x(), p.z(), RoadFurniture.HUB_DARK - 1.0) != null) {
            byHub++;
         }
      }

      System.out.println("LampSpacingTest: " + lamps.size() + " lamps, " + onLone + " along the lone trade road (1200 long), " + hubs.size() + " hubs, "
         + close + " pairs nearer than " + RoadFurniture.LAMP_SPACE + ", " + byHub + " within " + RoadFurniture.HUB_DARK + " of a hub");
      assertTrue(!hubs.isEmpty(), "a hub where the royal and the trade road meet");
      // (1200 blocks at 16 apart: about 75, a few left where they find no clear place.)
      assertTrue(onLone >= 60 && onLone <= 76, "a trade road's lamps every 16 blocks: " + onLone);
      assertTrue(close == 0, close + " lamp pairs nearer than 8 blocks");
      assertTrue(byHub == 0, byHub + " lamps within 16 blocks of a hub not its own");
   }
}
