/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import org.junit.jupiter.api.Test;

/**
 * LIST-39 1k.8 (the user: "/s2 pillager strongholds are not working"; the log: No pillagers' kind "stronghold") and 1k.10
 * ("/s2 pillager warlords keep should be under /s2 find"): the words `/s2 pillager` and `/s2 find` take name the
 * pillagers' sites by their ids and by the names players read, one or more.
 */
class FindWordsTest {
   @Test
   void everyPillagerSiteByItsWords() {
      String[][] words = {
         {"stronghold", "FORTRESS"}, {"strongholds", "FORTRESS"}, {"pillager_stronghold", "FORTRESS"}, {"fortress", "FORTRESS"},
         {"warlords_keep", "CITADEL"}, {"Warlord's_Keep", "CITADEL"}, {"warlords_keeps", "CITADEL"}, {"citadel", "CITADEL"},
         {"scout_camps", "SCOUT_CAMP"}, {"outpost", "OUTPOST"}, {"war_camp", "WAR_CAMP"}, {"hideouts", "HIDEOUT"}, {"cove", "COVE"}};
      for (String[] w : words) {
         assertEquals(Tier.valueOf(w[1]), Finds.pillagerSite(w[0]), w[0]);
      }

      assertNull(Finds.pillagerSite("castle"));
      assertNull(Finds.pillagerSite("village"));
      // (Each site's label read back names it: "pillager stronghold" no longer squashes to "tronghold".)
      for (Tier t : Tier.values()) {
         if (t.pillager) {
            assertEquals(t, Finds.pillagerSite(t.label()), t.label());
         }
      }
   }

   @Test
   void buildingsByTheirWords() {
      for (String b : Finds.PILLAGER_BUILDINGS) {
         assertTrue(Finds.names(b, b), b);
         assertTrue(Finds.names("pillager_" + b, b), "pillager_" + b);
      }
   }
}
