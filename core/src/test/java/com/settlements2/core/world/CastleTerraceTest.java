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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1k.47 (the user's pick of 2026-11-16, "Dress the cut as terraces"; New World (104) round -203370, 546830: a castle's
 * platform cut 20 to 30 blocks into a hill, a bare rock face about 100 long): the land cut down to a castle's platform
 * is laid in terraces with stone faces, not left a bare slope or cliff. A town planned on the plain, its ground laid on
 * land rising from its castle up into the town (the castle's ground cut into the slope), its chunks built with the
 * terraces off and on: the bare (not stone-faced) drops of two or more on the eased land round the castle counted
 * (729 -> 1 when made, 959 blocks of stone face).
 */
class CastleTerraceTest {
   @Test
   void cutRoundCastleTerraced() {
      // (The castles as the game builds them, the prebuilt templates.)
      CastleWalls.prebuiltHere(true);
      try {
         this.cut();
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   private void cut() {
      int cases = 0;
      long[] off = new long[3];
      long[] on = new long[3];
      for (Object[] cs : new Object[][]{{Tier.TOWN, 1}}) {
         Tier tier = (Tier)cs[0];
         int seed = (Integer)cs[1];
         SyntheticTerrain plains = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(plains, 0, 0, tier, seed);
         double[] at = citadel(settled.blocks());
         if (at == null) {
            continue;
         }

         // (The same town on land rising from its castle up into the town, as the capital of New World (104) stands: its
         // castle's ground low, the wards beside it levelled 20 to 30 higher, the ground between eased down in one bare
         // slope.)
         TerrainSource hill = hill(plains, at);
         BuildPlan build = BuildPlan.of(settled.blocks(), hill);
         RealGround real = CastleTemplateTest.real(hill);
         long[] a = bare(build, real, at, false);
         long[] b = bare(build, real, at, true);
         System.out.printf("CastleTerraceTest %s-s%d: castle lot x %.0f..%.0f z %.0f..%.0f, cut columns %d; off: bare %d stone %d; on: bare %d stone %d%n", tier.id, seed,
            at[0], at[2], at[1], at[3], b[2], a[0], a[1], b[0], b[1]);
         if (a[0] < 30) {
            continue;
         }

         cases++;
         for (int i = 0; i < 3; i++) {
            off[i] += a[i];
            on[i] += b[i];
         }
      }

      System.out.println("CastleTerraceTest: " + cases + " castles against a hill; off bare " + off[0] + " stone " + off[1] + "; on bare " + on[0] + " stone " + on[1]);
      assertTrue(cases > 0, "no castle with its land cut down to it");
      assertTrue(on[1] > 0, "no stone faces on the terraces");
      assertTrue(on[0] * 3 <= off[0], "bare faces round the castle: " + on[0] + " with the terraces, " + off[0] + " without");
   }

   /** Land rising 0.5 a block from the castle lot's middle toward the town's middle (0, 0), up to 30 over the plain. */
   static TerrainSource hill(SyntheticTerrain plains, double[] at) {
      double cx = (at[0] + at[2]) / 2.0;
      double cz = (at[1] + at[3]) / 2.0;
      double len = Math.hypot(cx, cz);
      double ux = -cx / len;
      double uz = -cz / len;
      return new TerrainSource() {
         public double height(double x, double z) {
            double along = (x - cx) * ux + (z - cz) * uz;
            return plains.height(x, z) + Math.max(0.0, Math.min(30.0, along * 0.5));
         }

         public int seaLevel() { return plains.seaLevel(); }
         public double waterSurface(double x, double z) { return plains.waterSurface(x, z); }
      };
   }

   /** The citadel lot's box {x0, z0, x1, z1}, or null. */
   private static double[] citadel(CityPlan plan) {
      double[] box = null;
      for (CityPlan.Plot p : plan.plots()) {
         if ("citadel".equals(p.landmark())) {
            for (double[] q : p.outline()) {
               box = box == null ? new double[]{q[0], q[1], q[0], q[1]} : new double[]{Math.min(box[0], q[0]), Math.min(box[1], q[1]), Math.max(box[2], q[0]), Math.max(box[3], q[1])};
            }
         }
      }

      return box;
   }

   /**
    * Round the castle (40 out from its lot), the face blocks of every drop of two or more from a column of the cut round
    * it (GroundPlan.castleNear; eased land only, not lots or streets) to its neighbour: {bare, stone-faced, cut columns}.
    */
   private static long[] bare(BuildPlan build, RealGround real, double[] at, boolean terraces) {
      ChunkLayout.CASTLE_TERRACES.set(terraces);
      try {
         Map<Long, Integer> top = new HashMap<>();
         Set<Long> stone = new HashSet<>();
         Set<Long> eased = new HashSet<>();
         int x0 = (int)Math.floor(at[0]) - 40;
         int z0 = (int)Math.floor(at[1]) - 40;
         int x1 = (int)Math.ceil(at[2]) + 40;
         int z1 = (int)Math.ceil(at[3]) + 40;
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  top.put(key(c.x(), c.z()), c.y());
                  if (c.top() == Material.NATURAL) {
                     eased.add(key(c.x(), c.z()));
                  }
               }

               for (ChunkWork.Block k : work.blocks) {
                  if (k.material() == Material.RETAINING) {
                     stone.add(GateStepTest.key(k.x(), k.y(), k.z()));
                  }
               }
            }
         }

         long bare = 0;
         long faced = 0;
         long cut = 0;
         for (int x = x0 + 1; x < x1; x++) {
            for (int z = z0 + 1; z < z1; z++) {
               if (Double.isNaN(build.ground.castleNear(x + 0.5, z + 0.5)) || !eased.contains(key(x, z))) {
                  continue;
               }

               cut++;
               int h = top.getOrDefault(key(x, z), real.ground(x, z));
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  int n = top.getOrDefault(key(x + d[0], z + d[1]), real.ground(x + d[0], z + d[1]));
                  for (int k = n + 1; k < h && h - n >= 2; k++) {
                     if (stone.contains(GateStepTest.key(x, k, z))) {
                        faced++;
                     } else {
                        bare++;
                     }
                  }
               }
            }
         }

         return new long[]{bare, faced, cut};
      } finally {
         ChunkLayout.CASTLE_TERRACES.remove();
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
