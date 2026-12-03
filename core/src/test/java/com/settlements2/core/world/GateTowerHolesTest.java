/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.20 (the user: "missing blocks on some of the wall gate towers"): the shell of a stone gatehouse's tower is
 * whole from above its gate's opening up to the tower's top: every shell block (a column a block thick at the tower's
 * radius) stands, but the doors' and arrow slits' places, which are few. Cities and capitals on plains, hills and slopes.
 */
class GateTowerHolesTest {
   @Test
   void gateTowersHaveNoHoles() {
      int towers = 0;
      int cells = 0;
      int holes = 0;
      StringBuilder where = new StringBuilder();
      java.util.Map<String, Integer> shape = new java.util.TreeMap<>();
      int big = 0;
      int dumps = 0;
      StringBuilder dump = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CAPITAL}) {
         for (int variant = 1; variant < 4; variant++) {
            for (int seed = 1; seed <= 2; seed++) {
               TerrainSource terrain = variant == 0 ? new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0)
                  : variant == 1 ? new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0)
                  : GateTowerHeightTest.slope(variant == 2 ? 0.12 : 0.25, seed);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               java.util.Map<Long, Material> at = new java.util.HashMap<>();
               int[] b = build.bounds();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        if (k.material() != Material.AIR) {
                           at.put(GateStepTest.key(k.x(), k.y(), k.z()), k.material());
                        }
                     }
                  }
               }

               for (WallLayout.Gate g : build.walls.gates) {
                  if (g.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  for (WallLayout.Tower t : build.walls.towers) {
                     if (t.kind() != WallLayout.Kind.STONE || Math.hypot(t.x() - g.x(), t.z() - g.z()) > g.half() + t.radius() + 1.5) {
                        continue;
                     }

                     towers++;
                     for (int x = (int)Math.floor(t.x() - t.radius()) - 1; x <= (int)Math.ceil(t.x() + t.radius()) + 1; x++) {
                        for (int z = (int)Math.floor(t.z() - t.radius()) - 1; z <= (int)Math.ceil(t.z() + t.radius()) + 1; z++) {
                           double d = Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
                           if (d > t.radius() || d <= t.radius() - 1.0) {
                              continue;
                           }

                           // (Not on the gateway's own passage: the opening runs through the tower there.)
                           double along = (x + 0.5 - g.x()) * g.dx() + (z + 0.5 - g.z()) * g.dz();
                           double across = -(x + 0.5 - g.x()) * g.dz() + (z + 0.5 - g.z()) * g.dx();
                           if (Math.abs(across) <= g.half() + 0.5 && Math.abs(along) <= 6.0) {
                              continue;
                           }

                           // (Below a column's first block is the plan's own ground, filled up to the wall's foot: no shell stands there.)
                           int base = Integer.MAX_VALUE;
                           for (int q = g.floor() - 40; q <= t.top(); q++) {
                              if (at.containsKey(GateStepTest.key(x, q, z))) {
                                 base = q;
                                 break;
                              }
                           }

                           int run = 0;
                           for (int y = Math.max(g.floor() + g.height() + 2, base); y <= t.top(); y++) {
                              cells++;
                              if (!at.containsKey(GateStepTest.key(x, y, z)) && y > solid(real, build, x, z) && !nearDoor(at, x, y, z)) {
                                 holes++;
                                 run++;
                                 boolean last = y == t.top() || (at.containsKey(GateStepTest.key(x, y + 1, z)) || y + 1 <= solid(real, build, x, z));
                                 if (last) {
                                    shape.merge("run" + run + "_top-" + (t.top() - y) + "_" + tier.id, 1, Integer::sum);
                                    if (run > 1 || y >= t.top() - 1) {
                                       big++;
                                       if (run >= 2 && dumps++ < 3) {
                                          dump.append(probe(build, at, t, x, y - run + 1, y, z));
                                          dump.append("\n").append(tier.id).append(variant).append("/").append(seed).append(" hole at ").append(x).append(",").append(y - run + 1).append("..").append(y)
                                             .append(",").append(z).append(" tower ").append(Math.round(t.x())).append(",").append(Math.round(t.z())).append(" r").append(t.radius())
                                             .append(" top ").append(t.top()).append(" gate floor ").append(g.floor()).append(" opening ").append(g.height());
                                          for (int ly = y - run; ly <= y + 1; ly++) {
                                             dump.append("\n layer ").append(ly).append(" (rows z, columns x from ").append(x - 7).append(")");
                                             for (int lz = z - 7; lz <= z + 7; lz++) {
                                                dump.append("\n ");
                                                for (int lx = x - 7; lx <= x + 7; lx++) {
                                                   Material mm = at.get(GateStepTest.key(lx, ly, lz));
                                                   dump.append(mm == null ? (ly <= solid(real, build, lx, lz) ? ':' : '.') : mm == Material.WALL || mm == Material.WALL_DARK || mm == Material.WALL_MOSSY ? '#'
                                                      : mm == Material.DOOR_LOWER || mm == Material.DOOR_UPPER ? 'D' : mm == Material.LADDER ? 'H' : mm == Material.WALKWAY ? 'w' : 'o');
                                                }
                                             }
                                          }
                                       }

                                       if (where.length() < 1500) {
                                          where.append(String.format(" %s%d/%d:%d,%d..%d,%d(run %d, top %d over floor %d)", tier.id, variant, seed, x, y - run + 1, y, z, run, t.top() - y, t.top() - g.floor()));
                                       }
                                    }

                                    run = 0;
                                 }
                              } else {
                                 run = 0;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      System.out.println("GateTowerHolesTest: " + towers + " gate towers, " + cells + " shell blocks above their gates, " + holes + " missing; shapes " + shape + "; tall or crown holes " + big + ":" + where + dump);
      assertTrue(towers > 10, towers + " gate towers");
      assertTrue(big == 0, big + " tall or crown holes of " + cells + " shell blocks missing:" + where + dump);
   }

   /** Whether a door stands beside x, y, z (a doorway is two columns wide through a thick shell: it is meant). */
   private static boolean nearDoor(java.util.Map<Long, Material> at, int x, int y, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
               Material m = at.get(GateStepTest.key(x + dx, y + dy, z + dz));
               if (m == Material.DOOR_LOWER || m == Material.DOOR_UPPER) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** The top of the ground at x, z: the land, or the plan's own level where it fills the hillside (blocks of the columns, not of the wall). */
   private static int solid(RealGround real, BuildPlan build, int x, int z) {
      int land = real.ground(x, z);
      return build.ground.covers(x + 0.5, z + 0.5) ? Math.max(land, (int)Math.round(build.ground.target(x + 0.5, z + 0.5))) : land;
   }

   /** The column's blocks and the pieces and towers about it, for the report. */
   private static String probe(BuildPlan build, java.util.Map<Long, Material> at, WallLayout.Tower t, int x, int y0, int y1, int z) {
      StringBuilder b = new StringBuilder("\n PROBE column " + x + "," + z + " holes " + y0 + ".." + y1 + " tower top " + t.top() + ": ");
      for (int y = y0 - 8; y <= t.top() + 3; y++) {
         Material m = at.get(GateStepTest.key(x, y, z));
         b.append(y).append('=').append(m == null ? "-" : m.name()).append(' ');
      }

      for (WallLayout.Piece p : build.walls.pieces) {
         if (Shapes.segment(x + 0.5, z + 0.5, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= p.half() + 3.0) {
            b.append("\n piece (").append(Math.round(p.ax())).append(",").append(Math.round(p.az())).append(")-(").append(Math.round(p.bx())).append(",").append(Math.round(p.bz()))
               .append(") half ").append(p.half()).append(" top ").append(p.top()).append(" ").append(p.kind());
         }
      }

      for (WallLayout.Tower o : build.walls.towers) {
         if (Math.hypot(o.x() - x, o.z() - z) <= o.radius() + 4.0) {
            b.append("\n tower ").append(Math.round(o.x())).append(",").append(Math.round(o.z())).append(" r").append(o.radius()).append(" top ").append(o.top()).append(" roof ").append(o.roof());
         }
      }

      return b.toString();
   }
}
