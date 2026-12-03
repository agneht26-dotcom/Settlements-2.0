/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * The door path pass (the user's twenty-third list, 0t.43, 2026-10-16: "once a settlement is generated, an extra pass
 * joins every building's door to the existing paths with a dirt path at least 2 wide"; their answer of 2026-10-17: every
 * street door, the landmarks' side and back doors and the wall towers' ground doors, not our houses' back doors, which
 * open into their yards). Measured 2026-10-17: the street doors' paths reach the street's edge (Houses.path,
 * LandmarkModel.doorAndPath), and inside the walls the whole street is paved; outside them and in villages a street's
 * paved band (ChunkLayout.paving: 3.5 blocks either side of a street's line, 2 of a road's) can be narrower than the
 * street, so a path may stop on the grass verge; and the landmarks' side doors had no path at all. The pass carries a
 * street door's path on, straight and two wide, across the verge to the road's first paved block, and finds each other
 * door a path two wide to the nearest paved way (a search over two-by-two squares of the lot and the streets). From the
 * plan alone, so every chunk agrees; once per building (BuildPlan.doorPaths).
 */
final class DoorPaths {
   /** The farthest a street door's path is carried across a street's verge to its paved band (blocks). */
   static final int VERGE = 10;
   /** The farthest (in steps) a side door's path is searched for a paved way: its blocks stay within three chunks of its lot. */
   static final int REACH = 46;
   /** The farthest (in steps) a structure's door is joined to a street or lane (LIST-38 1j.16, structurePath): outside works stand farther. */
   static final int FAR = 64;
   /** A landmark's own blocks a path may go through (taken off it): hedges, plants, flower boxes. */
   static final Set<Material> SOFT = EnumSet.of(Material.BUSH, Material.GARDEN_LEAVES, Material.GARDEN_PLANT, Material.PLANTER, Material.BOX_FLOWER,
      Material.FLOWER_POT, Material.VINE);
   /** What stands on a path's columns and is taken off them (ChunkLayout.doorPaths): the soft blocks and yard fences. */
   static final Set<Material> CLEARED = EnumSet.of(Material.BUSH, Material.GARDEN_LEAVES, Material.GARDEN_PLANT, Material.PLANTER, Material.BOX_FLOWER,
      Material.FLOWER_POT, Material.VINE, Material.FIELD_FENCE);
   /** Blocks one walks through. */
   private static final Set<Material> OPEN = EnumSet.of(Material.AIR, Material.DOOR_LOWER, Material.DOOR_UPPER, Material.CARPET, Material.TORCH,
      Material.LANTERN_HANGING, Material.BANNER, Material.WALL_BANNER);
   /** The open lots a path may cross (no building on them): courtyards, gardens, yards, vacant lots, a village's green. */
   private static final Set<String> OPEN_LOTS = Set.of("courtyard", "garden", "yard", "vacant");
   /** The garden's roles a path keeps off: its pools, fountain, flower beds and graves. */
   private static final Set<Integer> GARDEN_OFF = Set.of(Garden.BED, Garden.BOX, Garden.TOPIARY, Garden.BASIN, Garden.RIM, Garden.SPOUT, Garden.GRAVE, Garden.GRAVE_SLAB);

   private DoorPaths() {
   }

