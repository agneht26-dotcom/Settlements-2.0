/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The user's item 0k.2 (2026-10-14): "every farm reachable by paths, with fence walls and gates so villagers can come and
 * go; fences only round farms that are completely flat". The strips round the fields are dirt paths; every fenced field
 * has its gate. In plains villages and a town.
 */
class FarmFenceTest {
   @Test
   void flatFieldsAreFencedWithAGate() {
      int fenced = 0;
      int gated = 0;
      int paths = 0;
      int posts = 0;
      int cornerOnly = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int[] b = build.bounds();
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  for (ChunkWork.Block k : work.blocks) {
                     at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  }

                  for (ChunkWork.Column col : work.columns) {
                     paths += col.top() == Material.DIRT_PATH ? 1 : 0;
                  }
               }
            }

            // The fences' posts meet side to side (none only at a corner).
            for (ChunkWork.Block k : at.values()) {
               if (!ChunkLayout.fieldEdge(k.material())) {
                  continue;
               }

               posts++;
               boolean side = false;
               boolean corner = false;
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  for (int dy = -1; dy <= 1; dy++) {
                     ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y() + dy, k.z() + d[1]));
                     side |= q != null && (ChunkLayout.fieldEdge(q.material()) || q.material() == Material.BALCONY_GATE);
                  }
               }

               for (int[] d : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                  for (int dy = -1; dy <= 1; dy++) {
                     ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y() + dy, k.z() + d[1]));
                     corner |= q != null && ChunkLayout.fieldEdge(q.material());
                  }
               }

               cornerOnly += corner && !side ? 1 : 0;
            }

            List<double[]> gates = new ArrayList<>();
            // (The fields' gates only: the cache holds the pastures' and orchards' ways in too. Since FM-2, 2026-11-01, a block
            // of strips has one or two gates, on the strips by its lanes: the others hold {NaN}, fenced without one.)
            synchronized (build.fieldGates) {
               for (Map.Entry<CityPlan.Plot, double[]> e : build.fieldGates.entrySet()) {
                  if ("field".equals(e.getKey().use()) && e.getValue().length > 0 && !Double.isNaN(e.getValue()[0])) {
                     gates.add(e.getValue());
                  }
               }
            }

            for (double[] g : gates) {
               fenced++;
               boolean found = false;
               for (ChunkWork.Block k : at.values()) {
                  for (int i = 0; i + 2 < g.length; i += 3) {
                     found |= k.material() == Material.BALCONY_GATE && Math.hypot(k.x() + 0.5 - g[i], k.z() + 0.5 - g[i + 1]) <= 1.8;
                  }
               }

               gated += found ? 1 : 0;
            }
         }
      }

      System.out.println("FarmFenceTest: " + fenced + " gated fields, " + gated + " with their gate built, " + paths + " path columns");
      System.out.println("FarmFenceTest: " + posts + " fence posts, " + cornerOnly + " meeting another only at a corner");
      assertTrue(cornerOnly <= posts / 100, cornerOnly + " of " + posts + " fence posts meeting another only at a corner");
      assertTrue(fenced >= 3, fenced + " fenced fields");
      assertTrue(gated >= fenced * 0.98, gated + " of " + fenced + " fenced fields with a gate");
   }
}
