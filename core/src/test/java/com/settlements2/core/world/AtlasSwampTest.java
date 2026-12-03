/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * 1m.21 (the user's screenshots of 2026-11-19, "swamps shouldnt get any settlement around 500 block dsitance"): with a
 * swamp west of x = SWAMP_EDGE no site stands within Atlas.SWAMP_CLEAR of it; the same land without the swamp has sites
 * there (so the swamp is what keeps them off).
 */
class AtlasSwampTest {
   private static final double SWAMP_EDGE = -900.0;

   @Test
   void noSiteNearASwamp() {
      double half = 2000.0;
      TerrainSource plains = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, half + 200.0);
      TerrainSource land = new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return plains.height(x, z);
         }

         @Override
         public int seaLevel() {
            return plains.seaLevel();
         }

         @Override
         public double waterSurface(double x, double z) {
            return plains.waterSurface(x, z);
         }

         @Override
         public boolean swamp(double x, double z) {
            return x < SWAMP_EDGE;
         }
      };

      Atlas.Options o = new Atlas.Options();
      o.half = half;
      int near = 0;
      int sites = 0;
      for (Atlas.Site s : Atlas.plan(land, 7L, o).sites) {
         sites++;
         near += s.x() < SWAMP_EDGE + Atlas.SWAMP_CLEAR - Atlas.CELL ? 1 : 0;
      }

      int without = 0;
      for (Atlas.Site s : Atlas.plan(plains, 7L, o).sites) {
         without += s.x() < SWAMP_EDGE + Atlas.SWAMP_CLEAR - Atlas.CELL ? 1 : 0;
      }

      System.out.println("AtlasSwampTest: " + sites + " sites, " + near + " near the swamp; without it " + without + " there");
      assertTrue(sites > 10, "only " + sites + " sites");
      assertTrue(without > 0, "no sites there even without the swamp: the test shows nothing");
      assertTrue(near == 0, near + " sites within " + Atlas.SWAMP_CLEAR + " of the swamp");
   }
}
