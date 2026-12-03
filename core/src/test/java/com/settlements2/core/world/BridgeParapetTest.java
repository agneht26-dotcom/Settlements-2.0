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
 * The 35th list's 1g.21, the user's pick "Clean stone arch" (their screenshot "current state of bridges": a slantwise
 * stone bridge ragged along its sides): on a stone bridge the parapet's top stands a block over the walk at every
 * column of it (it jumped a whole block at every half-block slab of a ramp), and a slantwise one has no cornice of
 * stairs under its deck's edge (they zigzagged). Towns on rivers, seeds 1 to 4; `core/build/bridge-parapets.txt`.
 */
class BridgeParapetTest {
   @Test
   void evenParapets() throws Exception {
      int columns = 0;
      int uneven = 0;
      int slanting = 0;
      int cornices = 0;
      StringBuilder report = new StringBuilder();
      for (int seed = 1; seed <= 4; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = CastleTemplateTest.real(terrain);
         for (StreetLayout.Bridge b : build.streets.bridges) {
            if (b.kind() != StreetLayout.STONE || b.towerAt() >= 0 || !b.houses().isEmpty()) {
               continue;
            }

            List<double[]> line = b.line();
            double[] a0 = line.get(0);
            double[] a1 = line.get(line.size() - 1);
            double len = Math.hypot(a1[0] - a0[0], a1[1] - a0[1]);
            boolean slant = len > 1e-6 && Math.min(Math.abs(a1[0] - a0[0]), Math.abs(a1[1] - a0[1])) / len > 0.26;
            slanting += slant ? 1 : 0;
            Map<Long, Integer> topAt = new HashMap<>();
            Map<Long, Boolean> slabTop = new HashMap<>();
            double[] box = Shapes.box(line);
            for (int cx = Math.floorDiv((int)box[0] - 8, 16); cx <= Math.floorDiv((int)box[2] + 8, 16); cx++) {
               for (int cz = Math.floorDiv((int)box[1] - 8, 16); cz <= Math.floorDiv((int)box[3] + 8, 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (k.material() == Material.BRIDGE && k.shape() == Material.Shape.STAIRS_TOP && slant) {
                        cornices++;
                     }

                     if (k.material() != Material.BRIDGE && k.material() != Material.BRIDGE_RAIL) {
                        continue;
                     }

                     long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
                     if (topAt.getOrDefault(key, Integer.MIN_VALUE) < k.y()) {
                        topAt.put(key, k.y());
                        slabTop.put(key, k.shape() == Material.Shape.SLAB);
                     }
                  }
               }
            }

            // (The parapet's columns along the deck: a block in from the edge, on the deck's level stretch and its ramps.)
            for (int i = 1; i < line.size() - 1; i++) {
               if (b.pier(i) != null && b.pier(i)[1] - b.pier(i)[0] >= 2 || b.edge(i, 1) != b.half() || b.edge(i, -1) != b.half()) {
                  continue; // (a refuge over a pier, or the deck widened)
               }

               double[] p = line.get(i);
               double[] q = line.get(i + 1);
               double dl = Math.max(1e-9, Math.hypot(q[0] - p[0], q[1] - p[1]));
               double nx = -(q[1] - p[1]) / dl;
               double nz = (q[0] - p[0]) / dl;
               double h = b.heights()[i];
               // (The walk's surface in half blocks: the block's top, or a slab's.)
               int surface = 2 * ((int)Math.floor(h) + 1) + (h - Math.floor(h) >= 0.5 ? 1 : 0);
               for (int side : new int[]{1, -1}) {
                  int x = (int)Math.floor(p[0] + nx * side * (b.half() - 0.2));
                  int z = (int)Math.floor(p[1] + nz * side * (b.half() - 0.2));
                  if (Shapes.polyline(x + 0.5, z + 0.5, line) <= b.half() - 0.5 || nearestIndex(line, x + 0.5, z + 0.5) != i) {
                     continue;
                  }

                  long key = ((long)x << 32) ^ (z & 0xffffffffL);
                  Integer top = topAt.get(key);
                  if (top == null || top * 2 < surface - 2) {
                     continue; // (a ramp's foot on the street, no parapet there)
                  }

                  int railTop = 2 * top + (slabTop.get(key) ? 1 : 2);
                  columns++;
                  if (railTop - surface != 2) {
                     uneven++;
                     if (report.length() < 1500) {
                        report.append(String.format("  town %d bridge at %d %d: parapet %+.1f over the walk%n", seed, x, z, (railTop - surface) / 2.0));
                     }
                  }
               }
            }
         }
      }

      report.insert(0, String.format("%d parapet columns, %d not a block over the walk; %d slantwise bridges, %d cornice stairs on them%n", columns, uneven,
         slanting, cornices));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "bridge-parapets.txt"), report);
      System.out.print(report);
      assertTrue(columns > 50 && uneven <= columns / 20 && cornices == 0, report.toString());
   }

   private static int nearestIndex(List<double[]> line, double x, double z) {
      int best = 0;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         double d = Math.hypot(line.get(i)[0] - x, line.get(i)[1] - z);
         if (d < bestD) {
            bestD = d;
            best = i;
         }
      }

      return best;
   }
}
