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
import org.junit.jupiter.api.Test;

/**
 * A torch over the walk doors of the wall towers (the user, 2026-10-29, 0y.32): every wall torch hangs on a solid block,
 * the two blocks under it (the way through the door) are free, and a door stands within two blocks behind it. In a
 * plains town and city.
 */
class DoorTorchTest {
   @Test
   void torchesOverTowerDoors() {
      int torches = 0;
      int good = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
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

         for (ChunkWork.Block k : at.values()) {
            if (k.material() != Material.WALL_TORCH) {
               continue;
            }

            torches++;
            int f = k.facing() & 3;
            int dx = f == 1 ? 1 : f == 3 ? -1 : 0;
            int dz = f == 2 ? 1 : f == 0 ? -1 : 0;
            ChunkWork.Block back = at.get(GateStepTest.key(k.x() - dx, k.y(), k.z() - dz));
            boolean hung = back != null && back.shape() == Material.Shape.FULL && back.material() != Material.WALL_TORCH;
            boolean free = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z())) == null && at.get(GateStepTest.key(k.x(), k.y() - 2, k.z())) == null;
            boolean door = false;
            for (int m = 1; m <= 2; m++) {
               ChunkWork.Block d = at.get(GateStepTest.key(k.x() - dx * m, k.y() - 1, k.z() - dz * m));
               door |= d != null && d.material() == Material.DOOR_UPPER;
            }

            good += hung && free && door ? 1 : 0;
            if (!(hung && free && door) && where.length() < 600) {
               where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(hung ? "" : " unhung " + back)
                  .append(free ? "" : " blocked").append(door ? "" : " no-door");
            }
         }
      }

      System.out.println("DoorTorchTest: " + torches + " torches over tower doors, " + good + " hung over a door with the way free");
      assertTrue(torches >= 20, torches + " torches over tower doors");
      assertTrue(good == torches, good + " of " + torches + " torches right:" + where);
   }
}
