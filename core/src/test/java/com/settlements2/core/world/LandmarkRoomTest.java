/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.28 ("why are these structures still taking alot of empty spaces, fix that"): how much of each
 * template landmark's lot its template covers, by kind, inside and outside the walls; printed for judging.
 */
class LandmarkRoomTest {
   @Test
   void lotsByKind() {
      Map<String, double[]> byKind = new TreeMap<>();
      int sacred = 0;
      int churches = 0;
      int yards = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed % 2], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (CityPlan.Plot q : build.plan.plots()) {
               if ("cathedral".equals(q.ward())) {
                  churches += "church".equals(q.landmark()) || "chapel".equals(q.landmark()) ? 1 : 0;
                  yards += "cemetery".equals(q.use()) ? 1 : 0;
               }
            }

            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (plot.footprint() == null || !Prebuilt.has(plot.landmark())) {
                  continue;
               }

               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed == null || placed.isEmpty()) {
                  byKind.computeIfAbsent(plot.landmark(), x -> new double[5])[4]++;
                  sacred += "cathedral".equals(plot.ward()) ? 1 : 0;
                  double[] fb = Shapes.box(plot.footprint());
                  double[] lb = Shapes.box(plot.outline());
                  System.out.printf("LandmarkRoomTest: unplaced %s in %s %s seed %d (%s): footprint %.0f x %.0f, lot %.0f x %.0f, rooms %s%n", plot.landmark(), tier, plot.ward(), seed,
                     kinds[seed % 2], fb[2] - fb[0], fb[3] - fb[1], lb[2] - lb[0], lb[3] - lb[1], java.util.Arrays.deepToString(Prebuilt.rooms(plot.landmark())));
                  System.out.println("LandmarkRoomTest: its footprint " + java.util.Arrays.deepToString(plot.footprint().toArray()));
                  continue;
               }

               Prebuilt.Placed w = placed.get();
               double lot = area(plot.outline());
               double foot = area(plot.footprint());
               double[] k = byKind.computeIfAbsent(plot.landmark(), x -> new double[5]);
               k[0]++;
               k[1] += lot / (w.w() * w.d());
               k[2] += foot / (w.w() * w.d());
               k[3] = Math.max(k[3], lot / (w.w() * w.d()));
            }
         }
      }

      byKind.forEach((kind, k) -> System.out.printf("LandmarkRoomTest: %-22s %3.0f lots, lot %.2f x the template (most %.2f), footprint %.2f x, %.0f unplaced%n",
         kind, k[0], k[1] / Math.max(1.0, k[0]), k[3], k[2] / Math.max(1.0, k[0]), k[4]));
      assertTrue(!byKind.isEmpty());
      // (1g.29: a cathedral's block always gets its cathedral, else the biggest church or chapel that fits; one was left
      // empty, levelled and paved.)
      assertTrue(sacred == 0, sacred + " cathedral blocks with nothing built");
      System.out.println("LandmarkRoomTest: " + churches + " churches or chapels in cathedral blocks, " + yards + " churchyards there");
      // (Where the block has room beside the church: a tight one keeps only the church.)
      assertTrue(yards * 2 >= churches, yards + " churchyards for " + churches + " churches in cathedral blocks");
   }

   private static double area(java.util.List<double[]> poly) {
      double a = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] p = poly.get(i);
         double[] q = poly.get((i + 1) % poly.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return Math.abs(a) / 2.0;
   }
}
