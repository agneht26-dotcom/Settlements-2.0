/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A house's backyard (F-4, the user's picks of 2026-10-15; docs/BACKYARDS.md), laid out once from the plan: the yard is
 * the lot behind the house's street face, two blocks clear of its walls. A path from the back door (B-1); then by the
 * ward: in the middle wards a woodpile (B-3), a kitchen garden (B-2), a chicken coop (B-4), and a pig sty (B-5), each where it
 * fits (the old yard well, B-7, dropped: LIST-34 1f.21), the farthest from the house first; a rich yard a small formal garden instead
 * (B-11: a gravel walk, flower beds, a bench, a little fountain); a poor yard a midden, a pig sty and a washing line
 * (B-12). Along the lot's edge where another house's yard is across it, the boundary (B-10): a stone wall (rich), a low
 * fence (middle), a broken fence (poor); built from the lot with the lower number, so there is one.
 */
final class Yard {
   /** The yard keeps this far (Chebyshev) from the house's walls: its eaves, its plinth's foot, its hood. */
   static final int CLEAR = 2;
   /** The back door's path is this many blocks long. */
   static final int PATH = 3;
   /** Past its path's end the back door's line stays clear this many blocks (1a.28). */
   static final int KEEP = 5;

   private final CityPlan.Plot plot;
   private final int base;
   private final Set<Long> yard = new HashSet<>();
   private final Set<Long> taken = new HashSet<>();
   private final boolean[][] in;
   private final int minX;
   private final int minZ;
   final List<ChunkWork.Block> blocks = new ArrayList<>();

   private Yard(CityPlan.Plot plot, boolean[][] in, int minX, int minZ, int base) {
      this.plot = plot;
      this.in = in;
      this.minX = minX;
      this.minZ = minZ;
      this.base = base;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** Whether block x, z is the house's (as built, its upper storeys' outline). */
   private boolean house(int x, int z) {
      int i = x - this.minX + 1;
      int j = z - this.minZ + 1;
      return i >= 0 && j >= 0 && i < this.in.length && j < this.in[0].length && this.in[i][j];
   }

   /** The distance (Chebyshev) from block x, z to the house, up to `cap`. */
   private int fromHouse(int x, int z, int cap) {
      for (int d = 0; d <= cap; d++) {
         for (int a = -d; a <= d; a++) {
            for (int b = -d; b <= d; b++) {
               if ((Math.abs(a) == d || Math.abs(b) == d) && this.house(x + a, z + b)) {
                  return d;
               }
            }
         }
      }

      return cap + 1;
   }

