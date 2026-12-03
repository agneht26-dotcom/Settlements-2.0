/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.35 ("castle path not connecting to main road properly"; a city's castle way ran up to a short piece of
 * wall standing in the forecourt garden and ended there): each castle's way up to its gate, on past its foot by PAST
 * blocks, and its bends on to the town's streets, built as the game builds them; every standing wall piece (not the
 * castle's own) within REACH of them is listed with its wall's kind and length. Cities and capitals on every kind of land,
 * seeds 1 to 6; `core/build/castle-way-walls.txt`.
 */
@Tag("probe") // (a probe of many cities on 12 threads: `castleProbe`, not the tests; it ran the tests' JVM out of memory)
class CastleWayWallProbe {
   static final double PAST = 12.0;
   static final double REACH = 3.0;
   /** A wall piece passing this near a gate is the gate's (blocks). */
   static final double GATED = 6.0;

   @Test
   void wallsOnCastleWays() throws Exception {
      List<String> names = new ArrayList<>();
      List<Future<String>> lines = new ArrayList<>();
      ExecutorService pool = Executors.newFixedThreadPool(12);
      try {
         for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
            for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
               for (int seed = 1; seed <= 6; seed++) {
                  int s = seed;
                  names.add(tier.id + " " + kind + " " + seed);
                  lines.add(pool.submit(() -> {
                     CastleWalls.prebuiltHere(true);
                     try {
                        var settled = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, s, 1000.0), 0, 0, tier, s);
                        return onWays(BuildPlan.of(settled.blocks(), settled.land()));
                     } finally {
                        CastleWalls.prebuiltHere(false);
                     }
                  }));
               }
            }
         }

         StringBuilder report = new StringBuilder();
         int hit = 0;
         int ways = 0;
         for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).get();
            report.append(names.get(i)).append(": ").append(line).append('\n');
            hit += line.contains("wall ") ? 1 : 0;
            ways += line.startsWith("no way") ? 0 : 1;
         }

         report.append(hit).append(" of ").append(ways).append(" castle ways with a wall piece on them\n");
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "castle-way-walls.txt"), report);
         System.out.print(report);
         assertTrue(ways > 0);
      } finally {
         pool.shutdownNow();
      }
   }

   static String onWays(BuildPlan build) {
      List<GroundPlan.Way> ways = build.ground.ways();
      if (ways.isEmpty()) {
         return "no way";
      }

      StringBuilder out = new StringBuilder();
      for (GroundPlan.Way w : ways) {
         // (The way and on past its foot, and the bends near it.)
         List<double[][]> lines = new ArrayList<>();
         double far = w.length() + PAST;
         lines.add(new double[][]{{w.gx(), w.gz()}, {w.gx() + w.ox() * far, w.gz() + w.oz() * far}});
         double[] foot = {w.gx() + w.ox() * w.length(), w.gz() + w.oz() * w.length()};
         for (double[] b : build.ground.bends()) {
            if (Math.hypot(b[0] - foot[0], b[1] - foot[1]) < 24.0 || Math.hypot(b[0] - w.gx(), b[1] - w.gz()) < w.length() + 24.0) {
               lines.add(new double[][]{{b[0], b[1]}, {b[2], b[3]}});
            }
         }

         out.append(String.format("way at %.0f %.0f out %.0f %.0f length %.0f (%d bends)", w.gx(), w.gz(), w.ox(), w.oz(), w.length(), lines.size() - 1));
         for (WallLayout.Piece p : build.walls.pieces) {
            Integer wi = build.walls.wallOf(p);
            String kind = wi == null ? "?" : build.plan.walls().get(wi).kind();
            if ("castle".equals(kind)) {
               continue;
            }

            // (A piece at a gate (its gatehouse, its towers' stretch) lets the way through.)
            boolean gated = false;
            for (WallLayout.Gate gt : build.walls.gates) {
               gated |= Shapes.segment(gt.x(), gt.z(), new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) < GATED;
            }

            for (double[][] l : lines) {
               double d = segSeg(p.ax(), p.az(), p.bx(), p.bz(), l[0], l[1]);
               if (!gated && d < p.half() + REACH) {
                  out.append(String.format(" | wall %s piece %.0f %.0f-%.0f %.0f (%.0f long), %.1f off the %s", kind, p.ax(), p.az(), p.bx(), p.bz(),
                     Math.hypot(p.bx() - p.ax(), p.bz() - p.az()), d, l == lines.get(0) ? "way" : "bend"));
                  break;
               }
            }
         }

         out.append(" ;; ");
      }

      return out.toString();
   }

   private static double segSeg(double ax, double az, double bx, double bz, double[] c, double[] d) {
      double best = Double.MAX_VALUE;
      for (int i = 0; i <= 20; i++) {
         double t = i / 20.0;
         best = Math.min(best, Shapes.segment(ax + (bx - ax) * t, az + (bz - az) * t, c, d));
         best = Math.min(best, Shapes.segment(c[0] + (d[0] - c[0]) * t, c[1] + (d[1] - c[1]) * t, new double[]{ax, az}, new double[]{bx, bz}));
      }

      return best;
   }
}
