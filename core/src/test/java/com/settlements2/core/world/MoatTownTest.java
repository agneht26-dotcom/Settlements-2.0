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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Moat towns (0s.10; the user, 2026-10-15: "moat settlements are really rare now, so u can try to flatten a good enough
 * area to generate 1"): the atlas makes one town, city or capital of each two regions a moat town (0w.27, 2026-10-18:
 * "decrease the moat settlement amout to just 1 per 2 region"; it was one or two a region), none on steep land (0w.54),
 * and such a town gets its moat on hilly land too, the land along it flattened, at most 12 deep (0w.17).
 */
class MoatTownTest {
   @Test
   void onePerTwoRegions() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 9000.0);
      Atlas.Options o = new Atlas.Options();
      o.half = Atlas.REGION;
      Atlas atlas = Atlas.plan(terrain, 7L, o);
      Map<Long, int[]> regions = new HashMap<>();
      for (Atlas.Site s : atlas.sites) {
         if (Atlas.MOAT_TIERS.contains(s.tier())) {
            int[] r = regions.computeIfAbsent(Atlas.moatArea(s.x(), s.z()), k -> new int[2]);
            r[0]++;
            r[1] += s.moat() ? 1 : 0;
         } else {
            assertTrue(!s.moat(), "a moat on a " + s.tier());
         }
      }

      StringBuilder seen = new StringBuilder();
      for (int[] r : regions.values()) {
         seen.append(' ').append(r[1]).append('/').append(r[0]);
         // (Plains: no town stands on steep land, so every two regions with a town have one.)
         assertTrue(r[1] == 1, r[1] + " moat towns of " + r[0]);
      }

      System.out.println("MoatTownTest: moat towns by two regions (moats/towns):" + seen);
      assertTrue(!regions.isEmpty(), "no towns");
   }

   @Test
   void hillyMoatTownFlattened() {
      // (Seed 4 since 2026-11-02: 0y.4's towns grew back to their full size, and seed 3's wall line now rises 12 blocks,
      // more than a flattened moat allows (MOAT_SPREAD); seeds 1-8 but 3 rise 3 to 6.5.)
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 4, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 4);
      BuildPlan plain = BuildPlan.of(settled.blocks(), settled.land());
      BuildPlan moated = BuildPlan.of(settled.blocks(), settled.land(), true);
      BuildPlan refused = BuildPlan.of(settled.blocks(), settled.land(), false);
      double[] plainSpread = spread(plain);
      double[] moatSpread = spread(moated);
      int water = 0;
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
      int[] b = moated.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : moated.chunk(cx, cz, real).blocks) {
               water += k.material() == Material.WATER && k.y() <= moated.walls.moatLevel ? 1 : 0;
            }
         }
      }

      System.out.println("MoatTownTest: on hills, moat " + plain.walls.moat + " by the land's rule, " + moated.walls.moat + " as a moat town ("
         + water + " water blocks at level " + moated.walls.moatLevel + "); the moat's line rises and falls " + plainSpread[0] + " blocks (steps up to "
         + plainSpread[1] + "), flattened " + moatSpread[0] + " (steps up to " + moatSpread[1] + ")");
      assertTrue(moated.walls.moat && water > 200, "a moat town's moat: " + moated.walls.moat + ", " + water + " water blocks");
      assertTrue(!refused.walls.moat, "a town the atlas made no moat town has a moat");
      assertTrue(moatSpread[0] < plainSpread[0] && moatSpread[1] <= WallLayout.MOAT_STEP + 1.0,
         "the moat's land not flattened: " + moatSpread[0] + " against " + plainSpread[0] + ", steps " + moatSpread[1]);
   }

   /** 0w.17 ("max depth should be like 12 blocks"): from the ground beside a moat down to its bed, on hills and plains. */
   @Test
   void moatsAtMostTwelveDeep() {
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.PLAINS}) {
         for (int seed : new int[]{3, 4}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
            BuildPlan moated = BuildPlan.of(settled.blocks(), settled.land(), true);
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, Integer> ground = new HashMap<>();
            Map<Long, Integer> bed = new HashMap<>();
            int[] b = moated.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = moated.chunk(cx, cz, real);
                  java.util.Set<Long> wet = new java.util.HashSet<>();
                  for (ChunkWork.Block k : work.blocks) {
                     if (k.material() == Material.WATER) {
                        wet.add(key(k.x(), k.z()));
                     }
                  }

                  for (ChunkWork.Column c : work.columns) {
                     (c.top() == Material.GRAVEL && wet.contains(key(c.x(), c.z())) ? bed : ground).put(key(c.x(), c.z()), c.y());
                  }
               }
            }

            int deepest = 0;
            for (Map.Entry<Long, Integer> e : bed.entrySet()) {
               int x = (int)(e.getKey() >> 32);
               int z = (int)(long)e.getKey().intValue();
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  Integer g = ground.get(key(x + d[0], z + d[1]));
                  deepest = g == null ? deepest : Math.max(deepest, g - e.getValue());
               }
            }

            System.out.println("MoatTownTest: " + kind + " " + seed + ": moat " + moated.walls.moat + ", the ground along it rises " + moated.walls.moatSpread
               + ", " + bed.size() + " bed blocks, deepest " + deepest);
            assertTrue(!moated.walls.moat || deepest <= WallLayout.MOAT_DEEPEST, kind + " " + seed + ": a moat " + deepest + " deep");
         }
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** How far the ground rises and falls along the moat's middle line, and its biggest step between samples 4 apart. */
   private static double[] spread(BuildPlan build) {
      List<double[]> outer = null;
      for (CityPlan.Wall w : build.plan.walls()) {
         outer = "outer".equals(w.kind()) ? w.line() : outer;
      }

      double off = WallLayout.profile("outer", build.plan.tier()).thickness() / 2.0 + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH / 2.0;
      List<Double> heights = new ArrayList<>();
      double step = 0.0;
      for (int i = 0; i < outer.size(); i++) {
         double[] a = outer.get(i);
         double[] c = outer.get((i + 1) % outer.size());
         double len = Math.hypot(c[0] - a[0], c[1] - a[1]);
         double prev = Double.NaN;
         for (double t = 0.0; t <= len; t += 4.0) {
            double x = a[0] + (c[0] - a[0]) * t / len;
            double z = a[1] + (c[1] - a[1]) * t / len;
            // (Out of the town: the side outside the wall's line.)
            double nx = -(c[1] - a[1]) / len;
            double nz = (c[0] - a[0]) / len;
            if (Shapes.inside(outer, x + nx * off, z + nz * off)) {
               nx = -nx;
               nz = -nz;
            }

            if (Shapes.inside(outer, x + nx * off, z + nz * off)) {
               continue;
            }

            double px = x + nx * off;
            double pz = z + nz * off;
            if (!build.ground.covers(px, pz) || build.ground.kind(px, pz) == GroundPlan.WATER) {
               prev = Double.NaN;
               continue;
            }

            double h = build.ground.target(px, pz);
            heights.add(h);
            step = Double.isNaN(prev) ? step : Math.max(step, Math.abs(h - prev));
            prev = h;
         }
      }

      double lo = heights.stream().mapToDouble(Double::doubleValue).min().orElse(0.0);
      double hi = heights.stream().mapToDouble(Double::doubleValue).max().orElse(0.0);
      return new double[]{hi - lo, step};
   }
}
