/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import com.settlements2.core.world.Shapes;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.12 (the user's screenshot of 2026-11-26 by market town #27, "wierd un-smoothed terrain near road side inn,
 * and the road side in is blocking a road, fix that"; in the save the town's stable and its hamlet outside the west gate
 * stood on a desert hillside levelled 14 blocks over the land round it, on grass, its lot over the gate road's end where
 * the trade road starts). Over market towns and towns on hills and plains, with Countryside.ROAD_SITES off and on:
 * the roads' starts (RoadPlan.starts) inside, or within NEAR of, a landmark's lot outside the walls; the stables', inns'
 * and taverns' lots outside rising more than ROUGH across (the land read every 2 blocks); and the stables' grass.
 */
class RoadsideSitesTest {
   static final double NEAR = 8.0;
   static final double ROUGH = 8.0;
   private static final RealGround GROUND = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 63;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   @Test
   void roadsideSitesOffTheRoadsAndLevel() {
      int[] covered = new int[2];
      int[] near = new int[2];
      int[] rough = new int[2];
      int[] lots = new int[2];
      double[] most = new double[2];
      int[] grass = new int[2];
      int[] own = new int[2];
      // (Rough land: the lots' rise is what is measured.)
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.RIDGE_SPUR,
         SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         for (int seed = 1; seed <= 6; seed++) {
            SyntheticTerrain land = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            for (int k = 0; k < 2; k++) {
               Countryside.ROAD_SITES.set(k == 1);
               try {
                  CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed).blocks();
                  List<List<double[]>> walls = GateStretch.walls(plan);
                  List<double[]> starts = RoadPlan.starts(plan);
                  BuildPlan build = null;
                  for (CityPlan.Plot p : plan.plots()) {
                     if (p.landmark() == null || p.outline() == null || p.outline().size() < 3 || inside(walls, p.outline())) {
                        continue;
                     }

                     for (double[] s : starts) {
                        boolean in = Shapes.inside(p.outline(), s[0], s[1]);
                        covered[k] += in ? 1 : 0;
                        near[k] += in || Shapes.edge(s[0], s[1], p.outline()) <= NEAR ? 1 : 0;
                     }

                     if (!"stable".equals(p.landmark()) && !"inn".equals(p.landmark()) && !"tavern".equals(p.landmark())) {
                        continue;
                     }

                     double rise = rise(land, p.outline());
                     lots[k]++;
                     rough[k] += rise > ROUGH ? 1 : 0;
                     most[k] = Math.max(most[k], rise);
                     if ("stable".equals(p.landmark())) {
                        build = build != null ? build : BuildPlan.of(plan, land);
                        int[] n = count(build, p.outline());
                        grass[k] += n[0];
                        own[k] += n[1];
                     }
                  }
               } finally {
                  Countryside.ROAD_SITES.remove();
               }
            }
         }
      }

      String out = "RoadsideSitesTest: road starts inside a landmark's lot outside the walls " + covered[0] + " -> " + covered[1] + ", within " + NEAR
         + " of one " + near[0] + " -> " + near[1]
         + "; stables', inns' and taverns' lots outside " + lots[0] + " -> " + lots[1] + ", rising over " + ROUGH + " across " + rough[0] + " -> " + rough[1]
         + ", the most " + Math.round(most[0]) + " -> " + Math.round(most[1]) + "; stables' grass " + grass[0] + " -> " + grass[1] + ", the land's own " + own[0]
         + " -> " + own[1];
      System.out.println(out);
      assertTrue(covered[0] > 0, "(a road started in a lot before) " + out);
      assertTrue(covered[1] == 0 && near[1] <= near[0], out);
      assertTrue(rough[1] <= rough[0] && most[1] <= most[0], out);
      // (A few blocks of grass the stables' templates' own, the rest the land's.)
      assertTrue(grass[1] * 100 <= grass[0] && own[1] > own[0], out);
   }

   /** Whether `outline`'s middle lies inside one of the town's walls. */
   private static boolean inside(List<List<double[]>> walls, List<double[]> outline) {
      double x = 0.0;
      double z = 0.0;
      for (double[] p : outline) {
         x += p[0] / outline.size();
         z += p[1] / outline.size();
      }

      for (List<double[]> w : walls) {
         if (Shapes.inside(w, x, z)) {
            return true;
         }
      }

      return false;
   }

   /** The land's rise across `outline` (blocks), read every 2 blocks. */
   private static double rise(SyntheticTerrain land, List<double[]> outline) {
      double[] b = box(outline);
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double x = b[0]; x <= b[2]; x += 2.0) {
         for (double z = b[1]; z <= b[3]; z += 2.0) {
            if (Shapes.inside(outline, x, z)) {
               double h = land.height(x, z);
               lo = Math.min(lo, h);
               hi = Math.max(hi, h);
            }
         }
      }

      return hi < lo ? 0.0 : hi - lo;
   }

   /** {grass, the land's own} columns laid inside `outline`. */
   private static int[] count(BuildPlan build, List<double[]> outline) {
      double[] b = box(outline);
      int[] n = new int[2];
      for (int cx = Math.floorDiv((int)Math.floor(b[0]), 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(b[1]), 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, GROUND).columns) {
               if (Shapes.inside(outline, c.x() + 0.5, c.z() + 0.5)) {
                  n[0] += c.top() == Material.GRASS ? 1 : 0;
                  n[1] += c.top() == Material.NATURAL ? 1 : 0;
               }
            }
         }
      }

      return n;
   }

   private static double[] box(List<double[]> outline) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] p : outline) {
         b[0] = Math.min(b[0], p[0]);
         b[1] = Math.min(b[1], p[1]);
         b[2] = Math.max(b[2], p[0]);
         b[3] = Math.max(b[3], p[1]);
      }

      return b;
   }
}
