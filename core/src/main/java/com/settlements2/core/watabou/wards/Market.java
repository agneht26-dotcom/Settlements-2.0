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
import java.util.ArrayList;
import java.util.List;

/** An open square with a fountain or a statue. */
public final class Market extends Ward {
   public Market(Model model, Patch patch) {
      super(model, patch);
   }

   @Override
   public WardType type() {
      return WardType.MARKET;
   }

   @Override
   public void createGeometry() {
      boolean statue = this.model.rnd.bool(0.6);
      // A statue is always offset, a fountain sometimes.
      boolean offset = statue || this.model.rnd.bool(0.3);
      Point v0 = null;
      Point v1 = null;
      if (statue || offset) {
         double length = -1.0;
         for (int k = 0; k < this.patch.shape.size(); k++) {
            Point p0 = this.patch.shape.get(k);
            Point p1 = this.patch.shape.get((k + 1) % this.patch.shape.size());
            double len = Point.distance(p0, p1);
            if (len > length) {
               length = len;
               v0 = p0;
               v1 = p1;
            }
         }
      }

      Polygon object;
      if (statue) {
         object = Polygon.rect(1.0 + this.model.rnd.nextFloat(), 1.0 + this.model.rnd.nextFloat());
         object.rotate(Math.atan2(v1.y - v0.y, v1.x - v0.x));
      } else {
         object = Polygon.circle(1.0 + this.model.rnd.nextFloat());
      }

      if (offset) {
         Point gravity = GeomUtils.interpolate(v0, v1);
         object.offset(GeomUtils.interpolate(this.patch.shape.centroid(), gravity, 0.2 + this.model.rnd.nextFloat() * 0.4));
      } else {
         object.offset(this.patch.shape.centroid());
      }

      List<Polygon> g = new ArrayList<>();
      g.add(object);
      this.geometry = g;
   }

   public static double rateLocation(Model model, Patch patch) {
      // One market never touches another.
      for (Patch p : model.inner) {
         if (p.ward instanceof Market && p.shape.borders(patch.shape)) {
            return Double.POSITIVE_INFINITY;
         }
      }

      // Not much bigger than the plaza.
      return model.plaza != null ? patch.shape.square() / model.plaza.shape.square() : patch.shape.distance(model.center);
   }

   @Override
   public String getLabel() {
      return "Market";
   }
}
