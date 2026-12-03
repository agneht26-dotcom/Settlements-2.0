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
 * User, 2026-10-13: "towers should be hollow and should have a platform inside at the adjacent wall level so from the
 * wall you can go inside, and a ladder onto the top of the tower"; "walls should have stairs from the ground level so
 * you can reach the top of the wall from inside" (every 48 blocks, as 1.0).
 */
class TowerTest {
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

   private static BuildPlan town(List<double[]> line, List<double[]> towers, double[] gate) {
      return town("town", line, towers, gate, List.of());
   }

   private static BuildPlan town(String tier, List<double[]> line, List<double[]> towers, double[] gate, List<CityPlan.Plot> plots) {
      CityPlan.Wall wall = new CityPlan.Wall("outer", line, new ArrayList<>(Collections.nCopies(line.size(), true)), towers, List.of(gate));
      CityPlan plan = new CityPlan("test", tier, 0, 0, 2.75, List.of(wall), List.of(), List.of(), List.of(), List.of(), List.of(), plots, List.of(),
         List.of(), List.of());
      return BuildPlan.of(plan, FLAT);
   }

   private static Map<Long, ChunkWork.Block> blocks(BuildPlan build) {
      int[] b = build.bounds();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, REAL).blocks) {
               at.put(key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      return at;
   }

   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   private static void assertHollow(BuildPlan build, String what) {
      Map<Long, ChunkWork.Block> at = blocks(build);
      int hollow = 0;
      int walkDoors = 0;
      int footDoors = 0;
      for (WallLayout.Tower t : build.walls.towers) {
         if (t.radius() < 2.5) {
            continue;
         }

         hollow++;
         int ladders = 0;
         int floors = 0;
         int openShell = 0;
         int doors = 0;
         int foot = 0;
         java.util.Set<Integer> slits = new java.util.HashSet<>();
         for (WallLayout.Piece p : build.walls.pieces) {
            slits.add(p.top() + 2);
         }

         int r = (int)Math.ceil(t.radius());
         for (int x = (int)Math.floor(t.x()) - r; x <= (int)Math.floor(t.x()) + r; x++) {
            for (int z = (int)Math.floor(t.z()) - r; z <= (int)Math.floor(t.z()) + r; z++) {
               double d = Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
               if (d > t.radius()) {
                  continue;
               }

               boolean in = d < t.radius() - 1.0;
               for (int y = 71; y < t.top(); y++) {
                  ChunkWork.Block k = at.get(key(x, y, z));
                  if (in) {
                     // (And the guard room's furniture on the ground floor: the user's tenth list, item 7.)
                     assertTrue(k == null || k.material() == Material.LADDER || k.material() == Material.WALKWAY
                        || TowerRoomTest.FURNITURE.contains(k.material()) || k.material() == Material.TABLE_TOP || k.material() == Material.STAIR_WOOD,
                        what + ": " + (k == null ? "" : k.material()) + " inside the tower at " + x + " " + y + " " + z);
                     ladders += k != null && k.material() == Material.LADDER ? 1 : 0;
                     floors += k != null && k.material() == Material.WALKWAY ? 1 : 0;
                  } else if (!slits.contains(y) || k != null) {
                     // (An arrow slit: an open block of shell at eye height above a walk's floor.)
                     openShell += k == null ? 1 : 0;
                     doors += k != null && k.material() == Material.DOOR_LOWER ? 1 : 0;
                     foot += k != null && k.material() == Material.DOOR_LOWER && y == 71 ? 1 : 0;
                     assertTrue(k == null || k.material() != Material.DOOR_UPPER || at.get(key(x, y - 1, z)).material() == Material.DOOR_LOWER,
                        what + ": half a door at " + x + " " + y + " " + z);
                  }
               }
            }
         }

         // One ladder from the ground to the top floor; a floor level with the walk; the shell whole but for its doors
         // (user, 2026-10-13: "the tower cylinder shape is broken at the wall platform level, so add the outer blocks
         // back, but maybe add a door"): one at the foot (none where the foot would open outside the town: user,
         // 2026-10-14), one from each walk (a second block of shell opened behind a door at most).
         assertEquals(t.top() - 71, ladders, what + ": the ladder of the tower at " + t.x() + " " + t.z());
         assertTrue(floors > 0, what + ": no floor at the walk in the tower at " + t.x() + " " + t.z());
         assertTrue(doors - foot >= 1 && foot <= 1, what + ": " + doors + " doors (" + foot + " at the foot) in the tower at " + t.x() + " " + t.z());
         assertTrue(openShell <= 2 * (doors - foot), what + ": " + openShell + " open shell blocks for " + doors + " doors in the tower at " + t.x() + " " + t.z());
         walkDoors += doors - foot;
         footDoors += foot;
      }

      assertTrue(hollow >= 4, what + ": " + hollow + " hollow towers");
      // Every tower door has blocks beside it, across its way, as high as it (user, 2026-10-14: one could step round
      // the door), and no two doors stand side by side at one height.
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      List<ChunkWork.Block> towerDoors = new ArrayList<>();
      for (ChunkWork.Block k : at.values()) {
         for (WallLayout.Tower t : build.walls.towers) {
            if (k.material() == Material.DOOR_LOWER && Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z()) <= t.radius() + 0.5 && !towerDoors.contains(k)) {
               towerDoors.add(k);
            }
         }
      }

      for (ChunkWork.Block k : towerDoors) {

         int f = k.facing() & 3;
         for (int side = -1; side <= 1; side += 2) {
            for (int up = 0; up <= 1; up++) {
               ChunkWork.Block b = at.get(key(k.x() + dirs[(f + 1) % 4][0] * side, k.y() + up, k.z() + dirs[(f + 1) % 4][1] * side));
               assertTrue(b != null, what + ": open beside the tower door at " + k.x() + " " + k.y() + " " + k.z());
            }
         }

         for (ChunkWork.Block o : towerDoors) {
            assertTrue(o == k || o.y() != k.y() || Math.max(Math.abs(o.x() - k.x()), Math.abs(o.z() - k.z())) > 2,
               what + ": two doors side by side at " + k.x() + " " + k.y() + " " + k.z());
         }
      }
      // (A corner tower has none: straight through its shell on the town's side is the other wall. TowerDoorTest
      // counts them in planned towns.)
      assertTrue(footDoors >= 2, what + ": " + footDoors + " doors at the foot of " + hollow + " towers");
      // Every tower has a door from its walk (at a corner the two walks meet at one door; the walk can be followed through).
      assertTrue(walkDoors >= hollow, what + ": " + walkDoors + " doors from the walks into " + hollow + " towers");
   }

   @Test
   void towersAreHollowWithAFloorAtTheWalkAndALadder() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      List<double[]> corners = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      assertHollow(town(square, corners, new double[]{0, 80}), "square");
      List<double[]> slant = List.of(new double[]{0, -100}, new double[]{90, -20}, new double[]{60, 110}, new double[]{-80, 40});
      assertHollow(town(slant, slant, new double[]{75, 45}), "slanting");
   }

   /**
    * Every flight is two wide and all stairs, a block up a step from the ground to the walk, each step straight on
    * from the one before in one of its lanes; its landing of full blocks lies level with the walk and against it
    * (user, 2026-10-13: "make the entire stair made of stairs till the very top, the top should be made of blocks, and
    * it should actually connect to the wall at the top").
    */
   private static int assertStairs(BuildPlan build, String what, Material stair) {
      Map<Long, ChunkWork.Block> at = blocks(build);
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallStairs.Flight f : build.walls.flights) {
         int rise = f.steps().size() / 2;
         int top = f.landing().get(0)[2];
         String where = what + ": the flight from " + f.steps().get(0)[0] + " " + f.steps().get(0)[1];
         assertEquals(71 + rise - 1, top, where + " ends level with the walk");
         for (int[] s : f.steps()) {
            ChunkWork.Block k = at.get(key(s[0], s[2], s[1]));
            assertTrue(k != null && k.shape() == Material.Shape.STAIRS && k.material() == stair && k.facing() == f.facing(),
               where + ": a stair at " + s[0] + " " + s[2] + " " + s[1] + ", found " + k);
            assertEquals(71 + s[4], s[2], where + ": a block up a step");
            assertTrue(at.get(key(s[0], s[2] + 1, s[1])) == null && at.get(key(s[0], s[2] + 2, s[1])) == null, where + ": headroom at " + s[0] + " " + s[1]);
         }

         // Step to step, and the last step to the landing: straight on in one lane at least.
         for (int k = 0; k < rise; k++) {
            boolean on = false;
            for (int[] a : f.steps()) {
               for (int[] b : k + 1 < rise ? f.steps() : f.landing()) {
                  on |= a[4] == k && (k + 1 == rise || b[4] == k + 1) && b[0] == a[0] + dirs[f.facing()][0] && b[1] == a[1] + dirs[f.facing()][1];
               }
            }

            assertTrue(on, where + ": step " + k + " leads straight on");
         }

         java.util.Set<Long> landing = new java.util.HashSet<>();
         for (int[] l : f.landing()) {
            landing.add(key(l[0], 0, l[1]));
         }

         boolean joined = false;
         for (int[] l : f.landing()) {
            ChunkWork.Block k = at.get(key(l[0], top, l[1]));
            assertTrue(k != null && k.shape() == Material.Shape.FULL, where + ": a full block on the landing at " + l[0] + " " + l[1]);
            assertEquals(top, l[2], where + ": the landing level with the walk");
            for (int[] d : dirs) {
               ChunkWork.Block w = at.get(key(l[0] + d[0], top, l[1] + d[1]));
               joined |= w != null && w.material() == Material.WALKWAY && !landing.contains(key(l[0] + d[0], 0, l[1] + d[1]))
                  && at.get(key(l[0] + d[0], top + 1, l[1] + d[1])) == null;
            }
         }

         assertTrue(joined, where + ": the landing lies against the walk");
      }

      return build.walls.flights.size();
   }

   @Test
   void stairsLeadUpOntoTheWalls() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      int straight = assertStairs(town(square, square, new double[]{0, 80}), "square", Material.STAIR);
      assertTrue(straight >= 6, "square: " + straight + " flights");
      List<double[]> slant = List.of(new double[]{0, -100}, new double[]{90, -20}, new double[]{60, 110}, new double[]{-80, 40});
      int slanting = assertStairs(town(slant, slant, new double[]{75, 45}), "slanting", Material.STAIR);
      assertTrue(slanting >= 4, "slanting: " + slanting + " flights");
      // Wood up to market towns (user, 2026-10-13: "stairs made of stonebricks, or wood depending on the settlement size").
      int wooden = assertStairs(town("market_town", slant, slant, new double[]{75, 45}, List.of()), "market town", Material.STAIR_WOOD);
      assertTrue(wooden >= 4, "market town: " + wooden + " flights");
   }

   /**
    * User, 2026-10-13: "there should be gap between the stairs going up to wall platform and structures so mobs can
    * easily path find onto the stairs": houses lining the inside of a wall are cut back (or left out) where a flight
    * stands, and nothing is built within two blocks of a flight or of the ground before its foot.
    */
   @Test
   void buildingsKeepClearOfTheStairs() {
      List<double[]> square = List.of(new double[]{0, 0}, new double[]{160, 0}, new double[]{160, 160}, new double[]{0, 160});
      List<CityPlan.Plot> plots = new ArrayList<>();
      for (int side = 0; side < 2; side++) {
         for (int x = 14; x + 10 <= 146; x += 11) {
            // A row of houses two blocks inside the north wall's face, another inside the south wall's.
            double z0 = side == 0 ? 3.5 : 146.5;
            List<double[]> house = List.of(new double[]{x, z0}, new double[]{x + 10, z0}, new double[]{x + 10, z0 + 10}, new double[]{x, z0 + 10});
            plots.add(new CityPlan.Plot("house", null, null, 1, "craftsmen", house, null, "street", house, List.of()));
         }
      }

      BuildPlan build = town("town", square, square, new double[]{0, 80}, plots);
      assertTrue(build.walls.flights.size() >= 6, build.walls.flights.size() + " flights");
      int cut = 0;
      int left = 0;
      for (int p = 0; p < plots.size(); p++) {
         List<double[]> now = build.plan.plots().get(p).footprint();
         cut += now != null && now != plots.get(p).footprint() ? 1 : 0;
         left += now == null ? 1 : 0;
      }

      assertTrue(cut + left > 0, "no house was in a flight's way: the test proves nothing");
      for (WallStairs.Flight f : build.walls.flights) {
         for (long k : f.zone()) {
            for (CityPlan.Plot plot : build.plan.plots()) {
               assertTrue(plot.footprint() == null || !Shapes.inside(plot.footprint(), (int)(k >> 32) + 0.5, (int)k + 0.5),
                  "a house stands within two blocks of the flight from " + f.steps().get(0)[0] + " " + f.steps().get(0)[1]);
            }
         }
      }

      // What is left of a house that was cut is still a house: six blocks across at least.
      for (CityPlan.Plot plot : build.plan.plots()) {
         assertTrue(plot.footprint() == null || WallStairs.width(plot.footprint()) >= 6.0, "a sliver of a house is left");
      }
   }
}
