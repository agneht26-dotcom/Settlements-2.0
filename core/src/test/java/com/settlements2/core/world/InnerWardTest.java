/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The user's picks of 2026-10-31: every house inside an inner ring wall roofed as a rich ward's (0w.8, RF-1); a tavern at
 * least 64 blocks from every inn (0w.56, LM-2).
 */
class InnerWardTest {
   @Test
   void innerWardsRichAndTavernsApart() {
      int ringed = 0;
      int taverns = 0;
      int near = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1000.0);
         CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3).blocks();
         List<double[]> inns = new ArrayList<>();
         List<double[]> tav = new ArrayList<>();
         for (CityPlan.Plot p : plan.plots()) {
            if (Houses.builds(p) && Houses.ringed(plan, p)) {
               ringed++;
               assertTrue(Houses.RICH.contains(Houses.roofWard(p, true)) || "castle".equals(p.ward()) || "military".equals(p.ward()), "ringed " + p.ward());
            }

            if (p.footprint() != null && "inn".equals(p.landmark())) {
               inns.add(Shapes.centre(p.footprint()));
            }

            if (p.footprint() != null && "tavern".equals(p.landmark())) {
               tav.add(Shapes.centre(p.footprint()));
            }
         }

         // (But a walled town's one tavern inside, where no lot inside is far enough: the user's pick "Inside first".)
         CityPlan.Wall outer = plan.walls().stream().filter(w -> "outer".equals(w.kind())).findFirst().orElse(null);
         long inside = outer == null ? 0 : tav.stream().filter(t -> Shapes.inside(outer.line(), t[0], t[1])).count();
         for (double[] t : tav) {
            taverns++;
            if (inside == 1 && Shapes.inside(outer.line(), t[0], t[1])) {
               continue;
            }

            for (double[] i : inns) {
               near += Math.hypot(t[0] - i[0], t[1] - i[1]) < 64.0 ? 1 : 0;
            }
         }
      }

      System.out.println("InnerWardTest: " + ringed + " houses inside inner rings; " + taverns + " taverns, " + near + " within 64 of an inn");
      assertTrue(ringed > 0, "houses inside an inner ring");
      assertTrue(near == 0, near + " taverns within 64 blocks of an inn");
   }
}
