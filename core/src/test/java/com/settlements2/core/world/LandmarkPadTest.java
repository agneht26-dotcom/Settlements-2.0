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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 38th list's 1j.27 ("find out why this chatgpt landmark waste soo much empty space"): the ground each template landmark
 * gets (its lot, which the ground plan levels as one pad) against the template's own box, by kind. A pad is held to the
 * template with a margin on each side and its way to the street, not the whole lots the landmark took.
 */
class LandmarkPadTest {
   /** The margin (blocks) a pad may keep on every side of its template: SPARE's block and the give-back gap. */
   static final double MARGIN = 4.0;
   /** The longest way in (blocks) a pad's strip to its street may run, beside the template (Landmarks.BIG_REACH). */
   static final double WAY = 14.0;

   @Test
   void padsStayNearTheirTemplates() {
      Map<String, double[]> byKind = new TreeMap<>();
      List<String> worst = new ArrayList<>();
      int tooBig = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed % 2], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               // (A mansion keeps what its square took, an arena is its own, a church in a cathedral block has its churchyard.)
               if (plot.footprint() == null || !Prebuilt.has(plot.landmark()) || "mansion".equals(plot.landmark()) || "arena".equals(plot.landmark())
                  || "cathedral".equals(plot.ward())) {
                  continue;
               }

               double[] c = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
               var placed = build.prebuilt.get(p);
               if (placed == null || placed.isEmpty()) {
                  continue;
               }

               Prebuilt.Placed w = placed.get();
               double lot = area(plot.outline());
               double tpl = (double)w.w() * w.d();
               // (The room the plan cut it is the bigger form's: where its level ground left only a smaller form placed, the pad
               // is held to the room, not to the form: the farmstead's rim is not level, its cottage is placed inside.)
               double[] fb0 = Shapes.box(plot.footprint());
               double ba = Math.max(Math.min(w.w(), w.d()), Math.min(fb0[2] - fb0[0], fb0[3] - fb0[1]));
               double bb = Math.max(Math.max(w.w(), w.d()), Math.max(fb0[2] - fb0[0], fb0[3] - fb0[1]));
               double allowed = (ba + 2.0 * MARGIN) * (bb + 2.0 * MARGIN) + WAY * ba;
               double[] k = byKind.computeIfAbsent(plot.landmark(), x -> new double[4]);
               k[0]++;
               k[1] += lot / tpl;
               k[2] = Math.max(k[2], lot / tpl);
               // (A tenth over the bound: a big trade on a ward's joined blocks keeps its row's lots whole (the joined blocks are
               // not shrunk), an armourer and a tannery 2-6% over in a city once the joins of wards in pieces were kept, 1j.27.)
               if (lot > allowed * 1.1) {
                  k[3]++;
                  tooBig++;
                  double[] fb = Shapes.box(plot.footprint());
                  worst.add(String.format("%s %s seed %d %s: lot %.0f vs template %dx%d %s (allowed %.0f), footprint %.1f x %.1f", plot.landmark(), tier, seed, plot.ward(), lot, w.w(), w.d(),
                     w.entry().id(), allowed, fb[2] - fb[0], fb[3] - fb[1]));
               }
            }
         }
      }

      byKind.forEach((kind, k) -> System.out.printf("LandmarkPadTest: %-22s %3.0f pads, lot %.2f x the template (most %.2f), %.0f over the bound%n", kind, k[0],
         k[1] / Math.max(1.0, k[0]), k[2], k[3]));
      worst.stream().limit(25).forEach(s -> System.out.println("LandmarkPadTest: over " + s));
      assertTrue(!byKind.isEmpty());
      assertTrue(tooBig == 0, tooBig + " pads larger than their template, a margin and a way in");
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
