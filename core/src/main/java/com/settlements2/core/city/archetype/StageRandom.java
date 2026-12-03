/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import com.settlements2.core.watabou.util.Rnd;

/**
 * One random sequence per planning stage, from the city's seed and the stage's name (PLAN §7): changing how one
 * stage uses its numbers leaves the others' results alone.
 */
public final class StageRandom {
   private StageRandom() {
   }

   public static long seed(long citySeed, String stage) {
      long h = citySeed * 0x9E3779B97F4A7C15L + stage.hashCode();
      // SplitMix64's finaliser.
      h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
      h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
      return h ^ h >>> 31;
   }

   public static Rnd of(long citySeed, String stage) {
      return new Rnd(seed(citySeed, stage) & 0x7fffffffL);
   }
}
