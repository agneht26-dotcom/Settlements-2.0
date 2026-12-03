/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 0y.30 (the user, 2026-11-01: "pillager wool camp structures should be bigger and taller, with sharper roof"; pick "7
 * wide, steep"): the A-frame tents seven wide, their cloth rising two a block in to a ridge seven over the ground, the
 * war camp's gers' cones a block a block in. Prints a tent's and a ger's cross-section to look at.
 */
class TallTentTest {
   @Test
   void tentsTallAndSteep() {
      check(Tier.SCOUT_CAMP, "tent", 6);
      check(Tier.WAR_CAMP, "ger", 5);
   }

   private static void check(Tier tier, String use, int span) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<String, Integer> cloth = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               if (k.material() == Material.TENT_CLOTH) {
                  cloth.put(k.x() + "," + k.y() + "," + k.z(), 1);
               }
            }
         }
      }

      int tallest = 0;
      int wide = 0;
      boolean shown = false;
      for (var plot : build.plan.plots()) {
         if (!use.equals(plot.use())) {
            continue;
         }

         double[] box = Shapes.box(plot.footprint());
         int minX = (int)Math.floor(box[0]);
         int minZ = (int)Math.floor(box[1]);
         int maxX = (int)Math.ceil(box[2]) - 1;
         int maxZ = (int)Math.ceil(box[3]) - 1;
         wide = Math.max(wide, Math.min(maxX - minX, maxZ - minZ) + 1);
         int lo = Integer.MAX_VALUE;
         int hi = Integer.MIN_VALUE;
         for (String key : cloth.keySet()) {
            String[] p = key.split(",");
            int x = Integer.parseInt(p[0]);
            int z = Integer.parseInt(p[2]);
            if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) {
               lo = Math.min(lo, Integer.parseInt(p[1]));
               hi = Math.max(hi, Integer.parseInt(p[1]));
            }
         }

         if (lo > hi) {
            continue;
         }

         tallest = Math.max(tallest, hi - lo);
         if (!shown) {
            // A cut through the middle along z, and one along x.
            shown = true;
            int mz = (minZ + maxZ) / 2;
            int mx = (minX + maxX) / 2;
            List<String> rows = new ArrayList<>();
            for (int y = hi; y >= lo; y--) {
               StringBuilder s = new StringBuilder();
               for (int x = minX; x <= maxX; x++) {
                  s.append(cloth.containsKey(x + "," + y + "," + mz) ? '#' : '.');
               }

               s.append("   ");
               for (int z = minZ; z <= maxZ; z++) {
                  s.append(cloth.containsKey(mx + "," + y + "," + z) ? '#' : '.');
               }

               rows.add(s.toString());
            }

            System.out.println("TallTentTest " + use + " " + (maxX - minX + 1) + "x" + (maxZ - minZ + 1) + " (x cut, z cut):\n" + String.join("\n", rows));
         }
      }

      System.out.println("TallTentTest " + use + ": cloth " + tallest + " high over its lowest, " + wide + " wide");
      assertTrue(tallest >= span, use + " cloth only " + tallest + " high");
      assertTrue(!"tent".equals(use) || wide >= 7, "tents " + wide + " wide");
   }
}
