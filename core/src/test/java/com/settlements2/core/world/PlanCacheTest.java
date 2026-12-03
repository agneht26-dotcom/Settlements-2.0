/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The tests' plan cache holds what it made weakly (2026-11-18: held strongly, every plan stayed and core1118a's test run
 * ran out of its 12 GB): it still knows its own objects, by identity, not an equal copy, and hands back the same one.
 */
class PlanCacheTest {
   @Test
   void knowsWhatItMadeByIdentity() {
      if (!PlanCache.ON) {
         return;
      }

      List<Object> key = PlanCache.key("PlanCacheTest", System.nanoTime());
      List<String> made = PlanCache.get("test", key, () -> new ArrayList<>(List.of("a", "b")));
      assertTrue(PlanCache.made(made), "its own value");
      assertFalse(PlanCache.made(new ArrayList<>(List.of("a", "b"))), "an equal copy is not its own");
      assertSame(made, PlanCache.get("test", key, ArrayList::new), "the same value again");
      Object land = new Object();
      PlanCache.mark(land);
      assertTrue(PlanCache.made(land), "a marked object");
      assertFalse(PlanCache.made(new Object()), "another object");
   }

   /** A thread making its own plans, or with a planner switch off its game setting, shares none (2026-11-18, DoorPathTest). */
   @Test
   void ownPlansAndSwitchesOffShareNothing() {
      if (!PlanCache.ON) {
         return;
      }

      assertTrue(PlanCache.key("PlanCacheTest") != null, "the game's settings share");
      PlanCache.OWN.set(true);
      try {
         assertNull(PlanCache.key("PlanCacheTest"), "own plans");
      } finally {
         PlanCache.OWN.remove();
      }

      GateRoads.OFF.set(true);
      try {
         assertNull(PlanCache.key("PlanCacheTest"), "gate roads off");
      } finally {
         GateRoads.OFF.set(false);
      }

      WallLayout.RUGGED_ON.set(false);
      try {
         assertNull(PlanCache.key("PlanCacheTest"), "smooth walls");
      } finally {
         WallLayout.RUGGED_ON.remove();
      }
   }
}
