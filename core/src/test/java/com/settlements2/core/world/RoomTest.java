/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Rooms (user, 2026-10-14: "the structure should only split into rooms only whne the structure is big enough and the
 * individual rooms should have atleast 5x3 space between the walls, so split into less rooms"): on plain rectangles
 * from 3 x 5 to 16 x 24 inside, every room's floor holds 5 x 3 between its walls, and no storey under
 * ROOMS_FROM[0] blocks of floor is cut.
 */
class RoomTest {
   @Test
   void roomsAreFiveByThreeAtLeast() {
      int storeys = 0;
      int cut = 0;
      for (int w = 3; w <= 16; w++) {
         for (int l = 5; l <= 24; l++) {
            boolean[][] inner = new boolean[w + 2][l + 2];
            for (int i = 1; i <= w; i++) {
               for (int j = 1; j <= l; j++) {
                  inner[i][j] = true;
               }
            }

            Houses.Rooms rooms = Houses.rooms("house", inner, java.util.Set.of(), -10, -10);
            storeys++;
            cut += rooms.count() > 1 ? 1 : 0;
            assertTrue(rooms.count() == 1 || w * l >= Houses.ROOMS_FROM[0], rooms.count() + " rooms in " + w + " x " + l);
            assertTrue(rooms.doorways().size() == rooms.count() - 1, "a door in each room's wall, " + w + " x " + l);
            for (int r = 0; r < rooms.count(); r++) {
               int room = r;
               assertTrue(Houses.fits((i, j) -> rooms.of()[i][j] == room, w, l), "room " + r + " of " + rooms.count() + " in " + w + " x " + l + " under 5 x 3");
            }
         }
      }

      System.out.println("RoomTest: " + cut + " of " + storeys + " storeys cut into rooms");
      assertTrue(cut >= storeys / 3, cut + " of " + storeys + " storeys cut into rooms");
   }
}
