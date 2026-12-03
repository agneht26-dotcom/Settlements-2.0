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
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The shops' and workshops' trade rooms (docs/SHOPS.md §2.4; user, 2026-10-14: "shop structures like toolsmith etc
 * should resemble a shop structure", the fronts first, then these): the trade's kit along the walls (anvils, bookshelves,
 * packed ice, targets, cloth, stone, logs, second workstations). A plains town's and city's middles.
 */
class ShopKitTest {
   static final Set<Material> KIT = Set.of(Material.ANVIL, Material.BOOKSHELF, Material.PACKED_ICE, Material.IRON_BLOCK, Material.TARGET,
      Material.WOOL_BOLT, Material.FLOWER_POT, Material.STONE_STACK, Material.LOG_STACK);

   @Test
   void tradeRoomsHaveTheirKits() {
      int trades = 0;
      int kitted = 0;
      int pieces = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         int cx0 = Math.floorDiv(b[0], 16);
         int cz0 = Math.floorDiv(b[1], 16);
         List<ChunkWork.Block> blocks = new ArrayList<>();
         int ax = cx0 + (Math.floorDiv(b[2], 16) - cx0) / 3;
         int bx = cx0 + 2 * (Math.floorDiv(b[2], 16) - cx0) / 3;
         int az = cz0 + (Math.floorDiv(b[3], 16) - cz0) / 3;
         int bz = cz0 + 2 * (Math.floorDiv(b[3], 16) - cz0) / 3;
         for (int cx = ax; cx <= bx; cx++) {
            for (int cz = az; cz <= bz; cz++) {
               blocks.addAll(build.chunk(cx, cz, real).blocks);
            }
         }

         for (CityPlan.Plot plot : build.plan.plots()) {
            if (!("shop".equals(plot.use()) || "workshop".equals(plot.use())) || plot.footprint() == null || !Houses.builds(plot)) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            if (box[0] < ax * 16 || box[2] > bx * 16 + 16 || box[1] < az * 16 || box[3] > bz * 16 + 16) {
               continue; // (wholly in the chunks read)
            }

            trades++;
            int here = 0;
            for (ChunkWork.Block k : blocks) {
               if (KIT.contains(k.material()) && Shapes.inside(plot.footprint(), k.x() + 0.5, k.z() + 0.5)) {
                  here++;
               }
            }

            pieces += here;
            kitted += here > 0 ? 1 : 0;
         }
      }

      System.out.println("ShopKitTest: " + trades + " shops and workshops, " + kitted + " with their kit, " + pieces + " pieces");
      assertTrue(trades >= 20, trades + " shops and workshops");
      // (Some trades' kits are barrels, hay, chests and workstations only; the rest show here.)
      assertTrue(kitted >= trades / 2, kitted + " of " + trades + " with their kit");
   }
}
