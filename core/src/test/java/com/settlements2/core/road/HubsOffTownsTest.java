/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.37 (the user's list of 2026-11-19 morning: "road hubs are failing to generate near settlements, so make it so that
 * junctions wont generate near settlements, if it did, dont try to generate a hub there, just merge the roads"): over a
 * planned 4096 world's roads, no hub within RoadHubs.TOWN_GAP of a settlement's land; the others kept.
 */
class HubsOffTownsTest {
   @Test
   void noHubNearASettlement() {
      RoadPlanTest.Result r = RoadPlanTest.plan(7L, 4096.0, 14);
      List<RoadLine> lines = new ArrayList<>();
      for (RoadPlan.Trunk t : r.plan().trunks) {
         if (t != null && t.line != null) {
            lines.add(t.line);
         }
      }

      java.util.function.Predicate<RoadHubs.Hub> off = h -> {
         int[] b = h.plaza();
         return r.atlas().nearLand(new double[]{b[0], b[1], b[2] + 1, b[3] + 1}, RoadHubs.TOWN_GAP);
      };
      List<RoadHubs.Hub> all = RoadHubs.of(lines, RoadOptions.DEFAULT, h -> false);
      List<RoadHubs.Hub> kept = RoadHubs.of(lines, RoadOptions.DEFAULT, off);
      long near = all.stream().filter(off).count();
      System.out.println("HubsOffTownsTest: hubs " + all.size() + " before, " + near + " of them near a settlement; kept " + kept.size());
      for (RoadHubs.Hub h : kept) {
         assertTrue(!off.test(h), "a hub near a settlement: " + h);
      }

      assertTrue(kept.size() >= all.size() - near, "the hubs away from the settlements kept: " + kept.size() + " of " + (all.size() - near));
   }

   /** By hand: a trade road joining a royal road's middle makes a hub, none with a settlement's land by it. */
   @Test
   void aJunctionByATownHasNoHub() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {1200, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{200, 0}, {200, 1300}});
      List<RoadLine> lines = List.of(royal, trade);
      assertEquals(1, RoadHubs.of(lines, RoadOptions.DEFAULT, h -> false).size(), "a hub at the junction");
      // (A town whose land, 150 round 260 0, reaches within TOWN_GAP of the plaza.)
      java.util.function.Predicate<RoadHubs.Hub> town = h -> {
         int[] b = h.plaza();
         double dx = Math.max(0.0, Math.max(b[0] - 260.0, 260.0 - (b[2] + 1)));
         double dz = Math.max(0.0, Math.max(b[1], -(b[3] + 1)));
         return Math.hypot(dx, dz) < 150.0 + RoadHubs.TOWN_GAP;
      };
      assertTrue(RoadHubs.of(lines, RoadOptions.DEFAULT, town).isEmpty(), "no hub by the town");
   }
}
