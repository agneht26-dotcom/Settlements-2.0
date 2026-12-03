/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The nobles' mansions (the user's picks of 2026-11-03, docs/picks/core-0y4-landmarks.json mansion_merge): one a
 * settlement, towns and up with a castle the plain one (in the nobles' ward where there is one), every town and market
 * town without a castle the fortified one; inside the walls only, and its template set at build time.
 */
class MansionPlacementTest {
   @Test
   void oneMansionInsideEachTown() {
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      List<String> wrong = new ArrayList<>();
      int planned = 0, set = 0, nobles = 0, plain = 0;
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[(seed - 1) % 3], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            List<double[]> outer = null;
            for (CityPlan.Wall w : build.plan.walls()) {
               outer = "outer".equals(w.kind()) ? w.line() : outer;
            }

            boolean castle = build.plan.plots().stream().anyMatch(p -> "citadel".equals(p.landmark()));
            boolean town = tier != Tier.MARKET_TOWN;
            String want = castle ? town ? "mansion" : null : "mansion_fortified";
            List<Integer> found = new ArrayList<>();
            for (int p = 0; p < build.plan.plots().size(); p++) {
               String l = build.plan.plots().get(p).landmark();
               if ("mansion".equals(l) || "mansion_fortified".equals(l)) {
                  found.add(p);
               }
            }

            String name = tier + " " + kinds[(seed - 1) % 3] + " " + seed + (castle ? " castle" : " no castle");
            if (want == null) {
               if (!found.isEmpty()) {
                  wrong.add(name + ": a mansion where none is wanted");
               }
               continue;
            }

            planned++;
            if (found.size() != 1) {
               wrong.add(name + ": " + found.size() + " mansions planned");
               continue;
            }

            int p = found.get(0);
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!want.equals(plot.landmark())) {
               wrong.add(name + ": " + plot.landmark() + " planned, " + want + " wanted");
            }

            double[] c = Shapes.centre(plot.footprint());
            if (outer != null && !Shapes.inside(outer, c[0], c[1])) {
               wrong.add(name + ": outside the walls");
            }

            nobles += "patriciate".equals(plot.ward()) ? 1 : 0;
            plain += want.equals("mansion") ? 1 : 0;
            build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
            var placed = build.prebuilt.get(p);
            if (placed == null || placed.isEmpty()) {
               double[] b = Shapes.box(plot.footprint());
               wrong.add(name + ": no template fits its " + Math.round(b[2] - b[0]) + "x" + Math.round(b[3] - b[1]) + " lot");
               continue;
            }

            set++;
         }
      }

      System.out.println("MansionPlacementTest " + set + " of " + planned + " set, " + plain + " plain, " + nobles + " in the nobles' ward");
      wrong.forEach(w -> System.out.println("MansionPlacementTest " + w));
      assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + wrong);
      assertEquals(planned, set);
   }
}
