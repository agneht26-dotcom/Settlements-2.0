/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Stairs between levels (the user's pick of 2026-11-19, docs/picks/castle-fit-and-street-flights-2026-11-19.json, after the
 * picture sheet street-flights-explained.png): where two ways lie side by side three or more apart with a stone bank
 * between, a way up the bank; from the low way at each spot StreetStepProbe found, a walk reaches the high way's level
 * within WALK blocks, never climbing more than a block a step (a stair's top is a whole block up, a slab's half).
 */
class StairsBetweenLevelsTest {
   /** How far round from the spot a walk may go to find the way up. */
   private static final int WALK = 20;
   private static final Set<Material> WAYS = Set.of(Material.DIRT_PATH, Material.GRAVEL, Material.COBBLE, Material.PAVING);

   /** {tier, land, seed, low x, low z, high x, high z}: StreetStepProbe's way-way 3+ spots. */
   private static final Object[][] SPOTS = {
      {Tier.TOWN, SyntheticTerrain.Kind.RIVER, 2, 55, -54, 56, -54},
      {Tier.TOWN, SyntheticTerrain.Kind.RIVER, 2, 59, -51, 58, -51},
      {Tier.CITY, SyntheticTerrain.Kind.RIVER, 1, -72, 63, -73, 63},
      {Tier.CITY, SyntheticTerrain.Kind.RIVER, 1, -302, -60, -303, -60},
   };

