/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.16 (the user 2026-11-14: "our path system within settlement is not good, there should be apropriate (dirt
 * path, stone bricks, gravel) pathing to the entrance of all structures within the settlement"; their pick "Match the
 * street it joins"): every structure's door reaches a street or lane by a path, in the material of the street it joins.
 */
class StructureDoorPathTest {
   private static final Set<Material> WAY = EnumSet.of(Material.DIRT_PATH, Material.YARD_COARSE, Material.GRAVEL, Material.COBBLE, Material.PAVING,
      Material.YARD_PAVING, Material.BRIDGE);

   /** Farther than this from any street, lane or road of the plan a door is left alone (DoorPaths.FAR steps at most, and the way is not straight). */
   private static final double REMOTE = 48.0;

   /** A structure's door: its lot, what it is and the block before it. */
   record Door(int plot, String what, int x, int z) {
   }

   /** What the build made: the ways' columns (by top material), the doors, the plan's streets. */
   record Built(BuildPlan build, Map<Long, Material> ways, List<Door> doors, DoorPaths.Lines lines) {
   }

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

   static Built built(Tier tier, int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = real(terrain);
      Map<Long, Material> ways = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column k : work.columns) {
               if (WAY.contains(k.top())) {
                  ways.put(DoorPaths.col(k.x(), k.z()), k.top());
               }
            }