   /** The plan's lines near a place, read for the streets' paving as the chunks read them (ChunkLayout.paving). */
   record Lines(List<List<double[]>> squares, List<List<double[]>> arteries, List<List<double[]>> castles, List<List<double[]>> forts,
      List<double[]> outerWall, List<List<double[]>> lanes, List<List<double[]>> roads, boolean village, boolean camp) {
      static Lines near(BuildPlan b, double[] box, double reach, List<double[]> outerWall, List<List<double[]>> castles) {
         boolean camp = !b.plan.wards().isEmpty() && Camps.loot(b.plan.tier()) >= 0;
         return new Lines(DoorPaths.near(b.plan.squares(), box, reach), DoorPaths.near(b.plan.streets(), box, reach), castles,
            ChunkLayout.forts(b.plan, camp), outerWall, DoorPaths.near(b.plan.lanes(), box, reach), DoorPaths.near(b.plan.roads(), box, reach),
            b.plan.wards().isEmpty(), camp);
      }

      /** Whether a street's block x, z is paved (not its grass verge). */
      boolean paved(int x, int z) {
         return ChunkLayout.paving(x + 0.5, z + 0.5, this.squares, this.arteries, this.castles, this.forts, this.outerWall, this.lanes, this.roads,
            this.village, this.camp) != Material.GRASS;
      }

      /** Whether block x, z is a street's, a lane's, a road's or a square's ground in the plan (a path to it is joined), paved or not. */
      boolean street(int x, int z) {
         double px = x + 0.5;
         double pz = z + 0.5;
         for (List<double[]> sq : this.squares) {
            if (Shapes.inside(sq, px, pz)) {
               return true;
            }
         }

         for (List<double[]> s : this.arteries) {
            if (Shapes.polyline(px, pz, s) <= 3.5) {
               return true;
            }
         }

         for (List<double[]> l : this.lanes) {
            if (Shapes.polyline(px, pz, l) <= 1.8) {
               return true;
            }
         }

         for (List<double[]> r : this.roads) {
            if (Shapes.polyline(px, pz, r) <= 2.0) {
               return true;
            }
         }

         return this.paved(x, z);
      }

      /** The material of a path joining the street at block x, z: that street's paving, a dirt path over grass (LIST-38 1j.16, "match the street it joins"). */
      Material joining(int x, int z) {
         Material m = ChunkLayout.paving(x + 0.5, z + 0.5, this.squares, this.arteries, this.castles, this.forts, this.outerWall, this.lanes, this.roads,
            this.village, this.camp);
         return m == Material.GRASS || m == null ? Material.DIRT_PATH : m;
      }
   }

   /** The ground a side door's path is searched over. */
   interface Ground {
      /** The height a path lies at on block x, z, or Houses.Around.BLOCKED where it may not go. */
      int height(int x, int z);

      /** Whether a path that reaches block x, z is joined to the ways (a paved street, a path laid already). */
      boolean joined(int x, int z);
   }

   /**
    * Building `p`'s door paths' blocks, {x, z, material's ordinal}, worked out once (BuildPlan.doorPaths): its street door's
    * path carried over the verge (see verge) and, for a landmark, paths from its other doors (see sideDoors).
    */
   static List<long[]> paths(BuildPlan b, int p, IntFunction<Houses.Around> terrain, List<double[]> outerWall, List<List<double[]>> castles,
      IntFunction<Garden> gardens) {
      return b.doorPaths.computeIfAbsent(p, k -> {
         CityPlan.Plot plot = b.plan.plots().get(p);
         int base = b.ground.terrace(p);
         if (plot.footprint() == null || b.moatPlots.contains(p) || b.onRamp(p) || base == Integer.MIN_VALUE) {
            return List.of();
         }

         Houses.Around around = terrain.apply(p);
         Lines lines = Lines.near(b, Shapes.box(plot.outline()), Houses.PATH + REACH + 4.0, outerWall, castles);
         List<long[]> out = new ArrayList<>(verge(start(b, p, plot, base, around, terrain, outerWall), around, lines));
         if (LandmarkBuilder.builds(plot)) {
            LandmarkLayout.Built built = LandmarkLayout.built(b, p, terrain);
            if (!built.blocks().isEmpty()) {
               Garden garden = Garden.wanted(plot, b.plan.tier()) ? gardens.apply(p) : null;
               out.addAll(sideDoors(b, built, p, around, lines, garden, out));
            }
         }

         return out.isEmpty() ? List.of() : out;
      });
   }

