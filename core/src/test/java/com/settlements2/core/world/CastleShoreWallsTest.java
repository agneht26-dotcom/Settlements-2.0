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
 * LIST-40 1n.13 (the user's two screenshots of 2026-11-26, "wierld block walls around castle that is too close to ocean,
 * fix these"; in the save the capital's castle by the sea: its land sloping down to the water (1m.13) stood in a trough,
 * a one-block wall of its lawn's full height along its edge and a ridge of the land eased up toward it a block further
 * out, in the water). Each test town's castle ward gets a sea cut slantwise through it (its edge a staircase of cells, as
 * in the save) with the land 12 blocks higher behind it, a cliff. Counted, round the castle's land within SHORE of the
 * water, off every building and wall: block faces taller than FACE between two columns side by side, and thin walls (a
 * column standing FACE + 1 or more over both its neighbours across it), with the shore ring off and on (GroundPlan.SHORE_RING).
 */
class CastleShoreWallsTest {
   static final int FACE = 2;
   /** Blocks from the coast's line read, and round the castle's land. */
   static final int SHORE = 24;
   static final int ROUND = 16;
   static final int EDGE = 4;

   @Test
   void noBlockWallsByTheCastlesSea() {
      int[] faces = new int[2];
      int[] walls = new int[2];
      int[] read = new int[2];
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.PLAINS,
         SyntheticTerrain.Kind.HILLS};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain land = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed).blocks();
            CityPlan.Ward castle = null;
            for (CityPlan.Ward w : plan.wards()) {
               if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3) {
                  castle = w;
               }
            }

            if (castle == null) {
               continue;
            }

            // (The coast slantwise, x + z = line, the sea on its far side: a quarter of the ward's width past its middle.)
            double[] b = Shapes.box(castle.outline());
            double line = (b[0] + b[2]) / 2.0 + (b[1] + b[3]) / 2.0 + ((b[2] - b[0]) + (b[3] - b[1])) / 8.0;
            TerrainSource coast = new TerrainSource() {
               public double height(double x, double z) {
                  return x + z >= line ? 55.0 : Math.max(land.height(x, z), 64.0) + 12.0;
               }

               public int seaLevel() {
                  return 62;
               }

               public double waterSurface(double x, double z) {
                  return x + z >= line ? 62.0 : land.waterSurface(x, z);
               }
            };
            RealGround real = new RealGround() {
               public int ground(int x, int z) {
                  return (int)Math.round(coast.height(x + 0.5, z + 0.5));
               }

               public boolean water(int x, int z) {
                  return coast.water(x + 0.5, z + 0.5);
               }
            };
            int x0 = (int)b[0] - ROUND;
            int z0 = (int)b[1] - ROUND;
            int x1 = (int)b[2] + ROUND;
            int z1 = (int)b[3] + ROUND;
            for (int k = 0; k < 2; k++) {
               GroundPlan.SHORE_RING.set(k == 1);
               try {
                  BuildPlan build = BuildPlan.of(plan, coast);
                  Map<Long, Integer> y = new HashMap<>();
                  for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
                     for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                        if (Math.abs(cx * 16 + 8 + cz * 16 + 8 - line) > 2 * SHORE + 24) {
                           continue;
                        }

                        for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
                           y.put(CastleShoreTest.key(col.x(), col.z()), col.y());
                        }
                     }
                  }

                  for (int x = x0; x <= x1; x++) {
                     for (int z = z0; z <= z1; z++) {
                        if (!this.near(plan, castle, line, x, z)) {
                           continue;
                        }

                        read[k]++;
                        int h = height(y, real, x, z);
                        int east = this.near(plan, castle, line, x + 1, z) ? height(y, real, x + 1, z) : Integer.MIN_VALUE;
                        int south = this.near(plan, castle, line, x, z + 1) ? height(y, real, x, z + 1) : Integer.MIN_VALUE;
                        int west = this.near(plan, castle, line, x - 1, z) ? height(y, real, x - 1, z) : Integer.MIN_VALUE;
                        int north = this.near(plan, castle, line, x, z - 1) ? height(y, real, x, z - 1) : Integer.MIN_VALUE;
                        // (Faces on the castle's land and its edge only: past it the land's own cliff stands, eased toward the slope.)
                        boolean edge = this.edge(plan, castle, x, z);
                        faces[k] += edge && east != Integer.MIN_VALUE && this.edge(plan, castle, x + 1, z) && Math.abs(h - east) > FACE ? 1 : 0;
                        faces[k] += edge && south != Integer.MIN_VALUE && this.edge(plan, castle, x, z + 1) && Math.abs(h - south) > FACE ? 1 : 0;
                        boolean across = east != Integer.MIN_VALUE && west != Integer.MIN_VALUE && h - east > FACE && h - west > FACE;
                        boolean along = north != Integer.MIN_VALUE && south != Integer.MIN_VALUE && h - north > FACE && h - south > FACE;
                        walls[k] += across || along ? 1 : 0;
                     }
                  }
               } finally {
                  GroundPlan.SHORE_RING.remove();
               }
            }
         }
      }

      String out = "CastleShoreWallsTest: " + read[0] + " columns by the castles' sea: faces over " + FACE + " blocks " + faces[0] + " -> " + faces[1]
         + ", thin walls " + walls[0] + " -> " + walls[1];
      System.out.println(out);
      assertTrue(walls[0] > 0, "(the walls stood before) " + out);
      // (Set from the measured result with room to spare: the thin walls, the user's walls, mostly go; the faces only in
      // part, the slope's top still a step where a castle's lawn stands over SHORE_EASE's reach of the sea.)
      assertTrue(walls[1] * 4 <= walls[0], out);
      assertTrue(faces[1] < faces[0], out);
   }

   /** A column's height: the plan's where it lays the column, else the land's, the water's surface over water. */
   static int height(Map<Long, Integer> y, RealGround real, int x, int z) {
      Integer h = y.get(CastleShoreTest.key(x, z));
      return h != null ? h : real.water(x, z) ? 62 : real.ground(x, z);
   }

   /** On the castle's land or within EDGE of its ward's line. */
   private boolean edge(CityPlan plan, CityPlan.Ward castle, int x, int z) {
      return CastleShoreTest.castleLand(plan, castle, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, castle.outline()) <= EDGE;
   }

   /** Within SHORE of the coast's line, on or ROUND of the castle's land, off every building and wall. */
   private boolean near(CityPlan plan, CityPlan.Ward castle, double line, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (Math.abs(px + pz - line) / Math.sqrt(2.0) > SHORE) {
         return false;
      }

      if (!CastleShoreTest.castleLand(plan, castle, px, pz) && Shapes.edge(px, pz, castle.outline()) > ROUND) {
         return false;
      }

      return !CastleShoreTest.kept(plan, px, pz);
   }
}