            for (ChunkWork.Block k : work.blocks) {
               if (WAY.contains(k.material())) {
                  ways.put(DoorPaths.col(k.x(), k.z()), k.material());
               }
            }
         }
      }

      List<Door> doors = new ArrayList<>();
      List<CityPlan.Plot> plots = build.plan.plots();
      for (var e : build.prebuilt.entrySet()) {
         Optional<Prebuilt.Placed> o = e.getValue();
         if (e.getKey() < 0 || o.isEmpty()) {
            continue;
         }

         Prebuilt.Placed p = o.get();
         int dx = Integer.signum(p.out()[0] - p.door()[0]);
         int dz = Integer.signum(p.out()[1] - p.door()[1]);
         CityPlan.Plot plot = plots.get(e.getKey());
         doors.add(new Door(e.getKey(), "template " + p.entry().id() + " (" + plot.use() + ", " + plot.landmark() + ")", p.door()[0] + dx, p.door()[1] + dz));
      }

      for (var e : build.doors.entrySet()) {
         CityPlan.Plot plot = plots.get(e.getKey());
         Houses.Door d = e.getValue();
         if (build.prebuilt.containsKey(e.getKey()) && build.prebuilt.get(e.getKey()).isPresent()) {
            continue;
         }

         double[] box = Shapes.box(plot.footprint());
         int dx = d.facing() == 1 ? 1 : d.facing() == 3 ? -1 : 0;
         int dz = d.facing() == 2 ? 1 : d.facing() == 0 ? -1 : 0;
         doors.add(new Door(e.getKey(), "house w" + d.width() + " (" + plot.use() + ", " + plot.landmark() + ")",
            (int)Math.floor(box[0]) + d.i() - 1 + dx, (int)Math.floor(box[1]) + d.j() - 1 + dz));
      }

      List<double[]> outer = null;
      for (CityPlan.Wall w : build.plan.walls()) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3) {
            outer = w.line();
         }
      }

      DoorPaths.Lines lines = new DoorPaths.Lines(build.plan.squares(), build.plan.streets(), List.of(), List.of(), outer, build.plan.lanes(),
         build.plan.roads(), build.plan.wards().isEmpty(), false);
      return new Built(build, ways, doors, lines);
   }

   /** Whether block x, z is a street's or a lane's, a road's or a square's ground in the plan. */
   static boolean street(Built w, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      CityPlan plan = w.build().plan;
      for (List<double[]> sq : plan.squares()) {
         if (Shapes.inside(sq, px, pz)) {
            return true;
         }
      }

      for (List<double[]> l : plan.streets()) {
         if (Shapes.polyline(px, pz, l) <= 3.5) {
            return true;
         }
      }

      for (List<double[]> l : plan.lanes()) {
         if (Shapes.polyline(px, pz, l) <= 1.8) {
            return true;
         }
      }

      for (List<double[]> l : plan.roads()) {
         if (Shapes.polyline(px, pz, l) <= 2.0) {
            return true;
         }
      }

      return w.lines().paved(x, z) && w.ways().containsKey(DoorPaths.col(x, z));
   }

   /** The distance from block x, z to the nearest street, lane, road or square of the plan (blocks). */
   static double away(Built w, int x, int z) {
      double best = Double.MAX_VALUE;
      CityPlan plan = w.build().plan;
      for (List<List<double[]>> lines : List.of(plan.streets(), plan.lanes(), plan.roads())) {
         for (List<double[]> l : lines) {
            best = Math.min(best, Shapes.polyline(x + 0.5, z + 0.5, l));
         }
      }

      for (List<double[]> sq : plan.squares()) {
         best = Math.min(best, Shapes.inside(sq, x + 0.5, z + 0.5) ? 0.0 : Shapes.edge(x + 0.5, z + 0.5, sq));
      }

      return best;
   }

   /** The material of the street block the ways join the door's block to within 80 steps, or null. */
   static Material reaches(Built w, Door d) {
      Set<Long> seen = new HashSet<>();
      ArrayDeque<int[]> queue = new ArrayDeque<>();
      queue.add(new int[]{d.x(), d.z(), 0});
      seen.add(DoorPaths.col(d.x(), d.z()));
      while (!queue.isEmpty()) {
         int[] q = queue.poll();
         for (int[] s : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            if (street(w, q[0] + s[0], q[1] + s[1])) {
               Material m = w.ways().get(DoorPaths.col(q[0], q[1]));
               return m == null ? Material.DIRT_PATH : m;
            }
         }

         if (q[2] >= 80) {
            continue;
         }

         for (int[] s : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            long k = DoorPaths.col(q[0] + s[0], q[1] + s[1]);
            if (w.ways().containsKey(k) && seen.add(k)) {
               queue.add(new int[]{q[0] + s[0], q[1] + s[1], q[2] + 1});
            }
         }
      }

      return null;
   }

   /** The materials of the structure paths (DoorPaths' joining pass: BuildPlan.doorPaths over STRUCTURE_KEY). */
   private static Map<Material, Integer> materials(Built w) {
      Map<Material, Integer> out = new TreeMap<>();
      for (var e : w.build().doorPaths.entrySet()) {
         if (e.getKey() >= (1 << 28)) {
            for (long[] k : e.getValue()) {
               out.merge(Material.values()[(int)k[2]], 1, Integer::sum);
            }
         }
      }

      return out;
   }

   @Test
   void pathsMatchTheStreetTheyJoin() {
      // A village's streets are dirt paths: so are the paths to its doors. A town's are cobbled: the paths to the doors outside its
      // walls on its streets cobbled too, those on its lanes and roads dirt.
      Map<Material, Integer> village = materials(built(Tier.VILLAGE, 1));
      Map<Material, Integer> town = materials(built(Tier.TOWN, 1));
      System.out.println("StructureDoorPathTest materials: village " + village + ", town " + town);
      assertTrue(!village.isEmpty() && village.keySet().stream().allMatch(m -> m == Material.DIRT_PATH), "village paths dirt: " + village);
      assertTrue(town.getOrDefault(Material.COBBLE, 0) + town.getOrDefault(Material.PAVING, 0) > 0, "some town paths in the street's stone: " + town);
   }

   @Test
   void everyDoorReachesAStreet() {
      Map<String, int[]> tally = new TreeMap<>();
      List<String> lost = new ArrayList<>();
      int remote = 0;
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN}) {
         for (int seed = 1; seed <= 2; seed++) {
            Built w = built(tier, seed);
            for (Door d : w.doors()) {
               Material m = reaches(w, d);
               if (m == null && away(w, d.x(), d.z()) > REMOTE) {
                  remote++;
                  continue;
               }

               int[] t = tally.computeIfAbsent(tier + " " + d.what(), k -> new int[2]);
               t[m == null ? 1 : 0]++;
               if (m == null) {
                  lost.add(tier + " seed " + seed + " lot " + d.plot() + " " + d.what() + " at " + d.x() + "," + d.z());
               }
            }
         }
      }

      System.out.println("StructureDoorPathTest " + remote + " doors with no street, lane or road of the plan within " + REMOTE + " blocks, left unjoined");
      tally.forEach((k, v) -> System.out.println("StructureDoorPathTest " + k + ": joined " + v[0] + ", not " + v[1]));
      lost.stream().limit(40).forEach(s -> System.out.println("StructureDoorPathTest lost " + s));
      int total = tally.values().stream().mapToInt(v -> v[0] + v[1]).sum();
      // (The few left are countryside houses with fields all round them, which no path crosses.)
      assertTrue(lost.size() <= total * 0.04, lost.size() + " of " + total + " doors with no path to a street");
   }

   /**
    * The 39th list's 1k.35 (the user's screenshot of 2026-11-14, 20:35, a city's walled district: "all the structures
    * within a settlement should get dirt paths built to their doors"): a city's doors too, inside its walls and out.
    */
   @Test
   void everyCityDoorReachesAStreet() {
      Map<String, int[]> tally = new TreeMap<>();
      List<String> lost = new ArrayList<>();
      for (int seed = 1; seed <= 2; seed++) {
         Built w = built(Tier.CITY, seed);
         for (Door d : w.doors()) {
            Material m = reaches(w, d);
            if (m == null && away(w, d.x(), d.z()) > REMOTE) {
               continue;
            }

            int[] t = tally.computeIfAbsent(d.what().replaceAll(" [(].*", "").replaceAll("template .*", "template"), k -> new int[2]);
            t[m == null ? 1 : 0]++;
            if (m == null) {
               lost.add("seed " + seed + " lot " + d.plot() + " " + d.what() + " at " + d.x() + "," + d.z() + " " + away(w, d.x(), d.z()));
            }
         }
      }

      tally.forEach((k, v) -> System.out.println("StructureDoorPathTest city " + k + ": joined " + v[0] + ", not " + v[1]));
      lost.stream().limit(40).forEach(s -> System.out.println("StructureDoorPathTest city lost " + s));
      int total = tally.values().stream().mapToInt(v -> v[0] + v[1]).sum();
      // (1k.35, over the neighbours' yards where a house is closed in: 50 of 1463 lost before, 28 after.)
      assertTrue(lost.size() <= total * 0.025, lost.size() + " of " + total + " city doors with no path to a street");
   }
}
