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
 * The user's 0w.30 (2026-10-18, built 2026-11-01, the pick "Stepped fields, pens flat"): "try to flatten the farmlands a
 * bit, and try to flatten the animal pen a lot". On hills, a pen's ground (four blocks in from its edge) spreads over
 * far fewer heights than the land under it, and a field's a little fewer.
 */
class FlatFarmTest {
   @Test
   void pensFlatFieldsStepped() {
      double[] pen = new double[2];
      double[] field = new double[2];
      // (The pens' wall columns: how many, how many off the pen's level, how many posts stacked.)
      int[] ring = new int[3];
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 4, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 4);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, Integer> col = new HashMap<>();
         Map<Long, Integer> walls = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  col.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.y());
               }

               for (ChunkWork.Block k : work.blocks) {
                  if (k.material() == Material.FIELD_WALL) {
                     walls.merge(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y(), Math::max);
                  }
               }
            }
         }

         for (CityPlan.Plot plot : build.plan.plots()) {
            boolean isPen = "pasture".equals(plot.use());
            if (!isPen && !"field".equals(plot.use())) {
               continue;
            }

            // (A pen's wall on its levelled ground, the 29th list's 1a.22: "the animal pen fences are sitting outside the
            // flattened area". Its ring's columns at the level of its inside, but where the land lies further off it than
            // a pen is moved, GroundPlan.PEN_SHIFT; and no post stacked over its ground to meet the next.)
            if (isPen) {
               Map<Integer, Integer> inside = new HashMap<>();
               List<int[]> rim = new ArrayList<>();
               double[] box = Shapes.box(plot.outline());
               for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
                  for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
                     long key = ((long)x << 32) ^ (z & 0xffffffffL);
                     Integer y = col.get(key);
                     double e = Shapes.edge(x + 0.5, z + 0.5, plot.outline());
                     if (y == null || real.water(x, z) || !Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
                        continue;
                     }

                     if (e >= ChunkLayout.FARM_EASE) {
                        inside.merge(y, 1, Integer::sum);
                     } else if (e < ChunkLayout.RING && walls.containsKey(key)) {
                        rim.add(new int[]{y, real.ground(x, z), walls.get(key)});
                     }
                  }
               }

               if (inside.size() > 0 && rim.size() >= 8) {
                  int level = inside.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
                  int n = 0;
                  int off = 0;
                  int onLand = 0;
                  for (int[] r : rim) {
                     if (Math.abs(r[1] - level) <= GroundPlan.PEN_SHIFT) {
                        ring[0]++;
                        ring[1] += r[0] != level ? 1 : 0;
                        ring[2] += r[2] > r[0] + 1 ? 1 : 0;
                        n++;
                        off += r[0] != level ? 1 : 0;
                        onLand += r[0] != level && r[0] == r[1] ? 1 : 0;
                     }
                  }
                  // (Each pen with many of its wall's columns off its level, for the fix: where, how many, how many on the
                  // land's own height, the level spread inside.)
                  if (n > 0 && off * 5 > n) {
                     double[] m = Shapes.centre(plot.outline());
                     System.out.println("FlatFarmTest: " + tier + " pen at " + (int)m[0] + " " + (int)m[1] + ": " + off + " of " + n + " wall columns off level "
                        + level + " (" + onLand + " on the land's height), inside heights " + inside);
                  }
               }
            }

            List<int[]> ys = new ArrayList<>();
            double[] box = Shapes.box(plot.outline());
            for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
               for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
                  Integer y = col.get(((long)x << 32) ^ (z & 0xffffffffL));
                  if (y != null && Shapes.inside(plot.outline(), x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, plot.outline()) >= ChunkLayout.FARM_EASE
                     && !real.water(x, z)) {
                     ys.add(new int[]{y, real.ground(x, z)});
                  }
               }
            }

            if (ys.size() < 8) {
               continue;
            }

            double[] out = isPen ? pen : field;
            out[0] += spread(ys, 0);
            out[1] += spread(ys, 1);
         }
      }

      System.out.println("FlatFarmTest: pens' heights spread " + Math.round(pen[0]) + " (the land's " + Math.round(pen[1]) + "), fields' " + Math.round(field[0])
         + " (the land's " + Math.round(field[1]) + "); pens' wall columns " + ring[0] + ", off the pen's level " + ring[1] + ", stacked " + ring[2]);
      assertTrue(pen[1] > 0 && pen[0] <= pen[1] * 0.5, "pens not flatter");
      assertTrue(ring[0] > 0 && ring[1] <= ring[0] / 10 && ring[2] <= ring[0] / 20, "pens' walls off their level ground: " + ring[1] + " of " + ring[0]
         + " columns, " + ring[2] + " posts stacked");
      assertTrue(field[1] > 0 && field[0] < field[1], "fields not flatter");
   }

   /** The mean distance of the k-th heights from their mean. */
   private static double spread(List<int[]> ys, int k) {
      double mean = ys.stream().mapToDouble(v -> v[k]).average().orElse(0.0);
      return ys.stream().mapToDouble(v -> Math.abs(v[k] - mean)).average().orElse(0.0);
   }
}
