/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.14 (the user: "all settlement gate path should get 1 atleast 1 road connected to it"): plans a
 * world's settlements and its roads, and counts the gate roads' far ends that no road leaves from (before the spurs and
 * after them).
 */
class GateSpurTest {
   @Test
   void everyGateRoadHasARoad() {
      int before = 0;
      int after = 0;
      int total = 0;
      int spurs = 0;
      StringBuilder out = new StringBuilder();
      for (long seed : new long[]{7L, 11L}) {
         SyntheticWorld land = new SyntheticWorld(seed);
         Atlas.Options o = new Atlas.Options();
         o.half = 1024.0;
         Atlas atlas = Atlas.plan(land, seed, o);
         CityPlan[] plans = new CityPlan[atlas.sites.size()];
         com.settlements2.core.world.GroundPlan[] grounds = new com.settlements2.core.world.GroundPlan[atlas.sites.size()];
         atlas.sites.parallelStream().forEach(s -> {
            var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
            plans[s.id()] = settlement.blocks(atlas.territory(s));
            grounds[s.id()] = com.settlements2.core.world.BuildPlan.of(plans[s.id()], settlement.land(), s.moat(), atlas.territory(s)).ground;
         });
         List<Network.Place> places = new ArrayList<>();
         for (Atlas.Site s : atlas.sites) {
            RoadClass c = Network.classOf(s.tier());
            if (c != null) {
               places.add(new Network.Place(s.id(), s.x(), s.z(), c));
            }
         }

         Network n = Network.plan(places, land);
         FutureGround future = new FutureGround(land, java.util.Arrays.asList(grounds));
         RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, future);
         List<RoadLine> lines = new ArrayList<>();
         for (RoadPlan.Trunk t : plan.trunks) {
            if (t != null && t.line != null && t.cls != RoadClass.PILLAGER) {
               lines.add(t.line);
            }
         }

         List<RoadLine> made = plan.gateSpurs(8);
         // (The same on one thread.)
         assertEquals(made.size(), plan.gateSpurs(1).size(), "spurs on one thread");
         List<RoadLine> withSpurs = new ArrayList<>(lines);
         withSpurs.addAll(made);
         int b = 0;
         int a = 0;
         int t = 0;
         for (Atlas.Site s : atlas.sites) {
            if (Network.classOf(s.tier()) == null || plans[s.id()].roads().isEmpty()) {
               continue;
            }

            for (double[] e : PlanCost.ends(plans[s.id()])) {
               t++;
               b += RoadPlan.leaves(e, lines) ? 0 : 1;
               a += RoadPlan.leaves(e, withSpurs) ? 0 : 1;
            }
         }

         out.append(String.format("seed %d: %d sites, %d gate roads, %d with no road leaving them, %d spurs made, %d still with none%n", seed, atlas.sites.size(), t, b,
            made.size(), a));
         before += b;
         after += a;
         total += t;
         spurs += made.size();
      }

      System.out.print("GateSpurTest: " + out + "total " + total + " gate roads, no road before " + before + ", after " + after + " (" + spurs + " spurs)\n");
      assertEquals(0, after, "gate roads with no road leaving them");
   }
}
