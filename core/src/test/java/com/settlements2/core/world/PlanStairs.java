/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Castles v2, the stairs of a castle built from its plan (B4b): every stair edge of the plan laid as a flight, read from
 * the two rooms it joins (the lower one holds the flight, the upper one its top). The user's rules (picks "build rules",
 * 2026-10-28): every stair at least 2 wide and walled on both sides; flights carried on blocks underneath that leave the
 * space under them walkable where it is high enough (an upturned stair under each step, solid only under the lowest).
 *
 * <p>Forms: the corner stairs a dog-leg 5 wide (two lanes of 2 round a newel, a landing halfway); the service, cellar,
 * crypt, dungeon and treasury stairs a straight flight 2 wide; lofts and attics a ladder. A step k is a stair block in
 * layer k over the lower floor; the last step lies in the upper floor's own layer, so one walks off it level. The upper
 * floor is opened over the steps a head would hit, and a parapet one high guards the opening. The grand stair is the
 * imperial one drawn on the plan (`imperial`); the keep's stair a spiral from the treasury to the lookout (`spiral`).
 */
final class PlanStairs {
   private final PlanBuilder b;
   private final CastlePlan p;
   /** Cells a stair has taken, key(x, floor layer, z): what each is (step, hole, rail, newel, landing, arrival, foot). */
   private final Map<Long, String> used = new HashMap<>();
   /** The placement of each corner's lower stair, so the stair above it stacks on it (one stairwell). */
   private final Map<String, int[]> stacks = new HashMap<>();
   /** The placement of each corner's last dog-leg: only a dog-leg laid the same way stands on its top (one stairwell). */
   private final Map<String, int[]> lastAt = new HashMap<>();
   private int[] under;
   /** The keep's stair-head room (0z.18): its roof's west and north edge, its width and the lookout's level; for the bench. */
   int[] stairHead;

   /** The stair halls built (0z.9), and the flights down that found no room for one: for the checks and the bench. */
   final List<Hall> halls = new ArrayList<>();
   final List<String> unwalled = new ArrayList<>();

   /** The stairs laid: for the walk check. */
   final List<Laid> laid = new ArrayList<>();
   /** Stair edges this step does not lay yet. */
   final List<String> pending = new ArrayList<>();

   /** A laid stair: its rooms, where one stands at its foot and at its top (x, feet y, z). */
   record Laid(String form, CastlePlan.Room lower, CastlePlan.Room upper, int[] entry, int[] arrival) {
   }

   /**
    * A stair hall round a flight's head on the upper floor (the 28th list's 0z.9, "the stairs to the basement or crypt
    * etc, should be in a seperate smaller room, not in the middle of other rooms like kitchen"; the user's pick "stair
    * hall"): the room's open blocks round the opening walled to the ceiling, a door from the top into the room.
    * `ring` the blocks walled, `door` the doorway, `in` and `out` the blocks before it either side, `facing` its way out.
    */
   record Hall(List<int[]> ring, int[] door, int[] in, int[] out, int facing) {
   }

   private static final Set<String> LOFTS = Set.of("hayloft", "barracks2", "granary", "lodges");

   PlanStairs(PlanBuilder b) {
      this.b = b;
      this.p = b.p;
   }

   void lay() {
      List<String> spirals = new ArrayList<>();
      for (CastlePlan.Door door : this.p.doors) {
         CastlePlan.Room ra = this.p.by.get(door.a());
         CastlePlan.Room rb = this.p.by.get(door.b());
         if (ra.floor().equals(rb.floor()) || ra.y0() == rb.y0() || ra.graph() || rb.graph()) {
            continue;
         }
         CastlePlan.Room lo = ra.y0() < rb.y0() ? ra : rb;
         CastlePlan.Room hi = lo == ra ? rb : ra;
         String name = lo.id() + "/" + hi.id();
         if (lo.id().startsWith("kst-") || hi.id().startsWith("kst-") || hi.id().equals("keep-K")) {
            spirals.add(name);
         } else if (lo.id().equals("stairhall")) {
            this.imperial(lo, hi);
         } else if (LOFTS.contains(hi.id()) || hi.id().startsWith("attic") || hi.id().startsWith("lookout-")) {
            this.ladder(lo, hi, door);
         } else if (lo.id().matches("c\\d-.*") && hi.id().matches("c\\d-.*")) {
            this.flight(lo, hi, true);
         } else {
            this.flight(lo, hi, false);
         }
      }
      if (!spirals.isEmpty()) {
         this.spiral(spirals);
      }
   }

   // ---------------------------------------------------------------------------------------------------- the flights

   /**
    * A flight's cells in its own frame: u along the way up, v across. Straight: lanes v 0..1, the foot u 0, steps u 1..R,
    * the top u R+1. Dog-leg (R even): lane A v 0..1 up from u 0 (steps 1..R/2-1), the newel v 2, the landing u R/2..R/2+1
    * across all five, lane B v 3..4 back down the u's (steps R/2+1..R, the last at u 0), the top at u -1.
    */
   private static final class Form {
      final boolean dog;
      final int rise;
      /** Step cells: {u, v, layer}. */
      final List<int[]> steps = new ArrayList<>();
      /** The landing: {u, v} at layer R/2. */
      final List<int[]> landing = new ArrayList<>();
      final List<int[]> newel = new ArrayList<>();
      /** The upper floor opened over these (u, v). */
      final List<int[]> holes = new ArrayList<>();
      final int[][] foot;
      final int[][] top;
      /** Ascent along u (+1) or back (-1) for each step. */
      final List<Integer> way = new ArrayList<>();

      /**
       * A flight of `rise` blocks; the upper floor opened over its last `open` steps under it (3: a mob stepping up from
       * the step three under the floor has its two blocks over the next, LIST-31 1c.3; 2 where that finds no room).
       */
      Form(boolean dog, int rise, int open) {
         this.dog = dog;
         this.rise = rise;
         if (!dog) {
            for (int k = 1; k <= rise; k++) {
               for (int v = 0; v < 2; v++) {
                  this.steps.add(new int[]{k, v, k});
                  this.way.add(1);
               }
            }
            for (int k = Math.max(1, rise - open); k < rise; k++) {
               this.holes.add(new int[]{k, 0});
               this.holes.add(new int[]{k, 1});
            }
            this.foot = new int[][]{{0, 0}, {0, 1}};
            this.top = new int[][]{{rise + 1, 0}, {rise + 1, 1}};
         } else {
            int h = rise / 2;
            // (Lane A's last step is a stair block at the landing's level, so one walks onto the landing without a jump.)
            for (int k = 1; k <= h; k++) {
               for (int v = 0; v < 2; v++) {
                  this.steps.add(new int[]{k, v, k});
                  this.way.add(1);
               }
            }
            for (int u = h; u <= h + 1; u++) {
               for (int v = u == h ? 2 : 0; v < 5; v++) {
                  this.landing.add(new int[]{u, v});
               }
            }
            for (int k = h + 1; k <= rise; k++) {
               int u = h - (k - h);
               for (int v = 3; v < 5; v++) {
                  this.steps.add(new int[]{u, v, k});
                  this.way.add(-1);
               }
               if (k >= rise - open && k < rise) {
                  this.holes.add(new int[]{u, 3});
                  this.holes.add(new int[]{u, 4});
               }
            }
            for (int u = 0; u < h; u++) {
               this.newel.add(new int[]{u, 2});
            }
            this.foot = new int[][]{{0, 0}, {0, 1}};
            this.top = new int[][]{{-1, 3}, {-1, 4}};
         }
      }

      /** The cells on the lower floor the flight stands on (they must be the lower room's open floor). */
      List<int[]> base() {
         List<int[]> out = new ArrayList<>();
         for (int[] s : this.steps) {
            if (!this.dog || s[1] < 2 || s[2] <= this.rise / 2 + 1) {
               out.add(new int[]{s[0], s[1]});
            }
         }
         out.addAll(this.landing);
         out.addAll(this.newel);
         out.addAll(List.of(this.foot));
         return out;
      }

      /** The cells of the upper floor the flight takes: its holes, its last steps, its top. */
      List<int[]> upper() {
         List<int[]> out = new ArrayList<>(this.holes);
         for (int[] s : this.steps) {
            if (s[2] == this.rise) {
               out.add(new int[]{s[0], s[1]});
            }
         }
         out.addAll(List.of(this.top));
         return out;
      }
   }

