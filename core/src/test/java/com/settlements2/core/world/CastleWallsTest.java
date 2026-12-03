/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The castle walls drawn round the building (the user, 2026-10-19: "can u not make it so the castle walls generate in
 * the shape of the castles building inside, but bigger?", then pentagons and hexagons; `docs/CASTLES.md` steps B3 and P2):
 * a castle wall is the polygon castle's own shape (a pentagon, a capital's a hexagon) a bailey out from it, inside the
 * castle's land; its one gate in the middle of the front side, the castle's front facing it; the town's wall leaves no
 * stretch to the old castle line (it runs out to the new wall); a street reaches the new gate.
 */
class CastleWallsTest {
   @Test
   void castleWallsRoundTheBuilding() {
      Map<String, Integer> n = new HashMap<>();
      StringBuilder faults = new StringBuilder();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[(seed - 1) % kinds.length], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            CityPlan plan = settled.blocks();
            String at = " " + tier.id + seed + ":";
            CityPlan.Wall castle = null;
            for (CityPlan.Wall w : plan.walls()) {
               castle = "castle".equals(w.kind()) ? w : castle;
            }

            if (castle == null) {
               // (A town has a castle only by chance; a city and a capital always.)
               if (tier != Tier.TOWN) {
                  faults.append(at).append(" no castle wall;");
               }

               continue;
            }

            n.merge("castles", 1, Integer::sum);
            double[] gp = castle.gates().isEmpty() ? null : castle.gates().get(0);
            if (!CastleWalls.drawn(castle.line(), gp)) {
               n.merge("castles not drawn round a building", 1, Integer::sum);
               continue;
            }

            n.merge("drawn round the building", 1, Integer::sum);
            BuildPlan build = BuildPlan.of(plan, settled.land());
            PolygonCastle b = build.castles().isEmpty() ? null : build.castles().get(0).building;
            double[] wd = PolygonCastle.ofWall(castle.line(), gp);
            if (b == null || b.n != (int)wd[0] || b.n != (b.n == 4 && PolygonCastle.sides(tier.id) == 5 && !"city".equals(tier.id) ? 4 : PolygonCastle.sides(tier.id)) || Math.hypot(b.cx - wd[1], b.cz - wd[2]) > 0.01
               || Math.abs(b.radius - CastleWalls.buildingRadius(tier.id, b.n, wd[3])) > 0.01) {
               faults.append(at).append(" the castle not the one the wall was drawn round;");
               continue;
            }

            // One gate, on the wall's line, the building's front toward it.
            if (castle.gates().size() != 1) {
               faults.append(at).append(" gates ").append(castle.gates().size()).append(";");
               continue;
            }

            double[] g = castle.gates().get(0);
            if (Shapes.edge(g[0], g[1], castle.line()) > 0.5) {
               faults.append(at).append(" the gate off the wall;");
            }

            double[] fm = PolygonCastle.mid(b.frontA, b.frontB);
            if (Castles.way(g[0] - b.cx, g[1] - b.cz) != b.front || Castles.way(fm[0] - b.cx, fm[1] - b.cz) != b.front) {
               faults.append(at).append(" the castle's front not toward the gate;");
            }

            // No other wall's stretch left along the old castle line (the castle's land, its plot): the town's wall runs out
            // to the new castle wall instead.
            List<double[]> land = null;
            for (CityPlan.Plot plot : plan.plots()) {
               land = "citadel".equals(plot.landmark()) ? plot.outline() : land;
            }

            for (CityPlan.Wall w : plan.walls()) {
               if (w == castle) {
                  continue;
               }

               List<double[]> line = w.line();
               for (int i = 0; i < line.size(); i++) {
                  if (w.sections().get(i)) {
                     continue;
                  }

                  double[] p = line.get(i);
                  double[] q = line.get((i + 1) % line.size());
                  double mx = (p[0] + q[0]) / 2.0;
                  double mz = (p[1] + q[1]) / 2.0;
                  boolean toCastle = Shapes.edge(mx, mz, castle.line()) < 1.0;
                  n.merge("stretches left to the castle", toCastle ? 1 : 0, Integer::sum);
                  if (!toCastle && land != null && Shapes.edge(mx, mz, land) < 2.0) {
                     faults.append(at).append(" a ").append(w.kind()).append(" wall's stretch left to the old castle line at ").append(Math.round(mx)).append(",")
                        .append(Math.round(mz)).append(";");
                  }
               }
            }

            // No other wall's built stretch through the castle (the 26th list's 0x.13, "walls going through castles").
            for (CityPlan.Wall w : plan.walls()) {
               if (w == castle) {
                  continue;
               }

               List<double[]> line = w.line();
               for (int i = 0; i < line.size(); i++) {
                  if (i >= w.sections().size() || !w.sections().get(i)) {
                     continue;
                  }

                  double[] p = line.get(i);
                  double[] q = line.get((i + 1) % line.size());
                  for (double f = 0.05; f < 1.0; f += 0.05) {
                     double x = p[0] + (q[0] - p[0]) * f;
                     double z = p[1] + (q[1] - p[1]) * f;
                     if (Shapes.inside(castle.line(), x, z) && Shapes.edge(x, z, castle.line()) > 1.0) {
                        faults.append(at).append(" a ").append(w.kind()).append(" wall through the castle at ").append(Math.round(x)).append(",").append(Math.round(z)).append(";");
                        break;
                     }
                  }
               }
            }

            // A street reaching the gate.
            boolean street = false;
            for (List<double[]> s : plan.streets()) {
               for (double[] v : s) {
                  street |= Math.hypot(v[0] - g[0], v[1] - g[1]) < 1.0;
               }
            }

            n.merge(street ? "gates with a street" : "gates without a street", 1, Integer::sum);
         }
      }

      System.out.println("CastleWallsTest: " + n + faults);
      assertTrue(faults.length() == 0, faults.toString());
      assertTrue(n.getOrDefault("drawn round the building", 0) >= n.getOrDefault("castles", 0) - 2, "castles drawn round their buildings " + n);
      assertTrue(n.getOrDefault("gates without a street", 0) <= 1, "streets to the castle gates " + n);
   }
}
