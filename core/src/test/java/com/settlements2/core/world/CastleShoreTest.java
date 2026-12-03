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
 * 1m.13 (the user's 2026-11-19 list, "castle terrain near water should be smoothed as well, it looks very blocky"; in the
 * save a castle's orchard lawn stood level at 80 right to the sea at 62 on the land's own stone cliff; the user's pick of
 * 2026-11-20, "Slope it to the water"): a castle's land by water slopes down to it (GroundPlan.shore). The synthetic
 * coasts seldom bring a castle to the water, so each test town's plan is built on its land with a sea cut through its
 * castle ward (east of the ward's middle plus a quarter of its width, surface 62) and the land west of it 12 blocks
 * higher, a cliff, as in the save. Counted: built columns of the castle's land (its ward, its citadel lot), off every
 * building and wall, within 2 blocks of the water, standing SHEER or more over it, with the slope off and on.
 */
class CastleShoreTest {
   static final int SHEER = 6;

   static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   @Test
   void castleLandSlopesDownToTheWater() {
      int[] sheer = new int[2];
      int[] near = new int[2];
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

            double[] b = Shapes.box(castle.outline());
            double cut = Math.floor((b[0] + b[2]) / 2.0 + (b[2] - b[0]) / 4.0);
            TerrainSource coast = new TerrainSource() {
               public double height(double x, double z) {
                  return x >= cut ? 55.0 : Math.max(land.height(x, z), 64.0) + 12.0;
               }

               public int seaLevel() {
                  return 62;
               }

               public double waterSurface(double x, double z) {
                  return x >= cut ? 62.0 : land.waterSurface(x, z);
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
            for (int k = 0; k < 2; k++) {
               GroundPlan.CASTLE_SHORE.set(k == 1);
               try {
                  BuildPlan build = BuildPlan.of(plan, coast);
                  Map<Long, Integer> y = new HashMap<>();
                  int cx = Math.floorDiv((int)cut - 3, 16);
                  for (int cz = Math.floorDiv((int)b[1], 16); cz <= Math.floorDiv((int)b[3], 16); cz++) {
                     for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
                        y.put(key(col.x(), col.z()), col.y());
                     }
                  }

                  for (int x = (int)cut - 2; x < (int)cut; x++) {
                     for (int z = (int)b[1]; z <= (int)b[3]; z++) {
                        Integer h = y.get(key(x, z));
                        double px = x + 0.5;
                        double pz = z + 0.5;
                        if (h == null || !castleLand(plan, castle, px, pz) || kept(plan, px, pz)) {
                           continue;
                        }

                        near[k]++;
                        if (h - 62 >= SHEER) {
                           sheer[k]++;
                        }
                     }
                  }
               } finally {
                  GroundPlan.CASTLE_SHORE.remove();
               }
            }
         }
      }

      String line = "CastleShoreTest: castle land by the water " + near[0] + "/" + near[1] + ", " + SHEER + "+ over it " + sheer[0] + " -> " + sheer[1];
      System.out.println(line);
      assertTrue(sheer[0] > 0, "(the cliff made sheer castle banks before) " + line);
      assertTrue(sheer[1] * 4 <= sheer[0], line);
   }

   static boolean castleLand(CityPlan plan, CityPlan.Ward castle, double x, double z) {
      if (Shapes.inside(castle.outline(), x, z)) {
         return true;
      }

      for (CityPlan.Plot p : plan.plots()) {
         if ("citadel".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3 && Shapes.inside(p.outline(), x, z)) {
            return true;
         }
      }

      return false;
   }

   /** On or by a building or a wall (those keep their level), with a block more than GroundPlan's margins. */
   static boolean kept(CityPlan plan, double x, double z) {
      for (CityPlan.Plot p : plan.plots()) {
         if (p.footprint() != null && p.footprint().size() >= 3 && (Shapes.inside(p.footprint(), x, z) || Shapes.edge(x, z, p.footprint()) < GroundPlan.FOOT_KEEP + 3.0)) {
            return true;
         }
      }

      for (CityPlan.Wall w : plan.walls()) {
         if (w.line().size() >= 2 && Shapes.edge(x, z, w.line()) < GroundPlan.WALL_KEEP + 3.0) {
            return true;
         }
      }

      return false;
   }
}
