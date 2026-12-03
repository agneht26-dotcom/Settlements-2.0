/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 1m list's 1m.20 (the user 2026-11-19, -200293 202 557437, "unusualy tall wall on a pillager settlement"; in the save
 * a stone gate's twin towers at the foot of a wall climbing a hill stood 68 over the gate's floor, the wall beside them
 * 10 high): a stone gatehouse takes the stepped wall's top by its gate, not its whole stretch's highest. Stone gates of
 * towns, cities and pillagers' fortresses and citadels on rising land: their towers' tops over the gate's floor, with
 * and without the rule.
 */
class GateTowerHeightTest {
   /**
    * The most a gate's tower may stand over its floor: a wall's profile (up to 10), the rise (6), and up to a dozen the
    * land climbs by it on the steepest slope here (one in three; before, up to 41).
    */
   static final int MOST = 28;

   @Test
   void gateTowersStandByTheirWall() {
      int[] gates = new int[1];
      List<String> before = this.tall(false, gates);
      List<String> after = this.tall(true, gates);
      System.out.println("GateTowerHeightTest: " + gates[0] / 2 + " stone gates; towers over " + MOST + " above the floor: " + before.size()
         + " before " + before + ", " + after.size() + " now " + after);
      assertEquals(List.of(), after);
   }

   /** Land rising `slope` a block eastward (and a little northward by the seed), a hillside as the save's. */
   static com.settlements2.core.terrain.TerrainSource slope(double slope, int seed) {
      return new com.settlements2.core.terrain.TerrainSource() {
         @Override
         public double height(double x, double z) {
            return 80.0 + slope * x + slope * 0.3 * seed * z + 3.0 * Math.sin(x / 37.0) * Math.cos(z / 29.0);
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
   }

   private List<String> tall(boolean local, int[] gates) {
      WallLayout.GATE_LOCAL.set(local);
      List<String> tall = new ArrayList<>();
      try {
         for (String tier : new String[]{"town", "city", "fortress", "citadel"}) {
            for (double slope : new double[]{0.12, 0.2, 0.3}) {
               for (int seed = 1; seed <= 2; seed++) {
                  String kind = "slope" + slope;
                  com.settlements2.core.terrain.TerrainSource terrain = slope(slope, seed);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  for (WallLayout.Gate g : build.walls.gates) {
                     if (g.kind() != WallLayout.Kind.STONE) {
                        continue;
                     }

                     gates[0]++;
                     int high = Integer.MIN_VALUE;
                     for (WallLayout.Tower t : build.walls.towers) {
                        if (t.kind() == WallLayout.Kind.STONE && Math.hypot(t.x() - g.x(), t.z() - g.z()) <= g.half() + t.radius() + 1.5) {
                           high = Math.max(high, t.top());
                        }
                     }

                     if (high != Integer.MIN_VALUE && high - g.floor() > MOST) {
                        tall.add(tier + "-" + kind + "-" + seed + " " + Math.round(g.x()) + "," + Math.round(g.z()) + ": " + (high - g.floor()));
                     }
                  }
               }
            }
         }
      } finally {
         WallLayout.GATE_LOCAL.remove();
      }

      return tall;
   }
}
