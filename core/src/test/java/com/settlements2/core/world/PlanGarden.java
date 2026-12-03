/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The plan castles' court garden (the user's 28th list, 0z.19, pick Q16 "court gardens everywhere": a walled garden with
 * paths, beds, a well or fountain, benches and fruit trees). It is laid on the inner court's grass, the arcade round it
 * for its wall:
 * <ul>
 * <li>paved walks under the galleries and bridges over the court, and round the buildings standing in it (their doors on
 * them);</li>
 * <li>gravel cross paths every 12 blocks, a paved plaza with a fountain at the middlemost crossings that fit one (a pair
 * across the middle line);</li>
 * <li>the beds between them: a low hedge round each, rows of flowers inside, a fruit tree (a cherry or an azalea-oak; a
 * palm in hot lands) where one fits, benches set in the hedge facing the paths, lamps at the corners.</li>
 * </ul>
 * Nothing is laid where anything stands over the ground, and a walk from the arcade must still reach every door it did.
 * The ground floor's yards as well: the city court's well (yards()).
 * <p>
 * And the same garden over the bailey's open grass (`ward`; the user's 32nd list, 1d.6: "put gardens on this empty space",
 * pick "Formal garden": hedged beds, gravel paths, flowers, trees in rows, benches, a fountain where room), the capital's
 * kitchen garden's ground in it (1d.5: "farmlands getting inside castle walls, fix that"; "actualy merge that area with
 * gardens"): its walks gravel, two wide round everything standing on the ground (walls, towers, doors, flights), a few
 * fountains far apart; a walk from the front gate must still reach every door it did.
 */
final class PlanGarden {
   /** The cross paths' spacing (2 wide, on the plan's middle lines, x = -1 and 0). */
   static final int GRID = 12;
   /** A fountain's square (its rim's), and the paved plaza round it. */
   static final int FOUNTAIN = 6;
   static final int PLAZA = 2;
   /** Trees at least this far apart (as CastleRooms' privy garden). */
   static final int TREE_APART = 9;
   /** The bailey's fountains at least this far apart, and at most so many. */
   static final int WARD_FOUNTAINS_APART = 48;
   static final int WARD_FOUNTAINS = 4;
   /** The room a garden cell needs over it: open from the ground up this far. */
   static final int HEADROOM = 12;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   private final PlanBuilder b;
   private final PlanBuilder.Floor g;
   /** Whether this is the bailey's garden (the court's otherwise). */
   final boolean ward;
   final List<String> faults = new ArrayList<>();
   /** The garden's cells (open court ground) and those of it under something (a gallery, a bridge). */
   private final Set<Integer> cells = new HashSet<>();
   private final Set<Integer> covered = new HashSet<>();
   private final Set<Integer> paved = new HashSet<>();
   private final Set<Integer> gravel = new HashSet<>();
   /** The fountains' plazas (paved; in the bailey the other walks are gravel). */
   private final Set<Integer> plazas = new HashSet<>();
   final List<int[]> fountains = new ArrayList<>();
   /** The trees planted, and the doors a walk from the arcade reached before the garden was laid. */
   final List<int[]> trees = new ArrayList<>();
   int doors;

   PlanGarden(PlanBuilder b) {
      this(b, false);
   }

   PlanGarden(PlanBuilder b, boolean ward) {
      this.b = b;
      this.g = b.grids.get("G");
      this.ward = ward;
   }

   void lay() {
      if (this.ward) {
         this.layWard();
         return;
      }
      if (this.b.p.house()) {
         this.find();
         this.house();
         return;
      }
      Set<Integer> before = this.doorsReached();
      this.doors = before.size();
      this.find();
      if (this.cells.isEmpty()) {
         return;
      }
      this.paths();
      this.fountains();
      for (int i : this.paved) {
         this.ground(i, Material.YARD_PAVING);
      }
      for (int i : this.gravel) {
         this.ground(i, Material.GRAVEL);
      }
      for (int[] f : this.fountains) {
         this.fountain(f[0], f[1]);
      }
      this.beds();
      this.yards();
      Set<Integer> after = this.doorsReached();
      for (int i : before) {
         if (!after.contains(i)) {
            this.faults.add("the court garden cut off a door at " + this.x(i) + " " + (this.b.base + 1) + " " + this.z(i));
         }
      }
   }

   /** The bailey's garden (see the class's note). */
   private void layWard() {
      Set<Integer> before = this.doorsReachedWard();
      this.doors = before.size();
      this.findWard();
      if (this.cells.isEmpty()) {
         return;
      }
      for (int i : this.cells) {
         int x = this.x(i);
         int z = this.z(i);
         boolean near = false;
         for (int dx = -2; dx <= 2 && !near; dx++) {
            for (int dz = -2; dz <= 2 && !near; dz++) {
               near = this.standing(x + dx, z + dz);
            }
         }
         if (this.covered.contains(i) || near) {
            this.paved.add(i);
         } else if (line(x) || line(z)) {
            this.gravel.add(i);
         }
      }
      this.wardFountains();
      for (int i : this.paved) {
         this.ground(i, this.plazas.contains(i) ? Material.YARD_PAVING : Material.GRAVEL);
      }
      for (int i : this.gravel) {
         this.ground(i, Material.GRAVEL);
      }
      for (int[] f : this.fountains) {
         this.fountain(f[0], f[1]);
      }
      // (The desert's ground is sand, which holds no flowers: the beds of rooted earth.)
      if (this.b.climate == Style.Climate.HOT) {
         for (int i : this.cells) {
            if (!this.paved.contains(i) && !this.gravel.contains(i)) {
               this.ground(i, Material.PLANTER);
            }
         }
      }
      this.beds();
      Set<Integer> after = this.doorsReachedWard();
      for (int i : before) {
         if (!after.contains(i)) {
            this.faults.add("the ward garden cut off a door at " + this.x(i) + " " + (this.b.base + 1) + " " + this.z(i));
         }
      }
   }