   /**
    * The yard of the house on `plot` (its index `p` in the plan): `doorX`, `doorZ`, `doorFacing` its street door's wall
    * block and the way it faces; `back` the back door's outside block and its facing ({x, z, facing}), or null.
    */
   static Yard of(CityPlan.Plot plot, int p, boolean[][] in, int minX, int minZ, int base, int doorX, int doorZ, int doorFacing, int[] back, boolean rich,
      boolean poor, Houses.Around around) {
      Yard y = new Yard(plot, in, minX, minZ, base);
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int fx = dirs[doorFacing][0];
      int fz = dirs[doorFacing][1];
      double[] box = Shapes.box(plot.outline());
      // The yard: the lot's blocks at its level behind the street face, clear of the house.
      for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
            if (!Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || around.height(x, z) != base || around.street(x, z)
               || (x - doorX) * fx + (z - doorZ) * fz >= 0 || y.fromHouse(x, z, CLEAR - 1) < CLEAR || around.nearHouse(x, z)) {
               continue;
            }

            // (Not beside a wall, a shed or water: their feet reach a block out.)
            boolean byBlocked = false;
            for (int a = -1; a <= 1; a++) {
               for (int b = -1; b <= 1; b++) {
                  byBlocked |= around.height(x + a, z + b) == Houses.Around.BLOCKED && around.house(x + a, z + b) < 0;
               }
            }

            if (byBlocked) {
               continue;
            }

            y.yard.add(key(x, z));
         }
      }

      // The boundary (B-10) on the lot's edge where another house's lot is across it (from the lower-numbered lot).
      for (long k : y.yard) {
         int x = (int)(k >> 32);
         int z = (int)k;
         int other = -1;
         for (int[] d : dirs) {
            int q = around.house(x + d[0], z + d[1]);
            other = q > p ? q : other;
         }

         if (other < 0 || Shapes.edge(x + 0.5, z + 0.5, plot.outline()) >= ChunkLayout.RING) {
            continue;
         }

         y.taken.add(k);
         if (rich) {
            y.put(x, base + 1, z, Material.WALL, Material.Shape.FULL, -1);
            y.put(x, base + 2, z, Material.WALL, Material.Shape.SLAB, -1);
         } else {
            // (Whole for the poor too since 2026-10-17: "fences that doesnt connect properly, fix these"; one in three
            // was left out.)
            y.put(x, base + 1, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
         }
      }

      // A rich yard's other edges, a hedge two high as round a cathedral's yard (the user's 0y.11, the pick "Wall and
      // hedge": the stone wall kept between yards).
      if (rich) {
         for (long k : y.yard) {
            int x = (int)(k >> 32);
            int z = (int)k;
            // (Not where another house's lot is across: its wall stands there, from the lower-numbered lot.)
            boolean house = false;
            for (int[] d : dirs) {
               int q = around.house(x + d[0], z + d[1]);
               house |= q >= 0 && q != p;
            }

            if (!house && !y.taken.contains(k) && Shapes.edge(x + 0.5, z + 0.5, plot.outline()) < 1.0) {
               y.taken.add(k);
               y.put(x, base + 1, z, Material.BUSH, Material.Shape.FULL, -1);
               y.put(x, base + 2, z, Material.BUSH, Material.Shape.FULL, -1);
            }
         }
      }

      // The edge's other blocks are kept free too (the features stand inside it).
      for (long k : y.yard) {
         if (Shapes.edge((int)(k >> 32) + 0.5, (int)k + 0.5, plot.outline()) < ChunkLayout.RING) {
            y.taken.add(k);
         }
      }

      // The back door's path (B-1): straight out, a dirt path; a rich yard's a gravel walk on to the yard's end.
      int[] walk = null;
      if (back != null) {
         int bx = dirs[back[2]][0];
         int bz = dirs[back[2]][1];
         int len = 0;
         for (int s = 0; s < (rich ? 64 : PATH); s++) {
            int x = back[0] + bx * s;
            int z = back[1] + bz * s;
            if (s >= CLEAR && !y.yard.contains(key(x, z)) || around.height(x, z) != base) {
               break;
            }

            y.put(x, base, z, rich ? Material.GRAVEL : Material.DIRT_PATH, Material.Shape.FULL, -1);
            for (int a = -1; a <= 1; a++) {
               y.taken.add(key(x + bz * a, z + bx * a));
            }

            len = s + 1;
         }

         // (Nothing stands in the door's way where its path ends: the 29th list's 1a.28, "tree logs right in front of some
         // of the doors", the woodpile, the thing set farthest from the house, had taken the block the path led to. The
         // door's line kept clear KEEP blocks on, and a block either side of it for the first two; a rich yard's walk
         // goes on to the yard's end, its fountain past it.)
         // (A path cut short, by the yard's edge or a step in the ground, keeps the line clear as far as a full one would.)
         for (int s = len; s < Math.max(len, PATH) + KEEP && !rich; s++) {
            int side = s < len + 2 ? 1 : 0;
            for (int a = -side; a <= side; a++) {
               y.taken.add(key(back[0] + bx * s + bz * a, back[1] + bz * s + bx * a));
            }
         }

         walk = new int[]{back[0], back[1], bx, bz, len};
      }

      if (rich) {
         // B-11: flower beds either side of the walk, a bench beside its end, a little fountain past it.
         if (walk != null && walk[4] > CLEAR + 1) {
            for (int s = CLEAR; s < walk[4] - 1; s++) {
               for (int a = -1; a <= 1; a += 2) {
                  int x = walk[0] + walk[2] * s + walk[3] * a;
                  int z = walk[1] + walk[3] * s + walk[2] * a;
                  if (y.yard.contains(key(x, z)) && Shapes.edge(x + 0.5, z + 0.5, plot.outline()) >= 1.0) {
                     y.put(x, base + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER);
                     y.taken.add(key(x, z));
                  }
               }
            }

            int ex = walk[0] + walk[2] * walk[4];
            int ez = walk[1] + walk[3] * walk[4];
            if (y.free(ex, ez) && y.free(ex + walk[2], ez + walk[3])) {
               y.put(ex, base + 1, ez, Material.WALL, Material.Shape.FULL, -1);
               y.put(ex, base + 2, ez, Material.TROUGH, Material.Shape.FULL, -1);
               y.taken.add(key(ex, ez));
            }

            int sx = walk[0] + walk[2] * (walk[4] - 1) + walk[3] * 2;
            int sz = walk[1] + walk[3] * (walk[4] - 1) + walk[2] * 2;
            if (y.free(sx, sz)) {
               // (Its back away from the walk.)
               int facing = walk[3] != 0 ? (walk[3] > 0 ? 1 : 3) : (walk[2] > 0 ? 2 : 0);
               y.put(sx, base + 1, sz, Material.STAIR_WOOD, Material.Shape.STAIRS, facing);
               y.taken.add(key(sx, sz));
            }
         }

         return y;
      }

      if (poor) {
         y.midden();
         y.sty();
         y.line();
         return y;
      }

      y.woodpile();
      y.garden();
      y.coop();
      y.sty();

      // A rich yard is a garden (B-11), on grass even where its ward's open ground is paved (the user's 0s.19: "gardens
      // should have biome variant of the grass as ground"): grass wherever nothing else lies at the ground's level.
      if (rich) {
         Set<Long> laid = new HashSet<>();
         for (ChunkWork.Block b : y.blocks) {
            if (b.y() == base) {
               laid.add(key(b.x(), b.z()));
            }
         }

         for (long k : y.yard) {
            if (!laid.contains(k)) {
               y.put((int)(k >> 32), base, (int)k, Material.GRASS, Material.Shape.FULL, -1);
            }
         }
      }

      return y;
   }

   private void put(int x, int y, int z, Material m, Material.Shape shape, int facing) {
      this.blocks.add(new ChunkWork.Block(x, y, z, m, shape, facing));
   }

   private boolean free(int x, int z) {
      return this.yard.contains(key(x, z)) && !this.taken.contains(key(x, z));
   }

   /**
    * The free rectangle of `a` x `b` blocks (either way round) the farthest from the house, as {x0, z0, x1, z1}, or
    * null; its blocks and a ring round it are then taken (a walk between things).
    */
   private int[] room(int a, int b) {
      int[] best = null;
      int far = -1;
      double[] box = Shapes.box(this.plot.outline());
      for (int turn = 0; turn < 2; turn++) {
         int wx = turn == 0 ? a : b;
         int wz = turn == 0 ? b : a;
         for (int x = (int)Math.floor(box[0]); x + wx - 1 <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z + wz - 1 <= (int)Math.ceil(box[3]); z++) {
               boolean ok = true;
               for (int i = 0; i < wx && ok; i++) {
                  for (int j = 0; j < wz && ok; j++) {
                     ok = this.free(x + i, z + j);
                  }
               }

               if (!ok) {
                  continue;
               }

               int d = this.fromHouse(x + wx / 2, z + wz / 2, 24);
               if (d > far) {
                  far = d;
                  best = new int[]{x, z, x + wx - 1, z + wz - 1};
               }
            }
         }
      }

      if (best != null) {
         for (int x = best[0] - 1; x <= best[2] + 1; x++) {
            for (int z = best[1] - 1; z <= best[3] + 1; z++) {
               this.taken.add(key(x, z));
            }
         }
      }

      return best;
   }

   /** A fence round a rectangle's edge, with a gate on the side nearest the house. */
   private void fence(int[] r) {
      int gx = Integer.MIN_VALUE;
      int gz = Integer.MIN_VALUE;
      int near = Integer.MAX_VALUE;
      int gf = 0;
      int mx = (r[0] + r[2]) / 2;
      int mz = (r[1] + r[3]) / 2;
      int[][] mids = {{mx, r[1], 0}, {r[2], mz, 1}, {mx, r[3], 2}, {r[0], mz, 3}};
      for (int[] m : mids) {
         int d = this.fromHouse(m[0], m[1], 24);
         if (d < near) {
            near = d;
            gx = m[0];
            gz = m[1];
            gf = m[2];
         }
      }

      for (int x = r[0]; x <= r[2]; x++) {
         for (int z = r[1]; z <= r[3]; z++) {
            if (x != r[0] && x != r[2] && z != r[1] && z != r[3]) {
               continue;
            }

            if (x == gx && z == gz) {
               this.put(x, this.base + 1, z, Material.BALCONY_GATE, Material.Shape.FULL, gf % 2 == 0 ? 0 : 1);
            } else {
               this.put(x, this.base + 1, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
            }
         }
      }
   }

   /** B-3: logs stacked on their sides, three long, two high in the middle, a chopping block beside them. */
   private void woodpile() {
      int[] r = this.room(4, 1);
      if (r == null) {
         return;
      }

      boolean alongX = r[2] > r[0];
      for (int t = 0; t < 3; t++) {
         int x = alongX ? r[0] + t : r[0];
         int z = alongX ? r[1] : r[1] + t;
         this.put(x, this.base + 1, z, Material.LOG_STACK, Material.Shape.FULL, alongX ? 1 : 2);
         if (t == 1) {
            this.put(x, this.base + 2, z, Material.LOG_STACK, Material.Shape.FULL, alongX ? 1 : 2);
         }
      }

      this.put(r[2], this.base + 1, r[3], Material.TIMBER_POST, Material.Shape.FULL, -1);
   }

   /** B-2: rows of roots on farmland round a water block, fenced, a gate toward the house. */
   private void garden() {
      int[] r = this.room(7, 6);
      r = r != null ? r : this.room(5, 5);
      if (r == null) {
         return;
      }

      this.fence(r);
      int cx = (r[0] + r[2]) / 2;
      int cz = (r[1] + r[3]) / 2;
      boolean rowsX = r[2] - r[0] >= r[3] - r[1];
      for (int x = r[0] + 1; x < r[2]; x++) {
         for (int z = r[1] + 1; z < r[3]; z++) {
            if (x == cx && z == cz) {
               this.put(x, this.base, z, Material.WATER, Material.Shape.FULL, -1);
               continue;
            }

            this.put(x, this.base, z, Material.FARMLAND, Material.Shape.FULL, -1);
            int row = rowsX ? z - r[1] : x - r[0];
            int crop = row % 3 == 1 ? Material.CROP_ROOTS_A : row % 3 == 2 ? Material.CROP_ROOTS_B : Material.CROP_ROOTS_C;
            this.put(x, this.base + 1, z, Material.CROP, Material.Shape.FULL, crop);
         }
      }
   }

   /** B-4: a fenced run with a hutch (a block of planks and one of hay under a wooden slab); the chickens with M9. */
   private void coop() {
      int[] r = this.room(5, 4);
      if (r == null) {
         return;
      }

      this.fence(r);
      this.put(r[2] - 1, this.base + 1, r[3] - 1, Material.TIMBER, Material.Shape.FULL, -1);
      this.put(r[2] - 2, this.base + 1, r[3] - 1, Material.HAY, Material.Shape.FULL, -1);
      this.put(r[2] - 1, this.base + 2, r[3] - 1, Material.STAIR_WOOD, Material.Shape.SLAB, -1);
      this.put(r[2] - 2, this.base + 2, r[3] - 1, Material.STAIR_WOOD, Material.Shape.SLAB, -1);
   }

   /** B-5: a fenced pen on mud with a trough; the pigs with M9. */
   private void sty() {
      int[] r = this.room(5, 5);
      r = r != null ? r : this.room(4, 4);
      if (r == null) {
         return;
      }

      this.fence(r);
      for (int x = r[0] + 1; x < r[2]; x++) {
         for (int z = r[1] + 1; z < r[3]; z++) {
            this.put(x, this.base, z, Material.YARD_MUD, Material.Shape.FULL, -1);
         }
      }

      this.put(r[2] - 1, this.base + 1, r[1] + 1, Material.TROUGH, Material.Shape.FULL, -1);
   }

   /** B-12: a composter and a heap of coarse dirt. */
   private void midden() {
      int[] r = this.room(3, 2);
      if (r == null) {
         return;
      }

      boolean alongX = r[2] > r[0] + 1;
      this.put(r[0], this.base + 1, r[1], Material.WORKSTATION, Material.Shape.FULL, Material.station(4, 0));
      for (int x = r[0]; x <= r[2]; x++) {
         for (int z = r[1]; z <= r[3]; z++) {
            if (x == r[0] && z == r[1]) {
               continue;
            }

            this.put(x, this.base, z, Material.YARD_COARSE, Material.Shape.FULL, -1);
            if ((alongX ? x == r[0] + 1 : z == r[1] + 1)) {
               this.put(x, this.base + 1, z, Material.YARD_COARSE, Material.Shape.FULL, -1);
            }
         }
      }
   }

   /** B-12: two posts, a line of fences between them, sheets (open trapdoors) hanging from it. */
   private void line() {
      int[] r = this.room(5, 1);
      if (r == null) {
         return;
      }

      boolean alongX = r[2] > r[0];
      for (int t = 0; t < 5; t++) {
         int x = alongX ? r[0] + t : r[0];
         int z = alongX ? r[1] : r[1] + t;
         if (t == 0 || t == 4) {
            for (int k = 1; k <= 3; k++) {
               this.put(x, this.base + k, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
            }
         } else {
            this.put(x, this.base + 3, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
            if (t != 2) {
               this.put(x, this.base + 2, z, Material.SHEET, Material.Shape.FULL, alongX ? 0 : 1);
            }
         }
      }
   }
}
