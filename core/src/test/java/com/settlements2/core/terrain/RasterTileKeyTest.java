/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The CPU planning pass's land tile lookup fix (the user's pick, 2026-11-25): RasterTerrain's tile keys, once
 * (ti << 32) ^ tj, hashed as ti ^ tj, so the tiles on a diagonal shared a bucket and lookups went through tree bins with
 * a reflection check. Now every tile keeps its own key (the same tiles, the same land) and the keys spread over the
 * buckets.
 */
class RasterTileKeyTest {
   @Test
   void keysDistinctAndSpread() {
      Set<Long> keys = new HashSet<>();
      Set<Integer> hashes = new HashSet<>();
      Set<Integer> oldHashes = new HashSet<>();
      int n = 128;
      int buckets = 1 << 15;
      int[] load = new int[buckets];
      for (int ti = -n / 2; ti < n / 2; ti++) {
         for (int tj = -n / 2; tj < n / 2; tj++) {
            long k = RasterTerrain.key(ti, tj);
            keys.add(k);
            int h = Long.hashCode(k);
            hashes.add(h);
            oldHashes.add(Long.hashCode(((long)ti << 32) ^ (tj & 0xffffffffL)));
            load[(h ^ (h >>> 16)) & (buckets - 1)]++;
         }
      }

      int most = 0;
      for (int l : load) {
         most = Math.max(most, l);
      }

      System.out.println("RasterTileKeyTest: " + n * n + " tiles, " + hashes.size() + " hashes (the old key: " + oldHashes.size() + "), at most "
         + most + " in a bucket of " + buckets);
      assertEquals(n * n, keys.size(), "one key per tile");
      assertTrue(hashes.size() > n * n * 99 / 100, "hashes: " + hashes.size());
      assertTrue(most < 8, "a bucket's tiles (8 makes a tree bin): " + most);
      // (Far out too: tiles 30 million blocks off, 256 blocks a tile.)
      assertTrue(RasterTerrain.key(117_187, -117_187) != RasterTerrain.key(-117_187, 117_187));
   }

   /** Each grid point's land comes from its own tile: at the grid points the raster gives the source's own height. */
   @Test
   void sameLand() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 1000.0);
      RasterTerrain raster = new RasterTerrain(terrain, 8.0);
      java.util.Random random = new java.util.Random(1125L);
      for (int i = 0; i < 20_000; i++) {
         double x = Math.round((random.nextDouble() - 0.5) * 1500.0) * 8.0;
         double z = Math.round((random.nextDouble() - 0.5) * 1500.0) * 8.0;
         assertEquals((float)terrain.height(x, z), raster.height(x, z), 1e-3, "at " + x + ", " + z);
      }
   }
}
