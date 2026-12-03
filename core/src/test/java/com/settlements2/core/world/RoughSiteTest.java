/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * 0y.8 (the user, LIST-27: "try not to generate settlements if the terrain is too rough, but if there is a settlement
 * that specificaly generate on rough terrain like on top of a mountain ... u can"; pick "Stricter, peaks kept"): on
 * rough land (a slope of about 0.35 everywhere) the atlas places no settlement but towns and bigger on its peaks, and a
 * town on a rough peak is planned as the terraced acropolis.
 */
class RoughSiteTest {
   /** Hills and hollows 220 blocks apart, 40 over and under the middle: a mean slope of about a third (the peaks under the atlas's high mountains). */
   static final TerrainSource ROUGH = new TerrainSource() {
      public double height(double x, double z) {
         return 85.0 + 40.0 * Math.sin(x / 70.0) * Math.cos(z / 70.0);
      }

      public double waterSurface(double x, double z) {
         return Double.NaN;
      }

      public int seaLevel() {
         return 40;
      }
   };

   /** A lone mountain 85 over its plain, its flanks rising about 1 in 3. */
   static final TerrainSource MOUNTAIN = new TerrainSource() {
      public double height(double x, double z) {
         double r = Math.hypot(x, z);
         return 40.0 + 85.0 * Math.exp(-(r / 160.0) * (r / 160.0));
      }

      public double waterSurface(double x, double z) {
         return Double.NaN;
      }

      public int seaLevel() {
         return 30;
      }
   };

   @Test
   void roughLandKeepsOnlyPeaks() {
      Atlas.Options o = new Atlas.Options();
      o.half = 2048.0;
      Atlas atlas = Atlas.plan(ROUGH, 7L, o);
      java.util.Map<Tier, Integer> kinds = new java.util.TreeMap<>();
      int villagers = 0;
      int offPeak = 0;
      for (Atlas.Site s : atlas.sites) {
         kinds.merge(s.tier(), 1, Integer::sum);
         if (!s.tier().pillager) {
            villagers++;
            // (A peak of the land: x and z where sin and cos are both at their top or both at their bottom.)
            double h = ROUGH.height(s.x(), s.z());
            offPeak += h < 85.0 + 40.0 * 0.7 ? 1 : 0;
         }
      }

      System.out.println("RoughSiteTest: " + villagers + " settlements on rough land, " + offPeak + " off its peaks: " + kinds);
      assertTrue(offPeak == 0, offPeak + " settlements off the peaks of rough land");
      assertTrue(kinds.getOrDefault(Tier.VILLAGE, 0) + kinds.getOrDefault(Tier.HAMLET, 0) + kinds.getOrDefault(Tier.MARKET_TOWN, 0) == 0, "small settlements on rough land");

      // A town on a lone steep mountain (its flanks about 0.3): the acropolis.
      var planned = CityPlanner.builtIn().plan(MOUNTAIN, 0.0, 0.0, Tier.TOWN, 3L);
      System.out.println("RoughSiteTest: the peak town's layout " + planned.recipe().path() + ", mean slope " + planned.features().meanSlope
         + ", fallback " + planned.fallback() + ", peak " + planned.features().peak + " at " + planned.features().peakDistance + " (radius " + planned.features().radius + ")");
      assertTrue("acropolis".equals(planned.recipe().path()), "a rough peak town planned as " + planned.recipe().path());
   }
}