   /**
    * A street door's path carried on from where it meets the street (start: its two lines' first street blocks and the
    * way on), straight and two wide, to the first paved block within VERGE. None where the street is paved at its edge,
    * where another lot, water or a step of more than a block comes first, or where no paved road lies within VERGE (a
    * grass lane, a village green).
    */
   static List<long[]> verge(int[] start, Houses.Around around, Lines lines) {
      if (start == null) {
         return List.of();
      }

      List<long[]> out = new ArrayList<>();
      int prevA = around.height(start[0], start[1]);
      int prevB = around.height(start[2], start[3]);
      for (int k = 0; k < VERGE; k++) {
         int ax = start[0] + start[4] * k;
         int az = start[1] + start[5] * k;
         int bx = start[2] + start[4] * k;
         int bz = start[3] + start[5] * k;
         int ha = around.height(ax, az);
         int hb = around.height(bx, bz);
         // (The second line may still cross the building's own yard where the lot's edge runs aslant.)
         if (!around.street(ax, az) || ha == Houses.Around.BLOCKED || hb == Houses.Around.BLOCKED || Math.abs(ha - prevA) > 1 || Math.abs(hb - prevB) > 1) {
            return List.of();
         }

         if (lines.paved(ax, az) || lines.paved(bx, bz)) {
            return out;
         }

         prevA = ha;
         prevB = hb;
         out.add(new long[]{ax, az, Material.DIRT_PATH.ordinal()});
         out.add(new long[]{bx, bz, Material.DIRT_PATH.ordinal()});
      }

      return List.of();
   }

   /**
    * A landmark's other doors' paths (the user's answer of 2026-10-17: "landmark side doors"): every ground-floor door but
    * its street door that opens under the sky, a path two wide over its own lot (round its walls, its pools, beds and
    * graves; through hedges and plants, which come off it) and the streets to the nearest paved way, its street door's
    * approach or a path laid already.
    */
   private static List<long[]> sideDoors(BuildPlan b, LandmarkLayout.Built built, int p, Houses.Around around, Lines lines, Garden garden, List<long[]> laid) {
      // Its blocks by column: what stands at the door's height and the one above, and what roofs a column.
      int floor = built.base() + 1;
      Map<Long, Integer> solid = new HashMap<>();
      Map<Long, Integer> roof = new HashMap<>();
      List<int[]> doors = new ArrayList<>();
      for (ChunkWork.Block k : built.blocks()) {
         long c = col(k.x(), k.z());
         if (k.material() == Material.DOOR_LOWER && k.y() == floor) {
            doors.add(new int[]{k.x(), k.z()});
         }

         if (OPEN.contains(k.material())) {
            continue;
         }

         if ((k.y() == floor || k.y() == floor + 1) && !SOFT.contains(k.material())) {
            solid.merge(c, 1, Integer::sum);
         } else if (k.y() >= floor + 2) {
            roof.merge(c, 1, Integer::sum);
         }
      }

      // (Its street door too: ChatGPT's approach is paved only on the landmark's own footprint, a block or two of grass
      // and a stone of its churchyard wall can stand between it and the street.)
      Set<Long> joined = new HashSet<>();
      for (long[] k : laid) {
         joined.add(col((int)k[0], (int)k[1]));
      }

      Ground ground = new Ground() {
         @Override
         public int height(int x, int z) {
            int h = around.height(x, z);
            int o = around.lot(x, z);
            if (h == Houses.Around.BLOCKED && o >= 0 && open(b, o)) {
               h = b.ground.terrace(o);
            }

            if (h == Houses.Around.BLOCKED || solid.containsKey(col(x, z)) || garden != null && GARDEN_OFF.contains(garden.role(x, z))) {
               return Houses.Around.BLOCKED;
            }

            // (Not through the building: a roofed block is the eaves only beside the open sky, else its inside.)
            if (roof.containsKey(col(x, z))) {
               boolean eaves = false;
               for (int a = -1; a <= 1 && !eaves; a++) {
                  for (int c = -1; c <= 1 && !eaves; c++) {
                     eaves = !roof.containsKey(col(x + a, z + c));
                  }
               }

               if (!eaves) {
                  return Houses.Around.BLOCKED;
               }
            }

            return h;
         }

         @Override
         public boolean joined(int x, int z) {
            return joined.contains(col(x, z)) || around.street(x, z) && lines.paved(x, z);
         }
      };

      List<long[]> out = new ArrayList<>();
      int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      for (int[] d : doors) {
         for (int[] w : ways) {
            int sx = d[0] + w[0];
            int sz = d[1] + w[1];
            // (Outdoors: open before the door, the sky over one of the three blocks out (eaves overhang); its street
            // door's way in has its path.)
            boolean sky = !roof.containsKey(col(sx, sz)) || !roof.containsKey(col(sx + w[0], sz + w[1])) || !roof.containsKey(col(sx + 2 * w[0], sz + 2 * w[1]));
            if (solid.containsKey(col(sx, sz)) || !sky || joined.contains(col(sx, sz))) {
               continue;
            }

            List<long[]> path = join(sx, sz, ground);
            out.addAll(path);
            for (long[] k : path) {
               joined.add(col((int)k[0], (int)k[1]));
            }
         }
      }

      return out;
   }

