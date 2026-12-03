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
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.38 (the user's screenshot of 2026-11-14 21:01: "another empty area, if this is supposed to be a town
 * sqaure, add a foundain and some benches"): in towns and cities, the squares with room and no lot on them (not the biggest,
 * which has the market cross) each get a small fountain in the middle and benches round it.
 */
class SquareFountainTest {
   @Test
   void townSquaresGetAFountainAndBenches() {
      int squares = 0, fountains = 0, benches = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            List<Commons.Piece> pieces = build.commons();
            for (List<double[]> sq : build.plan.squares()) {
               if (sq.size() < 3 || area(sq) < Commons.SQUARE_FOUNTAIN_AREA) {
                  continue;
               }

               boolean lot = false;
               for (CityPlan.Plot p : build.plan.plots()) {
                  if (p.outline() != null && p.outline().size() >= 3) {
                     double[] m = Shapes.centre(p.outline());
                     lot |= Shapes.inside(sq, m[0], m[1]);
                  }
               }

               boolean cross = pieces.stream().anyMatch(pc -> pc.kind() == Commons.CROSS && Shapes.inside(sq, pc.x() + 0.5, pc.z() + 0.5));
               if (lot || cross) {
                  continue;
               }

               squares++;
               fountains += pieces.stream().anyMatch(pc -> pc.kind() == Commons.FOUNTAIN_SMALL && Shapes.inside(sq, pc.x() + 0.5, pc.z() + 0.5)) ? 1 : 0;
               benches += (int)pieces.stream().filter(pc -> pc.kind() == Commons.BENCH && Shapes.inside(sq, pc.x() + 0.5, pc.z() + 0.5)).count();
            }
         }
      }

      System.out.println("SquareFountainTest: " + squares + " open squares, " + fountains + " with a fountain, " + benches + " benches");
      assertTrue(squares > 0, "open squares to furnish");
      assertTrue(fountains >= squares * 0.6, fountains + " of " + squares + " open squares with a fountain");
      // (5 open squares over these four, 5 fountains and 8 benches: the small squares have room for one or two.)
      assertTrue(benches >= fountains, benches + " benches round " + fountains + " fountains");
   }

   private static double area(List<double[]> poly) {
      double s = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] a = poly.get(i);
         double[] b = poly.get((i + 1) % poly.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }
}
