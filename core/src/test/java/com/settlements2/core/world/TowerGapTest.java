/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14 (asked about the screenshot at 14048 175 8273): a house pressed against a gate tower, its roof over the
 * gate's court. No building stands within a block of a stone tower's shell (the planner keeps two: Squaring.WALL_GAP),
 * gate towers too; towns, cities and capitals on plains and hills.
 */
class TowerGapTest {
   @Test
   void housesKeepClearOfTowers() {
      int towers = 0;
      int close = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(land, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (WallLayout.Tower t : build.walls.towers) {
                  if (t.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  towers++;
                  for (CityPlan.Plot p : build.plan.plots()) {
                     if (!Houses.builds(p)) {
                        continue;
                     }

                     double d = distance(p.footprint(), t.x(), t.z());
                     if (d < t.radius() + 1.0) {
                        close++;
                        if (where.length() < 1500) {
                           where.append(String.format("%n  %s %s/%d: a %s %.1f from the tower at %.0f, %.0f (radius %.1f)", tier, land, seed, p.use(), d, t.x(), t.z(), t.radius()));
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("TowerGapTest: " + towers + " towers, " + close + " buildings within a block of one" + where);
      assertTrue(towers >= 100, towers + " towers");
      assertTrue(close == 0, close + " buildings within a block of a tower:" + where);
   }

   /** The distance from a point to a polygon (0 inside). */
   static double distance(List<double[]> poly, double x, double z) {
      if (Shapes.inside(poly, x, z)) {
         return 0.0;
      }

      return Shapes.edge(x, z, poly);
   }
}
