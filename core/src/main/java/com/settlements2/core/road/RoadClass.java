/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

/**
 * The classes of road (docs/ROADS.md §4): how wide, how steep at most, how much it may cut or fill before it needs a
 * structure, and its tightest curve (§3). Royal highways join capitals and cities, trade roads market towns and towns,
 * lanes villages, tracks hamlets; pillager sites a rough track of their own (by tier only until realms come, §11.1).
 */
public enum RoadClass {
   ROYAL(9, 1.0 / 8.0, 8, 24.0),
   TRADE(7, 1.0 / 6.0, 6, 16.0),
   // (The 39th list's 1k.18, the user 2026-11-14: "i want village and hamlet roads to be same ... 5 blocks in width, 3 dirt
   // path block in middle and 1 block of coarse dirt on each side": a lane's and a track's paving the same, 5 wide.)
   LANE(5, 1.0 / 4.0, 4, 10.0),
   TRACK(5, 1.0 / 3.0, 3, 6.0),
   /** A pillager site's rough track from the nearest road to its gate (R12, step 8): twice a track's width (LIST-38 1j.25), rougher. */
   PILLAGER(4, 1.0 / 3.0, 3, 6.0);

   /** Paved width in blocks. */
   public final int width;
   /** Most rise per block along the road. */
   public final double maxGrade;
   /** Most blocks the road may lie below or above the land before a cutting, bank wall or bridge is needed. */
   public final int maxCutFill;
   /** Tightest curve radius in blocks (hairpins on switchbacks excepted, where the bend is as tight as its legs allow). */
   public final double minRadius;

   RoadClass(int width, double maxGrade, int maxCutFill, double minRadius) {
      this.width = width;
      this.maxGrade = maxGrade;
      this.maxCutFill = maxCutFill;
      this.minRadius = minRadius;
   }
}
