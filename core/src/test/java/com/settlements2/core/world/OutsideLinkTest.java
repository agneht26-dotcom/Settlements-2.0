/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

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
 * A way to the buildings outside a walled town's wall (1m.28, the user 2026-11-19: "theres not even a path coming from the
 * settlements connecting to the structures near the gates"; OutsideLinks): with the links, far fewer buildings outside the
 * walls (works and landmarks; houses get their door paths when built) stand more than 12 blocks from any road, lane or
 * street, 15% fewer at least (73 -> 59: those left are tree farms and windmills 100-400 out among the fields, past
 * LINK_MAX, and works against the wall's outside whose nearest ways are the streets within, a lane there would cross it).
 */
class OutsideLinkTest {
   @Test
   void outsideLots() {
      StringBuilder out = new StringBuilder("OutsideLinkTest:" + System.lineSeparator());
      int[] farOf = new int[2];
      int[] allOf = new int[2];
      for (int on = 0; on < 2; on++) {
      OutsideLinks.ON.set(on == 1);
      com.settlements2.core.world.PlanCache.OWN.set(true);
      Map<String, Integer> far = new TreeMap<>();
      int all = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain.Kind kind = kinds[seed - 1];
            CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed).blocks();
            List<double[]> outer = null;
            for (CityPlan.Wall w : plan.walls()) {
               if (("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3 && (outer == null || Shapes.box(w.line())[2] - Shapes.box(w.line())[0] > Shapes.box(outer)[2] - Shapes.box(outer)[0])) {
                  outer = w.line();
               }
            }

            if (outer == null) {
               continue;
            }

            List<List<double[]>> ways = new ArrayList<>(plan.roads());
            ways.addAll(plan.lanes());
            ways.addAll(plan.streets());
            for (CityPlan.Plot p : plan.plots()) {
               if (p.footprint() == null || p.footprint().size() < 3) {
                  continue;
               }

               double[] b = Shapes.box(p.footprint());
               double cx = (b[0] + b[2]) / 2.0;
               double cz = (b[1] + b[3]) / 2.0;
               if (Shapes.inside(outer, cx, cz)) {
                  continue;
               }

               double best = Double.MAX_VALUE;
               for (double[] q : p.outline()) {
                  for (List<double[]> w : ways) {
                     if (w.size() >= 2) {
                        best = Math.min(best, Shapes.polyline(q[0], q[1], w));
                     }
                  }
               }

               all++;
               if (best > 12.0) {
                  String k = p.use() + "/" + p.landmark();
                  far.merge(k, 1, Integer::sum);
                  if (on == 1 && far.get(k) <= 2) {
                     out.append(String.format("  %s %s%d: %s at %.0f,%.0f, %.0f from a way%n", tier.id, kind, seed, k, cx, cz, best));
                  }
               }
            }
         }
      }

      OutsideLinks.ON.remove();
      com.settlements2.core.world.PlanCache.OWN.remove();
      out.append(on == 1 ? "on" : "off").append(": outside lots ").append(all).append(", over 12 from any way: ").append(far).append(System.lineSeparator());
      allOf[on] = all;
      // (Houses in a row by a lane get their door paths when built, DoorPaths: the works and landmarks are what is counted.)
      farOf[on] = far.entrySet().stream().filter(e -> !e.getKey().startsWith("house/")).mapToInt(Map.Entry::getValue).sum();
      }

      System.out.println(out);
      org.junit.jupiter.api.Assertions.assertTrue(farOf[1] * 100 <= farOf[0] * 85, out.toString());
   }
}
