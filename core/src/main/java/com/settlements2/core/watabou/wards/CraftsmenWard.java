/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

public final class CraftsmenWard extends CommonWard {
   public CraftsmenWard(Model model, Patch patch) {
      super(model, patch, 10 + 80 * model.rnd.nextFloat() * model.rnd.nextFloat(), 0.5 + model.rnd.nextFloat() * 0.2, 0.6, 0.04);
   }

   @Override
   public WardType type() {
      return WardType.CRAFTSMEN;
   }

   @Override
   public String getLabel() {
      return "Craftsmen";
   }
}
