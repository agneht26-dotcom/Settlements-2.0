/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.16 (the user: "missing all fence parts, the animal pen should be closed"): every cell of a pasture's wall ring
 * (inside its outline, less than ChunkLayout.RING from the edge) holds a wall column, a corner log or the gate, and where
 * the ground steps between two ring cells the taller column reaches the next one's top (no gap an animal walks through).
 */
class PenRingClosedTest {
   @Test
   void pensAreClosed() {
      int ring = 0;
      int missing = 0;
      int open = 0;
      StringBuilder where = new StringBuilder();
      int ways = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               // The lowest and highest wall-ish block of each column.
               Map<Long, int[]> col = new HashMap<>();
               int[] b = build.bounds();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        Material m = k.material();
                        if (m == Material.FIELD_WALL || m == Material.PEN_CORNER || m == Material.BALCONY_GATE) {
                           int[] r = col.computeIfAbsent(GateStepTest.key(k.x(), 0, k.z()), q -> new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE});
                           r[0] = Math.min(r[0], k.y());
                           r[1] = Math.max(r[1], k.y());
                        }
                     }
                  }
               }

               for (var plot : build.plan.plots()) {
                  if (!"pasture".equals(plot.use())) {
                     continue;
                  }

                  var o = plot.outline();
                  double[] box = Shapes.box(o);
                  for (int x = (int)Math.floor(box[0]) - 1; x <= (int)Math.ceil(box[2]) + 1; x++) {
                     for (int z = (int)Math.floor(box[1]) - 1; z <= (int)Math.ceil(box[3]) + 1; z++) {
                        double px = x + 0.5;
                        double pz = z + 0.5;
                        if (!Shapes.inside(o, px, pz) || Shapes.edge(px, pz, o) >= ChunkLayout.RING) {
                           continue;
                        }

                        ring++;
                        int[] here = col.get(GateStepTest.key(x, 0, z));
                        if (here == null) {
                           // (A cell the plan makes a street or water, or a road through the pen, is its own way, not a gap in the ring.)
                           boolean other = !build.ground.covers(px, pz) || build.ground.kind(px, pz) == GroundPlan.STREET
                              || build.ground.kind(px, pz) == GroundPlan.LOT || build.ground.kind(px, pz) == GroundPlan.WATER || real.water(x, z);
                           for (var r : build.plan.roads()) {
                              other |= Shapes.polyline(px, pz, r) <= 1.5;
                           }

                           if (other) {
                              ways++;
                              continue;
                           }

                           missing++;
                           if (where.length() < 800) {
                              where.append(" ").append(kind).append(seed).append(":").append(x).append(",").append(z).append("/k").append(build.ground.kind(px, pz));
                           }

                           continue;
                        }

                        // (A step: a ring neighbour whose column starts above this column's top is a gap one can walk through.)
                        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                           int[] n = col.get(GateStepTest.key(x + d[0], 0, z + d[1]));
                           if (n != null && (n[0] > here[1] + 1 || here[0] > n[1] + 1)) {
                              open++;
                              if (where.length() < 800) {
                                 where.append(" step").append(kind).append(seed).append(":").append(x).append(",").append(z);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("PenRingClosedTest: " + ring + " ring cells, " + missing + " without a wall, " + open + " unjoined steps (" + ways + " ring cells are a street, a road or water):" + where);
      assertTrue(ring > 200, ring + " ring cells");
      assertTrue(missing == 0 && open == 0, missing + " ring cells without a wall, " + open + " steps open:" + where);
   }
}
