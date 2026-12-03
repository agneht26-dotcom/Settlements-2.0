/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's 0y.14 (their picks of 2026-11-02: "log of the same wood type", "C", every edge; "do this for every
 * structure", none on thatch, stripped inside the walls): roofs are trimmed in logs of the house's posts' wood, laid on
 * their side, stripped inside a town's walls; no trim on a thatched roof.
 */
class RoofEdgeTest {
   private static final Set<Material> LOGS = Set.of(Material.ROOF_LOG, Material.ROOF_LOG_RICH, Material.ROOF_LOG_POOR, Material.ROOF_LOG_SHOP);

   @Test
   void townRoofsAreEdgedInLogs() {
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int logs = 0;
         int stairs = 0;
         int stripped = 0;
         int thatch = 0;
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  if (LOGS.contains(k.material())) {
                     logs++;
                     assertTrue(k.shape() == Material.Shape.FULL && k.facing() >= 0 && k.facing() <= 3, "a roof log on its side: " + k);
                     stripped += (k.facing() & Houses.TRIM_STRIPPED) != 0 ? 1 : 0;
                  } else if (k.material() == Material.ROOF_THATCH && k.shape() == Material.Shape.STAIRS) {
                     thatch++;
                  } else if (k.material().name().startsWith("ROOF") && k.shape() == Material.Shape.STAIRS) {
                     stairs++;
                  }
               }
            }
         }

         System.out.println("RoofEdgeTest: " + tier + " " + logs + " trim logs (" + stripped + " stripped), " + stairs + " roof stairs, " + thatch + " of them thatch");
         // (Villages' and hamlets' roofs are thatch, untrimmed; a town's wood and tile roofs trimmed, stripped inside its walls.)
         // (A village's few other roof stairs are its landmarks', ChatGPT's templates.)
         assertTrue(tier == Tier.HAMLET || tier == Tier.VILLAGE ? thatch > 0 || logs == 0 : logs >= 0.15 * stairs, tier + ": " + logs + " trim logs to " + stairs + " roof stairs not thatched");
         assertTrue(tier != Tier.TOWN || stripped > 0.5 * logs, tier + ": " + stripped + " of " + logs + " trim logs stripped");
      }
   }
}
