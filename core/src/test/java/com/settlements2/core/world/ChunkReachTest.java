/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * A chunk's build reads the land only in its own chunk and the eight round it. In the game it runs while that chunk is
 * decorated, when the world holds only those: one read further out stops the chunk's whole build ("Requested chunk
 * unavailable during world generation"). The smoke runs of 2026-11-11 (roads04) lost 18 to 1539 chunks of their towns
 * so, all from the docks' rowing boats (1g.3: every chunk looked at the water by every dock of the town). Every chunk of
 * towns and a city by water is built here on ground that counts the reads outside.
 */
class ChunkReachTest {
   @Test
   void readsStayInTheChunkAndThoseRoundIt() {
      StringBuilder faults = new StringBuilder();
      int chunks = 0;
      int far = 0;
      Object[][] towns = {
         {SyntheticTerrain.Kind.RIVER, Tier.TOWN, 3}, {SyntheticTerrain.Kind.COAST, Tier.TOWN, 3}, {SyntheticTerrain.Kind.RIVER, Tier.CITY, 2}
      };
      for (Object[] t : towns) {
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)t[0];
         Tier tier = (Tier)t[1];
         int seed = (Integer)t[2];
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         int[] at = new int[2];
         int[] out = new int[1];
         String[] where = new String[1];
         RealGround real = new RealGround() {
            private void look(int x, int z) {
               if (Math.abs(Math.floorDiv(x, 16) - at[0]) > 1 || Math.abs(Math.floorDiv(z, 16) - at[1]) > 1) {
                  out[0]++;
                  if (where[0] == null) {
                     // The first of the layout's own frames that asked.
                     for (StackTraceElement e : new Throwable().getStackTrace()) {
                        if (e.getClassName().startsWith("com.settlements2.core.world.") && !e.getClassName().contains("ChunkReachTest")) {
                           where[0] = e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber()
                              + " read " + x + " " + z;
                           break;
                        }
                     }
                  }
               }
            }

            @Override
            public int ground(int x, int z) {
               this.look(x, z);
               return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
            }

            @Override
            public boolean water(int x, int z) {
               this.look(x, z);
               return terrain.water(x + 0.5, z + 0.5);
            }

            @Override
            public boolean river(int x, int z) {
               this.look(x, z);
               return false;
            }
         };
         int[] b = build.bounds();
         int bad = 0;
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               at[0] = cx;
               at[1] = cz;
               out[0] = 0;
               where[0] = null;
               build.chunk(cx, cz, real);
               chunks++;
               if (out[0] > 0) {
                  bad++;
                  if (bad <= 3) {
                     faults.append("\n  ").append(tier.id).append(" on ").append(kind).append(' ').append(seed).append(" chunk ").append(cx).append(' ').append(cz)
                        .append(": ").append(out[0]).append(" reads outside, first ").append(where[0]);
                  }
               }
            }
         }

         far += bad;
         System.out.println("ChunkReachTest " + tier.id + " on " + kind + " " + seed + ": " + build.walls.docks.size() + " docks, " + bad + " chunks read past the chunks round them");
      }

      assertTrue(far == 0, far + " of " + chunks + " chunks read the land past the chunks round them:" + faults);
   }
}
