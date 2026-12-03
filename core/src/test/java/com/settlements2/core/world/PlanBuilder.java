/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Castles v2, building the redrawn plans (B3 on): a castle's blocks from its {@link CastlePlan} alone (picks "replan" /
 * "build": no old castle geometry mixed in). Plan level 0 is the ground floor's floor block, at `base`.
 *
 * <p>Each floor is read as a grid: every block is a room's (its centre inside the room), else solid (the curtain wall,
 * the towers, the keep's foot), else the arcade, the court, the outer ward, or outside. A room's edge blocks are its
 * walls; where two rooms meet only one of them gives the wall (so every cross wall is one block). Doors are cut where
 * the plan's door spots are, through the wall between the two rooms the door joins (thick walls too, up to 6).
 */
final class PlanBuilder {
   /** What a block of a floor is when no room has it. */
   static final int OUT = 0;
   static final int SOLID = 1;
   static final int ARCADE = 2;
   static final int COURT = 3;
   static final int WARD = 4;
   private static final String[] GROUNDS = {"outside", "solid", "arcade", "court", "ward"};
   /** The rooms with no shape of their own, and the ground that stands for each. */
   private static final Map<String, String> GRAPH = Map.of("arcade", "arcade", "court", "court", "garden", "court", "ward", "ward", "out", "outside",
      "terrace", "arcade", "terrace-r", "arcade", "terrace2", "arcade", "terrace2-r", "arcade", "balcony", "arcade");
   /** A tower stands this much over the curtain it is on. */
   static final int TOWER_OVER = 6;

   final CastlePlan p;
   final int base;
   final int x0;
   final int z0;
   final int w;
   final int d;
   final Map<Long, ChunkWork.Block> blocks = new LinkedHashMap<>();
   /** Notes on what was not built as planned (a door with no wall to go through...). */
   final List<String> faults = new ArrayList<>();
   /** The court's garden, once built, and the bailey's (a castle's: 1d.6). */
   PlanGarden garden;
   PlanGarden wardGarden;
   /** The doors' sides in rooms that no walk from the gate reaches (`PlanStairs.reach`): a fault once B4c builds the terraces. */
   final List<String> unreached = new ArrayList<>();
   /** Each floor's grid, by its key. */
   final Map<String, Floor> grids = new LinkedHashMap<>();
   /** The cells each side of every built door, key(x, floor layer, z): no stair may take them. */
   final java.util.Set<Long> aprons = new java.util.HashSet<>();
   final List<int[]> apronCells = new ArrayList<>();
   /** The stairs, once laid. */
   PlanStairs stairs;
   /** The drums' ways in and the walks' flights, once laid. */
   PlanTowers towers;
   /** The outermost curtain's gallery and machicolations (0z.25, 1a.49), laid after the drums. */
   PlanFaces faces;
   /** The furniture and lights, once laid. */
   PlanFurnish furnish;
   /** The roofs, once laid (B8). */
   PlanRoofs roofs;
   /** The roofs' pitch and roofing (B8; the climates' to come). */
   int pitch = PlanRoofs.PITCH;
   /** The climate the castle is built for: only its roofs and palette change (picks "replan"). */
   Style.Climate climate = Style.Climate.TEMPERATE;
   /** Each drum tower's flat top (absolute), by its shape, as `tops` made it. */
   final Map<CastlePlan.Shape, Integer> rims = new LinkedHashMap<>();
   Material roofing = Material.ROOF_TILE;
   /** The flags' colour: the export's lord colour, which the world turns into the settlement's (B9). */
   int lord = Castles.EXPORT_LORD;
   /** The entities the furniture sets (armour stands; paintings and frames to come), for the export to write (B9). */
   final List<ChunkWork.Thing> things = new ArrayList<>();
   /** The rooms' name boards (the 28th list's 0z.7), for the export to write. */
   final List<ChunkWork.Board> boards = new ArrayList<>();
   /** A house's wall round it (the fortified mansion, picks "mansion_fortified_wall"), when asked for; laid last. */
   boolean fortified;
   PlanFort fort;

