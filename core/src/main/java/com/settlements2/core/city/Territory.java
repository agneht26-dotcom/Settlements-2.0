/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import java.util.List;

/**
 * The land a settlement's plan may use (PLAN §3.2): within its reach of its site, and on its own side of every
 * neighbour whose reach overlaps it. Each keeps its core (CORE of its reach: the town, its walls and suburbs); the
 * land between two cores is shared down the middle (a point belongs to the site whose core is nearer). Neighbours'
 * fields then meet without overlapping, and a village can sit in a town's outer fields. Others are {x, z, core}.
 */
public record Territory(double x, double z, double reach, List<double[]> others) {
   /** The share of the reach a site always keeps (the atlas spaces sites so that cores never meet). */
   public static final double CORE = 0.65;

   /** A settlement with no neighbours: the circle of its reach. */
   public static Territory alone(double x, double z, double reach) {
      return new Territory(x, z, reach, List.of());
   }

   public double core() {
      return this.reach * CORE;
   }

   /**
    * 1o.2: whether the disc of radius `margin` round (px, pz) lies on this site's side of every neighbour (their reach is not
    * asked): two such discs of different sites never meet, so their centres are 2 * margin apart or more.
    */
   public boolean clearOfOthers(double px, double pz, double margin) {
      double own = Fast.hypot(px - this.x, pz - this.z) + margin - this.core();
      for (double[] o : this.others) {
         if (own > Fast.hypot(px - o[0], pz - o[1]) - margin - o[2]) {
            return false;
         }
      }

      return true;
   }

   /** Whether (px, pz), and everything within `margin` of it, belongs here. */
   public boolean owns(double px, double pz, double margin) {
      double d = Fast.hypot(px - this.x, pz - this.z) + margin;
      if (d > this.reach) {
         return false;
      }

      double own = d - this.core();
      for (double[] o : this.others) {
         if (own > Fast.hypot(px - o[0], pz - o[1]) - margin - o[2]) {
            return false;
         }
      }

      return true;
   }
}
