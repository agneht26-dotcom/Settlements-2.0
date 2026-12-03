/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.watabou.wards.WardType;

/**
 * How a kind of ward is cut into lots (PLAN §7.7 table, blocks converted to model units of 2.75): the frontage and
 * depth of its lots and buildings, how big its blocks may grow before a lane cuts them, how many lots stay empty,
 * how many storeys, and whether its houses stand in a row or apart.
 */
public record WardProfile(double frontMin, double frontMax, double lotDepthMin, double lotDepthMax, double houseDepthMin, double houseDepthMax,
   double maxBlock, double empty, int storeysMin, int storeysMax, boolean detached, boolean recursive) {

   private static final double U = 2.75;

   private static WardProfile blocks(double frontMin, double frontMax, double lotMin, double lotMax, double houseMin, double houseMax, double maxBlockSide,
      double empty, int sMin, int sMax, boolean detached, boolean recursive) {
      return new WardProfile(frontMin / U, frontMax / U, lotMin / U, lotMax / U, houseMin / U, houseMax / U, maxBlockSide * maxBlockSide / (U * U), empty,
         sMin, sMax, detached, recursive);
   }

   public static WardProfile of(WardType type) {
      return switch (type) {
         // frontage, lot depth, house depth (blocks), largest block side (blocks), empty share, storeys, detached, recursive
         case CRAFTSMEN -> blocks(5, 9, 14, 24, 8, 12, 64, 0.04, 2, 3, false, false);
         case MERCHANT -> blocks(7, 11, 16, 26, 10, 14, 64, 0.06, 3, 4, false, false);
         // (S2: the nobles' lots wide and deep, room for a hall and its wings or a court: the user's mansion picks of
         // 2026-10-18, MN-1 and MN-2; two or three storeys, the wings a storey over the hall.)
         case PATRICIATE -> blocks(18, 30, 22, 34, 12, 18, 96, 0.12, 2, 3, true, false);
         case ADMINISTRATION -> blocks(10, 20, 16, 28, 12, 18, 80, 0.04, 3, 5, false, false);
         case SLUM -> blocks(4, 6, 6, 10, 5, 8, 40, 0.03, 1, 2, false, true);
         case GATE -> blocks(6, 10, 14, 24, 9, 13, 64, 0.05, 2, 3, false, false);
         case MILITARY -> blocks(12, 20, 18, 30, 8, 12, 90, 0.25, 2, 3, false, false);
         case DOCKS -> blocks(8, 14, 16, 26, 12, 18, 80, 0.08, 2, 4, false, false);
         default -> blocks(6, 10, 14, 24, 8, 12, 64, 0.05, 2, 3, false, false);
      };
   }

   /** Outside the walls: the same ward, lower and looser, houses apart. */
   public WardProfile outskirts() {
      return new WardProfile(this.frontMin * 1.2, this.frontMax * 1.4, this.lotDepthMin, this.lotDepthMax * 1.2, this.houseDepthMin, this.houseDepthMax,
         this.maxBlock * 1.5, Math.max(this.empty, 0.12), 1, Math.max(1, this.storeysMax - 1), true, this.recursive);
   }
}