   @Test
   void eachBankHasAWayUp() {
      List<String> stuck = new ArrayList<>();
      CastleWalls.prebuiltHere(true);
      try {
         for (Object[] s : SPOTS) {
            Tier tier = (Tier)s[0];
            int lx = (Integer)s[3];
            int lz = (Integer)s[4];
            Ground g = Ground.of(tier, (SyntheticTerrain.Kind)s[1], (Integer)s[2], lx - WALK - 1, lz - WALK - 1, lx + WALK + 1, lz + WALK + 1);
            String where = tier.id + " " + lx + " " + lz;
            String walk = g.walk(lx, lz, g.cols.get(key((Integer)s[5], (Integer)s[6])).y() + 1);
            System.out.println("StairsBetweenLevelsTest: " + where + ": " + walk);
            if (walk.startsWith("stuck")) {
               stuck.add(where + ": " + walk);
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      assertTrue(stuck.isEmpty(), "no way up the bank: " + stuck);
   }

   /**
    * Census (run with S2_STEP_PROBE=1): every way column with a way or open lot three or more above it beside it, in the
    * three probe towns; how many find no way up within WALK, grouped by rise, with examples.
    */
   @Test
   @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "S2_STEP_PROBE", matches = "1")
   void census() {
      Map<String, Integer> groups = new TreeMap<>();
      Map<String, String> example = new TreeMap<>();
      List<Runnable> dumps = new ArrayList<>();
      CastleWalls.prebuiltHere(true);
      try {
         Object[][] towns = {{Tier.TOWN, SyntheticTerrain.Kind.RIVER, 2}, {Tier.CITY, SyntheticTerrain.Kind.RIVER, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2}};
         for (Object[] t : towns) {
            Tier tier = (Tier)t[0];
            Ground g = Ground.of(tier, (SyntheticTerrain.Kind)t[1], (Integer)t[2], Integer.MIN_VALUE, 0, 0, 0);
            String town = tier.id + "-" + ((SyntheticTerrain.Kind)t[1]).name().toLowerCase() + "-" + t[2];
            if (town.equals("city-hills-2")) {
               dumps.add(() -> g.dump("stuck-" + town + "_28_465", 28, 465));
               dumps.add(() -> g.dump("stuck-" + town + "_450_-81", 450, -81));
            }

            for (ChunkWork.Column w : g.cols.values()) {
               if (!WAYS.contains(w.top()) || w.y() < g.land.seaLevel() || g.blocked.contains(key(w.x(), w.z()))) {
                  continue;
               }

               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  ChunkWork.Column n = g.cols.get(key(w.x() + d[0], w.z() + d[1]));
                  if (n == null || n.y() - w.y() < 3 || g.blocked.contains(key(n.x(), n.z()))) {
                     continue;
                  }

                  String walk = g.walk(w.x(), w.z(), n.y() + 1);
                  String grp = (walk.startsWith("stuck") ? "STUCK" : "up") + " rise " + Math.min(6, n.y() - w.y()) + " to " + (WAYS.contains(n.top()) ? "way" : n.top().name().toLowerCase());
                  groups.merge(grp, 1, Integer::sum);
                  example.merge(grp, town + " " + w.x() + " " + w.y() + " " + w.z(), (a, c) -> a.length() > 200 ? a : a + "; " + c);
                  break;
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      dumps.forEach(Runnable::run);
      StringBuilder s = new StringBuilder("StairsBetweenLevels census:");
      groups.forEach((k, v) -> s.append(String.format("%n  %4d  %s   e.g. %s", v, k, example.get(k))));
      System.out.println(s);
   }

   /** A town's built ground over an area (x0 MIN_VALUE: all of it): its columns, where one stands, what stops a walk. */
   record Ground(SyntheticTerrain land, Map<Long, ChunkWork.Column> cols, Map<Long, Double> stand, Set<Long> blocked) {
      static Ground of(Tier tier, SyntheticTerrain.Kind kind, int seed, int x0, int z0, int x1, int z1) {
         SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
         };
         if (x0 == Integer.MIN_VALUE) {
            int[] b = build.bounds();
            x0 = b[0];
            z0 = b[1];
            x1 = b[2];
            z1 = b[3];
         }

         Ground g = new Ground(land, new HashMap<>(), new HashMap<>(), new HashSet<>());
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  g.cols.put(key(c.x(), c.z()), c);
               }

               for (ChunkWork.Block k : work.blocks) {
                  // (Blocks just over a column's top: a stair or slab is stood on, anything else stops the walk.)
                  long kk = key(k.x(), k.z());
                  ChunkWork.Column c = g.cols.get(kk);
                  if (c == null || k.y() <= c.y() || k.y() > c.y() + 2) {
                     continue;
                  }

                  if (k.y() == c.y() + 1 && (k.shape() == Material.Shape.STAIRS || k.shape() == Material.Shape.SLAB)) {
                     g.stand.merge(kk, k.y() + (k.shape() == Material.Shape.STAIRS ? 1.0 : 0.5), Math::max);
                  } else if (k.material() != Material.RETAINING) {
                     g.blocked.add(kk);
                  }
               }
            }
         }

         return g;
      }

      /** From (lx, lz) up to standing height `goal`, within WALK: "up in N steps", or "stuck" with the height reached. */
      String walk(int lx, int lz, double goal) {
         Map<Long, Integer> seen = new HashMap<>();
         ArrayDeque<int[]> q = new ArrayDeque<>();
         q.add(new int[]{lx, lz});
         seen.put(key(lx, lz), 0);
         double best = Double.NEGATIVE_INFINITY;
         while (!q.isEmpty()) {
            int[] p = q.poll();
            long pk = key(p[0], p[1]);
            double h = this.height(pk);
            best = Math.max(best, h);
            if (h >= goal) {
               return "up in " + seen.get(pk) + " steps";
            }

            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int nx = p[0] + d[0];
               int nz = p[1] + d[1];
               long nk = key(nx, nz);
               if (Math.abs(nx - lx) > WALK || Math.abs(nz - lz) > WALK || seen.containsKey(nk) || !this.cols.containsKey(nk) || this.blocked.contains(nk)) {
                  continue;
               }

               double nh = this.height(nk);
               if (nh - h <= 1.0 && h - nh <= 3.0) {
                  seen.put(nk, seen.get(pk) + 1);
                  q.add(new int[]{nx, nz});
               }
            }
         }

         return "stuck: reached " + best + " of " + goal;
      }

      /** A window of 32 x 32 round (x, z), for tools/claude/terrace_sample.py (columns only; steps as blocks). */
      void dump(String name, int x, int z) {
         StringBuilder b = new StringBuilder("# sample " + x + " " + this.cols.get(key(x, z)).y() + " " + z + "\n");
         for (ChunkWork.Column c : this.cols.values()) {
            if (Math.abs(c.x() - x) <= 16 && Math.abs(c.z() - z) <= 16) {
               b.append("C ").append(c.x()).append(' ').append(c.y()).append(' ').append(c.z()).append(' ').append(c.top()).append('\n');
            }
         }

         try {
            java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "terrace-samples"));
            java.nio.file.Files.writeString(java.nio.file.Path.of("build", "terrace-samples", name + ".txt"), b.toString());
         } catch (java.io.IOException e) {
            throw new RuntimeException(e);
         }
      }

      /** Where one stands on a column: on its top, or its step's. */
      private double height(long k) {
         double h = this.cols.get(k).y() + 1;
         Double s = this.stand.get(k);
         return s != null ? Math.max(h, s) : h;
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
