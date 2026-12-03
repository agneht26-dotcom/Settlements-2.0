/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Columns of the world marked one by one, kept a chunk at a time (256 bits, four longs, keyed by the chunk), safe to mark
 * from several building threads at once. Written as one long array, five longs a chunk (its key, then its bits), so a
 * world can save it. Used to keep snow off the paved squares (the 36th list's 1h.13).
 */
public final class ColumnMask {
   private final Map<Long, long[]> chunks = new ConcurrentHashMap<>();

   static long key(int cx, int cz) {
      return (long)cx << 32 ^ cz & 0xffffffffL;
   }

   private static int bit(int x, int z) {
      return (z & 15) << 4 | x & 15;
   }

   /** Marks the column at x, z; true when it was not marked before. */
   public boolean mark(int x, int z) {
      int i = bit(x, z);
      long b = 1L << (i & 63);
      boolean[] fresh = new boolean[1];
      this.chunks.compute(key(x >> 4, z >> 4), (k, v) -> {
         long[] m = v == null ? new long[4] : v;
         fresh[0] = (m[i >> 6] & b) == 0L;
         m[i >> 6] |= b;
         return m;
      });
      return fresh[0];
   }

   /** Whether the column at x, z is marked. */
   public boolean has(int x, int z) {
      long[] m = this.chunks.get(key(x >> 4, z >> 4));
      if (m == null) {
         return false;
      }

      int i = bit(x, z);
      return (m[i >> 6] & 1L << (i & 63)) != 0L;
   }

   /** How many chunks hold a marked column. */
   public int chunks() {
      return this.chunks.size();
   }

   /** The marks as one array, five longs a chunk: its key, then its four words of bits. */
   public long[] encode() {
      long[] out = new long[this.chunks.size() * 5];
      int n = 0;
      for (Map.Entry<Long, long[]> e : this.chunks.entrySet()) {
         if (n + 5 > out.length) {
            break;
         }

         out[n++] = e.getKey();
         // (A word read while another thread marks it holds the old marks or the new: marks are only ever added.)
         System.arraycopy(e.getValue(), 0, out, n, 4);
         n += 4;
      }

      return n == out.length ? out : java.util.Arrays.copyOf(out, n);
   }

   /** The marks written by encode (an empty mask from an empty or broken array). */
   public static ColumnMask decode(long[] data) {
      ColumnMask mask = new ColumnMask();
      if (data == null) {
         return mask;
      }

      for (int n = 0; n + 5 <= data.length; n += 5) {
         mask.chunks.put(data[n], new long[]{data[n + 1], data[n + 2], data[n + 3], data[n + 4]});
      }

      return mask;
   }
}
