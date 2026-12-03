/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Castles v2, furnishing the built plans (B6, the user's picks "build": our furniture; "B6": the references' R-9..R-12
 * now, rooms with no kit lit only). Each room is read as a {@link Space}: its free floor, a lane kept clear between its
 * doors and stairs, the blocks along its walls (and which walls have glass); the kits stand on the free floor off the
 * lane, then every room is lit and checked for dark corners (a fault: mobs would spawn there).
 */
final class PlanFurnish {
   /** Lit enough: no free block farther than this from a light (a lantern's light still 15 - 12 = 3 there). */
   static final int DARK = 12;
   /** How far one hanging light is counted to reach when placing them. */
   private static final int REACH = 8;

   final PlanBuilder b;
   final List<String> faults = new ArrayList<>();
   /** Set pieces to look at close up (the bench's renders): a name, its anchor block at the floor and the way into the room. */
   final Map<String, int[]> marks = new java.util.LinkedHashMap<>();
   /** The armour stands set in each dressing room (picks PN-15: at least 10). */
   final Map<String, Integer> stands = new java.util.LinkedHashMap<>();
   /** Each furnished room's space, by its id. */
   final Map<String, Space> spaces = new HashMap<>();

   PlanFurnish(PlanBuilder b) {
      this.b = b;
   }

   /** A room's floor as the furniture sees it. Blocks are key(x, 0, z). */
   final class Space {
      final CastlePlan.Room r;
      /** The floor block's level, and the height to the floor over it. */
      final int y;
      final int h;
      /** Floor with two free blocks over it. */
      final Set<Long> free = new LinkedHashSet<>();
      /** The way between the doors and stairs, and one block either side: nothing stands there. */
      final Set<Long> lane = new HashSet<>();
      /** Free blocks against a wall, and the way from the wall into the room. */
      final Map<Long, Integer> wall = new HashMap<>();
      /** Those of them before glass. */
      final Set<Long> glass = new HashSet<>();
      /** Blocks the furniture has taken. */
      final Set<Long> taken = new HashSet<>();
      /** The ways in: door aprons and stair feet and heads. */
      final List<int[]> ways = new ArrayList<>();

      Space(PlanBuilder.Floor f, CastlePlan.Room r, int storey, int h) {
         this.r = r;
         this.y = PlanFurnish.this.b.base + r.y0() + storey;
         this.h = h;
         int ri = f.rooms.indexOf(r) + 1;
         PlanBuilder bb = PlanFurnish.this.b;
         for (int[] c : r.blocks()) {
            int i = bb.index(c[0], c[1]);
            if (i < 0 || f.room[i] != ri || f.wall[i]) {
               continue;
            }
            Material under = bb.at(c[0], this.y, c[1]);
            if (under != null && under != Material.AIR && bb.open(c[0], this.y + 1, c[1]) && bb.open(c[0], this.y + 2, c[1])) {
               this.free.add(PlanBuilder.key(c[0], 0, c[1]));
            }
         }
         List<int[]> ways = this.ways;
         for (long k : this.free) {
            int x = x(k);
            int z = z(k);
            if (bb.aprons.contains(PlanBuilder.key(x, this.y, z))) {
               ways.add(new int[]{x, z});
            }
            for (int[] sd : PlanBuilder.SIDES) {
               int nx = x + sd[0];
               int nz = z + sd[1];
               Material m = bb.at(nx, this.y + 1, nz);
               if (!this.free.contains(PlanBuilder.key(nx, 0, nz)) && m != null && m != Material.AIR && m != Material.DOOR_LOWER) {
                  this.wall.putIfAbsent(k, PlanBuilder.facing(-sd[0], -sd[1]));
                  if (bb.at(nx, this.y + 2, nz) == Material.WINDOW) {
                     this.glass.add(k);
                  }
               }
            }
         }
         // (A stair's foot or head in the room is a way in too: the free block beside its first or last step.)
         for (PlanStairs.Laid l : bb.stairs.laid) {
            for (int[] e : new int[][]{l.entry(), l.arrival()}) {
               if (e[1] - 1 == this.y && this.free.contains(PlanBuilder.key(e[0], 0, e[2]))) {
                  ways.add(new int[]{e[0], e[2]});
               }
            }
         }
         this.lanes(ways);
      }

      /** The shortest ways over the free floor from the first way in to every other, widened by a block each side. */
      private void lanes(List<int[]> ways) {
         this.lanes(ways, Set.of());
      }

