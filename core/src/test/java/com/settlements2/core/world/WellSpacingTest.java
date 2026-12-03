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
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.18 (the user 2026-11-14): "wells too close to eachother, i have already told u many times, that shouldnt
 * happen." Every well of a village, a hamlet and a town (the lots' and the green's own) stands at least MIN_APART blocks
 * from every other.
 */
class WellSpacingTest {
   static final double MIN_APART = 32.0;

   @Test
   void noTwoWellsCloseInVillagesHamletsAndTowns() {
      int wells = 0;
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.MARKET_TOWN}) {
         for (int seed = 1; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(seed % 2 == 0 ? SyntheticTerrain.Kind.PLAINS : SyntheticTerrain.Kind.HILLS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            List<double[]> at = new ArrayList<>();
            for (CityPlan.Plot p : build.plan.plots()) {
               if ("well".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
                  at.add(Shapes.centre(p.outline()));
               }
            }

            for (Commons.Piece pc : build.commons()) {
               if (pc.kind() == Commons.WELL) {
                  at.add(new double[]{pc.x(), pc.z()});
               }
            }

            wells += at.size();
            for (int i = 0; i < at.size(); i++) {
               for (int j = 0; j < i; j++) {
                  double d = Math.hypot(at.get(i)[0] - at.get(j)[0], at.get(i)[1] - at.get(j)[1]);
                  assertTrue(d >= MIN_APART, tier + " " + seed + ": two wells " + d + " apart");
               }
            }
         }
      }

      assertTrue(wells > 0, "some wells were planned");
   }
}
