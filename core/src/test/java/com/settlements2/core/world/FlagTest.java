/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "flags of the nation on the walls of gate towers", and "the flag above the towers should be a
 * Minecraft build of a flag shape".
 */
class FlagTest {
   private static final TerrainSource FLAT = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 70.0;
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   private static final RealGround REAL = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 70;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   @Test
   void bigTowersFlyBuiltFlagsAndGateTowersHangBanners() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(),
         List.of(new double[]{0, 80}, new double[]{160, 80}));
      CityPlan plan = new CityPlan("test", "city", 80, 80, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of(), List.of());
      BuildPlan build = BuildPlan.of(plan, FLAT);
      List<ChunkWork.Block> blocks = new ArrayList<>();
      for (int cx = -3; cx <= 13; cx++) {
         for (int cz = -3; cz <= 13; cz++) {
            blocks.addAll(build.chunk(cx, cz, REAL).blocks);
         }
      }

      int flags = 0;
      for (WallLayout.Tower t : build.walls.towers) {
         if (!t.roof() || t.radius() < 2.5) {
            continue;
         }

         long cloth = blocks.stream().filter(b -> b.material() == Material.FLAG_CLOTH && Math.hypot(b.x() + 0.5 - t.x(), b.z() + 0.5 - t.z()) <= 4.5).count();
         assertEquals(6, cloth, "a whole flag (3 by 2) on the tower at " + t.x() + ", " + t.z());
         flags++;
      }

      assertTrue(flags >= 4, flags + " flags");
      for (WallLayout.Gate g : build.walls.gates) {
         int out = g.x() < 80 ? 3 : 1;
         long banners = blocks.stream().filter(b -> b.material() == Material.WALL_BANNER && Math.hypot(b.x() - g.x(), b.z() - g.z()) <= 14.0)
            .filter(b -> (b.facing() & 3) == out).count();
         // Three a tower (user, 2026-10-14: "slightly bigger flags on gate walls").
         assertTrue(banners >= 6, banners + " banners facing out at the gate at " + g.x() + ", " + g.z());
      }
   }
}
