/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "stronger terrain adaptation for rougher terrains like desert", and (asked, their pick) the
 * mountains' castles up a ramp a hundred blocks long and lots on terraces with 20-block cliffs between them. On a steep
 * mountain (a peak 250 over its valley), a castle stands within 40 blocks of its town's mean (it stood 95 over it) and
 * at most one in two hundred neighbouring lots differ by more than 6; on rolling hills none does.
 */
class RoughLandTest {
   @Test
   void roughLandIsLevelledHarder() {
      // A steep mountain: a peak 250 over a valley floor, its side rising 1 in 1.5 (like the user's world's at 13494 472 9036).
      com.settlements2.core.terrain.TerrainSource steep = new com.settlements2.core.terrain.TerrainSource() {
         public double height(double x, double z) {
            double r = Math.hypot(x - 260.0, z - 60.0);
            return 70.0 + 250.0 * Math.exp(-(r / 260.0) * (r / 260.0)) + 4.0 * Math.sin(x / 17.0) * Math.cos(z / 23.0);
         }
         public int seaLevel() { return 63; }
         public double waterSurface(double x, double z) { return Double.NaN; }
      };
      for (Object kind : new Object[]{"STEEP", SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLS}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            com.settlements2.core.terrain.TerrainSource terrain = kind instanceof SyntheticTerrain.Kind k ? new SyntheticTerrain(k, 3, 900.0) : steep;
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            GroundPlan g = build.ground;
            // The town's mean planned height (lots inside the walls), the castle ward's.
            double sum = 0; int n = 0; double castle = Double.NaN;
            List<CityPlan.Plot> plots = build.plan.plots();
            for (int p = 0; p < plots.size(); p++) {
               int t = g.terrace(p);
               if (t == Integer.MIN_VALUE) continue;
               sum += t; n++;
            }
            for (CityPlan.Ward w : build.plan.wards()) {
               if ("castle".equals(w.type())) { double[] c = Shapes.centre(w.outline()); castle = g.target(c[0], c[1]); }
            }
            // Steps between neighbouring lot terraces: sample along each lot's outline just outside it.
            // (Not an open sliver, a courtyard or garden under 64 square blocks left inside a block: it holds no level ground
            // of its own, the ground there is its neighbours'. 2026-11-11: the steep town re-sized by 1g.2 had 28 of its 32
            // pairs over 6 on three such slivers, 2 to 3 wide, a terrace of 128 by lots dug to their street at 106; the
            // ground round them climbed 110, 112, 117, 119, the sliver's own cells at 111 to 112.)
            int pairs = 0, big = 0, worst = 0;
            for (int p = 0; p < plots.size(); p++) {
               int t = g.terrace(p);
               if (t == Integer.MIN_VALUE || sliver(plots.get(p))) continue;
               for (double[] v : plots.get(p).outline()) {
                  for (int q = 0; q < plots.size(); q++) {
                     if (q == p || g.terrace(q) == Integer.MIN_VALUE || sliver(plots.get(q))) continue;
                     if (Shapes.edge(v[0], v[1], plots.get(q).outline()) < 1.5) {
                        int d = Math.abs(g.terrace(q) - t);
                        pairs++; big += d > 6 ? 1 : 0; worst = Math.max(worst, d);
                     }
                  }
               }
            }
            double townMean = sum / Math.max(1, n);
            System.out.println(String.format("RoughLandTest %s %s [%s]: town mean %.0f, castle %s, lot steps: %d pairs, %d over 6, worst %d", kind, tier, build.plan.archetype(), sum / Math.max(1, n),
               Double.isNaN(castle) ? "none" : String.format("%.0f (+%.0f)", castle, castle - sum / Math.max(1, n)), pairs, big, worst));
            // (20 since 2026-11-11, the user's pick "allow like a 20 block diffrence in height, no more than that"; 40 before.
            // The mountain valley's capital, grown from 2849 lots to 4940 with 1g.18, had its castle 43 over the town: no
            // start held its building and the one that held the most stood up the mountain's side; Model keeps every choice
            // within CASTLE_RISE now.)
            assertTrue(Double.isNaN(castle) || castle - townMean <= 20.0, kind + " " + tier + ": the castle " + Math.round(castle - townMean) + " over its town");
            // (On a mountain's side lots are pulled toward each other, GroundPlan.relaxTerraces: before, the steep
            // capital had 116 of 17822 over 6; on rolling hills none.)
            assertTrue(big <= (kind == SyntheticTerrain.Kind.HILLS ? 0 : pairs / 200), kind + " " + tier + ": " + big + " of "
               + pairs + " neighbouring lots more than 6 apart");
         }
      }
   }

   /** An open lot (no building: a courtyard or a garden) under 64 square blocks, a sliver left inside a block. */
   private static boolean sliver(CityPlan.Plot p) {
      if (p.footprint() != null || p.outline() == null || p.outline().size() < 3) {
         return false;
      }

      double area = 0.0;
      List<double[]> o = p.outline();
      for (int i = 0; i < o.size(); i++) {
         double[] a = o.get(i);
         double[] b = o.get((i + 1) % o.size());
         area += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(area) / 2.0 < 64.0;
   }
}
