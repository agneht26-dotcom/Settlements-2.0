/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * Great cathedrals in cities and capitals (0s.8; the user, 2026-10-15: "big cathedrals ... in big settlements"): the
 * cathedral ward takes a block a whole cathedral fits in as an axis-aligned rectangle (Cathedral.rateLocation), on the
 * block's side toward the plaza, its close open; ChatGPT's builder then raises the whole church, twin west towers or a
 * crossing tower, not its small oratory. Checked 2026-10-17 on 24 plans: 4 of 16 whole before, 20 of 24 after.
 */
class GreatCathedralTest {
   @Test
   void citiesAndCapitalsGetWholeCathedrals() {
      int plans = 0;
      int whole = 0;
      StringBuilder forms = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed : new int[]{3, 5, 7, 11}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1400.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               @Override
               public int ground(int x, int z) {
                  return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
               }

               @Override
               public boolean water(int x, int z) {
                  return terrain.water(x + 0.5, z + 0.5);
               }
            };
            for (int id = 0; id < build.plan.plots().size(); id++) {
               CityPlan.Plot p = build.plan.plots().get(id);
               if (!"cathedral".equals(p.landmark()) || p.footprint() == null) {
                  continue;
               }

               plans++;
               // (Building a chunk of it builds the landmark once: LandmarkLayout.built.)
               double[] box = Shapes.box(p.footprint());
               build.chunk(Math.floorDiv((int)box[0], 16), Math.floorDiv((int)box[1], 16), real);
               LandmarkLayout.Built built = build.landmarks.get(id);
               String form = built == null ? "-" : built.form();
               // (Its template placed counts as whole: since 2026-11-03 a kind with templates no longer runs the old builder.)
               boolean full = form.contains("cathedral") && !form.contains("oratory")
                  && (!built.blocks().isEmpty() || build.prebuilt.getOrDefault(id, java.util.Optional.empty()).isPresent());
               whole += full ? 1 : 0;
               forms.append(' ').append(tier).append(' ').append(seed).append(": ").append(form).append(';');
            }
         }
      }

      System.out.println("GreatCathedralTest: " + whole + " whole cathedrals of " + plans + ":" + forms);
      assertTrue(plans >= 7 && whole >= plans - 1, whole + " whole cathedrals of " + plans + ":" + forms);
   }
}
