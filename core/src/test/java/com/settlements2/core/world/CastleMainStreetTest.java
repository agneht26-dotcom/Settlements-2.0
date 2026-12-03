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
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The castle's road on into the town as its main street (the user's 31st list, 1c.18, pick "Becomes the main street",
 * `CastleWalls.mainStreet`), in the world: towns, cities and capitals on several lands. No house stands on the castle's way
 * (WAY_CLEAR either side of its line) nor on a main street (MAIN_CLEAR), and some castles' roads do run on as one.
 */
class CastleMainStreetTest {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void mainStreets() {
      CastleWalls.prebuiltHere(true);
      try {
         Map<String, Integer> n = new TreeMap<>();
         List<String> bad = new ArrayList<>();
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
               for (int seed = 1; seed <= 2; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                  CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
                  String at = tier.id + "-" + kind + "-" + seed;
                  CityPlan.Wall castle = null;
                  for (CityPlan.Wall w : plan.walls()) {
                     if ("castle".equals(w.kind()) && w.line().size() >= 3 && !w.gates().isEmpty()) {
                        castle = w;
                     }
                  }

                  double[] f = castle == null ? null : PolygonCastle.ofWall(castle.line(), castle.gates().get(0));
                  if (f == null) {
                     n.merge("no castle", 1, Integer::sum);
                     continue;
                  }

                  double[] g = castle.gates().get(0);
                  int[] u = WAYS[(int)f[4]];
                  // (Its main street: a street starting on the gate's line out past the gate, running on along it.)
                  List<double[]> main = null;
                  for (List<double[]> st : plan.streets()) {
                     double[] a = st.get(0);
                     double[] b = st.get(st.size() - 1);
                     double along = (a[0] - g[0]) * u[0] + (a[1] - g[1]) * u[1];
                     double off = Math.abs((a[0] - g[0]) * u[1] - (a[1] - g[1]) * u[0]);
                     double run = (b[0] - a[0]) * u[0] + (b[1] - a[1]) * u[1];
                     if (st.size() == 2 && along > 5.0 && off < 0.01 && run > 1.0 && Math.abs((b[0] - a[0]) * u[1] - (b[1] - a[1]) * u[0]) < 0.01) {
                        // (The way's stretch ends WAY_SHORT before the first houses, the street starts 2 before them.)
                        double back = CastleWalls.WAY_SHORT - 2.0;
                        main = List.of(g, new double[]{a[0] - u[0] * back, a[1] - u[1] * back}, b);
                     }
                  }

                  n.merge(main != null ? "main street" : "way only", 1, Integer::sum);
                  if (main == null) {
                     System.out.println("CastleMainStreetTest " + at + ": no main street");
                     continue;
                  }

                  System.out.printf("CastleMainStreetTest %s: the way %.0f long, the main street to %.0f%n", at, Math.hypot(main.get(1)[0] - g[0], main.get(1)[1] - g[1]),
                     Math.hypot(main.get(2)[0] - g[0], main.get(2)[1] - g[1]));
                  for (CityPlan.Plot p : plan.plots()) {
                     if (p.outline().size() < 3 || "citadel".equals(p.landmark())) {
                        continue;
                     }

                     double[] box = Shapes.box(p.outline());
                     boolean on = false;
                     for (int x = (int)Math.floor(box[0]); x <= box[2] && !on; x++) {
                        for (int z = (int)Math.floor(box[1]); z <= box[3] && !on; z++) {
                           on = Shapes.inside(p.outline(), x + 0.5, z + 0.5) && CastleWalls.onMain(main, x + 0.5, z + 0.5);
                        }
                     }

                     if (on) {
                        bad.add(at + ": a " + p.use() + " plot on the castle's way or main street at " + Math.round(box[0]) + " " + Math.round(box[1]));
                     }
                  }
               }
            }
         }

         System.out.println("CastleMainStreetTest: " + n);
         assertTrue(bad.isEmpty(), "houses on the castles' ways and main streets: " + bad);
         assertTrue(n.getOrDefault("main street", 0) >= 4, "castles' roads run on as main streets: " + n);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
