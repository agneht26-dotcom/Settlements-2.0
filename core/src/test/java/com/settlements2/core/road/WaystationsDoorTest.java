/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 37th list's 1i.2 follow-up (the user's answer of 2026-11-16, "Yes, doors to the lane"): the houses of a roadside inn's
 * hamlet have their doors on the side facing the lane: the door's outward way is within 45 degrees of the way from the house to
 * the lane's nearest point, for roads at every slant.
 */
class WaystationsDoorTest {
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
   void doorsFaceTheLane() {
      int houses = 0;
      int away = 0;
      for (double degrees : new double[]{0.0, 15.0, 30.0, 45.0, 60.0, 75.0, 90.0, 120.0, 135.0, 200.0, 300.0, -30.0}) {
         double a = Math.toRadians(degrees);
         RoadLine road = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {2400.0 * Math.cos(a), 2400.0 * Math.sin(a)}});
         List<Waystations.Site> sites = Waystations.of(List.of(road), RoadMergeTest.FLAT, box -> true);
         assertTrue(!sites.isEmpty(), "an inn beside the road at " + degrees + " degrees");
         for (Waystations.Site s : sites) {
            int[] r = this.check(s, degrees);
            houses += r[0];
            away += r[1];
         }
      }

      System.out.println("WaystationsDoorTest: " + houses + " houses, " + away + " with the door turned away from the lane");
      assertTrue(houses > 0, "houses");
      assertTrue(away == 0, away + " of " + houses + " houses with the door away from the lane");
   }

   /** {houses, those whose door looks more than 45 degrees off the lane}. */
   private int[] check(Waystations.Site s, double degrees) {
      CityPlan plan = Waystations.plan(s);
      List<double[]> lane = plan.streets().get(0);
      BuildPlan build = BuildPlan.of(plan, RoadMergeTest.FLAT);
      double[] box = s.box();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            blocks.addAll(build.chunk(cx, cz, GROUND).blocks);
         }
      }

      int houses = 0;
      int away = 0;
      for (CityPlan.Plot p : plan.plots()) {
         if (!"house".equals(p.use())) {
            continue;
         }

         houses++;
         double[] c = {0.0, 0.0};
         for (double[] q : p.footprint()) {
            c[0] += q[0] / p.footprint().size();
            c[1] += q[1] / p.footprint().size();
         }

         // (The lane's nearest point to the house's middle.)
         double[] a = lane.get(0);
         double[] b = lane.get(1);
         double len2 = Math.pow(b[0] - a[0], 2) + Math.pow(b[1] - a[1], 2);
         double t = Math.max(0.0, Math.min(1.0, ((c[0] - a[0]) * (b[0] - a[0]) + (c[1] - a[1]) * (b[1] - a[1])) / len2));
         double lx = a[0] + t * (b[0] - a[0]) - c[0];
         double lz = a[1] + t * (b[1] - a[1]) - c[1];
         double[] fb = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (double[] q : p.footprint()) {
            fb[0] = Math.min(fb[0], q[0]);
            fb[1] = Math.min(fb[1], q[1]);
            fb[2] = Math.max(fb[2], q[0]);
            fb[3] = Math.max(fb[3], q[1]);
         }

         // (Every outer door of the house: on its wall (within two blocks of its footprint's edge, not the rooms' inner doors), its back door too if it has one.)
         java.util.Set<String> seen = new java.util.HashSet<>();
         boolean toLane = false;
         StringBuilder all = new StringBuilder();
         int ground = Integer.MAX_VALUE;
         for (ChunkWork.Block k : blocks) {
            if (k.material() == Material.DOOR_LOWER && outer(k, p.footprint(), fb)) {
               ground = Math.min(ground, k.y());
            }
         }

         for (ChunkWork.Block k : blocks) {
            if (k.material() != Material.DOOR_LOWER || k.y() > ground + 2 || !outer(k, p.footprint(), fb) || !seen.add(k.x() + "," + k.z())) {
               continue;
            }

            int f = k.facing() & 3;
            double fx = f == 1 ? 1.0 : f == 3 ? -1.0 : 0.0;
            double fz = f == 2 ? 1.0 : f == 0 ? -1.0 : 0.0;
            double angle = Math.toDegrees(Math.acos((fx * lx + fz * lz) / Math.hypot(lx, lz)));
            toLane |= angle <= 45.0 + 1e-6;
            all.append(" [").append(k.x()).append(" ").append(k.y()).append(" ").append(k.z()).append(" face ").append(f).append(" off ").append(Math.round(angle)).append(']');
         }

         assertTrue(!seen.isEmpty(), "a door on the house at " + c[0] + " " + c[1]);
         if (!toLane) {
            away++;
            System.out.println("WaystationsDoorTest: road at " + degrees + ", house at " + Math.round(c[0]) + " " + Math.round(c[1]) + " (lane " + Math.round(lx) + " "
               + Math.round(lz) + " away): box " + fb[0] + " " + fb[1] + " " + fb[2] + " " + fb[3] + " outline " + p.outline().stream().map(java.util.Arrays::toString).toList() + " doors" + all);
         }
      }

      return new int[]{houses, away};
   }

   /** Whether a door block stands at a house's outer wall: near its footprint, and four blocks out the way it faces outside it (the wall may be cut back two rows for the door) (not a room's inner door). */
   private static boolean outer(ChunkWork.Block k, List<double[]> fp, double[] box) {
      if (k.x() + 0.5 < box[0] - 3.0 || k.x() + 0.5 > box[2] + 3.0 || k.z() + 0.5 < box[1] - 3.0 || k.z() + 0.5 > box[3] + 3.0) {
         return false;
      }

      int f = k.facing() & 3;
      double fx = f == 1 ? 1.0 : f == 3 ? -1.0 : 0.0;
      double fz = f == 2 ? 1.0 : f == 0 ? -1.0 : 0.0;
      return !com.settlements2.core.world.Shapes.inside(fp, k.x() + 0.5 + fx * 4.0, k.z() + 0.5 + fz * 4.0)
         && com.settlements2.core.world.Shapes.edge(k.x() + 0.5, k.z() + 0.5, fp) <= 3.2;
   }
}
