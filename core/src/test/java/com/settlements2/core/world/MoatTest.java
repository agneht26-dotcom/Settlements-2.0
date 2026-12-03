/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14 (the drawn design, "build it as drawn"; moats for cities and capitals): a gatehouse passage with a
 * portcullis at each end and murder holes, a barbican court before each square outer gate, a moat (3 berm, 4 wide,
 * water) round the outer wall and its barbicans, bridged where the way out of a gate crosses it.
 */
class MoatTest {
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

   private static BuildPlan town(String tier) {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(),
         List.of(new double[]{0, 80}, new double[]{160, 80}));
      CityPlan plan = new CityPlan("test", tier, 80, 80, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      return BuildPlan.of(plan, FLAT);
   }

   private static List<ChunkWork> chunks(BuildPlan build) {
      int[] b = build.bounds();
      List<ChunkWork> out = new ArrayList<>();
      for (int cx = Math.floorDiv(b[0] - 32, 16); cx <= Math.floorDiv(b[2] + 32, 16); cx++) {
         for (int cz = Math.floorDiv(b[1] - 32, 16); cz <= Math.floorDiv(b[3] + 32, 16); cz++) {
            out.add(build.chunk(cx, cz, REAL));
         }
      }

      return out;
   }

   @Test
   void citiesGetAMoatBarbicansAndAStrongPassage() {
      BuildPlan city = town("city");
      assertTrue(city.walls.moat, "a city has a moat");
      assertEquals(2, city.walls.barbicans.size(), "a barbican before each square outer gate");
      List<ChunkWork> work = chunks(city);
      List<ChunkWork.Block> blocks = new ArrayList<>();
      List<ChunkWork.Column> columns = new ArrayList<>();
      for (ChunkWork w : work) {
         blocks.addAll(w.blocks);
         columns.addAll(w.columns);
      }

      // Water in the band outside the west wall (half thickness 2: the face at x = -2, water from 3 to 7 past it), away
      // from the gate.
      long water = blocks.stream().filter(k -> k.material() == Material.WATER && k.z() == 40 && k.x() <= -5 && k.x() >= -11).count();
      assertTrue(water >= 3, "water in the moat beside the west wall: " + water);
      // Its water two under the ground (user, 2026-10-14: "the water should be 2 or 3 blocks below ground level"), and
      // fenced along its banks ("there should be fence around moats").
      assertTrue(blocks.stream().filter(k -> k.material() == Material.WATER).allMatch(k -> k.y() <= 70 - ChunkLayout.MOAT_DROP), "the moat's water is below the ground");
      long fences = blocks.stream().filter(k -> k.material() == Material.TIMBER_RAIL && k.y() == 71 && k.x() <= -3 && k.x() >= -13).count();
      assertTrue(fences >= 40, "fences along the west moat's banks: " + fences);
      // None inside the town, none in a barbican's court.
      for (ChunkWork.Block k : blocks) {
         if (k.material() != Material.WATER) {
            continue;
         }

         assertFalse(k.x() >= 0 && k.x() < 160 && k.z() >= 0 && k.z() < 160, "water inside the town at " + k);
         for (WallLayout.Barbican b : city.walls.barbicans) {
            double rx = k.x() + 0.5 - b.x();
            double rz = k.z() + 0.5 - b.z();
            double along = rx * b.dx() + rz * b.dz();
            double out = rx * b.ox() + rz * b.oz();
            assertFalse(Math.abs(along) <= b.half() && out >= 0.0 && out <= b.to(), "water in a barbican's court at " + k);
         }
      }

      for (WallLayout.Barbican b : city.walls.barbicans) {
         // A bridge out of its front gate over the moat.
         long deck = blocks.stream().filter(k -> {
            double rx = k.x() + 0.5 - b.x();
            double rz = k.z() + 0.5 - b.z();
            double along = Math.abs(rx * b.dx() + rz * b.dz());
            double out = rx * b.ox() + rz * b.oz();
            return k.material() == Material.DOCK && along <= 3.0 && out > b.to() && out < b.to() + 12.0;
         }).count();
         assertTrue(deck >= 8, "a bridge out of the barbican at " + b.x() + " " + b.z() + ": " + deck + " planks");
         // The court is level with the gate.
         for (ChunkWork.Column col : columns) {
            double rx = col.x() + 0.5 - b.x();
            double rz = col.z() + 0.5 - b.z();
            double along = Math.abs(rx * b.dx() + rz * b.dz());
            double out = rx * b.ox() + rz * b.oz();
            if (along <= b.half() - 2.0 && out > b.from() + 1.0 && out < b.to() - 2.0) {
               assertEquals(70, col.y(), "the court's ground at " + col.x() + " " + col.z());
            }
         }
      }

      // The passage: portcullises at both faces and murder holes over it (iron grates): several per main gate.
      for (double gx : new double[]{0.0, 160.0}) {
         long grates = blocks.stream().filter(k -> k.material() == Material.PORTCULLIS && Math.abs(k.x() + 0.5 - gx) <= 4.0 && Math.abs(k.z() + 0.5 - 80) <= 5.0)
            .count();
         assertTrue(grates >= 10, "portcullises and murder holes at the gate x = " + gx + ": " + grates);
      }

      // Towns on flat land get a moat too, but no barbicans (user, 2026-10-14); a market town none.
      BuildPlan smaller = town("town");
      assertTrue(smaller.walls.moat, "a town on flat land has a moat");
      assertTrue(smaller.walls.barbicans.isEmpty(), "but no barbicans");
      assertFalse(town("market_town").walls.moat, "a market town has no moat");
      // On a slope (16 blocks over the town) no moat (user, 2026-10-14: only where the land is flat enough).
      TerrainSource slope = new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return 70.0 + x * 0.1;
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
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      CityPlan.Wall wall = new CityPlan.Wall("outer", square, new ArrayList<>(Collections.nCopies(4, true)), List.of(), List.of(new double[]{0, 80}));
      CityPlan sloped = new CityPlan("test", "city", 80, 80, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      assertFalse(BuildPlan.of(sloped, slope).walls.moat, "a city on a slope has no moat");
      // A drawbridge: log edges and lanterns on its end posts.
      assertTrue(blocks.stream().anyMatch(k -> k.material() == Material.LANTERN), "lanterns on the drawbridges");
      assertTrue(blocks.stream().anyMatch(k -> k.material() == Material.TIMBER_POST && k.y() == 70), "log edges on the drawbridges");
   }
}
