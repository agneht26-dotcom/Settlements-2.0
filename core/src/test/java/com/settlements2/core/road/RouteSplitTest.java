/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.GroundPlan;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40's batch (the user's pick "Keep working first", docs/picks/capital-suburb-road-2026-11-28.json): in the 1024 test
 * world (seed 7) the one-gate capital's village lane runs 1700 blocks round it to its gate road's end in its suburb; its
 * fine search gave up at its cap (and at 8 times it) and the coarse line was kept, paved over 38 points of the suburb's
 * lots. A capped fine search is now halved along its coarse line (Route.SPLIT_ON): every road keeps its fine route and
 * none runs deep in a lot. (Since the atlas's sea and river rules of 2026-11-29 seed 7's world keeps every fine route
 * with the switch off; seed 8's, a capital, a village and a hamlet as seed 7's were, has a road left on its coarse line.)
 */
class RouteSplitTest {
   @Test
   void cappedSearchesHalved() {
      long seed = 8L;
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = 1024.0;
      Atlas atlas = Atlas.plan(land, seed, o);
      CityPlan[] plans = new CityPlan[atlas.sites.size()];
      GroundPlan[] grounds = new GroundPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         plans[s.id()] = settlement.blocks(atlas.territory(s));
         grounds[s.id()] = BuildPlan.of(plans[s.id()], settlement.land(), s.moat(), atlas.territory(s)).ground;
      });
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      int[][] count = new int[2][2];
      long[] ms = new long[2];
      for (int k = 0; k < 2; k++) {
         Route.SPLIT_ON.set(k == 1);
         try {
            long t0 = System.nanoTime();
            RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, new FutureGround(land, java.util.Arrays.asList(grounds)));
            ms[k] = (System.nanoTime() - t0) / 1_000_000L;
            for (RoadPlan.Trunk t : plan.trunks) {
               if (t.line == null || t.rough) {
                  continue;
               }

               // (The fine search's moves are at most 3 cells of 4 blocks; the coarse one's 16 a cell.)
               for (int i = 0; i + 1 < t.route.size(); i++) {
                  if (Math.hypot(t.route.get(i + 1)[0] - t.route.get(i)[0], t.route.get(i + 1)[1] - t.route.get(i)[1]) > 18.0) {
                     count[k][0]++;
                     break;
                  }
               }

               for (int i = 0; i < t.line.size(); i++) {
                  double x = t.line.x[i];
                  double z = t.line.z[i];
                  for (Atlas.Site s : atlas.sites) {
                     PlanCost c = plan.cost(s.id());
                     if (c != null && c.closed(x, z) && c.closed(x + 4, z) && c.closed(x - 4, z) && c.closed(x, z + 4) && c.closed(x, z - 4)) {
                        count[k][1]++;
                     }
                  }
               }
            }
         } finally {
            Route.SPLIT_ON.remove();
         }
      }

      System.out.println("RouteSplitTest: roads on the coarse line " + count[0][0] + " -> " + count[1][0] + ", points deep in a lot " + count[0][1] + " -> "
         + count[1][1] + "; routed in " + ms[0] + " -> " + ms[1] + " ms");
      assertTrue(count[0][0] > 0, "no road kept its coarse line with the switch off: the test shows nothing");
      assertEquals(0, count[1][0], "roads on the coarse line");
      assertEquals(0, count[1][1], "points deep in a lot");
   }
}
