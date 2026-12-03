/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A castle tower's stair round its wall (the user's 28th list: 0z.2, "castle tower spiral stairs should be 2 blocks in
 * width"; 0z.3, "proper fences"; 0z.4, built as the stair the user made in a market castle's gate tower, "this is how it
 * should be built"). Two wide: the outer lane the blocks along the wall (`CastleShell.wallPath`), the inner the blocks
 * just inside them. A flight from each floor to the next, a block up a step, flat where the wall turns in (the corner's
 * two by two landing, so both lanes stay level across it); the rises split about a corner as the user's are (four, the
 * landing, four); the next flight, over a whole floor (the keep's), a third of the way round the wall or more along it
 * (the user's walk along the next wall), over a floor round a well a lap on, just behind the opening the last came up
 * through (all that floor walked to): one flight a floor (the user's pick Q-F of 2026-11-05, for 1b.9 "it looks like
 * theres 2 versions of the stairs"; Q14's flights one over another, right on from the last's top, are gone). A whole
 * block under each step; a stone railing on the inner side, beside each step
 * at its height and one over it, round each floor's edge over the well and round its opening over the stair; a lantern
 * on the post at each flight's foot.
 */
final class TowerStair {
   /** A tread's kinds: a step (a stair block facing the way up), a landing (a whole block), the whole block under either. */
   static final int STEP = 0;
   static final int LANDING = 1;
   static final int UNDER = 2;

   /** The stair's blocks: 0 the outer lane's, 1 the inner's. */
   private final Map<Long, Integer> lanes = new HashMap<>();
   /** Each block's treads by height: {kind, facing (0 north to 3 west; -1 none)}. */
   private final Map<Long, TreeMap<Integer, int[]>> treads = new HashMap<>();
   /**
    * The walkways past a flight's foot (the user's pick "stacked + walkway", 2026-10-30): by block, the floor heights of a
    * ledge over the well beside the flight's first steps, so the floor it starts from is walked round it.
    */
   private final Map<Long, TreeSet<Integer>> ledges = new HashMap<>();
   /** The railing's blocks by block: their heights. */
   private final Map<Long, TreeSet<Integer>> rails = new HashMap<>();
   /** Each floor a flight comes up to: its blocks walked to from that flight's top step. */
   private final Map<Integer, Set<Long>> walked = new HashMap<>();
   /**
    * Whether the walkways past a flight's foot are laid (the pick "stacked + walkway", Q14b): they kept the floors cut by
    * the stacked flights walked round; with one flight a floor (Q-F) the floors are walked round as before.
    */
   static boolean LEDGES = false;
   /** The lanterns standing on the railing's posts at the flights' feet, by block: their heights. */
   private final Map<Long, TreeSet<Integer>> lanterns = new HashMap<>();
   /** The levels the flights climb to, the floors over the ground floor; the last the stair's top. */
   final List<Integer> tops = new ArrayList<>();

   /**
    * The stair of a tower (round or square, its middle cx, cz) whose outer lane is `path` (in the order it climbs) and
    * whose inside blocks (in it, not its wall) are `inside`, from the ground floor `floor` to `last`; `wellFloors` where
    * its upper floors leave the middle open (a well, the railing round their edges), not the keep's whole floors.
    */
   TowerStair(int[][] path, Set<Long> inside, boolean round, double cx, double cz, int floor, int last, boolean wellFloors) {
      this(path, inside, round, cx, cz, floor, storeys(floor, last), wellFloors);
   }

   /**
    * The same, its flights climbing to the floors `levels` (absolute, rising, the last the stair's top): a plan castle's
    * drum's, whose floors are a storey apart but for the one level with the curtain walk (the 28th list's 0z.23, pick Q13).
    */
   TowerStair(int[][] path, Set<Long> inside, boolean round, double cx, double cz, int floor, List<Integer> levels, boolean wellFloors) {
      int n = path.length;
      if (n < 4 || levels.isEmpty() || levels.get(0) <= floor) {
         return;
      }

      Set<Long> outer = new HashSet<>();
      for (int[] p : path) {
         outer.add(key(p[0], p[1]));
      }

      int[][] d = new int[n][];
      for (int j = 0; j < n; j++) {
         d[j] = new int[]{path[(j + 1) % n][0] - path[j][0], path[(j + 1) % n][1] - path[j][1]};
         if (Math.abs(d[j][0]) + Math.abs(d[j][1]) != 1) {
            return;
         }
      }

      // (The inner side: to the right of the way or its left, whichever more of the blocks beside the lane are inside.)
      int right = 0;
      for (int j = 0; j < n; j++) {
         right += inner(inside, outer, path[j][0] - d[j][1], path[j][1] + d[j][0]) ? 1 : 0;
         right -= inner(inside, outer, path[j][0] + d[j][1], path[j][1] - d[j][0]) ? 1 : 0;
      }

      int side = right >= 0 ? 1 : -1;
      // The inner lane: the block inward of each outer block across its way in and across its way out (one on a
      // straight), and the block between those where the wall turns out; each with the way its step faces (-1 flat).
      List<List<int[]>> inward = new ArrayList<>();
      for (int j = 0; j < n; j++) {
         int[] a = d[Math.floorMod(j - 1, n)];
         int[] na = {-a[1] * side, a[0] * side};
         int[] nb = {-d[j][1] * side, d[j][0] * side};
         List<int[]> got = new ArrayList<>();
         this.inward(got, inside, outer, path[j][0] + na[0], path[j][1] + na[1], way(a[0], a[1]));
         this.inward(got, inside, outer, path[j][0] + nb[0], path[j][1] + nb[1], way(d[j][0], d[j][1]));
         if (na[0] == -d[j][0] && na[1] == -d[j][1]) {
            this.inward(got, inside, outer, path[j][0] + na[0] + nb[0], path[j][1] + na[1] + nb[1], -1);
         }

         inward.add(got);
         this.lanes.put(key(path[j][0], path[j][1]), 0);
      }

      for (List<int[]> got : inward) {
         for (int[] q : got) {
            this.lanes.putIfAbsent(key(q[0], q[1]), 1);
         }
      }

      // The stair's units round the wall, each a block up from the last but where flat (a landing), {x, z, lane, the way
      // its step faces}. A square tower's: an outer block and those inward of it, flat where the wall turns in (a corner:
      // the block before it, it and the next, the whole two by two corner a landing level with the step before it, as the
      // user's example). A round one's: its blocks by their angle round the middle, each unit the fewest in turn with
      // blocks of both lanes (each lane a block up at a time, both level across), none flat; each step facing round the
      // curve.
      List<List<int[]>> units = new ArrayList<>();
      boolean[] flat;
      if (!round) {
         flat = new boolean[n];
         for (int j = 0; j < n; j++) {
            int[] a = d[Math.floorMod(j - 1, n)];
            int[] b = d[Math.floorMod(j - 2, n)];
            int[] c = d[(j + 1) % n];
            flat[j] = -a[1] * side == d[j][0] && a[0] * side == d[j][1] || -b[1] * side == a[0] && b[0] * side == a[1]
               || -d[j][1] * side == c[0] && d[j][0] * side == c[1];
            List<int[]> unit = new ArrayList<>();
            unit.add(new int[]{path[j][0], path[j][1], 0, way(d[j][0], d[j][1])});
            for (int[] q : inward.get(j)) {
               unit.add(new int[]{q[0], q[1], 1, q[2]});
            }

            units.add(unit);
         }
      } else {
         double a0 = angle(path[0][0], path[0][1], cx, cz);
         int turn = Math.sin(angle(path[1][0], path[1][1], cx, cz) - a0) >= 0.0 ? 1 : -1;
         List<int[]> all = new ArrayList<>();
         for (Map.Entry<Long, Integer> e : this.lanes.entrySet()) {
            int x = (int)(e.getKey() >> 32);
            int z = (int)(long)e.getKey();
            double t = angle(x, z, cx, cz);
            all.add(new int[]{x, z, e.getValue(), way(-Math.sin(t) * turn, Math.cos(t) * turn)});
         }

         all.sort(java.util.Comparator.<int[]>comparingDouble(q -> Math.floorMod(Math.round((angle(q[0], q[1], cx, cz) - a0) * turn * 1.0e6),
            Math.round(2.0e6 * Math.PI))).thenComparingInt(q -> q[2]));
         List<int[]> unit = new ArrayList<>();
         boolean[] has = new boolean[2];
         for (int[] q : all) {
            unit.add(q);
            has[q[2]] = true;
            if (has[0] && has[1]) {
               units.add(unit);
               unit = new ArrayList<>();
               has = new boolean[2];
            }
         }

         if (!unit.isEmpty() && !units.isEmpty()) {
            units.get(units.size() - 1).addAll(unit);
         }

         flat = new boolean[units.size()];
      }

      int u = units.size();
      if (u < 4) {
         return;
      }

      this.tops.addAll(levels);
      // The flights: each from where the last ended, over a whole floor a third of the way round or more along it first
      // (the user's walk along the next wall); over a floor round a well a lap on, its foot just behind the opening the
      // last came up through, so all that floor is walked to from the last's top (else that opening and the next
      // flight's first steps cut it in two, a doorway in the far part not reached). (Back as it was before the user's
      // pick Q14, flights one over another right on from the last's top: the pick Q-F, "One flight a floor", 1b.9.)
      int gap = (u + 2) / 3;
      int from = 0;
      int base = floor;
      for (int f = 0; f < this.tops.size(); f++) {
         int top = this.tops.get(f);
         int level = base;
         boolean foot = true;
         int s = f == 0 ? start(flat, 0, top - base) : wellFloors ? this.late(units, flat, from, base, top) : -1;
         s = s < 0 ? start(flat, from + gap, top - base) : s;
         // (A lap round with no rise: a wall all corners, no stair.)
         for (int k = s; level < top && k < s + 4 * u; k++) {
            int j = k % u;
            level += flat[j] ? 0 : 1;
            from = k + 1;
            if (level == base) {
               continue;
            }

            for (int[] q : units.get(j)) {
               boolean landing = flat[j] || q[3] < 0;
               this.tread(q[0], q[1], level, landing ? LANDING : STEP, landing ? -1 : q[3], base);
               // (The railing's post inward of the flight's first step, a lantern on it: the user's.)
               if (foot && !landing && q[2] == 1) {
                  int[] w = {q[3] == 1 ? 1 : q[3] == 3 ? -1 : 0, q[3] == 2 ? 1 : q[3] == 0 ? -1 : 0};
                  int px = q[0] - w[1] * side;
                  int pz = q[1] + w[0] * side;
                  if (inside.contains(key(px, pz)) && !this.lanes.containsKey(key(px, pz))) {
                     this.lanterns.computeIfAbsent(key(px, pz), b -> new TreeSet<>()).add(level + 1);
                     foot = false;
                  }
               }
            }

            foot &= flat[j];
         }

         // (Over a floor round a well, the flight starts on the floor and its first steps (under four up) take both lanes:
         // a ledge at the floor's height on the well's blocks inward of them, from the unit before its foot to the first a
         // head's height up, so the floor is walked round its foot.)
         if (LEDGES && wellFloors && f > 0) {
            Set<Long> walk = new HashSet<>();
            int lv = base;
            boolean done = false;
            for (int k = s - 1; k < from && !done; k++) {
               int j = Math.floorMod(k, u);
               lv += k >= s && !flat[j] ? 1 : 0;
               done = lv >= base + 4;
               for (int[] q : units.get(j)) {
                  for (int[] w : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                     long b = key(q[0] + w[0], q[1] + w[1]);
                     if (q[2] == 1 && inside.contains(b) && !this.lanes.containsKey(b)) {
                        walk.add(b);
                     }
                  }
               }
            }

            // (Side by side all along: round a round tower's curve two of them meet only at a corner; the block beside both.)
            for (long a : new ArrayList<>(walk)) {
               int ax = (int)(a >> 32);
               int az = (int)a;
               for (int[] dg : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                  long p = key(ax + dg[0], az);
                  long q = key(ax, az + dg[1]);
                  if (!walk.contains(key(ax + dg[0], az + dg[1])) || walk.contains(p) || walk.contains(q)) {
                     continue;
                  }
                  if (inside.contains(p) && !this.lanes.containsKey(p)) {
                     walk.add(p);
                  } else if (inside.contains(q) && !this.lanes.containsKey(q)) {
                     walk.add(q);
                  }
               }
            }

            for (long b : walk) {
               this.ledges.computeIfAbsent(b, t -> new TreeSet<>()).add(base);
            }
         }

         base = top;
      }

      // The railing: beside every step and landing, at its height and one over; round each floor's edge over the well
      // (not the stair's top, a whole floor), at the floor's height and one over.
      for (Map.Entry<Long, TreeMap<Integer, int[]>> e : this.treads.entrySet()) {
         for (Map.Entry<Integer, int[]> t : e.getValue().entrySet()) {
            if (t.getValue()[0] != UNDER) {
               this.rail(inside, e.getKey(), t.getKey());
            }
         }
      }

      for (int i = 0; wellFloors && i < this.tops.size() - 1; i++) {
         int y = this.tops.get(i);
         for (long b : this.lanes.keySet()) {
            if (!this.near((int)(b >> 32), (int)b, y - 3, y)) {
               this.rail(inside, b, y);
            }
         }
      }

      // Round each floor's opening over the flight up to it (a block open there, a step within three under it), on every
      // block beside it clear of the stair from three under to two over and not beside its top step (the way off it): at
      // the floor's height and one over (its far side and its back, the keep's whole floors too; 0z.3, "missing on alot
      // areas").
      int[][] four = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int y : this.tops) {
         for (long h : this.treads.keySet()) {
            TreeMap<Integer, int[]> at = this.treads.get(h);
            if (at.containsKey(y) || !this.near((int)(h >> 32), (int)h, y - 3, y - 1)) {
               continue;
            }

            for (int[] w : four) {
               int x = (int)(h >> 32) + w[0];
               int z = (int)h + w[1];
               boolean off = false;
               for (int[] v : four) {
                  int[] t = this.treads(x + v[0], z + v[1]).get(y);
                  off |= t != null && t[0] != UNDER;
               }

               if (inside.contains(key(x, z)) && !off && !this.near(x, z, y - 3, y + 2)) {
                  TreeSet<Integer> ys = this.rails.computeIfAbsent(key(x, z), q -> new TreeSet<>());
                  ys.add(y);
                  ys.add(y + 1);
               }
            }
         }
      }

      // (The walkways: a railing on their open side, none on them over their floor to two up.)
      for (Map.Entry<Long, TreeSet<Integer>> e : this.ledges.entrySet()) {
         for (int y : e.getValue()) {
            this.rail(inside, e.getKey(), y);
         }
      }

      for (Map.Entry<Long, TreeSet<Integer>> e : this.ledges.entrySet()) {
         TreeSet<Integer> ys = this.rails.get(e.getKey());
         for (int y : e.getValue()) {
            if (ys != null) {
               ys.subSet(y, true, y + 2, true).clear();
            }
         }
      }

      // (A flight's foot post on a walkway: none there, the walkway clear; its lantern on the walkway's railing beside it.)
      for (Map.Entry<Long, TreeSet<Integer>> e : new ArrayList<>(this.lanterns.entrySet())) {
         int ex = (int)(e.getKey() >> 32);
         int ez = (int)(long)e.getKey();
         for (int y : new ArrayList<>(e.getValue())) {
            if (!this.ledges(ex, ez).contains(y - 2)) {
               continue;
            }

            e.getValue().remove(y);
            long to = -1L;
            for (int r = 1; r <= 2 && to == -1L; r++) {
               for (int dx = -r; dx <= r && to == -1L; dx++) {
                  for (int dz = -r; dz <= r && to == -1L; dz++) {
                     long nb = key(ex + dx, ez + dz);
                     TreeSet<Integer> ys = this.rails.get(nb);
                     if (Math.abs(dx) + Math.abs(dz) <= r && ys != null && ys.contains(y - 2) && ys.contains(y - 1) && !this.ledges(ex + dx, ez + dz).contains(y - 2)) {
                        to = nb;
                     }
                  }
               }
            }

            if (to != -1L) {
               this.lanterns.computeIfAbsent(to, q -> new TreeSet<>()).add(y);
            }
         }
      }

      this.lanterns.values().removeIf(Set::isEmpty);
      for (Map.Entry<Long, TreeSet<Integer>> e : this.lanterns.entrySet()) {
         this.rails.computeIfAbsent(e.getKey(), q -> new TreeSet<>()).removeAll(e.getValue());
      }

      // What of each floor a flight comes up to is walked to from its top step: its floor blocks (the lanes; a whole
      // floor's all, the top's too) side by side from there, with head room and no railing.
      for (int y : this.tops) {
         boolean whole = !wellFloors || y == this.tops.get(this.tops.size() - 1);
         Set<Long> got = new HashSet<>();
         ArrayDeque<Long> next = new ArrayDeque<>();
         for (Map.Entry<Long, TreeMap<Integer, int[]>> e : this.treads.entrySet()) {
            int[] t = e.getValue().get(y);
            if (t != null && t[0] != UNDER && got.add(e.getKey())) {
               next.add(e.getKey());
            }
         }

         // (A walkway beside the next flight's first steps, a block or two up from the top step: stepped down onto from
         // them; round a round tower's curve the first step is not beside the well, the second is.)
         for (Map.Entry<Long, TreeSet<Integer>> e : this.ledges.entrySet()) {
            int x = (int)(e.getKey() >> 32);
            int z = (int)(long)e.getKey();
            boolean beside = false;
            for (int[] w : four) {
               for (int up = 1; up <= 2; up++) {
                  int[] t = this.treads(x + w[0], z + w[1]).get(y + up);
                  beside |= t != null && t[0] != UNDER;
               }
            }
            if (e.getValue().contains(y) && beside && got.add(e.getKey())) {
               next.add(e.getKey());
            }
         }

         while (!next.isEmpty()) {
            long b = next.poll();
            for (int[] w : four) {
               int x = (int)(b >> 32) + w[0];
               int z = (int)b + w[1];
               long q = key(x, z);
               if (inside.contains(q) && (whole || this.lanes.containsKey(q) || this.ledges(x, z).contains(y)) && !this.near(x, z, y - 3, y + 2) && !this.rails(x, z).contains(y + 1)
                  && got.add(q)) {
                  next.add(q);
               }
            }
         }

         this.walked.put(y, got);
      }
   }

   /** The first unit from `from` on where a flight of `rises` starts split about a corner (its middle rise just before a landing); failing that, the first rise. */
   /**
    * The last unit a lap on from `from` (the block after a flight's top step) where the next flight, from `base` to
    * `top`, can start: its foot on that floor (none of the opening that flight came up through) and every one of its
    * steps four or more from any step already laid on its block (none taken away, as a notch in the wall would have it),
    * split about a corner as `start`'s if one is; failing that, the last such rise; -1 if none.
    */
   private int late(List<List<int[]>> units, boolean[] flat, int from, int base, int top) {
      int n = flat.length;
      int last = -1;
      for (int s = from + n - 2; s > from; s--) {
         if (flat[s % n] || !this.clear(units, flat, s, base, top)) {
            continue;
         }

         last = last < 0 ? s : last;
         int k = s;
         for (int count = 0; count < (top - base + 1) / 2; k++) {
            count += flat[k % n] ? 0 : 1;
         }

         if (flat[k % n]) {
            return s;
         }
      }

      return last;
   }

   /** Whether a flight from unit `s` (`base` to `top`) stands on the floor at its foot and keeps four from every step laid. */
   private boolean clear(List<List<int[]>> units, boolean[] flat, int s, int base, int top) {
      int u = units.size();
      for (int[] q : units.get(s % u)) {
         if (this.near(q[0], q[1], base - 3, base)) {
            return false;
         }
      }

      int level = base;
      for (int k = s; level < top && k < s + 4 * u; k++) {
         level += flat[k % u] ? 0 : 1;
         if (level == base) {
            continue;
         }

         for (int[] q : units.get(k % u)) {
            TreeMap<Integer, int[]> at = this.treads.get(key(q[0], q[1]));
            for (int[] t : at == null ? List.<int[]>of() : at.subMap(level - 3, true, level + 3, true).values()) {
               if (t[0] != UNDER) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   private static int start(boolean[] flat, int from, int rises) {
      int n = flat.length;
      int first = -1;
      for (int s = from; s < from + n; s++) {
         if (flat[s % n]) {
            continue;
         }

         first = first < 0 ? s : first;
         int k = s;
         for (int count = 0; count < (rises + 1) / 2; k++) {
            count += flat[k % n] ? 0 : 1;
         }

         if (flat[k % n]) {
            return s;
         }
      }

      return first < 0 ? from : first;
   }

   /** A block's angle round a tower's middle. */
   private static double angle(int x, int z, double cx, double cz) {
      return Math.atan2(z + 0.5 - cz, x + 0.5 - cx);
   }

   /** An inner lane's block of an outer one, if it is inside and off the outer lane: {x, z, the way its step faces}. */
   private void inward(List<int[]> got, Set<Long> inside, Set<Long> outer, int x, int z, int facing) {
      if (!inner(inside, outer, x, z)) {
         return;
      }

      for (int[] q : got) {
         if (q[0] == x && q[1] == z) {
            return;
         }
      }

      got.add(new int[]{x, z, facing});
   }

   private static boolean inner(Set<Long> inside, Set<Long> outer, int x, int z) {
      return inside.contains(key(x, z)) && !outer.contains(key(x, z));
   }

   /**
    * A tread on a block at a height (the flight's from `base`): a step met again at its height stays a step (the inner
    * corner's, before its landing); one within three of another keeps the higher (no step in another's head room); the
    * block under a step whole where it stands over the flight's floor.
    */
   private void tread(int x, int z, int y, int kind, int facing, int base) {
      TreeMap<Integer, int[]> at = this.treads.computeIfAbsent(key(x, z), q -> new TreeMap<>());
      int[] was = at.get(y);
      if (was != null && was[0] != UNDER) {
         if (was[0] == LANDING && kind == STEP) {
            at.put(y, new int[]{kind, facing});
            if (y - 1 > base) {
               at.putIfAbsent(y - 1, new int[]{UNDER, -1});
            }
         }

         return;
      }

      for (int k = y + 1; k <= y + 3; k++) {
         if (at.containsKey(k) && at.get(k)[0] != UNDER) {
            return;
         }
      }

      for (int k = y - 3; k <= y - 1; k++) {
         if (at.containsKey(k) && at.get(k)[0] != UNDER) {
            at.remove(k);
            if (at.containsKey(k - 1) && at.get(k - 1)[0] == UNDER) {
               at.remove(k - 1);
            }
         }
      }

      at.put(y, new int[]{kind, facing});
      // (Not under a landing: the user's is a single block thick.)
      if (kind == STEP && y - 1 > base && !at.containsKey(y - 1)) {
         at.put(y - 1, new int[]{UNDER, -1});
      }
   }

   /**
    * The railing round a stair block's tread at a height: on each block beside it off the stair, inside (side by side
    * only: wall posts meeting at a corner leave no way between them, and a small round tower keeps a well).
    */
   private void rail(Set<Long> inside, long b, int y) {
      int x = (int)(b >> 32);
      int z = (int)b;
      for (int[] w : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
         long q = key(x + w[0], z + w[1]);
         if (inside.contains(q) && !this.lanes.containsKey(q)) {
            TreeSet<Integer> ys = this.rails.computeIfAbsent(q, k -> new TreeSet<>());
            ys.add(y);
            ys.add(y + 1);
         }
      }
   }

   /**
    * Another stair's blocks added to this one's (the desert keep's: its stair round the wall to the top storey, then the
    * dome's own up into the dome, 0z.18), as one stair to the tower's columns; this one's kept where both have a block.
    */
   void add(TowerStair o) {
      o.lanes.forEach(this.lanes::putIfAbsent);
      o.treads.forEach((k, v) -> this.treads.computeIfAbsent(k, q -> new TreeMap<>()).putAll(v));
      o.rails.forEach((k, v) -> this.rails.computeIfAbsent(k, q -> new TreeSet<>()).addAll(v));
      o.ledges.forEach((k, v) -> this.ledges.computeIfAbsent(k, q -> new TreeSet<>()).addAll(v));
      o.walked.forEach(this.walked::putIfAbsent);
      o.lanterns.forEach((k, v) -> this.lanterns.computeIfAbsent(k, q -> new TreeSet<>()).addAll(v));
      for (int y : o.tops) {
         if (!this.tops.contains(y)) {
            this.tops.add(y);
         }
      }

      Collections.sort(this.tops);
   }

   /** A block's lane on the stair: 0 the outer (along the wall), 1 the inner, -1 off it. */
   int lane(int x, int z) {
      return this.lanes.getOrDefault(key(x, z), -1);
   }

   /** Whether the stair has anything on a block (a step, a landing or the block under one) from y0 to y1. */
   boolean near(int x, int z, int y0, int y1) {
      TreeMap<Integer, int[]> at = this.treads.get(key(x, z));
      if (at == null) {
         return false;
      }

      Integer y = at.ceilingKey(y0);
      return y != null && y <= y1;
   }

   /**
    * Whether a block's only stair at a floor y (three under it to two over it) is a tread level with the floor, its landing
    * or the flight's top step: walked on as the floor is, a doorway's inside when no clearer block has one (0z.2, Q14).
    */
   boolean landing(int x, int z, int y) {
      TreeMap<Integer, int[]> at = this.treads.get(key(x, z));
      if (at == null || !at.containsKey(y) || at.get(y)[0] == UNDER) {
         return false;
      }

      for (int k = y - 3; k <= y + 2; k++) {
         if (k != y && at.containsKey(k) && at.get(k)[0] != UNDER) {
            return false;
         }
      }

      return !at.containsKey(y + 1) && !at.containsKey(y + 2);
   }

   /** A tower's floors over its ground floor `floor`, a storey apart (none within 4 under the top), and its top `last`. */
   private static List<Integer> storeys(int floor, int last) {
      List<Integer> got = new ArrayList<>();
      if (last <= floor) {
         return got;
      }

      for (int y = floor + PolygonCastle.STOREY; last - y >= 4; y += PolygonCastle.STOREY) {
         got.add(y);
      }

      got.add(last);
      return got;
   }

   /** A block's treads by height: {kind, facing}. */
   Map<Integer, int[]> treads(int x, int z) {
      return this.treads.getOrDefault(key(x, z), new TreeMap<>());
   }

   /** The heights of a walkway's floor on a block (over the well beside a flight's foot). */
   Set<Integer> ledges(int x, int z) {
      Set<Integer> ys = this.ledges.get(key(x, z));
      return ys == null ? Collections.emptySet() : ys;
   }

   /** The railing's heights on a block. */
   Set<Integer> rails(int x, int z) {
      Set<Integer> ys = this.rails.get(key(x, z));
      return ys == null ? Collections.emptySet() : ys;
   }

   /** Whether a floor block at a height is walked to from the stair's top step there (on a floor no flight comes up to, yes). */
   boolean reached(int x, int z, int y) {
      Set<Long> got = this.walked.get(y);
      return got == null || got.contains(key(x, z));
   }

   /** The heights of the lanterns on a railing's post on a block. */
   Set<Integer> lanterns(int x, int z) {
      Set<Integer> ys = this.lanterns.get(key(x, z));
      return ys == null ? Collections.emptySet() : ys;
   }

   /** The way (0 north to 3 west) of a one-block step, or the nearest to a direction. */
   private static int way(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? 1 : 3 : dz > 0 ? 2 : 0;
   }

   static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
