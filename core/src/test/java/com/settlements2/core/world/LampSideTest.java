/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Street lamp posts at the side of their way, never in the middle (the user's screenshot of 2026-11-01, "lamp posts in the
 * middle of path, they should be on the side of the paths"; ChunkLayout.toSide): a post in a lane's middle moves to its
 * edge, two of the way left past it; a lane too narrow keeps none; one in the open middle of a wide way stays.
 */
class LampSideTest {
   /** A way `wide` blocks wide running along z, its first block at x = 4, the lots either side. */
   private static Integer lane(int x, int z, int wide) {
      if (x < -1 || z < -1 || x > 16 || z > 16) {
         return -1;
      }

      return x >= 4 && x < 4 + wide ? 1 : 0;
   }

   @Test
   void postsStandAtTheSide() {
      // A lane 5 wide (x 4..8), the post planned in its middle at x 6: to an edge, x 4 or 8, as near as may be.
      int[] five = ChunkLayout.toSide(6, 7, (x, z) -> lane(x, z, 5));
      assertArrayEquals(new int[]{4, 7}, five, "5 wide: to the edge");
      // 3 wide (x 4..6): at an edge two of it are left.
      int[] three = ChunkLayout.toSide(5, 7, (x, z) -> lane(x, z, 3));
      assertArrayEquals(new int[]{4, 7}, three, "3 wide: to the edge");
      // An edge block already: where it is.
      assertArrayEquals(new int[]{6, 7}, ChunkLayout.toSide(6, 7, (x, z) -> lane(x, z, 3)), "at the edge already");
      // 2 wide: no room for a post at its side.
      assertNull(ChunkLayout.toSide(4, 7, (x, z) -> lane(x, z, 2)), "2 wide: none");
      // The open middle of a square-like way, every block round it the way: stays.
      assertArrayEquals(new int[]{8, 8}, ChunkLayout.toSide(8, 8, (x, z) -> x < -1 || z < -1 || x > 16 || z > 16 ? -1 : 1), "open: stays");
   }
}
