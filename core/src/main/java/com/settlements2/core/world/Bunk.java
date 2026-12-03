/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * The user's bunk bed (the 28th list's 0z.26, "bunk bed referance 01" and "02", read from their save): a bed with a
 * second one over it on a plank shelf (top slabs), at each end an open door, its leaf across the bed's end, and an open
 * trapdoor over each door at the upper bed's level, the upper bunk's rails. Four blocks long: an end board against the
 * wall, the head, the foot, the far end board.
 */
final class Bunk {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** The lower and the upper bed's colours (grey and brown, as the garrison's bunks have had). */
   static final int LOWER = 8;
   static final int UPPER = 12;

   private Bunk() {
   }

   /** The block d (0 to 3) of a bunk from wall block x, z, running the way `in` into the room. */
   static int[] at(int x, int z, int in, int d) {
      return new int[]{x + WAYS[in][0] * d, z + WAYS[in][1] * d};
   }

   /** A bunk's blocks from wall block x, z into the room the way `in`, its lower bed on level y. */
   static List<ChunkWork.Block> blocks(int x, int z, int y, int in) {
      List<ChunkWork.Block> out = new ArrayList<>();
      int toWall = (in + 2) % 4;
      // (The doors face the bed's side; hinged right at the wall's end and left at the foot's, both leaves lie against the bed.)
      int side = (toWall + 1) % 4;
      for (int d = 0; d <= 3; d++) {
         int[] q = at(x, z, in, d);
         if (d == 0 || d == 3) {
            int hinge = d == 0 ? Material.HINGE_RIGHT : 0;
            out.add(new ChunkWork.Block(q[0], y, q[1], Material.BUNK_END_LOWER, Material.Shape.FULL, side | hinge));
            out.add(new ChunkWork.Block(q[0], y + 1, q[1], Material.BUNK_END_UPPER, Material.Shape.FULL, side | hinge));
            out.add(new ChunkWork.Block(q[0], y + 2, q[1], Material.BUNK_RAIL, Material.Shape.FULL, d == 0 ? toWall : in));
            continue;
         }
         Material m = d == 1 ? Material.BED_HEAD : Material.BED_FOOT;
         out.add(new ChunkWork.Block(q[0], y, q[1], m, Material.Shape.FULL, LOWER << 2 | toWall));
         out.add(new ChunkWork.Block(q[0], y + 1, q[1], Material.STEP_WOOD, Material.Shape.SLAB_TOP, -1));
         out.add(new ChunkWork.Block(q[0], y + 2, q[1], m, Material.Shape.FULL, UPPER << 2 | toWall));
      }
      return out;
   }
}
