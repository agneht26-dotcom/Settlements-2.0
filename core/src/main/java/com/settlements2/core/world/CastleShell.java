/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The polygon castle's shell (`docs/CASTLES.md` §0 "The polygon castle", step P2b; C1's rules on its slanted sides):
 * each wing's plinth on the cellars, its walls up to the eaves with a crenellated parapet where they look out, floors
 * every 8, windows four high (never beside a door), a roof rising from its outer and court sides (two side by side on a
 * deep wing, meeting at a valley; hips where the wings meet at the corners; a solid castle's a pyramid round the keep,
 * flat on top), the gate passage through the front wing (a solid castle's front door), a door from the court into every
 * wing, an opening on every shared floor where two wings meet, a switchback stair up every floor of every wing,
 * lanterns; the court raised to the ground floor, grassed, paved round the keep and from the passage to it; the grand
 * stair before the front. Laid a chunk at a time (`blocks`): a capital's castle is a million blocks and more.
 *
 * <p>The towers (step C2): each a stone ring on a plinth from the yard, its floors at the wings' levels, a spiral stair
 * round a stone newel in its middle (the user, 2026-10-19: "towers should have spiral stairs instead of ladders"; a
 * turn of eight steps a floor), slit windows on its four sides, a doorway into every wing beside it on each floor they share
 * (the keep's and the stair turrets' a door from the court too), and its top by its kind and the climate: a cone on a
 * round tower (steeper in cold lands), a pyramid on a square one, a flat crenellated platform in hot lands; the keep in
 * the court's middle up to the castle's whole height.
 *
 * <p>The facade's depth (step C3): from the yard or the court beside a wall that looks out, a sloped water table on the
 * plinth (the yard's side), a string course at every floor, corbels under the parapet, and pilasters every eight blocks
 * between the windows; chiseled frames round the doors, an arch at the gate passage's mouth; dormers along the roofs'
 * outer slopes and chimneys on the ridges.
 *
 * <p>The climate looks (step C4; the user's picks, `docs/CASTLES.md` §0): temperate stone with slate roofs, a capital's
 * green copper; cold lands stone for the two lowest floors and half-timber above (dark posts and beams, pale infill),
 * eaves instead of crenels, steep roofs and open timber belfries under the towers' cones; hot lands the palette's
 * sandstone with terracotta roofs and flat crenellated tower tops. A capital's towers carry tall pointed spires in every
 * climate, flags on the keep and the corner towers.
 */
final class CastleShell {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** The eight blocks round one. */
   private static final int[][] AROUND = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
   static final int STOREY = PolygonCastle.STOREY;
   /** A wing deeper than this has two roofs side by side, a valley between. */
   static final double DOUBLE_PILE = 34.0;
   /** A solid castle's pyramid roof rises no more than this over the eaves, then flat. */
   static final int PYRAMID_CAP = 16;
   /** The gate passage's half width (5 wide) and the grand stair's run (three steps, a landing two deep). */
   static final int PASSAGE_HALF = 2;
   static final int STAIR_RUN = PolygonCastle.PLINTH + 2;

   final PolygonCastle c;
   final int pitch;
   /** The way back from the front and across it (unit, axis-square: the front side is square to the world). */
   private final int[] back;
   private final int[] across;
   /** The front side's middle block, the passage {x0, z0, x1, z1}, the grand stair's. */
   final int[] frontMid;
   final int[] passage;
   final int[] stair;
   /**
    * Per wing: its court door {x, z, way out} (or null); its stair's place {x, z, along x 1/0, way of the first flight} (or
    * null), where the flights down to the crypt and the cellars start (the wings' own flights up are gone: one grand
    * stair and the towers' stairs, the user's pick CR-60, "corner stairs" left unticked, and 0x.1).
    */
   final int[][] courtDoor;
   final int[][] stairs;
   /** Per wing: the openings it cuts toward the next wing, blocks {x, z}. */
   final List<List<int[]>> openings = new ArrayList<>();

   /**
    * The entrance hall (the 26th list's 0x.1, "castles should have 1 grand stairs inside with atleast 3 block and upto 7
    * block in width", 0x.3, "main stairs should have decorations like a blocks on each side like a border"; the user's
    * pick, an entrance hall behind the gate passage, and their R3): in the front wing's inner part beside the passage, an
    * arch from the passage into it; an imperial stair to the first floor (a central flight five wide to a half landing, two
    * flights three wide back to a gallery), then a straight stair on up through every floor in the same well, landings
    * at its front and back with doorways into the floors; a border of stone along every flight. {u0's side (1 or -1), v0,
    * its width} in the front's frame (u across, v back from the front's middle), or null where it does not fit (a solid
    * castle's). Fifteen wide (the central flight five) where it fits, else thirteen (three).
    */
   final int[] hall;
   /**
    * The throne hall's place (S4d, the user's pick CR-01: "the room twice as long as wide, the full height of two floors, as
    * wide as the wing allows"): {its wing (the main one), its start and end along the wing's run (its cuts), its middle (the
    * court door's), half its width from wall to wall}: across the main wing
    * from the court door (its low end) to the outer wall (the dais), half as wide as the wing is deep, the ground floor and
    * the first; null in a solid castle (its throne hall the main wing's whole ground floor, one floor high).
    */
   final double[] throne;
   static final int HALL_W = 15;
   static final int HALL_D = 14;
   /** A solid castle's grand stair's width with its borders (the flight three wide). */
   static final int SOLID_HALL = 7;
   /** How far behind a solid castle's front door its stair hall begins: the flight's foot two further in (0z.5). */
   static final int HALL_BACK = 7;

   /**
    * The keep's bridges to the wings (the 26th list's 0x.8: the keep "supposed to connect to the actual castles like a hub
    * with pathways to the entire castle"): from the keep straight out to each wing's court gallery on one floor (the
    * second where the keep's stair leaves its landing clear, else the third or the first), five wide, three to walk
    * between stone parapets with lanterns on them, on corbels; {wing, floor (storey), dx, dz (unit, from the keep's
    * middle), the length to the gallery's edge}.
    */
   final List<double[]> hubs;
   static final double HUB_HALF = 2.0;

   /** The climate (the towers' tops). */
   final Style.Climate climate;
   /** The lord's colour (`Castles.colour`): a capital's flags. */
   final int colour;
   /** The rooms on every floor, their furniture, the balconies and the privy garden (step D); read only once built. */
   final CastleRooms rooms;
   /** The dungeon under the keep (step E1). */
   final CastleDungeon dungeon;
   /** The crypt under the chapel (step E3), the wine and beer cellars under the main wing (E4). */
   final CastleUndercroft crypt;
   final CastleUndercroft cellar;

   /** The tower with the lightning rod (`rodTower`), or null. */
   final PolygonCastle.Tower rod;
   /** Its roofing (`roofing`), picked once; whether its slate roofs are patterned (every third course blackstone). */
   private final Material roofing;
   private final boolean patterned;

   /**
    * A castle's roofing by its climate, whether a capital's, a harbour town's, and its hash (`roll`): the shell's, and a
    * template's in the world (a template is made with one of them; the world gives each castle its own, P11).
    */
   static Material roofing(Style.Climate climate, boolean capital, boolean harbour, int roll) {
      Material[] temperate = {Material.ROOF_TILE, Material.ROOF_TILE_ROSE, Material.ROOF_TILE_BROWN, Material.ROOF_DARK};
      return climate == Style.Climate.HOT ? Material.ROOF_TERRACOTTA
         : climate == Style.Climate.COLD ? (capital ? Material.ROOF_COPPER : Material.ROOF_DARK)
         : harbour && (roll >> 3) % 2 == 0 ? Material.ROOF_PRISMARINE : temperate[(roll >> 4) % temperate.length];
   }

   /** `roll` the castle's hash (by its place), `harbour` a harbour town's castle. */
   CastleShell(PolygonCastle c, Style.Climate climate, int colour, int roll, boolean harbour) {
      this.c = c;
      this.climate = climate;
      this.colour = colour;
      // The roofing (the user's PN-3 and picks "prebuilt"/"P3", 2026-10-27: no copper on temperate castles, the rich and
      // the nobles' houses' roofs instead, every tier, one a castle: the three tile tones or the patterned slate; a harbour
      // town's castle dark prismarine half the time). Terracotta in hot lands; in cold ones a capital's copper, slate.
      this.roofing = roofing(climate, c.capital, harbour, roll);
      this.patterned = climate == Style.Climate.TEMPERATE && this.roofing == Material.ROOF_DARK;
      this.rod = this.rodTower();
      this.pitch = c.pitch;
      int[] out = WAYS[c.front];
      this.back = new int[]{-out[0], -out[1]};
      this.across = new int[]{-this.back[1], this.back[0]};
      double[] fm = PolygonCastle.mid(c.frontA, c.frontB);
      // (The front side's middle, a block inside it.)
      this.frontMid = new int[]{(int)Math.floor(fm[0] + this.back[0] * 0.5), (int)Math.floor(fm[1] + this.back[1] * 0.5)};
      int deep = c.solid ? 0 : (int)Math.ceil(c.depth) + 1;
      this.passage = c.solid ? null : this.box(-PASSAGE_HALF, 0, PASSAGE_HALF, deep);
      int wide = c.solid ? 4 : PASSAGE_HALF + 1;
      this.stair = this.box(-wide, -STAIR_RUN, wide, -1);
      this.hall = this.findHall();
      this.courtDoor = new int[c.wings.size()][];
      this.stairs = new int[c.wings.size()][];
      for (int i = 0; i < c.wings.size(); i++) {
         this.courtDoor[i] = c.solid ? null : this.findCourtDoor(i);
         this.stairs[i] = this.findStair(i);
         this.openings.add(this.findOpening(i));
      }

      for (int i = 0; i < c.wings.size(); i++) {
         this.findSlantDoor(i);
      }

      this.throne = this.findThrone();
      this.hubs = this.findHubs();
      // (Last: the rooms read the doors, stairs and openings above, and work out every tower's doorways here, so the
      // shell's lazy maps are full before any chunk reads them from the worldgen threads.)
      this.rooms = new CastleRooms(this);
      // (The crypt and the cellars first: the dungeon's corridors stop short of them, the 26th list's 0x.31.)
      this.crypt = new CastleUndercroft(this, CastleUndercroft.CRYPT);
      this.cellar = new CastleUndercroft(this, CastleUndercroft.CELLAR);
      this.dungeon = new CastleDungeon(this);
      // (The towers' yard doors' steps, last: every doorway is known by now; read only from then on, 0z.1.)
      this.yardSteps = this.yardSteps();
      // (The stair-head rooms on the flat-topped towers, 0z.18: their stairs are known by now.)
      this.stairHeads = this.stairHeads();
   }

   /** The front wing (the gate passage's), or -1. */
   int frontWing() {
      for (int i = 0; i < this.c.wings.size(); i++) {
         if (this.c.wings.get(i).role() == PolygonCastle.FRONT) {
            return i;
         }
      }

      return -1;
   }

   /** The entrance hall's place: the first that fits, beside the passage on either side, from the band line back. */
   private int[] findHall() {
      int front = this.frontWing();
      if (front < 0) {
         return null;
      }

      if (this.c.solid) {
         // (A solid castle's, a town's: a straight flight three wide behind its front door, up to the first floor; its foot
         // eight blocks in from the door where the wing is deep enough, nearer where it is not: the user's 28th list, 0z.5,
         // "move the grand stairs atleast 8 blocks back so theres enough space in between te entry doors and the grand stairs".)
         for (int v0 = HALL_BACK; v0 >= 1; v0--) {
            boolean fits = true;
            for (int u = -SOLID_HALL / 2; u <= SOLID_HALL / 2 && fits; u++) {
               for (int b = 0; b < HALL_D - 2 && fits; b++) {
                  int[] w = this.fromFrame(u, v0 + b);
                  fits = this.wing(w[0], w[1]) == front && this.cell(w[0], w[1]) == 2 && !this.step(w[0], w[1]) && this.c.towerAt(w[0] + 0.5, w[1] + 0.5) == null;
               }
            }

            if (fits) {
               return new int[]{0, v0, SOLID_HALL};
            }
         }

         return null;
      }

      if (this.passage == null) {
         return null;
      }

      int band = (int)Math.ceil((this.c.radius - this.c.bandRadius) * Math.cos(Math.PI / this.c.n));
      for (int width : new int[]{HALL_W, HALL_W - 2}) {
         for (int side : new int[]{1, -1}) {
            for (int v0 = band; v0 + HALL_D < (int)Math.floor(this.c.depth) - 1; v0++) {
               boolean fits = true;
               for (int a = 0; a < width && fits; a++) {
                  for (int b = 0; b < HALL_D && fits; b++) {
                     int[] w = this.fromFrame(side * (PASSAGE_HALF + 1 + a), v0 + b);
                     fits = this.wing(w[0], w[1]) == front && this.cell(w[0], w[1]) == 2 && !this.outerPart(w[0], w[1]) && !this.step(w[0], w[1])
                        && !in(this.passage, w[0], w[1]) && this.c.towerAt(w[0] + 0.5, w[1] + 0.5) == null;
                  }
               }

               if (fits) {
                  return new int[]{side, v0, width};
               }
            }
         }
      }

      return null;
   }

   /** A block {x, z} of the front's frame: u across from the front's middle, v back. */
   private int[] fromFrame(int u, int v) {
      return new int[]{this.frontMid[0] + this.across[0] * u + this.back[0] * v, this.frontMid[1] + this.across[1] * u + this.back[1] * v};
   }

   /** A block's place in the front's frame {u across from the front's middle, v back}: a solid castle's front door at v 0, u 0 and -1. */
   int[] framePlace(int x, int z) {
      return new int[]{(x - this.frontMid[0]) * this.across[0] + (z - this.frontMid[1]) * this.across[1], this.v(x, z)};
   }

   /** A block's place in the entrance hall {a across from the passage's wall, b back from its front wall}, or null outside it. */
   int[] hallPlace(int x, int z) {
      if (this.hall == null) {
         return null;
      }

      int u = (x - this.frontMid[0]) * this.across[0] + (z - this.frontMid[1]) * this.across[1];
      int a = this.hall[0] == 0 ? u + this.hall[2] / 2 : this.hall[0] * u - (PASSAGE_HALF + 1);
      int b = this.v(x, z) - this.hall[1];
      return a >= 0 && a < this.hall[2] && b >= 0 && b < (this.hall[0] == 0 ? HALL_D - 2 : HALL_D) ? new int[]{a, b} : null;
   }

   /** A block of the entrance hall {x, z} at its {a, b} (see `hallPlace`). */
   private int[] hallAt(int a, int b) {
      int u = this.hall[0] == 0 ? a - this.hall[2] / 2 : this.hall[0] * (a + PASSAGE_HALF + 1);
      return this.fromFrame(u, this.hall[1] + b);
   }

   /** The castle building's entities (armour stands, frames, paintings), worked out once: read from the worldgen threads. */
   private volatile List<ChunkWork.Thing> things;
   /** Its name boards (`boards`), worked out once. */
   private volatile List<ChunkWork.Board> boards;

   /** The castle building's entities standing in a box of columns {x0, z0, x1, z1} (a chunk). */
   List<ChunkWork.Thing> things(int x0, int z0, int x1, int z1) {
      List<ChunkWork.Thing> all = this.things;
      if (all == null) {
         synchronized (this) {
            if (this.things == null) {
               this.things = this.makeThings();
            }

            all = this.things;
         }
      }

      List<ChunkWork.Thing> got = new ArrayList<>();
      for (ChunkWork.Thing t : all) {
         if (t.x() >= x0 && t.x() <= x1 && t.z() >= z0 && t.z() <= z1) {
            got.add(t);
         }
      }

      return got;
   }

   /**
    * The castle building's entities (step 4): statues at the grand stair's foot (the user's pick CR-60, "statues (armour
    * stands) at the foot"), an armour stand either side of the central flight in the castle's best armour, facing down
    * the hall; the rooms' (`CastleRooms.things`); more to come (armour stands as guards everywhere till a guards mod: the
    * user's note on CR-04).
    */
   private List<ChunkWork.Thing> makeThings() {
      List<ChunkWork.Thing> got = new ArrayList<>();
      // (The entrance room's paintings, 0z.6: hung where its built walls are bare, so the whole castle is made once here.)
      if (!this.rooms.entries.isEmpty()) {
         double[] r = this.c.reach();
         got.addAll(this.rooms.entryPaintings(this.blocks((int)Math.floor(r[0]) - 8, (int)Math.floor(r[1]) - 8, (int)Math.ceil(r[2]) + 8, (int)Math.ceil(r[3]) + 8)));
      }

      if (this.hall != null && this.hall[0] != 0) {
         int far = this.hall[2] - 4;
         int down = this.wayOf(new int[]{-this.back[0], -this.back[1]});
         for (int a : new int[]{4, far - 1}) {
            int[] w = this.hallAt(a, 4);
            got.add(new ChunkWork.Thing(ChunkWork.Thing.STAND, w[0], this.c.floor + 1, w[1], down,
               Showcase.item(Showcase.ARMOUR_ARMED, Showcase.tier(this.c.capital, false, Math.floorMod(w[0] * 31 + w[1], 100)))));
         }
      }

      // The rooms' (the throne hall's paintings, CR-01).
      got.addAll(this.rooms.things());
      return got;
   }

   /**
    * The rooms' name boards (S4d3, CR-65; one inside every room since the 28th list's 0z.7, `CastleRooms.roomBoards`)
    * standing in a box of columns {x0, z0, x1, z1} (a chunk); the first call makes the whole castle once to place them.
    */
   List<ChunkWork.Board> boards(int x0, int z0, int x1, int z1) {
      List<ChunkWork.Board> all = this.boards;
      if (all == null) {
         synchronized (this) {
            if (this.boards == null) {
               double[] r = this.c.reach();
               int[] box = {(int)Math.floor(r[0]) - 8, (int)Math.floor(r[1]) - 8, (int)Math.ceil(r[2]) + 8, (int)Math.ceil(r[3]) + 8};
               List<ChunkWork.Board> made = new ArrayList<>(this.rooms.boards);
               made.addAll(this.rooms.roomBoards(this.blocks(box[0], box[1], box[2], box[3]), this.things(box[0], box[1], box[2], box[3])));
               this.boards = made;
            }

            all = this.boards;
         }
      }

      List<ChunkWork.Board> got = new ArrayList<>();
      for (ChunkWork.Board b : all) {
         if (b.x() >= x0 && b.x() <= x1 && b.z() >= z0 && b.z() <= z1) {
            got.add(b);
         }
      }

      return got;
   }

   /** The entrance hall's bounds {x0, z0, x1, z1} (the workbench's close look), or null. */
   int[] hallBox() {
      if (this.hall == null) {
         return null;
      }

      int[] p = this.hall[0] == 0 ? this.fromFrame(-this.hall[2] / 2, this.hall[1]) : this.fromFrame(this.hall[0] * (PASSAGE_HALF + 1), this.hall[1]);
      int[] q = this.hall[0] == 0 ? this.fromFrame(this.hall[2] / 2, this.hall[1] + HALL_D - 3)
         : this.fromFrame(this.hall[0] * (PASSAGE_HALF + this.hall[2]), this.hall[1] + HALL_D - 1);
      return new int[]{Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.max(p[0], q[0]), Math.max(p[1], q[1])};
   }

   /** Whether a block lies in the entrance hall (its walls included). */
   boolean inHall(int x, int z) {
      return this.hallPlace(x, z) != null;
   }

   /** The world blocks {x0, z0, x1, z1} of a rectangle in the front's frame: u across from the front's middle, v back. */
   private int[] box(int u0, int v0, int u1, int v1) {
      int ax = this.frontMid[0] + this.across[0] * u0 + this.back[0] * v0;
      int az = this.frontMid[1] + this.across[1] * u0 + this.back[1] * v0;
      int bx = this.frontMid[0] + this.across[0] * u1 + this.back[0] * v1;
      int bz = this.frontMid[1] + this.across[1] * u1 + this.back[1] * v1;
      return new int[]{Math.min(ax, bx), Math.min(az, bz), Math.max(ax, bx), Math.max(az, bz)};
   }

   static boolean in(int[] box, int x, int z) {
      return box != null && x >= box[0] && x <= box[2] && z >= box[1] && z <= box[3];
   }

   /** The front's frame's unit vectors (for tests): across it, back from it. */
   int[] across() {
      return this.across.clone();
   }

   int[] back() {
      return this.back.clone();
   }

   /** A block's v: back from the front side's middle block. */
   private int v(int x, int z) {
      return (x - this.frontMid[0]) * this.back[0] + (z - this.frontMid[1]) * this.back[1];
   }

   /** The wing (index) a block lies in, or -1. */
   int wing(int x, int z) {
      for (int i = 0; i < this.c.wings.size(); i++) {
         if (this.c.wings.get(i).contains(x + 0.5, z + 0.5)) {
            return i;
         }
      }

      return -1;
   }

   private int storeys(int i) {
      return this.c.wings.get(i).storeys();
   }

   int eaves(int i) {
      return this.c.floor + this.storeys(i) * STOREY;
   }

   /** Whether a block lies in the castle's outer part, between its outer walls and the band line, a floor or two lower (0x.45). */
   boolean outerPart(int x, int z) {
      return this.c.outerPart(x + 0.5, z + 0.5);
   }

   /** Wing i's floors at a block: the outer part's fewer (0x.45). */
   int storeys(int i, int x, int z) {
      return this.outerPart(x, z) ? Math.min(this.storeys(i), this.c.outerStoreys) : this.storeys(i);
   }

   /** Wing i's eaves at a block: the outer part's lower. */
   int eaves(int i, int x, int z) {
      return this.c.floor + this.storeys(i, x, z) * STOREY;
   }

   /**
    * Whether a block of the inner part stands beside the outer part: there the inner part's wall rises over the outer
    * part's roof, with its windows (0x.45); under the outer part's eaves the rooms reach through.
    */
   boolean step(int x, int z) {
      if (this.outerPart(x, z) || this.wing(x, z) < 0) {
         return false;
      }

      for (int[] d : WAYS) {
         if (this.wing(x + d[0], z + d[1]) >= 0 && this.outerPart(x + d[0], z + d[1])) {
            return true;
         }
      }

      return false;
   }

   /** The floors with rooms at a block of wing i: a step's those under the outer part's eaves (above them it is wall). */
   int roomStoreys(int i, int x, int z) {
      return this.step(x, z) ? Math.min(this.storeys(i), this.c.outerStoreys) : this.storeys(i, x, z);
   }

   /** A block's distance to wing i's stretch of the band line. */
   private double bandLine(int i, double x, double z) {
      return this.c.bandLine(i, x, z);
   }

   /** Whether wing i builds the wall toward block (x, z): outside the building or the court, yes; another wing, the taller (the first of two alike). */
   private boolean owns(int i, int x, int z) {
      int j = this.wing(x, z);
      return j < 0 || this.storeys(i) > this.storeys(j) || this.storeys(i) == this.storeys(j) && i < j;
   }

   /** A block's place: 0 outside every wing, 1 a wall, 2 inside. */
   int cell(int x, int z) {
      int i = this.wing(x, z);
      if (i < 0) {
         return 0;
      }

      for (int[] d : WAYS) {
         int j = this.wing(x + d[0], z + d[1]);
         if (j != i && this.owns(i, x + d[0], z + d[1])) {
            return 1;
         }
      }

      return 2;
   }

   /** Whether a wall block looks out (onto the yard or the court). */
   boolean looksOut(int x, int z) {
      for (int[] d : WAYS) {
         if (this.wing(x + d[0], z + d[1]) < 0) {
            return true;
         }
      }

      return false;
   }

   /**
    * A block's depth into wing i's roof: the outer part's from the nearer of its outer side and the band line (where it
    * meets the inner part's wall), the inner part's from the nearer of the band line and its court side (a solid castle's
    * inner part a pyramid from the band line).
    */
   private double roofDepth(int i, double x, double z) {
      return this.c.roofDepth(i, x, z);
   }

   /** A block's distance to the outer part's valley (the band line, where its roof meets the inner part's wall); MAX_VALUE inside. */
   private double valley(int i, double x, double z) {
      return this.c.valley(i, x, z);
   }

   /**
    * Whether wing i's inner part has floors over the outer part's eaves: there the walkways go on along its wall over the
    * outer roof (the user left CR-63's "only on the floors the outer ring has" unticked), the outer roof starting a
    * terrace's depth (GALLERY) out from that wall.
    */
   boolean terraced(int i) {
      return this.c.terraced(i);
   }

   /** The wing whose terrace (see `terraced`) an outer part's block inside it carries, or -1: within GALLERY of the band line. */
   int terrace(int x, int z) {
      int i = this.wing(x, z);
      if (i < 0 || !this.outerPart(x, z) || !this.terraced(i) || this.cell(x, z) != 2 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
         return -1;
      }

      return this.bandLine(i, x + 0.5, z + 0.5) <= GALLERY ? i : -1;
   }

   /** Whether a terrace's block is on its edge (its parapet's row): beside the outer part's roof (any of its eight neighbours). */
   boolean terraceEdge(int x, int z) {
      for (int[] d : AROUND) {
         int ox = x + d[0];
         int oz = z + d[1];
         if (this.wing(ox, oz) >= 0 && this.outerPart(ox, oz) && this.cell(ox, oz) == 2 && this.terrace(ox, oz) < 0 && this.c.towerAt(ox + 0.5, oz + 0.5) == null) {
            return true;
         }
      }

      return false;
   }

   /** Whether a terrace's block is a walk (not its edge) on floor k: the terrace itself at the outer eaves, a walkway over it. */
   boolean terraceWalk(int x, int z, int k) {
      int i = this.terrace(x, z);
      return i >= 0 && k >= this.c.outerStoreys && k < this.storeys(i) && !this.terraceEdge(x, z);
   }

   /**
    * A terrace's column (see `terraced`): its floor the flat roof at the outer eaves, a parapet on its edge; on every floor
    * of the inner part over it a walkway on corbels along the inner part's wall, a parapet on its edge, a lantern under it
    * every eighth block by the wall.
    */
   private void terraceColumn(int i, int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      boolean edge = this.terraceEdge(x, z);
      int ground = c.floor + c.outerStoreys * STOREY;
      // (Its floor whole, over a stair's well too: no roof over it now.)
      out.add(new ChunkWork.Block(x, ground, z, Material.FLAT_ROOF));
      if (edge) {
         out.add(new ChunkWork.Block(x, ground + 1, z, Material.PARAPET));
      }

      // (Toward the wall: the way nearest the nearest point of the band line.)
      int side = c.wings.get(i).side();
      double[] p = c.band[side];
      double[] q = c.band[(side + 1) % c.n];
      double ex = q[0] - p[0];
      double ez = q[1] - p[1];
      double s = Math.max(0.0, Math.min(1.0, ((x + 0.5 - p[0]) * ex + (z + 0.5 - p[1]) * ez) / (ex * ex + ez * ez)));
      double nx = p[0] + ex * s - (x + 0.5);
      double nz = p[1] + ez * s - (z + 0.5);
      int toWall = 0;
      for (int d = 1; d < 4; d++) {
         toWall = WAYS[d][0] * nx + WAYS[d][1] * nz > WAYS[toWall][0] * nx + WAYS[toWall][1] * nz ? d : toWall;
      }

      boolean byWall = this.step(x + WAYS[toWall][0], z + WAYS[toWall][1]);
      boolean lamp = byWall && Math.floorMod((int)Math.floor(this.along(i, x + 0.5, z + 0.5)), 8) == 4;
      for (int k = c.outerStoreys + 1; k < this.storeys(i); k++) {
         int y = c.floor + k * STOREY;
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK, Material.Shape.SLAB_TOP, -1));
         if (edge) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.PARAPET));
            out.add(new ChunkWork.Block(x, y - 1, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, toWall));
         }

         if (lamp) {
            out.add(new ChunkWork.Block(x, y - 1, z, Material.LANTERN_HANGING));
         }
      }
   }

   /** Whether a block's roof falls to the valley (nearer it than to the outer or the court side). */
   private boolean towardValley(int i, double x, double z) {
      return this.c.towardValley(i, x, z);
   }

   /** The way a roof's step faces at a block: toward where its depth grows (the nearest axis way). */
   private int uphill(int i, int x, int z) {
      double here = this.roofDepth(i, x + 0.5, z + 0.5);
      int best = 0;
      double gain = -Double.MAX_VALUE;
      for (int w = 0; w < 4; w++) {
         double g = this.roofDepth(i, x + 0.5 + WAYS[w][0], z + 0.5 + WAYS[w][1]) - here;
         if (g > gain) {
            gain = g;
            best = w;
         }
      }

      return best;
   }

   /** The half depth of the pile a block's roof is on (where its ridge is): the outer part's, the inner part's. */
   private double pileHalf(double x, double z) {
      double cos = Math.cos(Math.PI / this.c.n);
      if (this.c.outerPart(x, z)) {
         return (this.c.radius - this.c.bandRadius) * cos / 2.0;
      }

      return this.c.solid ? Double.MAX_VALUE : (this.c.bandRadius - this.c.courtRadius) * cos / 2.0;
   }

   /** Whether a block is beside a door, the passage's mouth or an opening (no glass there: the user's rule). */
   boolean besideDoor(int x, int z) {
      if (this.passage != null && x >= this.passage[0] - 1 && x <= this.passage[2] + 1 && z >= this.passage[1] - 1 && z <= this.passage[3] + 1) {
         return true;
      }

      if (this.c.solid && Math.abs(x - this.frontMid[0]) + Math.abs(z - this.frontMid[1]) <= 3 && Math.abs(this.v(x, z)) <= 1) {
         return true;
      }

      for (int[] d : this.courtDoor) {
         if (d != null && Math.abs(x - d[0]) <= 1 && Math.abs(z - d[1]) <= 1) {
            return true;
         }
      }

      if (this.slantBeside.contains(colKey(x, z))) {
         return true;
      }

      for (PolygonCastle.Tower t : this.c.towers) {
         if (Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.r() + 2.0) {
            for (int[] d : this.doorways(t)) {
               if (d[3] == 0 && Math.abs(x - d[0]) <= 1 && Math.abs(z - d[1]) <= 1) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** Whether a block holds a door, and its way out; -1 none. A solid castle's double door is its front's middle two. */
   int doorAt(int x, int z) {
      if (this.c.solid) {
         int u = (x - this.frontMid[0]) * this.across[0] + (z - this.frontMid[1]) * this.across[1];
         return this.v(x, z) == 0 && (u == 0 || u == -1) ? this.c.front : -1;
      }

      for (int[] d : this.courtDoor) {
         if (d != null && d[0] == x && d[1] == z) {
            return d[2];
         }
      }

      return -1;
   }

   /** Wing i's court door: the wall block nearest its court side's middle with the court straight out and the wing straight in. */
   /** The throne hall's place (see `throne`): centred on the main wing's court door, or null. */
   private double[] findThrone() {
      int main = -1;
      for (int i = 0; i < this.c.wings.size() && main < 0; i++) {
         main = this.c.wings.get(i).role() == PolygonCastle.MAIN ? i : -1;
      }

      if (this.c.solid && main >= 0 && this.c.wings.get(main).storeys() >= 4) {
         return this.solidThrone(main);
      }

      if (this.c.solid || main < 0 || this.courtDoor[main] == null || this.c.wings.get(main).storeys() < 4) {
         return null;
      }

      // (Its side walls the first block of the room each starts, straight along the world's grid (R1): the far one's cut a
      // block short, so the two stand alike either side of the door's middle.)
      double mid = this.square(main, this.courtDoor[main][0] + 0.5, this.courtDoor[main][1] + 0.5);
      double half = Math.max(6.5, Math.floor(this.c.depth / 4.0) + 0.5);
      return new double[]{main, mid - half, mid + half - 1.0, mid, half};
   }

   /**
    * A solid castle's two-floor throne hall (P11, the user's pick "solid throne hall": "Two storeys where it fits": a main
    * wing of four floors or more): no court door to centre on, so the main wing's middle, moved along the run off its stair
    * (two blocks clear) where that falls in it, and narrowed where it must; null where it fits nowhere.
    */
   private double[] solidThrone(int main) {
      PolygonCastle.Wing w = this.c.wings.get(main);
      double half = Math.max(6.5, Math.floor(this.c.depth / 4.0) + 0.5);
      double len = this.square(main, w.b()[0], w.b()[1]);
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      double[] r = this.c.reach();
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            if (this.onStair(main, x, z)) {
               double t = this.square(main, x + 0.5, z + 0.5);
               lo = Math.min(lo, t);
               hi = Math.max(hi, t);
            }
         }
      }

      // (Narrower, down to the court halls' least, where the stair leaves too little either side at full width.)
      double base = Math.floor(len / 2.0) + 0.5;
      for (double h = half; h >= 6.5; h -= 1.0) {
         for (int o = 0; o < len; o++) {
            for (int sgn : new int[]{1, -1}) {
               double mid = base + sgn * o;
               if (mid - h < 2.0 || mid + h > len - 2.0 || hi >= mid - h - 2.0 && lo < mid + h + 2.0) {
                  continue;
               }

               return new double[]{main, mid - h, mid + h - 1.0, mid, h};
            }
         }
      }

      return null;
   }

   /** Whether a block of wing i lies in the throne hall (its run), on any floor. */
   boolean inThrone(int i, int x, int z) {
      if (this.throne == null || i != (int)this.throne[0]) {
         return false;
      }

      double t = this.square(i, x + 0.5, z + 0.5);
      return t >= this.throne[1] && t < this.throne[2];
   }

   /**
    * A place along wing i's run square to the world: its coordinate along the world axis nearest the run, from the wing's
    * first outer corner (the rooms' cross walls run straight across it, R1; `CastleRooms.place`).
    */
   double square(int i, double x, double z) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      int[] a = WAYS[CastleRooms.squareWay(w.b()[0] - w.a()[0], w.b()[1] - w.a()[1])];
      return (x - w.a()[0]) * a[0] + (z - w.a()[1]) * a[1];
   }

   private int[] findCourtDoor(int i) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      double[] m = PolygonCastle.mid(w.ia(), w.ib());
      int[] best = null;
      double near = Double.MAX_VALUE;
      for (int x = (int)Math.floor(m[0]) - 8; x <= (int)Math.floor(m[0]) + 8; x++) {
         for (int z = (int)Math.floor(m[1]) - 8; z <= (int)Math.floor(m[1]) + 8; z++) {
            if (this.wing(x, z) != i || this.cell(x, z) != 1 || in(this.passage, x, z) || this.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            for (int d = 0; d < 4; d++) {
               int ox = x + WAYS[d][0];
               int oz = z + WAYS[d][1];
               int ix = x - WAYS[d][0];
               int iz = z - WAYS[d][1];
               boolean court = this.c.inCourt(ox + 0.5, oz + 0.5) && this.wing(ox, oz) < 0;
               boolean inside = this.wing(ix, iz) == i && this.cell(ix, iz) == 2;
               double dist = Fast.hypot(x + 0.5 - m[0], z + 0.5 - m[1]);
               if (court && inside && dist < near) {
                  near = dist;
                  best = new int[]{x, z, d};
               }
            }
         }
      }

      return best;
   }

   /**
    * Wing i's stair: a switchback of flights two wide (the 26th list's 0x.1, "bigger castles could have smaller 2 block
    * width stairs on the corners"; one wide before), STOREY steps each, square to the world along the axis nearer the
    * wing's run, inside it near its first corner, clear of its doors: {x, z of the first row's first step, along x 1 / 0}.
    * Rows 0 and 1 the even flights', 2 and 3 the odd ones'.
    */
   private int[] findStair(int i) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      if (w.storeys() < 2) {
         return null;
      }

      boolean alongX = Math.abs(w.b()[0] - w.a()[0]) >= Math.abs(w.b()[1] - w.a()[1]);
      // (Near the wing's first quarter, in the inner part's middle so it climbs every floor (0x.45); failing room there,
      // halfway in.)
      int k = w.side();
      double[] bandMid = PolygonCastle.mid(this.c.band[k], this.c.band[(k + 1) % this.c.n]);
      double[] courtMid = this.c.solid ? new double[]{this.c.cx, this.c.cz} : PolygonCastle.mid(w.ia(), w.ib());
      double[][] targets = {PolygonCastle.mid(bandMid, courtMid), PolygonCastle.mid(PolygonCastle.mid(w.a(), w.b()), courtMid)};
      for (int pass = 0; pass < 2; pass++) {
         double[] inward = targets[pass];
         double tx = w.a()[0] + (w.b()[0] - w.a()[0]) * 0.3 + (inward[0] - PolygonCastle.mid(w.a(), w.b())[0]);
         double tz = w.a()[1] + (w.b()[1] - w.a()[1]) * 0.3 + (inward[1] - PolygonCastle.mid(w.a(), w.b())[1]);
         int[] best = null;
         double near = Double.MAX_VALUE;
         for (int x = (int)tx - 24; x <= (int)tx + 24; x++) {
            for (int z = (int)tz - 24; z <= (int)tz + 24; z++) {
               double dist = Fast.hypot(x - tx, z - tz);
               if (dist >= near || !this.stairFits(i, x, z, alongX, pass == 1)) {
                  continue;
               }

               near = dist;
               best = new int[]{x, z, alongX ? 1 : 0};
            }
         }

         if (best != null) {
            return best;
         }
      }

      return null;
   }

   /** Whether a stair of two rows, a landing block at each end, fits inside wing i from (x, z) (all in the inner part, unless `anywhere`). */
   private boolean stairFits(int i, int x, int z, boolean alongX, boolean anywhere) {
      for (int a = -1; a <= STOREY; a++) {
         for (int r = 0; r < STAIR_ROWS; r++) {
            int bx = alongX ? x + a : x + r;
            int bz = alongX ? z + r : z + a;
            if (this.wing(bx, bz) != i || this.cell(bx, bz) != 2 || in(this.passage, bx, bz) || this.besideDoor(bx, bz)
               || this.c.towerAt(bx + 0.5, bz + 0.5) != null || !anywhere && (this.outerPart(bx, bz) || this.step(bx, bz))
               || this.hallPlace(bx, bz) != null || this.hallPlace(bx + 1, bz) != null || this.hallPlace(bx - 1, bz) != null
               || this.hallPlace(bx, bz + 1) != null || this.hallPlace(bx, bz - 1) != null) {
               return false;
            }

            for (int[] o : this.findOpeningRaw(i)) {
               if (Math.abs(o[0] - bx) <= 1 && Math.abs(o[1] - bz) <= 1) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** Whether a block lies on wing i's stair (either row). */
   boolean onStair(int i, int x, int z) {
      int[] s = this.stairs[i];
      if (s == null) {
         return false;
      }

      boolean alongX = s[2] == 1;
      int a = alongX ? x - s[0] : z - s[1];
      int r = alongX ? z - s[1] : x - s[0];
      return a >= 0 && a < STOREY && r >= 0 && r < STAIR_ROWS;
   }

   /** A wing stair's rows: two flights two wide side by side. */
   static final int STAIR_ROWS = 4;

   private final Map<Integer, List<int[]>> rawOpenings = new HashMap<>();

   /** The two wall blocks wing i opens toward wing i + 1 (round the ring) where it owns the wall between them. */
   private List<int[]> findOpeningRaw(int i) {
      return this.rawOpenings.computeIfAbsent(i, k -> {
         List<int[]> got = new ArrayList<>();
         int n = this.c.wings.size();
         int j = (i + 1) % n;
         if (this.c.solid && n < 3) {
            return got;
         }

         PolygonCastle.Wing w = this.c.wings.get(i);
         // The wall between them runs from the outer corner b to the court corner ib: its middle.
         double[] m = PolygonCastle.mid(w.b(), w.ib());
         List<int[]> walls = new ArrayList<>();
         for (int x = (int)Math.floor(m[0]) - 4; x <= (int)Math.floor(m[0]) + 4; x++) {
            for (int z = (int)Math.floor(m[1]) - 4; z <= (int)Math.floor(m[1]) + 4; z++) {
               int owner = this.wing(x, z);
               if ((owner == i || owner == j) && this.cell(x, z) == 1 && !this.looksOut(x, z)) {
                  walls.add(new int[]{x, z});
               }
            }
         }

         walls.sort((p, q) -> Double.compare(Fast.hypot(p[0] + 0.5 - m[0], p[1] + 0.5 - m[1]), Fast.hypot(q[0] + 0.5 - m[0], q[1] + 0.5 - m[1])));
         for (int[] p : walls) {
            if (got.size() < 3) {
               got.add(p);
            }
         }

         return got;
      });
   }

   private List<int[]> findOpening(int i) {
      return this.findOpeningRaw(i);
   }

   /**
    * The doors where the wall between two wings slants (the 30th list's 1b.10, "for the rooms that have archways, if their
    * wall is on an angle then give them a door instead of a archway"), by block and floor (`floorKey`): {role, facing}: 0
    * the door, 1 the way on through the wall behind it (a slanting wall's steps make it two thick there), 2 a frame where a
    * room's floor met the door's side (0x.39: "doors should get a block on each side"). On a floor with one the opening's
    * other blocks are walled (`slantShut`); on one with none, and in a straight wall, it stays open, three wide.
    */
   private final Map<Long, int[]> slantDoors = new HashMap<>();
   private final java.util.Set<Long> slantShut = new java.util.HashSet<>();
   /** The columns within a block of such a door (no glass there: `besideDoor`). */
   private final java.util.Set<Long> slantBeside = new java.util.HashSet<>();

   private static long colKey(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private static long floorKey(int x, int z, int f) {
      return ((long)(x & 0xFFFFFFF) << 36) | ((long)(z & 0xFFFFFFF) << 8) | (f & 0xFF);
   }

   /** The doors in slanting walls between wings (see `slantDoors`): {x, z, floor} each. */
   List<int[]> slantDoorSpots() {
      List<int[]> got = new ArrayList<>();
      for (Map.Entry<Long, int[]> e : this.slantDoors.entrySet()) {
         long k = e.getKey();
         if (e.getValue()[0] == 0) {
            got.add(new int[]{(int)(k >> 36) << 4 >> 4, (int)((k >> 8) & 0xFFFFFFF) << 4 >> 4, (int)(k & 0xFF)});
         }
      }

      got.sort(java.util.Comparator.comparingInt((int[] q) -> q[2]).thenComparingInt(q -> q[0]).thenComparingInt(q -> q[1]));
      return got;
   }

   /** A block's part on floor f in a door in a slanting wall between wings (see `slantDoors`): {role, facing}, or null. */
   int[] slantDoor(int x, int z, int f) {
      return this.slantDoors.get(floorKey(x, z, f));
   }

   /**
    * Wing i's opening toward the next wing given a door on each floor where the wall between them slants (its blocks in no
    * one row of the grid): the block nearest the wall's middle with a room of one wing straight in front and of the other
    * straight behind on that floor, through the wall one block thick, else two.
    */
   private void findSlantDoor(int i) {
      List<int[]> os = this.openings.get(i);
      boolean sameX = true;
      boolean sameZ = true;
      for (int[] o : os) {
         sameX &= o[0] == os.get(0)[0];
         sameZ &= o[1] == os.get(0)[1];
      }

      if (os.size() < 2 || sameX || sameZ) {
         return;
      }

      int j = (i + 1) % this.c.wings.size();
      for (int f = 0; f < Math.max(this.storeys(i), this.storeys(j)); f++) {
         int[] best = null;
         for (int thick = 1; thick <= 2 && best == null; thick++) {
            for (int n = 0; n < os.size() && best == null; n++) {
               int[] o = os.get(n);
               for (int w = 0; w < 4 && best == null; w++) {
                  int fx = o[0] + WAYS[w][0];
                  int fz = o[1] + WAYS[w][1];
                  int bx = o[0] - WAYS[w][0] * thick;
                  int bz = o[1] - WAYS[w][1] * thick;
                  int a = this.wing(fx, fz);
                  int b = this.wing(bx, bz);
                  boolean ok = this.cell(fx, fz) == 2 && this.cell(bx, bz) == 2 && a != b && (a == i || a == j) && (b == i || b == j)
                     && this.roomStoreys(a, fx, fz) > f && this.roomStoreys(b, bx, bz) > f && this.c.towerAt(fx + 0.5, fz + 0.5) == null
                     && this.c.towerAt(bx + 0.5, bz + 0.5) == null && this.c.towerAt(o[0] + 0.5, o[1] + 0.5) == null;
                  if (thick == 2) {
                     int px = o[0] - WAYS[w][0];
                     int pz = o[1] - WAYS[w][1];
                     ok &= this.cell(px, pz) == 1 && !this.looksOut(px, pz) && this.c.towerAt(px + 0.5, pz + 0.5) == null;
                  }

                  if (ok) {
                     best = new int[]{o[0], o[1], w, thick, a};
                  }
               }
            }
         }

         if (best == null) {
            continue;
         }

         for (int[] o : os) {
            this.slantShut.add(floorKey(o[0], o[1], f));
         }

         int w = best[2];
         int[] side = WAYS[(w + 1) % 4];
         this.slantDoors.put(floorKey(best[0], best[1], f), new int[]{0, w});
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               this.slantBeside.add(colKey(best[0] + dx, best[1] + dz));
            }
         }

         // (Beside the door a frame where a room's floor meets it; beside the way on behind it one where the door's own room
         // does, else a body would step round the door.)
         for (int t = 0; t < best[3]; t++) {
            int x = best[0] - WAYS[w][0] * t;
            int z = best[1] - WAYS[w][1] * t;
            if (t == 1) {
               this.slantDoors.put(floorKey(x, z, f), new int[]{1, -1});
            }

            for (int e = -1; e <= 1; e += 2) {
               int sx = x + side[0] * e;
               int sz = z + side[1] * e;
               int sw = this.wing(sx, sz);
               if (sw >= 0 && this.cell(sx, sz) == 2 && this.roomStoreys(sw, sx, sz) > f && this.c.towerAt(sx + 0.5, sz + 0.5) == null && (t == 0 || sw == best[4])) {
                  this.slantDoors.put(floorKey(sx, sz, f), new int[]{2, -1});
               }
            }
         }
      }
   }

   private boolean opening(int x, int z) {
      for (List<int[]> os : this.openings) {
         for (int[] o : os) {
            if (o[0] == x && o[1] == z) {
               return true;
            }
         }
      }

      return false;
   }

   /** The roofing (see the constructor): terracotta in hot lands, tile, slate or prismarine in temperate ones. */
   Material roofing() {
      return this.roofing;
   }

   /**
    * A roof's edge (the 26th list's 0x.36, "the boundaries of the roofs should have a darker or brighter color"; the
    * user's pick CR-70, "dark in temperate and cold lands, bright in hot ones"): ROOF_TRIM, darker than the slate,
    * brighter than the desert's red roofs; dark oak, darker than a capital's copper.
    */
   private Material trim() {
      return this.roofing() == Material.ROOF_COPPER ? Material.ROOF_EDGE : Material.ROOF_TRIM;
   }

   /**
    * Whether this castle's upper floors are half-timbered, stone for the two lowest floors: cold lands, and temperate ones
    * too since the user's pick of 2026-11-05 ("B: All upper storeys", as the snowy castles; the mansion's "Timber framing
    * and beams" for the castles, `docs/picks/core-2026-11-05-castle-timber.json`); hot lands' stay stone.
    */
   private boolean timbered() {
      return this.climate != Style.Climate.HOT;
   }

   /** The floors built in stone under a cold castle's half-timber. */
   static final int STONE_FLOORS = 2;

   /** The castle building's blocks in a box of columns {x0, z0, x1, z1} (a chunk): wings, court, grand stair. */
   List<ChunkWork.Block> blocks(int x0, int z0, int x1, int z1) {
      List<ChunkWork.Block> out = new ArrayList<>();
      double[] r = this.c.reach();
      int bx0 = Math.max(x0, (int)Math.floor(r[0]) - 8);
      int bz0 = Math.max(z0, (int)Math.floor(r[1]) - 8);
      int bx1 = Math.min(x1, (int)Math.ceil(r[2]) + 8);
      int bz1 = Math.min(z1, (int)Math.ceil(r[3]) + 8);
      for (int x = bx0; x <= bx1; x++) {
         for (int z = bz0; z <= bz1; z++) {
            PolygonCastle.Tower t = this.c.towerAt(x + 0.5, z + 0.5);
            if (t != null) {
               this.towerColumn(t, x, z, out);
               this.dungeon.column(x, z, out);
               continue;
            }

            int from = out.size();
            int i = this.wing(x, z);
            if (i >= 0) {
               this.wingColumn(i, x, z, out);
            } else if (this.c.inCourt(x + 0.5, z + 0.5)) {
               this.courtColumn(x, z, out);
               this.facadeColumn(x, z, true, out);
            } else if (in(this.stair, x, z)) {
               this.stairColumn(x, z, out);
            } else {
               this.facadeColumn(x, z, false, out);
            }

            // (The walkway round the outside walls over the yard and the grand stair, 0x.4.)
            if (i < 0 && !this.c.inCourt(x + 0.5, z + 0.5)) {
               this.ledgeColumn(this.walkway(x, z), false, x, z, out);
            }

            this.eaveColumn(x, z, out);
            this.towerBeams(x, z, out, from);
            // The dungeon under the keep, carved after (step E1); the crypt under the chapel after it (E3), the cellars
            // under the main wing (E4).
            this.dungeon.column(x, z, out);
            this.crypt.column(x, z, out);
            this.cellar.column(x, z, out);
            // (Their flights' stair halls on the ground floor, 0z.9.)
            this.crypt.hallColumn(x, z, out);
            this.cellar.hallColumn(x, z, out);
            // (The steps up to the towers' doors from the yard, 0z.1.)
            this.yardStepColumn(x, z, out);
         }
      }

      // Patterned slate (the nobles' houses' RT-8): every third course of the roofs in polished blackstone.
      if (this.patterned) {
         out.replaceAll(b -> b.material() == Material.ROOF_DARK && Math.floorMod(b.y() - this.c.floor, 3) == 2
            ? new ChunkWork.Block(b.x(), b.y(), b.z(), Material.ROOF_BLACKSTONE, b.shape(), b.facing()) : b);
      }

      return out;
   }

   private void wingColumn(int i, int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int cell = this.cell(x, z);
      int eaves = this.eaves(i, x, z);
      int storeys = this.storeys(i, x, z);
      boolean look = cell == 1 && this.looksOut(x, z);
      boolean passage = in(this.passage, x, z);
      for (int y = c.base + 1; y < c.floor; y++) {
         out.add(new ChunkWork.Block(x, y, z, look ? Material.WALL_DARK : Material.FILL));
      }

      out.add(new ChunkWork.Block(x, c.floor, z, passage ? Material.PAVING : cell == 1 ? Material.WALL_DARK : Material.HOUSE_FLOOR));
      int[] hp = this.hallPlace(x, z);
      if (hp != null && this.hall[0] == 0) {
         this.solidHallColumn(i, x, z, hp[0], hp[1], storeys, out);
      } else if (hp != null) {
         this.hallColumn(i, x, z, hp[0], hp[1], storeys, out);
      } else if (cell == 1) {
         int door = this.doorAt(x, z);
         boolean opening = this.opening(x, z);
         int shared = 0;
         if (opening) {
            for (int[] d : WAYS) {
               int j = this.wing(x + d[0], z + d[1]);
               if (j >= 0 && j != i) {
                  shared = Math.max(shared, Math.min(storeys, this.storeys(j, x + d[0], z + d[1])));
               }
            }
         }

         // (Windows every fourth block along the wall, by the wall's own run; not near a corner tower, nor by a door.)
         PolygonCastle.Wing w = c.wings.get(i);
         double[] ux = {w.b()[0] - w.a()[0], w.b()[1] - w.a()[1]};
         double len = Fast.hypot(ux[0], ux[1]);
         double t = ((x + 0.5 - w.a()[0]) * ux[0] + (z + 0.5 - w.a()[1]) * ux[1]) / len;
         boolean nearCorner = false;
         for (double[] p : c.outer) {
            nearCorner |= Fast.hypot(x + 0.5 - p[0], z + 0.5 - p[1]) < 10.0;
         }

         if (c.court != null) {
            for (double[] p : c.court) {
               nearCorner |= Fast.hypot(x + 0.5 - p[0], z + 0.5 - p[1]) < 5.0;
            }
         }

         // (No glass on a corner of the wall, where a slanting wall steps: the 26th list's 0x.16, "glass placed on a corner
         // looks wierd in minecraft".)
         boolean glass = look && Math.floorMod((int)Math.floor(t), 4) == 1 && !nearCorner && !this.besideDoor(x, z) && !this.bend(x, z);
         boolean frame = this.frame(x, z);
         // (The passage's mouth: its two side blocks' top an arch's springing.)
         int arch = -1;
         if (passage && this.passage != null) {
            arch = this.back[0] == 0 ? (x == this.passage[0] ? 3 : x == this.passage[2] ? 1 : -1) : (z == this.passage[1] ? 0 : z == this.passage[3] ? 2 : -1);
         }

         for (int y = c.floor + 1; y <= eaves; y++) {
            int up = y - c.floor;
            int storey = Math.min(storeys - 1, (up - 1) / STOREY);
            int inStorey = up - storey * STOREY;
            if (passage && up == 5 && arch >= 0) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL, Material.Shape.STAIRS_TOP, arch));
               continue;
            }

            if (passage && up <= 5) {
               continue;
            }

            if (door >= 0 && up <= 2) {
               out.add(new ChunkWork.Block(x, y, z, up == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, door));
               continue;
            }

            if (door >= 0 && up == 3 || frame && up <= 3 || passage && up == 6) {
               out.add(new ChunkWork.Block(x, y, z, Material.MARKER_LANDMARK));
               continue;
            }

            // A door onto a gallery over the court or a walkway outside (0x.4).
            int bd = this.rooms.balconyDoor(x, z, storey);
            if (bd >= 0 && storey >= 1 && inStorey <= 3) {
               out.add(inStorey == 3 ? new ChunkWork.Block(x, y, z, Material.MARKER_LANDMARK)
                  : new ChunkWork.Block(x, y, z, inStorey == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, bd));
               continue;
            }

            // (A door where the wall between wings slants, 1b.10: the door, the way on behind it, a chiselled lintel over.)
            int[] sd = this.slantDoor(x, z, storey);
            if (sd != null && sd[0] < 2 && inStorey >= 1 && inStorey <= 3) {
               if (inStorey == 3) {
                  out.add(new ChunkWork.Block(x, y, z, Material.MARKER_LANDMARK));
               } else if (sd[0] == 0) {
                  out.add(new ChunkWork.Block(x, y, z, inStorey == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, sd[1]));
               }

               continue;
            }

            if (opening && storey < shared && inStorey >= 1 && inStorey <= 3 && !this.slantShut.contains(floorKey(x, z, storey))) {
               continue;
            }

            boolean window = glass && inStorey >= 2 && inStorey <= 5;
            Material m = look ? this.stone(x, y, z, this.courtSide(x, z) < 0) : Material.WALL;
            if (this.timbered() && storey >= STONE_FLOORS && !frame) {
               // (Half-timber: a post every fourth block between the windows, a beam at each floor, pale infill: plaster, not birch,
               // the 29th list's 1a.20, "i see birch planks on snow settlement castle, dont use birch on castles".)
               m = Math.floorMod((int)Math.floor(t), 4) == 3 || inStorey <= 1 ? Material.HOUSE_POST : Material.PLASTER;
            }

            out.add(new ChunkWork.Block(x, y, z, window ? Material.WINDOW : m));
         }

         if (look && this.flat()) {
            // (Over a flat roof a parapet and its merlons: 0x.22; the battlements in the darker stone, the user's CR-73.)
            out.add(new ChunkWork.Block(x, eaves + 1, z, Material.WALL_DARK));
            if (Math.floorMod(x + z, 2) == 0) {
               out.add(new ChunkWork.Block(x, eaves + 2, z, Material.WALL_DARK));
            }
         } else if (look && Math.floorMod(x + z, 2) == 0 && !this.timbered()) {
            out.add(new ChunkWork.Block(x, eaves + 1, z, Material.WALL_DARK));
         }
      } else {
         // (The walk behind the parapet, the gutter row, is stone: the attic's planks showed there; a terrace's floor too.)
         boolean terrace = this.terrace(x, z) >= 0;
         boolean gutter = terrace || !this.towardValley(i, x + 0.5, z + 0.5) && this.roofDepth(i, x + 0.5, z + 0.5) < 1.5;
         // (On a step, the inner part's wall over the outer part's roof: its floors only under the outer part's eaves.)
         boolean step = this.step(x, z);
         int low = step ? Math.min(storeys, c.outerStoreys) : storeys;
         for (int k = 1; k <= low; k++) {
            // (None over the throne hall's nave: it is two floors high, S4d.)
            // (Nor over a hidden attic room's ladder, or a hidden end room's, PN-6.)
            if (!this.rooms.overNave(i, x, z, k) && !(k == storeys && this.rooms.atticHole(x, z)) && !this.rooms.shutHole(x, z, k)) {
               out.add(new ChunkWork.Block(x, c.floor + k * STOREY, z, k == storeys && (gutter || this.flat()) ? Material.FLAT_ROOF : Material.HOUSE_FLOOR));
            }
         }

         if (passage) {
            out.add(new ChunkWork.Block(x, c.floor + 6, z, Material.WALL));
         } else if (this.besidePassage(x, z)) {
            for (int y = c.floor + 1; y <= c.floor + 6; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL));
            }
         }

         // Lanterns under each floor's ceiling, every eight blocks, off the stair and the passage.
         if (Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4 && !this.onStair(i, x, z) && !passage && !this.besidePassage(x, z)) {
            for (int k = 1; k <= low; k++) {
               if (!this.rooms.overNave(i, x, z, k) && !this.rooms.underVault(x, z, k)) {
                  out.add(new ChunkWork.Block(x, c.floor + k * STOREY - 1, z, Material.LANTERN_HANGING));
               }
            }
         }

         // The rooms' walls, doorways and furniture on every floor (step D).
         this.rooms.column(i, x, z, out);
         if (step) {
            this.stepWall(i, x, z, c.floor + low * STOREY, eaves, out);
            return;
         }

         if (terrace) {
            this.terraceColumn(i, x, z, out);
            return;
         }
      }

      // (A hot land's castle: its top floor's ceiling the flat roof, behind the parapets, 0x.22.)
      if (this.flat()) {
         return;
      }

      // The roof behind the parapet: from the second row in; toward a deep wing's valley all the way down to a gutter a block
      // over the attic (it showed the attic's planks, the user's screenshot of ~21:00).
      double d = this.roofDepth(i, x + 0.5, z + 0.5);
      boolean valley = this.towardValley(i, x + 0.5, z + 0.5);
      if (d >= 1.5 || valley) {
         int rise = (int)Math.floor((d - 1.0) * this.pitch);
         rise = valley ? Math.max(1, rise) : rise;
         if (c.solid && rise > PYRAMID_CAP) {
            out.add(new ChunkWork.Block(x, eaves + PYRAMID_CAP, z, Material.FLAT_ROOF));
            return;
         }

         int y = eaves + rise;
         // Filled under the roof's step down to a pitch's depth (the user's 26th list, 0x.5, "holes in castle roof": on a
         // pentagon's slanting slopes the next column down can stand two lower, a gap under the step showing the sky).
         for (int j = 1; j <= this.pitch && rise - j >= 1; j++) {
            out.add(new ChunkWork.Block(x, y - j, z, this.roofing()));
         }

         if (valley && rise == 1) {
            out.add(new ChunkWork.Block(x, y, z, Material.FLAT_ROOF));
            return;
         }

         // A dormer: its window (or a side) two high from the eaves, a little roof over it.
         int dormer = c.solid ? 0 : this.dormer(i, x, z);
         if (dormer > 0) {
            out.add(new ChunkWork.Block(x, eaves + 1, z, dormer == 2 ? Material.WINDOW : Material.WALL));
            out.add(new ChunkWork.Block(x, eaves + 2, z, dormer == 2 ? Material.WINDOW : Material.WALL));
            out.add(new ChunkWork.Block(x, eaves + 3, z, this.roofing()));
            if (dormer == 2) {
               out.add(new ChunkWork.Block(x, eaves + 4, z, this.roofing(), Material.Shape.SLAB, -1));
            }

            if (y > eaves + 3) {
               out.add(new ChunkWork.Block(x, y, z, this.roofing(), Material.Shape.STAIRS, this.uphill(i, x, z)));
               for (int j = 1; j <= this.pitch && y - j > eaves + (dormer == 2 ? 4 : 3); j++) {
                  out.add(new ChunkWork.Block(x, y - j, z, this.roofing()));
               }
            }

            return;
         }

         boolean ridge = d >= this.pileHalf(x + 0.5, z + 0.5) - 0.75;
         if (ridge && !c.solid && this.chimney(i, x, z)) {
            // A chimney stack on the ridge, four high, capped.
            out.add(new ChunkWork.Block(x, y, z, this.roofing()));
            for (int k = 1; k <= 4; k++) {
               out.add(new ChunkWork.Block(x, y + k, z, Material.CHIMNEY));
            }

            out.add(new ChunkWork.Block(x, y + 5, z, Material.CHIMNEY, Material.Shape.SLAB, -1));
         } else if (ridge) {
            // (The ridge capped with the edge's slabs, 0x.36.)
            out.add(new ChunkWork.Block(x, y, z, this.roofing()));
            out.add(new ChunkWork.Block(x, y + 1, z, this.trim(), Material.Shape.SLAB, -1));
         } else {
            // (The lowest row behind the parapet the edge's stairs, 0x.36.)
            out.add(new ChunkWork.Block(x, y, z, !valley && d < 2.5 ? this.trim() : this.roofing(), Material.Shape.STAIRS, this.uphill(i, x, z)));
         }
      }
   }

   /**
    * The attic's open height over an inner block of wing i (PN-6's hidden rooms): the blocks between its floor at the
    * eaves and the roof's underside, as the roof above is built; 0 where there is none (a flat roof, a step, a terrace, the
    * row behind the parapet, a dormer's rows).
    */
   int attic(int i, int x, int z) {
      if (this.flat() || this.cell(x, z) != 2 || this.step(x, z) || this.terrace(x, z) >= 0
         || !this.c.solid && Shapes.segment(x + 0.5, z + 0.5, this.c.wings.get(i).a(), this.c.wings.get(i).b()) < 3.5) {
         return 0;
      }

      double d = this.roofDepth(i, x + 0.5, z + 0.5);
      boolean valley = this.towardValley(i, x + 0.5, z + 0.5);
      if (d < 1.5 && !valley) {
         return 0;
      }

      int rise = (int)Math.floor((d - 1.0) * this.pitch);
      rise = valley ? Math.max(1, rise) : rise;
      if (this.c.solid && rise > PYRAMID_CAP) {
         return PYRAMID_CAP - 1;
      }

      // (Under the roof's step its fill a pitch deep, or down to a block over the eaves.)
      return Math.max(rise - this.pitch, 1) - 1;
   }

   /**
    * The inner part's wall over the outer part's roof (0x.45), from the outer part's eaves to the inner part's: stone (in
    * cold lands half-timber over the stone floors), a window every fourth block along it, a parapet's crenels on top.
    */
   private void stepWall(int i, int x, int z, int from, int eaves, List<ChunkWork.Block> out) {
      double t = this.along(i, x + 0.5, z + 0.5);
      boolean glass = Math.floorMod((int)Math.floor(t), 4) == 1 && !this.busy(x, z);
      for (int y = from + 1; y <= eaves; y++) {
         int up = y - this.c.floor;
         int storey = (up - 1) / STOREY;
         int inStorey = up - storey * STOREY;
         // (A door onto the terrace or a walkway over it, 0x.4.)
         int bd = this.rooms.balconyDoor(x, z, storey);
         if (bd >= 0 && inStorey <= 3) {
            out.add(inStorey == 3 ? new ChunkWork.Block(x, y, z, Material.MARKER_LANDMARK)
               : new ChunkWork.Block(x, y, z, inStorey == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, bd));
            continue;
         }

         Material m = Material.WALL;
         if (this.timbered() && storey >= STONE_FLOORS) {
            m = Math.floorMod((int)Math.floor(t), 4) == 3 || inStorey <= 1 ? Material.HOUSE_POST : Material.PLASTER;
         }

         out.add(new ChunkWork.Block(x, y, z, glass && inStorey >= 2 && inStorey <= 5 ? Material.WINDOW : m));
      }

      if (this.flat()) {
         out.add(new ChunkWork.Block(x, eaves + 1, z, Material.WALL_DARK));
         if (Math.floorMod(x + z, 2) == 0) {
            out.add(new ChunkWork.Block(x, eaves + 2, z, Material.WALL_DARK));
         }
      } else if (Math.floorMod(x + z, 2) == 0 && !this.timbered()) {
         out.add(new ChunkWork.Block(x, eaves + 1, z, Material.WALL_DARK));
      }
   }

   /**
    * The entrance hall's column at {a, b} (see `hall`): its walls round it (the passage's side wall a = 0, up to the eaves),
    * the arch from the passage, doorways from its landings; on every floor the imperial stair (R3): the central flight
    * up half a storey to the half landing at the back, the two side flights back up to the next floor's landing at the
    * front, a border of stone between the flights. Lanes across it: the side flights a 1 to 3 and the three before its
    * far wall, the central between their borders.
    */
   private void hallColumn(int i, int x, int z, int a, int b, int storeys, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int top = c.floor + storeys * STOREY;
      int width = this.hall[2];
      int wTop = width - 1;
      int dTop = HALL_D - 1;
      int mid = wTop / 2;
      int far = width - 4;
      int up = this.wayOf(this.back);
      int down = (up + 2) % 4;
      boolean wall = a == 0 || a == wTop || b == 0 || b == dTop;
      // (The top floor's ceiling as the rest of the wing's: the flat roof's stone at a roof's edge and in hot lands.)
      boolean gutter = !this.towardValley(i, x + 0.5, z + 0.5) && this.roofDepth(i, x + 0.5, z + 0.5) < 1.5;
      Material roofFloor = gutter || this.flat() ? Material.FLAT_ROOF : Material.HOUSE_FLOOR;
      out.add(new ChunkWork.Block(x, c.floor, z, wall ? Material.WALL_DARK : Material.HOUSE_FLOOR));
      if (wall) {
         for (int y = c.floor + 1; y < top; y++) {
            int level = Math.floorDiv(y - c.floor - 1, STOREY);
            int in = y - c.floor - level * STOREY;
            // (The arch from the passage, three wide, four high; from every floor's landing a doorway three wide into the
            // floor beside the hall, and one before it where the outer part has that floor; from the ground floor one at the
            // back toward the court.)
            boolean arch = a == 0 && b >= 1 && b <= 3 && y - c.floor <= 4;
            boolean side = a == wTop && b >= 1 && b <= 3 && in <= 3;
            boolean front = b == 0 && Math.abs(a - mid) <= 1 && in <= 3 && level >= 1 && level < Math.min(storeys, c.outerStoreys);
            boolean back = b == dTop && Math.abs(a - mid) <= 1 && in <= 3 && level == 0;
            if (!arch && !side && !front && !back) {
               out.add(new ChunkWork.Block(x, y, z, y == c.floor + 5 && a == 0 && b >= 1 && b <= 3 ? Material.MARKER_LANDMARK : Material.WALL));
            }
         }

         out.add(new ChunkWork.Block(x, top, z, roofFloor));
         return;
      }

      // The ground floor's runner from the arch to the stair's foot.
      boolean central = a >= 5 && a <= far - 2;
      boolean farSide = a >= far && a <= far + 2;
      boolean sides = a >= 1 && a <= 3 || farSide;
      boolean border = a == 4 || a == far - 1;
      if (b >= 1 && b <= 4 && (b <= 3 || central)) {
         out.add(new ChunkWork.Block(x, c.floor + 1, z, Material.CARPET, Material.Shape.FULL, CastleRooms.RED));
      }

      for (int k = 0; k + 1 < storeys; k++) {
         int y0 = c.floor + k * STOREY;
         // The landing at the front of every floor over the ground (b 1 to 4), and the half landing at the back (b 9 to 12).
         if (k >= 1 && b >= 1 && b <= 4) {
            out.add(new ChunkWork.Block(x, y0, z, Material.HOUSE_FLOOR));
            // (A red runner on every landing up the middle, the flights' own carpet: CR-60; carpet will not lie on a step.)
            if (central) {
               out.add(new ChunkWork.Block(x, y0 + 1, z, Material.CARPET, Material.Shape.FULL, CastleRooms.RED));
            }
         }

         if (b >= 9) {
            if (k == 0) {
               for (int y = y0 + 1; y < y0 + 4; y++) {
                  out.add(new ChunkWork.Block(x, y, z, Material.WALL));
               }
            }

            out.add(new ChunkWork.Block(x, y0 + 4, z, Material.HOUSE_FLOOR));
            if (central && b <= 11) {
               out.add(new ChunkWork.Block(x, y0 + 5, z, Material.CARPET, Material.Shape.FULL, CastleRooms.RED));
            }
         }

         if (b < 5 || b > 8) {
            continue;
         }

         // The flights: the central up from the landing (b 5 to 8), the sides on up from the half landing back toward the front.
         int central0 = y0 + (b - 4);
         int side0 = y0 + 4 + (9 - b);
         if (central) {
            this.flight(x, z, central0, up, out);
            this.under(x, z, k == 0 ? c.floor + 1 : central0 - 1, central0 - 1, out);
         } else if (sides) {
            this.flight(x, z, side0, down, out);
            this.under(x, z, k == 0 ? c.floor + 1 : side0 - 1, side0 - 1, out);
         } else if (border) {
            // (The border between the flights: stone a block over the higher of the two steps beside it, its top a rich
            // block, gold in a capital, chiselled stone elsewhere, the stone balustrade on it: the user's CR-60, P5.)
            int high = Math.max(central0, side0);
            this.under(x, z, k == 0 ? c.floor + 1 : high - 1, high - 1, out);
            out.add(new ChunkWork.Block(x, high, z, c.capital ? Material.GILT : Material.MARKER_LANDMARK));
            out.add(new ChunkWork.Block(x, high + 1, z, Material.PARAPET));
         }
      }

      // A post at every landing where a border meets it, a lantern on it (CR-60): at the front landing's edge and the half
      // landing's.
      if (border && (b == 4 || b == 9)) {
         for (int k = 0; k + 1 < storeys; k++) {
            int y = c.floor + k * STOREY + (b == 9 ? 4 : 0);
            if (k == 0 && b == 4) {
               continue;
            }

            out.add(new ChunkWork.Block(x, y + 1, z, c.capital ? Material.GILT : Material.MARKER_LANDMARK));
            out.add(new ChunkWork.Block(x, y + 2, z, Material.LANTERN));
         }
      }

      // (Arched alcoves either side of the stair's foot, under the side flights: CR-60, P5.)
      if (sides && (b == 5 || b == 6)) {
         int lane = a <= 3 ? a - 1 : a - far;
         for (int y = c.floor + 1; y <= c.floor + 3; y++) {
            boolean corner = y == c.floor + 3 && lane != 1;
            out.add(corner ? new ChunkWork.Block(x, y, z, Material.WALL, Material.Shape.STAIRS_TOP, lane == 0 ? this.wayOf(new int[]{-this.across[0] * this.hall[0], -this.across[1] * this.hall[0]}) : this.wayOf(new int[]{this.across[0] * this.hall[0], this.across[1] * this.hall[0]}))
               : new ChunkWork.Block(x, y, z, Material.AIR));
         }
      }

      // The top floor's landing; lanterns on chains over the half landings.
      if (b >= 1 && b <= 4 && storeys >= 2) {
         out.add(new ChunkWork.Block(x, c.floor + (storeys - 1) * STOREY, z, Material.HOUSE_FLOOR));
      }

      if (a == mid && b == 11) {
         for (int k = 1; k < storeys; k++) {
            out.add(new ChunkWork.Block(x, c.floor + k * STOREY + 3, z, Material.CHAIN));
            out.add(new ChunkWork.Block(x, c.floor + k * STOREY + 2, z, Material.LANTERN_HANGING));
         }
      }

      // Banners in the lord's colour on the back wall either side over the half landings (CR-60).
      if (b == dTop - 1 && Math.abs(a - mid) == 3) {
         for (int k = 0; k + 1 < storeys; k++) {
            out.add(new ChunkWork.Block(x, c.floor + k * STOREY + 7, z, Material.WALL_BANNER, Material.Shape.FULL, this.colour << 2 | this.wayOf(new int[]{-this.back[0], -this.back[1]})));
         }
      }

      // A chandelier over the top floor's landing (CR-60, P5): three lights on chains from the ceiling, the middle lowest.
      if (storeys >= 2 && b == 2 && (a == mid || Math.abs(a - mid) == 3)) {
         int low = a == mid ? top - 4 : top - 3;
         for (int y = low + 1; y < top; y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.CHAIN));
         }

         out.add(new ChunkWork.Block(x, low, z, Material.LANTERN_HANGING));
      }

      out.add(new ChunkWork.Block(x, top, z, roofFloor));
   }

   /**
    * A solid castle's grand stair (a town's): behind the front door, open in the front wing's ground floor, a flight three
    * wide straight up to the first floor (b 2 to 9 in, its middle across a = 3), on stone, a stone border either side
    * (a = 1 and 5), the first floor open over it with a parapet at its foot's end, a red runner from the door.
    */
   private void solidHallColumn(int i, int x, int z, int a, int b, int storeys, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int mid = this.hall[2] / 2;
      int up = this.wayOf(this.back);
      boolean gutter = !this.towardValley(i, x + 0.5, z + 0.5) && this.roofDepth(i, x + 0.5, z + 0.5) < 1.5;
      Material roofFloor = gutter || this.flat() ? Material.FLAT_ROOF : Material.HOUSE_FLOOR;
      boolean lane = Math.abs(a - mid) <= 1 && b >= 2 && b <= 9;
      boolean border = Math.abs(a - mid) == 2 && b >= 2 && b <= 9;
      out.add(new ChunkWork.Block(x, c.floor, z, Material.HOUSE_FLOOR));
      if (Math.abs(a - mid) <= 1 && b <= 1) {
         out.add(new ChunkWork.Block(x, c.floor + 1, z, Material.CARPET, Material.Shape.FULL, CastleRooms.RED));
      }

      int step = b - 1;
      if (lane) {
         this.under(x, z, c.floor + 1, c.floor + step - 1, out);
         this.flight(x, z, c.floor + step, up, out);
      } else if (border) {
         this.under(x, z, c.floor + 1, c.floor + step, out);
         out.add(new ChunkWork.Block(x, c.floor + step + 1, z, Material.PARAPET));
      }

      for (int k = 1; k <= storeys; k++) {
         int y = c.floor + k * STOREY;
         if (k == storeys) {
            out.add(new ChunkWork.Block(x, y, z, roofFloor));
         } else if (k != 1 || !lane) {
            out.add(new ChunkWork.Block(x, y, z, Material.HOUSE_FLOOR));
            if (k == 1 && Math.abs(a - mid) <= 1 && b == 1) {
               out.add(new ChunkWork.Block(x, y + 1, z, Material.PARAPET));
            }
         }
      }

      if (a == mid && b == 6 && storeys >= 2) {
         out.add(new ChunkWork.Block(x, c.floor + 2 * STOREY - 1, z, Material.CHAIN));
         out.add(new ChunkWork.Block(x, c.floor + 2 * STOREY - 2, z, Material.LANTERN_HANGING));
      }
   }

   /** The stone under a flight's step or border, from y0 up to y1. */
   private void under(int x, int z, int y0, int y1, List<ChunkWork.Block> out) {
      for (int y = y0; y <= y1; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.WALL));
      }
   }

   /** A step of the grand stair: wooden, facing the way it climbs. */
   private void flight(int x, int z, int y, int facing, List<ChunkWork.Block> out) {
      out.add(new ChunkWork.Block(x, y, z, Material.STAIR_WOOD, Material.Shape.STAIRS, facing));
   }

   /** The axis way (0 north to 3 west) of a unit axis vector. */
   private int wayOf(int[] v) {
      return v[0] > 0 ? 1 : v[0] < 0 ? 3 : v[1] > 0 ? 2 : 0;
   }

   /** Whether a block is a side wall of the passage (beside it, along its length). */
   private boolean besidePassage(int x, int z) {
      int[] p = this.passage;
      if (p == null || in(p, x, z)) {
         return false;
      }

      return this.back[0] == 0 ? (x == p[0] - 1 || x == p[2] + 1) && z >= p[1] && z <= p[3] : (z == p[1] - 1 || z == p[3] + 1) && x >= p[0] && x <= p[2];
   }

   // ---- The towers (C2) ----

   /** The way (0 north to 3 west) of a one-block step. */
   private static int way(int dx, int dz) {
      return dx > 0 ? 1 : dx < 0 ? 3 : dz > 0 ? 2 : 0;
   }

   /** Whether a block is a tower's wall (in it, a side block outside it). */
   /** Whether a block is a tower's ring (its wall), for the dungeon under the keep. */
   static boolean isRing(PolygonCastle.Tower t, int x, int z) {
      return ring(t, x, z);
   }

   /** The way the spiral's step on its block k faces (toward the next), for the dungeon's turn down the keep. */
   static int spiralFacing(int k) {
      int next = (k + 1) % SPIRAL.length;
      return way(SPIRAL[next][0] - SPIRAL[k][0], SPIRAL[next][1] - SPIRAL[k][1]);
   }

   static boolean ring(PolygonCastle.Tower t, int x, int z) {
      if (!t.contains(x + 0.5, z + 0.5)) {
         return false;
      }

      for (int[] d : WAYS) {
         if (!t.contains(x + d[0] + 0.5, z + d[1] + 0.5)) {
            return true;
         }
      }

      return false;
   }

   /**
    * A tower's top kind: 0 a cone (a round tower), 1 a pyramid (a square one), 2 a flat crenellated platform (hot lands;
    * a capital's towers carry spires there too).
    */
   private int topKind(PolygonCastle.Tower t) {
      return this.c.topKind(t);
   }

   /** A tower's roof's height over its shaft (its peak is the tower's top): PolygonCastle's, which sets the heights by it. */
   private int roofHeight(PolygonCastle.Tower t) {
      return this.c.roofHeight(t);
   }

   /**
    * Whether a tower flies a flag from its peak: the keep and the corner towers of every castle (the user's PN-1, "some of
    * the castle flags are missing": they were a capital's only).
    */
   private boolean flag(PolygonCastle.Tower t) {
      // (Every tower but the rod's since the user's 28th list, 0z.11: "some of the castle towers still doesnt get a flag".)
      return t != this.rod;
   }

   /**
    * The tower that carries the castle's lightning rod (the user's PN-4, 2026-10-27, "one of the towers on a castle could
    * have a lighning rod on top of an iron bar that is on top of fence, this rod should be pretty long too"): the tallest
    * but the keep and the corner towers (the first of equals), or null.
    */
   private PolygonCastle.Tower rodTower() {
      PolygonCastle.Tower best = null;
      for (PolygonCastle.Tower t : this.c.towers) {
         if (t.role() != PolygonCastle.KEEP && t.role() != PolygonCastle.CORNER && (best == null || t.top() > best.top())) {
            best = t;
         }
      }

      return best;
   }

   /** The rod on its tower's middle column over `top`: two fence posts, an iron bar, four lightning rods end to end. */
   private void lightningRod(int x, int z, int top, List<ChunkWork.Block> out) {
      for (int k = 1; k <= 2; k++) {
         out.add(new ChunkWork.Block(x, top + k, z, Material.ROOF_FINIAL));
      }

      // (The iron bar: a portcullis's bars.)
      out.add(new ChunkWork.Block(x, top + 3, z, Material.PORTCULLIS));
      for (int k = 4; k <= 7; k++) {
         out.add(new ChunkWork.Block(x, top + k, z, Material.LIGHTNING_ROD));
      }
   }

   /**
    * A tower's flag's length (out from its pole) and height, by the tower's width (PN-1, "much bigger that they are right
    * now"): four to nine long, never past the tower's radius (its blocks are drawn with the tower's columns), and three
    * high or more, about three fifths of its length.
    */
   private static int[] flagSize(PolygonCastle.Tower t) {
      // (The keep's bigger, the user's word of 2026-10-28: "make the flags on castles keeps bigger": half its radius and
      // four, up to 16 long.)
      if (t.role() == PolygonCastle.KEEP) {
         int length = Math.max(7, Math.min(16, (int)Math.round(4.0 + t.r() / 2.0)));
         return new int[]{length, Math.max(4, (int)Math.round(length * 0.6))};
      }

      int length = Math.max(3, Math.min(Math.min(9, (int)Math.floor(t.r())), (int)Math.round(3.0 + t.r() / 4.0)));
      return new int[]{length, Math.max(3, (int)Math.round(length * 0.6))};
   }

   /**
    * Whether a tower's inside block is in its well (the user's pick CR-61, "the stair along the tower's wall, the middle open
    * (a well) to look up"): off the stair's two lanes (0z.2), so the landing round the well is the stair's width, two,
    * everywhere, whole where the floor opens over the steps.
    */
   boolean inWell(PolygonCastle.Tower t, int x, int z) {
      return this.wallPath(t).length > 0 && !ring(t, x, z) && this.towerStair(t).lane(x, z) < 0;
   }

   /** The level of a tower's top floor (its platform, or the floor under its roof). */
   int shaftTop(PolygonCastle.Tower t) {
      return Math.max(this.c.floor + STOREY, t.top() - this.roofHeight(t));
   }

   /** The spiral's eight blocks round the newel, in the order it climbs (each beside the last). */
   private static final int[][] SPIRAL = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

   /** A tower's middle block (its newel). */
   static int[] middle(PolygonCastle.Tower t) {
      return new int[]{(int)Math.floor(t.x()), (int)Math.floor(t.z())};
   }

   /** Each tower's stair round its wall, worked out once (the chunks read it from the worldgen threads). */
   private final Map<PolygonCastle.Tower, int[][]> wallPaths = new java.util.concurrent.ConcurrentHashMap<>();
   private final Map<PolygonCastle.Tower, TowerStair> towerStairs = new java.util.concurrent.ConcurrentHashMap<>();

   /** A tower's inside blocks (in it, neither its ring nor another tower's), west to east, north to south. */
   private java.util.Set<Long> inside(PolygonCastle.Tower t) {
      java.util.Set<Long> got = new java.util.LinkedHashSet<>();
      for (int x = (int)Math.floor(t.x() - t.r()) - 1; x <= (int)Math.ceil(t.x() + t.r()) + 1; x++) {
         for (int z = (int)Math.floor(t.z() - t.r()) - 1; z <= (int)Math.ceil(t.z() + t.r()) + 1; z++) {
            if (t.contains(x + 0.5, z + 0.5) && !ring(t, x, z) && !this.otherRing(t, x, z)) {
               got.add(((long)x << 32) ^ (z & 0xffffffffL));
            }
         }
      }

      return got;
   }

   /**
    * A tower's stair (the user's 28th list, 0z.2-0z.4: two wide, a flight a floor, railed; `TowerStair`), its outer lane
    * along the wall (`wallPath`), up to its top floor (a lookout's deck).
    */
   TowerStair towerStair(PolygonCastle.Tower t) {
      return this.towerStairs.computeIfAbsent(t, key -> {
         int last = Math.min(this.shaftTop(t), this.deck(t));
         // (The desert keep's (0z.18, the user's pick "Stair room in the dome"): round the wall to its top storey only, then
         // a round flight inside the dome's drum up onto the deck, under the dome; the dome the stair's head room.)
         int lower = this.c.floor + STOREY * ((last - 4 - this.c.floor) / STOREY);
         if (this.domed(t) && lower > this.c.floor && this.domePath(t).length >= 4) {
            TowerStair s = new TowerStair(this.wallPath(t), this.inside(t), t.round(), t.x(), t.z(), this.c.floor, lower, false);
            int[] m = middle(t);
            TowerStair up = new TowerStair(this.domePath(t), this.domeInside(t), true, m[0] + 0.5, m[1] + 0.5, lower, last, false);
            if (!up.tops.isEmpty()) {
               s.add(up);
               return s;
            }
         }

         return new TowerStair(this.wallPath(t), this.inside(t), t.round(), t.x(), t.z(), this.c.floor, last, t.role() != PolygonCastle.KEEP);
      });
   }

   /** The blocks inside the desert keep's dome drum (`dome`: within its radius less the drum wall's 1.2). */
   private java.util.Set<Long> domeInside(PolygonCastle.Tower t) {
      java.util.Set<Long> got = new java.util.LinkedHashSet<>();
      double r = domeRadius(t) - 1.2;
      int[] m = middle(t);
      java.util.Set<Long> in = this.inside(t);
      for (int x = m[0] - (int)Math.ceil(r); x <= m[0] + (int)Math.ceil(r); x++) {
         for (int z = m[1] - (int)Math.ceil(r); z <= m[1] + (int)Math.ceil(r); z++) {
            if (Fast.hypot(x - m[0], z - m[1]) <= r && in.contains(TowerStair.key(x, z))) {
               got.add(TowerStair.key(x, z));
            }
         }
      }

      return got;
   }

   /** The dome stair's outer lane: the blocks inside the drum along its wall, in turn round it (as `wallPath`'s). */
   private int[][] domePath(PolygonCastle.Tower t) {
      return this.domePaths.computeIfAbsent(t, key -> {
         java.util.Set<Long> inner = this.domeInside(t);
         List<int[]> by = new ArrayList<>();
         for (long b : inner) {
            int x = (int)(b >> 32);
            int z = (int)b;
            boolean edge = false;
            for (int[] d : WAYS) {
               edge |= !inner.contains(TowerStair.key(x + d[0], z + d[1]));
            }

            if (edge) {
               by.add(new int[]{x, z});
            }
         }

         int[] m = middle(t);
         return ringPath(t, inner, by, m[0] + 0.5, m[1] + 0.5);
      });
   }

   private final Map<PolygonCastle.Tower, int[][]> domePaths = new java.util.concurrent.ConcurrentHashMap<>();

   /**
    * The outer lane of a tower's stair round its wall (the 26th list's 0x.10, "spiral staircase should be around the tower
    * wall border instead of in the middle", and 0x.2): the blocks just inside its ring, in turn round it, each beside the
    * last (joined through the inside where two were not, a corner block the nearer the wall), each once (where the way came
    * back to a block, the loop between cut off, the shorter way round: a small tower's spur), in the order it climbs.
    */
   int[][] wallPath(PolygonCastle.Tower t) {
      return this.wallPaths.computeIfAbsent(t, key -> {
         List<int[]> by = new ArrayList<>();
         java.util.Set<Long> inner = this.inside(t);
         for (long b : inner) {
            int x = (int)(b >> 32);
            int z = (int)b;
            boolean byWall = false;
            for (int[] d : WAYS) {
               byWall |= ring(t, x + d[0], z + d[1]) || this.otherRing(t, x + d[0], z + d[1]);
            }

            if (byWall) {
               by.add(new int[]{x, z});
            }
         }

         return ringPath(t, inner, by, t.x(), t.z());
      });
   }

   /**
    * A ring of blocks (`by`, round the middle cx, cz) in turn round it, each beside the last (joined through `inner` where
    * two were not), each once (where the way came back to a block, the loop between cut off, the shorter way round).
    */
   private static int[][] ringPath(PolygonCastle.Tower t, java.util.Set<Long> inner, List<int[]> by, double cx, double cz) {
      {
         by.sort(java.util.Comparator.comparingDouble(p -> Math.atan2(p[1] + 0.5 - cz, p[0] + 0.5 - cx)));
         List<int[]> path = new ArrayList<>();
         for (int i = 0; i < by.size(); i++) {
            path.add(by.get(i));
            path.addAll(between(t, inner, by.get(i), by.get((i + 1) % by.size())));
         }

         for (boolean again = true; again; ) {
            again = false;
            Map<Long, Integer> at = new HashMap<>();
            for (int i = 0; i < path.size() && !again; i++) {
               Integer was = at.put(((long)path.get(i)[0] << 32) ^ (path.get(i)[1] & 0xffffffffL), i);
               if (was != null) {
                  // (Block `was` met again at i: the loop between, or the rest of the way round, whichever is shorter.)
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
   }

   /**
    * Whether a block of a tower is another's (two towers overlapping, as an oblong's corner and inner towers can: the
    * first in the list builds the shared columns, its ring wall through the other): a tower's stair goes round it (P11:
    * the stair walled off half way, its upper floors not reached).
    */
   private boolean otherRing(PolygonCastle.Tower t, int x, int z) {
      PolygonCastle.Tower o = this.c.towerAt(x + 0.5, z + 0.5);
      return o != null && o != t;
   }

   /** The blocks joining p to q through a tower's inside, the shortest way (none where they are side by side). */
   private static List<int[]> between(PolygonCastle.Tower t, java.util.Set<Long> inner, int[] p, int[] q) {
      List<int[]> got = new ArrayList<>();
      if (Math.abs(p[0] - q[0]) + Math.abs(p[1] - q[1]) <= 1) {
         return got;
      }

      // (A breadth-first walk through the inside, the blocks nearer the wall tried first.)
      Map<Long, int[]> from = new HashMap<>();
      ArrayDeque<int[]> queue = new ArrayDeque<>();
      queue.add(p);
      from.put(((long)p[0] << 32) ^ (p[1] & 0xffffffffL), p);
      while (!queue.isEmpty()) {
         int[] a = queue.poll();
         if (a[0] == q[0] && a[1] == q[1]) {
            for (int[] b = from.get(((long)a[0] << 32) ^ (a[1] & 0xffffffffL)); b != p; b = from.get(((long)b[0] << 32) ^ (b[1] & 0xffffffffL))) {
               got.add(0, b);
            }

            return got;
         }

         List<int[]> next = new ArrayList<>();
         for (int[] d : WAYS) {
            int[] b = {a[0] + d[0], a[1] + d[1]};
            long k = ((long)b[0] << 32) ^ (b[1] & 0xffffffffL);
            if (inner.contains(k) && !from.containsKey(k)) {
               next.add(b);
            }
         }

         next.sort(java.util.Comparator.comparingDouble(b -> -Fast.hypot(b[0] + 0.5 - t.x(), b[1] + 0.5 - t.z())));
         for (int[] b : next) {
            from.put(((long)b[0] << 32) ^ (b[1] & 0xffffffffL), a);
            queue.add(b);
         }
      }

      return got;
   }

   /** Which of the spiral's eight blocks a block is (0 to 7), -1 the newel, -2 neither (the dungeon's turn down the keep). */
   static int spiral(PolygonCastle.Tower t, int x, int z) {
      int[] m = middle(t);
      if (x == m[0] && z == m[1]) {
         return -1;
      }

      for (int k = 0; k < SPIRAL.length; k++) {
         if (x == m[0] + SPIRAL[k][0] && z == m[1] + SPIRAL[k][1]) {
            return k;
         }
      }

      return -2;
   }

   private final Map<PolygonCastle.Tower, List<int[]>> towerDoors = new HashMap<>();
   /** The rooms while they are laid (before `rooms` is set): the towers' doorways keep out of their sealed wedges (R2). */
   CastleRooms laying;

   /** The towers' doorways worked out again (the rooms' boxes laid: none into a wedge, R2). */
   void forgetDoorways() {
      this.towerDoors.clear();
   }

   /**
    * A tower's doorways, {x, z, the floor's level, height (2 or a door 0)}: on every floor it shares with a wing beside it,
    * the ring block nearest that wing's middle with the wing's inside straight out and the tower's straight in; from the
    * court on its ground floor (a door) where it stands in the court.
    */
   List<int[]> doorways(PolygonCastle.Tower t) {
      return this.towerDoors.computeIfAbsent(t, key -> {
         List<int[]> got = new ArrayList<>();

         // Every ring block with a wing's inside (or the court) straight out and the tower's inside straight in, by
         // its wing (-1 the court), the nearest that wing's middle first.
         Map<Integer, List<double[]>> byWing = new HashMap<>();
         for (int x = (int)Math.floor(t.x() - t.r()) - 1; x <= (int)Math.ceil(t.x() + t.r()) + 1; x++) {
            for (int z = (int)Math.floor(t.z() - t.r()) - 1; z <= (int)Math.ceil(t.z() + t.r()) + 1; z++) {
               if (!ring(t, x, z) || this.c.towerAt(x + 0.5, z + 0.5) != t) {
                  continue;
               }

               for (int w = 0; w < 4; w++) {
                  int ox = x + WAYS[w][0];
                  int oz = z + WAYS[w][1];
                  int ix = x - WAYS[w][0];
                  int iz = z - WAYS[w][1];
                  if (!t.contains(ix + 0.5, iz + 0.5) || ring(t, ix, iz) || this.c.towerAt(ox + 0.5, oz + 0.5) != null) {
                     continue;
                  }

                  // (Into a wing's inside: the key is the wing; from the court: -1.)
                  int wing = this.wing(ox, oz);
                  // (From the yard outside, steps down to it before the door: -3, the 28th list's 0z.1, the user's pick
                  // "door from outside"; besides any other way the block has.)
                  if (wing < 0 && this.yardWay(x, z, w)) {
                     double dy = Fast.hypot(ox + 0.5 - (this.c.cx + this.back[0] * -100.0), oz + 0.5 - (this.c.cz + this.back[1] * -100.0));
                     byWing.computeIfAbsent(-3, q -> new ArrayList<>()).add(new double[]{dy, x, z, w, ix, iz});
                  }

                  int k;
                  if (wing >= 0 && this.cell(ox, oz) == 2) {
                     k = wing;
                  } else if (wing < 0 && this.c.inCourt(ox + 0.5, oz + 0.5)) {
                     k = -1;
                  } else if (wing < 0 && this.walkway(ox, oz) >= 0) {
                     // (Onto a walkway round the outside walls: -2.)
                     k = -2;
                  } else {
                     continue;
                  }

                  double d = Fast.hypot(ox + 0.5 - (k >= 0 ? PolygonCastle.mid(this.c.wings.get(k).a(), this.c.wings.get(k).ib())[0] : this.c.cx + this.back[0] * -100.0),
                     oz + 0.5 - (k >= 0 ? PolygonCastle.mid(this.c.wings.get(k).a(), this.c.wings.get(k).ib())[1] : this.c.cz + this.back[1] * -100.0));
                  byWing.computeIfAbsent(k, q -> new ArrayList<>()).add(new double[]{d, x, z, w, ix, iz});
               }
            }
         }

         // On each floor the nearest whose inside the wall stair leaves clear there (nothing of it from three under the floor
         // to two over it, 0x.10, 0z.2) and walked to from its top step; the court's door on the ground floor, and a doorway
         // onto each floor's gallery (0x.4).
         for (Map.Entry<Integer, List<double[]>> e : byWing.entrySet()) {
            List<double[]> ring = e.getValue();
            ring.sort(java.util.Comparator.comparingDouble(q -> q[0]));
            int k = e.getKey();
            int storeys = k < 0 ? 1 : this.storeys(k, (int)ring.get(0)[1] + WAYS[(int)ring.get(0)[3]][0], (int)ring.get(0)[2] + WAYS[(int)ring.get(0)[3]][1]);
            for (double[] q : ring) {
               int ox = (int)q[1] + WAYS[(int)q[3]][0];
               int oz = (int)q[2] + WAYS[(int)q[3]][1];
               int g = k == -1 ? this.gallery(ox, oz) : k == -2 ? this.walkway(ox, oz) : -1;
               storeys = Math.max(storeys, g < 0 ? 0 : k == -1 ? this.storeys(g) : this.walkwayFloors(g));
               storeys = Math.max(storeys, k >= 0 && this.terrace(ox, oz) >= 0 ? this.storeys(k) : 0);
            }

            for (int f = 0; f < storeys && this.c.floor + f * STOREY < this.shaftTop(t); f++) {
               int y = this.c.floor + f * STOREY;
               // (Over the court's ground floor, one onto each wing's gallery that meets the tower there.)
               java.util.Set<Integer> done = new java.util.HashSet<>();
               // (A second pass when the first put none in: onto the stair's landing at the floor, where the flight stacked
               // over the last one starts beside the only blocks meeting this wing or walkway, Q14.)
               int had = got.size();
               for (int pass = 0; pass < 2 && (pass == 0 || got.size() == had || k < 0); pass++) {
                  for (double[] q : ring) {
                     int ox = (int)q[1] + WAYS[(int)q[3]][0];
                     int oz = (int)q[2] + WAYS[(int)q[3]][1];
                     // (A walkway has no door from the yard on the ground floor.)
                     boolean ledge = k < 0 && f >= 1;
                     // (Into a wing's outer part over its eaves: onto its terrace or a walkway over it.)
                     boolean over = k >= 0 && f >= this.storeys(k, ox, oz);
                     // (None into the throne hall: a flanking tower behind its dais, S4d; none into a major room's sealed wedge, R2.)
                     if (k >= 0 && f < 2 && this.inThrone(k, ox, oz) || k >= 0 && this.laying != null && this.laying.sealed(k, f, ox, oz)
                        || this.besideShut((int)q[1], (int)q[2], f)) {
                        continue;
                     }

                     TowerStair ts = this.towerStair(t);
                     boolean clear = !ts.near((int)q[4], (int)q[5], y - 3, y + 2) || pass == 1 && ts.landing((int)q[4], (int)q[5], y);
                     if (!clear || !ts.reached((int)q[4], (int)q[5], y) || k == -2 && f == 0 || over && !this.terraceWalk(ox, oz, f)
                        || ledge && !(k == -1 ? this.galleryWalk(ox, oz, f) : this.walkwayWalk(ox, oz, f))
                        || !done.add(!ledge ? -1 : k == -1 ? this.gallery(ox, oz) : this.walkway(ox, oz))) {
                        continue;
                     }

                     got.add(new int[]{(int)q[1], (int)q[2], y, k < 0 && f == 0 ? 0 : 2, (int)q[3]});
                     if (k >= 0 || f == 0) {
                        break;
                     }
                  }
               }
            }
         }

         // (No balcony doors: the user withdrew the towers' balconies, LIST-31 1c.11, "i dont like this balcony looking
         // platform on these towers, remove those as well".)
         return got;
      });
   }

   /**
    * Whether a tower's ring block at (x, z) can have a door from the yard outside, way w: the steps down to the yard before
    * it (a landing level with the floor, then a step a block down to the yard) on the yard: off the building, the court,
    * the towers, the front stair and the passage (0z.1).
    */
   private boolean yardWay(int x, int z, int w) {
      int rise = this.c.floor - this.c.base;
      if (rise < 1) {
         return false;
      }

      for (int j = 1; j <= rise + 1; j++) {
         int sx = x + WAYS[w][0] * j;
         int sz = z + WAYS[w][1] * j;
         if (this.wing(sx, sz) >= 0 || this.c.inCourt(sx + 0.5, sz + 0.5) || this.c.towerAt(sx + 0.5, sz + 0.5) != null || in(this.stair, sx, sz)
            || in(this.passage, sx, sz)) {
            return false;
         }
      }

      return true;
   }

   /** The towers' yard doors' steps by column: {the top block's y, 0 a landing / 1 a step, the way up to the door}. */
   private Map<Long, int[]> yardSteps;

   /** The yard steps, worked out once all the doorways are (the end of the constructor). */
   private Map<Long, int[]> yardSteps() {
      Map<Long, int[]> got = new HashMap<>();
      int rise = this.c.floor - this.c.base;
      for (PolygonCastle.Tower t : this.c.towers) {
         for (int[] d : this.doorways(t)) {
            int w = d[4];
            int ox = d[0] + WAYS[w][0];
            int oz = d[1] + WAYS[w][1];
            if (d[3] != 0 || d[2] != this.c.floor || this.wing(ox, oz) >= 0 || this.c.inCourt(ox + 0.5, oz + 0.5)) {
               continue;
            }

            for (int j = 1; j <= rise; j++) {
               long key = ((long)(d[0] + WAYS[w][0] * j) << 32) ^ ((d[1] + WAYS[w][1] * j) & 0xffffffffL);
               got.put(key, new int[]{this.c.floor - (j - 1), j == 1 ? 0 : 1, (w + 2) % 4});
            }
         }
      }

      return got;
   }

   /**
    * The foot of each tower's yard steps {x, z, the way out from its door}: its lowest step, a block over the yard (the
    * 1b.14 dirt paths run on from it, laid in the templates).
    */
   List<int[]> yardFeet() {
      List<int[]> got = new ArrayList<>();
      for (Map.Entry<Long, int[]> e : this.yardSteps.entrySet()) {
         int[] s = e.getValue();
         if (s[0] == this.c.base + 1) {
            long key = e.getKey();
            got.add(new int[]{(int)(key >> 32), (int)key, (s[2] + 2) % 4});
         }
      }

      got.sort(java.util.Comparator.<int[]>comparingInt(f -> f[0]).thenComparingInt(f -> f[1]));
      return got;
   }

   /** A yard step's blocks in a column: filled under it, clear over it. */
   private void yardStepColumn(int x, int z, List<ChunkWork.Block> out) {
      int[] s = this.yardSteps.get(((long)x << 32) ^ (z & 0xffffffffL));
      if (s == null) {
         return;
      }

      for (int y = this.c.base + 1; y < s[0]; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
      }

      out.add(s[1] == 0 ? new ChunkWork.Block(x, s[0], z, Material.STEP) : new ChunkWork.Block(x, s[0], z, Material.STAIR, Material.Shape.STAIRS, s[2]));
      for (int y = s[0] + 1; y <= s[0] + 3; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.AIR));
      }
   }

   /**
    * The stair-head rooms over the flat-topped towers (the user's 28th list, 0z.18, "there should be a small room on the
    * roof with a door", pick Q15 "stone stair-head room"): on a hot land's flat-topped tower the stair came up through a
    * railed hole in the platform. Over it now a small room of the tower's stone: its blocks the stair's within three under
    * the top floor (the hole and the top step), walls on every block round them (the tower's ring raised there), four
    * high, a door beside the top step onto the platform, a lantern hanging inside, a flat roof with merlons. Not on the
    * domed keep (its walk round the dome is too narrow). Worked out once, read from the worldgen threads: by block
    * {kind (0 inside, 1 wall, 2 door, 3 inside under the lantern), the top floor's level, the door's way out}.
    */
   private Map<Long, int[]> stairHeads;

   private Map<Long, int[]> stairHeads() {
      Map<Long, int[]> got = new HashMap<>();
      for (PolygonCastle.Tower t : this.c.towers) {
         if (this.topKind(t) != 2 || this.domed(t)) {
            continue;
         }

         TowerStair stair = this.towerStair(t);
         int top = this.shaftTop(t);
         java.util.Set<Long> inside = this.inside(t);
         int x0 = (int)Math.floor(t.x() - t.r()) - 1;
         int x1 = (int)Math.ceil(t.x() + t.r()) + 1;
         int z0 = (int)Math.floor(t.z() - t.r()) - 1;
         int z1 = (int)Math.ceil(t.z() + t.r()) + 1;
         java.util.Set<Long> room = new java.util.LinkedHashSet<>();
         List<int[]> arrive = new ArrayList<>();
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               if (inside.contains(TowerStair.key(x, z)) && stair.near(x, z, top - 3, top)) {
                  room.add(TowerStair.key(x, z));
                  int[] tr = stair.treads(x, z).get(top);
                  if (tr != null && tr[0] != TowerStair.UNDER) {
                     arrive.add(new int[]{x, z});
                  }
               }
            }
         }

         // (The walls: every block round the room, inside or the tower's ring.)
         java.util.Set<Long> walls = new java.util.LinkedHashSet<>();
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               long q = TowerStair.key(x, z);
               boolean by = false;
               for (int dx = -1; dx <= 1 && !by; dx++) {
                  for (int dz = -1; dz <= 1 && !by; dz++) {
                     by = room.contains(TowerStair.key(x + dx, z + dz));
                  }
               }

               if (by && !room.contains(q) && (inside.contains(q) || ring(t, x, z))) {
                  walls.add(q);
               }
            }
         }

         // (The door: on an inside wall block beside the top step, the platform's floor clear past it.)
         int[] door = null;
         for (int[] a : arrive) {
            for (int w = 0; w < 4 && door == null; w++) {
               int dx = a[0] + WAYS[w][0];
               int dz = a[1] + WAYS[w][1];
               int ox = dx + WAYS[w][0];
               int oz = dz + WAYS[w][1];
               long o = TowerStair.key(ox, oz);
               if (walls.contains(TowerStair.key(dx, dz)) && inside.contains(TowerStair.key(dx, dz)) && inside.contains(o) && !room.contains(o) && !walls.contains(o)
                  && stair.rails(ox, oz).isEmpty()) {
                  door = new int[]{dx, dz, w};
               }
            }
         }

         if (room.isEmpty() || door == null) {
            continue;
         }

         for (long q : walls) {
            got.put(q, new int[]{1, top, -1});
         }

         for (long q : room) {
            got.put(q, new int[]{0, top, -1});
         }

         got.put(TowerStair.key(door[0], door[1]), new int[]{2, top, door[2]});
         got.put(TowerStair.key(arrive.get(0)[0], arrive.get(0)[1]), new int[]{3, top, -1});
      }

      return got;
   }

   /** A stair-head room's blocks in a column: its walls or door, clear inside, the lantern, the roof and its merlons. */
   private void stairHeadColumn(int x, int z, List<ChunkWork.Block> out) {
      int[] h = this.stairHeads.get(TowerStair.key(x, z));
      if (h == null) {
         return;
      }

      int top = h[1];
      for (int y = top + 1; y <= top + 4; y++) {
         if (h[0] == 2 && y <= top + 2) {
            out.add(new ChunkWork.Block(x, y, z, y == top + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, h[2]));
         } else if (h[0] == 1 || h[0] == 2) {
            out.add(new ChunkWork.Block(x, y, z, this.stone(x, y, z, this.courtSide(x, z) < 0)));
         } else {
            out.add(new ChunkWork.Block(x, y, z, h[0] == 3 && y == top + 4 ? Material.LANTERN_HANGING : Material.AIR));
         }
      }

      out.add(new ChunkWork.Block(x, top + 5, z, Material.FLAT_ROOF));
      boolean edge = false;
      for (int[] d : WAYS) {
         int[] o = this.stairHeads.get(TowerStair.key(x + d[0], z + d[1]));
         edge |= o == null || o[1] != top;
      }

      if (edge && Math.floorMod(x + z, 2) == 0) {
         out.add(new ChunkWork.Block(x, top + 6, z, Material.WALL_DARK));
      }
   }

   /**
    * Whether a ring block touches a shut end room's inside on floor f (PN-6): a doorway cut there, at the corner of two
    * rooms, would open the hidden room as well as the one it leads into (P11).
    */
   private boolean besideShut(int x, int z, int f) {
      if (this.laying == null) {
         return false;
      }

      for (int[] d : WAYS) {
         int nx = x + d[0];
         int nz = z + d[1];
         int i = this.wing(nx, nz);
         if (i >= 0 && this.cell(nx, nz) == 2 && this.c.towerAt(nx + 0.5, nz + 0.5) == null
            && this.laying.shut(i, f, (int)this.laying.place(i, nx + 0.5, nz + 0.5)[2]) > 0) {
            return true;
         }
      }

      return false;
   }

   private Material towerRoofing() {
      return this.roofing();
   }

   /** A lookout tower's deck (R2): four under its roof, a parapet round it, the roof on posts over the open platform; others' their top. */
   private int deck(PolygonCastle.Tower t) {
      return t.lookout() ? this.shaftTop(t) - 4 : this.shaftTop(t);
   }

   /**
    * Whether a square tower's ring block is a quoin (the user's pick CR-71, "stone-brick (or polished) quoins up every
    * corner of stone walls", 0x.37): its corner column whole, and the block beside it on one face or the other by turns,
    * a row each, toothed as quoins are; of the darker stone (a hot land's stone bricks on its sandstone).
    */
   private static boolean quoin(PolygonCastle.Tower t, int x, int y, int z) {
      if (t.round()) {
         return false;
      }

      double dx = Math.abs(x + 0.5 - t.x());
      double dz = Math.abs(z + 0.5 - t.z());
      boolean edgeX = dx > t.r() - 1.0;
      boolean edgeZ = dz > t.r() - 1.0;
      if (edgeX && edgeZ) {
         return true;
      }

      // (The block beside the corner: on the x face's row one row, on the z face's the next.)
      return edgeX && dz > t.r() - 2.0 && Math.floorMod(y, 2) == 0 || edgeZ && dx > t.r() - 2.0 && Math.floorMod(y, 2) == 1;
   }

   /** Whether a lookout's ring block carries a post of its roof: at its four sides, and its four corners on a wide one. */
   private static boolean post(PolygonCastle.Tower t, int x, int z) {
      double dx = Math.abs(x + 0.5 - t.x());
      double dz = Math.abs(z + 0.5 - t.z());
      return dx < 0.75 || dz < 0.75 || t.r() >= 4.0 && Math.abs(dx - dz) < 0.75;
   }

   /**
    * Whether a tower's ring is half-timbered at y (the user's pick of LIST-31 1c.10, option 1 of
    * docs/previews/tower-floor-options.png, "this is wat i want": "the castle towers should be split by floor and should get
    * timber frames and beams just like mansions"): in a timbered castle, over its two stone floors, under a lookout's deck,
    * a belfry or the shaft's top; not on a turret too slim for it, nor the keep (stone all the way up, as the city's and
    * capital's).
    */
   private boolean halfTimbered(PolygonCastle.Tower t, int y) {
      if (!this.timbered() || t.r() < 3.0 || t.role() == PolygonCastle.KEEP) {
         return false;
      }

      int top = this.shaftTop(t);
      boolean belfry = this.topKind(t) != 2 && !t.lookout() && t.r() >= 4.0;
      int to = t.lookout() ? this.deck(t) : belfry ? top - 4 : top;
      return y >= this.c.floor + STONE_FLOORS * STOREY && y < to;
   }

   /** Whether a tower's ring block is one of its half-timber's posts: every third block round, and a square one's corners. */
   private static boolean timberPost(PolygonCastle.Tower t, int x, int z) {
      double dx = x + 0.5 - t.x();
      double dz = z + 0.5 - t.z();
      if (!t.round()) {
         boolean ex = Math.abs(dx) > t.r() - 1.0;
         boolean ez = Math.abs(dz) > t.r() - 1.0;
         return ex && ez || Math.floorMod(ex ? z : x, 3) == 0;
      }

      return Math.floorMod((int)Math.floor((Math.atan2(dz, dx) + Math.PI) * t.r()), 3) == 0;
   }

   /**
    * A half-timbered tower's floor beams outside it (1c.10): at each of its timbered floors a beam a block out of the
    * ring, an upside-down stair against it, a log bracket under it at each post; off the wings, and only over a drop (a
    * roof, ledge or wall of this column, out[from..], within three under it keeps it off: over a lower roof the beam sat
    * a block over the tiles with its bracket hanging over the slope).
    */
   private void towerBeams(int x, int z, List<ChunkWork.Block> out, int from) {
      if (!this.timbered() || this.wing(x, z) >= 0 || this.c.towerAt(x + 0.5, z + 0.5) != null) {
         return;
      }

      java.util.BitSet under = new java.util.BitSet();
      for (int k = from; k < out.size(); k++) {
         ChunkWork.Block b = out.get(k);
         if (b.x() == x && b.z() == z && b.y() >= this.c.base && b.material() != Material.AIR) {
            under.set(b.y() - this.c.base);
         }
      }

      for (PolygonCastle.Tower t : this.c.towers) {
         if (Math.abs(x + 0.5 - t.x()) > t.r() + 2.0 || Math.abs(z + 0.5 - t.z()) > t.r() + 2.0) {
            continue;
         }

         for (int d = 0; d < 4; d++) {
            int rx = x + WAYS[d][0];
            int rz = z + WAYS[d][1];
            if (!ring(t, rx, rz)) {
               continue;
            }

            for (int y = this.c.floor + STONE_FLOORS * STOREY; y < this.shaftTop(t); y += STOREY) {
               int b = y - this.c.base;
               if (this.halfTimbered(t, y) && b >= 3 && under.get(b - 3, b + 1).isEmpty()) {
                  out.add(new ChunkWork.Block(x, y, z, Material.BEAM, Material.Shape.STAIRS_TOP, d));
                  if (timberPost(t, rx, rz)) {
                     out.add(new ChunkWork.Block(x, y - 1, z, Material.HOUSE_POST));
                  }
               }
            }

            return;
         }
      }
   }

   /** Whether (x, z) inside a lookout's ring is a block in from one of its side posts (post): a lantern under its roof. */
   private static boolean lookoutLamp(PolygonCastle.Tower t, int x, int z) {
      if (ring(t, x, z)) {
         return false;
      }

      double dx = x + 0.5 - t.x();
      double dz = z + 0.5 - t.z();
      return Math.abs(dx) < 0.75 && ring(t, x, z + (dz > 0 ? 1 : -1)) || Math.abs(dz) < 0.75 && ring(t, x + (dx > 0 ? 1 : -1), z);
   }

   /** A tower's blocks in one column: its plinth, its ring or its floors and ladder, its top. */
   private void towerColumn(PolygonCastle.Tower t, int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      boolean wall = ring(t, x, z);
      int top = this.shaftTop(t);
      int deck = this.deck(t);
      for (int y = c.base + 1; y < c.floor; y++) {
         out.add(new ChunkWork.Block(x, y, z, wall ? Material.WALL_DARK : Material.FILL));
      }

      if (wall) {
         // Its doorways on this block, by floor.
         List<int[]> doors = new ArrayList<>();
         for (int[] d : this.doorways(t)) {
            if (d[0] == x && d[1] == z) {
               doors.add(d);
            }
         }

         boolean slit = Math.abs(x + 0.5 - t.x()) < 1.0 || Math.abs(z + 0.5 - t.z()) < 1.0;
         // (No glass beside a door: the user's rule.)
         for (int[] d : this.doorways(t)) {
            slit &= d[3] != 0 || Math.abs(d[0] - x) + Math.abs(d[1] - z) > 2;
         }

         // (Nor where the ring meets a wing's wall, whose doors may stand beside it: P11, a small gate tower's slit by
         // the wing's door.)
         for (int[] d : WAYS) {
            slit &= this.c.towerAt(x + d[0] + 0.5, z + d[1] + 0.5) != null || this.cell(x + d[0], z + d[1]) != 1;
         }
         out.add(new ChunkWork.Block(x, c.floor, z, Material.WALL_DARK));
         for (int y = c.floor + 1; y <= top; y++) {
            boolean open = false;
            ChunkWork.Block door = null;
            for (int[] d : doors) {
               if (d[3] == 0 && (y == d[2] + 1 || y == d[2] + 2)) {
                  door = new ChunkWork.Block(x, y, z, y == d[2] + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, d[4]);
               }

               open |= d[3] == 2 && (y == d[2] + 1 || y == d[2] + 2);
            }

            if (door != null) {
               out.add(door);
               continue;
            }

            if (open || this.hubOpening(t, x, y, z)) {
               continue;
            }

            // (A lookout's parapet a block over its deck, then open but for the posts under its roof: R2.)
            if (t.lookout() && y > deck + 1) {
               if (post(t, x, z)) {
                  out.add(new ChunkWork.Block(x, y, z, Material.PARAPET));
               }

               continue;
            }

            int inStorey = Math.floorMod(y - c.floor, STOREY);
            // (A cold tower's belfry: its four blocks under the roof open between timber posts.)
            if (this.timbered() && this.topKind(t) != 2 && !t.lookout() && y > top - 5 && y < top && t.r() >= 4.0 && doors.isEmpty()) {
               if (Math.floorMod(x + z, 3) == 0) {
                  out.add(new ChunkWork.Block(x, y, z, Material.HOUSE_POST));
               }

               continue;
            }

            boolean window = slit && inStorey >= 3 && inStorey <= 5 && y > c.floor + 2 && y < top - 1 && doors.isEmpty();
            if (this.halfTimbered(t, y)) {
               // (Half-timber over the two stone floors: a post every third block round, a dark band at each floor, plaster
               // between, the windows in the frames; LIST-31 1c.10, the user's option 1.)
               out.add(new ChunkWork.Block(x, y, z, window ? Material.WINDOW : inStorey == 0 || timberPost(t, x, z) ? Material.HOUSE_POST : Material.PLASTER));
               continue;
            }

            out.add(new ChunkWork.Block(x, y, z, window ? Material.WINDOW : quoin(t, x, y, z) ? Material.WALL_DARK : this.stone(x, y, z, this.courtSide(x, z) < 0)));
         }

         for (int y = top + 1; y <= top + this.drum(t); y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL));
         }
      } else {
         // The stair round the wall (0x.10; two wide, a flight a floor, the 28th list's 0z.2-0z.4: TowerStair): every floor
         // open over its steps (one there or under its head), then its steps, landings and the blocks under them.
         TowerStair stair = this.towerStair(t);
         out.add(new ChunkWork.Block(x, c.floor, z, Material.HOUSE_FLOOR));
         java.util.Set<Integer> levels = new java.util.TreeSet<>();
         java.util.Set<Integer> entered = new java.util.HashSet<>();
         // (A doorway's way in: no railing in it.)
         java.util.Set<Integer> way = new java.util.HashSet<>();
         for (int[] d : this.doorways(t)) {
            entered.add(d[2]);
            if (d[0] - WAYS[d[4]][0] == x && d[1] - WAYS[d[4]][1] == z) {
               way.add(d[2] + 1);
               way.add(d[2] + 2);
            }
         }

         for (int y = c.floor + STOREY; y <= top; y += STOREY) {
            // (Not a block to three under the top floor or a lookout's deck, but where a doorway comes in.)
            if (y <= deck - 4 || y == deck || y == top || y <= deck && entered.contains(y)) {
               levels.add(y);
            }
         }

         // (A floor's head room: open over a step up to three under it, the head of whoever climbs off it.)
         // (The top floor exactly at the shaft's top: the platform, or the floor under the roof; a lookout's deck under it.)
         levels.add(top);
         if (deck < top) {
            levels.add(deck);
         }

         // (The user's CR-61: the middle open, a well to look up, but for the landing round the wall on every floor; the top
         // floor and a lookout's deck whole. The keep's floors whole: its rooms'.)
         boolean well = t.role() != PolygonCastle.KEEP && this.inWell(t, x, z);
         java.util.Set<Integer> floors = new java.util.HashSet<>();
         for (int y : levels) {
            if (!stair.near(x, z, y - 3, y) && (!well || y == top || y == deck || stair.ledges(x, z).contains(y))) {
               floors.add(y);
               out.add(new ChunkWork.Block(x, y, z, y > top - STOREY && this.topKind(t) == 2 && y == top ? Material.FLAT_ROOF : Material.HOUSE_FLOOR));
            }
         }

         for (Map.Entry<Integer, int[]> e : stair.treads(x, z).entrySet()) {
            int[] k = e.getValue();
            out.add(k[0] == TowerStair.STEP ? new ChunkWork.Block(x, e.getKey(), z, Material.STAIR, Material.Shape.STAIRS, k[1])
               : new ChunkWork.Block(x, e.getKey(), z, Material.STAIR));
         }

         // The railing on the stair's open side (CR-61, 0z.3): a stone wall beside each step and landing at its height and
         // one over, round each floor's edge over the well; a lantern on the post at a flight's foot. (Not into a floor.)
         for (int y : stair.rails(x, z)) {
            if (!floors.contains(y) && !way.contains(y)) {
               out.add(new ChunkWork.Block(x, y, z, Material.PARAPET));
            }
         }

         for (int y : stair.lanterns(x, z)) {
            out.add(new ChunkWork.Block(x, y, z, Material.LANTERN));
         }

         if (!well && stair.rails(x, z).isEmpty() && Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0) {
            // (Under every floor over the ground floor's head room, clear of the stair under it.)
            for (int y : floors) {
               if (y - 1 > c.floor + 3 && !stair.near(x, z, y - 5, y - 1)) {
                  out.add(new ChunkWork.Block(x, y - 1, z, Material.LANTERN_HANGING));
               }
            }
         }

         // Lanterns under a lookout's roof, one in from each of its side posts (LIST-31 1c.7, the user: "put some lanterns on
         // top of these castle towers too"): the open deck was dark.
         if (t.lookout() && deck < top && lookoutLamp(t, x, z) && !stair.near(x, z, deck, top - 1)) {
            out.add(new ChunkWork.Block(x, top - 1, z, Material.LANTERN_HANGING));
         }

         // Lanterns hanging down the well on a chain from the top floor, one in every storey (CR-61).
         int[] m = middle(t);
         if (well && x == m[0] && z == m[1] && stair.rails(x, z).isEmpty()) {
            for (int y = Math.min(top, deck) - 1; y >= c.floor + 4; y--) {
               out.add(new ChunkWork.Block(x, y, z, Math.floorMod(y - c.floor, STOREY) == 4 ? Material.LANTERN_HANGING : Material.CHAIN));
            }
         }
      }

      this.towerTop(t, x, z, top, wall, out);
      this.stairHeadColumn(x, z, out);
   }

   /** A tower's top over its shaft's top: a flat one's crenels, or its cone or pyramid, its finial and a capital's flag. */
   private void towerTop(PolygonCastle.Tower t, int x, int z, int top, boolean wall, List<ChunkWork.Block> out) {
      double dx = x + 0.5 - t.x();
      double dz = z + 0.5 - t.z();
      switch (this.topKind(t)) {
         case 2 -> {
            if (wall && Math.floorMod(x + z, 2) == 0) {
               out.add(new ChunkWork.Block(x, top + 1, z, Material.WALL_DARK));
            }

            if (this.domed(t)) {
               this.dome(t, x, z, top, out);
            }

            // (A flat top's rod on its deck's middle.)
            int[] m = middle(t);
            if (t == this.rod && x == m[0] && z == m[1]) {
               this.lightningRod(x, z, top, out);
            }
         }
         default -> {
            // A cone (round) or a pyramid (square) from an eave a block out to its peak; its shell only. Its two lowest
            // courses kept off the wall stair's blocks where a course over them closes the roof there: the head room of
            // the stair's last steps up to the top floor (0x.10). A wide tower's on its drum (see `drum`).
            int lift = this.drum(t);
            top += lift;
            int h = t.top() - top;
            double d = this.topKind(t) == 0 ? Fast.hypot(dx, dz) : Math.max(Math.abs(dx), Math.abs(dz));
            // (Its lowest course round its foot the edge's stone, 0x.36; the rest its roofing.)
            boolean stair = !wall && !t.lookout() && this.towerStair(t).lane(x, z) >= 0;
            boolean closed = false;
            for (int k = 3; k <= h && stair && !closed; k++) {
               double rho = this.roofRadius(t, k, h);
               closed = d <= rho && d > rho - 1.3;
            }

            for (int k = 1; k <= h; k++) {
               double rho = this.roofRadius(t, k, h);
               if (d <= rho && d > rho - 1.3 && !(closed && k <= 2)) {
                  out.add(new ChunkWork.Block(x, top + k, z, k == 1 ? this.trim() : this.towerRoofing()));
               }
            }

            // The finial, and a capital's flagpole, on the tower's middle column (the user's 26th list: "broken flags on
            // castles", black cloth floating beside the spires: a tower whose middle lies on a block's edge had no column
            // within half a block of it, so no pole, and the cloth had no colour).
            // (The peak's own block under it always: where the top course's ring missed the middle column, the finial
            // stood over air.)
            int[] m = middle(t);
            int[] size = flagSize(t);
            if (x == m[0] && z == m[1]) {
               out.add(new ChunkWork.Block(x, t.top(), z, this.towerRoofing()));
               if (t == this.rod) {
                  this.lightningRod(x, z, t.top(), out);
               } else {
                  int pole = this.flag(t) ? 3 + size[1] : 1;
                  // (A flagless tower's tip the mansion's: a stone wall post and two iron bars, 1b.14's "sharp tower roofs
                  // + tip"; a pointed roof only, not a flat top's.)
                  boolean tip = !this.flag(t) && this.c.topKind(t) != 2;
                  for (int k = 1; k <= (tip ? 3 : pole); k++) {
                     out.add(new ChunkWork.Block(x, t.top() + k, z, !tip ? Material.ROOF_FINIAL : k == 1 ? Material.PARAPET : Material.PORTCULLIS));
                  }
               }
            }

            // The flag (PN-1): cloth in the lord's colour off its pole across the castle's front (a quarter turn from its
            // back, so it faces one looking from the front: the user's 34th list, 1f.3), its top row level with the pole's
            // top, its first column against the pole, three clear of the peak; a swallowtail at its end (the middle row, or
            // two, left out of its last column) on a flag five long or more.
            if (this.flag(t)) {
               for (int k = 1; k <= size[0]; k++) {
                  if (x == m[0] + this.across[0] * k && z == m[1] + this.across[1] * k) {
                     for (int j = 0; j < size[1]; j++) {
                        boolean tail = k == size[0] && size[0] >= 5 && (j == size[1] / 2 || size[1] % 2 == 0 && j == size[1] / 2 - 1);
                        if (!tail) {
                           out.add(new ChunkWork.Block(x, t.top() + 4 + j, z, Material.FLAG_CLOTH, Material.Shape.FULL, this.colour));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /** Whether a tower carries the desert keep's dome (the user's PN-8, "a roof like a mosque's"): a hot castle's keep. */
   private boolean domed(PolygonCastle.Tower t) {
      return t.role() == PolygonCastle.KEEP && this.climate == Style.Climate.HOT;
   }

   /** The dome's radius (blocks): seven tenths of the keep's half width, a walk round it inside the crenels. */
   static double domeRadius(PolygonCastle.Tower t) {
      return Math.max(4.0, Math.floor(t.r() * 0.7) + 0.5);
   }

   /** The dome's drum's height: four blocks, five on a wide keep. */
   static int domeDrum(PolygonCastle.Tower t) {
      return domeRadius(t) >= 10.0 ? 5 : 4;
   }

   /** How much wider than the dome the circles of its pointed profile are (a pointed arch's, turned round its axis). */
   private static final double DOME_POINT = 1.6;

   /** The dome's rise over its drum: its pointed profile's apex (about one and a half times its radius). */
   static int domeRise(PolygonCastle.Tower t) {
      double r = domeRadius(t);
      double big = r * DOME_POINT;
      // (Its top course the last whose middle lies under the apex: the finial stands on it.)
      return (int)Math.floor(Math.sqrt(big * big - (big - r) * (big - r)) + 0.5);
   }

   /** Whether a point d out from the dome's axis and y over its foot lies within a pointed dome of radius r. */
   private static boolean inDome(double d, double y, double r) {
      double big = r * DOME_POINT;
      return r > 0.0 && y * y < big * big && d <= Math.sqrt(big * big - y * y) - (big - r);
   }

   /**
    * The desert keep's dome on its deck (PN-8): round from the keep's middle, a drum of sandstone with brick courses, a
    * small window every few blocks round it and a doorway out to the deck on each side (the stair comes up by the keep's
    * wall, outside it; the room under the dome open to the walk), then a pointed shell, and a finial. The dome red brick
    * (the desert castle's trim): the user's pick of four looks rendered, 2026-10-28 ("B Red brick").
    */
   private void dome(PolygonCastle.Tower t, int x, int z, int top, List<ChunkWork.Block> out) {
      double r = domeRadius(t);
      int[] m = middle(t);
      double dx = x - m[0];
      double dz = z - m[1];
      double d = Fast.hypot(dx, dz);
      if (d > r) {
         return;
      }

      int drum = domeDrum(t);
      int h = Math.min(domeRise(t), PolygonCastle.BUILD_TOP - 6 - top - drum);
      if (d > r - 1.2) {
         // (The doorways on the four axes, two high; the windows between, at the drum's middle height.)
         boolean door = Math.abs(dx) < 1.0 || Math.abs(dz) < 1.0;
         int round = (int)Math.round(Math.atan2(dz, dx) * r);
         for (int k = 1; k <= drum; k++) {
            if (door && k <= 2) {
               // (A door in each doorway, opening out onto the walk round the dome: the dome the keep stair's head room,
               // 0z.18.)
               int face = Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? 1 : 3 : dz > 0 ? 2 : 0;
               out.add(new ChunkWork.Block(x, top + k, z, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, face));
               continue;
            }

            // (No window beside a doorway's door.)
            boolean window = !door && k == 2 && Math.floorMod(round, 4) == 0 && Math.abs(dx) > 1.0 && Math.abs(dz) > 1.0;
            out.add(new ChunkWork.Block(x, top + k, z, window ? Material.WINDOW : k == drum ? Material.WALL_DARK : Material.WALL));
         }
      }

      // The shell: the blocks within the pointed dome and outside one a block and a bit smaller (a pointed arch's profile
      // turned round the axis: two circles wider than the dome meeting at its apex), so its crown has no holes.
      int base = top + drum;
      for (int k = 1; k <= h; k++) {
         double y = k - 0.5;
         if (inDome(d, y, r) && !inDome(d, y, r - 1.3)) {
            out.add(new ChunkWork.Block(x, base + k, z, Material.WALL_DARK));
         }
      }

      // (A lantern hanging on a chain from the crown inside, over head height: the keep stair comes up into the dome, 0z.18.)
      if (x == m[0] && z == m[1]) {
         int inner = 0;
         for (int k = 1; k <= h; k++) {
            inner = inDome(0.0, k - 0.5, r - 1.3) ? k : inner;
         }

         for (int y = base + inner; y > top + 4; y--) {
            out.add(new ChunkWork.Block(x, y, z, Material.CHAIN));
         }

         out.add(new ChunkWork.Block(x, top + 4, z, Material.LANTERN_HANGING));
      }

      // The finial on its crown: a short spire and a ball (no symbol: the user's "no crosses" kept for every faith).
      if (x == m[0] && z == m[1]) {
         out.add(new ChunkWork.Block(x, base + h + 1, z, Material.ROOF_FINIAL));
         out.add(new ChunkWork.Block(x, base + h + 2, z, Material.ROOF_FINIAL));
         out.add(new ChunkWork.Block(x, base + h + 3, z, Material.ROOF_FINIAL));
      }
   }

   /**
    * A tower roof's radius at its course k of h: a cone or pyramid straight from a block out over the ring to the peak; in
    * cold lands a cone the user's R1, flaring two blocks out at its eaves and narrowing on a curve into a slim spire.
    */
   private double roofRadius(PolygonCastle.Tower t, int k, int h) {
      if (this.climate == Style.Climate.COLD && this.topKind(t) == 0) {
         // (Never under a block's width: the curve's last courses a slim spire up to the finial.)
         return Math.max(0.75, (t.r() + 2.0) * Math.pow(1.0 - (k - 1.0) / h, 1.8));
      }

      return (t.r() + 1.0) * (1.0 - (k - 1.0) / h);
   }

   /**
    * A castle wall's stone at a height (the 26th list's 0x.9, "castles should get the same block gradiant treatment like
    * the walls and towers", as the town's walls have it): the foot's darker stone in the two lowest rows over the floor
    * and every other block of the third, then the wall's own; on a face looking out over the yard, mossy blocks here and
    * there low down, fewer every row up (none in a hot land's: the palette's main stone there).
    */
   private Material stone(int x, int y, int z, boolean yard) {
      int rel = y - this.c.floor;
      int roll = Math.floorMod((int)((x * 734287L ^ y * 912367L ^ z * 438289L) >>> 5), 100);
      if (rel <= 1 || rel == 2 && roll % 2 == 0) {
         return Material.WALL_DARK;
      }

      return yard && rel <= 7 && roll < 26 - 3 * rel ? Material.WALL_MOSSY : Material.WALL;
   }

   /** Whether a wall block is a corner: open (no wing, no tower) on two sides square to each other. */
   private boolean bend(int x, int z) {
      boolean[] open = new boolean[4];
      for (int d = 0; d < 4; d++) {
         open[d] = this.wing(x + WAYS[d][0], z + WAYS[d][1]) < 0 && this.c.towerAt(x + WAYS[d][0] + 0.5, z + WAYS[d][1] + 0.5) == null;
      }

      return (open[0] || open[2]) && (open[1] || open[3]);
   }

   /** Which a wall block faces beside it: the yard -1, the court 1, neither (inside, or only towers and wings) 0. */
   private int courtSide(int x, int z) {
      int got = 0;
      for (int[] d : WAYS) {
         int ox = x + d[0];
         int oz = z + d[1];
         if (this.wing(ox, oz) < 0 && this.c.towerAt(ox + 0.5, oz + 0.5) == null) {
            got = this.c.inCourt(ox + 0.5, oz + 0.5) ? 1 : -1;
         }
      }

      return got;
   }

   /** Whether this castle's roofs are flat and battlemented (a hot land's, 0x.22). */
   boolean flat() {
      return this.climate == Style.Climate.HOT;
   }

   /** The eave a tower's cone or pyramid stands out over its ring (a block), outside the tower: its blocks there. */
   private void eaveColumn(int x, int z, List<ChunkWork.Block> out) {
      for (PolygonCastle.Tower t : this.c.towers) {
         if (this.topKind(t) == 2 || t.contains(x + 0.5, z + 0.5)) {
            continue;
         }

         double dx = x + 0.5 - t.x();
         double dz = z + 0.5 - t.z();
         double d = this.topKind(t) == 0 ? Fast.hypot(dx, dz) : Math.max(Math.abs(dx), Math.abs(dz));
         int top = this.shaftTop(t) + this.drum(t);
         int h = t.top() - top;
         for (int k = 1; k <= h; k++) {
            double rho = this.roofRadius(t, k, h);
            if (d <= rho && d > rho - 1.3) {
               out.add(new ChunkWork.Block(x, top + k, z, k == 1 ? this.trim() : this.towerRoofing()));
            }
         }
      }
   }

   /**
    * A wide tower's drum (radius 8 or more: a capital's keep twice as thick, CR-64): its wall carried two over its top floor
    * before its roof starts, the roof's lowest courses over the stair's last steps (a wide roof's slope too low to leave
    * head room by the wall).
    */
   private int drum(PolygonCastle.Tower t) {
      return t.r() >= 8.0 && this.topKind(t) != 2 && !t.lookout() ? 2 : 0;
   }

   // ---- The facade's depth (C3) ----

   /** A wall block's place along its wing's run (its outer side's), for the windows', pilasters' and dormers' rhythm. */
   private double along(int i, double x, double z) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      double ux = w.b()[0] - w.a()[0];
      double uz = w.b()[1] - w.a()[1];
      double len = Fast.hypot(ux, uz);
      return ((x - w.a()[0]) * ux + (z - w.a()[1]) * uz) / len;
   }

   /** Whether a wall block has a door beside it along the wall (its frame), or is the gate passage's mouth's side. */
   private boolean frame(int x, int z) {
      for (int[] d : WAYS) {
         if (this.doorAt(x + d[0], z + d[1]) >= 0) {
            return true;
         }
      }

      return false;
   }

   /** Whether a block near a door or the passage, or under a tower's eave, keeps clear of pilasters and dormers. */
   private boolean busy(int x, int z) {
      if (this.besideDoor(x, z) || in(this.passage, x, z)) {
         return true;
      }

      for (int[] d : WAYS) {
         if (in(this.passage, x + d[0], z + d[1]) || this.doorAt(x + d[0], z + d[1]) >= 0) {
            return true;
         }
      }

      for (PolygonCastle.Tower t : this.c.towers) {
         if (Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.r() + 3.0) {
            return true;
         }
      }

      return false;
   }

   /**
    * A yard's or a court's column beside a wing's wall that looks out: the plinth's water table (the yard's side), a
    * string course at every floor, corbels under the parapet; or a pilaster every eight blocks between the windows.
    */
   private void facadeColumn(int x, int z, boolean court, List<ChunkWork.Block> out) {
      if (this.c.towerAt(x + 0.5, z + 0.5) != null || court && this.gallery(x, z) >= 0) {
         return;
      }

      boolean ledge = !court && this.walkway(x, z) >= 0;

      int dir = -1;
      int i = -1;
      for (int w = 0; w < 4 && dir < 0; w++) {
         int wx = x + WAYS[w][0];
         int wz = z + WAYS[w][1];
         int j = this.wing(wx, wz);
         if (j >= 0 && this.cell(wx, wz) == 1 && this.c.towerAt(wx + 0.5, wz + 0.5) == null && !in(this.passage, wx, wz)) {
            dir = w;
            i = j;
         }
      }

      if (dir < 0) {
         return;
      }

      PolygonCastle c = this.c;
      int wx = x + WAYS[dir][0];
      int wz = z + WAYS[dir][1];
      int eaves = this.eaves(i, wx, wz);
      int ground = court ? c.floor : c.base;
      boolean busy = this.busy(wx, wz) || this.busy(x, z);
      int t = (int)Math.floor(this.along(i, wx + 0.5, wz + 0.5));
      // (A cold castle's stone stops under its half-timber: its pilasters and courses too.)
      int stoneTop = this.timbered() ? Math.min(eaves, c.floor + STONE_FLOORS * STOREY) : eaves;
      if (!busy && !ledge && Math.floorMod(t, 8) == 3) {
         for (int y = ground + 1; y < stoneTop; y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
         }

         if (!this.timbered()) {
            out.add(new ChunkWork.Block(x, eaves, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, dir));
         }

         // (The half-timber's floor beams run on over the pilaster, the pilaster under the lowest one, a bracket under the others.)
         for (int k = STONE_FLOORS; this.timbered() && k < this.storeys(i, wx, wz); k++) {
            out.add(new ChunkWork.Block(x, c.floor + k * STOREY, z, Material.BEAM, Material.Shape.STAIRS_TOP, dir));
            if (k > STONE_FLOORS) {
               out.add(new ChunkWork.Block(x, c.floor + k * STOREY - 1, z, Material.HOUSE_POST));
            }
         }

         return;
      }

      if (!court && !busy) {
         out.add(new ChunkWork.Block(x, c.floor, z, Material.WALL_DARK, Material.Shape.STAIRS, dir));
      }

      for (int k = 1; k < this.storeys(i, wx, wz) && !ledge; k++) {
         if (this.timbered() && k >= STONE_FLOORS) {
            // (Under each half-timbered storey its floor beam stands a block out of the wall, an upside-down stair, a log
            // bracket under it at every post: the mansion's "Floor beams + brackets", the user's pick B of 2026-11-05.)
            out.add(new ChunkWork.Block(x, c.floor + k * STOREY, z, Material.BEAM, Material.Shape.STAIRS_TOP, dir));
            if (Math.floorMod(t, 4) == 3) {
               out.add(new ChunkWork.Block(x, c.floor + k * STOREY - 1, z, Material.HOUSE_POST));
            }

            continue;
         }

         out.add(new ChunkWork.Block(x, c.floor + k * STOREY, z, Material.WALL_DARK, Material.Shape.SLAB_TOP, -1));
      }

      if (!this.timbered()) {
         out.add(new ChunkWork.Block(x, eaves, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, dir));
      }
   }

   /** Whether a roof block of wing i holds a dormer's middle (its window), or one of its sides: 2, 1, or 0 none. */
   int dormer(int i, int x, int z) {
      if (this.towardValley(i, x + 0.5, z + 0.5) || this.busy(x, z)) {
         return 0;
      }

      PolygonCastle.Wing w = this.c.wings.get(i);
      double out = Shapes.segment(x + 0.5, z + 0.5, w.a(), w.b());
      double in = this.c.solid ? Double.MAX_VALUE : Shapes.segment(x + 0.5, z + 0.5, w.ia(), w.ib());
      if (out >= in || out < 2.0 || out >= 3.0) {
         return 0;
      }

      double len = Fast.hypot(w.b()[0] - w.a()[0], w.b()[1] - w.a()[1]);
      double t = this.along(i, x + 0.5, z + 0.5);
      if (t < 12.0 || t > len - 12.0) {
         return 0;
      }

      int m = Math.floorMod((int)Math.floor(t), 12);
      return m == 6 ? 2 : m == 5 || m == 7 ? 1 : 0;
   }

   /** Whether a ridge block of wing i carries a chimney (on the outer roof's ridge, every 24 blocks along the wing). */
   boolean chimney(int i, int x, int z) {
      if (this.towardValley(i, x + 0.5, z + 0.5) || this.busy(x, z)) {
         return false;
      }

      double t = this.along(i, x + 0.5, z + 0.5);
      return Math.floorMod((int)Math.floor(t), 24) == 12;
   }

   private void courtColumn(int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      for (int y = c.base + 1; y < c.floor; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.FILL));
      }

      boolean paved = this.paved(x, z);
      out.add(new ChunkWork.Block(x, c.floor, z, paved ? Material.PAVING : Material.GRASS));
      // The privy garden (step D), the galleries over the court (0x.4), the keep's bridges to them (0x.8).
      this.rooms.garden(x, z, paved, out);
      this.ledgeColumn(this.gallery(x, z), true, x, z, out);
      this.hubColumn(x, z, out);
   }

   // ---- The keep's bridges to the wings (0x.8) ----

   /** The keep's bridges (see `hubs`): one to each wing with a gallery, where its way is clear of the other towers. */
   private List<double[]> findHubs() {
      List<double[]> got = new ArrayList<>();
      PolygonCastle c = this.c;
      if (c.solid || c.court == null) {
         return got;
      }

      PolygonCastle.Tower keep = c.keep;
      for (int i = 0; i < c.wings.size(); i++) {
         PolygonCastle.Wing w = c.wings.get(i);
         if (this.storeys(i) < 2) {
            continue;
         }

         // (Straight out from the keep's middle to the nearest point of the wing's court side.)
         double ex = w.ib()[0] - w.ia()[0];
         double ez = w.ib()[1] - w.ia()[1];
         double s = Math.max(0.1, Math.min(0.9, ((keep.x() - w.ia()[0]) * ex + (keep.z() - w.ia()[1]) * ez) / (ex * ex + ez * ez)));
         double px = w.ia()[0] + ex * s - keep.x();
         double pz = w.ia()[1] + ez * s - keep.z();
         double len = Fast.hypot(px, pz);
         double[] hub = {i, 0, px / len, pz / len, len};
         boolean clear = true;
         for (double a = keep.r(); a <= len && clear; a += 0.5) {
            for (double b = -HUB_HALF - 0.5; b <= HUB_HALF + 0.5 && clear; b += 0.5) {
               PolygonCastle.Tower t = c.towerAt(keep.x() + hub[2] * a - hub[3] * b, keep.z() + hub[3] * a + hub[2] * b);
               clear = t == null || t == keep;
            }
         }

         // (On a floor whose landing in the keep the stair leaves clear: nothing of it from three under it to two over it inside.)
         for (int k : new int[]{2, 3, 1}) {
            if (!clear || k >= this.storeys(i) || hub[1] > 0) {
               continue;
            }

            int y = c.floor + k * STOREY;
            boolean free = true;
            for (int x = (int)Math.floor(keep.x() - keep.r()) - 1; x <= (int)Math.ceil(keep.x() + keep.r()) + 1; x++) {
               for (int z = (int)Math.floor(keep.z() - keep.r()) - 1; z <= (int)Math.ceil(keep.z() + keep.r()) + 1; z++) {
                  if (!ring(keep, x, z) || !this.lands(hub, x, z)) {
                     continue;
                  }

                  for (int[] d : WAYS) {
                     free &= !keep.contains(x + d[0] + 0.5, z + d[1] + 0.5) || ring(keep, x + d[0], z + d[1])
                        || !this.towerStair(keep).near(x + d[0], z + d[1], y - 3, y + 2);
                  }
               }
            }

            hub[1] = free ? k : 0;
         }

         if (clear && hub[1] > 0) {
            got.add(hub);
         }
      }

      return got;
   }

   /** A block's place across a hub's line (its side) and along it from the keep's middle. */
   private double[] hubPlace(double[] hub, int x, int z) {
      double dx = x + 0.5 - this.c.keep.x();
      double dz = z + 0.5 - this.c.keep.z();
      return new double[]{dx * hub[2] + dz * hub[3], -dx * hub[3] + dz * hub[2]};
   }

   /** Whether a keep's ring block opens onto a hub: beside one of its walk's blocks. */
   private boolean lands(double[] hub, int x, int z) {
      for (int[] d : WAYS) {
         if (this.inHub(hub, x + d[0], z + d[1]) && !this.hubEdge(hub, x + d[0], z + d[1])) {
            return true;
         }
      }

      return false;
   }

   /** Whether a court block lies on a hub: within its half width of its line, between the keep and the gallery. */
   private boolean inHub(double[] hub, int x, int z) {
      double[] p = this.hubPlace(hub, x, z);
      return Math.abs(p[1]) <= HUB_HALF && p[0] >= this.c.keep.r() - 1.0 && p[0] <= hub[4] && this.wing(x, z) < 0 && this.c.towerAt(x + 0.5, z + 0.5) == null
         && this.gallery(x, z) < 0 && this.c.inCourt(x + 0.5, z + 0.5);
   }

   /** Whether a hub's block is on its edge (its parapet's): beside a court block neither on it nor the keep nor a gallery, diagonally too. */
   private boolean hubEdge(double[] hub, int x, int z) {
      for (int[] d : AROUND) {
         int ox = x + d[0];
         int oz = z + d[1];
         if (!this.inHub(hub, ox, oz) && this.wing(ox, oz) < 0 && this.c.towerAt(ox + 0.5, oz + 0.5) == null && this.gallery(ox, oz) < 0) {
            return true;
         }
      }

      return false;
   }

   /** The hub a court block's walk (not edge) is on at floor k, whether any. */
   boolean hubWalk(int x, int z, int k) {
      for (double[] hub : this.hubs) {
         if ((int)hub[1] == k && this.inHub(hub, x, z) && !this.hubEdge(hub, x, z)) {
            return true;
         }
      }

      return false;
   }

   /** A court block's hub: its floor, on its edge a parapet (a lantern on every fourth) and a corbel under it. */
   private void hubColumn(int x, int z, List<ChunkWork.Block> out) {
      for (double[] hub : this.hubs) {
         if (!this.inHub(hub, x, z)) {
            continue;
         }

         int y = this.c.floor + (int)hub[1] * STOREY;
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK, Material.Shape.SLAB_TOP, -1));
         if (this.hubEdge(hub, x, z)) {
            out.add(new ChunkWork.Block(x, y + 1, z, Material.PARAPET));
            out.add(new ChunkWork.Block(x, y - 1, z, Material.WALL_DARK));
            if (Math.floorMod((int)Math.floor(this.hubPlace(hub, x, z)[0]), 4) == 2) {
               out.add(new ChunkWork.Block(x, y + 2, z, Material.LANTERN));
            }
         }
      }
   }

   /** Whether the keep's ring opens here at height y onto a hub (two high over its floor). */
   private boolean hubOpening(PolygonCastle.Tower t, int x, int y, int z) {
      if (t != this.c.keep) {
         return false;
      }

      for (double[] hub : this.hubs) {
         int f = this.c.floor + (int)hub[1] * STOREY;
         if ((y == f + 1 || y == f + 2) && this.lands(hub, x, z)) {
            return true;
         }
      }

      return false;
   }

   // ---- The galleries round the court (0x.4) ----

   /**
    * The court's galleries (the 26th list's 0x.4, "there should be platforms around the castle on each floor"; the user's
    * pick: "on every floor a covered gallery with a stone balustrade along the courtyard side of the wings (doors into the
    * rooms from it)"): in a castle with a court, along each wing's court side on every floor over the ground floor, this
    * deep from its wall (two blocks to walk, the balustrade's row), on corbels, lanterns under each, the gallery over it
    * its cover, the top one's a stone roof at the eaves; doors into the rooms (`CastleRooms.balconies`) and into the
    * court's stair turrets at its ends.
    */
   static final double GALLERY = 3.0;

   /** The wing whose gallery a court block carries, or -1: the nearest wing's within GALLERY of its court side, off the towers. */
   int gallery(int x, int z) {
      if (this.c.solid || this.wing(x, z) >= 0 || !this.c.inCourt(x + 0.5, z + 0.5) || this.c.towerAt(x + 0.5, z + 0.5) != null) {
         return -1;
      }

      int best = -1;
      double near = GALLERY;
      for (int i = 0; i < this.c.wings.size(); i++) {
         PolygonCastle.Wing w = this.c.wings.get(i);
         double d = Shapes.segment(x + 0.5, z + 0.5, w.ia(), w.ib());
         if (this.storeys(i) >= 2 && d <= near) {
            near = d;
            best = i;
         }
      }

      return best;
   }

   /**
    * Whether a gallery's block is on its edge (the balustrade's row): beside a court block with no gallery, diagonally too
    * (a slanting edge's balustrade whole, no gap between posts meeting only at a corner).
    */
   boolean galleryEdge(int x, int z) {
      for (int[] d : AROUND) {
         int ox = x + d[0];
         int oz = z + d[1];
         if (this.wing(ox, oz) < 0 && this.c.towerAt(ox + 0.5, oz + 0.5) == null && this.gallery(ox, oz) < 0) {
            return true;
         }
      }

      return false;
   }

   /** Whether a court block is a gallery's walk (not its edge), with wing i's floor k over the ground floor there. */
   boolean galleryWalk(int x, int z, int k) {
      int i = this.gallery(x, z);
      return i >= 0 && k >= 1 && k < this.storeys(i) && !this.galleryEdge(x, z);
   }

   /**
    * The wing whose walkway round the outside walls a yard block carries, or -1 (0x.4's other half, the user's pick: "a
    * walkway with a parapet round the outside walls"): as deep as a gallery (a slanting wall needs three rows for a walk
    * unbroken from block to block), the nearest wing's within it of its outer side, off the towers; on the outer part's
    * floors over the ground floor.
    */
   int walkway(int x, int z) {
      if (this.wing(x, z) >= 0 || this.c.inCourt(x + 0.5, z + 0.5) || this.c.towerAt(x + 0.5, z + 0.5) != null) {
         return -1;
      }

      int best = -1;
      double near = GALLERY;
      for (int i = 0; i < this.c.wings.size(); i++) {
         PolygonCastle.Wing w = this.c.wings.get(i);
         double d = Shapes.segment(x + 0.5, z + 0.5, w.a(), w.b());
         if (this.walkwayFloors(i) >= 2 && d <= near) {
            near = d;
            best = i;
         }
      }

      return best;
   }

   /** Wing i's floors along its outside walls (the outer part's, 0x.45): its walkways on all but the ground floor. */
   int walkwayFloors(int i) {
      return Math.min(this.storeys(i), this.c.outerStoreys);
   }

   /** Whether a walkway's block is on its edge (the parapet's row): beside a yard block with no walkway, diagonally too. */
   boolean walkwayEdge(int x, int z) {
      for (int[] d : AROUND) {
         int ox = x + d[0];
         int oz = z + d[1];
         if (this.wing(ox, oz) < 0 && this.c.towerAt(ox + 0.5, oz + 0.5) == null && this.walkway(ox, oz) < 0) {
            return true;
         }
      }

      return false;
   }

   /** Whether a yard block is a walkway's walk (not its edge), with wing i's outer floor k over the ground floor there. */
   boolean walkwayWalk(int x, int z, int k) {
      int i = this.walkway(x, z);
      return i >= 0 && k >= 1 && k < this.walkwayFloors(i) && !this.walkwayEdge(x, z);
   }

   /**
    * A gallery's (the court's) or a walkway's (outside) blocks in a column off wing i's wall: its floor on every storey
    * over the ground floor, on its edge a parapet and a corbel under it, a lantern under every floor every eight blocks by
    * the wall; over the court's top gallery a stone roof at the eaves (a hot land's flat roof).
    */
   private void ledgeColumn(int i, boolean court, int x, int z, List<ChunkWork.Block> out) {
      if (i < 0) {
         return;
      }

      PolygonCastle c = this.c;
      PolygonCastle.Wing w = c.wings.get(i);
      int floors = court ? this.storeys(i) : this.walkwayFloors(i);
      boolean edge = court ? this.galleryEdge(x, z) : this.walkwayEdge(x, z);
      // (Toward the wall: the way nearest the nearest point of the wall's side.)
      double[] p = court ? w.ia() : w.a();
      double[] q = court ? w.ib() : w.b();
      double ex = q[0] - p[0];
      double ez = q[1] - p[1];
      double s = Math.max(0.0, Math.min(1.0, ((x + 0.5 - p[0]) * ex + (z + 0.5 - p[1]) * ez) / (ex * ex + ez * ez)));
      double nx = p[0] + ex * s - (x + 0.5);
      double nz = p[1] + ez * s - (z + 0.5);
      int toWall = 0;
      for (int d = 1; d < 4; d++) {
         toWall = WAYS[d][0] * nx + WAYS[d][1] * nz > WAYS[toWall][0] * nx + WAYS[toWall][1] * nz ? d : toWall;
      }

      boolean byWall = this.wing(x + WAYS[toWall][0], z + WAYS[toWall][1]) == i;
      int along = (int)Math.floor(this.along(i, x + 0.5, z + 0.5));
      boolean lamp = byWall && Math.floorMod(along, 8) == 4;
      // (The user's CR-62: timber galleries in cold lands, Kaer Morhen's: plank floors, fences, dark-oak corbels; flower
      // pots on the balustrade, one in six.)
      boolean pot = Math.floorMod(along, 6) == 3;
      for (int k = 1; k < floors; k++) {
         int y = c.floor + k * STOREY;
         // (The top walkway outside a timber hoarding, CR-63; but in a hot land's.)
         boolean hoarding = !court && k == floors - 1 && !this.flat();
         boolean timber = court && this.timbered() || hoarding;
         out.add(new ChunkWork.Block(x, y, z, timber ? Material.STEP_WOOD : Material.WALL_DARK, Material.Shape.SLAB_TOP, -1));
         if (hoarding) {
            this.hoarding(i, x, y, z, edge, toWall, along, out);
            continue;
         }

         // (Open where the keep's bridge comes in, 0x.8.)
         boolean landing = false;
         for (int[] d : WAYS) {
            landing |= court && this.hubWalk(x + d[0], z + d[1], k);
         }

         if (edge && !landing) {
            out.add(new ChunkWork.Block(x, y + 1, z, timber ? Material.TIMBER_RAIL : Material.PARAPET));
            if (court && pot) {
               out.add(new ChunkWork.Block(x, y + 2, z, Material.FLOWER_POT));
            }

            // (Under the first gallery the arcade's lintel, under the others a corbel.)
            if (!(court && k == 1)) {
               out.add(new ChunkWork.Block(x, y - 1, z, timber ? Material.STAIR_WOOD : Material.WALL_DARK, Material.Shape.STAIRS_TOP, toWall));
            }
         }
      }

      if (court && edge && floors >= 2) {
         this.arcade(i, x, z, along, out);
      }

      if (court) {
         int eaves = c.floor + floors * STOREY;
         out.add(new ChunkWork.Block(x, eaves, z, this.flat() ? Material.FLAT_ROOF : Material.WALL_DARK, this.flat() ? Material.Shape.FULL : Material.Shape.SLAB, -1));
      }

      for (int k = 1; k <= (court ? floors : floors - 1) && lamp; k++) {
         out.add(new ChunkWork.Block(x, c.floor + k * STOREY - 1, z, Material.LANTERN_HANGING));
      }
   }

   /**
    * A timber hoarding on the outside walls' top walkway (the user's pick CR-63, "timber hoardings (roofed wooden galleries)
    * on the top floor"): on its edge a post every third block, a fence between, timber corbels under it (spruce stairs:
    * the houses' CORBEL is JettyTest's, a jetty's); over it a pent roof of the castle's roofing from six over its floor at
    * the wall down to four at its edge.
    */
   private void hoarding(int i, int x, int y, int z, boolean edge, int toWall, int along, List<ChunkWork.Block> out) {
      PolygonCastle.Wing w = this.c.wings.get(i);
      double d = Shapes.segment(x + 0.5, z + 0.5, w.a(), w.b());
      int rise = d <= 1.0 ? 6 : d <= 2.0 ? 5 : 4;
      out.add(new ChunkWork.Block(x, y + rise, z, this.roofing(), Material.Shape.STAIRS, toWall));
      if (!edge) {
         return;
      }

      out.add(new ChunkWork.Block(x, y - 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, toWall));
      if (Math.floorMod(along, 3) == 0) {
         for (int h = 1; h < rise; h++) {
            out.add(new ChunkWork.Block(x, y + h, z, Material.HOUSE_POST));
         }
      } else {
         out.add(new ChunkWork.Block(x, y + 1, z, Material.TIMBER_RAIL));
      }
   }

   /**
    * The court's arcade on the ground floor (the user's pick CR-62, "an arcade on the ground floor: arches on pillars round
    * the court"; R4's lanterns under the overhang): along the first gallery's edge, a stone pillar every fourth block from
    * the court up to the gallery, between them an arch (its haunches upside-down stairs leaning on the pillars, a stone
    * lintel over it all), a lantern under each arch's crown; no pillar before a court door.
    */
   private void arcade(int i, int x, int z, int along, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int a = Math.floorMod(along, 4);
      boolean door = false;
      for (int[] d : this.courtDoor) {
         door |= d != null && Math.abs(this.along(i, d[0] + 0.5, d[1] + 0.5) - (along + 0.5)) < 2.5;
      }

      int lintel = c.floor + STOREY - 1;
      out.add(new ChunkWork.Block(x, lintel, z, Material.WALL_DARK));
      if (a == 0 && !door) {
         for (int y = c.floor + 1; y < lintel; y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL));
         }

         return;
      }

      // (The haunches lean on the pillars either side: their high side toward them.)
      PolygonCastle.Wing w = c.wings.get(i);
      double ux = w.ib()[0] - w.ia()[0];
      double uz = w.ib()[1] - w.ia()[1];
      int forward = way(Math.abs(ux) >= Math.abs(uz) ? (int)Math.signum(ux) : 0, Math.abs(ux) >= Math.abs(uz) ? 0 : (int)Math.signum(uz));
      if ((a == 1 || a == 3) && !door) {
         out.add(new ChunkWork.Block(x, lintel - 1, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, a == 1 ? (forward + 2) % 4 : forward));
      } else if (a == 2) {
         out.add(new ChunkWork.Block(x, lintel - 1, z, Material.LANTERN_HANGING));
      }
   }

   /** Whether a court block is paved: a ring round the keep, the way from the passage to it, and before every court door. */
   boolean paved(int x, int z) {
      PolygonCastle c = this.c;
      double dk = Fast.hypot(x + 0.5 - c.keep.x(), z + 0.5 - c.keep.z());
      int u = (x - this.frontMid[0]) * this.across[0] + (z - this.frontMid[1]) * this.across[1];
      boolean path = dk <= c.keep.r() + 3.0 || Math.abs(u) <= PASSAGE_HALF && this.v(x, z) >= 0;
      for (int[] d : this.courtDoor) {
         path |= d != null && Math.abs(x - d[0]) + Math.abs(z - d[1]) <= 2;
      }

      return path;
   }

   private void stairColumn(int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int v = this.v(x, z);
      int top = Math.min(c.floor, c.base + v + PolygonCastle.PLINTH + 3);
      boolean cheek = this.back[0] == 0 ? x == this.stair[0] || x == this.stair[2] : z == this.stair[1] || z == this.stair[3];
      for (int y = c.base + 1; y < top; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
      }

      if (cheek) {
         out.add(new ChunkWork.Block(x, top, z, Material.WALL_DARK));
         out.add(new ChunkWork.Block(x, top + 1, z, Material.PARAPET));
      } else if (top < c.floor || v == -PolygonCastle.PLINTH) {
         out.add(new ChunkWork.Block(x, top, z, Material.STAIR, Material.Shape.STAIRS, (c.front + 2) % 4));
      } else {
         out.add(new ChunkWork.Block(x, top, z, Material.STEP));
      }
   }
}
