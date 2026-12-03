/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1n.11 (the user, capital #0's harbour: "ships should sit a few blocks above the ground(they should be floating)"): the
 * sea floor under a ship's box dug out so that three blocks of water lie under its keel. Counts the water columns of the
 * ships' boxes (from the build's own emitted blocks) whose three blocks under the keel are not all water, with the
 * dredging off and on.
 */
class ShipFloatTest {
   private static int[] count(boolean off) {
      ChunkLayout.NO_DREDGE.set(off);
      try {
         int columns = 0;
         int dry = 0;
         int ships = 0;
         Object[][] runs = {
            {Tier.TOWN, SyntheticTerrain.Kind.COAST}, {Tier.CITY, SyntheticTerrain.Kind.COAST}, {Tier.CAPITAL, SyntheticTerrain.Kind.COAST},
            {Tier.CITY, SyntheticTerrain.Kind.ISLAND}, {Tier.TOWN, SyntheticTerrain.Kind.LAKESIDE}
         };
         for (Object[] run : runs) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)run[1], seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)run[0], seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               for (Ships.Ship s : build.ships) {
                  if (!Ships.hull(s.kind())) {
                     continue;
                  }

                  ships++;
                  Set<String> water = new HashSet<>();
                  for (int cx = Math.floorDiv(s.x(), 16); cx <= Math.floorDiv(s.x() + s.w() - 1, 16); cx++) {
                     for (int cz = Math.floorDiv(s.z(), 16); cz <= Math.floorDiv(s.z() + s.d() - 1, 16); cz++) {
                        for (ChunkWork.Block b : build.chunk(cx, cz, real).blocks) {
                           if (b.material() == Material.WATER) {
                              water.add(b.x() + "," + b.y() + "," + b.z());
                           }
                        }
                     }
                  }

                  for (int x = s.x(); x < s.x() + s.w(); x++) {
                     for (int z = s.z(); z < s.z() + s.d(); z++) {
                        if (!real.water(x, z)) {
                           continue;
                        }

                        columns++;
                        boolean all = true;
                        for (int y = s.y() - ChunkLayout.KEEL_WATER; y < s.y(); y++) {
                           all &= y > real.ground(x, z) || water.contains(x + "," + y + "," + z);
                        }

                        dry += all ? 0 : 1;
                     }
                  }
               }
            }
         }

         return new int[]{ships, columns, dry};
      } finally {
         ChunkLayout.NO_DREDGE.set(false);
      }
   }

   @Test
   void waterUnderTheKeel() {
      int[] before = count(true);
      int[] after = count(false);
      System.out.println("ShipFloatTest: before " + before[0] + " ships, " + before[2] + " of " + before[1] + " hull columns with less than "
         + ChunkLayout.KEEL_WATER + " blocks of water under the keel; after " + after[2] + " of " + after[1]);
      assertTrue(before[0] > 0, "no ships");
      assertTrue(before[2] > 0, "the ships already float: the test measures nothing");
      assertEquals(0, after[2], "hull columns with less than three blocks of water under the keel");
   }
}
