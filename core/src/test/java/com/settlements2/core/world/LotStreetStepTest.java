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
 * No lot on stone banks over the streets round it (the user's 2026-11-19 list, 1m.32, "wierd terrain inside settlements,
 * been seeing these alot currently, fix them"; a garden stood 8-10 over the streets on three sides on retaining walls; the
 * user: "a terrain adaptation issue"): a lot with no front (a garden, a yard) is levelled with the streets round it
 * (GroundPlan.streetsRound), not its own mean; steps of 6+ from a lot to a street beside it on steep towns 60 -> 46.
 * (Left: lots level with their front street and lower streets on their other sides.)
 */
class LotStreetStepTest {
   static final int FIELD_CLIFF = 6;

   static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   @Test
   void lotStreetSteps() {
      int[] cliffs = new int[2];
      int[] edges = new int[2];
      for (int on = 0; on < 2; on++) {
         GroundPlan.STREET_LEVEL.set(on == 1);
         com.settlements2.core.world.PlanCache.OWN.set(true);
         
         try {
            for (int seed = 1; seed <= 4; seed++) {
               SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.RIDGE_SPUR,
                  SyntheticTerrain.Kind.MOUNTAIN_VALLEY};
               SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) {
                     return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
                  }

                  public boolean water(int x, int z) {
                     return terrain.water(x + 0.5, z + 0.5);
                  }
               };
               int[] b = build.bounds();
               Map<Long, Integer> y = new HashMap<>();
               for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
                  for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                     for (ChunkWork.Column col : build.chunk(cx, cz, real).columns) {
                        y.put(key(col.x(), col.z()), col.y());
                     }
                  }
               }

               for (Map.Entry<Long, Integer> e : y.entrySet()) {
                  long k = e.getKey();
                  int x = (int)(k >> 32);
                  int z = (int)k;
                  double px = x + 0.5;
                  double pz = z + 0.5;
                  if (!build.ground.covers(px, pz) || build.ground.kind(px, pz) != GroundPlan.LOT) {
                     continue;
                  }

                  for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     Integer o = y.get(key(x + d[0], z + d[1]));
                     double qx = px + d[0];
                     double qz = pz + d[1];
                     if (o == null || !build.ground.covers(qx, qz) || build.ground.kind(qx, qz) != GroundPlan.STREET) {
                        continue;
                     }

                     edges[on]++;
                     if (Math.abs(o - e.getValue()) >= FIELD_CLIFF) {
                        cliffs[on]++;
                     }
                  }
               }
            }
         } finally {
            GroundPlan.STREET_LEVEL.remove();
            com.settlements2.core.world.PlanCache.OWN.remove();
         }
      }

      System.out.println("LotStreetStepTest: lot-to-street edges " + edges[0] + "/" + edges[1] + ", " + FIELD_CLIFF + "+ steps " + cliffs[0] + " -> " + cliffs[1]);
      assertTrue(cliffs[1] * 100 <= cliffs[0] * 85, "lot-to-street steps " + cliffs[0] + " -> " + cliffs[1]);
   }
}
