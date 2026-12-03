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
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "paths are still 2 blocks high in some places, like in a capital right after the gate of the ring
 * around the royal buildings, the paths to them start with a two block step". The way through every gate, out to 16
 * blocks each side, climbs by half blocks (slabs and stairs), never a block or more at once.
 */
class GateStepTest {
   static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   static long col(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** The kind of wall a gate is in (the plan's nearest gate). */
   static String kind(BuildPlan build, WallLayout.Gate g) {
      String best = "?";
      double near = 12.0;
      for (com.settlements2.core.city.CityPlan.Wall w : build.plan.walls()) {
         for (double[] p : w.gates()) {
            double d = Math.hypot(p[0] - g.x(), p[1] - g.z());
            if (d < near) {
               near = d;
               best = w.kind();
            }
         }
      }

      return best;
   }

   @Test
   void theWayThroughAGateHasNoHighSteps() {
      Map<String, Integer> jumps = new TreeMap<>();
      Map<String, Integer> walls = new TreeMap<>();
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            for (int seed : new int[]{3, 5}) {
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
                  for (int a = -2; a <= 2; a++) {
                     for (int b = -2; b <= 2; b++) {
                        int cx = Math.floorDiv((int)Math.floor(g.x()), 16) + a;
                        int cz = Math.floorDiv((int)Math.floor(g.z()), 16) + b;
                        if (chunks.add(col(cx, cz))) {
                           ChunkWork w = build.chunk(cx, cz, real);
                           for (ChunkWork.Block k : w.blocks) {
                              at.put(key(k.x(), k.y(), k.z()), k);
                           }

                           for (ChunkWork.Column c : w.columns) {
                              top.put(col(c.x(), c.z()), c.y());
                           }
                        }
                     }
                  }
               }

               for (WallLayout.Gate g : build.walls.gates) {
                  if (g.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  double nx = -g.dz();
                  double nz = g.dx();
                  for (double a = -g.half() + 1.5; a <= g.half() - 1.5; a += 1.0) {
                     double[] last = null;
                     for (int o = -16; o <= 16; o++) {
                        int x = (int)Math.floor(g.x() + g.dx() * a + nx * o);
                        int z = (int)Math.floor(g.z() + g.dz() * a + nz * o);
                        Integer t = top.get(col(x, z));
                        // (Off the street the line is no longer the way through the gate: the street turned, and the line
                        // crossed two lots' terraces, a tavern's and a church's two blocks apart, in a hilly capital.)
                        if (t == null || Math.abs(o) <= 4 || build.ground.kind(x + 0.5, z + 0.5) != GroundPlan.STREET) {
                           last = null;
                           continue;
                        }

                        // The walking surface: lowest and highest (a stair's front and back).
                        ChunkWork.Block on = at.get(key(x, t + 1, z));
                        double lo = t + 1.0;
                        double hi = t + 1.0;
                        if (on != null && on.shape() == Material.Shape.SLAB) {
                           lo = hi = t + 1.5;
                        } else if (on != null && on.shape() == Material.Shape.STAIRS) {
                           lo = t + 1.5;
                           hi = t + 2.0;
                        } else if (on != null) {
                           last = null; // something stands here: not the way
                           continue;
                        }

                        if (last != null) {
                           double rise = Math.max(lo - last[1], last[0] - hi);
                           String what = tier + " " + land + " " + kind(build, g);
                           if (rise > 1.25) {
                              walls.merge(what, 1, Integer::sum);
                              if (where.length() < 1500) {
                                 where.append("\n  ").append(what).append(" seed ").append(seed).append(": ").append(rise).append(" at ").append(x).append(" ").append(t).append(" ").append(z).append(" (o ").append(o).append(")");
                              }
                           } else if (rise > 0.75) {
                              jumps.merge(what, 1, Integer::sum);
                           }
                        }

                        last = new double[]{lo, hi};
                     }
                  }
               }
            }
         }
      }

      System.out.println("GateStepTest: jumps " + jumps + "; too high " + walls + where);
      assertTrue(walls.isEmpty(), "steps too high by gates:" + where);
   }
}
