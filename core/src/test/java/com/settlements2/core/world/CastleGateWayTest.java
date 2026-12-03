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
 * LIST-38 1j.33 (the user 2026-11-14: "no castle gate path or garden in the front" and "very short castle gate path and
 * entrance even though theres enough space"; then "we already have garden on the side of the castle gate path, it was
 * missing"): every castle of the test towns has its way out of the gate (GroundPlan.Way) as long as its room allows, and
 * with it the forecourt garden's avenue (Forecourt, laid along the way).
 */
class CastleGateWayTest {
   @Test
   void everyCastleHasItsGatePathAndGarden() {
      List<String> sweep = new ArrayList<>(List.of("market_town-hills-1", "market_town-hills-2", "market_town-mountain_valley-2", "market_town-coast-1",
         "town-plains-3", "market_town-plains-2", "town-hills-1", "town-plains-1", "city-plains-2", "city-hills-1", "capital-plains-2",
         "town-mountain_valley-2"));
      for (String tier : new String[]{"market_town", "town"}) {
         for (String kind : new String[]{"plains", "hills", "coast", "mountain_valley", "ridge_spur"}) {
            for (int seed = 4; seed <= 6; seed++) {
               sweep.add(tier + "-" + kind + "-" + seed);
            }
         }
      }

      String[] towns = sweep.toArray(new String[0]);
      List<String> bad = new ArrayList<>();
      int castles = 0;
      CastleWalls.prebuiltHere(true);
      try {
         for (String at : towns) {
            String[] p = at.split("-");
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(p[0]), Integer.parseInt(p[2]));
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (Castles c : build.castles()) {
               if (c.gate == null) {
                  continue;
               }

               castles++;
               GroundPlan.Way way = null;
               for (GroundPlan.Way w : build.ground.ways()) {
                  if (!w.inside() && Math.hypot(w.gx() - c.gate[0], w.gz() - c.gate[1]) < 8.0) {
                     way = w;
                  }
               }

               List<double[]> outer = null;
               for (CityPlan.Wall w : build.plan.walls()) {
                  if ("outer".equals(w.kind())) {
                     outer = w.line();
                  }
               }

               Forecourt court = Forecourt.of(c, build.plan, build.ground, build.walls, outer, build.style.climate());
               String what = at + " castle at " + (int)c.gate[0] + ", " + (int)c.gate[1];
               System.out.println("CastleGateWayTest " + what + ": way " + (way == null ? "none" : String.format("%.0f", way.length())) + ", trees " + court.trees.size()
                  + ", fountains " + court.fountains.size());
               if (way == null) {
                  bad.add(what + ": no way out of the gate");
               } else if (way.length() < GroundPlan.APPROACH_MIN) {
                  bad.add(what + ": a way of only " + (int)way.length());
               } else if (court.trees.isEmpty() && court.fountains.isEmpty()) {
                  bad.add(what + ": no garden along the way");
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("CastleGateWayTest: " + castles + " castles, " + bad.size() + " without a gate path and garden: " + bad);
      assertTrue(castles > 0, "castles");
      assertTrue(bad.isEmpty(), bad.toString());
   }
}
