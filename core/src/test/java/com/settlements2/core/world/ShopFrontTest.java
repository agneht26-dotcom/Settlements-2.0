/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "shop structures like toolsmith etc should resemble a shop structure with a counter"; the Pattern
 * Book's T-14 (docs/SHOPS.md): most shops have counters on their street face (a slab in the wall, the opening over it
 * open), let-down shutters and canopies outside only where the ground is level, and nothing stands on the block behind a
 * counter (the shopkeeper's).
 */
class ShopFrontTest {
   @Test
   void shopsHaveCounters() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int[] b = build.bounds();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      int shops = 0;
      int fronted = 0;
      int counters = 0;
      int shutters = 0;
      int blocked = 0;
      for (int p = 0; p < build.plan.plots().size(); p++) {
         CityPlan.Plot plot = build.plan.plots().get(p);
         int base = build.ground.terrace(p);
         if (!Houses.builds(plot) || !"shop".equals(plot.use()) || TradeBuildings.templated(build, p) || build.moatPlots.contains(p) || base == Integer.MIN_VALUE) {
            continue;
         }

         double[] box = Shapes.box(plot.footprint());
         int mine = 0;
         for (int x = (int)Math.floor(box[0]) - 1; x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]) - 1; z <= (int)Math.ceil(box[3]); z++) {
               ChunkWork.Block k = at.get(GateStepTest.key(x, base + 1, z));
               if (k != null && k.material() == Material.COUNTER && Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
                  mine++;
                  // The opening over it, and nothing on the shopkeeper's block behind it (inside).
                  assertTrue(at.get(GateStepTest.key(x, base + 2, z)) == null, "the opening over the counter at " + x + " " + (base + 1) + " " + z);
                  for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     int ix = x + n[0];
                     int iz = z + n[1];
                     ChunkWork.Block floor = at.get(GateStepTest.key(ix, base, iz));
                     ChunkWork.Block on = at.get(GateStepTest.key(ix, base + 1, iz));
                     if (floor != null && floor.material() == Material.HOUSE_FLOOR && on != null && on.material() != Material.COUNTER
                        && on.material() != Material.HOUSE_POST && on.material() != Material.HOUSE_POST_RICH && on.material() != Material.HOUSE_WALL && on.material() != Material.HOUSE_WALL_RICH
                        && on.material() != Material.HOUSE_WALL_POOR && on.material() != Material.HOUSE_UPPER && on.material() != Material.HOUSE_UPPER_RICH && on.material() != Material.HOUSE_UPPER_POOR
                        && on.material() != Material.PLASTER
                        && on.material() != Material.DOOR_LOWER && on.material() != Material.STAIR_WOOD && on.material() != Material.LADDER
                        && on.material() != Material.PLINTH) {
                        blocked++;
                        System.out.println("ShopFrontTest blocked counter " + x + " " + (base + 1) + " " + z + ": " + on);
                     }
                  }
               }

               ChunkWork.Block s = at.get(GateStepTest.key(x, base + 1, z));
               // (Not on another lot: a neighbour's shutters, a tavern's next door, are not this shop's.)
               if (s != null && s.material() == Material.SHUTTER) {
                  boolean other = false;
                  for (int q = 0; q < build.plan.plots().size() && !other; q++) {
                     other = q != p && Shapes.inside(build.plan.plots().get(q).outline(), x + 0.5, z + 0.5);
                  }

                  shutters += other ? 0 : 1;
               }
            }
         }

         shops++;
         fronted += mine > 0 ? 1 : 0;
         counters += mine;
      }

      System.out.println("ShopFrontTest: " + shops + " shops, " + fronted + " with counters (" + counters + " counters, " + shutters + " shutters let down), "
         + blocked + " with something behind them");
      assertTrue(shops >= 20, shops + " shops");
      assertTrue(fronted >= shops * 0.8, fronted + " of " + shops + " shops with a counter");
      assertTrue(shutters <= counters && shutters >= counters / 2, shutters + " shutters for " + counters + " counters");
      assertTrue(blocked == 0, blocked + " counters with something behind them");
   }
}
