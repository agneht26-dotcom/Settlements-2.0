/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "should try to generate gates on flat terrain to avoid building stairs that are too steep leading
 * to and from the gate". Straight in and straight out from each outer gate, past the wall, the way climbs at most
 * STEEP blocks in any WINDOW blocks within REACH of the gate (a block in two), on hills, hilltops, ridges and in
 * mountain valleys.
 */
class GateApproachTest {
   static final int REACH = 16;
   static final int WINDOW = 4;
   static final int STEEP = 2;

   @Test
   void outerGatesStandOnGentleGround() {
      int gates = 0;
      int steep = 0;
      int worst = 0;
      StringBuilder where = new StringBuilder();
      Map<Integer, Integer> climbs = new java.util.TreeMap<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.RIDGE_SPUR}) {
            for (int seed : new int[]{3, 5, 8}) {
               SyntheticTerrain terrain = new SyntheticTerrain(land, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               Map<Long, ChunkWork.Block> at = new HashMap<>();
               Map<Long, Integer> top = new HashMap<>();
               Set<Long> chunks = new HashSet<>();
               for (WallLayout.Gate g : build.walls.gates) {
                  if (!outer(build, g)) {
                     continue;
                  }

                  for (int a = -2; a <= 2; a++) {
                     for (int b = -2; b <= 2; b++) {
                        int cx = Math.floorDiv((int)Math.floor(g.x()), 16) + a;
                        int cz = Math.floorDiv((int)Math.floor(g.z()), 16) + b;
                        if (chunks.add(GateStepTest.col(cx, cz))) {
                           ChunkWork w = build.chunk(cx, cz, real);
                           for (ChunkWork.Block k : w.blocks) {
                              at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                           }

                           for (ChunkWork.Column c : w.columns) {
                              top.put(GateStepTest.col(c.x(), c.z()), c.y());
                           }
                        }
                     }
                  }
               }

               for (WallLayout.Gate g : build.walls.gates) {
                  if (!outer(build, g)) {
                     continue;
                  }

                  gates++;
                  double nx = -g.dz();
                  double nz = g.dx();
                  int most = 0;
                  String spot = "";
                  for (int side : new int[]{1, -1}) {
                     Integer[] level = new Integer[REACH + 1];
                     for (int o = 5; o <= REACH; o++) {
                        int x = (int)Math.floor(g.x() + nx * o * side);
                        int z = (int)Math.floor(g.z() + nz * o * side);
                        level[o] = top.get(GateStepTest.col(x, z));
                     }

                     for (int o = 5; o + WINDOW <= REACH; o++) {
                        if (level[o] != null && level[o + WINDOW] != null) {
                           int d = Math.abs(level[o + WINDOW] - level[o]);
                           if (d > most) {
                              most = d;
                              spot = (int)Math.floor(g.x() + nx * o * side) + " " + level[o] + " " + (int)Math.floor(g.z() + nz * o * side);
                           }
                        }
                     }
                  }

                  climbs.merge(most, 1, Integer::sum);
                  worst = Math.max(worst, most);
                  if (most > STEEP) {
                     steep++;
                     if (where.length() < 2000) {
                        where.append("\n  ").append(tier).append(' ').append(land).append(" seed ").append(seed).append(": ").append(most)
                           .append(" in ").append(WINDOW).append(" at ").append(spot);
                     }
                  }
               }
            }
         }
      }

      System.out.println("GateApproachTest: " + gates + " outer gates, " + steep + " with a climb over " + STEEP + " in " + WINDOW + " blocks; climbs " + climbs + where);
      assertTrue(gates >= 20, gates + " outer gates");
      assertTrue(steep <= gates / 20, steep + " of " + gates + " outer gates on steep ground:" + where);
   }

   /** Whether a gate is in an outer wall (or a palisade). */
   static boolean outer(BuildPlan build, WallLayout.Gate g) {
      String kind = GateStepTest.kind(build, g);
      return "outer".equals(kind) || "palisade".equals(kind);
   }
}
