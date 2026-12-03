/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * Walls and bridges (BR-12, the user's pick of 2026-10-17; their screenshots "broken up bridge" and "wierd shaped
 * bridge, walls shouldnt make or turn into bridges"): no wall's line passes under a raised bridge; the wall is cut back
 * from its sides with a tower closing each end (WallLayout.clearBridges). Found before: 17 of 21 bridges in river towns,
 * cities and capitals crossed by a wall.
 */
class BridgeWallTest {
   @Test
   void noWallUnderARaisedBridge() {
      int bridges = 0;
      int crossed = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 3; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (StreetLayout.Bridge b : build.streets.bridges) {
               bridges++;
               boolean hit = false;
               for (int i = 0; i < b.line().size() && !hit; i++) {
                  double[] p = b.line().get(i);
                  boolean wet = terrain.water(p[0], p[1]);
                  double ground = build.ground.covers(p[0], p[1]) && !wet ? build.ground.target(p[0], p[1]) : terrain.height(p[0], p[1]);
                  if (b.heights()[i] - ground < 1.0 && !wet) {
                     continue;
                  }

                  for (WallLayout.Piece pc : build.walls.pieces) {
                     double vx = pc.bx() - pc.ax();
                     double vz = pc.bz() - pc.az();
                     double len2 = vx * vx + vz * vz;
                     double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((p[0] - pc.ax()) * vx + (p[1] - pc.az()) * vz) / len2));
                     if (Math.hypot(p[0] - pc.ax() - vx * t, p[1] - pc.az() - vz * t) <= pc.half() + 0.5) {
                        hit = true;
                        where.append(' ').append(tier).append(' ').append(seed).append(" at ").append((int)p[0]).append(", ").append((int)p[1]).append(';');
                     }
                  }
               }

               crossed += hit ? 1 : 0;
            }
         }
      }

      System.out.println("BridgeWallTest: " + bridges + " bridges, " + crossed + " with a wall under them" + where);
      assertTrue(bridges >= 15, bridges + " bridges");
      assertTrue(crossed == 0, crossed + " bridges with a wall under them:" + where);
   }
}