   /** A placement: origin, the u direction (ux, uz) and the v direction (vx, vz). */
   private static int[] at(int[] pl, int u, int v) {
      return new int[]{pl[0] + u * pl[2] + v * pl[4], pl[1] + u * pl[3] + v * pl[5]};
   }

   private static int facing(int dx, int dz) {
      return dx > 0 ? 1 : dx < 0 ? 3 : dz > 0 ? 2 : 0;
   }

   private void flight(CastlePlan.Room lo, CastlePlan.Room hi, boolean dog) {
      int rise = hi.y0() - lo.y0();
      PlanBuilder.Floor fl = this.b.grids.get(lo.floor());
      PlanBuilder.Floor fu = this.b.grids.get(hi.floor());
      int li = fl.rooms.indexOf(lo) + 1;
      int ui = fu.rooms.indexOf(hi) + 1;
      int yl = this.b.base + lo.y0();
      int yu = this.b.base + hi.y0();
      String corner = dog ? lo.id().substring(0, 2) : null;
      List<int[]> tries = new ArrayList<>();
      if (corner != null && this.stacks.containsKey(corner)) {
         tries.add(this.stacks.get(corner));
      }
      tries.addAll(this.placements(fl, li, lo));
      this.under = corner == null ? null : this.lastAt.get(corner);
      // (A flight down from a basement's room gets a stair hall where one fits (0z.9), else the parapet round its opening.)
      boolean walled = !dog && lo.floor().startsWith("B");
      int[] best = null;
      Hall hall = null;
      Form f = null;
      // (A stair hall first as before; in each pass the taller opening over the last steps first, the old one where that
      // finds no room.)
      for (int pass = walled ? 0 : 1; pass < 2 && best == null; pass++) {
         for (int open = 3; open >= 2 && best == null; open--) {
            f = new Form(dog, rise, open);
            for (int[] pl : tries) {
               List<Hall> halls = pass == 0 ? this.halls(f, pl, fu, ui, yu) : java.util.Collections.singletonList(null);
               for (Hall h : halls) {
                  if (this.fits(f, pl, fl, li, yl, fu, ui, yu, h)) {
                     best = pl;
                     hall = h;
                     break;
                  }
               }
               if (best != null) {
                  break;
               }
            }
         }
      }
      if (walled && hall == null && best != null) {
         this.unwalled.add(lo.id() + "/" + hi.id());
      }
      if (best == null) {
         this.b.faults.add("no room for the " + (dog ? "dog-leg" : "flight") + " " + lo.id() + "/" + hi.id());
         return;
      }
      if (corner != null) {
         this.stacks.putIfAbsent(corner, best);
         this.lastAt.put(corner, best);
      }
      this.build(f, best, fl, li, yl, fu, ui, yu, hall, hi.h());
      if (hall != null) {
         this.halls.add(hall);
      }
      int[] e = at(best, f.foot[0][0], f.foot[0][1]);
      int[] t = at(best, f.top[0][0], f.top[0][1]);
      this.laid.add(new Laid(dog ? "dog-leg" : "flight", lo, hi, new int[]{e[0], yl + 1, e[1]}, new int[]{t[0], yu + 1, t[1]}));
   }

   /** Every origin in the room by 8 orientations, best first: most cells against a wall, then nearest the plan's stair mark. */
   private List<int[]> placements(PlanBuilder.Floor f, int idx, CastlePlan.Room r) {
      List<int[]> out = new ArrayList<>();
      double[] mark = null;
      double far = Double.MAX_VALUE;
      double[] c = r.centre();
      for (CastlePlan.Mark m : this.p.marks) {
         if (m.floor().equals(r.floor()) && m.kind().equals("stair") && r.has((int)Math.floor(m.pt()[0]), (int)Math.floor(m.pt()[1]))) {
            double dd = Math.hypot(m.pt()[0] - c[0], m.pt()[1] - c[1]);
            if (dd < far) {
               far = dd;
               mark = m.pt();
            }
         }
      }
      int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
      List<double[]> scored = new ArrayList<>();
      for (int[] cell : r.blocks()) {
         int i = this.b.index(cell[0], cell[1]);
         if (i < 0 || f.room[i] != idx || f.wall[i]) {
            continue;
         }
         for (int[] u : dirs) {
            for (int s = -1; s <= 1; s += 2) {
               int[] pl = {cell[0], cell[1], u[0], u[1], -u[1] * s, u[0] * s};
               double walls = 0;
               // (Against walls on the v sides: the cells just outside lane edges.)
               for (int uu = 0; uu < 6; uu++) {
                  for (int vv : new int[]{-1, 5, 2}) {
                     int[] q = at(pl, uu, vv);
                     int j = this.b.index(q[0], q[1]);
                     if (j >= 0 && (f.room[j] != idx || f.wall[j])) {
                        walls++;
                     }
                  }
               }
               double near = mark == null ? 0 : Math.hypot(cell[0] + 0.5 - mark[0], cell[1] + 0.5 - mark[1]);
               scored.add(new double[]{-walls * 10 + near, pl[0], pl[1], pl[2], pl[3], pl[4], pl[5]});
            }
         }
      }
      scored.sort((x, y) -> Double.compare(x[0], y[0]));
      for (double[] s : scored) {
         out.add(new int[]{(int)s[1], (int)s[2], (int)s[3], (int)s[4], (int)s[5], (int)s[6]});
      }
      return out;
   }

   private boolean open(PlanBuilder.Floor f, int idx, int x, int z) {
      int i = this.b.index(x, z);
      return i >= 0 && f.room[i] == idx && !f.wall[i];
   }

