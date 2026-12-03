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
 * The Pattern Book's T-17 (the user's pick, 2026-10-14): a string course of upside-down stairs on the outer face of the
 * stone walls, level with the walk, and stairs sloping out along their foot, each against the wall (the block it faces
 * is wall). In a plains town and city.
 */
class WallCourseTest {
   @Test
   void coursesAndFeetAgainstTheWall() {
      int courses = 0;
      int feet = 0;
      int against = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         for (ChunkWork.Block k : at.values()) {
            boolean course = k.material() == Material.WALL && k.shape() == Material.Shape.STAIRS_TOP;
            boolean foot = k.material() == Material.WALL_DARK && k.shape() == Material.Shape.STAIRS;
            if (!course && !foot) {
               continue;
            }

            int dx = k.facing() == 1 ? 1 : k.facing() == 3 ? -1 : 0;
            int dz = k.facing() == 2 ? 1 : k.facing() == 0 ? -1 : 0;
            ChunkWork.Block wall = at.get(GateStepTest.key(k.x() + dx, k.y(), k.z() + dz));
            boolean ok = wall != null && wall.shape() == Material.Shape.FULL && (wall.material() == Material.WALL || wall.material() == Material.WALL_DARK
               || wall.material() == Material.WALL_MOSSY || wall.material() == Material.WALKWAY);
            courses += course ? 1 : 0;
            feet += foot ? 1 : 0;
            against += ok ? 1 : 0;
         }
      }

      System.out.println("WallCourseTest: " + courses + " string-course stairs, " + feet + " foot stairs, " + against + " against the wall");
      assertTrue(courses >= 300, courses + " string-course stairs");
      assertTrue(feet >= 300, feet + " foot stairs");
      assertTrue(against >= (courses + feet) * 0.95, against + " of " + (courses + feet) + " against the wall");
   }
}
