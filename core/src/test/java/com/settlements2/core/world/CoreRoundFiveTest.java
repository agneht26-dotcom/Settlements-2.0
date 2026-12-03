/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The Core work's fifth round: villages mostly one storey, a third of their houses in birch (the user's 0s list); smaller
 * pens and field segments (0t.13); woodlots a third thinner, in bands of growth from saplings to stumps (0t.14).
 */
class CoreRoundFiveTest {
   private static RealGround real(SyntheticTerrain terrain) {
      return new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
   }

   @Test
   void villagesAndCountryside() {
      // Villages: houses of two storeys one in four or so, birch on some.
      int houses = 0;
      int tall = 0;
      int birch = 0;
      // (Five villages since 0y.4: their landmarks' template squares take a few houses, and birch is on some poor ones.)
      for (int seed : new int[]{3, 5, 7, 9, 11}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (CityPlan.Plot plot : build.plan.plots()) {
            if (Houses.builds(plot) && "house".equals(plot.use())) {
               houses++;
               tall += plot.storeys() >= 2 ? 1 : 0;
            }
         }

         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real(terrain)).blocks) {
                  birch += k.material() == Material.HOUSE_UPPER_BIRCH ? 1 : 0;
               }
            }
         }
      }

      // A city's countryside: pastures, woodlots' saplings and stumps.
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      int pastures = 0;
      double pastureArea = 0.0;
      int woodlots = 0;
      for (CityPlan.Plot plot : build.plan.plots()) {
         if ("pasture".equals(plot.use())) {
            pastures++;
            double[] box = Shapes.box(plot.outline());
            pastureArea += (box[2] - box[0]) * (box[3] - box[1]);
         }

         woodlots += "woodlot".equals(plot.use()) ? 1 : 0;
      }

      int saplings = 0;
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real(terrain)).blocks) {
               saplings += k.material() == Material.CROP && (k.facing() & 15) == Material.CROP_SAPLING ? 1 : 0;
            }
         }
      }

      System.out.println("CoreRoundFiveTest: villages " + houses + " houses, " + tall + " of two storeys, " + birch + " birch blocks; city " + pastures
         + " pastures (mean box " + Math.round(pastures == 0 ? 0 : pastureArea / pastures) + " blocks), " + woodlots + " woodlots, " + saplings + " saplings");
      assertTrue(houses > 0 && tall <= houses * 0.35, tall + " of " + houses + " village houses of two storeys");
      assertTrue(birch > 0, "no birch in the villages");
      assertTrue(woodlots == 0 || saplings > 0, "no saplings in " + woodlots + " woodlots");
   }
}
