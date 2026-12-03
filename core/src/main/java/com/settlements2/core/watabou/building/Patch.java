/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.geom.Voronoi;
import com.settlements2.core.watabou.wards.Ward;
import java.util.List;

/** One cell of the city: its shape, its ward, and whether it is inside the city and inside the walls. */
public final class Patch {
   public Polygon shape;
   public Ward ward;
   public boolean withinWalls;
   public boolean withinCity;
   /** Settlements 2: water (sea, lake or a wide river) rather than land; never part of the city. */
   public boolean water;
   /** Settlements 2: how hard it is to reach from the centre (slope, river crossings); the city grows in this order. */
   public double age = Double.POSITIVE_INFINITY;
   /** Settlements 2: the innermost wall ring it is inside (0 innermost), or -1 outside every ring. */
   public int ring = -1;

   public Patch(List<Point> vertices) {
      this.shape = new Polygon(vertices);
   }

   public static Patch fromRegion(Voronoi.Region r) {
      Polygon p = new Polygon();
      for (Voronoi.Triangle tr : r.vertices) {
         p.add(tr.c);
      }

      return new Patch(p);
   }
}
