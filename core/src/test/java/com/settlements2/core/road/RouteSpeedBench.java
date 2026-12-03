/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The road planner's speed (the user, 2026-11-13: "the road planning was too slow, i didnt generate a world"): a
 * synthetic world's roads routed with the band round the settlements they do not join, as the game routes them; prints
 * the time, the slowest roads and a hash of every route (the same hash before and after a speed change: the same roads).
 *
 *    ./gradlew :core:castleBench --tests "*RouteSpeedBench" -Ps2.bench=1536
 */
@Tag("bench")
class RouteSpeedBench {
   @Test
   void routeTheRoads() {
      long seed = 7L;
      double half = Double.parseDouble(System.getProperty("s2.bench", "").isEmpty() ? "1024" : System.getProperty("s2.bench"));
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas atlas = Atlas.plan(land, seed, o);
      com.settlements2.core.city.CityPlan[] plans = new com.settlements2.core.city.CityPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         plans[s.id()] = settlement.blocks(atlas.territory(s));
      });
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      long t0 = System.nanoTime();
      RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, null, PlanCost.BAND_FACTOR, List.of());
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      long hash = 1125899906842597L;
      long sum = 0L;
      int tried = 0;
      int near = 0;
      List<RoadPlan.Trunk> slow = new ArrayList<>();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t == null) {
            continue;
         }

         slow.add(t);
         sum += t.nanos;
         tried += t.tried ? 1 : 0;
         near += t.near ? 1 : 0;
         hash = 31L * hash + t.road;
         for (double[] p : t.route) {
            hash = 31L * hash + Double.doubleToLongBits(p[0]);
            hash = 31L * hash + Double.doubleToLongBits(p[1]);
         }
      }

      slow.sort((a, b) -> Long.compare(b.nanos, a.nanos));
      StringBuilder top = new StringBuilder();
      for (int k = 0; k < Math.min(8, slow.size()); k++) {
         RoadPlan.Trunk t = slow.get(k);
         top.append(String.format(" %s#%d %.1f s (%.0f long%s%s)", t.cls, t.road, t.nanos / 1e9, Math.hypot(t.to[0] - t.from[0], t.to[1] - t.from[1]), t.tried ? ", searched round" : "",
            t.near ? ", no way round" : ""));
      }

      System.out.println("RouteSpeedBench: half " + (int)half + ", " + n.roads.size() + " roads routed in " + ms + " ms on 8 threads (" + sum / 1_000_000L + " ms on all threads); searched round "
         + tried + ", no way round " + near + "; routes hash " + Long.toHexString(hash));
      System.out.println("RouteSpeedBench slowest:" + top);
   }
}
