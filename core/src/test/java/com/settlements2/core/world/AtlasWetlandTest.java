/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * 1m.67 (the user's screenshot of 2026-11-20, "dont put any strucutres or settlements on freeterraforged wetland terrain
 * regions", their pick "200 blocks away"): with a Free TerraForged wetland (a disc WETLAND_R round the middle) no site's
 * land, nor the fifth its plan may move, comes within Atlas.WETLAND_CLEAR of it; the same land without it has sites there.
 */
class AtlasWetlandTest {
   private static final double WETLAND_R = 300.0;

   @Test
   void noSiteNearAWetland() {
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
         public boolean wetland(double x, double z) {
            return Math.hypot(x, z) < WETLAND_R;
         }
      };

      Atlas.Options o = new Atlas.Options();
      o.half = half;
      int near = 0;
      int sites = 0;
      for (Atlas.Site s : Atlas.plan(land, 7L, o).sites) {
         sites++;
         // (The wetland's edge to the site's land, as the atlas reads it on its grid: a cell's slack.)
         double gap = Math.hypot(s.x(), s.z()) - WETLAND_R - s.reach() * s.tier().landFactor();
         if (gap < Atlas.WETLAND_CLEAR - Atlas.CELL) {
            near++;
            System.out.println("AtlasWetlandTest: " + s.tier() + " at " + (int)s.x() + ", " + (int)s.z() + " land " + (int)gap + " from the wetland");
         }
      }

      int without = 0;
      for (Atlas.Site s : Atlas.plan(plains, 7L, o).sites) {
         without += Math.hypot(s.x(), s.z()) - WETLAND_R - s.reach() * s.tier().landFactor() < Atlas.WETLAND_CLEAR - Atlas.CELL ? 1 : 0;
      }

      System.out.println("AtlasWetlandTest: " + sites + " sites, " + near + " near the wetland; without it " + without + " there");
      assertTrue(sites > 10, "only " + sites + " sites");
      assertTrue(without > 0, "no sites there even without the wetland: the test shows nothing");
      assertTrue(near == 0, near + " sites' land within " + Atlas.WETLAND_CLEAR + " of the wetland");
   }
}
