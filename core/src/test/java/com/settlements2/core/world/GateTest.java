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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-13: "gates need a closed look with a Minecraft door in the middle"; then: a bigger opening, more wood
 * round it, double doors, and doors only on gates square to the world (a slanting one stays open).
 */
class GateTest {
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

   private static CityPlan plan(String kind, List<double[]> line, double[] gate) {
      CityPlan.Wall wall = new CityPlan.Wall(kind, line, new ArrayList<>(Collections.nCopies(line.size(), true)), List.of(), List.of(gate));
      return new CityPlan("test", "town", 0, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of());
   }

   /** The blocks of the chunks within 24 blocks of (x, z). */
   private static List<ChunkWork.Block> around(BuildPlan build, double x, double z) {
      List<ChunkWork.Block> out = new ArrayList<>();
      for (int cx = Math.floorDiv((int)x - 24, 16); cx <= Math.floorDiv((int)x + 24, 16); cx++) {
         for (int cz = Math.floorDiv((int)z - 24, 16); cz <= Math.floorDiv((int)z + 24, 16); cz++) {
            out.addAll(build.chunk(cx, cz, REAL).blocks);
         }
      }

      return out;
   }

   /** The gate is shut with planks, with one door (both halves, facing through the wall) in its middle. */
   private static void assertShut(BuildPlan build, String what) {
      assertEquals(1, build.walls.gates.size(), what + ": one gate");
      WallLayout.Gate g = build.walls.gates.get(0);
      List<ChunkWork.Block> blocks = around(build, g.x(), g.z());
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (ChunkWork.Block b : blocks) {
         at.put(((long)b.x() << 40) ^ ((long)b.y() << 20) ^ (b.z() & 0xFFFFF), b);
      }

      int leaves = 0;
      int frame = 0;
      List<ChunkWork.Block> doors = new java.util.ArrayList<>();
      for (ChunkWork.Block b : blocks) {
         frame += b.material() == Material.GATE_FRAME ? 1 : 0;
         double along = (b.x() + 0.5 - g.x()) * g.dx() + (b.z() + 0.5 - g.z()) * g.dz();
         double across = -(b.x() + 0.5 - g.x()) * g.dz() + (b.z() + 0.5 - g.z()) * g.dx();
         if (b.material() == Material.GATE_LEAF) {
            leaves++;
            assertTrue(Math.abs(along) <= g.half() + 1e-9, what + ": a leaf beyond the gate");
         }

         // The gate's own doors (the towers beside it have doors of their own: at the foot, and from the walks).
         if (b.material() == Material.DOOR_LOWER && Math.abs(along) <= g.half() && Math.abs(across) <= 4.0) {
            doors.add(b);
            assertTrue(Math.abs(along) < 1.0, what + ": the door is " + along + " from the gate's middle");
            assertEquals(g.floor() + 1, b.y(), what + ": the door stands on the gate's floor");
            ChunkWork.Block up = at.get(((long)b.x() << 40) ^ ((long)(b.y() + 1) << 20) ^ (b.z() & 0xFFFFF));
            assertTrue(up != null && up.material() == Material.DOOR_UPPER && up.facing() == b.facing(), what + ": the door's upper half");
            // Facing through the wall: across its line, not along it.
            int f = b.facing() & 3;
            double fx = f == 1 ? 1 : f == 3 ? -1 : 0;
            double fz = f == 2 ? 1 : f == 0 ? -1 : 0;
            assertTrue(Math.abs(fx * g.dx() + fz * g.dz()) < 0.75, what + ": the door faces along the wall");
            // The way through is open: walking from the door each way, only doors while in the gateway.
            for (int way = -1; way <= 1; way += 2) {
               for (int step = 1; step <= 6; step++) {
                  int x = b.x() + (int)fx * way * step;
                  int z = b.z() + (int)fz * way * step;
                  double a = (x + 0.5 - g.x()) * g.dx() + (z + 0.5 - g.z()) * g.dz();
                  double c = -(x + 0.5 - g.x()) * g.dz() + (z + 0.5 - g.z()) * g.dx();
                  if (Math.abs(a) > g.half() || Math.abs(c) > 4.0) {
                     break;
                  }

                  for (int y = b.y(); y <= b.y() + 1; y++) {
                     ChunkWork.Block in = at.get(((long)x << 40) ^ ((long)y << 20) ^ (z & 0xFFFFF));
                     assertTrue(in == null || in.material() == Material.DOOR_LOWER || in.material() == Material.DOOR_UPPER,
                        what + ": " + (in == null ? "" : in.material()) + " in the way through the door at " + x + " " + y + " " + z);
                  }
               }
            }
         }
      }

      assertTrue(leaves >= 8, what + ": " + leaves + " plank leaves");
      assertTrue(g.half() >= 3.0, what + ": the opening is " + 2 * g.half() + " wide");
      assertTrue(frame >= 2 * (g.height() + 1), what + ": " + frame + " logs round the gate");
      // A double door: two side by side along the wall, facing the same way, hinged on their outer sides.
      assertEquals(2, doors.size(), what + ": " + doors.size() + " doors");
      ChunkWork.Block d0 = doors.get(0);
      ChunkWork.Block d1 = doors.get(1);
      assertEquals(1, Math.abs(d0.x() - d1.x()) + Math.abs(d0.z() - d1.z()), what + ": the doors stand side by side");
      assertEquals(d0.facing() & 3, d1.facing() & 3, what + ": the doors face the same way");
      assertTrue((d0.facing() & Material.HINGE_RIGHT) != (d1.facing() & Material.HINGE_RIGHT), what + ": the doors are hinged on opposite sides");
   }

   @Test
   void stoneGatesAreShutWithADoor() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      assertShut(BuildPlan.of(plan("outer", square, new double[]{0, 80}), FLAT), "straight wall");
      // A wall at an angle to the world: its gate stays open (no leaf, no doors, no frame).
      List<double[]> diamond = List.of(new double[]{0, -100}, new double[]{100, 0}, new double[]{0, 100}, new double[]{-100, 0});
      BuildPlan slanting = BuildPlan.of(plan("outer", diamond, new double[]{50, 50}), FLAT);
      WallLayout.Gate g = slanting.walls.gates.get(0);
      for (ChunkWork.Block b : around(slanting, g.x(), g.z())) {
         double along = (b.x() + 0.5 - g.x()) * g.dx() + (b.z() + 0.5 - g.z()) * g.dz();
         double across = -(b.x() + 0.5 - g.x()) * g.dz() + (b.z() + 0.5 - g.z()) * g.dx();
         boolean gateway = Math.abs(along) <= g.half() && Math.abs(across) <= 4.0;
         assertTrue(b.material() != Material.GATE_LEAF && (b.material() != Material.DOOR_LOWER || !gateway) && b.material() != Material.GATE_FRAME,
            "a slanting gate is left open: " + b);
      }
   }

   @Test
   void palisadeGatesAreShutWithADoor() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{80, 0}, new double[]{80, 80}, new double[]{0, 80});
      assertShut(BuildPlan.of(plan("palisade", square, new double[]{40, 0}), FLAT), "palisade");
   }
}
