/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The showcase items' numbers: a trim over an item leaves its kind and tier, and old numbers read as before. */
class ShowcaseTest {
   @Test
   void trimsRoundTrip() {
      for (int kind = 0; kind <= Showcase.BOOK; kind++) {
         for (int tier = 0; tier <= Showcase.DIAMOND; tier++) {
            int item = Showcase.item(kind, tier);
            assertEquals(kind, Showcase.kind(item));
            assertEquals(tier, Showcase.tier(item));
            assertEquals(0, Showcase.trim(item));
            for (int pattern : new int[]{0, 7, 17}) {
               for (int material : new int[]{0, 9}) {
                  int t = Showcase.trimmed(item, pattern, material);
                  assertEquals(kind, Showcase.kind(t));
                  assertEquals(tier, Showcase.tier(t));
                  assertEquals(pattern, Showcase.pattern(t));
                  assertEquals(material, Showcase.material(t));
               }
            }
         }
      }
   }
}
