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
 * The user's 0y.38 (their pick of 2026-11-02: "Cellars, attics, stores"): rooms rarely cleaned get cobwebs in their
 * corners and dust on their floors; a cobweb never shares its block with anything else and always has air or a cobweb
 * under it or a floor (it is in a room, not in a wall).
 */
class DustyTest {
   @Test
   void atticsAndCellarsAreDusty() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 1);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int webs = 0;
      int shared = 0;
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            // (The last block at a place wins, as in game.)
            Map<String, ChunkWork.Block> at = new HashMap<>();
            Map<String, Integer> count = new HashMap<>();
            Map<String, String> first = new HashMap<>();
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               String key = k.x() + "," + k.y() + "," + k.z();
               at.put(key, k);
               count.merge(key, 1, Integer::sum);
               first.merge(key, k.material().name(), (x, y) -> x + ">" + y);
            }

            for (var e : at.entrySet()) {
               if (e.getValue().material() == Material.COBWEB) {
                  webs++;
                  // (Over the cellar's own air is fine: it is dug first.)
                  String was = first.get(e.getKey());
                  if (!was.equals("COBWEB") && !was.equals("AIR>COBWEB")) {
                     shared++;
                     System.out.println("DustyTest: a cobweb at " + e.getKey() + " over " + was);
                  }
               }
            }
         }
      }

      System.out.println("DustyTest: " + webs + " cobwebs, " + shared + " over another block");
      assertTrue(webs > 20, webs + " cobwebs in a town's attics and cellars");
      assertTrue(shared == 0, shared + " of " + webs + " cobwebs put over another block");
   }
}
