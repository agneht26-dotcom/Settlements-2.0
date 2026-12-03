/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 0y.10 (the user, 2026-10-29: "wallside structures of a castle should also follow the rules that we set for other
 * buildings as well, like windows shouldnt be too close to a door"): in every saved castle template, no window glass
 * right beside a door (the houses' rule of 2026-10-14, "windows should be atleast 1 block away from a door").
 */
class CastleWindowDoorTest {
   private static final int[][] FOUR = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

   @Test
   void noGlassBesideADoor() {
      List<String> bad = new ArrayList<>();
      int checked = 0;
      int total = 0;
      for (String tier : new String[]{"market_town", "town", "city", "capital"}) {
         for (String v : CastleTemplate.allVariants(tier)) {
            for (Style.Climate climate : Style.Climate.values()) {
               String name = v + "-" + climate.name().toLowerCase();
               CastleTemplate t = CastleTemplate.load(name);
               assertTrue(t != null, "no template " + name);
               List<String> found = besideDoors(t);
               total += found.size();
               if (!found.isEmpty()) {
                  bad.add(name + ": " + found.size() + found.subList(0, Math.min(4, found.size())));
               }

               checked++;
            }
         }
      }

      System.out.println("CastleWindowDoorTest: " + checked + " templates, " + total + " windows beside a door, in " + bad.size());
      bad.forEach(b -> System.out.println("  " + b));
      assertTrue(checked == 42 && bad.isEmpty(), checked + " checked; " + String.join("; ", bad));
   }

   /** Every window block in `t` (placed at turn 0) with a door block beside it on the same course. */
   static List<String> besideDoors(CastleTemplate t) {
      Map<Long, Material> at = new HashMap<>();
      for (int cx = 0; cx <= (t.w - 1) / 16; cx++) {
         for (int cz = 0; cz <= (t.d - 1) / 16; cz++) {
            ChunkWork w = new ChunkWork(cx, cz);
            t.place(0, t.base, 0, 0, w);
            for (ChunkWork.Block b : w.blocks) {
               at.put(key(b.x(), b.y(), b.z()), b.material());
            }
         }
      }

      List<String> out = new ArrayList<>();
      for (Map.Entry<Long, Material> e : at.entrySet()) {
         if (e.getValue() != Material.WINDOW) {
            continue;
         }

         long k = e.getKey();
         for (int[] d : FOUR) {
            Material m = at.get(key(x(k) + d[0], y(k), z(k) + d[1]));
            if (m == Material.DOOR_LOWER || m == Material.DOOR_UPPER) {
               out.add(x(k) + " " + (y(k) - t.base) + " " + z(k));
               break;
            }
         }
      }

      return out;
   }

   private static long key(int x, int y, int z) {
      return ((long)x & 0x3FFFFF) << 42 | ((long)y & 0xFFFFF) << 22 | (long)z & 0x3FFFFF;
   }

   private static int x(long k) {
      return signed(k >>> 42, 22);
   }

   private static int y(long k) {
      return signed(k >>> 22 & 0xFFFFF, 20);
   }

   private static int z(long k) {
      return signed(k & 0x3FFFFF, 22);
   }

   private static int signed(long v, int bits) {
      return (int)(v << (64 - bits) >> (64 - bits));
   }
}
