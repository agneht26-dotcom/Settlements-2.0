/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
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
import org.junit.jupiter.api.Test;

/**
 * 0w.1, the user's FM-2 (2026-11-01), "Gates on the lanes" and "Lanes between blocks": a block of strips has a gate or
 * two, not one on every strip, and from each gate a dirt way (the paths round the fields, the lanes between the blocks)
 * leads on to a road or out of the farmland.
 */
class FarmLaneTest {
   @Test
   void gatesOpenOnLanes() {
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 2);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, Material> top = new HashMap<>();
         Set<Long> built = new HashSet<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  top.put(key(c.x(), c.z()), c.top());
               }

               for (ChunkWork.Block k : work.blocks) {
                  built.add(key(k.x(), k.z()));
               }
            }
         }

         int strips = 0;
         List<double[]> gates = new ArrayList<>();
         synchronized (build.fieldGates) {
            for (Map.Entry<CityPlan.Plot, double[]> e : build.fieldGates.entrySet()) {
               if ("field".equals(e.getKey().use()) && e.getValue().length > 0) {
                  strips++;
                  for (int i = 0; i + 2 < e.getValue().length; i += 3) {
                     gates.add(new double[]{e.getValue()[i], e.getValue()[i + 1]});
                  }
               }
            }
         }

         // From each gate over the dirt ways (no block standing on them) to a road or to the land beyond the farmland.
         int out = 0;
         for (double[] g : gates) {
            ArrayDeque<long[]> todo = new ArrayDeque<>();
            Set<Long> seen = new HashSet<>();
            int gx = (int)Math.floor(g[0]);
            int gz = (int)Math.floor(g[1]);
            // (A gate takes the fence's blocks within a block and a quarter of its spot: its way out starts beside them.)
            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -2; dz <= 2; dz++) {
                  todo.add(new long[]{gx + dx, gz + dz});
               }
            }

            boolean reached = false;
            while (!todo.isEmpty() && !reached && seen.size() < 20000) {
               long[] c = todo.poll();
               int x = (int)c[0];
               int z = (int)c[1];
               long k = key(x, z);
               if (!seen.add(k) || top.get(k) != Material.DIRT_PATH || built.contains(k)) {
                  continue;
               }

               for (List<double[]> r : build.plan.roads()) {
                  reached |= Shapes.polyline(x + 0.5, z + 0.5, r) <= 2.5;
               }

               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  long n = key(x + d[0], z + d[1]);
                  reached |= (!top.containsKey(n) || top.get(n) == Material.NATURAL) && !built.contains(n);
                  todo.add(new long[]{x + d[0], z + d[1]});
               }
            }

            out += reached ? 1 : 0;
         }

         System.out.println("FarmLaneTest: " + tier + ": " + strips + " fenced strips, " + gates.size() + " gates, " + out + " leading on to a road or out");
         assertTrue(gates.size() * 2 <= strips, tier + ": " + gates.size() + " gates for " + strips + " strips");
         assertTrue(gates.size() >= 5, tier + ": " + gates.size() + " gates");
         assertTrue(out >= gates.size() * 0.95, tier + ": " + out + " of " + gates.size() + " gates leading on");
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
