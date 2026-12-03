/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;

/** A city block: the land between streets and lanes (PLAN §7.8), each side tagged with what it faces. */
public final class Block {
   /** A side of the block and what it faces. */
   public record Side(Point a, Point b, Frontage faces) {
      public double length() {
         return Point.distance(this.a, this.b);
      }
   }

   /** Counter-clockwise. */
   public final Polygon shape;
   public final List<Side> sides;
   public final Patch patch;
   public final List<Lot> lots = new ArrayList<>();

   public Block(Polygon shape, List<Side> sides, Patch patch) {
      this.shape = shape;
      this.sides = sides;
      this.patch = patch;
   }
}
