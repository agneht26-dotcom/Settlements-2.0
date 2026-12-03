/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.city.SettlementPlanner;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The citadel's outer palisade (the user's pick citadel_4: "citadel get town wall and palisades as outer ring"): a ring of
 * 1.0's pillager palisade round the town wall, clear of it, round all their buildings, its gates where the roads leave,
 * square to the world's axes there.
 */
class CitadelPalisadeTest {
   @Test
   void outerRingRoundTheTownWall() {
      try {
         int sites = 0;
         int gates = 0;
         int square = 0;
         int outside = 0;
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0.0, 0.0, Tier.CITADEL, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               CityPlan plan = build.plan;
               CityPlan.Wall town = plan.walls().stream().filter(w -> "outer".equals(w.kind())).findFirst().orElse(null);
               CityPlan.Wall ring = plan.walls().stream().filter(w -> "palisade".equals(w.kind())).findFirst().orElse(null);
               assertNotNull(ring, kind + " " + seed + ": a palisade");
               // (Since the 35th list's 1g.1, the user's pick "palisade + fort": a citadel with a fort has its palisade on the
               // town wall's line and no outer ring; the camp stands outside it (CampOutsideTest). Only a citadel with no room
               // for its fort keeps the stone town wall with the palisade round it, checked here as before.)
               boolean merged = town == null;
               if (merged) {
                  town = ring;
               }

               sites++;
               // The town wall wholly inside, clear of its towers.
               for (double[] p : merged ? List.<double[]>of() : town.line()) {
                  assertTrue(Shapes.inside(ring.line(), p[0], p[1]) && edge(ring.line(), p) >= 8.0, kind + " " + seed + ": the wall's corner "
                     + p[0] + ", " + p[1] + " " + edge(ring.line(), p) + " off the ring");
               }

               // Every building of theirs inside it.
               for (CityPlan.Plot p : merged ? List.<CityPlan.Plot>of() : plan.plots()) {
                  if (p.footprint() != null) {
                     for (double[] q : p.footprint()) {
                        assertTrue(Shapes.inside(ring.line(), q[0], q[1]), kind + " " + seed + ": " + p.landmark() + " " + p.use() + " outside the ring, " + edge(town.line(), q) + " off the town wall, inside it " + Shapes.inside(town.line(), q[0], q[1]) + ", " + edge(ring.line(), q) + " off the ring");
                     }
                  }
               }

               // Each gate on a road, the ring square to the axes there; every road crossing it at a gate.
               for (double[] g : ring.gates()) {
                  gates++;
                  boolean onRoad = false;
                  for (List<double[]> road : plan.roads()) {
                     onRoad |= edge(road, g, false) < 2.0;
                  }

                  assertTrue(onRoad, kind + " " + seed + ": gate " + g[0] + ", " + g[1] + " on no road");
                  double[] u = WallLayout.tangent(ring.line(), g);
                  square += Math.abs(u[0]) > 0.999 || Math.abs(u[1]) > 0.999 ? 1 : 0;
               }

               for (List<double[]> road : plan.roads()) {
                  for (int i = 0; i + 1 < road.size(); i++) {
                     double[] a = road.get(i);
                     double[] b = road.get(i + 1);
                     if (Shapes.inside(ring.line(), a[0], a[1]) != Shapes.inside(ring.line(), b[0], b[1])) {
                        double best = Double.MAX_VALUE;
                        for (double[] g : ring.gates()) {
                           best = Math.min(best, edge(List.of(a, b), g, false));
                        }

                        assertTrue(best < 3.0, kind + " " + seed + ": a road out through no gate (" + best + " from one)");
                     }
                  }
               }

               // Built: 1.0's stakes beyond the town wall.
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               if (seed == 1) {
                  int[] b = build.bounds();
                  for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                     for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                        for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                           // (The palisade on the town wall's line, 1g.1: its stakes are the ring.)
                           if (k.material() == Material.PILLAGER_STAKE && (merged || !Shapes.inside(town.line(), k.x() + 0.5, k.z() + 0.5)
                              && edge(town.line(), new double[]{k.x() + 0.5, k.z() + 0.5}) > 6.0)) {
                              outside++;
                           }
                        }
                     }
                  }
               }

               double[] box = Shapes.box(ring.line());
               System.out.println("CitadelPalisadeTest: " + kind + " " + seed + ": ring " + (int)(box[2] - box[0]) + " x " + (int)(box[3] - box[1]) + ", "
                  + ring.gates().size() + " gates, " + ring.sections().stream().filter(s -> !s).count() + " of " + ring.sections().size()
                  + " sections over water");
            }
         }

         System.out.println("CitadelPalisadeTest: " + sites + " citadels, " + gates + " gates (" + square + " square), " + outside + " stakes outside the town wall");
         assertTrue(gates >= sites * 2, gates + " gates");
         assertTrue(square >= gates * 0.75, square + " of " + gates + " gates square");
         assertTrue(outside > 1500, outside + " stakes outside the town walls");
      } finally {
      }
   }

   /** A point's distance to a closed line. */
   private static double edge(List<double[]> line, double[] p) {
      return edge(line, p, true);
   }

   private static double edge(List<double[]> line, double[] p, boolean closed) {
      double best = Double.MAX_VALUE;
      int n = closed ? line.size() : line.size() - 1;
      for (int i = 0; i < n; i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % line.size());
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double len = dx * dx + dz * dz;
         double t = len < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / len));
         best = Math.min(best, Math.hypot(p[0] - a[0] - dx * t, p[1] - a[1] - dz * t));
      }

      return best;
   }
}
