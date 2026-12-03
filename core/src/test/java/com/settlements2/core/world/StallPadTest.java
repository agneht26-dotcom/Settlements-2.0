/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * 1n.7 (the user, market town #135: "market sqaures have (i think foundation of them) around, remove those, right now the
 * door is obstructed and cant be entered"): a market's stall pads were laid as foundation, whose edge carries a ring of
 * marker planks a block up that shut a stall's door in. Now the pads keep the square's paving: no foundation top and no
 * marker plank on any stall pad.
 */
class StallPadTest {
   private static int[] count(boolean old) {
      ChunkLayout.OLD_STALL_PADS.set(old);
      try {
         int markers = 0;
         int foundation = 0;
         int cells = 0;
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               for (CityPlan.Plot plot : build.plan.plots()) {
                  if (!"market".equals(plot.landmark()) || plot.sheds().isEmpty()) {
                     continue;
                  }

                  double[] box = Shapes.box(plot.outline());
                  for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
                     for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
                        ChunkWork work = build.chunk(cx, cz, real);
                        for (ChunkWork.Block b : work.blocks) {
                           if (b.material() == Material.MARKER && onPad(plot, b.x(), b.z())) {
                              markers++;
                           }
                        }

                        for (ChunkWork.Column col : work.columns) {
                           if (onPad(plot, col.x(), col.z())) {
                              cells++;
                              foundation += col.top() == Material.FOUNDATION ? 1 : 0;
                           }
                        }
                     }
                  }
               }
            }
         }

         return new int[]{markers, foundation, cells};
      } finally {
         ChunkLayout.OLD_STALL_PADS.set(false);
      }
   }

   private static boolean onPad(CityPlan.Plot plot, int x, int z) {
      for (var shed : plot.sheds()) {
         if (Shapes.inside(shed, x + 0.5, z + 0.5)) {
            return true;
         }
      }

      return false;
   }

   @Test
   void padsKeepThePaving() {
      int[] before = count(true);
      int[] after = count(false);
      System.out.println("StallPadTest: before " + before[0] + " marker planks and " + before[1] + " foundation tops of " + before[2]
         + " pad cells; after " + after[0] + " and " + after[1] + " of " + after[2]);
      assertTrue(before[2] > 0, "no stall pads");
      assertTrue(before[0] > 0, "the old pads show no ring: the test measures nothing");
      assertEquals(0, after[0], "marker planks on stall pads");
      assertEquals(0, after[1], "foundation on stall pads");
   }
}