   /**
    * Whether a block of the ground floor is the bailey's ground: the ward, or open ground within the outermost curtain (as
    * PlanTowers.inward), or the capital's old kitchen garden.
    */
   private boolean wardGround(int i) {
      if (this.g.room[i] != 0) {
         return this.g.rooms.get(this.g.room[i] - 1).id().equals("kgarden");
      }
      if (this.g.ground[i] == PlanBuilder.WARD) {
         return true;
      }
      CastlePlan.Ring outer = null;
      for (CastlePlan.Ring r : this.b.p.rings) {
         outer = outer == null || r.r() > outer.r() ? r : outer;
      }
      return this.g.ground[i] == PlanBuilder.OUT && outer != null && CastlePlan.inside(outer.face(), this.x(i) + 0.5, this.z(i) + 0.5);
   }

   /** The bailey's garden cells: its ground's bare grass, open over it but for bridges and the like. */
   private void findWard() {
      int base = this.b.base;
      for (int i = 0; i < this.g.room.length; i++) {
         int x = this.x(i);
         int z = this.z(i);
         if (!this.wardGround(i) || this.b.at(x, base, z) != Material.GRASS || !this.b.open(x, base + 1, z) || !this.b.open(x, base + 2, z)) {
            continue;
         }
         boolean over = false;
         for (int y = base + 3; y <= base + HEADROOM && !over; y++) {
            over = !this.b.open(x, y, z);
         }
         for (PlanBuilder.Floor f : this.b.grids.values()) {
            over |= f != this.g && f.room[i] != 0;
         }
         this.cells.add(i);
         if (over) {
            this.covered.add(i);
         }
      }
   }

   /**
    * Whether something stands on the bailey's ground at (x, z) (a room's or a wall's block, or anything over the ground:
    * a door, a flight's step, a trough), which keeps a walk round it; not open ground nor anything outside the castle.
    */
   private boolean standing(int x, int z) {
      int i = this.b.index(x, z);
      if (i < 0) {
         return false;
      }
      if (this.g.room[i] != 0 && !this.g.rooms.get(this.g.room[i] - 1).status().equals("yard") || this.g.ground[i] == PlanBuilder.SOLID) {
         return true;
      }
      return this.wardGround(i) && !this.cells.contains(i) && !(this.b.open(x, this.b.base + 1, z) && this.b.open(x, this.b.base + 2, z));
   }

   /** The bailey's fountains: at the crossings whose plaza fits on its open garden, the innermost first, far apart. */
   private void wardFountains() {
      List<int[]> at = new ArrayList<>();
      double[] box = this.box();
      for (int cx = GRID * (int)Math.floor(box[0] / GRID); cx <= box[2]; cx += GRID) {
         for (int cz = GRID * (int)Math.floor(box[1] / GRID); cz <= box[3]; cz += GRID) {
            int x0 = cx - FOUNTAIN / 2 - PLAZA;
            int z0 = cz - FOUNTAIN / 2 - PLAZA;
            boolean fits = true;
            for (int x = x0; x < x0 + FOUNTAIN + 2 * PLAZA && fits; x++) {
               for (int z = z0; z < z0 + FOUNTAIN + 2 * PLAZA && fits; z++) {
                  int i = this.b.index(x, z);
                  fits = i >= 0 && this.cells.contains(i) && !this.paved.contains(i);
               }
            }
            if (fits) {
               at.add(new int[]{cx, cz});
            }
         }
      }
      at.sort(java.util.Comparator.comparingDouble((int[] c) -> Math.hypot(c[0], c[1])).thenComparingInt(c -> c[0]).thenComparingInt(c -> c[1]));
      for (int[] c : at) {
         boolean far = this.fountains.size() < WARD_FOUNTAINS;
         for (int[] f : this.fountains) {
            far &= Math.hypot(f[0] - c[0], f[1] - c[1]) >= WARD_FOUNTAINS_APART;
         }
         if (far) {
            this.plaza(c);
         }
      }
   }

   /**
    * The doors reached walking from the front gate over the bailey (its ground open, a block and the one over it free):
    * from the bailey's open block nearest the plan's front middle.
    */
   private Set<Integer> doorsReachedWard() {
      int y = this.b.base + 1;
      int start = -1;
      for (int i = 0; i < this.g.room.length; i++) {
         if (this.wardGround(i) && this.open(this.x(i), this.z(i))
            && (start < 0 || this.z(i) > this.z(start) || this.z(i) == this.z(start) && Math.abs(this.x(i)) < Math.abs(this.x(start)))) {
            start = i;
         }
      }
      Set<Integer> doors = new HashSet<>();
      if (start < 0) {
         return doors;
      }
      ArrayDeque<Integer> q = new ArrayDeque<>(List.of(start));
      Set<Integer> seen = new HashSet<>(List.of(start));
      while (!q.isEmpty()) {
         int i = q.poll();
         for (int[] sd : PlanBuilder.SIDES) {
            int x = this.x(i) + sd[0];
            int z = this.z(i) + sd[1];
            int j = this.b.index(x, z);
            if (j < 0 || seen.contains(j)) {
               continue;
            }
            if (this.b.at(x, y, z) == Material.DOOR_LOWER) {
               doors.add(j);
               continue;
            }
            if (this.wardGround(j) && this.open(x, z)) {
               seen.add(j);
               q.add(j);
            }
         }
      }
      return doors;
   }

