/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A probe (2026-11-04, before the spiked gatehouses: the user's pick "All palisade gates"): every palisade gate of war
 * camps, outposts and citadels, whether it runs along an axis, how far its wall runs straight each side, and what stands
 * in the gatehouse's box (13 x 9 small, 19 x 11 large, centred on the gate) and its pad (half 5 / 8.5 along, 7 in).
 */
@Tag("bench")
class GatehouseCensusProbe {
   @Test
   void gates() {
      Map<String, Integer> tally = new TreeMap<>();
      for (Tier tier : new Tier[]{Tier.OUTPOST, Tier.WAR_CAMP, Tier.CITADEL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed = 1; seed <= 4; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan b = BuildPlan.of(settled.blocks(), settled.land());
               boolean large = tier == Tier.CITADEL;
               double halfW = large ? 9.5 : 6.5;
               double halfD = large ? 5.5 : 4.5;
               double padHalf = large ? 8.5 : 5.0;
               StringBuilder kinds = new StringBuilder();
               for (CityPlan.Wall w : b.plan.walls()) {
                  kinds.append(w.kind()).append('(').append(w.gates().size()).append(") ");
               }

               for (CityPlan.Wall w : b.plan.walls()) {
                  if (!"palisade".equals(w.kind()) || w.line().size() < 3) {
                     continue;
                  }

                  for (double[] g : w.gates()) {
                     double[] u = WallLayout.tangent(w.line(), g);
                     boolean axis = Math.abs(u[0]) > 0.999 || Math.abs(u[1]) > 0.999;
                     double[] run = {straight(w.line(), g, u, 1.0), straight(w.line(), g, u, -1.0)};
                     double nx = -u[1];
                     double nz = u[0];
                     // What lies in the box and the pad: vertices (watchtowers), lots by kind.
                     int vertices = 0;
                     for (double[] v : w.line()) {
                        double a = (v[0] - g[0]) * u[0] + (v[1] - g[1]) * u[1];
                        double c = (v[0] - g[0]) * nx + (v[1] - g[1]) * nz;
                        if (Math.abs(a) <= halfW + 2.0 && Math.abs(c) <= halfD + 2.0 && Math.hypot(a, c) > 0.5) {
                           vertices++;
                        }
                     }

                     Map<String, Integer> inBox = new TreeMap<>();
                     Map<String, Integer> inPad = new TreeMap<>();
                     for (CityPlan.Plot p : b.plan.plots()) {
                        List<double[]> shape = p.footprint() != null ? p.footprint() : p.outline();
                        if (shape == null || shape.size() < 3) {
                           continue;
                        }

                        String what = p.landmark() != null ? p.landmark() : p.use();
                        if (meets(shape, g, u, halfW, halfD)) {
                           inBox.merge(what, 1, Integer::sum);
                        }

                        if (meets(p.outline(), g, u, padHalf, 7.0)) {
                           inPad.merge(what, 1, Integer::sum);
                        }
                     }

                     boolean fits = axis && run[0] >= halfW - 1.0 && run[1] >= halfW - 1.0;
                     tally.merge(tier + (axis ? " axis" : " slanted"), 1, Integer::sum);
                     tally.merge(tier + (fits ? " straight enough" : " too short a run"), 1, Integer::sum);
                     System.out.printf("GatehouseCensusProbe: %s %s %d gate %.0f,%.0f u %.2f,%.2f axis %b runs %.1f / %.1f vertices %d box %s pad %s%n",
                        tier, kind, seed, g[0], g[1], u[0], u[1], axis, run[0], run[1], vertices, inBox, inPad);
                  }
               }

               System.out.println("GatehouseCensusProbe: " + tier + " " + kind + " " + seed + " walls " + kinds + " wall gates in the layout "
                  + b.walls.gates.stream().filter(gg -> gg.kind() == WallLayout.Kind.PALISADE).count());
            }
         }
      }

      System.out.println("GatehouseCensusProbe: " + tally);
   }

   /** How far the line runs straight (within 3 degrees of u) from g in the direction sign * u. */
   private static double straight(List<double[]> line, double[] g, double[] u, double sign) {
      int m = line.size();
      // The piece holding g.
      int at = 0;
      double best = Double.MAX_VALUE;
      for (int i = 0; i < m; i++) {
         double d = Shapes.polyline(g[0], g[1], List.of(line.get(i), line.get((i + 1) % m)));
         if (d < best) {
            best = d;
            at = i;
         }
      }

      double run = 0.0;
      double[] from = g;
      int step = 0;
      int i = at;
      while (step++ < m) {
         // Walk the piece's end in the direction sign * u.
         double[] a = line.get(i);
         double[] e = line.get((i + 1) % m);
         double dx = e[0] - a[0];
         double dz = e[1] - a[1];
         double len = Math.hypot(dx, dz);
         if (len < 1e-9) {
            i = Math.floorMod(i + (sign > 0 ? 1 : -1), m);
            continue;
         }

         double dot = (dx * u[0] + dz * u[1]) / len;
         boolean forward = dot * sign > 0;
         if (Math.abs(dot) < Math.cos(Math.toRadians(3.0))) {
            return run;
         }

         double[] end = forward ? e : a;
         run += Math.hypot(end[0] - from[0], end[1] - from[1]);
         from = end;
         i = Math.floorMod(i + (forward ? 1 : -1), m);
         if (run > 40.0) {
            return run;
         }
      }

      return run;
   }

   /** Whether a shape meets the box centred on g, halfW along u and halfD across. */
   private static boolean meets(List<double[]> shape, double[] g, double[] u, double halfW, double halfD) {
      double nx = -u[1];
      double nz = u[0];
      for (double a = -halfW; a <= halfW; a += 1.0) {
         for (double c = -halfD; c <= halfD; c += 1.0) {
            if (Shapes.inside(shape, g[0] + u[0] * a + nx * c, g[1] + u[1] * a + nz * c)) {
               return true;
            }
         }
      }

      return false;
   }
}
