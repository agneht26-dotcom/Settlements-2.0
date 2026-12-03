/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The biome read cache (the performance pass, 2026-11-25): the reader's own answers, each cell read once while it stays. */
class QuartCacheTest {
   /** A stand-in for the world: a value made from the position alone. */
   private static String world(int qx, int qy, int qz) {
      return qx + "," + qy + "," + qz;
   }

   @Test
   void answersAsTheReader() {
      QuartCache<String> cache = new QuartCache<>(10);
      Random random = new Random(1125L);
      for (int i = 0; i < 200_000; i++) {
         int qx = random.nextInt(4000) - 2000 + (i % 3 == 0 ? -7_000_000 : 0);
         int qy = random.nextInt(100) - 16;
         int qz = random.nextInt(4000) - 2000 + (i % 5 == 0 ? 7_000_000 : 0);
         assertEquals(world(qx, qy, qz), cache.get(qx, qy, qz, QuartCacheTest::world));
      }
   }

   @Test
   void readsACellOnce() {
      QuartCache<String> cache = new QuartCache<>(16);
      AtomicInteger reads = new AtomicInteger();
      for (int round = 0; round < 3; round++) {
         for (int qx = 0; qx < 50; qx++) {
            for (int qz = 0; qz < 50; qz++) {
               cache.get(qx, 18, qz, (x, y, z) -> {
                  reads.incrementAndGet();
                  return world(x, y, z);
               });
            }
         }
      }

      long[] counts = cache.counts();
      System.out.println("QuartCacheTest: 2500 cells asked 3 times, " + reads.get() + " reads");
      assertEquals(7500, counts[0]);
      assertEquals(reads.get(), counts[1]);
      assertTrue(reads.get() < 3000, "reads (a few cells share a slot): " + reads.get());
   }

   @Test
   void keysDiffer() {
      Set<Long> keys = new HashSet<>();
      for (int qx : new int[]{-7_500_000, -1, 0, 1, 7_500_000}) {
         for (int qy : new int[]{-16, -1, 0, 1, 80, 500}) {
            for (int qz : new int[]{-7_500_000, -1, 0, 1, 7_500_000}) {
               keys.add(QuartCache.key(qx, qy, qz));
            }
         }
      }

      assertEquals(5 * 6 * 5, keys.size());
      assertNotEquals(QuartCache.key(0, 1, 0), QuartCache.key(0, 0, 1));
   }

   @Test
   void manyThreads() {
      QuartCache<String> cache = new QuartCache<>(8);
      IntStream.range(0, 4).parallel().forEach(t -> {
         Random random = new Random(t);
         for (int i = 0; i < 100_000; i++) {
            int qx = random.nextInt(64);
            int qz = random.nextInt(64);
            assertEquals(world(qx, 2, qz), cache.get(qx, 2, qz, QuartCacheTest::world));
         }
      });
   }
}
