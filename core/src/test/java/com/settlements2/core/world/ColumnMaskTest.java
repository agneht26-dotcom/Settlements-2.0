/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The 36th list's 1h.13: the squares' columns kept off snow are marked, saved and read back exactly. */
class ColumnMaskTest {
   @Test
   void marksAreKeptAndReadBack() {
      ColumnMask mask = new ColumnMask();
      int[][] at = {{0, 0}, {15, 15}, {16, 0}, {-1, -1}, {-17, 33}, {-202846, 544179}, {1234567, -7654321}};
      for (int[] p : at) {
         assertTrue(mask.mark(p[0], p[1]), "first mark");
         assertFalse(mask.mark(p[0], p[1]), "second mark");
      }

      assertFalse(mask.has(1, 0));
      assertFalse(mask.has(-2, -1));
      assertFalse(mask.has(-202846, 544180));
      ColumnMask back = ColumnMask.decode(mask.encode());
      for (int[] p : at) {
         assertTrue(back.has(p[0], p[1]), p[0] + " " + p[1]);
         // Its neighbours are not marked.
         assertFalse(back.has(p[0] + 1, p[1] + 2), "beside " + p[0] + " " + p[1]);
      }

      assertEquals(mask.chunks(), back.chunks());
      assertEquals(0, ColumnMask.decode(new long[]{1, 2, 3}).chunks());
   }

   @Test
   void manyThreadsMarkOneChunk() throws InterruptedException {
      ColumnMask mask = new ColumnMask();
      Thread[] threads = new Thread[8];
      for (int t = 0; t < threads.length; t++) {
         int row = t;
         threads[t] = new Thread(() -> {
            for (int z = row * 2; z < row * 2 + 2; z++) {
               for (int x = 0; x < 16; x++) {
                  mask.mark(x, z);
               }
            }
         });
         threads[t].start();
      }

      for (Thread t : threads) {
         t.join();
      }

      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            assertTrue(mask.has(x, z), x + " " + z);
         }
      }
   }
}
