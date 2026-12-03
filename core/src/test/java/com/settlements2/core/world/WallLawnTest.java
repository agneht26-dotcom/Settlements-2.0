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
 * The 38th list's 1j.34, 1j.31, 1j.32: the ground a town's wall closes in with no house, street or square near it (the
 * wedge between the houses and the castle where the wall runs out to it) was paved as street: one bare plateau with
 * lamp posts. It is levelled lawn now. In the market towns where BarePlazaProbe found such wedges (580 to 1520 blocks of
 * wide bare paving on farm or countryside ground), no wide street ground is left on no lot.
 */
class WallLawnTest {
   @Test
   void wallWedgesAreLawnNotPaving() {
      Object[][] towns = {{SyntheticTerrain.Kind.HILLS, 1}, {SyntheticTerrain.Kind.HILLS, 3}, {SyntheticTerrain.Kind.ISLAND, 1}};
      for (Object[] t : towns) {
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)t[0];
         int seed = (Integer)t[1];
         var settled = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, Tier.MARKET_TOWN, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         GroundPlan g = build.ground;
         int[] b = g.bounds();
         int nx = (b[2] - b[0]) / GroundPlan.STEP + 1;
         int nz = (b[3] - b[1]) / GroundPlan.STEP + 1;
         int bare = 0;
         for (int i = 3; i < nx - 3; i++) {
            for (int j = 3; j < nz - 3; j++) {
               boolean wide = true;
               for (int di = -3; di <= 3 && wide; di++) {
                  for (int dj = -3; dj <= 3 && wide; dj++) {
                     wide = g.cellKind(i + di, j + dj) == GroundPlan.STREET;
                  }
               }

               if (wide) {
                  String here = build.here(b[0] + i * GroundPlan.STEP, b[1] + j * GroundPlan.STEP);
                  if (here.contains("on no lot") && !here.contains("a ramp") && (here.contains("ward farm") || here.contains("ward countryside"))) {
                     bare++;
                  }
               }
            }
         }

         int blocks = bare * GroundPlan.STEP * GroundPlan.STEP;
         System.out.println("WallLawnTest: market_town " + kind + " " + seed + ": " + blocks + " blocks of wide bare paving on farm or countryside ground");
         assertTrue(blocks < 100, "market_town " + kind + " " + seed + ": " + blocks + " blocks of wide bare paving on farm or countryside ground");
      }
   }
}