   /** A house's fountain's square (its rim's) and the plaza's width each side of it (a horse's way round it). */
   static final int HOUSE_FOUNTAIN = 5;
   static final int HOUSE_PLAZA = 3;

   /**
    * A house's court garden (the user, 2026-11-03, MF-11: "a small fountain, benches longer than 2, grass, flowers,
    * hedges"): the walks under the arcade paved; a paved plaza down the court's middle from gate to gate, the horses' way,
    * a small fountain at its middle with a way round it three wide; a bed of grass each side: a low hedge round its edge, a
    * bench three long set in it facing the fountain, a lamp at its corners on the plaza, rows of flowers inside.
    */
   private void house() {
      if (this.cells.isEmpty()) {
         return;
      }
      int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (int i : this.cells) {
         if (!this.covered.contains(i)) {
            box = new int[]{Math.min(box[0], this.x(i)), Math.min(box[1], this.z(i)), Math.max(box[2], this.x(i)), Math.max(box[3], this.z(i))};
         }
      }
      int mx = Math.floorDiv(box[0] + box[2], 2);
      int mz = Math.floorDiv(box[1] + box[3], 2);
      int half = HOUSE_FOUNTAIN / 2 + HOUSE_PLAZA;
      int y = this.b.base;
      Set<Integer> beds = new HashSet<>();
      for (int i : this.cells) {
         int x = this.x(i);
         if (this.covered.contains(i)) {
            this.ground(i, Material.PAVING);
         } else if (Math.abs(x - mx) <= half) {
            this.ground(i, Material.YARD_PAVING);
         } else {
            // (The desert's ground is sand, which holds no flowers: its beds of rooted earth.)
            if (this.b.climate == Style.Climate.HOT) {
               this.ground(i, Material.PLANTER);
            }
            beds.add(i);
         }
      }
      // (The fountain: a dark slab rim, the water sunk inside it, a pillar in the middle with a spout of water on top that
      // pours into the basin; it had a cauldron there, the user: "why is there a cauldron on top of the foundain?".)
      int h = HOUSE_FOUNTAIN / 2;
      for (int x = mx - h; x <= mx + h; x++) {
         for (int z = mz - h; z <= mz + h; z++) {
            if (Math.max(Math.abs(x - mx), Math.abs(z - mz)) == h) {
               this.b.put(new ChunkWork.Block(x, y + 1, z, Material.WALL_DARK, Material.Shape.SLAB, -1));
            } else if (x == mx && z == mz) {
               this.b.put(x, y, z, Material.WALL_DARK);
               this.b.put(x, y + 1, z, Material.WALL_DARK);
               this.b.put(x, y + 2, z, Material.WATER);
            } else {
               this.b.put(x, y, z, Material.WATER);
            }
         }
      }
      int flower = 0;
      for (int side = -1; side <= 1; side += 2) {
         Set<Integer> bed = new HashSet<>();
         for (int i : beds) {
            if (Integer.signum(this.x(i) - mx) == side) {
               bed.add(i);
            }
         }
         if (bed.isEmpty()) {
            continue;
         }
         int bz0 = bed.stream().mapToInt(this::z).min().getAsInt();
         int bz1 = bed.stream().mapToInt(this::z).max().getAsInt();
         // (Toward the fountain: the bed's side on the plaza, the way the bench looks.)
         int in = side < 0 ? 1 : 3;
         int inner = side < 0 ? bed.stream().mapToInt(this::x).max().getAsInt() : bed.stream().mapToInt(this::x).min().getAsInt();
         flower = (flower + 3) % 7;
         for (int i : bed) {
            int x = this.x(i);
            int z = this.z(i);
            boolean edge = false;
            for (int[] sd : PlanBuilder.SIDES) {
               edge |= !bed.contains(this.b.index(x + sd[0], z + sd[1]));
            }
            if (!edge) {
               if (Math.floorMod(z, 2) == 0) {
                  this.b.put(new ChunkWork.Block(x, y + 1, z, Material.BOX_FLOWER, Material.Shape.FULL, Math.floorMod(x, 4) == 0 ? (flower + 3) % 7 : flower));
               }
            } else if (x == inner && (z == bz0 || z == bz1)) {
               this.b.put(x, y + 1, z, Material.LAMP_POST);
               this.b.put(x, y + 2, z, Material.LAMP_POST);
               this.b.put(x, y + 3, z, Material.LANTERN);
            } else if (x == inner && Math.abs(z - mz) <= 1) {
               // (Its back to the bed: a stair's facing is the side its back is on.)
               this.b.put(new ChunkWork.Block(x, y + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (in + 2) % 4));
            } else {
               this.b.put(x, y + 1, z, Material.BUSH);
            }
         }
         // (A few trees, the user, 2026-11-03: "add a few trees inside the garden in the middle": two in each bed on its
         // middle line, a quarter of its length in from each end.)
         int bx0 = bed.stream().mapToInt(this::x).min().getAsInt();
         int bx1 = bed.stream().mapToInt(this::x).max().getAsInt();
         int len = bz1 - bz0 + 1;
         for (int tz : new int[]{bz0 + len / 4, bz1 - len / 4}) {
            this.tree((bx0 + bx1) / 2, tz, bed);
         }
      }
   }

