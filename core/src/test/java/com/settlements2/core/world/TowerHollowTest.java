/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The user's pick of 2026-11-25 ("Fix the ladder search", docs/picks/solid-towers-2026-11-25.json): a stone wall tower
 * big enough for a room (radius 2.5 or more) is hollow, a ladder inside and doors to its walks. Its ladder spot was
 * looked for along a slanted line from its middle, which can step from a block just inside the room straight past it:
 * such towers were built solid. The walled towns, cities and capitals of WallIndexTest and the river cities and capitals
 * of WallSpanTest (the same plans, shared in the full run).
 */
class TowerHollowTest {
   @Test
   void bigStoneTowersAreHollow() throws Exception {
      Method hollow = ChunkLayout.class.getDeclaredMethod("hollow", WallLayout.Tower.class);
      hollow.setAccessible(true);
      Method towers = ChunkLayout.class.getDeclaredMethod("towers");
      towers.setAccessible(true);
      int big = 0;
      StringBuilder solid = new StringBuilder();
      int solidCount = 0;
      Object[][] towns = {
         {SyntheticTerrain.Kind.PLAINS, 1000.0, "town", 1}, {SyntheticTerrain.Kind.PLAINS, 1000.0, "town", 2},
         {SyntheticTerrain.Kind.PLAINS, 1000.0, "city", 1}, {SyntheticTerrain.Kind.PLAINS, 1000.0, "city", 2},
         {SyntheticTerrain.Kind.PLAINS, 1000.0, "capital", 1}, {SyntheticTerrain.Kind.PLAINS, 1000.0, "capital", 2},
         {SyntheticTerrain.Kind.RIVER, 900.0, "city", 1}, {SyntheticTerrain.Kind.RIVER, 900.0, "city", 2},
         {SyntheticTerrain.Kind.RIVER, 900.0, "city", 3}, {SyntheticTerrain.Kind.RIVER, 900.0, "capital", 1},
         {SyntheticTerrain.Kind.RIVER, 900.0, "capital", 2}, {SyntheticTerrain.Kind.RIVER, 900.0, "capital", 3}};
      for (Object[] town : towns) {
         int seed = (Integer)town[3];
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)town[0], seed, (Double)town[1]);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId((String)town[2]), seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            @Override
            public int ground(int x, int z) {
               return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
            }

            @Override
            public boolean water(int x, int z) {
               return terrain.water(x + 0.5, z + 0.5);
            }
         };
         for (WallLayout.Tower t : build.walls.towers) {
            if (t.kind() != WallLayout.Kind.STONE || t.radius() < 2.5) {
               continue;
            }

            ChunkLayout layout = new ChunkLayout(build, Math.floorDiv((int)Math.floor(t.x()), 16), Math.floorDiv((int)Math.floor(t.z()), 16), real);
            @SuppressWarnings("unchecked")
            List<WallLayout.Tower> standing = (List<WallLayout.Tower>)towers.invoke(layout);
            if (!standing.contains(t)) {
               continue; // left out over the river
            }

            big++;
            if (hollow.invoke(layout, t) == null) {
               solidCount++;
               if (solid.length() < 1500) {
                  solid.append(String.format(" %s %s %d: %.1f,%.1f r %.1f;", town[0], town[2], seed, t.x(), t.z(), t.radius()));
               }
            }
         }
      }

      System.out.println("TowerHollowTest: " + big + " stone towers of radius 2.5 or more, " + solidCount + " solid;" + solid);
      assertTrue(big > 100, big + " towers");
      assertEquals(0, solidCount, solid.toString());
   }
}
