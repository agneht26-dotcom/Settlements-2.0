/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.22 (the user: "there should be a pathgoing to the camp from the road, the camp gound should be made of coarse
 * dirt an dirt path blocks, and should be blender well."): a travellers' camp's ground is coarse dirt and dirt path mixed,
 * its edge ragged (the camp's corners stay grass, the edge columns part worn), a dirt path lane from its road side to the
 * fire, no path block under anything solid, and a path across the gap to the road.
 */
class CampGroundTest {
   private static List<ChunkWork.Block> all(int x, int z, int way, int base) {
      List<ChunkWork.Block> out = new ArrayList<>();
      for (int cx = Math.floorDiv(x - 40, 16); cx <= Math.floorDiv(x + 40, 16); cx++) {
         for (int cz = Math.floorDiv(z - 40, 16); cz <= Math.floorDiv(z + 40, 16); cz++) {
            out.addAll(Camps.ground(x, z, way, base, cx * 16, cz * 16));
         }
      }

      return out;
   }

   @Test
   void coarseDirtAndPathRaggedAtTheEdgeWithAPathToTheRoad() {
      for (int way = 0; way < 4; way++) {
         int x = 1000 + way * 100;
         int z = -2000;
         List<ChunkWork.Block> ground = all(x, z, way, 70);
         int coarse = 0;
         int path = 0;
         Set<Long> cells = new HashSet<>();
         for (ChunkWork.Block b : ground) {
            assertEquals(70, b.y(), "on the camp's ground level");
            assertTrue(b.material() == Material.YARD_COARSE || b.material() == Material.DIRT_PATH, "only coarse dirt and dirt path: " + b.material());
            coarse += b.material() == Material.YARD_COARSE ? 1 : 0;
            path += b.material() == Material.DIRT_PATH ? 1 : 0;
            assertTrue(cells.add((long)b.x() << 32 | b.z() & 0xFFFFFFFFL), "each column once, the same whichever chunk asks");
         }

         int box = Camps.CAMP_ALONG * Camps.CAMP_DEEP;
         assertTrue(coarse > 40 && path > 20, "both blocks, mixed: " + coarse + " coarse, " + path + " path");
         assertTrue(ground.size() > box * 0.5 && ground.size() < box * 0.9, "a worn patch with a ragged edge, not the whole box: " + ground.size() + " of " + box);
         // (No path under a block built on it.)
         Set<Long> built = new HashSet<>();
         for (int cx = Math.floorDiv(x - 40, 16); cx <= Math.floorDiv(x + 40, 16); cx++) {
            for (int cz = Math.floorDiv(z - 40, 16); cz <= Math.floorDiv(z + 40, 16); cz++) {
               for (ChunkWork.Block k : Camps.travellers(x, z, way, 70, cx * 16, cz * 16)) {
                  built.add((long)k.x() << 32 | k.z() & 0xFFFFFFFFL);
               }
            }
         }

         for (ChunkWork.Block b : ground) {
            assertTrue(b.material() != Material.DIRT_PATH || !built.contains((long)b.x() << 32 | b.z() & 0xFFFFFFFFL), "no path under a built block at " + b.x() + " " + b.z());
         }

         // (The path across the gap to the road: 2 wide, 3 long, in the lane's line, ending beside the camp's road-side edge.)
         List<int[]> gap = new ArrayList<>();
         for (int cx = Math.floorDiv(x - 40, 16); cx <= Math.floorDiv(x + 40, 16); cx++) {
            for (int cz = Math.floorDiv(z - 40, 16); cz <= Math.floorDiv(z + 40, 16); cz++) {
               gap.addAll(Camps.approach(x, z, way, 3, cx * 16, cz * 16));
            }
         }

         assertEquals(6, gap.size(), "two wide, three long");
         for (int[] p : gap) {
            assertTrue(!cells.contains((long)p[0] << 32 | p[1] & 0xFFFFFFFFL), "outside the camp's ground");
            assertTrue(Math.abs(p[0] - x) <= 12 && Math.abs(p[1] - z) <= 12, "by the camp's road-side corner");
         }
      }
   }
}
