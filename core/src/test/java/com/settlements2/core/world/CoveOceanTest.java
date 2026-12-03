/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/** Pirate coves only by the ocean (LIST-38 1j.1, the user 2026-11-14: "coves should only spawn near ocean, not river."). */
class CoveOceanTest {
   private static long coves(TerrainSource land) {
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      return Atlas.plan(land, 42L, o).sites.stream().filter(s -> s.tier() == Tier.COVE).count();
   }

   @Test
   void covesOnlyByTheOcean() {
      SyntheticTerrain coast = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
      assertTrue(coves(coast) > 0, "coves on the ocean coast");
      // The same water at the same level, but a lake's or a river's, not an ocean's.
      TerrainSource fresh = new TerrainSource() {
         public double height(double x, double z) { return coast.height(x, z); }
         public int seaLevel() { return coast.seaLevel(); }
         public double waterSurface(double x, double z) { return coast.waterSurface(x, z); }
         public double[] sample(double x, double z) { return coast.sample(x, z); }
         public boolean water(double x, double z) { return coast.water(x, z); }
         public boolean forest(double x, double z) { return coast.forest(x, z); }
         public boolean ocean(double x, double z) { return false; }
      };
      assertEquals(0L, coves(fresh), "no coves on fresh water at the sea's level");
      for (SyntheticTerrain.Kind k : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         assertEquals(0L, coves(new SyntheticTerrain(k, 5, 3200.0)), "no coves on " + k);
      }
   }
}
