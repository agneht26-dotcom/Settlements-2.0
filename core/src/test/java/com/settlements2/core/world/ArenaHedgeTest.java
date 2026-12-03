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
 * The 36th list's 1h.14, "remove the hedges around arena on village settlements": a capital's arena keeps its garden
 * (trees, path) but no hedge round its lot; the other great buildings' big yards keep theirs.
 */
class ArenaHedgeTest {
   @Test
   void noHedgeRoundAnArena() {
      int arenas = 0;
      int hedgedYards = 0;
      for (int seed = 5; seed < 9 && arenas == 0; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CAPITAL, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (CityPlan.Plot plot : build.plan.plots()) {
            if (!Garden.wanted(plot, build.plan.tier())) {
               continue;
            }

            Garden g = Garden.of(plot, build.plan.tier(), Style.Climate.TEMPERATE, java.util.List.of());
            int hedges = 0;
            double[] box = Shapes.box(plot.outline());
            for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
               for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
                  hedges += g.role(x, z) == Garden.HEDGE ? 1 : 0;
               }
            }

            if ("arena".equals(plot.landmark())) {
               arenas++;
               System.out.println("ArenaHedgeTest: seed " + seed + " arena walled " + g.walled + ", hedge blocks " + hedges);
               assertTrue(hedges == 0, hedges + " hedge blocks round the arena");
            } else if (g.walled) {
               hedgedYards += hedges > 0 ? 1 : 0;
            }
         }
      }

      System.out.println("ArenaHedgeTest: " + arenas + " arenas, " + hedgedYards + " other great yards hedged");
      assertTrue(arenas > 0, "no capital with an arena");
   }
}
