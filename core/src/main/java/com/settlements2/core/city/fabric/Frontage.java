/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

/**
 * What a side of a block faces (PLAN §7.6 street classes). Lots are cut along the more important sides first, so
 * corner lots front the main street and houses turn their faces to the busiest way.
 */
public enum Frontage {
   /** A main street or a road out of town. */
   ARTERY(5, true),
   /** The market square or another plaza. */
   PLAZA(6, true),
   /** A street between wards. */
   STREET(3, true),
   /** A lane cut through a ward between its blocks. */
   LANE(2, true),
   /** An alley or back lane: houses do not face it. */
   ALLEY(0, false),
   /** A quay on a river, the sea or a lake. */
   WATER(1, true),
   /** A town wall, with the lane along its inside (the intervallum): the last side lots are cut along. */
   WALL(0, true),
   /** Open country or another ward without a way between. */
   NONE(0, false);

   /** Higher first. */
   public final int importance;
   /** Whether lots open onto it. */
   public final boolean fronted;

   Frontage(int importance, boolean fronted) {
      this.importance = importance;
      this.fronted = fronted;
   }
}
