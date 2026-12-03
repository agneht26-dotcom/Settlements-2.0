/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * ChatGPT's town landmarks in the town's look (1a.7, PrebuiltLook): a little shop (stone-brick floor and walls, a door in
 * front, a porch before it under a slab roof, a stair roof over all) has its floor laid as a room (border and fill), its
 * porch left, its masonry the town's stone; our own landmarks, pillagers' towns and the rich palette's blocks untouched.
 */
class PrebuiltLookTest {
   /** A shop 9 by 9 inside walls x 0..8, z 3..11; a porch z 0..2; floor y 0, walls y 1..3, roof stairs y 4. */
   private static String shop(int x, int y, int z) {
      if (x < 0 || x > 8 || z < 0 || z > 11 || y < 0 || y > 4) {
         return null;
      }

      if (y == 0) {
         return "stone_bricks";
      }

      if (y == 4) {
         return z <= 2 ? "spruce_slab" : "spruce_stairs";
      }

      boolean wall = z >= 3 && (x == 0 || x == 8 || z == 3 || z == 11);
      if (wall) {
         return z == 3 && x == 4 && y <= 2 ? "spruce_door" : "stone_bricks";
      }

      return y == 1 && z == 0 && (x == 0 || x == 8) ? "spruce_log" : null;
   }

   @Test
   void aShopsFloorIsLaidByRoomAndItsStoneIsTheTowns() {
      String id = "settlements2_prebuilt:grocer_town_normal";
      PrebuiltLook.Floors f = PrebuiltLook.floors(id, PrebuiltLookTest::shop, 9, 5, 12);
      assertEquals(0, f.ground);
      // Inside: a border along the walls, the fill within.
      assertArrayEquals(new String[]{"stripped_dark_oak_log", "z"}, PrebuiltLook.block(id, f, "stone_bricks", 1, 0, 7, 0, 1));
      assertArrayEquals(new String[]{"stripped_dark_oak_log", "x"}, PrebuiltLook.block(id, f, "stone_bricks", 4, 0, 10, 0, 1));
      assertEquals("spruce_planks", PrebuiltLook.block(id, f, "stone_bricks", 4, 0, 7, 0, 1)[0]);
      // The porch (open in front) is no room: its paving the town's stone (cobblestone), weathered.
      assertEquals("cobblestone", PrebuiltLook.block(id, f, "stone_bricks", 4, 0, 1, 0, 1)[0]);
      assertEquals("mossy_cobblestone", PrebuiltLook.block(id, f, "stone_bricks", 4, 0, 1, 70, 1)[0]);
      // The walls and their parts.
      assertEquals("tuff_bricks", PrebuiltLook.block(id, f, "stone_bricks", 0, 2, 7, 0, 2)[0]);
      assertEquals("tuff_brick_stairs", PrebuiltLook.block(id, f, "stone_brick_stairs", 0, 2, 7, 0, 2)[0]);
      assertEquals("cobblestone_wall", PrebuiltLook.block(id, f, "mossy_stone_brick_wall", 0, 2, 7, 0, 1)[0]);
      // Wood, calcite and the like are left.
      assertNull(PrebuiltLook.block(id, f, "spruce_planks", 0, 2, 7, 0, 1));
      assertNull(PrebuiltLook.block(id, f, "calcite", 0, 2, 7, 0, 1));
   }

   @Test
   void onlyChatGptsTownLandmarksInVillagersTowns() {
      assertNotNull(PrebuiltLook.room("settlements2_prebuilt:stable_town_hot"));
      assertNull(PrebuiltLook.room("settlements2_prebuilt:inn_16x20_normal"), "our own landmark");
      assertNull(PrebuiltLook.room("settlements2_prebuilt:pillager_jail_small_normal"));
      assertNull(PrebuiltLook.room("settlements2_prebuilt:mansion_50x45_normal"));
      assertNull(PrebuiltLook.block("settlements2_prebuilt:grocer_town_normal", null, "stone_bricks", 0, 0, 0, 0, Style.DARK), "pillagers' towns");
      // Hot lands: sandstone is the masonry, the brick trim left.
      assertEquals("red_sandstone", PrebuiltLook.block("settlements2_prebuilt:grocer_town_hot", null, "cut_sandstone", 0, 0, 0, 0, 2)[0]);
      assertNull(PrebuiltLook.block("settlements2_prebuilt:grocer_town_hot", null, "bricks", 0, 0, 0, 0, 2));
   }

   @Test
   void noGraniteDioriteOrAndesite() {
      for (PrebuiltLook.Stone[] row : PrebuiltLook.STONES) {
         for (PrebuiltLook.Stone s : row) {
            assertFalse(s.toString().matches(".*(granite|diorite|andesite).*"), s.toString());
         }
      }

      for (PrebuiltLook.Floor[] row : PrebuiltLook.FLOORS) {
         for (PrebuiltLook.Floor f : row) {
            assertFalse(f.toString().matches(".*(granite|diorite|andesite).*"), f.toString());
         }
      }

      int[] seen = new int[100];
      for (int x = 0; x < 50; x++) {
         for (int z = 0; z < 50; z++) {
            seen[PrebuiltLook.roll(x, 64, z)]++;
         }
      }

      for (int k : seen) {
         assertTrue(k > 0, "every roll comes up");
      }
   }
}
