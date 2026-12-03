/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.settlements2.core.watabou.util.Rnd;

/** A recipe value: one number, or [min, max] sampled per city. */
public record Range(double min, double max) {
   public static Range of(double v) {
      return new Range(v, v);
   }

   public static Range parse(JsonElement e, Range fallback) {
      if (e == null || e.isJsonNull()) {
         return fallback;
      }

      if (e.isJsonArray()) {
         JsonArray a = e.getAsJsonArray();
         return new Range(a.get(0).getAsDouble(), a.get(a.size() - 1).getAsDouble());
      }

      return of(e.getAsDouble());
   }

   public double sample(Rnd rnd) {
      return this.min + (this.max - this.min) * rnd.nextFloat();
   }

   /** An integer from min to max, both included. */
   public int sampleInt(Rnd rnd) {
      int lo = (int)Math.round(this.min);
      int hi = (int)Math.round(this.max);
      return hi <= lo ? lo : rnd.nextInt(lo, hi + 1);
   }
}
