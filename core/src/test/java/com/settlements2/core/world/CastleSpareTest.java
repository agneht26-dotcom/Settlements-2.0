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
 * The castle ward's spare ground given back to the town (1m.30, the user's pick "Town lots", CastleSpare): towns and
 * cities with a castle get house and garden lots on the ground their castle's lot left bare, none inside or within
 * OFF_CASTLE of the castle's wall, and none on another plot.
 */
class CastleSpareTest {
   @Test
   void spareCastleGroundGetsTownLots() {
      int houses = 0;
      int gardens = 0;
      StringBuilder faults = new StringBuilder();
      StringBuilder out = new StringBuilder("CastleSpareTest:" + System.lineSeparator());
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.PLAINS};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            for (SyntheticTerrain.Kind kind : kinds) {
               var settled = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed);
               CityPlan plan = settled.blocks();
               java.util.List<java.util.List<double[]>> castles = new java.util.ArrayList<>();
               for (CityPlan.Wall w : plan.walls()) {
                  if ("castle".equals(w.kind())) {
                     castles.add(w.line());
                  }
               }

               int h = 0;
               int g = 0;
               for (CityPlan.Plot p : plan.plots()) {
                  boolean spare = p.outline() != null && p.outline().size() == 4 && p.landmark() == null
                     && Math.abs(p.outline().get(1)[0] - p.outline().get(0)[0]) == CastleSpare.LOT_W
                     && Math.abs(p.outline().get(2)[1] - p.outline().get(1)[1]) == CastleSpare.LOT_D;
                  if (!spare) {
                     continue;
                  }

                  if ("house".equals(p.use())) {
                     h++;
                  } else if ("garden".equals(p.use())) {
                     g++;
                  }

                  double cx = (p.outline().get(0)[0] + p.outline().get(2)[0]) / 2.0;
                  double cz = (p.outline().get(0)[1] + p.outline().get(2)[1]) / 2.0;
                  for (var c : castles) {
                     if (Shapes.inside(c, cx, cz) || Shapes.edge(cx, cz, c) < CastleSpare.OFF_CASTLE) {
                        faults.append(" ").append(tier.id).append(seed).append(kind).append(": lot at ").append((int)cx).append(",").append((int)cz)
                           .append(" by the castle;");
                     }
                  }
               }

               houses += h;
               gardens += g;
               out.append(tier.id).append(" ").append(kind).append(" ").append(seed).append(": ").append(h).append(" houses, ").append(g)
                  .append(" gardens").append(System.lineSeparator());
            }
         }
      }

      System.out.println(out);
      assertTrue(faults.isEmpty(), faults.toString());
      assertTrue(houses > 0, "no house lots on spare castle ground");
   }
}
