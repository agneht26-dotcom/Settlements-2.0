/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * The fortified mansion's wall (the user, 2026-11-03: "5 blocks out, and the wall and towers itself should have more
 * width and should be like the current town walls and towers"; picks "Stone, market-town wall", "Small timber, 3x3",
 * "5x5 with a roof"; the plan `tools/claude/mansion_plans.py`, its `fort_svg`): a stone wall 3 thick and 6 high, 5 clear
 * blocks out from the house's walls all round; a walk 2 wide on top behind merlons on the outer row; the gates 5 wide
 * and 5 high, the front one on the street's way in, the back one on the stables' way out; a flight up each wall as
 * the castle walls' (`flight`); six timber towers 5 x 5 on posts (the corners and either side of the front gate), each a platform
 * 3 over the walk with a rail, a ladder up from the walk and a pyramid roof. Laid after the house, with `put`, so no
 * roof or furniture pass touches it. World blocks: the house's walls stand on x 0..41, z 0..37 (the plan's 42 x 38).
 */
final class PlanFort {
   static final int GAP = 5;
   static final int THICK = 3;
   static final int HIGH = 6;
   /** The gates: their first block across and their width; 5 high. */
   static final int FRONT_X = 19;
   static final int BACK_X = 21;
   static final int GATE_W = 5;
   static final int GATE_H = 5;
   static final int TOWER = 5;

   private final PlanBuilder b;
   /** The wall's outer faces' blocks: west, back (north), east, front (south). */
   final int wx0;
   final int wz0;
   final int wx1;
   final int wz1;
   /** The towers laid: their first block each way (for the bench). */
   final List<int[]> towers = new ArrayList<>();
   /** The flights' blocks, key(x, 0, z) (for the bench). */
   final java.util.Set<Long> flights = new java.util.HashSet<>();
   /** The yard garden's planted blocks, key(x, 0, z) (for the bench: not the house's, nothing to keep clear of). */
   final java.util.Set<Long> garden = new java.util.HashSet<>();
   /** The buttresses every this many blocks along the wall's outside. */
   static final int BUTTRESS_EVERY = 6;

   PlanFort(PlanBuilder b, int houseX1, int houseZ1) {
      this.b = b;
      this.wx0 = -GAP - THICK;
      this.wz0 = -GAP - THICK;
      this.wx1 = houseX1 + GAP + THICK;
      this.wz1 = houseZ1 + GAP + THICK;
   }

   /** Whether (x, z) is in the wall's band. */
   boolean band(int x, int z) {
      boolean out = x >= this.wx0 && x <= this.wx1 && z >= this.wz0 && z <= this.wz1;
      boolean in = x >= this.wx0 + THICK && x <= this.wx1 - THICK && z >= this.wz0 + THICK && z <= this.wz1 - THICK;
      return out && !in;
   }

   /** Whether (x, z) is on the band's outer row. */
   private boolean outer(int x, int z) {
      return x == this.wx0 || x == this.wx1 || z == this.wz0 || z == this.wz1;
   }

   /** Whether (x, z) is in a gate's way through the wall. */
   boolean gate(int x, int z) {
      boolean front = z >= this.wz1 - THICK + 1 && x >= FRONT_X && x < FRONT_X + GATE_W;
      boolean back = z <= this.wz0 + THICK - 1 && x >= BACK_X && x < BACK_X + GATE_W;
      return front || back;
   }

   private boolean inTower(int x, int z) {
      for (int[] t : this.towers) {
         if (x >= t[0] && x < t[0] + TOWER && z >= t[1] && z < t[1] + TOWER) {
            return true;
         }
      }
      return false;
   }

