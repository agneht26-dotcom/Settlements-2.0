/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-13 (fifth round): the castle's gate on high ground was blocked by its platform's fill; gates should not
 * stand diagonally.
 */
class CastleTest {
   private static RealGround real(TerrainSource terrain) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** The chunks' work, cached by chunk. */
   private static final class Chunks {
      final BuildPlan build;
      final RealGround real;
      final Map<Long, ChunkWork> work = new HashMap<>();

      Chunks(BuildPlan build, RealGround real) {
         this.build = build;
         this.real = real;
      }

      ChunkWork at(int x, int z) {
         int cx = Math.floorDiv(x, 16);
         int cz = Math.floorDiv(z, 16);
         return this.work.computeIfAbsent(((long)cx << 32) ^ (cz & 0xFFFFFFFFL), k -> this.build.chunk(cx, cz, this.real));
      }

      /** The column's height, or MIN_VALUE where the plan leaves the land alone. */
      int floor(int x, int z) {
         for (ChunkWork.Column c : this.at(x, z).columns) {
            if (c.x() == x && c.z() == z) {
               return c.y();
            }
         }

         return Integer.MIN_VALUE;
      }

      /** A block above the floor that is in the way (not a door, a step, nor air), or null. */
      Material blocked(int x, int y, int z) {
         for (ChunkWork.Block b : this.at(x, z).blocks) {
            // (A slab or a stair is a step on the way, not in it.)
            if (b.x() == x && b.y() == y && b.z() == z && b.material() != Material.AIR && b.material() != Material.DOOR_LOWER
               && b.material() != Material.DOOR_UPPER && b.shape() == Material.Shape.FULL) {
               return b.material();
            }
         }

         return null;
      }
   }

   @Test
   void theWayIntoARaisedCastleClimbsABlockAtATime() {
      int climbs = 0;
      for (String tier : new String[]{"town", "city"}) {
         for (long seed = 1; seed <= 6; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 900.0);
            SettlementPlanner.Settlement s = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
            CityPlan plan = s.blocks();
            CityPlan.Wall castle = plan.walls().stream().filter(w -> "castle".equals(w.kind())).findFirst().orElse(null);
            if (castle == null) {
               continue;
            }

            BuildPlan build = BuildPlan.of(plan, s.land());
            Chunks chunks = new Chunks(build, real(terrain));
            for (double[] gp : castle.gates()) {
               WallLayout.Gate g = null;
               for (WallLayout.Gate x : build.walls.gates) {
                  if (Math.hypot(x.x() - gp[0], x.z() - gp[1]) < 3.0) {
                     g = x;
                  }
               }

               if (g == null) {
                  continue;
               }

               double nx = -g.dz();
               double nz = g.dx();
               if (!Shapes.inside(castle.line(), g.x() + nx * 6.0, g.z() + nz * 6.0)) {
                  nx = -nx;
                  nz = -nz;
               }

               // From the foot of the way up outside the gate (castle step G1: the climb is outside, the gate at the
               // castle's level) to sixteen in: no step over a block; nothing in the way up to twelve in.
               int foot = 6;
               while (foot < 64 && build.ground.ramp(g.x() - nx * (foot + 1), g.z() - nz * (foot + 1))) {
                  foot++;
               }

               int last = Integer.MIN_VALUE;
               int lowest = Integer.MAX_VALUE;
               int highest = Integer.MIN_VALUE;
               for (int t = -foot; t <= 16; t++) {
                  int x = (int)Math.floor(g.x() + nx * t + g.dx() * 0.5);
                  int z = (int)Math.floor(g.z() + nz * t + g.dz() * 0.5);
                  int y = chunks.floor(x, z);
                  if (y == Integer.MIN_VALUE) {
                     continue;
                  }

                  lowest = Math.min(lowest, y);
                  highest = Math.max(highest, y);
                  if (last != Integer.MIN_VALUE) {
                     assertTrue(Math.abs(y - last) <= 1, tier + " " + seed + ": a step of " + (y - last) + " into the castle at " + x + ", " + z);
                  }

                  last = y;
                  // (Kept clear for 16 blocks in, along the wall's line there; the ramp is within the first 12 or so.)
                  Material in = t > 12 ? null : chunks.blocked(x, y + 1, z) != null ? chunks.blocked(x, y + 1, z) : chunks.blocked(x, y + 2, z);
                  assertTrue(in == null, tier + " " + seed + ": the way into the castle is blocked by " + in + " at " + x + ", " + (y + 1) + ", " + z
                     + " (step " + t + ", gate " + g + ")");
               }

               climbs += highest - lowest > 1 ? 1 : 0;
            }
         }
      }

