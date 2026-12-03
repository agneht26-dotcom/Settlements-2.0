/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * No ground walled in with no way in (the user's 35th list, 1g.36: "walled of segments, with no gate, fix that"; a
 * capital's market shut in a triangle between two walls, "the green marked wall is the unnecessary wall"). Once the
 * castle's wall is drawn and the town's walls run out to it: an inner ring's pieces left outside the town's outer wall go
 * (the outer wall was taken in to the castle, the ring stood on along the old edge round the fields); then the plan's
 * ground on a block grid, the standing walls as barriers and their gates as openings, is flooded from outside, and each
 * pocket of dry ground the flood never reaches (POCKET blocks or more) is opened: the shortest run of an inner ring's
 * wall between it and reached ground is left down (the unnecessary wall), or, a run longer than LONG_RUN, gets a gate
 * where a street crosses it; a pocket with no ring wall round it gets a gate in the outer or castle wall's run there,
 * where a street crosses it, else in its middle. The town's outer and castle walls are never left down.
 */
public final class WallPockets {
   /** Pockets smaller than this (blocks) are left: slivers between walls running side by side. */
   static final int POCKET = 50;
   /** A ring's run longer than this (blocks) gets a gate where a street crosses it instead of being left down. */
   static final double LONG_RUN = 160.0;
   /** A ring's piece this far outside the outer wall's line (blocks) is outside the town. */
   static final double OUTSIDE = 3.0;
   /** A wall's own towers this near a gate opened here (blocks) go: the gatehouse's stand there. */
   static final double GATE_TOWERS = 10.0;
   /** The most pockets opened in one plan (each opening floods the ground again). */
   static final int MOST = 16;
   /** Notes on what was opened (tests). */
   public static final ThreadLocal<StringBuilder> TRACE = new ThreadLocal<>();

   private WallPockets() {
   }

   /** The same, with no castle way given. */
   public static List<CityPlan.Wall> open(List<CityPlan.Wall> walls, List<List<double[]>> streets, java.util.function.BiPredicate<Double, Double> wet) {
      return open(walls, streets, null, wet);
   }

   /**
    * The walls with every walled-in pocket opened; `streets` the town's, `main` the castle's road out from its gate
    * (`CastleWalls.Drawn.main`, null: none), `wet` the water (null: none).
    */
   public static List<CityPlan.Wall> open(List<CityPlan.Wall> walls, List<List<double[]>> streets, List<double[]> main,
      java.util.function.BiPredicate<Double, Double> wet) {
      List<List<Boolean>> sections = new ArrayList<>();
      List<List<double[]>> gates = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         List<Boolean> s = new ArrayList<>();
         for (int i = 0; i < w.line().size(); i++) {
            s.add(w.sections() == null || i >= w.sections().size() || w.sections().get(i));
         }

         sections.add(s);
         gates.add(new ArrayList<>(w.gates()));
      }

      boolean changed = outsideRings(walls, sections);
      changed |= castleWay(walls, sections, gates, main);
      Set<Integer> given = new HashSet<>();
      for (int round = 0; round < MOST; round++) {
         Grid g = new Grid(walls, sections, gates);
         List<Integer> pocket = g.pocket(given, wet);
         if (pocket == null) {
            break;
         }

         given.add(pocket.get(0));
         changed |= openPocket(walls, sections, gates, streets, g, pocket);
      }

      if (!changed) {
         return walls;
      }

      List<CityPlan.Wall> out = new ArrayList<>();
      for (int k = 0; k < walls.size(); k++) {
         CityPlan.Wall w = walls.get(k);
         List<Boolean> s = sections.get(k);
         // (Its towers on what still stands only.)
         List<double[]> towers = new ArrayList<>();
         // (And none by a gate opened here: the gatehouse has its own.)
         List<double[]> added = gates.get(k).subList(w.gates().size(), gates.get(k).size());
         for (double[] t : w.towers()) {
            boolean byGate = false;
            for (double[] gt : added) {
               byGate |= Fast.hypot(t[0] - gt[0], t[1] - gt[1]) < GATE_TOWERS;
            }

            if (!byGate && (!"ring".equals(w.kind()) || standingNear(w.line(), s, t, 2.0))) {
               towers.add(t);
            }
         }

         out.add(new CityPlan.Wall(w.kind(), w.line(), s, towers, gates.get(k)));
      }

      return out;
   }

   /** How far out from the castle's gate its way is followed for a town wall across it (blocks): the way and its bend on. */
   static final double WAY_OUT = GroundPlan.APPROACH_MAX + 20.0;
   /** A gate already this near where the way crosses (blocks) serves it. */
   static final double WAY_GATE_NEAR = 12.0;

   /**
    * A gate in each town wall standing across the castle's way out (the user's 35th list, 1g.35, "castle path not
    * connecting to main road properly": the castle's avenue ran up to the town's wall and ended there, the street going
    * on past it). Straight out from the castle's gate along its road's first stretch, WAY_OUT blocks; the first standing
    * piece of an outer or ring wall it crosses gets a gate there unless one is within WAY_GATE_NEAR. Whether one was set.
    */
   private static boolean castleWay(List<CityPlan.Wall> walls, List<List<Boolean>> sections, List<List<double[]>> gates, List<double[]> main) {
      if (main == null || main.size() < 2) {
         return false;
      }

      double[] g = main.get(0);
      double ux = main.get(1)[0] - g[0];
      double uz = main.get(1)[1] - g[1];
      double len = Fast.hypot(ux, uz);
      if (len < 1e-6) {
         return false;
      }

      double[] far = {g[0] + ux / len * WAY_OUT, g[1] + uz / len * WAY_OUT};
      double least = Double.MAX_VALUE;
      int at = -1;
      double[] hit = null;
      for (int k = 0; k < walls.size(); k++) {
         String kind = walls.get(k).kind();
         if (!"outer".equals(kind) && !"ring".equals(kind)) {
            continue;
         }

         List<double[]> line = walls.get(k).line();
         for (int i = 0; i < line.size(); i++) {
            if (!sections.get(k).get(i)) {
               continue;
            }

            double[] x = cross(g, far, line.get(i), line.get((i + 1) % line.size()));
            double d = x == null ? Double.MAX_VALUE : Fast.hypot(x[0] - g[0], x[1] - g[1]);
            if (d < least) {
               least = d;
               at = k;
               hit = x;
            }
         }
      }

      if (hit == null) {
         return false;
      }

      for (double[] gt : gates.get(at)) {
         if (Fast.hypot(gt[0] - hit[0], gt[1] - hit[1]) < WAY_GATE_NEAR) {
            return false;
         }
      }

      gates.get(at).add(hit);
      note(String.format("the castle's way crosses %s %d %.0f out at %.0f %.0f: a gate there", walls.get(at).kind(), at, least, hit[0], hit[1]));
      return true;
   }

   /** An inner ring's pieces outside the outer wall left down; whether any were. */
   private static boolean outsideRings(List<CityPlan.Wall> walls, List<List<Boolean>> sections) {
      CityPlan.Wall outer = null;
      for (CityPlan.Wall w : walls) {
         outer = outer == null && "outer".equals(w.kind()) && w.line().size() >= 3 ? w : outer;
      }

      if (outer == null) {
         return false;
      }

      boolean any = false;
      for (int k = 0; k < walls.size(); k++) {
         CityPlan.Wall w = walls.get(k);
         if (!"ring".equals(w.kind())) {
            continue;
         }

         List<double[]> line = w.line();
         int dropped = 0;
         for (int i = 0; i < line.size(); i++) {
            double[] p = line.get(i);
            double[] q = line.get((i + 1) % line.size());
            double mx = (p[0] + q[0]) / 2.0;
            double mz = (p[1] + q[1]) / 2.0;
            if (sections.get(k).get(i) && !Shapes.inside(outer.line(), mx, mz) && Shapes.edge(mx, mz, outer.line()) > OUTSIDE) {
               sections.get(k).set(i, false);
               dropped++;
            }
         }

         if (dropped > 0) {
            note("ring " + k + ": " + dropped + " pieces outside the outer wall left down");
            any = true;
         }
      }

      return any;
   }

   /** The most ways tried to open one pocket. */
   static final int TRIES = 8;

   /**
    * One pocket opened as the class says; whether anything changed. Each way tried (the shortest ring run first) is kept
    * only where the ground is flooded again and the pocket is reached (a ring's piece can lie on the outer wall's line).
    */
   private static boolean openPocket(List<CityPlan.Wall> walls, List<List<Boolean>> sections, List<List<double[]>> gates, List<List<double[]>> streets, Grid g,
      List<Integer> pocket) {
      // (The standing pieces between the pocket and reached ground, by wall.)
      Set<Integer> touching = new HashSet<>();
      for (int c : pocket) {
         g.walls(c, touching);
      }

      List<int[]> between = new ArrayList<>();
      for (int id : touching) {
         if (g.reachedBeside(id)) {
            between.add(g.section(id));
         }
      }

      // (The runs of each wall's pieces there, end to end along its line: {wall, ring?, length*100} and the pieces.)
      List<List<int[]>> runs = new ArrayList<>();
      List<double[]> keys = new ArrayList<>();
      for (int k = 0; k < walls.size(); k++) {
         boolean isRing = "ring".equals(walls.get(k).kind());
         int m = walls.get(k).line().size();
         boolean[] in = new boolean[m];
         int count = 0;
         for (int[] s : between) {
            if (s[0] == k) {
               in[s[1]] = true;
               count++;
            }
         }

         for (int i = 0; count > 0 && i < m; i++) {
            if (!in[i] || in[(i + m - 1) % m] && count < m || count == m && i > 0) {
               continue;
            }

            List<int[]> run = new ArrayList<>();
            double length = 0.0;
            for (int j = i; in[j] && run.size() < m; j = (j + 1) % m) {
               run.add(new int[]{k, j});
               double[] p = walls.get(k).line().get(j);
               double[] q = walls.get(k).line().get((j + 1) % m);
               length += Fast.hypot(q[0] - p[0], q[1] - p[1]);
            }

            runs.add(run);
            keys.add(new double[]{isRing ? 0 : 1, length, runs.size() - 1});
         }
      }

      keys.sort((a, c) -> a[0] != c[0] ? Double.compare(a[0], c[0]) : Double.compare(a[1], c[1]));
      double[] mid = g.middle(pocket);
      int start = pocket.get(0);
      for (int t = 0; t < keys.size() && t < TRIES; t++) {
         double[] key = keys.get(t);
         List<int[]> run = runs.get((int)key[2]);
         int k = run.get(0)[0];
         boolean ring = key[0] == 0;
         double[] cross = crossing(walls.get(k).line(), run, streets);
         boolean drop = ring && (key[1] <= LONG_RUN || cross == null);
         if (!drop && cross == null) {
            // (The run's middle.)
            int[] s = run.get(run.size() / 2);
            double[] p = walls.get(k).line().get(s[1]);
            double[] q = walls.get(k).line().get((s[1] + 1) % walls.get(k).line().size());
            cross = new double[]{(p[0] + q[0]) / 2.0, (p[1] + q[1]) / 2.0};
         }

         if (drop) {
            for (int[] s : run) {
               sections.get(k).set(s[1], false);
            }
         } else {
            gates.get(k).add(cross);
         }

         if (new Grid(walls, sections, gates).seen[start]) {
            note(drop ? String.format("pocket of %d blocks at %.0f %.0f: ring %d's run of %d pieces (%.0f blocks) left down", pocket.size(), mid[0], mid[1], k,
               run.size(), key[1]) : String.format("pocket of %d blocks at %.0f %.0f: a gate in %s %d's run (%.0f blocks) at %.0f %.0f", pocket.size(), mid[0], mid[1],
               walls.get(k).kind(), k, key[1], cross[0], cross[1]));
            return true;
         }

         // (Not reached: put back.)
         if (drop) {
            for (int[] s : run) {
               sections.get(k).set(s[1], true);
            }
         } else {
            gates.get(k).remove(gates.get(k).size() - 1);
         }
      }

      note(String.format("pocket of %d blocks at %.0f %.0f: no way in found (%d runs round it)", pocket.size(), mid[0], mid[1], runs.size()));
      return false;
   }

   /** Where a street crosses the run nearest its middle, or null. */
   private static double[] crossing(List<double[]> line, List<int[]> run, List<List<double[]>> streets) {
      double[] best = null;
      double least = Double.MAX_VALUE;
      int m = line.size();
      for (int r = 0; r < run.size(); r++) {
         double[] a = line.get(run.get(r)[1]);
         double[] b = line.get((run.get(r)[1] + 1) % m);
         for (List<double[]> st : streets) {
            for (int i = 0; i + 1 < st.size(); i++) {
               double[] x = cross(a, b, st.get(i), st.get(i + 1));
               double off = Math.abs(r - run.size() / 2.0);
               if (x != null && off < least) {
                  least = off;
                  best = x;
               }
            }
         }
      }

      return best;
   }

   private static double[] cross(double[] a, double[] b, double[] c, double[] d) {
      double rx = b[0] - a[0];
      double rz = b[1] - a[1];
      double sx = d[0] - c[0];
      double sz = d[1] - c[1];
      double den = rx * sz - rz * sx;
      if (Math.abs(den) < 1e-9) {
         return null;
      }

      double t = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / den;
      double u = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / den;
      return t >= 0.0 && t <= 1.0 && u >= 0.0 && u <= 1.0 ? new double[]{a[0] + rx * t, a[1] + rz * t} : null;
   }

   private static boolean standingNear(List<double[]> line, List<Boolean> s, double[] t, double within) {
      for (int i = 0; i < line.size(); i++) {
         if (s.get(i) && Shapes.segment(t[0], t[1], line.get(i), line.get((i + 1) % line.size())) < within) {
            return true;
         }
      }

      return false;
   }

   private static void note(String s) {
      StringBuilder sb = TRACE.get();
      if (sb != null) {
         sb.append(s).append('\n');
      }
   }

   /** The plan's ground on a block grid: each block's standing wall piece (-1 none), flooded from outside. */
   private static final class Grid {
      final int x0;
      final int z0;
      final int w;
      final int d;
      final int[] owner;
      final boolean[] seen;
      final List<int[]> ids = new ArrayList<>();

      Grid(List<CityPlan.Wall> walls, List<List<Boolean>> sections, List<List<double[]>> gates) {
         double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (CityPlan.Wall wl : walls) {
            double[] wb = Shapes.box(wl.line());
            b[0] = Math.min(b[0], wb[0]);
            b[1] = Math.min(b[1], wb[1]);
            b[2] = Math.max(b[2], wb[2]);
            b[3] = Math.max(b[3], wb[3]);
         }

         if (b[0] > b[2]) {
            b = new double[]{0.0, 0.0, 0.0, 0.0};
         }

         this.x0 = (int)Math.floor(b[0]) - 8;
         this.z0 = (int)Math.floor(b[1]) - 8;
         this.w = (int)Math.ceil(b[2]) + 8 - this.x0;
         this.d = (int)Math.ceil(b[3]) + 8 - this.z0;
         this.owner = new int[this.w * this.d];
         java.util.Arrays.fill(this.owner, -1);
         for (int k = 0; k < walls.size(); k++) {
            List<double[]> line = walls.get(k).line();
            for (int i = 0; i < line.size(); i++) {
               if (!sections.get(k).get(i)) {
                  continue;
               }

               int id = this.ids.size();
               this.ids.add(new int[]{k, i});
               double[] p = line.get(i);
               double[] q = line.get((i + 1) % line.size());
               int n = (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1]) * 2.0) + 1;
               for (int s = 0; s <= n; s++) {
                  double x = p[0] + (q[0] - p[0]) * s / n;
                  double z = p[1] + (q[1] - p[1]) * s / n;
                  for (int dx = -1; dx <= 1; dx++) {
                     for (int dz = -1; dz <= 1; dz++) {
                        int c = this.cell((int)Math.floor(x) + dx, (int)Math.floor(z) + dz);
                        if (c >= 0) {
                           this.owner[c] = id;
                        }
                     }
                  }
               }
            }
         }

         // (The gates open: four blocks round each.)
         for (List<double[]> gs : gates) {
            for (double[] g : gs) {
               for (int dx = -4; dx <= 4; dx++) {
                  for (int dz = -4; dz <= 4; dz++) {
                     int c = this.cell((int)Math.floor(g[0]) + dx, (int)Math.floor(g[1]) + dz);
                     if (c >= 0) {
                        this.owner[c] = -1;
                     }
                  }
               }
            }
         }

         this.seen = new boolean[this.w * this.d];
         this.flood(0, this.seen, null);
      }

      int cell(int x, int z) {
         int cx = x - this.x0;
         int cz = z - this.z0;
         return cx >= 0 && cz >= 0 && cx < this.w && cz < this.d ? cx * this.d + cz : -1;
      }

      int[] section(int id) {
         return this.ids.get(id);
      }

      /** The first pocket of POCKET blocks or more, mostly dry, holding none of `given`'s cells; null where none. */
      List<Integer> pocket(Set<Integer> given, java.util.function.BiPredicate<Double, Double> wet) {
         boolean[] done = this.seen.clone();
         for (int s = 0; s < done.length; s++) {
            if (done[s] || this.owner[s] >= 0) {
               continue;
            }

            List<Integer> cells = new ArrayList<>();
            this.flood(s, done, cells);
            if (cells.size() < POCKET || given.contains(s)) {
               continue;
            }

            if (wet != null) {
               int dry = 0;
               int read = 0;
               for (int i = 0; i < cells.size(); i += 7) {
                  int c = cells.get(i);
                  read++;
                  dry += wet.test(c / this.d + this.x0 + 0.5, c % this.d + this.z0 + 0.5) ? 0 : 1;
               }

               if (dry * 2 < read) {
                  double[] mid = this.middle(cells);
                  note(String.format("pocket of %d blocks at %.0f %.0f: %d of %d readings dry, left", cells.size(), mid[0], mid[1], dry, read));
                  given.add(s);
                  continue;
               }
            }

            return cells;
         }

         return null;
      }

      /** The wall pieces beside a cell. */
      void walls(int c, Set<Integer> out) {
         int cx = c / this.d;
         int cz = c % this.d;
         for (int[] nb : new int[][]{{cx + 1, cz}, {cx - 1, cz}, {cx, cz + 1}, {cx, cz - 1}}) {
            if (nb[0] >= 0 && nb[1] >= 0 && nb[0] < this.w && nb[1] < this.d && this.owner[nb[0] * this.d + nb[1]] >= 0) {
               out.add(this.owner[nb[0] * this.d + nb[1]]);
            }
         }
      }

      /** Whether a wall piece has reached ground beside it. */
      boolean reachedBeside(int id) {
         if (this.reached == null) {
            this.reached = new HashSet<>();
            for (int c = 0; c < this.owner.length; c++) {
               if (this.owner[c] < 0 || this.reached.contains(this.owner[c])) {
                  continue;
               }

               int cx = c / this.d;
               int cz = c % this.d;
               for (int[] nb : new int[][]{{cx + 1, cz}, {cx - 1, cz}, {cx, cz + 1}, {cx, cz - 1}}) {
                  if (nb[0] >= 0 && nb[1] >= 0 && nb[0] < this.w && nb[1] < this.d && this.seen[nb[0] * this.d + nb[1]]) {
                     this.reached.add(this.owner[c]);
                     break;
                  }
               }
            }
         }

         return this.reached.contains(id);
      }

      private Set<Integer> reached;

      double[] middle(List<Integer> cells) {
         double sx = 0.0;
         double sz = 0.0;
         for (int c : cells) {
            sx += c / this.d + this.x0 + 0.5;
            sz += c % this.d + this.z0 + 0.5;
         }

         return new double[]{sx / cells.size(), sz / cells.size()};
      }

      private void flood(int start, boolean[] mark, List<Integer> cells) {
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         queue.add(start);
         mark[start] = true;
         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (cells != null) {
               cells.add(c);
            }

            int cx = c / this.d;
            int cz = c % this.d;
            if (cx + 1 < this.w) {
               this.step(c + this.d, mark, queue);
            }
            if (cx > 0) {
               this.step(c - this.d, mark, queue);
            }
            if (cz + 1 < this.d) {
               this.step(c + 1, mark, queue);
            }
            if (cz > 0) {
               this.step(c - 1, mark, queue);
            }
         }
      }

      private void step(int k, boolean[] mark, ArrayDeque<Integer> queue) {
         if (!mark[k] && this.owner[k] < 0) {
            mark[k] = true;
            queue.add(k);
         }
      }
   }
}
