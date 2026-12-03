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
 * Fields meet the town's ground without a cliff (the user's 2026-11-19 list, 1m.17, "wierd cuttoff terrain near villager
 * settlement wall", and the user: "its not a structure issue, but a terrain adaptation issue"; in the save a band of town
 * ground outside a wall stood at 78 between fields at 68, a sheer 10-block step each side: the town's shaping fades out
 * round it, but a field kept its own level up to its edge, ChunkLayout.farmGround): a field's ground eased toward the
 * town's by the fade, so far fewer field columns stand FIELD_CLIFF or more off a town column beside them.
 */
class FieldTownEdgeTest {
   static final int FIELD_CLIFF = 4;

   static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   @Test
   void fieldsEaseIntoTheTownsGround() {
      int[] cliffs = new int[2];
      int[] edges = new int[2];
      for (int on = 0; on < 2; on++) {
         ChunkLayout.FIELD_FADE.set(on == 1);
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
                  if (!build.ground.covers(px, pz) || build.ground.kind(px, pz) != GroundPlan.FARM) {
                     continue;
                  }

                  for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     Integer o = y.get(key(x + d[0], z + d[1]));
                     double qx = px + d[0];
                     double qz = pz + d[1];
                     if (o == null || !build.ground.covers(qx, qz) || build.ground.kind(qx, qz) == GroundPlan.FARM
                        || build.ground.kind(qx, qz) == GroundPlan.WATER || build.ground.weight(qx, qz) < 0.99) {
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
            ChunkLayout.FIELD_FADE.remove();
         }
      }

      System.out.println("FieldTownEdgeTest: field-to-town edges " + edges[0] + "/" + edges[1] + ", " + FIELD_CLIFF + "+ steps " + cliffs[0] + " -> " + cliffs[1]);
      assertTrue(cliffs[1] * 2 <= cliffs[0], "sheer field edges " + cliffs[0] + " -> " + cliffs[1]);
   }
}