   /**
    * A path two wide from the block before a door (sx, sz) to the nearest joined block, over the ground `g` allows, a block
    * up or down at a step: its blocks {x, z, DIRT_PATH}; none when nothing joined lies within REACH steps. Searched as
    * two-by-two squares (each named by its corner with the lowest x and z), so it is two wide all along; one wide only
    * where no square fits before the door.
    */
   static List<long[]> join(int sx, int sz, Ground g) {
      return join(sx, sz, g, REACH);
   }

   /** As join, over `reach` steps at most. */
   static List<long[]> join(int sx, int sz, Ground g, int reach) {
      for (int wide = 2; wide >= 1; wide--) {
         Map<Long, Long> from = new HashMap<>();
         ArrayDeque<long[]> queue = new ArrayDeque<>();
         for (int a = 0; a < wide; a++) {
            for (int c = 0; c < wide; c++) {
               int x = sx - a;
               int z = sz - c;
               if (fits(x, z, wide, g)) {
                  from.put(col(x, z), Long.MIN_VALUE);
                  queue.add(new long[]{x, z, 0});
               }
            }
         }

         while (!queue.isEmpty()) {
            long[] q = queue.poll();
            int x = (int)q[0];
            int z = (int)q[1];
            if (joins(x, z, wide, g)) {
               // Back along the squares to the door.
               List<long[]> out = new ArrayList<>();
               for (long k = col(x, z); k != Long.MIN_VALUE; k = from.get(k)) {
                  int kx = (int)(k >> 32);
                  int kz = (int)k;
                  for (int a = 0; a < wide; a++) {
                     for (int c = 0; c < wide; c++) {
                        if (!g.joined(kx + a, kz + c)) {
                           out.add(new long[]{kx + a, kz + c, Material.DIRT_PATH.ordinal()});
                        }
                     }
                  }
               }

               return out;
            }

            if (q[2] >= reach) {
               continue;
            }

            for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int nx = x + w[0];
               int nz = z + w[1];
               if (!from.containsKey(col(nx, nz)) && fits(nx, nz, wide, g) && step(x, z, nx, nz, wide, g)) {
                  from.put(col(nx, nz), col(x, z));
                  queue.add(new long[]{nx, nz, q[2] + 1});
               }
            }
         }
      }

