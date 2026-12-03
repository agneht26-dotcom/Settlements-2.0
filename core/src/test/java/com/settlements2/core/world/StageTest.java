/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * M6's docks (`docs/DOCKS.md`): villages and hamlets by a lake, a river or the sea have a landing stage: a jetty out from
 * the street nearest the water, its deck over the water, fenced, its walk clear. Lakes, rivers and coasts, seeds 3 to 6.
 */
class StageTest {
   @Test
   void villagesHaveLandingStages() {
      int villages = 0;
      int stages = 0;
      int decked = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.LAKESIDE, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST}) {
         for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE}) {
            for (int seed = 3; seed <= 6; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               villages++;
               for (WallLayout.Dock d : build.walls.docks) {
                  stages++;
                  // Its deck over the water a block in from its end.
                  double a = d.length() - 1.5;
                  int x = (int)Math.floor(d.x() + d.ox() * a);
                  int z = (int)Math.floor(d.z() + d.oz() * a);
                  boolean deck = false;
                  for (ChunkWork.Block k : build.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16), real).blocks) {
                     deck |= k.x() == x && k.z() == z && k.y() == d.deck() && k.material() == Material.DOCK;
                  }

                  decked += deck && real.water(x, z) ? 1 : 0;
               }
            }
         }
      }

      System.out.println("StageTest: " + villages + " villages and hamlets by water, " + stages + " landing stages, " + decked + " decked over the water");
      assertTrue(stages >= 4, stages + " landing stages");
      assertTrue(decked == stages, decked + " of " + stages + " decked over the water");
   }
}
