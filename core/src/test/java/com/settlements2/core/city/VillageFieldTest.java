/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "farm-related settlements have far more farms than others". A village's and a farmstead's fields
 * reach the edge of their land (their outer parcels were dropped whole where they crossed it).
 */
class VillageFieldTest {
   static double area(List<double[]> o) {
      double a = 0.0;
      for (int i = 0; i < o.size(); i++) {
         double[] p = o.get(i);
         double[] q = o.get((i + 1) % o.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return Math.abs(a) / 2.0;
   }

   /** The fields' area (square blocks) round a settlement, three seeds on plains. */
   static double fields(Tier tier) {
      double sum = 0.0;
      for (long seed : new long[]{3, 5, 8}) {
         CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0), 0, 0, tier, seed).blocks();
         for (CityPlan.Plot p : plan.plots()) {
            // (Woodlots too: parcels that were fields, the land used all the same.)
            sum += "field".equals(p.use()) || "woodlot".equals(p.use()) ? area(p.outline()) : 0.0;
         }
      }

      return sum;
   }

   @Test
   void villagesAndFarmsteadsAreFarmedToTheEdgeOfTheirLand() {
      double hamlets = fields(Tier.HAMLET);
      double villages = fields(Tier.VILLAGE);
      System.out.println("VillageFieldTest: fields of three farmsteads " + (int)hamlets + ", three villages " + (int)villages + " square blocks");
      // (Before: 70,256 and 202,783. Since 2026-10-29 a village's windmill owns its sails' whole sweep, about 4,000 square
      // blocks that were fields: 235,000 became 220,000.)
      // (Since 2026-10-29 a farmstead has a well and a latrine, the user's pick "hamlets", on lots that were its own:
      // 95,000 became 92,400.)
      // (Since 2026-10-31 a village's and a farmstead's land reaches 30% further, the user's 0y.35 pick "Wider farm ring":
      // 92,400 became 213,000, and the villages' 205,500 became 460,000.)
      assertTrue(hamlets >= 190000.0, (int)hamlets + " square blocks of fields round three farmsteads");
      // (Since 2026-10-31 a farmer's farmstead at each village's edge, a shepherd's at the big one's, out among the fields,
      // the user's pick "Farms out, library in": 220,000 became 205,500.)
      assertTrue(villages >= 400000.0, (int)villages + " square blocks of fields round three villages");
   }
}
