/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.31 ("exterior or piraate structures should be watever the ground is"): in a pirates' cove the lots
 * of Gemini's template buildings keep the land's own ground (no coarse-dirt pad under them; the template lays its own
 * floor), while our own tents and shacks keep their trodden coarse dirt.
 */
class TemplateGroundTest {
   /** Sea east of x = 40, a flat beach, a hill rising west of x = 0 (as CoveStageBTest's). */
   private static final TerrainSource COAST = new TerrainSource() {
      public double height(double x, double z) {
         return x > 40.0 ? 56.0 : x >= 0.0 ? 64.0 : 64.0 + Math.min(24.0, -x * 0.9);
      }

      public int seaLevel() {
         return 63;
      }

      public double waterSurface(double x, double z) {
         return x > 40.0 ? 62.0 : Double.NaN;
      }
   };

   @Test
   void piratesBuildingsOnTheLandsGround() {
      int templates = 0;
      int padded = 0;
      int own = 0;
      for (long seed = 1; seed <= 6; seed++) {
         var settled = SettlementPlanner.builtIn().plan(COAST, 20, 0, Tier.COVE, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(COAST.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return COAST.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
                  for (CityPlan.Plot p : build.plan.plots()) {
                     if (p.footprint() == null || !"camp".equals(p.ward()) || !Shapes.inside(p.footprint(), c.x() + 0.5, c.z() + 0.5)) {
                        continue;
                     }

                     if (Prebuilt.has(p.landmark())) {
                        templates++;
                        padded += c.top() == Material.YARD_COARSE ? 1 : 0;
                     } else {
                        own += c.top() == Material.YARD_COARSE ? 1 : 0;
                     }
                  }
               }
            }
         }
      }

      System.out.println("TemplateGroundTest: " + templates + " columns under the coves' template buildings, " + padded + " coarse dirt; " + own
         + " coarse dirt under our own tents and shacks");
      assertTrue(templates > 0, "no template building in six coves");
      assertTrue(padded == 0, padded + " coarse-dirt columns under template buildings");
      assertTrue(own > 0, "our own tents and shacks lost their trodden ground");
   }

   /**
    * The 35th list's 1g.16 ("why is the ground in the middle of the village made of stone bricks"): a landmark placed
    * from its template stands on its lot's own ground, never on a stone-brick foundation laid over its whole footprint.
    */
   @Test
   void templateLandmarksWithoutAStoneFoundation() {
      int columns = 0;
      int stone = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         for (long seed = 1; seed <= 2; seed++) {
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
                     for (int p : build.plots(cx, cz)) {
                        CityPlan.Plot plot = build.plan.plots().get(p);
                        var placed = build.prebuilt.get(p);
                        if (plot.footprint() == null || !Prebuilt.has(plot.landmark()) || placed == null || placed.isEmpty()
                           || !Shapes.inside(plot.footprint(), c.x() + 0.5, c.z() + 0.5)) {
                           continue;
                        }

                        columns++;
                        stone += c.top() == Material.FOUNDATION_LANDMARK ? 1 : 0;
                     }
                  }
               }
            }
         }
      }

      System.out.println("TemplateGroundTest: " + columns + " columns under placed template landmarks in villages and towns, " + stone
         + " stone foundation");
      assertTrue(columns > 0, "no template landmark placed");
      assertTrue(stone == 0, stone + " stone-foundation columns under template landmarks");
   }
}