   void lay() {
      int y0 = this.b.base;
      // The towers' places first (the merlons run on unbroken under them).
      int mid = THICK / 2;
      int[][] centres = {{this.wx0 + mid, this.wz0 + mid}, {this.wx1 - mid, this.wz0 + mid}, {this.wx0 + mid, this.wz1 - mid},
         {this.wx1 - mid, this.wz1 - mid}, {FRONT_X - 3, this.wz1 - mid}, {FRONT_X + GATE_W + 2, this.wz1 - mid}};
      for (int[] c : centres) {
         this.towers.add(new int[]{c[0] - TOWER / 2, c[1] - TOWER / 2});
      }
      // The wall: a dark footing course, stone to the walk; the gates' ways open 5 high under the walk, paved.
      for (int x = this.wx0; x <= this.wx1; x++) {
         for (int z = this.wz0; z <= this.wz1; z++) {
            if (!this.band(x, z)) {
               continue;
            }
            boolean gate = this.gate(x, z);
            this.b.put(x, y0, z, gate ? Material.PAVING : Material.WALL_DARK);
            for (int y = y0 + 1; y <= y0 + HIGH; y++) {
               this.b.put(x, y, z, gate && y <= y0 + GATE_H ? Material.AIR : Material.WALL);
            }
            // (The merlons on the outer row, two on and one off, unbroken under a tower's platform.)
            if (this.outer(x, z)) {
               int along = x == this.wx0 || x == this.wx1 ? z - this.wz0 : x - this.wx0;
               boolean on = along % 3 != 2 || this.inTower(x, z);
               for (int y = y0 + HIGH + 1; y <= y0 + HIGH + 2 && on; y++) {
                  this.b.put(x, y, z, Material.WALL);
               }
            }
         }
      }
      // The gates shut across the wall's middle row, a double door in each (the user's pick "Shut gate + 2-wide door").
      this.b.gateLeaf(FRONT_X, this.wz1 - mid, 1, 0, GATE_W, GATE_W / 2, y0, GATE_H, 0);
      this.b.gateLeaf(BACK_X, this.wz0 + mid, 1, 0, GATE_W, GATE_W / 2, y0, GATE_H, 2);
      // The gates' ways paved through to the yard and the road outside.
      for (int x = FRONT_X; x < FRONT_X + GATE_W; x++) {
         this.b.put(x, y0, this.wz1 + 1, Material.PAVING);
         this.b.put(x, y0, this.wz1 - THICK, Material.PAVING);
      }
      for (int x = BACK_X; x < BACK_X + GATE_W; x++) {
         this.b.put(x, y0, this.wz0 - 1, Material.PAVING);
         this.b.put(x, y0, this.wz0 + THICK, Material.PAVING);
      }
      // The flights up to the walk, one on each wall, as the castle walls' (the user, 2026-11-03: "the fortified mansion's
      // walls should have stairs like castles walls"): the sides' at their middles, the back's east of its gate, the
      // front's west of its gate towers, clear of the towers' posts and the gates' ways.
      int mz = (this.wz0 + this.wz1) / 2 - HIGH / 2;
      this.flight(false, mz, this.wx0 + THICK, 1, 1);
      this.flight(false, mz, this.wx1 - THICK, -1, 1);
      this.flight(true, BACK_X + GATE_W + 4, this.wz0 + THICK, 1, 1);
      this.flight(true, FRONT_X - 16, this.wz1 - THICK, -1, 1);
      for (int[] t : this.towers) {
         this.tower(t[0], t[1]);
      }
      this.buttresses();
   }

   /**
    * Buttresses along the wall's outside (the user, 2026-11-03: "the fortifies mansion walls should have buttresses"): every
    * sixth block a stepped stone buttress, 2 out at its foot to 3 up and 1 out to a block under the walk, each step capped
    * with a stair sloping off the wall; none by a tower or a gate.
    */
   private void buttresses() {
      int y0 = this.b.base;
      for (int side = 0; side < 4; side++) {
         boolean alongX = side == 1 || side == 3;
         int from = alongX ? this.wx0 : this.wz0;
         int to = alongX ? this.wx1 : this.wz1;
         // (Out from the face: west -x, back -z, east +x, front +z.)
         int ox = side == 0 ? -1 : side == 2 ? 1 : 0;
         int oz = side == 1 ? -1 : side == 3 ? 1 : 0;
         int face = side == 0 ? this.wx0 : side == 1 ? this.wz0 : side == 2 ? this.wx1 : this.wz1;
         int facing = PlanBuilder.facing(-ox, -oz);
         for (int a = from; a <= to; a++) {
            if (Math.floorMod(a - from, BUTTRESS_EVERY) != BUTTRESS_EVERY / 2) {
               continue;
            }
            int x = alongX ? a : face;
            int z = alongX ? face : a;
            if (this.nearTowerOrGate(x + ox, z + oz) || this.nearTowerOrGate(x + 2 * ox, z + 2 * oz)) {
               continue;
            }
            for (int out = 1; out <= 2; out++) {
               int bx = x + out * ox;
               int bz = z + out * oz;
               int top = out == 1 ? y0 + HIGH - 1 : y0 + 3;
               this.b.put(bx, y0, bz, Material.WALL_DARK);
               for (int y = y0 + 1; y < top; y++) {
                  this.b.put(bx, y, bz, Material.WALL);
               }
               this.b.put(new ChunkWork.Block(bx, top, bz, Material.WALL, Material.Shape.STAIRS, facing));
            }
         }
      }
   }

   /** Whether (x, z) is within a block of a tower or of a gate's way (its paving out to the road too). */
   private boolean nearTowerOrGate(int x, int z) {
      for (int[] t : this.towers) {
         if (x >= t[0] - 1 && x <= t[0] + TOWER && z >= t[1] - 1 && z <= t[1] + TOWER) {
            return true;
         }
      }
      boolean front = z >= this.wz1 - THICK && x >= FRONT_X - 2 && x < FRONT_X + GATE_W + 2;
      boolean back = z <= this.wz0 + THICK && x >= BACK_X - 2 && x < BACK_X + GATE_W + 2;
      return front || back;
   }

