/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** User, 2026-10-13 (fifth round): the cliff rule for big cliffs only; lower outer walls, some stone and timber. */
class WallRulesTest {
   /** Land at 80, falling to `low` where `drop` says (blocks east of x = 0 are outside). */
   private static TerrainSource land(java.util.function.DoublePredicate drop, double low) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return drop.test(x) ? low : 80.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
   }

   @Test
   void onlyBigCliffsStandInForAWall() {
      double[] a = {0, 0};
      double[] b = {0, 40};
      // A big cliff: from 4 blocks out the land is 15 lower, as far as one looks.
      assertTrue(WallLayout.defended(land(x -> x > 4.0, 65.0), a, b, 1.0, 0.0, 80.0), "a big cliff defends");
      // A ravine 8 wide, 25 deep, from 8 to 16 blocks out: the land rises again beyond it.
      assertFalse(WallLayout.defended(land(x -> x > 8.0 && x < 16.0, 55.0), a, b, 1.0, 0.0, 80.0), "a ravine does not");
      // A drop of 7: not big enough.
      assertFalse(WallLayout.defended(land(x -> x > 4.0, 73.0), a, b, 1.0, 0.0, 80.0), "a small drop does not");
   }

   @Test
   void outerWallsAreLowerAndSomeAreStoneAndTimber() {
      // (Towns' kept low, 2026-10-13; capitals' and cities' taller and thicker since 2026-10-18, the user's WL-1 and WL-3.)
      // (Outer walls lower than they were, but no stone wall under 8 since the 29th list's 1a.25.)
      assertTrue(WallLayout.profile("outer", "town").height() == WallLayout.MIN_STONE && WallLayout.profile("outer", "market_town").height() == WallLayout.MIN_STONE
         && WallLayout.profile("palisade", "village").height() == 5, "town and market town walls 8, palisades 5");
      assertTrue(WallLayout.profile("outer", "capital").height() == 12 && WallLayout.profile("outer", "capital").thickness() == 6
         && WallLayout.profile("outer", "city").height() == 10 && WallLayout.profile("outer", "city").thickness() == 5
         && WallLayout.profile("ring", "capital").height() == 15 && WallLayout.profile("castle", "capital").height() == 18, "capitals' and cities' walls as picked");
      assertTrue(WallLayout.profile("ring", "town").height() > WallLayout.profile("outer", "town").height(), "inner rings stand higher");
      TerrainSource flat = land(x -> false, 80.0);
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{120, 0}, new double[]{120, 120}, new double[]{0, 120});
      int timber = 0;
      int stone = 0;
      for (int k = 0; k < 24; k++) {
         CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of());
         CityPlan plan = new CityPlan("test", "market_town", k * 97.0, k * 31.0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of(), List.of(), List.of());
         WallLayout walls = WallLayout.of(plan, GroundPlan.of(plan, flat), flat);
         boolean wood = walls.pieces.stream().anyMatch(p -> p.timber() > 0);
         timber += wood ? 1 : 0;
         stone += wood ? 0 : 1;
      }

      assertTrue(timber >= 4 && stone >= 4, timber + " stone-and-timber walls, " + stone + " stone");
   }

   /**
    * User, 2026-10-13 (sixth round): along a big cliff "a low parapet and some towers, and a full wall if it's a big
    * settlement" (the lone tower pillars left where the wall was dropped).
    */
   @Test
   void cliffsGetAParapetOrAFullWallInBigTowns() {
      // The town west of x = 0; east of it the land falls 15 blocks: the east side stands on a cliff top.
      TerrainSource cliff = land(x -> x > 4.0, 65.0);
      List<double[]> square = List.of(new double[]{-120, -60}, new double[]{0, -60}, new double[]{0, 60}, new double[]{-120, 60});
      for (String tier : new String[]{"town", "city"}) {
         CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of());
         CityPlan plan = new CityPlan("test", tier, -60, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of(), List.of());
         WallLayout walls = WallLayout.of(plan, GroundPlan.of(plan, cliff), cliff);
         WallLayout.Piece east = walls.pieces.stream().filter(p -> Math.abs(p.ax()) < 1e-6 && Math.abs(p.bx()) < 1e-6).findFirst().orElse(null);
         assertTrue(east != null, tier + ": the cliff side is built");
         WallLayout.Piece west = walls.pieces.stream().filter(p -> Math.abs(p.ax() + 120) < 1e-6 && Math.abs(p.bx() + 120) < 1e-6).findFirst().orElseThrow();
         if (tier.equals("city")) {
            assertTrue(east.top() == west.top() && east.half() == west.half(), "city: a full wall along the cliff");
         } else {
            assertTrue(east.top() <= 80 + WallLayout.PARAPET && east.top() < west.top(), "town: a low parapet along the cliff (top " + east.top() + ")");
         }

         // No tower stands far above the wall beside it.
         for (WallLayout.Tower t : walls.towers) {
            assertTrue(t.top() <= west.top() + 5, tier + ": a tower " + t.top() + " high by a wall " + west.top() + " high");
         }
      }
   }

   /**
    * User, 2026-10-14: "there seem to be walls that are too high for towns ... walls of the same tier should have a
    * similar height": on a slope every stretch stands about the profile's height over its own ground.
    */
   @Test
   void wallsStandTheirHeightOverTheirOwnGround() {
      TerrainSource slope = new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return 70.0 + x * 0.15;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{120, 0}, new double[]{120, 120}, new double[]{0, 120});
      CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of());
      CityPlan plan = new CityPlan("test", "town", 60, 60, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      GroundPlan ground = GroundPlan.of(plan, slope);
      WallLayout walls = WallLayout.of(plan, ground, slope);
      int height = WallLayout.profile("outer", "town").height();
      for (WallLayout.Piece p : walls.pieces) {
         double[] range = WallLayout.groundRange(ground, slope, p.ax(), p.az(), p.bx(), p.bz());
         assertTrue(p.top() - range[0] <= height + 2.5, "a stretch " + (p.top() - range[0]) + " over its lowest ground (height " + height + ")");
         assertTrue(p.top() - range[1] >= height - 1.0, "a stretch sunk into its ground");
      }
   }

   /** User, 2026-10-14: "walls should be higher than the nearby outside terrain". */
   @org.junit.jupiter.api.Test
   void wallsStandOverTheLandOutside() {
      int pieces = 0;
      for (long seed = 1; seed <= 4; seed++) {
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS, seed, 900.0);
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, com.settlements2.core.city.archetype.Tier.TOWN, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (WallLayout.Piece p : build.walls.pieces) {
            if (p.half() <= 1.0) {
               continue; // a parapet on a cliff top
            }

            double high = WallLayout.outsideHigh(build.ground, settled.land(), p.ax(), p.az(), p.bx(), p.bz(), p.ox(), p.oz());
            if (high > -Double.MAX_VALUE) {
               pieces++;
               org.junit.jupiter.api.Assertions.assertTrue(p.top() >= Math.ceil(high) + 2, "seed " + seed + ": a wall's top " + p.top() + " under the land outside at " + high
                  + " (" + (int)p.ax() + ", " + (int)p.az() + ")");
            }
         }
      }

      org.junit.jupiter.api.Assertions.assertTrue(pieces > 50, pieces + " pieces looked at");
   }
}
