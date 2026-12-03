/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.8 (the user 2026-11-14): "use coarse dirt blocks on village and hamlets paths. ... do the same for pilalger
 * paths.(iam not talking about roads)": a village's and a hamlet's dirt paths are partly coarse dirt; a pillagers' site's
 * wholly; a town's and up have none laid so.
 */
class PathCoarseDirtTest {
   /** {dirt path columns, coarse dirt columns} of the settlement's chunks. */
   private static int[] count(Tier tier, int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int paths = 0;
      int coarse = 0;
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
               paths += col.top() == Material.DIRT_PATH ? 1 : 0;
               coarse += col.top() == Material.YARD_COARSE ? 1 : 0;
            }
         }
      }

      return new int[]{paths, coarse};
   }

   @Test
   void villageAndHamletPathsPartlyCoarse() {
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE}) {
         int paths = 0;
         int coarse = 0;
         for (int seed = 1; seed <= 3; seed++) {
            int[] c = count(tier, seed);
            paths += c[0];
            coarse += c[1];
         }

         double share = coarse / (double)Math.max(1, paths + coarse);
         System.out.println("PathCoarseDirtTest " + tier + ": dirt path " + paths + ", coarse " + coarse + ", share " + share);
         assertTrue(paths > 0 && coarse > 0, tier + ": paths of both: " + paths + " " + coarse);
         assertTrue(share > 0.15 && share < 0.65, tier + ": about a third coarse: " + share);
      }
   }

   @Test
   void pillagerPathsAllCoarse() {
      int[] c = count(Tier.OUTPOST, 1);
      assertEquals(0, c[0], "no plain dirt path in a pillagers' site");
      assertTrue(c[1] > 0, "coarse dirt paths");
   }

   @Test
   void townPathsKeepPlainDirt() {
      int[] c = count(Tier.TOWN, 1);
      System.out.println("PathCoarseDirtTest town: dirt path " + c[0] + ", coarse " + c[1]);
      assertTrue(c[1] < (c[0] + c[1]) * 0.15 || c[0] + c[1] == 0, "a town's paths are not mixed with coarse dirt: " + c[0] + " " + c[1]);
   }
}
