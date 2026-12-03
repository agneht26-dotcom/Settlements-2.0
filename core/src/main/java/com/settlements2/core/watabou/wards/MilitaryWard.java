/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Polygon;

/** Barracks and yards (large regular buildings, many empty squares), against the citadel or the wall. */
public final class MilitaryWard extends Ward {
   public MilitaryWard(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.MILITARY;
   }

   @Override
   public void createGeometry() {
      Polygon block = this.getCityBlock();
      this.geometry = Ward.createAlleys(
         this.model.rnd, block, Math.sqrt(block.square()) * (1.0 + this.model.rnd.nextFloat()), 0.1 + this.model.rnd.nextFloat() * 0.3, 0.3, 0.25, true
      );
   }

   public static double rateLocation(Model model, Patch patch) {
      if (model.citadel != null && model.citadel.shape.borders(patch.shape)) {
         return 0.0;
      }

      if (model.wall != null && model.wall.borders(patch)) {
         return 1.0;
      }

      return model.citadel == null && model.wall == null ? 0.0 : Double.POSITIVE_INFINITY;
   }

   @Override
   public String getLabel() {
      return "Military";
   }
}
