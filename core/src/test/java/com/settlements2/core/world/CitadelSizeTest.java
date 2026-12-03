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
 * The 39th list's 1k.4 (the user 2026-11-14: citadels half the size; their answer of 2026-11-15, "half the amount of
 * structure or half the area"): a citadel's ground inside its town wall, its pillager buildings and its fort, over four
 * seeds.
 */
class CitadelSizeTest {
   @Test
   void citadelsHalfTheSize() {
      double area = 0.0;
      int buildings = 0;
      int forts = 0;
      int n = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0.0, 0.0, Tier.CITADEL, seed);
            CityPlan plan = settled.blocks();
            CityPlan.Wall town = plan.walls().stream().filter(w -> "outer".equals(w.kind())).findFirst()
               .orElse(plan.walls().stream().filter(w -> "palisade".equals(w.kind())).findFirst().orElse(null));
            n++;
            area += town == null ? 0.0 : Math.abs(polygonArea(town.line()));
            for (CityPlan.Plot p : plan.plots()) {
               if (p.landmark() != null && p.landmark().startsWith("pillager_")) {
                  buildings++;
                  forts += p.landmark().contains("fort") ? 1 : 0;
               }
            }
         }
      }

      System.out.println(String.format("CitadelSizeTest: %d citadels, %.0f square blocks inside the town wall each, %.1f pillager buildings, %d forts", n,
         area / n, buildings / (double)n, forts));
      // (Before 1k.4: 31.5 pillager buildings, 309 000 square blocks; after it half the buildings, 15.8, on 275 000: the
      // ground is the room the warlord's fort needs, 225 across, which at half the ground no longer fitted.)
      assertTrue(forts >= n, forts + " forts in " + n + " citadels");
      assertTrue(buildings / (double)n <= 31.5 / 2.0 + 1.0, buildings / (double)n + " pillager buildings a citadel");
      assertTrue(area / n <= 290000.0, "citadel ground " + area / n);
   }

   /**
    * The 2026-11-19 list's 1m.14 (the user: "some of the pillager citadel settlement varaints are still too big, so make
    * them smaller"): the citadels the high street's long plan took 870 to 920 across, one with no fort at 740, and the
    * widest concentric one, each with its fort and no wider across its town wall than the cap.
    */
   @Test
   void noVariantWiderThanTheCap() {
      List<String> rows = new java.util.ArrayList<>();
      boolean bad = false;
      Object[][] cases = {{SyntheticTerrain.Kind.PLAINS, 3}, {SyntheticTerrain.Kind.HILLS, 3}, {SyntheticTerrain.Kind.HILLTOP, 1},
         {SyntheticTerrain.Kind.HILLTOP, 3}};
      for (Object[] c : cases) {
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)c[0];
         int seed = (Integer)c[1];
         CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0.0, 0.0, Tier.CITADEL, seed).blocks();
         CityPlan.Wall town = plan.walls().stream().filter(w -> ("outer".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3)
            .min(java.util.Comparator.comparingDouble(w -> Math.abs(polygonArea(w.line())))).orElse(null);
         double[] box = town == null ? new double[4] : com.settlements2.core.world.Shapes.box(town.line());
         double wide = Math.max(box[2] - box[0], box[3] - box[1]);
         boolean fort = plan.plots().stream().anyMatch(p -> p.landmark() != null && p.landmark().startsWith("pillager_") && p.landmark().contains("fort"));
         rows.add(String.format("%s/%d %s: %.0f across, %.0f square blocks, fort %b", kind, seed, plan.archetype(), wide,
            town == null ? 0.0 : Math.abs(polygonArea(town.line())), fort));
         // (Before 1m.14: PLAINS/3 high street 743 with no fort, HILLS/3 924, HILLTOP/1 concentric 735, HILLTOP/3 high street 872.)
         bad |= !fort || wide > 760.0;
      }

      System.out.println("CitadelSizeTest 1m.14:" + System.lineSeparator() + String.join(System.lineSeparator(), rows));
      assertTrue(!bad, String.join(System.lineSeparator(), rows));
   }

   static double polygonArea(List<double[]> line) {
      double s = 0.0;
      for (int i = 0; i < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % line.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return s / 2.0;
   }
}
