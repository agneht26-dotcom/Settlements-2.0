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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The market's stalls (LIST-35 1g.2 / 1g.22, the user's picks of 2026-11-10 night: the canopy stall and the booth, round
 * the square's edge, just as many as fit; docs/STALLS.md): each pad square to the world's axes, at least 5 x 5, apart
 * from the next by a walk; on nearly every pad its stall template (stall_<trade>, front to the square's middle); a market
 * of 13 stalls or more has every village profession. Towns, market towns and cities on plains and hills.
 * `core/build/stalls.txt`.
 */
class StallTest {
   @Test
   void stallsRoundTheSquare() throws Exception {
      int pads = 0;
      int built = 0;
      int tilted = 0;
      int close = 0;
      int markets = 0;
      int lacking = 0;
      StringBuilder report = new StringBuilder();
      Object[][] towns = {{Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 4}, {Tier.TOWN, SyntheticTerrain.Kind.HILLS, 1}, {Tier.MARKET_TOWN, SyntheticTerrain.Kind.PLAINS, 3},
         {Tier.CITY, SyntheticTerrain.Kind.PLAINS, 1}};
      for (Object[] t : towns) {
         Tier tier = (Tier)t[0];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)t[1];
         int seed = (Integer)t[2];
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = CastleTemplateTest.real(terrain);
         for (CityPlan.Plot plot : build.plan.plots()) {
            if (!"market".equals(plot.landmark()) || plot.sheds().isEmpty()) {
               continue;
            }

            markets++;
            List<double[]> boxes = new ArrayList<>();
            for (List<double[]> shed : plot.sheds()) {
               double[] box = Shapes.box(shed);
               boxes.add(box);
               boolean square = shed.size() == 4 && Math.abs(Math.abs(box[2] - box[0]) * Math.abs(box[3] - box[1]) - Math.abs(area(shed))) < 0.5;
               tilted += square && box[2] - box[0] >= 4.99 && box[3] - box[1] >= 4.99 ? 0 : 1;
            }

            for (int i = 0; i < boxes.size(); i++) {
               for (int j = i + 1; j < boxes.size(); j++) {
                  double[] a = boxes.get(i);
                  double[] b = boxes.get(j);
                  double gx = Math.max(a[0] - b[2], b[0] - a[2]);
                  double gz = Math.max(a[1] - b[3], b[1] - a[3]);
                  close += Math.max(gx, gz) < 1.99 ? 1 : 0;
               }
            }

            // (The stall templates set in the chunks the pads reach, each once.)
            Set<String> seen = new HashSet<>();
            Set<String> trades = new HashSet<>();
            double[] lot = Shapes.box(plot.outline());
            for (int cx = Math.floorDiv((int)lot[0], 16); cx <= Math.floorDiv((int)lot[2], 16); cx++) {
               for (int cz = Math.floorDiv((int)lot[1], 16); cz <= Math.floorDiv((int)lot[3], 16); cz++) {
                  for (ChunkWork.Template tp : build.chunk(cx, cz, real).templates) {
                     if (tp.prebuilt() && tp.id().contains(":stall_") && seen.add(tp.id() + "@" + tp.x() + "," + tp.z())) {
                        String[] parts = tp.id().substring(tp.id().indexOf(":stall_") + 7).split("_");
                        trades.add(parts[1]);
                     }
                  }
               }
            }

            pads += boxes.size();
            built += seen.size();
            boolean all = boxes.size() < 13 || trades.size() >= 13;
            lacking += all ? 0 : 1;
            report.append(String.format("  %s %s %d: market of %d pads, %d stalls, %d trades%s%n", tier.id, kind, seed, boxes.size(), seen.size(), trades.size(),
               all ? "" : "  LACKING"));
         }
      }

      report.insert(0, String.format("%d markets: %d pads, %d stalls built; %d not square or under 5 x 5; %d pairs closer than 2; %d lacking a profession%n",
         markets, pads, built, tilted, close, lacking));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "stalls.txt"), report);
      System.out.print(report);
      assertTrue(markets > 0 && pads > 0, report.toString());
      assertTrue(built >= pads * 0.9 && tilted == 0 && close == 0 && lacking == 0, report.toString());
   }

   private static double area(List<double[]> poly) {
      double a = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] p = poly.get(i);
         double[] q = poly.get((i + 1) % poly.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return a / 2.0;
   }
}
