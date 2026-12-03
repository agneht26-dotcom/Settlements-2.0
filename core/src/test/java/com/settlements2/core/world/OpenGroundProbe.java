/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.29 ("empty spaces, explain why"; a big terraced stone square with nothing on it inside a town's
 * walls): what a town's open paved ground is, by kind (plots with no building, and the squares), with its size and its
 * stalls; printed for judging.
 */
class OpenGroundProbe {
   @Test
   void openGroundByKind() {
      Map<String, double[]> byKind = new TreeMap<>();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (int seed = 1; seed <= 4; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed % 2], seed, 1000.0);
         CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed).blocks();
         for (CityPlan.Plot p : plan.plots()) {
            if (p.footprint() != null) {
               continue;
            }

            double a = area(p.outline());
            if (a < 400.0) {
               continue;
            }

            String key = p.use() + (p.landmark() != null ? ":" + p.landmark() : "") + " in " + p.ward();
            double[] k = byKind.computeIfAbsent(key, x -> new double[4]);
            k[0]++;
            k[1] += a;
            k[2] = Math.max(k[2], a);
            k[3] += p.sheds() == null ? 0 : p.sheds().size();
         }

         for (List<double[]> sq : plan.squares()) {
            double a = area(sq);
            double[] k = byKind.computeIfAbsent("square", x -> new double[4]);
            k[0]++;
            k[1] += a;
            k[2] = Math.max(k[2], a);
         }
      }

      byKind.forEach((kind, k) -> System.out.printf("OpenGroundProbe: %-40s %3.0f, %6.0f blocks each (largest %6.0f), %.1f stalls or sheds each%n",
         kind, k[0], k[1] / k[0], k[2], k[3] / k[0]));
      assertTrue(!byKind.isEmpty());
   }

   private static double area(List<double[]> poly) {
      double a = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] p = poly.get(i);
         double[] q = poly.get((i + 1) % poly.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return Math.abs(a) / 2.0;
   }
}
