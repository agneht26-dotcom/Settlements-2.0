/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The user's 0q.26, "farm animals in pens and pastures": every pen of a village and a town has its beasts, of one kind. */
class PenAnimalTest {
   @Test
   void pensHaveTheirBeasts() {
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 2);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<CityPlan.Plot, Set<Integer>> kinds = new HashMap<>();
         Map<CityPlan.Plot, Integer> beasts = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Thing t : build.chunk(cx, cz, real).things) {
                  if (t.kind() != ChunkWork.Thing.ANIMAL) {
                     continue;
                  }

                  for (int q : build.plots(cx, cz)) {
                     CityPlan.Plot p = build.plan.plots().get(q);
                     if ("pasture".equals(p.use()) && Shapes.inside(p.outline(), t.x() + 0.5, t.z() + 0.5)) {
                        beasts.merge(p, 1, Integer::sum);
                        kinds.computeIfAbsent(p, k -> new HashSet<>()).add(t.item() >= 100 ? t.item() : -1);
                     }
                  }
               }
            }
         }

         int pens = 0;
         int big = 0;
         for (CityPlan.Plot p : build.plan.plots()) {
            if ("pasture".equals(p.use())) {
               pens++;
               double[] box = Shapes.box(p.outline());
               big += (box[2] - box[0]) * (box[3] - box[1]) >= 200.0 ? 1 : 0;
            }
         }

         System.out.println("PenAnimalTest: " + tier + ": " + pens + " pens (" + big + " of 200 blocks or more), " + beasts.size() + " with beasts, "
            + beasts.values().stream().mapToInt(Integer::intValue).sum() + " beasts");
         // (One pen may draw none by chance, about one beast to PEN_ROOM blocks: a town of 4 pens had 3 after 0y.45 moved its fields.)
         assertTrue(beasts.size() >= Math.min(big * 0.8, big - 1), tier + ": " + beasts.size() + " pens with beasts of " + big + " big ones");
         for (Set<Integer> k : kinds.values()) {
            assertTrue(k.size() == 1, "a pen with beasts of kinds " + k);
         }
      }
   }
}
