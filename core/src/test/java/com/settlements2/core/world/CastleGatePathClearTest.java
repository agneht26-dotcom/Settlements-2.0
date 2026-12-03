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
 * LIST-41 1o.18 (the user: "structure sitting on top of the connection between the castle gates and the settlement paths";
 * capital #0, a small house on the paved path running from the castle's gate to the town's paths): no house is built on the
 * castle gate's path, the way out of its gate (GroundPlan.Way, `length` out along (ox, oz)) and the bend on from its end to the
 * town's street, PATH_HALF either side (BuildPlan.onRamp leaves such a lot a yard), on synthetic capitals, cities, towns and
 * market towns with a castle as the game draws them (CastleWalls.prebuiltHere). Without the rule (BuildPlan.PATH_CLEAR off)
 * the same towns have houses on it.
 */
class CastleGatePathClearTest {
   @Test
   void noHouseOnTheCastleGatePath() {
      List<String> without = new ArrayList<>();
      List<String> with = new ArrayList<>();
      int ways = 0;
      CastleWalls.prebuiltHere(true);
      try {
         for (int pass = 0; pass < 2; pass++) {
            BuildPlan.PATH_CLEAR.set(pass == 1);
            List<String> bad = pass == 1 ? with : without;
            for (Tier tier : new Tier[]{Tier.CAPITAL, Tier.CITY, Tier.TOWN, Tier.MARKET_TOWN}) {
               for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.COAST,
                  SyntheticTerrain.Kind.MOUNTAIN_VALLEY}) {
                  for (int seed = 1; seed <= 5; seed++) {
                     SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                     var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
                     BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                     for (GroundPlan.Way w : build.ground.ways()) {
                        if (w.inside()) {
                           continue;
                        }

                        ways += pass;
                        double[] a = {w.gx(), w.gz()};
                        double[] b = {w.gx() + w.ox() * w.length(), w.gz() + w.oz() * w.length()};
                        // (The way, and the bends on from it to the town's streets: {from x, z, to x, z} starting where it ends.)
                        List<double[][]> legs = new ArrayList<>();
                        legs.add(new double[][]{a, b});
                        for (double[] bend : build.ground.bends()) {
                           if (Math.hypot(bend[0] - b[0], bend[1] - b[1]) < 3.0) {
                              legs.add(new double[][]{{bend[0], bend[1]}, {bend[2], bend[3]}});
                           }
                        }

                        List<CityPlan.Plot> plots = build.plan.plots();
                        for (int i = 0; i < plots.size(); i++) {
                           CityPlan.Plot p = plots.get(i);
                           // (A house built: not a landmark, field or yard, and not a lot left a yard by the ramp's rule.)
                           if (p.footprint() == null || p.footprint().size() < 3 || !Houses.builds(p) || build.onRamp(i)) {
                              continue;
                           }

                           double[] box = Shapes.box(p.footprint());
                           for (int l = 0; l < legs.size(); l++) {
                              boolean on = false;
                              double[] cell = null;
                              for (double x = Math.floor(box[0]); x <= box[2] && !on; x += 1.0) {
                                 for (double z = Math.floor(box[1]); z <= box[3] && !on; z += 1.0) {
                                    on = Shapes.inside(p.footprint(), x + 0.5, z + 0.5) && Shapes.segment(x + 0.5, z + 0.5, legs.get(l)[0], legs.get(l)[1]) < BuildPlan.PATH_HALF;
                                    cell = new double[]{x + 0.5, z + 0.5};
                                 }
                              }

                              if (on) {
                                 bad.add(tier.id + "-" + kind + "-" + seed + " house at " + (int)box[0] + "," + (int)box[1] + " on " + (l == 0 ? "the way" : "its bend")
                                    + " of length " + (int)w.length() + " from " + (int)a[0] + "," + (int)a[1] + " (cell " + cell[0] + "," + cell[1] + " onGatePath "
                                    + build.onGatePath(cell[0], cell[1]) + ", switch " + BuildPlan.PATH_CLEAR.get() + ", use " + p.use() + ", landmark " + p.landmark()
                                    + ", builds " + Houses.builds(p) + ")");
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      } finally {
         BuildPlan.PATH_CLEAR.remove();
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("CastleGatePathClearTest: " + ways + " castle gate paths; houses on them without the rule " + without.size() + " " + without + ", with it " + with.size() + " " + with);
      assertTrue(ways >= 20, "castle gate paths " + ways);
      assertTrue(!without.isEmpty(), "the scene has houses on a castle gate's path without the rule");
      assertTrue(with.isEmpty(), with.toString());
   }
}
