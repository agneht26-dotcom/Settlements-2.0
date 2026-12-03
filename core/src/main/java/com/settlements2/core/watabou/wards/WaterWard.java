/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

/** S2: a patch of sea, lake or wide river: nothing built on it (harbours and quays come later, M6). */
public final class WaterWard extends Ward {
   public WaterWard(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.WATER;
   }
}
