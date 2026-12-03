/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.List;

/**
 * Castle step E1 (`docs/CASTLES.md` §0 "E plan"; the user's picks CA-8, "dungeons underneath"): the dungeon under the
 * keep. Its floor lies one storey under the castle's ground floor; the keep's spiral stair goes on one turn down to it,
 * and the keep's base is the guard room. Out from the keep along the four axes run corridors three wide and four high,
 * ceiled at the yard's level, as far as the castle's footprint allows (at most MAX_RUN past the keep), walled in dark
 * stone; along both their sides cells three by three behind iron bars. Worked out once per castle and read per column,
 * so every chunk builds its own share alike.
 * <p>
 * The 26th list (2026-10-20): each cell has an iron door in its bars, a button beside it on the corridor's wall and a
 * plate inside it (no one shut in for good), a bed and a cauldron (0x.21, "the jails underneath castle should have iron
 * doors, and a couldron and a bed inside"); the corridors stop short of the crypt and the cellars, and the guard room
 * keeps no stores (0x.31, "right now the jails and some of the storages are in the same room").
 */
final class CastleDungeon {
   /** The corridors' height (blocks of room), the cells', and how far past the keep a corridor runs at most and at least. */
   static final int HEIGHT = 4;
   static final int CELL_HEIGHT = 3;
   static final int MAX_RUN = 24;
   static final int MIN_RUN = 8;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   private static final int NONE = 0;
   private static final int CORRIDOR = 1;
   private static final int CELL = 2;
   private static final int BARS = 3;
   private static final int SHELL = 4;

   private final CastleShell s;
   private final PolygonCastle c;
   private final PolygonCastle.Tower keep;
   /** The dungeon's floor block (the corridors' and the guard room's), and the treasure vault's under it (step E2). */
   final int floor;
   final int vault;
   private final int mx;
   private final int mz;
   /** Where the corridors start out from the keep's middle (past its spiral), and where each ends (0: none that way). */
   private final int from;
   private final int reach;
   final int[] run = new int[4];

   CastleDungeon(CastleShell s) {
      this.s = s;
      this.c = s.c;
      this.keep = s.c.keep;
      this.floor = this.c.floor - PolygonCastle.STOREY;
      this.vault = this.floor - PolygonCastle.STOREY;
      int[] m = this.keep == null ? new int[2] : CastleShell.middle(this.keep);
      this.mx = m[0];
      this.mz = m[1];
      this.from = 2;
      this.reach = this.keep == null ? 0 : (int)Math.ceil(this.keep.r());
      if (this.keep == null) {
         return;
      }

      List<double[]> outer = java.util.Arrays.asList(this.c.outer);
      for (int w = 0; w < 4; w++) {
         int[] perp = WAYS[(w + 1) % 4];
         int last = 0;
         for (int t = this.reach; t <= this.reach + MAX_RUN; t++) {
            boolean fits = true;
            for (int u = -7; u <= 7 && fits; u += 7) {
               double px = this.mx + WAYS[w][0] * t + perp[0] * u + 0.5;
               double pz = this.mz + WAYS[w][1] * t + perp[1] * u + 0.5;
               fits = Shapes.inside(outer, px, pz) && Shapes.edge(px, pz, outer) >= 4.0;
            }

            // (Its cells and their walls, and the end wall past them, a block clear of the crypt and the cellars.)
            for (int ahead = 0; ahead <= 2 && fits; ahead++) {
               for (int u = -7; u <= 7 && fits; u++) {
                  int bx = this.mx + WAYS[w][0] * (t + ahead) + perp[0] * u;
                  int bz = this.mz + WAYS[w][1] * (t + ahead) + perp[1] * u;
                  fits = !s.crypt.covers(bx, bz) && !s.cellar.covers(bx, bz);
               }
            }

            if (!fits) {
               break;
            }

            last = t;
         }

         this.run[w] = last - this.reach >= MIN_RUN ? last : 0;
      }
   }

