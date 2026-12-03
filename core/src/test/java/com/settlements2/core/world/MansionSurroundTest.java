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
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.18 (the user's screenshot "mansions are not sitting in the middle and surrounded by rich, fancy,
 * noble structures, fix that"; after 1f.9): round each town's, city's and capital's mansion the houses are the nobles'
 * (or the merchants' and the administration's, the rich wards), with the rich landmarks near it. Within SURROUND blocks
 * of the mansion's lot, the share of houses that are rich; towns on plains, hills and rivers, seeds 1 to 4.
 * `core/build/mansion-surround.txt`.
 */
class MansionSurroundTest {
   /** How far round the mansion's lot (blocks from its edge) its neighbours are counted. */
   static final double SURROUND = 24.0;
   /** The nearest rich landmark at most so far off the mansion's lot (blocks). */
   static final double LANDMARK_NEAR = 48.0;
   static final Set<String> RICH_LANDMARKS = Set.of("bathhouse", "mage_tower", "wizard_tower", "librarian");

   @Test
   void mansionAmongTheRich() throws Exception {
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      int mansions = 0;
      int houses = 0;
      int rich = 0;
      int richMarks = 0;
      int poor = 0;
      int far = 0;
      StringBuilder report = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain.Kind kind = kinds[(seed - 1) % 3];
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            CityPlan plan = settled.blocks();
            CityPlan.Plot mansion = null;
            for (CityPlan.Plot p : plan.plots()) {
               mansion = "mansion".equals(p.landmark()) || "mansion_fortified".equals(p.landmark()) ? p : mansion;
            }

            if (mansion == null || mansion.outline() == null) {
               continue;
            }

            mansions++;
            List<double[]> lot = mansion.outline();
            int h = 0;
            int r = 0;
            int marks = 0;
            int allMarks = 0;
            double nearest = Double.MAX_VALUE;
            for (CityPlan.Plot p : plan.plots()) {
               if (p == mansion || p.outline() == null || p.outline().size() < 3) {
                  continue;
               }

               double[] c = Shapes.centre(p.outline());
               double d = Shapes.inside(lot, c[0], c[1]) ? 0.0 : Shapes.edge(c[0], c[1], lot);
               if (p.landmark() != null && RICH_LANDMARKS.contains(p.landmark())) {
                  allMarks++;
                  nearest = Math.min(nearest, d);
               }

               if (d > SURROUND) {
                  continue;
               }

               if (p.landmark() != null && RICH_LANDMARKS.contains(p.landmark())) {
                  marks++;
               } else if (p.landmark() == null && "house".equals(p.use())) {
                  h++;
                  r += Houses.RICH.contains(p.ward()) ? 1 : 0;
               }
            }

            houses += h;
            rich += r;
            richMarks += marks;
            boolean low = h > 0 && r * 2 < h;
            poor += low ? 1 : 0;
            // (The rich landmarks round it: the nearest a block or two over, LANDMARK_NEAR.)
            boolean distant = allMarks > 0 && nearest > LANDMARK_NEAR;
            far += distant ? 1 : 0;
            report.append(String.format("  %s %s %d: %s in the %s ward; %d of %d houses round it rich, %d of %d rich landmarks near (nearest %.0f off)%s%n", tier.id,
               kind, seed, mansion.landmark(), mansion.ward(), r, h, marks, allMarks, nearest, low ? "  POOR" : distant ? "  FAR" : ""));
         }
      }

      report.insert(0, String.format("%d mansions: %d of %d houses within %.0f blocks rich, %d rich landmarks near; %d with fewer than half rich%n", mansions, rich, houses,
         SURROUND, richMarks, poor));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "mansion-surround.txt"), report);
      System.out.print(report);
      assertTrue(mansions > 0 && poor == 0 && far == 0, report.toString());
   }
}