   /**
    * The yard between the wall and the house as a garden (the user, 2026-11-03: "the empty space between the walls and the
    * mansion should become garden with hedges"), laid after the paths so the gates' ways and the doors' paths stay open:
    * from the wall in, a grass walk along its foot (to the flights), a low hedge, a row of flowers, a hedge, a grass walk
    * along the house (its windows and doors); the hedges broken every eighth block to cross, and kept back a block from
    * the flights and the towers.
    */
   void garden() {
      int y0 = this.b.base;
      int ix0 = this.wx0 + THICK;
      int iz0 = this.wz0 + THICK;
      int ix1 = this.wx1 - THICK;
      int iz1 = this.wz1 - THICK;
      int hx1 = this.wx1 - GAP - THICK;
      int hz1 = this.wz1 - GAP - THICK;
      boolean hot = this.b.climate == Style.Climate.HOT;
      for (int x = ix0; x <= ix1; x++) {
         for (int z = iz0; z <= iz1; z++) {
            if (x >= 0 && x <= hx1 && z >= 0 && z <= hz1) {
               continue;
            }
            int[] ds = {x - ix0, z - iz0, ix1 - x, iz1 - z};
            int d = Math.min(Math.min(ds[0], ds[1]), Math.min(ds[2], ds[3]));
            boolean nearX = ds[0] == d || ds[2] == d;
            int along = nearX ? z : x;
            if (d == 0 || d >= 4 || d != 2 && Math.floorMod(along, 8) == 4 || this.keptClear(x, z)) {
               continue;
            }
            Material ground = this.b.at(x, y0, z);
            Material over = this.b.at(x, y0 + 1, z);
            if (ground != Material.GRASS || over != null && over != Material.AIR) {
               continue;
            }
            if (d == 2) {
               if (Math.floorMod(along, 2) != 0) {
                  continue;
               }
               if (hot) {
                  this.b.put(x, y0, z, Material.PLANTER);
               }
               this.b.put(new ChunkWork.Block(x, y0 + 1, z, Material.BOX_FLOWER, Material.Shape.FULL, Math.floorMod(along / 2, 7)));
            } else {
               this.b.put(x, y0 + 1, z, Material.BUSH);
            }
            this.garden.add(PlanBuilder.key(x, 0, z));
         }
      }
   }

