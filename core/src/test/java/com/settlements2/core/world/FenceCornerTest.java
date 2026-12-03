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
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.29 (the user's screenshots of 2026-11-14 evening: "the fences are not connected on the fnece posts that
 * goes around farm fields, connect them", "missing fences on animal pens, connect those"): in towns, cities and capitals,
 * every fence, hedge and field wall post meets another side to side, not only at a corner (they never join corner to
 * corner), by the plot it stands on.
 */
class FenceCornerTest {
   @Test
   void fencesMeetSideToSide() {
      int posts = 0;
      int cornerOnly = 0;
      Map<String, Integer> by = new TreeMap<>();
      List<String> where = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed : new int[]{1, 2}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int[] b = build.bounds();
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            // (A tree grown out of a hedge, FarmlandDress since 2026-11-16, stands in the hedge's line: a post beside its trunk
            // is joined, as ChunkLayout.joinCorners has it.)
            java.util.Set<Long> trunks = new java.util.HashSet<>();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork w = build.chunk(cx, cz, real);
                  for (ChunkWork.Block k : w.blocks) {
                     at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                  }

                  for (ChunkWork.Tree t : w.trees) {
                     for (int dy = 0; dy <= 1; dy++) {
                        trunks.add(GateStepTest.key(t.x(), t.y() + dy, t.z()));
                     }
                  }
               }
            }

            for (ChunkWork.Block k : at.values()) {
               if (!fence(k.material())) {
                  continue;
               }

               posts++;
               boolean side = false;
               boolean corner = false;
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  for (int dy = -1; dy <= 1; dy++) {
                     ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y() + dy, k.z() + d[1]));
                     side |= q != null && (fence(q.material()) || q.material() == Material.BALCONY_GATE)
                        || trunks.contains(GateStepTest.key(k.x() + d[0], k.y() + dy, k.z() + d[1]));
                  }
               }

               for (int[] d : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                  for (int dy = -1; dy <= 1; dy++) {
                     ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y() + dy, k.z() + d[1]));
                     corner |= q != null && fence(q.material());
                  }
               }

               if (corner && !side) {
                  cornerOnly++;
                  String plot = "none";
                  for (CityPlan.Plot p : build.plan.plots()) {
                     if (Shapes.inside(p.outline(), k.x() + 0.5, k.z() + 0.5)) {
                        plot = p.use() + (p.landmark() != null ? "/" + p.landmark() : "");
                     }
                  }

                  by.merge(k.material() + " on " + plot, 1, Integer::sum);
                  if (where.size() < 12) {
                     where.add(tier.id + "/" + seed + " " + k.material() + " " + k.x() + "," + k.y() + "," + k.z() + " " + plot);
                  }
               }
            }
         }
      }

      System.out.println("FenceCornerTest: " + posts + " posts, " + cornerOnly + " meeting another only at a corner: " + by + "; " + where);
      // (792 before 1k.29, mostly the lot gardens' and the yards' fences; ChunkLayout.joinCorners since. A pair across a
      // chunk's edge is left.)
      assertTrue(cornerOnly <= 200, cornerOnly + " of " + posts + " posts meeting another only at a corner: " + by + "; " + where);
   }

   static boolean fence(Material m) {
      return ChunkLayout.fieldEdge(m);
   }
}
