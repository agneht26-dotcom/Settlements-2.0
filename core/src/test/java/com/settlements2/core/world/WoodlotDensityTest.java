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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1m.38 (the user's list of 2026-11-19 morning, "reduce the density of trees on tree farm (the field version, not the
 * structure version)"): a city's woodlots hold a tree (sapling, young tree, full tree or stump) for each WOODLOT_ROOM
 * blocks of their ground or more.
 */
class WoodlotDensityTest {
   /** Woodlot ground per tree, at the least (was about 60 with a tree in each six-block square, now about 100). */
   static final double WOODLOT_ROOM = 80.0;

   @Test
   void woodlotsAreThin() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.CITY, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
      };
      List<CityPlan.Plot> lots = new ArrayList<>();
      for (CityPlan.Plot p : build.plan.plots()) {
         if ("woodlot".equals(p.use())) {
            lots.add(p);
         }
      }

      Map<Long, Integer> tops = new HashMap<>();
      Set<Long> trees = new HashSet<>();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               tops.put(key(c.x(), c.z()), c.y());
            }

            blocks.addAll(work.blocks);
            for (ChunkWork.Tree t : work.trees) {
               trees.add(key(t.x(), t.z()));
            }
         }
      }

      // (A tree's place: a log or sapling straight on the ground, or a real tree.)
      for (ChunkWork.Block k : blocks) {
         Integer y = tops.get(key(k.x(), k.z()));
         boolean sapling = k.material() == Material.CROP && (k.facing() & 15) == Material.CROP_SAPLING;
         if (y != null && k.y() == y + 1 && (sapling || k.material() == Material.DOCK_POST)) {
            trees.add(key(k.x(), k.z()));
         }
      }

      double area = 0.0;
      int count = 0;
      for (CityPlan.Plot p : lots) {
         double[] box = Shapes.box(p.outline());
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               if (Shapes.inside(p.outline(), x + 0.5, z + 0.5) && tops.containsKey(key(x, z))) {
                  area++;
                  count += trees.contains(key(x, z)) ? 1 : 0;
               }
            }
         }
      }

      System.out.println("WoodlotDensityTest: " + lots.size() + " woodlots, " + Math.round(area) + " blocks, " + count + " trees, a tree each "
         + Math.round(count == 0 ? 0 : area / count) + " blocks");
      assertTrue(lots.isEmpty() || count > 0, "no trees in " + lots.size() + " woodlots");
      assertTrue(count == 0 || area / count >= WOODLOT_ROOM, "a tree each " + Math.round(area / count) + " blocks");
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