   /**
    * A small tree in a court bed, the climate's kind: an oak with azalea leaves, a spruce in the cold, an acacia in the
    * desert. Its leaves only over the open court and where nothing stands; under 4 up over the bed only (the plaza beside it
    * is the horses' way, 3 high).
    */
   private void tree(int x, int z, Set<Integer> bed) {
      int y = this.b.base;
      int kind = this.b.climate == Style.Climate.COLD ? Garden.SPRUCE : this.b.climate == Style.Climate.HOT ? Garden.ACACIA : Garden.AZALEA;
      int trunk = kind == Garden.SPRUCE ? 5 : kind == Garden.ACACIA ? 3 : 4;
      for (int k = 1; k <= trunk; k++) {
         this.b.put(new ChunkWork.Block(x, y + k, z, Material.GARDEN_LOG, Material.Shape.FULL, kind));
      }
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int r2 = dx * dx + dz * dz;
            int i = this.b.index(x + dx, z + dz);
            if (i < 0 || !this.cells.contains(i) || this.covered.contains(i)) {
               continue;
            }
            for (int k = 2; k <= trunk + 3; k++) {
               boolean leaf;
               if (kind == Garden.SPRUCE) {
                  // (Tiers narrowing up to a tip.)
                  leaf = k == 3 && r2 <= 5 || (k == 4 || k == 5) && r2 <= 2 || k == 6 && r2 <= 1 || k == 7 && r2 == 0;
               } else if (kind == Garden.ACACIA) {
                  // (A flat crown on a short trunk.)
                  leaf = k == 4 && r2 <= 5 || k == 5 && r2 <= 2;
               } else {
                  // (Two wide courses round the trunk's top, a narrower one and a cap.)
                  leaf = (k == trunk - 1 || k == trunk) && r2 <= 5 || k == trunk + 1 && r2 <= 2 || k == trunk + 2 && r2 <= 1;
               }
               if (!leaf || r2 == 0 && k <= trunk || k < 4 && !bed.contains(i) || !this.b.open(x + dx, y + k, z + dz)) {
                  continue;
               }
               this.b.put(new ChunkWork.Block(x + dx, y + k, z + dz, Material.GARDEN_LEAVES, Material.Shape.FULL, kind));
            }
         }
      }
   }

   private int x(int i) {
      return this.b.x0 + i % this.b.w;
   }

   private int z(int i) {
      return this.b.z0 + i / this.b.w;
   }

   /** The garden's cells: court ground with no room, its grass bare, open over it but for galleries and bridges. */
   private void find() {
      int base = this.b.base;
      for (int i = 0; i < this.g.room.length; i++) {
         int x = this.x(i);
         int z = this.z(i);
         if (this.g.room[i] != 0 || this.g.ground[i] != PlanBuilder.COURT || this.b.at(x, base, z) != Material.GRASS
            || !this.b.open(x, base + 1, z) || !this.b.open(x, base + 2, z)) {
            continue;
         }
         boolean over = false;
         for (int y = base + 3; y <= base + HEADROOM && !over; y++) {
            over = !this.b.open(x, y, z);
         }
         for (PlanBuilder.Floor f : this.b.grids.values()) {
            over |= f != this.g && f.room[i] != 0;
         }
         this.cells.add(i);
         if (over) {
            this.covered.add(i);
         }
      }
   }

   /** Whether a cell is built on: a room's or a solid wall's (the court's buildings), not the arcade or open ground. */
   private boolean building(int x, int z) {
      int i = this.b.index(x, z);
      return i >= 0 && (this.g.room[i] != 0 || this.g.ground[i] == PlanBuilder.SOLID);
   }

   /**
    * The walks: paved under the galleries and two round the court's buildings (so their doors open onto them), the court's
    * cells where something stands in it (a gallery's pier) left out; gravel cross paths on the grid.
    */
   private void paths() {
      for (int i : this.cells) {
         int x = this.x(i);
         int z = this.z(i);
         boolean near = false;
         for (int dx = -2; dx <= 2 && !near; dx++) {
            for (int dz = -2; dz <= 2 && !near; dz++) {
               near = this.building(x + dx, z + dz);
            }
         }
         if (this.covered.contains(i) || near) {
            this.paved.add(i);
         } else if (line(x) || line(z)) {
            this.gravel.add(i);
         }
      }
   }

   /** Whether a coordinate is on a cross path's line (2 wide, the plan's middle lines among them). */
   static boolean line(int c) {
      int m = Math.floorMod(c, GRID);
      return m == 0 || m == GRID - 1;
   }

   /** The fountains: at the crossings whose plaza fits on open garden, far apart, the middlemost first. */
   private void fountains() {
      List<int[]> at = new ArrayList<>();
      double[] box = this.box();
      for (int cx = GRID * (int)Math.floor(box[0] / GRID); cx <= box[2]; cx += GRID) {
         for (int cz = GRID * (int)Math.floor(box[1] / GRID); cz <= box[3]; cz += GRID) {
            // (The rim's square: cx - 3 .. cx + 2, the crossing's 2 x 2 at its middle.)
            int x0 = cx - FOUNTAIN / 2 - PLAZA;
            int z0 = cz - FOUNTAIN / 2 - PLAZA;
            boolean fits = true;
            for (int x = x0; x < x0 + FOUNTAIN + 2 * PLAZA && fits; x++) {
               for (int z = z0; z < z0 + FOUNTAIN + 2 * PLAZA && fits; z++) {
                  int i = this.b.index(x, z);
                  fits = i >= 0 && this.cells.contains(i) && !this.paved.contains(i);
               }
            }
            if (fits) {
               at.add(new int[]{cx, cz});
            }
         }
      }
      at.sort(java.util.Comparator.comparingDouble((int[] c) -> Math.hypot(c[0], c[1])).thenComparingInt(c -> -c[0]).thenComparingInt(c -> c[1]));
      // (One pair across the plan's middle line, x = -0.5, the middlemost: the crossing at cx's twin is at -cx, both or
      // neither; one alone on the line. More took the beds the trees need, the capital's narrow court's.)
      for (int[] c : at) {
         int[] twin = null;
         for (int[] t : at) {
            twin = t[0] == -c[0] && t[1] == c[1] ? t : twin;
         }
         if (twin == null || !this.fountains.isEmpty()) {
            continue;
         }
         this.plaza(c);
         if (twin != c) {
            this.plaza(twin);
         }
      }
   }

   /** A fountain at a crossing, its plaza paved round it. */
   private void plaza(int[] c) {
      this.fountains.add(c);
      int x0 = c[0] - FOUNTAIN / 2 - PLAZA;
      int z0 = c[1] - FOUNTAIN / 2 - PLAZA;
      for (int x = x0; x < x0 + FOUNTAIN + 2 * PLAZA; x++) {
         for (int z = z0; z < z0 + FOUNTAIN + 2 * PLAZA; z++) {
            int i = this.b.index(x, z);
            this.gravel.remove(i);
            this.paved.add(i);
            this.plazas.add(i);
         }
      }
   }

   /** The garden's bounds: {x0, z0, x1, z1}. */
   private double[] box() {
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (int i : this.cells) {
         box[0] = Math.min(box[0], this.x(i));
         box[1] = Math.min(box[1], this.z(i));
         box[2] = Math.max(box[2], this.x(i));
         box[3] = Math.max(box[3], this.z(i));
      }
      return box;
   }

   /** Whether a fountain's rim square (cx - 3 .. cx + 2) holds a block; the fountain's own cells are paved under. */
   private boolean inFountain(int x, int z) {
      for (int[] f : this.fountains) {
         if (x >= f[0] - FOUNTAIN / 2 && x < f[0] + FOUNTAIN / 2 && z >= f[1] - FOUNTAIN / 2 && z < f[1] + FOUNTAIN / 2) {
            return true;
         }
      }
      return false;
   }

   /**
    * A fountain (as the privy garden's, CastleRooms): a dark slab rim, the water sunk into the court inside it, a pillar of
    * 2 x 2 in the middle a block over the rim, its four basins on top.
    */
   private void fountain(int cx, int cz) {
      int y = this.b.base;
      int h = FOUNTAIN / 2;
      for (int x = cx - h; x < cx + h; x++) {
         for (int z = cz - h; z < cz + h; z++) {
            boolean rim = x == cx - h || x == cx + h - 1 || z == cz - h || z == cz + h - 1;
            boolean middle = (x == cx - 1 || x == cx) && (z == cz - 1 || z == cz);
            if (rim) {
               this.b.put(new ChunkWork.Block(x, y + 1, z, Material.WALL_DARK, Material.Shape.SLAB, -1));
            } else if (middle) {
               this.b.put(x, y, z, Material.WALL_DARK);
               this.b.put(x, y + 1, z, Material.WALL_DARK);
               this.b.put(x, y + 2, z, Material.TROUGH);
            } else {
               this.b.put(x, y, z, Material.WATER);
            }
         }
      }
   }

   private void ground(int i, Material m) {
      this.b.put(this.x(i), this.b.base, this.z(i), m);
   }

   /**
    * The beds: the garden's cells off the walks, each piece of them a bed. A low hedge round its edge (a bench set in it
    * at the middle of each side, facing the path; a lamp at each outer corner), rows of flowers inside, its trees where
    * they fit; a piece too small for a bed is gravelled.
    */
   private void beds() {
      Set<Integer> left = new HashSet<>();
      for (int i : this.cells) {
         if (!this.paved.contains(i) && !this.gravel.contains(i)) {
            left.add(i);
         }
      }
      List<List<Integer>> beds = new ArrayList<>();
      Set<Integer> seen = new HashSet<>();
      for (int s : new java.util.TreeSet<>(left)) {
         if (seen.add(s)) {
            List<Integer> bed = new ArrayList<>();
            ArrayDeque<Integer> q = new ArrayDeque<>(List.of(s));
            while (!q.isEmpty()) {
               int i = q.poll();
               bed.add(i);
               for (int[] sd : PlanBuilder.SIDES) {
                  int j = this.b.index(this.x(i) + sd[0], this.z(i) + sd[1]);
                  if (j >= 0 && left.contains(j) && seen.add(j)) {
                     q.add(j);
                  }
               }
            }
            beds.add(bed);
         }
      }
      for (List<Integer> bed : beds) {
         Set<Integer> in = new HashSet<>(bed);
         if (bed.size() < 9) {
            for (int i : bed) {
               this.ground(i, Material.GRAVEL);
            }
            continue;
         }
         Set<Integer> edge = new HashSet<>();
         for (int i : bed) {
            for (int[] sd : PlanBuilder.SIDES) {
               int j = this.b.index(this.x(i) + sd[0], this.z(i) + sd[1]);
               if (j < 0 || !in.contains(j)) {
                  edge.add(i);
               }
            }
         }
         int flower = (int)(Math.floorMod(PlanBuilder.key(this.x(bed.get(0)), 0, this.z(bed.get(0))) * 31L, 7));
         for (int i : bed) {
            int x = this.x(i);
            int z = this.z(i);
            int y = this.b.base + 1;
            if (!edge.contains(i)) {
               if (Math.floorMod(z, 2) == 0) {
                  this.b.put(new ChunkWork.Block(x, y, z, Material.BOX_FLOWER, Material.Shape.FULL, Math.floorMod(x, 4) == 0 ? (flower + 3) % 7 : flower));
               }
               continue;
            }
            // (Which sides the paths are on: one, a side's block; two at right angles, an outer corner.)
            int path = -1;
            int paths = 0;
            for (int w = 0; w < 4; w++) {
               int j = this.b.index(x + WAYS[w][0], z + WAYS[w][1]);
               if (j < 0 || !in.contains(j)) {
                  path = w;
                  paths++;
               }
            }
            int along = path % 2 == 0 ? x : z;
            int m = Math.floorMod(along, GRID);
            boolean corner = paths == 2 && (in.contains(this.b.index(x + 1, z)) != in.contains(this.b.index(x - 1, z)));
            if (corner) {
               this.b.put(x, y, z, Material.LAMP_POST);
               this.b.put(x, y + 1, z, Material.LAMP_POST);
               this.b.put(x, y + 2, z, Material.LANTERN);
            } else if (paths == 1 && (m == GRID / 2 - 1 || m == GRID / 2) && this.open(x + WAYS[path][0], z + WAYS[path][1])) {
               // (Its back to the bed: a stair's facing is the side its back is on.)
               this.b.put(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (path + 2) % 4));
            } else {
               this.b.put(x, y, z, Material.BUSH);
            }
         }
         // (The trees: the middlemost spots first, each with its crown's ground in the bed and open garden all round.)
         double cx = bed.stream().mapToInt(this::x).average().orElse(0.0);
         double cz = bed.stream().mapToInt(this::z).average().orElse(0.0);
         List<int[]> planted = new ArrayList<>();
         List<Integer> spots = new ArrayList<>(bed);
         spots.sort(java.util.Comparator.comparingDouble((Integer i) -> Math.hypot(this.x(i) - cx, this.z(i) - cz)).thenComparingInt(i -> i));
         for (int i : spots) {
            int x = this.x(i);
            int z = this.z(i);
            boolean fits = true;
            for (int[] t : planted) {
               fits &= Math.max(Math.abs(t[0] - x), Math.abs(t[1] - z)) >= TREE_APART;
            }
            for (int dx = -3; dx <= 3 && fits; dx++) {
               for (int dz = -3; dz <= 3 && fits; dz++) {
                  int j = this.b.index(x + dx, z + dz);
                  boolean crown = Math.abs(dx) <= 2 && Math.abs(dz) <= 2;
                  fits = j >= 0 && this.cells.contains(j) && !this.covered.contains(j) && !this.inFountain(x + dx, z + dz)
                     && (!crown || in.contains(j) && !edge.contains(j));
               }
            }
            if (fits) {
               planted.add(new int[]{x, z});
               this.tree(x, z, Math.floorMod(Math.abs(2 * x + 1) / (2 * GRID) + Math.abs(z) / GRID, 3));
            }
         }
      }
   }

   /** Whether a garden cell is open to walk on at the ground's level (a path, the arcade's paving, open court). */
   private boolean open(int x, int z) {
      return this.b.open(x, this.b.base + 1, z) && this.b.open(x, this.b.base + 2, z);
   }

   /**
    * A fruit tree (as the privy garden's): a trunk four high, a round crown from three up; in hot lands a palm, as the
    * towns' gardens' (ChunkLayout): a trunk five high, fronds out along the four ways and the diagonals at its top, their
    * tips a block lower.
    */
   private void tree(int x, int z, int n) {
      this.trees.add(new int[]{x, z});
      boolean hot = this.b.climate == Style.Climate.HOT;
      int kind = hot ? Garden.PALM : n % 3 == 2 ? Garden.AZALEA : Garden.CHERRY;
      int y = this.b.base + 1;
      int trunk = hot ? 5 : 4;
      for (int h = 0; h < trunk; h++) {
         this.b.put(new ChunkWork.Block(x, y + h, z, Material.GARDEN_LOG, Material.Shape.FULL, kind));
      }
      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            if (hot) {
               int far = Math.max(Math.abs(dx), Math.abs(dz));
               boolean frond = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz);
               if (far == 0) {
                  this.leaf(x, y + trunk, z, kind);
               } else if (frond && far <= 2) {
                  this.leaf(x + dx, y + trunk - 1, z + dz, kind);
               } else if ((dx == 0 || dz == 0) && far == 3) {
                  this.leaf(x + dx, y + trunk - 2, z + dz, kind);
               }
               continue;
            }
            for (int h = 3; h <= 5; h++) {
               if (!(dx == 0 && dz == 0 && h < 4) && Math.abs(dx) + Math.abs(dz) <= (h == 4 ? 3 : 2)) {
                  this.leaf(x + dx, y + h, z + dz, kind);
               }
            }
         }
      }
   }

   private void leaf(int x, int y, int z, int kind) {
      if (this.b.open(x, y, z)) {
         this.b.put(new ChunkWork.Block(x, y, z, Material.GARDEN_LEAVES, Material.Shape.FULL, kind));
      }
   }

   /**
    * The yards on the ground floor (pick Q16's "a kitchen garden by the kitchen where a yard fits", "a well or
    * fountain"): the city court's well yard (`well`) a well. (The capital's kitchen garden, `kgarden`, fenced crops on
    * farmland round a well, is the bailey's garden's ground since the 32nd list's 1d.5; kitchen() stays for a yard that
    * wants one again.)
    */
   private void yards() {
      for (int r = 0; r < this.g.rooms.size(); r++) {
         String id = this.g.rooms.get(r).id();
         if (!id.equals("well")) {
            continue;
         }
         List<Integer> in = new ArrayList<>();
         for (int i = 0; i < this.g.room.length; i++) {
            if (this.g.room[i] == r + 1 && this.open(this.x(i), this.z(i))) {
               in.add(i);
            }
         }
         if (in.size() < 9) {
            this.faults.add("the yard " + id + " has too few open blocks for its garden (" + in.size() + ")");
            continue;
         }
         if (id.equals("well")) {
            int[] w = this.wellSpot(new HashSet<>(in), in, 0);
            if (w == null) {
               this.faults.add("no room for the well in the yard " + id);
            } else {
               this.well(w[0], w[1]);
            }
         } else {
            this.kitchen(in);
         }
      }
   }

   /** The middlemost spot whose square (3 x 3, a ring of `ring` round it) is all in the yard: the square's corner. */
   private int[] wellSpot(Set<Integer> yard, List<Integer> cells, int ring) {
      double cx = cells.stream().mapToInt(this::x).average().orElse(0.0);
      double cz = cells.stream().mapToInt(this::z).average().orElse(0.0);
      int[] best = null;
      double far = Double.MAX_VALUE;
      for (int i : cells) {
         int x = this.x(i);
         int z = this.z(i);
         boolean fits = true;
         for (int dx = -ring; dx < 3 + ring && fits; dx++) {
            for (int dz = -ring; dz < 3 + ring && fits; dz++) {
               fits = yard.contains(this.b.index(x + dx, z + dz));
            }
         }
         double d = Math.hypot(x + 1 - cx, z + 1 - cz);
         if (fits && d < far) {
            far = d;
            best = new int[]{x, z};
         }
      }
      return best;
   }

   /** A well (as the backyards', Yard B-7): water two deep in a stone rim 3 x 3, posts at its corners, a slab roof. */
   private void well(int x0, int z0) {
      int y = this.b.base;
      for (int x = x0; x < x0 + 3; x++) {
         for (int z = z0; z < z0 + 3; z++) {
            if (x == x0 + 1 && z == z0 + 1) {
               this.b.put(x, y, z, Material.WATER);
               this.b.put(x, y - 1, z, Material.WATER);
            } else {
               this.b.put(x, y + 1, z, Material.WALL);
               if ((x == x0 || x == x0 + 2) && (z == z0 || z == z0 + 2)) {
                  this.b.put(x, y + 2, z, Material.FIELD_FENCE);
                  this.b.put(x, y + 3, z, Material.FIELD_FENCE);
               }
            }
            this.b.put(new ChunkWork.Block(x, y + 4, z, Material.STAIR_WOOD, Material.Shape.SLAB, -1));
         }
      }
   }

   /** The kitchen garden on a yard's open blocks. */
   private void kitchen(List<Integer> cells) {
      Set<Integer> yard = new HashSet<>(cells);
      int y = this.b.base;
      // (The fence round its edge; the gate in it nearest the castle's middle, onto open ground outside.)
      List<Integer> edge = new ArrayList<>();
      for (int i : cells) {
         for (int[] sd : PlanBuilder.SIDES) {
            if (!yard.contains(this.b.index(this.x(i) + sd[0], this.z(i) + sd[1]))) {
               edge.add(i);
               break;
            }
         }
      }
      int gate = -1;
      int gateWay = 0;
      for (int i : edge) {
         for (int w = 0; w < 4; w++) {
            int ox = this.x(i) + WAYS[w][0];
            int oz = this.z(i) + WAYS[w][1];
            int o = this.b.index(ox, oz);
            boolean out = o >= 0 && !yard.contains(o) && this.g.room[o] == 0 && this.g.ground[o] != PlanBuilder.SOLID && this.open(ox, oz);
            if (out && (gate < 0 || Math.hypot(this.x(i), this.z(i)) < Math.hypot(this.x(gate), this.z(gate)))) {
               gate = i;
               gateWay = w;
            }
         }
      }
      Set<Integer> inside = new HashSet<>(yard);
      inside.removeAll(edge);
      for (int i : edge) {
         if (i == gate) {
            this.b.put(new ChunkWork.Block(this.x(i), y + 1, this.z(i), Material.BALCONY_GATE, Material.Shape.FULL, gateWay % 2 == 0 ? 0 : 1));
         } else {
            this.b.put(this.x(i), y + 1, this.z(i), Material.FIELD_FENCE);
         }
      }
      // (The well, with a ring of path round it, and the path to it from the gate.)
      // (A narrow yard (the capital's, narrowed for the outer walk's flight, Q11): the well without its ring of path, or set
      // into the fence.)
      int[] w = this.wellSpot(inside, new ArrayList<>(inside), 1);
      w = w != null ? w : this.wellSpot(inside, new ArrayList<>(inside), 0);
      w = w != null ? w : this.wellSpot(yard, cells, 0);
      Set<Integer> path = new HashSet<>();
      if (w != null) {
         for (int dx = -1; dx < 4; dx++) {
            for (int dz = -1; dz < 4; dz++) {
               path.add(this.b.index(w[0] + dx, w[1] + dz));
            }
         }
      } else {
         this.faults.add("no room for the kitchen garden's well");
      }
      if (gate >= 0) {
         int start = this.b.index(this.x(gate) - WAYS[gateWay][0], this.z(gate) - WAYS[gateWay][1]);
         java.util.Map<Integer, Integer> from = new java.util.HashMap<>();
         ArrayDeque<Integer> q = new ArrayDeque<>();
         if (inside.contains(start)) {
            from.put(start, -1);
            q.add(start);
         }
         int end = -1;
         while (!q.isEmpty() && end < 0) {
            int i = q.poll();
            if (path.contains(i)) {
               end = i;
               break;
            }
            for (int[] sd : PlanBuilder.SIDES) {
               int j = this.b.index(this.x(i) + sd[0], this.z(i) + sd[1]);
               if (j >= 0 && inside.contains(j) && !from.containsKey(j)) {
                  from.put(j, i);
                  q.add(j);
               }
            }
         }
         for (int i = end; i >= 0; i = from.get(i)) {
            path.add(i);
         }
      }
      // (The rows across the yard's longer side: crops, a water row every fifth (farmland keeps wet four out).)
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (int i : cells) {
         box[0] = Math.min(box[0], this.x(i));
         box[1] = Math.min(box[1], this.z(i));
         box[2] = Math.max(box[2], this.x(i));
         box[3] = Math.max(box[3], this.z(i));
      }
      boolean rowsX = box[2] - box[0] >= box[3] - box[1];
      int[] crops = this.b.climate == Style.Climate.HOT ? new int[]{Material.CROP_GRAIN, Material.CROP_VINE, Material.CROP_GRAIN, Material.CROP_GRAIN}
         : this.b.climate == Style.Climate.COLD ? new int[]{Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_ROOTS_B, Material.CROP_ROOTS_A}
         : new int[]{Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_GRAIN};
      for (int i : inside) {
         int x = this.x(i);
         int z = this.z(i);
         if (path.contains(i)) {
            if (!this.inWell(w, x, z)) {
               this.b.put(x, y, z, Material.GRAVEL);
            }
            continue;
         }
         int row = (int)(rowsX ? z - box[1] : x - box[0]);
         if (row % 5 == 2) {
            this.b.put(x, y, z, Material.WATER);
         } else {
            this.b.put(x, y, z, Material.FARMLAND);
            this.b.put(new ChunkWork.Block(x, y + 1, z, Material.CROP, Material.Shape.FULL, crops[(row / 5) % crops.length]));
         }
      }
      if (w != null) {
         this.well(w[0], w[1]);
      }
   }

   private boolean inWell(int[] w, int x, int z) {
      return w != null && x >= w[0] && x < w[0] + 3 && z >= w[1] && z < w[1] + 3;
   }

   /**
    * The doors reached walking from the arcade over the court (open ground, a block and the one over it free): a door
    * reached before the garden must be after it.
    */
   private Set<Integer> doorsReached() {
      int y = this.b.base + 1;
      ArrayDeque<Integer> q = new ArrayDeque<>();
      Set<Integer> seen = new HashSet<>();
      for (int i = 0; i < this.g.room.length; i++) {
         if (this.g.room[i] == 0 && this.g.ground[i] == PlanBuilder.ARCADE && this.open(this.x(i), this.z(i))) {
            seen.add(i);
            q.add(i);
         }
      }
      Set<Integer> doors = new HashSet<>();
      while (!q.isEmpty()) {
         int i = q.poll();
         for (int[] sd : PlanBuilder.SIDES) {
            int x = this.x(i) + sd[0];
            int z = this.z(i) + sd[1];
            int j = this.b.index(x, z);
            if (j < 0 || seen.contains(j)) {
               continue;
            }
            if (this.b.at(x, y, z) == Material.DOOR_LOWER) {
               doors.add(j);
               continue;
            }
            boolean ground = this.g.room[j] == 0 && (this.g.ground[j] == PlanBuilder.ARCADE || this.g.ground[j] == PlanBuilder.COURT);
            if (ground && this.open(x, z)) {
               seen.add(j);
               q.add(j);
            }
         }
      }
      return doors;
   }
}
