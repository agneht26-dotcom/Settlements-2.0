/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/**
 * What the world says at a quart position (a 4 x 4 x 4 block cell, where Minecraft keeps one biome), kept for asking
 * again (the performance pass, the user's pick of 2026-11-25, "Biome read cache"; docs/perf/profiles-2026-11-25.md): the
 * land reader's biome reads took a few tens of microseconds each on Free TerraForged, and the atlas asks two questions
 * of the same cell at each of its points (forest and swamp, ocean and frozen ocean). A fixed number of slots, each the
 * last cell read whose key falls there: the answers are the reader's own, read once until another cell takes the slot.
 * Safe on any number of threads (a slot's entry is one object whose fields are final).
 */
public final class QuartCache<T> {
   /** Reads the world at a quart position. */
   public interface Read<T> {
      T at(int qx, int qy, int qz);
   }

   private record Entry<T>(long key, T value) {
   }

   private final Entry<T>[] slots;
   private final int shift;
   private final java.util.concurrent.atomic.LongAdder asked = new java.util.concurrent.atomic.LongAdder();
   private final java.util.concurrent.atomic.LongAdder read = new java.util.concurrent.atomic.LongAdder();

   /** A cache of 2^bits slots. */
   @SuppressWarnings("unchecked")
   public QuartCache(int bits) {
      this.slots = (Entry<T>[])new Entry<?>[1 << bits];
      this.shift = 64 - bits;
   }

   /** The value at qx, qy, qz: kept, or read now (and kept). */
   public T get(int qx, int qy, int qz, Read<T> reader) {
      this.asked.increment();
      long key = key(qx, qy, qz);
      int slot = (int)((key * 0x9E3779B97F4A7C15L) >>> this.shift);
      Entry<T> e = this.slots[slot];
      if (e != null && e.key() == key) {
         return e.value();
      }

      this.read.increment();
      T value = reader.at(qx, qy, qz);
      this.slots[slot] = new Entry<>(key, value);
      return value;
   }

   /** {asked, read from the world} so far. */
   public long[] counts() {
      return new long[]{this.asked.sum(), this.read.sum()};
   }

   /** One number per quart position: 26 bits each of x and z (+-33 million quarts), 12 of y. */
   static long key(int qx, int qy, int qz) {
      return ((long)qx & 0x3FFFFFFL) << 38 | ((long)qz & 0x3FFFFFFL) << 12 | (qy & 0xFFFL);
   }
}
