/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Style;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.41 (the user's pick "Earthy walls on earth roads"): a lane's, a track's and a pillagers' track's
 * retaining walls are dry-stone, mostly mossy cobble with some plain; a royal road's stay stone bricks, a trade road's
 * cobblestone, every road's sandstone in the hot lands.
 */
class RoadKerbTest {
   @Test
   void earthRoadsGetDryStone() {
      for (RoadClass cls : new RoadClass[]{RoadClass.LANE, RoadClass.TRACK, RoadClass.PILLAGER}) {
         int mossy = 0;
         for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 25; z++) {
               RoadChunk.Top t = RoadChunk.kerb(cls, Style.Climate.TEMPERATE, x, z);
               assertTrue(t == RoadChunk.Top.MOSSY_COBBLESTONE || t == RoadChunk.Top.COBBLESTONE, cls + ": " + t);
               mossy += t == RoadChunk.Top.MOSSY_COBBLESTONE ? 1 : 0;
               assertEquals(RoadChunk.Top.SANDSTONE, RoadChunk.kerb(cls, Style.Climate.HOT, x, z), "hot lands");
            }
         }

         assertTrue(mossy > 550 && mossy < 850, cls + ": mostly mossy cobble, " + mossy + " of 1000");
      }

      assertEquals(RoadChunk.Top.STONE_BRICKS, RoadChunk.kerb(RoadClass.ROYAL, Style.Climate.COLD, 3, 4));
      assertEquals(RoadChunk.Top.COBBLESTONE, RoadChunk.kerb(RoadClass.TRADE, Style.Climate.TEMPERATE, 3, 4));
   }
}
