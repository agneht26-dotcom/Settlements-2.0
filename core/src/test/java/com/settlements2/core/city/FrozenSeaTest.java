/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.SiteFeatures;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Atlas;
import org.junit.jupiter.api.Test;

/**
 * No harbour and no pirates' cove on a frozen ocean (the 29th list's 1a.15, "no harbour settlement, if the ocean near it
 * is frozen ocean biome", and 1a.48, "no water settlement including coves should spawn in the ocean if its a frozen
 * ocean"): the same coast, its sea open and then frozen.
 */
class FrozenSeaTest {
   private static final CityPlanner PLANNER = CityPlanner.builtIn();

   @Test
   void noHarbourNorCoveOnFrozenSea() {
      int patches = 20;
      SyntheticTerrain coast = new SyntheticTerrain(Kind.COAST, 1, 900.0);
      TerrainSource frozen = frozen(coast);
      double open = harbour(SiteFeatures.measure(coast, CityPlanner.analyse(coast, 0, 0, patches), 0, 0, patches, Site.DENSE_UNIT));
      double iced = harbour(SiteFeatures.measure(frozen, CityPlanner.analyse(frozen, 0, 0, patches), 0, 0, patches, Site.DENSE_UNIT));

      SyntheticTerrain land = new SyntheticTerrain(Kind.COAST, 5, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      long coves = Atlas.plan(land, 42L, o).sites.stream().filter(s -> s.tier() == Tier.COVE).count();
      long frozenCoves = Atlas.plan(frozen(land), 42L, o).sites.stream().filter(s -> s.tier() == Tier.COVE).count();
      System.out.println("FrozenSeaTest: a harbour city's weight on the open coast " + open + ", on the frozen " + iced + "; coves " + coves + ", on the frozen coast "
         + frozenCoves);
      assertTrue(open > 0.0, "a harbour on the open coast");
      assertEquals(0.0, iced, "a harbour on the frozen coast");
      assertTrue(coves > 0, "coves on the open coast");
      assertEquals(0L, frozenCoves, "coves on the frozen coast");
   }

   private static double harbour(SiteFeatures f) {
      double[] w = PLANNER.weights(f, Tier.CITY);
      return w[PLANNER.recipes().indexOf(PLANNER.recipe("harbour"))];
   }

   /** The same land, its sea a frozen ocean. */
   private static TerrainSource frozen(SyntheticTerrain t) {
      return new TerrainSource() {
         public double height(double x, double z) { return t.height(x, z); }
         public int seaLevel() { return t.seaLevel(); }
         public double waterSurface(double x, double z) { return t.waterSurface(x, z); }
         public double[] sample(double x, double z) { return t.sample(x, z); }
         public boolean water(double x, double z) { return t.water(x, z); }
         public boolean forest(double x, double z) { return t.forest(x, z); }
         public boolean ocean(double x, double z) { return t.ocean(x, z); }
         public boolean frozenOcean(double x, double z) { return t.ocean(x, z); }
      };
   }
}
