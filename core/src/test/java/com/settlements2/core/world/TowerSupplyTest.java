/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "every 8th tower should have bells, and a chest with spyglass and supplies like arrows and bread".
 * About one hollow tower in eight has a bell and a supply chest on its top floor, standing on that floor.
 */
class TowerSupplyTest {
   @Test
   void everyEighthTowerKeepsABellAndSupplies() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int hollow = 0;
      for (WallLayout.Tower t : build.walls.towers) {
         hollow += t.kind() == WallLayout.Kind.STONE && t.radius() >= 2.5 ? 1 : 0;
      }

      List<ChunkWork.Block> blocks = new ArrayList<>();
      Set<Long> chunks = new HashSet<>();
      for (WallLayout.Tower t : build.walls.towers) {
         for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
               int cx = Math.floorDiv((int)Math.floor(t.x()), 16) + a;
               int cz = Math.floorDiv((int)Math.floor(t.z()), 16) + b;
               if (chunks.add(((long)cx << 32) ^ (cz & 0xffffffffL))) {
                  blocks.addAll(build.chunk(cx, cz, real).blocks);
               }
            }
         }
      }

      int bells = 0;
      int chests = 0;
      for (ChunkWork.Block k : blocks) {
         if (k.material() != Material.BELL && k.material() != Material.SUPPLY_CHEST) {
            continue;
         }

         boolean floor = blocks.stream().anyMatch(o -> o.x() == k.x() && o.z() == k.z() && o.y() == k.y() - 1 && o.material() == Material.WALKWAY);
         assertTrue(floor, "a " + k.material() + " on nothing at " + k.x() + " " + k.y() + " " + k.z());
         bells += k.material() == Material.BELL ? 1 : 0;
         chests += k.material() == Material.SUPPLY_CHEST ? 1 : 0;
      }

      System.out.println("TowerSupplyTest: " + hollow + " hollow towers, " + bells + " bells, " + chests + " supply chests");
      int expected = (hollow + ChunkLayout.SUPPLY_EVERY - 1) / ChunkLayout.SUPPLY_EVERY;
      assertTrue(bells >= expected - 1 && bells <= expected, bells + " bells for " + hollow + " towers");
      assertTrue(chests >= expected - 1 && chests <= expected, chests + " supply chests for " + hollow + " towers");
   }
}
