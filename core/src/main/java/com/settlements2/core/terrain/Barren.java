/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/** The switch for barren ground (TerrainSource.barren, LIST-41 1o.14): on, per thread; a test turns it off to compare. */
public final class Barren {
   /** Whether barren ground is kept clear (per thread, so tests may switch it). */
   public static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);

   private Barren() {
   }
}
