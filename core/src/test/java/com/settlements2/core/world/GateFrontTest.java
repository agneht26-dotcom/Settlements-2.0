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
 * User, 2026-10-14: "no structure should be in front of the outer gates", and again at 16:00: "i still see some
 * structures generating right in front of a outer gate of settlements". Before every outer gate (and its barbican), the
 * gate's width and GATE_FRONT_SIDE each side, GATE_FRONT out: no house standing.
 */
class GateFrontTest {
   @Test
   void nothingIsBuiltBeforeAnOuterGate() {
      int gates = 0;
      StringBuilder bad = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               for (CityPlan.Wall wall : build.plan.walls()) {
                  if (!"outer".equals(wall.kind()) || wall.line().size() < 3) {
                     continue;
                  }

                  List<double[]> line = wall.line();
                  for (double[] g : wall.gates()) {
                     gates++;
                     double[] u = WallLayout.tangent(line, g);
                     double nx = -u[1];
                     double nz = u[0];
                     if (Shapes.inside(line, g[0] + nx * 3.0, g[1] + nz * 3.0)) {
                        nx = -nx;
                        nz = -nz;
                     }

                     double reach = BuildPlan.GATE_FRONT;
                     for (WallLayout.Barbican b : build.walls.barbicans) {
                        if (Math.hypot(b.x() - g[0], b.z() - g[1]) < 6.0) {
                           reach = Math.max(reach, b.to() + BuildPlan.GATE_FRONT);
                        }
                     }

                     double wide = 4.0 + BuildPlan.GATE_FRONT_SIDE;
                     for (int p = 0; p < build.plan.plots().size(); p++) {
                        CityPlan.Plot plot = build.plan.plots().get(p);
                        if (!Houses.builds(plot) || build.moatPlots.contains(p)) {
                           continue;
                        }

                        boolean in = false;
                        for (double out = 0.5; out <= reach && !in; out += 1.0) {
                           for (double side = -wide; side <= wide && !in; side += 1.0) {
                              double px = g[0] + nx * out + u[0] * side;
                              double pz = g[1] + nz * out + u[1] * side;
                              in = !Shapes.inside(line, px, pz) && Shapes.inside(plot.footprint(), px, pz);
                           }
                        }

                        if (in && bad.length() < 1500) {
                           bad.append(String.format("%n  %s %s/%d: a %s before the gate at %.0f, %.0f", kind, tier, seed, plot.use(), g[0], g[1]));
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("GateFrontTest: " + gates + " outer gates");
      assertTrue(gates >= 20, gates + " outer gates");
      assertTrue(bad.length() == 0, "houses before outer gates:" + bad);
   }
}