   /** Whether (x, z) is within a block of a flight or a tower: the way onto a flight and round a tower's posts. */
   private boolean keptClear(int x, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (this.flights.contains(PlanBuilder.key(x + dx, 0, z + dz))) {
               return true;
            }
         }
      }
      for (int[] t : this.towers) {
         if (x >= t[0] - 1 && x <= t[0] + TOWER && z >= t[1] - 1 && z <= t[1] + TOWER) {
            return true;
         }
      }
      return false;
   }

   /**
    * A flight up the wall's inner face as the castle walls' (`PlanTowers.flight`): two lanes wide against the wall from
    * `row` (`in` the way into the yard), its foot at `foot` along the wall, rising `dir`; a stair block a step on a stone
    * foot, the last two a landing of full blocks level with the walk's top.
    */
   private void flight(boolean alongX, int foot, int row, int in, int dir) {
      int y0 = this.b.base;
      int facing = alongX ? PlanBuilder.facing(dir, 0) : PlanBuilder.facing(0, dir);
      for (int k = 0; k <= HIGH; k++) {
         for (int lane = 0; lane <= 1; lane++) {
            int a = foot + k * dir;
            int x = alongX ? a : row + lane * in;
            int z = alongX ? row + lane * in : a;
            boolean landing = k >= HIGH - 1;
            int y = landing ? y0 + HIGH : y0 + 1 + k;
            for (int yy = y0 + 1; yy < y; yy++) {
               this.b.put(x, yy, z, Material.WALL);
            }
            this.b.put(landing ? new ChunkWork.Block(x, y, z, Material.WALL) : new ChunkWork.Block(x, y, z, Material.STAIR, Material.Shape.STAIRS, facing));
            this.flights.add(PlanBuilder.key(x, 0, z));
         }
      }
   }

   /** A timber tower 5 x 5 from its first block (x, z). */
   private void tower(int tx, int tz) {
      int y0 = this.b.base;
      int walk = y0 + HIGH;
      int deck = walk + 3;
      int lintel = deck + 4;
      // The posts at its corners, from the ground to the lintel.
      for (int[] c : new int[][]{{tx, tz}, {tx + TOWER - 1, tz}, {tx, tz + TOWER - 1}, {tx + TOWER - 1, tz + TOWER - 1}}) {
         for (int y = y0 + 1; y < lintel; y++) {
            this.b.put(c[0], y, c[1], Material.TIMBER_POST);
         }
      }
      // The ladder: on the walk's middle row in the tower, its back to the outer row's merlon.
      int[] lad = this.ladder(tx, tz);
      // The deck, a rail round it, the lintel ring.
      for (int x = tx; x < tx + TOWER; x++) {
         for (int z = tz; z < tz + TOWER; z++) {
            boolean edge = x == tx || x == tx + TOWER - 1 || z == tz || z == tz + TOWER - 1;
            boolean corner = (x == tx || x == tx + TOWER - 1) && (z == tz || z == tz + TOWER - 1);
            if (corner) {
               continue;
            }
            if (lad != null && x == lad[0] && z == lad[1]) {
               this.b.put(new ChunkWork.Block(x, deck, z, Material.LADDER, Material.Shape.FULL, lad[2]));
            } else {
               this.b.put(x, deck, z, Material.TIMBER);
            }
            if (edge) {
               this.b.put(x, deck + 1, z, Material.TIMBER_RAIL);
               this.b.put(x, lintel, z, Material.BEAM);
            }
         }
      }
      for (int[] c : new int[][]{{tx, tz}, {tx + TOWER - 1, tz}, {tx, tz + TOWER - 1}, {tx + TOWER - 1, tz + TOWER - 1}}) {
         this.b.put(c[0], lintel, c[1], Material.BEAM);
      }
      // The pyramid roof: rings from 7 x 7 at the lintel's level up to a peak, each a course of stairs facing up, at the
      // towers' pitch (the user's pick of 2026-11-03), a finial on its peak; hot lands' a flat top behind merlons.
      if (this.b.climate == Style.Climate.HOT) {
         for (int x = tx - 1; x <= tx + TOWER; x++) {
            for (int z = tz - 1; z <= tz + TOWER; z++) {
               boolean edge = x == tx - 1 || x == tx + TOWER || z == tz - 1 || z == tz + TOWER;
               this.b.put(x, lintel + 1, z, Material.FLAT_ROOF);
               if (edge) {
                  this.b.put(x, lintel + 2, z, Material.WALL_DARK);
                  if (Math.floorMod(x + z, 2) == 0) {
                     this.b.put(x, lintel + 3, z, Material.WALL_DARK);
                  }
               }
            }
         }
         this.b.finial(tx + TOWER / 2, lintel + 2, tz + TOWER / 2);
         return;
      }
      int pitch = PlanRoofs.towerPitch(this.b.climate);
      for (int k = 0; k <= 3; k++) {
         int x0 = tx - 1 + k;
         int z0 = tz - 1 + k;
         int x1 = tx + TOWER - k;
         int z1 = tz + TOWER - k;
         int y = lintel + k * pitch;
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               if (x != x0 && x != x1 && z != z0 && z != z1) {
                  continue;
               }
               for (int j = 1; j < pitch && k > 0; j++) {
                  this.b.put(x, y - j, z, this.b.roofing);
               }
               if (k == 3) {
                  this.b.put(x, y, z, this.b.roofing);
                  this.b.finial(x, y + 1, z);
               } else {
                  int up = z == z0 && x > x0 && x < x1 ? 2 : z == z1 && x > x0 && x < x1 ? 0 : x == x0 ? 1 : 3;
                  this.b.put(new ChunkWork.Block(x, y, z, this.b.roofing, Material.Shape.STAIRS, up));
               }
            }
         }
      }
   }

   /**
    * The ladder from the walk to a tower's deck: on the band's middle row inside the tower, its back to the outer row
    * (a merlon below the deck, the deck's edge above); x, z and its facing, or null where the tower has no walk under it.
    */
   private int[] ladder(int tx, int tz) {
      int walk = this.b.base + HIGH;
      int deck = walk + 3;
      for (int x = tx + 1; x < tx + TOWER - 1; x++) {
         for (int z = tz + 1; z < tz + TOWER - 1; z++) {
            if (!this.band(x, z) || this.outer(x, z) || this.gate(x, z)) {
               continue;
            }
            for (int w = 0; w < 4; w++) {
               int[] s = PlanFurnish.WAYS[w];
               if (this.band(x + s[0], z + s[1]) && this.outer(x + s[0], z + s[1])) {
                  // (Facing away from the merlon it hangs on.)
                  int fac = (w + 2) % 4;
                  for (int y = walk + 1; y < deck; y++) {
                     this.b.put(new ChunkWork.Block(x, y, z, Material.LADDER, Material.Shape.FULL, fac));
                  }
                  return new int[]{x, z, fac};
               }
            }
         }
      }
      return null;
   }
}
