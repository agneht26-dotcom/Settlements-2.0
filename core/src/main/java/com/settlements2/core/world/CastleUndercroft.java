/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Castle steps E3 and E4 (`docs/CASTLES.md` §0 "E plan"; the user's picks CA-6 and CA-8): the rooms under a wing's
 * ground floor, one storey down (the dungeon's level), reached by a flight under the wing's stair (the same row as its
 * first flight, the same way up: entered level with the ground floor at that flight's top end, the ground floor open over
 * it, a stone balustrade either side where it is deep). Walled, floored and ceiled in dark stone, four high, hanging
 * lanterns. Two kinds:
 * <ul>
 * <li>CRYPT (E3, "a crypt under the chapel"): the chapel stands on the first floor over its wing's stair
 * (CastleRooms.assign), the crypt under its room and round the stair's foot: tombs in rows (stone, two long, candles on
 * them), stone ledges with candles along the walls, the grave goods in a chest at its far end. No crosses.</li>
 * <li>CELLAR (E4, "wine cellars and a beer cellar; vaulted basements under the halls"): under the whole main wing (the
 * throne hall, the great hall above it): stone pillars every five with corbels round their heads (the vault's ribs),
 * by the room overhead in turn the wine cellar (casks two high in double rows), the beer cellar (casks on log cradles)
 * and an open vaulted basement; stores along the walls (chests, sacks of grain).</li>
 * </ul>
 * Worked out once per castle and read per column, so every chunk builds its own share alike.
 */
final class CastleUndercroft {
   /** The height (blocks of room under the ceiling), the dungeon corridors'. */
   static final int HEIGHT = 4;
   static final int CRYPT = 0;
   static final int CELLAR = 1;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   private final CastleShell s;
   private final PolygonCastle c;
   final int kind;
   /** The wing (-1: none) and the stair it is reached under {x, z of the first step, along x 1 / 0}. */
   final int wing;
   private final int[] stair;
   /** The floor block. */
   final int floor;
   /** Its columns of room, the columns walled round them, and the crypt's chest of grave goods {x, z, way}. */
   private final Set<Long> inside = new HashSet<>();
   private final Set<Long> edges = new HashSet<>();
   private int[] chest;
   /** Its bounds {x0, z0, x1, z1}, walls included. */
   private final int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};

   CastleUndercroft(CastleShell s, int kind) {
      this.s = s;
      this.c = s.c;
      this.kind = kind;
      this.floor = this.c.floor - PolygonCastle.STOREY;
      int[] chapel = s.rooms.chapel;
      int wing = kind == CRYPT ? chapel == null ? -1 : chapel[0] : s.rooms.main;
      int[] st = wing < 0 ? null : s.stairs[wing];
      this.wing = st == null ? -1 : wing;
      this.stair = st;
      if (st == null) {
         return;
      }

      // The wing's blocks of room: the crypt's under the chapel's and round the stair (its two rows and a row either
      // side, from three before its foot to its top); the cellar's the whole wing's.
      PolygonCastle.Wing w = this.c.wings.get(this.wing);
      int x0 = Integer.MAX_VALUE;
      int z0 = Integer.MAX_VALUE;
      int x1 = Integer.MIN_VALUE;
      int z1 = Integer.MIN_VALUE;
      for (double[] p : new double[][]{w.a(), w.b(), w.ib(), w.ia()}) {
         x0 = Math.min(x0, (int)Math.floor(p[0]) - 1);
         z0 = Math.min(z0, (int)Math.floor(p[1]) - 1);
         x1 = Math.max(x1, (int)Math.ceil(p[0]) + 1);
         z1 = Math.max(z1, (int)Math.ceil(p[1]) + 1);
      }

      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            if (s.wing(x, z) != this.wing || s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            if (kind == CELLAR || this.byStair(x, z) || s.rooms.sameRoom(this.wing, 1, (int)s.rooms.place(this.wing, x + 0.5, z + 0.5)[2], chapel[1])) {
               this.inside.add(key(x, z));
               // (Its bounds from its room too: where towers stand round it, no wall of its own grows them.)
               this.grow(x, z);
            }
         }
      }

      // Its walls, the blocks round it (not a tower's: the keep's base is the dungeon's guard room; not the crypt's room,
      // where a cellar's wall would meet it at a corner of two wings), and the crypt's chest by the wall farthest from the
      // stair's foot.
      CastleUndercroft crypt = kind == CELLAR ? s.crypt : null;
      int[] foot = this.at(-1, 0);
      double far = -1.0;
      for (long k : this.inside) {
         int x = (int)(k >> 32);
         int z = (int)k;
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               long o = key(x + dx, z + dz);
               if (!this.inside.contains(o) && this.c.towerAt(x + dx + 0.5, z + dz + 0.5) == null && (crypt == null || !crypt.inside.contains(o))) {
                  this.edges.add(o);
                  this.grow(x + dx, z + dz);
               }
            }
         }

         int into = this.into(x, z);
         double d = Fast.hypot(x - foot[0], z - foot[1]);
         if (kind == CRYPT && into >= 0 && !this.byStair(x, z) && d > far) {
            far = d;
            this.chest = new int[]{x, z, into};
         }
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private void grow(int x, int z) {
      this.box[0] = Math.min(this.box[0], x);
      this.box[1] = Math.min(this.box[1], z);
      this.box[2] = Math.max(this.box[2], x);
      this.box[3] = Math.max(this.box[3], z);
   }

   /** Its bounds {x0, z0, x1, z1}, walls included (the workbench's close look). */
   int[] box() {
      return this.box.clone();
   }

   /** Whether a column is its room or its wall. */
   boolean covers(int x, int z) {
      return this.wing >= 0 && (this.inside.contains(key(x, z)) || this.edges.contains(key(x, z)));
   }

   /** Whether the castle has it. */
   boolean any() {
      return this.wing >= 0 && !this.inside.isEmpty();
   }

   /** Whether a column is its room (the walk test looks for one stood on), the flight down not counted. */
   boolean room(int x, int z) {
      if (!this.any() || !this.inside.contains(key(x, z))) {
         return false;
      }

      int[] ar = this.ar(x, z);
      return !(ar[1] == 0 && ar[0] >= 0 && ar[0] < PolygonCastle.STOREY);
   }

   /** A block's place by the stair: {along it from its first step, across it from its first row}. */
   private int[] ar(int x, int z) {
      boolean alongX = this.stair[2] == 1;
      return new int[]{alongX ? x - this.stair[0] : z - this.stair[1], alongX ? z - this.stair[1] : x - this.stair[0]};
   }

   /** The block at a place by the stair. */
   private int[] at(int a, int r) {
      boolean alongX = this.stair[2] == 1;
      return alongX ? new int[]{this.stair[0] + a, this.stair[1] + r} : new int[]{this.stair[0] + r, this.stair[1] + a};
   }

   /** Whether a block lies round the stair (kept clear: the flight down and the way off it). */
   private boolean byStair(int x, int z) {
      int[] ar = this.ar(x, z);
      return ar[0] >= -3 && ar[0] <= PolygonCastle.STOREY && ar[1] >= -1 && ar[1] <= CastleShell.STAIR_ROWS;
   }

   /** The way into the room from a block by its wall (-1: not by its wall). */
   private int into(int x, int z) {
      int way = -1;
      boolean wall = false;
      for (int w = 0; w < 4; w++) {
         boolean in = this.inside.contains(key(x + WAYS[w][0], z + WAYS[w][1]));
         wall |= !in;
         way = in && way < 0 && !this.inside.contains(key(x - WAYS[w][0], z - WAYS[w][1])) ? w : way;
      }

      return wall ? Math.max(way, 0) : -1;
   }

   /**
    * The stair hall round its flight on the ground floor (the 28th list, 0z.9, "the stairs to the basement or crypt etc,
    * should be in a seperate smaller room, not in the middle of other rooms like kitchen"; the user's pick "stair hall,
    * ground floor"): a wall a storey high round the flight, its balustrades and the landing at its head (from two before its
    * foot to two past its head, two rows either side), a door at its head's end in a frame of chiselled stone. Never where
    * a way through is kept (a court door, an opening, the passage, a tower's doorway, the grand stair's hall): left open
    * there. -1 off it, 0 its wall, 1 its door, 2 the door's frame.
    */
   int hall(int x, int z) {
      if (!this.any()) {
         return -1;
      }

      int[] door = this.hallDoor();
      if (door == null) {
         return -1;
      }

      int[] ar = this.ar(x, z);
      int a = ar[0];
      int r = ar[1];
      boolean ring = (a == HALL_FOOT || a == HALL_HEAD) && r >= HALL_LEFT && r <= HALL_RIGHT
         || (r == HALL_LEFT || r == HALL_RIGHT) && a >= HALL_FOOT && a <= HALL_HEAD;
      if (!ring || !this.walls(x, z)) {
         return -1;
      }

      if (door[0] == a && door[1] == r) {
         return 1;
      }

      // (Its frame: the ring's blocks either side of it.)
      boolean end = door[0] == HALL_FOOT || door[0] == HALL_HEAD;
      return end ? door[0] == a && Math.abs(door[1] - r) == 1 ? 2 : 0 : door[1] == r && Math.abs(door[0] - a) == 1 ? 2 : 0;
   }

   /** The stair hall's ends and sides by the stair (along it from its first step, across it from its first row). */
   private static final int HALL_FOOT = -2;
   private static final int HALL_HEAD = PolygonCastle.STOREY + 1;
   private static final int HALL_LEFT = -2;
   private static final int HALL_RIGHT = 3;

   /** Whether the hall's wall may stand on a block: the wing's room, not a tower's, nor a kept way. */
   private boolean walls(int x, int z) {
      return this.s.wing(x, z) == this.wing && this.s.cell(x, z) == 2 && this.c.towerAt(x + 0.5, z + 0.5) == null && !this.s.inHall(x, z)
         && !CastleShell.in(this.s.passage, x, z) && !this.s.rooms.wayThrough(x, z);
   }

   /**
    * The hall's door {along, across}: the ring's block, ends or sides (not a corner), with a wall either side of it and the
    * wing's floor before it, that leads out nearest the wing's middle (into its room, not a corner by the outer walls); at
    * the head's end in line with the flight where that is as near. Null where none fits: then no hall (it would shut the
    * flight off).
    */
   private int[] hallDoor() {
      if (this.hallDoor == null) {
         java.util.List<int[]> tries = new java.util.ArrayList<>();
         for (int r : new int[]{0, 1, -1, 2}) {
            tries.add(new int[]{HALL_HEAD, r});
         }

         // (In a side not by the flight's balustrades, a 2 to 6: they stand inside it.)
         for (int a = HALL_HEAD - 1; a > HALL_FOOT; a--) {
            if (a >= 2 && a < PolygonCastle.STOREY - 1) {
               continue;
            }

            tries.add(new int[]{a, HALL_RIGHT});
            tries.add(new int[]{a, HALL_LEFT});
         }

         for (int r : new int[]{1, 0, 2, -1}) {
            tries.add(new int[]{HALL_FOOT, r});
         }

         PolygonCastle.Wing w = this.c.wings.get(this.wing);
         double[] mid = PolygonCastle.mid(PolygonCastle.mid(w.a(), w.b()), PolygonCastle.mid(w.ia(), w.ib()));
         int[] got = new int[0];
         double near = Double.MAX_VALUE;
         for (int[] t : tries) {
            boolean end = t[0] == HALL_FOOT || t[0] == HALL_HEAD;
            int[] p = this.at(t[0], t[1]);
            int[] one = end ? this.at(t[0], t[1] - 1) : this.at(t[0] - 1, t[1]);
            int[] two = end ? this.at(t[0], t[1] + 1) : this.at(t[0] + 1, t[1]);
            int[] before = end ? this.at(t[0] + (t[0] == HALL_HEAD ? 1 : -1), t[1]) : this.at(t[0], t[1] + (t[1] == HALL_RIGHT ? 1 : -1));
            if (this.walls(p[0], p[1]) && this.walls(one[0], one[1]) && this.walls(two[0], two[1]) && this.s.wing(before[0], before[1]) == this.wing
               && this.s.cell(before[0], before[1]) == 2 && this.c.towerAt(before[0] + 0.5, before[1] + 0.5) == null
               && this.clearBefore(before[0], before[1])) {
               // (A block nearer by more than one wins: the head's end, in line, kept where it is about as near.)
               double d = Fast.hypot(before[0] + 0.5 - mid[0], before[1] + 0.5 - mid[1]);
               if (d < near - 1.0) {
                  near = d;
                  got = t;
               }
            }
         }

         // (Set once, whole: chunks read it from the worldgen threads.)
         this.hallDoor = got;
      }

      return this.hallDoor.length == 0 ? null : this.hallDoor;
   }

   /**
    * Whether the block before a hall door is clear to walk on, as the rooms build it: no wall of theirs, no furniture (a
    * town castle's cellar door opened onto a table, 0z.9 with 0z.8's room walls and furniture).
    */
   private boolean clearBefore(int x, int z) {
      List<ChunkWork.Block> col = new java.util.ArrayList<>();
      this.s.rooms.column(this.wing, x, z, col);
      for (ChunkWork.Block b : col) {
         if (b.y() > this.c.floor && b.y() <= this.c.floor + 2 && b.material() != Material.AIR && b.material() != Material.CARPET) {
            return false;
         }
      }

      return true;
   }

   /** The hall's door, worked out once (an empty array: none fits). */
   private volatile int[] hallDoor;

   /** The stair hall's blocks in a column, on the ground floor. */
   void hallColumn(int x, int z, List<ChunkWork.Block> out) {
      int role = this.hall(x, z);
      if (role < 0) {
         return;
      }

      int y = this.c.floor + 1;
      boolean alongX = this.stair[2] == 1;
      int[] door = this.hallDoor();
      // (The door faces out of the hall: along the stair at its ends, across it in a side.)
      boolean end = door[0] == HALL_FOOT || door[0] == HALL_HEAD;
      boolean plus = end ? door[0] == HALL_HEAD : door[1] == HALL_RIGHT;
      int facing = end == alongX ? plus ? 1 : 3 : plus ? 2 : 0;
      for (int h = 0; h < PolygonCastle.STOREY - 1; h++) {
         if (role == 1 && h < 2) {
            out.add(new ChunkWork.Block(x, y + h, z, h == 0 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, facing));
         } else {
            out.add(new ChunkWork.Block(x, y + h, z, role == 1 && h == 2 || role == 2 && h <= 2 ? Material.MARKER_LANDMARK : Material.WALL));
         }
      }
   }

   /** Its blocks in a column. */
   void column(int x, int z, List<ChunkWork.Block> out) {
      if (this.wing < 0 || x < this.box[0] || x > this.box[2] || z < this.box[1] || z > this.box[3]) {
         return;
      }

      int f = this.floor;
      int top = this.c.floor;
      long k = key(x, z);
      if (!this.inside.contains(k)) {
         // (Its walls, from its floor up to under the ground floor, whole: the dungeon's corridors stop short of them, the
         // jail apart from the stores, the 26th list's 0x.31.)
         if (this.edges.contains(k)) {
            for (int y = f; y < top; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
            }
         }

         return;
      }

      out.add(new ChunkWork.Block(x, f, z, Material.CELLAR_FLOOR));
      for (int y = f + 1; y <= f + HEIGHT; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.AIR));
      }

      for (int y = f + HEIGHT + 1; y < top; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
      }

      int[] ar = this.ar(x, z);
      int a = ar[0];
      int r = ar[1];
      boolean alongX = this.stair[2] == 1;
      if (r == 0 && a >= 0 && a < PolygonCastle.STOREY) {
         // The flight down under the stair's first: a step a block, the top one level with the ground floor, which is
         // open over the rest (the stair's own steps over them, seven and more up).
         int y = f + 1 + a;
         for (int q = y + 1; q < top; q++) {
            out.add(new ChunkWork.Block(x, q, z, Material.AIR));
         }

         if (a < PolygonCastle.STOREY - 1) {
            out.add(new ChunkWork.Block(x, top, z, Material.AIR));
         }

         out.add(new ChunkWork.Block(x, y, z, Material.STAIR, Material.Shape.STAIRS, alongX ? 1 : 2));
         return;
      }

      // (The wing's stair's first flight is two wide, rows 0 and 1: the balustrade past it, row 2.)
      if ((r == -1 || r == 2) && a >= 2 && a < PolygonCastle.STOREY - 1) {
         // (A stone balustrade either side on the ground floor, where the flight is deep under it.)
         out.add(new ChunkWork.Block(x, top + 1, z, Material.PARAPET));
      }

      int along = alongX ? x : z;
      int across = alongX ? z : x;
      if (Math.floorMod(along, 6) == 3 && Math.floorMod(across, 6) == 3) {
         out.add(new ChunkWork.Block(x, f + HEIGHT, z, Material.LANTERN_HANGING));
      }

      if (this.byStair(x, z)) {
         return;
      }

      if (this.kind == CELLAR) {
         this.cellar(x, z, along, across, alongX, out);
      } else {
         this.crypt(x, z, along, across, alongX, out);
      }
   }

   /** The crypt's: the chest of grave goods, ledges with candles along the walls, the tombs. */
   private void crypt(int x, int z, int along, int across, boolean alongX, List<ChunkWork.Block> out) {
      int f = this.floor;
      if (this.chest != null && x == this.chest[0] && z == this.chest[1]) {
         out.add(new ChunkWork.Block(x, f + 1, z, Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_CRYPT << 2 | this.chest[2]));
         return;
      }

      long h = Math.floorMod((long)x * 73428767L ^ (long)z * 912931L, 1000003L);
      if (this.into(x, z) >= 0) {
         // Along the walls: a stone ledge now and then with a candle on it.
         if (Math.floorMod(along + across, 4) == 0) {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.STEP));
            out.add(new ChunkWork.Block(x, f + 2, z, Material.CANDLE, Material.Shape.FULL, 1 + (int)(h % 3)));
         }

         return;
      }

      // The tombs: stone, two long along the stair's way, in rows three apart, clear of the walls; a candle on one end.
      int m = Math.floorMod(along, 4);
      if (Math.floorMod(across, 3) == 0 && (m == 1 || m == 2)) {
         int pa = m == 1 ? 1 : -1;
         if (this.clear(alongX ? x + pa : x, alongX ? z : z + pa)) {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.STEP));
            if (m == 1) {
               out.add(new ChunkWork.Block(x, f + 2, z, Material.CANDLE, Material.Shape.FULL, 1 + (int)(h % 3)));
            }
         }
      }
   }

   /** Whether a block is in the room, off its walls, clear of the stair and the chest (a tomb's or a cask row's other end). */
   private boolean clear(int x, int z) {
      return this.inside.contains(key(x, z)) && this.into(x, z) < 0 && !this.byStair(x, z)
         && (this.chest == null || x != this.chest[0] || z != this.chest[1]);
   }

   /** Whether a block is one of the cellar's pillars: every five each way, off the walls and the stair. */
   private boolean pillar(int x, int z) {
      boolean alongX = this.stair[2] == 1;
      return Math.floorMod(alongX ? x : z, 5) == 0 && Math.floorMod(alongX ? z : x, 5) == 0 && this.clear(x, z);
   }

   /** The cellar's: pillars and their corbels, the casks in double rows between them, stores along the walls. */
   private void cellar(int x, int z, int along, int across, boolean alongX, List<ChunkWork.Block> out) {
      int f = this.floor;
      if (this.pillar(x, z)) {
         for (int y = f + 1; y <= f + HEIGHT; y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL));
         }

         return;
      }

      // (A corbel under the ceiling beside a pillar, its thick side to it: the vault's rib springing from its head.)
      for (int w = 0; w < 4; w++) {
         if (this.pillar(x + WAYS[w][0], z + WAYS[w][1])) {
            out.add(new ChunkWork.Block(x, f + HEIGHT, z, Material.WALL, Material.Shape.STAIRS_TOP, w));
         }
      }

      int into = this.into(x, z);
      if (into >= 0) {
         // Stores along the walls: a chest, sacks of grain in half the places (0x.33).
         int m = Math.floorMod(along + across, 6);
         if (m == 0) {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.CHEST, Material.Shape.FULL, into));
         } else if (m >= 2 && m <= 4) {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.HAY));
         }

         return;
      }

      // The casks: double rows along the stair's way between the pillars' lines, broken at each line across. By the room
      // overhead, in turn: the wine cellar (two high), the beer cellar (on log cradles), an open vaulted basement.
      int room = (int)this.s.rooms.place(this.wing, x + 0.5, z + 0.5)[2] % 3;
      if (this.casks(x, z)) {
         if (room == 1) {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.LOG_STACK, Material.Shape.FULL, alongX ? 1 : 2));
            out.add(new ChunkWork.Block(x, f + 2, z, Material.BARREL));
         } else {
            out.add(new ChunkWork.Block(x, f + 1, z, Material.BARREL));
            out.add(new ChunkWork.Block(x, f + 2, z, Material.BARREL));
         }
      }
   }

   /** A plan of the cellar for mending (P11): R room, s by the stair, w by a wall, c casks, digits the room overhead mod 3. */
   String plan() {
      StringBuilder out = new StringBuilder("stair " + java.util.Arrays.toString(this.stair) + " open only " + this.openOnly() + " inside " + this.inside.size() + "\n");
      int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
      for (long k : this.inside) {
         x0 = Math.min(x0, (int)(k >> 32));
         x1 = Math.max(x1, (int)(k >> 32));
         z0 = Math.min(z0, (int)k);
         z1 = Math.max(z1, (int)k);
      }

      for (int z = z0; z <= z1; z++) {
         for (int x = x0; x <= x1; x++) {
            boolean in = this.inside.contains(key(x, z));
            out.append(!in ? ' ' : this.casks(x, z) ? 'c' : this.byStair(x, z) ? 's' : this.into(x, z) >= 0 ? 'w' : !this.room(x, z) ? '-'
               : (char)('0' + (int)this.s.rooms.place(this.wing, x + 0.5, z + 0.5)[2] % 3));
         }

         out.append("\n");
      }

      return out.toString();
   }

   /** Whether a column holds the cellar's casks (the test counts them). */
   boolean casks(int x, int z) {
      if (this.kind != CELLAR || !this.room(x, z) || this.byStair(x, z) || this.into(x, z) >= 0) {
         return false;
      }

      return this.casksAt(x, z, this.openOnly());
   }

   /** A cask's column: double rows between the pillars' lines; `narrow`, a small cellar's, any room's and a single row. */
   private boolean casksAt(int x, int z, boolean narrow) {
      boolean alongX = this.stair[2] == 1;
      int row = Math.floorMod(alongX ? z : x, 5);
      if (!narrow && (int)this.s.rooms.place(this.wing, x + 0.5, z + 0.5)[2] % 3 == 2 || row != 2 && row != 3 || Math.floorMod(alongX ? x : z, 5) == 0) {
         return false;
      }

      int[] side = alongX ? new int[]{0, row == 2 ? 1 : -1} : new int[]{row == 2 ? 1 : -1, 0};
      return narrow || this.clear(x + side[0], z + side[1]);
   }

   private volatile Boolean openOnly;

   /**
    * Whether the cellar has no place for its double rows of casks (a small castle's narrow cellar, or one wholly under the
    * open basement's rooms): single rows then, under any room (P11: the castle checks found small castles' cellars with
    * no casks).
    */
   private boolean openOnly() {
      Boolean o = this.openOnly;
      if (o == null) {
         o = true;
         for (long k : this.inside) {
            int x = (int)(k >> 32);
            int z = (int)k;
            if (this.kind == CELLAR && this.room(x, z) && !this.byStair(x, z) && this.into(x, z) < 0 && this.casksAt(x, z, false)) {
               o = false;
               break;
            }
         }

         this.openOnly = o;
      }

      return o;
   }
}
