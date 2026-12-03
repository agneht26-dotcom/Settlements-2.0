/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.fabric.Landmarks;
import com.settlements2.core.road.Lighthouses;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.37 (the user's screenshot of 2026-11-14 21:07: "trim the extra area around lighthouse structures"):
 * every climate's lighthouse template fits its room (Landmarks' in a town, Lighthouses' by the roads) with at most a
 * block or two round it, the cold and hot ones' front aprons cut (tools/claude/lighthouse_trim.py).
 */
class LighthouseRoomTest {
   @Test
   void lighthousesFitTheirRoomsSnugly() {
      double[][] rooms = Landmarks.WATER_ROOM.get("lighthouse");
      int smallest = Integer.MAX_VALUE;
      for (Style.Climate climate : Style.Climate.values()) {
         for (Prebuilt.Entry e : Prebuilt.of("lighthouse", climate)) {
            boolean harbour = e.sx() > 33;
            double[] room = harbour ? rooms[0] : rooms[1];
            assertTrue(e.sx() <= room[0] - 2 && e.sz() <= room[1] - 2, e.id() + " " + e.sx() + "x" + e.sz() + " in its room " + room[0] + "x" + room[1]);
            assertTrue(room[0] * room[1] <= (e.sx() + 2) * (e.sz() + 2) * 1.05, e.id() + ": its room " + room[0] + "x" + room[1] + " no bigger than it and a block round");
            if (!harbour) {
               assertTrue(e.sx() <= Lighthouses.SIDE - 2 && e.sz() <= Lighthouses.DEPTH - 2, e.id() + " in the roadside plot");
               smallest = Math.min(smallest, Lighthouses.DEPTH - e.sz());
            }
         }
      }

      assertTrue(smallest <= 2, "the roadside plot a block round its template, not more: " + smallest);
   }
}
