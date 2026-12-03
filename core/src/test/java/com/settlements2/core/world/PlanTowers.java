/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * The ways into a plan castle's drum towers and up onto its open curtain walks (the user's 28th list, 0z.23: "there
 * should be doors at the ground for all outer castle towers, and also stairs leading to the outer castle wall platforms
 * like we have for settlement wall platforms"; 0z.24: "also doors from outer castle wall platforms to the tower platform
 * to the next wall platform, like settlement walls"). As on the settlement walls (ChunkLayout's hollow towers,
 * WallStairs):
 * <ul>
 *    <li>each drum hollowed inside a shell two blocks thick, a floor every storey (and at the walk's own level where a
 *    curtain walk meets it), a ladder against the shell from the ground up through every floor and out onto its top, a
 *    light on every floor, and a door at its foot onto the open ground (else a room) beside it;</li>
 *    <li>a door from each curtain walk that meets a drum into the drum's floor at that level, so the walk runs on through
 *    the tower to the next walk;</li>
 *    <li>flights of stairs up the inner face of an open curtain walk: two wide, all stair blocks on a stone foot, a
 *    landing of full blocks level with the walk, about every 48 blocks, on the sides square to the world (the settlement
 *    walls' fewer flights on slanting ones).</li>
 * </ul>
 * Laid after the vaults and before the furniture, which keeps clear of the doors (their aprons).
 */
final class PlanTowers {
   /** The drums' shells are this thick. */
   static final int SHELL = 2;
   /** A way out through a shell (and the wall it meets) is this many blocks long at most. */
   private static final int THROUGH = 4;
   /** A flight about every this many blocks along a walk (WallStairs'). */
   private static final int EVERY = WallStairs.EVERY;
   /** Two flights' feet are at least this far apart. */
   private static final double APART = 28.0;
   /** The ground kept clear before a flight's foot, along it. */
   private static final int APPROACH = 3;

   private final PlanBuilder b;
   /** Faults that stop the export: a drum with no wall for its ladder. */
   final List<String> faults = new ArrayList<>();
   /** Drums with no door at the foot or from a walk that meets them (nothing open beside them), for the notes. */
   final List<String> notes = new ArrayList<>();
   /** The open walks: each ring whose top is a walk, by its top block's level over the base. */
   final Map<CastlePlan.Ring, Integer> walks = new LinkedHashMap<>();
   /** What was laid, for the tests: each drum's door at the foot {x, y, z}, its doors from the walks, its ladder {x, z, top}. */
   final Map<CastlePlan.Shape, int[]> feet = new LinkedHashMap<>();
   final Map<CastlePlan.Shape, List<int[]>> walkDoors = new LinkedHashMap<>();
   final Map<CastlePlan.Shape, int[]> ladders = new LinkedHashMap<>();
   /** The drums climbed by a stair round the wall (pick Q13), not a ladder. */
   final Map<CastlePlan.Shape, TowerStair> stairs = new LinkedHashMap<>();
   /** The drums whose stair comes out under a stair-head room on their open top (pick Q15). */
   final Set<CastlePlan.Shape> heads = new HashSet<>();
   /** The flights' steps {x, y, z}, one list a flight. */
   final List<List<int[]>> flights = new ArrayList<>();

   PlanTowers(PlanBuilder b) {
      this.b = b;
   }

   void lay() {
      for (CastlePlan.Ring r : this.b.p.rings) {
         int top = this.walkTop(r);
         if (top > 0) {
            this.walks.put(r, top);
         }
      }
      for (CastlePlan.Shape sh : this.b.p.shapes) {
         if (sh.floor().equals("G") && sh.kind().equals("tower") && sh.circle() != null && this.b.rims.containsKey(sh)) {
            this.drum(sh);
         }
      }
      for (Map.Entry<CastlePlan.Ring, Integer> e : this.walks.entrySet()) {
         this.flights(e.getKey(), e.getValue());
      }
      // (The capital's outer walk: two more up the slanting sides by the gate, pick Q11.)
      CastlePlan.Ring outer = null;
      for (CastlePlan.Ring r : this.b.p.rings) {
         outer = outer == null || r.r() > outer.r() ? r : outer;
      }
      if ("capital".equals(this.b.p.key) && outer != null && this.walks.containsKey(outer)) {
         this.slants(outer, this.walks.get(outer));
      }
      // (The drums' half-timber last, over their doors and windows: LIST-31 1c.10.)
      for (CastlePlan.Shape sh : this.b.p.shapes) {
         if (sh.floor().equals("G") && sh.kind().equals("tower") && sh.circle() != null && this.b.rims.containsKey(sh)) {
            this.timber(sh);
         }
      }
   }

   /**
    * A drum half-timbered over its two stone floors (the user's pick of LIST-31 1c.10, option 1 of
    * docs/previews/tower-floor-options.png, "this is wat i want", as the market towns' and towns' castle towers): its
    * outer face's stone to two under its rim a post every third block round with plaster between, a dark band at each
    * floor line and a beam a block out of it (an upside-down stair) on a log bracket at each post; its windows and doors
    * kept; where the open air is before it only (not against the ranges or the walls). Not in hot lands.
    */
   private void timber(CastlePlan.Shape sh) {
      if (this.b.climate == Style.Climate.HOT) {
         return;
      }
      double[] c = sh.circle();
      int base = this.b.base;
      int rim = this.b.rims.get(sh);
      int storey = this.b.p.storey;
      List<ChunkWork.Block> laid = new ArrayList<>();
      for (int x = (int)Math.floor(c[0] - c[2]) - 1; x <= (int)Math.ceil(c[0] + c[2]); x++) {
         for (int z = (int)Math.floor(c[1] - c[2]) - 1; z <= (int)Math.ceil(c[1] + c[2]); z++) {
            double dx = x + 0.5 - c[0];
            double dz = z + 0.5 - c[1];
            if (Math.hypot(dx, dz) > c[2]) {
               continue;
            }
            boolean post = Math.floorMod((int)Math.floor((Math.atan2(dz, dx) + Math.PI) * c[2]), 3) == 0;
            for (int y = base + 2 * storey; y <= rim - 2; y++) {
               ChunkWork.Block k = this.b.blocks.get(PlanBuilder.key(x, y, z));
               if (k == null || k.shape() != Material.Shape.FULL
                  || k.material() != Material.WALL && k.material() != Material.WALL_DARK && k.material() != Material.WALL_MOSSY) {
                  continue;
               }
               int out = -1;
               for (int w = 0; w < 4 && out < 0; w++) {
                  int nx = x + PlanFurnish.WAYS[w][0];
                  int nz = z + PlanFurnish.WAYS[w][1];
                  if (Math.hypot(nx + 0.5 - c[0], nz + 0.5 - c[1]) > c[2] && this.b.outside(nx, y, nz)) {
                     out = w;
                  }
               }
               if (out < 0) {
                  continue;
               }
               boolean band = Math.floorMod(y - base, storey) == 0;
               laid.add(new ChunkWork.Block(x, y, z, band || post ? Material.HOUSE_POST : Material.PLASTER));
               int nx = x + PlanFurnish.WAYS[out][0];
               int nz = z + PlanFurnish.WAYS[out][1];
               // (The beam out over a drop only: over a curtain's walk its bracket stood in the walk's doorway.)
               if (band && this.b.outside(nx, y - 1, nz) && this.b.outside(nx, y - 2, nz) && this.b.outside(nx, y - 3, nz)) {
                  laid.add(new ChunkWork.Block(nx, y, nz, Material.BEAM, Material.Shape.STAIRS_TOP, (out + 2) % 4));
                  if (post && this.b.outside(nx, y - 1, nz)) {
                     laid.add(new ChunkWork.Block(nx, y - 1, nz, Material.HOUSE_POST));
                  }
               }
            }
         }
      }
      laid.forEach(this.b::put);
   }

   // ------------------------------------------------------------------------------------------------------------ the walks

   /** A ring's top block's level over the base where its top is an open walk (bare along most of its length), else 0. */
   private int walkTop(CastlePlan.Ring r) {
      int top = r.height() - 1;
      int y = this.b.base + top;
      int open = 0;
      int all = 0;
      double[][] o = r.outer();
      double[] c = centre(o);
      for (int i = 0; i < o.length; i++) {
         double[] side = side(o, i, c);
         for (double t = 0.25; t <= 0.75; t += 0.05) {
            int x = (int)Math.floor(o[i][0] + side[0] * side[4] * t + side[2] * r.wall() / 2.0);
            int z = (int)Math.floor(o[i][1] + side[1] * side[4] * t + side[3] * r.wall() / 2.0);
            all++;
            open += this.solid(x, y, z) && this.b.open(x, y + 1, z) && this.b.open(x, y + 2, z) ? 1 : 0;
         }
      }
      return all > 0 && open * 4 >= all * 3 ? top : 0;
   }

   /** A walk's block at a top `y` (absolute): stone there, nothing over it for three. */
   private boolean walk(int x, int y, int z) {
      return this.solid(x, y, z) && this.b.open(x, y + 1, z) && this.b.open(x, y + 2, z) && this.b.open(x, y + 3, z);
   }

   // ------------------------------------------------------------------------------------------------------------ the drums

   private void drum(CastlePlan.Shape sh) {
      double[] c = sh.circle();
      int base = this.b.base;
      int rim = this.b.rims.get(sh);
      int roof = rim - base;
      double inner = c[2] - SHELL;
      // The inside: the blocks within the shell that no room but the drum's own has on any floor.
      Set<Long> in = new HashSet<>();
      List<int[]> cells = new ArrayList<>();
      for (int x = (int)Math.floor(c[0] - inner) - 1; x <= (int)Math.ceil(c[0] + inner); x++) {
         for (int z = (int)Math.floor(c[1] - inner) - 1; z <= (int)Math.ceil(c[1] + inner); z++) {
            if (Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]) <= inner && this.own(x, z, c)) {
               in.add(PlanBuilder.key(x, 0, z));
               cells.add(new int[]{x, z});
            }
         }
      }
      String name = "drum " + Math.round(c[0]) + "," + Math.round(c[1]);
      if (cells.size() < 9 || roof < 6) {
         this.notes.add(name + ": too small inside to enter");
         return;
      }
      // The walk that meets it: a walk's block just outside the drum, level with a walk's top.
      int walk = -1;
      for (int top : this.walks.values()) {
         for (int x = (int)Math.floor(c[0] - c[2]) - 2; x <= (int)Math.ceil(c[0] + c[2]) + 1 && walk < 0; x++) {
            for (int z = (int)Math.floor(c[1] - c[2]) - 2; z <= (int)Math.ceil(c[1] + c[2]) + 1 && walk < 0; z++) {
               double d = Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]);
               if (d > c[2] && d <= c[2] + 1.5 && this.walk(x, base + top, z)) {
                  walk = top;
               }
            }
         }
      }
      // A floor every storey, the walk's own level where it meets one (each room at least 4 high), the top over all.
      List<Integer> levels = new ArrayList<>(List.of(0));
      int storey = this.b.p.storey;
      int stop = walk > 0 ? walk : roof;
      for (int l = storey; l + 5 <= stop; l += storey) {
         levels.add(l);
      }
      if (walk > 0) {
         for (int l = walk; l + 5 <= roof; l += storey) {
            levels.add(l);
         }
      }
      // (Everything inside goes: the drum's fill and its own sealed rooms' floors, walls and flat tops.)
      for (int[] q : cells) {
         this.b.put(q[0], base, q[1], Material.PAVING);
         for (int y = 1; y < roof; y++) {
            this.b.put(q[0], base + y, q[1], levels.contains(y) ? Material.HOUSE_FLOOR : Material.AIR);
         }
      }
      // The door at the foot: onto open ground first, else into a room that is used.
      double[] mid = this.middle();
      int[] foot = this.best(this.ways(in, cells, base, (x, z) -> this.ground(x, z, true)), c, mid);
      if (foot == null) {
         foot = this.best(this.ways(in, cells, base, (x, z) -> this.ground(x, z, false)), c, mid);
      }
      if (foot != null) {
         this.door(foot, base);
         this.feet.put(sh, new int[]{foot[5], base, foot[6]});
      } else {
         this.notes.add(name + ": no door at its foot (no open ground or used room beside it)");
      }
      // The doors from the walks: one a walk (their blocks outside at least 6 apart), the shortest ways first.
      final int wy = base + walk;
      List<int[]> ways = walk > 0 ? this.ways(in, cells, wy, (x, z) -> !this.inDrum(x, z) && this.walk(x, wy, z)) : new ArrayList<>();
      ways.sort((p, q) -> Double.compare(score(p, c, null), score(q, c, null)));
      // The stair round the wall where it fits and keeps those doors (pick Q13), else the ladder.
      List<Integer> tops = new ArrayList<>();
      for (int l : levels) {
         if (l > 0) {
            tops.add(base + l);
         }
      }
      tops.add(rim);
      List<int[]> doors = new ArrayList<>();
      TowerStair stair = this.stair(c, in, cells, base, tops, rim, foot, ways, wy, doors);
      if (stair == null) {
         doors = apart(ways);
      }
      for (int[] w : doors) {
         this.door(w, wy);
      }
      if (walk > 0) {
         if (doors.isEmpty()) {
            this.notes.add(name + ": no door from the walk (nothing open beside it at the walk's level)");
         }
         this.walkDoors.put(sh, doors.stream().map(w -> new int[]{w[5], wy, w[6]}).toList());
      }
      if (stair != null) {
         this.stairs.put(sh, stair);
         this.layStair(sh, c, cells, base, levels, rim, stair, foot, doors, wy);
         return;
      }
      // The ladder: against the shell, clear of the doors' ways in, near the door at the foot, out onto the top.
      List<int[]> ins = new ArrayList<>(doors);
      if (foot != null) {
         ins.add(foot);
      }
      int[] ladder = null;
      double score = Double.MAX_VALUE;
      for (int[] q : cells) {
         boolean clear = true;
         for (int[] w : ins) {
            clear &= Math.max(Math.abs(q[0] - w[0]), Math.abs(q[1] - w[1])) >= 2;
         }
         if (!clear) {
            continue;
         }
         for (int[] s : PlanBuilder.SIDES) {
            if (in.contains(PlanBuilder.key(q[0] + s[0], 0, q[1] + s[1])) || !in.contains(PlanBuilder.key(q[0] - s[0], 0, q[1] - s[1]))) {
               continue;
            }
            boolean behind = true;
            for (int y = base + 1; y <= rim && behind; y++) {
               behind = this.solid(q[0] + s[0], y, q[1] + s[1]);
            }
            if (!behind) {
               continue;
            }
            boolean out = this.b.open(q[0], rim + 1, q[1]) && this.b.open(q[0], rim + 2, q[1]);
            double sc = (out ? 0.0 : 1000.0) + (foot == null ? 0.0 : Math.hypot(q[0] - foot[0], q[1] - foot[1]));
            if (sc < score) {
               score = sc;
               ladder = new int[]{q[0], q[1], PlanBuilder.facing(-s[0], -s[1]), out ? rim : rim - 1};
            }
         }
      }
      if (ladder == null) {
         this.faults.add(name + ": no wall for its ladder");
      } else {
         for (int y = base + 1; y <= ladder[3]; y++) {
            this.b.put(new ChunkWork.Block(ladder[0], y, ladder[1], Material.LADDER, Material.Shape.FULL, ladder[2]));
         }
         this.ladders.put(sh, new int[]{ladder[0], ladder[1], ladder[3]});
      }
      // A light on every floor, hung from its ceiling over the block nearest the middle (not the ladder's).
      for (int k = 0; k < levels.size(); k++) {
         int ceil = base + (k + 1 < levels.size() ? levels.get(k + 1) : roof);
         int[] at = null;
         double near = Double.MAX_VALUE;
         for (int[] q : cells) {
            double d = Math.hypot(q[0] + 0.5 - c[0], q[1] + 0.5 - c[1]);
            if (d < near && (ladder == null || q[0] != ladder[0] || q[1] != ladder[1]) && this.solid(q[0], ceil, q[1])
               && this.b.open(q[0], ceil - 1, q[1]) && ceil - 1 > base + levels.get(k) + 2) {
               near = d;
               at = q;
            }
         }
         if (at != null) {
            this.b.put(new ChunkWork.Block(at[0], ceil - 1, at[1], Material.LANTERN_HANGING, Material.Shape.FULL, -1));
         }
      }
   }

   /** The ways at least 6 apart (their blocks outside), in their order. */
   private static List<int[]> apart(List<int[]> ways) {
      List<int[]> got = new ArrayList<>();
      for (int[] w : ways) {
         boolean apart = true;
         for (int[] d : got) {
            apart &= Math.hypot(w[5] - d[5], w[6] - d[6]) >= 6.0;
         }
         if (apart) {
            got.add(w);
         }
      }
      return got;
   }

   /**
    * The stair round a drum's wall (the 28th list's 0z.23, pick Q13: "stairs round the wall if theres enough space, ladders
    * if theresnt enough space"): TowerStair's, as in the market and town castles' towers (0z.2-0z.4): two wide, a railing
    * on its open side, the flights one over another round an open middle with a ledge past each flight's foot (Q14), from
    * the ground floor to each floor and out onto the top. Tried from each start round the wall, the first just past the
    * door at the foot; null (the ladder) where none keeps that door clear, as many doors from the walk as the ladder has,
    * head room over its way out at the top and, on an open top, room for its stair-head room's door. `doors` gets the
    * walk's doors.
    */
   private TowerStair stair(double[] c, Set<Long> in, List<int[]> cells, int base, List<Integer> tops, int rim, int[] foot, List<int[]> ways, int wy,
      List<int[]> doors) {
      // (Blocks a room or wall takes from its inside, at its edge: the stair goes round them as round the wall.)
      Set<Long> inside = new HashSet<>();
      List<int[]> by = new ArrayList<>();
      for (int[] q : cells) {
         inside.add(TowerStair.key(q[0], q[1]));
         for (int[] s : PlanBuilder.SIDES) {
            if (!in.contains(PlanBuilder.key(q[0] + s[0], 0, q[1] + s[1]))) {
               by.add(q);
               break;
            }
         }
      }
      int[][] path = ring(inside, by, c);
      if (path.length < 8) {
         return null;
      }
      int want = apart(ways).size();
      int at = 0;
      for (int i = 0; foot != null && i < path.length; i++) {
         at = Math.hypot(path[i][0] - foot[0], path[i][1] - foot[1]) < Math.hypot(path[at][0] - foot[0], path[at][1] - foot[1]) ? i : at;
      }
      for (int t = 0; t < path.length; t++) {
         int[][] p = new int[path.length][];
         for (int i = 0; i < path.length; i++) {
            p[i] = path[(at + 2 + t + i) % path.length];
         }
         TowerStair st = new TowerStair(p, inside, true, c[0], c[1], base, tops, true);
         if (st.tops.size() != tops.size()) {
            return null;
         }
         if (foot != null && st.near(foot[0], foot[1], base, base + 2)) {
            continue;
         }
         List<int[]> ok = new ArrayList<>();
         for (int[] w : ways) {
            boolean floor = st.lane(w[0], w[1]) >= 0 || st.ledges(w[0], w[1]).contains(wy);
            boolean clear = !st.near(w[0], w[1], wy - 3, wy + 2) || st.landing(w[0], w[1], wy);
            if (floor && clear && st.reached(w[0], w[1], wy)) {
               ok.add(w);
            }
         }
         ok = apart(ok);
         if (ok.size() < want || !this.headroom(st, cells, rim) || this.sky(st, cells, rim) && this.capDoor(st, cells, c, rim) == null) {
            continue;
         }
         doors.addAll(ok);
         return st;
      }
      return null;
   }

   /**
    * A drum's blocks by its wall (`by`) in turn round its middle, each beside the last (joined the shortest way through the
    * inside where two are not), each once (CastleShell's ring path's way).
    */
   private static int[][] ring(Set<Long> inside, List<int[]> by, double[] c) {
      by.sort(java.util.Comparator.comparingDouble(q -> Math.atan2(q[1] + 0.5 - c[1], q[0] + 0.5 - c[0])));
      List<int[]> path = new ArrayList<>();
      for (int i = 0; i < by.size(); i++) {
         int[] a = by.get(i);
         int[] e = by.get((i + 1) % by.size());
         path.add(a);
         if (Math.abs(a[0] - e[0]) + Math.abs(a[1] - e[1]) <= 1) {
            continue;
         }
         // (The shortest way from a to e through the inside, the blocks nearer the wall first.)
         Map<Long, int[]> from = new java.util.HashMap<>();
         java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
         q.add(a);
         from.put(TowerStair.key(a[0], a[1]), null);
         while (!q.isEmpty() && !from.containsKey(TowerStair.key(e[0], e[1]))) {
            int[] h = q.poll();
            List<int[]> next = new ArrayList<>();
            for (int[] s : PlanBuilder.SIDES) {
               long k = TowerStair.key(h[0] + s[0], h[1] + s[1]);
               if (inside.contains(k) && !from.containsKey(k)) {
                  from.put(k, h);
                  next.add(new int[]{h[0] + s[0], h[1] + s[1]});
               }
            }
            next.sort(java.util.Comparator.comparingDouble(b -> -Math.hypot(b[0] + 0.5 - c[0], b[1] + 0.5 - c[1])));
            q.addAll(next);
         }
         List<int[]> mid = new ArrayList<>();
         int[] b = from.get(TowerStair.key(e[0], e[1]));
         while (b != null && !(b[0] == a[0] && b[1] == a[1])) {
            mid.add(0, b);
            b = from.get(TowerStair.key(b[0], b[1]));
         }
         path.addAll(mid);
      }
      for (boolean again = true; again; ) {
         again = false;
         Map<Long, Integer> seen = new java.util.HashMap<>();
         for (int i = 0; i < path.size() && !again; i++) {
            Integer was = seen.put(TowerStair.key(path.get(i)[0], path.get(i)[1]), i);
            if (was != null) {
               if (i - was <= path.size() - (i - was)) {
                  path.subList(was + 1, i + 1).clear();
               } else {
                  path = new ArrayList<>(path.subList(was, i));
               }
               again = true;
            }
         }
      }
      return path.toArray(new int[0][]);
   }

   /** Whether the way out at the top has head room: open two over the top wherever a tread stands within two under it. */
   private boolean headroom(TowerStair st, List<int[]> cells, int rim) {
      for (int[] q : cells) {
         if (tread(st, q[0], q[1], rim - 2, rim) && !(this.b.open(q[0], rim + 1, q[1]) && this.b.open(q[0], rim + 2, q[1]))) {
            return false;
         }
      }
      return true;
   }

   /** Whether a step or landing (not the block under one) stands on a block from y0 to y1. */
   private static boolean tread(TowerStair st, int x, int z, int y0, int y1) {
      for (Map.Entry<Integer, int[]> e : st.treads(x, z).entrySet()) {
         if (e.getKey() >= y0 && e.getKey() <= y1 && e.getValue()[0] != TowerStair.UNDER) {
            return true;
         }
      }
      return false;
   }

   /** Whether the stair comes out onto an open top (the sky over it, no lookout's or cone's roof): a stair-head room then. */
   private boolean sky(TowerStair st, List<int[]> cells, int rim) {
      for (int[] q : cells) {
         if (tread(st, q[0], q[1], rim, rim)) {
            for (int y = rim + 1; y <= rim + 16; y++) {
               if (!this.b.open(q[0], y, q[1])) {
                  return false;
               }
            }
         }
      }
      return true;
   }

   /** The top's blocks of the stair's way out: those it comes up onto and those opened over its last steps. */
   private static Set<Long> outlet(TowerStair st, List<int[]> cells, int rim) {
      Set<Long> got = new HashSet<>();
      for (int[] q : cells) {
         if (tread(st, q[0], q[1], rim, rim) || st.near(q[0], q[1], rim - 3, rim - 1) && !st.treads(q[0], q[1]).containsKey(rim)) {
            got.add(TowerStair.key(q[0], q[1]));
         }
      }
      return got;
   }

   /** The stair-head room's walls: the drum top's blocks round the way out (side by side or at a corner), not in it. */
   private static Set<Long> capWalls(Set<Long> out, double[] c) {
      Set<Long> got = new HashSet<>();
      for (long k : out) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               int x = (int)(k >> 32) + dx;
               int z = (int)k + dz;
               if (!out.contains(TowerStair.key(x, z)) && Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]) <= c[2]) {
                  got.add(TowerStair.key(x, z));
               }
            }
         }
      }
      return got;
   }

   /** The stair-head room's door: in a wall beside a block the stair comes up onto, out onto the top; {x, z, out x, out z}. */
   private int[] capDoor(TowerStair st, List<int[]> cells, double[] c, int rim) {
      Set<Long> out = outlet(st, cells, rim);
      Set<Long> walls = capWalls(out, c);
      for (int[] q : cells) {
         if (!tread(st, q[0], q[1], rim, rim)) {
            continue;
         }
         for (int[] s : PlanBuilder.SIDES) {
            int x = q[0] + s[0];
            int z = q[1] + s[1];
            int ox = x + s[0];
            int oz = z + s[1];
            long o = TowerStair.key(ox, oz);
            if (walls.contains(TowerStair.key(x, z)) && !walls.contains(o) && !out.contains(o) && this.solid(ox, rim, oz) && this.b.open(ox, rim + 1, oz)
               && this.b.open(ox, rim + 2, oz) && this.solid(x, rim, z)) {
               return new int[]{x, z, s[0], s[1]};
            }
         }
      }
      return null;
   }

   /**
    * The stair's blocks in a drum: each floor round the open middle only on the stair's lanes and ledges (none from three
    * under it, the head room of whoever climbs off it), the top opened over the last steps, the steps, landings and the
    * blocks under them, the railing (none in a doorway's way in), the lanterns on its posts; lanterns hanging down the
    * middle on a chain; on an open top the stair-head room (pick Q15).
    */
   private void layStair(CastlePlan.Shape sh, double[] c, List<int[]> cells, int base, List<Integer> levels, int rim, TowerStair st, int[] foot,
      List<int[]> doors, int wy) {
      Set<Long> way = new HashSet<>();
      if (foot != null) {
         way.add(PlanBuilder.key(foot[0], base + 1, foot[1]));
         way.add(PlanBuilder.key(foot[0], base + 2, foot[1]));
      }
      for (int[] w : doors) {
         way.add(PlanBuilder.key(w[0], wy + 1, w[1]));
         way.add(PlanBuilder.key(w[0], wy + 2, w[1]));
      }
      for (int[] q : cells) {
         int x = q[0];
         int z = q[1];
         for (int k = 1; k < levels.size(); k++) {
            int y = base + levels.get(k);
            boolean floor = !st.near(x, z, y - 3, y) && (st.lane(x, z) >= 0 || st.ledges(x, z).contains(y));
            this.b.put(x, y, z, floor ? Material.HOUSE_FLOOR : Material.AIR);
         }
         if (st.near(x, z, rim - 3, rim - 1) && !st.treads(x, z).containsKey(rim)) {
            this.b.put(x, rim, z, Material.AIR);
         }
         for (Map.Entry<Integer, int[]> e : st.treads(x, z).entrySet()) {
            int[] k = e.getValue();
            this.b.put(k[0] == TowerStair.STEP ? new ChunkWork.Block(x, e.getKey(), z, Material.STAIR, Material.Shape.STAIRS, k[1])
               : new ChunkWork.Block(x, e.getKey(), z, Material.STAIR));
         }
      }
      for (int[] q : cells) {
         for (int y : st.rails(q[0], q[1])) {
            if (!this.solid(q[0], y, q[1]) && !way.contains(PlanBuilder.key(q[0], y, q[1]))) {
               this.b.put(q[0], y, q[1], Material.PARAPET);
            }
         }
         for (int y : st.lanterns(q[0], q[1])) {
            this.b.put(q[0], y, q[1], Material.LANTERN);
         }
      }
      // (Down the open middle from the top: a chain, a lantern in every storey.)
      int[] m = null;
      for (int[] q : cells) {
         boolean free = st.lane(q[0], q[1]) < 0 && st.ledges(q[0], q[1]).isEmpty() && st.rails(q[0], q[1]).isEmpty();
         if (free && (m == null || Math.hypot(q[0] + 0.5 - c[0], q[1] + 0.5 - c[1]) < Math.hypot(m[0] + 0.5 - c[0], m[1] + 0.5 - c[1]))) {
            m = q;
         }
      }
      if (m != null && this.solid(m[0], rim, m[1])) {
         for (int y = rim - 1; y >= base + 4 && this.b.open(m[0], y, m[1]); y--) {
            this.b.put(m[0], y, m[1], Math.floorMod(y - base, this.b.p.storey) == 4 ? Material.LANTERN_HANGING : Material.CHAIN);
         }
      }
      if (this.sky(st, cells, rim) && this.cap(st, cells, c, rim)) {
         this.heads.add(sh);
      }
   }

   /**
    * The stair-head room over a drum's stair on its open top (pick Q15, as the keep's, 0z.18): stone walls round the way
    * out, 4 high, a door onto the top, a lantern hung inside, roofed in the castle's roofing (hipped over its shape, its
    * eave a block out at the walls' top, capped with the trim's slabs). False where no door fits.
    */
   private boolean cap(TowerStair st, List<int[]> cells, double[] c, int rim) {
      int[] door = this.capDoor(st, cells, c, rim);
      if (door == null) {
         return false;
      }
      Set<Long> out = outlet(st, cells, rim);
      Set<Long> walls = capWalls(out, c);
      for (long k : walls) {
         int x = (int)(k >> 32);
         int z = (int)k;
         for (int y = rim + 1; y <= rim + 4; y++) {
            boolean leaf = x == door[0] && z == door[1] && y <= rim + 2;
            this.b.put(leaf ? new ChunkWork.Block(x, y, z, y == rim + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL,
               PlanBuilder.facing(door[2], door[3])) : new ChunkWork.Block(x, y, z, Material.WALL));
         }
      }
      if (this.b.aprons.add(PlanBuilder.key(door[0] + door[2], rim, door[1] + door[3]))) {
         this.b.apronCells.add(new int[]{door[0] + door[2], rim, door[1] + door[3], 1});
      }
      // (The roof: each block's distance in from the eave, a block out past the walls; up a pitch a block in.)
      Set<Long> foot = new HashSet<>(out);
      foot.addAll(walls);
      Set<Long> eave = new HashSet<>(foot);
      for (long k : foot) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               eave.add(TowerStair.key((int)(k >> 32) + dx, (int)k + dz));
            }
         }
      }
      Map<Long, Integer> in = new java.util.HashMap<>();
      java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (long k : eave) {
         for (int[] w : ways) {
            if (!eave.contains(TowerStair.key((int)(k >> 32) + w[0], (int)k + w[1]))) {
               in.put(k, 0);
               q.add(k);
               break;
            }
         }
      }
      while (!q.isEmpty()) {
         long k = q.poll();
         for (int[] w : ways) {
            long n = TowerStair.key((int)(k >> 32) + w[0], (int)k + w[1]);
            if (eave.contains(n) && !in.containsKey(n)) {
               in.put(n, in.get(k) + 1);
               q.add(n);
            }
         }
      }
      int pitch = this.b.pitch;
      for (Map.Entry<Long, Integer> e : in.entrySet()) {
         int x = (int)(e.getKey() >> 32);
         int z = (int)(long)e.getKey();
         int d = e.getValue();
         int y = rim + 4 + d * pitch;
         for (int j = 1; j < pitch && d > 0 && y - j > rim + 4; j++) {
            this.b.put(new ChunkWork.Block(x, y - j, z, this.b.roofing));
         }
         int down = -1;
         boolean ridge = true;
         for (int w = 0; w < 4; w++) {
            Integer o = in.get(TowerStair.key(x + ways[w][0], z + ways[w][1]));
            ridge &= o == null || o <= d;
            down = (o == null || o < d) && down < 0 ? w : down;
         }
         if (ridge && d > 0) {
            this.b.put(new ChunkWork.Block(x, y, z, this.b.roofing));
            this.b.put(new ChunkWork.Block(x, y + 1, z, Material.ROOF_TRIM, Material.Shape.SLAB, -1));
            continue;
         }
         this.b.put(new ChunkWork.Block(x, y, z, d == 0 ? Material.ROOF_TRIM : this.b.roofing, Material.Shape.STAIRS, (Math.max(down, 0) + 2) % 4));
      }
      for (long k : out) {
         int x = (int)(k >> 32);
         int z = (int)k;
         if (tread(st, x, z, rim, rim) && this.b.open(x, rim + 4, z) && this.solid(x, rim + 5, z)) {
            this.b.put(new ChunkWork.Block(x, rim + 4, z, Material.LANTERN_HANGING, Material.Shape.FULL, -1));
            break;
         }
      }
      return true;
   }

   /** Whether a block within a drum is the drum's own on every floor: no room has it but one standing in the drum. */
   private boolean own(int x, int z, double[] c) {
      int i = this.b.index(x, z);
      if (i < 0) {
         return false;
      }
      for (PlanBuilder.Floor f : this.b.grids.values()) {
         if (f.room[i] == 0) {
            continue;
         }
         double[] rc = f.rooms.get(f.room[i] - 1).circle();
         if (rc == null || Math.hypot(rc[0] - c[0], rc[1] - c[1]) > c[2]) {
            return false;
         }
      }
      return true;
   }

   /**
    * Whether a block of the ground floor is open ground inside the castle: the ward or the court, or ground the plan left
    * as outside (most of a capital's outer ward) within the outermost curtain's inner face.
    */
   private boolean inward(PlanBuilder.Floor g, int i, int x, int z) {
      if (g.ground[i] == PlanBuilder.WARD || g.ground[i] == PlanBuilder.COURT) {
         return true;
      }
      CastlePlan.Ring outer = null;
      for (CastlePlan.Ring r : this.b.p.rings) {
         outer = outer == null || r.r() > outer.r() ? r : outer;
      }
      return g.ground[i] == PlanBuilder.OUT && outer != null && CastlePlan.inside(outer.face(), x + 0.5, z + 0.5);
   }

   /** Whether a block is in any drum. */
   private boolean inDrum(int x, int z) {
      for (CastlePlan.Shape sh : this.b.p.shapes) {
         double[] c = sh.circle();
         if (sh.floor().equals("G") && sh.kind().equals("tower") && c != null && Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]) <= c[2]) {
            return true;
         }
      }
      return false;
   }

   /** A block one steps out onto from a door at the foot: open ground (or, not `bare`, a used room's floor), room to walk on. */
   private boolean ground(int x, int z, boolean bare) {
      PlanBuilder.Floor g = this.b.grids.get("G");
      int i = this.b.index(x, z);
      if (i < 0 || this.inDrum(x, z) || !this.solid(x, this.b.base, z) || !this.passable(x, this.b.base + 1, z) || !this.passable(x, this.b.base + 2, z)) {
         return false;
      }
      if (g.room[i] == 0) {
         return this.inward(g, i, x, z) || g.ground[i] == PlanBuilder.ARCADE;
      }
      String status = g.rooms.get(g.room[i] - 1).status();
      return !bare && List.of("open", "pass", "yard").contains(status);
   }

   /**
    * The ways out of a drum at a floor `y` (absolute): from each block inside by the shell, straight along x or z through
    * 1 to THROUGH blocks of masonry (the shell, and a wall it meets) to a block where `to` holds, with room beyond it:
    * {inside x, z, step x, z, length, out x, z}.
    */
   private List<int[]> ways(Set<Long> in, List<int[]> cells, int y, BiPredicate<Integer, Integer> to) {
      List<int[]> out = new ArrayList<>();
      for (int[] q : cells) {
         for (int[] s : PlanBuilder.SIDES) {
            if (in.contains(PlanBuilder.key(q[0] + s[0], 0, q[1] + s[1]))) {
               continue;
            }
            for (int t = 1; t <= THROUGH + 1; t++) {
               int x = q[0] + t * s[0];
               int z = q[1] + t * s[1];
               if (this.solid(x, y, z) && this.solid(x, y + 1, z) && this.solid(x, y + 2, z) && this.b.at(x, y + 1, z) != Material.LADDER) {
                  continue;
               }
               if (t > 1 && to.test(x, z) && this.passable(x + s[0], y + 1, z + s[1]) && this.passable(x + s[0], y + 2, z + s[1])) {
                  out.add(new int[]{q[0], q[1], s[0], s[1], t - 1, x, z});
               }
               break;
            }
         }
      }
      return out;
   }

   /** The way that scores least, or null. */
   private int[] best(List<int[]> ways, double[] c, double[] mid) {
      int[] best = null;
      double low = Double.MAX_VALUE;
      for (int[] w : ways) {
         double s = score(w, c, mid);
         if (s < low) {
            low = s;
            best = w;
         }
      }
      return best;
   }

   /** The shortest way, then the one nearest the drum's middle line along it, then the one facing the castle's middle. */
   private static double score(int[] w, double[] c, double[] mid) {
      double off = Math.abs((w[0] + 0.5 - c[0]) * w[3] - (w[1] + 0.5 - c[1]) * w[2]);
      double toward = mid == null ? 0.0 : -((mid[0] - c[0]) * w[2] + (mid[1] - c[1]) * w[3]) / Math.max(1e-6, Math.hypot(mid[0] - c[0], mid[1] - c[1]));
      return w[4] * 10.0 + off + toward * 3.0;
   }

   /** A door through a way out, in its outer face, the rest of the way opened; its two ends kept clear (aprons). */
   private void door(int[] w, int y) {
      int facing = PlanBuilder.facing(-w[2], -w[3]);
      for (int t = 1; t <= w[4]; t++) {
         int x = w[0] + t * w[2];
         int z = w[1] + t * w[3];
         boolean leaf = t == w[4];
         this.b.put(leaf ? new ChunkWork.Block(x, y + 1, z, Material.DOOR_LOWER, Material.Shape.FULL, facing) : new ChunkWork.Block(x, y + 1, z, Material.AIR));
         this.b.put(leaf ? new ChunkWork.Block(x, y + 2, z, Material.DOOR_UPPER, Material.Shape.FULL, facing) : new ChunkWork.Block(x, y + 2, z, Material.AIR));
      }
      for (int[] a : new int[][]{{w[0], w[1]}, {w[5], w[6]}}) {
         if (this.b.aprons.add(PlanBuilder.key(a[0], y, a[1]))) {
            this.b.apronCells.add(new int[]{a[0], y, a[1], 1});
         }
      }
   }

   // ---------------------------------------------------------------------------------------------------------- the flights

   /** The flights up a walk's inner face, on its sides square to the world, about every EVERY blocks. */
   private void flights(CastlePlan.Ring r, int top) {
      double[][] o = r.outer();
      double[] c = centre(o);
      for (int i = 0; i < o.length; i++) {
         double[] side = side(o, i, c);
         boolean alongX = Math.abs(side[0]) >= Math.abs(side[1]);
         if (Math.min(Math.abs(side[0]), Math.abs(side[1])) > 0.26) {
            continue;
         }
         // The first row of the ward inside the wall's face, at the side's middle: the flight's lane against it.
         int in = (int)Math.signum(alongX ? side[3] : side[2]);
         double mx = o[i][0] + side[0] * side[4] / 2.0;
         double mz = o[i][1] + side[1] * side[4] / 2.0;
         int row = Integer.MIN_VALUE;
         boolean wall = false;
         for (int k = -1; k <= (int)Math.ceil(r.wall()) + 3 && row == Integer.MIN_VALUE; k++) {
            int x = alongX ? (int)Math.floor(mx) : (int)Math.floor(mx) + k * in;
            int z = alongX ? (int)Math.floor(mz) + k * in : (int)Math.floor(mz);
            if (this.solid(x, this.b.base + top, z)) {
               wall = true;
            } else if (wall) {
               row = alongX ? z : x;
            }
         }
         if (row == Integer.MIN_VALUE) {
            continue;
         }
         for (int mark = EVERY / 2; mark < side[4]; mark += EVERY) {
            List<int[]> flight = null;
            for (int off = 0; off <= EVERY / 2 && flight == null; off += 2) {
               for (int sign : off == 0 ? new int[]{1} : new int[]{1, -1}) {
                  double a = mark + off * sign;
                  int foot = (int)Math.floor(alongX ? o[i][0] + side[0] * a : o[i][1] + side[1] * a);
                  for (int dir : new int[]{1, -1}) {
                     if (flight == null) {
                        flight = this.flight(alongX, foot, row, in, dir, top);
                     }
                  }
               }
            }
            if (flight != null) {
               this.flights.add(flight);
            }
         }
      }
   }

   /**
    * The flights up a slanting side of the capital's outer walk (the 28th list, pick Q11: "4 needed, 2 in front, and 2 in
    * back, but make sure its not obstructed by or colliding with the wall side structures"): the back wall, square to the
    * world, has its two; the gate's own side is lined with the stables and barracks, so the front's two climb the slanting
    * sides either side of it, one each, nearest the side's middle where it fits. As on the settlement walls' slanting
    * pieces (WallStairs): along the axis nearest the wall, a block sideways where the wall draws away or comes nearer.
    */
   private void slants(CastlePlan.Ring r, int top) {
      double[][] o = r.outer();
      double[] c = centre(o);
      double[] gate = null;
      for (CastlePlan.Door d : this.b.p.doors) {
         if (d.kind().equals("gate") && d.pt() != null && (gate == null || Math.hypot(d.pt()[0] - c[0], d.pt()[1] - c[1]) > Math.hypot(gate[0] - c[0], gate[1] - c[1]))) {
            gate = d.pt();
         }
      }
      if (gate == null) {
         return;
      }
      // (The slanting sides nearest the gate: the front's, either side of the gate's side.)
      List<Integer> sides = new ArrayList<>();
      for (int i = 0; i < o.length; i++) {
         double[] side = side(o, i, c);
         if (Math.min(Math.abs(side[0]), Math.abs(side[1])) > 0.26) {
            sides.add(i);
         }
      }
      final double[] g = gate;
      sides.sort(java.util.Comparator.comparingDouble(i -> Math.hypot((o[i][0] + o[(i + 1) % o.length][0]) / 2.0 - g[0], (o[i][1] + o[(i + 1) % o.length][1]) / 2.0 - g[1])));
      // (Two in all: one a side, the middle first; where a building lines a whole side, both on the other, a third and two
      // either end.)
      int got = 0;
      for (int pass = 0; pass < 2 && got < 2; pass++) {
      for (int n = 0; n < Math.min(2, sides.size()) && got < 2; n++) {
         int i = sides.get(n);
         double[] side = side(o, i, c);
         for (double at : pass == 0 ? new double[]{0.5} : new double[]{0.2, 0.8}) {
         List<int[]> flight = null;
         for (int off = 0; off <= (int)(side[4] / 6.0) && flight == null && got < 2; off += 2) {
            for (int sign : off == 0 ? new int[]{1} : new int[]{1, -1}) {
               double a = side[4] * at + off * sign;
               // (A block in from the wall's inner face at the mark: the wall's thickness and a little in.)
               double px = o[i][0] + side[0] * a + side[2] * (r.wall() + 1.0);
               double pz = o[i][1] + side[1] * a + side[3] * (r.wall() + 1.0);
               for (int dir : new int[]{1, -1}) {
                  if (flight == null) {
                     flight = this.slanted(side, px, pz, dir, top);
                  }
               }
            }
         }
         if (flight != null) {
            this.flights.add(flight);
            got++;
         }
         }
      }
      }
   }

   /**
    * A flight up a slanting wall from near (px, pz), climbing along the axis nearest the side (dir 1 along it, -1 back),
    * lane 0 against the wall's face and lane 1 a block in, a block sideways where the face draws away or comes nearer; the
    * two lanes beyond it and the ground before its foot open (no building within two blocks); null if it does not fit.
    */
   private List<int[]> slanted(double[] side, double px, double pz, int dir, int top) {
      int base = this.b.base;
      int wy = base + top;
      boolean alongX = Math.abs(side[0]) >= Math.abs(side[1]);
      int sx = alongX ? (int)Math.signum(side[0]) * dir : 0;
      int sz = alongX ? 0 : (int)Math.signum(side[1]) * dir;
      // (Sideways toward the wall: against the inward normal.)
      int qx = alongX ? 0 : -(int)Math.signum(side[2]);
      int qz = alongX ? -(int)Math.signum(side[3]) : 0;
      int x = (int)Math.floor(px);
      int z = (int)Math.floor(pz);
      for (int k = 0; k < 3 && this.solid(x, base + 1, z); k++) {
         x -= qx;
         z -= qz;
      }
      for (int k = 0; k < 4 && !this.solid(x + qx, wy, z + qz); k++) {
         x += qx;
         z += qz;
      }
      if (this.solid(x, base + 1, z) || !this.walk(x + qx, wy, z + qz)) {
         return null;
      }
      PlanBuilder.Floor g = this.b.grids.get("G");
      // (The ground before the foot.)
      List<int[]> clear = new ArrayList<>();
      for (int back = 1; back <= APPROACH; back++) {
         for (int lane = 0; lane <= 3; lane++) {
            clear.add(new int[]{x - sx * back - qx * lane, z - sz * back - qz * lane, 3});
         }
      }
      List<int[]> cells = new ArrayList<>();
      for (int k = 0; k <= top; k++) {
         if (k > 0) {
            x += sx;
            z += sz;
            if (this.solid(x, base + 1, z)) {
               x -= qx;
               z -= qz;
            } else if (!this.solid(x + qx, wy, z + qz)) {
               x += qx;
               z += qz;
            }
         }
         if (!this.walk(x + qx, wy, z + qz) && k >= top - 1 || !this.solid(x + qx, wy, z + qz)) {
            return null;
         }
         cells.add(new int[]{x, z, k});
         for (int lane = 0; lane <= 3; lane++) {
            clear.add(new int[]{x - qx * lane, z - qz * lane, lane < 2 ? top + 3 : 3});
         }
      }
      for (int[] q : clear) {
         int i = this.b.index(q[0], q[1]);
         if (i < 0 || g.room[i] != 0 || !this.inward(g, i, q[0], q[1]) || !this.solid(q[0], base, q[1]) || this.b.aprons.contains(PlanBuilder.key(q[0], base, q[1]))) {
            return null;
         }
         for (int y = base + 1; y <= base + q[2]; y++) {
            if (!this.b.open(q[0], y, q[1])) {
               return null;
            }
         }
      }
      // Clear of the drums, the gates and the other flights.
      for (int[] e : new int[][]{cells.get(0), cells.get(cells.size() - 1)}) {
         for (CastlePlan.Shape sh : this.b.p.shapes) {
            double[] c = sh.circle();
            if (sh.floor().equals("G") && sh.kind().equals("tower") && c != null && Math.hypot(e[0] + 0.5 - c[0], e[1] + 0.5 - c[1]) < c[2] + 4.0) {
               return null;
            }
         }
         for (CastlePlan.Door d : this.b.p.doors) {
            if (d.kind().equals("gate") && d.pt() != null && Math.hypot(e[0] + 0.5 - d.pt()[0], e[1] + 0.5 - d.pt()[1]) < 16.0) {
               return null;
            }
         }
      }
      for (List<int[]> f : this.flights) {
         int[] other = f.get(0);
         if (Math.hypot(cells.get(0)[0] - other[0], cells.get(0)[1] - other[2]) < APART) {
            return null;
         }
      }
      List<int[]> steps = new ArrayList<>();
      int facing = PlanBuilder.facing(sx, sz);
      for (int[] q : cells) {
         boolean landing = q[2] >= top - 1;
         int y = landing ? wy : base + 1 + q[2];
         for (int lane = 0; lane <= 1; lane++) {
            int lx = q[0] - qx * lane;
            int lz = q[1] - qz * lane;
            for (int yy = base + 1; yy < y; yy++) {
               this.b.put(lx, yy, lz, Material.WALL);
            }
            this.b.put(landing ? new ChunkWork.Block(lx, y, lz, Material.WALL) : new ChunkWork.Block(lx, y, lz, Material.STAIR, Material.Shape.STAIRS, facing));
            if (lane == 0) {
               steps.add(new int[]{lx, y, lz});
            }
         }
      }
      return steps;
   }

   /**
    * A flight climbing along x (or z) by `dir` from `foot`, its lane against the wall on `row` and the other a block
    * further in (`in`), from the ground to a landing level with the walk's top; null if it does not fit.
    */
   private List<int[]> flight(boolean alongX, int foot, int row, int in, int dir, int top) {
      int base = this.b.base;
      PlanBuilder.Floor g = this.b.grids.get("G");
      // Steps 0 .. top - 2 (the first on the ground, the last a block under the walk), a landing two long, the ground before.
      for (int k = -APPROACH; k <= top; k++) {
         for (int lane = 0; lane <= 2; lane++) {
            int a = foot + k * dir;
            int x = alongX ? a : row + lane * in;
            int z = alongX ? row + lane * in : a;
            int i = this.b.index(x, z);
            if (i < 0 || g.room[i] != 0 || !this.inward(g, i, x, z) || !this.solid(x, base, z)
               || this.b.aprons.contains(PlanBuilder.key(x, base, z))) {
               return null;
            }
            // (The flight's blocks open to the walk's height and over; beside it and before its foot, open to a head's height.)
            int over = lane < 2 && k >= 0 ? top + 3 : 3;
            for (int y = base + 1; y <= base + over; y++) {
               if (!this.b.open(x, y, z)) {
                  return null;
               }
            }
            if (lane == 0 && k >= top - 1) {
               // (The landing against the walk.)
               int wx = alongX ? x : x - in;
               int wz = alongX ? z - in : z;
               if (!this.walk(wx, base + top, wz)) {
                  return null;
               }
            }
         }
      }
      // Clear of the drums, the gates and the other flights.
      int a0 = foot;
      int a1 = foot + top * dir;
      for (int a : new int[]{a0, a1}) {
         double px = (alongX ? a : row) + 0.5;
         double pz = (alongX ? row : a) + 0.5;
         for (CastlePlan.Shape sh : this.b.p.shapes) {
            double[] c = sh.circle();
            if (sh.floor().equals("G") && sh.kind().equals("tower") && c != null && Math.hypot(px - c[0], pz - c[1]) < c[2] + 4.0) {
               return null;
            }
         }
         for (CastlePlan.Door d : this.b.p.doors) {
            if (d.kind().equals("gate") && d.pt() != null && Math.hypot(px - d.pt()[0], pz - d.pt()[1]) < 16.0) {
               return null;
            }
         }
      }
      for (List<int[]> f : this.flights) {
         int[] other = f.get(0);
         if (Math.hypot((alongX ? a0 : row) - other[0], (alongX ? row : a0) - other[2]) < APART) {
            return null;
         }
      }
      List<int[]> steps = new ArrayList<>();
      int facing = alongX ? PlanBuilder.facing(dir, 0) : PlanBuilder.facing(0, dir);
      for (int k = 0; k <= top; k++) {
         for (int lane = 0; lane <= 1; lane++) {
            int a = foot + k * dir;
            int x = alongX ? a : row + lane * in;
            int z = alongX ? row + lane * in : a;
            boolean landing = k >= top - 1;
            int y = landing ? base + top : base + 1 + k;
            for (int yy = base + 1; yy < y; yy++) {
               this.b.put(x, yy, z, Material.WALL);
            }
            this.b.put(landing ? new ChunkWork.Block(x, y, z, Material.WALL) : new ChunkWork.Block(x, y, z, Material.STAIR, Material.Shape.STAIRS, facing));
            if (lane == 0) {
               steps.add(new int[]{x, y, z});
            }
         }
      }
      return steps;
   }

   // ---------------------------------------------------------------------------------------------------------------- helpers

   private boolean solid(int x, int y, int z) {
      Material m = this.b.at(x, y, z);
      return m != null && m != Material.AIR;
   }

   private boolean passable(int x, int y, int z) {
      Material m = this.b.at(x, y, z);
      return m == null || m == Material.AIR || m == Material.CARPET;
   }

   /** The castle's middle: the middle of its first ring. */
   private double[] middle() {
      return this.b.p.rings.isEmpty() ? null : centre(this.b.p.rings.get(0).outer());
   }

   private static double[] centre(double[][] poly) {
      double x = 0.0;
      double z = 0.0;
      for (double[] q : poly) {
         x += q[0];
         z += q[1];
      }
      return new double[]{x / poly.length, z / poly.length};
   }

   /** Side i of an outline: {along x, along z, in x, in z (towards `c`), length}. */
   private static double[] side(double[][] o, int i, double[] c) {
      double[] a = o[i];
      double[] e = o[(i + 1) % o.length];
      double len = Math.hypot(e[0] - a[0], e[1] - a[1]);
      double ux = (e[0] - a[0]) / len;
      double uz = (e[1] - a[1]) / len;
      double nx = -uz;
      double nz = ux;
      if (nx * (c[0] - a[0]) + nz * (c[1] - a[1]) < 0.0) {
         nx = -nx;
         nz = -nz;
      }
      return new double[]{ux, uz, nx, nz, len};
   }
}
