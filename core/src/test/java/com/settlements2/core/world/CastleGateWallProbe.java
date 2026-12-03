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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.19 ("wierd walls in front of castle gate"; a capital's castle with four or five walls fanning out
 * from before its gate): how many standing pieces of the other walls (town, inner rings) come within NEAR blocks of a
 * castle's gate, per settlement; printed for judging.
 */
@Tag("probe") // (a probe of many cities on 12 threads: `castleProbe`, not the tests; it ran the tests' JVM out of memory)
class CastleGateWallProbe {
   static final double NEAR = 14.0;

   @Test
   void wallsBeforeCastleGates() {
      CastleWalls.prebuiltHere(true);
      try {
         int castles = 0;
         int crowded = 0;
         int fans = 0;
         for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
               for (int seed = 1; seed <= 4; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                  CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
                  for (CityPlan.Wall castle : plan.walls()) {
                     if (!"castle".equals(castle.kind())) {
                        continue;
                     }

                     castles++;
                     // (Every other wall's line ends at the castle's: where they reach it, and how many reach it within 30 blocks of
                     // each other.)
                     java.util.List<double[]> reach = new java.util.ArrayList<>();
                     StringBuilder kinds = new StringBuilder();
                     for (CityPlan.Wall w : plan.walls()) {
                        if (w == castle) {
                           continue;
                        }

                        for (double[] v : w.line()) {
                           if (Shapes.edge(v[0], v[1], castle.line()) < 6.0) {
                              reach.add(v);
                              kinds.append(' ').append(w.kind());
                           }
                        }
                     }

                     int most = 0;
                     for (double[] a : reach) {
                        int n = 0;
                        for (double[] b : reach) {
                           n += Math.hypot(a[0] - b[0], a[1] - b[1]) < 30.0 ? 1 : 0;
                        }
                        most = Math.max(most, n);
                     }

                     fans += most >= 3 ? 1 : 0;
                     System.out.printf("CastleGateWallProbe: %s %s %d: %d wall corners at the castle's wall (%s), at most %d within 30 blocks%n", tier.id, kind, seed, reach.size(), kinds.toString().trim(), most);
                     for (double[] g : castle.gates()) {
                        int near = 0;
                        StringBuilder which = new StringBuilder();
                        for (CityPlan.Wall w : plan.walls()) {
                           if (w == castle) {
                              continue;
                           }

                           List<double[]> line = w.line();
                           for (int i = 0; i < line.size(); i++) {
                              boolean standing = w.sections() == null || i >= w.sections().size() || w.sections().get(i);
                              double[] a = line.get(i);
                              double[] b = line.get((i + 1) % line.size());
                              if (standing && Shapes.segment(g[0], g[1], a, b) < NEAR) {
                                 near++;
                                 which.append(' ').append(w.kind()).append('#').append(i);
                              }
                           }
                        }

                        crowded += near >= 2 ? 1 : 0;
                        System.out.printf("CastleGateWallProbe: %s %s %d gate %.0f,%.0f: %d wall pieces within %.0f:%s%n", tier.id, kind, seed, g[0], g[1], near, NEAR, which);
                     }
                  }
               }
            }
         }

         System.out.println("CastleGateWallProbe: " + castles + " castles, " + crowded + " gates with two or more wall pieces before them, " + fans + " castles with three or more wall corners together on their wall");
         assertTrue(castles > 0);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
