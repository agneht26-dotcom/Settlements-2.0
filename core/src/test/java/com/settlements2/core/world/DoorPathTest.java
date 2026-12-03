/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The door path pass (0t.43, DoorPaths; the user's answer of 2026-10-17: street doors, the landmarks' side doors and the
 * wall towers' ground doors joined to the paved ways, two wide): it lays paths, they lie on grass the plan allows, and
 * every chunk lays the same whichever is built first (the pass works from the plan alone).
 */
class DoorPathTest {
   private static RealGround real(SyntheticTerrain terrain) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** The chunks' ground tops, column by column, built in the given order. */
   private static Map<Long, Material> tops(BuildPlan build, RealGround real, boolean reverse) {
      int[] b = build.bounds();
      List<int[]> chunks = new ArrayList<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            chunks.add(new int[]{cx, cz});
         }
      }

      if (reverse) {
         java.util.Collections.reverse(chunks);
      }

      Map<Long, Material> tops = new HashMap<>();
      for (int[] c : chunks) {
         for (ChunkWork.Column k : build.chunk(c[0], c[1], real).columns) {
            tops.put(DoorPaths.col(k.x(), k.z()), k.top());
         }
      }

      return tops;
   }

   @Test
   void pathsLaidAndChunksAgree() {
      // (Its own plans, not the test run's shared ones: two builds of one plan, each with its caches filled from its own side.)
      PlanCache.OWN.set(true);
      try {
         check();
      } finally {
         PlanCache.OWN.remove();
      }
   }

   private static void check() {
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.VILLAGE}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan forward = BuildPlan.of(settled.blocks(), settled.land());
         Map<Long, Material> a = tops(forward, real(terrain), false);
         // (A second build of the same plan, its chunks the other way round: every cache filled from the other side.)
         BuildPlan backward = BuildPlan.of(settled.blocks(), settled.land());
         Map<Long, Material> b = tops(backward, real(terrain), true);
         int differ = 0;
         for (var e : a.entrySet()) {
            differ += e.getValue() != b.get(e.getKey()) ? 1 : 0;
         }

         int laid = 0;
         int buildings = 0;
         int towers = 0;
         for (var e : forward.doorPaths.entrySet()) {
            laid += e.getValue().size();
            buildings += e.getKey() >= 0 && !e.getValue().isEmpty() ? 1 : 0;
            towers += e.getKey() < 0 && !e.getValue().isEmpty() ? 1 : 0;
         }

         // Each laid block a path in the built ground where the ground is the plan's (not over paving or a building).
         int onPath = 0;
         int asked = 0;
         for (var e : forward.doorPaths.values()) {
            for (long[] k : e) {
               Material m = a.get(DoorPaths.col((int)k[0], (int)k[1]));
               if (m != null) {
                  asked++;
                  onPath += m == Material.DIRT_PATH || m != Material.GRASS ? 1 : 0;
               }
            }
         }

         System.out.println("DoorPathTest " + tier + ": " + laid + " path blocks, " + buildings + " buildings' doors and " + towers + " towers' joined; "
            + differ + " columns differ between the build orders; " + onPath + " of " + asked + " laid on the ground");
         assertTrue(differ == 0, differ + " columns differ when the chunks are built the other way round");
         assertTrue(onPath == asked, (asked - onPath) + " path blocks left as grass");
         if (tier == Tier.TOWN) {
            // (90: since 0y.23, churches 350 apart, the town has fewer landmarks and so fewer door paths; 95 laid then.
            // 80 since 0y.22, smaller pens, 2026-10-31: the layout shifted, 87 laid for 10 buildings.)
            // (Templates lay their own way in (LandmarkLayout.emit), not counted here: since 2026-11-03 template landmarks no
            // longer get door paths from the old builder's layout, which was never built; 1 building, 128 blocks then.)
            int templates = (int)forward.prebuilt.values().stream().filter(java.util.Optional::isPresent).count();
            assertTrue(buildings + templates >= 5 && towers >= 5 && laid >= 80, laid + " path blocks for " + buildings + " buildings and " + towers + " towers");
         }
      }
   }
}
