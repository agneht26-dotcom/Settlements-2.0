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
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Core work's ninth round, from the user's named screenshots of 2026-10-17 06:06 ("here the fence is going around the
 * farm strips, i want them going around the farm segments or wards"): no fence between two strips of a segment. A city on
 * plains.
 */
class CoreRoundNineTest {
   /** A cathedral's churchyard in its own grounds (0t.32): headstones in its lot, off its building. */
   @Test
   void cathedralChurchyard() {
      int cathedrals = 0;
      int graves = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         BuildPlan build = BuildPlan.of(SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3).blocks(), SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3).land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (CityPlan.Plot plot : build.plan.plots()) {
            if (!"cathedral".equals(plot.landmark()) || plot.footprint() == null || !Garden.wanted(plot, build.plan.tier())) {
               continue;
            }

            cathedrals++;
            double[] box = Shapes.box(plot.outline());
            for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     graves += k.material() == Material.HOUSE_WALL_RICH && Shapes.inside(plot.outline(), k.x() + 0.5, k.z() + 0.5)
                        && !Shapes.inside(plot.footprint(), k.x() + 0.5, k.z() + 0.5) && Shapes.edge(k.x() + 0.5, k.z() + 0.5, plot.footprint()) >= 3.0 ? 1 : 0;
                  }
               }
            }
         }
      }

      System.out.println("CoreRoundNineTest: " + cathedrals + " cathedrals with gardens, " + graves + " headstones in their grounds");
      assertTrue(cathedrals == 0 || graves > 0, "no headstones in " + cathedrals + " cathedrals' grounds");
   }

   @Test
   void fencesRoundSegmentsNotStrips() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      List<CityPlan.Plot> fields = new ArrayList<>();
      for (CityPlan.Plot plot : build.plan.plots()) {
         if ("field".equals(plot.use())) {
            fields.add(plot);
         }
      }

      int fences = 0;
      int between = 0;
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               if (!ChunkLayout.fieldEdge(k.material())) {
                  continue;
               }

               CityPlan.Plot own = null;
               for (CityPlan.Plot f : fields) {
                  own = own == null && Shapes.inside(f.outline(), k.x() + 0.5, k.z() + 0.5) ? f : own;
               }

               if (own == null) {
                  continue;
               }

               fences++;
               // Inside a segment: no point outside every strip within 3.5 blocks of it (the walks between strips are the
               // strips' own edges).
               boolean outside = false;
               for (int a = 0; a < 16 && !outside; a++) {
                  for (double r = 1.0; r <= 3.5 && !outside; r += 0.5) {
                     double ax = k.x() + 0.5 + Math.cos(a * Math.PI / 8.0) * r;
                     double az = k.z() + 0.5 + Math.sin(a * Math.PI / 8.0) * r;
                     boolean in = false;
                     for (CityPlan.Plot f : fields) {
                        in |= Shapes.inside(f.outline(), ax, az);
                     }

                     outside = !in;
                  }
               }

               between += outside ? 0 : 1;
            }
         }
      }

      System.out.println("CoreRoundNineTest: " + fields.size() + " field strips, " + fences + " fence blocks on them, " + between + " inside a segment");
      assertTrue(fences > 0 && between <= fences / 100, between + " of " + fences + " field fences inside a segment");
   }
}
