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
 * ChatGPT's landmarks (docs/CHATGPT-MERGE.md) on the planner's lots: how many of each kind are built in a town, a city
 * and a capital, and why the others are not (their lot too small for the form, no street approach...). A tavern or
 * inn ChatGPT's builder cannot fit is built as our own house (ChunkLayout.houses).
 */
class LandmarkCountTest {
   @Test
   void landmarksBuiltOnTheirLots() {
      Map<String, int[]> counts = new TreeMap<>();
      Map<String, Integer> why = new TreeMap<>();
      Map<String, Integer> forms = new TreeMap<>();
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!LandmarkBuilder.builds(plot) || plot.footprint() == null) {
               continue;
            }

            String name = (tier.walled() ? "" : "village ") + plot.landmark();
            int[] c = counts.computeIfAbsent(name, k -> new int[2]);
            c[0]++;
            double[] mid = Shapes.centre(plot.footprint());
            build.chunk(Math.floorDiv((int)Math.floor(mid[0]), 16), Math.floorDiv((int)Math.floor(mid[1]), 16), real);
            LandmarkLayout.Built built = build.landmarks.get(p);
            if (built == null) {
               why.merge(name + ": not reached (no ground or a moat lot)", 1, Integer::sum);
            } else if (built.blocks().isEmpty() && plot.landmark() != null && LandmarkLayout.FALLBACK.contains(plot.landmark())) {
               c[1]++;
               forms.merge(name + ": our own house with its board (" + built.reason() + ")", 1, Integer::sum);
            } else if (built.blocks().isEmpty()) {
               why.merge(name + ": " + built.reason(), 1, Integer::sum);
            } else {
               c[1]++;
               forms.merge(name + ": " + built.form(), 1, Integer::sum);
            }
         }
      }

      StringBuilder out = new StringBuilder("LandmarkCountTest: built of planned:");
      counts.forEach((k, v) -> out.append(' ').append(k).append(' ').append(v[1]).append('/').append(v[0]));
      System.out.println(out);
      forms.forEach((k, v) -> System.out.println("LandmarkCountTest: built " + v + " x " + k));
      why.forEach((k, v) -> System.out.println("LandmarkCountTest: not built " + v + " x " + k));
      int planned = counts.values().stream().mapToInt(v -> v[0]).sum();
      int built = counts.values().stream().mapToInt(v -> v[1]).sum();
      assertTrue(planned > 0 && built > 0, built + " of " + planned + " landmarks built");
   }
}
