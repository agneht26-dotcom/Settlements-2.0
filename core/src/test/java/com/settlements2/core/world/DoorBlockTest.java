/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * No door blocked by furniture (the user's screenshot of 2026-10-18, "second door blocked by furnitures": a furnace
 * before a farmhouse's door): the blocks before and behind every door, at its foot, hold no furniture.
 */
class DoorBlockTest {
   private static final Set<Material> FURNITURE = java.util.EnumSet.of(Material.FURNACE, Material.WORKSTATION, Material.CHEST, Material.BARREL,
      Material.CRAFTING_TABLE, Material.BED_HEAD, Material.BED_FOOT, Material.TABLE, Material.BOOKSHELF, Material.HAY, Material.ANVIL, Material.CAMPFIRE);

   @Test
   void doorsAreFree() {
      Map<String, Integer> n = new TreeMap<>();
      StringBuilder where = new StringBuilder();
      int doors = 0;
      int blocked = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(seed % 2 == 0 ? SyntheticTerrain.Kind.HILLS : SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  }
               }
            }

            int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            for (ChunkWork.Block k : at.values()) {
               if (k.material() != Material.DOOR_LOWER || k.facing() < 0) {
                  continue;
               }

               doors++;
               int f = k.facing() & 3;
               boolean bad = false;
               for (int s : new int[]{1, -1}) {
                  ChunkWork.Block o = at.get(GateStepTest.key(k.x() + ways[f][0] * s, k.y(), k.z() + ways[f][1] * s));
                  if (o != null && FURNITURE.contains(o.material())) {
                     bad = true;
                     n.merge(o.material().name() + (s > 0 ? " outside" : " inside"), 1, Integer::sum);
                     if (where.length() < 400) {
                        where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(" f").append(f);
                     }
                  }
               }

               blocked += bad ? 1 : 0;
            }
         }
      }

      System.out.println("DoorBlockTest: " + blocked + " of " + doors + " doors blocked: " + n);
      assertTrue(blocked == 0, blocked + " of " + doors + " doors blocked by furniture: " + n + where);
   }
}
