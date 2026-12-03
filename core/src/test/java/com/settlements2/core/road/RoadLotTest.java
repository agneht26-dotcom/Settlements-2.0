/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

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
 * 1m.72 (the user's screenshots of 2026-11-20, "roads are broken and obstructed by structures"; the user's pick "A: Keep
 * width off lots"): roads between settlements are routed with their whole paved width off the settlements' lots (which
 * roads never pave, so a road over one was broken there), round the outskirts where they can. In the 1536 test world
 * (seed 7) 1803 of 102035 paved blocks fell on lots before (1.8%: the capital's roads along its suburb's lanes, a
 * village's houses, a market town's inn), 222 after, mostly where a landmark's path reaches the lane a road follows.
 * Every road also keeps its fine route (a closed squeeze had left the capital's roads without one, on the coarse line).
 * The kingdoms (1h.3, 2026-11-25) changed this world's sites: a village's lane ran along the one-gate capital's suburb
 * lanes to its gate road's end, 562 of 80387 on lots; with the user's pick "Roads go round" (RoadPlan.squeezeAway) 242 of
 * 82507, the roads 2.6% longer.
 */
class RoadLotTest {
   @Test
   void roadsKeepTheirWidthOffLots() {
      long seed = 7L;
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = 1536.0;
      Atlas atlas = Atlas.plan(land, seed, o);
      CityPlan[] plans = new CityPlan[atlas.sites.size()];
      GroundPlan[] grounds = new GroundPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         BuildPlan built = BuildPlan.of(settlement.blocks(atlas.territory(s)), settlement.land(), s.moat(), atlas.territory(s));
         plans[s.id()] = built.plan;
         grounds[s.id()] = built.ground;
      });
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, new FutureGround(land, java.util.Arrays.asList(grounds)));
      int blocks = 0;
      int onLots = 0;
      List<String> coarse = new ArrayList<>();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            continue;
         }

         // (The fine search's moves are at most 3 cells of 4 blocks; the coarse one's 16 a cell. A road found only on
         // rough cells, LIST-40 1n.16's search again after one that gave up at its cap, has no fine route by design: it
         // was not built at all before.)
         for (int i = 0; !t.rough && i + 1 < t.route.size(); i++) {
            if (Math.hypot(t.route.get(i + 1)[0] - t.route.get(i)[0], t.route.get(i + 1)[1] - t.route.get(i)[1]) > 18.0) {
               coarse.add(t.cls + " road " + t.road);
               break;
            }
         }

         double hw = t.cls.width / 2.0;
         for (int i = 0; i + 1 < t.line.size(); i++) {
            double dx = t.line.x[i + 1] - t.line.x[i];
            double dz = t.line.z[i + 1] - t.line.z[i];
            double len = Math.hypot(dx, dz);
            for (double s = 0.0; len > 1e-9 && s < len; s += 1.0) {
               double cx = t.line.x[i] + dx * s / len;
               double cz = t.line.z[i] + dz * s / len;
               for (double side = -hw + 0.5; side <= hw - 0.5; side += 1.0) {
                  double px = cx - dz / len * side;
                  double pz = cz + dx / len * side;
                  blocks++;
                  for (int k = 0; k < plans.length; k++) {
                     if (plans[k] != null && grounds[k].covers(px, pz) && grounds[k].kind(px, pz) == GroundPlan.LOT) {
                        onLots++;
                        break;
                     }
                  }
               }
            }
         }
      }

      System.out.println("RoadLotTest: " + plan.trunks.length + " roads; " + onLots + " of " + blocks + " paved blocks on a lot (was 1803 of 102035); coarse routes " + coarse);
      assertTrue(coarse.isEmpty(), "roads on the coarse line (their fine search failed): " + coarse);
      assertTrue(blocks > 50_000, "too few roads: " + blocks + " paved blocks");
      assertTrue(onLots <= blocks * 0.004, onLots + " of " + blocks + " paved blocks on a lot (was 1.8%)");
   }
}
