/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 0x.35 in the prebuilt castles (the user's pick: "Every stable horse but the king's and queen's wears iron horse armour,
 * saddled and named, all black; the king's and queen's gold armour"): the capital's and the city's templates hold their
 * stable horses (CastleHorses), one king's, one queen's, the rest knights'; each beside a trough, three clear over it.
 */
class StableHorsesTest {
   @Test
   void capitalAndCityStablesHoldTheirHorses() {
      for (String c : new String[]{"cold", "hot", "temperate"}) {
         this.check("capital-plan-" + c, 6);
         this.check("city-plan-" + c, 5);
      }
   }

   @Test
   void everyHorseHasAName() {
      for (int item : new int[]{ChunkWork.Thing.HORSE_KNIGHT, ChunkWork.Thing.HORSE_KING, ChunkWork.Thing.HORSE_QUEEN}) {
         for (int x = -40; x < 40; x += 7) {
            assertNotNull(StableHorses.name(item, x, x * 3));
         }
      }

      assertEquals(null, StableHorses.name(ChunkWork.Thing.HORSE, 0, 0));
   }

   private void check(String name, int least) {
      CastleTemplate t = CastleTemplate.load(name);
      List<ChunkWork.Thing> horses = t.things.stream().filter(k -> k.kind() == ChunkWork.Thing.ANIMAL && ChunkWork.Thing.horse(k.item())).toList();
      assertTrue(horses.size() >= least, name + ": " + horses.size() + " horses");
      assertEquals(1, horses.stream().filter(k -> k.item() == ChunkWork.Thing.HORSE_KING).count(), name + ": the king's");
      assertEquals(1, horses.stream().filter(k -> k.item() == ChunkWork.Thing.HORSE_QUEEN).count(), name + ": the queen's");
      for (ChunkWork.Thing k : horses) {
         for (int i = 0; i < 3; i++) {
            assertEquals(null, at(t, k.x(), k.y() + i, k.z()), name + ": over the horse at " + k.x() + "," + k.z());
         }

         boolean trough = false;
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            trough |= at(t, k.x() + d[0], k.y(), k.z() + d[1]) == Material.TROUGH;
         }

         assertTrue(trough, name + ": a trough by the horse at " + k.x() + "," + k.z());
      }
   }

   private static Material at(CastleTemplate t, int x, int y, int z) {
      int[] b = t.blocks[x * t.d + z];
      for (int j = 0; j < b.length; j += 2) {
         if (b[j] == y) {
            return t.kinds.get(b[j + 1]).material();
         }
      }

      return null;
   }
}
