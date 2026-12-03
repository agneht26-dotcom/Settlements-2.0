/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The gates in the rails across the arcade's terraces (the 30th list's 1b.5, "fences blocking the way on arcade": the rail
 * between the royal and the common terrace had shut the walk round the court from the court's parapet to the wall): in
 * every saved city and capital castle a gate in each such rail, a body standing before and behind it.
 */
class RailGateTest {
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void railsHaveGates() throws Exception {
      StringBuilder faults = new StringBuilder();
      for (String name : new String[]{"city-plan-temperate", "city-plan-cold", "city-plan-hot", "capital-plan-temperate", "capital-plan-cold", "capital-plan-hot"}) {
         CastleTemplate t;
         try (InputStream in = new FileInputStream(new File("src/main/resources/data/settlements2/castles/" + name + ".s2castle"))) {
            t = CastleTemplate.read(in);
         }

         Map<Long, CastleTemplate.Kind> m = new HashMap<>();
         for (int x = 0; x < t.w; x++) {
            for (int z = 0; z < t.d; z++) {
               int[] col = t.blocks[x * t.d + z];
               for (int j = 0; col != null && j + 1 < col.length; j += 2) {
                  m.put(key(x, col[j], z), t.kinds.get(col[j + 1]));
               }
            }
         }

         int gates = 0;
         for (Map.Entry<Long, CastleTemplate.Kind> e : m.entrySet()) {
            int y = (int)(e.getKey() >> 40);
            if (e.getValue().material() != Material.BALCONY_GATE || y < 5) {
               continue;
            }

            gates++;
            int x = (int)((e.getKey() >> 20) & 0xFFFFF) - 1000;
            int z = (int)(e.getKey() & 0xFFFFF) - 1000;
            int[] w = WAYS[e.getValue().facing() & 3];
            if (!stand(m, x + w[0], y, z + w[1]) || !stand(m, x - w[0], y, z - w[1])) {
               faults.append(name).append(": a gate with no ground before or behind it at ").append(x).append(' ').append(y).append(' ').append(z).append(';');
            }
         }

         if (gates < 4) {
            faults.append(name).append(": only ").append(gates).append(" gates in the terraces' rails;");
         }
      }

      assertTrue(faults.length() == 0, faults.toString());
   }

   private static long key(int x, int y, int z) {
      return ((long)y << 40) | ((long)(x + 1000) << 20) | (z + 1000);
   }

   private static boolean solid(Map<Long, CastleTemplate.Kind> m, int x, int y, int z) {
      CastleTemplate.Kind k = m.get(key(x, y, z));
      return k != null && k.material() != Material.AIR && !CastleShellTest.PASSABLE.contains(k.material());
   }

   /** A body stands there: two clear over something solid. */
   private static boolean stand(Map<Long, CastleTemplate.Kind> m, int x, int y, int z) {
      return !solid(m, x, y, z) && !solid(m, x, y + 1, z) && solid(m, x, y - 1, z);
   }
}
