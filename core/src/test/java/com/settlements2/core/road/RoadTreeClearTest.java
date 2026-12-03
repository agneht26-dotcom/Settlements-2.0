/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.1 (the user, 2026-11-14: "clear trees 2 blocks around for trade and 4 blocks around for royal
 * roads"): a straight royal and a straight trade road; a tree whose leaves would reach within 4 (2) blocks past the
 * royal (trade) road's verge is kept off, one further out stands; lanes as before.
 */
class RoadTreeClearTest {
   @Test
   void treesClearOfRoyalAndTradeRoads() {
      for (RoadClass cls : new RoadClass[] {RoadClass.ROYAL, RoadClass.TRADE}) {
         int n = 201;
         double[] x = new double[n], z = new double[n], y = new double[n], ground = new double[n];
         for (int i = 0; i < n; i++) {
            x[i] = i;
            y[i] = 64.0;
            ground[i] = 64.0;
         }

         RoadLine line = new RoadLine(cls, x, z, y, ground, new byte[n]);
         double edge = RoadChunk.half(cls) + RoadChunk.verge(cls);
         double clear = cls == RoadClass.ROYAL ? 4.0 : 2.0;
         // (A trunk whose leaves, CANOPY round it, reach into the cleared band: kept off.)
         double inside = edge + clear + RoadChunk.CANOPY - 0.5;
         double outside = edge + clear + RoadChunk.CANOPY + 0.5;
         assertTrue(RoadChunk.keeps(List.of(line), 100.0, inside, true), cls + ": a tree at " + inside + " kept off");
         assertFalse(RoadChunk.keeps(List.of(line), 100.0, outside, true), cls + ": a tree at " + outside + " stands");
         // (Plants only off the paving and the verge, as before.)
         assertFalse(RoadChunk.keeps(List.of(line), 100.0, edge + 2.0, false), cls + ": a plant past the verge stands");
      }

      assertTrue(RoadChunk.treeless(RoadClass.LANE) == RoadChunk.half(RoadClass.LANE) + RoadChunk.verge(RoadClass.LANE) + 2.0, "lanes as before");
   }
}
