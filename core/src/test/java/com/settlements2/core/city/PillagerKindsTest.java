/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import org.junit.jupiter.api.Test;

/** The pillagers' sites' contents as the user picked them (citadel_4, pillager_kinds of 2026-11-03). */
class PillagerKindsTest {
   @Test
   void sitesWantWhatWasPicked() {
      for (Tier tier : new Tier[]{Tier.SCOUT_CAMP, Tier.OUTPOST, Tier.WAR_CAMP, Tier.FORTRESS, Tier.CITADEL}) {
         assertTrue(!PillagerKinds.wants(tier).isEmpty(), tier + " wants Gemini's buildings");
      }

      assertTrue(PillagerKinds.wants(Tier.COVE).isEmpty(), "pirates keep their own");
      // (A hideout's row: Gemini's small buildings, a watchtower at each end; 1f.12.)
      assertTrue(PillagerKinds.wants(Tier.HIDEOUT).stream().anyMatch(w -> w.kind() == PillagerKinds.WATCHTOWER_BASTION && w.count() == 2)
         && PillagerKinds.wants(Tier.HIDEOUT).size() >= 4, "a hideout's row: buildings and two watchtowers");
      assertEquals(PillagerKinds.Walls.TOWN_WALL_AND_PALISADE, PillagerKinds.walls(Tier.CITADEL));
      assertEquals(PillagerKinds.Walls.TOWN_WALL, PillagerKinds.walls(Tier.FORTRESS));
      assertEquals(PillagerKinds.Walls.PALISADE, PillagerKinds.walls(Tier.WAR_CAMP));
      assertEquals(PillagerKinds.Walls.PALISADE, PillagerKinds.walls(Tier.OUTPOST));
      for (Tier tier : new Tier[]{Tier.SCOUT_CAMP, Tier.HIDEOUT, Tier.COVE}) {
         assertEquals(PillagerKinds.Walls.NONE, PillagerKinds.walls(tier));
      }

      // Each site's buildings take less ground than a fifth of its villagers' twin's reach squared (room for tents, ways).
      for (Tier tier : Tier.values()) {
         double ground = 0.0;
         for (PillagerKinds.Want w : PillagerKinds.wants(tier)) {
            ground += (double)w.kind().front(w.large()) * w.kind().depth(w.large()) * w.count();
         }

         assertTrue(ground < tier.planAs().reach * tier.planAs().reach / 5.0, tier + " wants " + ground + " blocks of ground");
      }
   }
}
