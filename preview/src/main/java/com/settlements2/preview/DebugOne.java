/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.city.Site;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.building.Model;

/** One city with diagnostics on: java DebugOne KIND seed patches rings. */
public final class DebugOne {
   private DebugOne() {
   }

   public static void main(String[] args) {
      Model.DEBUG = true;
      SyntheticTerrain.Kind kind = SyntheticTerrain.Kind.valueOf(args[0]);
      long seed = Long.parseLong(args[1]);
      int patches = Integer.parseInt(args[2]);
      int rings = Integer.parseInt(args[3]);
      Site site = Site.analyse(new SyntheticTerrain(kind, seed, 900), 0, 0, patches, Site.DENSE_UNIT);
      Model m = new Model(new Model.Options().patches(patches).seed(seed * 101).flags(true, true, true).site(site).rings(rings));
      System.out.println("ok after " + m.attempts + " " + m.failures);
      System.out.println("patches=" + m.patches.size() + " inner=" + m.inner.size() + " border=" + m.border.shape.size() + "/" + m.border.gates.size()
         + " rivers=" + m.riverVertices.size());
      for (var r : m.rings) {
         System.out.println("ring shape=" + r.shape.size() + " gates=" + r.gates.size() + " towers=" + r.towers.size());
      }
   }
}
