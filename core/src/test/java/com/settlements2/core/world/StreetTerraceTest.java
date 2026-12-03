/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Terraced streets (0y.9, the user's pick "C. Terraced streets"): streets level along their stretches, the climb in
 * flights where stretches meet. Measures how much of the streets is level and prints a side view of the longest street.
 */
class StreetTerraceTest {
   private static final Map<Tier, int[]> BEFORE = new HashMap<>();

   @Test
   void streetsTerraced() {
      for (boolean on : new boolean[]{false, true}) {
         GroundPlan.TERRACES.set(on);
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            measure(tier, SyntheticTerrain.Kind.HILLS, 3, on);
         }
      }

      GroundPlan.TERRACES.set(true);
   }

   static void measure(Tier tier, SyntheticTerrain.Kind kind, int seed, boolean on) {
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<Long, Integer> ground = new HashMap<>();
      Map<Long, Material> steps = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column k : work.columns) {
               ground.put(DoorPaths.col(k.x(), k.z()), k.y());
            }

            for (ChunkWork.Block k : work.blocks) {
               if (k.shape() == Material.Shape.STAIRS || k.shape() == Material.Shape.SLAB) {
                  steps.put(DoorPaths.col(k.x(), k.z()), k.material());
               }
            }
         }
      }

      // (The lots' own blocks, left out: a lot may stand over or under its street on a retaining wall.)
      java.util.Set<Long> lots = new java.util.HashSet<>();
      for (var plot : build.plan.plots()) {
         double[] box = Shapes.box(plot.outline());
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               if (Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
                  lots.add(DoorPaths.col(x, z));
               }
            }
         }
      }

      // Neighbouring street blocks: level, a step of one, and two or more. (1m.76: a street's bank, GroundPlan.bank, is
      // left out: it lies at its lot's level under the street's wall on purpose.)
      int level = 0;
      int one = 0;
      int more = 0;
      for (var e : ground.entrySet()) {
         int x = (int)(e.getKey() >> 32);
         int z = (int)(long)e.getKey();
         if (build.ground.kind(x + 0.5, z + 0.5) != GroundPlan.STREET || lots.contains(e.getKey()) || !Double.isNaN(build.ground.bank(x + 0.5, z + 0.5))) {
            continue;
         }

         for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
            Integer n = ground.get(DoorPaths.col(x + d[0], z + d[1]));
            if (n == null || build.ground.kind(x + d[0] + 0.5, z + d[1] + 0.5) != GroundPlan.STREET || lots.contains(DoorPaths.col(x + d[0], z + d[1]))
               || !Double.isNaN(build.ground.bank(x + d[0] + 0.5, z + d[1] + 0.5))) {
               continue;
            }

            int dy = Math.abs(n - e.getValue());
            level += dy == 0 ? 1 : 0;
            one += dy == 1 ? 1 : 0;
            more += dy >= 2 ? 1 : 0;
         }
      }

      int pairs = level + one + more;
      int[] before = BEFORE.get(tier);
      if (!on) {
         BEFORE.put(tier, new int[]{level, pairs, more});
      } else if (before != null) {
         // (Measured 2026-11-01, hills seed 3: level 88% -> 89% of street neighbours; steps of two or more between street
         // blocks 246 -> 232 in the city, the steps between stretches drawn out to flights.)
         assertTrue(level * (double)before[1] >= before[0] * (double)pairs, tier + ": less of the streets level than before");
         assertTrue(more <= before[2] * 1.1 + 5, tier + ": " + more + " steps of two or more, " + before[2] + " before");
      }

      // The longest street's side view: its height block by block along its line ('/' a stair or slab on it).
      List<double[]> longest = null;
      double most = 0.0;
      for (List<double[]> s : build.plan.streets()) {
         double len = 0.0;
         for (int i = 1; i < s.size(); i++) {
            len += Math.hypot(s.get(i)[0] - s.get(i - 1)[0], s.get(i)[1] - s.get(i - 1)[1]);
         }

         if (len > most) {
            most = len;
            longest = s;
         }
      }

      if (longest == null) {
         return;
      }

      StringBuilder heights = new StringBuilder();
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      java.util.List<int[]> cols = new java.util.ArrayList<>();
      for (double s = 0.0; s <= Math.min(most, 120.0); s += 1.0) {
         double[] p = at(longest, s);
         int x = (int)Math.floor(p[0]);
         int z = (int)Math.floor(p[1]);
         Integer y = ground.get(DoorPaths.col(x, z));
         if (y == null) {
            continue;
         }

         cols.add(new int[]{y, steps.containsKey(DoorPaths.col(x, z)) ? 1 : 0});
         lo = Math.min(lo, y);
         hi = Math.max(hi, y);
      }

      for (int y = hi; y >= lo; y--) {
         for (int[] c : cols) {
            heights.append(c[0] == y ? (c[1] == 1 ? '/' : '#') : c[0] > y ? ':' : ' ');
         }

         heights.append('\n');
      }

      System.out.println("StreetTerraceTest " + tier + (on ? " terraced" : " before") + " side view (" + cols.size() + " blocks, " + lo + " to " + hi + "):\n" + heights);
   }

   /** The point `s` blocks along a polyline. */
   static double[] at(List<double[]> line, double s) {
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
         if (s <= len || i == line.size() - 1) {
            double u = len == 0.0 ? 0.0 : Math.min(1.0, s / len);
            return new double[]{a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u};
         }

         s -= len;
      }

      return line.get(0);
   }
}