   /**
    * The stair halls a straight flight placed so could have (none where its walls would take a door's way or a stair's
    * block): its upper-floor blocks (the opening, the last steps, the top) closed by walls on the room's open blocks round
    * them, one hall for each doorway that fits, straight on from the top first, then beside it.
    */
   private List<Hall> halls(Form f, int[] pl, PlanBuilder.Floor fu, int ui, int yu) {
      Set<Long> inside = new HashSet<>();
      List<int[]> cells = new ArrayList<>();
      for (int[] c : f.upper()) {
         int[] q = at(pl, c[0], c[1]);
         if (inside.add(PlanBuilder.key(q[0], 0, q[1]))) {
            cells.add(q);
         }
      }
      List<int[]> ring = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      for (int[] q : cells) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               int x = q[0] + dx;
               int z = q[1] + dz;
               long k = PlanBuilder.key(x, 0, z);
               if (inside.contains(k) || !seen.add(k) || !this.open(fu, ui, x, z)) {
                  continue;
               }
               // (Another stair's railing walled on up; a corner left where it is taken, the walls either side still close
               // the hall; beside the hall, a taken block or a door's way leaves no hall.)
               String was = this.used.get(PlanBuilder.key(x, yu, z));
               boolean taken = was != null && !was.equals("rail") || this.b.aprons.contains(PlanBuilder.key(x, yu, z));
               boolean corner = true;
               for (int[] sd : PlanBuilder.SIDES) {
                  corner &= !inside.contains(PlanBuilder.key(x + sd[0], 0, z + sd[1]));
               }
               if (taken && corner) {
                  continue;
               }
               if (taken) {
                  return List.of();
               }
               ring.add(new int[]{x, z});
            }
         }
      }
      List<Hall> out = new ArrayList<>();
      int r = f.rise;
      for (int[] d : new int[][]{{r + 2, 0}, {r + 2, 1}, {r + 1, -1}, {r + 1, 2}}) {
         int[] q = at(pl, d[0], d[1]);
         int[] in = at(pl, Math.min(d[0], r + 1), Math.max(0, Math.min(1, d[1])));
         int dx = q[0] - in[0];
         int dz = q[1] - in[1];
         int[] o = {q[0] + dx, q[1] + dz};
         boolean onRing = ring.stream().anyMatch(c -> c[0] == q[0] && c[1] == q[1]);
         if (!onRing || !this.open(fu, ui, o[0], o[1]) || this.used.containsKey(PlanBuilder.key(o[0], yu, o[1]))
            || inside.contains(PlanBuilder.key(o[0], 0, o[1]))) {
            continue;
         }
         List<int[]> walls = new ArrayList<>(ring.stream().filter(c -> c[0] != q[0] || c[1] != q[1]).toList());
         out.add(new Hall(walls, q, in, o, facing(dx, dz)));
      }
      return out;
   }

   /** Whether a flight fits there: its base on the lower room's free floor, its top cells on the upper room's, every door still reached. */
   private boolean fits(Form f, int[] pl, PlanBuilder.Floor fl, int li, int yl, PlanBuilder.Floor fu, int ui, int yu, Hall hall) {
      Set<Long> mine = new HashSet<>();
      for (int[] c : f.base()) {
         int[] q = at(pl, c[0], c[1]);
         String was = this.used.get(PlanBuilder.key(q[0], yl, q[1]));
         // (Over the stair below only when laid the same way, its rails and top under this one's; else a clash.)
         boolean stacked = was != null && f.dog && c[1] >= 2 && java.util.Arrays.equals(pl, this.under);
         if (!this.open(fl, li, q[0], q[1]) || this.b.aprons.contains(PlanBuilder.key(q[0], yl, q[1])) && !isFoot(f, c) || was != null && !stacked) {
            return false;
         }
         mine.add(PlanBuilder.key(q[0], yl, q[1]));
      }
      // (Lane B's cells may stand over the opening of the stair below in the same stairwell; they must still be in the room.)
      for (int[] s : f.steps) {
         int[] q = at(pl, s[0], s[1]);
         if (!this.open(fl, li, q[0], q[1])) {
            return false;
         }
      }
      for (int[] c : f.upper()) {
         int[] q = at(pl, c[0], c[1]);
         boolean top = isTop(f, c);
         if (!this.open(fu, ui, q[0], q[1]) || this.used.containsKey(PlanBuilder.key(q[0], yu, q[1]))
            || !top && this.b.aprons.contains(PlanBuilder.key(q[0], yu, q[1]))) {
            return false;
         }
      }
      // Every door of both rooms still reaches the foot and the top over the floor that is left.
      Set<Long> lowBlocked = new HashSet<>();
      for (int[] c : f.base()) {
         if (!isFoot(f, c)) {
            int[] q = at(pl, c[0], c[1]);
            lowBlocked.add(PlanBuilder.key(q[0], yl, q[1]));
         }
      }
      for (int[] o : strings(f, pl, fl, li)) {
         long k = PlanBuilder.key(o[0], yl, o[1]);
         if (this.b.aprons.contains(k)) {
            return false;
         }
         lowBlocked.add(k);
      }
      Set<Long> upBlocked = new HashSet<>();
      for (int[] c : f.holes) {
         int[] q = at(pl, c[0], c[1]);
         upBlocked.add(PlanBuilder.key(q[0], yu, q[1]));
      }
      for (int[] r : hall == null ? this.rails(f, pl, fu, ui, yu) : hall.ring()) {
         upBlocked.add(PlanBuilder.key(r[0], yu, r[1]));
      }
      int[] e = at(pl, f.foot[0][0], f.foot[0][1]);
      int[] t = at(pl, f.top[0][0], f.top[0][1]);
      return this.connected(fl, li, yl, e, lowBlocked) && this.connected(fu, ui, yu, t, upBlocked);
   }

   /** The cells beside a flight's two lowest steps where its string wall stands (the lower room's open floor only). */
   private List<int[]> strings(Form f, int[] pl, PlanBuilder.Floor fl, int li) {
      List<int[]> out = new ArrayList<>();
      int lane = f.dog ? 5 : 2;
      for (int[] s : f.steps) {
         if (s[2] > 2) {
            continue;
         }
         for (int vv : new int[]{-1, lane}) {
            if (s[1] == (vv < 0 ? 0 : lane - 1)) {
               int[] o = at(pl, s[0], vv);
               if (this.open(fl, li, o[0], o[1])) {
                  out.add(o);
               }
            }
         }
      }
      return out;
   }

   private static boolean isFoot(Form f, int[] c) {
      for (int[] q : f.foot) {
         if (q[0] == c[0] && q[1] == c[1]) {
            return true;
         }
      }
      return false;
   }

   private static boolean isTop(Form f, int[] c) {
      for (int[] q : f.top) {
         if (q[0] == c[0] && q[1] == c[1]) {
            return true;
         }
      }
      return false;
   }

   /** Whether every door apron of a room on a floor reaches a cell over the room's free floor (not used, not blocked). */
   private boolean connected(PlanBuilder.Floor f, int idx, int y, int[] from, Set<Long> blocked) {
      Set<Long> seen = new HashSet<>();
      ArrayDeque<int[]> q = new ArrayDeque<>();
      q.add(from);
      seen.add(PlanBuilder.key(from[0], y, from[1]));
      while (!q.isEmpty()) {
         int[] c = q.poll();
         for (int[] s : PlanBuilder.SIDES) {
            int x = c[0] + s[0];
            int z = c[1] + s[1];
            long k = PlanBuilder.key(x, y, z);
            if (seen.contains(k) || !this.open(f, idx, x, z) || blocked.contains(k) || this.walkless(k)) {
               continue;
            }
            seen.add(k);
            q.add(new int[]{x, z});
         }
      }
      for (int[] a : this.b.apronCells) {
         if (a[1] == y && this.open(f, idx, a[0], a[2]) && !seen.contains(PlanBuilder.key(a[0], y, a[2]))) {
            return false;
         }
      }
      return true;
   }

   /** Whether a used cell is no floor to walk on (an opening, a rail, a newel, a flight's body). */
   private boolean walkless(long k) {
      String u = this.used.get(k);
      return u != null && !u.equals("top") && !u.equals("foot");
   }

   /** The parapet round a flight's opening: the upper room's free cells beside a hole that are not the flight's own. */
   private List<int[]> rails(Form f, int[] pl, PlanBuilder.Floor fu, int ui, int yu) {
      Set<Long> own = new HashSet<>();
      for (int[] c : f.upper()) {
         int[] q = at(pl, c[0], c[1]);
         own.add(PlanBuilder.key(q[0], yu, q[1]));
      }
      List<int[]> out = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      for (int[] h : f.holes) {
         int[] q = at(pl, h[0], h[1]);
         for (int[] s : PlanBuilder.SIDES) {
            int x = q[0] + s[0];
            int z = q[1] + s[1];
            long k = PlanBuilder.key(x, yu, z);
            if (!own.contains(k) && this.open(fu, ui, x, z) && seen.add(k)) {
               out.add(new int[]{x, z});
            }
         }
      }
      return out;
   }

   private void build(Form f, int[] pl, PlanBuilder.Floor fl, int li, int yl, PlanBuilder.Floor fu, int ui, int yu, Hall hall, int high) {
      int lane = f.dog ? 5 : 2;
      for (int i = 0; i < f.steps.size(); i++) {
         int[] s = f.steps.get(i);
         int[] q = at(pl, s[0], s[1]);
         int sgn = f.way.get(i);
         int fac = facing(pl[2] * sgn, pl[3] * sgn);
         int y = yl + s[2];
         this.b.put(new ChunkWork.Block(q[0], y, q[1], Material.STAIR, Material.Shape.STAIRS, fac));
         // (Under each step: an upturned step where one can walk beneath (two clear), else solid stone to the floor.)
         if (s[2] >= 4) {
            this.b.put(new ChunkWork.Block(q[0], y - 1, q[1], Material.STAIR, Material.Shape.STAIRS_TOP, fac));
         } else {
            for (int k = 1; k < s[2]; k++) {
               this.b.put(q[0], yl + k, q[1], Material.WALL);
            }
         }
         for (int k = s[2] + 1; k <= s[2] + 2; k++) {
            this.b.put(q[0], yl + k, q[1], Material.AIR);
         }
         this.used.put(PlanBuilder.key(q[0], yl, q[1]), "step");
         if (s[2] == f.rise) {
            this.used.put(PlanBuilder.key(q[0], yu, q[1]), "top");
         }
         // A parapet beside the step where the flight's side is open (the user: stairs walled on both sides).
         for (int vv : new int[]{-1, lane}) {
            if (s[1] != (vv < 0 ? 0 : lane - 1)) {
               continue;
            }
            int[] o = at(pl, s[0], vv);
            if (this.open(fl, li, o[0], o[1]) && s[2] < f.rise) {
               // (Beside the lowest steps a wall up from the floor, a string wall; higher, the parapet alone over the floor.)
               for (int k = s[2] <= 2 ? 1 : s[2] + 1; k <= s[2] + 1; k++) {
                  this.b.put(o[0], yl + k, o[1], Material.WALL);
               }
               if (s[2] <= 2) {
                  this.used.put(PlanBuilder.key(o[0], yl, o[1]), "rail");
               }
            }
         }
      }
      if (f.dog) {
         int h = f.rise / 2;
         for (int[] c : f.landing) {
            int[] q = at(pl, c[0], c[1]);
            this.b.put(q[0], yl + h, q[1], Material.WALL);
            this.used.put(PlanBuilder.key(q[0], yl, q[1]), "landing");
            for (int k = h + 1; k <= h + 3; k++) {
               this.b.put(q[0], yl + k, q[1], Material.AIR);
            }
            // (Pillars under the landing's far corners carry it.)
            if (c[0] == h + 1 && (c[1] == 0 || c[1] == 4)) {
               for (int k = 1; k < h; k++) {
                  this.b.put(q[0], yl + k, q[1], Material.WALL);
               }
            }
         }
         for (int[] c : f.newel) {
            int[] q = at(pl, c[0], c[1]);
            for (int k = 1; k <= f.rise + 1; k++) {
               this.b.put(q[0], yl + k, q[1], Material.WALL);
            }
            this.used.put(PlanBuilder.key(q[0], yl, q[1]), "newel");
            this.used.put(PlanBuilder.key(q[0], yu, q[1]), "newel");
         }
      }
      for (int[] c : f.holes) {
         int[] q = at(pl, c[0], c[1]);
         for (int k = yu; k <= yu + 2; k++) {
            if (this.b.at(q[0], k, q[1]) == null || this.b.at(q[0], k, q[1]) != Material.STAIR) {
               this.b.put(q[0], k, q[1], Material.AIR);
            }
         }
         this.used.put(PlanBuilder.key(q[0], yu, q[1]), "hole");
      }
      if (hall == null) {
         for (int[] r : this.rails(f, pl, fu, ui, yu)) {
            this.b.put(r[0], yu + 1, r[1], Material.WALL);
            this.used.put(PlanBuilder.key(r[0], yu, r[1]), "rail");
         }
      } else {
         // The stair hall (0z.9): walls to the ceiling, a door from the top into the room, a lantern over the top.
         for (int[] r : hall.ring()) {
            for (int k = 1; k < high; k++) {
               this.b.put(r[0], yu + k, r[1], Material.WALL);
            }
            this.used.put(PlanBuilder.key(r[0], yu, r[1]), "rail");
         }
         int[] d = hall.door();
         this.b.put(new ChunkWork.Block(d[0], yu + 1, d[1], Material.DOOR_LOWER, Material.Shape.FULL, hall.facing()));
         this.b.put(new ChunkWork.Block(d[0], yu + 2, d[1], Material.DOOR_UPPER, Material.Shape.FULL, hall.facing()));
         for (int k = 3; k < high; k++) {
            this.b.put(d[0], yu + k, d[1], Material.WALL);
         }
         this.used.put(PlanBuilder.key(d[0], yu, d[1]), "top");
         for (int[] c : new int[][]{hall.in(), hall.out()}) {
            if (this.b.aprons.add(PlanBuilder.key(c[0], yu, c[1]))) {
               this.b.apronCells.add(new int[]{c[0], yu, c[1], 1});
            }
         }
         int[] t = hall.in();
         this.b.put(new ChunkWork.Block(t[0], yu + high - 1, t[1], Material.LANTERN_HANGING, Material.Shape.FULL, -1));
      }
      for (int[] c : f.foot) {
         int[] q = at(pl, c[0], c[1]);
         this.used.putIfAbsent(PlanBuilder.key(q[0], yl, q[1]), "foot");
      }
      for (int[] c : f.top) {
         int[] q = at(pl, c[0], c[1]);
         this.used.put(PlanBuilder.key(q[0], yu, q[1]), "top");
      }
   }

   // ------------------------------------------------------------------------------------------------- the grand stair

   /**
    * The grand stair, imperial, from the flights the plan draws in the stair hall: the centre flight up half the rise to
    * the half landing, a side flight each side back up to the gallery's balcony (the flight drawn on the gallery), and a
    * stone border 1 wide between the centre flight and each side flight, as high as the side flight's step beside it and
    * one more (the user's pick of 2026-10-28, "Narrower sides"). The side flights stand on upturned steps over a way
    * through to the back of the hall under the half landing; the landing rests on the hall's walls and on piers in the
    * borders' line. The gallery's floor is opened over all but its balcony, and the balcony's edge gets a parapet.
    */
   private void imperial(CastlePlan.Room lo, CastlePlan.Room hi) {
      PlanBuilder.Floor fl = this.b.grids.get(lo.floor());
      PlanBuilder.Floor fu = this.b.grids.get(hi.floor());
      int li = fl.rooms.indexOf(lo) + 1;
      int ui = fu.rooms.indexOf(hi) + 1;
      int yl = this.b.base + lo.y0();
      int yu = this.b.base + hi.y0();
      int rise = hi.y0() - lo.y0();
      int h = rise / 2;
      List<int[]> rects = new ArrayList<>();
      int[] balcony = null;
      for (CastlePlan.Shape s : this.p.shapes) {
         if (!s.kind().equals("flight") || s.polys().isEmpty()) {
            continue;
         }
         int[] r = cells(s.polys().get(0));
         int mx = (r[0] + r[2]) / 2;
         int mz = (r[1] + r[3]) / 2;
         if (s.floor().equals(lo.floor()) && lo.has(mx, mz)) {
            rects.add(r);
         } else if (s.floor().equals(hi.floor()) && hi.has(mx, mz)) {
            balcony = r;
         }
      }
      if (rects.size() != 4 || balcony == null) {
         this.b.faults.add("the grand stair is not drawn as a centre flight, a landing, two side flights and a balcony");
         return;
      }
      // (The landing is the biggest, the centre flight the one nearest it; (sx, sz) the way up the centre flight.)
      rects.sort((x, y) -> Integer.compare(area(y), area(x)));
      int[] landing = rects.get(0);
      List<int[]> rest = new ArrayList<>(rects.subList(1, 4));
      rest.sort((x, y) -> Double.compare(gap(x, landing), gap(y, landing)));
      int[] centre = rest.get(0);
      List<int[]> sides = rest.subList(1, 3);
      double dx = mid(landing, 0) - mid(centre, 0);
      double dz = mid(landing, 1) - mid(centre, 1);
      int sx = Math.abs(dx) > Math.abs(dz) ? (int)Math.signum(dx) : 0;
      int sz = sx == 0 ? (int)Math.signum(dz) : 0;
      int lowC = Integer.MAX_VALUE;
      int highS = Integer.MIN_VALUE;
      for (int[] c : cellsOf(centre)) {
         lowC = Math.min(lowC, c[0] * sx + c[1] * sz);
      }
      for (int[] c : cellsOf(sides.get(0))) {
         highS = Math.max(highS, c[0] * sx + c[1] * sz);
      }
      // Each cell's step: the centre's rows 1..h from its far end, the sides' rows h+1..rise from the landing back.
      Map<Long, Integer> step = new HashMap<>();
      Map<Long, Integer> way = new HashMap<>();
      for (int[] r : rest) {
         boolean mine = r == centre;
         for (int[] c : cellsOf(r)) {
            int proj = c[0] * sx + c[1] * sz;
            int k = mine ? proj - lowC + 1 : h + highS - proj + 1;
            if (k < (mine ? 1 : h + 1) || k > (mine ? h : rise)) {
               this.b.faults.add("the grand stair's flights are not " + h + " deep for a rise of " + rise);
               return;
            }
            if (this.open(fl, li, c[0], c[1])) {
               step.put(PlanBuilder.key(c[0], 0, c[1]), k);
               way.put(PlanBuilder.key(c[0], 0, c[1]), mine ? 1 : -1);
            }
         }
      }
      // The gallery opened over all but its balcony's rows and the side flights' last steps (they lie in its own layer);
      // where it stands over the hall's wall it keeps its floor as a ledge with a parapet, open only before a door.
      int bLow = Integer.MAX_VALUE;
      int bHigh = Integer.MIN_VALUE;
      for (int[] c : cellsOf(balcony)) {
         bLow = Math.min(bLow, c[0] * sx + c[1] * sz);
         bHigh = Math.max(bHigh, c[0] * sx + c[1] * sz);
      }
      Set<Long> holes = new HashSet<>();
      for (int[] c : hi.blocks()) {
         Integer k = step.get(PlanBuilder.key(c[0], 0, c[1]));
         int proj = c[0] * sx + c[1] * sz;
         if (!this.open(fu, ui, c[0], c[1]) || proj >= bLow && proj <= bHigh || k != null && k == rise) {
            continue;
         }
         if (this.open(fl, li, c[0], c[1])) {
            this.b.put(c[0], yu, c[1], Material.AIR);
            holes.add(PlanBuilder.key(c[0], 0, c[1]));
         } else if (!this.b.aprons.contains(PlanBuilder.key(c[0], yu, c[1]))) {
            this.b.put(c[0], yu + 1, c[1], Material.WALL);
         }
      }
      for (int[] r : rest) {
         for (int[] c : cellsOf(r)) {
            Integer k = step.get(PlanBuilder.key(c[0], 0, c[1]));
            if (k == null) {
               continue;
            }
            int sgn = way.get(PlanBuilder.key(c[0], 0, c[1]));
            int fac = facing(sx * sgn, sz * sgn);
            this.b.put(new ChunkWork.Block(c[0], yl + k, c[1], Material.STAIR, Material.Shape.STAIRS, fac));
            if (k >= 4) {
               this.b.put(new ChunkWork.Block(c[0], yl + k - 1, c[1], Material.STAIR, Material.Shape.STAIRS_TOP, fac));
            } else {
               for (int t = 1; t < k; t++) {
                  this.b.put(c[0], yl + t, c[1], Material.WALL);
               }
            }
            for (int t = k + 1; t <= k + 2; t++) {
               this.b.put(c[0], yl + t, c[1], Material.AIR);
            }
         }
      }
      // The borders: the hall's free cells in the flights' rows that no flight takes, up to the side step beside them and one.
      Set<Integer> borderAcross = new HashSet<>();
      for (int[] c : lo.blocks()) {
         int proj = c[0] * sx + c[1] * sz;
         if (proj < lowC || proj > highS || !this.open(fl, li, c[0], c[1]) || step.containsKey(PlanBuilder.key(c[0], 0, c[1]))
            || inRect(landing, c)) {
            continue;
         }
         int top = h + highS - proj + 2;
         for (int t = 1; t <= top; t++) {
            this.b.put(c[0], yl + t, c[1], Material.WALL);
         }
         borderAcross.add(c[0] * sz + c[1] * sx);
      }
      // The half landing, and piers under its far edge in the borders' line.
      int far = Integer.MIN_VALUE;
      for (int[] c : cellsOf(landing)) {
         far = Math.max(far, c[0] * sx + c[1] * sz);
      }
      for (int[] c : cellsOf(landing)) {
         if (!this.open(fl, li, c[0], c[1])) {
            continue;
         }
         this.b.put(c[0], yl + h, c[1], Material.WALL);
         for (int t = h + 1; t <= h + 3; t++) {
            this.b.put(c[0], yl + t, c[1], Material.AIR);
         }
         if (c[0] * sx + c[1] * sz == far && borderAcross.contains(c[0] * sz + c[1] * sx)) {
            for (int t = 1; t < h; t++) {
               this.b.put(c[0], yl + t, c[1], Material.WALL);
            }
         }
      }
      // The balcony's parapet along the opening.
      for (int[] c : cellsOf(balcony)) {
         if (!this.open(fu, ui, c[0], c[1])) {
            continue;
         }
         for (int[] s : PlanBuilder.SIDES) {
            if (holes.contains(PlanBuilder.key(c[0] + s[0], 0, c[1] + s[1]))) {
               this.b.put(c[0], yu + 1, c[1], Material.WALL);
               break;
            }
         }
      }
      // (The walks: from before the centre flight's middle, up each side flight, onto the balcony.)
      double across = sz != 0 ? mid(centre, 0) : mid(centre, 1);
      int[] foot = null;
      for (int[] c : cellsOf(centre)) {
         int a = sz != 0 ? c[0] : c[1];
         int fa = foot == null ? 0 : sz != 0 ? foot[0] : foot[1];
         if (c[0] * sx + c[1] * sz == lowC && (foot == null || Math.abs(a + 0.5 - across) < Math.abs(fa + 0.5 - across))) {
            foot = c;
         }
      }
      for (int[] side : sides) {
         List<int[]> tops = new ArrayList<>();
         for (int[] c : cellsOf(side)) {
            Integer k = step.get(PlanBuilder.key(c[0], 0, c[1]));
            if (k != null && k == rise) {
               tops.add(c);
            }
         }
         int[] last = tops.isEmpty() ? null : tops.get(tops.size() / 2);
         if (foot == null || last == null) {
            this.b.faults.add("the grand stair has no foot or no top");
            return;
         }
         this.laid.add(new Laid("grand stair", lo, hi, new int[]{foot[0] - sx, yl + 1, foot[1] - sz}, new int[]{last[0] - sx, yu + 1, last[1] - sz}));
      }
   }

   /** A drawn rectangle's blocks, {min x, min z, max x, max z}: the blocks whose centres lie inside it. */
   private static int[] cells(double[][] poly) {
      double[] r = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] q : poly) {
         r[0] = Math.min(r[0], q[0]);
         r[1] = Math.min(r[1], q[1]);
         r[2] = Math.max(r[2], q[0]);
         r[3] = Math.max(r[3], q[1]);
      }
      return new int[]{(int)Math.round(r[0]), (int)Math.round(r[1]), (int)Math.round(r[2]) - 1, (int)Math.round(r[3]) - 1};
   }

   private static List<int[]> cellsOf(int[] r) {
      List<int[]> out = new ArrayList<>();
      for (int x = r[0]; x <= r[2]; x++) {
         for (int z = r[1]; z <= r[3]; z++) {
            out.add(new int[]{x, z});
         }
      }
      return out;
   }

   private static boolean inRect(int[] r, int[] c) {
      return c[0] >= r[0] && c[0] <= r[2] && c[1] >= r[1] && c[1] <= r[3];
   }

   private static int area(int[] r) {
      return (r[2] - r[0] + 1) * (r[3] - r[1] + 1);
   }

   private static double mid(int[] r, int axis) {
      return (r[axis] + r[axis + 2] + 1) / 2.0;
   }

   private static double gap(int[] r, int[] o) {
      return Math.hypot(mid(r, 0) - mid(o, 0), mid(r, 1) - mid(o, 1));
   }

   // -------------------------------------------------------------------------------------------- the keep's spiral

   /**
    * The keep's stair: one spiral 2 wide from the bottom of its shaft (the treasury's floor) to the keep's lookout (the
    * user's rule, spirals 2 wide, and pick "Shaft 8x8", 2026-10-28). A square 6 x 6 in the shaft, under the keep tower
    * room's corner so it runs on up through the tower: a ring 2 wide round a newel 2 x 2, flat corner landings 2 x 2 and
    * two steps between corners, 8 up a turn, so the doors of the shaft's floors (every 8) open off one corner and the
    * tower's storeys (4 more) off the opposite one. The rest of the shaft is solid but for a way to a door; in the tower a
    * wall round the square with an opening at each storey; the lookout opened over the last turn, a parapet round it.
    */
   private void spiral(List<String> edges) {
      List<CastlePlan.Room> shaft = this.p.rooms.stream().filter(r -> r.id().startsWith("kst-")).sorted((x, y) -> Integer.compare(x.y0(), y.y0())).toList();
      CastlePlan.Room keep = this.p.by.get("keep-K");
      if (shaft.isEmpty() || keep == null) {
         this.b.faults.add("no keep stair shaft or keep tower for " + edges);
         return;
      }
      CastlePlan.Room bottom = shaft.get(0);
      CastlePlan.Room last = shaft.get(shaft.size() - 1);
      PlanBuilder.Floor fs = this.b.grids.get(bottom.floor());
      PlanBuilder.Floor fk = this.b.grids.get(keep.floor());
      int si = fs.rooms.indexOf(bottom) + 1;
      int ki = fk.rooms.indexOf(keep) + 1;
      int yb = this.b.base + bottom.y0();
      int yk = this.b.base + keep.y0();
      int top = this.b.base + this.p.keep.lookout();
      int rise = top - yb;
      final int n = 6;
      // The square: 6 x 6 of the shaft's free cells that are also the tower room's.
      int[] sq = null;
      for (int[] c : bottom.blocks()) {
         boolean all = true;
         for (int i = 0; i < n && all; i++) {
            for (int j = 0; j < n && all; j++) {
               all = this.open(fs, si, c[0] + i, c[1] + j) && this.open(fk, ki, c[0] + i, c[1] + j);
            }
         }
         if (all) {
            sq = c;
            break;
         }
      }
      if (sq == null || rise % 8 != 4) {
         this.b.faults.add("no room for the keep's spiral (a square 6 x 6 in the shaft under the tower room, the lookout 4 over a turn): " + edges);
         return;
      }
      // The shaft's doors (their sides in the shaft), and the corner they lie nearest: the spiral starts there.
      List<int[]> doors = new ArrayList<>();
      for (int[] a : this.b.apronCells) {
         for (CastlePlan.Room r : shaft) {
            if (a[1] == this.b.base + r.y0() && r.has(a[0], a[2]) && this.open(this.b.grids.get(r.floor()), this.b.grids.get(r.floor()).rooms.indexOf(r) + 1, a[0], a[2])) {
               doors.add(a);
            }
         }
      }
      int[][] corners = {{0, 0, 1, 0, 0, 1}, {n - 1, 0, 0, 1, -1, 0}, {n - 1, n - 1, -1, 0, 0, -1}, {0, n - 1, 0, -1, 1, 0}};
      int[] fr = null;
      double near = Double.MAX_VALUE;
      for (int[] k : corners) {
         double dd = 0;
         for (int[] a : doors) {
            dd += Math.hypot(a[0] - (sq[0] + k[0]), a[2] - (sq[1] + k[1]));
         }
         if (dd < near) {
            near = dd;
            fr = k;
         }
      }
      // Local (i, j) from the start corner: i along its first side, j along the other.
      int[] f0 = fr;
      int[] s0 = sq;
      java.util.function.BiFunction<Integer, Integer, int[]> cell = (i, j) -> new int[]{s0[0] + f0[0] + i * f0[2] + j * f0[4], s0[1] + f0[1] + i * f0[3] + j * f0[5]};
      List<int[]> ring = new ArrayList<>();
      Set<Long> square = new HashSet<>();
      for (int i = 0; i < n; i++) {
         for (int j = 0; j < n; j++) {
            int[] q = cell.apply(i, j);
            square.add(PlanBuilder.key(q[0], 0, q[1]));
            boolean newel = i >= 2 && i < n - 2 && j >= 2 && j < n - 2;
            if (newel) {
               for (int y = yb + 1; y <= top + 1; y++) {
                  this.b.put(q[0], y, q[1], Material.WALL);
               }
               continue;
            }
            ring.add(q);
            // (Each ring cell's level in a turn and its way up: corners flat, two steps before the next corner.)
            int lv;
            int[] up = null;
            if (j < 2 && i < 2) {
               lv = 0;
            } else if (j < 2 && i < n - 2) {
               lv = runLevel(0, i - 2, n);
               up = new int[]{f0[2], f0[3]};
            } else if (j < 2) {
               lv = 2;
            } else if (i >= n - 2 && j < n - 2) {
               lv = runLevel(2, j - 2, n);
               up = new int[]{f0[4], f0[5]};
            } else if (i >= n - 2) {
               lv = 4;
            } else if (j >= n - 2 && i >= 2) {
               lv = runLevel(4, n - 3 - i, n);
               up = new int[]{-f0[2], -f0[3]};
            } else if (j >= n - 2) {
               lv = 6;
            } else {
               lv = runLevel(6, n - 3 - j, n);
               up = new int[]{-f0[4], -f0[5]};
            }
            boolean step = up != null && (lv % 2 == 1 || isTopStep(i, j, n));
            Set<Integer> mine = new HashSet<>();
            int high = -1;
            for (int l = lv; l <= rise; l += 8) {
               int y = yb + l;
               if (step) {
                  int fac = facing(up[0], up[1]);
                  this.b.put(new ChunkWork.Block(q[0], y, q[1], Material.STAIR, Material.Shape.STAIRS, fac));
                  if (l >= 4) {
                     this.b.put(new ChunkWork.Block(q[0], y - 1, q[1], Material.STAIR, Material.Shape.STAIRS_TOP, fac));
                     mine.add(y - 1);
                  }
               } else {
                  this.b.put(q[0], y, q[1], Material.WALL);
               }
               if (l < 4) {
                  for (int t = yb + 1; t < y; t++) {
                     this.b.put(q[0], t, q[1], Material.WALL);
                     mine.add(t);
                  }
               }
               mine.add(y);
               high = l;
            }
            // No floors in the stairwell; the lookout's floor stays as a ceiling where the last turn passes low enough (three
            // under it a step is opened too: a mob going up from it to the next needs its two blocks over that next one's
            // height there, LIST-31 1c.3, the user: "needs 2 block high space for mobs to pass through").
            int clear = high >= rise - 3 ? top + 2 : top - 1;
            for (int y = yb + 1; y <= clear; y++) {
               if (!mine.contains(y)) {
                  this.b.put(q[0], y, q[1], Material.AIR);
               }
            }
         }
      }
      // The rest of the shaft solid, but for a way from each door to the square.
      Set<Long> ways = new HashSet<>();
      for (int[] a : doors) {
         int x = a[0];
         int z = a[2];
         for (int guard = 0; guard < 8 && !square.contains(PlanBuilder.key(x, 0, z)); guard++) {
            ways.add(PlanBuilder.key(x, a[1], z));
            if (x < sq[0] || x > sq[0] + n - 1) {
               x += x < sq[0] ? 1 : -1;
            } else {
               z += z < sq[1] ? 1 : -1;
            }
         }
      }
      // (Each floor of the shaft by its own grid: its walls differ where it meets rock below ground.)
      for (CastlePlan.Room r : shaft) {
         PlanBuilder.Floor fg = this.b.grids.get(r.floor());
         int ri = fg.rooms.indexOf(r) + 1;
         int y0 = this.b.base + r.y0();
         for (int[] c : r.blocks()) {
            if (!this.open(fg, ri, c[0], c[1]) || square.contains(PlanBuilder.key(c[0], 0, c[1]))) {
               continue;
            }
            for (int y = y0 + 1; y <= Math.min(y0 + r.h(), yk - 1); y++) {
               boolean way = false;
               for (int t = 1; t <= 3 && !way; t++) {
                  way = ways.contains(PlanBuilder.key(c[0], y - t, c[1]));
               }
               this.b.put(c[0], y, c[1], way ? Material.AIR : Material.WALL);
            }
         }
      }
      // In the tower: a wall round the square, an opening off the arrival corner at each storey.
      Set<Long> exits = new HashSet<>();
      for (int i = n - 2; i < n; i++) {
         for (int j = n - 2; j < n; j++) {
            int[] q = cell.apply(i, j);
            for (int[] s : PlanBuilder.SIDES) {
               exits.add(PlanBuilder.key(q[0] + s[0], 0, q[1] + s[1]));
            }
         }
      }
      int[] exit = null;
      for (int x = sq[0] - 1; x <= sq[0] + n; x++) {
         for (int z = sq[1] - 1; z <= sq[1] + n; z++) {
            if (square.contains(PlanBuilder.key(x, 0, z)) || !this.open(fk, ki, x, z)) {
               continue;
            }
            boolean gap = exits.contains(PlanBuilder.key(x, 0, z));
            for (int y = yk + 1; y < top; y++) {
               boolean open = gap && (y - yk) % this.p.keep.storey() >= 1 && (y - yk) % this.p.keep.storey() <= 3;
               this.b.put(x, y, z, open ? Material.AIR : Material.WALL);
            }
            if (gap && exit == null) {
               exit = new int[]{x, z};
            }
         }
      }
      // The lookout: a parapet round the opening over the last turn.
      for (int[] k : ring) {
         int x = k[0];
         int z = k[1];
         if (this.b.at(x, top, z) != Material.AIR) {
            continue;
         }
         for (int[] s : PlanBuilder.SIDES) {
            int ox = x + s[0];
            int oz = z + s[1];
            Material m = this.b.at(ox, top, oz);
            if (m != null && m != Material.AIR && m != Material.STAIR && !exits.contains(PlanBuilder.key(ox, 0, oz))) {
               this.b.put(ox, top + 1, oz, Material.WALL);
            }
         }
      }
      int[] head = this.caphouse(sq, n, top, exits, square, fk, ki);
      if (exit == null) {
         this.b.faults.add("no way out of the keep's spiral into the tower");
         return;
      }
      // (The walks: from each door of the shaft to the next one up, the last into the tower and up to the lookout.)
      doors.sort((x, y) -> Integer.compare(x[1], y[1]));
      for (int d = 0; d + 1 < doors.size(); d++) {
         int[] a = doors.get(d);
         int[] o = doors.get(d + 1);
         if (a[1] == o[1]) {
            continue;
         }
         this.laid.add(new Laid("spiral", room(shaft, a[1]), room(shaft, o[1]), new int[]{a[0], a[1] + 1, a[2]}, new int[]{o[0], o[1] + 1, o[2]}));
      }
      int[] hi = doors.get(doors.size() - 1);
      this.laid.add(new Laid("spiral", last, keep, new int[]{hi[0], hi[1] + 1, hi[2]}, new int[]{exit[0], yk + 1, exit[1]}));
      // (The last walk out of the stair-head room's door onto the lookout.)
      int[] out = head != null ? new int[]{head[0], top + 1, head[1]} : new int[]{exit[0], top + 1, exit[1]};
      this.laid.add(new Laid("spiral", keep, keep, new int[]{exit[0], yk + 1, exit[1]}, out));
   }

   /**
    * The stair-head room over the keep's spiral (the user's 28th list, 0z.18, "there should be a small room on the roof
    * with a door", pick Q15 "stone stair-head room"): a caphouse of the keep's stone on the blocks round the square, 4 high
    * over the lookout, its door on the wall off the arrival corner onto the walk, the newel on up under its roof, roofed in
    * the castle's roofing (a hipped roof, its eave a block out). Returns the door's outside block (on the lookout), or null
    * where no door fits (no caphouse then).
    */
   private int[] caphouse(int[] sq, int n, int top, Set<Long> exits, Set<Long> square, PlanBuilder.Floor fk, int ki) {
      int[] door = null;
      for (int x = sq[0] - 1; x <= sq[0] + n && door == null; x++) {
         for (int z = sq[1] - 1; z <= sq[1] + n && door == null; z++) {
            if (square.contains(PlanBuilder.key(x, 0, z)) || !exits.contains(PlanBuilder.key(x, 0, z)) || !this.open(fk, ki, x, z)) {
               continue;
            }
            int dx = x < sq[0] ? -1 : x > sq[0] + n - 1 ? 1 : 0;
            int dz = z < sq[1] ? -1 : z > sq[1] + n - 1 ? 1 : 0;
            if ((dx == 0) == (dz == 0)) {
               continue;
            }
            int ox = x + dx;
            int oz = z + dz;
            if (!this.b.open(x, top, z) && !this.b.open(ox, top, oz) && this.b.open(ox, top + 1, oz) && this.b.open(ox, top + 2, oz)) {
               door = new int[]{x, z, dx, dz};
            }
         }
      }
      if (door == null) {
         this.b.faults.add("no door for the keep's stair-head room on the lookout");
         return null;
      }
      // (The walls: the ring round the square, 4 high; the door 2 high in it.)
      for (int x = sq[0] - 1; x <= sq[0] + n; x++) {
         for (int z = sq[1] - 1; z <= sq[1] + n; z++) {
            if (square.contains(PlanBuilder.key(x, 0, z))) {
               continue;
            }
            for (int y = top + 1; y <= top + 4; y++) {
               boolean leaf = x == door[0] && z == door[1] && y <= top + 2;
               this.b.put(leaf ? new ChunkWork.Block(x, y, z, y == top + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, facing(door[2], door[3]))
                  : new ChunkWork.Block(x, y, z, Material.WALL));
            }
         }
      }
      // (A lantern on the railing round the stair's head: the room has no windows.)
      boolean lit = false;
      for (int x = sq[0]; x < sq[0] + n && !lit; x++) {
         for (int z = sq[1]; z < sq[1] + n && !lit; z++) {
            boolean newel = x >= sq[0] + 2 && x < sq[0] + n - 2 && z >= sq[1] + 2 && z < sq[1] + n - 2;
            if (!newel && this.b.at(x, top + 1, z) == Material.WALL && this.b.open(x, top + 2, z)) {
               this.b.put(x, top + 2, z, Material.LANTERN);
               lit = true;
            }
         }
      }
      // (The newel on up to the roof.)
      for (int x = sq[0] + 2; x < sq[0] + n - 2; x++) {
         for (int z = sq[1] + 2; z < sq[1] + n - 2; z++) {
            for (int y = top + 2; y <= top + 4; y++) {
               this.b.put(x, y, z, Material.WALL);
            }
         }
      }
      // (The roof: hipped, from an eave a block out past the walls (the wall top's level) up to a ridge capped with the
      // trim's slabs; each slope a block up per block in, twice as steep in cold lands, filled down to over the walls.)
      int pitch = this.b.pitch;
      int x0 = sq[0] - 2;
      int z0 = sq[1] - 2;
      int m = n + 4;
      this.stairHead = new int[]{x0, z0, m, top};
      for (int x = x0; x < x0 + m; x++) {
         for (int z = z0; z < z0 + m; z++) {
            int[] to = {z - z0, x0 + m - 1 - x, z0 + m - 1 - z, x - x0};
            int d = Math.min(Math.min(to[0], to[1]), Math.min(to[2], to[3]));
            int y = top + 4 + d * pitch;
            for (int j = 1; j < pitch && d > 0 && y - j > top + 4; j++) {
               this.b.put(new ChunkWork.Block(x, y - j, z, this.b.roofing));
            }
            if (2 * d >= m - 2) {
               this.b.put(new ChunkWork.Block(x, y, z, this.b.roofing));
               this.b.put(new ChunkWork.Block(x, y + 1, z, Material.ROOF_TRIM, Material.Shape.SLAB, -1));
               continue;
            }
            // (Up toward the middle, from the side nearest: WAYS 0 north, 1 east, 2 south, 3 west.)
            int up = 0;
            for (int w = 1; w < 4; w++) {
               up = to[w] < to[up] ? w : up;
            }
            this.b.put(new ChunkWork.Block(x, y, z, d == 0 ? Material.ROOF_TRIM : this.b.roofing, Material.Shape.STAIRS, (up + 2) % 4));
         }
      }
      return new int[]{door[0] + door[2], door[1] + door[3]};
   }

   /** A run's cell t (0 from its corner) of a square n wide: flat at the corner's level, the last two cells a step each. */
   private static int runLevel(int base, int t, int n) {
      int len = n - 4;
      return t < len - 2 ? base : base + t - (len - 2) + 1;
   }

   /** Whether a ring cell is a run's last cell (its second step, at the next corner's level). */
   private static boolean isTopStep(int i, int j, int n) {
      return j < 2 && i == n - 3 || i >= n - 2 && j == n - 3 || j >= n - 2 && i == 2 || i < 2 && j == 2;
   }

   private CastlePlan.Room room(List<CastlePlan.Room> shaft, int y) {
      for (CastlePlan.Room r : shaft) {
         if (this.b.base + r.y0() == y) {
            return r;
         }
      }
      return shaft.get(0);
   }

   // ----------------------------------------------------------------------------------------------------- the ladders

   /** A ladder from a room up to the loft or attic over it: against the wall nearest the plan's spot, a hole above it. */
   private void ladder(CastlePlan.Room lo, CastlePlan.Room hi, CastlePlan.Door door) {
      PlanBuilder.Floor fl = this.b.grids.get(lo.floor());
      PlanBuilder.Floor fu = this.b.grids.get(hi.floor());
      int li = fl.rooms.indexOf(lo) + 1;
      int ui = fu.rooms.indexOf(hi) + 1;
      int yl = this.b.base + lo.y0();
      int yu = this.b.base + hi.y0();
      double[] spot = door.pt() != null ? door.pt() : lo.centre();
      int[] best = null;
      double score = Double.MAX_VALUE;
      for (int[] cell : lo.blocks()) {
         if (!this.open(fl, li, cell[0], cell[1]) || !this.open(fu, ui, cell[0], cell[1])) {
            continue;
         }
         long kl = PlanBuilder.key(cell[0], yl, cell[1]);
         long ku = PlanBuilder.key(cell[0], yu, cell[1]);
         if (this.used.containsKey(kl) || this.used.containsKey(ku) || this.b.aprons.contains(kl) || this.b.aprons.contains(ku)) {
            continue;
         }
         for (int[] s : PlanBuilder.SIDES) {
            int j = this.b.index(cell[0] + s[0], cell[1] + s[1]);
            // (A wall behind it on the lower floor; the cell in front free on both floors.)
            if (j < 0 || !fl.solid(j) || !this.open(fl, li, cell[0] - s[0], cell[1] - s[1]) || !this.open(fu, ui, cell[0] - s[0], cell[1] - s[1])) {
               continue;
            }
            // (Head room over the top and the block one steps off onto: under a roof's low edge there is none.)
            boolean head = true;
            for (int y = yu + 1; y <= yu + 2; y++) {
               head &= this.b.open(cell[0], y, cell[1]) && this.b.open(cell[0] - s[0], y, cell[1] - s[1]);
            }
            if (!head) {
               continue;
            }
            double sc = Math.hypot(cell[0] + 0.5 - spot[0], cell[1] + 0.5 - spot[1]);
            if (sc < score) {
               score = sc;
               best = new int[]{cell[0], cell[1], s[0], s[1]};
            }
         }
      }
      if (best == null) {
         this.b.faults.add("no wall for the ladder " + lo.id() + "/" + hi.id());
         return;
      }
      int fac = facing(-best[2], -best[3]);
      for (int y = yl + 1; y <= yu; y++) {
         this.b.put(new ChunkWork.Block(best[0], y, best[1], Material.LADDER, Material.Shape.FULL, fac));
      }
      for (int y = yu + 1; y <= yu + 2; y++) {
         this.b.put(best[0], y, best[1], Material.AIR);
      }
      this.used.put(PlanBuilder.key(best[0], yl, best[1]), "ladder");
      this.used.put(PlanBuilder.key(best[0], yu, best[1]), "ladder");
      this.laid.add(new Laid("ladder", lo, hi, new int[]{best[0] - best[2], yl + 1, best[1] - best[3]}, new int[]{best[0] - best[2], yu + 1, best[1] - best[3]}));
   }

   // ---------------------------------------------------------------------------------------------------- the checks

   /**
    * The walk check: from each stair's foot to its top, on the blocks as built (feet in air with air over them and
    * something under; up one only onto a stair block, down one anywhere, a ladder straight up), inside its two rooms.
    */
   /**
    * The whole castle walked (the acceptance check from B4b on): from every door's side on the ground floor that is not a
    * room's (the gates, the court, the arcade) over the blocks as built, by the walk check's moves, anywhere; every door's
    * side in a room it never reaches is a fault.
    */
   List<String> reach() {
      int lo = this.b.base - 24;
      int hi = this.b.base + (this.p.house() ? this.p.levels.values().stream().mapToInt(Integer::intValue).max().orElse(0) + 12 : this.p.keep.lookout() + 4);
      Set<Long> seen = new HashSet<>();
      ArrayDeque<int[]> q = new ArrayDeque<>();
      for (int[] a : this.b.apronCells) {
         if (a[3] == 0 && a[1] == this.b.base && this.stand(a[0], a[1] + 1, a[2]) && seen.add(PlanBuilder.key(a[0], a[1] + 1, a[2]))) {
            q.add(new int[]{a[0], a[1] + 1, a[2]});
         }
      }
      while (!q.isEmpty()) {
         int[] c = q.poll();
         List<int[]> next = new ArrayList<>();
         for (int[] s : PlanBuilder.SIDES) {
            int x = c[0] + s[0];
            int z = c[2] + s[1];
            if (this.b.index(x, z) < 0) {
               continue;
            }
            next.add(new int[]{x, c[1], z});
            ChunkWork.Block up = this.b.blocks.get(PlanBuilder.key(x, c[1], z));
            if (up != null && up.shape() == Material.Shape.STAIRS) {
               next.add(new int[]{x, c[1] + 1, z});
            }
            next.add(new int[]{x, c[1] - 1, z});
         }
         if (this.b.at(c[0], c[1], c[2]) == Material.LADDER || this.b.at(c[0], c[1] + 1, c[2]) == Material.LADDER) {
            next.add(new int[]{c[0], c[1] + 1, c[2]});
         }
         if (this.b.at(c[0], c[1] - 1, c[2]) == Material.LADDER) {
            next.add(new int[]{c[0], c[1] - 1, c[2]});
         }
         for (int[] n : next) {
            if (n[1] < lo || n[1] > hi || seen.contains(PlanBuilder.key(n[0], n[1], n[2])) || !this.stand(n[0], n[1], n[2])) {
               continue;
            }
            // Down one needs the old head height free over the new cell, except down a flight (the ceiling follows it).
            ChunkWork.Block under = this.b.blocks.get(PlanBuilder.key(n[0], n[1] - 1, n[2]));
            ChunkWork.Block from = this.b.blocks.get(PlanBuilder.key(c[0], c[1] - 1, c[2]));
            boolean flight = under != null && under.shape() == Material.Shape.STAIRS || from != null && from.shape() == Material.Shape.STAIRS;
            if (n[1] < c[1] && !flight && !this.free(n[0], n[1] + 2, n[2])) {
               continue;
            }
            seen.add(PlanBuilder.key(n[0], n[1], n[2]));
            q.add(n);
         }
      }
      List<String> out = new ArrayList<>();
      for (int[] a : this.b.apronCells) {
         if (a[3] == 1 && !seen.contains(PlanBuilder.key(a[0], a[1] + 1, a[2]))) {
            int i = this.b.index(a[0], a[2]);
            String room = "?";
            for (PlanBuilder.Floor f : this.b.grids.values()) {
               if (i >= 0 && f.room[i] != 0 && this.b.base + f.rooms.get(f.room[i] - 1).y0() == a[1]) {
                  room = f.rooms.get(f.room[i] - 1).id();
               }
            }
            out.add(room + " at " + a[0] + " " + a[1] + " " + a[2]);
         }
      }
      return out;
   }

   List<String> walks() {
      List<String> out = new ArrayList<>();
      for (Laid l : this.laid) {
         if (!this.walk(l)) {
            out.add("no way up the " + l.form() + " " + l.lower().id() + "/" + l.upper().id());
         }
      }
      return out;
   }

   private boolean free(int x, int y, int z) {
      Material m = this.b.at(x, y, z);
      return m == null || m == Material.AIR || m == Material.DOOR_LOWER || m == Material.DOOR_UPPER || m == Material.LADDER || m == Material.CARPET;
   }

   private boolean stand(int x, int y, int z) {
      Material m = this.b.at(x, y - 1, z);
      return this.free(x, y, z) && this.free(x, y + 1, z) && (m != null && m != Material.AIR || this.b.at(x, y, z) == Material.LADDER);
   }

   private boolean inRooms(Laid l, int x, int z) {
      return l.lower().has(x, z) || l.upper().has(x, z);
   }

   private boolean walk(Laid l) {
      int[] goal = l.arrival();
      ArrayDeque<int[]> q = new ArrayDeque<>();
      Set<Long> seen = new HashSet<>();
      q.add(l.entry());
      seen.add(PlanBuilder.key(l.entry()[0], l.entry()[1], l.entry()[2]));
      int top = goal[1] + 1;
      int bottom = l.entry()[1] - 1;
      while (!q.isEmpty()) {
         int[] c = q.poll();
         if (c[0] == goal[0] && c[1] == goal[1] && c[2] == goal[2]) {
            return true;
         }
         List<int[]> next = new ArrayList<>();
         for (int[] s : PlanBuilder.SIDES) {
            int x = c[0] + s[0];
            int z = c[2] + s[1];
            if (!this.inRooms(l, x, z)) {
               continue;
            }
            next.add(new int[]{x, c[1], z});
            ChunkWork.Block up = this.b.blocks.get(PlanBuilder.key(x, c[1], z));
            if (up != null && up.shape() == Material.Shape.STAIRS) {
               next.add(new int[]{x, c[1] + 1, z});
            }
            next.add(new int[]{x, c[1] - 1, z});
         }
         if (this.b.at(c[0], c[1], c[2]) == Material.LADDER || this.b.at(c[0], c[1] + 1, c[2]) == Material.LADDER) {
            next.add(new int[]{c[0], c[1] + 1, c[2]});
         }
         for (int[] n : next) {
            if (n[1] < bottom || n[1] > top || !this.stand(n[0], n[1], n[2]) || !seen.add(PlanBuilder.key(n[0], n[1], n[2]))) {
               continue;
            }
            if (n[1] < c[1] && !this.free(n[0], n[1] + 2, n[2])) {
               continue;
            }
            q.add(n);
         }
      }
      return false;
   }
}