      assertTrue(climbs >= 1, "no castle gate climbed (the test saw nothing)");
   }

   /**
    * User, 2026-10-14: "wards/building segments with different elevations should have proper pathing to them" (a castle
    * gate stood fifteen blocks over the ward below, nothing leading up to it): out from every castle gate the ground
    * never steps more than a block in two until the way meets a street.
    */
   @Test
   void theWayToACastleGateFromTheTownIsWalkable() {
      int gates = 0;
      int walkable = 0;
      for (String tier : new String[]{"town", "city"}) {
         for (long seed = 1; seed <= 6; seed++) {
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS, seed, 900.0);
            var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, com.settlements2.core.city.archetype.Tier.byId(tier), seed);
            CityPlan plan = settled.blocks();
            GroundPlan ground = BuildPlan.of(plan, settled.land()).ground;
            for (CityPlan.Wall w : plan.walls()) {
               if (!"castle".equals(w.kind())) {
                  continue;
               }

               for (double[] g : w.gates()) {
                  double[] u = WallLayout.tangent(w.line(), g);
                  double ox = u[1];
                  double oz = -u[0];
                  if (Shapes.inside(w.line(), g[0] + ox * 4.0, g[1] + oz * 4.0)) {
                     ox = -ox;
                     oz = -oz;
                  }

                  gates++;
                  boolean ok = true;
                  double before = ground.target(g[0] + ox * 4.0, g[1] + oz * 4.0);
                  for (double d = 6.0; d <= 30.0 && ok; d += 2.0) {
                     double x = g[0] + ox * d;
                     double z = g[1] + oz * d;
                     if (!ground.covers(x, z) || ground.kind(x, z) == GroundPlan.WATER) {
                        break;
                     }

                     double here = ground.target(x, z);
                     ok = Math.abs(here - before) <= 1.6;
                     before = here;
                     if (ground.kind(x, z) == GroundPlan.STREET && !ground.ramp(x, z)) {
                        break; // the town's street
                     }
                  }

                  walkable += ok ? 1 : 0;
               }
            }
         }
      }

      assertTrue(gates >= 6, gates + " castle gates");
      assertTrue(walkable * 10 >= gates * 9, walkable + " of " + gates + " castle gates can be walked up to from the town");
   }

   @Test
   void gatesStandSquareToTheWorld() {
      int gates = 0;
      int square = 0;
      for (Object[] c : new Object[][]{{"city", SyntheticTerrain.Kind.PLAINS, 2L}, {"town", SyntheticTerrain.Kind.HILLS, 3L}, {"city", SyntheticTerrain.Kind.RIVER, 4L},
         {"market_town", SyntheticTerrain.Kind.PLAINS, 5L}}) {
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)c[1], (Long)c[2], 900.0);
         SettlementPlanner.Settlement s = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId((String)c[0]), (Long)c[2]);
         BuildPlan build = BuildPlan.of(s.blocks(), s.land());
         for (WallLayout.Gate g : build.walls.gates) {
            if (g.half() < 2.0) {
               continue; // a water gate onto a dock
            }

            gates++;
            square += ChunkLayout.square(g) ? 1 : 0;
         }
      }

      assertTrue(gates >= 8 && square >= gates * 0.8, square + " of " + gates + " gates square to the world");
   }
}
