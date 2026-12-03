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
 * Walls along the shore (user, 2026-10-13: "it fails to generate walls along the shore"): on the coast and by a lake
 * the outer wall is built along the water, following the shore round bays and inlets; only a town wrapped round both
 * sides of the water leaves its wall open there.
 */
class ShoreWallTest {
   @Test
   void wallsRunAlongTheShore() {
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (long seed = 1; seed <= 3; seed++) {
               var t = new SyntheticTerrain(kind, seed, 900.0);
               var s = SettlementPlanner.builtIn().plan(t, 0, 0, tier, seed);
               CityPlan plan = s.blocks();
               BuildPlan b = BuildPlan.of(plan, s.land());
               double outer = 0.0;
               double open = 0.0;
               for (CityPlan.Wall w : plan.walls()) {
                  if (!"outer".equals(w.kind())) {
                     continue;
                  }

                  for (int i = 0; i < w.line().size(); i++) {
                     double[] p = w.line().get(i);
                     double[] q = w.line().get((i + 1) % w.line().size());
                     double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
                     outer += len;
                     // A stretch the castle's wall runs along is closed by it (the town's own wall is not built there);
                     // at the castle's gate its wall is made straight, up to 12 blocks off the shared line.
                     boolean closed = w.sections().get(i);
                     for (CityPlan.Wall other : plan.walls()) {
                        for (int j = 0; other != w && !closed && j < other.line().size(); j++) {
                           closed = other.sections().get(j) && Shapes.segment((p[0] + q[0]) / 2.0, (p[1] + q[1]) / 2.0, other.line().get(j),
                              other.line().get((j + 1) % other.line().size())) < 13.0;
                        }
                     }

                     open += closed ? 0.0 : len;
                  }
               }

               String what = kind + " " + tier.id + " seed " + seed + " (" + plan.archetype() + ")";
               System.out.printf("SHORE %s: outer wall %.0f, open across water %.0f, docks %d%n", what, outer, open, b.walls.docks.size());
               assertTrue(open <= outer * 0.15, what + ": " + (int)open + " of " + (int)outer + " blocks of wall left open along the water");
            }
         }
      }
   }
}