   PlanBuilder(CastlePlan p, int base) {
      this.p = p;
      this.base = base;
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CastlePlan.Ring r : p.rings) {
         for (double[] q : r.outer()) {
            b[0] = Math.min(b[0], q[0]);
            b[1] = Math.min(b[1], q[1]);
            b[2] = Math.max(b[2], q[0]);
            b[3] = Math.max(b[3], q[1]);
         }
      }
      for (CastlePlan.Room r : p.rooms) {
         if (!r.graph()) {
            double[] rb = r.bounds();
            b[0] = Math.min(b[0], rb[0]);
            b[1] = Math.min(b[1], rb[1]);
            b[2] = Math.max(b[2], rb[2]);
            b[3] = Math.max(b[3], rb[3]);
         }
      }
      this.x0 = (int)Math.floor(b[0]) - 12;
      this.z0 = (int)Math.floor(b[1]) - 12;
      this.w = (int)Math.ceil(b[2]) + 12 - this.x0;
      this.d = (int)Math.ceil(b[3]) + 12 - this.z0;
   }

   /**
    * The castle for a climate (B8e; picks "B8 roofs", PN-3, PN-9): cold lands' roofs twice as steep, of slate (a capital's
    * copper); hot lands' flat behind battlements, terracotta over the lookouts; temperate ones' tile (each castle its own
    * tone in the world, `ChunkLayout.roofed`).
    */
   PlanBuilder climate(Style.Climate c) {
      this.climate = c;
      this.pitch = c == Style.Climate.COLD ? PlanRoofs.COLD : PlanRoofs.PITCH;
      this.roofing = c == Style.Climate.HOT ? Material.ROOF_TERRACOTTA
         : c == Style.Climate.COLD ? (this.p.key.equals("capital") ? Material.ROOF_COPPER : Material.ROOF_DARK) : Material.ROOF_TILE;
      return this;
   }

   /** A house with its wall round it (`PlanFort`). */
   PlanBuilder fortified(boolean f) {
      this.fortified = f;
      return this;
   }

   /** One floor's grid: who has each block. */
   final class Floor {
      final String key;
      final int level;
      /** The room's index + 1, or 0. */
      final int[] room;
      /** The ground where no room is: OUT, SOLID, ARCADE, COURT, WARD. */
      final int[] ground;
      /** A room's wall block. */
      final boolean[] wall;
      final List<CastlePlan.Room> rooms;

      Floor(String key) {
         this.key = key;
         this.level = PlanBuilder.this.p.levels.getOrDefault(key, 0);
         int n = PlanBuilder.this.w * PlanBuilder.this.d;
         this.room = new int[n];
         this.ground = new int[n];
         this.wall = new boolean[n];
         // (A room open to below, the upper part of a hall, gives its walls but no floor; space kept for an Extra is not built.)
         this.rooms = PlanBuilder.this.p.on(key).stream().filter(r -> !r.graph() && !r.status().equals("extra")).toList();
         for (CastlePlan.Shape s : PlanBuilder.this.p.shapes) {
            if (!s.floor().equals(key)) {
               continue;
            }
            int g = switch (s.kind()) {
               case "wall", "tower", "keep" -> SOLID;
               case "arcade" -> ARCADE;
               case "garden" -> COURT;
               case "ward" -> WARD;
               default -> -1;
            };
            if (g < 0) {
               continue;
            }
            // (Solid shapes over the open grounds; a ring of two outlines is the first less the second.)
            for (int i = 0; i < n; i++) {
               double px = PlanBuilder.this.x0 + i % PlanBuilder.this.w + 0.5;
               double pz = PlanBuilder.this.z0 + i / PlanBuilder.this.w + 0.5;
               boolean in;
               if (s.circle() != null) {
                  in = Math.hypot(px - s.circle()[0], pz - s.circle()[1]) <= s.circle()[2];
               } else if (s.kind().equals("keep")) {
                  // (The keep tower: its square and the blocks standing out at its corners, all solid.)
                  in = s.polys().stream().anyMatch(q -> CastlePlan.inside(q, px, pz));
               } else {
                  in = CastlePlan.inside(s.polys().get(0), px, pz);
                  for (int q = 1; q < s.polys().size() && in; q++) {
                     in = !CastlePlan.inside(s.polys().get(q), px, pz);
                  }
               }
               if (in && (this.ground[i] != SOLID || g == SOLID)) {
                  this.ground[i] = g;
               }
            }
         }
         for (int r = 0; r < this.rooms.size(); r++) {
            // (A yard leaves the solid alone: the roof gardens round the keep's corner buttresses.)
            boolean yard = this.rooms.get(r).status().equals("yard");
            for (int[] b : this.rooms.get(r).blocks()) {
               int i = PlanBuilder.this.index(b[0], b[1]);
               if (i >= 0 && this.room[i] == 0 && !(yard && this.ground[i] == SOLID)) {
                  this.room[i] = r + 1;
               }
            }
         }
         // A room's edge is its wall where its neighbour is open ground or a room before it in the list (one wall between two rooms).
         for (int i = 0; i < n; i++) {
            int r = this.room[i];
            if (r == 0) {
               continue;
            }
            int x = i % PlanBuilder.this.w;
            int z = i / PlanBuilder.this.w;
            for (int[] s : SIDES) {
               int j = PlanBuilder.this.index(PlanBuilder.this.x0 + x + s[0], PlanBuilder.this.z0 + z + s[1]);
               if (j < 0) {
                  this.wall[i] = true;
                  break;
               }
               int o = this.room[j];
               if (o == 0 && this.ground[j] != SOLID || o != 0 && o != r && this.owns(r, o)) {
                  this.wall[i] = true;
                  break;
               }
            }
         }
      }

      /**
       * Whether room r (index + 1) gives the wall it shares with room o: a room before a way (so a corridor or a stair
       * keeps its whole width), else the later of the two; never a yard, which builds no walls.
       */
      boolean owns(int r, int o) {
         boolean yr = this.rooms.get(r - 1).status().equals("yard");
         boolean yo = this.rooms.get(o - 1).status().equals("yard");
         if (yr != yo) {
            return yo;
         }
         boolean wr = this.rooms.get(r - 1).status().equals("pass");
         boolean wo = this.rooms.get(o - 1).status().equals("pass");
         return wr != wo ? wo : o < r;
      }

      /** What stands at a block for a door's ends: a room's id, else its ground's name. */
      String region(int i) {
         return this.room[i] != 0 ? this.rooms.get(this.room[i] - 1).id() : GROUNDS[this.ground[i]];
      }

      /** Whether a block is under the open sky: open ground, or a yard (the roof gardens). */
      boolean air(int i) {
         return this.room[i] == 0 ? this.ground[i] != SOLID : this.rooms.get(this.room[i] - 1).status().equals("yard");
      }

      boolean solid(int i) {
         return this.room[i] != 0 ? this.wall[i] : this.ground[i] == SOLID;
      }
   }

   static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

   int index(int x, int z) {
      int i = x - this.x0;
      int k = z - this.z0;
      return i < 0 || k < 0 || i >= this.w || k >= this.d ? -1 : k * this.w + i;
   }

   /** Whether (x, z) is a room's wall on floor f. */
   private boolean wallCell(Floor f, int x, int z) {
      int i = this.index(x, z);
      return i >= 0 && f.room[i] != 0 && f.wall[i];
   }

   void put(int x, int y, int z, Material m) {
      this.put(new ChunkWork.Block(x, y, z, m));
   }

   void put(ChunkWork.Block b) {
      this.blocks.put(key(b.x(), b.y(), b.z()), b);
   }

   /** Whether nothing stands at (x, y, z) but air. */
   private boolean clearAt(int x, int y, int z) {
      Material m = this.at(x, y, z);
      return m == null || m == Material.AIR;
   }

   Material at(int x, int y, int z) {
      ChunkWork.Block b = this.blocks.get(key(x, y, z));
      return b == null ? null : b.material();
   }

   static long key(int x, int y, int z) {
      return ((long)x & 0x3ffffff) << 38 | ((long)y & 0xfff) << 26 | (long)z & 0x3ffffff;
   }

   /** The floors in building order, lowest first. */
   static final String[] FLOORS = {"B2", "B1", "G", "F1", "F2", "R", "K"};

   /** This plan's floors, lowest first: the castles' FLOORS, a house's (the mansion's) its own levels. */
   String[] floors() {
      return this.p.house() ? this.p.floors() : FLOORS;
   }

   /**
    * The whole castle (B4): the ground, the walls and towers to their tops (from the ground floor's grid), the keep tower
    * from the palace block's roof to its lookout, then every floor's rooms: a floor block at its level (none where it is
    * open to below), its walls to its height, a flat top where no room stands over it (the roofs come later), its doors.
    * A house (the nobles' mansion, 0w.25) the same, less what only a castle has (the keep, the arcade, the bridges, the
    * curtain's tops and gate fronts, the drums and walks, the flags, the court's garden): its court paved.
    */
   PlanBuilder build() {
      Map<String, Floor> grids = this.grids;
      boolean house = this.p.house();
      for (String key : this.floors()) {
         grids.put(key, new Floor(key));
      }
      Floor g = grids.get("G");
      int y = this.base;
      int curtain = this.p.rings.stream().mapToInt(CastlePlan.Ring::height).max().orElse(16);
      for (int i = 0; i < g.room.length; i++) {
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         this.put(x, y - 1, z, Material.FILL);
         if (g.room[i] != 0) {
            continue;
         }
         switch (g.ground[i]) {
            case SOLID -> {
               int top = y + this.solidTop(x, z, curtain);
               for (int k = 0; k < top - y; k++) {
                  this.put(x, y + k, z, Material.WALL);
               }
            }
            case ARCADE -> this.put(x, y, z, Material.PAVING);
            case COURT -> this.put(x, y, z, Material.GRASS);
            default -> this.put(x, y, z, Material.GRASS);
         }
      }
      Floor k = grids.get("K");
      for (int i = 0; k != null && i < k.room.length; i++) {
         if (k.room[i] == 0 && k.ground[i] == SOLID) {
            // (The keep tower's solid to its lookout; a wall ring on K, the city's long gallery's, only to its own top: it
            // stood to the lookout and hid the gallery's roof, the user's "why is there a wall here".)
            int x = this.x0 + i % this.w;
            int z = this.z0 + i / this.w;
            int last = this.wallTopK(x, z) > 0 ? this.wallTopK(x, z) - 1 : this.p.keep.lookout();
            for (int t = this.p.keep.tower(); t <= last; t++) {
               this.put(x, y + t, z, Material.WALL);
            }
         }
      }
      for (Floor f : grids.values()) {
         this.rooms(f, grids.values());
         this.doors(f);
      }
      if (!house) {
         this.arcade();
         this.bridges();
         this.royalRail();
      } else {
         this.courtArcade();
      }
      this.roofs = new PlanRoofs(this);
      if (!house) {
         this.tops();
         this.gateFronts();
      }
      this.roofs.lay(this.pitch, this.roofing, Material.ROOF_TRIM);
      if (!house) {
         this.roofs.towers(this.pitch, this.roofing, Material.ROOF_TRIM);
      }
      this.roofs.dormers(this.pitch, this.roofing, Material.ROOF_TRIM);
      this.galleries();
      // The stairs after every floor (a floor laid later would close their openings), then the walk checks.
      this.stairs = new PlanStairs(this);
      this.stairs.lay();
      // (The flags after the stairs: the keep's flies from its stair-head room's ridge, 0z.18.)
      if (!house) {
         this.roofs.flags(this.lord);
      }
      this.boxes();
      this.windows();
      if (house) {
         this.lookouts();
         this.keepTops();
      }
      this.vaults();
      // The drums' doors, ladders and floors and the walks' flights (the 28th list's 0z.23, 0z.24), before the furniture
      // keeps clear of their doors.
      if (!house) {
         this.towers = new PlanTowers(this);
         this.towers.lay();
         this.faults.addAll(this.towers.faults);
         this.faces = new PlanFaces(this);
         this.faces.lay();
      }
      this.furnish = new PlanFurnish(this);
      this.furnish.lay();
      this.faults.addAll(this.furnish.faults);
      // (The court's garden after the furniture, on the grass left open, 0z.19; a house's its own, MF-11.)
      this.garden = new PlanGarden(this);
      this.garden.lay();
      this.faults.addAll(this.garden.faults);
      if (!house) {
         // (The castle's paths from its doors first, 1b.14: the bailey's garden would take their grass.)
         this.paths();
         // (And the bailey's open grass a garden too, the capital's kitchen garden's ground in it, the 32nd list's 1d.5/1d.6.)
         this.wardGarden = new PlanGarden(this, true);
         this.wardGarden.lay();
         this.faults.addAll(this.wardGarden.faults);
      }
      if (house) {
         this.seal();
      }
      this.boards();
      if (house) {
         this.framing();
         this.balconies();
      } else if (this.climate != Style.Climate.HOT) {
         // (A castle half-timbered over its two stone floors, as the market towns' and towns' (the user's pick of 2026-11-05,
         // "B: All upper storeys", scope "All castles"); its drums framed by PlanTowers, its keep tower like the rest (1e.7), hot lands' castles all stone.)
         this.framing();
      }
      if (!house) {
         // (After the windows, the furniture and the frame, which would fill it again or hang things on it.)
         this.openCorridors();
      }
      if (house && this.fortified) {
         // (The house's last wall blocks each way: its rooms' far edges.)
         double[] hb = {-Double.MAX_VALUE, -Double.MAX_VALUE};
         for (CastlePlan.Room r : this.p.rooms) {
            if (r.poly() != null && !r.graph()) {
               hb[0] = Math.max(hb[0], r.bounds()[2]);
               hb[1] = Math.max(hb[1], r.bounds()[3]);
            }
         }
         this.fort = new PlanFort(this, (int)Math.ceil(hb[0]) - 1, (int)Math.ceil(hb[1]) - 1);
         this.fort.lay();
      }
      // (A house's paths (a castle's were laid before its bailey's garden, 1b.14, "paths and real gate doors").)
      if (house) {
         this.paths();
      }
      if (house && this.fort != null) {
         this.fort.garden();
      }
      if (!house) {
         this.shutGates();
      }
      this.faults.addAll(this.stairs.walks());
      this.unreached.addAll(this.stairs.reach());
      this.faults.addAll(this.unreached.stream().map(u -> "unreached: " + u).toList());
      for (int[] a : this.apronCells) {
         Material under = this.at(a[0], a[1], a[2]);
         boolean clear = this.passable(a[0], a[1] + 1, a[2]) && this.passable(a[0], a[1] + 2, a[2]);
         if (a[3] == 0 && a[1] == this.base) {
            continue;
         }
         if (under == null || under == Material.AIR || !clear) {
            this.faults.add("a door's way blocked at " + a[0] + " " + a[1] + " " + a[2]);
         }
      }
      return this;
   }

   /**
    * The arcade (B4c): along its open sides the old castles' court arcade (the user's pick CR-62): a pier every fourth
    * block, arches between them (upturned-stair haunches, a dark lintel, a lantern under each crown), no pier or haunch
    * before a door; the terrace's paving on top at the first floor's level, a parapet round its open edges. Where the
    * plan has an upper terrace (picks "upper arcade"), a second tier the same over the first: the first floor's terrace
    * a covered gallery, its parapet between the piers, the upper terrace's paving on its roof.
    */
   private void arcade() {
      Floor g = this.grids.get("G");
      Floor f1 = this.grids.get("F1");
      Floor f2 = this.grids.get("F2");
      double[][] front = this.p.shapes.stream().filter(sh -> sh.floor().equals("G") && sh.kind().equals("arcade") && sh.polys().size() > 1)
         .map(sh -> sh.polys().get(1)).findFirst().orElse(new double[0][]);
      int top = this.level("terrace", 8);
      int top2 = this.p.by.containsKey("terrace2") ? this.level("terrace2", 16) : -1;
      for (int i = 0; i < g.room.length; i++) {
         if (g.room[i] != 0 || g.ground[i] != ARCADE) {
            continue;
         }
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         boolean open = false;
         for (int[] s : SIDES) {
            int j = this.index(x + s[0], z + s[1]);
            open |= j < 0 || g.room[j] == 0 && g.ground[j] != ARCADE && g.ground[j] != SOLID;
         }
         // (Along the court's side nearest it: piers every fourth block from the side's middle and at its corners.)
         double[] at = this.along(front, x + 0.5, z + 0.5);
         int a = Math.floorMod((int)Math.round(at[0] - at[1] / 2), 4);
         boolean corner = at[0] < 1.0 || at[1] - at[0] < 1.0;
         int fwd = PlanBuilder.facing((int)Math.round(at[2]), (int)Math.round(at[3]));
         if (open) {
            this.tier(x, z, this.base, top, a, corner, fwd);
         }
         if (f1.room[i] == 0) {
            this.terrace(f1, x, z, top);
            if (open && top2 > 0 && f2.ground[i] == ARCADE) {
               this.tier(x, z, top, top2, a, corner, fwd);
            }
         }
         if (top2 > 0 && f2.room[i] == 0 && f2.ground[i] == ARCADE) {
            if (f1.room[i] != 0) {
               // (Over a bridge's roof: filled up to the paving.)
               for (int y = this.base + f1.rooms.get(f1.room[i] - 1).y0() + f1.rooms.get(f1.room[i] - 1).h(); y < top2; y++) {
                  this.put(x, y, z, Material.WALL);
               }
            }
            this.terrace(f2, x, z, top2);
         }
      }
   }

   /**
    * A house's court arcade (the user, 2026-11-03, MF-12: "arcades in the court like the castles'"): the first floor's
    * open galleries round the court (its yard rooms over the court's ground) stand on the castles' arcade (tier()): a pier
    * every fourth block from each side's middle and at its corners, arches between, a dark lintel, a lantern under each
    * crown, none before a door; the gallery paved over it, a parapet along its open edge but on a door's way.
    */
   private void courtArcade() {
      Floor g = this.grids.get("G");
      Floor f1 = this.grids.get("F1");
      List<int[]> front = new ArrayList<>();
      int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (int i = 0; f1 != null && i < f1.room.length; i++) {
         if (f1.room[i] == 0 || g.room[i] != 0 || g.ground[i] != COURT || !f1.rooms.get(f1.room[i] - 1).status().equals("yard")) {
            continue;
         }
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         int top = this.base + f1.rooms.get(f1.room[i] - 1).y0();
         this.put(x, top, z, Material.PAVING);
         // (Open court beside it, or at a corner only across it.)
         boolean open = false;
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               int j = this.index(x + dx, z + dz);
               open |= j >= 0 && f1.room[j] == 0 && g.room[j] == 0 && g.ground[j] == COURT;
            }
         }
         if (open) {
            front.add(new int[]{x, z, top});
            box = new int[]{Math.min(box[0], x), Math.min(box[1], z), Math.max(box[2], x), Math.max(box[3], z)};
         }
      }
      // (The arcade's front: the box its blocks fill, along whose sides the piers are counted.)
      double[][] poly = {{box[0], box[1]}, {box[2] + 1, box[1]}, {box[2] + 1, box[3] + 1}, {box[0], box[3] + 1}};
      for (int[] c : front) {
         double[] at = this.along(poly, c[0] + 0.5, c[1] + 0.5);
         int a = Math.floorMod((int)Math.round(at[0] - at[1] / 2), 4);
         boolean corner = at[0] < 1.0 || at[1] - at[0] < 1.0;
         this.tier(c[0], c[1], this.base, c[2], a, corner, PlanBuilder.facing((int)Math.round(at[2]), (int)Math.round(at[3])));
         if (!this.aprons.contains(key(c[0], c[2], c[1]))) {
            this.put(c[0], c[2] + 1, c[1], Material.PARAPET);
         }
      }
   }

   /** A floor's level over the plan's base: a graph room's (the terraces), else the fallback. */
   private int level(String id, int or) {
      CastlePlan.Room r = this.p.by.get(id);
      return this.base + (r == null ? or : r.y0());
   }

   /** One tier of the arcade's front at (x, z), its floor at `floor` and its roof's paving at `roof`. */
   private void tier(int x, int z, int floor, int roof, int a, boolean corner, int fwd) {
      boolean apron = false;
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            apron |= this.aprons.contains(key(x + dx, floor, z + dz));
         }
      }
      this.put(x, roof - 1, z, Material.WALL_DARK);
      if ((a == 0 || corner) && !apron) {
         for (int y = floor + 1; y < roof - 1; y++) {
            this.put(x, y, z, Material.WALL);
         }
      } else if ((a == 1 || a == 3) && !apron) {
         this.put(new ChunkWork.Block(x, roof - 2, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, a == 1 ? (fwd + 2) % 4 : fwd));
      } else if (a == 2) {
         this.put(new ChunkWork.Block(x, roof - 2, z, Material.LANTERN_HANGING));
      }
   }

   /** A terrace block on a floor's grid at (x, z): paving at `top`, a parapet on it at the open edges (not by a door). */
   private void terrace(Floor f, int x, int z, int top) {
      this.put(x, top, z, Material.PAVING);
      boolean edge = false;
      for (int[] sd : SIDES) {
         int j = this.index(x + sd[0], z + sd[1]);
         edge |= j < 0 || f.room[j] == 0 && f.ground[j] != ARCADE && f.ground[j] != SOLID;
      }
      boolean door = false;
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            door |= this.aprons.contains(key(x + dx, top, z + dz));
         }
      }
      if (edge && !door) {
         this.put(x, top + 1, z, Material.PARAPET);
      }
   }

   /**
    * Where a spot lies along the side of a closed outline nearest it: {distance along the side from its first corner,
    * the side's length, the side's direction x, z snapped to the nearer axis}.
    */
   private double[] along(double[][] poly, double px, double pz) {
      double best = Double.MAX_VALUE;
      double[] out = {0.0, 1.0, 1.0, 0.0};
      for (int i = 0; i < poly.length; i++) {
         double[] a = poly[i];
         double[] b = poly[(i + 1) % poly.length];
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double len = Math.hypot(dx, dz);
         double t = Math.max(0.0, Math.min(len, ((px - a[0]) * dx + (pz - a[1]) * dz) / len));
         double dd = Math.hypot(a[0] + dx * t / len - px, a[1] + dz * t / len - pz);
         if (dd < best) {
            best = dd;
            boolean xs = Math.abs(dx) >= Math.abs(dz);
            out = new double[]{t, len, xs ? Math.signum(dx) : 0.0, xs ? 0.0 : Math.signum(dz)};
         }
      }
      return out;
   }

   static int facing(int dx, int dz) {
      return dx > 0 ? 1 : dx < 0 ? 3 : dz > 0 ? 2 : 0;
   }

   /**
    * The bridges (B4c): where one crosses the terrace an archway through both its side walls so the terrace runs on (the
    * user's pick, "Arches through"), but only into the bridge's own zone: a royal bridge stays closed to the common
    * terrace and a common one to the royal terrace, which end against it (picks "bridge archways zones"); over the court it stands on arches like the arcade's: piers in its side walls' lines
    * every fourth block along it, upturned-stair haunches, a dark lintel and a lantern between.
    */
   private void bridges() {
      Floor g = this.grids.get("G");
      Floor f1 = this.grids.get("F1");
      List<double[][]> royal = this.p.shapes.stream().filter(sh -> sh.floor().equals("F1") && sh.kind().equals("royalarc")).flatMap(sh -> sh.polys().stream()).toList();
      for (CastlePlan.Room r : f1.rooms) {
         if (!r.id().endsWith("bridge")) {
            continue;
         }
         int ri = f1.rooms.indexOf(r) + 1;
         boolean mine = r.zone().equals("royal");
         int top = this.base + r.y0();
         double[] bb = r.bounds();
         boolean ax = bb[2] - bb[0] >= bb[3] - bb[1];
         for (int[] c : r.blocks()) {
            int i = this.index(c[0], c[1]);
            if (i < 0 || f1.room[i] != ri || g.room[i] != 0) {
               continue;
            }
            if (g.ground[i] == ARCADE && f1.wall[i]) {
               // (Through the wall, but for the cell on the court's edge, the terrace parapet's line: 3 high, 2 at its ends.)
               boolean edge = false;
               int run = 0;
               for (int[] sd : SIDES) {
                  int j = this.index(c[0] + sd[0], c[1] + sd[1]);
                  edge |= j < 0 || g.room[j] == 0 && g.ground[j] != ARCADE && g.ground[j] != SOLID;
                  if (j >= 0 && f1.room[j] == ri && f1.wall[j] && g.ground[j] == ARCADE) {
                     run++;
                  }
               }
               boolean side = false;
               for (int[] sd : SIDES) {
                  int j = this.index(c[0] + sd[0], c[1] + sd[1]);
                  double px = c[0] + sd[0] + 0.5;
                  double pz = c[1] + sd[1] + 0.5;
                  side |= j >= 0 && f1.room[j] == 0 && g.ground[j] == ARCADE && royal.stream().anyMatch(q -> CastlePlan.inside(q, px, pz)) == mine;
               }
               if (!edge && side) {
                  for (int y = top + 1; y <= top + (run >= 2 ? 3 : 2); y++) {
                     this.put(c[0], y, c[1], Material.AIR);
                  }
               }
            } else if (g.ground[i] != ARCADE && g.ground[i] != SOLID && f1.wall[i]) {
               int a = Math.floorMod(ax ? c[0] : c[1], 4);
               int fwd = ax ? 1 : 2;
               this.put(c[0], top - 1, c[1], Material.WALL_DARK);
               if (a == 0) {
                  for (int y = this.base + 1; y < top - 1; y++) {
                     this.put(c[0], y, c[1], Material.WALL);
                  }
               } else if (a == 1 || a == 3) {
                  this.put(new ChunkWork.Block(c[0], top - 2, c[1], Material.WALL_DARK, Material.Shape.STAIRS_TOP, a == 1 ? (fwd + 2) % 4 : fwd));
               } else {
                  this.put(new ChunkWork.Block(c[0], top - 2, c[1], Material.LANTERN_HANGING));
               }
            }
         }
      }
   }

   /**
    * The royal terraces railed off from the common ones, on each terrace floor: a parapet on its cells beside the common
    * terrace's, and in each run of it across the way a gate in its middle (the 30th list's 1b.5, "fences blocking the way on
    * arcade": the rail had shut the walk round the court from parapet to wall).
    */
   private void royalRail() {
      this.royalRail("F1", this.level("terrace", 8));
      if (this.p.by.containsKey("terrace2")) {
         this.royalRail("F2", this.level("terrace2", 16));
      }
   }

   private void royalRail(String key, int top) {
      Floor f1 = this.grids.get(key);
      List<double[][]> royal = this.p.shapes.stream().filter(sh -> sh.floor().equals(key) && sh.kind().equals("royalarc")).flatMap(sh -> sh.polys().stream()).toList();
      java.util.function.BiPredicate<Integer, Integer> isRoyal = (x, z) -> royal.stream().anyMatch(q -> CastlePlan.inside(q, x + 0.5, z + 0.5));
      Map<Long, Integer> rails = new HashMap<>();
      for (int i = 0; i < f1.room.length; i++) {
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         if (f1.room[i] != 0 || f1.ground[i] != ARCADE || !isRoyal.test(x, z)) {
            continue;
         }
         for (int[] sd : SIDES) {
            int j = this.index(x + sd[0], z + sd[1]);
            if (j >= 0 && f1.room[j] == 0 && f1.ground[j] == ARCADE && !isRoyal.test(x + sd[0], z + sd[1])) {
               // (Before a door the rail steps onto the common side.)
               boolean door = this.aprons.contains(key(x, top, z));
               if (!door || !this.aprons.contains(key(x + sd[0], top, z + sd[1]))) {
                  this.put(door ? x + sd[0] : x, top + 1, door ? z + sd[1] : z, Material.PARAPET);
                  rails.put(((long)(door ? x + sd[0] : x) << 32) ^ ((door ? z + sd[1] : z) & 0xffffffffL), PlanBuilder.facing(sd[0], sd[1]));
               }
            }
         }
      }

      // (Each run of the rail, its blocks side by side: a gate in its middle, facing the way through.)
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (Map.Entry<Long, Integer> e : rails.entrySet()) {
         if (!seen.add(e.getKey())) {
            continue;
         }

         List<Long> run = new ArrayList<>(List.of(e.getKey()));
         for (int n = 0; n < run.size(); n++) {
            int rx = (int)(run.get(n) >> 32);
            int rz = (int)(long)run.get(n);
            for (int[] sd : SIDES) {
               long k = ((long)(rx + sd[0]) << 32) ^ ((rz + sd[1]) & 0xffffffffL);
               if (rails.containsKey(k) && seen.add(k)) {
                  run.add(k);
               }
            }
         }

         if (run.size() < 2) {
            continue;
         }

         // (The one nearest the middle with the terrace clear before and behind it: not into the court's parapet nor over the court.)
         run.sort(java.util.Comparator.comparingInt((Long k) -> (int)(k >> 32)).thenComparingInt(k -> (int)(long)k));
         int[] order = java.util.stream.IntStream.range(0, run.size()).boxed().sorted(java.util.Comparator.comparingInt(n -> Math.abs(2 * n - (run.size() - 1))))
            .mapToInt(Integer::intValue).toArray();
         for (int n : order) {
            long k = run.get(n);
            int gx = (int)(k >> 32);
            int gz = (int)k;
            int[] w = SIDES[0];
            for (int[] sd : SIDES) {
               w = PlanBuilder.facing(sd[0], sd[1]) == rails.get(k) ? sd : w;
            }

            if (this.clearAt(gx + w[0], top + 1, gz + w[1]) && this.clearAt(gx - w[0], top + 1, gz - w[1]) && !this.clearAt(gx + w[0], top, gz + w[1])
               && !this.clearAt(gx - w[0], top, gz - w[1])) {
               this.put(new ChunkWork.Block(gx, top + 1, gz, Material.BALCONY_GATE, Material.Shape.FULL, rails.get(k)));
               break;
            }
         }
      }
   }

   /**
    * The towers' tops and the keep's (B4c): each drum's top made a flat platform at its rim's height with a parapet and
    * merlons on every other block round its rim (the battlements in the darker stone, the user's CR-73); the keep's
    * lookout the same round its walls, solid between the merlons (no windows on the lookout, the user's rule).
    */
   private void tops() {
      for (CastlePlan.Shape sh : this.p.shapes) {
         if (!sh.floor().equals("G") || !sh.kind().equals("tower") || sh.circle() == null) {
            continue;
         }
         double[] c = sh.circle();
         List<int[]> cells = new ArrayList<>();
         int rim = this.base;
         for (int x = (int)Math.floor(c[0] - c[2]) - 1; x <= (int)Math.ceil(c[0] + c[2]) + 1; x++) {
            for (int z = (int)Math.floor(c[1] - c[2]) - 1; z <= (int)Math.ceil(c[1] + c[2]) + 1; z++) {
               if (Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]) <= c[2] && this.index(x, z) >= 0) {
                  int h = this.height(x, z);
                  cells.add(new int[]{x, z, h});
                  rim = Math.max(rim, h);
               }
            }
         }
         // (Raised 2 over the ridge of every roof beside it: picks "B8 roofs".)
         rim = Math.max(rim, this.roofs.towerTop(c));
         this.rims.put(sh, rim);
         for (int[] q : cells) {
            for (int y = q[2] + 1; y <= rim; y++) {
               this.put(q[0], y, q[1], Material.WALL);
            }
            this.battlement(q[0], q[1], rim, Math.hypot(q[0] + 0.5 - c[0], q[1] + 0.5 - c[1]) > c[2] - 1.0);
         }
      }
      Floor k = this.grids.get("K");
      int look = this.base + this.p.keep.lookout();
      for (int i = 0; i < k.room.length; i++) {
         if (k.room[i] != 0 || k.ground[i] != SOLID) {
            continue;
         }
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         // (Not on a wall ring of K's own, which stops at its top under the gallery's roof.)
         if (this.wallTopK(x, z) > 0) {
            continue;
         }
         boolean out = false;
         for (int[] sd : SIDES) {
            int j = this.index(x + sd[0], z + sd[1]);
            out |= j < 0 || k.air(j);
         }
         this.battlement(x, z, look, out);
      }
   }

   /**
    * The wall between a gate's two drum towers (the user's 28th list, 0z.22, "there are holes on rooms above the main
    * archways"): the gap between the drums stood open from the ground to their tops, the rooms over the gate seen through
    * it. Now walled from over the gate's opening to the drums' tops, with a parapet where it stands over lower ground.
    */
   private void gateFronts() {
      Floor g = this.grids.get("G");
      List<CastlePlan.Shape> drums = this.p.shapes.stream().filter(sh -> sh.floor().equals("G") && sh.kind().equals("tower") && sh.circle() != null).toList();
      for (CastlePlan.Door door : this.p.doors) {
         if (!door.kind().equals("gate") || !door.floor().equals("G") || door.pt() == null) {
            continue;
         }
         List<CastlePlan.Shape> two = drums.stream().filter(sh -> Math.hypot(sh.circle()[0] - door.pt()[0], sh.circle()[1] - door.pt()[1]) < 12.0).toList();
         if (two.size() != 2) {
            continue;
         }
         double[] c1 = two.get(0).circle();
         double[] c2 = two.get(1).circle();
         boolean across = Math.abs(c1[0] - c2[0]) >= Math.abs(c1[1] - c2[1]);
         CastlePlan.Room ra = this.p.by.get(door.a());
         int from = this.base + (ra.graph() ? this.p.by.get(door.b()).y0() : ra.y0()) + 5;
         int rim = Math.min(this.rims.getOrDefault(two.get(0), this.base), this.rims.getOrDefault(two.get(1), this.base));
         // (Row by row along the gate's way: the blocks between the last of one drum and the first of the other.)
         int lo = (int)Math.floor(Math.min(across ? c1[1] - c1[2] : c1[0] - c1[2], across ? c2[1] - c2[2] : c2[0] - c2[2]));
         int hi = (int)Math.ceil(Math.max(across ? c1[1] + c1[2] : c1[0] + c1[2], across ? c2[1] + c2[2] : c2[0] + c2[2]));
         double[] a = (across ? c1[0] < c2[0] : c1[1] < c2[1]) ? c1 : c2;
         double[] b = a == c1 ? c2 : c1;
         // (Only the rows where the drums stand nearest: the front set back between them, as at a real twin-towered gate,
         // not a flat face out to their fronts.)
         List<int[]> rows = new ArrayList<>();
         for (int row = lo; row <= hi; row++) {
            int last = Integer.MIN_VALUE;
            int first = Integer.MAX_VALUE;
            for (int t = (int)Math.floor((across ? a[0] : a[1]) - a[2]) - 1; t <= (int)Math.ceil((across ? b[0] : b[1]) + b[2]) + 1; t++) {
               double px = (across ? t : row) + 0.5;
               double pz = (across ? row : t) + 0.5;
               if (Math.hypot(px - a[0], pz - a[1]) <= a[2]) {
                  last = Math.max(last, t);
               }
               if (Math.hypot(px - b[0], pz - b[1]) <= b[2]) {
                  first = Math.min(first, t);
               }
            }
            if (last != Integer.MIN_VALUE && first != Integer.MAX_VALUE && first - last - 1 >= 1 && first - last - 1 <= 6) {
               rows.add(new int[]{row, last, first});
            }
         }
         int least = rows.stream().mapToInt(q -> q[2] - q[1]).min().orElse(0);
         List<int[]> gap = new ArrayList<>();
         for (int[] q : rows) {
            for (int t = q[1] + 1; t < q[2] && q[2] - q[1] == least; t++) {
               int x = across ? t : q[0];
               int z = across ? q[0] : t;
               int i = this.index(x, z);
               if (i >= 0 && g.room[i] == 0 && g.ground[i] != SOLID) {
                  gap.add(new int[]{x, z});
               }
            }
         }
         java.util.Set<Long> in = new java.util.HashSet<>();
         for (int[] q : gap) {
            in.add(key(q[0], 0, q[1]));
            for (int y = from; y <= rim; y++) {
               if (this.open(q[0], y, q[1])) {
                  this.put(q[0], y, q[1], Material.WALL);
               }
            }
         }
         for (int[] q : gap) {
            boolean over = false;
            for (int[] sd : SIDES) {
               over |= !in.contains(key(q[0] + sd[0], 0, q[1] + sd[1])) && this.height(q[0] + sd[0], q[1] + sd[1]) < rim;
            }
            this.battlement(q[0], q[1], rim, over);
         }
      }
   }

   /**
    * The windows (B5, the user's picks "replan"): in every room's walls to the open air, 1 or 2 blocks thick (never
    * through the curtain), along each side of the room's outline: 2 wide in ordinary rooms, 3 wide with a centre post and
    * an arched head in the halls, the chapel and the royal rooms; a darker stone surround; outside, where the window looks
    * over a drop, a sill under it and shutters beside the 2-wide ones (as on the procedural houses). None by a door, at a
    * room's corners, in the stair shafts or on the keep's lookout; the keep tower's every storey.
    */
   private void windows() {
      // (A house's attics have no windows but the keeps' rooms at the attics' level, under the keeps' upper floors; its
      // lookouts are open all round, `lookouts`.)
      for (String key : this.p.house() ? java.util.Arrays.stream(this.floors()).filter(k -> !k.startsWith("B") && !k.equals("T")).toArray(String[]::new)
         : new String[]{"G", "F1", "F2", "K"}) {
         Floor f = this.grids.get(key);
         for (CastlePlan.Room r : f.rooms) {
            if (r.poly() == null || r.id().startsWith("kst") || r.status().equals("yard") || key.equals("R") && !this.roomOver(r)) {
               continue;
            }
            int ri = f.rooms.indexOf(r) + 1;
            boolean grand = !r.status().equals("pass") && List.of("royal", "state", "church").contains(r.zone());
            int storey = r.id().equals("keep-K") ? this.p.keep.storey() : r.h();
            for (int s0 = 0; s0 + storey <= r.h(); s0 += storey) {
               this.facade(f, r, ri, this.base + r.y0() + s0, storey, grand);
            }
         }
      }
   }

   /** One storey of a room's windows, its floor at `y`, `h` high. */
   private void facade(Floor f, CastlePlan.Room r, int ri, int y, int h, boolean grand) {
      // The room's wall blocks to the open air: {x, z, out x, out z, thickness}, found from its free blocks inward.
      Map<Long, int[]> face = new LinkedHashMap<>();
      java.util.Set<Long> corner = new java.util.HashSet<>();
      // (Over the ground floor, through a ring standing against the room too, 4 thick at most: the ranges' faces out over the
      // inner curtain were blank stone three storeys high, LIST-31 1c.15, "add windows, frames and beams to this plain
      // looking part of the castle". The ground floor keeps the curtain whole.)
      int thick = r.y0() > 0 ? 4 : 2;
      for (int[] c : r.blocks()) {
         int i = this.index(c[0], c[1]);
         if (i < 0 || f.room[i] != ri || f.wall[i]) {
            continue;
         }
         for (int[] sd : SIDES) {
            for (int th = 1; th <= thick; th++) {
               boolean wall = true;
               for (int k = 1; k <= th; k++) {
                  int j = this.index(c[0] + sd[0] * k, c[1] + sd[1] * k);
                  wall &= j >= 0 && (f.room[j] == ri && f.wall[j] || f.room[j] == 0 && f.ground[j] == SOLID);
               }
               int j = this.index(c[0] + sd[0] * (th + 1), c[1] + sd[1] * (th + 1));
               if (!wall || j < 0 || !f.air(j)) {
                  continue;
               }
               int wx = c[0] + sd[0] * th;
               int wz = c[1] + sd[1] * th;
               long kk = key(wx, 0, wz);
               int[] was = face.putIfAbsent(kk, new int[]{wx, wz, sd[0], sd[1], th});
               if (was != null && (was[2] != sd[0] || was[3] != sd[1])) {
                  corner.add(kk);
               }
               break;
            }
         }
      }
      corner.forEach(face::remove);
      // Along each side of the outline: the face blocks nearest it, by their distance along it.
      double[][] poly = r.poly();
      Map<Integer, List<double[]>> sides = new HashMap<>();
      for (int[] c : face.values()) {
         double best = Double.MAX_VALUE;
         int e = -1;
         double t = 0.0;
         for (int k = 0; k < poly.length; k++) {
            double[] a = poly[k];
            double[] b = poly[(k + 1) % poly.length];
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double len = Math.hypot(dx, dz);
            double tt = ((c[0] + 0.5 - a[0]) * dx + (c[1] + 0.5 - a[1]) * dz) / len;
            double dd = Math.abs((c[0] + 0.5 - a[0]) * dz - (c[1] + 0.5 - a[1]) * dx) / len;
            if (tt > -1.0 && tt < len + 1.0 && dd < best) {
               best = dd;
               e = k;
               t = tt;
            }
         }
         if (e >= 0) {
            sides.computeIfAbsent(e, q -> new ArrayList<>()).add(new double[]{t, c[0], c[1], c[2], c[3], c[4]});
         }
      }
      int glassTop = y + (grand ? h - 3 : h / 2);
      for (Map.Entry<Integer, List<double[]>> en : sides.entrySet()) {
         List<double[]> run = en.getValue();
         run.sort((u, v) -> Double.compare(u[0], v[0]));
         double[] a = poly[en.getKey()];
         double[] b = poly[(en.getKey() + 1) % poly.length];
         double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
         int wide = grand ? 3 : 2;
         int gap = grand ? 6 : 5;
         int n = (int)Math.floor((len - 2.0) / gap);
         if (n == 0 && len >= wide + 3) {
            n = 1;
         }
         for (int w = 0; w < n; w++) {
            double tc = len / 2 + (w - (n - 1) / 2.0) * gap;
            this.window(run, tc, wide, y, glassTop);
         }
      }
   }

   /** Whether a block cut through a wall for a window has the open air outside beside it (not the window's own blocks). */
   private boolean bare(int x, int y, int z, Set<Long> mine) {
      for (int[] sd : SIDES) {
         if (!mine.contains(key(x + sd[0], 0, z + sd[1])) && this.outside(x + sd[0], y, z + sd[1])) {
            return true;
         }
      }
      return false;
   }

   /** A window centred at `tc` along a side's run of wall blocks (sorted along it), if the wall is whole there. */
   private void window(List<double[]> run, double tc, int wide, int y, int glassTop) {
      int at = -1;
      double best = Double.MAX_VALUE;
      for (int k = 0; k + wide <= run.size(); k++) {
         double mid = (run.get(k)[0] + run.get(k + wide - 1)[0]) / 2;
         if (Math.abs(mid - tc) < best) {
            best = Math.abs(mid - tc);
            at = k;
         }
      }
      // (One whole wall block either side of it on the same run, the window's blocks next to each other.)
      if (at < 1 || at + wide >= run.size() || best > 1.0) {
         return;
      }
      List<double[]> win = run.subList(at, at + wide);
      for (int k = at - 1; k <= at + wide; k++) {
         double[] c = run.get(k);
         if (k > at - 1 && Math.abs(c[1] - run.get(k - 1)[1]) + Math.abs(c[2] - run.get(k - 1)[2]) > 2) {
            return;
         }
         for (int yy = y + 1; yy <= glassTop + 1; yy++) {
            for (int th = 0; th < (int)c[5]; th++) {
               Material m = this.at((int)c[1] - (int)c[3] * th, yy, (int)c[2] - (int)c[4] * th);
               if (m != Material.WALL && m != Material.WALL_DARK) {
                  return;
               }
            }
            Material o = this.at((int)c[1] + (int)c[3], yy, (int)c[2] + (int)c[4]);
            if (k >= at && k < at + wide && yy >= y + 2 && o != null && o != Material.AIR) {
               return;
            }
         }
      }
      // (No glass behind a ladder: a ladder holds on a whole block only, on glass its rungs drop off; the user, 2026-11-03:
      // "the keep ladder is missing wer there is a window glass".) The capital castles had the same (ladders by windows at
      // y65), fixed too (the user's pick "Fix now", 2026-11-03).
      for (double[] c : win) {
         int ix = (int)c[1] - (int)c[3] * (int)c[5];
         int iz = (int)c[2] - (int)c[4] * (int)c[5];
         for (int yy = y + 1; yy <= glassTop + 2; yy++) {
            if (this.at(ix, yy, iz) == Material.LADDER) {
               return;
            }
         }
      }
      boolean straight = true;
      for (double[] c : win) {
         straight &= c[3] == win.get(0)[3] && c[4] == win.get(0)[4] && (c[3] == 0 ? c[2] : c[1]) == (win.get(0)[3] == 0 ? win.get(0)[2] : win.get(0)[1]);
      }
      boolean arched = wide == 3 && straight;
      int head = glassTop + (arched ? 1 : 0);
      // (Its blocks, the face's and those cut through the wall behind them: a cut block beside the open air past them is
      // glazed, not left open. On a slanted wall the faces step, and a cut block stood open to the outside beside the next
      // block's step, the user's 32nd list, 1d.2, "no glass on diagonal blocks".)
      Set<Long> mine = new HashSet<>();
      for (double[] c : win) {
         for (int d = 0; d < (int)c[5]; d++) {
            mine.add(key((int)c[1] - (int)c[3] * d, 0, (int)c[2] - (int)c[4] * d));
         }
      }
      for (int k = 0; k < wide; k++) {
         double[] c = win.get(k);
         int x = (int)c[1];
         int z = (int)c[2];
         int ox = (int)c[3];
         int oz = (int)c[4];
         int th = (int)c[5];
         boolean post = arched && k == 1;
         for (int yy = y + 2; yy <= glassTop; yy++) {
            this.put(x, yy, z, post ? Material.WALL_DARK : Material.WINDOW);
            for (int d = 1; d < th; d++) {
               this.put(x - ox * d, yy, z - oz * d, this.bare(x - ox * d, yy, z - oz * d, mine) ? Material.WINDOW : Material.AIR);
            }
         }
         if (arched) {
            // (The head: the two outer lights' tops turned in by upturned stairs, their thick side to the jambs.)
            if (k == 1) {
               this.put(x, head, z, Material.WINDOW);
            } else {
               double[] m = win.get(1);
               this.put(new ChunkWork.Block(x, head, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, facing(x - (int)m[1], z - (int)m[2])));
            }
            for (int d = 1; d < th; d++) {
               this.put(x - ox * d, head, z - oz * d, this.bare(x - ox * d, head, z - oz * d, mine) ? Material.WINDOW : Material.AIR);
            }
         }
         this.put(x, head + 1, z, Material.WALL_DARK);
         this.put(x, y + 1, z, Material.WALL_DARK);
         // (Outside, over a drop only: a sill under the glass.)
         if (this.open(x + ox, y, z + oz)) {
            this.put(new ChunkWork.Block(x + ox, y + 1, z + oz, Material.SILL, Material.Shape.SLAB_TOP, -1));
         }
      }
      // (Where two of its lights meet corner to corner on a slanted wall, the cut block between them glazed too: their panes
      // stood apart, the gap between them open, 1d.2.)
      for (int k = 0; k + 1 < wide; k++) {
         double[] c = win.get(k);
         double[] n = win.get(k + 1);
         if (Math.abs(c[1] - n[1]) != 1 || Math.abs(c[2] - n[2]) != 1) {
            continue;
         }
         int[][] two = {{(int)n[1], (int)c[2]}, {(int)c[1], (int)n[2]}};
         for (int[] q : two) {
            if (mine.contains(key(q[0], 0, q[1]))) {
               for (int yy = y + 2; yy <= glassTop; yy++) {
                  this.put(q[0], yy, q[1], Material.WINDOW);
               }
               break;
            }
         }
      }
      // The surround's sides, and shutters beside a plain window over a drop.
      for (double[] c : new double[][]{run.get(at - 1), run.get(at + wide)}) {
         int x = (int)c[1];
         int z = (int)c[2];
         int ox = (int)c[3];
         int oz = (int)c[4];
         for (int yy = y + 1; yy <= head + 1; yy++) {
            this.put(x, yy, z, Material.WALL_DARK);
         }
         if (!arched && straight && this.open(x + ox, y, z + oz)) {
            for (int yy = y + 2; yy <= glassTop; yy++) {
               if (this.open(x + ox, yy, z + oz)) {
                  this.put(new ChunkWork.Block(x + ox, yy, z + oz, Material.WINDOW_SHUTTER, Material.Shape.FULL, facing(ox, oz)));
               }
            }
         }
      }
   }

   /**
    * The vaults (B5, the user's pick "replan" doubt 13: corridors and the arcade vaulted all along, the cellar and dungeon
    * passages too; the palace block's ground floor, vaulted in the plan): under the ceiling of every way, every room below
    * ground and every room of the block's ground floor, upturned stairs along the walls, their
    * thick side to the wall, the curve 1 step deep in ways up to 4 wide, 2 in rooms up to 6, 3 in wider ones (full
    * blocks over each step), a stone slab ceiling between the curves. Kept off stairs, ladders, openings in the ceiling and the blocks beside them; the stair shafts and the
    * grand stair's hall keep their own ceilings. The arcade gets the same along its back wall, facing its arches.
    */
   private void vaults() {
      for (String key : this.floors()) {
         Floor f = this.grids.get(key);
         for (CastlePlan.Room r : f.rooms) {
            boolean below = key.startsWith("B") || key.equals("G") && this.inBlock(r);
            if (!below && !r.status().equals("pass") || r.id().startsWith("kst") || r.id().equals("stairhall") || r.h() < 5
               || r.status().equals("void") || r.status().equals("yard")) {
               continue;
            }
            int ri = f.rooms.indexOf(r) + 1;
            int y = this.base + r.y0();
            // Each free block's distance to the room's walls (1 beside a wall), and the way to the nearest wall.
            Map<Long, int[]> dist = new HashMap<>();
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            for (int[] c : r.blocks()) {
               int i = this.index(c[0], c[1]);
               if (i < 0 || f.room[i] != ri || f.wall[i]) {
                  continue;
               }
               for (int[] sd : SIDES) {
                  int j = this.index(c[0] + sd[0], c[1] + sd[1]);
                  if (j < 0 || f.room[j] != ri || f.wall[j]) {
                     if (dist.putIfAbsent(key(c[0], 0, c[1]), new int[]{1, facing(sd[0], sd[1])}) == null) {
                        q.add(new int[]{c[0], c[1]});
                     }
                     break;
                  }
               }
            }
            int far = 1;
            while (!q.isEmpty()) {
               int[] c = q.poll();
               int[] dc = dist.get(key(c[0], 0, c[1]));
               far = Math.max(far, dc[0]);
               for (int[] sd : SIDES) {
                  int j = this.index(c[0] + sd[0], c[1] + sd[1]);
                  if (j >= 0 && f.room[j] == ri && !f.wall[j] && dist.putIfAbsent(key(c[0] + sd[0], 0, c[1] + sd[1]), new int[]{dc[0] + 1, dc[1]}) == null) {
                     q.add(new int[]{c[0] + sd[0], c[1] + sd[1]});
                  }
               }
            }
            // (The curve's depth: 1 step in ways up to 4 wide, 2 in rooms up to 6, 3 in wider ones.)
            int steps = Math.min(3, Math.max(1, far - 1));
            for (Map.Entry<Long, int[]> en : dist.entrySet()) {
               int[] dc = en.getValue();
               long kk = en.getKey();
               int x = (int)(kk >> 38);
               int z = (int)(kk << 38 >> 38);
               if (!this.clearColumn(x, z, y, r.h())) {
                  continue;
               }
               int top = y + r.h() - 1;
               if (dc[0] > steps) {
                  // (Between the curves a stone ceiling: a slab under the floor over it.)
                  this.put(new ChunkWork.Block(x, top, z, Material.WALL, Material.Shape.SLAB_TOP, -1));
                  continue;
               }
               int stair = top - (steps - dc[0]);
               for (int yy = stair + 1; yy <= top; yy++) {
                  this.put(x, yy, z, Material.WALL);
               }
               this.put(new ChunkWork.Block(x, stair, z, Material.WALL, Material.Shape.STAIRS_TOP, dc[1]));
            }
         }
      }
      // (The arcade's back wall: a haunch all along it under the terrace, level with the arches' lintel at the front; the
      // covered gallery's the same under the upper terrace.)
      if (!this.p.house()) {
         this.backHaunch(this.grids.get("G"), this.base, this.level("terrace", 8));
      }
      if (this.p.by.containsKey("terrace2")) {
         this.backHaunch(this.grids.get("F1"), this.level("terrace", 8), this.level("terrace2", 16));
      }
   }

   private void backHaunch(Floor g, int floor, int top) {
      for (int i = 0; i < g.room.length; i++) {
         if (g.room[i] != 0 || g.ground[i] != ARCADE) {
            continue;
         }
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         for (int[] sd : SIDES) {
            int j = this.index(x + sd[0], z + sd[1]);
            if (j >= 0 && (g.room[j] != 0 || g.ground[j] == SOLID) && this.open(x, top - 1, z) && this.clearColumn(x, z, floor, top - floor)) {
               this.put(new ChunkWork.Block(x, top - 1, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, facing(sd[0], sd[1])));
               break;
            }
         }
      }
   }

   /**
    * Whether a vault may go under a ceiling at y + h over (x, z): the ceiling whole over it and its neighbours, and nothing
    * standing in their columns (a stair, a ladder, a door's top) from the floor up.
    */
   private boolean clearColumn(int x, int z, int y, int h) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            Material c = this.at(x + dx, y + h, z + dz);
            if (c == null || c == Material.AIR) {
               return false;
            }
            for (int k = 1; k < h; k++) {
               Material m = this.at(x + dx, y + k, z + dz);
               if (m == Material.STAIR || m == Material.STAIR_WOOD || m == Material.LADDER || m == Material.STEP || m == Material.STEP_WOOD) {
                  return false;
               }
            }
         }
      }
      return true;
   }

   /** Whether a room stands inside the palace block (its ground floor is vaulted, the plan's facts). */
   private boolean inBlock(CastlePlan.Room r) {
      double[] rb = r.bounds();
      return this.p.shapes.stream().anyMatch(sh -> sh.floor().equals("G") && sh.kind().equals("wall") && sh.top() > 0
         && CastlePlan.inside(sh.polys().get(0), (rb[0] + rb[2]) / 2, (rb[1] + rb[3]) / 2));
   }

   /**
    * Galleries over the chapel (the lord's or royal closet, picks "straight homes"): the wall a closet shares with the
    * upper, open part of a two-storey room is opened from a parapet on its floor up to under its ceiling, so it looks down
    * on the altar. Only blocks with the closet's floor on one side and the open part on the other.
    */
   private void galleries() {
      for (String key : this.floors()) {
         Floor f = this.grids.get(key);
         for (int i = 0; i < f.wall.length; i++) {
            if (!f.wall[i] || f.room[i] == 0) {
               continue;
            }
            int x = this.x0 + i % this.w;
            int z = this.z0 + i / this.w;
            for (int[] s : new int[][]{{1, 0}, {0, 1}}) {
               int ja = this.index(x - s[0], z - s[1]);
               int jb = this.index(x + s[0], z + s[1]);
               if (ja < 0 || jb < 0 || f.room[ja] == 0 || f.room[jb] == 0 || f.wall[ja] || f.wall[jb]) {
                  continue;
               }
               CastlePlan.Room ra = f.rooms.get(f.room[ja] - 1);
               CastlePlan.Room rb = f.rooms.get(f.room[jb] - 1);
               CastlePlan.Room closet = ra.id().equals("closet") ? ra : rb.id().equals("closet") ? rb : null;
               if (closet == null && this.p.house()) {
                  closet = ra.status().equals("pass") ? ra : rb.status().equals("pass") ? rb : null;
               }
               CastlePlan.Room open = closet == ra ? rb : ra;
               if (closet == null || !open.status().equals("void")) {
                  continue;
               }
               int y = this.base + closet.y0();
               this.put(x, y + 1, z, Material.PARAPET);
               for (int yy = y + 2; yy < y + closet.h(); yy++) {
                  this.put(x, yy, z, Material.AIR);
               }
            }
         }
      }
   }

   /**
    * The rooms that keep a straight box with bays where their outline slants (the user's pick "box + bays" 2026-10-29: only
    * the solars; every other major room has a straight home of its own, picks "straight homes").
    */
   static final java.util.Set<String> BAYS = java.util.Set.of("solar");

   /** Those rooms' boxes, by room id: {min x, min z, max x, max z} of their free blocks. */
   final Map<String, int[]> boxes = new HashMap<>();

   /**
    * Box and bays (the user's picks "straight-rooms", "straight major rooms", "box + bays"): a room of BAYS whose outline
    * is not square to the world keeps its whole floor, but its middle is the largest world-square box of free blocks in
    * it, and along each side of the box with floor beyond it (the wedges against the slanting outer and court walls) an
    * arcade sets the box off from those bays: a pier every fourth block from the side's middle and at its ends, upturned
    * stair haunches, a dark lintel under the ceiling, a lantern under each crown. No pier on a door's apron or a stair.
    */
   private void boxes() {
      for (String key : this.floors()) {
         Floor f = this.grids.get(key);
         for (CastlePlan.Room r : f.rooms) {
            if (!BAYS.contains(r.id()) || r.poly() == null || r.status().equals("void") || square(r.poly())) {
               continue;
            }
            int ri = f.rooms.indexOf(r) + 1;
            double[] rb = r.bounds();
            int bx = (int)Math.floor(rb[0]) - 1;
            int bz = (int)Math.floor(rb[1]) - 1;
            int bw = (int)Math.ceil(rb[2]) + 2 - bx;
            int bd = (int)Math.ceil(rb[3]) + 2 - bz;
            boolean[][] in = new boolean[bw][bd];
            for (int[] c : r.blocks()) {
               int i = this.index(c[0], c[1]);
               if (i >= 0 && f.room[i] == ri && !f.wall[i] && c[0] - bx >= 0 && c[0] - bx < bw && c[1] - bz >= 0 && c[1] - bz < bd) {
                  in[c[0] - bx][c[1] - bz] = true;
               }
            }
            // The largest box of free blocks (summed counts over the grid).
            int[][] sum = new int[bw + 1][bd + 1];
            for (int i = 0; i < bw; i++) {
               for (int j = 0; j < bd; j++) {
                  sum[i + 1][j + 1] = sum[i][j + 1] + sum[i + 1][j] - sum[i][j] + (in[i][j] ? 1 : 0);
               }
            }
            int[] best = null;
            int area = 0;
            for (int i0 = 0; i0 < bw; i0++) {
               for (int i1 = i0 + 2; i1 < bw; i1++) {
                  for (int j0 = 0; j0 < bd; j0++) {
                     for (int j1 = j0 + 2; j1 < bd; j1++) {
                        int a = (i1 - i0 + 1) * (j1 - j0 + 1);
                        if (a > area && sum[i1 + 1][j1 + 1] - sum[i0][j1 + 1] - sum[i1 + 1][j0] + sum[i0][j0] == a) {
                           area = a;
                           best = new int[]{i0 + bx, j0 + bz, i1 + bx, j1 + bz};
                        }
                     }
                  }
               }
            }
            if (best == null) {
               continue;
            }
            this.boxes.put(r.id(), best);
            int y = this.base + r.y0();
            int top = y + r.h();
            final int[] bb = best;
            // Each side of the box: its blocks, the way out of the box, the way along it.
            int[][] sides = {{bb[0], bb[1], bb[0], bb[3], -1, 0}, {bb[2], bb[1], bb[2], bb[3], 1, 0}, {bb[0], bb[1], bb[2], bb[1], 0, -1},
               {bb[0], bb[3], bb[2], bb[3], 0, 1}};
            for (int[] sd : sides) {
               int len = Math.max(sd[2] - sd[0], sd[3] - sd[1]);
               int ax = sd[2] > sd[0] ? 1 : 0;
               int az = 1 - ax;
               for (int t = 0; t <= len; t++) {
                  int x = sd[0] + ax * t;
                  int z = sd[1] + az * t;
                  int ox = x + sd[4] - bx;
                  int oz = z + sd[5] - bz;
                  if (ox < 0 || oz < 0 || ox >= bw || oz >= bd || !in[ox][oz] || !this.open(x, y + 1, z) || !this.open(x, top - 1, z)) {
                     continue;
                  }
                  boolean apron = this.aprons.contains(key(x, y, z)) || this.aprons.contains(key(x + sd[4], y, z + sd[5]));
                  int a = Math.floorMod(t - len / 2, 4);
                  boolean end = t == 0 || t == len;
                  this.put(x, top - 1, z, Material.WALL_DARK);
                  if ((a == 0 || end) && !apron) {
                     for (int yy = y + 1; yy < top - 1; yy++) {
                        this.put(x, yy, z, Material.WALL);
                     }
                  } else if ((a == 1 || a == 3) && !apron) {
                     this.put(new ChunkWork.Block(x, top - 2, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, a == 1 ? facing(-ax, -az) : facing(ax, az)));
                  } else if (a == 2) {
                     this.put(new ChunkWork.Block(x, top - 2, z, Material.LANTERN_HANGING));
                  }
               }
            }
         }
      }
   }

   /** Whether an outline is a box square to the world. */
   static boolean square(double[][] poly) {
      return poly.length == 4 && java.util.Arrays.stream(poly).mapToDouble(q -> q[0]).distinct().count() == 2
         && java.util.Arrays.stream(poly).mapToDouble(q -> q[1]).distinct().count() == 2;
   }

   /** Nothing built at a block (open air). */
   boolean open(int x, int y, int z) {
      Material m = this.at(x, y, z);
      return m == null || m == Material.AIR;
   }

   /** A rim cell's parapet over a top at `y`, and its merlon on every other block. */
   private void battlement(int x, int z, int y, boolean rim) {
      if (!rim) {
         return;
      }
      this.put(x, y + 1, z, Material.WALL_DARK);
      if (Math.floorMod(x + z, 2) == 0) {
         this.put(x, y + 2, z, Material.WALL_DARK);
      }
   }

   /** Whether another room stands right over a room (on its top, on any floor): a house's keep storey, no attic. */
   boolean roomOver(CastlePlan.Room r) {
      for (Floor o : this.grids.values()) {
         for (int[] c : r.blocks()) {
            int i = this.index(c[0], c[1]);
            if (i >= 0 && o.room[i] != 0 && o.rooms.get(o.room[i] - 1).y0() == r.y0() + r.h()) {
               return true;
            }
         }
      }
      return false;
   }

   /**
    * A house's lookouts (the mansion's keep tops, the user 2026-11-03: "it should have a roof aswell, like a lookout tower,
    * with openings and a roof"): each room on floor T keeps a breast wall a block high and piers in
    * its walls (at the corners and a third of the way along each side); between the piers its walls are opened three high under the roof over it.
    */
   private void lookouts() {
      Floor f = this.grids.get("T");
      for (int i = 0; f != null && i < f.room.length; i++) {
         if (f.room[i] == 0 || !f.wall[i]) {
            continue;
         }
         CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         // (Its blocks' span each way; the piers at both ends and a third of the way along from each.)
         double[] box = r.bounds();
         int ox = x - (int)Math.floor(box[0]);
         int oz = z - (int)Math.floor(box[1]);
         int wide = (int)Math.ceil(box[2]) - 1 - (int)Math.floor(box[0]);
         int deep = (int)Math.ceil(box[3]) - 1 - (int)Math.floor(box[1]);
         boolean onX = oz == 0 || oz == deep;
         int along = onX ? ox : oz;
         int span = onX ? wide : deep;
         if (along <= 0 || along >= span || along == Math.round(span / 3.0) || along == Math.round(2 * span / 3.0)) {
            continue;
         }
         int y = this.base + r.y0();
         for (int k = 2; k < r.h(); k++) {
            this.put(x, y + k, z, Material.AIR);
         }
      }
   }

   /**
    * A house's frame (the mansion's approved look, `tools/claude/mansion_massing.py` LOOKS: "a stone ground storey, oak
    * timber frame and white plaster above"): every outside face of its walls over the ground storey, the keeps' too (the
    * user's pick of 2026-11-03, "Timber-framed from storey 2"): a beam along each floor line, a post at every corner and
    * every fourth block along, plaster (calcite, the user's pick) between. The floor beams stand a block out of the wall,
    * a log bracket under them at every post (the user's pick "Floor beams + brackets", for depth), where nothing is there.
    */
   private void framing() {
      int storey = this.p.storey > 0 ? this.p.storey : 6;
      // (A house's frame over its ground storey, a castle's over its two stone floors.)
      int stone = this.p.house() ? storey : 2 * storey;
      List<ChunkWork.Block> frame = new ArrayList<>();
      List<ChunkWork.Block> proud = new ArrayList<>();
      for (ChunkWork.Block k : this.blocks.values()) {
         int y = k.y() - this.base;
         // (Its walls only: not the stone parapets, merlons and cornices on the roofs and the keeps' tops.)
         // (A room's wainscot band (R-11, dark planks) shows through a one-thick outer wall: plastered on the outside like the
         // rest, the user's word of 2026-11-03, "i dont want you to use ... dark oak planks in place of calcite".)
         boolean band = k.material() == Material.BRACE;
         // (A castle's ring with a range's rooms behind it is that range's outer wall: framed too, LIST-31 1c.15/1c.16.)
         boolean ring = !this.column(k.x(), k.y(), k.z());
         if (k.material() != Material.WALL && k.material() != Material.WALL_DARK && !band || y < (this.p.house() ? stone : storey)
            || k.shape() != Material.Shape.FULL || ring && (band || this.p.house()) || !this.p.house() && this.stoneTower(k.x(), k.z())) {
            continue;
         }
         // (Its outside: a side with nothing there and no room's inside; of several, the one whose face runs on furthest
         // straight, so a slanted wall's step reads as part of its long face.)
         int out = -1;
         int run = 0;
         for (int w = 0; w < 4; w++) {
            if (this.open(k.x(), k.y(), k.z(), PlanFurnish.WAYS[w])) {
               int r = this.faceRun(k.x(), k.y(), k.z(), w);
               if (r > run) {
                  out = w;
                  run = r;
               }
            }
         }
         if (out < 0) {
            continue;
         }
         int[] back = PlanFurnish.WAYS[(out + 2) % 4];
         // (A castle's building of two floors, the palace block's tall halls over its ground floor, framed on its upper one: by
         // two stone floors it was stone all over, LIST-31 1c.16, "why are u not using calcite on some of the castles".)
         int[] own = ring ? this.backing(k.x(), k.y(), k.z(), back) : new int[]{k.x(), k.z()};
         if (band && !this.inRoom(k.x() + back[0], k.y(), k.z() + back[1]) || own == null
            || !this.p.house() && y < this.frameFrom(own[0], own[1], storey, stone)) {
            continue;
         }
         boolean alongX = PlanFurnish.WAYS[out][0] == 0;
         int along = alongX ? k.x() : k.z();
         // (A corner: the wall ends or turns, nothing along it one way.)
         int[] across = PlanFurnish.WAYS[(out + 1) % 4];
         // (Not where the face goes on a block further out or in: a slanted wall's step. Each step read as a corner, so the
         // capital's slanted court walls were posts side by side, all dark logs, LIST-31 1c.17.)
         int[] o = PlanFurnish.WAYS[out];
         boolean corner = false;
         for (int sign = -1; sign <= 1; sign += 2) {
            int nx = k.x() + across[0] * sign;
            int nz = k.z() + across[1] * sign;
            if (!solid(this.at(nx, k.y(), nz))) {
               corner |= !solid(this.at(nx + o[0], k.y(), nz + o[1])) && !solid(this.at(nx - o[0], k.y(), nz - o[1]));
            }
         }
         // (The windows' dark stone surrounds plaster too: as posts they made the walls read dark timber.)
         boolean post = corner || Math.floorMod(along, 4) == 0;
         Material m = y % storey == 0 ? Material.BEAM : post ? Material.HOUSE_POST : Material.PLASTER;
         frame.add(new ChunkWork.Block(k.x(), k.y(), k.z(), m, Material.Shape.FULL, m == Material.BEAM ? (alongX ? 1 : 0) : -1));
         if (m != Material.BEAM) {
            continue;
         }
         // (The beam out on every open side, the corner's diagonal too, so the beams meet round the corners.)
         List<int[]> outs = new ArrayList<>();
         for (int w = 0; w < 4; w++) {
            int[] s = PlanFurnish.WAYS[w];
            if (this.outside(k.x() + s[0], k.y(), k.z() + s[1]) && this.overDrop(k.x() + s[0], k.y(), k.z() + s[1])) {
               outs.add(s);
               // (As an upside-down stair, its full side to the wall: the user's "use upside down stairs for the wood beams".)
               proud.add(new ChunkWork.Block(k.x() + s[0], k.y(), k.z() + s[1], Material.BEAM, Material.Shape.STAIRS_TOP, facing(-s[0], -s[1])));
               if (post && this.outside(k.x() + s[0], k.y() - 1, k.z() + s[1])) {
                  proud.add(new ChunkWork.Block(k.x() + s[0], k.y() - 1, k.z() + s[1], Material.HOUSE_POST));
               }
            }
         }
         for (int[] a : outs) {
            for (int[] c : outs) {
               if (a[0] != 0 && c[1] != 0 && this.outside(k.x() + a[0], k.y(), k.z() + c[1]) && this.overDrop(k.x() + a[0], k.y(), k.z() + c[1])) {
                  // (An outer corner stair, its raised quarter toward the wall's corner.)
                  int dz = -c[1];
                  int turn = -a[0] == dz ? Material.STAIR_OUTER_LEFT : Material.STAIR_OUTER_RIGHT;
                  proud.add(new ChunkWork.Block(k.x() + a[0], k.y(), k.z() + c[1], Material.BEAM, Material.Shape.STAIRS_TOP, facing(0, dz) | turn));
               }
            }
         }
      }
      frame.forEach(this::put);
      proud.forEach(this::put);
   }

   private static boolean solid(Material m) {
      return m != null && m != Material.AIR;
   }

   /** What hangs on a wall's face, gone with the wall. */
   private static final Set<Material> HUNG = java.util.EnumSet.of(Material.WALL_TORCH, Material.WALL_BANNER, Material.WINDOW_SHUTTER, Material.SILL);

   /**
    * The upper floors' corridors along the court's open terrace (the user's 32nd list, 1d.3: "the actual wall is inside and
    * a gap between", the corridor's wall a second one beside the rooms' with a door in each; the 31st's 1c.17, "some of the
    * inside are blocked"): their wall on the terrace opened into a timber gallery, a post at its ends and every fourth block,
    * a beam under the eave, a knee brace beside each post; the corridor and the terrace one walk, half under the roof.
    * Whatever hung on that wall goes with it. Its blocks against another room stay.
    */
   private void openCorridors() {
      for (String key : new String[]{"F1", "F2"}) {
         Floor f = this.grids.get(key);
         if (f == null) {
            continue;
         }
         for (CastlePlan.Room r : f.rooms) {
            if (!"corridor".equals(r.label()) || r.y0() <= 0) {
               continue;
            }
            int ri = f.rooms.indexOf(r) + 1;
            int y = this.base + r.y0();
            // (Its wall blocks with the terrace's open paving beside them and no other room's.)
            Set<Long> on = new java.util.LinkedHashSet<>();
            for (int i = 0; i < f.room.length; i++) {
               if (f.room[i] != ri || !f.wall[i]) {
                  continue;
               }
               int x = this.x0 + i % this.w;
               int z = this.z0 + i / this.w;
               boolean terrace = false;
               boolean other = false;
               for (int[] sd : SIDES) {
                  int j = this.index(x + sd[0], z + sd[1]);
                  if (j < 0) {
                     continue;
                  }
                  other |= f.room[j] != 0 && f.room[j] != ri;
                  terrace |= f.room[j] == 0 && f.ground[j] == ARCADE && solid(this.at(x + sd[0], y, z + sd[1]))
                     && this.open(x + sd[0], y + 1, z + sd[1]) && this.open(x + sd[0], y + 2, z + sd[1]);
               }
               if (terrace && !other) {
                  on.add(spot(x, z));
               }
            }
            Set<Long> seen = new HashSet<>();
            for (long c0 : on) {
               if (seen.contains(c0)) {
                  continue;
               }
               // (One run of the wall: from an end, each block's steps along it.)
               List<Long> run = new ArrayList<>();
               java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>(List.of(c0));
               seen.add(c0);
               while (!q.isEmpty()) {
                  long c = q.poll();
                  run.add(c);
                  for (int[] sd : AROUND) {
                     long n = spot(kx(c) + sd[0], kz(c) + sd[1]);
                     if (on.contains(n) && seen.add(n)) {
                        q.add(n);
                     }
                  }
               }
               long end = run.stream().filter(c -> this.runSides(on, c) <= 1).findFirst().orElse(c0);
               Map<Long, Integer> step = new HashMap<>(Map.of(end, 0));
               q.add(end);
               int last = 0;
               while (!q.isEmpty()) {
                  long c = q.poll();
                  last = Math.max(last, step.get(c));
                  for (int[] sd : AROUND) {
                     long n = spot(kx(c) + sd[0], kz(c) + sd[1]);
                     if (on.contains(n) && run.contains(n) && !step.containsKey(n)) {
                        step.put(n, step.get(c) + 1);
                        q.add(n);
                     }
                  }
               }
               for (long c : run) {
                  int x = kx(c);
                  int z = kz(c);
                  int d = step.get(c);
                  boolean alongX = on.contains(spot(x + 1, z)) || on.contains(spot(x - 1, z));
                  if (d % 4 == 0 || d == last) {
                     for (int yy = y + 1; yy < y + r.h(); yy++) {
                        this.put(x, yy, z, Material.HOUSE_POST);
                     }
                     continue;
                  }
                  for (int yy = y + 1; yy < y + r.h() - 1; yy++) {
                     this.put(x, yy, z, Material.AIR);
                     for (int[] sd : SIDES) {
                        if (HUNG.contains(this.at(x + sd[0], yy, z + sd[1]))) {
                           this.put(x + sd[0], yy, z + sd[1], Material.AIR);
                        }
                     }
                     final int fy = yy;
                     this.things.removeIf(t -> t.y() == fy && Math.abs(t.x() - x) + Math.abs(t.z() - z) <= 1 && t.kind() != ChunkWork.Thing.STAND);
                     this.boards.removeIf(bd -> bd.y() == fy && Math.abs(bd.x() - x) + Math.abs(bd.z() - z) <= 1);
                  }
                  this.put(new ChunkWork.Block(x, y + r.h() - 1, z, Material.BEAM, Material.Shape.FULL, alongX ? 1 : 0));
                  // (A knee brace under the beam beside a post: an upside-down stair, its full side to the post.)
                  for (int[] sd : SIDES) {
                     long n = spot(x + sd[0], z + sd[1]);
                     Integer dn = step.get(n);
                     if (dn != null && run.contains(n) && (dn % 4 == 0 || dn == last)) {
                        this.put(new ChunkWork.Block(x, y + r.h() - 2, z, Material.BEAM, Material.Shape.STAIRS_TOP, facing(sd[0], sd[1])));
                     }
                  }
               }
            }
         }
      }
   }

   /** A column's (x, z) as one number, and back. */
   private static long spot(int x, int z) {
      return (long)x << 32 | z & 0xffffffffL;
   }

   private static int kx(long c) {
      return (int)(c >> 32);
   }

   private static int kz(long c) {
      return (int)c;
   }

   /** The eight blocks round a block (a slanted wall's run steps across corners). */
   private static final int[][] AROUND = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

   /** How many of the blocks round a wall block go on along its run. */
   private int runSides(Set<Long> on, long c) {
      int n = 0;
      for (int[] sd : AROUND) {
         n += on.contains(spot(kx(c) + sd[0], kz(c) + sd[1])) ? 1 : 0;
      }
      return n;
   }

   /**
    * Whether a castle's proud beam at (x, y, z) hangs over a drop, three clear under it (a mansion's always does): over the
    * curtain's roof below the ranges it sat a block over the eave's tiles (as the towers' beams, PlanTowers.timber).
    */
   private boolean overDrop(int x, int y, int z) {
      return this.p.house() || this.outside(x, y - 1, z) && this.outside(x, y - 2, z) && this.outside(x, y - 3, z);
   }

   /** The room's column standing behind (x, y, z) on side `back` at its height, through 4 blocks of wall at most: {x, z}, or null. */
   private int[] backing(int x, int y, int z, int[] back) {
      for (int d = 1; d <= 4; d++) {
         int bx = x + back[0] * d;
         int bz = z + back[1] * d;
         if (this.column(bx, y, bz)) {
            return new int[]{bx, bz};
         }
         if (!solid(this.at(bx, y, bz))) {
            return null;
         }
      }
      return null;
   }

   /**
    * Where a castle's frame starts over (x, z): over its two stone floors, or over its ground floor where it has only one
    * above it (its top storey's floor line); a building of one floor stays stone.
    */
   private int frameFrom(int x, int z, int storey, int stone) {
      int i = this.index(x, z);
      int top = 0;
      for (String key : new String[]{"G", "F1", "F2"}) {
         Floor f = this.grids.get(key);
         if (f != null && i >= 0 && f.room[i] != 0) {
            top = Math.max(top, f.rooms.get(f.room[i] - 1).y0());
         }
      }
      return top >= storey ? Math.min(stone, top) : stone;
   }

   /** Whether the side `s` of (x, y, z) is open: nothing there and no room's inside. */
   private boolean open(int x, int y, int z, int[] s) {
      Material n = this.at(x + s[0], y, z + s[1]);
      return (n == null || n == Material.AIR) && !this.inRoom(x + s[0], y, z + s[1]);
   }

   /** How far the face open on side WAYS[w] runs straight through (x, y, z), this block counted: 1 to 9. */
   private int faceRun(int x, int y, int z, int w) {
      int[] s = PlanFurnish.WAYS[w];
      int run = 1;
      for (int sign = -1; sign <= 1; sign += 2) {
         int ax = s[1] * sign;
         int az = s[0] * sign;
         for (int i = 1; i <= 4; i++) {
            Material n = this.at(x + ax * i, y, z + az * i);
            if (n == null || n == Material.AIR || !this.open(x + ax * i, y, z + az * i, s)) {
               break;
            }
            run++;
         }
      }
      return run;
   }

   /** Whether (x, z) is a castle's drum's or its keep tower's (stone all the way up, never framed): within a block of them. */
   private boolean stoneTower(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (CastlePlan.Shape s : this.p.shapes) {
         if (s.kind().equals("tower") && s.circle() != null && Math.hypot(px - s.circle()[0], pz - s.circle()[1]) <= s.circle()[2] + 1.0) {
            return true;
         }
         // (The keep tower framed like the rest over its two stone floors: the user's 33rd list, 1e.7, "give calcite and wood
         // beam treatment to this part of the castle too".)
      }
      return false;
   }

   /**
    * A house's walls closed where a room's inside meets the open (the user, 2026-11-03: "theres openings on the floor between
    * keeps and the front part, like theres missing blocks"): a keep's storey over a side range's roof had its wall on the
    * line the range's attic owns, laid only to the attic's height, and a roof's clearing took the keep's wall over the back
    * range's eaves. Where a room's inside under its ceiling has nothing beside it (never laid or taken away; an opening cut
    * on purpose is air, kept), that block of its edge becomes wall, in line with the keep's walls over it; the keeps' open
    * lookouts and the yards are left as they are.
    */
   private void seal() {
      List<int[]> gaps = new ArrayList<>();
      for (Floor f : this.grids.values()) {
         for (int i = 0; i < f.room.length && !f.key.equals("T"); i++) {
            if (f.room[i] == 0 || f.wall[i]) {
               continue;
            }
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            if (r.graph() || r.status().equals("yard") || r.status().equals("void")) {
               continue;
            }
            int x = this.x0 + i % this.w;
            int z = this.z0 + i / this.w;
            int y0 = this.base + r.y0();
            for (int y = y0 + 1; y < y0 + r.h(); y++) {
               Material m = this.at(x, y, z);
               if (m != null && m != Material.AIR || !this.covered(x, y, z, y0 + r.h())) {
                  continue;
               }
               for (int[] s : WAYS) {
                  if (this.at(x + s[0], y, z + s[1]) == null && !this.inRoom(x + s[0], y, z + s[1])) {
                     gaps.add(new int[]{x, y, z});
                     // (The floor's edge under it too, so the floor beam runs along it.)
                     if (y == y0 + 1 && this.at(x, y0, z) != null && this.at(x + s[0], y0, z + s[1]) == null) {
                        gaps.add(new int[]{x, y0, z});
                     }
                     break;
                  }
               }
            }
         }
      }
      gaps.forEach(g -> this.put(g[0], g[1], g[2], Material.WALL));
   }

   /**
    * The keeps' balconies (the user, 2026-11-03, of the holes between the keeps and the side ranges: "fix that and put a
    * door there", picked "B. Onto a balcony" from a picture): on each keep's face toward the street, at the lowest storey
    * whose doorway stands clear over the side range's roof (the roof storey, where the holes were), a door out of a stair
    * hall if one is there, else a room, nearest the face's middle, onto a timber balcony 3 wide and 2 deep, railed round
    * with posts at its corners, on wooden corbels.
    */
   private void balconies() {
      Floor t = this.grids.get("T");
      int storey = this.p.storey > 0 ? this.p.storey : 6;
      for (int ri = 0; t != null && ri < t.rooms.size(); ri++) {
         CastlePlan.Room keep = t.rooms.get(ri);
         double[] bb = keep.bounds();
         int x0 = (int)Math.floor(bb[0]);
         int x1 = (int)Math.ceil(bb[2]) - 1;
         int face = (int)Math.ceil(bb[3]) - 1;
         int[] best = null;
         for (int fy = this.base + storey; fy < this.base + keep.y0() && best == null; fy += storey) {
            double score = Double.MAX_VALUE;
            for (int x = x0 + 2; x <= x1 - 2; x++) {
               CastlePlan.Room in = this.roomAt(x, face - 1, fy);
               if (in == null || !this.balcony(x, fy, face)) {
                  continue;
               }
               double s = (in.status().equals("pass") ? 0.0 : 100.0) + Math.abs(x - (x0 + x1) / 2.0);
               if (s < score) {
                  score = s;
                  best = new int[]{x, fy};
               }
            }
         }
         if (best == null) {
            this.faults.add("no balcony on the keep " + keep.id());
            continue;
         }
         int x = best[0];
         int fy = best[1];
         this.put(new ChunkWork.Block(x, fy + 1, face, Material.DOOR_LOWER, Material.Shape.FULL, 2));
         this.put(new ChunkWork.Block(x, fy + 2, face, Material.DOOR_UPPER, Material.Shape.FULL, 2));
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 1; dz <= 2; dz++) {
               this.put(x + dx, fy, face + dz, Material.HOUSE_FLOOR);
               if (dx != 0 || dz == 2) {
                  this.put(x + dx, fy + 1, face + dz, dx != 0 && dz == 2 ? Material.HOUSE_POST : Material.TIMBER_RAIL);
               }
               // (Its corbels: a stair upside down under the row against the wall, its thick side to the wall.)
               Material under = this.at(x + dx, fy - 1, face + dz);
               if (dz == 1 && (under == null || under == Material.AIR)) {
                  this.put(new ChunkWork.Block(x + dx, fy - 1, face + dz, Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, 0));
               }
            }
         }
      }
   }

   /**
    * Whether a balcony fits at x on a keep's front face (z `face`) over the floor at fy: a plain stretch of wall two high
    * for its door (no post, no window), the room's floor and air inside it, open air for the balcony 3 wide, 2 deep and
    * two high outside.
    */
   private boolean balcony(int x, int fy, int face) {
      for (int k = 1; k <= 2; k++) {
         Material w = this.at(x, fy + k, face);
         Material in = this.at(x, fy + k, face - 1);
         if (w != Material.PLASTER && w != Material.WALL || in != null && in != Material.AIR) {
            return false;
         }
      }
      Material floor = this.at(x, fy, face - 1);
      if (floor == null || floor == Material.AIR) {
         return false;
      }
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = 1; dz <= 2; dz++) {
            for (int k = 1; k <= 2; k++) {
               if (!this.outside(x + dx, fy + k, face + dz)) {
                  return false;
               }
            }
         }
      }
      return true;
   }

   /** The room whose inside holds (x, z) with its floor at y, or null. */
   private CastlePlan.Room roomAt(int x, int z, int y) {
      int i = this.index(x, z);
      for (Floor f : this.grids.values()) {
         if (i >= 0 && f.room[i] != 0 && !f.wall[i] && this.base + f.rooms.get(f.room[i] - 1).y0() == y) {
            return f.rooms.get(f.room[i] - 1);
         }
      }
      return null;
   }

   /** Whether something stands over (x, y, z) up to `top`: a ceiling or a roof (not open sky over a roof's eaves). */
   private boolean covered(int x, int y, int z, int top) {
      for (int k = y + 1; k <= top; k++) {
         Material m = this.at(x, k, z);
         if (m != null && m != Material.AIR) {
            return true;
         }
      }
      return false;
   }

   /**
    * Whether (x, y, z) is open air outside the house: nothing laid there and no room's column at that height, its floor
    * and ceiling lines too (a stair's opening between two floors is a room's, not the outside).
    */
   boolean outside(int x, int y, int z) {
      Material n = this.at(x, y, z);
      return (n == null || n == Material.AIR) && !this.column(x, y, z);
   }

   /** Whether (x, y, z) is in a room's column, its walls, floor and ceiling lines too. */
   private boolean column(int x, int y, int z) {
      int i = this.index(x, z);
      for (Floor f : this.grids.values()) {
         if (i >= 0 && f.room[i] != 0) {
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            int y0 = this.base + r.y0();
            if (y >= y0 && y <= y0 + r.h()) {
               return true;
            }
         }
      }
      return false;
   }

   /**
    * The keeps' tops (the user, 2026-11-03: "the top of the mansion towers should be wider, like the pic i attached", picked
    * "Open lookout, wider"; "roofs of all mansion towers should be taller and have sharper roof profile", picked 2 up per 1
    * in; "you can use appropriate stone fence wall and iron bars at the tip"): each lookout juts out a block all round on
    * wooden corbels, open over a rail between posts, its breast wall gone so the floor runs out to the rail; over it a
    * pyramid roof a block past it at the towers' pitch, a stone wall post and iron bars on its peak. Hot lands (picked
    * "Flat, merlons + finial"): a flat top behind a parapet with merlons, a cornice under it, the finial in its middle.
    */
   private void keepTops() {
      Floor t = this.grids.get("T");
      boolean hot = this.climate == Style.Climate.HOT;
      for (int ri = 0; t != null && ri < t.rooms.size(); ri++) {
         CastlePlan.Room r = t.rooms.get(ri);
         double[] bb = r.bounds();
         int x0 = (int)Math.floor(bb[0]);
         int z0 = (int)Math.floor(bb[1]);
         int x1 = (int)Math.ceil(bb[2]) - 1;
         int z1 = (int)Math.ceil(bb[3]) - 1;
         int lf = this.base + r.y0();
         int foot = lf + r.h();
         // (The lookout's old roof away, its eaves round the jetty too, its ceiling laid again.)
         this.blocks.values().removeIf(k -> k.x() >= x0 - 2 && k.x() <= x1 + 2 && k.z() >= z0 - 2 && k.z() <= z1 + 2
            && (k.y() >= foot || k.y() > lf && (k.x() < x0 || k.x() > x1 || k.z() < z0 || k.z() > z1)));
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               this.put(x, foot, z, Material.FLAT_ROOF);
               // (The breast wall between the piers away: the floor runs out onto the jetty.)
               boolean wall = x == x0 || x == x1 || z == z0 || z == z1;
               Material breast = this.at(x, lf + 1, z);
               if (wall && this.at(x, lf + 2, z) == Material.AIR && breast != null && breast != Material.AIR) {
                  this.put(x, lf + 1, z, Material.AIR);
               }
            }
         }
         Material floor = this.at(x0 + 1, lf, z0 + 1) != null ? this.at(x0 + 1, lf, z0 + 1) : Material.TIMBER;
         int span = x1 - x0 + 2;
         for (int x = x0 - 1; x <= x1 + 1; x++) {
            for (int z = z0 - 1; z <= z1 + 1; z++) {
               if (x >= x0 && x <= x1 && z >= z0 && z <= z1) {
                  continue;
               }
               boolean ns = z == z0 - 1 || z == z1 + 1;
               boolean corner = ns && (x == x0 - 1 || x == x1 + 1);
               int along = ns ? x - (x0 - 1) : z - (z0 - 1);
               boolean post = along == 0 || along == span || along == Math.round(span / 3.0) || along == Math.round(2 * span / 3.0);
               this.put(x, lf, z, floor);
               // (Its corbels: a stair upside down under each block, its thick side to the keep; a log at the corners.)
               int in = z == z0 - 1 ? 2 : z == z1 + 1 ? 0 : x == x0 - 1 ? 1 : 3;
               this.put(corner ? new ChunkWork.Block(x, lf - 1, z, Material.HOUSE_POST)
                  : new ChunkWork.Block(x, lf - 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, in));
               int high = hot ? foot - 1 : foot;
               if (post) {
                  for (int y = lf + 1; y <= high; y++) {
                     this.put(x, y, z, Material.HOUSE_POST);
                  }
               } else {
                  this.put(x, lf + 1, z, Material.TIMBER_RAIL);
                  // (A plate along the posts' heads under the roof.)
                  if (!hot) {
                     this.put(new ChunkWork.Block(x, foot, z, Material.BEAM, Material.Shape.FULL, ns ? 1 : 0));
                  }
               }
            }
         }
         if (hot) {
            // (A flat top over the lookout and its jetty, a parapet with merlons round it, a cornice under it.)
            for (int x = x0 - 2; x <= x1 + 2; x++) {
               for (int z = z0 - 2; z <= z1 + 2; z++) {
                  boolean rim = x == x0 - 2 || x == x1 + 2 || z == z0 - 2 || z == z1 + 2;
                  boolean edge = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
                  if (rim) {
                     int in = z == z0 - 2 ? 2 : z == z1 + 2 ? 0 : x == x0 - 2 ? 1 : 3;
                     this.put(new ChunkWork.Block(x, foot, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
                     continue;
                  }
                  this.put(x, foot, z, Material.FLAT_ROOF);
                  if (edge) {
                     this.put(x, foot + 1, z, Material.WALL_DARK);
                     if (Math.floorMod(x + z, 2) == 0) {
                        this.put(x, foot + 2, z, Material.WALL_DARK);
                     }
                  }
               }
            }
            // (One finial on one of the middle blocks: the user's "just put the fence and iron bars on top of one of the 4
            // blocks".)
            this.finial((x0 + x1) / 2, foot + 1, (z0 + z1) / 2);
            continue;
         }
         // (The pyramid: from its eaves a block past the jetty, each ring a course higher by the pitch, stairs facing up.)
         int sx0 = x0 - 2;
         int sz0 = z0 - 2;
         int sx1 = x1 + 2;
         int sz1 = z1 + 2;
         int p = PlanRoofs.towerPitch(this.climate);
         int most = Math.min(sx1 - sx0, sz1 - sz0) / 2;
         for (int x = sx0; x <= sx1; x++) {
            for (int z = sz0; z <= sz1; z++) {
               int[] ds = {x - sx0, sx1 - x, z - sz0, sz1 - z};
               int[] ups = {1, 3, 2, 0};
               int d = Integer.MAX_VALUE;
               int up = 0;
               for (int q = 0; q < 4; q++) {
                  if (ds[q] < d) {
                     d = ds[q];
                     up = ups[q];
                  }
               }
               if (d == 0) {
                  this.put(new ChunkWork.Block(x, foot, z, Material.ROOF_TRIM, Material.Shape.STAIRS, up));
                  continue;
               }
               for (int y = foot + 1; y < foot + d * p; y++) {
                  this.put(x, y, z, this.roofing);
               }
               if (d == most) {
                  this.put(x, foot + d * p, z, this.roofing);
                  // (An even roof's peak is 2 x 2: the finial on one of its blocks, the user's "just put the fence and iron
                  // bars on top of one of the 4 blocks".)
                  if (x == (sx0 + sx1) / 2 && z == (sz0 + sz1) / 2) {
                     this.finial(x, foot + d * p + 1, z);
                  }
               } else {
                  this.put(new ChunkWork.Block(x, foot + d * p, z, this.roofing, Material.Shape.STAIRS, up));
               }
            }
         }
      }
   }

   /**
    * A tower's finial (the user's tip of 2026-11-03): two stone wall posts, iron bars two high on them (the user: "after the
    * first fence wall, put 1 more fence wall in the middle and then 1 iron bar on top of the fence wall then 1 more iron bar
    * on top of the current iron bar, thats how ur supposed to make it sharper").
    */
   void finial(int x, int y, int z) {
      this.put(x, y, z, Material.PARAPET);
      this.put(x, y + 1, z, Material.PARAPET);
      this.put(x, y + 2, z, Material.PORTCULLIS);
      this.put(x, y + 3, z, Material.PORTCULLIS);
   }

   /** Whether (x, y, z) is a room's air (inside it, not its wall), for the export. */
   boolean roomAir(int x, int y, int z) {
      return this.inRoom(x, y, z);
   }

   /** Whether (x, y, z) under the ground is a basement's (a room's block on a floor under the ground floor). */
   boolean cellar(int x, int y, int z) {
      int i = this.index(x, z);
      for (Floor f : this.grids.values()) {
         if (i >= 0 && f.room[i] != 0) {
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            int y0 = this.base + r.y0();
            if (r.y0() < 0 && y >= y0 - 1 && y <= y0 + r.h()) {
               return true;
            }
         }
      }
      return false;
   }

   /** Whether (x, y, z) is inside a room (not its wall), on any floor. */
   private boolean inRoom(int x, int y, int z) {
      int i = this.index(x, z);
      for (Floor f : this.grids.values()) {
         if (i >= 0 && f.room[i] != 0 && !f.wall[i]) {
            CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
            int y0 = this.base + r.y0();
            if (y > y0 && y < y0 + r.h()) {
               return true;
            }
         }
      }
      return false;
   }

   /** The highest block in a column. */
   int height(int x, int z) {
      for (int y = this.base + 96; y >= this.base - 24; y--) {
         Material m = this.at(x, y, z);
         if (m != null && m != Material.AIR) {
            return y;
         }
      }
      return this.base;
   }

   /** A floor's rooms: floor, walls, a flat top where nothing stands over them; the keep tower's floors every storey. */
   private void rooms(Floor f, java.util.Collection<Floor> all) {
      for (int i = 0; i < f.room.length; i++) {
         if (f.room[i] == 0) {
            continue;
         }
         CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
         int x = this.x0 + i % this.w;
         int z = this.z0 + i / this.w;
         int y = this.base + r.y0();
         boolean open = r.status().equals("void");
         boolean wall = f.wall[i] && !r.status().equals("yard");
         if (!open) {
            // (Under a wall its own stone, so no floor shows in a wall's face.)
            this.put(x, y, z, wall ? Material.WALL : this.p.house() && r.status().equals("yard") && r.y0() > 0 ? Material.HOUSE_FLOOR : floorOf(r));
         }
         if (wall) {
            for (int k = 1; k < r.h(); k++) {
               this.put(x, y + k, z, Material.WALL);
            }
         }
         if (r.status().equals("yard")) {
            continue;
         }
         boolean covered = false;
         for (Floor o : all) {
            covered |= o.room[i] != 0 && o.rooms.get(o.room[i] - 1).y0() == r.y0() + r.h();
         }
         if (!covered) {
            this.put(x, y + r.h(), z, Material.FLAT_ROOF);
         }
         if (r.id().equals("keep-K")) {
            for (int t = this.p.keep.storey(); t < r.h(); t += this.p.keep.storey()) {
               this.put(x, y + t, z, Material.HOUSE_FLOOR);
            }
         }
      }
   }

   /** The top of a wall ring on floor K over a block (not the keep tower's), or 0 where none stands. */
   private int wallTopK(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (CastlePlan.Shape s : this.p.shapes) {
         if (s.floor().equals("K") && s.kind().equals("wall") && s.top() > 0 && !s.polys().isEmpty() && CastlePlan.inside(s.polys().get(0), px, pz)
            && (s.polys().size() < 2 || !CastlePlan.inside(s.polys().get(1), px, pz))) {
            return s.top();
         }
      }
      return 0;
   }

   /**
    * How high a solid block of the ground floor stands: a tower's over its curtain, a keep's foot to the tower, a wall of
    * its own height (the palace block's), else its curtain's.
    */
   private int solidTop(int x, int z, int curtain) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (CastlePlan.Shape s : this.p.shapes) {
         if (s.floor().equals("G") && s.circle() != null && Math.hypot(px - s.circle()[0], pz - s.circle()[1]) <= s.circle()[2]) {
            // (A drum of its own height where the plan gives one: the capital's outer ring, 1b.4/1b.8.)
            return s.kind().equals("keep") ? this.p.keep.tower() : s.top() > 0 ? s.top() : this.ringAt(px, pz) + TOWER_OVER;
         }
      }
      for (CastlePlan.Shape s : this.p.shapes) {
         if (s.floor().equals("G") && s.top() > 0 && !s.polys().isEmpty() && CastlePlan.inside(s.polys().get(0), px, pz)
            && (s.polys().size() < 2 || !CastlePlan.inside(s.polys().get(1), px, pz))) {
            return s.top();
         }
      }
      return this.ringAt(px, pz);
   }

   /** The height of the curtain nearest a spot. */
   private int ringAt(double px, double pz) {
      // (By the curtain's own band, between its outer outline and its face: by the radius alone the middle of an outer
      // side's inner face came nearer the inner ring and stood to its height, the user's "1 block strip walls".)
      CastlePlan.Ring best = null;
      double far = Double.MAX_VALUE;
      for (CastlePlan.Ring r : this.p.rings) {
         double dd = CastlePlan.inside(r.outer(), px, pz) && !CastlePlan.inside(r.face(), px, pz) ? 0.0
            : Math.min(edgeDistance(r.outer(), px, pz), edgeDistance(r.face(), px, pz));
         if (dd < far) {
            far = dd;
            best = r;
         }
      }
      return best == null ? 16 : best.height();
   }

   /** A spot's distance to the nearest edge of an outline. */
   private static double edgeDistance(double[][] poly, double px, double pz) {
      double best = Double.MAX_VALUE;
      for (int i = 0, j = poly.length - 1; i < poly.length; j = i++) {
         double ax = poly[j][0];
         double az = poly[j][1];
         double dx = poly[i][0] - ax;
         double dz = poly[i][1] - az;
         double t = Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (pz - az) * dz) / (dx * dx + dz * dz)));
         best = Math.min(best, Math.hypot(px - ax - t * dx, pz - az - t * dz));
      }
      return best;
   }

   static Material floorOf(CastlePlan.Room r) {
      return switch (r.status()) {
         case "pass" -> Material.PAVING;
         case "yard" -> Material.GRASS;
         default -> r.floor().startsWith("B") ? Material.CELLAR_FLOOR : Material.HOUSE_FLOOR;
      };
   }

   /**
    * The doors of a floor: at each door spot, the shortest run of wall along x or z (6 at most) with one door's room on
    * one side and the other's on the other; a door in its last block on the first room's side, a gate opened 3 wide and 4
    * high.
    */
   private void doors(Floor f) {
      for (CastlePlan.Door door : this.p.doors) {
         // (Stairs and ladders between floors are laid with the stairs.)
         if (door.pt() == null || !door.floor().equals(f.key) || door.kind().equals("stair")) {
            continue;
         }
         String a = GRAPH.getOrDefault(door.a(), door.a());
         String b = GRAPH.getOrDefault(door.b(), door.b());
         if (this.p.by.get(door.a()).graph() && !GRAPH.containsKey(door.a()) || this.p.by.get(door.b()).graph() && !GRAPH.containsKey(door.b())) {
            continue;
         }
         int[] best = null;
         double score = Double.MAX_VALUE;
         int px = (int)Math.floor(door.pt()[0]);
         int pz = (int)Math.floor(door.pt()[1]);
         for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
               int i = this.index(px + dx, pz + dz);
               if (i < 0 || !f.solid(i)) {
                  continue;
               }
               for (int ax = 0; ax < 2; ax++) {
                  int sx = ax == 0 ? 1 : 0;
                  int sz = 1 - sx;
                  int[] lo = this.run(f, px + dx, pz + dz, -sx, -sz);
                  int[] hi = this.run(f, px + dx, pz + dz, sx, sz);
                  if (lo == null || hi == null) {
                     continue;
                  }
                  String ra = f.region(this.index(lo[0], lo[1]));
                  String rb = f.region(this.index(hi[0], hi[1]));
                  int len = lo[2] + hi[2] - 1;
                  boolean fwd = ra.equals(a) && rb.equals(b);
                  if (!fwd && !(ra.equals(b) && rb.equals(a)) || len > 6) {
                     continue;
                  }
                  double s = Math.hypot(px + dx + 0.5 - door.pt()[0], pz + dz + 0.5 - door.pt()[1]) + len * 0.25;
                  if (s < score) {
                     score = s;
                     best = fwd ? new int[]{lo[0] + sx, lo[1] + sz, sx, sz, len} : new int[]{hi[0] - sx, hi[1] - sz, -sx, -sz, len};
                  }
               }
            }
         }
         if (best == null) {
            this.faults.add("no wall for the door " + door.a() + "-" + door.b() + " (" + door.kind() + ") on " + f.key);
            continue;
         }
         // (The stables' way out an archway as wide and high as a gate's, no door in it: the user's 28th list, 0z.20, "the
         // stables should have an archway instead of a door, with enough space for horses to go through them, atleast 3x4".)
         boolean gate = door.kind().equals("gate") || door.kind().equals("door") && f.key.equals("G") && (door.a().equals("stables") || door.b().equals("stables"));
         // (Its width either side of the spot and its height: a gate 3 x 4, a door 1 x 2, a sized archway its own.)
         int left = door.size() != null ? -(door.size()[0] - 1) / 2 : gate ? -1 : 0;
         int right = door.size() != null ? door.size()[0] / 2 : gate ? 1 : 0;
         int high = door.size() != null ? door.size()[1] : gate ? 4 : 2;
         gate |= door.size() != null;
         CastlePlan.Room ra = this.p.by.get(door.a());
         int y = this.base + (ra.graph() ? this.p.by.get(door.b()).y0() : ra.y0());
         int sx = best[2];
         int sz = best[3];
         // (Through a slanting wall's steps a gate's side columns run on until they are out of the wall, so its way stays
         // three wide on both sides: the city's stables.)
         int[][] runs = new int[right - left + 1][];
         for (int wide = left; wide <= right; wide++) {
            int from = 0;
            int to = best[4] - 1;
            while (wide != 0 && from > -3 && this.wallCell(f, best[0] + (from - 1) * sx + wide * sz, best[1] + (from - 1) * sz + wide * sx)) {
               from--;
            }
            while (wide != 0 && to < best[4] + 2 && this.wallCell(f, best[0] + (to + 1) * sx + wide * sz, best[1] + (to + 1) * sz + wide * sx)) {
               to++;
            }
            runs[wide - left] = new int[]{from, to};
            for (int t : new int[]{from - 1, to + 1}) {
               int cx = best[0] + t * sx + wide * sz;
               int cz = best[1] + t * sz + wide * sx;
               int ci = this.index(cx, cz);
               if (this.aprons.add(key(cx, y, cz))) {
                  this.apronCells.add(new int[]{cx, y, cz, ci >= 0 && f.room[ci] != 0 ? 1 : 0});
               }
            }
         }
         // (Its facing: the way one walks through it from a's side.)
         int facing = sx == 1 ? 1 : sx == -1 ? 3 : sz == 1 ? 2 : 0;
         for (int wide = left; wide <= right; wide++) {
            for (int t = runs[wide - left][0]; t <= runs[wide - left][1]; t++) {
               int wx = best[0] + t * sx + wide * sz;
               int wz = best[1] + t * sz + wide * sx;
               for (int k = 1; k <= high; k++) {
                  boolean leaf = !gate && t == 0;
                  this.put(leaf ? new ChunkWork.Block(wx, y + k, wz, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, facing)
                     : new ChunkWork.Block(wx, y + k, wz, Material.AIR));
               }
            }
         }
         // (A house's big openings shut (the user, 2026-11-03: "why is the entrance just open like this?"): leaves across its
         // first block, the double door in its middle two; riders get down and lead their horses through.)
         if (gate && this.p.house()) {
            this.gateLeaf(best[0] + left * sz, best[1] + left * sx, sz, sx, right - left + 1, -left, y, high, facing);
         }
         this.doorways.add(new Doorway(best[0], best[1], y, sx, sz, best[4], left, right, high, door.a(), door.b()));
      }
   }

   /**
    * A doorway laid: its middle's first wall block from a's side (x, z), its floor, the way through from a (sx, sz), the
    * wall's depth, its width either side of the middle (left, right; across is (sz, sx)), its height and its rooms.
    */
   /** How far a dirt path runs out over the grass from a house's door to the outside. */
   static final int PATH_OUT = 4;

   /**
    * The dirt paths (the user, 2026-11-03, MF-8: "dirt path blocks near entrances"): out from each of the house's doors to
    * the outside, at least three wide, PATH_OUT blocks over the grass; in the fortified house each wall gate's way on through
    * the yard to the house as wide as the gate.
    */
   private void paths() {
      for (Doorway d : this.doorways) {
         boolean before = this.yard(d.a());
         if (d.y() != this.base || !before && !this.yard(d.b())) {
            continue;
         }
         // (Its rows out as far as all of them lie open, so it ends square.)
         boolean narrow = d.right() - d.left() < 2;
         int c0 = d.left() - (narrow ? 1 : 0);
         int c1 = d.right() + (narrow ? 1 : 0);
         int rows = 0;
         for (boolean open = true; open && rows < PATH_OUT; rows += open ? 1 : 0) {
            int t = before ? -1 - rows : d.len() + rows;
            for (int c = c0; c <= c1; c++) {
               open &= this.pathable(d.x() + t * d.sx() + c * d.sz(), d.z() + t * d.sz() + c * d.sx());
            }
         }
         for (int k = 0; k < rows; k++) {
            int t = before ? -1 - k : d.len() + k;
            for (int c = c0; c <= c1; c++) {
               this.path(d.x() + t * d.sx() + c * d.sz(), d.z() + t * d.sz() + c * d.sx());
            }
         }
      }
      // (A castle's drums: from the door at each one's foot, straight out from the drum.)
      for (Map.Entry<CastlePlan.Shape, int[]> e : this.towers == null ? List.<Map.Entry<CastlePlan.Shape, int[]>>of() : this.towers.feet.entrySet()) {
         double[] c = e.getKey().circle();
         int[] o = e.getValue();
         double dx = o[0] + 0.5 - c[0];
         double dz = o[2] + 0.5 - c[1];
         int sx = Math.abs(dx) >= Math.abs(dz) ? (int)Math.signum(dx) : 0;
         int sz = sx == 0 ? (int)Math.signum(dz) : 0;
         int rows = 0;
         for (boolean open = true; open && rows < PATH_OUT; rows += open ? 1 : 0) {
            for (int k = -1; k <= 1; k++) {
               open &= this.pathable(o[0] + rows * sx + k * sz, o[2] + rows * sz + k * sx);
            }
         }
         for (int r = 0; r < rows; r++) {
            for (int k = -1; k <= 1; k++) {
               this.path(o[0] + r * sx + k * sz, o[2] + r * sz + k * sx);
            }
         }
      }
      for (int x = PlanFort.FRONT_X; this.fort != null && x < PlanFort.FRONT_X + PlanFort.GATE_W; x++) {
         for (int z = this.fort.wz1 - PlanFort.THICK - 1; this.path(x, z); z--) {
            // (On to the house.)
         }
      }
      for (int x = PlanFort.BACK_X; this.fort != null && x < PlanFort.BACK_X + PlanFort.GATE_W; x++) {
         for (int z = this.fort.wz0 + PlanFort.THICK + 1; this.path(x, z); z++) {
            // (On to the house.)
         }
      }
   }

   /** The gates shut (shutGates): each one's doors {x, floor y, z}, for the tests. */
   final List<int[]> shut = new ArrayList<>();

   /**
    * The castle's gates shut (1b.14, "paths and real gate doors": the fortified mansion's "Shut gate + 2-wide door"): each
    * ground-floor gate in a ring's outer face (the city's gate, the capital's outer and inner gates) a timber leaf across
    * the middle row of its wall, a double door two wide in it facing in, the leaf whole over the door (1e.8); a gate at a
    * passage's inner end stays open.
    */
   private void shutGates() {
      double[] mid = this.p.rings.isEmpty() ? new double[]{0.0, 0.0} : PlanFaces.centre(this.p.rings.get(0).outer());
      for (Doorway d : this.doorways) {
         CastlePlan.Door door = null;
         for (CastlePlan.Door o : this.p.doors) {
            if (o.kind().equals("gate") && o.floor().equals("G") && o.pt() != null && o.a().equals(d.a()) && o.b().equals(d.b())) {
               door = o;
            }
         }
         if (door == null || d.y() != this.base) {
            continue;
         }
         boolean face = false;
         for (CastlePlan.Ring r : this.p.rings) {
            face |= edgeDistance(r.outer(), door.pt()[0], door.pt()[1]) < 2.0;
         }
         if (!face) {
            continue;
         }
         int t = d.len() / 2;
         int wide = d.right() - d.left() + 1;
         int x = d.x() + t * d.sx() + d.left() * d.sz();
         int z = d.z() + t * d.sz() + d.left() * d.sx();
         boolean in = d.sx() * (mid[0] - door.pt()[0]) + d.sz() * (mid[1] - door.pt()[1]) > 0.0;
         int facing = in ? facing(d.sx(), d.sz()) : facing(-d.sx(), -d.sz());
         int at = (wide - 1) / 2;
         this.gateLeaf(x, z, d.sz(), d.sx(), wide, at, d.y(), d.high(), facing);
         this.shut.add(new int[]{x + at * d.sz(), d.y(), z + at * d.sx()});
      }
   }

   /** Whether a door's side is the open ground a path runs out over: a house's outside; a castle's court, garden or ward too. */
   private boolean yard(String id) {
      return "out".equals(id) || !this.p.house() && ("court".equals(id) || "garden".equals(id) || "ward".equals(id));
   }

   /** A dirt path block at (x, z) where grass lies open: whether it was laid (or lay there). */
   private boolean path(int x, int z) {
      if (!this.pathable(x, z)) {
         return false;
      }
      this.put(x, this.base, z, Material.DIRT_PATH);
      return true;
   }

   /** Whether (x, z) is grass (or a path) open over it. */
   private boolean pathable(int x, int z) {
      Material m = this.at(x, this.base, z);
      return (m == Material.GRASS || m == Material.DIRT_PATH) && this.open(x, this.base + 1, z);
   }

   private record Doorway(int x, int z, int y, int sx, int sz, int len, int left, int right, int high, String a, String b) {
   }

   /** The doorways laid, for the house's boards. */
   private final List<Doorway> doorways = new ArrayList<>();
   /** The blocks a house's door boards took, key(x, y, z). */
   private final Set<Long> boardCells = new HashSet<>();

   /** The way (0 north to 3 west, WAYS') a step (dx, dz) goes. */
   static int way(int dx, int dz) {
      return dz == -1 ? 0 : dx == 1 ? 1 : dz == 1 ? 2 : 3;
   }

   /**
    * A gate shut (the user's pick of 2026-11-03, "Shut gate + 2-wide door"; the town gates' look, `ChunkLayout.gateLeaf`):
    * planks across the opening from its first block (x, z) along (ax, az), `wide` blocks, `high` over the floor at y; a
    * double door two high in the blocks `door` and `door + 1` (the middle two, or a half block toward the far end where
    * the width is odd), facing the way through, each hinged on its outer side; open over the door up to the gate's top
    * (the user, 2026-11-03: "the double door leading outside shouldnt have 2x2 blocks above it, so horses can properly pass
    * through").
    */
   void gateLeaf(int x, int z, int ax, int az, int wide, int door, int y, int high, int facing) {
      int plus = way(ax, az);
      for (int i = 0; i < wide; i++) {
         boolean inDoor = i == door || i == door + 1;
         int partner = i == door ? plus : (plus + 2) % 4;
         int f = facing | (partner == (facing + 3) % 4 ? Material.HINGE_RIGHT : 0);
         int cx = x + i * ax;
         int cz = z + i * az;
         for (int k = 1; k <= high; k++) {
            // (A castle's leaf whole over its door: the user's 33rd list, 1e.8, "put wood block on top of doors", pick "Fill
            // with wood", riders get down; a house's open over it still.)
            if (inDoor && k > 2 && this.p.house()) {
               this.put(cx, y + k, cz, Material.AIR);
               continue;
            }
            this.put(inDoor && k <= 2 ? new ChunkWork.Block(cx, y + k, cz, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, f)
               : new ChunkWork.Block(cx, y + k, cz, Material.GATE_LEAF));
         }
      }
   }

   /** The ways a board can look, 0 north to 3 west (ChunkWork.Board's). */
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** Rooms with no name worth a board. */
   private static final java.util.Set<String> NAMELESS = java.util.Set.of("corridor", "approach");

   /**
    * A name board in every room (the user's 28th list, 0z.7, "put a sign board in each room with its name so i can judge
    * better"): on the inside of a doorway's wall, over the opening, else on the wall nearest the room's middle; three blocks
    * over its floor (two in a low room), on a plain wall, nothing there or a picture near; facing into the room. A house's
    * rooms are named over the doors leading into them instead (`doorBoards`), this board only where none could be.
    */
   private void boards() {
      Set<String> named = this.p.house() ? this.doorBoards() : Set.of();
      for (Floor f : this.grids.values()) {
         for (int r = 0; r < f.rooms.size(); r++) {
            CastlePlan.Room room = f.rooms.get(r);
            if (room.status().equals("yard") || room.status().equals("void") || NAMELESS.contains(room.label()) || named.contains(room.id())) {
               continue;
            }
            int y = this.base + room.y0();
            int by = y + Math.min(3, room.h() - 1);
            if (by < y + 2) {
               continue;
            }
            double mx = 0.0;
            double mz = 0.0;
            int cells = 0;
            for (int i = 0; i < f.room.length; i++) {
               if (f.room[i] == r + 1 && !f.wall[i]) {
                  mx += this.x0 + i % this.w + 0.5;
                  mz += this.z0 + i / this.w + 0.5;
                  cells++;
               }
            }
            if (cells == 0) {
               continue;
            }
            mx /= cells;
            mz /= cells;
            int[] best = null;
            double score = Double.MAX_VALUE;
            for (int i = 0; i < f.room.length; i++) {
               int x = this.x0 + i % this.w;
               int z = this.z0 + i / this.w;
               if (f.room[i] != r + 1 || f.wall[i] || this.at(x, by, z) != null && this.at(x, by, z) != Material.AIR || this.pictureNear(x, by, z)
                  || this.boardCells.contains(key(x, by, z))) {
                  continue;
               }
               for (int s = 0; s < 4; s++) {
                  int wx = x + WAYS[s][0];
                  int wz = z + WAYS[s][1];
                  Material m = this.at(wx, by, wz);
                  if (m != Material.WALL && m != Material.WALL_DARK) {
                     continue;
                  }
                  // (Over a doorway: its opening under the wall there, a door or open.)
                  boolean doorway = this.passable(wx, y + 1, wz) && this.passable(wx, y + 2, wz) && this.at(wx, y + 1, wz) != Material.CARPET;
                  double sc = (doorway ? 0.0 : 1000.0) + Math.hypot(x + 0.5 - mx, z + 0.5 - mz);
                  if (sc < score) {
                     score = sc;
                     best = new int[]{x, z, (s + 2) % 4};
                  }
               }
            }
            if (best != null) {
               this.boards.add(new ChunkWork.Board(best[0], by, best[1], best[2], false, boardLines(room.label())));
            }
         }
      }
   }

   /**
    * A house's name boards (the user, 2026-11-03: "all rooms have signboards with the room name above the doors leading to
    * them"): on each side of every doorway the name of the room it leads into, on the wall over the opening facing the way
    * one comes; beside a gate instead (a floor beam runs over it), two over its floor, the far side if the near is taken.
    * A picture the board would cover comes down. The rooms named.
    */
   private Set<String> doorBoards() {
      Set<String> named = new HashSet<>();
      for (Doorway d : this.doorways) {
         for (int side = 0; side < 2; side++) {
            String into = side == 0 ? d.b() : d.a();
            CastlePlan.Room room = this.p.by.get(into);
            if (room == null || room.graph() || room.status().equals("yard") || room.status().equals("void") || NAMELESS.contains(room.label())) {
               continue;
            }
            // (This side's face of the wall: its first block from a's side, its last from b's.)
            int t = side == 0 ? 0 : d.len() - 1;
            int out = side == 0 ? -1 : 1;
            boolean gate = d.high() > 2;
            int by = d.y() + (gate ? 2 : d.high() + 1);
            for (int c : gate ? new int[]{d.right() + 1, d.left() - 1} : new int[]{0}) {
               int wx = d.x() + t * d.sx() + c * d.sz();
               int wz = d.z() + t * d.sz() + c * d.sx();
               int bx = wx + out * d.sx();
               int bz = wz + out * d.sz();
               Material m = this.at(wx, by, wz);
               Material here = this.at(bx, by, bz);
               if (m != Material.WALL && m != Material.WALL_DARK || here != null && here != Material.AIR || !this.boardCells.add(key(bx, by, bz))) {
                  continue;
               }
               this.things.removeIf(k -> Math.abs(k.x() - bx) + Math.abs(k.z() - bz) <= 2 && k.y() >= by - 3 && k.y() <= by + 1);
               this.boards.add(new ChunkWork.Board(bx, by, bz, way(out * d.sx(), out * d.sz()), false, boardLines(room.label())));
               named.add(into);
               break;
            }
         }
      }
      return named;
   }

   /** Whether an entity (a painting, a frame, a stand) is near a block: a board there would cover it. */
   private boolean pictureNear(int x, int y, int z) {
      for (ChunkWork.Thing t : this.things) {
         if (Math.abs(t.x() - x) + Math.abs(t.z() - z) <= 2 && t.y() >= y - 3 && t.y() <= y + 1) {
            return true;
         }
      }
      return false;
   }

   /** A room's name on a sign's lines: words run together up to 15 letters a line, four lines at most. */
   static List<String> boardLines(String label) {
      List<String> lines = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : label.split(" ")) {
         if (line.length() > 0 && line.length() + 1 + word.length() > 15) {
            lines.add(line.toString());
            line.setLength(0);
         }
         line.append(line.length() == 0 ? "" : " ").append(word);
      }
      if (line.length() > 0) {
         lines.add(line.toString());
      }
      return lines.size() > 4 ? lines.subList(0, 4) : lines;
   }

   private boolean passable(int x, int y, int z) {
      Material m = this.at(x, y, z);
      return m == null || m == Material.AIR || m == Material.DOOR_LOWER || m == Material.DOOR_UPPER || m == Material.CARPET;
   }

   /** From a solid block, along (sx, sz) to the first block not solid: {its x, its z, the solid run's length}; null past 8. */
   private int[] run(Floor f, int x, int z, int sx, int sz) {
      for (int t = 1; t <= 8; t++) {
         int i = this.index(x + t * sx, z + t * sz);
         if (i < 0) {
            return null;
         }
         if (!f.solid(i)) {
            return new int[]{x + t * sx, z + t * sz, t};
         }
      }
      return null;
   }

   /** The built blocks laid into a picture of the whole castle, `below` blocks under the ground floor to `above` over it. */
   BenchPicture picture(Style.Climate climate, int below, int above) {
      BenchPicture pic = new BenchPicture(this.x0, this.base - below, this.z0, this.w, below + above, this.d, climate);
      for (ChunkWork.Block b : this.blocks.values()) {
         if (b.material() != Material.AIR) {
            pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
         }
      }
      return pic;
   }
}
