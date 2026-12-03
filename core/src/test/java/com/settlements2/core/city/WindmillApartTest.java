/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1o.2 (the user: "windmills are too close to eachother, fix that"; two stood about 40 blocks apart, at (111) -187475 200
 * 554012; their answer: "Windmills at least 96 blocks apart"): no two windmills closer than Countryside.MILL_APART, inside one
 * settlement and between two whose lands meet (CityPlan.within keeps a mill only where half that distance lies on the
 * settlement's own side of every neighbour).
 */
class WindmillApartTest {
   private static List<double[]> mills(CityPlan plan) {
      List<double[]> out = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         if ("windmill".equals(p.landmark()) && p.footprint() != null) {
            double x = 0.0;
            double z = 0.0;
            for (double[] v : p.footprint()) {
               x += v[0];
               z += v[1];
            }

            out.add(new double[]{x / p.footprint().size(), z / p.footprint().size()});
         }
      }

      return out;
   }

   private static final double[] least = {Double.MAX_VALUE};

   private static void apart(String what, List<double[]> mills, StringBuilder faults) {
      for (int i = 0; i < mills.size(); i++) {
         for (int j = i + 1; j < mills.size(); j++) {
            double d = Math.hypot(mills.get(i)[0] - mills.get(j)[0], mills.get(i)[1] - mills.get(j)[1]);
            least[0] = Math.min(least[0], d);
            if (d < Countryside.MILL_APART) {
               faults.append(" ").append(what).append(": two windmills ").append((int)d).append(" blocks apart;");
            }
         }
      }
   }

   @Test
   void windmillsAreFarApart() {
      StringBuilder faults = new StringBuilder();
      StringBuilder out = new StringBuilder("WindmillApartTest:" + System.lineSeparator());
      int total = 0;
      Object[][] cases = {{Tier.CITY, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.PLAINS, 2}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 3},
         {Tier.CAPITAL, SyntheticTerrain.Kind.PLAINS, 4}, {Tier.CAPITAL, SyntheticTerrain.Kind.HILLS, 5}, {Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 6},
         {Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 7}, {Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 8}};
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain land = new SyntheticTerrain((SyntheticTerrain.Kind)cs[1], (Integer)cs[2], 1000.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, (Integer)cs[2]);
         List<double[]> m = mills(settled.blocks());
         total += m.size();
         out.append(tier.id).append(" ").append(cs[1]).append(" ").append(cs[2]).append(": ").append(m.size()).append(" windmills").append(System.lineSeparator());
         apart(tier.id + " " + cs[2], m, faults);
      }

      // Two settlements side by side, their lands meeting (Territory: the land between them shared down the middle).
      Tier tier = Tier.CITY;
      double reach = tier.reach * tier.landFactor();
      for (double gap : new double[]{1.1, 1.4}) {
         for (int seed = 11; seed < 14; seed++) {
            SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 3000.0);
            double dx = reach * gap;
            var a = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
            var b = SettlementPlanner.builtIn().plan(land, dx, 0, tier, seed + 100);
            double core = reach * Territory.CORE;
            List<double[]> both = new ArrayList<>(mills(a.blocks(new Territory(0, 0, reach, List.of(new double[]{dx, 0, core})))));
            both.addAll(mills(b.blocks(new Territory(dx, 0, reach, List.of(new double[]{0, 0, core})))));
            total += both.size();
            out.append("pair gap ").append(gap).append(" seed ").append(seed).append(": ").append(both.size()).append(" windmills").append(System.lineSeparator());
            apart("pair " + gap + " " + seed, both, faults);
         }
      }

      out.append("closest pair of windmills: ").append((int)least[0]).append(" blocks").append(System.lineSeparator());
      System.out.println(out);
      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/claude"));
         java.nio.file.Files.writeString(java.nio.file.Path.of("build/claude/windmill-apart.txt"), out.toString());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      assertTrue(faults.isEmpty(), faults.toString());
      assertTrue(total > 0, "no windmill seen at all");
   }
}
