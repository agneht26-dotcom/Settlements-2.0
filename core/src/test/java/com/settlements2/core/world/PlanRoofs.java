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
 * Castles v2, the roofs (B8; picks "B8 roofs"): the ranges' pitched roofs over their attics, one roof running round the
 * court with hips at the outer corners and valleys at the inner ones (each block rises with its distance to the nearest
 * eaves), the roof running into the towers and anything else that stands over it.
 *
 * <p>A roof is laid over each level its attics stand on: the attics' blocks and the flat tops at their floor that touch
 * them (the corner stairs' tops between two ranges), never a tower's. Its eaves are where it meets the open, a lower top or
 * the curtain (a gutter behind the parapet where the curtain stands higher); it runs into the towers and higher tops. A
 * block's rise is the pitch times its distance to the eaves less half a block; the lowest row the trim's stairs, the ridge
 * capped with the trim's slabs; the attic walls and tops over the roof come away.
 */
final class PlanRoofs {
   /** The rise per block in: 1 in temperate and hot lands, 2 in cold ones (PN-9, "cold roofs twice as tall"). */
   static final int PITCH = 1;
   static final int COLD = 2;
   /** The mansion's towers' roofs (the user's pick of 2026-11-03: 2 up per 1 in, in every climate). */
   static final int TOWER_PITCH = 2;
   /**
    * The cold climate's towers' roofs steeper (the user, 2026-11-03: "the towers of the snow versions should be even
    * taller", then "i meant the roof should be taller, not the tower"): 3 up per 1 in.
    */
   static final int TOWER_PITCH_COLD = 3;

   /** The mansion's towers' roof pitch in a climate. */
   static int towerPitch(Style.Climate climate) {
      return climate == Style.Climate.COLD ? TOWER_PITCH_COLD : TOWER_PITCH;
   }

   private final PlanBuilder b;
   /** Each roof: its level (the attics' floor, absolute) and its blocks' distances to the eaves (key(x, 0, z)). */
   final List<Roof> roofs = new ArrayList<>();
   /** The dormers laid: x, z, the roof's lowest course. */
   final List<int[]> dormers = new ArrayList<>();

   /** `attic`: over an attic, whose walls and top over the roof come away; else on a flat top at y + 1, left as it is. */
   record Roof(int y, Map<Long, Double> depth, boolean attic) {
      /** Its ridge's rise at a pitch. */
      int ridge(int pitch) {
         return this.depth.values().stream().mapToInt(d -> rise(d, pitch)).max().orElse(0);
      }
   }

   PlanRoofs(PlanBuilder b) {
      this.b = b;
      Map<Integer, List<CastlePlan.Room>> levels = new HashMap<>();
      for (CastlePlan.Room r : b.p.on("R")) {
         // (A house's attics, but not the keeps' rooms at the attics' level: a room over them.)
         if (r.id().startsWith("attic") || b.p.house() && !b.roomOver(r)) {
            levels.computeIfAbsent(r.y0(), y -> new ArrayList<>()).add(r);
         }
      }
      levels.keySet().stream().sorted().forEach(y -> this.roofs.add(this.roof(y, levels.get(y))));
      this.flats();
   }

   /**
    * Every other flat top of 20 blocks or more (B8c), one roof each, on it: the palace block's halls and wings, the city's
    * east wing, the long gallery, the bridges where they cross the court (under the upper terrace a bridge carries its
    * paving, so only its stretch over the court is a flat top), the outer ward's buildings. Not the keep's lookout (its
    * battlements, the lord's flag) nor what is walked on (the terraces, the roof gardens and the walks are no flat tops).
    */
   private void flats() {
      Map<Long, Integer> top = this.tops();
      java.util.Set<Long> done = new java.util.HashSet<>();
      this.roofs.forEach(r -> done.addAll(r.depth.keySet()));
      PlanBuilder.Floor k = this.b.grids.get("K");
      List<Long> keys = new ArrayList<>(top.keySet());
      keys.sort(Long::compare);
      for (long start : keys) {
         int t = top.get(start);
         if (done.contains(start) || this.b.height(x(start), z(start)) != t) {
            continue;
         }
         java.util.Set<Long> in = new java.util.HashSet<>();
         ArrayDeque<Long> todo = new ArrayDeque<>(List.of(start));
         in.add(start);
         boolean keep = false;
         while (!todo.isEmpty()) {
            long c = todo.poll();
            int i = this.b.index(x(c), z(c));
            keep |= k != null && k.room[i] != 0 && k.rooms.get(k.room[i] - 1).id().equals("keep-K");
            for (int[] sd : PlanBuilder.SIDES) {
               int x = x(c) + sd[0];
               int z = z(c) + sd[1];
               long o = PlanBuilder.key(x, 0, z);
               if (!in.contains(o) && !done.contains(o) && top.getOrDefault(o, Integer.MIN_VALUE) == t && this.b.height(x, z) == t && !this.tower(x, z)) {
                  in.add(o);
                  todo.add(o);
               }
            }
         }
         done.addAll(in);
         if (!keep && in.size() >= 20) {
            this.roofs.add(new Roof(t - 1, this.depth(in, t), false));
         }
      }
   }

   static int rise(double depth, int pitch) {
      return (int)Math.floor((depth - 0.5) * pitch + 1e-6);
   }

   /** The roof over the attics on level y0: its blocks, then each one's distance to the nearest eaves. */
   private Roof roof(int y0, List<CastlePlan.Room> attics) {
      int y = this.b.base + y0;
      Map<Long, Integer> top = this.tops();
      java.util.Set<Long> in = new java.util.HashSet<>();
      ArrayDeque<long[]> todo = new ArrayDeque<>();
      for (CastlePlan.Room r : attics) {
         for (int[] c : r.blocks()) {
            if (this.b.index(c[0], c[1]) >= 0 && !this.tower(c[0], c[1]) && in.add(PlanBuilder.key(c[0], 0, c[1]))) {
               todo.add(new long[]{c[0], c[1]});
            }
         }
      }
      // (The flat tops at the attics' floor that touch them: the corner stairs' between two ranges.)
      while (!todo.isEmpty()) {
         long[] c = todo.poll();
         for (int[] sd : PlanBuilder.SIDES) {
            int x = (int)c[0] + sd[0];
            int z = (int)c[1] + sd[1];
            long k = PlanBuilder.key(x, 0, z);
            if (!in.contains(k) && top.getOrDefault(k, Integer.MIN_VALUE) == y && !this.tower(x, z)) {
               in.add(k);
               todo.add(new long[]{x, z});
            }
         }
      }
      return new Roof(y, this.depth(in, y + 1), true);
   }

   /**
    * Each block's distance to the eaves: the blocks round the roof that are open, lower, or the curtain. A tower stops it,
    * and so does a higher top it can lean on, one whose top the roof stays under at the cold pitch (else the roof would
    * climb over it: there it has eaves too). `foot` is the roof's lowest course.
    */
   private Map<Long, Double> depth(java.util.Set<Long> in, int foot) {
      PlanBuilder.Floor g = this.b.grids.get("G");
      List<int[]> eaves = new ArrayList<>();
      List<int[]> walls = new ArrayList<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (long k : in) {
         for (int[] sd : PlanBuilder.SIDES) {
            int ox = x(k) + sd[0];
            int oz = z(k) + sd[1];
            long o = PlanBuilder.key(ox, 0, oz);
            if (in.contains(o) || this.tower(ox, oz) || !seen.add(o)) {
               continue;
            }
            int i = this.b.index(ox, oz);
            boolean curtain = i >= 0 && g.room[i] == 0 && g.ground[i] == PlanBuilder.SOLID;
            int h = this.b.height(ox, oz);
            (curtain || h < foot + 3 ? eaves : walls).add(new int[]{ox, oz, h});
         }
      }
      Map<Long, Double> depth = this.distances(in, eaves);
      for (boolean moved = true; moved; ) {
         moved = false;
         for (java.util.Iterator<int[]> it = walls.iterator(); it.hasNext(); ) {
            int[] w = it.next();
            int top = Integer.MIN_VALUE;
            for (int[] sd : PlanBuilder.SIDES) {
               Double d = depth.get(PlanBuilder.key(w[0] + sd[0], 0, w[1] + sd[1]));
               top = d == null ? top : Math.max(top, foot + rise(d, COLD) + 1);
            }
            if (top >= w[2]) {
               it.remove();
               eaves.add(w);
               moved = true;
            }
         }
         if (moved) {
            depth = this.distances(in, eaves);
         }
      }
      return depth;
   }

   private Map<Long, Double> distances(java.util.Set<Long> in, List<int[]> eaves) {
      Map<Long, Double> depth = new HashMap<>();
      for (long k : in) {
         int x = x(k);
         int z = z(k);
         double best = 99;
         for (int[] e : eaves) {
            int dx = e[0] - x;
            int dz = e[1] - z;
            if (Math.abs(dx) < best + 1 && Math.abs(dz) < best + 1) {
               best = Math.min(best, Math.hypot(dx, dz) - 0.5);
            }
         }
         depth.put(k, best);
      }
      return depth;
   }

   /** The highest flat top of every block (FLAT_ROOF), key(x, 0, z). */
   private Map<Long, Integer> tops() {
      Map<Long, Integer> top = new HashMap<>();
      for (ChunkWork.Block bl : this.b.blocks.values()) {
         if (bl.material() == Material.FLAT_ROOF) {
            top.merge(PlanBuilder.key(bl.x(), 0, bl.z()), bl.y(), Math::max);
         }
      }
      return top;
   }

   /** Whether a block is in a tower's drum (or the keep's): a roof runs into it. */
   boolean tower(int x, int z) {
      for (CastlePlan.Shape s : this.b.p.shapes) {
         if (s.floor().equals("G") && s.circle() != null && Math.hypot(x + 0.5 - s.circle()[0], z + 0.5 - s.circle()[1]) <= s.circle()[2]) {
            return true;
         }
      }
      return false;
   }

   /**
    * How high a tower must stand (absolute): 2 over the ridge of every roof that touches it, at the cold lands' pitch (the
    * plan is the same in every climate; picks "B8 roofs": "Raise the towers"); `base` for a tower no roof touches.
    */
   int towerTop(double[] c) {
      int need = this.b.base;
      for (Roof r : this.roofs) {
         boolean near = r.depth.keySet().stream().anyMatch(k -> Math.hypot(x(k) + 0.5 - c[0], z(k) + 0.5 - c[1]) <= c[2] + 1.5);
         if (near) {
            need = Math.max(need, r.y + 1 + r.ridge(COLD) + 2);
         }
      }
      return need;
   }

   /**
    * Hot lands' roofs (picks "form", 0x.22: "wings flat with battlements"): every roof's flat top left flat, a parapet
    * round its edge where it meets the open or a lower top, a merlon on every other block.
    */
   private void flat() {
      boolean house = this.b.p.house();
      List<int[]> parapets = new ArrayList<>();
      Set<Long> roofed = new HashSet<>();
      this.roofs.forEach(r -> roofed.addAll(r.depth.keySet()));
      for (Roof r : this.roofs) {
         int top = r.attic ? r.y + 4 : r.y + 1;
         for (long k : r.depth.keySet()) {
            int x = x(k);
            int z = z(k);
            boolean edge = false;
            for (int[] sd : PlanBuilder.SIDES) {
               long o = PlanBuilder.key(x + sd[0], 0, z + sd[1]);
               // (A house's wall pier as high as its roof counts as open too: the court's inner corners.)
               int h = this.b.height(x + sd[0], z + sd[1]);
               edge |= !r.depth.containsKey(o) && !this.tower(x + sd[0], z + sd[1]) && (h < top || house && h == top && !roofed.contains(o));
            }
            if (edge && this.b.open(x, top + 1, z)) {
               // (A house's parapet stone wall blocks (the user, 2026-11-03: "put fence walls of appropriate stone blocks
               // on top of the roof"), a cornice a block out under it: "all roofs should extend out of the walls".)
               this.b.put(new ChunkWork.Block(x, top + 1, z, house ? Material.PARAPET : Material.WALL_DARK));
               parapets.add(new int[]{x, top + 1, z});
               if (Math.floorMod(x + z, 2) == 0 && !this.b.p.house()) {
                  this.b.put(new ChunkWork.Block(x, top + 2, z, Material.WALL_DARK));
               }
               for (int w = 0; w < 4 && this.b.p.house(); w++) {
                  int[] s = PlanFurnish.WAYS[w];
                  if (!r.depth.containsKey(PlanBuilder.key(x + s[0], 0, z + s[1])) && this.b.outside(x + s[0], top, z + s[1])) {
                     this.b.put(new ChunkWork.Block(x + s[0], top, z + s[1], Material.WALL_DARK, Material.Shape.STAIRS_TOP, (w + 2) % 4));
                  }
               }
            }
         }
      }
      // (A house's parapet closed round the court's inner corners: two parapets meeting only at a corner get the roof
      // block between them.)
      for (int[] c : house ? parapets : List.<int[]>of()) {
         for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
               int y = c[1];
               if (this.b.at(c[0] + dx, y, c[2] + dz) != Material.PARAPET || !this.b.open(c[0] + dx, y, c[2])
                  || !this.b.open(c[0], y, c[2] + dz)) {
                  continue;
               }
               int fx = roofed.contains(PlanBuilder.key(c[0] + dx, 0, c[2])) ? c[0] + dx : c[0];
               int fz = fx == c[0] ? c[2] + dz : c[2];
               if (roofed.contains(PlanBuilder.key(fx, 0, fz))) {
                  this.b.put(new ChunkWork.Block(fx, y, fz, Material.PARAPET));
               }
            }
         }
      }
   }

   /** Lays every roof at a pitch, in a roofing and its trim. */
   void lay(int pitch, Material roofing, Material trim) {
      if (this.b.climate == Style.Climate.HOT) {
         this.flat();
         return;
      }
      for (Roof r : this.roofs) {
         for (Map.Entry<Long, Double> e : r.depth.entrySet()) {
            int x = x(e.getKey());
            int z = z(e.getKey());
            double d = e.getValue();
            int rise = rise(d, pitch);
            int y = r.y + 1 + rise;
            // (The attic's walls and top over the roof come away.)
            for (int yy = y + 1; yy <= r.y + 4 && r.attic; yy++) {
               this.b.blocks.remove(PlanBuilder.key(x, yy, z));
            }
            // (Over a great hall or a throne hall an open timber roof (the plans: "12 high under an open timber roof"): its
            // flat ceiling taken away, the roof's underside dark planks, a tie beam across every fourth block.)
            CastlePlan.Room hall = r.attic ? null : this.hall(x, z, r.y + 1);
            for (int j = 1; j <= pitch && rise - j >= 0; j++) {
               this.b.put(new ChunkWork.Block(x, y - j, z, hall != null ? Material.BRACE : roofing));
            }
            if (hall != null && rise > pitch) {
               double[] hb = hall.bounds();
               boolean alongX = hb[2] - hb[0] >= hb[3] - hb[1];
               int u = alongX ? x - (int)Math.floor(hb[0]) : z - (int)Math.floor(hb[1]);
               if (u % 4 == 2) {
                  this.b.put(new ChunkWork.Block(x, r.y + 1, z, Material.BRACE));
               } else {
                  this.b.blocks.remove(PlanBuilder.key(x, r.y + 1, z));
               }
            }
            int up = -1;
            double gain = 0;
            for (int w = 0; w < 4; w++) {
               Double o = r.depth.get(PlanBuilder.key(x + PlanFurnish.WAYS[w][0], 0, z + PlanFurnish.WAYS[w][1]));
               // (Toward where the depth grows most; on a slant a step up may be two blocks away, so not by the rise.)
               if (o != null && o - d > gain + 1e-6) {
                  gain = o - d;
                  up = w;
               }
            }
            if (up < 0) {
               // (The ridge capped with the trim's slabs.)
               this.b.put(new ChunkWork.Block(x, y, z, roofing));
               this.b.put(new ChunkWork.Block(x, y + 1, z, trim, Material.Shape.SLAB, -1));
            } else {
               this.b.put(new ChunkWork.Block(x, y, z, rise == 0 ? trim : roofing, Material.Shape.STAIRS, up));
            }
         }
         if (this.b.p.house()) {
            this.eaves(r, trim);
         }
      }
   }

   /**
    * A house's eaves a block out past its walls (the user, 2026-11-03: "all roofs should extend out of the walls"): a
    * course of the trim's stairs a block lower than the roof's lowest, before every edge block over the open, the
    * corners' diagonals too.
    */
   private void eaves(Roof r, Material trim) {
      int y = r.y;
      for (Map.Entry<Long, Double> e : r.depth.entrySet()) {
         int x = x(e.getKey());
         int z = z(e.getKey());
         List<Integer> outs = new ArrayList<>();
         for (int w = 0; w < 4; w++) {
            int[] s = PlanFurnish.WAYS[w];
            if (!r.depth.containsKey(PlanBuilder.key(x + s[0], 0, z + s[1])) && !this.tower(x + s[0], z + s[1]) && this.b.outside(x + s[0], y, z + s[1])) {
               outs.add(w);
               this.b.put(new ChunkWork.Block(x + s[0], y, z + s[1], trim, Material.Shape.STAIRS, (w + 2) % 4));
            }
         }
         for (int a : outs) {
            for (int c : outs) {
               int[] sa = PlanFurnish.WAYS[a];
               int[] sc = PlanFurnish.WAYS[c];
               if (sa[0] != 0 && sc[1] != 0 && this.b.outside(x + sa[0], y, z + sc[1])) {
                  this.b.put(new ChunkWork.Block(x + sa[0], y, z + sc[1], trim, Material.Shape.STAIRS, (a + 2) % 4));
               }
            }
         }
      }
   }

   /**
    * Dormers on the ranges' roofs (picks "B8 roofs": "Extras now", R-8 more roof shapes): on a straight slope, a row up
    * from the eaves, one every ninth block or so along it, both sides, none within 3 of a tower: a window two high between
    * stone cheeks under a little roof of the roofing, the trim's slab on top.
    */
   void dormers(int pitch, Material roofing, Material trim) {
      List<int[]> placed = this.dormers;
      if (this.b.climate == Style.Climate.HOT) {
         return;
      }
      for (Roof r : this.roofs) {
         if (!r.attic) {
            continue;
         }
         int foot = r.y + 1;
         List<Long> keys = new ArrayList<>(r.depth.keySet());
         keys.sort(Long::compare);
         for (long k : keys) {
            int x = x(k);
            int z = z(k);
            if (rise(r.depth.get(k), pitch) != pitch) {
               continue;
            }
            // (Its way up the roof, and the blocks either side on the same row, the same way up: a straight slope.)
            int up = this.up(r, x, z);
            if (up < 0) {
               continue;
            }
            int[] u = PlanFurnish.WAYS[up];
            int[] l = PlanFurnish.WAYS[(up + 1) % 4];
            boolean straight = true;
            for (int a = -2; a <= 2 && straight; a++) {
               long o = PlanBuilder.key(x + l[0] * a, 0, z + l[1] * a);
               Double od = r.depth.get(o);
               straight = od != null && rise(od, pitch) == pitch && this.up(r, x + l[0] * a, z + l[1] * a) == up;
            }
            Double low = r.depth.get(PlanBuilder.key(x - u[0], 0, z - u[1]));
            straight &= low != null && rise(low, pitch) == 0;
            boolean clear = placed.stream().noneMatch(q -> Math.max(Math.abs(q[0] - x), Math.abs(q[1] - z)) < 9);
            for (int a = -4; a <= 4 && clear; a++) {
               for (int c = -4; c <= 4 && clear; c++) {
                  clear = !this.tower(x + a, z + c);
               }
            }
            if (!straight || !clear) {
               continue;
            }
            placed.add(new int[]{x, z, foot});
            for (int a = -1; a <= 1; a++) {
               int dx = x + l[0] * a;
               int dz = z + l[1] * a;
               for (int y = foot + 1; y <= foot + 2; y++) {
                  this.b.put(new ChunkWork.Block(dx, y, dz, a == 0 ? Material.WINDOW : Material.WALL));
               }
               this.b.put(new ChunkWork.Block(dx, foot + 3, dz, roofing));
            }
            this.b.put(new ChunkWork.Block(x, foot + 4, z, trim, Material.Shape.SLAB, -1));
            // (Hollow into the attic, as the town houses' dormers are (the user's 28th list, 0z.17, "they need to extend in
            // to the attic like the basic buildings"): behind the window the main roof cut away to the window's head, the
            // rows back until the roof's underside stands over it, its sides walled and its own roof carried back over them.)
            for (int back = 1; back <= 4; back++) {
               Double dk = r.depth.get(PlanBuilder.key(x + u[0] * back, 0, z + u[1] * back));
               if (dk == null) {
                  break;
               }
               int under = r.y + 1 + rise(dk, pitch) - pitch;
               if (under > foot + 2) {
                  break;
               }
               for (int a = -1; a <= 1; a++) {
                  int dx = x + u[0] * back + l[0] * a;
                  int dz = z + u[1] * back + l[1] * a;
                  for (int y = foot + 1; y <= foot + 2; y++) {
                     if (a == 0) {
                        this.b.blocks.remove(PlanBuilder.key(dx, y, dz));
                     } else {
                        this.b.put(new ChunkWork.Block(dx, y, dz, Material.WALL));
                     }
                  }
                  if (r.y + 1 + rise(dk, pitch) <= foot + 3) {
                     this.b.put(new ChunkWork.Block(dx, foot + 3, dz, roofing));
                  }
               }
               if (r.y + 1 + rise(dk, pitch) <= foot + 3) {
                  this.b.put(new ChunkWork.Block(x + u[0] * back, foot + 4, z + u[1] * back, trim, Material.Shape.SLAB, -1));
               }
            }
         }
      }
   }

   /** The way up a roof at a block (toward where its depth grows most), or -1 on the ridge. */
   private int up(Roof r, int x, int z) {
      Double d = r.depth.get(PlanBuilder.key(x, 0, z));
      int up = -1;
      double gain = 0;
      for (int w = 0; w < 4 && d != null; w++) {
         Double o = r.depth.get(PlanBuilder.key(x + PlanFurnish.WAYS[w][0], 0, z + PlanFurnish.WAYS[w][1]));
         if (o != null && o - d > gain + 1e-6) {
            gain = o - d;
            up = w;
         }
      }
      return up;
   }

   /** The great hall or throne hall whose ceiling is at y over a block (not its wall), or null. */
   private CastlePlan.Room hall(int x, int z, int y) {
      int i = this.b.index(x, z);
      for (PlanBuilder.Floor f : this.b.grids.values()) {
         if (f.room[i] != 0 && !f.wall[i]) {
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            if ((r.id().equals("hall") || r.id().equals("throne")) && this.b.base + r.y0() + r.h() == y) {
               return r;
            }
         }
      }
      return null;
   }

   /**
    * The towers' tops (picks "B8 roofs": "cones + lookouts ... the lookouts should be the thicker towers", every thick
    * tower; "Extras now", R-4 bell-cast roofs): each castle's thickest towers keep their battlements and get an open
    * lookout, a pointed roof on posts over the walk; every other tower a cone. Each roof's eave a block and a half out past
    * the drum. Both
    * bell-cast (their lowest course flared out a block, the trim's stone) and capped with a finial.
    */
   void towers(int pitch, Material roofing, Material trim) {
      double thick = this.b.rims.keySet().stream().mapToDouble(s -> s.circle()[2]).max().orElse(0);
      for (Map.Entry<CastlePlan.Shape, Integer> e : this.b.rims.entrySet()) {
         double[] c = e.getKey().circle();
         int rim = e.getValue();
         // (And the front gate's two drums: the user's 32nd list, 1d.8, "castle front gate should be open lookout tower
         // with a roof", picked for every castle's front gate pair.)
         boolean lookout = c[2] >= thick - 0.01 || this.frontGate(c);
         int r = (int)Math.round(c[2]);
         // (The roof's rise: the pitch's, or up to the plan's peak for this climate (the capital's drums, the user's
         // picks capital_tower_heights and _snow: inner 56, outer 80; snow 74 and 92).)
         Integer peak = e.getKey().peak().get(this.b.climate.name());
         int h = peak != null ? Math.max(4, this.b.base + peak - (lookout ? rim + 4 : rim)) : (2 * r + 2) * pitch;
         if (!lookout && this.b.climate == Style.Climate.HOT) {
            // (Hot lands: the towers flat behind their battlements but the lookouts (picks "form": "Mix with lookouts").)
            this.peaks.put(e.getKey(), rim);
            continue;
         }
         if (lookout) {
            // (Posts round the walk inside the parapet, four high, the roof on them: open over the merlons. On a front gate's
            // smaller drum (1d.8) on the shell itself, a block and a half in: two and a half in stood over its stair's way out.)
            double ring = c[2] >= thick - 0.01 ? c[2] - 2.5 : c[2] - 1.5;
            for (int a = 0; a < 8; a++) {
               int px = (int)Math.floor(c[0] + Math.cos(a * Math.PI / 4) * ring);
               int pz = (int)Math.floor(c[1] + Math.sin(a * Math.PI / 4) * ring);
               for (int y = rim + 1; y <= rim + 4; y++) {
                  this.b.put(new ChunkWork.Block(px, y, pz, Material.TIMBER_POST));
               }
            }
            // (Its eave out past the drum, over the battlements: the user, 2026-10-29, "the base of the radius of a tower
            // roof should be higher than that of the bottom part of the tower".)
            this.cone(c, rim + 4, c[2] + 1.5, h, roofing, trim);
            this.peaks.put(e.getKey(), rim + 4 + h);
            // (Each post on up to the roof over it: the roof rose well over the four-high posts and hung on nothing,
            // P11 step 6's check of the saved templates.)
            for (int a = 0; a < 8; a++) {
               int px = (int)Math.floor(c[0] + Math.cos(a * Math.PI / 4) * ring);
               int pz = (int)Math.floor(c[1] + Math.sin(a * Math.PI / 4) * ring);
               for (int y = rim + 5; y <= rim + 4 + h && this.b.open(px, y, pz); y++) {
                  this.b.put(new ChunkWork.Block(px, y, pz, Material.TIMBER_POST));
               }
            }
            // (Four lanterns on chains from the roof over the walk, between the posts and the middle: LIST-31 1c.7, the user,
            // "put some lanterns on top of these castle towers too"; the open top was dark.)
            for (int a = 0; a < 4; a++) {
               int lx = (int)Math.floor(c[0] + Math.cos(a * Math.PI / 2) * Math.max(1.0, c[2] - 4.5));
               int lz = (int)Math.floor(c[1] + Math.sin(a * Math.PI / 2) * Math.max(1.0, c[2] - 4.5));
               int up = rim + 5;
               while (up <= rim + 4 + h && this.b.open(lx, up, lz)) {
                  up++;
               }
               if (up > rim + 4 + h || !this.b.open(lx, rim + 4, lz) || !this.b.open(lx, rim + 3, lz)) {
                  continue;
               }
               for (int y = rim + 5; y < up; y++) {
                  this.b.put(new ChunkWork.Block(lx, y, lz, Material.CHAIN));
               }
               this.b.put(new ChunkWork.Block(lx, rim + 4, lz, Material.LANTERN_HANGING, Material.Shape.FULL, -1));
            }
         } else {
            for (int x = (int)Math.floor(c[0] - c[2]) - 1; x <= (int)Math.ceil(c[0] + c[2]) + 1; x++) {
               for (int z = (int)Math.floor(c[1] - c[2]) - 1; z <= (int)Math.ceil(c[1] + c[2]) + 1; z++) {
                  this.b.blocks.remove(PlanBuilder.key(x, rim + 1, z));
                  this.b.blocks.remove(PlanBuilder.key(x, rim + 2, z));
               }
            }
            this.cone(c, rim, c[2] + 1.5, h, roofing, trim);
            this.peaks.put(e.getKey(), rim + h);
         }
      }
   }

   /** Whether a drum (its circle) is one of the front gate's pair: within 12 of the ground floor's gate out. */
   boolean frontGate(double[] c) {
      for (CastlePlan.Door d : this.b.p.doors) {
         if (d.kind().equals("gate") && d.floor().equals("G") && d.pt() != null && (d.a().equals("out") || d.b().equals("out"))
            && Math.hypot(c[0] - d.pt()[0], c[1] - d.pt()[1]) < 12.0) {
            return true;
         }
      }
      return false;
   }

   /** Each tower's top: its roof's peak, or its flat top in hot lands (absolute), as `towers` made them. */
   final Map<CastlePlan.Shape, Integer> peaks = new java.util.LinkedHashMap<>();

   /** The way the flags fly: to the castle's back, north (its gate is south). */
   private static final int[] BACK = {0, -1};

   /**
    * The flags and the lightning rod (B9; picks "B9 flags and rod": now, in the lord's one colour; patterns at the end of
    * Core): as on the old castles (PN-1, PN-4), a flag over each lookout tower (the thickest, at the corners) and over the
    * keep's lookout, the keep's bigger; the rod over the tallest other tower: two posts, an iron bar, four rods.
    */
   void flags(int colour) {
      double thick = this.peaks.keySet().stream().mapToDouble(s -> s.circle()[2]).max().orElse(0);
      // (The rod on the tallest of the thinner towers; a flag on every other since the user's 28th list, 0z.11: "some of
      // the castle towers still doesnt get a flag".)
      CastlePlan.Shape rod = null;
      for (Map.Entry<CastlePlan.Shape, Integer> e : this.peaks.entrySet()) {
         if (e.getKey().circle()[2] < thick - 0.01 && (rod == null || e.getValue() > this.peaks.get(rod))) {
            rod = e.getKey();
         }
      }
      for (Map.Entry<CastlePlan.Shape, Integer> e : this.peaks.entrySet()) {
         double[] c = e.getKey().circle();
         if (e.getKey() != rod) {
            int length = Math.max(3, Math.min(Math.min(9, (int)Math.floor(c[2])), (int)Math.round(3.0 + c[2] / 4.0)));
            this.flag((int)Math.floor(c[0]), (int)Math.floor(c[1]), e.getValue(), length, Math.max(3, (int)Math.round(length * 0.6)), colour);
         }
      }
      CastlePlan.Keep k = this.b.p.keep;
      int kx = (int)Math.floor(k.centre()[0]);
      int kz = (int)Math.floor(k.centre()[1]);
      // (From the stair-head room's ridge where the keep has one (0z.18): its cloth crossed that room's roof.)
      int[] head = this.b.stairs != null ? this.b.stairs.stairHead : null;
      if (head != null) {
         kx = head[0] + head[2] / 2 - 1;
         kz = head[1] + head[2] / 2;
      }
      int length = Math.max(7, Math.min(16, (int)Math.round(4.0 + k.half() / 2.0)));
      this.flag(kx, kz, this.b.height(kx, kz), length, Math.max(4, (int)Math.round(length * 0.6)), colour);
      if (rod != null) {
         int x = (int)Math.floor(rod.circle()[0]);
         int z = (int)Math.floor(rod.circle()[1]);
         int top = this.peaks.get(rod);
         this.b.put(x, top + 1, z, Material.ROOF_FINIAL);
         this.b.put(x, top + 2, z, Material.ROOF_FINIAL);
         this.b.put(x, top + 3, z, Material.PORTCULLIS);
         for (int y = top + 4; y <= top + 7; y++) {
            this.b.put(x, y, z, Material.LIGHTNING_ROD);
         }
      }
   }

   /**
   * A flag over (x, top, z): its pole (finials) 3 + its height up, the cloth off it to the back from 4 up, its top row
   * level with the pole's top; a swallowtail (the middle row or two left out of its last column) when it is 5 or longer.
   */
   private void flag(int x, int z, int top, int length, int high, int colour) {
      for (int y = top + 1; y <= top + 3 + high; y++) {
         this.b.put(x, y, z, Material.ROOF_FINIAL);
      }
      for (int k = 1; k <= length; k++) {
         for (int j = 0; j < high; j++) {
            boolean tail = k == length && length >= 5 && (j == high / 2 || high % 2 == 0 && j == high / 2 - 1);
            int fx = x + BACK[0] * k;
            int fz = z + BACK[1] * k;
            if (!tail && this.b.open(fx, top + 4 + j, fz)) {
               this.b.put(new ChunkWork.Block(fx, top + 4 + j, fz, Material.FLAG_CLOTH, Material.Shape.FULL, colour));
            }
         }
      }
   }

   /**
    * A cone's shell over (c), from courses at `foot` + 1 up to `h` over it: the first course at radius `eave` in the trim,
    * the rest from a block in from it straight up to the peak (bell-cast: the eave flares out), a finial two high on top.
    */
   private void cone(double[] c, int foot, double eave, int h, Material roofing, Material trim) {
      int peak = -1;
      for (int x = (int)Math.floor(c[0] - eave) - 1; x <= (int)Math.ceil(c[0] + eave) + 1; x++) {
         for (int z = (int)Math.floor(c[1] - eave) - 1; z <= (int)Math.ceil(c[1] + eave) + 1; z++) {
            double d = Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]);
            for (int k = 1; k <= h; k++) {
               double rho = k == 1 ? eave : (eave - 1.0) * (h - k) / (h - 2.0);
               if (d <= rho + 0.5 && d > rho - 0.8) {
                  this.b.put(new ChunkWork.Block(x, foot + k, z, k == 1 ? trim : roofing));
               }
            }
         }
      }
      int mx = (int)Math.floor(c[0]);
      int mz = (int)Math.floor(c[1]);
      this.b.put(new ChunkWork.Block(mx, foot + h, mz, roofing));
      // (The mansion's tip: a stone wall post and two iron bars, 1b.14's "sharp tower roofs + tip"; a flag's pole, put
      // later, takes its place on a flagged tower.)
      this.b.put(new ChunkWork.Block(mx, foot + h + 1, mz, Material.PARAPET));
      this.b.put(new ChunkWork.Block(mx, foot + h + 2, mz, Material.PORTCULLIS));
      this.b.put(new ChunkWork.Block(mx, foot + h + 3, mz, Material.PORTCULLIS));
   }

   private static int x(long k) {
      return PlanFurnish.x(k);
   }

   private static int z(long k) {
      return PlanFurnish.z(k);
   }
}
