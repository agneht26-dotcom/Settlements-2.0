/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The plan castles' stairs down to the basements (the 28th list's 0z.9, "the stairs to the basement or crypt etc, should
 * be in a seperate smaller room, not in the middle of other rooms like kitchen"): every straight flight down from a room
 * comes up in a stair hall, walled to the ceiling, with a door into the room, and both ends still walked.
 */
class PlanStairHallTest {
   @Test
   void city() {
      this.halls("city", Style.Climate.TEMPERATE, 3);
      this.halls("city", Style.Climate.HOT, 3);
   }

   @Test
   void capital() {
      this.halls("capital", Style.Climate.TEMPERATE, 4);
      this.halls("capital", Style.Climate.COLD, 4);
   }

   private void halls(String plan, Style.Climate climate, int want) {
      PlanBuilder b = new PlanBuilder(CastlePlan.load(plan), 0).climate(climate).build();
      String name = plan + " " + climate;
      assertTrue(b.stairs.unwalled.isEmpty(), name + ": flights down with no stair hall " + b.stairs.unwalled);
      assertEquals(want, b.stairs.halls.size(), name + ": stair halls");
      for (PlanStairs.Hall h : b.stairs.halls) {
         int[] d = h.door();
         int y = b.base;
         boolean door = false;
         for (int k = -20; k <= 20 && !door; k++) {
            door = b.at(d[0], k + y, d[1]) == Material.DOOR_LOWER;
         }
         assertTrue(door, name + ": a door in the stair hall at " + d[0] + "," + d[1]);
         assertTrue(h.ring().size() >= 6, name + ": the stair hall's walls " + h.ring().size());
      }
      assertTrue(b.faults.stream().noneMatch(f -> f.startsWith("no way") || f.startsWith("unreached")), name + ": " + b.faults);
   }
}
