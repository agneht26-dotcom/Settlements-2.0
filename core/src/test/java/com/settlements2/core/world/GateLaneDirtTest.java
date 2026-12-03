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
 * LIST-41 1o.6 (the user: "the road from gates to structures outside the gates are supposed to be made with dirt path block,
 * not dirt or grass block"; market town #49's castle, the lanes from the gates across sand laid in grass and dirt): every
 * column on the line of a lane outside the outer wall (the lanes GateLanes lays from the gates to the buildings out there)
 * tops out in dirt path, on hot and on temperate land, but where a building, a field, a garden, a street or a road stands on it.
 */
class GateLaneDirtTest {
   @Test
   void everyGateLaneColumnIsDirtPath() {
      Map<String, Integer> tops = new TreeMap<>();
      int cells = 0;
      int bad = 0;
      List<String> sample = new ArrayList<>();
      CastleWalls.prebuiltHere(true);
      try {
         for (Style.Climate climate : new Style.Climate[]{Style.Climate.HOT, Style.Climate.TEMPERATE}) {
            for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
               for (int seed = 1; seed <= 3; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(climate, 0));
                  Map<Long, ChunkWork.Column> cols = columns(build, CastleTemplateTest.real(terrain));
                  List<double[]> outer = null;
                  for (CityPlan.Wall w : build.plan.walls()) {
                     if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
                        outer = w.line();
                     }
                  }

                  if (outer == null) {
                     continue;
                  }

                  for (List<double[]> lane : build.plan.lanes()) {
                     for (int i = 0; i + 1 < lane.size(); i++) {
                        double[] a = lane.get(i);
                        double[] b = lane.get(i + 1);
                        int n = Math.max(1, (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1])));
                        for (int k = 0; k <= n; k++) {
                           double x = a[0] + (b[0] - a[0]) * k / n;
                           double z = a[1] + (b[1] - a[1]) * k / n;
                           ChunkWork.Column c = cols.get(key((int)Math.floor(x), (int)Math.floor(z)));
                           if (c == null || Shapes.inside(outer, x, z) || Shapes.edge(x, z, outer) < 6.0 || stands(build, x, z)) {
                              continue;
                           }

                           cells++;
                           tops.merge(climate + " " + c.top(), 1, Integer::sum);
                           // (A street's cobbles and a rich house's gravel yard where a lane meets them are theirs, not the lane's.)
                           if (c.top() != Material.DIRT_PATH && c.top() != Material.COBBLE && c.top() != Material.GRAVEL) {
                              bad++;
                              if (sample.size() < 12) {
                                 sample.add(climate + " " + tier.id + "-" + seed + " " + (int)x + "," + (int)z + " " + c.top());
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("GateLaneDirtTest: " + cells + " lane columns outside the walls, " + bad + " not dirt path: " + tops + " " + sample);
      assertTrue(cells > 100, "lane columns " + cells);
      assertTrue(bad == 0, bad + " lane columns not dirt path: " + tops + " " + sample);
   }

   /** Whether anything but the lane stands at x, z: a plot (building, field, garden), a street or a road. */
   static boolean stands(BuildPlan build, double x, double z) {
      for (CityPlan.Plot p : build.plan.plots()) {
         // (A lane begins on its lot's outline: the yard, door landing and spare ground round it are the lot's own.)
         if (p.outline() != null && p.outline().size() >= 3 && (Shapes.inside(p.outline(), x, z) || Shapes.edge(x, z, p.outline()) < 3.0)) {
            return true;
         }
      }

      for (List<List<double[]>> set : List.of(build.plan.streets(), build.plan.roads())) {
         for (List<double[]> s : set) {
            if (Shapes.polyline(x, z, s) <= 4.0) {
               return true;
            }
         }
      }

      return false;
   }

   static Map<Long, ChunkWork.Column> columns(BuildPlan build, RealGround real) {
      Map<Long, ChunkWork.Column> cols = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               cols.put(key(c.x(), c.z()), c);
            }
         }
      }

      return cols;
   }

   static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
