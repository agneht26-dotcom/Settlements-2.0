/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * The user, 2026-11-29 ("dont generate settlements of any kind on isalnds", docs/picks/no-island-settlements-2026-11-29.json):
 * with Atlas.ISLANDS on no site of any tier stands on an island, land the sea closes round inside the area; with it off the
 * same island has sites (the test shows something). The mainland, running to the area's edge, keeps its sites, and so does
 * a landmass bigger than Atlas.ISLAND_MAX cells (a continent) the sea closes round.
 */
class AtlasIslandTest {
   private static final int SEA = 63;
   /** How wide the beach is, inland of the water's edge (blocks). */
   private static final double BEACH = 30.0;

   /**
    * An island of radius R round (IX, IZ) in the sea, and the mainland (to the area's edge): 0 none, 1 west of x = -500, 2
    * south-west of the diagonal x + z = -700 (its shore meets the grid's cells corner to corner).
    */
   private record Sea(double ix, double iz, double r, int mainland) implements TerrainSource {
      /** How far inland (x, z) lies from the nearest water's edge (blocks; under 0 the sea). */
      double inland(double x, double z) {
         double isle = this.r - Math.hypot(x - this.ix, z - this.iz);
         double main = this.mainland == 1 ? -500.0 - x : this.mainland == 2 ? (-700.0 - x - z) / Math.sqrt(2.0) : -1e9;
         return Math.max(isle, main);
      }

      @Override
      public double height(double x, double z) {
         double d = this.inland(x, z);
         return d < 0.0 ? SEA - 4.0 - Math.min(16.0, -d / 10.0) : SEA + 2.0 + Math.min(8.0, d / 20.0) + Math.sin(x / 90.0) * Math.cos(z / 110.0);
      }

      @Override
      public int seaLevel() {
         return SEA;
      }

      @Override
      public double waterSurface(double x, double z) {
         return this.inland(x, z) < 0.0 ? SEA : Double.NaN;
      }

      @Override
      public boolean ocean(double x, double z) {
         return this.inland(x, z) < 0.0;
      }

      @Override
      public boolean beach(double x, double z) {
         double d = this.inland(x, z);
         return d >= 0.0 && d < BEACH;
      }
   }

   private static Atlas plan(TerrainSource t, boolean islands) {
      Atlas.Options o = new Atlas.Options();
      o.half = 2000.0;
      Atlas.ISLANDS.set(islands);
      try {
         return Atlas.plan(t, 7L, o);
      } finally {
         Atlas.ISLANDS.remove();
      }
   }

   /** {sites on the island, sites elsewhere}. */
   private static int[] count(Sea t, Atlas atlas, String what) {
      int[] c = new int[2];
      for (Atlas.Site s : atlas.sites) {
         boolean on = Math.hypot(s.x() - t.ix(), s.z() - t.iz()) < t.r() + Atlas.CELL;
         c[on ? 0 : 1]++;
         if (on) {
            System.out.println("AtlasIslandTest: " + what + ": " + s.tier() + " " + s.id() + " at " + (int)s.x() + ", " + (int)s.z() + " on the island");
         }
      }

      return c;
   }

   @Test
   void noSiteOnAnIsland() {
      // (An island 1500 across, about 430 cells: well under ISLAND_MAX; 850 blocks of sea between it and the mainland.)
      Sea t = new Sea(1100.0, 0.0, 750.0, 1);
      int[] off = count(t, plan(t, false), "off");
      Atlas on = plan(t, true);
      int[] after = count(t, on, "on");
      System.out.printf("AtlasIslandTest: off %d sites on the island, %d elsewhere; on %d on the island, %d elsewhere; %s%n", off[0], off[1], after[0], after[1], on.refusals);
      assertTrue(off[0] > 0, "no site on the island even with the rule off: the test shows nothing");
      assertEquals(0, after[0], after[0] + " sites on the island");
      assertTrue(after[1] > 0, "no site on the mainland");
      assertEquals(1, on.islands, "the islands kept empty");
   }

   @Test
   void aContinentIsNoIsland() {
      // (Land 3000 across the sea closes round inside the area, about 1730 cells: over ISLAND_MAX, so a continent.)
      Sea t = new Sea(0.0, 0.0, 1500.0, 0);
      Atlas on = plan(t, true);
      int[] c = count(t, on, "continent");
      System.out.printf("AtlasIslandTest: the continent: %d sites; %s%n", c[0], on.refusals);
      assertEquals(0, on.islands, "a continent taken for an island");
      assertTrue(c[0] > 3, "only " + c[0] + " sites on the continent");
   }

   @Test
   void anIslandNearTheShore() {
      // (An island 1200 across 50 blocks off a diagonal shore, about 71 along the grid: the strait one cell wide, its sea cells meeting only
      // corner to corner, so land joined by eight neighbours ran across it. About 280 cells.)
      Sea t = new Sea(110.0, 110.0, 600.0, 2);
      int[] off = count(t, plan(t, false), "near off");
      Atlas on = plan(t, true);
      int[] after = count(t, on, "near on");
      System.out.printf("AtlasIslandTest: near the shore: off %d sites on the island, %d elsewhere; on %d on the island, %d elsewhere; %s%n", off[0], off[1], after[0], after[1], on.refusals);
      assertTrue(off[0] > 0, "no site on the island near the shore even with the rule off: the test shows nothing");
      assertEquals(1, on.islands, "the island near the shore read as the mainland");
      assertEquals(0, after[0], after[0] + " sites on the island near the shore");
      assertTrue(after[1] > 0, "no site on the mainland");
   }
}
