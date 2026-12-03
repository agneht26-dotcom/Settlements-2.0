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
 * The poor houses (0s.11; the user, 2026-10-16: "poor roof could also have oak planks roof, and poor structures should
 * only spawn outside the walls, poor structures should use oak and brich instead of spruce and oak"; a slum inside the
 * walls is built ordinary, their answer): the houses outside the walls (the planner's suburbs: the gate wards' shops and
 * workshops) in oak and birch timber with oak posts, some oak-plank roofs among the thatch; none of it inside.
 */
class PoorHouseTest {
   @Test
   void poorOutsideOnlyInOakAndBirch() {
      int poorOut = 0;
      int poorIn = 0;
      int oakRoofs = 0;
      int thatch = 0;
      int birch = 0;
      int housesOut = 0;
      int housesIn = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1400.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            @Override
            public int ground(int x, int z) {
               return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
            }

            @Override
            public boolean water(int x, int z) {
               return terrain.water(x + 0.5, z + 0.5);
            }
         };
         java.util.List<double[]> outer = null;
         for (CityPlan.Wall w : build.plan.walls()) {
            outer = "outer".equals(w.kind()) ? w.line() : outer;
         }

         for (CityPlan.Plot p : build.plan.plots()) {
            if (p.footprint() != null && Houses.builds(p)) {
               double[] c = Shapes.centre(p.footprint());
               if (outer != null && Shapes.inside(outer, c[0], c[1])) {
                  housesIn++;
               } else {
                  housesOut++;
               }
            }
         }

         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  boolean poor = k.material() == Material.HOUSE_UPPER_POOR || k.material() == Material.HOUSE_POST_POOR;
                  boolean in = outer != null && Shapes.inside(outer, k.x() + 0.5, k.z() + 0.5);
                  poorOut += poor && !in ? 1 : 0;
                  poorIn += poor && in ? 1 : 0;
                  oakRoofs += k.material() == Material.ROOF_OAK ? 1 : 0;
                  thatch += k.material() == Material.ROOF_THATCH ? 1 : 0;
                  birch += k.material() == Material.HOUSE_UPPER_BIRCH && !in ? 1 : 0;
               }
            }
         }
      }

      System.out.println("PoorHouseTest: houses " + housesOut + " outside the walls, " + housesIn + " inside; poor timber blocks " + poorOut
         + " outside, " + poorIn + " inside; birch outside " + birch + "; oak-plank roof blocks " + oakRoofs + " among " + thatch + " thatch");
      assertTrue(poorIn == 0, poorIn + " poor timber blocks inside the walls");
      assertTrue(housesOut > 0 && poorOut > 0 && oakRoofs > 0 && birch > 0, "the poor houses outside: " + poorOut + " timber, " + oakRoofs + " oak roof, "
         + birch + " birch");
   }
}
