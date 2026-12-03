/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A square tower's stair as the user built it in a market castle's gate tower (the 28th list, 0z.2-0z.4, "this is how it
 * should be built"): eight by eight inside, two wide, four steps, a two by two landing in the corner, four steps to the
 * next floor; a railing beside every step at its height and one over, round the well's edge and round each floor's
 * opening; a lantern on a post at each flight's foot.
 */
class TowerStairTest {
   private static final int[][] FOUR = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void eightByEight() {
      Set<Long> inside = new LinkedHashSet<>();
      for (int x = 0; x < 8; x++) {
         for (int z = 0; z < 8; z++) {
            inside.add(TowerStair.key(x, z));
         }
      }

      // (Round the wall the way it climbs: along the north wall east, down the east wall, back along the south, up the west.)
      List<int[]> path = new ArrayList<>();
      for (int x = 0; x < 8; x++) {
         path.add(new int[]{x, 0});
      }

      for (int z = 1; z < 8; z++) {
         path.add(new int[]{7, z});
      }

      for (int x = 6; x >= 0; x--) {
         path.add(new int[]{x, 7});
      }

      for (int z = 6; z >= 1; z--) {
         path.add(new int[]{0, z});
      }

      TowerStair s = new TowerStair(path.toArray(new int[0][]), inside, false, 4.0, 4.0, 72, 88, true);
      assertEquals(List.of(80, 88), s.tops, "a flight to each floor");
      for (int base : new int[]{72, 80}) {
         int landing = -1;
         for (int y = base + 1; y <= base + 8; y++) {
            List<int[]> steps = new ArrayList<>();
            List<int[]> flat = new ArrayList<>();
            for (long b : inside) {
               int[] t = s.treads((int)(b >> 32), (int)b).get(y);
               if (t != null && t[0] != TowerStair.UNDER) {
                  (t[0] == TowerStair.STEP ? steps : flat).add(new int[]{(int)(b >> 32), (int)b, t[1]});
               }
            }

            assertEquals(2, steps.size(), "two wide at " + y);
            int[] a = steps.get(0);
            int[] c = steps.get(1);
            assertEquals(1, Math.abs(a[0] - c[0]) + Math.abs(a[1] - c[1]), "side by side at " + y);
            assertEquals(a[2], c[2], "facing alike at " + y);
            assertEquals(0, FOUR[a[2]][0] * (c[0] - a[0]) + FOUR[a[2]][1] * (c[1] - a[1]), "across the way up at " + y);
            if (!flat.isEmpty()) {
               assertEquals(-1, landing, "one landing a flight");
               landing = y;
               assertEquals(4, flat.size(), "the corner's landing two by two");
               int x0 = flat.stream().mapToInt(q -> q[0]).min().orElseThrow();
               int z0 = flat.stream().mapToInt(q -> q[1]).min().orElseThrow();
               for (int[] q : flat) {
                  assertTrue(q[0] - x0 <= 1 && q[1] - z0 <= 1, "the landing square");
               }

               assertTrue((x0 == 0 || x0 == 6) && (z0 == 0 || z0 == 6), "the landing in a corner");
            }
         }

         assertEquals(base + 4, landing, "four steps, the landing, four steps");
         boolean lit = false;
         for (long b : inside) {
            lit |= s.lanterns((int)(b >> 32), (int)b).contains(base + 2) && s.rails((int)(b >> 32), (int)b).contains(base + 1);
         }

         assertTrue(lit, "a lantern on the post at the foot of the flight from " + base);
      }

      for (long b : inside) {
         int x = (int)(b >> 32);
         int z = (int)b;
         int last = -1000;
         for (Map.Entry<Integer, int[]> e : s.treads(x, z).entrySet()) {
            if (e.getValue()[0] == TowerStair.UNDER) {
               continue;
            }

            int y = e.getKey();
            assertTrue(y - last >= 4, "head room over " + x + "," + z + " at " + last);
            last = y;
            // (The railing beside a step, at its height and one over.)
            for (int[] w : FOUR) {
               long n = TowerStair.key(x + w[0], z + w[1]);
               if (e.getValue()[0] == TowerStair.STEP && inside.contains(n) && s.lane(x + w[0], z + w[1]) < 0) {
                  for (int k = y; k <= y + 1; k++) {
                     // (None in a walkway's head room, Q14: the walkway runs beside the flight's first steps.)
                     int kk = k;
                     if (s.ledges(x + w[0], z + w[1]).stream().anyMatch(l -> kk >= l && kk <= l + 2)) {
                        continue;
                     }

                     assertTrue(railed(s, x + w[0], z + w[1], k), "a railing beside the step " + x + "," + z + "," + y + " at " + k);
                  }
               }
            }
         }
      }

      // Off no floor's edge more than a step down: a floor block beside the opening railed one over it, or the drop one.
      for (int y : s.tops) {
         for (long b : inside) {
            int x = (int)(b >> 32);
            int z = (int)b;
            boolean floor = (s.lane(x, z) >= 0 || y == 88) && !s.near(x, z, y - 3, y);
            if (!floor || railed(s, x, z, y + 1)) {
               continue;
            }

            for (int[] w : FOUR) {
               int hx = x + w[0];
               int hz = z + w[1];
               if (inside.contains(TowerStair.key(hx, hz)) && !s.near(hx, hz, y, y) && s.near(hx, hz, y - 3, y - 1)) {
                  assertTrue(s.near(hx, hz, y - 1, y - 1), "off the floor at " + y + " from " + x + "," + z + " down into the opening");
               }
            }
         }

         // (The well's edge: under the stair's top floor, its middle open, the railing round it.)
         for (long b : inside) {
            int x = (int)(b >> 32);
            int z = (int)b;
            if (y == 88 || s.lane(x, z) >= 0 || s.ledges(x, z).contains(y)) {
               continue;
            }

            for (int[] w : FOUR) {
               if (s.lane(x + w[0], z + w[1]) >= 0 && !s.near(x + w[0], z + w[1], y - 3, y)) {
                  assertTrue(railed(s, x, z, y + 1), "the well's edge at " + x + "," + z + "," + y);
               }
            }
         }
      }
   }

   /** A railing (or its post's lantern) on a block at a height. */
   private static boolean railed(TowerStair s, int x, int z, int y) {
      return s.rails(x, z).contains(y) || s.lanterns(x, z).contains(y);
   }
}
