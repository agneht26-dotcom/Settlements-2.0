/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The caves' mouths on a settlement's land (LIST-40 1n.6, the user: "leave the area surrounding the cave entrance
 * empty(no fields or strucures) with hede around and no roads going over the cave entrance"; their screenshot of city
 * #4's fields at -189779 143 548503, a cave mouth among the fields beside a dirt road). Found as the plan is built
 * (BuildPlan.of): the land is asked (TerrainSource.caveMouth; in game the world generator's final density, its noise
 * caves) every STEP blocks over the plan's ground outside the town's wall (its fields, pens, orchards, yards and outlying
 * lots; all of a village's) and along its roads and lanes out there, and a mouth found is traced block by block to its
 * edge. The builder leaves a mouth and the ground KEEP round it as they lie, a hedge round them (ChunkLayout.caveGround,
 * which also finds the mouths this misses in the real chunk: the carvers' caves are not in the density). Inside a walled
 * town's wall the ground is the town's, levelled and filled as before (the 29th list's 1a.14).
 */
public final class Caves {
   /** Per-thread switch for tests: the mouths found and kept open (off: the land is not asked, as before 1n.6). */
   public static final ThreadLocal<Boolean> ON = ThreadLocal.withInitial(() -> true);
   /** Blocks between the samples the land is asked at (a mouth narrower than this may be missed here; the builder finds it). */
   static final int STEP = 4;
   /** A mouth found here has at least this many open blocks (fewer: a fleck of the density the world's cells smooth over). */
   static final int LEAST = 4;
   /** The most blocks traced for one mouth, and for all of a plan's. */
   static final int MOUTH_MOST = 2500;
   static final int MOST = 12000;
   /** The ground left as it lies round a mouth (blocks out from its open ones); the hedge stands a block past it. */
   public static final int KEEP = 2;

   /** No mouths. */
   static final Caves NONE = new Caves(List.of());

   /**
    * A cave's mouth: its open blocks (x << 32 ^ z), its middle and its reach (blocks from the middle to its farthest
    * block's corner).
    */
   public record Mouth(Set<Long> cells, double x, double z, double radius) {
   }

   public final List<Mouth> mouths;
   /** Every mouth's open blocks together. */
   final Set<Long> cells = new HashSet<>();

   Caves(List<Mouth> mouths) {
      this.mouths = List.copyOf(mouths);
      for (Mouth m : mouths) {
         this.cells.addAll(m.cells());
      }
   }

   /** Whether block x, z is open into a cave's mouth the plan found. */
   boolean open(int x, int z) {
      return this.cells.contains(key(x, z));
   }

   static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /**
    * The town's wall the town's own ground lies within, as the builder reads it (ChunkLayout's outerWall): a walled town's
    * outer wall, a pillagers' citadel's palisade; none for a village or hamlet (its palisade is round its houses only).
    */
   static List<double[]> townWall(CityPlan plan) {
      List<double[]> outer = null;
      List<double[]> palisade = null;
      for (CityPlan.Wall w : plan.walls()) {
         if ("outer".equals(w.kind())) {
            outer = w.line();
         } else if ("palisade".equals(w.kind()) && w.line() != null && w.line().size() >= 3) {
            palisade = w.line();
         }
      }

      return outer != null || plan.wards().isEmpty() ? outer : palisade;
   }

   /** Whether x, z lies inside the town's wall (townWall), where the ground is the town's. */
   static boolean inTown(List<double[]> wall, double x, double z) {
      return wall != null && wall.size() >= 3 && Shapes.inside(wall, x, z);
   }

   /**
    * How far a road's or lane's middle keeps from a mouth's reach (blocks): past the ground kept round it and its hedge
    * (Caves.KEEP and one, along a diagonal at most), the way's half and a block (off).
    */
   static double clear(double half) {
      return (KEEP + 1) * Math.sqrt(2.0) + half + 1.0;
   }

   /** A road's half width as the builder lays it (ChunkLayout: a road's column within 1.5 of its line). */
   static final double ROAD_HALF = 1.5;

   /**
    * The plan kept off the mouths (LIST-40 1n.6, "no fields or strucures ... no roads going over the cave entrance"): a
    * lot outside the town's wall whose outline the ground kept round a mouth or its hedge reaches (or comes within a door's
    * landing of: reaches) has its building and sheds left out, the lot bare (a landmark keeps its place, the mouth filled
    * under it as before); and the town's roads out and its lanes go round each mouth (around) where they cross it, their
    * ends where they were (the roads module joins a road's end; a track starts at one). The fields and the open ground
    * round the lots give way at the builder (ChunkLayout.caveGround). A village's ways are its streets, its houses along
    * them: they are not moved.
    */
   CityPlan off(CityPlan plan) {
      if (this.mouths.isEmpty()) {
         return plan;
      }

      List<double[]> wall = townWall(plan);
      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      boolean changed = false;
      for (int i = 0; i < plots.size(); i++) {
         CityPlan.Plot p = plots.get(i);
         boolean built = p.footprint() != null || p.sheds() != null && !p.sheds().isEmpty();
         if (!built || p.landmark() != null || p.outline() == null || p.outline().size() < 3 || !this.reaches(p.outline(), wall)) {
            continue;
         }

         plots.set(i, new CityPlan.Plot(p.use(), p.landmark(), p.crop(), p.storeys(), p.ward(), p.outline(), p.front(), p.faces(), null,
            p.sheds() == null ? null : List.of()));
         changed = true;
      }

      List<List<double[]>> roads = new ArrayList<>();
      for (List<double[]> r : plan.roads()) {
         List<double[]> a = this.around(r, clear(ROAD_HALF), wall);
         changed |= a != r;
         roads.add(a);
      }

      List<List<double[]>> lanes = new ArrayList<>();
      for (List<double[]> l : plan.lanes()) {
         List<double[]> a = this.around(l, clear(StreetLayout.LANE_HALF), wall);
         changed |= a != l;
         lanes.add(a);
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         roads, plan.bridges(), plan.wards(), plan.quarters(), plots, lanes, plan.squares(), plan.trees());
   }

   /**
    * Whether the ground kept round a mouth, or its hedge (Caves.KEEP and one block out from its open blocks), lies in
    * `outline` outside the town's wall, or within a door's landing of it (ChunkLayout.LANDING: a house kept has its door
    * open onto laid ground, not onto the hedge or the hole).
    */
   private boolean reaches(List<double[]> outline, List<double[]> wall) {
      double[] box = Shapes.box(outline);
      int n = KEEP + 1 + ChunkLayout.LANDING;
      for (Mouth m : this.mouths) {
         double r = m.radius() + n * Math.sqrt(2.0);
         if (m.x() + r < box[0] || m.x() - r > box[2] || m.z() + r < box[1] || m.z() - r > box[3]) {
            continue;
         }

         for (long c : m.cells()) {
            int x = (int)(c >> 32);
            int z = (int)c;
            for (int dx = -n; dx <= n; dx++) {
               for (int dz = -n; dz <= n; dz++) {
                  double px = x + dx + 0.5;
                  double pz = z + dz + 0.5;
                  if (px >= box[0] && px <= box[2] && pz >= box[1] && pz <= box[3] && Shapes.inside(outline, px, pz) && !inTown(wall, px, pz)) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   /**
    * A road's or lane's line round each mouth it comes within `clear` of the reach of (Mouth.radius): where it runs into
    * that circle it takes the shorter way round it instead, along the circle, from where it went in to where it came out
    * (a point every two blocks). The line itself (the same object) where it crosses none, where an end lies in a circle
    * (an end is where the roads module or a track joins it), or where the crossing lies inside the town's wall.
    */
   List<double[]> around(List<double[]> line, double clear, List<double[]> wall) {
      List<double[]> out = line;
      for (Mouth m : this.mouths) {
         out = round(out, m.x(), m.z(), m.radius() + clear, wall);
      }

      return out;
   }

   private static List<double[]> round(List<double[]> line, double cx, double cz, double r, List<double[]> wall) {
      if (line.size() < 2 || Shapes.polyline(cx, cz, line) >= r || inTown(wall, cx, cz)) {
         return line;
      }

      double[] first = line.get(0);
      double[] last = line.get(line.size() - 1);
      if (Fast.hypot(first[0] - cx, first[1] - cz) < r || Fast.hypot(last[0] - cx, last[1] - cz) < r) {
         return line;
      }

      // (The line walked a block at a time, its own points kept: the first and the last step inside the circle.)
      List<double[]> walk = new ArrayList<>();
      List<Boolean> own = new ArrayList<>();
      for (int i = 0; i < line.size(); i++) {
         double[] a = line.get(i);
         walk.add(a);
         own.add(true);
         if (i + 1 < line.size()) {
            double[] b = line.get(i + 1);
            int n = (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]));
            for (int k = 1; k < n; k++) {
               walk.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
               own.add(false);
            }
         }
      }

      int in = -1;
      int out = -1;
      for (int i = 0; i < walk.size(); i++) {
         if (Fast.hypot(walk.get(i)[0] - cx, walk.get(i)[1] - cz) < r) {
            in = in < 0 ? i : in;
            out = i;
         }
      }

      if (in <= 0 || out >= walk.size() - 1) {
         return line;
      }

      double[] from = walk.get(in - 1);
      double[] to = walk.get(out + 1);
      double a0 = Math.atan2(from[1] - cz, from[0] - cx);
      double a1 = Math.atan2(to[1] - cz, to[0] - cx);
      double sweep = a1 - a0;
      while (sweep > Math.PI) {
         sweep -= 2.0 * Math.PI;
      }

      while (sweep <= -Math.PI) {
         sweep += 2.0 * Math.PI;
      }

      List<double[]> fresh = new ArrayList<>();
      for (int i = 0; i < in; i++) {
         if (own.get(i) || i == in - 1) {
            fresh.add(walk.get(i));
         }
      }

      // (A hair outside the circle, so the arc's chords stay out of it.)
      double ring = r / Math.cos(Math.min(Math.PI / 4.0, 1.0 / r)) + 0.05;
      int steps = Math.max(2, (int)Math.ceil(Math.abs(sweep) * ring / 2.0));
      for (int k = 0; k <= steps; k++) {
         double t = a0 + sweep * k / steps;
         fresh.add(new double[]{cx + Math.cos(t) * ring, cz + Math.sin(t) * ring});
      }

      for (int i = out + 1; i < walk.size(); i++) {
         if (own.get(i) || i == out + 1) {
            fresh.add(walk.get(i));
         }
      }

      return fresh;
   }

   /** The mouths on a plan's ground and ways outside its town's wall, on `terrain` (none with the switch off). */
   static Caves find(CityPlan plan, TerrainSource terrain) {
      if (!ON.get()) {
         return NONE;
      }

      List<double[]> wall = townWall(plan);
      Set<Long> asked = new HashSet<>();
      Set<Long> taken = new HashSet<>();
      List<Mouth> mouths = new ArrayList<>();
      int[] total = {0};
      for (CityPlan.Plot p : plan.plots()) {
         List<double[]> outline = p.outline();
         if (outline == null || outline.size() < 3) {
            continue;
         }

         double[] box = Shapes.box(outline);
         for (int x = Math.floorDiv((int)Math.floor(box[0]), STEP) * STEP; x <= box[2]; x += STEP) {
            for (int z = Math.floorDiv((int)Math.floor(box[1]), STEP) * STEP; z <= box[3]; z += STEP) {
               if (Shapes.inside(outline, x + 0.5, z + 0.5) && !inTown(wall, x + 0.5, z + 0.5)) {
                  ask(terrain, x, z, asked, taken, mouths, total);
               }
            }
         }
      }

      // (The roads and lanes out there, every other block along: a mouth narrower than a step under one is found too.)
      for (List<List<double[]>> set : List.of(plan.roads(), plan.lanes())) {
         for (List<double[]> line : set) {
            for (int i = 1; i < line.size(); i++) {
               double[] a = line.get(i - 1);
               double[] b = line.get(i);
               int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / 2.0));
               for (int k = 0; k <= n; k++) {
                  double x = a[0] + (b[0] - a[0]) * k / n;
                  double z = a[1] + (b[1] - a[1]) * k / n;
                  if (!inTown(wall, x, z)) {
                     ask(terrain, (int)Math.floor(x), (int)Math.floor(z), asked, taken, mouths, total);
                  }
               }
            }
         }
      }

      return mouths.isEmpty() ? NONE : new Caves(mouths);
   }

   /** Asks the land at block x, z (once), and traces the mouth there if it is one no mouth found holds yet. */
   private static void ask(TerrainSource terrain, int x, int z, Set<Long> asked, Set<Long> taken, List<Mouth> mouths, int[] total) {
      long k = key(x, z);
      if (taken.contains(k) || !asked.add(k) || total[0] >= MOST || !open(terrain, x, z)) {
         return;
      }

      // (Traced over its open blocks side by side; each block asked once, the ones round its edge too.)
      Set<Long> cells = new HashSet<>();
      ArrayDeque<long[]> todo = new ArrayDeque<>();
      todo.add(new long[]{x, z});
      cells.add(k);
      Set<Long> shut = new HashSet<>();
      while (!todo.isEmpty() && cells.size() < MOUTH_MOST && total[0] + cells.size() < MOST) {
         long[] c = todo.poll();
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = (int)c[0] + d[0];
            int nz = (int)c[1] + d[1];
            long nk = key(nx, nz);
            if (cells.contains(nk) || shut.contains(nk) || taken.contains(nk)) {
               continue;
            }

            if (open(terrain, nx, nz)) {
               cells.add(nk);
               todo.add(new long[]{nx, nz});
            } else {
               shut.add(nk);
            }
         }
      }

      taken.addAll(cells);
      asked.addAll(cells);
      total[0] += cells.size();
      if (cells.size() < LEAST) {
         return;
      }

      double sx = 0.0;
      double sz = 0.0;
      for (long c : cells) {
         sx += (c >> 32) + 0.5;
         sz += (int)c + 0.5;
      }

      double mx = sx / cells.size();
      double mz = sz / cells.size();
      double r = 0.0;
      for (long c : cells) {
         r = Math.max(r, Fast.hypot((c >> 32) + 0.5 - mx, (int)c + 0.5 - mz));
      }

      mouths.add(new Mouth(java.util.Collections.unmodifiableSet(cells), mx, mz, r + Math.sqrt(0.5)));
   }

   /** Whether block x, z is dry land open into a cave (TerrainSource.caveMouth from the land's own height there). */
   private static boolean open(TerrainSource terrain, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      return !terrain.unfit(px, pz) && terrain.caveMouth(px, pz, terrain.height(px, pz));
   }
}
