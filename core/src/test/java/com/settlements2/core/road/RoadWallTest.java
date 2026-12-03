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
 * LIST-40 1n.1, 1n.2 and 1n.10 (the user's screenshots of 2026-11-26, "cuttof wall towers wer the road is reaching too
 * close, fix that", "cuttoff wall tower, fix that", "roads going over the moat, fix that"): roads between settlements are
 * routed off the walls, their towers and moats (PlanCost.WALL_KEEP, MOAT_KEEP), and never laid on them
 * (BuildPlan.onWalls in roadKeepsOff). In the 1536 test world (seed 7, as RoadLotTest): the paved blocks of the routed
 * roads that fall on a wall, a tower or a moat (or within a block of one), before and after.
 */
class RoadWallTest {
   @Test
   void roadsKeepOffWallsTowersAndMoats() {
      long seed = 7L;
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = 1536.0;
      Atlas atlas = Atlas.plan(land, seed, o);
      CityPlan[] plans = new CityPlan[atlas.sites.size()];
      GroundPlan[] grounds = new GroundPlan[atlas.sites.size()];
      BuildPlan[] builds = new BuildPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         BuildPlan built = BuildPlan.of(settlement.blocks(atlas.territory(s)), settlement.land(), s.moat(), atlas.territory(s));
         plans[s.id()] = built.plan;
         grounds[s.id()] = built.ground;
         builds[s.id()] = built;
      });
      List<Network.Place> places = new ArrayList<>();
      int walled = 0;
      int moats = 0;
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }

         walled += plans[s.id()].walls().isEmpty() ? 0 : 1;
         moats += s.moat() ? 1 : 0;
      }

      Network n = Network.plan(places, land);
      int[][] count = new int[2][2];
      for (int k = 0; k < 2; k++) {
         PlanCost.WALL_KEEP_ON.set(k == 1);
         try {
            RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, new FutureGround(land, java.util.Arrays.asList(grounds)));
            for (RoadPlan.Trunk t : plan.trunks) {
               if (t.line == null) {
                  continue;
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
                        int px = (int)Math.floor(cx - dz / len * side);
                        int pz = (int)Math.floor(cz + dx / len * side);
                        count[k][0]++;
                        for (BuildPlan b : builds) {
                           if (b != null && !b.plan.walls().isEmpty() && b.onWalls(px, pz) && !b.inGate(px, pz)) {
                              count[k][1]++;
                              break;
                           }
                        }
                     }
                  }
               }
            }
         } finally {
            PlanCost.WALL_KEEP_ON.remove();
         }
      }

      System.out.println("RoadWallTest: " + walled + " walled settlements (" + moats + " with a moat); paved blocks on a wall, tower or moat: before "
         + count[0][1] + " of " + count[0][0] + ", now " + count[1][1] + " of " + count[1][0]);
      assertTrue(count[1][0] > 50_000, "too few roads: " + count[1][0] + " paved blocks");
      assertTrue(count[1][1] < count[0][1] || count[0][1] == 0, "fewer paved blocks on the walls than before");
      assertTrue(count[1][1] <= count[1][0] * 0.0005, count[1][1] + " of " + count[1][0] + " paved blocks on a wall, tower or moat");
   }
}
