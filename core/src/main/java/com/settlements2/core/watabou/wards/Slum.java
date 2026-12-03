/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;

public final class Slum extends CommonWard {
   public Slum(Model model, Patch patch) {
      super(model, patch, 10 + 30 * model.rnd.nextFloat() * model.rnd.nextFloat(), 0.6 + model.rnd.nextFloat() * 0.4, 0.8, 0.03);
   }

   @Override
   public WardType type() {
      return WardType.SLUM;
   }

   @Override
   public String getLabel() {
      return "Slum";
   }
}
