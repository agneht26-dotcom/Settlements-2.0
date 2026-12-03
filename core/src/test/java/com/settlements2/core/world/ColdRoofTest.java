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
 * The user's 29th list, 1a.13 ("snow settlements should get ... the correct block palletes for all structures including
 * basic house structures"; the pick "Our houses only"): where it snows a village's houses are roofed in spruce or dark
 * oak shingles, not thatch (bamboo) or oak (the green's small pieces keep theirs).
 */
class ColdRoofTest {
   @Test
   void snowVillagesRoofInTheirWoods() {
      Map<Material, Integer> n = new HashMap<>();
      for (long seed : new long[]{1L, 2L}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(Style.Climate.COLD, 0));
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  n.merge(k.material(), 1, Integer::sum);
               }
            }
         }
      }

      int thatch = n.getOrDefault(Material.ROOF_THATCH, 0);
      int oak = n.getOrDefault(Material.ROOF_OAK, 0);
      int wood = n.getOrDefault(Material.ROOF_SPRUCE, 0) + n.getOrDefault(Material.ROOF_DARKWOOD, 0);
      System.out.println("ColdRoofTest: two snow villages: " + wood + " spruce and dark oak roof blocks, " + thatch + " thatch, " + oak + " oak");
      // (Oak left only on the green's small pieces, ChunkLayout.common: 34 blocks in two.)
      // (Dark oak only since the 34th list's 1f.14: no spruce.)
      assertTrue(n.getOrDefault(Material.ROOF_SPRUCE, 0) == 0, n.getOrDefault(Material.ROOF_SPRUCE, 0) + " spruce roof blocks in snow villages");
      assertTrue(thatch == 0 && oak * 20 < wood && wood > 200, wood + " spruce and dark oak roof blocks, " + thatch + " thatch, " + oak + " oak in snow villages");
   }
}
