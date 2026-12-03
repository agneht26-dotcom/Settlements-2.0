/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Cutter;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Polygon;

/** Groves cut radially round a centre, with paths between them. */
public final class Park extends Ward {
   public Park(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.PARK;
   }

   @Override
   public void createGeometry() {
      Polygon block = this.getCityBlock();
      this.geometry = block.compactness() >= 0.7 ? Cutter.radial(block, null, ALLEY) : Cutter.semiRadial(block, null, ALLEY);
   }

   @Override
   public String getLabel() {
      return "Park";
   }
}
