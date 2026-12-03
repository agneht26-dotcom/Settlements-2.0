/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The polygon castle's rooms (`docs/CASTLES.md` step D; the user's picks CA-5 and CA-6, the priority rooms first: "the
 * bathhouse, the treasury, balconies, the privy garden, the throne hall, and the king and queen's chamber"). Each floor of
 * a wing is cut by cross walls about every ROOM blocks along its run into rooms in a row, their doorways three high and two
 * wide in a line down the wing (an enfilade); a deep wing (two roofs) has a wall down its middle too, a doorway at each
 * room's middle. The main wing holds the throne hall (its whole ground floor), the royal floor over it (the bedchamber in
 * the middle, sitting rooms each side), the great hall (its whole second floor) and the long gallery (its third), with
 * balconies onto the court before the royal floor and the great hall; the wings beside it the bathhouse and the treasury
 * on their ground floors, the room nearest the main wing; then the great kitchen, the bakehouse, the servants' hall and
 * stores; guardrooms by the gate passage; upstairs the council chamber, the chapel (no cross), the library, the nursery,
 * guest and servants' chambers. The court is the privy garden: two fountains beside the keep, trees, flowers, benches,
 * lamps. Every door, doorway, opening between wings and stair is kept clear, and a lane down each row of rooms.
 *
 * <p>Built once with its shell and read only afterwards: the world's generator threads lay a castle's chunks side by side.
 */
final class CastleRooms {
   /** The rooms' kinds. */
   static final int GUEST = 0;
   static final int THRONE = 1;
   static final int ROYAL_BED = 2;
   static final int ROYAL_SITTING = 3;
   static final int BATH = 4;
   static final int TREASURY = 5;
   static final int GREAT_HALL = 6;
   static final int COUNCIL = 7;
   static final int CHAPEL = 8;
   static final int LIBRARY = 9;
   static final int GALLERY = 10;
   static final int NURSERY = 11;
   static final int KITCHEN = 12;
   static final int BAKEHOUSE = 13;
   static final int SERVANTS_HALL = 14;
   static final int SERVANTS = 15;
   static final int STORES = 16;
   static final int GUARDROOM = 17;
   /** The king's and the queen's dressing rooms either side of their chamber (S4e, CR-11). */
   static final int DRESSING = 18;
   /** The garrison's room over the entrance (the user's pick 0z.26c, "Barracks room upstairs"): the user's bunks. */
   static final int BARRACKS = 19;
   static final String[] NAMES = {"guest chamber", "throne hall", "royal bedchamber", "solar", "bathhouse", "treasury", "great hall",
      "council chamber", "chapel", "library", "long gallery", "nursery", "great kitchen", "bakehouse", "servants' hall", "servants' chamber", "stores",
      "guardroom", "dressing room", "barracks"};

   /**
    * A slot's length along its wing (about): the rooms are one, two or three slots long by their purpose (the 26th list's
    * 0x.6, "some rooms should be big and some should be small, depending on the room purpose"; see `slots`).
    */
   static final double SLOT = 7.0;
   static final int STOREY = PolygonCastle.STOREY;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** The dyes: the lord's red (banners, the runner), the royal purple, the guests' blue, the servants' brown. */
   static final int RED = 14;
   static final int PURPLE = 10;
   static final int BLUE = 11;
   static final int BROWN = 12;

   /** A nursery's carpet colour, any but the lord's (whose runners and flags the world recolours, `CastleTemplate.lord`). */
   private static int nursery(long h, int lord) {
      int c = (int)Math.floorMod(h, 16L);
      return c == lord ? (c + 1) % 16 : c;
   }

   private final CastleShell s;
   private final PolygonCastle c;
   private final int n;
   /**
    * Per wing: the world axis way nearest its run (its rooms' cross walls square to the world across it: the user's word of
    * 2026-10-20 ~19:50, "make all the major rooms generate in straight angles", R1), the run's share along that axis
    * (cos of its slant); its outer side's length along that axis; its unit along the run {x, z}, its unit in toward the
    * court, the axis ways out and in.
    */
   private final int[] ahead;
   private final double[] dot;
   private final double[] length;
   private final double[][] along;
   private final double[][] inward;
   private final int[] outWay;
   private final int[] inWay;
   /** Per wing: a line one block thick on the grid, measured along the wing's run or depth (1 square, to 1.41 slanted). */
   private final double[] band;
   /** Per wing: its court door's place along its run. */
   private final double[] doorT;
   /** Per wing: its rooms' cut points along its run (ascending); per wing and floor its rooms' kinds (one: the whole floor). */
   private final List<double[]> cuts = new ArrayList<>();
   private final List<List<int[]>> kinds = new ArrayList<>();
   /** Per wing and floor, each slot's room: the first slot of the room it is part of (a whole floor's: one, 0). */
   private final List<List<int[]>> roomOf = new ArrayList<>();
   /** The wings' depth (a solid castle's: its radius). */
   private final double depth;
   /** The blocks kept clear (no wall, no furniture): round doors, doorways, openings, stairs and the gate passage. */
   private final Set<Long> clear = new HashSet<>();
   /**
    * Those kept clear on the ground floor only: round the wings' stair places, where the flights down to the cellars and the
    * crypt start (the wings' flights up are gone, F7g: their room two floors up kept the margin and lost its bed, R2).
    */
   private final Set<Long> clearLow = new HashSet<>();
   /** Those kept clear on one floor only, by block and floor (`key(x, z, k)`): round the towers' doorways on that floor (R2). */
   private final Set<Long> clearAt = new HashSet<>();
   /**
    * The blocks a room's wall leaves out, by block and floor (`key(x, z, k)`; the 30th list's 1b.11, "theres missing walls
    * inbetween some rooms"): a stair's rows and landings, the gate passage, and the block in from each court door, opening
    * between wings, front door, gallery door and tower doorway. The clear zones round them keep furniture off only: a wall
    * through one stands (they had opened it five wide, a door in it too).
    */
   private final Set<Long> wallGaps = new HashSet<>();
   /** The cuts given no doorway on a floor, by `slotKey(i, k, c)`: their walls keep every clear zone's gap (no room shut off). */
   private final Set<Long> doorless = new HashSet<>();
   /** The ground floor's ways through themselves: court doors, openings between wings, the front door, the passage, towers' doorways (0z.9). */
   private final Set<Long> waysLow = new HashSet<>();
   /** Furniture of more than one block (the beds, the throne), by its column and floor. */
   private final Map<Long, List<ChunkWork.Block>> pieces = new HashMap<>();
   /**
    * The hidden attic rooms (PN-6 and PN-10, see `attics`): each {its wing, the top floor under it, its ladder's x, z, its
    * chests}; and their blocks by column (`key(x, z, 0)`): {the wing, the role (0 open, 1 the end wall, 2 a chest, 4 the
    * ladder's hole), a facing, the open height over the attic's floor}.
    */
   final List<int[]> attics = new ArrayList<>();
   /**
    * The squeezed rooms at a wing's ends shut (PN-6, picks "prebuilt"/"PN-6 spaces", "Odd end rooms"), by `slotKey`: 1 filled
    * solid (under SHUT_HIDDEN standing blocks), 2 a hidden loot room (no doorway, a ladder up from the room below, cobwebs, a
    * chest).
    */
   private final Map<Long, Integer> shut = new HashMap<>();
   /** The hidden end rooms: {wing, floor, slot, the ladder's x, z}. */
   final List<int[]> hidden = new ArrayList<>();
   /** The floor blocks left out over a hidden end room's ladder, by `key(x, z, k)` (the floor k's). */
   private final Set<Long> shutHoles = new HashSet<>();
   /** A squeezed end room: at most this many standing blocks, under half its neighbour's; under SHUT_HIDDEN filled solid. */
   static final int SHUT_MOST = 40;
   static final int SHUT_HIDDEN = 12;
   private final Map<Long, int[]> attic = new HashMap<>();
   /**
    * The main wing (the throne hall's); the doors onto the court's galleries and the walkways round the outside walls
    * (0x.4: every room on either side, every floor over the ground floor, but the treasury) {x, z of the wall block, way
    * out, floor, wing, room}; the garden's fountains.
    */
   final int main;
   /**
    * The throne hall's slot in the main wing, two floors high (S4d; `CastleShell.throne`), or -1; its middle along the run
    * (the court door's), half its width from wall to wall, its pillars' rows' distance either side of its middle, its dais's
    * height; the throne's block {x, z, its depth in from the outer side}, the dais's top row.
    */
   private int hallSlot = -1;
   /**
    * Whether the throne hall is the great hall too (P11, the user's pick "solid great hall": "Share the ground floor"): a
    * solid castle's whose main wing is too low for the two-floor hall (the market towns' and towns'), its high table before
    * the dais and long tables down the hall; its second floor (a ring round the middle tower) the long gallery.
    */
   private boolean sharedHall;

   /** The throne hall's form, for the export's notes: "two" floors high, "shared" with the great hall, or a "whole" floor. */
   String hallMode() {
      if (this.sharedHall) {
         double reach = this.length[this.main] * 0.4;
         double tw = this.tableWidth();
         return String.format("shared (tables %d wide, %d pairs, reach %.1f)", (int)tw, pairs(tw, reach), reach);
      }

      return this.hallSlot >= 0 ? "two" : "whole";
   }
   /**
    * The major rooms' boxes (R2, the user's word of 2026-10-20 ~19:50, "make all the major rooms generate in straight
    * angles, they get priority, especially throne room, place them first then all the other rooms", and their answers,
    * `docs/picks/castles-v2.json` "straight-rooms"), by wing, floor and slot (`slotKey`).
    */
   private final Map<Long, Box> boxes = new HashMap<>();
   private double hallMid;
   private double hallHalf;
   private double pillars;
   private int daisUp;
   private int[] seat;
   /**
    * The king's and queen's chambers (S4e2), by wing, floor and first slot (`slotKey`): {the bed's long wall (0 its first
    * column's side, 1 its last's), its first row, the room's first and last columns, its rows, its box's first row q0}.
    */
   private final Map<Long, int[]> royal = new HashMap<>();
   /** The solars' cats (S4e4): {x, z, floor k, the standing y}. */
   private final List<int[]> cats = new ArrayList<>();
   /**
    * The treasuries laid out as a passage with vaults (S4f), by wing, floor and first slot (`slotKey`): the vaults {their
    * number, side (0 left), first row, last row, wall column, first column, last column, door row}.
    */
   private final Map<Long, List<int[]>> vaulted = new HashMap<>();
   /** The bathhouses laid out round a pool (S4g), by wing, floor and first slot (`slotKey`). */
   private final Set<Long> bathed = new HashSet<>();
   /** The blocks under a bathhouse's vault (its pool and the ring round it), by `key(x, z, k)`: no ceiling lanterns there. */
   private final Set<Long> vaulting = new HashSet<>();
   /** The vaults' frames and stands (S4f2). */
   private final List<ChunkWork.Thing> treasures = new ArrayList<>();
   final List<int[]> balconies = new ArrayList<>();
   final List<int[]> fountains = new ArrayList<>();
   /**
    * The doorways between rooms (S4b), by block and floor (`key(x, z, k)`): {role, facing}: 0 a door (its facing, the iron
    * flag on a treasury's), 1 its frame, 2 an archway's middle, 3 an archway's side (its haunch's high side the facing), 4
    * a spare doorway's block walled up; and the buttons beside an iron door, by block and floor: the way each faces.
    */
   private final Map<Long, int[]> openings = new HashMap<>();
   private final Map<Long, Integer> buttons = new HashMap<>();
   /**
    * The rooms' name boards (S4d3, the user's pick CR-65: "the room's name board over the important doors"): a wall sign
    * over each doorway or archway into a major room, the council chamber or the library, on the side one comes from, and
    * over a court door into one, outside.
    */
   final List<ChunkWork.Board> boards = new ArrayList<>();
   /**
    * The rooms the front door opens into (the user's 28th list, 0z.6, "the empty space once u enter that leads to other
    * rooms should not contain chests and barrels, u should decorate that area with paintings or other means"): a solid
    * castle's guardrooms on the front wing's ground floor, open to one another under arcades, by `slotKey`; dressed as an
    * entrance room (`entrance`, `entryPaintings`). Its name board only in the one the door opens into (`entryDoor`).
    */
   final Set<Long> entries = new HashSet<>();
   private final Set<Long> entryDoor = new HashSet<>();

   /** The chapel {wing, room} (on the first floor, over its wing's stair: the crypt under it, step E3), or null. */
   int[] chapel;
   /** The privy garden's trees (their trunks' blocks), chosen once: wherever one fits, nine blocks apart. */
   private final java.util.Set<Long> trees = new java.util.HashSet<>();

   /**
    * A major room's box (R2): wing, floor, its slots first to last, its rows across the wing square to the world q0 to q1
    * (`place()[5]`; every column of its slots inner there), an arcade across its slots a row beyond each end; past them the
    * bays out to the slanting walls, part of the room with those walls' windows (R5, the user's answer of 2026-10-20 ~20:55,
    * "open both sides": no sealed rooms beside the major rooms).
    */
   private record Box(int wing, int floor, int first, int last, int q0, int q1) {
   }

   CastleRooms(CastleShell s) {
      this.s = s;
      this.c = s.c;
      s.laying = this;
      this.n = this.c.wings.size();
      this.ahead = new int[this.n];
      this.dot = new double[this.n];
      this.length = new double[this.n];
      this.along = new double[this.n][];
      this.inward = new double[this.n][];
      this.outWay = new int[this.n];
      this.inWay = new int[this.n];
      this.band = new double[this.n];
      this.doorT = new double[this.n];
      this.depth = this.c.solid ? this.c.radius : this.c.depth;
      int main = -1;
      for (int i = 0; i < this.n; i++) {
         PolygonCastle.Wing w = this.c.wings.get(i);
         double dx = w.b()[0] - w.a()[0];
         double dz = w.b()[1] - w.a()[1];
         double len = Fast.hypot(dx, dz);
         this.ahead[i] = squareWay(dx, dz);
         this.dot[i] = (WAYS[this.ahead[i]][0] * dx + WAYS[this.ahead[i]][1] * dz) / len;
         this.length[i] = len * this.dot[i];
         this.along[i] = new double[]{dx / len, dz / len};
         double nx = -dz / len;
         double nz = dx / len;
         if ((this.c.cx - w.a()[0]) * nx + (this.c.cz - w.a()[1]) * nz < 0.0) {
            nx = -nx;
            nz = -nz;
         }

         this.inward[i] = new double[]{nx, nz};
         this.inWay[i] = nearest(nx, nz);
         this.outWay[i] = (this.inWay[i] + 2) % 4;
         this.band[i] = Math.abs(dx / len) + Math.abs(dz / len);
         main = main < 0 && w.role() == PolygonCastle.MAIN ? i : main;
         if (s.throne != null && i == (int)s.throne[0]) {
            this.cuts.add(this.hallCuts(this.length[i], s.throne[1], s.throne[2]));
         } else {
            int rooms = Math.max(1, (int)Math.round(this.length[i] / SLOT));
            double[] cut = new double[rooms - 1];
            for (int r = 1; r < rooms; r++) {
               cut[r - 1] = this.length[i] * r / rooms;
            }

            this.cuts.add(cut);
         }

         int[] d = s.courtDoor[i];
         this.doorT[i] = d == null ? Double.NaN : this.place(i, d[0] + 0.5, d[1] + 0.5)[0];
      }

      this.main = main < 0 ? 0 : main;
      // (The rooms and the major rooms' boxes first, R2: the doors keep out of the wedges.)
      this.assign();
      this.keepAsked();
      this.boxes();
      this.shutRooms();
      this.galleryDoors();
      this.keepClear();
      this.entries();
      this.barracks();
      // (No door from the treasury onto a gallery: 0x.26; none from a shut end room, PN-6.)
      this.balconies.removeIf(b -> b[3] < this.storeys(b[4]) && (this.kind(b[4], b[3], b[5]) == TREASURY || this.shut(b[4], b[3], b[5]) > 0));
      for (int[] b : this.balconies) {
         this.gapRound(b[0], b[1], b[3]);
      }

      this.openings();
      this.courtBoards();
      this.attics();
      this.hiddenLadders();
      this.pieces();
      this.fountains();
      this.plantTrees();
   }

   /** The axis way nearest a direction. */
   private static int nearest(double x, double z) {
      int best = 0;
      double most = -Double.MAX_VALUE;
      for (int w = 0; w < 4; w++) {
         double dot = WAYS[w][0] * x + WAYS[w][1] * z;
         if (dot > most) {
            most = dot;
            best = w;
         }
      }

      return best;
   }

   /** The world axis way nearest a run (x before z where they tie): the way its rooms are cut square to the world (R1). */
   static int squareWay(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? (dx > 0.0 ? 1 : 3) : (dz > 0.0 ? 2 : 0);
   }

   /** The world axis way across wing i square to its cuts, in toward the court (R1). */
   private int across(int i) {
      int a = (this.ahead[i] + 1) % 4;
      return WAYS[a][0] * this.inward[i][0] + WAYS[a][1] * this.inward[i][1] > 0.0 ? a : (a + 2) % 4;
   }

   /** A place's distance along wing i's own run (slanting with it): the walls' windows keep this rhythm, the shell's. */
   private double runT(int i, double x, double z) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      return (x - w.a()[0]) * this.along[i][0] + (z - w.a()[1]) * this.along[i][1];
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** The name boards over the court doors into important rooms (S4d3): outside, over the door's frame, facing the court. */
   private void courtBoards() {
      for (int i = 0; i < this.n; i++) {
         int[] d = this.s.courtDoor[i];
         if (d == null) {
            continue;
         }

         int kind = this.kind(i, 0, (int)this.place(i, d[0] - WAYS[d[2]][0] + 0.5, d[1] - WAYS[d[2]][1] + 0.5)[2]);
         if (named(kind)) {
            this.boards.add(new ChunkWork.Board(d[0] + WAYS[d[2]][0], this.c.floor + 4, d[1] + WAYS[d[2]][1], d[2], false, boardLines(kind)));
         }
      }
   }

   /** Whether a kind's doors carry its name board (S4d3): the major rooms, the council chamber, the library. */
   static boolean named(int kind) {
      return major(kind) || kind == COUNCIL || kind == LIBRARY;
   }

   /** The walls a room's own name board hangs on (`roomBoards`). */
   private static final Set<Material> BOARDED = Set.of(Material.WALL, Material.WALL_DARK, Material.WALL_MOSSY, Material.HOUSE_POST,
      Material.HOUSE_UPPER, Material.HOUSE_UPPER_BIRCH, Material.PLASTER, Material.HOUSE_UPPER_RICH, Material.HOUSE_WALL, Material.HOUSE_WALL_RICH, Material.HOUSE_WALL_POOR);

