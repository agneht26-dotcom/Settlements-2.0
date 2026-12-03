/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.wards;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.GeomUtils;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;

/** A farmstead out in the fields. */
public final class Farm extends Ward {
   public Farm(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.FARM;
   }

   @Override
   public void createGeometry() {
      Polygon housing = Polygon.rect(4.0, 4.0);
      Point pos = GeomUtils.interpolate(this.model.rnd.pick(this.patch.shape), this.patch.shape.centroid(), 0.3 + this.model.rnd.nextFloat() * 0.4);
      housing.rotate(this.model.rnd.nextFloat() * Math.PI);
      housing.offset(pos);
      this.geometry = Ward.createOrthoBuilding(this.model.rnd, housing, 8.0, 0.5);
   }

   @Override
   public String getLabel() {
      return "Farm";
   }
}
