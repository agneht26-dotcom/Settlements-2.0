/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The market and town castles' kitchen gardens in their yards (0z.19, YardGarden): in the saved templates. */
class YardGardenTest {
   @Test
   void mostSolidCastlesHaveAKitchenGarden() {
      int with = 0;
      int all = 0;
      StringBuilder none = new StringBuilder();
      for (String tier : new String[]{"market_town", "town"}) {
         for (String shape : new String[]{"oblong", "oblong-small", "polygon", "polygon-small", "square", "square-small"}) {
            for (String climate : new String[]{"cold", "temperate", "hot"}) {
               String name = tier + "-" + shape + "-" + climate;
               CastleTemplate t = CastleTemplate.load(name);
               assertTrue(t != null, "no template " + name);
               all++;
               int farmland = 0;
               int water = 0;
               for (int[] col : t.blocks) {
                  for (int k = 1; k < col.length; k += 2) {
                     Material m = t.kinds.get(col[k]).material();
                     farmland += m == Material.FARMLAND ? 1 : 0;
                     water += m == Material.WATER ? 1 : 0;
                  }
               }
               if (farmland >= 20 && water >= 5) {
                  with++;
               } else {
                  none.append(" ").append(name);
               }
            }
         }
      }
      assertTrue(with >= 30, with + " of " + all + " castles have a kitchen garden; none in" + none);
   }
}