      return List.of();
   }

   /** Whether the square at (x, z) may hold the path: all its blocks allowed, a block at most between them. */
   private static boolean fits(int x, int z, int wide, Ground g) {
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (int a = 0; a < wide; a++) {
         for (int c = 0; c < wide; c++) {
            int h = g.height(x + a, z + c);
            if (h == Houses.Around.BLOCKED) {
               return false;
            }

            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
         }
      }

      return hi - lo <= 1;
   }

   /** Whether the square from (x, z) to (nx, nz) steps a block at most. */
   private static boolean step(int x, int z, int nx, int nz, int wide, Ground g) {
      for (int a = 0; a < wide; a++) {
         for (int c = 0; c < wide; c++) {
            if (Math.abs(g.height(x + a, z + c) - g.height(nx + a, nz + c)) > 1) {
               return false;
            }
         }
      }

      return true;
   }

   /** Whether a block of the square at (x, z) is joined. */
   private static boolean joins(int x, int z, int wide, Ground g) {
      for (int a = 0; a < wide; a++) {
         for (int c = 0; c < wide; c++) {
            if (g.joined(x + a, z + c)) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Where building `p`'s street door path meets the street: its two lines' first street blocks {x1, z1, x2, z2} and the
    * way on {dx, dz}; null where it has none (no building, an angled landmark, a door with no path).
    */
   private static int[] start(BuildPlan b, int p, CityPlan.Plot plot, int base, Houses.Around around, IntFunction<Houses.Around> terrain,
      List<double[]> outerWall) {
      // ChatGPT's landmarks, and its trade buildings (the cooper) on house lots: their sites' approaches.
      if (LandmarkBuilder.builds(plot)) {
         // (A template lays its own path to the street, LandmarkLayout.emit: its approach is null.)
         LandmarkLayout.Built built = LandmarkLayout.built(b, p, terrain);
         if (!LandmarkLayout.missing(b, p, terrain) || !LandmarkLayout.FALLBACK.contains(plot.landmark())) {
            return built.approach();
         }
      } else if (TradeBuildings.placed(b, p, plot, base, around) != null) {
         return null; // (a trade's template lays its own path to the street: LandmarkLayout.emit)
      } else if (!Houses.builds(plot) || b.onRamp(p)) {
         return null;
      }

      // Our houses (and the landmarks built as houses where ChatGPT's builder found no room): the street door's path.
      int[] corner = new int[2];
      Houses.Door door = Houses.doorOf(plot, base, around, corner);
      if (door == null) {
         return null;
      }

      int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
      int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
      int x = corner[0] + door.i() - 1 + dx;
      int z = corner[1] + door.j() - 1 + dz;
      for (int s = 0; s < Houses.PATH; s++) {
         if (around.street(x + dx * s, z + dz * s)) {
            // (The second line on the door's side, or to its right where the path is one wide: two wide on the verge.)
            int side = door.side() != 0 ? door.side() : 1;
            return new int[]{x + dx * s, z + dz * s, x + dx * s + Math.abs(dz) * side, z + dz * s + Math.abs(dx) * side, dx, dz};
         }
      }

      return null;
   }

   /**
    * The block where structure `p`'s way in leaves its own ground, {x, z}: a template's `out`, a house's first street block
    * (or, where its door found no path, the block before the door); null for a lot with no structure (LIST-38 1j.16).
    */
   static int[] front(BuildPlan b, int p, IntFunction<Houses.Around> terrain) {
      CityPlan.Plot plot = b.plan.plots().get(p);
      int base = b.ground.terrace(p);
      if (plot.footprint() == null || b.moatPlots.contains(p) || b.onRamp(p) || base == Integer.MIN_VALUE) {
         return null;
      }

      Houses.Around around = terrain.apply(p);
      if (Prebuilt.has(plot.landmark())) {
         Prebuilt.Placed t = LandmarkLayout.placed(b, p, plot, terrain);
         return t == null ? null : new int[]{t.out()[0], t.out()[1]};
      }

      Prebuilt.Placed trade = TradeBuildings.placed(b, p, plot, base, around);
      if (trade != null) {
         return new int[]{trade.out()[0], trade.out()[1]};
      }

      if (!Houses.builds(plot)) {
         return null;
      }

      int[] corner = new int[2];
      Houses.Door door = Houses.doorOf(plot, base, around, corner);
      if (door == null) {
         door = b.doors.get(p);
         if (door == null) {
            return null;
         }

         double[] box = Shapes.box(plot.footprint());
         corner[0] = (int)Math.floor(box[0]);
         corner[1] = (int)Math.floor(box[1]);
      }

      int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
      int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
      int x = corner[0] + door.i() - 1 + dx;
      int z = corner[1] + door.j() - 1 + dz;
      if (door.width() > 0) {
         for (int s = 0; s < Houses.PATH; s++) {
            if (around.street(x + dx * s, z + dz * s)) {
               return new int[]{x + dx * s, z + dz * s};
            }
         }
      }

      return new int[]{x, z};
   }

   /** Whether lot `o` is an open lot a path may cross (OPEN_LOTS, no building, its ground levelled). */
   static boolean open(BuildPlan b, int o) {
      CityPlan.Plot plot = b.plan.plots().get(o);
      return plot.footprint() == null && OPEN_LOTS.contains(plot.use()) && b.ground.terrace(o) != Integer.MIN_VALUE && !b.moatPlots.contains(o);
   }

   /** The lines whose boxes come within `reach` of the box. */
   static List<List<double[]>> near(List<List<double[]>> lines, double[] box, double reach) {
      List<List<double[]>> out = new ArrayList<>();
      for (List<double[]> line : lines) {
         double[] e = Shapes.box(line);
         if (e[0] <= box[2] + reach && e[2] >= box[0] - reach && e[1] <= box[3] + reach && e[3] >= box[1] - reach) {
            out.add(line);
         }
      }

      return out;
   }

   /** A column's key. */
   static long col(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
