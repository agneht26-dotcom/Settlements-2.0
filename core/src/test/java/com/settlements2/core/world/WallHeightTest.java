/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The user's 29th list, 1a.25: "there snould be a minimum height for all walls, like 8, this is cos there are some walls
 * soo close to the ground" (the pick "Stone walls only": market towns' and towns' stone walls 8, palisades 5). The
 * market towns' and towns' outer stone walls on plains, hills and a valley, measured every two blocks along from the
 * ground beside them, outside and in the town: how often a wall stands less than 6 and 8 over it, and the lowest.
 */
class WallHeightTest {
   @Test
   void stoneWallsStandEightOverTheirGround() {
      Map<String, int[]> n = new TreeMap<>();
      double[] lowest = {Double.MAX_VALUE, Double.MAX_VALUE};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         for (Kind kind : new Kind[]{Kind.PLAINS, Kind.HILLS, Kind.MOUNTAIN_VALLEY}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               WallLayout w = build.walls;
               for (WallLayout.Piece p : w.pieces) {
                  if (p.kind() != WallLayout.Kind.STONE || !w.isOuter(p)) {
                     continue;
                  }

                  double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
                  for (double t = 1.0; t < len - 1.0; t += 2.0) {
                     double x = p.ax() + (p.bx() - p.ax()) * t / len;
                     double z = p.az() + (p.bz() - p.az()) * t / len;
                     for (int side = 0; side < 2; side++) {
                        double s = (side == 0 ? 1.0 : -1.0) * (p.half() + 2.0);
                        double gx = x + p.ox() * s;
                        double gz = z + p.oz() * s;
                        if (terrain.water(gx, gz)) {
                           continue;
                        }

                        double ground = build.ground.covers(gx, gz) ? build.ground.target(gx, gz) : terrain.height(gx, gz);
                        double over = p.top() - ground;
                        int[] c = n.computeIfAbsent((side == 0 ? "outside " : "town side ") + tier.id, k -> new int[3]);
                        c[0]++;
                        c[1] += over < 6.0 ? 1 : 0;
                        c[2] += over < WallLayout.MIN_STONE - 0.5 ? 1 : 0;
                        lowest[side] = Math.min(lowest[side], over);
                     }
                  }
               }
            }
         }
      }

      StringBuilder told = new StringBuilder();
      n.forEach((k, c) -> told.append(String.format(" %s: %d samples, %d under 6, %d under 8;", k, c[0], c[1], c[2])));
      told.append(String.format(" lowest outside %.1f, town side %.1f", lowest[0], lowest[1]));
      System.out.println("WallHeightTest:" + told);
      assertTrue(WallLayout.profile("outer", "market_town").height() >= WallLayout.MIN_STONE && WallLayout.profile("outer", "town").height() >= WallLayout.MIN_STONE,
         "stone walls under " + WallLayout.MIN_STONE);
   }
}
