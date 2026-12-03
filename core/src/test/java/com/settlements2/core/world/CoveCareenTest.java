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
 * The 2026-11-19 list's 1m.16 (the user: "i think this structure is supposed to placed on the shore very close to water,
 * so place it very close to water, near the dock, and remove the sand ground"): a cove's careening yard at the water, by
 * its pier.
 */
class CoveCareenTest {
   /** How far (blocks) out of its box the water comes nearest, up to 40. */
   static int toWater(SyntheticTerrain land, double[] b) {
      for (int d = 0; d <= 40; d++) {
         for (double x = b[0] - d; x <= b[2] + d; x += 1.0) {
            for (double z = b[1] - d; z <= b[3] + d; z += 1.0) {
               boolean rim = x < b[0] - d + 0.5 || x > b[2] + d - 0.5 || z < b[1] - d + 0.5 || z > b[3] + d - 0.5;
               if (rim && land.water(x + 0.5, z + 0.5)) {
                  return d;
               }
            }
         }
      }

      return 99;
   }

   @Test
   void careenAtTheWater() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      List<Atlas.Site> coves = new ArrayList<>();
      for (long seed : new long[]{42L, 45L, 47L}) {
         coves.addAll(Atlas.plan(land, seed, o).sites.stream().filter(s -> s.tier() == Tier.COVE).toList());
      }

      List<String> rows = new ArrayList<>();
      int yards = 0;
      boolean bad = false;
      for (Atlas.Site site : coves.subList(0, Math.min(6, coves.size()))) {
         CityPlan plan = SettlementPlanner.builtIn().plan(land, site.x(), site.z(), Tier.COVE, site.seed()).blocks();
         double[] pier = null;
         for (CityPlan.Plot p : plan.plots()) {
            if (("pier".equals(p.use()) || "walk".equals(p.use())) && p.footprint() != null) {
               double[] b = Shapes.box(p.footprint());
               pier = new double[]{(b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0};
               break;
            }
         }

         for (CityPlan.Plot p : plan.plots()) {
            if ("pirate_careening_yard".equals(p.landmark()) && p.footprint() != null) {
               double[] b = Shapes.box(p.footprint());
               int water = toWater(land, b);
               double dock = pier == null ? -1.0 : Math.hypot((b[0] + b[2]) / 2.0 - pier[0], (b[1] + b[3]) / 2.0 - pier[1]);
               rows.add(String.format("cove %.0f,%.0f: careening yard %d blocks off the water, %.0f from the pier", site.x(), site.z(), water, dock));
               yards++;
               bad |= water > 4;
            }
         }
      }

      System.out.println("CoveCareenTest: " + yards + " yards" + System.lineSeparator() + String.join(System.lineSeparator(), rows));
      assertTrue(yards >= 1 && !bad, String.join(System.lineSeparator(), rows));
   }
}