   /** Its bounds {x0, z0, x1, z1}: the guard room and the corridors with their cells and walls (the workbench's close look). */
   int[] box() {
      int[] b = {this.mx - this.reach - 1, this.mz - this.reach - 1, this.mx + this.reach + 1, this.mz + this.reach + 1};
      for (int w = 0; w < 4; w++) {
         if (this.run[w] == 0) {
            continue;
         }

         int[] perp = WAYS[(w + 1) % 4];
         for (int[] p : new int[][]{{this.run[w] + 1, -6}, {this.run[w] + 1, 6}}) {
            int x = this.mx + WAYS[w][0] * p[0] + perp[0] * p[1];
            int z = this.mz + WAYS[w][1] * p[0] + perp[1] * p[1];
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], z);
            b[2] = Math.max(b[2], x);
            b[3] = Math.max(b[3], z);
         }
      }

      return b;
   }

   /** The first cell's bounds {x0, z0, x1, z1} with the corridor before it and the cells across (a close look), or null. */
   int[] cellBox() {
      for (int w = 0; w < 4; w++) {
         int a = this.reach + 3;
         if (this.run[w] == 0 || this.cellAt(w, a) != a) {
            continue;
         }

         int[] perp = WAYS[(w + 1) % 4];
         int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
         for (int[] p : new int[][]{{a - 2, -6}, {a - 2, 6}, {a + 4, -6}, {a + 4, 6}}) {
            int x = this.mx + WAYS[w][0] * p[0] + perp[0] * p[1];
            int z = this.mz + WAYS[w][1] * p[0] + perp[1] * p[1];
            b[0] = Math.min(b[0], x);
            b[1] = Math.min(b[1], z);
            b[2] = Math.max(b[2], x);
            b[3] = Math.max(b[3], z);
         }

         return b;
      }

      return null;
   }

   /** Whether a castle has a dungeon (a keep and at least one corridor). */
   boolean any() {
      return this.keep != null && (this.run[0] > 0 || this.run[1] > 0 || this.run[2] > 0 || this.run[3] > 0);
   }

   /** A column's kind in the corridors and cells (its corridor's way in kind[1], the place along in kind[2]), by the corridors' layout. */
   private int[] kind(int x, int z) {
      int best = NONE;
      int[] got = {NONE, -1, 0};
      for (int w = 0; w < 4; w++) {
         if (this.run[w] == 0) {
            continue;
         }

         int[] perp = WAYS[(w + 1) % 4];
         int t = (x - this.mx) * WAYS[w][0] + (z - this.mz) * WAYS[w][1];
         int u = (x - this.mx) * perp[0] + (z - this.mz) * perp[1];
         int a = Math.abs(u);
         int r = this.run[w];
         int cell = this.cellAt(w, t);
         int k = NONE;
         if (t < this.from || t > r + 1) {
            k = NONE;
         } else if (t == r + 1) {
            k = a <= 2 || a <= 6 && this.cellWall(w, t) ? SHELL : NONE;
         } else if (a <= 1) {
            k = CORRIDOR;
         } else if (a == 2) {
            k = cell >= 0 ? BARS : SHELL;
         } else if (a <= 5) {
            k = cell >= 0 ? CELL : this.cellWall(w, t) ? SHELL : NONE;
         } else if (a == 6) {
            k = cell >= 0 || this.cellWall(w, t) ? SHELL : NONE;
         }

         if (k != NONE && (best == NONE || k < best)) {
            best = k;
            got = new int[]{k, w, t};
         }
      }

      return got;
   }

   /** The first place along of the cell (three along) a place on corridor w falls in, or -1: every four from the keep's ring on. */
   private int cellAt(int w, int t) {
      int first = this.reach + 3;
      if (t < first) {
         return -1;
      }

      int a = first + (t - first) / 4 * 4;
      return t - a <= 2 && a + 3 <= this.run[w] ? a : -1;
   }

   /** Whether a place along is a cell's end wall: just before the first cell, or just after each cell. */
   private boolean cellWall(int w, int t) {
      int first = this.reach + 3;
      return t == first - 1 && first + 3 <= this.run[w] || t > first && (t - first) % 4 == 3 && this.cellAt(w, t - 1) >= 0;
   }

   /** Whether a block lies inside the keep (not its ring). */
   private boolean inKeep(int x, int z) {
      return this.c.towerAt(x + 0.5, z + 0.5) == this.keep && !CastleShell.isRing(this.keep, x, z);
   }

   /** The dungeon's blocks in a column, laid after the castle's own (so the carved air stands). */
   void column(int x, int z, List<ChunkWork.Block> out) {
      if (!this.any()) {
         return;
      }

      int[] k = this.kind(x, z);
      boolean keepBlock = this.c.towerAt(x + 0.5, z + 0.5) == this.keep;
      int top = this.c.floor - 1;
      if (keepBlock && CastleShell.isRing(this.keep, x, z)) {
         // The keep's ring down to the vault's floor, open where a corridor goes out through it.
         for (int y = this.vault; y <= top; y++) {
            boolean open = k[0] == CORRIDOR && y > this.floor && y <= this.floor + HEIGHT;
            out.add(new ChunkWork.Block(x, y, z, open ? Material.AIR : Material.WALL_DARK));
         }

         if (k[0] == CORRIDOR) {
            out.add(new ChunkWork.Block(x, this.floor, z, Material.CELLAR_FLOOR));
         }

         return;
      }

      if (keepBlock) {
         this.guardRoom(x, z, out);
         return;
      }

      switch (k[0]) {
         case CORRIDOR -> {
            out.add(new ChunkWork.Block(x, this.floor, z, Material.CELLAR_FLOOR));
            for (int y = this.floor + 1; y <= this.floor + HEIGHT; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.AIR));
            }

            out.add(new ChunkWork.Block(x, this.floor + HEIGHT + 1, z, Material.WALL_DARK));
            // (Little light: a lantern every eight blocks down the corridor's middle.)
            int[] perp = WAYS[(k[1] + 1) % 4];
            int u = (x - this.mx) * perp[0] + (z - this.mz) * perp[1];
            if (u == 0 && Math.floorMod(k[2] - this.reach, 8) == 4) {
               out.add(new ChunkWork.Block(x, this.floor + HEIGHT, z, Material.LANTERN_HANGING));
            }

            // (A cell's button on the wall just before its door, at hand height, facing into the corridor: it opens the
            // door through the wall.)
            if (Math.abs(u) == 1 && this.cellAt(k[1], k[2] + 1) == k[2] + 1) {
               out.add(new ChunkWork.Block(x, this.floor + 2, z, Material.BUTTON, Material.Shape.FULL, this.toCorridor(k[1], u)));
            }
         }
         case CELL -> {
            out.add(new ChunkWork.Block(x, this.floor, z, Material.CELLAR_FLOOR));
            for (int y = this.floor + 1; y <= this.floor + CELL_HEIGHT; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.AIR));
            }

            for (int y = this.floor + CELL_HEIGHT + 1; y <= this.floor + HEIGHT + 1; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
            }

            this.cellFurniture(k, x, z, out);
         }
         case BARS -> {
            out.add(new ChunkWork.Block(x, this.floor, z, Material.CELLAR_FLOOR));
            int[] perp = WAYS[(k[1] + 1) % 4];
            int u = (x - this.mx) * perp[0] + (z - this.mz) * perp[1];
            if (this.cellAt(k[1], k[2]) == k[2]) {
               // The cell's iron door, at its first place along (by its end wall), facing out to the corridor.
               int facing = this.toCorridor(k[1], u) | Material.DOOR_IRON;
               out.add(new ChunkWork.Block(x, this.floor + 1, z, Material.DOOR_LOWER, Material.Shape.FULL, facing));
               out.add(new ChunkWork.Block(x, this.floor + 2, z, Material.DOOR_UPPER, Material.Shape.FULL, facing));
               out.add(new ChunkWork.Block(x, this.floor + 3, z, Material.WALL_DARK));
            } else if (this.cellAt(k[1], k[2] - 1) == k[2] - 1) {
               // (Beside the door a stone jamb, not bars: bars do not join a door, and read as a gap beside it (the 36th
               // list's 1h.2, "fix the missing blocks on side of the iron doors of jails under castles").)
               for (int y = this.floor + 1; y <= this.floor + CELL_HEIGHT; y++) {
                  out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
               }
            } else {
               for (int y = this.floor + 1; y <= this.floor + CELL_HEIGHT; y++) {
                  out.add(new ChunkWork.Block(x, y, z, Material.PORTCULLIS));
               }
            }

            for (int y = this.floor + CELL_HEIGHT + 1; y <= this.floor + HEIGHT + 1; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
            }
         }
         case SHELL -> {
            for (int y = this.floor; y <= this.floor + HEIGHT + 1; y++) {
               out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
            }
         }
         default -> {
         }
      }
   }

   /** The way (0 north to 3 west) from a cell on side u of corridor w toward the corridor. */
   private int toCorridor(int w, int u) {
      return u > 0 ? (w + 3) % 4 : (w + 1) % 4;
   }

   /**
    * A cell's furniture (0x.21), by its place (three along from its door's end, three across from the bars): a plate
    * inside the door (it opens the iron door from within), a bed along the back wall, a cauldron in the back corner by
    * the door's end.
    */
   private void cellFurniture(int[] k, int x, int z, List<ChunkWork.Block> out) {
      int w = k[1];
      int a = this.cellAt(w, k[2]);
      int along = k[2] - a;
      int[] perp = WAYS[(w + 1) % 4];
      int u = (x - this.mx) * perp[0] + (z - this.mz) * perp[1];
      int across = Math.abs(u) - 3;
      int y = this.floor + 1;
      if (along == 0 && across == 0) {
         out.add(new ChunkWork.Block(x, y, z, Material.TABLE_TOP));
      } else if (along == 0 && across == 2) {
         out.add(new ChunkWork.Block(x, y, z, Material.TROUGH));
      } else if (across == 2) {
         // (The bed's head at the far end, its foot toward the door's end; a brown blanket.)
         out.add(new ChunkWork.Block(x, y, z, along == 2 ? Material.BED_HEAD : Material.BED_FOOT, Material.Shape.FULL, 12 << 2 | w));
      }
   }

   /**
    * The guard room, the keep's base from the dungeon's floor to the ground floor: paved, open but for the newel and the
    * spiral stair's one turn down (the ground floor open over the spiral's blocks), lanterns under the ground floor. (Its
    * supply barrels and chest are gone: no stores by the jail, 0x.31.)
    */
   private void guardRoom(int x, int z, List<ChunkWork.Block> out) {
      PolygonCastle c = this.c;
      int sp = CastleShell.spiral(this.keep, x, z);
      out.add(new ChunkWork.Block(x, this.vault, z, Material.CELLAR_FLOOR));
      if (sp == -1) {
         for (int y = this.vault + 1; y <= c.floor; y++) {
            out.add(new ChunkWork.Block(x, y, z, Material.WALL));
         }

         return;
      }

      for (int y = this.vault + 1; y < c.floor; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.AIR));
      }

      if (sp >= 0) {
         // Two turns of the spiral down, the same helix as the keep's above: a step a block, on this block at the ground
         // floor's height less eight (then sixteen) plus its place; the ground floor and the guard room's floor open over
         // it (the last step of each turn is at their height): to the guard room, then on to the vault (E2).
         out.add(new ChunkWork.Block(x, c.floor, z, Material.AIR));
         out.add(new ChunkWork.Block(x, c.floor + sp - 7, z, Material.STAIR, Material.Shape.STAIRS, CastleShell.spiralFacing(sp)));
         out.add(new ChunkWork.Block(x, c.floor + sp - 15, z, Material.STAIR, Material.Shape.STAIRS, CastleShell.spiralFacing(sp)));
         return;
      }

      // The guard room's floor over the vault, the vault's lanterns under it, and along its ring the treasure (E2): the
      // treasury's chests (gold and emeralds, ChunkBuilder.loot), barrels, a candle on some chests.
      out.add(new ChunkWork.Block(x, this.floor, z, Material.CELLAR_FLOOR));
      if (this.strongRoom(x, z, out)) {
         return;
      }

      boolean ringSide = false;
      for (int[] d : WAYS) {
         ringSide |= CastleShell.isRing(this.keep, x + d[0], z + d[1]);
      }

      int treasure = Math.floorMod(x * 13 + z * 7, 4);
      if (ringSide && treasure < 3) {
         out.add(new ChunkWork.Block(x, this.vault + 1, z, treasure == 2 ? Material.BARREL : Material.LOOT_CHEST, Material.Shape.FULL,
            Material.LOOT_TREASURY << 2));
         if (treasure == 0) {
            out.add(new ChunkWork.Block(x, this.vault + 2, z, Material.CANDLE, Material.Shape.FULL, 2));
         }
      }

      if (Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 2) {
         out.add(new ChunkWork.Block(x, this.floor - 1, z, Material.LANTERN_HANGING));
      }

      // (Off the stair and the corridors' ways: lanterns, and by the ring the supplies.)
      int[] k = this.kind(x, z);
      boolean way = k[0] == CORRIDOR;
      for (int w = 0; w < 4 && !way; w++) {
         int[] perp = WAYS[(w + 1) % 4];
         int u = (x - this.mx) * perp[0] + (z - this.mz) * perp[1];
         int t = (x - this.mx) * WAYS[w][0] + (z - this.mz) * WAYS[w][1];
         way = this.run[w] > 0 && Math.abs(u) <= 2 && t > 0;
      }

      if (Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0) {
         out.add(new ChunkWork.Block(x, c.floor - 1, z, Material.LANTERN_HANGING));
      }
   }

   /**
    * The spiral's foot in the vault walled round, two blocks out from its steps, with an iron door on the way off its
    * last step (east: the spiral's first block; a floor block between, as a half step's top is too high to pass under the
    * door's lintel) and a button either side of it (the treasure behind an iron door: E2). Whether this block is that
    * wall's; the guard room's floor over it is laid already.
    */
   private boolean strongRoom(int x, int z, List<ChunkWork.Block> out) {
      int[] m = CastleShell.middle(this.keep);
      int dx = x - m[0];
      int dz = z - m[1];
      if (Math.max(Math.abs(dx), Math.abs(dz)) != 3) {
         // (By the wall's block north of the door, either side of it: the buttons, facing out from it.)
         if ((dx == 4 || dx == 2) && dz == -1) {
            out.add(new ChunkWork.Block(x, this.vault + 2, z, Material.BUTTON, Material.Shape.FULL, dx == 4 ? 1 : 3));
         }

         return false;
      }

      for (int y = this.vault + 1; y < this.floor; y++) {
         out.add(new ChunkWork.Block(x, y, z, Material.WALL_DARK));
      }

      if (dx == 3 && dz == 0) {
         // The door, facing out (east) to the vault.
         out.add(new ChunkWork.Block(x, this.vault + 1, z, Material.DOOR_LOWER, Material.Shape.FULL, 1 | Material.DOOR_IRON));
         out.add(new ChunkWork.Block(x, this.vault + 2, z, Material.DOOR_UPPER, Material.Shape.FULL, 1 | Material.DOOR_IRON));
      }

      return true;
   }

   /** Whether a block is one of a corridor's (the walk test looks for one stood on). */
   boolean corridor(int x, int z) {
      return this.any() && this.kind(x, z)[0] == CORRIDOR && this.c.towerAt(x + 0.5, z + 0.5) != this.keep;
   }

   /** Whether a block is inside the keep's base (the guard room, and the vault under it). */
   boolean guardRoom(int x, int z) {
      return this.any() && this.inKeep(x, z);
   }
}
