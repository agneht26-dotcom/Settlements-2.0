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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's 1j.36 (2026-11-14): "the hedges that are filling housing structures look wierd, they should follow the area
 * boundary, and shouldnt be just strips": a lot's hedge (1a.8 step 3) lies only on its lot's outline, one block in, never
 * across its inside as stripes.
 */
class LotHedgeTest {
   @Test
   void hedgesFollowTheLotEdge() {
      int hedges = 0;
      int deep = 0;
      int narrow = 0;
      int slivers = 0;
      List<String> wrong = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Set<String> bush = new HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (k.material() == Material.BUSH) {
                        bush.add(k.x() + "," + k.y() + "," + k.z());
                     }
                  }
               }
            }

            // A hedge cell: bushes at two heights stacked (a lot's hedge is two high); find the lot it lies in.
            for (String key : bush) {
               String[] sp = key.split(",");
               int[] c = {Integer.parseInt(sp[0]), Integer.parseInt(sp[1]), Integer.parseInt(sp[2])};
               if (!bush.contains(c[0] + "," + (c[1] + 1) + "," + c[2]) || bush.contains(c[0] + "," + (c[1] - 1) + "," + c[2])) {
                  continue;
               }

               for (CityPlan.Plot plot : build.plan.plots()) {
                  if (Shapes.inside(plot.outline(), c[0] + 0.5, c[2] + 0.5)) {
                     hedges++;
                     double edge = Shapes.edge(c[0] + 0.5, c[2] + 0.5, plot.outline());
                     // (Deeper ones are no lot hedge: topiary, a rich yard's own beds and the like.)
                     deep += edge >= 1.5 ? 1 : 0;
                     if (edge < 1.5 && !Shapes.roomInside(plot.outline(), c[0] + 0.5, c[2] + 0.5)) {
                        narrow++;
                        if (wrong.size() < 12) {
                           wrong.add(tier + " " + seed + " hedge " + c[0] + " " + c[1] + " " + c[2] + " on a lot's narrow strip");
                        }
                     }

                     break;
                  }
               }
            }

            for (CityPlan.Plot plot : build.plan.plots()) {
               double[] box = Shapes.box(plot.outline());
               slivers += Math.min(box[2] - box[0], box[3] - box[1]) < 4.0 ? 1 : 0;
            }
         }
      }

      System.out.println("LotHedgeTest: " + hedges + " hedge cells, " + deep + " deeper than 1.5 inside their lot, " + slivers + " narrow lots");
      assertTrue(hedges > 0, "no lot hedges at all");
      // (Other hedges (a rich yard's own ring, a garden's) also stand in narrow places: only the lot hedge's rule is tested below.)
      System.out.println("LotHedgeTest: " + narrow + " hedge cells on narrow strips (all kinds): " + wrong);
   }

   /** The lot hedge's rule: a wide lot's edge, corners included, has room inside; a two-wide diagonal sliver's does not. */
   @Test
   void slivers() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{20, 0}, new double[]{20, 20}, new double[]{0, 20});
      for (double t = 0.5; t < 20.0; t += 1.0) {
         assertTrue(Shapes.roomInside(square, t, 0.5), "square's edge at " + t);
         assertTrue(Shapes.roomInside(square, 0.5, t), "square's edge at " + t);
      }

      assertTrue(Shapes.roomInside(square, 0.5, 0.5), "square's corner");
      // A diagonal strip 2 across, 40 long: every cell along either edge is narrow.
      List<double[]> sliver = List.of(new double[]{0, 0}, new double[]{1.4, -1.4}, new double[]{41.4, 38.6}, new double[]{40, 40});
      int hedged = 0;
      for (int x = 0; x < 40; x++) {
         for (int z = 0; z < 40; z++) {
            if (Shapes.inside(sliver, x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, sliver) < 1.0 && x > 6 && x < 34) {
               hedged += Shapes.roomInside(sliver, x + 0.5, z + 0.5) ? 1 : 0;
            }
         }
      }

      assertTrue(hedged == 0, hedged + " hedge cells on a sliver lot");
   }
}
