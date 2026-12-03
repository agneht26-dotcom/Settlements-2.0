/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A landmark built into the town wall (the user's 0u.3, seen at 11582 151 10829 in 2026-10, before the landmarks were
 * prebuilt): every prebuilt landmark's box, as placed, against the town's walls (their built stretches), in bench towns of
 * each walled tier on four grounds. `./gradlew :core:castleBench --tests "*WallLandmarkCheck"`: prints each box within
 * REACH of a wall's middle line.
 */
@Tag("bench")
class WallLandmarkCheck {
   /** How near a wall's middle line a box may come (blocks): the walls are three wide, a block of room beyond. */
   static final double REACH = 2.5;

   @Test
   void check() {
      CastleWalls.prebuiltHere(true);
      try {
         int boxes = 0;
         int into = 0;
         int[] bands = new int[5];
         StringBuilder out = new StringBuilder();
         SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST};
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int k = 0; k < kinds.length; k++) {
               for (int seed = 1; seed <= 2; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(kinds[k], seed, 1000.0);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  RealGround real = CastleTemplateTest.real(terrain);
                  java.util.Set<Long> done = new java.util.HashSet<>();
                  List<CityPlan.Plot> plots = build.plan.plots();
                  for (int p = 0; p < plots.size(); p++) {
                     CityPlan.Plot plot = plots.get(p);
                     if (plot.footprint() == null || plot.landmark() == null) {
                        continue;
                     }

                     double[] c = Shapes.centre(plot.footprint());
                     int cx = Math.floorDiv((int)Math.floor(c[0]), 16);
                     int cz = Math.floorDiv((int)Math.floor(c[1]), 16);
                     if (done.add((long)cx << 32 ^ (cz & 0xffffffffL))) {
                        build.chunk(cx, cz, real);
                     }
                  }

                  for (var e : build.prebuilt.entrySet()) {
                     if (e.getValue().isEmpty()) {
                        continue;
                     }

                     Prebuilt.Placed pl = e.getValue().get();
                     boxes++;
                     double near = Double.MAX_VALUE;
                     String kind = null;
                     for (CityPlan.Wall wall : build.plan.walls()) {
                        if ("castle".equals(wall.kind())) {
                           continue;
                        }

                        List<double[]> line = wall.line();
                        for (int i = 0; i < line.size(); i++) {
                           if (wall.sections() != null && i < wall.sections().size() && !wall.sections().get(i)) {
                              continue;
                           }

                           double[] a = line.get(i);
                           double[] b = line.get((i + 1) % line.size());
                           double d = boxToSegment(pl.x(), pl.z(), pl.x() + pl.w(), pl.z() + pl.d(), a, b);
                           if (d < near) {
                              near = d;
                              kind = wall.kind();
                           }
                        }
                     }

                     bands[near < 5 ? 0 : near < 10 ? 1 : near < 20 ? 2 : near < 1e9 ? 3 : 4]++;
                     if (near < REACH) {
                        into++;
                        out.append(String.format("  %s %s-%d %s at %d %d (%dx%d) %.1f from the %s wall%n", tier.id, kinds[k], seed,
                           pl.entry().id(), pl.x(), pl.z(), pl.w(), pl.d(), near, kind));
                     }
                  }
               }
            }
         }

         System.out.println("WallLandmarkCheck: " + into + " of " + boxes + " prebuilt landmarks within " + REACH + " of a wall's line; nearest under 5, 10, 20, further, no wall: "
            + java.util.Arrays.toString(bands) + "\n" + out);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   /** The distance from the box x0..x1, z0..z1 to the segment a-b (0 where they meet). */
   static double boxToSegment(double x0, double z0, double x1, double z1, double[] a, double[] b) {
      double best = Double.MAX_VALUE;
      int steps = (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / 0.25) + 1;
      for (int s = 0; s <= steps; s++) {
         double t = s / (double)steps;
         double x = a[0] + (b[0] - a[0]) * t;
         double z = a[1] + (b[1] - a[1]) * t;
         double dx = x < x0 ? x0 - x : x > x1 ? x - x1 : 0.0;
         double dz = z < z0 ? z0 - z : z > z1 ? z - z1 : 0.0;
         best = Math.min(best, Math.hypot(dx, dz));
      }

      return best;
   }
}
