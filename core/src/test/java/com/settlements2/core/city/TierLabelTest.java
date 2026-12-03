/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.archetype.Tier;
import org.junit.jupiter.api.Test;

/** "Pillager" before every pillagers' kind as players read it (the user, 2026-10-29, 0y.5); the villagers' kinds as they were. */
class TierLabelTest {
   @Test
   void pillagerKindsSayPillager() {
      assertEquals("pillager hideout", Tier.HIDEOUT.label());
      assertEquals("pillager scout camp", Tier.SCOUT_CAMP.label());
      assertEquals("market town", Tier.MARKET_TOWN.label());
      // (Renamed, the pick of 2026-10-31.)
      assertEquals("pillager stronghold", Tier.FORTRESS.label());
      assertEquals("pillager warlord's keep", Tier.CITADEL.label());
      for (Tier t : Tier.values()) {
         assertEquals(t.pillager, t.label().startsWith("pillager "), t.id);
      }
   }
}
