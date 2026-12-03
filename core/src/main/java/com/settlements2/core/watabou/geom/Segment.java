/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

public final class Segment {
   public Point start;
   public Point end;

   public Segment(Point start, Point end) {
      this.start = start;
      this.end = end;
   }

   public double dx() {
      return this.end.x - this.start.x;
   }

   public double dy() {
      return this.end.y - this.start.y;
   }

   public Point vector() {
      return this.end.subtract(this.start);
   }

   public double length() {
      return Point.distance(this.start, this.end);
   }
}
