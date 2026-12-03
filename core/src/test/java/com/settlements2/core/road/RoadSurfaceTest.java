/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Style;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The roads' surfaces by class (LIST-38 1j.5, the user, 2026-11-14: "dont use gravel in roads"). */
class RoadSurfaceTest {
   @Test
   void noGravelInAnyClass() {
      for (Style.Climate climate : Style.Climate.values()) {
         for (RoadClass cls : RoadClass.values()) {
            Set<RoadChunk.Top> seen = EnumSet.noneOf(RoadChunk.Top.class);
            for (int x = 0; x < 120; x++) {
               for (int z = 0; z < 120; z++) {
                  for (double wear : new double[] {0.0, 1.0}) {
                     seen.add(RoadChunk.paving(cls, climate, wear, x, z, false));
                     seen.add(RoadChunk.paving(cls, climate, wear, x, z, true));
                     seen.add(RoadChunk.rut(1.0, x, z, climate, wear));
                  }

                  seen.add(RoadChunk.rough(x, z, climate));
                  seen.add(RoadChunk.verge(climate, x, z));
                  seen.add(RoadChunk.worn(x, z));
                  seen.add(RoadChunk.kerb(cls, climate, x, z));
               }
            }

            assertFalse(seen.contains(RoadChunk.Top.GRAVEL), cls + " " + climate + " has gravel: " + seen);
         }
      }
   }

   @Test
   void stoneBricksOnRoyalAndTradeEarthOnLanes() {
      Set<RoadChunk.Top> trade = EnumSet.noneOf(RoadChunk.Top.class);
      Set<RoadChunk.Top> royal = EnumSet.noneOf(RoadChunk.Top.class);
      Set<RoadChunk.Top> lane = EnumSet.noneOf(RoadChunk.Top.class);
      for (int x = 0; x < 120; x++) {
         for (int z = 0; z < 120; z++) {
            trade.add(RoadChunk.paving(RoadClass.TRADE, Style.Climate.TEMPERATE, 0.5, x, z, false));
            // (1k.13: the royal road's rim is cobblestone now; its edge rows are mossy stone bricks with some plain ones.)
            royal.add(RoadChunk.paving(RoadClass.ROYAL, Style.Climate.TEMPERATE, 0.5, x, z, RoadChunk.BAND_EDGE));
            lane.add(RoadChunk.paving(RoadClass.LANE, Style.Climate.TEMPERATE, 0.5, x, z, false));
            lane.add(RoadChunk.paving(RoadClass.LANE, Style.Climate.TEMPERATE, 0.5, x, z, true));
         }
      }

      assertTrue(trade.contains(RoadChunk.Top.STONE_BRICKS), "trade takes stone bricks: " + trade);
      assertTrue(royal.contains(RoadChunk.Top.STONE_BRICKS), "royal rim takes stone bricks: " + royal);
      assertTrue(lane.equals(EnumSet.of(RoadChunk.Top.DIRT_PATH, RoadChunk.Top.COARSE_DIRT)), "lanes are earth: " + lane);
   }

   /** The 39th list's 1k.12 (the user, 2026-11-14): "there shouldnt be any coarse dirt for royal and trade roads". */
   @Test
   void noCoarseDirtOnRoyalAndTrade() {
      for (Style.Climate climate : Style.Climate.values()) {
         for (RoadClass cls : new RoadClass[] {RoadClass.ROYAL, RoadClass.TRADE}) {
            Set<RoadChunk.Top> seen = EnumSet.noneOf(RoadChunk.Top.class);
            for (int x = 0; x < 120; x++) {
               for (int z = 0; z < 120; z++) {
                  for (double wear : new double[] {0.0, 0.5, 1.0}) {
                     seen.add(RoadChunk.paving(cls, climate, wear, x, z, false));
                     seen.add(RoadChunk.paving(cls, climate, wear, x, z, true));
                  }

                  seen.add(RoadChunk.verge(climate, x, z));
                  seen.add(RoadChunk.worn(cls, x, z));
                  seen.add(RoadChunk.kerb(cls, climate, x, z));
               }
            }

            assertFalse(seen.contains(RoadChunk.Top.COARSE_DIRT), cls + " " + climate + " has coarse dirt: " + seen);
         }
      }

      assertTrue(RoadChunk.worn(RoadClass.LANE, 3, 4) == RoadChunk.worn(3, 4), "lanes' worn ground unchanged");
   }
}
