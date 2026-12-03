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
 * The Pattern Book's T-7 and T-9 (the user's picks, 2026-10-14): windows with open shutters beside them against the
 * wall and sills under the upper storeys' windows; poor houses' ground-floor windows shut; a hood of two trapdoors over
 * each house's street door with a lantern hung under one. In a town and a city on plains.
 */
class ShutterTest {
   @Test
   void windowsHaveShuttersAndDoorsHoods() {
      int windows = 0;
      int shutters = 0;
      int beside = 0;
      int sills = 0;
      int shut = 0;
      int hoods = 0;
      int lamps = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int[] b = build.bounds();
         int cx0 = Math.floorDiv(b[0], 16);
         int cz0 = Math.floorDiv(b[1], 16);
         // (The middle of the settlement: enough houses.)
         for (int cx = cx0 + (Math.floorDiv(b[2], 16) - cx0) / 3; cx <= cx0 + 2 * (Math.floorDiv(b[2], 16) - cx0) / 3; cx++) {
            for (int cz = cz0 + (Math.floorDiv(b[3], 16) - cz0) / 3; cz <= cz0 + 2 * (Math.floorDiv(b[3], 16) - cz0) / 3; cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         for (ChunkWork.Block k : at.values()) {
            windows += k.material() == Material.WINDOW ? 1 : 0;
            sills += k.material() == Material.SILL ? 1 : 0;
            if (k.material() == Material.WINDOW_SHUTTER) {
               // Open beside a window (the wall's block behind it, a window along the face from that), or shut in one.
               int n = k.facing() & 3;
               ChunkWork.Block wall = at.get(GateStepTest.key(k.x() - ways[n][0], k.y(), k.z() - ways[n][1]));
               boolean open = wall != null && wall.material() != Material.WINDOW_SHUTTER;
               if (open) {
                  shutters++;
                  for (int s : new int[]{1, -1}) {
                     int ax = ways[(n + 1) % 4][0] * s;
                     int az = ways[(n + 1) % 4][1] * s;
                     ChunkWork.Block win = at.get(GateStepTest.key(k.x() - ways[n][0] + ax, k.y(), k.z() - ways[n][1] + az));
                     beside += win != null && (win.material() == Material.WINDOW || win.material() == Material.WINDOW_SHUTTER) ? 1 : 0;
                  }
               } else {
                  shut++;
               }
            }

            if (k.material() == Material.CANOPY) {
               ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
               hoods++;
               lamps += under != null && under.material() == Material.LANTERN_HANGING ? 1 : 0;
            }
         }
      }

      System.out.println("ShutterTest: " + windows + " windows, " + shutters + " open shutters (" + beside + " beside a window), " + shut
         + " shut, " + sills + " sills; " + hoods + " canopies and hoods, " + lamps + " lanterns under them");
      assertTrue(shutters >= windows / 2, shutters + " shutters for " + windows + " windows");
      // (A shutter at the edge of the chunks read here may have its window in one not read.)
      assertTrue(beside >= shutters * 0.98, beside + " of " + shutters + " shutters beside a window");
      assertTrue(sills >= windows / 8, sills + " sills for " + windows + " windows");
      assertTrue(lamps >= 20 && hoods >= lamps * 2, lamps + " lanterns under " + hoods + " hoods and canopies");
   }
}
