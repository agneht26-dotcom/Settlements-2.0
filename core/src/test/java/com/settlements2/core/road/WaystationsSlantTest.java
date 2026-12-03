/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.RealGround;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 37th list's 1i.2 (the user: "don't be afraid to set roadside sites' procedural houses diagonally, turned to the
 * road"): a roadside inn's hamlet beside a road running at 45 and at 30 degrees: each house's long side runs within
 * 20 degrees of the road (before: as far off as the road's slant), a door, its walls closed all round
 * but at the door, and nothing of it on the road.
 */
class WaystationsSlantTest {
   private static final RealGround GROUND = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 63;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   @Test
   void housesTurnToADiagonalRoad() {
      for (double degrees : new double[]{45.0, 30.0}) {
         this.check(degrees);
      }
   }

   private void check(double degrees) {
      double a = Math.toRadians(degrees);
      double dx = Math.cos(a);
      double dz = Math.sin(a);
      RoadLine road = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {2400.0 * dx, 2400.0 * dz}});
      List<Waystations.Site> sites = Waystations.of(List.of(road), RoadMergeTest.FLAT, box -> true);
      assertTrue(!sites.isEmpty(), "an inn beside the road at " + degrees + " degrees");
      double edge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
      for (Waystations.Site s : sites) {
         Waystations.Site flat = new Waystations.Site(s.x(), s.z(), s.ux(), s.uz(), s.vx(), s.vz(), s.seed(), s.back());
         double worst = 0.0;
         double worstBefore = 0.0;
         int houses = 0;
         for (CityPlan.Plot p : Waystations.plan(s).plots()) {
            if (!"house".equals(p.use())) {
               continue;
            }

            houses++;
            double off = off(p.footprint(), dx, dz);
            worst = Math.max(worst, off);
            for (double[] q : p.footprint()) {
               assertTrue(Math.abs(-(q[0]) * dz + q[1] * dx) >= edge - 1e-6, "a house corner off the road: " + q[0] + " " + q[1]);
            }
         }

         for (CityPlan.Plot p : Waystations.plan(flat).plots()) {
            if ("house".equals(p.use())) {
               worstBefore = Math.max(worstBefore, off(p.footprint(), dx, dz));
            }
         }

         System.out.println("WaystationsSlantTest: road at " + degrees + " degrees, " + houses + " houses: long side off the road by " + Math.round(worstBefore)
            + " degrees before, " + Math.round(worst) + " after");
         assertTrue(houses == 4, "four houses: " + houses);
         assertTrue(worst <= 20.0, "houses within 20 degrees of the road: " + worst);
         assertTrue(worstBefore > 20.0, "(they were not before: " + worstBefore + ")");
         this.built(s, dx, dz, edge);
      }
   }

   /** The angle (degrees, 0 to 90) between the footprint's longer side and the road's way. */
   private static double off(List<double[]> fp, double dx, double dz) {
      double best = 0.0;
      double[] way = null;
      for (int i = 0; i < fp.size(); i++) {
         double[] p = fp.get(i);
         double[] q = fp.get((i + 1) % fp.size());
         double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
         if (len > best + 1e-9) {
            best = len;
            way = new double[]{(q[0] - p[0]) / len, (q[1] - p[1]) / len};
         }
      }

      return Math.toDegrees(Math.acos(Math.min(1.0, Math.abs(way[0] * dx + way[1] * dz))));
   }

   private void built(Waystations.Site s, double dx, double dz, double edge) {
      BuildPlan build = BuildPlan.of(Waystations.plan(s), RoadMergeTest.FLAT);
      double[] box = s.box();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            blocks.addAll(build.chunk(cx, cz, GROUND).blocks);
         }
      }

      Map<Long, Map<Integer, ChunkWork.Block>> at = new HashMap<>();
      for (ChunkWork.Block b : blocks) {
         at.computeIfAbsent(key(b.x(), b.z()), k -> new HashMap<>()).put(b.y(), b);
         // (Nothing stands on the road.)
         double across = Math.abs(-(b.x() + 0.5) * dz + (b.z() + 0.5) * dx);
         assertTrue(across >= edge - 0.5 || b.y() <= 64, "a block on the road: " + b);
      }

      int closed = 0;
      for (CityPlan.Plot p : Waystations.plan(s).plots()) {
         if (!"house".equals(p.use())) {
            continue;
         }

         double minX = Double.MAX_VALUE;
         double minZ = Double.MAX_VALUE;
         double maxX = -Double.MAX_VALUE;
         double maxZ = -Double.MAX_VALUE;
         for (double[] q : p.footprint()) {
            minX = Math.min(minX, q[0]);
            minZ = Math.min(minZ, q[1]);
            maxX = Math.max(maxX, q[0]);
            maxZ = Math.max(maxZ, q[1]);
         }

         int x0 = (int)Math.floor(minX) - 3;
         int z0 = (int)Math.floor(minZ) - 3;
         int x1 = (int)Math.ceil(maxX) + 3;
         int z1 = (int)Math.ceil(maxZ) + 3;
         int floor = Integer.MAX_VALUE;
         Set<Long> floors = new HashSet<>();
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               for (ChunkWork.Block b : at.getOrDefault(key(x, z), Map.of()).values()) {
                  if (b.material() == com.settlements2.core.world.Material.HOUSE_FLOOR && inside(p.footprint(), x + 0.5, z + 0.5)) {
                     floor = Math.min(floor, b.y());
                     floors.add(key(x, z));
                  }
               }
            }
         }

         assertTrue(floor != Integer.MAX_VALUE, "a house with a floor at " + p.footprint().get(0)[0] + " " + p.footprint().get(0)[1]);
         // (Its door: the builder puts it on a face of the turned house that has a path to the lane; on a slanted footprint
         // that may be a face beside the lane's, as the lane-facing one is a corner.)
         double[] mid = {(minX + maxX) / 2.0, (minZ + maxZ) / 2.0};
         boolean door = false;
         Set<Long> doors = new HashSet<>();
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               ChunkWork.Block b = at.getOrDefault(key(x, z), Map.of()).get(floor + 1);
               if (b != null && b.material() == com.settlements2.core.world.Material.DOOR_LOWER) {
                  doors.add(key(x, z));
                  door = true;
               }
            }
         }

         assertTrue(door, "a door on the house at " + mid[0] + " " + mid[1] + " (doors " + doors.size() + ")");
         // (Walls closed: from outside, over columns with no wall block a player could not pass, doors shut, no floor is reached.)
         boolean[][] seen = new boolean[x1 - x0 + 1][z1 - z0 + 1];
         ArrayDeque<int[]> todo = new ArrayDeque<>();
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               if (x == x0 || x == x1 || z == z0 || z == z1) {
                  seen[x - x0][z - z0] = true;
                  todo.add(new int[]{x, z});
               }
            }
         }

         int leaked = 0;
         while (!todo.isEmpty()) {
            int[] c = todo.poll();
            leaked += floors.contains(key(c[0], c[1])) ? 1 : 0;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int x = c[0] + d[0];
               int z = c[1] + d[1];
               if (x < x0 || x > x1 || z < z0 || z > z1 || seen[x - x0][z - z0] || wall(at.getOrDefault(key(x, z), Map.of()), floor)) {
                  continue;
               }

               seen[x - x0][z - z0] = true;
               todo.add(new int[]{x, z});
            }
         }

         assertTrue(leaked == 0, "the house at " + mid[0] + " " + mid[1] + " has " + leaked + " floor columns open to the outside beside its door");
         closed++;
      }

      System.out.println("WaystationsSlantTest: " + closed + " houses built each with a door and closed walls");
   }

   /** Whether a column has a wall block a player could not walk through (a block at foot or head height above the floor). */
   private static boolean wall(Map<Integer, ChunkWork.Block> column, int floor) {
      for (int y = floor + 1; y <= floor + 2; y++) {
         ChunkWork.Block b = column.get(y);
         if (b != null) {
            String n = b.material().name();
            if (n.startsWith("HOUSE_") && b.material() != com.settlements2.core.world.Material.HOUSE_FLOOR || n.startsWith("WINDOW") || n.startsWith("DOOR_")
               || n.equals("PLASTER") || n.equals("PLINTH") || n.startsWith("SHUTTER")) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean inside(List<double[]> ring, double x, double z) {
      boolean in = false;
      for (int i = 0, j = ring.size() - 1; i < ring.size(); j = i++) {
         double[] p = ring.get(i);
         double[] q = ring.get(j);
         if ((p[1] > z) != (q[1] > z) && x < (q[0] - p[0]) * (z - p[1]) / (q[1] - p[1]) + p[0]) {
            in = !in;
         }
      }

      return in;
   }

   private static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }
}
