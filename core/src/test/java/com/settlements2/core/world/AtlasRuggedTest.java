/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * The 38th list's 1j.29 ("the overall structure area is too rugged, not a good place to generate a settlement"): the share
 * of a site's square that is rugged ground (a cell's slope over Grid.RUGGED_CELL, as the atlas reads it), by terrain. With
 * the limit on, no village-sized site stands on more than the limit (a peak's town or bigger keeps its terraced acropolis);
 * the sites found with it off and on are counted, so the number of settlements in a normal world is seen not to collapse.
 */
class AtlasRuggedTest {
   private static final double LIMIT = 0.25;

   /** Plateaus 1000 blocks wide at 65 and 135, a cliff between each (every cliff ruggedness two cells wide at the atlas's scale). */
   private static final class Cliffs implements TerrainSource {
      @Override
      public double height(double x, double z) {
         return 65.0 + 70.0 * (Math.floorMod((long)Math.floor(x / 1000.0), 2L));
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   }

   @Test
   void ruggedSquaresAreRefused() {
      TerrainSource[] lands = {new Cliffs(), new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 2200.0),
         new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 2200.0), new SyntheticTerrain(SyntheticTerrain.Kind.MOUNTAIN_VALLEY, 3, 2200.0)};
      int before = 0;
      int after = 0;
      int worstCount = 0;
      int ruggedBefore = 0;
      double worst = 0.0;
      for (int k = 0; k < lands.length; k++) {
         double half = 2000.0;
         TerrainSource land = lands[k];
         Atlas.Options off = new Atlas.Options();
         off.half = half;
         off.ruggedShare = 1.0;
         Atlas.Options on = new Atlas.Options();
         on.half = half;
         Atlas atlasOff = Atlas.plan(land, 11L, off);
         Atlas atlasOn = Atlas.plan(land, 11L, on);
         int ruggedOn = 0;
         int ruggedOff = 0;
         for (Atlas.Site s : atlasOn.sites) {
            if (s.tier() == Tier.TOWN || s.tier() == Tier.CITY || s.tier() == Tier.CAPITAL) {
               continue;
            }

            double share = share(land, s.x(), s.z(), s.reach());
            worst = Math.max(worst, share);
            // (A site's x and z are jittered half a cell off its cell's middle: its own square reads a little differently.)
            worstCount += share > LIMIT + 0.15 ? 1 : 0;
            ruggedOn += share > LIMIT ? 1 : 0;
         }

         for (Atlas.Site s : atlasOff.sites) {
            ruggedOff += share(land, s.x(), s.z(), s.reach()) > LIMIT ? 1 : 0;
         }

         before += atlasOff.sites.size();
         after += atlasOn.sites.size();
         ruggedBefore += ruggedOff;
         System.out.printf("AtlasRuggedTest: land %d: %d sites off, %d on; small sites over the limit off %d, on %d%n", k, atlasOff.sites.size(),
            atlasOn.sites.size(), ruggedOff, ruggedOn);
      }

      System.out.println("AtlasRuggedTest: sites before " + before + ", after " + after + "; worst rugged share on " + worst);
      assertTrue(ruggedBefore > 0, "the cliffs' land has sites over the limit with it off: the test sees rugged ground");
      assertTrue(worstCount == 0, worstCount + " small sites on ground more than " + (LIMIT + 0.15) + " rugged");
      assertTrue(after >= before * 0.75, "sites fell from " + before + " to " + after);
   }

   /** The share of the cells (64 apart) in the site's square (a little over half its reach each way) with a slope over 0.5. */
   private static double share(TerrainSource t, double x, double z, double reach) {
      int cell = Atlas.CELL;
      int r = (int)Math.ceil(reach * 0.55 / cell);
      int all = 0;
      int rough = 0;
      for (int a = -r; a <= r; a++) {
         for (int b = -r; b <= r; b++) {
            double cx = Math.round(x / cell) * cell + a * cell;
            double cz = Math.round(z / cell) * cell + b * cell;
            double dx = (t.height(cx + cell, cz) - t.height(cx - cell, cz)) / (2.0 * cell);
            double dz = (t.height(cx, cz + cell) - t.height(cx, cz - cell)) / (2.0 * cell);
            all++;
            rough += Math.hypot(dx, dz) > 0.5 ? 1 : 0;
         }
      }

      return (double)rough / all;
   }
}
