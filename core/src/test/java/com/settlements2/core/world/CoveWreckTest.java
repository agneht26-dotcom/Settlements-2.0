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
 * A cove's wreck not in its pier's line (the user's 2026-11-19 list, 1m.15, "none of the bridges, (villager and pillager)
 * are spawning correctly, they look cuttoff"; at cove 74 the pier and the boardwalk were whole, but the wreck lay out in
 * the water straight past the pier's end, where it read as the pier's broken end): no wreck within WIDEN blocks of the
 * pier's strip carried on REACH blocks along its length.
 */
class CoveWreckTest {
   static final double REACH = 40.0;
   static final double WIDEN = 4.0;

   @Test
   void wreckOffThePiersLine() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      List<Atlas.Site> coves = new ArrayList<>();
      for (long seed : new long[]{42L, 45L, 47L}) {
         coves.addAll(Atlas.plan(land, seed, o).sites.stream().filter(s -> s.tier() == Tier.COVE).toList());
      }

      int both = 0;
      int inLine = 0;
      for (Atlas.Site site : coves) {
         CityPlan plan = SettlementPlanner.builtIn().plan(land, site.x(), site.z(), Tier.COVE, site.seed()).blocks();
         double[] pier = null;
         double[] wreck = null;
         for (CityPlan.Plot p : plan.plots()) {
            if (p.footprint() != null && "pier".equals(p.use())) {
               pier = Shapes.box(p.footprint());
            } else if (p.footprint() != null && "wreck".equals(p.use())) {
               wreck = Shapes.box(p.footprint());
            }
         }

         if (pier == null || wreck == null) {
            continue;
         }

         both++;
         boolean longX = pier[2] - pier[0] > pier[3] - pier[1];
         double[] strip = longX ? new double[]{pier[0] - REACH, pier[1] - WIDEN, pier[2] + REACH, pier[3] + WIDEN}
            : new double[]{pier[0] - WIDEN, pier[1] - REACH, pier[2] + WIDEN, pier[3] + REACH};
         if (wreck[0] < strip[2] && wreck[2] > strip[0] && wreck[1] < strip[3] && wreck[3] > strip[1]) {
            inLine++;
         }
      }

      System.out.println("CoveWreckTest: " + both + " coves with a pier and a wreck, " + inLine + " wrecks in the pier's line");
      assertTrue(both >= 3, "coves: " + both);
      assertTrue(inLine == 0, "wrecks in the pier's line: " + inLine + " of " + both);
   }
}
