/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** Measures real church lots before choosing a mass model; opt in with S2_SURVEY=1. */
class LandmarkSurveyTest {
   @Test
   void surveyChurchLots() throws IOException {
      Assumptions.assumeTrue(System.getenv("S2_SURVEY") != null, "set S2_SURVEY to measure church lots");
      StringBuilder report = new StringBuilder("tier,seed,plot,kind,bounds_x,bounds_z,raster_cells,rectangle_x,rectangle_z,front,stage\n");
      int measured = 0;
      Set<String> kinds = Set.of("chapel", "church", "cathedral");
      for (Tier tier : Tier.values()) {
         int seed = 3;
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         CityPlan plan = settled.blocks();
         for (int p = 0; p < plan.plots().size(); p++) {
            CityPlan.Plot plot = plan.plots().get(p);
            if (plot.landmark() == null || !kinds.contains(plot.landmark()) || plot.footprint() == null) {
               continue;
            }
            double[] box = Shapes.box(plot.footprint());
            int x0 = (int)Math.floor(box[0]);
            int z0 = (int)Math.floor(box[1]);
            int w = (int)Math.ceil(box[2]) - x0;
            int d = (int)Math.ceil(box[3]) - z0;
            int[] heights = new int[w];
            int bestWidth = 0;
            int bestDepth = 0;
            int cells = 0;
            for (int z = 0; z < d; z++) {
               for (int x = 0; x < w; x++) {
                  boolean in = Shapes.inside(plot.footprint(), x0 + x + 0.5, z0 + z + 0.5);
                  heights[x] = in ? heights[x] + 1 : 0;
                  cells += in ? 1 : 0;
               }
               // Histogram rectangles are wholly inside the raster, unlike a polygon's bounding box.
               int[] stack = new int[w + 1];
               int size = 0;
               for (int x = 0; x <= w; x++) {
                  int h = x == w ? 0 : heights[x];
                  while (size > 0 && heights[stack[size - 1]] > h) {
                     int depth = heights[stack[--size]];
                     int width = size == 0 ? x : x - stack[size - 1] - 1;
                     if (width * depth > bestWidth * bestDepth) {
                        bestWidth = width;
                        bestDepth = depth;
                     }
                  }
                  stack[size++] = x;
               }
            }
            report.append(String.format(Locale.ROOT, "%s,%d,%d,%s,%d,%d,%d,%d,%d,%s,planner-before-wall-clearance%n",
               tier.id, seed, p, plot.landmark(), w, d, cells, bestWidth, bestDepth, plot.faces()));
            measured++;
         }
      }
      Path path = Path.of("build", "landmark-survey", "church-lots.csv");
      Files.createDirectories(path.getParent());
      Files.writeString(path, report);
      System.out.println("LandmarkSurveyTest: " + measured + " church-family lots measured; " + path.toAbsolutePath());
   }
}
