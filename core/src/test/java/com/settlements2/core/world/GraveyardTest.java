/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The user, 2026-10-15 (HANDOFF §3 0s.9): "graveyards should always be near church/chapel". Every church, chapel and
 * cathedral that stands has graves: in its own yard (ChatGPT's churchyard) or a cemetery lot within 40 blocks whose
 * graves are built (Graveyard).
 */
class GraveyardTest {
   @Test
   void churchesHaveGraveyards() {
      int churches = 0;
      int near = 0;
      int cemeteries = 0;
      int headstones = 0;
      int named = 0;
      int squares = 0;
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            // The cemeteries' graves.
            java.util.List<double[]> yards = new java.util.ArrayList<>();
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!Graveyard.builds(plot) || build.ground.terrace(p) == Integer.MIN_VALUE) {
                  continue;
               }

               cemeteries++;
               // (Square, the user's 0y.29, where the lot holds one SQUARE_MIN wide.)
               squares += Graveyard.square(plot.outline(), null) != plot.outline() ? 1 : 0;
               int base = build.ground.terrace(p);
               double[] box = Shapes.box(plot.outline());
               int mine = 0;
               for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.floor(box[2]), 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.floor(box[3]), 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        if (k.material() == Material.HOUSE_WALL_RICH && k.y() == base + 1 && Shapes.inside(plot.outline(), k.x() + 0.5, k.z() + 0.5)) {
                           mine++;
                        }
                     }
                  }
               }

               headstones += mine;
               // A name board on each grave's face (the 26th list's 0x.32).
               for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.floor(box[2]), 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.floor(box[3]), 16); cz++) {
                     for (ChunkWork.Board b : build.chunk(cx, cz, real).boards) {
                        if (b.y() == base + 1 && b.lines().size() == 3 && "Here lies".equals(b.lines().get(0)) && Shapes.inside(plot.outline(), b.x() + 0.5, b.z() + 0.5)) {
                           named++;
                        }
                     }
                  }
               }

               double[] cc = Shapes.centre(plot.outline());
               System.out.println("GraveyardTest: a cemetery at " + (int)cc[0] + ", " + (int)cc[1] + " (" + tier.id + " " + seed + "), " + (int)(box[2] - box[0]) + " x "
                  + (int)(box[3] - box[1]) + ", " + mine + " headstones");
               if (mine > 0) {
                  yards.add(Shapes.centre(plot.outline()));
               }
            }

            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (plot.footprint() == null || !("church".equals(plot.landmark()) || "chapel".equals(plot.landmark()) || "cathedral".equals(plot.landmark()))) {
                  continue;
               }

               double[] mid = Shapes.centre(plot.footprint());
               build.chunk(Math.floorDiv((int)Math.floor(mid[0]), 16), Math.floorDiv((int)Math.floor(mid[1]), 16), real);
               LandmarkLayout.Built built = build.landmarks.get(p);
               // (Since 0y.4 a church or chapel is mostly our template: counted too, its graves beside it. A cathedral's
               // template is ChatGPT's, its yard its own.)
               var placed = build.prebuilt.get(p);
               boolean template = placed != null && placed.isPresent() && !"cathedral".equals(plot.landmark());
               if (!template && (built == null || built.blocks().isEmpty())) {
                  continue;
               }

               churches++;
               boolean own = !template && built.blocks().stream().anyMatch(k -> k.material() == Material.PAVING && k.shape() == Material.Shape.SLAB);
               boolean beside = yards.stream().anyMatch(y -> Math.hypot(y[0] - mid[0], y[1] - mid[1]) < 40.0);
               near += own || beside ? 1 : 0;
               if (!own && !beside) {
                  System.out.println("GraveyardTest: no graves by the " + plot.landmark() + " at " + (int)mid[0] + ", " + (int)mid[1] + " (" + tier.id + " " + seed + ")");
               }
            }
         }
      }

      System.out.println("GraveyardTest: " + churches + " churches standing, " + near + " with graves by them; " + cemeteries + " cemeteries, " + headstones + " headstones, "
         + named + " name boards; " + squares + " square");
      assertTrue(squares * 4 >= cemeteries * 3, squares + " of " + cemeteries + " cemeteries square");
      assertTrue(named * 10 >= headstones * 9, named + " name boards on " + headstones + " headstones");
      assertTrue(churches >= 3 && near == churches, near + " of " + churches + " churches with graves by them");
      assertTrue(cemeteries > 0 && headstones >= cemeteries * 2, headstones + " headstones in " + cemeteries + " cemeteries");
   }
}
