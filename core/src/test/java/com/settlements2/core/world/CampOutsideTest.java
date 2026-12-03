/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The camp outside a fortress's and a citadel's town wall (the user's picks of 2026-11-04: "put most tents outside",
 * "move alot tents and some basic structures outside the walls, so theres some structures between the walls and
 * pallisides"): a camp of tents (since 1a.39 the inside is filled with tents too) and all their cookhouses and ravager stables out there, clear of the
 * wall, within the camp's band; the citadel's inside its outer palisade.
 */
class CampOutsideTest {
   @Test
   void tentsAndBuildingsOutsideTheWall() {
      for (Tier tier : new Tier[]{Tier.FORTRESS, Tier.CITADEL}) {
         int in = 0;
         int out = 0;
         int buildings = 0;
         int wanted = 0;
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0.0, 0.0, tier, seed);
               CityPlan plan = BuildPlan.of(settled.blocks(), settled.land()).plan;
               // (A citadel's town wall is its palisade since the 35th list's 1g.1, the user's pick "palisade + fort"; the camp
               // outside it.)
               CityPlan.Wall town = plan.walls().stream().filter(w -> "outer".equals(w.kind())).findFirst()
                  .orElse(plan.walls().stream().filter(w -> "palisade".equals(w.kind())).findFirst().orElse(null));
               assertNotNull(town, tier + " " + kind + " " + seed + ": a town wall");
               wanted += 2; // (a citadel's cookhouse and stables one each since 1k.4, two each before)
               for (CityPlan.Plot p : plan.plots()) {
                  boolean tent = "tent".equals(p.use()) || "ger".equals(p.use());
                  boolean kitchen = p.landmark() != null && (p.landmark().startsWith("pillager_cookhouse") || p.landmark().startsWith("pillager_ravager_stables"));
                  if (!tent && !kitchen || p.footprint() == null) {
                     continue;
                  }

                  double[] box = Shapes.box(p.footprint());
                  double[] mid = {(box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0};
                  boolean inside = Shapes.inside(town.line(), mid[0], mid[1]);
                  if (tent) {
                     in += inside ? 1 : 0;
                     out += inside ? 0 : 1;
                  } else {
                     assertTrue(!inside, tier + " " + kind + " " + seed + ": " + p.landmark() + " inside the town wall");
                     buildings++;
                  }

                  if (!inside) {
                     // Clear of the wall, its towers; within the camp's band.
                     for (double[] q : p.footprint()) {
                        double d = edge(town.line(), q);
                        assertTrue(!Shapes.inside(town.line(), q[0], q[1]) && d >= 6.0 && d <= 40.0,
                           tier + " " + kind + " " + seed + ": " + p.use() + " " + p.landmark() + " " + d + " off the town wall");
                     }
                  }
               }
            }
         }

         System.out.println("CampOutsideTest: " + tier + ": " + in + " tents inside, " + out + " outside, " + buildings + " of " + wanted
            + " cookhouses and stables outside");
         // (The camp outside stands in full: 347 and 721 tents before 1a.39 filled the inside too, the user's 29th list,
         // "if theres any empty spaces inside pillager settlements, just fill them with tents".)
         // (1k.2, "less camps (half) outside the outer wall of pillager citadel settlements": a citadel's 1350 before, 751
         // since.)
         assertTrue(out >= (tier == Tier.CITADEL ? 600 : 310), tier + ": " + out + " tents outside, " + in + " inside");
         assertTrue(tier != Tier.CITADEL || out <= 800, tier + ": " + out + " tents outside, about half the 1350 wanted");
         assertTrue(buildings >= wanted * 3 / 4, tier + ": " + buildings + " of " + wanted + " cookhouses and stables outside");
      }
   }

   /** A point's distance to a closed line. */
   private static double edge(List<double[]> line, double[] p) {
      double best = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % line.size());
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double len = dx * dx + dz * dz;
         double t = len < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / len));
         best = Math.min(best, Math.hypot(p[0] - a[0] - dx * t, p[1] - a[1] - dz * t));
      }

      return best;
   }
}
