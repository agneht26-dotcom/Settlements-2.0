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
 * The user's 0w.55 (2026-10-18): "if the terrain is too steep near a gate, try to generate a gate some where else". On
 * the land as it was, straight in and out from each outer gate within 24 blocks, few gates climb more than six.
 */
class GateSteepTest {
   @Test
   void gatesOffSteepLand() {
      int gates = 0;
      int steep = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.RIDGE_SPUR}) {
            for (int seed : new int[]{3, 5, 8}) {
               SyntheticTerrain terrain = new SyntheticTerrain(land, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (WallLayout.Gate g : build.walls.gates) {
                  if (!GateApproachTest.outer(build, g)) {
                     continue;
                  }

                  // (The gate's way runs across the wall: its own dx, dz lie along it.)
                  double h0 = terrain.height(g.x(), g.z());
                  double most = 0.0;
                  for (double t = 4.0; t <= 24.0; t += 4.0) {
                     for (int side : new int[]{1, -1}) {
                        double x = g.x() - g.dz() * t * side;
                        double z = g.z() + g.dx() * t * side;
                        most = Math.max(most, terrain.water(x, z) ? 0.0 : Math.abs(terrain.height(x, z) - h0));
                     }
                  }

                  gates++;
                  steep += most > 6.0 ? 1 : 0;
               }
            }
         }
      }

      System.out.println("GateSteepTest: " + steep + " of " + gates + " outer gates climb more than 6 within 24 blocks");
      assertTrue(gates >= 30, gates + " gates");
      assertTrue(steep <= gates / 20, steep + " of " + gates + " gates on steep land");
   }
}
