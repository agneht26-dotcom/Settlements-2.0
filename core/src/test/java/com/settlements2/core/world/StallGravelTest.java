/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.MarketLayout;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.33 (the user 2026-11-14, -203810 111 547439: "there should be gravel paths connecting to market
 * stalls"; their pick of 2026-11-15, "Both"): before every market stall's front a gravel walk, and beside most stalls a
 * gravel path back to the square's edge. Since 1m.42 (the user's second list of 2026-11-19, "use dirt path blocks instead of
 * gravel for market square") those walks are dirt path.
 */
class StallGravelTest {
   @Test
   void gravelBeforeAndBesideTheStalls() {
      int stalls = 0;
      int front = 0;
      int frontGravel = 0;
      int pathed = 0;
      int single = 0;
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (CityPlan.Plot plot : build.plan.plots()) {
               if (!"market".equals(plot.landmark()) || plot.sheds().isEmpty()) {
                  continue;
               }

               double[] box = Shapes.box(plot.outline());
               Map<Long, Material> top = new HashMap<>();
               for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
                     for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
                        top.put(key(col.x(), col.z()), col.top());
                     }
                  }
               }

               double[] middle = Shapes.centre(plot.outline());
               // (A square in rows since 2026-11-16, MarketLayout: its stalls side by side with walks between, their fronts on
               // gravel aisles; the path beside each back to the street is the single row's, counted on those only.)
               boolean rows = MarketLayout.lay(plot.outline()).pads().size() >= MarketLayout.FEW_PADS;
               for (List<double[]> shed : plot.sheds()) {
                  double[] b = Shapes.box(shed);
                  double nx = middle[0] - (b[0] + b[2]) / 2.0;
                  double nz = middle[1] - (b[1] + b[3]) / 2.0;
                  // (The front its corners name, the market square in rows since 2026-11-16 (MarketLayout: half the stalls
                  // face away from the middle, onto their aisle); else the side toward the square's middle.)
                  int named = MarketLayout.front(shed);
                  int f = named >= 0 ? named : Math.abs(nx) >= Math.abs(nz) ? (nx >= 0.0 ? 1 : 3) : (nz >= 0.0 ? 2 : 0);
                  int x0 = (int)Math.round(b[0]);
                  int z0 = (int)Math.round(b[1]);
                  int x1 = (int)Math.round(b[2]) - 1;
                  int z1 = (int)Math.round(b[3]) - 1;
                  stalls++;
                  int lo = f % 2 == 1 ? z0 : x0;
                  int hi = f % 2 == 1 ? z1 : x1;
                  for (int lat = lo; lat <= hi; lat++) {
                     int x = f == 1 ? x1 + 1 : f == 3 ? x0 - 1 : lat;
                     int z = f == 2 ? z1 + 1 : f == 0 ? z0 - 1 : lat;
                     Material m = top.get(key(x, z));
                     if (m != null && Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
                        front++;
                        frontGravel += m == Material.DIRT_PATH ? 1 : 0;
                     }
                  }

                  // (Beside it: the column past its first side, halfway along its depth.)
                  int depthMid = f % 2 == 1 ? (x0 + x1) / 2 : (z0 + z1) / 2;
                  int sx = f % 2 == 1 ? depthMid : lo - 1;
                  int sz = f % 2 == 1 ? lo - 1 : depthMid;
                  if (!rows) {
                     single++;
                     pathed += top.get(key(sx, sz)) == Material.DIRT_PATH ? 1 : 0;
                  }
               }
            }
         }
      }

      System.out.println("StallGravelTest: " + stalls + " stalls, gravel on " + frontGravel + " of " + front + " blocks before their fronts, a path beside "
         + pathed + " of " + single + " single-row ones");
      assertTrue(stalls > 0, "no stalls");
      assertTrue(frontGravel >= front * 0.9, frontGravel + " of " + front + " front blocks dirt path");
      assertTrue(pathed * 2 >= single, pathed + " of " + single + " single-row stalls with a path beside");
   }

   static long key(int x, int z) {
      return (long)x << 32 ^ (z & 0xffffffffL);
   }
}
