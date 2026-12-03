/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.road.RoadChunk;
import com.settlements2.core.road.RoadClass;
import com.settlements2.core.road.RoadLine;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 1m list's 1m.23 (the user 2026-11-19, -204554 131 556524, "missing gate blocks on town settlement"; in the save two
 * dark gate towers stood with nothing between them over the street but a stray path block two over it, as 1k.22's): a
 * gate's passage is street ground, and the roads lay their worn mouths and gate stretches on street ground, clearing up
 * to the land's top over them. BuildPlan.roadGround now keeps a wall's gate whole (KEPT). Each town's gates with a road
 * running straight out of each side: road columns inside the gates, with and without the rule.
 */
class GateRoadGroundTest {
   @Test
   void roadsLayNothingInAGate() {
      int[] gates = new int[1];
      int before = this.inGates(false, gates);
      int after = this.inGates(true, gates);
      System.out.println("GateRoadGroundTest: " + gates[0] / 2 + " wall gates; road columns inside them " + before + " before, " + after + " now");
      assertTrue(before > 0, "the scene lays road columns in the gates without the rule: " + before);
      assertEquals(0, after, "road columns inside the gates");
   }

   private int inGates(boolean kept, int[] gates) {
      BuildPlan.GATE_KEPT.set(kept);
      int found = 0;
      try {
         for (String tier : new String[]{"market_town", "town", "city"}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               List<BuildPlan> plans = List.of(build);
               List<List<double[]>> ways = new ArrayList<>();
               ways.addAll(build.plan.streets());
               ways.addAll(build.plan.lanes());
               ways.addAll(build.plan.roads());
               for (WallLayout.Gate g : build.walls.gates) {
                  gates[0]++;
                  Set<Long> cells = new HashSet<>();
                  for (double a = -g.half(); a <= g.half(); a += 1.0) {
                     for (double d = -ChunkLayout.GATE_DEPTH; d <= ChunkLayout.GATE_DEPTH; d += 1.0) {
                        cells.add(key((int)Math.floor(g.x() + g.dx() * a - g.dz() * d), (int)Math.floor(g.z() + g.dz() * a + g.dx() * d)));
                     }
                  }

                  // (The land in the gate is its arch's top, as the world reads it once the town is built.)
                  int floor = g.floor();
                  RoadChunk.Land land = new RoadChunk.Land() {
                     @Override
                     public int ground(int x, int z) {
                        return cells.contains(key(x, z)) ? floor + 12 : floor;
                     }

                     @Override
                     public boolean water(int x, int z) {
                        return false;
                     }
                  };
                  List<RoadLine> lines = List.of(out(g, 1.0, floor), out(g, -1.0, floor));
                  RoadChunk.Owner owner = (x, z) -> {
                     for (BuildPlan p : plans) {
                        if (p.roadKeepsOff(x, z)) {
                           return true;
                        }
                     }

                     return false;
                  };
                  RoadChunk.Town town = (x, z) -> BuildPlan.roadGround(plans, x, z);
                  Set<Long> chunks = new HashSet<>();
                  for (long c : cells) {
                     chunks.add(key(Math.floorDiv((int)(c >> 32), 16), Math.floorDiv((int)c, 16)));
                  }

                  for (long ch : chunks) {
                     for (RoadChunk.Column c : RoadChunk.chunk(lines, (int)(ch >> 32), (int)ch, land, owner, town, owner, ways, null, null)) {
                        found += cells.contains(key(c.x(), c.z())) ? 1 : 0;
                     }
                  }
               }
            }
         }
      } finally {
         BuildPlan.GATE_KEPT.remove();
      }

      return found;
   }

   /** A trade road from the gate's middle straight out across the wall, `side` one way or the other, 60 blocks. */
   private static RoadLine out(WallLayout.Gate g, double side, int floor) {
      int n = 61;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = g.x() - g.dz() * side * i;
         z[i] = g.z() + g.dx() * side * i;
         y[i] = floor;
      }

      return new RoadLine(RoadClass.TRADE, x, z, y, y.clone(), new byte[n]);
   }

   private static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }
}
