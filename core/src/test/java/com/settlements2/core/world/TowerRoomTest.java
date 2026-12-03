/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's tenth list, item 7 (2026-10-14: "the ground floor of a wall and gate tower should be flat, and should have
 * the same procedural furniture system that structures get"): a guard room on the ground floor of the hollow towers (a
 * bed, a table with its chair, a chest, barrels), none of it on the ladder or another block. A plains town and city.
 */
class TowerRoomTest {
   static final Set<Material> FURNITURE = Set.of(Material.BED_HEAD, Material.BED_FOOT, Material.TABLE, Material.CHEST, Material.BARREL);

   @Test
   void towersHaveGuardRooms() {
      int hollow = 0;
      int furnished = 0;
      int clashes = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, List<ChunkWork.Block>> at = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.computeIfAbsent(GateStepTest.key(k.x(), k.y(), k.z()), q -> new ArrayList<>()).add(k);
               }
            }
         }

         for (WallLayout.Tower t : build.walls.towers) {
            if (t.radius() < 2.5 || t.kind() != WallLayout.Kind.STONE) {
               continue;
            }

            hollow++;
            boolean any = false;
            int r = (int)Math.ceil(t.radius());
            for (int x = (int)Math.floor(t.x()) - r; x <= (int)Math.floor(t.x()) + r; x++) {
               for (int z = (int)Math.floor(t.z()) - r; z <= (int)Math.floor(t.z()) + r; z++) {
                  if (Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) >= t.radius() - 1.0) {
                     continue;
                  }

                  for (int y = t.top() - 60; y <= t.top(); y++) {
                     List<ChunkWork.Block> here = at.get(GateStepTest.key(x, y, z));
                     if (here == null) {
                        continue;
                     }

                     boolean thing = here.stream().anyMatch(k -> FURNITURE.contains(k.material()));
                     any |= thing;
                     clashes += thing && here.size() > 1 ? 1 : 0;
                  }
               }
            }

            furnished += any ? 1 : 0;
         }
      }

      System.out.println("TowerRoomTest: " + hollow + " hollow towers, " + furnished + " with a guard room, " + clashes + " pieces sharing a block");
      assertTrue(furnished >= hollow / 3, furnished + " of " + hollow + " hollow towers furnished");
      assertTrue(clashes == 0, clashes + " furniture pieces sharing a block");
   }
}
