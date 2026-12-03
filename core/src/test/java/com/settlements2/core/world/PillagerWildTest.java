/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The user's 35th list, 1g.5 ("actualy dont remove natural things like trees and grass in pillager settlements"): on a
 * pillagers' site the decoration keeps the world's trees and plants wherever BuildPlan.pillagerWild says so, which is
 * much of the site's ground but never a building's footprint, a wall or a way; a villagers' town is never wild.
 */
class PillagerWildTest {
   @Test
   void theLandKeepsItsTreesAndGrass() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
      for (String id : new String[]{"hideout", "fortress", "citadel"}) {
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(id), 1L);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         assertTrue(build.pillagers(), id + " is a pillagers' site");
         int[] b = build.bounds();
         int covered = 0;
         int wild = 0;
         int wrong = 0;
         for (int x = b[0]; x <= b[2]; x += 3) {
            for (int z = b[1]; z <= b[3]; z += 3) {
               double px = x + 0.5;
               double pz = z + 0.5;
               if (!build.ground.covers(px, pz)) {
                  continue;
               }

               covered++;
               if (!build.pillagerWild(px, pz, BuildPlan.WILD_PLANTS)) {
                  continue;
               }

               wild++;
               // Never in a building nor on a way's middle line.
               wrong += build.inBuilding(x, z) ? 1 : 0;
               for (List<double[]> way : build.plan.streets()) {
                  wrong += way.size() >= 2 && Shapes.polyline(px, pz, way) < 1.0 ? 1 : 0;
               }

               // Trees keep further off than plants.
               wrong += build.pillagerWild(px, pz, BuildPlan.WILD_TREES) && !build.pillagerWild(px, pz, BuildPlan.WILD_PLANTS) ? 1 : 0;
            }
         }

         System.out.println("PillagerWildTest: " + id + " " + wild + " of " + covered + " points of its ground keep the land's plants, " + wrong + " wrong");
         assertTrue(wild > covered / 4, id + ": only " + wild + " of " + covered + " wild");
         assertTrue(wild < covered, id + ": its buildings and ways kept clear");
         assertTrue(wrong == 0, id + ": " + wrong + " wild points in buildings or on ways");
      }

      var town = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 1L);
      BuildPlan build = BuildPlan.of(town.blocks(), town.land());
      assertFalse(build.pillagers(), "a villagers' town is not a pillagers' site");
      assertFalse(build.pillagerWild(0.5, 0.5, BuildPlan.WILD_PLANTS), "a villagers' town is never wild");
   }
}
