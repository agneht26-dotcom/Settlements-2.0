/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.city.Site;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.building.Model;

/** Plans a city on every terrain kind for several seeds and reports failures and retry counts. */
public final class Diagnose {
   private Diagnose() {
   }

   public static void main(String[] args) {
      int patches = args.length > 0 ? Integer.parseInt(args[0]) : 24;
      int rings = args.length > 1 ? Integer.parseInt(args[1]) : 2;
      for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
         StringBuilder line = new StringBuilder(String.format("%-16s", kind));
         java.util.Map<String, Integer> fails = new java.util.TreeMap<>();
         for (long seed = 1; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900);
            Site site = Site.analyse(terrain, 0, 0, patches, Site.DENSE_UNIT);
            long t0 = System.nanoTime();
            try {
               Model m = new Model(new Model.Options().patches(patches).seed(seed * 101).flags(true, true, true).site(site).rings(rings));
               line.append(String.format(" ok(r%d,b%d,%dms)", m.attempts, m.bridges.size(), (System.nanoTime() - t0) / 1_000_000));
               m.failures.forEach((k, v) -> fails.merge(k, v, Integer::sum));
            } catch (IllegalStateException e) {
               Throwable c = e.getCause();
               line.append(" FAIL(" + (c == null ? e.getMessage() : c.getMessage()) + ")");
            }
         }

         System.out.println(line + "  " + fails);
         System.out.flush();
      }
   }
}
