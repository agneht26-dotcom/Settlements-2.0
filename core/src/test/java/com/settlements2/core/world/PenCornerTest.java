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
 * Stripped-log corners on the pens with a torch on each (the user, 2026-10-29, 0y.7): every corner log has a torch over it
 * and a fence beside it (or a step aslant), and most pens show their corners. In a plains village and town.
 */
class PenCornerTest {
   @Test
   void pensHaveLitLogCorners() {
      int corners = 0;
      int good = 0;
      int pens = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (var plot : build.plan.plots()) {
            pens += "pasture".equals(plot.use()) ? 1 : 0;
         }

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
            if (k.material() != Material.PEN_CORNER) {
               continue;
            }

            corners++;
            ChunkWork.Block torch = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
            boolean lit = torch != null && torch.material() == Material.TORCH;
            boolean joined = false;
            // (Beside it or a step aslant: a slanting side's fence runs in diagonal steps.)
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
               for (int dy = -1; dy <= 1; dy++) {
                  ChunkWork.Block f = at.get(GateStepTest.key(k.x() + n[0], k.y() + dy, k.z() + n[1]));
                  // (A pen's cobblestone wall since the 29th list's 1a.22.)
                  joined |= f != null && (f.material() == Material.FIELD_FENCE || f.material() == Material.FIELD_WALL || f.material() == Material.BALCONY_GATE);
               }
            }

            good += lit && joined ? 1 : 0;
            if (!(lit && joined) && where.length() < 600) {
               where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(lit ? "" : " unlit").append(joined ? "" : " alone");
            }
         }
      }

      System.out.println("PenCornerTest: " + pens + " pens, " + corners + " corner logs, " + good + " lit and joined to the fence");
      assertTrue(pens > 0 && corners >= pens * 2, corners + " corner logs for " + pens + " pens");
      assertTrue(good == corners, good + " of " + corners + " corners right:" + where);
   }
}