      /** As lanes, the ways drawn again preferring the `cheap` blocks (a chapel's aisle): the others cost 4 a step. */
      void lanes(List<int[]> ways, Set<Long> cheap) {
         this.lane.clear();
         if (ways.isEmpty()) {
            return;
         }
         Map<Long, Long> from = new HashMap<>();
         if (cheap.isEmpty()) {
            ArrayDeque<Long> bq = new ArrayDeque<>();
            long st = PlanBuilder.key(ways.get(0)[0], 0, ways.get(0)[1]);
            from.put(st, st);
            bq.add(st);
            while (!bq.isEmpty()) {
               long k = bq.poll();
               for (int[] sd : PlanBuilder.SIDES) {
                  long n = PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]);
                  if (this.free.contains(n) && from.putIfAbsent(n, k) == null) {
                     bq.add(n);
                  }
               }
            }
         }
         Map<Long, Integer> cost = new HashMap<>();
         java.util.PriorityQueue<long[]> q = new java.util.PriorityQueue<>((a, c) -> Long.compare(a[1], c[1]));
         long start = PlanBuilder.key(ways.get(0)[0], 0, ways.get(0)[1]);
         from.putIfAbsent(start, start);
         cost.put(start, 0);
         q.add(new long[]{start, 0});
         while (!cheap.isEmpty() && !q.isEmpty()) {
            long[] e = q.poll();
            long k = e[0];
            if (e[1] > cost.get(k)) {
               continue;
            }
            for (int[] sd : PlanBuilder.SIDES) {
               long n = PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]);
               int c = (int)e[1] + (cheap.contains(n) ? 1 : 4);
               if (this.free.contains(n) && c < cost.getOrDefault(n, Integer.MAX_VALUE)) {
                  cost.put(n, c);
                  from.put(n, k);
                  q.add(new long[]{n, c});
               }
            }
         }
         Set<Long> path = new HashSet<>();
         for (int[] w : ways) {
            long k = PlanBuilder.key(w[0], 0, w[1]);
            path.add(k);
            while (from.containsKey(k) && from.get(k) != k) {
               k = from.get(k);
               path.add(k);
            }
            path.add(k);
         }
         for (long k : path) {
            this.lane.add(k);
            for (int[] sd : PlanBuilder.SIDES) {
               long n = PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]);
               if (this.free.contains(n)) {
                  this.lane.add(n);
               }
            }
         }
      }

      /** Free, off the lane and not yet taken: furniture may stand here. */
      boolean spare(int x, int z) {
         long k = PlanBuilder.key(x, 0, z);
         return this.free.contains(k) && !this.lane.contains(k) && !this.taken.contains(k);
      }
   }

   static int x(long k) {
      return (int)(k >> 38);
   }

   static int z(long k) {
      return (int)(k << 38 >> 38);
   }

   /** Every room's space, its kit, then its lights; the dark check last. */
   void lay() {
      for (String key : this.b.floors()) {
         PlanBuilder.Floor f = this.b.grids.get(key);
         for (CastlePlan.Room r : f.rooms) {
            if (List.of("void", "yard", "extra").contains(r.status()) || r.poly() == null && r.circle() == null) {
               continue;
            }
            // (The keep tower's room is one per storey.)
            int h = r.id().equals("keep-K") ? this.b.p.keep.storey() : r.h();
            for (int st = 0; st + h <= r.h(); st += h) {
               this.spaces.put(st == 0 ? r.id() : r.id() + "@" + st, new Space(f, r, st, h));
            }
         }
      }
      for (Space s : this.spaces.values()) {
         if (s.r.status().equals("open")) {
            this.kit(s);
         }
      }
      for (Space s : this.spaces.values()) {
         this.light(s);
      }
      for (Space s : this.spaces.values()) {
         this.darkCheck(s);
      }
   }

   /** The ways by facing: 0 north (-z), 1 east, 2 south, 3 west. */
   static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** A piece's place: its anchor block against a wall, and the way from the wall into the room. */
   record Spot(int x, int z, int in) {
      /** The block `along` to the side (the way after `in`, clockwise) and `depth` into the room. */
      int[] at(int along, int depth) {
         int[] a = WAYS[(this.in + 1) % 4];
         int[] d = WAYS[this.in];
         return new int[]{this.x + a[0] * along + d[0] * depth, this.z + a[1] * along + d[1] * depth};
      }
   }

   /**
    * The first place against a wall where a piece's blocks ({along, depth} from its anchor) are all spare, the anchor and
    * every block of depth 0 against a wall (before glass only if `glass`); null if none. The blocks are taken.
    */
   private Spot fit(Space s, int[][] cells, boolean glass) {
      return this.fit(s, cells, glass, false);
   }

   /** As fit, the place nearest the room's middle if `centred` (a piece in the middle of its wall), else the first. */
   private Spot fit(Space s, int[][] cells, boolean glass, boolean centred) {
      double mx = 0.0;
      double mz = 0.0;
      for (long k : s.free) {
         mx += x(k) / (double)s.free.size();
         mz += z(k) / (double)s.free.size();
      }
      Spot best = null;
      double far = Double.MAX_VALUE;
      for (Map.Entry<Long, Integer> w : s.wall.entrySet()) {
         Spot sp = new Spot(x(w.getKey()), z(w.getKey()), w.getValue());
         boolean ok = true;
         for (int[] c : cells) {
            int[] q = sp.at(c[0], c[1]);
            long k = PlanBuilder.key(q[0], 0, q[1]);
            ok = s.spare(q[0], q[1]) && (c[1] != 0 || s.wall.getOrDefault(k, -1) == sp.in() && (glass || !s.glass.contains(k)));
            if (!ok) {
               break;
            }
         }
         double dd = Math.hypot(sp.x() - mx, sp.z() - mz);
         if (ok && dd < far) {
            best = sp;
            far = dd;
            if (!centred) {
               break;
            }
         }
      }
      if (best != null) {
         for (int[] c : cells) {
            int[] q = best.at(c[0], c[1]);
            s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
         }
      }
      return best;
   }

   private void put(int x, int y, int z, Material m, Material.Shape sh, int facing) {
      this.b.put(new ChunkWork.Block(x, y, z, m, sh, facing));
   }

   /** The room's kit by what it is (the references' R-9..R-12); rooms with none are lit only (the user's pick). */
   private void kit(Space s) {
      String id = s.r.id();
      if (List.of("hall", "throne", "solar", "bed", "sguest", "study", "library", "shall", "gchamber").contains(id) || id.startsWith("guest")) {
         this.fireplace(s);
      }
      // (R-11: the walls in three bands, paintings on the middle one, in the halls and the lords' and guests' rooms.)
      if (banded(id)) {
         this.bands(s);
      }
      if (id.equals("hall") || id.equals("shall")) {
         this.tables(s, id.equals("hall"));
      } else if (id.equals("throne")) {
         this.throne(s);
      }
      if (id.equals("bed")) {
         this.fourPoster(s);
      } else if (id.startsWith("guest") || id.equals("sguest") || id.equals("steward")) {
         this.doubleBed(s, 12);
      } else if (List.of("barracks", "barracks2", "maids", "lodges", "gchamber", "rguard", "pguard").contains(id)
         || id.startsWith("serv") && !id.startsWith("servery") || id.startsWith("gr-") || id.startsWith("igr")) {
         this.bunks(s);
      }
      // (The service rooms, R-12: the great kitchen's hearth under a hood (picks "great kitchen design"), the bakehouse's
      // ovens, the larder's barrels and hooks.)
      if (id.equals("kitchen")) {
         this.hearth(s);
         List<int[]> table = this.workTable(s);
         this.counter(s, 5);
         this.sink(s);
         this.counter(s, 4);
         this.pantry(s);
         this.pantry(s);
         this.hooks(s, table);
      } else if (id.equals("bakehouse")) {
         this.ovens(s);
         this.hooks(s, this.workTable(s));
         this.counter(s, 4);
         this.pantry(s);
      } else if (id.equals("chapel")) {
         this.chapel(s);
      } else if (id.equals("bath")) {
         this.pool(s);
      } else if (id.equals("vault")) {
         // (The treasure vault: strong chests and coin casks round the walls, the counting table in the middle.)
         this.hoard(s, 5, 2);
         this.hoard(s, 5, 1);
         this.hoard(s, 3, 0);
         this.workTable(s);
      } else if (id.equals("jewels")) {
         this.jewels(s);
      } else if (id.equals("stores") || id.equals("hstores")) {
         // (R-12, references 12, 13: stores round the walls, a double row of them down the middle.)
         this.middle(s, Material.BARREL, 2);
         this.lining(s, Material.CHEST, Material.BARREL, 2);
      } else if (id.equals("granary")) {
         this.middle(s, Material.HAY, 2);
         this.lining(s, Material.HAY, Material.BARREL, 2);
      } else if (id.equals("beer") || id.equals("wine")) {
         // (The cellars: casks on their sides two high round the walls; the wine's rack down the middle, the beer's table.)
         if (id.equals("wine")) {
            this.middle(s, Material.BARREL, 2);
         } else {
            this.workTable(s);
         }
         this.lining(s, Material.BARREL, Material.BARREL, 2);
      } else if (id.equals("qdress") || id.equals("kdress")) {
         this.dressing(s);
      } else if (id.equals("smithy")) {
         this.forge(s);
         this.single(s, Material.WORKSTATION, 11);
         this.single(s, Material.WORKSTATION, 12);
         this.counter(s, 4);
      } else if (id.equals("armoury")) {
         // (Arms in chests and barrels round the walls and down the middle, a target, the armourer's tables.)
         this.single(s, Material.WORKSTATION, 11);
         this.single(s, Material.WORKSTATION, 12);
         this.single(s, Material.TARGET, -1);
         this.middle(s, Material.CHEST, 1);
         this.lining(s, Material.CHEST, Material.BARREL, 2);
      } else if (id.equals("stables")) {
         if (!this.b.p.house() || !this.houseStalls(s)) {
            for (int n = 0; n < 8; n++) {
               this.stall(s);
            }
         }
      } else if (id.equals("hayloft")) {
         this.middle(s, Material.HAY, 2);
         this.lining(s, Material.HAY, Material.HAY, 2);
      } else if (id.equals("closet")) {
         this.pews(s);
      } else if (id.equals("library") || id.equals("study") || id.equals("kcloset")) {
         // (Reference 40: a reading table with a lectern at its head, whole walls of books.)
         List<int[]> table = this.workTable(s);
         if (!table.isEmpty()) {
            int[] a = table.get(0);
            int[] b = table.get(table.size() - 1);
            int dx = Integer.signum(a[0] - b[0]);
            int dz = Integer.signum(a[1] - b[1]);
            if (s.spare(a[0] + dx, a[1] + dz)) {
               this.put(a[0] + dx, s.y + 1, a[1] + dz, Material.WORKSTATION, Material.Shape.FULL, Material.station(8, PlanBuilder.facing(-dx, -dz)));
               s.taken.add(PlanBuilder.key(a[0] + dx, 0, a[1] + dz));
            }
         }
         this.books(s);
      } else if (id.equals("treas-g")) {
         this.tables(s, false);
         this.counter(s, 4);
         Spot g = this.fit(s, new int[][]{{0, 0}}, false);
         if (g != null) {
            int[] q = g.at(0, 0);
            this.put(q[0], s.y + 1, q[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(12, g.in()));
         }
      } else if (id.equals("larder")) {
         this.pantry(s);
         this.pantry(s);
         this.pantry(s);
         this.counter(s, 4);
         this.counter(s, 4);
         this.hooks(s, this.workTable(s));
      }
   }

   /**
    * The chapel (references 03, 04: "the nave: pews, patterned aisle, altar, chandelier"; the house rules: no cross, no
    * brewing stand): at the end farthest from its doors a sanctuary a slab higher, the altar on it (dark stone 3 wide, a
    * candle at each end) with a red banner either side on the end wall and a lectern beside; down the nave a red runner,
    * pews in rows either side of it (stair seats, 3 or more long, a block apart, a side walk kept by the walls), two
    * chandeliers over the nave.
    */
   private void chapel(Space s) {
      int[] bb = box(s);
      boolean ax = bb[2] - bb[0] >= bb[3] - bb[1];
      int lo = ax ? bb[0] : bb[1];
      int hi = ax ? bb[2] : bb[3];
      int alo = ax ? bb[1] : bb[0];
      int ahi = ax ? bb[3] : bb[2];
      // (The altar end: the one farthest from the doors, as the throne's.)
      double doors = 0.0;
      int n = 0;
      for (long k : s.lane) {
         doors += ax ? x(k) : z(k);
         n++;
      }
      boolean atHi = n == 0 || doors / n < (lo + hi) / 2.0;
      int end = atHi ? hi : lo;
      int dir = atHi ? -1 : 1;
      int mid = (alo + ahi) / 2;
      int y = s.y + 1;
      int toEnd = ax ? (atHi ? 1 : 3) : (atHi ? 2 : 0);
      java.util.function.BiFunction<Integer, Integer, int[]> at = (u, v) -> ax ? new int[]{u, v} : new int[]{v, u};
      // (The ways between the doors drawn again along the aisle, so the pews can fill both sides.)
      Set<Long> aisle = new HashSet<>();
      for (int u = lo; u <= hi; u++) {
         int[] q = at.apply(u, mid);
         aisle.add(PlanBuilder.key(q[0], 0, q[1]));
      }
      s.lanes(s.ways, aisle);
      // The sanctuary: the end's three rows a slab up, the altar on its middle row.
      for (int d = 0; d <= 2; d++) {
         for (int v = alo; v <= ahi; v++) {
            int[] q = at.apply(end + dir * d, v);
            long k = PlanBuilder.key(q[0], 0, q[1]);
            // (A door's apron stays at the floor's level.)
            if (!s.free.contains(k) || s.taken.contains(k) || !this.b.open(q[0], y, q[1]) || this.b.aprons.contains(PlanBuilder.key(q[0], s.y, q[1]))) {
               continue;
            }
            this.put(q[0], y, q[1], Material.STEP, Material.Shape.SLAB, -1);
         }
      }
      // (The altar in the middle, or moved aside off the way to a door at the end.)
      int am = mid;
      for (int shift : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
         boolean ok = true;
         for (int o = -1; o <= 1 && ok; o++) {
            int[] q = at.apply(end + dir, mid + shift + o);
            ok = s.free.contains(PlanBuilder.key(q[0], 0, q[1])) && !s.lane.contains(PlanBuilder.key(q[0], 0, q[1]));
         }
         if (ok) {
            am = mid + shift;
            break;
         }
      }
      for (int o = -1; o <= 1; o++) {
         int[] q = at.apply(end + dir, am + o);
         if (!s.free.contains(PlanBuilder.key(q[0], 0, q[1])) || s.lane.contains(PlanBuilder.key(q[0], 0, q[1]))) {
            continue;
         }
         s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
         this.put(q[0], y, q[1], Material.WALL_DARK, Material.Shape.FULL, -1);
         if (o != 0) {
            this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 3);
         }
      }
      for (int o : new int[]{-3, 3}) {
         int[] q = at.apply(end, mid + o);
         int[] w = at.apply(end - dir, mid + o);
         if (s.free.contains(PlanBuilder.key(q[0], 0, q[1])) && !this.b.open(w[0], y + 3, w[1])) {
            this.put(q[0], y + 3, q[1], Material.WALL_BANNER, Material.Shape.FULL, 14 << 2 | (toEnd + 2) % 4);
         }
      }
      for (int d = 0; d <= 2; d++) {
         for (int v = alo; v <= ahi; v++) {
            int[] q = at.apply(end + dir * d, v);
            if (this.b.at(q[0], y, q[1]) == Material.STEP) {
               s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
            }
         }
      }
      // (The lectern on the nave's floor before the step, on whichever side is clear.)
      for (int o : new int[]{3, -3, 4, -4}) {
         int[] lect = at.apply(end + dir * 3, am + o);
         if (s.spare(lect[0], lect[1])) {
            this.put(lect[0], y, lect[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(8, (toEnd + 2) % 4));
            s.taken.add(PlanBuilder.key(lect[0], 0, lect[1]));
            break;
         }
      }
      int[] alt = at.apply(end, am);
      this.marks.put(s.r.id() + "-altar", new int[]{alt[0], s.y, alt[1], (toEnd + 2) % 4});
      // The runner down the nave's middle from the sanctuary's step.
      for (int u = end + dir * 3; u != (atHi ? lo : hi) + dir; u += dir) {
         int[] q = at.apply(u, mid);
         long k = PlanBuilder.key(q[0], 0, q[1]);
         if (s.free.contains(k) && !s.taken.contains(k) && this.b.open(q[0], y, q[1])) {
            this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 14);
            s.taken.add(k);
         }
      }
      // Pews: a row every other block from 2 before the sanctuary to 3 short of the far end, each side of a 3-wide aisle,
      // a block kept by the walls where the side is wide enough (a narrow side's pews run up to the wall); runs of 3 or
      // more only.
      int back = (toEnd + 2) % 4;
      for (int u = end + dir * 5; dir < 0 ? u >= lo + 3 : u <= hi - 3; u += dir * 2) {
         for (int side : new int[]{-1, 1}) {
            List<int[]> run = new ArrayList<>();
            for (int v = mid + side * 2; side < 0 ? v >= alo : v <= ahi; v += side) {
               int[] q = at.apply(u, v);
               boolean wall = s.wall.containsKey(PlanBuilder.key(q[0], 0, q[1]));
               if (!s.spare(q[0], q[1]) || wall && run.size() >= 3) {
                  break;
               }
               run.add(q);
               if (wall) {
                  break;
               }
            }
            if (run.size() < 3) {
               continue;
            }
            for (int[] q : run) {
               this.put(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, back);
               s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
            }
         }
      }
      int len = hi - lo;
      for (int c = 1; c <= 2; c++) {
         int u = atHi ? hi - len * c / 3 : lo + len * c / 3;
         int[] q = at.apply(u, mid);
         this.chandelier(s, q[0], q[1]);
      }
   }

   /**
    * The bathhouse's pool (the user's pick CR-16, "bigger pool in the bath house" PN-13): the room shrunk by three, a walk
    * two wide kept round it by the walls and clear of every way in; a curb of stone stair seats (their backs to the
    * water) round water one deep on a stone bed (the cistern is under the floor, so it is raised, not sunk); on the curb's
    * straight runs pillars at the corners and every fourth block, a lintel under the ceiling between them on haunches.
    * A slanted room's pool steps with its walls and keeps only the seats.
    */
   private void pool(Space s) {
      // (What stands in the room's own floor, a stair, squared off to its bounds so the pool stands back from it square.)
      PlanBuilder.Floor f = this.b.grids.get(s.r.floor());
      int ri = f.rooms.indexOf(s.r) + 1;
      Set<Long> in = new HashSet<>();
      for (int[] c : s.r.blocks()) {
         int i = this.b.index(c[0], c[1]);
         long k = PlanBuilder.key(c[0], 0, c[1]);
         if (i >= 0 && f.room[i] == ri && !f.wall[i] && !s.free.contains(k)) {
            in.add(k);
         }
      }
      Set<Long> open = new HashSet<>(s.free);
      Set<Long> square = new HashSet<>(in);
      Set<Long> seen = new HashSet<>();
      for (long k0 : in) {
         if (!seen.add(k0)) {
            continue;
         }
         int[] bx = {x(k0), z(k0), x(k0), z(k0)};
         ArrayDeque<Long> cq = new ArrayDeque<>(List.of(k0));
         while (!cq.isEmpty()) {
            long k = cq.poll();
            bx[0] = Math.min(bx[0], x(k));
            bx[1] = Math.min(bx[1], z(k));
            bx[2] = Math.max(bx[2], x(k));
            bx[3] = Math.max(bx[3], z(k));
            for (int[] sd : PlanBuilder.SIDES) {
               long n = PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]);
               if (in.contains(n) && seen.add(n)) {
                  cq.add(n);
               }
            }
         }
         for (int xx = bx[0]; xx <= bx[2]; xx++) {
            for (int zz = bx[1]; zz <= bx[3]; zz++) {
               open.remove(PlanBuilder.key(xx, 0, zz));
               square.add(PlanBuilder.key(xx, 0, zz));
            }
         }
      }
      // (How far each free block is from the walls, those and the ways in, counting diagonals as one: 1 beside them, or
      // corner to corner with a stair's bounds.)
      Map<Long, Integer> d = new HashMap<>();
      ArrayDeque<Long> q = new ArrayDeque<>();
      Set<Long> seeds = new HashSet<>();
      for (int[] w : s.ways) {
         seeds.add(PlanBuilder.key(w[0], 0, w[1]));
      }
      for (long k : s.free) {
         if (!open.contains(k)) {
            d.put(k, 0);
            continue;
         }
         boolean edge = seeds.contains(k);
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               long n = PlanBuilder.key(x(k) + dx, 0, z(k) + dz);
               edge |= (dx == 0 || dz == 0) ? !open.contains(n) : square.contains(n);
            }
         }
         if (edge) {
            d.put(k, 1);
            q.add(k);
         }
      }
      while (!q.isEmpty()) {
         long k = q.poll();
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               long n = PlanBuilder.key(x(k) + dx, 0, z(k) + dz);
               if (s.free.contains(n) && !d.containsKey(n)) {
                  d.put(n, d.get(k) + 1);
                  q.add(n);
               }
            }
         }
      }
      Set<Long> water = new LinkedHashSet<>();
      for (long k : s.free) {
         if (d.get(k) >= 4 && !s.taken.contains(k)) {
            water.add(k);
         }
      }
      if (water.size() < 4) {
         return;
      }
      Set<Long> curb = new LinkedHashSet<>();
      for (long k : water) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               long n = PlanBuilder.key(x(k) + dx, 0, z(k) + dz);
               if (!water.contains(n)) {
                  curb.add(n);
               }
            }
         }
      }
      // (The ways drawn again round the pool.)
      s.free.removeAll(water);
      s.free.removeAll(curb);
      s.lanes(s.ways);
      s.free.addAll(water);
      s.free.addAll(curb);
      s.taken.addAll(water);
      s.taken.addAll(curb);
      int y = s.y + 1;
      for (long k : water) {
         this.put(x(k), s.y, z(k), Material.STEP, Material.Shape.FULL, -1);
         this.put(x(k), y, z(k), Material.WATER, Material.Shape.FULL, -1);
      }
      // (Each curb block: a pillar, a seat facing out with its back to the water on a straight run, else a block.)
      for (long k : curb) {
         int x = x(k);
         int z = z(k);
         int run = -1;
         for (int w = 0; w < 4; w += 2) {
            int[] a = PlanBuilder.SIDES[w];
            if (curb.contains(PlanBuilder.key(x + a[0], 0, z + a[1])) && curb.contains(PlanBuilder.key(x - a[0], 0, z - a[1]))) {
               run = w;
            }
         }
         boolean pillar = false;
         int back = -1;
         int fore = -1;
         if (run >= 0) {
            int[] a = PlanBuilder.SIDES[run];
            back = this.arm(curb, x, z, -a[0], -a[1]);
            fore = this.arm(curb, x, z, a[0], a[1]);
            pillar = back >= 4 && back % 4 == 0 && fore >= 2 && this.corner(curb, x - a[0] * back, z - a[1] * back);
         } else {
            pillar = this.corner(curb, x, z);
         }
         int top = this.ceiling(x, y, z) - 1;
         if (pillar) {
            for (int yy = y; yy <= top; yy++) {
               this.put(x, yy, z, Material.WALL, Material.Shape.FULL, -1);
            }
            continue;
         }
         int seat = -1;
         int sides = 0;
         for (int[] sd : PlanBuilder.SIDES) {
            if (water.contains(PlanBuilder.key(x + sd[0], 0, z + sd[1]))) {
               seat = PlanBuilder.facing(sd[0], sd[1]);
               sides++;
            }
         }
         if (sides == 1 && run >= 0) {
            this.put(x, y, z, Material.WALL, Material.Shape.STAIRS, seat);
         } else {
            this.put(x, y, z, Material.WALL, Material.Shape.FULL, -1);
         }
         // (Between pillars on a straight run: the lintel, a haunch beside each pillar, its thick side to it.)
         if (run >= 0) {
            int[] a = PlanBuilder.SIDES[run];
            int pb = 0;
            int pf = 0;
            for (int t = 1; t <= 4 && pb == 0; t++) {
               pb = this.pillarAt(curb, x - a[0] * t, z - a[1] * t, a) ? t : 0;
            }
            for (int t = 1; t <= 4 && pf == 0; t++) {
               pf = this.pillarAt(curb, x + a[0] * t, z + a[1] * t, a) ? t : 0;
            }
            if (pb > 0 && pf > 0) {
               this.put(x, top, z, Material.WALL, Material.Shape.FULL, -1);
               if (pb == 1) {
                  this.put(x, top - 1, z, Material.WALL, Material.Shape.STAIRS_TOP, PlanBuilder.facing(-a[0], -a[1]));
               } else if (pf == 1) {
                  this.put(x, top - 1, z, Material.WALL, Material.Shape.STAIRS_TOP, PlanBuilder.facing(a[0], a[1]));
               } else if (pb == pf) {
                  this.put(x, top - 1, z, Material.LANTERN_HANGING, Material.Shape.FULL, -1);
               }
            }
         }
      }
      // (Ferns and flowers in pots off the pool's corners, on the walk.)
      int pots = 0;
      for (long k : curb) {
         if (!this.corner(curb, x(k), z(k))) {
            continue;
         }
         int ox = 0;
         int oz = 0;
         for (int[] sd : PlanBuilder.SIDES) {
            if (!curb.contains(PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1])) && !water.contains(PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]))) {
               ox += sd[0];
               oz += sd[1];
            }
         }
         if (ox != 0 && oz != 0 && s.spare(x(k) + ox, z(k) + oz)) {
            this.put(x(k) + ox, y, z(k) + oz, pots++ % 2 == 0 ? Material.FLOWER_POT : Material.GARDEN_PLANT, Material.Shape.FULL, -1);
            s.taken.add(PlanBuilder.key(x(k) + ox, 0, z(k) + oz));
         }
      }
      double cx = 0;
      double cz = 0;
      for (long k : water) {
         cx += x(k);
         cz += z(k);
      }
      cx /= water.size();
      cz /= water.size();
      long best = -1;
      for (Map.Entry<Long, Integer> e : s.wall.entrySet()) {
         if (best == -1 || Math.hypot(x(e.getKey()) - cx, z(e.getKey()) - cz) < Math.hypot(x(best) - cx, z(best) - cz)) {
            best = e.getKey();
         }
      }
      if (best != -1) {
         this.marks.put(s.r.id() + "-pool", new int[]{x(best), s.y, z(best), s.wall.get(best)});
      }
   }

   /** How many curb blocks run on from (x, z) toward (dx, dz) before the curb turns or ends. */
   private int arm(Set<Long> curb, int x, int z, int dx, int dz) {
      int n = 0;
      while (curb.contains(PlanBuilder.key(x + dx * (n + 1), 0, z + dz * (n + 1)))) {
         n++;
      }
      return n;
   }

   /** A curb corner both of whose arms run 3 or more: a pillar stands there. */
   private boolean corner(Set<Long> curb, int x, int z) {
      if (!curb.contains(PlanBuilder.key(x, 0, z))) {
         return false;
      }
      int[][] sd = PlanBuilder.SIDES;
      for (int i = 0; i < 4; i++) {
         int[] a = sd[i / 2];
         int[] c = sd[2 + i % 2];
         boolean ra = curb.contains(PlanBuilder.key(x + a[0], 0, z + a[1]));
         boolean rc = curb.contains(PlanBuilder.key(x + c[0], 0, z + c[1]));
         boolean oa = curb.contains(PlanBuilder.key(x - a[0], 0, z - a[1]));
         boolean oc = curb.contains(PlanBuilder.key(x - c[0], 0, z - c[1]));
         if (ra && rc && !oa && !oc && this.arm(curb, x, z, a[0], a[1]) >= 3 && this.arm(curb, x, z, c[0], c[1]) >= 3) {
            return true;
         }
      }
      return false;
   }

   /** Whether a pillar stands at (x, z) on a run along a: its corner or every fourth block from the run's start. */
   private boolean pillarAt(Set<Long> curb, int x, int z, int[] a) {
      if (!curb.contains(PlanBuilder.key(x, 0, z))) {
         return false;
      }
      if (this.corner(curb, x, z)) {
         return true;
      }
      int back = this.arm(curb, x, z, -a[0], -a[1]);
      int fore = this.arm(curb, x, z, a[0], a[1]);
      return back >= 4 && back % 4 == 0 && fore >= 2 && this.corner(curb, x - a[0] * back, z - a[1] * back);
   }

   /**
    * A hoard along a plain wall (the treasury, the user's pick CR-32's strong vaults): iron-bound chests (the treasury's
    * loot, `loot` of them, the rest plain) between coin casks stacked two high.
    */
   private void hoard(Space s, int len, int loot) {
      int[][] cells = new int[len][];
      for (int a = 0; a < len; a++) {
         cells[a] = new int[]{a, 0};
      }
      Spot sp = this.fit(s, cells, false);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      for (int a = 0; a < len; a++) {
         int[] q = sp.at(a, 0);
         if (a % 2 == 0) {
            boolean rich = loot-- > 0;
            this.put(q[0], y, q[1], rich ? Material.LOOT_CHEST : Material.CHEST, Material.Shape.FULL, rich ? Material.LOOT_TREASURY << 2 | sp.in() : sp.in());
         } else {
            this.put(q[0], y, q[1], Material.BARREL, Material.Shape.FULL, sp.in());
            this.put(q[0], y + 1, q[1], Material.BARREL, Material.Shape.FULL, sp.in());
         }
      }
   }

   /**
    * The jewel room (the old castles' "a chest of jewels at its foot; a bordered rug"): on the wall farthest from the
    * door the chest of jewels (treasury loot) on a dark plinth between two pedestals with candles (a block off it, or
    * beside it where the wall is short), a red banner over each; a red rug with a black border over the floor before it, a block off the walls.
    */
   private void jewels(Space s) {
      double doors = 0.0;
      double dz = 0.0;
      for (int[] w : s.ways) {
         doors += w[0];
         dz += w[1];
      }
      int n = Math.max(1, s.ways.size());
      double wx = doors / n;
      double wz = dz / n;
      int o = 2;
      Spot best = this.fitFar(s, new int[][]{{-2, 0}, {-1, 0}, {0, 0}, {1, 0}, {2, 0}}, wx, wz);
      if (best == null) {
         o = 1;
         best = this.fitFar(s, new int[][]{{-1, 0}, {0, 0}, {1, 0}}, wx, wz);
      }
      int y = s.y + 1;
      if (best != null) {
         int[] c = best.at(0, 0);
         this.put(c[0], y, c[1], Material.WALL_DARK, Material.Shape.SLAB, -1);
         this.put(c[0], y + 1, c[1], Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_TREASURY << 2 | best.in());
         s.taken.add(PlanBuilder.key(c[0], 0, c[1]));
         for (int a : new int[]{-o, o}) {
            int[] q = best.at(a, 0);
            this.put(q[0], y, q[1], Material.WALL_DARK, Material.Shape.FULL, -1);
            this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 3);
            s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
            int[] w = best.at(a, -1);
            if (!this.b.open(w[0], y + 3, w[1])) {
               this.put(q[0], y + 3, q[1], Material.WALL_BANNER, Material.Shape.FULL, 14 << 2 | best.in());
            }
         }
         this.marks.put(s.r.id() + "-jewels", new int[]{c[0], s.y, c[1], best.in()});
      }
      // (The rug: every free block a block off the walls, its edge black.)
      Set<Long> rug = new HashSet<>();
      for (long k : s.free) {
         if (!s.wall.containsKey(k) && !s.taken.contains(k) && this.b.open(x(k), y, z(k))) {
            rug.add(k);
         }
      }
      for (long k : rug) {
         boolean edge = false;
         for (int[] sd : PlanBuilder.SIDES) {
            edge |= !rug.contains(PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]));
         }
         this.put(x(k), y, z(k), Material.CARPET, Material.Shape.FULL, edge ? 15 : 14);
      }
   }

   /** As fit (not before glass), the place farthest from (fx, fz): a set piece across the room from its door. */
   private Spot fitFar(Space s, int[][] cells, double fx, double fz) {
      Spot best = null;
      double far = -1.0;
      for (Map.Entry<Long, Integer> w : s.wall.entrySet()) {
         Spot sp = new Spot(x(w.getKey()), z(w.getKey()), w.getValue());
         boolean ok = true;
         for (int[] c : cells) {
            int[] q = sp.at(c[0], c[1]);
            long k = PlanBuilder.key(q[0], 0, q[1]);
            ok = s.spare(q[0], q[1]) && (c[1] != 0 || s.wall.getOrDefault(k, -1) == sp.in() && !s.glass.contains(k));
            if (!ok) {
               break;
            }
         }
         double dd = Math.hypot(sp.x() - fx, sp.z() - fz);
         if (ok && dd > far) {
            best = sp;
            far = dd;
         }
      }
      if (best != null) {
         for (int[] c : cells) {
            int[] q = best.at(c[0], c[1]);
            s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
         }
      }
      return best;
   }

   /**
    * Walls of books (reference 40: "whole walls of books with candles on the shelves"): bookshelves three high on every
    * spare block along a plain wall (under the ceiling or the vault), one high under a window, a candle on top of every
    * fourth stack.
    */
   private void books(Space s) {
      int y = s.y + 1;
      int n = 0;
      for (long k : new ArrayList<>(s.wall.keySet())) {
         int x = x(k);
         int z = z(k);
         if (!s.spare(x, z)) {
            continue;
         }
         int high = s.glass.contains(k) ? 1 : Math.min(3, this.ceiling(x, y, z) - y - 1);
         for (int yy = y; yy < y + high; yy++) {
            this.put(x, yy, z, Material.BOOKSHELF, Material.Shape.FULL, -1);
         }
         if (high == 3 && n++ % 4 == 0 && this.b.open(x, y + 3, z)) {
            this.put(x, y + 3, z, Material.CANDLE, Material.Shape.FULL, 1);
         }
         s.taken.add(k);
      }
   }

   /**
    * A dressing room (picks PN-15: "more armour stands at least 10 in dressing room, with different trimmed armour sets";
    * the plan's "armour stands, wardrobes"): two wardrobes (chests and a barrel) against the walls, then armour stands on
    * every other spare block along the walls facing in, and a row of them down the middle, armed and plain by turns, the
    * armour iron, chain, gold and diamond by turns, each set trimmed (a pattern and material of its own). A stand needs its block and the one over it clear, so nothing stands
    * under it.
    */
   private void dressing(Space s) {
      this.counter(s, 3);
      this.counter(s, 3);
      int y = s.y + 1;
      int[] tiers = {Showcase.IRON, Showcase.CHAIN, Showcase.GOLD, Showcase.DIAMOND};
      List<int[]> at = new ArrayList<>();
      // (Along the walls, a block between stands so each shows.)
      Set<Long> near = new HashSet<>();
      for (Map.Entry<Long, Integer> e : s.wall.entrySet()) {
         long k = e.getKey();
         int x = x(k);
         int z = z(k);
         if (!s.spare(x, z) || near.contains(k) || !this.b.open(x, y, z) || !this.b.open(x, y + 1, z)) {
            continue;
         }
         at.add(new int[]{x, z, e.getValue()});
         s.taken.add(k);
         for (int[] sd : PlanBuilder.SIDES) {
            near.add(PlanBuilder.key(x + sd[0], 0, z + sd[1]));
         }
      }
      // (Down the middle: a row facing one side, every block.)
      List<int[]> line = this.midLine(s, 64);
      if (line.size() >= 2) {
         int[] a0 = line.get(0);
         int[] a1 = line.get(line.size() - 1);
         int face = (PlanBuilder.facing(Integer.signum(a1[0] - a0[0]), Integer.signum(a1[1] - a0[1])) + 1) % 4;
         for (int[] q : line) {
            if (this.b.open(q[0], y, q[1]) && this.b.open(q[0], y + 1, q[1])) {
               at.add(new int[]{q[0], q[1], face});
            }
         }
      }
      int n = 0;
      for (int[] q : at) {
         int kind = n % 2 == 0 ? Showcase.ARMOUR_ARMED : Showcase.ARMOUR;
         // (Each stand its own trim: the pattern by its turn, the material stepping by 3 so neighbours differ.)
         int set = Showcase.trimmed(Showcase.item(kind, tiers[n / 2 % tiers.length]), n % 18, n * 3 % 10);
         this.b.things.add(new ChunkWork.Thing(ChunkWork.Thing.STAND, q[0], y, q[1], q[2], set));
         n++;
      }
      this.stands.put(s.r.id(), n);
   }

   /**
    * The gallery over the chapel (the lord's or royal closet, "looks down on the chapel's altar"): pews (stair seats, 3 or
    * more long) in rows a block and three blocks back from the parapet over the chapel, facing it; a candle on the
    * parapet every third block.
    */
   private void pews(Space s) {
      int y = s.y + 1;
      // (The blocks along the parapet: the wall before them low, open over it.)
      Map<Integer, List<long[]>> rail = new HashMap<>();
      for (Map.Entry<Long, Integer> e : s.wall.entrySet()) {
         int[] w = WAYS[(e.getValue() + 2) % 4];
         int wx = x(e.getKey()) + w[0];
         int wz = z(e.getKey()) + w[1];
         if (!this.b.open(wx, y, wz) && this.b.open(wx, y + 1, wz) && this.b.open(wx, y + 2, wz)) {
            rail.computeIfAbsent(e.getValue(), v -> new ArrayList<>()).add(new long[]{e.getKey(), wx, wz});
         }
      }
      List<long[]> best = new ArrayList<>();
      int in = -1;
      for (Map.Entry<Integer, List<long[]>> e : rail.entrySet()) {
         if (e.getValue().size() > best.size()) {
            best = e.getValue();
            in = e.getKey();
         }
      }
      if (best.size() < 3) {
         return;
      }
      int[] f = WAYS[in];
      int n = 0;
      for (long[] r : best) {
         if (n++ % 3 == 1) {
            this.put((int)r[1], y + 1, (int)r[2], Material.CANDLE, Material.Shape.FULL, 1);
         }
      }
      for (int d = 1; d <= 3; d += 2) {
         // (Each row's seats in runs along the parapet, broken where a block is not spare.)
         List<int[]> row = new ArrayList<>();
         for (long[] r : best) {
            int x = x(r[0]) + f[0] * d;
            int z = z(r[0]) + f[1] * d;
            if (s.spare(x, z) && !s.wall.containsKey(PlanBuilder.key(x, 0, z))) {
               row.add(new int[]{x, z});
            }
         }
         row.sort((a, c) -> a[0] != c[0] ? Integer.compare(a[0], c[0]) : Integer.compare(a[1], c[1]));
         List<int[]> run = new ArrayList<>();
         for (int i = 0; i <= row.size(); i++) {
            boolean next = i < row.size() && !run.isEmpty() && Math.abs(row.get(i)[0] - run.get(run.size() - 1)[0])
               + Math.abs(row.get(i)[1] - run.get(run.size() - 1)[1]) == 1;
            if (i < row.size() && (run.isEmpty() || next)) {
               run.add(row.get(i));
               continue;
            }
            if (run.size() >= 3) {
               for (int[] q : run) {
                  this.put(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, in);
                  s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
               }
            }
            run.clear();
            if (i < row.size()) {
               run.add(row.get(i));
            }
         }
      }
   }

   /**
    * Walls in three bands (R-11; references 39, 04: "wainscot panelling to about a third of the height, painted or
    * plastered above, a cornice band at the ceiling. Paintings hang on the plaster"): the wall's face two courses of dark
    * planks from the floor and its top course the same, the stone between. Most walls are one thick, so the stripes show
    * on the far side too, outside and in the corridors (the user, "wall bands": "Planks show outside"). A painting (any
    * that fits, chosen in the world) every fifth plain block, at eye height.
    */
   private void bands(Space s) {
      int y = s.y + 1;
      int top = s.y + s.h - 1;
      int n = 0;
      List<Long> walls = new ArrayList<>(s.wall.keySet());
      walls.sort(Long::compare);
      for (long k : walls) {
         int in = s.wall.get(k);
         int[] w = WAYS[(in + 2) % 4];
         int wx = x(k) + w[0];
         int wz = z(k) + w[1];
         for (int yy : new int[]{y, y + 1, top}) {
            if (this.b.at(wx, yy, wz) == Material.WALL) {
               this.put(wx, yy, wz, Material.BRACE, Material.Shape.FULL, -1);
            }
         }
         if (!s.glass.contains(k) && n++ % 5 == 2 && this.b.open(x(k), y + 2, z(k)) && !this.b.open(wx, y + 2, wz)) {
            this.b.things.add(new ChunkWork.Thing(ChunkWork.Thing.PAINTING, x(k), y + 2, z(k), in, Math.floorMod(x(k) * 31 + z(k) * 17, 97)));
         }
      }
   }

   /** The rooms with walls in bands (R-11): the halls, the lords' and the guests' rooms. */
   static boolean banded(String id) {
      return List.of("hall", "throne", "solar", "bed", "sguest", "gchamber").contains(id) || id.startsWith("guest");
   }

   /** One block against a plain wall facing into the room: a station (`which`, or -1 for a plain block). */
   private void single(Space s, Material m, int which) {
      Spot sp = this.fit(s, new int[][]{{0, 0}}, false);
      if (sp != null) {
         int[] q = sp.at(0, 0);
         this.put(q[0], s.y + 1, q[1], m, Material.Shape.FULL, which < 0 ? sp.in() : Material.station(which, sp.in()));
      }
   }

   /**
    * The smith's forge (R-12; the smithy's "forge, anvil, quench"): on a plain wall, 5 wide, a blast furnace, a hearth of
    * glowing coals (magma) between stone jambs under a dark hood, the breast up into the ceiling, and a cauldron of water
    * to quench in; the anvil two blocks before the hearth.
    */
   private void forge(Space s) {
      int[][] cells = new int[10][];
      int n = 0;
      for (int a = -2; a <= 2; a++) {
         for (int d = 0; d <= 1; d++) {
            cells[n++] = new int[]{a, d};
         }
      }
      Spot sp = this.fit(s, cells, false, true);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      int toWall = (sp.in() + 2) % 4;
      for (int a = -2; a <= 2; a++) {
         int[] q = sp.at(a, 0);
         int top = this.ceiling(q[0], y, q[1]);
         if (a == -2) {
            this.put(q[0], y, q[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(0, sp.in()));
         } else if (a == 2) {
            this.put(q[0], y, q[1], Material.TROUGH, Material.Shape.FULL, -1);
         } else {
            this.put(q[0], y, q[1], a == 0 ? Material.MAGMA : Material.CHIMNEY, Material.Shape.FULL, -1);
            if (a != 0) {
               this.put(q[0], y + 1, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
            }
            for (int yy = y + 2; yy < top; yy++) {
               this.put(q[0], yy, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
            }
            int[] h = sp.at(a, 1);
            this.put(h[0], y + 2, h[1], Material.WALL_DARK, Material.Shape.STAIRS_TOP, toWall);
         }
      }
      int[] an = sp.at(0, 2);
      if (s.spare(an[0], an[1])) {
         this.put(an[0], y, an[1], Material.ANVIL, Material.Shape.FULL, sp.in());
         s.taken.add(PlanBuilder.key(an[0], 0, an[1]));
      }
      this.marks.put(s.r.id() + "-forge", new int[]{sp.x(), s.y, sp.z(), sp.in()});
   }

   /** A stall against a plain wall (references: stables): a fence partition 2 deep, a hay bale and a water trough. */
   private void stall(Space s) {
      Spot sp = this.fit(s, new int[][]{{0, 0}, {0, 1}, {1, 0}, {2, 0}, {1, 1}, {2, 1}}, true);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      for (int d = 0; d <= 1; d++) {
         int[] q = sp.at(0, d);
         this.put(q[0], y, q[1], Material.TIMBER_RAIL, Material.Shape.FULL, -1);
      }
      int[] h = sp.at(1, 0);
      this.put(h[0], y, h[1], Material.HAY, Material.Shape.FULL, -1);
      int[] t = sp.at(2, 0);
      this.put(t[0], y, t[1], Material.TROUGH, Material.Shape.FULL, -1);
   }

   /** A house's stall: 3 wide along the aisle and 5 deep from the wall (the user's "3x5 parts"). */
   static final int STALL_WIDE = 3;
   static final int STALL_DEEP = 5;
   static final int STALLS_A_SIDE = 2;

   /**
    * A house's stables (the user, 2026-11-03: "the stable should be sectioned out into 3x5 parts for puting the horces",
    * "the stable floor should be made of hay"; picked "4 stalls, 3x5"): the floor hay wall to wall; the aisle runs between
    * the gates in the two end walls; each side of it, from the back wall, two stalls 3 wide and 5 deep, a fence between
    * them and a fence gate in the middle of each one's front onto the aisle, a trough and a hay bale at the wall end; the
    * rows left at the far end hold tack, hay and barrels against its wall. False (nothing laid) if the gates are not in
    * the end walls.
    */
   private boolean houseStalls(Space s) {
      int x0 = Integer.MAX_VALUE;
      int z0 = Integer.MAX_VALUE;
      int x1 = Integer.MIN_VALUE;
      int z1 = Integer.MIN_VALUE;
      for (long k : s.free) {
         x0 = Math.min(x0, x(k));
         x1 = Math.max(x1, x(k));
         z0 = Math.min(z0, z(k));
         z1 = Math.max(z1, z(k));
      }
      // (The aisle: the gate's columns in the back wall.)
      int ax0 = Integer.MAX_VALUE;
      int ax1 = Integer.MIN_VALUE;
      for (int x = x0; x <= x1; x++) {
         Material m = this.b.at(x, s.y + 1, z0 - 1);
         if (m == Material.GATE_LEAF || m == Material.DOOR_LOWER || m == null || m == Material.AIR) {
            ax0 = Math.min(ax0, x);
            ax1 = Math.max(ax1, x);
         }
      }
      if (ax0 > ax1 || x0 + STALL_DEEP >= ax0 || x1 - STALL_DEEP <= ax1) {
         return false;
      }
      int y = s.y;
      for (long k : s.free) {
         this.put(x(k), y, z(k), Material.HAY, Material.Shape.FULL, -1);
      }
      int last = z0;
      for (int side = 0; side < 2; side++) {
         int wall = side == 0 ? x0 : x1;
         int step = side == 0 ? 1 : -1;
         int front = wall + step * STALL_DEEP;
         int toAisle = PlanBuilder.facing(step, 0);
         for (int n = 0; n < STALLS_A_SIDE; n++) {
            int sz0 = z0 + n * (STALL_WIDE + 1);
            int sz1 = sz0 + STALL_WIDE - 1;
            if (sz1 + 1 > z1) {
               break;
            }
            for (int d = 0; d <= STALL_DEEP; d++) {
               this.put(wall + step * d, y + 1, sz1 + 1, Material.TIMBER_RAIL, Material.Shape.FULL, -1);
               s.taken.add(PlanBuilder.key(wall + step * d, 0, sz1 + 1));
            }
            for (int z = sz0; z <= sz1; z++) {
               boolean gate = z == sz0 + STALL_WIDE / 2;
               this.put(front, y + 1, z, gate ? Material.BALCONY_GATE : Material.TIMBER_RAIL, Material.Shape.FULL, gate ? toAisle : -1);
               for (int d = 0; d <= STALL_DEEP; d++) {
                  s.taken.add(PlanBuilder.key(wall + step * d, 0, z));
               }
            }
            this.put(wall, y + 1, sz0, Material.TROUGH, Material.Shape.FULL, -1);
            this.put(wall, y + 1, sz1, Material.HAY, Material.Shape.FULL, -1);
            last = Math.max(last, sz1 + 2);
         }
         // (Against the far wall past the stalls: tack, hay and barrels.)
         if (last <= z1) {
            int in = PlanBuilder.facing(0, -1);
            Material[] stores = {Material.BARREL, Material.HAY, Material.CHEST, Material.HAY, Material.BARREL};
            for (int d = 0; d < STALL_DEEP; d++) {
               Material m = stores[d % stores.length];
               this.put(wall + step * d, y + 1, z1, m, Material.Shape.FULL, m == Material.HAY ? -1 : in);
               s.taken.add(PlanBuilder.key(wall + step * d, 0, z1));
            }
         }
      }
      return true;
   }

   /** The highest open block over (x, z) from y up: under the ceiling or the vault's lowest stair there. */
   private int ceiling(int x, int y, int z) {
      int c = y;
      while (c < y + 32 && this.b.open(x, c, z)) {
         c++;
      }
      return c;
   }

   /**
    * The great kitchen's hearth under a hood (R-12, picks "great kitchen design"; references 20, 30): on a plain wall, 7
    * wide, three fires in a mouth 3 high between stone jambs, an oven stack (a smoker under a furnace) either side, a
    * dark stone hood on upturned stairs over the front row, the breast stepping in to a flue 3 wide up into the ceiling.
    */
   private void hearth(Space s) {
      int[][] cells = new int[21][];
      int n = 0;
      for (int a = -3; a <= 3; a++) {
         for (int d = 0; d <= 2; d++) {
            cells[n++] = new int[]{a, d};
         }
      }
      Spot sp = this.fit(s, cells, false, true);
      if (sp == null) {
         return;
      }
      this.marks.put(s.r.id() + "-hearth", new int[]{sp.x(), s.y, sp.z(), sp.in()});
      int y = s.y + 1;
      int toWall = (sp.in() + 2) % 4;
      for (int a = -3; a <= 3; a++) {
         int[] q = sp.at(a, 0);
         int top = this.ceiling(q[0], y, q[1]);
         int aa = Math.abs(a);
         if (aa <= 1) {
            this.put(q[0], y, q[1], Material.CAMPFIRE, Material.Shape.FULL, -1);
         } else if (aa == 2) {
            for (int yy = y; yy <= y + 2; yy++) {
               this.put(q[0], yy, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
            }
         } else {
            this.put(q[0], y, q[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(1, sp.in()));
            this.put(q[0], y + 1, q[1], Material.FURNACE, Material.Shape.FULL, sp.in());
            this.put(q[0], y + 2, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
         }
         // (The breast over the mouth, stepping in by a block each side at y+4 and y+5 to the flue.)
         int[] mid = sp.at(0, 0);
         int face = PlanBuilder.facing(Integer.signum(mid[0] - q[0]), Integer.signum(mid[1] - q[1]));
         for (int yy = y + 3; yy < top; yy++) {
            int width = Math.max(1, 3 - (yy - y - 3));
            if (aa > width) {
               if (aa == width + 1) {
                  this.put(q[0], yy, q[1], Material.CHIMNEY, Material.Shape.STAIRS, face);
               }
               break;
            }
            this.put(q[0], yy, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
         }
         int[] h = sp.at(a, 1);
         this.put(h[0], y + 3, h[1], Material.WALL_DARK, Material.Shape.STAIRS_TOP, toWall);
      }
      // (A cauldron of water and a stack of logs beside the hearth's front.)
      int[] w = sp.at(-3, 1);
      this.put(w[0], y, w[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(7, sp.in()));
      int[] l = sp.at(3, 1);
      this.put(l[0], y, l[1], Material.LOG_STACK, Material.Shape.FULL, sp.in() % 2 == 0 ? 1 : 2);
   }

   /**
    * The bakehouse's ovens (R-12; reference 30): on a plain wall, three ovens wide and two high in a brick breast
    * between stone jambs, a dark hood over them on upturned stairs, the breast up into the ceiling.
    */
   private void ovens(Space s) {
      int[][] cells = new int[15][];
      int n = 0;
      for (int a = -2; a <= 2; a++) {
         for (int d = 0; d <= 2; d++) {
            cells[n++] = new int[]{a, d};
         }
      }
      Spot sp = this.fit(s, cells, false, true);
      if (sp == null) {
         return;
      }
      this.marks.put(s.r.id() + "-ovens", new int[]{sp.x(), s.y, sp.z(), sp.in()});
      int y = s.y + 1;
      int toWall = (sp.in() + 2) % 4;
      for (int a = -2; a <= 2; a++) {
         int[] q = sp.at(a, 0);
         int top = this.ceiling(q[0], y, q[1]);
         for (int yy = y; yy < top; yy++) {
            boolean oven = Math.abs(a) <= 1 && yy <= y + 1;
            this.put(q[0], yy, q[1], oven ? Material.FURNACE : Material.CHIMNEY, Material.Shape.FULL, oven ? sp.in() : -1);
         }
         int[] h = sp.at(a, 1);
         this.put(h[0], y + 3, h[1], Material.WALL_DARK, Material.Shape.STAIRS_TOP, toWall);
      }
   }

   /**
    * A work table down the room's middle (R-12; references 14, 38): a plank top on the free blocks off the lane, 3 to 7
    * long, a candle at each end.
    */
   private List<int[]> workTable(Space s) {
      List<int[]> laid = new ArrayList<>();
      List<int[]> line = this.midLine(s, 7);
      int y = s.y + 1;
      for (int k = 0; k < line.size(); k++) {
         int[] q = line.get(k);
         this.put(q[0], y, q[1], Material.STEP_WOOD, Material.Shape.SLAB_TOP, -1);
         if (k == 0 || k == line.size() - 1) {
            this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2);
         }
         laid.add(q);
      }
      return laid;
   }

   /** A row of stores down the room's middle line (as the work table's), `high` high; the barrels lie toward the ends. */
   private void middle(Space s, Material m, int high) {
      List<int[]> line = this.midLine(s, 64);
      if (line.size() < 2) {
         return;
      }
      int[] a = line.get(0);
      int[] b = line.get(line.size() - 1);
      int face = PlanBuilder.facing(Integer.signum(a[0] - b[0]), Integer.signum(a[1] - b[1]));
      for (int[] q : line) {
         for (int yy = s.y + 1; yy <= s.y + high; yy++) {
            this.put(q[0], yy, q[1], m, Material.Shape.FULL, m == Material.HAY ? -1 : face);
         }
      }
   }

   /**
    * Stores along every spare block of the plain walls: `low` under `up`, `high` high (one under a window), a candle on
    * every seventh stack.
    */
   private void lining(Space s, Material low, Material up, int high) {
      int y = s.y + 1;
      int n = 0;
      for (long k : new ArrayList<>(s.wall.keySet())) {
         int x = x(k);
         int z = z(k);
         if (!s.spare(x, z)) {
            continue;
         }
         int in = s.wall.get(k);
         int tall = s.glass.contains(k) ? 1 : Math.min(high, this.ceiling(x, y, z) - y - 1);
         boolean cap = n++ % 7 == 3;
         for (int yy = y; yy < y + tall; yy++) {
            Material m = yy == y ? low : up;
            this.put(x, yy, z, m, Material.Shape.FULL, m == Material.HAY ? -1 : in);
         }
         if (cap && tall >= 1 && this.b.open(x, y + tall, z)) {
            this.put(x, y + tall, z, Material.CANDLE, Material.Shape.FULL, 1);
         }
         s.taken.add(k);
      }
   }

   /** The longest spare run down the room's middle line nearest its centre, 3 to `max` long; its blocks are taken. */
   private List<int[]> midLine(Space s, int max) {
      List<int[]> laid = new ArrayList<>();
      int[] bb = box(s);
      boolean ax = bb[2] - bb[0] >= bb[3] - bb[1];
      int from = ax ? bb[0] : bb[1];
      int to = ax ? bb[2] : bb[3];
      int centre = (from + to) / 2;
      // (The middle line first, then the lines beside it, out to 3 either side: the lane often takes the middle.)
      List<Integer> best = new ArrayList<>();
      int mid = 0;
      for (int off = 0; off <= 6 && best.size() < 5; off++) {
         int line = (ax ? (bb[1] + bb[3]) / 2 : (bb[0] + bb[2]) / 2) + (off % 2 == 0 ? off / 2 : -(off + 1) / 2);
         List<Integer> pick = new ArrayList<>();
         List<Integer> run = new ArrayList<>();
         for (int u = from; u <= to + 1; u++) {
            int[] q = ax ? new int[]{u, line} : new int[]{line, u};
            boolean ok = u <= to && s.spare(q[0], q[1]) && !s.wall.containsKey(PlanBuilder.key(q[0], 0, q[1]));
            // (A block of room kept either side of it, to work at.)
            for (int o = -1; o <= 1 && ok; o += 2) {
               int[] e = ax ? new int[]{u, line + o} : new int[]{line + o, u};
               ok = s.free.contains(PlanBuilder.key(e[0], 0, e[1])) && !s.taken.contains(PlanBuilder.key(e[0], 0, e[1]));
            }
            if (ok) {
               run.add(u);
               continue;
            }
            if (run.size() > pick.size()) {
               pick = new ArrayList<>(run);
            }
            run.clear();
         }
         if (pick.size() >= 3 && pick.size() > best.size()) {
            best = pick;
            mid = line;
         }
      }
      if (best.size() < 3) {
         return laid;
      }
      while (best.size() > max) {
         best.remove(Math.abs(best.get(0) - centre) > Math.abs(best.get(best.size() - 1) - centre) ? 0 : best.size() - 1);
      }
      for (int u : best) {
         int[] q = ax ? new int[]{u, mid} : new int[]{mid, u};
         s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
         laid.add(q);
      }
      return laid;
   }

   /** A counter along a plain wall (R-12; references 07, 14): cupboards (chests) and barrels by turns, candles on it. */
   private void counter(Space s, int len) {
      int[][] cells = new int[len][];
      for (int a = 0; a < len; a++) {
         cells[a] = new int[]{a, 0};
      }
      Spot sp = this.fit(s, cells, true);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      for (int a = 0; a < len; a++) {
         int[] q = sp.at(a, 0);
         this.put(q[0], y, q[1], a % 2 == 0 ? Material.CHEST : Material.BARREL, Material.Shape.FULL, sp.in());
         if (a % 2 == 1) {
            this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 1);
         }
      }
   }

   /** A sink: a cauldron of water against a wall between two barrels. */
   private void sink(Space s) {
      Spot sp = this.fit(s, new int[][]{{-1, 0}, {0, 0}, {1, 0}}, true);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      for (int a = -1; a <= 1; a++) {
         int[] q = sp.at(a, 0);
         this.put(q[0], y, q[1], a == 0 ? Material.WORKSTATION : Material.BARREL, Material.Shape.FULL, a == 0 ? Material.station(7, sp.in()) : sp.in());
      }
   }

   /** A pantry (R-12; reference 13): barrels two wide and two high against a wall, a candle on top. */
   private void pantry(Space s) {
      Spot sp = this.fit(s, new int[][]{{0, 0}, {1, 0}}, false);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      for (int a = 0; a <= 1; a++) {
         int[] q = sp.at(a, 0);
         this.put(q[0], y, q[1], Material.BARREL, Material.Shape.FULL, sp.in());
         this.put(q[0], y + 1, q[1], Material.BARREL, Material.Shape.FULL, sp.in());
      }
      int[] q = sp.at(0, 0);
      this.put(q[0], y + 2, q[1], Material.CANDLE, Material.Shape.FULL, 1);
   }

   /** Hooks (references: "chains and hanging pots in a kitchen"): chains from the ceiling down to 3 over a table's every other block. */
   private void hooks(Space s, List<int[]> over) {
      int y = s.y + 1;
      for (int k = 1; k < over.size(); k += 2) {
         int[] q = over.get(k);
         int top = this.ceiling(q[0], y + 3, q[1]);
         for (int yy = y + 3; yy < top; yy++) {
            this.put(q[0], yy, q[1], Material.CHAIN, Material.Shape.FULL, -1);
         }
      }
   }

   /**
    * The lord's bed (R-9, a bed by rank; references 27, 28): a double bed, its head to a plain wall, a night table with a
    * candle either side, fence posts at its foot's corners and a slab canopy over it all on dark posts, a red rug with a
    * brown border before it. Where the room has the floor, the bed is a great one built of blocks (PN-14, picks "P12":
    * bigger, only for show): a mattress of white wool 3 wide and 4 long, a red quilt (carpet) over all but the pillows.
    */
   private void fourPoster(Space s) {
      int[][] big = block(-2, 2, 3);
      int[][] cells = block(-1, 2, 2);
      Spot sp = this.fit(s, big, false, true);
      boolean great = sp != null;
      if (sp == null) {
         sp = this.fit(s, cells, false, true);
      }
      if (sp == null) {
         // (Ways that hug the walls leave no room: drawn again down the room's middle, off what stands already.)
         Set<Long> was = new HashSet<>(s.lane);
         // (The middle: the blocks farthest from the walls, counting diagonals as one.)
         Map<Long, Integer> far = new HashMap<>();
         ArrayDeque<Long> q = new ArrayDeque<>();
         for (long k : s.free) {
            for (int[] sd : PlanBuilder.SIDES) {
               if (!far.containsKey(k) && !s.free.contains(PlanBuilder.key(x(k) + sd[0], 0, z(k) + sd[1]))) {
                  far.put(k, 1);
                  q.add(k);
               }
            }
         }
         int most = 1;
         while (!q.isEmpty()) {
            long k = q.poll();
            most = Math.max(most, far.get(k));
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  long o = PlanBuilder.key(x(k) + dx, 0, z(k) + dz);
                  if (s.free.contains(o) && !far.containsKey(o)) {
                     far.put(o, far.get(k) + 1);
                     q.add(o);
                  }
               }
            }
         }
         Set<Long> mid = new HashSet<>();
         for (Map.Entry<Long, Integer> e : far.entrySet()) {
            if (e.getValue() >= Math.max(2, most - 1)) {
               mid.add(e.getKey());
            }
         }
         Set<Long> stood = new HashSet<>(s.taken);
         stood.retainAll(s.free);
         s.free.removeAll(stood);
         s.lanes(s.ways, mid);
         s.free.addAll(stood);
         // (The great bed first, then the double bed; last, against a wall with windows: they start over the bed's head.)
         for (int t = 0; t < 4 && sp == null; t++) {
            sp = this.fit(s, t % 2 == 0 ? big : cells, t >= 2, true);
            great = sp != null && t % 2 == 0;
         }
         if (sp == null) {
            s.lane.clear();
            s.lane.addAll(was);
            this.doubleBed(s, 14);
            return;
         }
      }
      int y = s.y + 1;
      int toWall = (sp.in() + 2) % 4;
      if (great) {
         this.greatBed(s, sp, y);
         return;
      }
      for (int a = -1; a <= 2; a++) {
         for (int d = 0; d <= 2; d++) {
            int[] q = sp.at(a, d);
            boolean side = a == -1 || a == 2;
            if (!side && d <= 1) {
               this.put(q[0], y, q[1], d == 0 ? Material.BED_HEAD : Material.BED_FOOT, Material.Shape.FULL, 14 << 2 | toWall);
            } else if (side && d == 0) {
               this.put(q[0], y, q[1], Material.TABLE, Material.Shape.FULL, -1);
               this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2);
            } else if (side && d == 2) {
               for (int h = 0; h < 3; h++) {
                  this.put(q[0], y + h, q[1], Material.LAMP_PILLAR, Material.Shape.FULL, -1);
               }
            } else if (!side) {
               this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 12);
            }
            boolean post = side && d != 1;
            this.put(q[0], y + 3, q[1], post ? Material.TIMBER_POST : Material.STEP_WOOD, post ? Material.Shape.FULL : Material.Shape.SLAB, -1);
         }
      }
      // (The rug: red inside a brown border, over the free floor before the bed.)
      for (int a = -2; a <= 3; a++) {
         for (int d = 3; d <= 5; d++) {
            int[] q = sp.at(a, d);
            long k = PlanBuilder.key(q[0], 0, q[1]);
            if (s.free.contains(k) && !s.taken.contains(k)) {
               boolean border = a == -2 || a == 3 || d == 5;
               this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, border ? 12 : 14);
            }
         }
      }
   }

   /** The cells a0..a1 along a wall and 0..d1 out from it. */
   private static int[][] block(int a0, int a1, int d1) {
      int[][] cells = new int[(a1 - a0 + 1) * (d1 + 1)][];
      int n = 0;
      for (int a = a0; a <= a1; a++) {
         for (int d = 0; d <= d1; d++) {
            cells[n++] = new int[]{a, d};
         }
      }
      return cells;
   }

   /**
    * The lord's great bed (PN-14), its head to the wall at `sp`: the mattress (white wool, TENT_CLOTH being dyed wool by
    * its facing) 3 across and 4 long, the pillows' row bare, a red quilt (carpet) over the rest; a night table with a
    * candle either side of the head, a post either side of the foot, a slab canopy over all on dark posts, brown carpet
    * between; a red rug in a brown border before it.
    */
   private void greatBed(Space s, Spot sp, int y) {
      this.marks.put(s.r.id() + "-bed", new int[]{sp.x(), s.y, sp.z(), sp.in()});
      for (int a = -2; a <= 2; a++) {
         for (int d = 0; d <= 3; d++) {
            int[] q = sp.at(a, d);
            boolean side = a == -2 || a == 2;
            if (!side) {
               this.put(q[0], y, q[1], Material.TENT_CLOTH, Material.Shape.FULL, 0);
               if (d > 0) {
                  this.put(q[0], y + 1, q[1], Material.CARPET, Material.Shape.FULL, 14);
               }
            } else if (d == 0) {
               this.put(q[0], y, q[1], Material.TABLE, Material.Shape.FULL, -1);
               this.put(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2);
            } else if (d == 3) {
               for (int h = 0; h < 3; h++) {
                  this.put(q[0], y + h, q[1], Material.LAMP_PILLAR, Material.Shape.FULL, -1);
               }
            } else {
               this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 12);
            }
            boolean post = side && (d == 0 || d == 3);
            this.put(q[0], y + 3, q[1], post ? Material.TIMBER_POST : Material.STEP_WOOD, post ? Material.Shape.FULL : Material.Shape.SLAB, -1);
         }
      }
      for (int a = -3; a <= 3; a++) {
         for (int d = 4; d <= 6; d++) {
            int[] q = sp.at(a, d);
            long k = PlanBuilder.key(q[0], 0, q[1]);
            if (s.free.contains(k) && !s.taken.contains(k)) {
               boolean border = a == -3 || a == 3 || d == 6;
               this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, border ? 12 : 14);
            }
         }
      }
   }

   /** A guest's bed (R-9; reference 26): a double bed, a chest at its foot, a night table with a candle at its head. */
   private void doubleBed(Space s, int colour) {
      int y = s.y + 1;
      Spot sp = this.fit(s, new int[][]{{-1, 0}, {0, 0}, {1, 0}, {0, 1}, {1, 1}, {0, 2}, {1, 2}}, false);
      if (sp == null) {
         sp = this.fit(s, new int[][]{{0, 0}, {0, 1}}, false);
         if (sp != null) {
            int[] h = sp.at(0, 0);
            int[] f = sp.at(0, 1);
            this.put(h[0], y, h[1], Material.BED_HEAD, Material.Shape.FULL, colour << 2 | (sp.in() + 2) % 4);
            this.put(f[0], y, f[1], Material.BED_FOOT, Material.Shape.FULL, colour << 2 | (sp.in() + 2) % 4);
         }
         return;
      }
      for (int a = 0; a <= 1; a++) {
         int[] h = sp.at(a, 0);
         int[] f = sp.at(a, 1);
         int[] c = sp.at(a, 2);
         this.put(h[0], y, h[1], Material.BED_HEAD, Material.Shape.FULL, colour << 2 | (sp.in() + 2) % 4);
         this.put(f[0], y, f[1], Material.BED_FOOT, Material.Shape.FULL, colour << 2 | (sp.in() + 2) % 4);
         this.put(c[0], y, c[1], Material.CHEST, Material.Shape.FULL, sp.in());
      }
      int[] t = sp.at(-1, 0);
      this.put(t[0], y, t[1], Material.TABLE, Material.Shape.FULL, -1);
      this.put(t[0], y + 1, t[1], Material.CANDLE, Material.Shape.FULL, 1);
   }

   /**
    * Bunks (R-9; reference 29) for the garrison and the servants, as the user's bunk bed (the 28th list's 0z.26, read from
    * their save): a bed with a second one over it on a plank shelf, at each end an open door, its leaf across the bed's
    * end, and an open trapdoor over it, the upper bunk's rail; the head end against the wall, a chest beside it; along
    * the walls as far as they go.
    */
   private void bunks(Space s) {
      for (int n = 0; n < 24; n++) {
         Spot sp = this.fit(s, new int[][]{{0, 0}, {0, 1}, {0, 2}, {0, 3}, {1, 0}, {-1, 0}, {-1, 1}, {1, 1}, {-1, 2}, {1, 2}, {-1, 3}, {1, 3}}, false);
         if (sp == null) {
            return;
         }
         this.bunk(sp, s.y + 1);
         int[] c = sp.at(1, 0);
         this.put(c[0], s.y + 1, c[1], Material.CHEST, Material.Shape.FULL, sp.in());
         // (Of the blocks either side only the chest's stays taken, and the one by the wall on the other side.)
         for (int d = 1; d <= 3; d++) {
            for (int a : new int[]{-1, 1}) {
               int[] q = sp.at(a, d);
               s.taken.remove(PlanBuilder.key(q[0], 0, q[1]));
            }
         }
      }
   }

   /** The user's bunk bed (0z.26, `Bunk`) on a spot, its end board against the wall. */
   private void bunk(Spot sp, int y) {
      for (ChunkWork.Block k : Bunk.blocks(sp.x(), sp.z(), y, sp.in())) {
         this.put(k.x(), k.y(), k.z(), k.material(), k.shape(), k.facing());
      }
   }

   /**
    * A fireplace (R-11; reference 35) in the middle of a plain wall: a stone breast 3 wide, the fire in its middle behind a
    * fence rail, a plank mantel on upturned stairs with a candle at each end, the breast narrowing by stairs to a flue
    * that runs up into the ceiling, a rug before it.
    */
   private void fireplace(Space s) {
      Spot sp = this.fit(s, new int[][]{{-1, 0}, {0, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}, {0, 2}}, false, true);
      if (sp == null) {
         return;
      }
      int y = s.y + 1;
      int toWall = (sp.in() + 2) % 4;
      int[] c = sp.at(0, 0);
      int ceil = y + 1;
      while (ceil < y + 32 && this.b.open(c[0], ceil, c[1])) {
         ceil++;
      }
      this.put(c[0], y, c[1], Material.CAMPFIRE, Material.Shape.FULL, -1);
      for (int yy = y + 1; yy < ceil; yy++) {
         this.put(c[0], yy, c[1], Material.CHIMNEY, Material.Shape.FULL, -1);
      }
      for (int a : new int[]{-1, 1}) {
         int[] q = sp.at(a, 0);
         for (int yy = y; yy <= y + 2; yy++) {
            this.put(q[0], yy, q[1], Material.CHIMNEY, Material.Shape.FULL, -1);
         }
         // (The breast's shoulders step in toward the flue.)
         int[] mid = sp.at(0, 0);
         this.put(q[0], y + 3, q[1], Material.CHIMNEY, Material.Shape.STAIRS, PlanBuilder.facing(mid[0] - q[0], mid[1] - q[1]));
      }
      for (int a = -1; a <= 1; a++) {
         int[] q = sp.at(a, 1);
         this.put(q[0], y + 2, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, toWall);
         if (a != 0) {
            this.put(q[0], y + 3, q[1], Material.CANDLE, Material.Shape.FULL, 3);
         } else {
            this.put(q[0], y, q[1], Material.TABLE, Material.Shape.FULL, -1);
         }
      }
      // (The rug, and the blocks beside the rail free again for a chair.)
      for (int a = -1; a <= 1; a++) {
         int[] q = sp.at(a, 2);
         long k = PlanBuilder.key(q[0], 0, q[1]);
         if (s.free.contains(k) && (a == 0 || !s.taken.contains(k))) {
            this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 14);
         }
      }
   }

   /** A room's free floor's box: {min x, min z, max x, max z}. */
   private static int[] box(Space s) {
      int[] bb = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (long k : s.free) {
         bb[0] = Math.min(bb[0], x(k));
         bb[1] = Math.min(bb[1], z(k));
         bb[2] = Math.max(bb[2], x(k));
         bb[3] = Math.max(bb[3], z(k));
      }
      return bb;
   }

   /**
    * Long tables down a hall (R-10; references 05, 32, 37): rows along its length, a wall's width of floor kept round
    * them, each a plank top on the free blocks with high-backed chairs (a stair seat, a trapdoor back) either side, a
    * candle on every third block; in the great hall chandeliers over the middle on chains. The servants' hall has plain
    * benches (stairs, 3 or more long) for chairs. The great hall's tables are two blocks wide where that keeps its rows
    * (PN-12, picks "P12"; wider halls get a third row and more).
    */
   private void tables(Space s, boolean great) {
      int[] bb = box(s);
      boolean ax = bb[2] - bb[0] >= bb[3] - bb[1];
      int lo = ax ? bb[1] : bb[0];
      int hi = ax ? bb[3] : bb[2];
      int from = ax ? bb[0] : bb[1];
      int to = ax ? bb[2] : bb[3];
      int width = hi - lo + 1;
      // (A row is chair, table, chair and a gap: 4 across, 5 with a table 2 wide.)
      int tw = great && (width - 1) / 5 >= Math.min(2, (width - 1) / 4) ? 2 : 1;
      int pitch = tw + 3;
      int bands = Math.max(1, (width - 1) / pitch);
      int first = lo + (width - (bands * pitch - 1)) / 2;
      int y = s.y + 1;
      for (int bnd = 0; bnd < bands; bnd++) {
         int t = first + bnd * pitch + 1;
         // (One row: chair, table, chair across it; runs of 3 or more only.)
         List<Integer> run = new ArrayList<>();
         for (int u = from + 2; u <= to - 2 + 1; u++) {
            boolean ok = u <= to - 2;
            for (int o = -1; o <= tw && ok; o++) {
               int[] q = ax ? new int[]{u, t + o} : new int[]{t + o, u};
               ok = s.spare(q[0], q[1]);
            }
            if (ok) {
               run.add(u);
               continue;
            }
            if (run.size() >= 3) {
               for (int v : run) {
                  for (int a = 0; a < tw; a++) {
                     int[] c = ax ? new int[]{v, t + a} : new int[]{t + a, v};
                     this.put(c[0], y, c[1], Material.STEP_WOOD, Material.Shape.SLAB_TOP, -1);
                     // (Candles every third block, on the two halves by turns.)
                     if ((v - run.get(0)) % 3 == 1 && (v - run.get(0)) / 3 % tw == a) {
                        this.put(c[0], y + 1, c[1], Material.CANDLE, Material.Shape.FULL, 3);
                     }
                     s.taken.add(PlanBuilder.key(c[0], 0, c[1]));
                  }
                  for (int o : new int[]{-1, tw}) {
                     int[] q = ax ? new int[]{v, t + o} : new int[]{t + o, v};
                     int way = ax ? (o < 0 ? 2 : 0) : (o < 0 ? 1 : 3);
                     // (The seat faces the table; its back, a trapdoor, stands up behind it.)
                     int back = (way + 2) % 4;
                     this.put(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, back);
                     if (great) {
                        int[] bk = {q[0] + WAYS[back][0], q[1] + WAYS[back][1]};
                        if (s.spare(bk[0], bk[1]) || s.lane.contains(PlanBuilder.key(bk[0], 0, bk[1]))) {
                           this.put(q[0], y + 1, q[1], Material.SHUTTER, Material.Shape.FULL, way);
                        }
                     }
                     s.taken.add(PlanBuilder.key(q[0], 0, q[1]));
                  }
               }
            }
            run.clear();
         }
      }
      if (great) {
         int mid = (lo + hi) / 2;
         int len = to - from;
         this.marks.put(s.r.id() + "-tables", new int[]{ax ? (from + to) / 2 : mid, s.y, ax ? mid : (from + to) / 2, ax ? 1 : 0});
         for (int c = 1; c <= 3; c++) {
            int u = from + len * c / 4;
            this.chandelier(s, ax ? u : mid, ax ? mid : u);
         }
      }
   }

   /**
    * A chandelier (R-10; reference 37) hung on a chain from the ceiling: a fence cross 3 wide at floor+7, a lantern under
    * each arm's end and a candle on it.
    */
   private void chandelier(Space s, int x, int z) {
      int ceil = s.y + 9;
      while (ceil < s.y + 32 && this.b.open(x, ceil, z)) {
         ceil++;
      }
      int at = s.y + 7;
      if (ceil <= at + 1) {
         return;
      }
      for (int yy = at + 1; yy < ceil; yy++) {
         this.put(x, yy, z, Material.CHAIN, Material.Shape.FULL, -1);
      }
      this.put(x, at, z, Material.TABLE, Material.Shape.FULL, -1);
      for (int[] w : WAYS) {
         int ax = x + w[0];
         int az = z + w[1];
         if (this.b.open(ax, at, az) && this.b.open(ax, at - 1, az)) {
            this.put(ax, at, az, Material.TABLE, Material.Shape.FULL, -1);
            this.put(ax, at + 1, az, Material.CANDLE, Material.Shape.FULL, 2);
            this.put(ax, at - 1, az, Material.LANTERN_HANGING, Material.Shape.FULL, -1);
         }
      }
   }

   /**
    * The throne (references: the old castles' throne hall): at the hall's end farthest from its doors, a dais across it
    * two blocks deep and a slab step before it, the throne on it (a stair seat between trapdoor arms, its back to the
    * wall), a red runner from the step down the hall's middle.
    */
   private void throne(Space s) {
      int[] bb = box(s);
      boolean ax = bb[2] - bb[0] >= bb[3] - bb[1];
      int lo = ax ? bb[0] : bb[1];
      int hi = ax ? bb[2] : bb[3];
      double doors = 0.0;
      int n = 0;
      for (long k : s.lane) {
         doors += ax ? x(k) : z(k);
         n++;
      }
      boolean atHi = n == 0 || doors / n < (lo + hi) / 2.0;
      int end = atHi ? hi : lo;
      int dir = atHi ? -1 : 1;
      int mid = ax ? (bb[1] + bb[3]) / 2 : (bb[0] + bb[2]) / 2;
      int y = s.y + 1;
      int toEnd = ax ? (atHi ? 1 : 3) : (atHi ? 2 : 0);
      for (int o = -3; o <= 3; o++) {
         for (int d = 0; d <= 2; d++) {
            int u = end + dir * d;
            int[] q = ax ? new int[]{u, mid + o} : new int[]{mid + o, u};
            long k = PlanBuilder.key(q[0], 0, q[1]);
            if (!s.free.contains(k)) {
               continue;
            }
            s.taken.add(k);
            this.put(q[0], y, q[1], d < 2 ? Material.WALL_DARK : Material.STEP, d < 2 ? Material.Shape.FULL : Material.Shape.SLAB, -1);
            if (d < 2 && o != 0 && Math.abs(o) <= 1 && d == 0) {
               this.put(q[0], y + 1, q[1], Material.SHUTTER, Material.Shape.FULL, toEnd);
            }
         }
      }
      int[] seat = ax ? new int[]{end, mid} : new int[]{mid, end};
      this.put(seat[0], y + 1, seat[1], Material.STAIR_WOOD, Material.Shape.STAIRS, toEnd);
      this.put(seat[0], y + 2, seat[1], Material.TIMBER_POST, Material.Shape.FULL, -1);
      for (int u = end + dir * 3; u != (atHi ? lo : hi) + dir; u += dir) {
         int[] q = ax ? new int[]{u, mid} : new int[]{mid, u};
         if (s.free.contains(PlanBuilder.key(q[0], 0, q[1])) && this.b.open(q[0], y, q[1])) {
            this.put(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 14);
         }
      }
   }

   /**
    * Lights hung under the ceiling (or the vault's slab) until every free block is near one: on a chain in rooms 9 or more
    * high (the references' "lanterns on chains"), else straight under it. Lights already there count.
    */
   private void light(Space s) {
      List<int[]> lights = this.lightsIn(s);
      List<Long> order = new ArrayList<>(s.free);
      for (long k : order) {
         int x = x(k);
         int z = z(k);
         if (near(lights, x, z, REACH)) {
            continue;
         }
         // (The light over the block, else over the nearest free block where it can hang.)
         int[] at = null;
         for (int dd = 0; dd <= 3 && at == null; dd++) {
            for (long o : order) {
               if (Math.abs(x(o) - x) + Math.abs(z(o) - z) == dd && (at = this.hang(s, x(o), z(o))) != null) {
                  break;
               }
            }
         }
         if (at != null) {
            lights.add(at);
         }
      }
   }

   /**
    * Hangs a light over a block (on a chain where the ceiling is 9 or more up, a room open to the floor over it too): {x,
    * z}, or null if it can't hang.
    */
   private int[] hang(Space s, int x, int z) {
      int ceil = -1;
      for (int yy = s.y + 3; yy <= s.y + 32; yy++) {
         if (!this.b.open(x, yy, z)) {
            ceil = yy;
            break;
         }
      }
      Material c = ceil < 0 ? null : this.b.at(x, ceil, z);
      if (ceil < s.y + 4 || c == Material.WINDOW || c == Material.LANTERN_HANGING || c == Material.CHAIN) {
         return null;
      }
      int lamp = ceil - s.y >= 9 ? s.y + 6 : ceil - 1;
      // (A house's ground floor keeps 3 clear for riders: under the gate passage's vault, 4 up, a light hung under it stood
      // in the horses' 3 x 3 way; it is set into the vault instead, hanging from the floor over it.)
      if (this.b.p.house() && s.y == this.b.base && lamp < s.y + 4) {
         Material over = this.b.at(x, ceil + 1, z);
         if (over == null || over == Material.AIR) {
            return null;
         }
         this.b.put(x, ceil, z, Material.LANTERN_HANGING);
         return new int[]{x, z};
      }
      for (int yy = lamp + 1; yy < ceil; yy++) {
         this.b.put(x, yy, z, Material.CHAIN);
      }
      this.b.put(x, lamp, z, Material.LANTERN_HANGING);
      return new int[]{x, z};
   }

   /** The lights standing or hanging in a room's space. */
   private List<int[]> lightsIn(Space s) {
      List<int[]> out = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      for (long k : s.free) {
         for (int[] sd : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int x = x(k) + sd[0];
            int z = z(k) + sd[1];
            for (int yy = s.y + 1; yy < s.y + s.h; yy++) {
               if (lit(this.b.at(x, yy, z)) && seen.add(PlanBuilder.key(x, 0, z))) {
                  out.add(new int[]{x, z});
               }
            }
         }
      }
      return out;
   }

   static boolean lit(Material m) {
      return m != null && switch (m) {
         case LANTERN_HANGING, LANTERN, CANDLE, TORCH, CAMPFIRE, FIRE_BASKET, LAMP_POST, LAMP_CAP, MAGMA -> true;
         default -> false;
      };
   }

   private static boolean near(List<int[]> lights, int x, int z, int reach) {
      for (int[] l : lights) {
         if (Math.abs(l[0] - x) + Math.abs(l[1] - z) <= reach) {
            return true;
         }
      }
      return false;
   }

   /** A fault for any free block of a room farther than DARK from every light in it. */
   private void darkCheck(Space s) {
      List<int[]> lights = this.lightsIn(s);
      for (long k : s.free) {
         if (!near(lights, x(k), z(k), DARK)) {
            this.faults.add("dark: " + s.r.id() + " at " + x(k) + " " + (s.y + 1) + " " + z(k));
            return;
         }
      }
   }
}
