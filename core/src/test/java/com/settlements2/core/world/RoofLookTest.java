/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The houses' roofs on prebuilt landmarks (RoofLook; the 38th list's 1j.10, 1j.13). */
class RoofLookTest {
   private static final String SPRUCE = "settlements2_prebuilt:apothecary_house_normal";

   /** A gabled house of 8 by 6 blocks: walls three high, a spruce stair roof over them with a plank ridge and a stone-brick trim, a chimney's cap. */
   private static Map<String, String> house() {
      Map<String, String> g = new HashMap<>();
      for (int x = 0; x < 8; x++) {
         for (int z = 0; z < 6; z++) {
            for (int y = 0; y < 3; y++) {
               g.put(x + "," + y + "," + z, y == 0 ? "stone_bricks" : "oak_planks");
            }
         }
      }

      for (int z = 0; z < 6; z++) {
         for (int x = 0; x < 8; x++) {
            // Roof courses along z: stairs the two sides, a plank ridge, repeated every layer up.
            int h = Math.min(x, 7 - x);
            g.put(x + "," + (3 + h) + "," + z, h == 3 ? "spruce_planks" : "spruce_stairs");
         }

         g.put("0,3," + z, "spruce_stairs");
      }

      // A chimney: a shaft of bricks above the roof, capped by a ring of stone-brick stairs, two blocks from the roof's edge.
      for (int y = 0; y < 8; y++) {
         g.put("9," + y + ",2", "stone_bricks");
      }

      g.put("9,8,2", "stone_brick_stairs");
      g.put("9,8,3", "stone_brick_slab");
      return g;
   }

   @Test
   void roofIsFoundWithItsRidgeAndNotTheWalls() {
      Map<String, String> g = house();
      Set<Long> cells = RoofLook.cells((x, y, z) -> g.get(x + "," + y + "," + z), 10, 9, 6);
      assertTrue(RoofLook.has(cells, 1, 3 + 1, 2), "a roof stair");
      assertTrue(RoofLook.has(cells, 3, 3 + 3, 2), "the ridge's plank beside a stair");
      assertFalse(RoofLook.has(cells, 2, 1, 2), "a wall's plank under the roof");
      assertFalse(RoofLook.has(cells, 9, 8, 2), "a chimney's cap");
      assertFalse(RoofLook.has(cells, 9, 8, 3), "a chimney's cap slab");
   }

   /** A wood slab capping a chimney's stone shaft beside the roof is no roof (the inn's chimney tops, 1j.13). */
   @Test
   void chimneyCapOnAShaftIsNotRoof() {
      Map<String, String> g = house();
      // A shaft on the eave's side, capped by a spruce slab that touches the roof's slope one layer down.
      g.put("7,3,2", "stone_bricks");
      g.put("7,4,2", "stone_bricks");
      g.put("7,5,2", "spruce_slab");
      Set<Long> cells = RoofLook.cells((x, y, z) -> g.get(x + "," + y + "," + z), 10, 9, 6);
      assertFalse(RoofLook.has(cells, 7, 5, 2), "the slab on the shaft");
      assertTrue(RoofLook.has(cells, 6, 4, 2), "the roof stair beside it");
      assertTrue(RoofLook.has(cells, 1, 4, 2), "the roof on the wall tops");
   }

   @Test
   void namesTakeTheHousesRoof() {
      assertEquals("bamboo_mosaic_stairs", RoofLook.to("spruce_stairs", "bamboo_mosaic"));
      assertEquals("bamboo_mosaic_slab", RoofLook.to("dark_oak_slab", "bamboo_mosaic"));
      assertEquals("bamboo_mosaic", RoofLook.to("spruce_planks", "bamboo_mosaic"));
      assertEquals("dark_oak_stairs", RoofLook.to("stone_brick_stairs", "dark_oak"), "the gable trim");
      assertEquals("dark_oak_planks", RoofLook.to("oak_planks", "dark_oak"));
      assertNull(RoofLook.to("dark_oak_stairs", "dark_oak"), "already the house roof");
      assertNull(RoofLook.to("stone_bricks", "dark_oak"), "a wall");
      assertNull(RoofLook.to("spruce_fence", "dark_oak"));
   }

   @Test
   void targetsByPlaceAndClimate() {
      assertEquals("dark_oak", RoofLook.target(SPRUCE, RoofLook.Mode.TOWN));
      assertEquals("bamboo_mosaic", RoofLook.target(SPRUCE, RoofLook.Mode.VILLAGE), "thatch in temperate villages");
      assertEquals("dark_oak", RoofLook.target("settlements2_prebuilt:apothecary_house_cold", RoofLook.Mode.VILLAGE), "dark oak where it snows");
      assertEquals("dark_oak", RoofLook.target("settlements2_prebuilt:church_11x14_normal", RoofLook.Mode.VILLAGE), "a church is not thatched");
      assertNull(RoofLook.target("settlements2_prebuilt:apothecary_house_hot", RoofLook.Mode.TOWN), "hot lands' roofs");
      assertNull(RoofLook.target("settlements2_prebuilt:cooper_9x10_rich_normal", RoofLook.Mode.TOWN), "a rich copy");
      assertNull(RoofLook.target("settlements2_prebuilt:pillager_jail_small_normal", RoofLook.Mode.VILLAGE), "the pillagers'");
   }
}
