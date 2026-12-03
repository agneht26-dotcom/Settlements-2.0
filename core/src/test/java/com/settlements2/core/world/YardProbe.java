/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Probe (1m.24, the user's screenshot of 2026-11-19 "theres too much empty space around these farm filed relared
 * structures, trim them, the field should be much closer to the structure", market town 39): the lots by the fields of
 * market towns and villages, by use and landmark: how much of each lot its building leaves empty. Run with S2_YARD_PROBE=1.
 */
class YardProbe {
   @Test
   @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "S2_YARD_PROBE", matches = "1")
   void probe() {
      Map<String, double[]> groups = new TreeMap<>();
      Map<String, String> example = new TreeMap<>();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.VILLAGE}) {
         for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
               var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               List<CityPlan.Plot> plots = build.plan.plots();
               for (CityPlan.Plot p : plots) {
                  if (p.footprint() == null || "field".equals(p.use())) {
                     continue;
                  }

                  // (By the fields: a field lot within six blocks of its outline.)
                  boolean byField = false;
                  for (CityPlan.Plot f : plots) {
                     if (!"field".equals(f.use()) && !"pasture".equals(f.use()) && !"orchard".equals(f.use())) {
                        continue;
                     }

                     for (double[] v : p.outline()) {
                        if (Shapes.edge(v[0], v[1], f.outline()) < 6.0 || Shapes.inside(f.outline(), v[0], v[1])) {
                           byField = true;
                           break;
                        }
                     }

                     if (byField) {
                        break;
                     }
                  }

                  double lot = area(p.outline());
                  double foot = area(p.footprint());
                  String g = (byField ? "by fields " : "inside    ") + p.use() + (p.landmark() != null ? " " + p.landmark() : "");
                  double[] a = groups.computeIfAbsent(g, k -> new double[4]);
                  a[0]++;
                  a[1] += lot;
                  a[2] += lot - foot;
                  a[3] = Math.max(a[3], lot - foot);
                  double[] c = Shapes.box(p.outline());
                  example.putIfAbsent(g, tier.id + "-" + kind.name().toLowerCase() + "-" + seed + " " + Math.round(c[0]) + " " + Math.round(c[1]));
               }
            }
         }
      }

      StringBuilder s = new StringBuilder("YardProbe: n, mean lot, mean empty, max empty");
      groups.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue()[2] / y.getValue()[0], x.getValue()[2] / x.getValue()[0]))
         .forEach(e -> s.append(String.format("%n  %4d %6.0f %6.0f %6.0f  %s   e.g. %s", (int)e.getValue()[0], e.getValue()[1] / e.getValue()[0],
            e.getValue()[2] / e.getValue()[0], e.getValue()[3], e.getKey(), example.get(e.getKey()))));
      System.out.println(s);
   }

   private static double area(List<double[]> ring) {
      double a = 0;
      for (int i = 0; i < ring.size(); i++) {
         double[] p = ring.get(i);
         double[] q = ring.get((i + 1) % ring.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return Math.abs(a) / 2.0;
   }
}
