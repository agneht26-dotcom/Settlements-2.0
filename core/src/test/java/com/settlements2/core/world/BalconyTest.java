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
 * The Pattern Book's T-15 (the user's pick, 2026-10-14; their item 0k.4): balconies on the upper storey over the street,
 * a door onto each: before the door the balcony's deck (planks) with room to stand (two blocks free over it), behind it
 * the room's floor clear (two blocks free), gates round it. In a plains town and city.
 */
class BalconyTest {
   @Test
   void balconiesHaveADoorAndRoom() {
      int doors = 0;
      int good = 0;
      int gates = 0;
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
            gates += k.material() == Material.BALCONY_GATE ? 1 : 0;
            if (k.material() != Material.DOOR_LOWER) {
               continue;
            }

            int dx = k.facing() == 1 ? 1 : k.facing() == 3 ? -1 : 0;
            int dz = k.facing() == 2 ? 1 : k.facing() == 0 ? -1 : 0;
            ChunkWork.Block deck = at.get(GateStepTest.key(k.x() + dx, k.y() - 1, k.z() + dz));
            ChunkWork.Block ledge = at.get(GateStepTest.key(k.x() + 2 * dx, k.y() - 1, k.z() + 2 * dz));
            if (deck == null || deck.material() != Material.TIMBER || ledge == null || ledge.material() != Material.SILL) {
               continue; // (a street door or a tower's)
            }

            doors++;
            boolean front = at.get(GateStepTest.key(k.x() + dx, k.y(), k.z() + dz)) == null && at.get(GateStepTest.key(k.x() + dx, k.y() + 1, k.z() + dz)) == null;
            boolean behind = at.get(GateStepTest.key(k.x() - dx, k.y(), k.z() - dz)) == null && at.get(GateStepTest.key(k.x() - dx, k.y() + 1, k.z() - dz)) == null;
            good += front && behind ? 1 : 0;
            if (!(front && behind) && where.length() < 600) {
               where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(front ? "" : " front").append(behind ? "" : " behind");
            }
         }
      }

      System.out.println("BalconyTest: " + doors + " balcony doors, " + good + " with room before and behind, " + gates + " gates");
      // (20 since 2026-10-31, the streets between wards six wide (0y.24): smaller blocks, 24 balcony doors.)
      // (15 since 1j.27: a landmark's lot cut to its template, the rest given back as gardens and houses behind it, fewer
      // houses on the street fronts: 16 balcony doors, all with room.)
      assertTrue(doors >= 15, doors + " balcony doors");
      assertTrue(good == doors, good + " of " + doors + " balcony doors with room:" + where);
      assertTrue(gates >= doors * 5, gates + " gates for " + doors + " balconies");
   }
}