   /**
    * A name board inside every room (the user's 28th list, 0z.7, "put a sign board in each room with its name so i can
    * judge better"): a wall sign two blocks over its floor on a bare wall (no window, banner or picture there, nothing
    * standing in front at that height), over a doorway into the room where one has such a wall over it, else nearest the
    * room's middle. Read from the castle's blocks and things once all are made (`CastleShell.boards`).
    */
   List<ChunkWork.Board> roomBoards(List<ChunkWork.Block> all, List<ChunkWork.Thing> things) {
      Map<Long, Material> at = new HashMap<>();
      for (ChunkWork.Block b : all) {
         at.put(this.key3(b.x(), b.y(), b.z()), b.material());
      }

      Set<Long> pictured = new HashSet<>();
      for (ChunkWork.Thing t : things) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               for (int dy = -2; dy <= 2; dy++) {
                  pictured.add(this.key3(t.x() + dx, t.y() + dy, t.z() + dz));
               }
            }
         }
      }

      // (Each room's blocks, by wing, floor and first slot, in the order met.)
      Map<Long, List<int[]>> cells = new java.util.LinkedHashMap<>();
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            int i = this.s.wing(x, z);
            if (i < 0) {
               continue;
            }

            double[] p = this.place(i, x + 0.5, z + 0.5);
            for (int k = 0; k < this.storeys(i); k++) {
               int r = this.roomOf.get(i).get(k)[Math.min((int)p[2], this.roomOf.get(i).get(k).length - 1)];
               if (this.inRoom(i, k, r, x, z, false)) {
                  cells.computeIfAbsent(slotKey(i, k, r), q -> new ArrayList<>()).add(new int[]{x, z, i, k, r});
               }
            }
         }
      }

      // (The rooms named already by a board over one of their doors, inside: no second board, 1b.13.)
      Set<Long> named = new HashSet<>();
      for (ChunkWork.Board b : this.boards) {
         int i = this.s.wing(b.x(), b.z());
         int k = Math.floorDiv(b.y() - this.c.floor - 1, STOREY);
         if (i >= 0 && k >= 0 && k < this.storeys(i)) {
            int[] of = this.roomOf.get(i).get(k);
            named.add(slotKey(i, k, of[Math.min((int)this.place(i, b.x() + 0.5, b.z() + 0.5)[2], of.length - 1)]));
         }
      }

      List<ChunkWork.Board> got = new ArrayList<>();
      for (List<int[]> room : cells.values()) {
         int i = room.get(0)[2];
         int k = room.get(0)[3];
         int r = room.get(0)[4];
         int kind = this.kind(i, k, r);
         if (kind < 0 || kind >= NAMES.length || this.shut(i, k, r) > 0 || k == 1 && kind == THRONE || named.contains(slotKey(i, k, r))
            || this.entries.contains(slotKey(i, k, r)) && !this.entryDoor.contains(slotKey(i, k, r))) {
            continue;
         }

         double mx = 0.0;
         double mz = 0.0;
         for (int[] q : room) {
            mx += q[0];
            mz += q[1];
         }

         mx /= room.size();
         mz /= room.size();
         int y0 = this.c.floor + k * STOREY + 1;
         int by = y0 + 2;
         int[] best = null;
         double score = Double.MAX_VALUE;
         for (int[] q : room) {
            if (at.containsKey(this.key3(q[0], by, q[1])) && at.get(this.key3(q[0], by, q[1])) != Material.AIR || pictured.contains(this.key3(q[0], by, q[1]))
               || at.get(this.key3(q[0], by + 1, q[1])) == Material.WALL_BANNER || at.get(this.key3(q[0], by - 1, q[1])) == Material.WALL_BANNER) {
               continue;
            }

            for (int w = 0; w < 4; w++) {
               int wx = q[0] + WAYS[w][0];
               int wz = q[1] + WAYS[w][1];
               if (!BOARDED.contains(at.getOrDefault(this.key3(wx, by, wz), Material.AIR))) {
                  continue;
               }

               // (Over a doorway into the room: a door, or the way open two blocks high, under the wall.)
               Material lo = at.getOrDefault(this.key3(wx, y0, wz), Material.AIR);
               Material hi = at.getOrDefault(this.key3(wx, y0 + 1, wz), Material.AIR);
               boolean doorway = lo == Material.DOOR_LOWER || lo == Material.AIR && hi == Material.AIR && this.s.wing(wx, wz) >= 0;
               double d = (doorway ? 0.0 : 1000.0) + Fast.hypot(q[0] - mx, q[1] - mz);
               if (d < score) {
                  score = d;
                  best = new int[]{q[0], q[1], (w + 2) % 4};
               }
            }
         }

         if (best != null) {
            got.add(new ChunkWork.Board(best[0], by, best[1], best[2], false, this.entries.contains(slotKey(i, k, r)) ? List.of("Entrance Hall") : boardLines(kind)));
         }
      }

      return got;
   }

   /** A block's key within the castle's height (`roomBoards`). */
   private long key3(int x, int y, int z) {
      return ((long)(x & 0xFFFFFFF) << 36) | ((long)(z & 0xFFFFFFF) << 8) | (y - this.c.floor + 64 & 0xFF);
   }

   /** A kind's name on its board, each word capitalised, on two lines where it is long. */
   static List<String> boardLines(int kind) {
      String[] words = NAMES[kind].split(" ");
      StringBuilder all = new StringBuilder();
      for (String w : words) {
         all.append(all.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
      }

      String name = all.toString();
      int cut = name.indexOf(' ');
      return name.length() > 14 && cut > 0 ? List.of(name.substring(0, cut), name.substring(cut + 1)) : List.of(name);
   }

   private static long slotKey(int i, int k, int r) {
      return ((long)i << 32) | ((long)k << 16) | r;
   }

   /**
    * Whether a kind is a major room, laid first as a box square to the world (R2; the user's answer, "big + priority rooms":
    * their big picks and CA-5's priority rooms).
    */
   static boolean major(int kind) {
      return switch (kind) {
         case THRONE, GREAT_HALL, GALLERY, TREASURY, ROYAL_BED, BATH, KITCHEN, CHAPEL -> true;
         default -> false;
      };
   }

   /**
    * The major rooms' boxes (R2): each major room (not a whole floor's) cut to the rows across its wing, square to the world,
    * where every column of its slots is inner; none in a solid castle, none whose slots hold a stair or the entrance hall on
    * the ground floor, none with under five rows. The towers' doorways are worked out again after (none into a wedge).
    */
   private void boxes() {
      double[] reach = this.c.reach();
      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            if (this.whole(i, k)) {
               continue;
            }

            int[] of = this.roomOf.get(i).get(k);
            for (int r = 0; r < of.length; r++) {
               // (A solid castle's two-floor throne hall none: its wedge of a wing leaves a box only a few rows, and the
               // dais and nave count their rows from the outer wall without one.)
               if (of[r] != r || !major(this.kind(i, k, r)) || this.c.solid && this.kind(i, k, r) == THRONE) {
                  continue;
               }

               int last = r;
               while (last + 1 < of.length && of[last + 1] == r) {
                  last++;
               }

               this.box(i, k, r, last, reach);
            }
         }
      }

      this.s.forgetDoorways();
   }

   /** Wing i's floor k's major room in slots first to last: its box (see `boxes`). */
   private void box(int i, int k, int first, int last, double[] reach) {
      double[] cut = this.cuts.get(i);
      // (Its columns past its first cross wall, up to the next room's.)
      double s0 = first == 0 ? Double.NEGATIVE_INFINITY : cut[first - 1] + 1.0;
      double s1 = last == cut.length ? Double.POSITIVE_INFINITY : cut[last];
      Map<Integer, int[]> cols = new HashMap<>();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)) {
               continue;
            }

            double[] p = this.place(i, x + 0.5, z + 0.5);
            if (p[2] < first || p[2] > last) {
               continue;
            }

            if (k == 0 && this.s.inHall(x, z)) {
               return;
            }

            if (p[0] >= s0 && p[0] < s1) {
               int q = (int)p[5];
               cols.merge((int)Math.floor(p[0]), new int[]{q, q}, (a, b) -> new int[]{Math.min(a[0], b[0]), Math.max(a[1], b[1])});
            }
         }
      }

      int q0 = Integer.MIN_VALUE;
      int q1 = Integer.MAX_VALUE;
      for (int[] v : cols.values()) {
         q0 = Math.max(q0, v[0]);
         q1 = Math.min(q1, v[1]);
      }

      // (A stair in its slots, the flight down to the cellars or the crypt, inside its rows, clear of its arcades.)
      if (cols.isEmpty() || q1 - q0 < BOX_ROWS - 1 || this.rowsFit(i, k, first, last) < 0) {
         return;
      }

      Box b = new Box(i, k, first, last, q0, q1);
      for (int e = first; e <= last; e++) {
         this.boxes.put(slotKey(i, k, e), b);
      }
   }

   /**
    * Per wing and floor, each column along the run (by its place along it): {its slot, its least and most rows across, 1 where
    * the entrance hall stands in it on the ground floor, the least and most rows of a stair in it there} (R2).
    */
   private final Map<Long, Map<Double, int[]>> columns = new HashMap<>();

   private Map<Double, int[]> columns(int i, int k) {
      return this.columns.computeIfAbsent(((long)i << 16) | k, key -> {
         Map<Double, int[]> got = new HashMap<>();
         double[] reach = this.c.reach();
         for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
            for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
               if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)) {
                  continue;
               }

               double[] p = this.place(i, x + 0.5, z + 0.5);
               int q = (int)p[5];
               int hall = k == 0 && this.s.inHall(x, z) ? 1 : 0;
               boolean stair = k == 0 && this.s.onStair(i, x, z);
               got.merge(p[0], new int[]{(int)p[2], q, q, hall, stair ? q : Integer.MAX_VALUE, stair ? q : Integer.MIN_VALUE},
                  (a, b) -> new int[]{a[0], Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3]), Math.min(a[4], b[4]), Math.max(a[5], b[5])});
            }
         }

         return got;
      });
   }

   /**
    * The rows across wing i's floor k, square to the world, common to every column of slots first to last past its first cross
    * wall; -1 where the entrance hall stands in them on the ground floor, or a stair outside those rows (in a wedge).
    */
   private int rowsFit(int i, int k, int first, int last) {
      double[] cut = this.cuts.get(i);
      double s0 = first == 0 ? Double.NEGATIVE_INFINITY : cut[first - 1] + 1.0;
      int lo = Integer.MIN_VALUE;
      int hi = Integer.MAX_VALUE;
      int stairLo = Integer.MAX_VALUE;
      int stairHi = Integer.MIN_VALUE;
      for (Map.Entry<Double, int[]> e : this.columns(i, k).entrySet()) {
         int[] v = e.getValue();
         if (v[0] < first || v[0] > last) {
            continue;
         }

         if (v[3] > 0) {
            return -1;
         }

         stairLo = Math.min(stairLo, v[4]);
         stairHi = Math.max(stairHi, v[5]);
         if (e.getKey() >= s0) {
            lo = Math.max(lo, v[1]);
            hi = Math.min(hi, v[2]);
         }
      }

      if (stairLo <= stairHi && (stairLo < lo || stairHi > hi)) {
         return -1;
      }

      return lo == Integer.MIN_VALUE ? 0 : Math.max(0, hi - lo + 1);
   }

   /** The fewest rows across a box takes (`box`). */
   static final int BOX_ROWS = 5;

   /** Roughly how many floor blocks wing i's floor k has in slots first to last: each column's rows across, summed. */
   private int floorOf(int i, int k, int first, int last) {
      int got = 0;
      for (int[] v : this.columns(i, k).values()) {
         if (v[0] >= first && v[0] <= last) {
            got += v[2] - v[1] + 1;
         }
      }

      return got;
   }

   /** The major rooms and their boxes, a line each, and the main wing's rooms floor by floor (the workbench's notes, R2). */
   List<String> boxNotes() {
      List<String> got = new ArrayList<>();
      for (int k = 0; k < this.storeys(this.main); k++) {
         StringBuilder sb = new StringBuilder("main wing floor " + k + ":");
         int[] of = this.roomOf.get(this.main).get(k);
         for (int r = 0; r < of.length; r++) {
            if (of[r] == r) {
               sb.append(" ").append(r).append(" ").append(NAMES[this.kind(this.main, k, r)]).append(";");
            }
         }

         got.add(sb.toString());
      }

      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            int[] of = this.roomOf.get(i).get(k);
            for (int r = 0; r < of.length && !this.whole(i, k); r++) {
               if (of[r] != r || !major(this.kind(i, k, r))) {
                  continue;
               }

               int last = r;
               while (last + 1 < of.length && of[last + 1] == r) {
                  last++;
               }

               Box b = this.boxes.get(slotKey(i, k, r));
               String line = "wing " + i + " floor " + k + " " + NAMES[this.kind(i, k, r)] + ", slots " + r + "-" + last + " of " + of.length + ": "
                  + (b == null ? "no box (" + this.rowsFit(i, k, r, last) + " rows fit)" : "box " + (b.q1() - b.q0() + 1) + " rows");
               // (A short one: each column's rows {along, least, most}, to see what cuts it short.)
               if (b == null || b.q1() - b.q0() < 12) {
                  java.util.TreeMap<Double, int[]> cols = new java.util.TreeMap<>(this.columns(i, k));
                  StringBuilder sb = new StringBuilder();
                  for (Map.Entry<Double, int[]> e : cols.entrySet()) {
                     if (e.getValue()[0] >= r && e.getValue()[0] <= last) {
                        sb.append(" ").append(Math.round(e.getKey())).append(":").append(e.getValue()[1]).append("..").append(e.getValue()[2]);
                     }
                  }

                  line += ";" + sb;
               }

               got.add(line);
            }
         }
      }

      return got;
   }

   /**
    * A place's part in a major room's box on floor k (R2, R5): -1 in none (not in a box's slots), 0 the room's rectangle, 1
    * its end lines (arcades into the bays), 2 a bay beyond (part of the room, out to the slanting walls and their windows).
    */
   int boxPart(int i, int k, double[] p) {
      Box b = this.boxes.get(slotKey(i, k, (int)p[2]));
      if (b == null) {
         return -1;
      }

      int q = (int)p[5];
      return q >= b.q0() && q <= b.q1() ? 0 : q == b.q0() - 1 || q == b.q1() + 1 ? 1 : 2;
   }

   /**
    * Where an arcade's column falls on a box's end line: 0 a pillar (every fourth block from the room's middle, the throne
    * hall's from its throne; on the court side an arch in the middle, before the court door), 1 or 3 an arch's haunch beside
    * one (the pillar before or after it along the run), 2 an arch's crown; -1 not on an end line.
    */
   private int arcade(int i, int k, double[] p) {
      Box b = this.boxes.get(slotKey(i, k, (int)p[2]));
      if (b == null || this.boxPart(i, k, p) != 1) {
         return -1;
      }

      double centre = this.throneAt(i, k, p) ? this.hallMid : this.middle(i, k, p);
      return Math.floorMod((int)Math.floor(p[0] - centre + 0.5) + ((int)p[5] > b.q1() ? 2 : 0), 4);
   }

   private static long key(int x, int z, int k) {
      return ((long)(x & 0xFFFFFFF) << 36) | ((long)(z & 0xFFFFFFF) << 8) | (k & 0xFF);
   }

   private static long hash(int x, int z, int k) {
      return Math.floorMod((long)x * 73428767L ^ (long)z * 912931L ^ (long)k * 19349663L, 1000003L);
   }

   private int storeys(int i) {
      return this.c.wings.get(i).storeys();
   }

   /**
    * The main wing's cut points with the throne hall one room from t0 to t1 (S4d), the run either side of it cut into slots
    * of about SLOT; the hall's slot, middle, width, pillars and dais noted.
    */
   private double[] hallCuts(double len, double t0, double t1) {
      List<Double> got = new ArrayList<>();
      int left = t0 < SLOT / 2.0 ? 0 : Math.max(1, (int)Math.round(t0 / SLOT));
      for (int r = 1; r <= left; r++) {
         got.add(t0 * r / left);
      }

      got.add(t1);
      int right = Math.max(1, (int)Math.round((len - t1) / SLOT));
      for (int r = 1; r < right; r++) {
         got.add(t1 + (len - t1) * r / right);
      }

      this.hallSlot = left;
      this.hallMid = this.s.throne[3];
      this.hallHalf = this.s.throne[4];
      // (The aisles three clear between the pillars and the side walls; the dais three to five high, the user's pick.)
      this.pillars = this.hallHalf - 4.5;
      this.daisUp = this.c.capital ? 5 : 4;
      double[] cut = new double[got.size()];
      for (int e = 0; e < cut.length; e++) {
         cut[e] = got.get(e);
      }

      return cut;
   }

   /** Whether a place of wing i on floor k is in the throne hall (two floors high: the ground floor and the first). */
   private boolean throneAt(int i, int k, double[] p) {
      return this.hallSlot >= 0 && i == this.main && k <= 1 && (int)p[2] == this.hallSlot;
   }

   /** The throne hall's part at a place: 0 its nave, 1 a row of pillars, 2 an aisle (or a side wall). */
   private int hallPart(int i, double[] p) {
      double a = Math.abs(p[0] - this.hallMid);
      return a < this.pillars - 0.5 ? 0 : a < this.pillars + 0.5 ? 1 : 2;
   }

   /** Whether floor k's floor is left out at a block of wing i: over the throne hall's nave (two floors high, S4d). */
   boolean overNave(int i, int x, int z, int k) {
      if (k != 1 || this.hallSlot < 0 || i != this.main) {
         return false;
      }

      double[] p = this.place(i, x + 0.5, z + 0.5);
      return this.throneAt(i, 0, p) && this.hallPart(i, p) == 0;
   }

   /** Whether a ceiling lantern of floor k - 1's ceiling would hang in a bathhouse's vault (S4g; its own hang from its ribs). */
   boolean underVault(int x, int z, int k) {
      return this.vaulting.contains(key(x, z, k - 1));
   }

   /** The blocks round every door, doorway, opening and stair (two blocks out), the gate passage, kept clear. */
   private void keepClear() {
      List<int[]> spots = new ArrayList<>();
      for (int[] d : this.s.courtDoor) {
         if (d != null) {
            spots.add(new int[]{d[0], d[1]});
         }
      }

      for (List<int[]> os : this.s.openings) {
         spots.addAll(os);
      }


      // (A solid castle's front door, in its front wall's middle: DoorBlockTest found barrels behind it.)
      if (this.c.solid) {
         for (int x = this.s.frontMid[0] - 3; x <= this.s.frontMid[0] + 3; x++) {
            for (int z = this.s.frontMid[1] - 3; z <= this.s.frontMid[1] + 3; z++) {
               if (this.s.doorAt(x, z) >= 0) {
                  spots.add(new int[]{x, z});
               }
            }
         }
      }

      // (Every tower's doorways worked out here, in the constructor: read only from then on; each kept clear on its floor.)
      for (PolygonCastle.Tower t : this.c.towers) {
         for (int[] d : this.s.doorways(t)) {
            int f = Math.floorDiv(d[2] - this.c.floor, STOREY);
            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -2; dz <= 2; dz++) {
                  this.clearAt.add(key(d[0] + dx, d[1] + dz, f));
               }
            }

            if (f == 0) {
               this.waysLow.add(key(d[0], d[1]));
            }
         }
      }

      List<int[]> low = new ArrayList<>();
      for (int[] st : this.s.stairs) {
         if (st == null) {
            continue;
         }

         for (int a = -1; a <= STOREY; a++) {
            for (int r = 0; r < CastleShell.STAIR_ROWS; r++) {
               low.add(st[2] == 1 ? new int[]{st[0] + a, st[1] + r} : new int[]{st[0] + r, st[1] + a});
            }
         }
      }

      for (int[] p : low) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               this.clearLow.add(key(p[0] + dx, p[1] + dz));
            }
         }
      }

      if (this.s.passage != null) {
         int[] p = this.s.passage;
         for (int x = p[0]; x <= p[2]; x++) {
            for (int z = p[1]; z <= p[3]; z++) {
               spots.add(new int[]{x, z});
            }
         }
      }

      // (A solid castle's way in, from its front door to its middle, the runner's: no stair hall across it, 0z.9.)
      if (this.c.solid) {
         double len = Fast.hypot(this.c.cx - this.s.frontMid[0] - 0.5, this.c.cz - this.s.frontMid[1] - 0.5);
         for (double t = 0.0; t <= len; t += 0.5) {
            double f = len < 1e-9 ? 0.0 : t / len;
            this.waysLow.add(key((int)Math.floor(this.s.frontMid[0] + 0.5 + (this.c.cx - this.s.frontMid[0] - 0.5) * f),
               (int)Math.floor(this.s.frontMid[1] + 0.5 + (this.c.cz - this.s.frontMid[1] - 0.5) * f)));
         }
      }

      for (int[] p : spots) {
         this.waysLow.add(key(p[0], p[1]));
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               this.clear.add(key(p[0] + dx, p[1] + dz));
            }
         }
      }

      // (The doors onto the galleries and walkways, one a room on every floor: a block round each, the way in kept.)
      for (int[] b : this.balconies) {
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               this.clear.add(key(b[0] + dx, b[1] + dz));
            }
         }
      }

      // (The gaps a room's wall keeps, 1b.11: the ground floor's court doors, front door, passage and stair places (rows
      // and landings: the flights down start there), the openings between wings on every floor, the towers' doorways on
      // theirs; the gallery doors once they are settled, in the constructor.)
      int top = 0;
      for (int i = 0; i < this.n; i++) {
         top = Math.max(top, this.storeys(i));
      }

      for (int[] d : this.s.courtDoor) {
         if (d != null) {
            this.gapRound(d[0], d[1], 0);
         }
      }

      for (List<int[]> os : this.s.openings) {
         for (int[] o : os) {
            for (int k = 0; k < top; k++) {
               this.gapRound(o[0], o[1], k);
            }
         }
      }

      if (this.c.solid) {
         for (int x = this.s.frontMid[0] - 3; x <= this.s.frontMid[0] + 3; x++) {
            for (int z = this.s.frontMid[1] - 3; z <= this.s.frontMid[1] + 3; z++) {
               if (this.s.doorAt(x, z) >= 0) {
                  this.gapRound(x, z, 0);
               }
            }
         }
      }

      if (this.s.passage != null) {
         int[] p = this.s.passage;
         for (int x = p[0]; x <= p[2]; x++) {
            for (int z = p[1]; z <= p[3]; z++) {
               this.wallGaps.add(key(x, z, 0));
            }
         }
      }

      for (PolygonCastle.Tower t : this.c.towers) {
         for (int[] d : this.s.doorways(t)) {
            this.gapRound(d[0], d[1], Math.floorDiv(d[2] - this.c.floor, STOREY));
         }
      }

      for (int[] p : low) {
         this.wallGaps.add(key(p[0], p[1], 0));
      }
   }

   /** A way's block on floor k and the four beside it left out of the rooms' walls (1b.11). */
   private void gapRound(int x, int z, int k) {
      this.wallGaps.add(key(x, z, k));
      for (int[] w : WAYS) {
         this.wallGaps.add(key(x + w[0], z + w[1], k));
      }
   }

   /** Whether a room's wall leaves block x, z out on floor k: a tower's, or a way's (`wallGaps`, 1b.11). */
   private boolean wallGap(int x, int z, int k) {
      return this.c.towerAt(x + 0.5, z + 0.5) != null || this.wallGaps.contains(key(x, z, k));
   }

   /** Wing i's floor k's block x, z on a room's wall: 0 not, 1 the wall, 2 a doorway's row (`line`; for RoomWallTest). */
   int lineAt(int i, int k, int x, int z) {
      return this.line(i, k, this.place(i, x + 0.5, z + 0.5));
   }

   /**
    * Whether a room's wall leaves wing i's floor k's block x, z out on purpose (1b.11; for RoomWallTest): a way's gap, a
    * doorless cut's clear zones, the ground floor's stair place, the entrance hall (its own walls).
    */
   boolean leftOpen(int i, int k, int x, int z) {
      return this.noWall(i, k, x, z, this.place(i, x + 0.5, z + 0.5)) || k == 0 && this.s.onStair(i, x, z) || this.s.inHall(x, z);
   }

   /** The doorway block at x, z on floor k: {role (0 a door, 1 its frame, 2 an archway's middle, 3 its side, 4 walled up), facing}, or null. */
   int[] openingAt(int x, int z, int k) {
      return this.openings.get(key(x, z, k));
   }

   /**
    * The same for wing i's block x, z at place p: on a cut given no doorway on floor k, every block kept clear (as before
    * 1b.11, so the room beyond is not shut off: a sliver by a tower had no other way in).
    */
   private boolean noWall(int i, int k, int x, int z, double[] p) {
      return this.doorless.contains(slotKey(i, k, (int)p[2] - 1)) ? this.open(x, z, k) : this.wallGap(x, z, k);
   }

   /** Wing j's rooms, from the main wing's end. */
   private List<Integer> fromMain(int j) {
      List<Integer> got = new ArrayList<>();
      int rooms = this.cuts.get(j).length + 1;
      boolean back = (j + 1) % this.n == this.main;
      for (int r = 0; r < rooms; r++) {
         got.add(back ? rooms - 1 - r : r);
      }

      return got;
   }

   /**
    * A room's length in slots by its purpose (the 26th list's 0x.6; the sizes of the user's picks, CR-01 to CR-53): small
    * 1 (the bakehouse, the servants' chambers), big 3 (the treasury, the great hall where it is a box: R3), the rest medium,
    * 2 (a room as before); in a solid castle the throne hall, the great hall and the long gallery a whole floor.
    */
   static int slots(int kind) {
      return switch (kind) {
         case TREASURY, GREAT_HALL -> 3;
         case BAKEHOUSE, SERVANTS, DRESSING -> 1;
         default -> 2;
      };
   }

   /**
    * Lays rooms along wing i's floor k: the kinds asked first, then `more`'s, each its slots long, as many as fill it. The
    * major rooms first (the user's word, R2: "they get priority ... place them first then all the other rooms"), each where
    * its box comes out longest (nearest its place in order from the main end where alike); then the rest in their order,
    * each in the free places nearest the room before it (so the kitchen's rooms stand by it, the user's note on CR-21);
    * places left over store rooms (guest chambers upstairs).
    */
   private void layout(int i, int k, List<Integer> asked, java.util.function.IntSupplier more) {
      List<Integer> order = this.fromMain(i);
      int size = order.size();
      // (The rooms in their order: {kind, slots, place in order}.)
      List<int[]> plan = new ArrayList<>();
      int at = 0;
      int q = 0;
      while (at < size) {
         int kind = q < asked.size() ? asked.get(q) : more.getAsInt();
         q++;
         int len = Math.min(slots(kind), size - at);
         plan.add(new int[]{kind, len, at});
         at += len;
      }

      boolean[] taken = new boolean[size];
      int[] where = new int[plan.size()];
      Arrays.fill(where, -1);
      // (The major rooms' places chosen together: the shortest box as long as it can be, then all of them, then each
      // nearest its place in order.)
      List<Integer> majors = new ArrayList<>();
      for (int e = 0; e < plan.size(); e++) {
         if (major(plan.get(e)[0])) {
            majors.add(e);
         }
      }

      if (!majors.isEmpty()) {
         int[][] rows = new int[majors.size()][size];
         for (int m = 0; m < majors.size(); m++) {
            int len = plan.get(majors.get(m))[1];
            for (int a = 0; a + len <= size; a++) {
               rows[m][a] = this.rowsFit(i, k, Math.min(order.get(a), order.get(a + len - 1)), Math.max(order.get(a), order.get(a + len - 1)));
            }
         }

         // (A major room whose box fits nowhere along the floor (an oblong's short wing) is laid after the others, where its
         // run holds the most floor: the tip of a triangle wing leaves it a sliver, its middle room enough for a nook.)
         List<Integer> boxless = new ArrayList<>();
         List<int[]> boxed = new ArrayList<>();
         for (int m = 0; m < majors.size(); m++) {
            if (Arrays.stream(rows[m]).max().orElse(0) < BOX_ROWS) {
               boxless.add(majors.get(m));
            } else {
               boxed.add(rows[m]);
            }
         }

         majors.removeAll(boxless);
         // (The kitchen first: a castle cooks before it bathes.)
         boxless.sort(java.util.Comparator.comparingInt(e -> plan.get(e)[0] == KITCHEN ? 0 : 1));
         int[] pick = new int[majors.size()];
         int[] best = new int[majors.size() + 1];
         long[] score = {Long.MIN_VALUE};
         this.pick(plan, majors, boxed.toArray(new int[0][]), 0, new boolean[size], pick, best, score, Integer.MAX_VALUE, 0, 0);
         for (int m = 0; m < majors.size() && score[0] > Long.MIN_VALUE; m++) {
            int[] r = plan.get(majors.get(m));
            this.lay(i, k, order, taken, best[m], r[1], r[0]);
            where[majors.get(m)] = best[m];
         }

         for (int e : boxless) {
            int[] r = plan.get(e);
            int got = -1;
            int most = -1;
            for (int a = 0; a + r[1] <= size; a++) {
               if (!this.free(taken, a, r[1])) {
                  continue;
               }

               int floor = this.floorOf(i, k, Math.min(order.get(a), order.get(a + r[1] - 1)), Math.max(order.get(a), order.get(a + r[1] - 1)));
               if (floor > most || floor == most && Math.abs(a - r[2]) < Math.abs(got - r[2])) {
                  most = floor;
                  got = a;
               }
            }

            if (got >= 0) {
               this.lay(i, k, order, taken, got, r[1], r[0]);
               where[e] = got;
            }
         }
      }

      int prev = 0;
      for (int e = 0; e < plan.size(); e++) {
         int[] r = plan.get(e);
         if (where[e] >= 0) {
            prev = where[e];
            continue;
         }

         // (The free place nearest the room before it, and the run of free places on from it, toward the far side.)
         int start = -1;
         for (int dd = 0; dd < size && start < 0; dd++) {
            start = prev + dd < size && !taken[prev + dd] ? prev + dd : prev - dd >= 0 && !taken[prev - dd] ? prev - dd : -1;
         }

         if (start < 0) {
            break;
         }

         int len = 1;
         int step = start >= prev ? 1 : -1;
         while (len < r[1] && start + step * len >= 0 && start + step * len < size && !taken[start + step * len]) {
            len++;
         }

         int a = step > 0 ? start : start - len + 1;
         this.lay(i, k, order, taken, a, len, r[0]);
         prev = step > 0 ? a + len - 1 : a;
      }

      int filler = k == 0 ? STORES : GUEST;
      for (int a = 0; a < size; a++) {
         if (!taken[a]) {
            int len = 1;
            while (len < slots(filler) && a + len < size && !taken[a + len]) {
               len++;
            }

            this.lay(i, k, order, taken, a, len, filler);
         }
      }
   }

   /**
    * The major rooms' places from the m-th on (`layout`), every way they fit apart: the best so far into `best`, scored by the
    * shortest box's rows, then all their rows, then how near each stands to its place in order.
    */
   private void pick(List<int[]> plan, List<Integer> majors, int[][] rows, int m, boolean[] used, int[] pick, int[] best, long[] score, int least,
      int sum, int off) {
      if (m == majors.size()) {
         long s = ((long)Math.max(-1, least) + 2) * 100_000_000L + (long)sum * 1000L - off;
         if (s > score[0]) {
            score[0] = s;
            System.arraycopy(pick, 0, best, 0, pick.length);
         }

         return;
      }

      int[] r = plan.get(majors.get(m));
      for (int a = 0; a + r[1] <= used.length; a++) {
         if (!this.free(used, a, r[1])) {
            continue;
         }

         for (int e = a; e < a + r[1]; e++) {
            used[e] = true;
         }

         pick[m] = a;
         this.pick(plan, majors, rows, m + 1, used, pick, best, score, Math.min(least, rows[m][a]), sum + Math.max(0, rows[m][a]), off + Math.abs(a - r[2]));
         for (int e = a; e < a + r[1]; e++) {
            used[e] = false;
         }
      }
   }

   /**
    * The royal floor (S4e; the user's picks CR-10 to CR-12): the king's and queen's chamber where its box comes out longest
    * (nearest the wing's middle where alike), the king's and the queen's dressing rooms either side of it ("the king's
    * dressing room and the queen's dressing room either side"), the solar beyond the one with more room ("a sitting room
    * through a door"), guest chambers in the rest.
    */
   private void royalFloor(int k) {
      int i = this.main;
      List<Integer> order = this.fromMain(i);
      int size = order.size();
      boolean[] taken = new boolean[size];
      int len = Math.min(slots(ROYAL_BED), size);
      int best = -1;
      int most = Integer.MIN_VALUE;
      for (int a = Math.min(1, size - len); a + len + (size >= len + 2 ? 1 : 0) <= size; a++) {
         int rows = this.rowsFit(i, k, Math.min(order.get(a), order.get(a + len - 1)), Math.max(order.get(a), order.get(a + len - 1)));
         if (rows > most || rows == most && Math.abs(2 * a + len - size) < Math.abs(2 * best + len - size)) {
            best = a;
            most = rows;
         }
      }

      if (best < 0) {
         this.layout(i, k, List.of(ROYAL_BED), () -> GUEST);
         return;
      }

      this.lay(i, k, order, taken, best, len, ROYAL_BED);
      int before = best - 1;
      int after = best + len;
      if (before >= 0) {
         this.lay(i, k, order, taken, before, 1, DRESSING);
      }

      if (after < size) {
         this.lay(i, k, order, taken, after, 1, DRESSING);
      }

      int solar = slots(ROYAL_SITTING);
      boolean low = before >= size - after - 1;
      if (low && before - solar >= 0) {
         this.lay(i, k, order, taken, before - solar, solar, ROYAL_SITTING);
      } else if (after + 1 + solar <= size) {
         this.lay(i, k, order, taken, after + 1, solar, ROYAL_SITTING);
      } else if (before - solar >= 0) {
         this.lay(i, k, order, taken, before - solar, solar, ROYAL_SITTING);
      }

      for (int a = 0; a < size; a++) {
         if (!taken[a]) {
            int n = 1;
            while (n < slots(GUEST) && a + n < size && !taken[a + n]) {
               n++;
            }

            this.lay(i, k, order, taken, a, n, GUEST);
         }
      }
   }

   /** Whether `order`'s places a to a + len - 1 are all free. */
   private boolean free(boolean[] taken, int a, int len) {
      for (int e = a; e < a + len; e++) {
         if (taken[e]) {
            return false;
         }
      }

      return true;
   }

   /** One room of a kind on wing i's floor k in `order`'s places a to a + len - 1. */
   private void lay(int i, int k, List<Integer> order, boolean[] taken, int a, int len, int kind) {
      int[] kinds = this.kinds.get(i).get(k);
      int[] of = this.roomOf.get(i).get(k);
      int first = Math.min(order.get(a), order.get(a + len - 1));
      for (int e = a; e < a + len; e++) {
         kinds[order.get(e)] = kind;
         of[order.get(e)] = first;
         taken[e] = true;
      }
   }

   /**
    * Lays wing i's floor k round the throne hall's slot: the hall there, then outward either side the kinds asked first, then
    * `more`'s, each its slots long (where fewer are left, what is left).
    */
   private void around(int i, int k, List<Integer> asked, java.util.function.IntSupplier more) {
      this.around(i, k, List.of(), asked, more);
   }

   /**
    * The same, `once` laid first on one side only (a solid castle's great hall, P11): the side away from the wing's stair
    * where its slots are enough (a stair in a major room leaves it no box), else the side with more slots.
    */
   private void around(int i, int k, List<Integer> once, List<Integer> asked, java.util.function.IntSupplier more) {
      int[] kinds = this.kinds.get(i).get(k);
      int[] of = this.roomOf.get(i).get(k);
      int h = this.hallSlot;
      kinds[h] = THRONE;
      of[h] = h;
      int longer = kinds.length - 1 - h > h ? 1 : -1;
      int[] st = this.s.stairs[i];
      if (st != null && !once.isEmpty()) {
         int away = this.place(i, st[0] + 0.5, st[1] + 0.5)[0] < this.hallMid ? 1 : -1;
         longer = (away > 0 ? kinds.length - 1 - h : h) >= slots(once.get(0)) ? away : longer;
      }

      for (int way : new int[]{-1, 1}) {
         int at = h + way;
         int q = 0;
         List<Integer> side = new ArrayList<>(way == longer ? once : List.of());
         side.addAll(asked);
         while (at >= 0 && at < kinds.length) {
            int kind = q < side.size() ? side.get(q) : more.getAsInt();
            q++;
            int first = at;
            for (int e = 0; e < slots(kind) && at >= 0 && at < kinds.length; e++) {
               kinds[at] = kind;
               at += way;
            }

            for (int e = Math.min(first, at - way); e <= Math.max(first, at - way); e++) {
               of[e] = Math.min(first, at - way);
            }
         }
      }
   }

   /** The rooms' kinds, the priority rooms first (CA-5), then service (CA-6) and the rest; each room its purpose's size. */
   private void assign() {
      for (int i = 0; i < this.n; i++) {
         List<int[]> floors = new ArrayList<>();
         List<int[]> rooms = new ArrayList<>();
         int slots = this.cuts.get(i).length + 1;
         for (int k = 0; k < this.storeys(i); k++) {
            int[] list = new int[slots];
            Arrays.fill(list, -1);
            floors.add(list);
            int[] of = new int[slots];
            for (int r = 0; r < slots; r++) {
               of[r] = r;
            }

            rooms.add(of);
         }

         this.kinds.add(floors);
         this.roomOf.add(rooms);
      }

      // The main wing: the throne hall, the royal floor (the royal bedchamber in its middle, a sitting room either side,
      // guest chambers beyond), the great hall, the long gallery, guest chambers over them. Where the throne hall is two
      // floors high in the wing's middle (S4d), guardrooms beside it and guest chambers beyond, guest chambers beside its
      // galleries, and the floors over it a floor higher; the great hall and the long gallery there boxes laid first, guest
      // chambers beside them (R3: the user's word, the major rooms "in straight angles").
      List<int[]> m = this.kinds.get(this.main);
      boolean two = this.hallSlot >= 0;
      this.sharedHall = this.c.solid && !two && this.storeys(this.main) < 4;
      for (int k = 0; k < m.size(); k++) {
         int f = two && k >= 1 ? k - 1 : k;
         if (two && k <= 1) {
            // (A solid castle's great hall beside its two-floor throne hall: its top floor only a ring round the middle tower.)
            this.around(this.main, k, k == 0 && this.c.solid ? List.of(GREAT_HALL) : List.of(), k == 0 ? List.of(GUARDROOM) : List.of(), () -> GUEST);
         } else if (two && this.c.solid && f >= 2) {
            m.set(k, new int[]{f == 2 ? GALLERY : GUEST});
            this.roomOf.get(this.main).set(k, new int[]{0});
         } else if (two && (f == 2 || f == 3)) {
            this.layout(this.main, k, List.of(f == 2 ? GREAT_HALL : GALLERY), () -> GUEST);
         } else if (f == 0 || f == 2 || f == 3) {
            m.set(k, new int[]{f == 0 ? THRONE : f == 2 && !this.sharedHall ? GREAT_HALL : GALLERY});
            this.roomOf.get(this.main).set(k, new int[]{0});
         } else if (f == 1) {
            this.royalFloor(k);
         } else {
            this.layout(this.main, k, List.of(), () -> GUEST);
         }
      }

      // The other wings by their distance round the ring from the main wing, the nearest first.
      List<Integer> order = new ArrayList<>();
      for (int step = 1; step <= this.n; step++) {
         for (int sgn : new int[]{-1, 1}) {
            int i = Math.floorMod(this.main + sgn * step, this.n);
            if (i != this.main && !order.contains(i)) {
               order.add(i);
            }
         }
      }

      // Ground floors: the gate's guardrooms; the bathhouse and the treasury the rooms nearest the main wing, one to a
      // wing while there are wings enough; then the kitchen, the bakehouse and the servants' hall side by side (the user's
      // note on CR-21, "all kitchen related rooms should be close to the great kitchen"), stores and servants' chambers.
      java.util.ArrayDeque<Integer> firsts = new java.util.ArrayDeque<>(List.of(BATH, TREASURY));
      int[] service = {KITCHEN, BAKEHOUSE, SERVANTS_HALL};
      int[] q = {0};
      for (int j : order) {
         if (this.c.wings.get(j).role() == PolygonCastle.FRONT) {
            this.layout(j, 0, List.of(), () -> GUARDROOM);
            continue;
         }

         this.layout(j, 0, firsts.isEmpty() ? List.of() : List.of(firsts.poll()), () -> {
            int kind = q[0] < service.length ? service[q[0]] : (q[0] - service.length) % 2 == 0 ? STORES : SERVANTS;
            q[0]++;
            return kind;
         });
      }

      // Upper floors: the council chamber, the library, the nursery (and the chapel where no stair carries it), then guest
      // and servants' chambers.
      int[] st0 = null;
      int cw = -1;
      for (int j : order) {
         if (cw < 0 && this.s.stairs[j] != null && this.storeys(j) >= 2) {
            cw = j;
            st0 = this.s.stairs[j];
         }
      }

      int[] upper = cw < 0 ? new int[]{COUNCIL, CHAPEL, LIBRARY, NURSERY} : new int[]{COUNCIL, LIBRARY, NURSERY};
      int[] u = {0};
      for (int k = 1; k < 64; k++) {
         int floor = k;
         for (int j : order) {
            if (k >= this.storeys(j)) {
               continue;
            }

            this.layout(j, k, List.of(), () -> {
               int kind = u[0] < upper.length ? upper[u[0]] : (u[0] + floor) % 3 == 0 ? SERVANTS : GUEST;
               u[0]++;
               return kind;
            });
         }
      }

      // The chapel on the first floor over the nearest wing's stair, the room there (the crypt is under it, down a flight
      // under that stair: step E3); what it put out moved to the first guest chamber.
      if (cw >= 0) {
         double fx = st0[0] - (st0[2] == 1 ? 1 : 0) + 0.5;
         double fz = st0[1] - (st0[2] == 1 ? 0 : 1) + 0.5;
         int r = (int)this.place(cw, fx, fz)[2];
         int[] list = this.kinds.get(cw).get(1);
         int[] of = this.roomOf.get(cw).get(1);
         int lost = list[r];
         for (int e = 0; e < list.length; e++) {
            list[e] = of[e] == of[r] ? CHAPEL : list[e];
         }

         this.chapel = new int[]{cw, r};
         for (int k = 1; k < 64 && lost != GUEST && lost != SERVANTS && lost >= 0; k++) {
            for (int j : order) {
               if (k >= this.storeys(j) || lost < 0) {
                  continue;
               }

               int[] l = this.kinds.get(j).get(k);
               int[] o = this.roomOf.get(j).get(k);
               for (int e = 0; e < l.length && lost >= 0; e++) {
                  if (l[e] == GUEST && o[e] == e) {
                     for (int f = 0; f < l.length; f++) {
                        l[f] = o[f] == e ? lost : l[f];
                     }

                     lost = -1;
                  }
               }
            }
         }
      }
   }

   /** Whether wing i's slots r and s are one room on floor k. */
   boolean sameRoom(int i, int k, int r, int s) {
      int[] of = this.roomOf.get(i).get(k);
      return of.length == 1 || of[Math.min(r, of.length - 1)] == of[Math.min(s, of.length - 1)];
   }

   /** Whether a cross wall stands at wing i's cut c on floor k: between two rooms. */
   private boolean wallAt(int i, int k, int c) {
      int[] of = this.roomOf.get(i).get(k);
      return of.length > c + 1 && of[c] != of[c + 1];
   }

   /**
    * Whether a wall stands between slots c and c + 1 on floor k: wherever two rooms meet. (A solid castle's public rooms
    * met under arcades, P11, a wall only where one of the two was private, 0z.8 and 0z.10; the arcades kept an uneven
    * rhythm, a pillar left out where the lane passed with its two haunches hanging mid-span, two side by side in a
    * slanting wing: the user's pick Q-G of 2026-11-05, "Walls with doors", every such arcade, square castles too.)
    */
   private boolean walled(int i, int k, int c) {
      return this.wallAt(i, k, c);
   }

   /** The room on wing i's floor k a place's slot (p[2]) is part of: {its start, its end along the run}. */
   double[] span(int i, int k, double[] p) {
      if (this.whole(i, k)) {
         return new double[]{0.0, this.length[i]};
      }

      int[] of = this.roomOf.get(i).get(k);
      double[] cut = this.cuts.get(i);
      int r = (int)p[2];
      int a = r;
      int b = r;
      while (a > 0 && of[a - 1] == of[r]) {
         a--;
      }

      while (b < cut.length && of[b + 1] == of[r]) {
         b++;
      }

      return new double[]{a == 0 ? 0.0 : cut[a - 1], b == cut.length ? this.length[i] : cut[b]};
   }

   /**
    * The doors onto the court's galleries and the walkways round the outside walls (0x.4): in each room's court wall (in
    * the middle room's outer wall, outside), the block nearest the room's middle with a gallery's or walkway's walk
    * straight out and the room straight in, off the windows' rows (a fourth block along, so no glass beside it), the
    * stair, the hall, the doors and the towers; one on every floor over the ground floor that the gallery or walkway has.
    */
   private void galleryDoors() {
      for (int i = 0; i < this.n; i++) {
         for (boolean court : new boolean[]{true, false}) {
            if (court ? this.c.solid || this.storeys(i) < 2 : this.s.walkwayFloors(i) < 2) {
               continue;
            }

            this.ledgeDoors(i, court ? 0 : 1);
         }

         if (this.s.terraced(i)) {
            this.ledgeDoors(i, 2);
         }
      }
   }

   /** Wing i's doors onto its gallery (kind 0, the court), its walkway (1, outside) or its terrace (2, over the outer roof). */
   private void ledgeDoors(int i, int kind) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      boolean court = kind == 0;
      // (The wall blocks along the side, half a block in from it: a terrace's the inner part's wall on the band line.)
      java.util.Set<Long> seen = new java.util.HashSet<>();
      List<int[]> wall = new ArrayList<>();
      double[] p0 = court ? w.ia() : kind == 1 ? w.a() : this.c.band[w.side()];
      double[] p1 = court ? w.ib() : kind == 1 ? w.b() : this.c.band[(w.side() + 1) % this.n];
      double into = court ? -0.5 : 0.5;
      double ex = p1[0] - p0[0];
      double ez = p1[1] - p0[1];
      double len = Fast.hypot(ex, ez);
      for (double u = 0.0; u <= len; u += 0.25) {
         int x = (int)Math.floor(p0[0] + ex * u / len + this.inward[i][0] * into);
         int z = (int)Math.floor(p0[1] + ez * u / len + this.inward[i][1] * into);
         if (seen.add(key(x, z))) {
            wall.add(new int[]{x, z});
         }
      }

      double[] cut = this.cuts.get(i);
      // (Onto the walkway outside only one room's, the middle's or the next nearest it where that has no place for one:
      // the rooms keep their outer walls for beds and stores.)
      List<Integer> order = new ArrayList<>();
      for (int r = 0; r <= cut.length; r++) {
         order.add(r);
      }

      order.sort(java.util.Comparator.comparingInt(r -> court ? r : Math.abs(2 * r - cut.length)));
      boolean placed = false;
      for (int r : order) {
         if (!court && placed) {
            break;
         }

         // (The throne hall: no door from the walkway outside, its far end the dais; from the court on its first floor
         // only onto a gallery over an aisle, S4d. Onto the court about one a room: every second slot, 0x.6's smaller slots.)
         boolean hall = i == this.main && r == this.hallSlot;
         if (kind == 1 && hall || court && r % 2 == 1 && !hall) {
            continue;
         }

         double mid = ((r == 0 ? 0.0 : cut[r - 1]) + (r == cut.length ? this.length[i] : cut[r])) / 2.0;
         int from = kind == 2 ? this.c.outerStoreys : 1;
         int to = kind == 1 ? this.s.walkwayFloors(i) : this.storeys(i);
         if (court && hall) {
            int[] side = this.ledgeDoor(i, kind, wall, r, this.hallMid + this.hallHalf - 2.75, true, 1);
            side = side != null ? side : this.ledgeDoor(i, kind, wall, r, this.hallMid - this.hallHalf + 2.75, true, 1);
            if (side != null) {
               this.balconies.add(new int[]{side[0], side[1], side[2], 1, i, r});
            }

            from = 2;
         }

         // (On a floor where it would open into a major room's sealed wedge, R2, the nearest that opens into the room.)
         int[] best = this.ledgeDoor(i, kind, wall, r, mid, false, -1);
         for (int k = from; best != null && k < to; k++) {
            int[] at = this.sealed(i, k, best[0] - WAYS[best[2]][0], best[1] - WAYS[best[2]][1]) ? this.ledgeDoor(i, kind, wall, r, mid, false, k) : best;
            if (at != null) {
               this.balconies.add(new int[]{at[0], at[1], at[2], k, i, r});
            }
         }

         placed |= best != null;
      }
   }

   /**
    * The wall block of a door onto a ledge for wing i's room r nearest t along the run {x, z, way out}, or null: off the
    * windows' rows (a fourth block along, so no glass beside it), the stair, the hall, the doors and the towers, a ledge's
    * walk straight out and the room straight in (an aisle of the throne hall where `aisle`; on floor f, where f is not -1, not
    * a major room's sealed wedge, R2).
    */
   private int[] ledgeDoor(int i, int kind, List<int[]> wall, int r, double mid, boolean aisle, int f) {
      boolean court = kind == 0;
      int[] best = null;
      double near = Double.MAX_VALUE;
      for (int[] p : wall) {
         int x = p[0];
         int z = p[1];
         if (this.s.wing(x, z) != i || (kind == 2 ? !this.s.step(x, z) : this.s.cell(x, z) != 1) || CastleShell.in(this.s.passage, x, z) || this.s.inHall(x, z) || this.s.besideDoor(x, z)
            || this.s.doorAt(x, z) >= 0 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
            continue;
         }

         double[] at = this.place(i, x + 0.5, z + 0.5);
         boolean byTower = false;
         for (int[] q : WAYS) {
            byTower |= this.c.towerAt(x + q[0] + 0.5, z + q[1] + 0.5) != null;
         }

         // (Nor beside a tower: its arrow slits.)
         if (Math.floorMod((int)Math.floor(this.runT(i, x + 0.5, z + 0.5)), 4) != 3 || byTower) {
            continue;
         }

         for (int d = 0; d < 4; d++) {
            int ox = x + WAYS[d][0];
            int oz = z + WAYS[d][1];
            int ix = x - WAYS[d][0];
            int iz = z - WAYS[d][1];
            boolean clear = true;
            for (int[] q : WAYS) {
               clear &= !this.s.onStair(i, ix + q[0], iz + q[1]) && !this.s.inHall(ix + q[0], iz + q[1]);
            }

            boolean walk = court ? this.s.galleryWalk(ox, oz, 1) : kind == 1 ? this.s.walkwayWalk(ox, oz, 1) : this.s.terraceWalk(ox, oz, this.c.outerStoreys);
            boolean inside = kind != 2 || !this.s.step(ix, iz) && !this.s.outerPart(ix, iz);
            double[] in = this.place(i, ix + 0.5, iz + 0.5);
            if (clear && walk && inside && this.s.wing(ix, iz) == i && this.s.cell(ix, iz) == 2 && !this.s.onStair(i, ix, iz)
               && (int)in[2] == r && (!aisle || this.hallPart(i, in) == 2) && (f < 0 || !this.sealed(i, f, ix, iz)) && Math.abs(at[0] - mid) < near) {
               near = Math.abs(at[0] - mid);
               best = new int[]{x, z, d};
            }
         }
      }

      return best;
   }

   /**
    * How a room is come into (the user's picks' "way in", CR-65 and 0x.15: "rooms that are not private should get an
    * archway instead of a door, anyones room/chambers, treasury, cellars, storage rooms are all private"): 2 iron (the
    * treasury), 1 a door (the chambers, the sitting room, the bathhouse, the council, the nursery, the servants' rooms, the
    * stores, the guardroom), 0 an archway (the halls, the chapel, the library, the gallery, the kitchens).
    */
   static int wayIn(int kind) {
      return switch (kind) {
         case TREASURY -> 2;
         case GUEST, ROYAL_BED, ROYAL_SITTING, BATH, COUNCIL, NURSERY, SERVANTS, STORES, GUARDROOM, DRESSING -> 1;
         default -> 0;
      };
   }

   /**
    * The doorways between rooms (S4b, the user's pick CR-65): in each cross wall, at each lane, the way in of the more
    * private of the two rooms: a door in a frame of chiselled stone a block each side and over it (0x.39: "doors should get
    * a block on each side"), iron with a button each side for the treasury; or an archway three wide, its haunches
    * upside-down stairs. Its block the wall's nearest the lane with a room straight through it each way; the wall's
    * other doorway blocks there walled up. Where none fits, the doorway stays as it was (open, three high).
    */
   private void openings() {
      double[] r = this.c.reach();
      for (int i = 0; i < this.n; i++) {
         double[] cut = this.cuts.get(i);
         int ahead = this.ahead[i];
         int[] fore = WAYS[ahead];
         int[] side = WAYS[(ahead + 1) % 4];
         // (Each cut's wall blocks.)
         List<List<int[]>> walls = new ArrayList<>();
         for (int c = 0; c < cut.length; c++) {
            walls.add(new ArrayList<>());
         }

         for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
            for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
               // (Not a tower's nor the entrance hall's; a way's gaps and the ground floor's stair place below, by floor: a door
               // there was never drawn, 1b.11.)
               if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || this.s.inHall(x, z)) {
                  continue;
               }

               double[] p = this.place(i, x + 0.5, z + 0.5);
               for (int c = 0; c < cut.length; c++) {
                  if (p[0] >= cut[c] && p[0] < cut[c] + 1.0) {
                     walls.get(c).add(new int[]{x, z});
                  }
               }
            }
         }

         for (int k = 0; k < this.storeys(i); k++) {
            if (this.whole(i, k)) {
               continue;
            }

            for (int c = 0; c < cut.length; c++) {
               if (!this.walled(i, k, c)) {
                  continue;
               }

               // (Beside a shut end room, PN-6: no doorway, the wall's doorway blocks all walled up.)
               if (this.shut(i, k, c) > 0 || this.shut(i, k, c + 1) > 0) {
                  for (int[] q : walls.get(c)) {
                     this.openings.putIfAbsent(key(q[0], q[1], k), new int[]{4, -1});
                  }

                  continue;
               }

               int way = Math.max(wayIn(this.kind(i, k, c)), wayIn(this.kind(i, k, c + 1)));
               // (A solid castle's walls where its arcades stood: a door at each lane, not an archway, Q-G "Walls with doors".)
               way = this.c.solid ? Math.max(1, way) : way;
               // (The wall's blocks on this floor: a way's gaps left out, 1b.11.)
               List<int[]> here = new ArrayList<>();
               java.util.Set<Long> line = new java.util.HashSet<>();
               for (int[] q : walls.get(c)) {
                  if (!this.wallGaps.contains(key(q[0], q[1], k)) && !(k == 0 && this.s.onStair(i, q[0], q[1]))) {
                     here.add(q);
                     line.add(key(q[0], q[1]));
                  }
               }

               boolean any = false;
               for (double dd : this.lanes()) {
                  // (The block nearest the lane; where the wall misses the lane, a straight wall crossing a slanting wing's
                  // corner, R1, the nearest elsewhere in the lane's half of the wing, its way kept clear.)
                  int[] best = null;
                  double near = this.depth > CastleShell.DOUBLE_PILE ? this.depth / 4.0 : Double.MAX_VALUE;
                  for (int[] q : here) {
                     double[] p = this.place(i, q[0] + 0.5, q[1] + 0.5);
                     int bx = q[0] - fore[0];
                     int bz = q[1] - fore[1];
                     int ax = q[0] + fore[0];
                     int az = q[1] + fore[1];
                     boolean through = !line.contains(key(bx, bz)) && !line.contains(key(ax, az)) && this.s.wing(bx, bz) == i && this.s.cell(bx, bz) == 2
                        && this.s.wing(ax, az) == i && this.s.cell(ax, az) == 2 && k < this.s.roomStoreys(i, q[0], q[1])
                        && !this.sealed(i, k, bx, bz) && !this.sealed(i, k, ax, az) && !this.sealed(i, k, q[0], q[1]);
                     // (Not against an outside wall, the inner part's wall over the outer roof or a tower: no glass beside a door.)
                     for (int[] d : WAYS) {
                        through &= this.s.cell(q[0] + d[0], q[1] + d[1]) == 2 && !this.s.step(q[0] + d[0], q[1] + d[1])
                           && this.c.towerAt(q[0] + d[0] + 0.5, q[1] + d[1] + 0.5) == null;
                     }

                     if (through && Math.abs(p[1] - dd) < near) {
                        near = Math.abs(p[1] - dd);
                        best = q;
                     }
                  }

                  if (best == null) {
                     continue;
                  }

                  any = true;
                  if (near >= 2.0) {
                     for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                           this.clear.add(key(best[0] + dx, best[1] + dz));
                        }
                     }
                  }

                  // (An important room's name board over it, CR-65, on the room's own side facing in, as every room's own board
                  // (0z.7): the 30th list's 1b.13, "the sign boards are placed on the oppsosite side of the door for a room".)
                  int high = way == 0 ? 3 : 2;
                  int y = this.c.floor + k * STOREY + 1 + high;
                  if (named(this.kind(i, k, c + 1)) && !(k == 1 && this.kind(i, k, c + 1) == THRONE)) {
                     this.boards.add(new ChunkWork.Board(best[0] + fore[0], y, best[1] + fore[1], ahead, false, boardLines(this.kind(i, k, c + 1))));
                  }

                  if (named(this.kind(i, k, c)) && !(k == 1 && this.kind(i, k, c) == THRONE)) {
                     this.boards.add(new ChunkWork.Board(best[0] - fore[0], y, best[1] - fore[1], (ahead + 2) % 4, false, boardLines(this.kind(i, k, c))));
                  }

                  // (Its sides: the wall's blocks beside it across the wing.)
                  int[][] sides = {{best[0] + side[0], best[1] + side[1]}, {best[0] - side[0], best[1] - side[1]}};
                  if (way == 0) {
                     this.openings.put(key(best[0], best[1], k), new int[]{2, -1});
                     for (int e = 0; e < 2; e++) {
                        if (line.contains(key(sides[e][0], sides[e][1]))) {
                           this.openings.put(key(sides[e][0], sides[e][1], k), new int[]{3, e == 0 ? (ahead + 1) % 4 : (ahead + 3) % 4});
                        }
                     }
                  } else {
                     this.openings.put(key(best[0], best[1], k), new int[]{0, ahead | (way == 2 ? Material.DOOR_IRON : 0)});
                     for (int[] q : sides) {
                        if (line.contains(key(q[0], q[1]))) {
                           this.openings.put(key(q[0], q[1], k), new int[]{1, -1});
                           // (An iron door's buttons, on its frame either side of the wall, at hand height.)
                           if (way == 2) {
                              this.buttons.put(key(q[0] + fore[0], q[1] + fore[1], k), ahead);
                              this.buttons.put(key(q[0] - fore[0], q[1] - fore[1], k), (ahead + 2) % 4);
                           }
                        }
                     }
                  }

                  // (The wall's other doorway blocks at this lane walled up.)
                  for (int[] q : here) {
                     double[] p = this.place(i, q[0] + 0.5, q[1] + 0.5);
                     if (Math.abs(p[1] - dd) < 1.0 && !this.openings.containsKey(key(q[0], q[1], k))) {
                        this.openings.put(key(q[0], q[1], k), new int[]{4, -1});
                     }
                  }
               }

               if (!any) {
                  this.doorless.add(slotKey(i, k, c));
               }
            }
         }
      }
   }

   /**
    * A block's place in wing i: {along its run square to the world (its coordinate along the world axis nearest the run,
    * from the wing's first outer corner: the rooms' cross walls square to the world, R1), its depth in from the outer side,
    * its room, the room's start, end, its block's row across the wing square to the world (in toward the court: the
    * boxes', R2)}.
    */
   double[] place(int i, double x, double z) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      double t = (x - w.a()[0]) * WAYS[this.ahead[i]][0] + (z - w.a()[1]) * WAYS[this.ahead[i]][1];
      double d = (x - w.a()[0]) * this.inward[i][0] + (z - w.a()[1]) * this.inward[i][1];
      double[] cut = this.cuts.get(i);
      int r = 0;
      while (r < cut.length && t >= cut[r]) {
         r++;
      }

      int[] a = WAYS[this.across(i)];
      double q = (int)Math.floor(x) * a[0] + (int)Math.floor(z) * a[1];
      return new double[]{t, d, r, r == 0 ? 0.0 : cut[r - 1], r == cut.length ? this.length[i] : cut[r], q};
   }

   /** Whether a block of wing i on floor k is shut: an arcade's pillar on a major room's end line (R5; no door before it). */
   boolean sealed(int i, int k, int x, int z) {
      double[] p = this.place(i, x + 0.5, z + 0.5);
      return this.arcade(i, k, p) == 0 || this.shut(i, k, (int)p[2]) > 0;
   }

   /** Whether wing i's floor k's slot r is a shut end room (PN-6): 0 not, 1 filled solid, 2 a hidden loot room. */
   int shut(int i, int k, int r) {
      return this.shut.getOrDefault(slotKey(i, k, r), 0);
   }

   /** Whether floor k's floor block over x, z is left out for a hidden end room's ladder (PN-6). */
   boolean shutHole(int x, int z, int k) {
      return this.shutHoles.contains(key(x, z, k));
   }

   /**
    * An asked room (the bakehouse, the nursery, the library...) laid wholly on slots with no floor there (a small oblong's
    * slots under a lower roof or a tower) swaps with a guest, servants' or store room that has floor, on its own floor of
    * its wing, else of another wing (P11: the castle checks on the templates found small castles without a bakehouse,
    * a nursery or a library). So does one squeezed to fewer than ROOMY blocks of floor (a strip beside a tower, filled
    * with its furniture: the 28th list's pick Q18, "give the squeezed libraries a proper room"), with a filler that has
    * that much.
    */
   private void keepAsked() {
      java.util.Map<Long, Integer> cells = new java.util.HashMap<>();
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            int i = this.s.wing(x, z);
            if (i < 0 || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            int r = (int)this.place(i, x + 0.5, z + 0.5)[2];
            for (int k = 0; k < this.s.roomStoreys(i, x, z); k++) {
               cells.merge(slotKey(i, k, r), 1, Integer::sum);
            }
         }
      }

      // (The slots of rooms with room to stand in: ROOMY blocks of floor or more over the room's slots.)
      java.util.Set<Long> there = new java.util.HashSet<>();
      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            int[] list = this.kinds.get(i).get(k);
            int[] of = this.roomOf.get(i).get(k);
            for (int r = 0; r < list.length; r++) {
               int sum = 0;
               for (int q = 0; q < list.length; q++) {
                  sum += of[q] == of[r] && list[q] == list[r] ? cells.getOrDefault(slotKey(i, k, q), 0) : 0;
               }

               if (sum >= ROOMY) {
                  there.add(slotKey(i, k, r));
               }
            }
         }
      }

      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            int[] list = this.kinds.get(i).get(k);
            if (list.length == 1) {
               continue;
            }

            for (int r = 0; r < list.length; r++) {
               int kind = list[r];
               if (kind == GUEST || kind == SERVANTS || kind == STORES || this.slotsThere(i, k, kind, there)) {
                  continue;
               }

               // (A filler room with floor: this wing first, then the others, on the same floor.)
               for (int step = 0; step < this.n; step++) {
                  int j = (i + step) % this.n;
                  if (k >= this.storeys(j) || this.kinds.get(j).get(k).length == 1) {
                     continue;
                  }

                  int[] other = this.kinds.get(j).get(k);
                  int found = -1;
                  for (int o = 0; o < other.length && found < 0; o++) {
                     // (A filler, or a room whose kind has floor elsewhere too: a second guardroom.)
                     boolean filler = other[o] == GUEST || other[o] == SERVANTS || other[o] == STORES || this.spare(j, k, o, there);
                     found = filler && other[o] != kind && there.contains(slotKey(j, k, o)) ? o : -1;
                  }

                  if (found >= 0) {
                     this.swapRooms(i, k, r, j, found);
                     break;
                  }
               }
            }
         }
      }
   }

   /** An asked room with fewer blocks of floor than this is squeezed: it swaps with a filler (pick Q18). */
   static final int ROOMY = 10;

   /** Whether the room by slot o of wing j's floor k has a kind found with floor in another room too (a spare). */
   private boolean spare(int j, int k, int o, java.util.Set<Long> there) {
      int kind = this.kinds.get(j).get(k)[o];
      int room = this.roomOf.get(j).get(k)[o];
      if (kind == THRONE || kind == GREAT_HALL || kind == GALLERY || kind == KITCHEN || kind == CHAPEL) {
         return false;
      }

      for (int i = 0; i < this.n; i++) {
         for (int f = 0; f < this.storeys(i); f++) {
            int[] list = this.kinds.get(i).get(f);
            for (int q = 0; q < list.length; q++) {
               boolean same = i == j && f == k && this.roomOf.get(i).get(f)[q] == room;
               if (!same && list[q] == kind && there.contains(slotKey(i, f, q))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** Whether any slot of a kind on wing i's floor k has floor. */
   private boolean slotsThere(int i, int k, int kind, java.util.Set<Long> there) {
      int[] list = this.kinds.get(i).get(k);
      for (int r = 0; r < list.length; r++) {
         if (list[r] == kind && there.contains(slotKey(i, k, r))) {
            return true;
         }
      }

      return false;
   }

   /**
    * Room a (slot r of wing i's floor k, no floor there) takes room b's place (slot o of wing j's floor k): every slot of b
    * a's kind, every slot of a stores (nothing is built there).
    */
   private void swapRooms(int i, int k, int r, int j, int o) {
      int[] a = this.kinds.get(i).get(k);
      int[] b = this.kinds.get(j).get(k);
      int[] ofA = this.roomOf.get(i).get(k);
      int[] ofB = this.roomOf.get(j).get(k);
      int ka = a[r];
      int kb = b[o];
      int roomA = ofA[r];
      int roomB = ofB[o];
      for (int q = 0; q < a.length; q++) {
         a[q] = ofA[q] == roomA && a[q] == ka ? STORES : a[q];
      }

      for (int q = 0; q < b.length; q++) {
         b[q] = ofB[q] == roomB && b[q] == kb ? ka : b[q];
      }
   }

   /** A room's kind: wing i, floor k, room r (one room the whole floor: its only kind). */
   int kind(int i, int k, int r) {
      int[] list = this.kinds.get(i).get(k);
      return list.length == 1 ? list[0] : list[Math.min(r, list.length - 1)];
   }

   /** Wing i's floor k's slots' rooms: each slot's room's first slot (the bench's look). */
   int[] roomOfFor(int i, int k) {
      return this.roomOf.get(i).get(k);
   }

   /** The rooms of wing i's floor k (one: the whole floor). */
   int rooms(int i, int k) {
      return this.kinds.get(i).get(k).length;
   }

   /** Whether wing i's floor k is one room (the throne hall, the great hall, the long gallery). */
   boolean whole(int i, int k) {
      return this.kinds.get(i).get(k).length == 1;
   }

   /** The doorways' depths in a wing: one row of rooms, its middle; two rows, each row's middle. */
   private double[] lanes() {
      double d = this.depth;
      return d > CastleShell.DOUBLE_PILE ? new double[]{d / 4.0, d * 3.0 / 4.0} : new double[]{d / 2.0};
   }

   /** A room's middle along its wing's run (a whole floor's: the wing's). */
   private double middle(int i, int k, double[] p) {
      double[] sp = this.span(i, k, p);
      return (sp[0] + sp[1]) / 2.0;
   }

   /**
    * A solid castle's arcade between two rooms (P11, the user's pick "solid castle room walls": "Archways only"): on the cross
    * wall's line a pillar every fourth block in from the outer wall (none in a lane), arches between, the floor open; 0 off
    * the line, 1 a pillar, 2 an arch (3 its haunch by a pillar further out, 4 by one further in). (None since the user's
    * pick Q-G of 2026-11-05: every such line is a wall with doors, `walled`; kept for the shapes that read it.)
    */
   int solidArch(int i, int k, double[] p) {
      if (!this.c.solid || this.whole(i, k)) {
         return 0;
      }

      double[] cuts = this.cuts.get(i);
      for (int c = 0; c < cuts.length; c++) {
         if (p[0] >= cuts[c] && p[0] < cuts[c] + 1.0) {
            if (!this.wallAt(i, k, c) || this.walled(i, k, c)) {
               return 0;
            }

            int m = Math.floorMod((int)Math.floor(p[1]), 4);
            boolean lane = false;
            for (double dd : this.lanes()) {
               lane |= Math.abs(p[1] - dd) < 1.5;
            }

            return m == 2 && !lane ? 1 : m == 3 ? 3 : m == 1 ? 4 : 2;
         }
      }

      return 0;
   }

   /**
    * Whether a block of wing i lies on a room's wall line, by its place alone: 0 no, 1 a wall (a cross wall or a deep wing's
    * middle wall), 2 its doorway (a lintel over it, three up).
    */
   private int line(int i, int k, double[] p) {
      if (this.whole(i, k)) {
         return 0;
      }

      double w = this.band[i];
      double[] cuts = this.cuts.get(i);
      for (int c = 0; c < cuts.length; c++) {
         double t = cuts[c];
         // (A cross wall a block thick, straight along the world's grid: R1.)
         if (p[0] >= t && p[0] < t + 1.0) {
            // (Between two slots of one room no wall: 0x.6; a solid castle's arcade none either.)
            if (!this.walled(i, k, c)) {
               return 0;
            }

            for (double dd : this.lanes()) {
               if (Math.abs(p[1] - dd) < 1.0) {
                  return 2;
               }
            }

            return 1;
         }
      }

      // (A deep wing's middle wall, but in the throne hall and the major rooms' boxes: straight rooms, R2.)
      if (!this.c.solid && this.depth > CastleShell.DOUBLE_PILE && p[1] >= this.depth / 2.0 && p[1] < this.depth / 2.0 + w && !this.throneAt(i, k, p) && this.boxPart(i, k, p) < 0) {
         return Math.abs(p[0] - this.middle(i, k, p)) < 1.0 ? 2 : 1;
      }

      return 0;
   }

   /**
    * Whether a ground-floor block is a way through or beside one: a court door, an opening between wings, the front door,
    * the passage, a tower's doorway, a room's door or archway (the stair halls keep off them, 0z.9).
    */
   boolean wayThrough(int x, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            int[] o = this.openings.get(key(x + dx, z + dz, 0));
            if (this.waysLow.contains(key(x + dx, z + dz)) || o != null && o[0] <= 3) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a block is left open whatever its line: kept clear, or a tower's. */
   private boolean open(int x, int z) {
      return this.clear.contains(key(x, z)) || this.c.towerAt(x + 0.5, z + 0.5) != null;
   }

   /** The same on floor k (round a stair's place on the ground floor too). */
   private boolean open(int x, int z, int k) {
      return this.open(x, z) || k == 0 && this.clearLow.contains(key(x, z)) || this.clearAt.contains(key(x, z, k));
   }

   /** Whether an inner block is kept clear of furniture: by a door or stair, in a lane, before a court door or a doorway. */
   private boolean keep(int i, int k, int x, int z, double[] p) {
      if (this.clear.contains(key(x, z)) || k == 0 && this.clearLow.contains(key(x, z)) || this.clearAt.contains(key(x, z, k))) {
         return true;
      }

      // (The lanes through the rooms' doorways; in a major room's box only the ways to its doorways, below: its rows square
      // to the world cross the lanes, R2.)
      boolean boxed = this.boxPart(i, k, p) >= 0;
      for (double dd : this.lanes()) {
         if (Math.abs(p[1] - dd) < 2.0 && !boxed) {
            return true;
         }
      }

      if (k == 0 && !Double.isNaN(this.doorT[i]) && Math.abs(p[0] - this.doorT[i]) < 2.0) {
         return true;
      }

      if (!this.whole(i, k)) {
         double[] cuts = this.cuts.get(i);
         for (int c = 0; c < cuts.length; c++) {
            double t = cuts[c];
            if (this.wallAt(i, k, c) && Math.abs(p[0] - t) < 2.5) {
               for (double dd : this.lanes()) {
                  if (Math.abs(p[1] - dd) < 3.0) {
                     return true;
                  }
               }
            }
         }

         // (A deep wing's middle doorway, and the way to it from each lane.)
         double d = this.depth;
         if (d > CastleShell.DOUBLE_PILE && Math.abs(p[0] - this.middle(i, k, p)) < 2.0 && p[1] > d / 4.0 && p[1] < d * 3.0 / 4.0 && !this.throneAt(i, k, p)) {
            return true;
         }
      }

      return false;
   }

   // ---- The furniture of more than one block ----

   /**
    * The first inner block of wing i's floor f in from its outer side at t along its run (square to the world: `place`) (the
    * wall straight out behind it; in a major room's box its outer end wall, past the wedge: R2), or null.
    */
   private int[] wallCell(int i, int f, double t) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      double u = t / this.dot[i];
      int x = (int)Math.floor(w.a()[0] + this.along[i][0] * u - this.inward[i][0] * 1.5);
      int z = (int)Math.floor(w.a()[1] + this.along[i][1] * u - this.inward[i][1] * 1.5);
      int[] step = WAYS[this.inWay[i]];
      for (int k = 0; k < 8 + this.depth; k++) {
         if (this.s.wing(x, z) == i && this.s.cell(x, z) == 2 && this.boxPart(i, f, this.place(i, x + 0.5, z + 0.5)) <= 0) {
            return new int[]{x, z};
         }

         x += step[0];
         z += step[1];
      }

      return null;
   }

   /** Whether a block is free for a piece in room r of wing i's floor k. */
   private boolean free(int i, int k, int r, int x, int z) {
      return !this.pieces.containsKey(key(x, z, k)) && this.inRoom(i, k, r, x, z);
   }

   /** Whether a block is inside room r of wing i's floor k, whatever stands on it. */
   private boolean inRoom(int i, int k, int r, int x, int z) {
      return this.inRoom(i, k, r, x, z, true);
   }

   /** The same, with the lanes' and the doorways' clear zones counted only if asked (a treasury's walls go through them). */
   private boolean inRoom(int i, int k, int r, int x, int z, boolean clearOf) {
      if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.s.onStair(i, x, z) || this.c.towerAt(x + 0.5, z + 0.5) != null
         || k >= this.s.roomStoreys(i, x, z) || this.s.inHall(x, z)) {
         return false;
      }

      double[] p = this.place(i, x + 0.5, z + 0.5);
      return this.sameRoom(i, k, (int)p[2], r) && this.line(i, k, p) == 0 && this.solidArch(i, k, p) == 0 && this.boxPart(i, k, p) <= 0 && (!clearOf || !this.keep(i, k, x, z, p));
   }

   private void put(int x, int z, int k, ChunkWork.Block b) {
      this.pieces.computeIfAbsent(key(x, z, k), q -> new ArrayList<>()).add(b);
   }

   /**
    * The hidden attic rooms (the user's PN-6, "if the leftover rooms are big enough they should be a hidden treasure/loot
    * room ... the treasure room shouldnt get a door, instead they should get a ladder from the room above or below it", and
    * their pick of the places, "attics above royal chamber" and "Attics"; PN-10, "add some cobwebs to the hidden rooms"):
    * under each wing's pitched roof, over the room of its top floor nearest the royal chamber (the main wing) or the run's
    * middle, the attic over that room walled off along the run at both ends; no door, a ladder up from the room below
    * against its wall, through the ceiling; loot chests against an end wall, cobwebs under the roof. None under a flat
    * roof (a hot land's), none over a stretch of under nine blocks standing room.
    */
   private void attics() {
      if (this.s.flat()) {
         return;
      }

      double[] reach = this.c.reach();
      for (int i = 0; i < this.n; i++) {
         int k = this.storeys(i) - 1;
         if (k < 1 || this.whole(i, k)) {
            continue;
         }

         // (Over the royal chamber's middle in the main wing, else the run's.)
         double want = this.length[i] / 2.0;
         for (int kr = 0; kr < this.storeys(i) && i == this.main; kr++) {
            for (int r = 0; r < this.rooms(i, kr) && !this.whole(i, kr); r++) {
               if (this.kind(i, kr, r) == ROYAL_BED) {
                  double[] sp = this.span(i, kr, new double[]{0.0, 0.0, r});
                  want = (sp[0] + sp[1]) / 2.0;
               }
            }
         }

         int[] of = this.roomOf.get(i).get(k);
         int room = -1;
         double best = Double.MAX_VALUE;
         for (int r = 0; r < of.length; r++) {
            double[] sp = this.span(i, k, new double[]{0.0, 0.0, r});
            double off = want < sp[0] ? sp[0] - want : want >= sp[1] ? want - sp[1] + 0.5 : 0.0;
            if (of[r] == r && off < best) {
               best = off;
               room = r;
            }
         }

         double[] sp = this.span(i, k, new double[]{0.0, 0.0, room});
         // (Its blocks: the attic over the room's stretch; its end walls a block past each end.)
         Map<Long, int[]> mine = new HashMap<>();
         List<int[]> cells = new ArrayList<>();
         int standing = 0;
         for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
            for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
               if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)
                  || this.s.onStair(i, x, z) || this.s.inHall(x, z)) {
                  continue;
               }

               int h = this.s.attic(i, x, z);
               double t = this.place(i, x + 0.5, z + 0.5)[0];
               if (h <= 0 || t < sp[0] - 1.0 || t >= sp[1] + 1.0) {
                  continue;
               }

               boolean end = t < sp[0] || t >= sp[1];
               mine.put(key(x, z, 0), new int[]{i, end ? 1 : 0, -1, h});
               if (!end) {
                  cells.add(new int[]{x, z, h});
                  standing += h >= 2 ? 1 : 0;
               }
            }
         }

         if (standing < 9) {
            continue;
         }

         // (The ladder: a block of the room below against its cross wall, else its outer wall (not at a window), else a timber
         // post set beside it in the room; with standing room over it, not under a ceiling's lantern; the nearest an end.)
         int[] ladder = null;
         double far = -1.0;
         for (int[] q : cells) {
            int x = q[0];
            int z = q[1];
            if (q[2] < 2 || Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4 || !this.free(i, k, room, x, z)) {
               continue;
            }

            for (int w = 0; w < 4; w++) {
               int nx = x + WAYS[w][0];
               int nz = z + WAYS[w][1];
               double[] np = this.place(i, nx + 0.5, nz + 0.5);
               boolean cross = this.s.wing(nx, nz) == i && !this.open(nx, nz, k) && !this.wallGap(nx, nz, k) && !this.openings.containsKey(key(nx, nz, k))
                  && this.line(i, k, np) == 1;
               boolean outer = this.s.wing(nx, nz) == i && this.s.cell(nx, nz) == 1 && this.c.towerAt(nx + 0.5, nz + 0.5) == null
                  && Math.floorMod((int)Math.floor(this.runT(i, nx + 0.5, nz + 0.5)), 4) != 1;
               boolean post = !cross && !outer && this.free(i, k, room, nx, nz) && !(Math.floorMod(nx, 8) == 4 && Math.floorMod(nz, 8) == 4);
               double score = (cross ? 200.0 : outer ? 100.0 : 0.0) + Math.abs(this.place(i, x + 0.5, z + 0.5)[0] - (sp[0] + sp[1]) / 2.0);
               if ((cross || outer || post) && score > far) {
                  far = score;
                  ladder = new int[]{x, z, (w + 2) % 4, post ? 1 : 0, nx, nz};
               }
            }
         }

         if (ladder == null) {
            continue;
         }

         int eaves = this.c.floor + (k + 1) * STOREY;
         for (int y = this.c.floor + k * STOREY + 1; y <= eaves; y++) {
            this.put(ladder[0], ladder[1], k, new ChunkWork.Block(ladder[0], y, ladder[1], Material.LADDER, Material.Shape.FULL, ladder[2]));
            if (ladder[3] == 1 && y < eaves) {
               this.put(ladder[4], ladder[5], k, new ChunkWork.Block(ladder[4], y, ladder[5], Material.HOUSE_POST));
            }
         }

         mine.get(key(ladder[0], ladder[1], 0))[1] = 4;
         // (Its chests: against an end wall or the roof's low edge, two blocks clear over them, the farthest from the ladder; two over the royal
         // chamber, one elsewhere.)
         int wanted = i == this.main ? 2 : 1;
         int chests = 0;
         int[] foot = ladder;
         cells.sort((u, v) -> Double.compare(Fast.hypot(v[0] - foot[0], v[1] - foot[1]), Fast.hypot(u[0] - foot[0], u[1] - foot[1])));
         for (int[] q : cells) {
            int[] me = mine.get(key(q[0], q[1], 0));
            if (chests >= wanted || q[2] < 2 || me[1] != 0 || Math.abs(q[0] - foot[0]) + Math.abs(q[1] - foot[1]) <= 2) {
               continue;
            }

            for (int w = 0; w < 4 && me[1] == 0; w++) {
               int[] nb = mine.get(key(q[0] + WAYS[w][0], q[1] + WAYS[w][1], 0));
               if (nb == null || nb[1] == 1) {
                  me[1] = 2;
                  me[2] = (w + 2) % 4;
                  chests++;
               }
            }
         }

         this.attic.putAll(mine);
         this.attics.add(new int[]{i, k, ladder[0], ladder[1], chests});
      }
   }

   /**
    * The squeezed rooms at the wings' ends (PN-6, the user's "Odd end rooms": "if the leftover rooms are big enough they
    * should be a hidden treasure/loot room and if they are small then just fill them"): a filler room of one slot at a
    * wing's end (guest, servants', stores, guardroom), at most SHUT_MOST standing blocks and under half its neighbour's,
    * no stair or court door in it; under SHUT_HIDDEN blocks filled solid, else hidden (no doorway; `hiddenLadders` gives it
    * its ladder up from the room below, or fills it where none fits). Decided before the doorways (the tower's skip it).
    */
   private void shutRooms() {
      if (this.c.solid) {
         return;
      }

      double[] reach = this.c.reach();
      for (int i = 0; i < this.n; i++) {
         int slots = this.cuts.get(i).length + 1;
         if (slots < 3) {
            continue;
         }

         for (int k = 0; k < this.storeys(i); k++) {
            if (this.whole(i, k)) {
               continue;
            }

            // (Each slot's standing blocks on this floor; -1 where a stair or the court door is in it.)
            int[] cells = new int[slots];
            for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
               for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
                  if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)) {
                     continue;
                  }

                  int r = Math.min((int)this.place(i, x + 0.5, z + 0.5)[2], slots - 1);
                  int[] d = this.s.courtDoor[i];
                  if (this.s.onStair(i, x, z) || k == 0 && d != null && Math.abs(d[0] - x) <= 2 && Math.abs(d[1] - z) <= 2) {
                     cells[r] = Integer.MIN_VALUE / 2;
                  }

                  cells[r]++;
               }
            }

            int[] of = this.roomOf.get(i).get(k);
            for (int end : new int[]{0, slots - 1}) {
               int next = end == 0 ? 1 : slots - 2;
               int kind = this.kind(i, k, end);
               boolean filler = kind == GUEST || kind == SERVANTS || kind == STORES || kind == GUARDROOM;
               if (of[end] != end || of[next] == of[end] || !filler || cells[end] < 0 || cells[end] > SHUT_MOST || cells[end] * 2 >= cells[next]) {
                  continue;
               }

               // (A hidden room's ladder comes up from the room below: none on the ground floor, which stays as it is.)
               boolean small = cells[end] < SHUT_HIDDEN;
               if (small || k > 0) {
                  this.shut.put(slotKey(i, k, end), small ? 1 : 2);
               }
            }
         }
      }

      this.s.forgetDoorways();
   }

   /**
    * The hidden end rooms' ladders (PN-6), floor by floor up: in the room below (not a filled one), against a wall (its
    * cross wall, the outer wall off a window, or a tower's), up through the floor into the hidden room, clear of doorways
    * and ceiling lanterns; a loot chest against a wall of the hidden room farthest from it. Filled where none fits.
    */
   private void hiddenLadders() {
      double[] reach = this.c.reach();
      for (int k = 1; k < 64; k++) {
         for (int i = 0; i < this.n; i++) {
            if (k >= this.storeys(i)) {
               continue;
            }

            for (int r = 0; r <= this.cuts.get(i).length; r++) {
               if (this.shut(i, k, r) != 2) {
                  continue;
               }

               int below = this.roomOf.get(i).get(k - 1)[Math.min(r, this.roomOf.get(i).get(k - 1).length - 1)];
               boolean filledBelow = this.whole(i, k - 1) || this.shut(i, k - 1, r) == 1;
               // (Only in the room's main piece: a corner tower's wall may cut a sliver of it off, which nothing walks into;
               // found 2026-10-31 in a city's five-sided castle.)
               Set<Long> main = filledBelow ? Set.of() : this.mainPiece(i, k - 1, r, reach);
               int[] ladder = null;
               List<int[]> mine = new ArrayList<>();
               for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]) && !filledBelow; x++) {
                  for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
                     double[] pp = this.place(i, x + 0.5, z + 0.5);
                     if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || this.s.onStair(i, x, z)
                        || (int)pp[2] != r || k >= this.s.roomStoreys(i, x, z) || this.line(i, k, pp) != 0 || this.line(i, k - 1, pp) != 0) {
                        continue;
                     }

                     mine.add(new int[]{x, z});
                     boolean usable = ladder == null && main.contains(key(x, z)) && !(Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4)
                        && !this.pieces.containsKey(key(x, z, k - 1))
                        && (this.shut(i, k - 1, r) == 2 || this.inRoom(i, k - 1, below, x, z, false) && !this.byDoor(x, z, k - 1));
                     for (int w = 0; w < 4 && usable && ladder == null; w++) {
                        int nx = x + WAYS[w][0];
                        int nz = z + WAYS[w][1];
                        double[] np = this.place(i, nx + 0.5, nz + 0.5);
                        boolean cross = this.s.wing(nx, nz) == i && !this.open(nx, nz, k - 1) && !this.wallGap(nx, nz, k - 1) && !this.openings.containsKey(key(nx, nz, k - 1))
                           && this.line(i, k - 1, np) == 1;
                        boolean outer = this.s.cell(nx, nz) == 1 && Math.floorMod((int)Math.floor(this.runT(i, nx + 0.5, nz + 0.5)), 4) != 1;
                        boolean tower = this.c.towerAt(nx + 0.5, nz + 0.5) != null;
                        if (cross || outer || tower) {
                           ladder = new int[]{x, z, (w + 2) % 4};
                        }
                     }
                  }
               }

               if (ladder == null) {
                  this.shut.put(slotKey(i, k, r), 1);
                  continue;
               }

               int top = this.c.floor + k * STOREY;
               for (int y = this.c.floor + (k - 1) * STOREY + 1; y <= top; y++) {
                  this.put(ladder[0], ladder[1], k - 1, new ChunkWork.Block(ladder[0], y, ladder[1], Material.LADDER, Material.Shape.FULL, ladder[2]));
               }

               this.shutHoles.add(key(ladder[0], ladder[1], k));
               // (Its chest: against a wall, the farthest from the ladder, in the part of the room the ladder comes up into.)
               int[] foot = ladder;
               Set<Long> up = this.piece(i, k, r, ladder[0], ladder[1]);
               mine.removeIf(q -> !up.contains(key(q[0], q[1])));
               mine.sort((u, v) -> Integer.compare(Math.abs(v[0] - foot[0]) + Math.abs(v[1] - foot[1]), Math.abs(u[0] - foot[0]) + Math.abs(u[1] - foot[1])));
               for (int[] q : mine) {
                  int wall = -1;
                  for (int w = 0; w < 4 && wall < 0; w++) {
                     int nx = q[0] + WAYS[w][0];
                     int nz = q[1] + WAYS[w][1];
                     if (this.s.wing(nx, nz) != i || this.s.cell(nx, nz) != 2 || (int)this.place(i, nx + 0.5, nz + 0.5)[2] != r) {
                        wall = w;
                     }
                  }

                  if (wall >= 0 && Math.abs(q[0] - foot[0]) + Math.abs(q[1] - foot[1]) > 1) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], this.c.floor + k * STOREY + 1, q[1], Material.LOOT_CHEST, Material.Shape.FULL,
                        Material.LOOT_TREASURY << 2 | (wall + 2) % 4));
                     break;
                  }
               }

               this.hidden.add(new int[]{i, k, r, ladder[0], ladder[1]});
            }
         }
      }
   }

   /** Whether a block of wing i's floor k is walkable floor of slot r's room: its own walls not, a doorway or a stair yes. */
   private boolean walkable(int i, int k, int r, int x, int z) {
      if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)) {
         return false;
      }

      double[] p = this.place(i, x + 0.5, z + 0.5);
      int[] o = this.openings.get(key(x, z, k));
      return this.sameRoom(i, k, (int)p[2], r) && this.line(i, k, p) != 1 && (o == null || o[0] != 1 && o[0] != 4);
   }

   /** Whether a walkable block (see walkable) is a way out of its room: an open doorway, a stair, a hidden room's ladder up into it. */
   private boolean wayOut(int i, int k, int x, int z) {
      return this.line(i, k, this.place(i, x + 0.5, z + 0.5)) == 2 || this.s.onStair(i, x, z) || this.shutHoles.contains(key(x, z, k));
   }

   /** The walkable blocks of slot r's room on wing i's floor k joined to (x, z), by key(x, z). */
   private Set<Long> piece(int i, int k, int r, int x, int z) {
      Set<Long> seen = new HashSet<>();
      if (!this.walkable(i, k, r, x, z)) {
         return seen;
      }

      ArrayDeque<int[]> todo = new ArrayDeque<>();
      todo.add(new int[]{x, z});
      seen.add(key(x, z));
      while (!todo.isEmpty()) {
         int[] q = todo.poll();
         for (int[] d : WAYS) {
            int nx = q[0] + d[0];
            int nz = q[1] + d[1];
            if (!seen.contains(key(nx, nz)) && this.walkable(i, k, r, nx, nz)) {
               seen.add(key(nx, nz));
               todo.add(new int[]{nx, nz});
            }
         }
      }

      return seen;
   }

   /** The biggest piece (see piece) of slot r's room on wing i's floor k with a way out (see wayOut), within `reach`; else none. */
   private Set<Long> mainPiece(int i, int k, int r, double[] reach) {
      Set<Long> done = new HashSet<>();
      Set<Long> best = new HashSet<>();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (!done.contains(key(x, z)) && this.walkable(i, k, r, x, z)) {
               Set<Long> p = this.piece(i, k, r, x, z);
               done.addAll(p);
               boolean out = false;
               for (long q : p) {
                  out = out || this.wayOut(i, k, (int)(q >> 32), (int)q);
               }

               best = out && p.size() > best.size() ? p : best;
            }
         }
      }

      return best;
   }

   /** Whether a block is beside a doorway on floor k (a room's, a tower's, the court's): a hidden room's ladder keeps off it. */
   private boolean byDoor(int x, int z, int k) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            int[] op = this.openings.get(key(x + dx, z + dz, k));
            if (op != null && op[0] != 4 || this.s.doorAt(x + dx, z + dz) >= 0 && k == 0) {
               return true;
            }
         }
      }

      for (PolygonCastle.Tower t : this.c.towers) {
         for (int[] d : this.s.doorways(t)) {
            if (Math.floorDiv(d[2] - this.c.floor, STOREY) == k && Math.abs(d[0] - x) <= 2 && Math.abs(d[1] - z) <= 2) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a block is a hidden attic room's ladder hole (its attic's floor left out there, PN-6). */
   boolean atticHole(int x, int z) {
      int[] a = this.attic.get(key(x, z, 0));
      return a != null && a[1] == 4;
   }

   /** A hidden attic room's column (see `attics`): its end wall in planks, a chest, or cobwebs under the roof and in its low corners. */
   private void atticColumn(int x, int z, int[] a, List<ChunkWork.Block> out) {
      int eaves = this.c.floor + this.storeys(a[0]) * STOREY;
      switch (a[1]) {
         case 1 -> {
            for (int h = 1; h <= a[3]; h++) {
               out.add(new ChunkWork.Block(x, eaves + h, z, Material.HOUSE_FLOOR));
            }
         }
         case 2 -> out.add(new ChunkWork.Block(x, eaves + 1, z, Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_TREASURY << 2 | a[2]));
         case 0 -> {
            long h = hash(x, z, 77);
            if (h % 4 == 0) {
               out.add(new ChunkWork.Block(x, eaves + a[3], z, Material.COBWEB));
            }

            if (a[3] >= 2 && a[3] <= 3 && h % 3 == 1) {
               out.add(new ChunkWork.Block(x, eaves + 1, z, Material.COBWEB));
            }
         }
         default -> {
         }
      }
   }

   /** The pieces: every bedroom's beds against its outer wall, the throne on its dais. */
   private void pieces() {
      for (int i = 0; i < this.n; i++) {
         double[] cut = this.cuts.get(i);
         for (int k = 0; k < this.storeys(i); k++) {
            if (this.whole(i, k)) {
               if (this.kind(i, k, 0) == THRONE) {
                  this.throne(i, k);
               }

               continue;
            }

            int[] of = this.roomOf.get(i).get(k);
            for (int r = 0; r <= cut.length; r++) {
               if (of[r] != r) {
                  continue;
               }

               if (this.shut(i, k, r) > 0) {
                  continue;
               }

               double[] sp = this.span(i, k, new double[]{0.0, 0.0, r});
               double from = sp[0];
               double to = sp[1];
               double mid = (from + to) / 2.0;
               double half = (to - from) / 2.0;
               int y = this.c.floor + k * STOREY + 1;
               switch (this.kind(i, k, r)) {
                  case ROYAL_BED -> {
                     if (this.boxes.get(slotKey(i, k, r)) == null || !this.royalBed(i, k, r, y)) {
                        this.bed(i, k, r, mid, true, PURPLE, true, y);
                     }
                  }
                  case GUEST -> this.bed(i, k, r, mid, true, BLUE, false, y);
                  case SERVANTS -> {
                     for (double o = -4.0; o <= 4.0; o += 4.0) {
                        if (Math.abs(o) < half - 2.0 && !this.bunk(i, k, r, mid + o, y)) {
                           this.bed(i, k, r, mid + o, false, BROWN, false, y);
                        }
                     }
                  }
                  // (The garrison's bunks along the outer wall, 2 or 3, chests and barrels along the rest: the user's pick
                  // 0z.26b; none in the entrance rooms, kept clear: 0z.6.)
                  case GUARDROOM -> {
                     if (k != 0 || !this.entries.contains(slotKey(i, 0, r))) {
                        int laid = 0;
                        for (double o : new double[]{0.0, -3.0, 3.0}) {
                           laid += Math.abs(o) < half - 1.0 && this.bunk(i, k, r, mid + o, y) ? 1 : 0;
                        }
                        for (double o : new double[]{-1.5, 1.5}) {
                           laid += laid < 2 && this.bunk(i, k, r, mid + o, y) ? 1 : 0;
                        }
                     }
                  }
                  case BARRACKS -> this.barracksBunks(i, k, r, y);
                  case NURSERY -> {
                     this.bed(i, k, r, mid - 2.5, false, 4, false, y);
                     this.bed(i, k, r, mid + 2.5, false, 6, false, y);
                  }
                  case DRESSING -> this.mirror(i, k, r, mid, y);
                  case ROYAL_SITTING -> this.solar(i, k, r, mid, half, y);
                  case TREASURY -> this.vaults(i, k, r, y);
                  case BATH -> {
                     if (this.bathhouse(i, k, r, y)) {
                        this.bathed.add(slotKey(i, k, r));
                     } else {
                        this.nook(i, k, r, y, BATH);
                     }
                  }
                  case KITCHEN -> this.nook(i, k, r, y, KITCHEN);
                  case THRONE -> {
                     if (k == 0) {
                        this.hallSeat(i, y);
                     }
                  }
                  default -> {
                  }
               }
            }
         }
      }
   }

   /** A bathhouse under this many free floor blocks is small: a nook (`nook`) for it. */
   static final int SMALL_ROOM = 60;
   private static final int[][] STEPS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /**
    * A small room's set piece (P11, the user's pick "solid castle rooms": "make smaller versions of current rooms if
    * needed"; an oblong's short wings leave its bathhouse and kitchen 8 to 35 blocks between towers): against its walls, a
    * bathhouse's wooden tub (a cauldron of water clad in shutters, as the big bathhouse's) with a fern and a lantern by
    * it; a kitchen's range (a smoker) with a water cauldron beside it and a worktable on its other side, barrels two high.
    * Bathhouses of SMALL_ROOM free blocks or more keep their own (the old pool one deep), kitchens with a box theirs.
    */
   private void nook(int i, int k, int r, int y, int kind) {
      // (The room's free blocks against a wall or a tower with a free block in front, each with the way into the room: {x, z, way}.)
      List<int[]> walled = new ArrayList<>();
      int cells = 0;
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (!this.free(i, k, r, x, z)) {
               continue;
            }

            cells++;
            for (int w = 0; w < 4; w++) {
               int nx = x + STEPS[w][0];
               int nz = z + STEPS[w][1];
               int[] front = STEPS[(w + 2) % 4];
               if ((this.s.cell(nx, nz) != 2 || this.c.towerAt(nx + 0.5, nz + 0.5) != null) && this.free(i, k, r, x + front[0], z + front[1])) {
                  walled.add(new int[]{x, z, (w + 2) % 4});
                  break;
               }
            }
         }
      }

      if ((kind == BATH ? cells >= SMALL_ROOM : this.boxes.containsKey(slotKey(i, k, r))) || walled.isEmpty()) {
         return;
      }

      int[] at = walled.get(walled.size() / 2);
      int into = at[2];
      // (Along the wall: the ways at right angles to `into`.)
      int[] side = STEPS[(into + 1) % 4];
      if (kind == BATH) {
         this.put(at[0], at[1], k, new ChunkWork.Block(at[0], y, at[1], Material.TROUGH));
         for (int w : new int[]{(into + 1) % 4, (into + 3) % 4}) {
            int nx = at[0] + STEPS[w][0];
            int nz = at[1] + STEPS[w][1];
            if (this.free(i, k, r, nx, nz)) {
               this.put(nx, nz, k, new ChunkWork.Block(nx, y, nz, Material.WINDOW_SHUTTER, Material.Shape.FULL, w));
            }
         }
      } else {
         this.put(at[0], at[1], k, new ChunkWork.Block(at[0], y, at[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(1, into)));
         int[][] by = {{at[0] + side[0], at[1] + side[1]}, {at[0] - side[0], at[1] - side[1]}};
         if (this.free(i, k, r, by[0][0], by[0][1])) {
            this.put(by[0][0], by[0][1], k, new ChunkWork.Block(by[0][0], y, by[0][1], Material.WORKSTATION, Material.Shape.FULL, Material.station(7, into)));
         }

         if (this.free(i, k, r, by[1][0], by[1][1])) {
            this.put(by[1][0], by[1][1], k, new ChunkWork.Block(by[1][0], y, by[1][1], Material.TABLE));
            this.put(by[1][0], by[1][1], k, new ChunkWork.Block(by[1][0], y + 1, by[1][1], Material.TABLE_TOP));
         }
      }

      // (One more piece by another wall, two or more blocks from the first: a fern and a lantern, or barrels.)
      int laid = 0;
      for (int e = 0; e < walled.size() && laid < 2; e += Math.max(1, walled.size() / 4)) {
         int[] q = walled.get(e);
         if (Math.abs(q[0] - at[0]) + Math.abs(q[1] - at[1]) < 3 || !this.free(i, k, r, q[0], q[1])) {
            continue;
         }

         if (kind == BATH) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], laid == 0 ? Material.FLOWER_POT : Material.LANTERN));
         } else {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.BARREL));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.BARREL));
         }

         laid++;
      }
   }

   /**
    * A room's box cells on floor k (in its rectangle, off its cross walls), by column along the run and row from the box's
    * first (`gridKey`): {x, z}; with its bounds {first column, last column, rows} under key -1.
    */
   private Map<Long, int[]> roomGrid(int i, int k, int r) {
      Map<Long, int[]> got = new HashMap<>();
      Box b = this.boxes.get(slotKey(i, k, r));
      if (b == null) {
         return got;
      }

      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || this.s.onStair(i, x, z)) {
               continue;
            }

            double[] p = this.place(i, x + 0.5, z + 0.5);
            if (this.boxPart(i, k, p) != 0 || this.boxes.get(slotKey(i, k, (int)p[2])) != b || this.line(i, k, p) != 0) {
               continue;
            }

            int col = (int)Math.floor(p[0]);
            lo = Math.min(lo, col);
            hi = Math.max(hi, col);
            got.put(gridKey(col, (int)p[5] - b.q0()), new int[]{x, z});
         }
      }

      got.put(-1L, new int[]{lo, hi, b.q1() - b.q0() + 1});
      return got;
   }

   /** A cross wall's block's row in the king's and queen's chamber beside it on floor k (within its box's rows), or -1. */
   private int chamberRow(int i, int k, double[] p) {
      int[] of = this.roomOf.get(i).get(k);
      for (int sl : new int[]{(int)p[2], (int)p[2] - 1}) {
         if (sl < 0 || sl >= of.length) {
            continue;
         }

         int[] rm = this.royal.get(slotKey(i, k, of[sl]));
         int row = rm == null ? -1 : (int)p[5] - rm[5];
         if (rm != null && row >= 0 && row < rm[4]) {
            return row;
         }
      }

      return -1;
   }

   private static long gridKey(int col, int row) {
      return ((long)col << 20) ^ (row & 0xFFFFF);
   }

   /**
    * The king's and queen's bed (S4e2, the user's pick CR-10), in the chamber's box: a double bed against one long wall a
    * third in from the outer end, its head to the wall; bedside tables with candles either side of its head; posts at its
    * foot's corners; over it all a canopy of slabs with gold blocks at its corners; curtains (open trapdoors) along its
    * foot; a chest of jewels at its foot; a bordered rug round it in the lord's colour. False where it fits nowhere. Where
    * the room has the floor the bed is a great one built of blocks (PN-14, picks "P12": bigger, only for show): a mattress
    * of white wool 3 wide and 4 long, a quilt (carpet) in the lord's purple over all but the pillows' row.
    */
   private boolean royalBed(int i, int k, int r, int y) {
      Map<Long, int[]> g = this.roomGrid(i, k, r);
      int[] bounds = g.get(-1L);
      if (bounds == null || bounds[0] > bounds[1] || bounds[1] - bounds[0] < 6 || bounds[2] < 12) {
         return false;
      }

      return this.royalBed(i, k, r, y, g, bounds, true) || this.royalBed(i, k, r, y, g, bounds, false);
   }

   /** The royal bed laid as `royalBed` says, the great one (3 wide, 4 long) or the double bed; false where it fits nowhere. */
   private boolean royalBed(int i, int k, int r, int y, Map<Long, int[]> g, int[] bounds, boolean great) {
      // (The bed's rows 0..w-1 along the wall, its columns 0..l-1 out from it.)
      int w = great ? 3 : 2;
      int l = great ? 4 : 2;
      int rows = bounds[2];
      for (int side = 0; side < 2; side++) {
         int head = side == 0 ? bounds[0] : bounds[1];
         int in = side == 0 ? 1 : -1;
         // (The way from its foot to its head, toward the wall: against the run on the first column's side.)
         int toWall = side == 0 ? (this.ahead[i] + 2) % 4 : this.ahead[i];
         for (int step = 0; step < rows; step++) {
            int rb = rows / 3 + (step % 2 == 0 ? step / 2 : -(step + 1) / 2);
            if (rb < 2 || rb + w + 1 >= rows) {
               continue;
            }

            // (The great bed needs only its own floor and its foot's row clear: its tables and posts stand where they can.)
            boolean fits = true;
            for (int dr = great ? 0 : -1; dr <= (great ? w - 1 : w) && fits; dr++) {
               for (int dc = 0; dc <= l && fits; dc++) {
                  int[] q = g.get(gridKey(head + in * dc, rb + dr));
                  fits = q != null && this.free(i, k, r, q[0], q[1]);
               }
            }

            if (!fits) {
               continue;
            }

            for (int dr = -2; dr <= w + 1; dr++) {
               for (int dc = 0; dc <= l + 1; dc++) {
                  int[] q = g.get(gridKey(head + in * dc, rb + dr));
                  if (q == null) {
                     continue;
                  }

                  boolean bed = dc < l && dr >= 0 && dr < w;
                  boolean corner = dc < l && (dr == -1 || dr == w);
                  if (great && !bed && !this.free(i, k, r, q[0], q[1])) {
                     continue;
                  }

                  if (bed && great) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TENT_CLOTH, Material.Shape.FULL, 0));
                     if (dc > 0) {
                        this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.CARPET, Material.Shape.FULL, PURPLE));
                     }

                     if (dc == l - 1) {
                        this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 2, q[1], Material.WINDOW_SHUTTER, Material.Shape.FULL, (toWall + 2) % 4));
                     }
                  } else if (bed) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], dc == 0 ? Material.BED_HEAD : Material.BED_FOOT, Material.Shape.FULL,
                        PURPLE << 2 | toWall));
                     if (dc == 1) {
                        this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 2, q[1], Material.WINDOW_SHUTTER, Material.Shape.FULL, (toWall + 2) % 4));
                     }
                  } else if (corner && dc == 0) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TABLE));
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2));
                  } else if (corner && dc == l - 1) {
                     for (int h = 0; h < 3; h++) {
                        this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + h, q[1], Material.LAMP_PILLAR));
                     }
                  } else if (corner) {
                     // (The great bed's long sides between its tables and posts: a rug's edge.)
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, 4));
                  } else if (dc == l && dr == (great ? 1 : 0) && this.free(i, k, r, q[0], q[1])) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_TREASURY << 2 | (toWall + 2) % 4));
                  } else if (this.free(i, k, r, q[0], q[1])) {
                     boolean border = dr == -2 || dr == w + 1 || dc == l + 1;
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, border ? 4 : this.s.colour));
                  }

                  // (The canopy over the bed, its tables and posts: slabs, gold at the corners.)
                  boolean corners = (dc == 0 || dc == l - 1) && (dr == -1 || dr == w);
                  if (dc < l && dr >= -1 && dr <= w) {
                     this.put(q[0], q[1], k, corners ? new ChunkWork.Block(q[0], y + 3, q[1], Material.GILT)
                        : new ChunkWork.Block(q[0], y + 3, q[1], Material.STEP_WOOD, Material.Shape.SLAB, -1));
                  }
               }
            }

            this.royal.put(slotKey(i, k, r), new int[]{side, rb, bounds[0], bounds[1], rows, this.boxes.get(slotKey(i, k, r)).q0()});
            return true;
         }
      }

      return false;
   }

   /** Whether a block is structurally free for a treasury's wall: in the room, no piece, off the doors' and stairs' clear places. */
   private boolean solid(int i, int k, int r, int x, int z) {
      return !this.pieces.containsKey(key(x, z, k)) && this.inRoom(i, k, r, x, z, false) && !this.clear.contains(key(x, z))
         && !(k == 0 && this.clearLow.contains(key(x, z))) && !this.clearAt.contains(key(x, z, k));
   }

   /**
    * The treasury (S4f1, the user's pick CR-32) in its box: a passage five wide down its middle (the way `keep` holds clear
    * between the lanes), a cross passage three wide from each iron door in its side walls, and along the passage's two sides
    * the vaults, up to five, each walled to the ceiling with an iron door onto the passage in a frame of chiselled stone and
    * a button either side (as `openings` makes them), a lantern on a chain inside; the treasurer's table at the passage's
    * head. A vault that does not fit whole (a stair, a tower) is left out; fewer than two fit: the old loot grid stays.
    */
   private void vaults(int i, int k, int r, int y) {
      Box box = this.boxes.get(slotKey(i, k, r));
      Map<Long, int[]> g = this.roomGrid(i, k, r);
      int[] bd = g.get(-1L);
      if (box == null || bd == null || bd[1] - bd[0] < 14 || bd[2] < 14) {
         return;
      }

      int lo = bd[0];
      int hi = bd[1];
      int rows = bd[2];
      int mid = (lo + hi) / 2;
      int plus = this.ahead[i];
      int minus = (plus + 2) % 4;
      // (The rows of the iron doors in the side walls, a cross passage three wide and a wall row either side.)
      // (Each side's own: in a slanting wing the two side walls' doors are at different rows.)
      List<int[]> fits = new ArrayList<>();
      for (int side = 0; side < 2; side++) {
         boolean[] blocked = new boolean[rows];
         blocked[0] = true;
         blocked[rows - 1] = true;
         for (int row = 0; row < rows; row++) {
            int[] c = g.get(gridKey(side == 0 ? lo : hi, row));
            if (c == null) {
               continue;
            }

            int[] w = WAYS[side == 0 ? minus : plus];
            int[] op = this.openings.get(key(c[0] + w[0], c[1] + w[1], k));
            if (op != null && op[0] == 0) {
               for (int d = -2; d <= 2; d++) {
                  if (row + d >= 0 && row + d < rows) {
                     blocked[row + d] = true;
                  }
               }
            }
         }

         // (The vaults in the runs of rows between: five to eight rows deep, a wall row between those in one run.)
         for (int a = 1; a < rows - 1; a++) {
            if (blocked[a]) {
               continue;
            }

            int b = a;
            while (b + 1 < rows && !blocked[b + 1]) {
               b++;
            }

            int len = b - a + 1;
            int n = Math.max(1, (len + 9) / 9);
            while (n > 1 && (len - (n - 1)) / n < 5) {
               n--;
            }

            int size = (len - (n - 1)) / n;
            for (int v = 0; v < n && size >= 5; v++) {
               int from = a + v * (size + 1);
               int to = v == n - 1 ? b : from + size - 1;
               if (this.vaultFits(i, k, r, g, side, from, to, lo, hi, mid)) {
                  fits.add(new int[]{side, from, to});
               }
            }

            a = b;
         }
      }

      fits.sort((p, q) -> p[1] != q[1] ? Integer.compare(p[1], q[1]) : Integer.compare(p[0], q[0]));

      if (fits.size() < 2) {
         return;
      }

      // (At most five, from the passage's head; the walls laid once where two vaults share one.)
      int top = this.c.floor + (k + 1) * STOREY;
      Set<Long> walls = new java.util.HashSet<>();
      List<int[]> laid = new ArrayList<>();
      for (int[] v : fits.subList(0, Math.min(5, fits.size()))) {
         int side = v[0];
         int from = v[1];
         int to = v[2];
         int wc = side == 0 ? mid - 3 : mid + 3;
         int inLo = side == 0 ? lo : mid + 4;
         int inHi = side == 0 ? mid - 4 : hi;
         int doorRow = (from + to) / 2;
         int toPassage = side == 0 ? plus : minus;
         for (int row = from - 1; row <= to + 1; row++) {
            for (int col = side == 0 ? lo : mid + 3; col <= (side == 0 ? mid - 3 : hi); col++) {
               boolean ring = row == from - 1 || row == to + 1 || col == wc;
               int[] q = g.get(gridKey(col, row));
               if (!ring || q == null || !walls.add(key(q[0], q[1]))) {
                  continue;
               }

               boolean doorway = col == wc && Math.abs(row - doorRow) <= 1;
               for (int h = 0; h < STOREY - 1; h++) {
                  Material m = Material.WALL;
                  int facing = -1;
                  if (doorway && h <= 2) {
                     m = Material.MARKER_LANDMARK;
                     if (row == doorRow && h < 2) {
                        m = h == 0 ? Material.DOOR_LOWER : Material.DOOR_UPPER;
                        facing = toPassage | Material.DOOR_IRON;
                     }
                  }

                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + h, q[1], m, Material.Shape.FULL, facing));
               }

               // (An iron door's buttons on the passage side of its frame.)
               if (doorway && row != doorRow) {
                  int[] w = WAYS[toPassage];
                  this.buttons.put(key(q[0] + w[0], q[1] + w[1], k), toPassage);
               }
            }
         }

         // A lantern on a chain in the vault's middle.
         int[] lamp = g.get(gridKey((inLo + inHi) / 2, doorRow));
         if (lamp != null) {
            this.put(lamp[0], lamp[1], k, new ChunkWork.Block(lamp[0], top - 1, lamp[1], Material.CHAIN));
            this.put(lamp[0], lamp[1], k, new ChunkWork.Block(lamp[0], top - 2, lamp[1], Material.CHAIN));
            this.put(lamp[0], lamp[1], k, new ChunkWork.Block(lamp[0], top - 3, lamp[1], Material.LANTERN_HANGING));
         }

         laid.add(new int[]{laid.size(), side, from, to, wc, inLo, inHi, doorRow});
      }

      this.vaulted.put(slotKey(i, k, r), laid);
      this.treasurer(i, k, r, g, mid, y);
      for (int[] v : laid) {
         this.dressVault(i, k, r, g, v, y);
      }

      // (Chandeliers down the passage, one every eight rows.)
      for (int row = 5; row < rows - 2; row += 8) {
         int[] q = g.get(gridKey(mid, row));
         if (q != null && this.inRoom(i, k, r, q[0], q[1], false)) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.CHAIN));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 2, q[1], Material.CHAIN));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 3, q[1], Material.LANTERN_HANGING));
         }
      }
   }

   /**
    * A vault's dress (S4f2, the user's pick CR-32), its kind by its number: 0 the coin room (heaps of gold blocks at the far
    * end, chests of gold along the side walls), 1 the regalia room (a gold pedestal and a stand in royal gold armour in a cage
    * of iron bars, a gold helmet and sword in frames on the far wall), 2 the gem room (emeralds, diamonds and amethyst in
    * frames on the far wall, chests along the sides), 3 the metal room (iron, copper and gold blocks stacked), 4 the records
    * room (shelves of ledgers, frames with maps and enchanted books, chests, a lectern). The way from the door stays clear.
    */
   private void dressVault(int i, int k, int r, Map<Long, int[]> g, int[] v, int y) {
      int side = v[1];
      int from = v[2];
      int to = v[3];
      int inLo = v[5];
      int inHi = v[6];
      int doorRow = v[7];
      int far = side == 0 ? inLo : inHi;
      int in = side == 0 ? 1 : -1;
      int intoWay = side == 0 ? this.ahead[i] : (this.ahead[i] + 2) % 4;
      int[] here = g.get(gridKey(far, doorRow));
      int[] next = g.get(gridKey(far, doorRow + 1));
      if (here == null || next == null) {
         return;
      }

      int rowPlus = nearest(next[0] - here[0], next[1] - here[1]);
      int rowMinus = (rowPlus + 2) % 4;
      int width = inHi - inLo + 1;
      switch (v[0] % 5) {
         case 0 -> {
            // The coin room.
            for (int row = from; row <= to; row++) {
               for (int d = 0; d < 3; d++) {
                  int h = 3 - d - (int)(hash(far, row, d) % 2);
                  for (int n = 0; n < h; n++) {
                     this.solidPut(i, k, r, g, far + in * d, row, y + n, Material.GILT);
                  }
               }
            }

            this.chest(i, k, r, g, far + in * 3, from, y, rowPlus);
            this.chest(i, k, r, g, far + in * 3, to, y, rowMinus);
            this.chest(i, k, r, g, far + in * 2, from, y, rowPlus);
            this.chest(i, k, r, g, far + in * 2, to, y, rowMinus);
         }
         case 1 -> {
            // The regalia room: a cage of bars round a gold pedestal and the royal armour, the crown in a frame.
            int cc = far + in;
            boolean cage = doorRow - 1 >= from && doorRow + 1 <= to;
            for (int dr = -1; dr <= 1 && cage; dr++) {
               for (int dc = -1; dc <= 1; dc++) {
                  int[] q = g.get(gridKey(cc + dc, doorRow + dr));
                  cage &= q != null && this.solid(i, k, r, q[0], q[1]);
               }
            }

            if (cage) {
               for (int dr = -1; dr <= 1; dr++) {
                  for (int dc = -1; dc <= 1; dc++) {
                     int[] q = g.get(gridKey(cc + dc, doorRow + dr));
                     if (dr == 0 && dc == 0) {
                        this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.GILT));
                        this.treasures.add(new ChunkWork.Thing(ChunkWork.Thing.STAND, q[0], y + 1, q[1], (intoWay + 2) % 4,
                           Showcase.item(Showcase.ARMOUR_ARMED, Showcase.GOLD)));
                     } else {
                        for (int h = 0; h < 3; h++) {
                           this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + h, q[1], Material.PORTCULLIS));
                        }
                     }
                  }
               }
            }

            int[] crown = g.get(gridKey(far, from));
            if (crown != null && this.solid(i, k, r, crown[0], crown[1])) {
               this.treasures.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, crown[0], y + 1, crown[1], intoWay, Showcase.item(Showcase.HELMET, Showcase.GOLD)));
            }

            int[] sword = g.get(gridKey(far, to));
            if (sword != null && this.solid(i, k, r, sword[0], sword[1])) {
               this.treasures.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, sword[0], y + 1, sword[1], intoWay, Showcase.item(Showcase.SWORD, Showcase.GOLD)));
            }
         }
         case 2 -> {
            // The gem room.
            for (int row = from; row <= to; row += 2) {
               int[] q = g.get(gridKey(far, row));
               if (q != null && this.solid(i, k, r, q[0], q[1])) {
                  int gem = Math.floorMod((int)hash(far, row, k), 4);
                  this.treasures.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, q[0], y + 1, q[1], intoWay,
                     Showcase.item(gem == 0 ? Showcase.DIAMOND_GEM : gem == 1 ? Showcase.AMETHYST : Showcase.EMERALD, 0)));
               }
            }

            for (int d = 1; d <= 3; d += 2) {
               this.chest(i, k, r, g, far + in * d, from, y, rowPlus);
               this.chest(i, k, r, g, far + in * d, to, y, rowMinus);
            }
         }
         case 3 -> {
            // The metal room: stacks of iron, copper and gold blocks, one to three high, along the far end and the side walls.
            Material[] metals = {Material.IRON_BLOCK, Material.ROOF_COPPER, Material.GILT};
            for (int row = from; row <= to; row++) {
               for (int d = 0; d < width - 3; d++) {
                  if (d > 0 && row != from && row != to) {
                     continue;
                  }

                  long hh = hash(far + d, row, 7);
                  int h = 1 + (int)(hh % 3);
                  for (int n = 0; n < h; n++) {
                     this.solidPut(i, k, r, g, far + in * d, row, y + n, metals[(int)((hh / 3 + n) % 3)]);
                  }
               }
            }
         }
         default -> {
            // The records room: shelves along the far wall two high, frames of maps and books beside them, chests, a lectern.
            for (int row = from; row <= to; row++) {
               this.solidPut(i, k, r, g, far, row, y, Material.BOOKSHELF);
               this.solidPut(i, k, r, g, far, row, y + 1, Material.BOOKSHELF);
            }

            for (int row = from + 1; row <= to - 1; row += 2) {
               int[] q = g.get(gridKey(far + in, row));
               if (q != null && this.solid(i, k, r, q[0], q[1])) {
                  this.treasures.add(new ChunkWork.Thing(ChunkWork.Thing.FRAME, q[0], y + 1, q[1], intoWay, Showcase.item(row % 4 == 1 ? Showcase.MAP : Showcase.BOOK, 0)));
               }
            }

            this.chest(i, k, r, g, far + in * 3, from, y, Material.LOOT_RECORDS << 2 | rowPlus);
            this.chest(i, k, r, g, far + in * 3, to, y, Material.LOOT_RECORDS << 2 | rowMinus);
            int[] desk = g.get(gridKey(far + in * 2, to));
            if (desk != null && this.solid(i, k, r, desk[0], desk[1])) {
               this.put(desk[0], desk[1], k, new ChunkWork.Block(desk[0], y, desk[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(8, rowMinus)));
            }
         }
      }
   }

   /**
    * A treasury chest (gold) at a column and row of a box, facing the way given, if the block is free; a facing over 3
    * carries its own loot tier (the records room's).
    */
   private void chest(int i, int k, int r, Map<Long, int[]> g, int col, int row, int y, int facing) {
      int[] q = g.get(gridKey(col, row));
      if (q != null && this.solid(i, k, r, q[0], q[1])) {
         this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.LOOT_CHEST, Material.Shape.FULL,
            facing > 3 ? facing : Material.LOOT_TREASURY << 2 | facing));
      }
   }

   /** One block of a vault's dress at a column and row and the height y: on a free place, or stacked on a heap already there. */
   private void solidPut(int i, int k, int r, Map<Long, int[]> g, int col, int row, int y, Material m) {
      int[] q = g.get(gridKey(col, row));
      if (q == null) {
         return;
      }

      boolean stacked = y > this.c.floor + k * STOREY + 1 && this.pieces.containsKey(key(q[0], q[1], k));
      if (stacked || this.solid(i, k, r, q[0], q[1])) {
         this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], m));
      }
   }

   /** Whether a vault's interior and its walls (rows from to to, a wall row either side, the passage's wall) fit whole on side 0 (left) or 1. */
   private boolean vaultFits(int i, int k, int r, Map<Long, int[]> g, int side, int from, int to, int lo, int hi, int mid) {
      if ((side == 0 ? mid - 4 - lo : hi - mid - 4) < 4) {
         return false;
      }

      for (int row = from - 1; row <= to + 1; row++) {
         for (int col = side == 0 ? lo : mid + 3; col <= (side == 0 ? mid - 3 : hi); col++) {
            int[] q = g.get(gridKey(col, row));
            if (q == null || !this.solid(i, k, r, q[0], q[1])) {
               return false;
            }
         }
      }

      return true;
   }

   /** The treasurer's table at the passage's head: a table three wide across it with a candle, a chair behind it, ledgers either side. */
   private void treasurer(int i, int k, int r, Map<Long, int[]> g, int mid, int y) {
      int row = 3;
      int[] next = g.get(gridKey(mid, row + 1));
      int[] here = g.get(gridKey(mid, row));
      if (next == null || here == null) {
         return;
      }

      int toward = nearest(next[0] - here[0], next[1] - here[1]);
      for (int col = mid - 1; col <= mid + 1; col++) {
         int[] q = g.get(gridKey(col, row));
         if (q == null || !this.free(i, k, r, q[0], q[1])) {
            continue;
         }

         this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TABLE));
         this.put(q[0], q[1], k, col == mid ? new ChunkWork.Block(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2)
            : new ChunkWork.Block(q[0], y + 1, q[1], Material.TABLE_TOP));
      }

      int[] chair = g.get(gridKey(mid, row - 1));
      if (chair != null && this.free(i, k, r, chair[0], chair[1])) {
         this.put(chair[0], chair[1], k, new ChunkWork.Block(chair[0], y, chair[1], Material.STAIR_WOOD, Material.Shape.STAIRS, (toward + 2) % 4));
      }

      for (int col : new int[]{mid - 2, mid + 2}) {
         int[] q = g.get(gridKey(col, 1));
         if (q != null && this.free(i, k, r, q[0], q[1])) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.BOOKSHELF));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.BOOKSHELF));
         }
      }
   }

   /** Whether a cross wall's block on floor k has a solar on either side. */
   private boolean solarBeside(int i, int k, double[] p) {
      int[] of = this.roomOf.get(i).get(k);
      for (int sl : new int[]{(int)p[2], (int)p[2] - 1}) {
         if (sl >= 0 && sl < of.length && this.kind(i, k, sl) == ROYAL_SITTING) {
            return true;
         }
      }

      return false;
   }

   /** The block at depth dd in from the first inner block at t along wing i's outer wall, or null. */
   private int[] solarCell(int i, int k, double t, int dd) {
      int[] b = this.wallCell(i, k, t);
      return b == null ? null : new int[]{b[0] + WAYS[this.inWay[i]][0] * dd, b[1] + WAYS[this.inWay[i]][1] * dd};
   }

   /** Whether a window looks out through the outer wall behind the inner block c (the windows' rule, as `mirror`'s). */
   private boolean glassBehind(int i, int[] c) {
      int ox = c[0] + WAYS[this.outWay[i]][0];
      int oz = c[1] + WAYS[this.outWay[i]][1];
      return this.s.looksOut(ox, oz) && Math.floorMod((int)Math.floor(this.runT(i, ox + 0.5, oz + 0.5)), 4) == 1;
   }

   /** Adds to `groups` a sitting group's place at row dT if its rows fit whole in the solar (shifted along it past a stair), at most two. */
   private void sitting(int i, int k, int r, double mid, double half, int dT, int reach, List<int[]> groups) {
      for (int shift : new int[]{0, 5, -5, 4, -4}) {
         boolean fits = dT >= 3 && groups.size() < 2 && Math.abs(shift) <= half - 2.0;
         for (int dd = dT - reach; dd <= dT + reach && fits; dd++) {
            for (int a : new int[]{-2, 0, 1}) {
               int[] q = this.solarCell(i, k, mid + shift + a, dd);
               fits = q != null && this.free(i, k, r, q[0], q[1]);
            }
         }

         if (fits) {
            groups.add(new int[]{dT, shift, reach});
            return;
         }
      }
   }

   /**
    * The bathhouse (S4g, the user's pick CR-16) in its box on the ground floor: a sunken pool in the middle, two deep but
    * for its edge; round it a ring edged with slabs and pillars every fourth block, arches between them (a haunch beside
    * each pillar, a lintel over); ribs across the pool from pillar to pillar under the ceiling, lanterns hanging from them
    * (the vault); wooden tubs (a cauldron of water clad in trapdoors) beyond the pool, ferns and flowers in pots at its
    * corners. False where no pool fits (the old one is laid then, `bath`).
    */
   private boolean bathhouse(int i, int k, int r, int y) {
      Map<Long, int[]> g = this.roomGrid(i, k, r);
      int[] bd = g.get(-1L);
      if (k != 0 || this.boxes.get(slotKey(i, k, r)) == null || bd == null || bd[0] > bd[1]) {
         return false;
      }

      int lo = bd[0];
      int hi = bd[1];
      int rows = bd[2];
      // (The pool 4m - 1 by 4n - 1, so its ring's corners fall on the pillars' rhythm; a walk two wide round the ring. As
      // big as the room allows, up to 19 by 27; a small castle's small room a small pool, none where none fits: PN-13, picks
      // "P12" "town pools".)
      int[] at = null;
      for (int n = Math.min(7, (rows - 5) / 4); n >= 1 && at == null; n--) {
         for (int m = Math.min(5, (hi - lo - 4) / 4); m >= 1 && at == null; m--) {
            for (int sr : new int[]{0, 2, -2, 4, -4, 6, -6}) {
               for (int sc : new int[]{0, 1, -1, 2, -2}) {
                  int c0 = (lo + hi - (4 * m - 2)) / 2 + sc;
                  int r0 = (rows - 1 - (4 * n - 2)) / 2 + sr;
                  int c1 = c0 + 4 * m - 2;
                  int r1 = r0 + 4 * n - 2;
                  if (at == null && c0 - 3 >= lo && c1 + 3 <= hi && r0 - 3 >= 0 && r1 + 3 <= rows - 1 && this.poolFits(i, k, r, g, c0, c1, r0, r1)) {
                     at = new int[]{c0, c1, r0, r1};
                  }
               }
            }
         }
      }

      if (at == null) {
         return false;
      }

      int c0 = at[0];
      int c1 = at[1];
      int r0 = at[2];
      int r1 = at[3];
      int plus = this.ahead[i];
      int minus = (plus + 2) % 4;
      int[] here = g.get(gridKey(c0, r0));
      int[] next = g.get(gridKey(c0, r0 + 1));
      int rowPlus = nearest(next[0] - here[0], next[1] - here[1]);
      int rowMinus = (rowPlus + 2) % 4;
      int top = y + STOREY - 2;
      for (int col = c0 - 1; col <= c1 + 1; col++) {
         for (int row = r0 - 1; row <= r1 + 1; row++) {
            int[] q = g.get(gridKey(col, row));
            this.vaulting.add(key(q[0], q[1], k));
            boolean ring = col == c0 - 1 || col == c1 + 1 || row == r0 - 1 || row == r1 + 1;
            if (!ring) {
               // The pool: two deep but for its edge, on a stone bed.
               boolean deep = col > c0 && col < c1 && row > r0 && row < r1;
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y - 1, q[1], Material.WATER));
               if (deep) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y - 2, q[1], Material.WATER));
               }

               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], deep ? y - 3 : y - 2, q[1], Material.STEP));
               continue;
            }

            boolean longSide = row == r0 - 1 || row == r1 + 1;
            boolean pillar = longSide && Math.floorMod(col - (c0 - 1), 4) == 0 || (col == c0 - 1 || col == c1 + 1) && Math.floorMod(row - (r0 - 1), 4) == 0;
            if (pillar) {
               for (int h = y; h <= top; h++) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], h, q[1], Material.WALL));
               }

               continue;
            }

            // The ring's edge of slabs, an arch over: a haunch beside each pillar (its thick side to it), a lintel.
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.STEP, Material.Shape.SLAB, -1));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top, q[1], Material.WALL));
            int before = longSide ? col - 1 - (c0 - 1) : row - 1 - (r0 - 1);
            int after = longSide ? col + 1 - (c0 - 1) : row + 1 - (r0 - 1);
            if (Math.floorMod(before, 4) == 0) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.WALL, Material.Shape.STAIRS_TOP, longSide ? minus : rowMinus));
            } else if (Math.floorMod(after, 4) == 0) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.WALL, Material.Shape.STAIRS_TOP, longSide ? plus : rowPlus));
            }
         }
      }

      // The ribs across the pool from each pillar to the one opposite, haunches at their feet, a lantern hanging from each.
      boolean ribbed = false;
      for (int col = c0 + 3; col < c1 + 1; col += 4) {
         ribbed = true;
         for (int row = r0; row <= r1; row++) {
            int[] q = g.get(gridKey(col, row));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top, q[1], Material.WALL));
            if (row == r0 || row == r1) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.WALL, Material.Shape.STAIRS_TOP, row == r0 ? rowMinus : rowPlus));
            } else if (row == (r0 + r1) / 2) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.LANTERN_HANGING));
            }
         }
      }

      for (int row = r0 + 3; row < r1 + 1; row += 4) {
         ribbed = true;
         for (int col = c0; col <= c1; col++) {
            int[] q = g.get(gridKey(col, row));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top, q[1], Material.WALL));
            if (col == c0 || col == c1) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.WALL, Material.Shape.STAIRS_TOP, col == c0 ? minus : plus));
            } else if (col == (c0 + c1) / 2 && Math.floorMod(col - c0 - 3, 4) != 0) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.LANTERN_HANGING));
            }
         }
      }

      if (!ribbed) {
         int[] q = g.get(gridKey((c0 + c1) / 2, (r0 + r1) / 2));
         this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top, q[1], Material.CHAIN));
         this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 1, q[1], Material.LANTERN_HANGING));
      }

      // Ferns and flowers in pots at the ring's corners, outside it.
      int pots = 0;
      for (int[] c : new int[][]{{c0 - 2, r0 - 2}, {c1 + 2, r0 - 2}, {c0 - 2, r1 + 2}, {c1 + 2, r1 + 2}}) {
         int[] q = g.get(gridKey(c[0], c[1]));
         if (q != null && this.free(i, k, r, q[0], q[1])) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], pots++ % 2 == 0 ? Material.FLOWER_POT : Material.GARDEN_PLANT));
         }
      }

      // The tubs beyond the pool's ends (or its sides), a walk between: at most four.
      List<int[]> tubs = new ArrayList<>();
      for (int tc = c0 + 1; tc <= c1 - 1; tc += 4) {
         tubs.add(new int[]{tc, r0 - 5});
         tubs.add(new int[]{tc, r1 + 5});
      }

      for (int tr = r0 + 1; tr <= r1 - 1; tr += 4) {
         tubs.add(new int[]{c0 - 5, tr});
         tubs.add(new int[]{c1 + 5, tr});
      }

      int laid = 0;
      int[] ways = {plus, minus, rowPlus, rowMinus};
      int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      for (int[] t : tubs) {
         int[] mid = g.get(gridKey(t[0], t[1]));
         boolean fits = laid < 4 && mid != null && this.free(i, k, r, mid[0], mid[1]);
         for (int w = 0; w < 4 && fits; w++) {
            int[] q = g.get(gridKey(t[0] + steps[w][0], t[1] + steps[w][1]));
            fits = q != null && this.free(i, k, r, q[0], q[1]);
         }

         if (!fits) {
            continue;
         }

         this.put(mid[0], mid[1], k, new ChunkWork.Block(mid[0], y, mid[1], Material.TROUGH));
         for (int w = 0; w < 4; w++) {
            int[] q = g.get(gridKey(t[0] + steps[w][0], t[1] + steps[w][1]));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.WINDOW_SHUTTER, Material.Shape.FULL, ways[w]));
         }

         laid++;
      }

      return true;
   }

   /**
    * Whether a block is free for a bathhouse's pool or its ring: in the room, clear of the doorways', stairs' and court
    * door's zones; the deep wing's middle way is not kept (the walk round the pool keeps the way through).
    */
   private boolean poolFree(int i, int k, int r, int x, int z) {
      double[] p = this.place(i, x + 0.5, z + 0.5);
      return !this.pieces.containsKey(key(x, z, k)) && this.inRoom(i, k, r, x, z, false) && !this.clear.contains(key(x, z))
         && !(k == 0 && this.clearLow.contains(key(x, z))) && !this.clearAt.contains(key(x, z, k))
         && !(k == 0 && !Double.isNaN(this.doorT[i]) && Math.abs(p[0] - this.doorT[i]) < 2.0);
   }

   /** Whether a bathhouse's pool (columns c0 to c1, rows r0 to r1) and its ring are free, and the walk round them in the room. */
   private boolean poolFits(int i, int k, int r, Map<Long, int[]> g, int c0, int c1, int r0, int r1) {
      for (int col = c0 - 2; col <= c1 + 2; col++) {
         for (int row = r0 - 2; row <= r1 + 2; row++) {
            int[] q = g.get(gridKey(col, row));
            boolean walk = col < c0 - 1 || col > c1 + 1 || row < r0 - 1 || row > r1 + 1;
            if (q == null || !walk && !this.poolFree(i, k, r, q[0], q[1])) {
               return false;
            }
         }
      }

      return true;
   }

   /**
    * The solar (S4e4, the user's pick CR-12), a sitting group on each lane of the room: a chess table (a table topped with
    * black and white carpet) with a chair at each end under chandeliers, a sofa of stairs either side facing it, all on a
    * bordered patterned rug in the lord's colour; against the outer wall a fireplace with a hood and two armchairs, seats in
    * the windows, a lectern between bookshelves at one end and a niche (a chest, a pot, bookshelves) at the other; beams
    * across the ceiling; a cat on the rug. The cross walls beside it are panelled in logs (`column`).
    */
   private void solar(int i, int k, int r, double mid, double half, int y) {
      if (half < 5.0) {
         return;
      }

      int toIn = this.inWay[i];
      int toOut = this.outWay[i];
      int plus = nearest(this.along[i][0], this.along[i][1]);
      int minus = (plus + 2) % 4;
      int beamAxis = toIn % 2 == 1 ? 1 : 2;
      int top = this.c.floor + (k + 1) * STOREY;
      int[] base = this.wallCell(i, k, mid);
      if (base == null) {
         return;
      }

      double d0 = this.place(i, base[0] + 0.5, base[1] + 0.5)[1];
      double[] lanes = this.lanes();
      // (The lanes through the doorways are kept clear: a sitting group goes six rows to either side of each, where its seven
      // rows fit whole; the first one, by the outer wall, has the hearth behind it.)
      // (Each {its row, its shift along the room, its reach: 3 with sofas either side, 2 a small one without}.)
      List<int[]> groups = new ArrayList<>();
      for (double lane : lanes) {
         for (int side = -1; side <= 1; side += 2) {
            this.sitting(i, k, r, mid, half, (int)Math.round(lane - d0) + 6 * side, 3, groups);
         }
      }

      // (A small room has no such place: a small group in the first rows that fit.)
      for (int dT = 3; dT < this.depth && groups.isEmpty(); dT++) {
         this.sitting(i, k, r, mid, half, dT, 2, groups);
      }

      for (int g = 0; g < groups.size(); g++) {
         int dT = groups.get(g)[0];
         double cen = mid + groups.get(g)[1];
         int reach = groups.get(g)[2];
         // The chess table, a chair at each end, chandeliers over them.
         int[] t0 = this.solarCell(i, k, cen - 1, dT);
         int[] t1 = this.solarCell(i, k, cen, dT);
         if (t0 != null && t1 != null && this.free(i, k, r, t0[0], t0[1]) && this.free(i, k, r, t1[0], t1[1])) {
            int[][] cells = {t0, t1};
            for (int n = 0; n < 2; n++) {
               int[] q = cells[n];
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TABLE));
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.TABLE_TOP));
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 2, q[1], Material.CARPET, Material.Shape.FULL, n == 0 ? 0 : 15));
            }

            for (int h = top - 3; h < top; h++) {
               this.put(t0[0], t0[1], k, new ChunkWork.Block(t0[0], h, t0[1], Material.CHAIN));
            }

            this.put(t0[0], t0[1], k, new ChunkWork.Block(t0[0], top - 4, t0[1], Material.LANTERN_HANGING));
            for (int end = 0; end < 2; end++) {
               int[] q = this.solarCell(i, k, end == 0 ? cen - 2 : cen + 1, dT);
               if (q != null && this.free(i, k, r, q[0], q[1])) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, end == 0 ? minus : plus));
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 2, q[1], Material.CHAIN));
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], top - 3, q[1], Material.LANTERN_HANGING));
               }
            }

            // The sofas either side, facing the table.
            for (int side = -1; side <= 1; side += 2) {
               int dd = dT + 3 * side;
               if (reach < 3 || dd < (g == 0 ? 2 : 1)) {
                  continue;
               }

               for (int a = -2; a <= 1; a++) {
                  int[] q = this.solarCell(i, k, cen + a, dd);
                  if (q != null && this.free(i, k, r, q[0], q[1])) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, side < 0 ? toOut : toIn));
                  }
               }
            }

            // A cat on the bare floor beside the rug (one to a room).
            for (int side = 2; side >= -3 && g == 0; side -= 5) {
               int[] cat = this.solarCell(i, k, cen + side, dT);
               if (cat != null && this.free(i, k, r, cat[0], cat[1])) {
                  this.cats.add(new int[]{cat[0], cat[1], k, y});
                  break;
               }
            }

            // The rug: a yellow border, the lord's colour and white in a lozenge pattern inside.
            for (int dd = dT - reach + 1; dd <= dT + reach - 1; dd++) {
               for (int a = -2; a <= 1; a++) {
                  int[] q = this.solarCell(i, k, cen + a, dd);
                  if (q == null || !this.free(i, k, r, q[0], q[1])) {
                     continue;
                  }

                  boolean border = dd == dT - reach + 1 || dd == dT + reach - 1 || a == -2 || a == 1;
                  int colour = border ? 4 : Math.floorMod(a + dd, 2) == 0 ? this.s.colour : 0;
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.CARPET, Material.Shape.FULL, colour));
               }
            }
         }
      }

      // The fireplace against the outer wall, off the windows: a hearth between two stone piers under a hood, an armchair each side.
      for (int o : new int[]{0, 1, -1, 2, -2, 3, -3}) {
         int[][] cs = {this.solarCell(i, k, mid + o - 1, 0), this.solarCell(i, k, mid + o, 0), this.solarCell(i, k, mid + o + 1, 0)};
         boolean fits = true;
         for (int[] q : cs) {
            fits &= q != null && this.free(i, k, r, q[0], q[1]) && !this.glassBehind(i, q);
         }

         if (!fits) {
            continue;
         }

         for (int n = 0; n < 3; n++) {
            int[] q = cs[n];
            if (n == 1) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.CAMPFIRE));
            } else {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.WALL));
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.WALL));
            }

            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 2, q[1], Material.WALL, Material.Shape.STAIRS_TOP, toOut));
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 3, q[1], Material.WALL));
         }

         for (int side = -1; side <= 1; side += 2) {
            int[] q = this.solarCell(i, k, mid + o + 2 * side, 1);
            if (q != null && this.free(i, k, r, q[0], q[1])) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, toIn));
            }
         }

         break;
      }

      // Seats in the windows, a stair with its back to the glass.
      for (int a = -(int)half + 1; a <= (int)half - 2; a++) {
         int[] q = this.solarCell(i, k, mid + a, 0);
         if (q != null && this.free(i, k, r, q[0], q[1]) && this.glassBehind(i, q)) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.STAIR_WOOD, Material.Shape.STAIRS, toOut));
         }
      }

      // The ends: a lectern between bookshelves at the plus end, a niche (a chest with a pot between bookshelves) at the other.
      for (int end = -1; end <= 1; end += 2) {
         int first = end * ((int)half - 3);
         for (int n = 0; n < 3; n++) {
            int[] q = this.solarCell(i, k, mid + first + end * n, 0);
            if (q == null || !this.free(i, k, r, q[0], q[1]) || this.glassBehind(i, q)) {
               continue;
            }

            if (n == 1) {
               this.put(q[0], q[1], k, end > 0 ? new ChunkWork.Block(q[0], y, q[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(8, toIn))
                  : new ChunkWork.Block(q[0], y, q[1], Material.CHEST, Material.Shape.FULL, toIn));
               if (end < 0) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.FLOWER_POT));
               }
            } else {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.BOOKSHELF));
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.BOOKSHELF));
            }
         }
      }

      // Beams across the ceiling along the depth, from the outer wall to the court wall (last: they reserve their columns).
      for (int a : new int[]{-4, 0, 4}) {
         if (Math.abs(a) > half - 1.5) {
            continue;
         }

         for (int dd = 0; dd < this.depth; dd++) {
            int[] q = this.solarCell(i, k, mid + a, dd);
            if (q != null && this.inRoom(i, k, r, q[0], q[1])) {
               this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + STOREY - 2, q[1], Material.BEAM, Material.Shape.FULL, beamAxis));
            }
         }
      }
   }

   /**
    * A dressing room's mirror (S4e3, the user's pick CR-11, "a mirror (a glass pane in a frame of stairs) and a bench"):
    * against the outer wall near the room's middle, off the windows: a stair under the pane, an upside-down one over it,
    * a bench before it.
    */
   private void mirror(int i, int k, int r, double t, int y) {
      for (double o : new double[]{0.0, 1.0, -1.0, 2.0, -2.0}) {
         int[] at = this.wallCell(i, k, t + o);
         if (at == null) {
            continue;
         }

         int bx = at[0] + WAYS[this.inWay[i]][0];
         int bz = at[1] + WAYS[this.inWay[i]][1];
         int ox = at[0] + WAYS[this.outWay[i]][0];
         int oz = at[1] + WAYS[this.outWay[i]][1];
         boolean glass = this.s.looksOut(ox, oz) && Math.floorMod((int)Math.floor(this.runT(i, ox + 0.5, oz + 0.5)), 4) == 1;
         if (glass || !this.free(i, k, r, at[0], at[1]) || !this.free(i, k, r, bx, bz)) {
            continue;
         }

         this.put(at[0], at[1], k, new ChunkWork.Block(at[0], y, at[1], Material.STAIR_WOOD, Material.Shape.STAIRS, this.outWay[i]));
         this.put(at[0], at[1], k, new ChunkWork.Block(at[0], y + 1, at[1], Material.WINDOW));
         this.put(at[0], at[1], k, new ChunkWork.Block(at[0], y + 2, at[1], Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, this.outWay[i]));
         this.put(bx, bz, k, new ChunkWork.Block(bx, y, bz, Material.STAIR_WOOD, Material.Shape.STAIRS, this.inWay[i]));
         return;
      }
   }

   /**
    * The user's bunk bed (0z.26, Bunk) against wing i's outer wall near t in room r (the servants' dormitory), the block
    * past its foot left free; false where none fits.
    */
   private boolean bunk(int i, int k, int r, double t, int y) {
      int in = this.inWay[i];
      for (double o : new double[]{0.0, 1.0, -1.0}) {
         int[] wall = this.wallCell(i, k, t + o);
         if (wall == null) {
            continue;
         }

         boolean fits = true;
         for (int d = 0; d <= 4 && fits; d++) {
            int[] q = Bunk.at(wall[0], wall[1], in, d);
            fits = this.free(i, k, r, q[0], q[1]);
         }

         if (fits) {
            for (ChunkWork.Block b : Bunk.blocks(wall[0], wall[1], y, in)) {
               this.put(b.x(), b.z(), k, b);
            }

            // (The block past its foot kept empty: no barrel along the wall across from it closes the way.)
            int[] past = Bunk.at(wall[0], wall[1], in, 4);
            this.pieces.computeIfAbsent(key(past[0], past[1], k), q -> new ArrayList<>());

            return true;
         }
      }

      return false;
   }

   /**
    * The barracks' bunks (0z.26c): up to six of the user's bunks against any of the room's walls, the outer wall's first,
    * then nearest the room's middle, side by side in rows; the block past each foot free, so the room stays walkable.
    */
   private void barracksBunks(int i, int k, int r, int y) {
      double[] reach = this.c.reach();
      List<int[]> spots = new ArrayList<>();
      double[] mid = {0.0, 0.0};
      int cells = 0;
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (!this.inRoom(i, k, r, x, z, false)) {
               continue;
            }

            mid[0] += x;
            mid[1] += z;
            cells++;
            for (int in = 0; in < 4; in++) {
               if (!this.inRoom(i, k, r, x - WAYS[in][0], z - WAYS[in][1], false)) {
                  spots.add(new int[]{x, z, in});
               }
            }
         }
      }

      if (cells == 0) {
         return;
      }

      double mx = mid[0] / cells;
      double mz = mid[1] / cells;
      int out = this.inWay[i];
      spots.sort(java.util.Comparator.comparingDouble(q -> (q[2] == out ? 0.0 : 100.0) + Fast.hypot(q[0] - mx, q[1] - mz)));
      int laid = 0;
      for (int[] q : spots) {
         if (laid >= 6) {
            break;
         }

         boolean fits = true;
         for (int d = 0; d <= 4 && fits; d++) {
            int[] c = Bunk.at(q[0], q[1], q[2], d);
            fits = this.free(i, k, r, c[0], c[1]);
         }

         if (!fits) {
            continue;
         }

         for (ChunkWork.Block b : Bunk.blocks(q[0], q[1], y, q[2])) {
            this.put(b.x(), b.z(), k, b);
         }

         // (The block past its foot kept empty: the bunks side by side, a dormitory's row, their feet on a clear way.)
         int[] past = Bunk.at(q[0], q[1], q[2], 4);
         this.pieces.computeIfAbsent(key(past[0], past[1], k), w -> new ArrayList<>());

         laid++;
      }
   }

   /** A bed (or two side by side) against wing i's outer wall near t in room r: its head to the wall. */
   private void bed(int i, int k, int r, double t, boolean wide, int colour, boolean chests, int y) {
      int in = this.inWay[i];
      int side = (in + 1) % 4;
      if (chests && this.greatBed(i, k, r, t, colour, y)) {
         return;
      }

      for (double o : new double[]{0.0, 2.0, -2.0, 4.0, -4.0}) {
         int[] head = this.wallCell(i, k, t + o);
         if (head == null) {
            continue;
         }

         List<int[]> cells = new ArrayList<>();
         for (int b = 0; b < (wide ? 2 : 1); b++) {
            int hx = head[0] + WAYS[side][0] * b;
            int hz = head[1] + WAYS[side][1] * b;
            cells.add(new int[]{hx, hz, 1});
            cells.add(new int[]{hx + WAYS[in][0], hz + WAYS[in][1], 0});
         }

         boolean fits = true;
         for (int[] q : cells) {
            fits &= this.free(i, k, r, q[0], q[1]);
         }

         if (!fits) {
            continue;
         }

         for (int[] q : cells) {
            this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], q[2] == 1 ? Material.BED_HEAD : Material.BED_FOOT, Material.Shape.FULL,
               colour << 2 | this.outWay[i]));
         }

         // (The royal bed's chests either side, a candle on each.)
         if (chests) {
            int far = wide ? 2 : 1;
            int[][] beside = {{head[0] - WAYS[side][0], head[1] - WAYS[side][1]}, {head[0] + WAYS[side][0] * far, head[1] + WAYS[side][1] * far}};
            for (int[] q : beside) {
               if (this.free(i, k, r, q[0], q[1])) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.CHEST, Material.Shape.FULL, in));
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 3));
               }
            }
         }

         return;
      }
   }

   /**
    * The royal great bed (PN-14, picks "P12": bigger, built of blocks, only for show) against wing i's outer wall near t: a
    * mattress of white wool 3 across and 4 long (TENT_CLOTH is dyed wool by its facing), a quilt in `colour` over all but
    * the pillows' row, curtains over its foot; where there is floor a night table with a candle either side of its head, a
    * post either side of its foot and a slab canopy over it; a chest of jewels at its foot. False where it does not fit.
    */
   private boolean greatBed(int i, int k, int r, double t, int colour, int y) {
      int in = this.inWay[i];
      int side = (in + 1) % 4;
      for (double o : new double[]{0.0, 1.0, -1.0, 2.0, -2.0, 3.0, -3.0}) {
         int[] head = this.wallCell(i, k, t + o);
         if (head == null) {
            continue;
         }

         boolean fits = true;
         for (int b = -1; b <= 1 && fits; b++) {
            for (int d = 0; d <= 4 && fits; d++) {
               int[] q = this.bedCell(head, side, in, b, d);
               fits = (d < 4 || b == 0) && this.free(i, k, r, q[0], q[1]) || d == 4 && b != 0;
            }
         }

         if (!fits) {
            continue;
         }

         for (int b = -2; b <= 2; b++) {
            for (int d = 0; d <= 4; d++) {
               int[] q = this.bedCell(head, side, in, b, d);
               boolean bed = Math.abs(b) <= 1 && d <= 3;
               if (!bed && !this.free(i, k, r, q[0], q[1])) {
                  continue;
               }

               if (bed) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TENT_CLOTH, Material.Shape.FULL, 0));
                  if (d > 0) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.CARPET, Material.Shape.FULL, colour));
                  }

                  if (d == 3) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 2, q[1], Material.WINDOW_SHUTTER, Material.Shape.FULL, in));
                  }
               } else if (d == 0) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.TABLE));
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + 1, q[1], Material.CANDLE, Material.Shape.FULL, 2));
               } else if (d == 3) {
                  for (int h = 0; h < 3; h++) {
                     this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y + h, q[1], Material.LAMP_PILLAR));
                  }
               } else if (d == 4 && b == 0) {
                  this.put(q[0], q[1], k, new ChunkWork.Block(q[0], y, q[1], Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_TREASURY << 2 | in));
               }

               if (d <= 3) {
                  boolean corner = Math.abs(b) == 2 && (d == 0 || d == 3);
                  this.put(q[0], q[1], k, corner ? new ChunkWork.Block(q[0], y + 3, q[1], Material.GILT)
                     : new ChunkWork.Block(q[0], y + 3, q[1], Material.STEP_WOOD, Material.Shape.SLAB, -1));
               }
            }
         }

         return true;
      }

      return false;
   }

   /** The block b along the wall and d out from it of a bed whose head's middle is at `head`. */
   private int[] bedCell(int[] head, int side, int in, int b, int d) {
      return new int[]{head[0] + WAYS[side][0] * b + WAYS[in][0] * d, head[1] + WAYS[side][1] * b + WAYS[in][1] * d};
   }

   /** The dais's steps at a depth: three high by the wall, two, one. */
   private static int dais(double depth) {
      return depth < 2.0 ? 2 : depth < 3.0 ? 1 : 0;
   }

   /** The throne: on its dais against the outer wall nearest the hall's middle, facing the court door, a banner over it. */
   private void throne(int i, int k) {
      // (The hall's middle first, then a block either way at a time: its middle is often the stair's or a tower's door.)
      for (int step = 0; step <= 2 * (int)(this.length[i] / 2.0 - 3.0); step++) {
         double o = (step + 1) / 2 * (step % 2 == 1 ? 1.0 : -1.0);
         int[] seat = this.wallCell(i, k, this.length[i] / 2.0 + o);
         if (seat == null || this.open(seat[0], seat[1]) || this.s.onStair(i, seat[0], seat[1])) {
            continue;
         }

         int y = this.c.floor + k * STOREY + 1;
         int up = dais(this.place(i, seat[0] + 0.5, seat[1] + 0.5)[1]);
         for (int h = 0; h <= up; h++) {
            this.put(seat[0], seat[1], k, new ChunkWork.Block(seat[0], y + h, seat[1], Material.STEP));
         }

         this.put(seat[0], seat[1], k, new ChunkWork.Block(seat[0], y + up + 1, seat[1], Material.STAIR, Material.Shape.STAIRS, this.outWay[i]));
         this.put(seat[0], seat[1], k, new ChunkWork.Block(seat[0], y + up + 3, seat[1], Material.WALL_BANNER, Material.Shape.FULL,
            (this.c.capital ? PURPLE : RED) << 2 | this.inWay[i]));
         return;
      }
   }

   /**
    * The two-floor throne hall's throne (S4d): on its middle line the first block in from the outer wall, or from a flanking
    * tower standing behind the dais, on the dais's top facing the court door, the lord's banner on the wall over it.
    */
   private void hallSeat(int i, int y) {
      int[] at = this.firstIn(i, this.hallMid);
      if (at == null) {
         return;
      }

      this.seat = new int[]{at[0], at[1], this.hallRow(i, this.place(i, at[0] + 0.5, at[1] + 0.5))};
      this.chair(at[0], at[1], y, Material.STAIR, this.outWay[i]);
      this.put(at[0], at[1], 0, new ChunkWork.Block(at[0], y + this.daisUp + 3, at[1], Material.WALL_BANNER, Material.Shape.FULL, this.s.colour << 2 | this.inWay[i]));
      // (The canopy's back over it: `stateHall` lays the rest.)
      this.put(at[0], at[1], 0, new ChunkWork.Block(at[0], y + this.daisUp + 4, at[1], Material.WALL_DARK));
      // Its arms either side, gold in a capital, dark stone elsewhere.
      int plus = this.ahead[i];
      for (int f : new int[]{plus, (plus + 2) % 4}) {
         int ax = at[0] + WAYS[f][0];
         int az = at[1] + WAYS[f][1];
         if (this.s.wing(ax, az) == i && this.s.cell(ax, az) == 2 && this.c.towerAt(ax + 0.5, az + 0.5) == null) {
            this.chair(ax, az, y, this.c.capital ? Material.GILT : Material.WALL_DARK, -1);
         }
      }

      // (The queen's seat two along, of wood, where the platform reaches it: CR-01 c, "the queen's seat beside it".)
      int[] q = this.firstIn(i, this.hallMid + 2.0);
      if (q != null && !this.pieces.containsKey(key(q[0], q[1], 0)) && this.hallRow(i, this.place(i, q[0] + 0.5, q[1] + 0.5)) <= this.seat[2] + 1) {
         this.chair(q[0], q[1], y, Material.STAIR_WOOD, this.outWay[i]);
      }
   }

   /** The two-floor throne hall's throne {x, z, its depth in from the outer side}, or null (the workbench's close look). */
   int[] throneSeat() {
      return this.seat;
   }

   /**
    * On wing i's line t along its run (square to the world: `place`), the first free block in from the outer wall (or a tower
    * standing behind it), straight across the world's grid, or null.
    */
   private int[] firstIn(int i, double t) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      int[] in = WAYS[this.across(i)];
      double u = t / this.dot[i];
      for (double dd = -2.0; dd < this.depth; dd += 0.5) {
         int x = (int)Math.floor(w.a()[0] + this.along[i][0] * u + in[0] * dd);
         int z = (int)Math.floor(w.a()[1] + this.along[i][1] * u + in[1] * dd);
         if (this.s.wing(x, z) == i && this.s.cell(x, z) == 2 && this.c.towerAt(x + 0.5, z + 0.5) == null && !this.s.onStair(i, x, z)
            && this.boxPart(i, 0, this.place(i, x + 0.5, z + 0.5)) <= 0) {
            return new int[]{x, z};
         }
      }

      return null;
   }

   /** A seat on the throne hall's dais: the platform's blocks under it, its back to the outer wall (a whole block: facing -1). */
   private void chair(int x, int z, int y, Material m, int facing) {
      for (int h = 0; h < this.daisUp; h++) {
         this.put(x, z, 0, new ChunkWork.Block(x, y + h, z, Material.STEP));
      }

      this.put(x, z, 0, facing < 0 ? new ChunkWork.Block(x, y + this.daisUp, z, m) : new ChunkWork.Block(x, y + this.daisUp, z, m, Material.Shape.STAIRS, facing));
   }

   // ---- A wing's inner column, every floor ----

   /**
    * An inner column of wing i: on each floor a room's wall, a doorway's lintel, or its furniture. Its stair's place only
    * over the ground floor (where the flights down start), and there a room's wall but no furniture: the wings' flights up
    * are gone, and the rooms' walls had stopped short of the place (1b.11).
    */
   void column(int i, int x, int z, List<ChunkWork.Block> out) {
      boolean stairPlace = this.s.onStair(i, x, z);
      double[] p = this.place(i, x + 0.5, z + 0.5);
      // The wall beside it on every floor (the wing's own, another wing's, a tower's), and if it has a window; a room's wall
      // beside it on the floors cut into rooms (by floor: the rooms differ, 0x.6).
      int fixed = -1;
      boolean window = false;
      for (int w = 0; w < 4; w++) {
         int nx = x + WAYS[w][0];
         int nz = z + WAYS[w][1];
         int j = this.s.wing(nx, nz);
         if ((j != i || this.s.cell(nx, nz) == 1 || this.c.towerAt(nx + 0.5, nz + 0.5) != null) && fixed < 0) {
            fixed = w;
            window = j == i && this.s.looksOut(nx, nz) && Math.floorMod((int)Math.floor(this.runT(i, nx + 0.5, nz + 0.5)), 4) == 1;
         }
      }

      // (The outer part's floors are fewer, and on a step the inner part's wall stands over them: 0x.45.)
      for (int k = stairPlace ? 1 : 0; k < this.s.roomStoreys(i, x, z); k++) {
         int y = this.c.floor + k * STOREY + 1;
         // (A frame beside a door in a slanting wall between wings, 1b.10: chiselled stone as high as the door's lintel.)
         int[] slant = this.s.slantDoor(x, z, k);
         if (slant != null && slant[0] == 2) {
            for (int h = 0; h < STOREY - 1; h++) {
               out.add(new ChunkWork.Block(x, y + h, z, h <= 2 ? Material.MARKER_LANDMARK : Material.WALL));
            }

            continue;
         }

         boolean cut = !this.whole(i, k);
         int line = this.noWall(i, k, x, z, p) ? 0 : this.line(i, k, p);
         // (A shut end room's walls whole, PN-6: no doorway, nor a gap where a stair's or a door's clear zone crosses them.)
         boolean shutWall = cut && this.line(i, k, p) > 0 && (this.shut(i, k, (int)p[2]) > 0 || this.shut(i, k, (int)p[2] - 1) > 0);
         line = shutWall ? 1 : line;
         int beside = -1;
         for (int w = 0; w < 4 && cut && fixed < 0; w++) {
            int nx = x + WAYS[w][0];
            int nz = z + WAYS[w][1];
            double[] np = this.place(i, nx + 0.5, nz + 0.5);
            if (beside < 0 && this.s.wing(nx, nz) == i && !this.noWall(i, k, nx, nz, np) && (this.line(i, k, np) == 1 || this.arcade(i, k, np) == 0 || this.solidArch(i, k, np) == 1)) {
               beside = w;
            }
         }

         // (A solid castle's arcade between rooms: the pillar, else the arch over the open floor, kept clear zones too.)
         int arch = this.solidArch(i, k, p);
         if (arch > 0) {
            boolean pillar = arch == 1 && !this.open(x, z, k);
            for (int h = pillar ? 0 : arch >= 3 ? STOREY - 3 : STOREY - 2; h < STOREY - 1; h++) {
               out.add(h == STOREY - 3 && !pillar ? new ChunkWork.Block(x, y + h, z, Material.WALL, Material.Shape.STAIRS_TOP,
                  arch == 3 ? this.outWay[i] : this.inWay[i]) : new ChunkWork.Block(x, y + h, z, Material.WALL));
            }

            continue;
         }

         int[] opening = cut && line > 0 && !shutWall ? this.openings.get(key(x, z, k)) : null;
         if (opening != null) {
            // (A doorway's block by its role, S4b: a door, its frame, an archway's middle or side, a spare one walled up.)
            int role = opening[0];
            int open = role == 2 ? 3 : role == 3 ? 2 : 0;
            for (int h = open; h < STOREY - 1; h++) {
               Material m = role == 1 && h <= 2 || role == 0 && h == 2 ? Material.MARKER_LANDMARK : Material.WALL;
               if (role == 0 && h < 2) {
                  out.add(new ChunkWork.Block(x, y + h, z, h == 0 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, opening[1]));
               } else if (role == 3 && h == 2) {
                  out.add(new ChunkWork.Block(x, y + h, z, Material.WALL, Material.Shape.STAIRS_TOP, opening[1]));
               } else {
                  out.add(new ChunkWork.Block(x, y + h, z, m));
               }
            }

            continue;
         }

         if (cut && line == 1) {
            // (Beside the king's and queen's chamber, S4e2, CR-10: pilasters every fourth row between pale panels, a dark
            // skirting and cornice.)
            int panel = this.chamberRow(i, k, p);
            boolean solar = panel < 0 && this.solarBeside(i, k, p);
            int lying = this.inWay[i] % 2 == 1 ? 1 : 2;
            for (int h = 0; h < STOREY - 1; h++) {
               if (solar) {
                  // (Beside a solar, CR-12: panelled in stripped logs lying along the wall, a dark skirting and cornice, a post every fourth block.)
                  boolean post = Math.floorMod((int)Math.floor(p[1]), 4) == 0;
                  out.add(h == 0 || h == STOREY - 2 ? new ChunkWork.Block(x, y + h, z, Material.WALL_DARK)
                     : post ? new ChunkWork.Block(x, y + h, z, Material.HOUSE_POST)
                     : new ChunkWork.Block(x, y + h, z, Material.BEAM, Material.Shape.FULL, lying));
                  continue;
               }

               Material m = panel < 0 ? Material.WALL : h == 0 || h == STOREY - 2 || Math.floorMod(panel, 4) == 0 ? Material.WALL_DARK : Material.PLASTER;
               out.add(new ChunkWork.Block(x, y + h, z, m));
            }

            continue;
         }

         if (cut && line == 2) {
            for (int h = 3; h < STOREY - 1; h++) {
               out.add(new ChunkWork.Block(x, y + h, z, Material.WALL));
            }

            continue;
         }

         // A major room's end lines (R5): arcades, a pillar every fourth block (the throne hall's two floors high), arches between
         // (a haunch beside each pillar, a lintel over); clear of furniture but the throne hall's dais.
         int arc = cut ? this.arcade(i, k, p) : -1;
         boolean hall = this.throneAt(i, k, p);
         if (arc == 0) {
            for (int h = 0; h < (hall ? (k == 0 ? 2 * STOREY - 1 : 0) : STOREY - 1); h++) {
               out.add(new ChunkWork.Block(x, y + h, z, Material.WALL));
            }

            continue;
         }

         if (arc > 0 && !hall) {
            if (arc != 2) {
               out.add(new ChunkWork.Block(x, y + STOREY - 3, z, Material.WALL, Material.Shape.STAIRS_TOP, arc == 1 ? (this.ahead[i] + 2) % 4 : this.ahead[i]));
            }

            out.add(new ChunkWork.Block(x, y + STOREY - 2, z, Material.WALL));
            continue;
         }

         Integer button = this.buttons.get(key(x, z, k));
         if (button != null) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.BUTTON, Material.Shape.FULL, button));
         }

         // (A shut end room, PN-6: filled solid, or a hidden room's cobwebs round its chest and ladder hole.)
         int shut = cut && line == 0 ? this.shut(i, k, (int)p[2]) : 0;
         if (shut == 1) {
            for (int h = 0; h < STOREY - 1; h++) {
               out.add(new ChunkWork.Block(x, y + h, z, Material.WALL));
            }

            continue;
         }

         List<ChunkWork.Block> piece = this.pieces.get(key(x, z, k));
         if (piece != null) {
            out.addAll(piece);
            continue;
         }

         if (shut == 2) {
            long hh = hash(x, z, k);
            boolean edge = fixed >= 0 || beside >= 0;
            if (!this.shutHoles.contains(key(x, z, k)) && edge && hh % 3 == 0) {
               out.add(new ChunkWork.Block(x, y + STOREY - 2, z, Material.COBWEB));
            }

            if (!this.shutHoles.contains(key(x, z, k)) && edge && hh % 5 == 1) {
               out.add(new ChunkWork.Block(x, y, z, Material.COBWEB));
            }

            continue;
         }

         if (stairPlace) {
            continue;
         }

         int wall = fixed >= 0 ? fixed : cut ? beside : -1;
         this.furnish(i, k, x, z, y, p, wall, fixed >= 0 && window, out);
      }

      int[] a = this.attic.get(key(x, z, 0));
      if (a != null) {
         this.atticColumn(x, z, a, out);
      }
   }

   /** The furniture on floor k of an inner block (its floor's top at y), by its room's kind. */
   private void furnish(int i, int k, int x, int z, int y, double[] p, int wall, boolean window, List<ChunkWork.Block> out) {
      int kind = this.kind(i, k, (int)p[2]);
      boolean keep = this.keep(i, k, x, z, p);
      int into = wall >= 0 ? (wall + 2) % 4 : this.inWay[i];
      long h = hash(x, z, k);
      double along = p[0] - this.middle(i, k, p);
      // (In a major room's box its depth counted in its rows from its outer end, square to the world: its furniture in
      // straight rows, R2.)
      Box b = this.boxes.get(slotKey(i, k, (int)p[2]));
      double[] f = b == null ? p : new double[]{p[0], p[5] - b.q0() + 1.5, p[2], p[3], p[4], p[5]};
      switch (kind) {
         case THRONE -> {
            if (this.throneAt(i, k, p)) {
               this.stateHall(i, k, x, z, y, p, wall, out);
            } else {
               this.throneHall(x, z, y, p, along, wall, into, keep, window, out);
            }
         }
         case ROYAL_BED -> {
            if (this.royal.containsKey(slotKey(i, k, this.roomOf.get(i).get(k)[Math.min((int)p[2], this.roomOf.get(i).get(k).length - 1)]))) {
               this.chamber(i, k, x, z, y, p, wall, into, keep, window, out);
            } else if (!keep && f[1] < 7.0 && Math.abs(along) < 4.0 && wall < 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, PURPLE));
            } else {
               this.alongWalls(kind, x, z, y, f, wall, into, keep, window, h, out);
            }
         }
         case BATH -> {
            // (A bathhouse laid round its pool (S4g) has only its walls' basins, plants and lanterns here; the rest is `bathhouse`'s.)
            int[] of = this.roomOf.get(i).get(k);
            if (this.bathed.contains(slotKey(i, k, of[Math.min((int)p[2], of.length - 1)]))) {
               this.alongWalls(kind, x, z, y, f, wall, into, keep, window, h, out);
            } else {
               this.bath(k, x, z, y, f, along, wall, into, keep, window, h, out);
            }
         }
         case TREASURY -> {
            // (A treasury laid out in vaults (S4f) has none of the loot grid; its rooms are dressed in `vaults`.)
            int[] of = this.roomOf.get(i).get(k);
            if (!this.vaulted.containsKey(slotKey(i, k, of[Math.min((int)p[2], of.length - 1)]))) {
               this.alongWalls(kind, x, z, y, f, wall, into, keep, window, h, out);
            }
         }
         case GREAT_HALL -> this.greatHall(i, k, x, z, y, f, along, wall, into, keep, window, out);
         case CHAPEL -> this.chapel(i, x, z, y, f, along, wall, into, keep, window, h, out);
         default -> {
            int[] of = this.roomOf.get(i).get(k);
            if (k == 0 && this.entries.contains(slotKey(i, 0, of[Math.min((int)p[2], of.length - 1)]))) {
               this.entrance(i, x, z, y, f, wall, keep, window, out);
            } else {
               this.alongWalls(kind, x, z, y, f, wall, into, keep, window, h, out);
            }
         }
      }
   }

   /**
    * The garrison's barracks (the user's pick 0z.26c: the guardrooms are the entrance rooms, kept clear by 0z.6): the guest
    * or store room on the front wing's first floor with the most free floor (off the ways through) becomes the barracks;
    * where that has too little for its bunks (ROOMY_BARRACKS), the roomiest such room on any upper floor.
    */
   private void barracks() {
      int front = this.s.frontWing();
      int[] best = null;
      int most = 0;
      for (int pass = 0; pass < 2 && (best == null || most < ROOMY_BARRACKS); pass++) {
         for (int i = 0; i < this.n; i++) {
            if (pass == 0 && i != front) {
               continue;
            }

            for (int k = 1; k < this.storeys(i); k++) {
               if (pass == 0 && k != 1) {
                  continue;
               }

               int[] list = this.kinds.get(i).get(k);
               int[] of = this.roomOf.get(i).get(k);
               for (int r = 0; r < list.length; r++) {
                  if (of[r] != r || list[r] != GUEST && list[r] != STORES || this.shut(i, k, r) > 0) {
                     continue;
                  }

                  int got = this.freeFloor(i, k, r);
                  if (got > most) {
                     most = got;
                     best = new int[]{i, k, r};
                  }
               }
            }
         }
      }

      if (best == null) {
         return;
      }

      int[] list = this.kinds.get(best[0]).get(best[1]);
      int[] of = this.roomOf.get(best[0]).get(best[1]);
      for (int q = 0; q < list.length; q++) {
         if (of[q] == best[2]) {
            list[q] = BARRACKS;
         }
      }
   }

   /** Free floor (off the ways through) a barracks wants: room for about four bunks with their gaps. */
   private static final int ROOMY_BARRACKS = 40;

   /** The blocks of room r of wing i's floor k free for furniture (in the room, off its ways through). */
   private int freeFloor(int i, int k, int r) {
      double[] reach = this.c.reach();
      int got = 0;
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            got += this.free(i, k, r, x, z) ? 1 : 0;
         }
      }

      return got;
   }

   /** Finds the entrance rooms (`entries`). */
   private void entries() {
      int i = this.s.frontWing();
      if (!this.c.solid || i < 0) {
         return;
      }

      int[] of = this.roomOf.get(i).get(0);
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (this.s.wing(x, z) != i) {
               continue;
            }

            int[] f = this.s.framePlace(x, z);
            boolean by = f[1] >= 1 && f[1] <= 2 && f[0] >= -2 && f[0] <= 1;
            for (int[] w : WAYS) {
               by |= this.s.inHall(x + w[0], z + w[1]);
            }

            int r = of[Math.min((int)this.place(i, x + 0.5, z + 0.5)[2], of.length - 1)];
            if (this.inRoom(i, 0, r, x, z, false) && this.kind(i, 0, r) == GUARDROOM) {
               this.entries.add(slotKey(i, 0, r));
               if (by) {
                  this.entryDoor.add(slotKey(i, 0, r));
               }
            }
         }
      }
   }

   /** A block's place along the wall on way `wall` (0 north to 3 west) in wing i: along the run, or across it at an end wall. */
   private int alongWall(int i, double[] p, int wall) {
      return (int)Math.floor(wall % 2 == this.ahead[i] % 2 ? p[1] : p[0]);
   }

   /**
    * An entrance room's floor (0z.6): a red runner from the front door straight back, and by its walls, in sixes, a bench
    * three long under a painting (`entryPaintings`) and a potted plant; nothing before a window or by the door.
    */
   private void entrance(int i, int x, int z, int y, double[] p, int wall, boolean keep, boolean window, List<ChunkWork.Block> out) {
      int[] f = this.s.framePlace(x, z);
      int[] of = this.roomOf.get(i).get(0);
      if (f[0] >= -1 && f[0] <= 0 && this.entryDoor.contains(slotKey(i, 0, of[Math.min((int)p[2], of.length - 1)]))) {
         out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, RED));
         return;
      }

      if (wall < 0 || keep || window || f[1] <= 3 && f[0] >= -4 && f[0] <= 3) {
         return;
      }

      int m = Math.floorMod(this.alongWall(i, p, wall), 6);
      if (m >= 2 && m <= 4) {
         out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, wall));
      } else if (m == 0) {
         out.add(new ChunkWork.Block(x, y, z, Material.FLOWER_POT));
      }
   }

   /**
    * An entrance room's paintings (0z.6): one over each bench's middle (`entrance`), two blocks over the floor, where the
    * castle's built wall is bare and two blocks high there and nothing stands before it.
    */
   List<ChunkWork.Thing> entryPaintings(List<ChunkWork.Block> all) {
      Map<Long, Material> at = new HashMap<>();
      for (ChunkWork.Block b : all) {
         at.put(this.key3(b.x(), b.y(), b.z()), b.material());
      }

      List<ChunkWork.Thing> got = new ArrayList<>();
      int i = this.s.frontWing();
      int py = this.c.floor + 3;
      int[] of = i < 0 ? new int[0] : this.roomOf.get(i).get(0);
      double[] reach = this.c.reach();
      for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]) && i >= 0; x++) {
         for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
            if (this.s.wing(x, z) != i || at.getOrDefault(this.key3(x, py, z), Material.AIR) != Material.AIR) {
               continue;
            }

            double[] p = this.place(i, x + 0.5, z + 0.5);
            int r = of[Math.min((int)p[2], of.length - 1)];
            if (!this.entries.contains(slotKey(i, 0, r)) || !this.inRoom(i, 0, r, x, z, false)) {
               continue;
            }

            for (int w = 0; w < 4; w++) {
               int wx = x + WAYS[w][0];
               int wz = z + WAYS[w][1];
               if (BOARDED.contains(at.getOrDefault(this.key3(wx, py, wz), Material.AIR)) && BOARDED.contains(at.getOrDefault(this.key3(wx, py + 1, wz), Material.AIR))
                  && at.get(this.key3(x, py - 2, z)) == Material.STAIR_WOOD && Math.floorMod(this.alongWall(i, p, w), 6) == 3) {
                  got.add(new ChunkWork.Thing(ChunkWork.Thing.PAINTING, x, py, z, (w + 2) % 4, Math.floorMod(x * 31 + z * 7, 1024)));
                  break;
               }
            }
         }
      }

      return got;
   }

   /** The throne hall: the dais before the outer wall, candles on it, a red runner to the court door, pillars, banners. */
   private void throneHall(int x, int z, int y, double[] p, double along, int wall, int into, boolean keep, boolean window, List<ChunkWork.Block> out) {
      if (Math.abs(along) <= 4.0 && p[1] < 4.0 && !this.clear.contains(key(x, z))) {
         int up = dais(p[1]);
         for (int h = 0; h <= up; h++) {
            out.add(new ChunkWork.Block(x, y + h, z, Material.STEP));
         }

         if (Math.abs(along) >= 1.5 && Math.abs(along) < 3.0 && p[1] < 2.0) {
            out.add(new ChunkWork.Block(x, y + up + 1, z, Material.CANDLE, Material.Shape.FULL, 3));
         }

         return;
      }

      if (Math.abs(along) < 1.5) {
         out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, RED));
         return;
      }

      if (keep) {
         return;
      }

      // Pillars in two rows, every four blocks; banners on the walls between the windows.
      boolean row = Math.abs(p[1] - this.depth / 3.0) < 0.5 || Math.abs(p[1] - this.depth * 2.0 / 3.0) < 0.5;
      if (row && Math.floorMod((int)Math.floor(p[0]), 4) == 0 && wall < 0) {
         for (int h = 0; h < STOREY - 1; h++) {
            out.add(new ChunkWork.Block(x, y + h, z, Material.WALL));
         }

         return;
      }

      if (this.sharedHall && wall < 0 && this.sharedTable(x, z, y, p, along, out)) {
         return;
      }

      // (The shared hall's hearths on the outer wall, clear of the dais.)
      if (this.sharedHall && wall == this.outWay[this.main] && Math.abs(along) > 6.0 && Math.floorMod((int)Math.floor(p[0]), 12) == 6) {
         out.add(new ChunkWork.Block(x, y, z, Material.CAMPFIRE));
         return;
      }

      if (wall >= 0 && !window && Math.floorMod((int)Math.floor(p[0]), 6) == 3) {
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, (this.c.capital ? PURPLE : RED) << 2 | into));
      }
   }

   /**
    * The shared hall's tables (`sharedHall`): the high table across the hall before the dais, either side of the runner;
    * down the hall from it long tables two wide either side of the runner, a second pair further out where the hall is
    * long enough, benches along them every other block, backs away from the table. Where the hall is long enough the
    * tables are twice as wide, four (PN-12, picks "P12"; the middle stays the runner's way to the dais).
    */
   private boolean sharedTable(int x, int z, int y, double[] p, double along, List<ChunkWork.Block> out) {
      double a = Math.abs(along);
      if (p[1] >= 4.0 && p[1] < 5.0 && a >= 1.5 && a < 4.5) {
         out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
         out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
         return true;
      }

      if (p[1] < 7.0 || p[1] > this.depth * 0.8) {
         return false;
      }

      int middle = along > 0 ? (this.ahead[this.main] + 2) % 4 : this.ahead[this.main];
      double reach = this.length[this.main] * 0.4;
      double tw = this.tableWidth();
      for (double lo : new double[]{2.5, 2.5 + tw + 5.0}) {
         if (lo + tw + 1.0 > reach) {
            continue;
         }

         if (a >= lo && a < lo + tw) {
            out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
            return true;
         }

         if (Math.floorMod((int)Math.floor(p[1]), 2) == 0 && (a >= lo - 1.0 && a < lo || a >= lo + tw && a < lo + tw + 1.0)) {
            out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, a < lo ? middle : (middle + 2) % 4));
            return true;
         }
      }

      return false;
   }

   /** The shared hall's long tables' width: four only where the hall keeps as many tables as with two (PN-12). */
   private double tableWidth() {
      double reach = this.length[this.main] * 0.4;
      return pairs(4.0, reach) >= Math.max(1, pairs(2.0, reach)) ? 4.0 : 2.0;
   }

   /** How many pairs of the shared hall's tables `tw` wide fit within `reach` of its middle (`sharedTable`). */
   private static int pairs(double tw, double reach) {
      return (2.5 + tw + 1.0 <= reach ? 1 : 0) + (2.5 + tw + 5.0 + tw + 1.0 <= reach ? 1 : 0);
   }

   /**
    * The throne hall two floors high (S4d, the user's pick CR-01): two rows of pillars dividing the nave from the side aisles
    * (stone, carved timber in cold lands) from its floor to the floor over its galleries, every fourth block from the court
    * wall to the dais; the galleries over the aisles on the first floor, a stone balustrade along their edge between the
    * pillars; the dais across the nave's far end, the throne's platform three deep before the outer wall (or a flanking tower
    * behind it), its steps down toward the court door, a canopy over the throne on posts with the lord's great banner on
    * it; a runner in the lord's colour from the court door to the dais's foot, the herald's lectern and the steward's table
    * either side of it there; chandeliers down the nave, braziers on pedestals before every second pillar, banners hung
    * from the galleries' edge between the pillars, a long fire pit either side of a wide nave's runner; the nave's floor of
    * stone with a dark border; benches down the aisles against the side walls (and paintings over them: `things`).
    */
   private void stateHall(int i, int k, int x, int z, int y, double[] p, int wall, List<ChunkWork.Block> out) {
      if (this.c.towerAt(x + 0.5, z + 0.5) != null) {
         return;
      }

      double u = p[0] - this.hallMid;
      double a = Math.abs(u);
      double w = 0.5;
      int part = this.hallPart(i, p);
      int d = this.hallRow(i, p);
      double rows = this.hallRows(i, p);
      int ds = this.seat == null ? -99 : this.seat[2];
      int high = this.seat == null ? 0 : this.daisUp - Math.max(0, d - ds - 2);
      // (The floor's first row before the dais; the nave's edge, the blocks beside a row of pillars; the row by the court wall.)
      int foot = ds + 2 + this.daisUp;
      boolean edge = part == 0 && a >= this.pillars - 1.5;
      boolean court = d > rows - 2.5;
      boolean dais = part <= 1 && high > 0;
      boolean pillar = part == 1 && !dais && Math.floorMod(d, 4) == 2 && d < rows - 3.0;
      boolean along = d > foot && d < rows - 3.0;
      int top = this.c.floor + 2 * STOREY;
      if (k == 1) {
         if (part == 1 && !pillar) {
            out.add(new ChunkWork.Block(x, y, z, Material.PARAPET));
         }

         return;
      }

      if (pillar) {
         Material m = this.c.climate == Style.Climate.COLD ? Material.TIMBER_POST : Material.WALL_DARK;
         for (int h = 0; h < 2 * STOREY - 1; h++) {
            out.add(new ChunkWork.Block(x, y + h, z, m));
         }

         return;
      }

      if (dais) {
         // The platform, then the steps down, their edges stairs.
         for (int h = 0; h < high; h++) {
            out.add(h == high - 1 && high < this.daisUp ? new ChunkWork.Block(x, y + h, z, Material.STEP, Material.Shape.STAIRS, this.outWay[i])
               : new ChunkWork.Block(x, y + h, z, Material.STEP));
         }

         // The canopy over the throne: its back over the throne's row and behind it, its front a row out (upside-down
         // stairs) on two posts; the lord's great banner on its front.
         int cy = y + this.daisUp + 4;
         if (a < 1.5 && d >= ds && d <= ds + 1) {
            out.add(d <= ds ? new ChunkWork.Block(x, cy, z, Material.WALL_DARK) : new ChunkWork.Block(x, cy, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, this.outWay[i]));
            if (d == ds + 1 && a >= 0.5) {
               for (int h = this.daisUp; h < this.daisUp + 4; h++) {
                  out.add(new ChunkWork.Block(x, y + h, z, Material.LAMP_PILLAR));
               }
            }
         }

         if (a < 0.5 && d == ds + 2) {
            out.add(new ChunkWork.Block(x, cy, z, Material.WALL_BANNER, Material.Shape.FULL, this.s.colour << 2 | this.inWay[i]));
         }

         return;
      }

      // A long fire pit either side of a wide nave's runner (Dragonsreach), sunk in the floor, broken where the pillars stand.
      if (part == 0 && this.pillars >= 6.0 && a >= 2.5 && a < 3.5 && d > foot + 2 && d < rows - 5.0 && Math.floorMod(d, 4) != 2) {
         out.add(new ChunkWork.Block(x, y - 1, z, Material.CAMPFIRE));
         return;
      }

      // The nave's floor of stone, a dark border along its pillars and across its ends (P6); the aisles keep their boards, and
      // the runner lies on boards (a rug on a bare floor: DecorTest).
      if (part <= 1 && !(part == 0 && a < 1.5 && d >= foot)) {
         out.add(new ChunkWork.Block(x, y - 1, z, part == 1 || edge || d <= foot || court ? Material.WALL_DARK : Material.WALL));
      }

      // Chandeliers down the nave: three lights on chains from the floor over the galleries, the middle lowest.
      if (part == 0 && along && Math.floorMod(d, 8) == 6 && (a < w || Math.abs(a - 2.0) < w)) {
         int low = a < w ? top - 6 : top - 5;
         for (int h = low + 1; h < top; h++) {
            out.add(new ChunkWork.Block(x, h, z, Material.CHAIN));
         }

         out.add(new ChunkWork.Block(x, low, z, Material.LANTERN_HANGING));
      }

      // Banners in the lord's colour hung from the galleries' edge between the pillars, as tapestries.
      if (edge && along && Math.floorMod(d, 4) == 0) {
         int f = u < 0 ? this.ahead[i] : (this.ahead[i] + 2) % 4;
         double[] q = this.place(i, x - WAYS[f][0] + 0.5, z - WAYS[f][1] + 0.5);
         if (this.hallPart(i, q) == 1 && Math.floorMod(this.hallRow(i, q), 4) != 2) {
            out.add(new ChunkWork.Block(x, this.c.floor + STOREY, z, Material.WALL_BANNER, Material.Shape.FULL, this.s.colour << 2 | f));
         }
      }

      // The herald's lectern and the steward's table (his chair beyond it) at the dais's foot, either side of the runner.
      if (part == 0 && d == foot + 1 && a >= 1.5 && a < 3.5) {
         if (u > 0 && a < 2.5) {
            out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(8, this.inWay[i])));
         } else if (u < 0 && a < 2.5) {
            out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
         } else if (u < 0) {
            out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (this.ahead[i] + 2) % 4));
         }

         return;
      }

      // Braziers on stone pedestals before every second pillar (P6).
      if (edge && along && Math.floorMod(d, 8) == 2) {
         out.add(new ChunkWork.Block(x, y, z, Material.PARAPET));
         out.add(new ChunkWork.Block(x, y + 1, z, Material.FIRE_BASKET));
         return;
      }

      if (part == 0 && a < 1.5 && d >= foot) {
         out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, this.s.colour));
         return;
      }

      // Benches down the aisles for petitioners, their backs to the side walls, clear of the doorways.
      if (part == 2 && wall >= 0 && along && !this.byLane(p)) {
         out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, wall));
      }
   }

   /**
    * The dressing rooms' mannequins (S4e3, the user's pick CR-11, "armour stands as mannequins in the king's armour and the
    * queen's (gold, chain)"): two armour stands down each dressing room's middle, a third and two thirds in, facing the
    * court; the king's room (the first along its wing) in gold, the queen's in chain.
    */
   private void mannequins(List<ChunkWork.Thing> got) {
      double[] reach = this.c.reach();
      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            int[] of = this.roomOf.get(i).get(k);
            int seen = 0;
            for (int r = 0; r < of.length; r++) {
               boolean barracks = this.kind(i, k, r) == BARRACKS;
               if (of[r] != r || this.kind(i, k, r) != DRESSING && !barracks) {
                  continue;
               }

               // (The barracks: one armed stand in iron down its middle, 0z.26c.)
               int tier = barracks ? Showcase.IRON : seen++ == 0 ? Showcase.GOLD : Showcase.CHAIN;
               double mid = this.middle(i, k, new double[]{0.0, 0.0, r});
               for (double share : barracks ? new double[]{0.5} : new double[]{0.3, 0.7}) {
                  int[] best = null;
                  double near = 3.0;
                  for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
                     for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
                        if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null || k >= this.s.roomStoreys(i, x, z)) {
                           continue;
                        }

                        double[] p = this.place(i, x + 0.5, z + 0.5);
                        double off = Math.abs(p[0] - mid) + Math.abs(p[1] - this.depth * share) / 4.0;
                        if ((int)p[2] == r && off < near && this.line(i, k, p) == 0 && !this.keep(i, k, x, z, p) && !this.pieces.containsKey(key(x, z, k))
                           && !this.besideWall(i, k, x, z)) {
                           near = off;
                           best = new int[]{x, z};
                        }
                     }
                  }

                  if (best != null) {
                     got.add(new ChunkWork.Thing(ChunkWork.Thing.STAND, best[0], this.c.floor + k * STOREY + 1, best[1], this.inWay[i],
                        Showcase.item(barracks ? Showcase.ARMOUR_ARMED : Showcase.ARMOUR, tier)));
                  }
               }
            }
         }
      }
   }

   /** Whether a block has a wall beside it on floor k (where a room's kit stands along the walls). */
   private boolean besideWall(int i, int k, int x, int z) {
      for (int[] d : WAYS) {
         int nx = x + d[0];
         int nz = z + d[1];
         if (this.s.wing(nx, nz) != i || this.s.cell(nx, nz) != 2 || this.c.towerAt(nx + 0.5, nz + 0.5) != null || this.line(i, k, this.place(i, nx + 0.5, nz + 0.5)) != 0) {
            return true;
         }
      }

      return false;
   }

   /** The throne hall's row of a place: from its box's outer end, 1 its first row (R2); else its depth in from the outer side. */
   private int hallRow(int i, double[] p) {
      Box b = this.boxes.get(slotKey(i, 0, (int)p[2]));
      return b == null ? (int)Math.floor(p[1]) : (int)p[5] - b.q0() + 1;
   }

   /** The throne hall's rows to its court end (its box's, R2; else the wing's depth). */
   private double hallRows(int i, double[] p) {
      Box b = this.boxes.get(slotKey(i, 0, (int)p[2]));
      return b == null ? this.depth : b.q1() - b.q0() + 2.0;
   }

   /** Whether a place is in the rows of the doorways through a room's cross walls (the lanes), kept clear. */
   private boolean byLane(double[] p) {
      for (double dd : this.lanes()) {
         if (Math.abs(p[1] - dd) < 2.5) {
            return true;
         }
      }

      return false;
   }

   /**
    * The rooms' entities (step 4): paintings of past lords along the throne hall's aisles (CR-01 n), on its side walls every
    * fourth block over the benches, clear of the doorways.
    */
   List<ChunkWork.Thing> things() {
      List<ChunkWork.Thing> got = new ArrayList<>();
      this.mannequins(got);
      got.addAll(this.treasures);
      for (int[] cat : this.cats) {
         got.add(new ChunkWork.Thing(ChunkWork.Thing.ANIMAL, cat[0], cat[3], cat[1], Math.floorMod(cat[0] + cat[1], 4), ChunkWork.Thing.CAT));
      }

      // (In the king's and queen's chamber, S4e2, CR-10: paintings on its long walls between the bed and the desk.)
      for (int i = 0; i < this.n; i++) {
         for (int k = 0; k < this.storeys(i); k++) {
            int[] of = this.roomOf.get(i).get(k);
            for (int r = 0; r < of.length; r++) {
               int[] rm = this.royal.get(slotKey(i, k, r));
               if (rm == null || of[r] != r) {
                  continue;
               }

               Map<Long, int[]> g = this.roomGrid(i, k, r);
               int toFire = rm[0] == 0 ? this.ahead[i] : (this.ahead[i] + 2) % 4;
               for (int row = rm[1] + 5; row < rm[4] - 7; row++) {
                  for (int col : new int[]{rm[2], rm[3]}) {
                     int[] q = g.get(gridKey(col, row));
                     if (q == null || Math.floorMod(row, 6) != 3 || this.keep(i, k, q[0], q[1], this.place(i, q[0] + 0.5, q[1] + 0.5))) {
                        continue;
                     }

                     boolean bedSide = col == (rm[0] == 0 ? rm[2] : rm[3]);
                     got.add(new ChunkWork.Thing(ChunkWork.Thing.PAINTING, q[0], this.c.floor + k * STOREY + 3, q[1], bedSide ? toFire : (toFire + 2) % 4,
                        Math.floorMod(q[0] * 37 + q[1] * 11 + k, 1024)));
                  }
               }
            }
         }
      }

      if (this.hallSlot < 0 || this.seat == null) {
         return got;
      }

      int i = this.main;
      int foot = this.seat[2] + 2 + this.daisUp;
      double[] r = this.c.reach();
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            if (this.s.wing(x, z) != i || this.s.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            double[] p = this.place(i, x + 0.5, z + 0.5);
            int d = this.hallRow(i, p);
            if (!this.throneAt(i, 0, p) || this.boxPart(i, 0, p) > 0 || this.line(i, 0, p) != 0 || this.hallPart(i, p) != 2 || d <= foot
               || d > this.hallRows(i, p) - 3.0 || Math.floorMod(d, 4) != 0 || this.byLane(p)) {
               continue;
            }

            for (int w = 0; w < 4; w++) {
               int nx = x + WAYS[w][0];
               int nz = z + WAYS[w][1];
               if (this.s.wing(nx, nz) == i && this.line(i, 0, this.place(i, nx + 0.5, nz + 0.5)) == 1) {
                  got.add(new ChunkWork.Thing(ChunkWork.Thing.PAINTING, x, this.c.floor + 3, z, (w + 2) % 4, Math.floorMod(x * 31 + z * 7, 1024)));
                  break;
               }
            }
         }
      }

      return got;
   }

   /**
    * The king's and queen's chamber (S4e2, the user's pick CR-10), round its bed (`royalBed`): a polished stone floor (its bays
    * too); across from the bed a fireplace with a stone hood, two chairs before it; toward the court end a writing desk
    * against the bed's wall with a lectern beside it and a chair before it; chests of clothes along both long walls at the
    * outer end, a flower pot on some; banners in the lord's colour high on the long walls; a chandelier of three lights on
    * chains between the bed and the desk.
    */
   private void chamber(int i, int k, int x, int z, int y, double[] p, int wall, int into, boolean keep, boolean window, List<ChunkWork.Block> out) {
      int[] rm = this.royal.get(slotKey(i, k, this.roomOf.get(i).get(k)[Math.min((int)p[2], this.roomOf.get(i).get(k).length - 1)]));
      int col = (int)Math.floor(p[0]);
      int row = (int)p[5] - rm[5];
      out.add(new ChunkWork.Block(x, y - 1, z, Material.STEP));
      if (keep || row < 0 || row >= rm[4]) {
         return;
      }

      int bedCol = rm[0] == 0 ? rm[2] : rm[3];
      int fireCol = rm[0] == 0 ? rm[3] : rm[2];
      int dir = rm[0] == 0 ? 1 : -1;
      int toFire = rm[0] == 0 ? this.ahead[i] : (this.ahead[i] + 2) % 4;
      int rb = rm[1];
      int rows = rm[4];
      int desk = rows - 5;
      if (col == fireCol && row >= rb - 1 && row <= rb + 1) {
         if (row == rb) {
            out.add(new ChunkWork.Block(x, y, z, Material.CAMPFIRE));
         } else {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.WALL));
         }

         out.add(new ChunkWork.Block(x, y + 2, z, Material.WALL, Material.Shape.STAIRS_TOP, toFire));
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL));
         return;
      }

      if (col == fireCol - 2 * dir && (row == rb - 1 || row == rb + 1)) {
         out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (toFire + 2) % 4));
         return;
      }

      if (col == bedCol && row == desk) {
         out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
         out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
         return;
      }

      if (col == bedCol && row == desk - 1) {
         out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(8, toFire)));
         return;
      }

      if (col == bedCol + dir && row == desk) {
         out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, toFire));
         return;
      }

      boolean side = col == bedCol || col == fireCol;
      if (side && row >= 1 && row <= 3) {
         out.add(new ChunkWork.Block(x, y, z, Material.CHEST, Material.Shape.FULL, col == bedCol ? toFire : (toFire + 2) % 4));
         if (row == 2) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.FLOWER_POT));
         }

         return;
      }

      if (side && Math.floorMod(row, 4) == 2 && (row < rb - 3 || row > rb + 4) && row < desk - 2) {
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, this.s.colour << 2 | (col == bedCol ? toFire : (toFire + 2) % 4)));
      }

      int mid = (rm[2] + rm[3]) / 2;
      int top = this.c.floor + (k + 1) * STOREY;
      if (row == (rb + 2 + desk) / 2 && (col == mid || Math.abs(col - mid) == 2)) {
         int low = col == mid ? top - 4 : top - 3;
         for (int h = low + 1; h < top; h++) {
            out.add(new ChunkWork.Block(x, h, z, Material.CHAIN));
         }

         out.add(new ChunkWork.Block(x, low, z, Material.LANTERN_HANGING));
      }
   }

   /** The bathhouse: a sunken pool one deep (on the ground floor), a kerb round it; cauldrons, towels and benches by the walls. */
   private void bath(int k, int x, int z, int y, double[] p, double along, int wall, int into, boolean keep, boolean window, long h,
      List<ChunkWork.Block> out) {
      double far = Math.min(this.lanes()[0] - 2.5, 11.0);
      if (k == 0 && !keep && Math.abs(along) < 4.0 && p[1] > 3.0 && p[1] < far) {
         // (The floor's own block gives way to the water: laid after it, it takes its place.)
         out.add(new ChunkWork.Block(x, y - 1, z, Material.WATER));
         return;
      }

      if (k == 0 && !keep && Math.abs(along) < 5.0 && p[1] > 2.0 && p[1] < far + 1.0) {
         out.add(new ChunkWork.Block(x, y, z, Material.STEP, Material.Shape.SLAB, -1));
         return;
      }

      this.alongWalls(BATH, x, z, y, p, wall, into, keep, window, h, out);
   }

   /** The great hall: two long tables with benches down it, hearths on the outer wall, banners. */
   private void greatHall(int i, int k, int x, int z, int y, double[] p, double along, int wall, int into, boolean keep, boolean window,
      List<ChunkWork.Block> out) {
      if (keep) {
         return;
      }

      // In its box (R3): two long tables two wide down its length (across the wing, the user's pick CR-02, "the hall's
      // length"), benches each side facing them.
      Box b = this.boxes.get(slotKey(i, k, (int)p[2]));
      if (b != null) {
         double[] sp = this.span(i, k, p);
         double lo = (sp[1] - sp[0]) / 4.0 - 1.0;
         double a = Math.abs(along);
         boolean length = p[1] > 4.0 && p[1] < b.q1() - b.q0() - 1.0;
         int middle = along > 0 ? (this.ahead[i] + 2) % 4 : this.ahead[i];
         if (length && wall < 0 && a >= lo && a < lo + 2.0) {
            out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
            return;
         }

         if (length && wall < 0 && Math.floorMod((int)Math.floor(p[1]), 2) == 0 && (a >= lo - 1.0 && a < lo || a >= lo + 2.0 && a < lo + 3.0)) {
            // (Its back away from the table.)
            out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, a < lo ? middle : (middle + 2) % 4));
            return;
         }

         if (wall >= 0 && !window && Math.floorMod((int)Math.floor(p[1]), 5) == 2) {
            out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, RED << 2 | into));
         }

         return;
      }

      if (this.c.solid) {
         this.solidHall(x, z, y, p, along, wall, into, window, out);
         return;
      }

      boolean run = Math.abs(along) < this.length[i] * 0.35;
      for (double r : new double[]{this.depth / 3.0, this.depth * 2.0 / 3.0}) {
         double off = Math.abs(p[1] - r);
         if (run && off < 0.5 && wall < 0) {
            out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
            return;
         }

         if (run && off >= 0.5 && off < 1.5 && wall < 0 && Math.floorMod((int)Math.floor(p[0]), 2) == 0) {
            // (Its back away from the table.)
            out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, p[1] < r ? this.outWay[i] : this.inWay[i]));
            return;
         }
      }

      if (wall == this.outWay[i] && Math.floorMod((int)Math.floor(p[0]), 12) == 6) {
         out.add(new ChunkWork.Block(x, y, z, Material.CAMPFIRE));
         return;
      }

      if (wall >= 0 && !window && Math.floorMod((int)Math.floor(p[0]), 5) == 2) {
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, RED << 2 | into));
      }
   }

   /**
    * A solid castle's great hall with no box (P11, the user's pick "big whole-floor halls": "Yes, full hall"; its stair in it,
    * a wedge of a wing): down it from the outer wall a dais a block high across its middle with the high table on it and the
    * lord's chairs behind, a slab step before it; long tables two wide down the hall either side of its middle, a second pair
    * further out where it is wide enough, benches along them every other block; hearths on its side walls, banners between
    * the windows, lanterns hung down its middle.
    */
   private void solidHall(int x, int z, int y, double[] p, double along, int wall, int into, boolean window, List<ChunkWork.Block> out) {
      double a = Math.abs(along);
      double d = p[1];
      if (wall < 0 && a < 6.0 && d < 5.0) {
         if (d >= 4.0) {
            out.add(new ChunkWork.Block(x, y, z, Material.STEP, Material.Shape.SLAB, -1));
            return;
         }

         out.add(new ChunkWork.Block(x, y, z, Material.STEP));
         if (d >= 2.0 && d < 3.0 && a < 4.5) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE));
            out.add(new ChunkWork.Block(x, y + 2, z, Material.TABLE_TOP));
         } else if (d >= 1.0 && d < 2.0 && a < 4.5 && Math.floorMod((int)Math.floor(along), 2) == 0) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (into + 2) % 4));
         }

         return;
      }

      if (wall < 0 && d >= 7.0) {
         int middle = along > 0 ? (this.ahead[this.main] + 2) % 4 : this.ahead[this.main];
         for (double lo : new double[]{2.5, 9.5}) {
            if (a >= lo && a < lo + 2.0) {
               out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
               out.add(new ChunkWork.Block(x, y + 1, z, Material.TABLE_TOP));
               return;
            }

            if (Math.floorMod((int)Math.floor(d), 2) == 0 && (a >= lo - 1.0 && a < lo || a >= lo + 2.0 && a < lo + 3.0)) {
               out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, a < lo ? middle : (middle + 2) % 4));
               return;
            }
         }
      }

      if (wall < 0 && a < 0.5 && Math.floorMod((int)Math.floor(d), 6) == 3) {
         out.add(new ChunkWork.Block(x, y + STOREY - 2, z, Material.LANTERN_HANGING));
         return;
      }

      boolean side = wall >= 0 && wall != this.outWay[this.main] && wall != this.inWay[this.main];
      if (side && !window && Math.floorMod((int)Math.floor(d), 10) == 6) {
         out.add(new ChunkWork.Block(x, y, z, Material.CAMPFIRE));
         return;
      }

      if (wall >= 0 && !window && Math.floorMod((int)Math.floor(d) + (int)Math.floor(p[0]), 5) == 2) {
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, RED << 2 | into));
      }
   }

   /** The chapel: pews either side of its aisle (the lane), an altar across its far end with candles (no cross), banners. */
   private void chapel(int i, int x, int z, int y, double[] p, double along, int wall, int into, boolean keep, boolean window, long h,
      List<ChunkWork.Block> out) {
      double[] sp = this.span(i, 1, p);
      double half = (sp[1] - sp[0]) / 2.0;
      if (this.clear.contains(key(x, z)) || p[1] < 1.0) {
         return;
      }

      boolean aisle = false;
      for (double dd : this.lanes()) {
         aisle |= Math.abs(p[1] - dd) < 2.0;
      }

      if (along > half - 2.5 && !aisle) {
         out.add(new ChunkWork.Block(x, y, z, Material.MARKER_LANDMARK));
         out.add(new ChunkWork.Block(x, y + 1, z, Material.CANDLE, Material.Shape.FULL, (int)(h % 3) + 1));
         return;
      }

      if (keep) {
         return;
      }

      if (along < half - 4.5 && along > -half + 2.0 && Math.floorMod((int)Math.floor(p[0]), 2) == 0 && wall < 0) {
         // (Facing the altar: its back to the run's start.)
         out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, nearest(-this.along[i][0], -this.along[i][1])));
         return;
      }

      if (wall >= 0 && !window && Math.floorMod((int)Math.floor(p[0]), 4) == 1) {
         out.add(new ChunkWork.Block(x, y + 3, z, Material.WALL_BANNER, Material.Shape.FULL, BLUE << 2 | into));
      }
   }

   /** A room's kit by its walls (and a few pieces in its middle), by its kind. Nothing tall before a window, nothing on a chest. */
   private void alongWalls(int kind, int x, int z, int y, double[] p, int wall, int into, boolean keep, boolean window, long h,
      List<ChunkWork.Block> out) {
      if (keep) {
         return;
      }

      int t = (int)Math.floor(p[0]);
      int d = (int)Math.floor(p[1]);
      if (wall < 0) {
         // The middle: a table here and there, rugs, stores in rows, the treasury's chests.
         boolean table = Math.floorMod(t, 6) == 3 && Math.floorMod(d, 6) == 3;
         switch (kind) {
            case ROYAL_SITTING -> {
               // (Bare between the solar's groups: its rugs and seats are laid in `solar`.)
            }
            case GUEST, COUNCIL, LIBRARY, SERVANTS_HALL, GUARDROOM, NURSERY, SERVANTS -> {
               if (table) {
                  out.add(new ChunkWork.Block(x, y, z, Material.TABLE));
                  boolean lit = kind == LIBRARY || kind == COUNCIL;
                  out.add(new ChunkWork.Block(x, y + 1, z, lit ? Material.CANDLE : Material.TABLE_TOP, Material.Shape.FULL, lit ? 2 : -1));
               } else if (kind == NURSERY && h % 3 == 0) {
                  out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, kind == NURSERY ? nursery(h, this.s.colour) : PURPLE));
               }
            }
            case KITCHEN, BAKEHOUSE -> {
               if (table) {
                  out.add(new ChunkWork.Block(x, y, z, Material.CRAFTING_TABLE));
               }
            }
            case STORES -> {
               // (Stacks two long down the room, mostly hay two high, a barrel on one in three: "there should be way more
               // haystacks in food storage rooms", the 26th list's 0x.33.)
               if (Math.floorMod(t, 3) != 0 && Math.floorMod(d, 4) == 2) {
                  out.add(new ChunkWork.Block(x, y, z, h % 4 == 0 ? Material.BARREL : Material.HAY));
                  out.add(new ChunkWork.Block(x, y + 1, z, h % 3 == 0 ? Material.BARREL : Material.HAY));
               }
            }
            case TREASURY -> {
               if (Math.floorMod(t, 3) == 1 && Math.floorMod(d, 3) == 1) {
                  out.add(new ChunkWork.Block(x, y, z, Material.LOOT_CHEST, Material.Shape.FULL, Material.LOOT_TREASURY << 2 | (int)(h % 4)));
               }
            }
            case GALLERY -> {
               if (h % 5 == 0) {
                  out.add(new ChunkWork.Block(x, y, z, Material.CARPET, Material.Shape.FULL, RED));
               }
            }
            default -> {
            }
         }

         return;
      }

      // Against a wall: the full row for shelves, stores, a kitchen's and a treasury's; every other block for the rest.
      boolean row = kind == LIBRARY || kind == STORES || kind == KITCHEN || kind == TREASURY;
      if (!row && Math.floorMod(t + d, 2) != 0) {
         return;
      }

      long pick = h / 7;
      switch (kind) {
         case GUEST, SERVANTS, NURSERY -> {
            int m = Math.floorMod(t, 6);
            if (m == 2) {
               out.add(new ChunkWork.Block(x, y, z, Material.CHEST, Material.Shape.FULL, into));
            } else if (m == 4) {
               out.add(new ChunkWork.Block(x, y, z, Material.FLOWER_POT));
            }
         }
         case ROYAL_BED, ROYAL_SITTING -> {
            int m = Math.floorMod(t, 4);
            if (m == 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.BOOKSHELF));
               if (!window) {
                  out.add(new ChunkWork.Block(x, y + 1, z, Material.BOOKSHELF));
               }
            } else {
               out.add(new ChunkWork.Block(x, y, z, m == 2 ? Material.BARREL : Material.CHEST, Material.Shape.FULL, into));
               out.add(new ChunkWork.Block(x, y + 1, z, pick % 2 == 0 ? Material.FLOWER_POT : Material.CANDLE, Material.Shape.FULL, 2));
            }
         }
         case BATH -> {
            // (Basins, ferns and lanterns: the user's pick CR-16 left out the benches and towels.)
            int m = Math.floorMod(t, 4);
            if (m == 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.TROUGH));
            } else if (m == 2) {
               out.add(new ChunkWork.Block(x, y, z, Material.FLOWER_POT));
            } else if (m == 3) {
               out.add(new ChunkWork.Block(x, y, z, Material.LANTERN));
            }
         }
         case TREASURY -> {
            out.add(new ChunkWork.Block(x, y, z, Math.floorMod(t, 3) == 2 ? Material.BARREL : Material.LOOT_CHEST, Material.Shape.FULL,
               Material.LOOT_TREASURY << 2 | into));
            if (pick % 3 == 0) {
               out.add(new ChunkWork.Block(x, y + 1, z, Material.CANDLE, Material.Shape.FULL, 1));
            }
         }
         case COUNCIL -> out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(pick % 2 == 0 ? 2 : 8, into)));
         case LIBRARY -> {
            for (int k = 0; k < (window ? 1 : 3); k++) {
               out.add(new ChunkWork.Block(x, y + k, z, Material.BOOKSHELF));
            }
         }
         case GALLERY, SERVANTS_HALL -> out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (into + 2) % 4));
         case KITCHEN -> {
            int m = Math.floorMod(t, 8);
            if (m == 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.CAMPFIRE));
            } else if (m == 2 || m == 6) {
               out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(1, into)));
            } else if (m == 4) {
               out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(7, into)));
            } else {
               out.add(new ChunkWork.Block(x, y, z, Material.BARREL));
            }
         }
         case BAKEHOUSE -> out.add(new ChunkWork.Block(x, y, z, Math.floorMod(t, 4) == 0 ? Material.HAY : Material.FURNACE, Material.Shape.FULL, into));
         case STORES -> {
            // (Along the walls in turn a chest, hay two high, barrels two high: 0x.33.)
            if (pick % 3 == 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.CHEST, Material.Shape.FULL, into));
            } else {
               Material m = pick % 3 == 1 ? Material.HAY : Material.BARREL;
               out.add(new ChunkWork.Block(x, y, z, m));
               if (!window) {
                  out.add(new ChunkWork.Block(x, y + 1, z, m));
               }
            }
         }
         case GUARDROOM, BARRACKS -> out.add(new ChunkWork.Block(x, y, z, Math.floorMod(t, 4) == 0 ? Material.CHEST : Material.BARREL, Material.Shape.FULL, into));
         case DRESSING -> {
            // (The user's pick CR-11: chests and barrels of clothes along the walls, a loom and bolts of cloth for the tailor.)
            int m = Math.floorMod(t, 5);
            if (m == 1) {
               out.add(new ChunkWork.Block(x, y, z, Material.WOOL_BOLT));
            } else if (m == 3) {
               out.add(new ChunkWork.Block(x, y, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(10, into)));
            } else {
               out.add(new ChunkWork.Block(x, y, z, m == 4 ? Material.BARREL : Material.CHEST, Material.Shape.FULL, into));
            }
         }
         default -> {
         }
      }
   }

   // ---- The balconies and the privy garden (in the court) ----

   /** A balcony's door: a wall block's way out on floor k, or -1. */
   int balconyDoor(int x, int z, int k) {
      for (int[] b : this.balconies) {
         if (b[0] == x && b[1] == z && b[3] == k) {
            return b[2];
         }
      }

      return -1;
   }

   /** The fountains: either side of the keep across the court, five blocks square, where they fit clear of all else. */
   private void fountains() {
      if (this.c.solid) {
         return;
      }

      int[] back = WAYS[(this.c.front + 2) % 4];
      int[] across = {-back[1], back[0]};
      PolygonCastle.Tower keep = this.c.keep;
      for (int side : new int[]{-1, 1}) {
         int fx = (int)Math.floor(keep.x() + across[0] * side * (keep.r() + 7.0));
         int fz = (int)Math.floor(keep.z() + across[1] * side * (keep.r() + 7.0));
         boolean fits = true;
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               int x = fx + dx;
               int z = fz + dz;
               fits &= this.c.inCourt(x + 0.5, z + 0.5) && this.s.wing(x, z) < 0 && this.c.towerAt(x + 0.5, z + 0.5) == null && !this.clear.contains(key(x, z))
                  && !this.s.paved(x, z);
            }
         }

         if (fits) {
            this.fountains.add(new int[]{fx, fz});
         }
      }
   }

   /** The garden's trees: over the court in rows, each where a tree fits and nine blocks or more from the last ones. */
   private void plantTrees() {
      if (this.c.solid || this.c.court == null) {
         return;
      }

      double[] box = Shapes.box(java.util.Arrays.asList(this.c.court));
      List<int[]> planted = new ArrayList<>();
      for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
            boolean near = false;
            for (int[] t : planted) {
               near |= Math.max(Math.abs(t[0] - x), Math.abs(t[1] - z)) < 9;
            }

            if (!near && this.fits(x, z)) {
               planted.add(new int[]{x, z});
               this.trees.add(key(x, z));
            }
         }
      }
   }

   /** Whether a privy garden's tree stands here (chosen by plantTrees). */
   private boolean tree(int x, int z) {
      return this.trees.contains(key(x, z));
   }

   /** Whether a tree fits here: off the paths, clear of walls, towers, doors and fountains, out of the keep's ring. */
   private boolean fits(int x, int z) {
      PolygonCastle.Tower keep = this.c.keep;
      // (Clear of the keep's paved ring, three round it, by a block: a tree's crown is three up, over the paving.)
      if (Fast.hypot(x + 0.5 - keep.x(), z + 0.5 - keep.z()) <= keep.r() + 4.0) {
         return false;
      }

      for (int[] f : this.fountains) {
         if (Math.abs(x - f[0]) <= 5 && Math.abs(z - f[1]) <= 5) {
            return false;
         }
      }

      for (int dx = -3; dx <= 3; dx++) {
         for (int dz = -3; dz <= 3; dz++) {
            int bx = x + dx;
            int bz = z + dz;
            if (!this.c.inCourt(bx + 0.5, bz + 0.5) || this.s.wing(bx, bz) >= 0 || this.c.towerAt(bx + 0.5, bz + 0.5) != null) {
               return false;
            }
         }
      }

      return !this.s.paved(x, z) && !this.clear.contains(key(x, z));
   }

   /**
    * A court block's garden (CA-5's privy garden): the fountains, trees (a trunk four high, a round crown), lamps on the
    * keep's paved ring, benches beside it, flowers and bushes on the grass; nothing by a door or on a path but the lamps.
    */
   void garden(int x, int z, boolean path, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int y = c.floor + 1;
      for (int[] f : this.fountains) {
         int dx = x - f[0];
         int dz = z - f[1];
         if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK, Material.Shape.SLAB, -1));
            } else if (dx == 0 && dz == 0) {
               for (int h = -1; h <= 1; h++) {
                  out.add(new ChunkWork.Block(x, y + h, z, Material.WALL_DARK));
               }

               out.add(new ChunkWork.Block(x, y + 2, z, Material.TROUGH));
            } else {
               // (Sunk into the court, held by its floor all round.)
               out.add(new ChunkWork.Block(x, y - 1, z, Material.WATER));
            }

            return;
         }
      }

      // A crown overhead: the leaves round a trunk within two, from three up.
      for (int ox = x - 2; ox <= x + 2; ox++) {
         for (int oz = z - 2; oz <= z + 2; oz++) {
            int dx = x - ox;
            int dz = z - oz;
            if (this.tree(ox, oz)) {
               int kind = hash(ox, oz, 7) % 3 == 0 ? 1 : 0;
               boolean trunk = dx == 0 && dz == 0;
               for (int h = trunk ? 0 : 3; h <= 5; h++) {
                  boolean leaf = h >= 3 && Math.abs(dx) + Math.abs(dz) <= (h == 4 ? 3 : 2);
                  if (trunk && h < 4) {
                     out.add(new ChunkWork.Block(x, y + h, z, Material.GARDEN_LOG, Material.Shape.FULL, kind));
                  } else if (leaf) {
                     out.add(new ChunkWork.Block(x, y + h, z, Material.GARDEN_LEAVES, Material.Shape.FULL, kind));
                  }
               }

               if (trunk) {
                  return;
               }
            }
         }
      }

      if (this.clear.contains(key(x, z))) {
         return;
      }

      long h = hash(x, z, 7);
      PolygonCastle.Tower keep = c.keep;
      double dk = Fast.hypot(x + 0.5 - keep.x(), z + 0.5 - keep.z());
      int[] back = WAYS[(c.front + 2) % 4];
      double u = (x + 0.5 - keep.x()) * -back[1] + (z + 0.5 - keep.z()) * back[0];
      boolean way = Math.abs(u) <= CastleShell.PASSAGE_HALF + 1.5;
      if (path) {
         // Lamps on the paved ring's outer edge, off the way from the gate.
         if (dk > keep.r() + 2.0 && h % 5 == 0 && !way) {
            out.add(new ChunkWork.Block(x, y, z, Material.LAMP_POST));
            out.add(new ChunkWork.Block(x, y + 1, z, Material.LAMP_POST));
            out.add(new ChunkWork.Block(x, y + 2, z, Material.LANTERN));
         }

         return;
      }

      // Benches round the ring, their backs to the garden; flowers and bushes on the grass.
      if (dk <= keep.r() + 4.0 && !way) {
         if (h % 4 == 0) {
            int toward = nearest(keep.x() - x - 0.5, keep.z() - z - 0.5);
            out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (toward + 2) % 4));
         }

         return;
      }

      if (way) {
         return;
      }

      if (h % 13 == 0) {
         out.add(new ChunkWork.Block(x, y, z, Material.GARDEN_LEAVES, Material.Shape.FULL, 1));
      } else if (h % 6 == 0) {
         out.add(new ChunkWork.Block(x, y, z, Material.BOX_FLOWER, Material.Shape.FULL, (int)(h % 7)));
      }
   }
}
