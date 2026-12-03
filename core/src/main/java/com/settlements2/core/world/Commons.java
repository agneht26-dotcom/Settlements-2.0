/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Common ground (the user's picks of 2026-10-18, docs/MANSIONS-CASTLES.md §6): a village's green dressed (OC-1: its well
 * built, a maypole, a pond for the stock, the stocks, an old tree with a bench round it), sheep and cows grazing on it and
 * on the village's open commons with a tree or two (OC-2, OC-3), a pinfold at the green's edge (OC-3), a market cross on
 * the green or a town's market square (OC-4). Worked out from the plan alone, so every chunk agrees; `ChunkLayout.commons`
 * lays the blocks of each piece that fall in its chunk.
 */
final class Commons {
   static final int WELL = 0;
   static final int MAYPOLE = 1;
   static final int POND = 2;
   static final int STOCKS = 3;
   static final int OLD_TREE = 4;
   static final int CROSS = 5;
   static final int PINFOLD = 6;
   static final int SHEEP = 7;
   static final int COW = 8;
   static final int COMMON_TREE = 9;
   static final int FLOWERS = 10;
   static final int BENCH = 11;
   static final int NOTICE = 12;
   static final int CHICKEN = 13;
   /** The green's fountain in its middle, a big village's (nine across) and a small one's (five): 0w.29, VG-1, VG-2. */
   static final int FOUNTAIN = 14;
   static final int FOUNTAIN_SMALL = 15;
   /** A smaller hand-built tree, a lantern on a post, a patch of long grass, one block of a worn path (2026-11-16, the Gemini green). */
   static final int SMALL_TREE = 16;
   static final int LAMP = 17;
   static final int GRASS = 18;
   static final int PATH = 19;
   /**
    * Each kind's half size (blocks from its middle to its edge), and the gap kept round every piece. The old tree's is its
    * bench ring and roots (a 15 wide template, tools/claude/green_trees.py), the pond's its 11 wide template.
    */
   static final int[] HALF = {1, 1, 4, 1, 4, 2, 2, 0, 0, 2, 1, 1, 1, 0, 4, 2, 3, 0, 1, 0};
   /** How far a piece's blocks reach from its middle (a tree's crown is wider than its seats): the chunks that lay it. */
   static final int[] REACH = {1, 1, 6, 1, 8, 2, 2, 0, 0, 2, 1, 1, 1, 0, 4, 2, 5, 0, 1, 0};
   /** A green's pieces keep this far (blocks) from its edge, where the houses' doors and the lanes come in. */
   static final double EDGE_KEEP = 1.5;
   /** The old tree's and the small tree's middle keep this far from the edge, for their crowns (blocks). */
   static final double OLD_TREE_EDGE = 6.0;
   static final double SMALL_TREE_EDGE = 4.0;
   /** From this many houses a village's green has the big fountain (as VillagePlanner.WORKS_TWICE: a big village). */
   static final int BIG_VILLAGE = 20;
   static final int GAP = 1;
   /**
    * The green's pieces after its well, in the order they are given room (the user's answer of 2026-10-18, "bigger,
    * better pieces", "more life round it": flower beds, benches along the edge, a notice board, chickens).
    */
   private static final int[] GREEN_MAIN = {OLD_TREE, WELL, POND, MAYPOLE};
   private static final int[] GREEN_MORE = {NOTICE, STOCKS};
   private static final int[] GREEN_LAST = {SMALL_TREE, SMALL_TREE, FLOWERS, FLOWERS, FLOWERS, GRASS, GRASS, GRASS, GRASS, BENCH, BENCH, BENCH, PINFOLD};
   /** The lanterns on posts along a green's paths, and how far apart they stand (blocks). */
   static final int GREEN_LAMPS = 4;
   static final int LAMP_APART = 8;
   /** Chickens on a green, beside its sheep. */
   static final int GREEN_CHICKENS = 3;
   /** A crossing's small square: a market cross beside its well, if there is room. */
   private static final int[] SQUARE = {CROSS};
   /** Sheep on a green, and on each open common (a cow on every other one). */
   static final int GREEN_SHEEP = 3;
   static final int COMMON_SHEEP = 2;

   /** A piece: its kind, its middle block, its way (stocks along x 0 or z 1; a pinfold's gate 0 north to 3 west). */
   record Piece(int kind, int x, int z, int facing) {
   }

   private Commons() {
   }

   static List<Piece> of(CityPlan plan, List<SignPosts.Post> signs) {
      List<Piece> got = new ArrayList<>();
      boolean village = plan.wards().isEmpty();
      int houses = 0;
      for (CityPlan.Plot plot : plan.plots()) {
         houses += "house".equals(plot.use()) && plot.footprint() != null ? 1 : 0;
      }

      for (CityPlan.Plot plot : plan.plots()) {
         if ("village_green".equals(plot.landmark()) || "square".equals(plot.landmark())) {
            green(plot.outline(), "village_green".equals(plot.landmark()), houses >= BIG_VILLAGE, signs, got, plan);
         }
      }

      // The village's open commons (OC-2: lots the planner left open): a tree, sheep or a cow.
      if (village) {
         for (CityPlan.Plot plot : plan.plots()) {
            if (!"vacant".equals(plot.use())) {
               continue;
            }

            double[] c = Shapes.centre(plot.outline());
            int cx = (int)Math.floor(c[0]);
            int cz = (int)Math.floor(c[1]);
            int turn = Math.floorMod(cx * 73 + cz * 151, 12);
            List<Piece> here = new ArrayList<>();
            place(plot.outline(), COMMON_TREE, cx, cz, turn, 0, signs, got, here);
            boolean cow = Math.floorMod(cx * 31 + cz * 17, 2) == 0;
            for (int k = 0; k < (cow ? 1 : COMMON_SHEEP); k++) {
               place(plot.outline(), cow ? COW : SHEEP, cx, cz, turn + 4 * k + 2, 0, signs, got, here);
            }

            got.addAll(here);
         }
      } else {
         // A town's market cross (OC-4): in the middle of its biggest square, if there is room.
         List<double[]> best = null;
         double area = 0.0;
         for (List<double[]> sq : plan.squares()) {
            double a = area(sq);
            if (a > area) {
               area = a;
               best = sq;
            }
         }

         if (best != null) {
            double[] c = Shapes.centre(best);
            List<Piece> here = new ArrayList<>();
            if (fits(best, CROSS, (int)Math.floor(c[0]), (int)Math.floor(c[1]), signs, got)) {
               here.add(new Piece(CROSS, (int)Math.floor(c[0]), (int)Math.floor(c[1]), 0));
            }

            got.addAll(here);
         }

         // (Its other squares, the crossings' open paving, a small fountain in the middle and benches round it: the 39th list's
         // 1k.38, the user, 2026-11-14: "another empty area, if this is supposed to be a town sqaure, add a foundain and some
         // benches". Not one with a lot on it (a market's stalls, a landmark), nor one too small for the fountain.)
         for (List<double[]> sq : plan.squares()) {
            if (sq == best || sq.size() < 3 || area(sq) < SQUARE_FOUNTAIN_AREA || holdsLot(plan, sq)) {
               continue;
            }

            double[] c = Shapes.centre(sq);
            int cx = (int)Math.floor(c[0]);
            int cz = (int)Math.floor(c[1]);
            List<Piece> here = new ArrayList<>();
            if (fits(sq, FOUNTAIN_SMALL, cx, cz, signs, got)) {
               here.add(new Piece(FOUNTAIN_SMALL, cx, cz, 0));
               int turn = Math.floorMod(cx * 73 + cz * 151, 12);
               for (int k = 0; k < SQUARE_BENCHES; k++) {
                  place(sq, BENCH, cx, cz, turn + 3 * k, 0, signs, got, here);
               }
            }

            got.addAll(here);
         }
      }

      // (No well within WELL_APART of another: LIST-38 1j.18, the user 2026-11-14: "wells too close to eachother, i have already
      // told u many times, that shouldnt happen." A green's well beside a village's own well lot stood ten blocks off it; the
      // lots' wells are placed first and kept, the green's goes.)
      List<double[]> wells = new ArrayList<>();
      for (CityPlan.Plot plot : plan.plots()) {
         if ("well".equals(plot.landmark()) && plot.outline() != null && plot.outline().size() >= 3) {
            wells.add(Shapes.centre(plot.outline()));
         }
      }

      List<Piece> kept = new ArrayList<>();
      for (Piece pc : got) {
         if (pc.kind() == WELL) {
            boolean close = false;
            for (double[] w : wells) {
               close |= Fast.hypot(w[0] - pc.x(), w[1] - pc.z()) < WELL_APART;
            }

            if (close) {
               continue;
            }

            wells.add(new double[]{pc.x(), pc.z()});
         }

         kept.add(pc);
      }

      return kept;
   }

   /** A town's square at least this big (blocks) gets a fountain and benches (1k.38), and so many benches. */
   static final double SQUARE_FOUNTAIN_AREA = 120.0;
   static final int SQUARE_BENCHES = 4;

   /** Whether a lot (a market's, a landmark's, a house's) has its middle on this square. */
   private static boolean holdsLot(CityPlan plan, List<double[]> sq) {
      for (CityPlan.Plot p : plan.plots()) {
         if (p.outline() != null && p.outline().size() >= 3) {
            double[] m = Shapes.centre(p.outline());
            if (Shapes.inside(sq, m[0], m[1])) {
               return true;
            }
         }
      }

      return false;
   }

   /** The least distance (blocks) between two wells: the works' spacing (VillagePlanner.WORKS_APART), the planners' own rule for them. */
   public static final double WELL_APART = com.settlements2.core.city.village.VillagePlanner.WORKS_APART;

   /**
    * A green's or a crossing square's pieces. A village's green (the user's Gemini pictures of 2026-11-16): the old tree
    * where a crown fits nearest the middle with its seats round it, the well, the pond, the maypole, then the worn paths
    * people made between the lanes and those four (desire lines), then the rest round them clear of the paths: the notice
    * board, the stocks, small trees, flower beds, patches of long grass, benches, lanterns on posts along the paths, sheep
    * and hens. A crossing's small square: its well in the middle and a market column.
    */
   private static void green(List<double[]> outline, boolean green, boolean big, List<SignPosts.Post> signs, List<Piece> got, CityPlan plan) {
      double[] c = Shapes.centre(outline);
      int cx = (int)Math.floor(c[0]);
      int cz = (int)Math.floor(c[1]);
      int turn = Math.floorMod(cx * 73 + cz * 151, 12);
      List<Piece> here = new ArrayList<>();
      if (!green) {
         if (fits(outline, WELL, cx, cz, signs, here)) {
            here.add(new Piece(WELL, cx, cz, 0));
         }

         for (int kind : SQUARE) {
            place(outline, kind, cx, cz, turn, 0, signs, got, here, false);
         }

         got.addAll(here);
         return;
      }

      List<double[]> lotWells = new ArrayList<>();
      for (CityPlan.Plot plot : plan.plots()) {
         if ("well".equals(plot.landmark()) && plot.outline() != null && plot.outline().size() >= 3) {
            lotWells.add(Shapes.centre(plot.outline()));
         }
      }

      Set<Long> path = new HashSet<>();
      int k = 0;
      for (int kind : GREEN_MAIN) {
         int had = here.size();
         place(outline, kind, cx, cz, turn + 3 * k++, 0, signs, got, here, true, path);
         if (kind == OLD_TREE && here.size() == had) {
            // (No room for a big crown: a smaller tree in its place.)
            place(outline, SMALL_TREE, cx, cz, turn, 0, signs, got, here, true, path);
         }

         if (kind == WELL && here.size() > had) {
            // (No well within WELL_APART of another: LIST-38 1j.18.)
            Piece w = here.get(here.size() - 1);
            for (double[] o : lotWells) {
               if (Fast.hypot(o[0] - w.x(), o[1] - w.z()) < WELL_APART) {
                  here.remove(here.size() - 1);
                  break;
               }
            }
         }
      }

      // The worn paths, then what is laid out round them.
      List<Piece> goals = new ArrayList<>();
      Piece pond = null;
      for (Piece pc : here) {
         if (pc.kind() == OLD_TREE || pc.kind() == SMALL_TREE || pc.kind() == WELL || pc.kind() == MAYPOLE || pc.kind() == POND) {
            goals.add(pc);
            pond = pc.kind() == POND ? pc : pond;
         }
      }

      path.addAll(paths(plan, outline, c, goals, pond, cx * 31 + cz * 17));
      for (int kind : GREEN_MORE) {
         place(outline, kind, cx, cz, turn + 3 * k++, 0, signs, got, here, true, path);
      }

      for (int kind : GREEN_LAST) {
         place(outline, kind, cx, cz, turn + 3 * k++, 0, signs, got, here, true, path);
      }

      lamps(outline, signs, got, here, path);
      for (int i = 0; i < GREEN_SHEEP; i++) {
         place(outline, SHEEP, cx, cz, turn + 3 * i + 1, 0, signs, got, here, true, path);
      }

      for (int i = 0; i < GREEN_CHICKENS; i++) {
         place(outline, CHICKEN, cx, cz, turn + 4 * i + 2, 0, signs, got, here, true, path);
      }

      // The path's blocks last: one piece each (its facing: 0 dirt path, 1 coarse dirt, 2 gravel).
      for (long cl : path) {
         int x = (int)(cl >> 32);
         int z = (int)cl;
         int roll = hash(x, z, 5) % 100;
         boolean nearPond = false;
         for (Piece pc : here) {
            nearPond |= pc.kind() == POND && Fast.hypot(pc.x() - x, pc.z() - z) < 9.0;
         }

         // (Dirt path, with a few coarse dirt and gravel blocks, and stepping stones of cobble near the pond.)
         here.add(new Piece(PATH, x, z, nearPond && roll < 22 ? 3 : roll < 88 ? 0 : roll < 94 ? 1 : 2));
      }

      got.addAll(here);
   }

   /** A pseudo-random number from a block and a seed, 0 or more. */
   static int hash(int x, int z, int seed) {
      int h = x * 374761393 + z * 668265263 + seed * 1274126177;
      h = (h ^ (h >>> 13)) * 1274126177;
      return (h ^ (h >>> 16)) & 0x7fffffff;
   }

   static long cell(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }

   /**
    * Lanterns on posts (a post, a lantern on it) along the green's paths, up to GREEN_LAMPS of them LAMP_APART or more
    * apart, each on a free block beside a path.
    */
   private static void lamps(List<double[]> outline, List<SignPosts.Post> signs, List<Piece> got, List<Piece> here, Set<Long> path) {
      List<Long> cells = new ArrayList<>(path);
      cells.sort(Long::compare);
      List<int[]> put = new ArrayList<>();
      List<Piece> all = new ArrayList<>(got);
      all.addAll(here);
      int start = cells.isEmpty() ? 0 : Math.floorMod(cells.size() * 7 + 3, cells.size());
      for (int i = 0; i < cells.size() && put.size() < GREEN_LAMPS; i++) {
         long cl = cells.get((start + i * 5) % cells.size());
         int x = (int)(cl >> 32);
         int z = (int)cl;
         boolean apart = true;
         for (int[] q : put) {
            apart &= Fast.hypot(q[0] - x, q[1] - z) >= LAMP_APART;
         }

         if (!apart) {
            continue;
         }

         int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
         for (int d = 0; d < 4; d++) {
            int lx = x + ways[d][0];
            int lz = z + ways[d][1];
            if (!path.contains(cell(lx, lz)) && fits(outline, LAMP, lx, lz, signs, all, true, path)) {
               Piece lamp = new Piece(LAMP, lx, lz, 0);
               here.add(lamp);
               all.add(lamp);
               put.add(new int[]{x, z});
               break;
            }
         }
      }
   }

   /**
    * The worn paths (desire lines, the user's Gemini pictures): from each place a lane (or a house's front door) meets the
    * green to the nearest of its goals, and the goals joined to each other, each way found over the cells with a little
    * noise in what each step costs and the cells already worn cheap, so the routes wander and run together as real ones
    * do. Each route cell is worn a block or two wide with ragged edges. The cells (as `cell`).
    */
   static Set<Long> paths(CityPlan plan, List<double[]> outline, double[] c, List<Piece> goals, Piece pond, int seed) {
      Set<Long> worn = new HashSet<>();
      if (goals.isEmpty()) {
         return worn;
      }

      List<double[]> in = entries(plan, outline, c);
      Set<Long> core = new HashSet<>();
      // The goals' own joins first (a minimum spanning tree), so the entries run into them.
      List<Piece> left = new ArrayList<>(goals);
      List<Piece> joined = new ArrayList<>();
      joined.add(left.remove(0));
      while (!left.isEmpty()) {
         Piece bestA = null;
         Piece bestB = null;
         double d = Double.MAX_VALUE;
         for (Piece a : joined) {
            for (Piece b : left) {
               double e = Fast.hypot(a.x() - b.x(), a.z() - b.z());
               if (e < d) {
                  d = e;
                  bestA = a;
                  bestB = b;
               }
            }
         }

         route(outline, pond, new double[]{bestA.x(), bestA.z()}, bestB, core, seed);
         joined.add(bestB);
         left.remove(bestB);
      }

      for (double[] e : in) {
         Piece to = null;
         double d = Double.MAX_VALUE;
         for (Piece g : goals) {
            double dd = Fast.hypot(g.x() - e[0], g.z() - e[1]);
            if (dd < d) {
               d = dd;
               to = g;
            }
         }

         route(outline, pond, e, to, core, seed);
      }

      // Worn two wide (three where two meet): each route cell with its east, south and south-east neighbours, the edge
      // a little ragged; then no cell alone.
      for (long cl : core) {
         int x = (int)(cl >> 32);
         int z = (int)cl;
         wear(outline, pond, worn, x, z);
         if (hash(x + 1, z, seed) % 100 < 88) {
            wear(outline, pond, worn, x + 1, z);
         }

         if (hash(x, z + 1, seed + 1) % 100 < 88) {
            wear(outline, pond, worn, x, z + 1);
         }

         if (hash(x + 1, z + 1, seed + 2) % 100 < 70) {
            wear(outline, pond, worn, x + 1, z + 1);
         }
      }

      worn.removeIf(cl -> {
         int x = (int)(cl >> 32);
         int z = (int)cl.longValue();
         return !worn.contains(cell(x + 1, z)) && !worn.contains(cell(x - 1, z)) && !worn.contains(cell(x, z + 1)) && !worn.contains(cell(x, z - 1));
      });
      return worn;
   }

   private static void wear(List<double[]> outline, Piece pond, Set<Long> worn, int x, int z) {
      if (open(outline, pond, x, z)) {
         worn.add(cell(x, z));
      }
   }

   /** Whether a block is open ground for a path: on the green, off its edge and off the pond's box. */
   private static boolean open(List<double[]> outline, Piece pond, int x, int z) {
      if (pond != null && Math.abs(pond.x() - x) <= HALF[POND] && Math.abs(pond.z() - z) <= HALF[POND]) {
         return false;
      }

      return Shapes.inside(outline, x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, outline) >= 0.8;
   }

   /** Where the lanes (and the front doors of the houses on its edge) come onto a green: a point each, a little inside it. */
   static List<double[]> entries(CityPlan plan, List<double[]> outline, double[] c) {
      List<double[]> found = new ArrayList<>();
      List<List<double[]>> ways = new ArrayList<>(plan.lanes());
      ways.addAll(plan.streets());
      for (List<double[]> way : ways) {
         boolean near = false;
         for (int i = 0; i + 1 < way.size(); i++) {
            double[] a = way.get(i);
            double[] b = way.get(i + 1);
            int steps = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
            for (int s = 0; s <= steps; s++) {
               double px = a[0] + (b[0] - a[0]) * s / steps;
               double pz = a[1] + (b[1] - a[1]) * s / steps;
               boolean here = Shapes.inside(outline, px, pz) || Shapes.edge(px, pz, outline) < 2.0;
               if (here && !near) {
                  addEntry(found, outline, c, px, pz);
               }

               near = here;
            }
         }
      }

      // (A house's front door on the green's edge: a way in from it.)
      for (CityPlan.Plot plot : plan.plots()) {
         if (plot.footprint() == null || plot.front() == null || plot.front().isEmpty() || !"house".equals(plot.use())) {
            continue;
         }

         double fx = 0.0;
         double fz = 0.0;
         for (double[] p : plot.front()) {
            fx += p[0] / plot.front().size();
            fz += p[1] / plot.front().size();
         }

         if (Shapes.edge(fx, fz, outline) < 3.0) {
            addEntry(found, outline, c, fx, fz);
         }
      }

      return found.size() > 9 ? found.subList(0, 9) : found;
   }

   private static void addEntry(List<double[]> found, List<double[]> outline, double[] c, double px, double pz) {
      double x = px;
      double z = pz;
      for (int i = 0; i < 12 && (!Shapes.inside(outline, x, z) || Shapes.edge(x, z, outline) < 1.5); i++) {
         double d = Fast.hypot(c[0] - x, c[1] - z);
         if (d < 0.5) {
            break;
         }

         x += (c[0] - x) / d * 0.5;
         z += (c[1] - z) / d * 0.5;
      }

      if (!Shapes.inside(outline, x, z)) {
         return;
      }

      for (double[] f : found) {
         if (Fast.hypot(f[0] - x, f[1] - z) < 5.0) {
            return;
         }
      }

      found.add(new double[]{x, z});
   }

   /**
    * One route from a point to a goal piece over the open blocks (A*, eight ways), its cells added to `core`: a step costs
    * one with up to a half more from a hash of its block, a third of that on a cell already worn.
    */
   private static void route(List<double[]> outline, Piece pond, double[] from, Piece to, Set<Long> core, int seed) {
      int sx = (int)Math.floor(from[0]);
      int sz = (int)Math.floor(from[1]);
      if (!open(outline, pond, sx, sz)) {
         return;
      }

      int reach = HALF[to.kind()] + 1;
      Map<Long, Double> cost = new HashMap<>();
      Map<Long, Long> parent = new HashMap<>();
      PriorityQueue<double[]> queue = new PriorityQueue<>((p, q) -> Double.compare(p[0], q[0]));
      cost.put(cell(sx, sz), 0.0);
      queue.add(new double[]{0.0, sx, sz});
      long end = Long.MIN_VALUE;
      int expanded = 0;
      while (!queue.isEmpty() && expanded++ < 20000) {
         double[] top = queue.poll();
         int x = (int)top[1];
         int z = (int)top[2];
         double g = cost.get(cell(x, z));
         if (Math.abs(x - to.x()) <= reach && Math.abs(z - to.z()) <= reach) {
            end = cell(x, z);
            break;
         }

         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               if ((dx == 0 && dz == 0) || !open(outline, pond, x + dx, z + dz)) {
                  continue;
               }

               long next = cell(x + dx, z + dz);
               double step = (dx != 0 && dz != 0 ? 1.4142 : 1.0) * (1.0 + (hash(x + dx, z + dz, seed + 9) % 100) / 200.0)
                  * (core.contains(next) ? 0.33 : 1.0);
               double ng = g + step;
               Double had = cost.get(next);
               if (had == null || ng < had) {
                  cost.put(next, ng);
                  parent.put(next, cell(x, z));
                  queue.add(new double[]{ng + 0.3 * Fast.hypot(to.x() - x - dx, to.z() - z - dz), x + dx, z + dz});
               }
            }
         }
      }

      for (long at = end; at != Long.MIN_VALUE; at = parent.getOrDefault(at, Long.MIN_VALUE)) {
         core.add(at);
      }
   }

   /**
    * The first room for a piece round a middle, out from it a block at a time, twelve ways round at each step (starting
    * `turn` twelfths round), clear of the pieces placed.
    */
   private static void place(List<double[]> outline, int kind, int cx, int cz, int turn, int facing, List<SignPosts.Post> signs, List<Piece> got,
      List<Piece> here) {
      place(outline, kind, cx, cz, turn, facing, signs, got, here, false, null);
   }

   private static void place(List<double[]> outline, int kind, int cx, int cz, int turn, int facing, List<SignPosts.Post> signs, List<Piece> got,
      List<Piece> here, boolean green) {
      place(outline, kind, cx, cz, turn, facing, signs, got, here, green, null);
   }

   private static void place(List<double[]> outline, int kind, int cx, int cz, int turn, int facing, List<SignPosts.Post> signs, List<Piece> got,
      List<Piece> here, boolean green, Set<Long> path) {
      List<Piece> all = new ArrayList<>(got);
      all.addAll(here);
      if (green) {
         // (Every block within 24 of the middle, the nearest first and, at the same distance, from `turn` round: the pieces
         // of a green are big, and twelve ways round at each step missed the room between them.)
         final double from = turn * Math.PI / 6.0;
         List<int[]> spots = new ArrayList<>();
         for (int dx = -24; dx <= 24; dx++) {
            for (int dz = -24; dz <= 24; dz++) {
               int r = (int)Math.round(Fast.hypot(dx, dz));
               if (r <= 24 && (r >= 2 || kind == OLD_TREE || kind == SMALL_TREE)) {
                  double a = Math.floorMod((long)Math.round((Math.atan2(dz, dx) - from) * 1000.0), 6283L);
                  spots.add(new int[]{r, (int)a, dx, dz});
               }
            }
         }

         spots.sort((p, q) -> p[0] != q[0] ? Integer.compare(p[0], q[0]) : p[1] != q[1] ? Integer.compare(p[1], q[1]) : p[2] != q[2] ? Integer.compare(p[2], q[2])
            : Integer.compare(p[3], q[3]));
         for (int[] sp : spots) {
            int x = cx + sp[2];
            int z = cz + sp[3];
            if (!Shapes.inside(outline, x + 0.5, z + 0.5) || !fits(outline, kind, x, z, signs, all, true, path)) {
               continue;
            }

            int way = kind == STOCKS ? (Math.abs(sp[2]) > Math.abs(sp[3]) ? 1 : 0)
               : kind == PINFOLD || kind == BENCH || kind == NOTICE ? toward(-sp[2], -sp[3]) : facing;
            here.add(new Piece(kind, x, z, way));
            return;
         }

         return;
      }

      for (int r = kind == OLD_TREE || kind == SMALL_TREE ? 0 : 2; r <= 24; r++) {
         for (int a = 0; a < (r == 0 ? 1 : 12); a++) {
            double t = (turn + a) * Math.PI / 6.0;
            int x = cx + (int)Math.round(Math.cos(t) * r);
            int z = cz + (int)Math.round(Math.sin(t) * r);
            if (fits(outline, kind, x, z, signs, all, green, path)) {
               // (Stocks along the way round, a pinfold's gate, a bench's seat and a notice board's face toward the middle.)
               int way = kind == STOCKS ? (Math.abs(Math.cos(t)) > Math.abs(Math.sin(t)) ? 1 : 0)
                  : kind == PINFOLD || kind == BENCH || kind == NOTICE ? toward(cx - x, cz - z) : facing;
               here.add(new Piece(kind, x, z, way));
               return;
            }
         }
      }
   }

   /** Whether a point is on a green's path: never, the paths are pieces of their own (PATH) since 2026-11-16. */
   static boolean path(List<double[]> outline, double[] c, double px, double pz) {
      return false;
   }

   /** A polygon's area (the shoelace sum). */
   private static double area(List<double[]> poly) {
      double s = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] a = poly.get(i);
         double[] b = poly.get((i + 1) % poly.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }

   /** The way (0 north, 1 east, 2 south, 3 west) nearest a direction. */
   static int toward(int dx, int dz) {
      return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
   }

   /**
    * Whether a piece fits: its blocks and the gap round them inside the outline, clear of the others and the sign posts;
    * on a green also off its edge (EDGE_KEEP: the doors and the lanes come in there) and off its worn paths.
    */
   private static boolean fits(List<double[]> outline, int kind, int x, int z, List<SignPosts.Post> signs, List<Piece> others) {
      return fits(outline, kind, x, z, signs, others, false, null);
   }

   private static boolean fits(List<double[]> outline, int kind, int x, int z, List<SignPosts.Post> signs, List<Piece> others, boolean green,
      Set<Long> path) {
      // (A common's tree, a real Minecraft tree since the 34th list's 1f.16, its trunk in from its chunk's sides: ChunkWork.Tree.)
      if (kind == COMMON_TREE && !ChunkWork.treeRoom(x, z)) {
         return false;
      }

      // (The green's own trees are hand-built templates: a crown's room of the edge, not a chunk's.)
      if (green && (kind == OLD_TREE || kind == SMALL_TREE) && Shapes.edge(x + 0.5, z + 0.5, outline) < (kind == OLD_TREE ? OLD_TREE_EDGE : SMALL_TREE_EDGE)) {
         return false;
      }

      int h = HALF[kind];
      for (int dx = -h - GAP; dx <= h + GAP; dx++) {
         for (int dz = -h - GAP; dz <= h + GAP; dz++) {
            double px = x + dx + 0.5;
            double pz = z + dz + 0.5;
            if (!Shapes.inside(outline, px, pz)) {
               return false;
            }

            boolean own = Math.abs(dx) <= h && Math.abs(dz) <= h;
            if (green && own && Shapes.edge(px, pz, outline) < EDGE_KEEP) {
               return false;
            }

            if (green && own && path != null && !path.isEmpty() && kind != WELL && kind != MAYPOLE && path.contains(cell(x + dx, z + dz))) {
               return false;
            }
         }
      }

      for (Piece o : others) {
         if (o.kind() == PATH) {
            continue;
         }

         int reach = h + HALF[o.kind()] + GAP;
         if (Math.abs(o.x() - x) <= reach && Math.abs(o.z() - z) <= reach) {
            return false;
         }
      }

      for (SignPosts.Post s : signs) {
         if (Math.abs(s.x() - x) <= h + GAP && Math.abs(s.z() - z) <= h + GAP) {
            return false;
         }
      }

      return true;
   }
}
