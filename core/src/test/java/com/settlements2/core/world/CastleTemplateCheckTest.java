/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The saved templates themselves (P11 step 6, `docs/CASTLES-PREBUILT-PLAN.md` "Check"): each one in the core's resources
 * read back and placed, nothing in it floats: every block hangs together with the ground through the blocks round it
 * (their faces, edges or corners) (a flag on its pole, a lantern on its chain), and every thing (an armour stand, a painting, a frame)
 * stands by a block. The ways in and the rooms' doors are checked where the templates are made (`CastleExport`,
 * `PlanExport`): a template is its source block for block.
 */
class CastleTemplateCheckTest {
   private static final int[][] SIX = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

   @Test
   void nothingInASavedTemplateFloats() {
      List<String> bad = new ArrayList<>();
      int checked = 0;
      for (String tier : new String[]{"market_town", "town", "city", "capital"}) {
         for (String v : CastleTemplate.allVariants(tier)) {
            for (Style.Climate climate : Style.Climate.values()) {
               String name = v + "-" + climate.name().toLowerCase();
               CastleTemplate t = CastleTemplate.load(name);
               assertTrue(t != null, "no template " + name);
               String f = floating(t);
               if (!f.isEmpty()) {
                  bad.add(name + ": " + f);
               }

               checked++;
            }
         }
      }

      System.out.println("CastleTemplateCheckTest: " + checked + " templates, " + bad.size() + " with floating blocks or things");
      bad.forEach(b -> System.out.println("  " + b));
      assertTrue(checked == 42 && bad.isEmpty(), checked + " checked; " + String.join("; ", bad));
   }

   /** What floats in a template placed at turn 0: "" when nothing; else how many blocks and things, and the first few. */
   static String floating(CastleTemplate t) {
      Map<Long, Material> at = new HashMap<>();
      Map<Long, Integer> ground = new HashMap<>();
      List<ChunkWork.Thing> things = new ArrayList<>();
      for (int cx = 0; cx <= (t.w - 1) / 16; cx++) {
         for (int cz = 0; cz <= (t.d - 1) / 16; cz++) {
            ChunkWork w = new ChunkWork(cx, cz);
            t.place(0, t.base, 0, 0, w);
            for (ChunkWork.Column c : w.columns) {
               ground.put(key(c.x(), 0, c.z()), c.y());
            }

            for (ChunkWork.Block b : w.blocks) {
               at.put(key(b.x(), b.y(), b.z()), b.material());
            }

            things.addAll(w.things);
         }
      }

      at.values().removeIf(m -> m == Material.AIR);
      // From every block on or in the ground, through the blocks beside, over and under each other.
      Set<Long> held = new HashSet<>();
      ArrayDeque<Long> todo = new ArrayDeque<>();
      for (Long k : at.keySet()) {
         Integer g = ground.get(key(x(k), 0, z(k)));
         if (y(k) <= (g == null ? t.base : g) + 1) {
            held.add(k);
            todo.add(k);
         }
      }

      // (Through a block's edges and corners too: a stepped roof's courses touch only along their edges, one up and one
      // in, as stairs roofs are built.)
      while (!todo.isEmpty()) {
         long k = todo.poll();
         for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
               for (int dz = -1; dz <= 1; dz++) {
                  long n = key(x(k) + dx, y(k) + dy, z(k) + dz);
                  if (at.containsKey(n) && held.add(n)) {
                     todo.add(n);
                  }
               }
            }
         }
      }

      StringBuilder out = new StringBuilder();
      int loose = 0;
      for (Map.Entry<Long, Material> e : at.entrySet()) {
         if (!held.contains(e.getKey())) {
            if (loose++ < 5) {
               long k = e.getKey();
               out.append(String.format(" %s at %d %d %d", e.getValue(), x(k), y(k) - t.base, z(k)));
            }
         }
      }

      int alone = 0;
      for (ChunkWork.Thing th : things) {
         boolean by = false;
         for (int[] o : SIX) {
            by |= at.containsKey(key(th.x() + o[0], th.y() + o[1], th.z() + o[2]));
         }

         if (!by) {
            if (alone++ < 3) {
               out.append(String.format(" thing %d at %d %d %d", th.kind(), th.x(), th.y() - t.base, th.z()));
            }
         }
      }

      return loose == 0 && alone == 0 ? "" : loose + " blocks, " + alone + " things:" + out;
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
