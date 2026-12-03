/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 26th list's 0x.35 (the user's pick, docs/picks/list26-doubts.json "horse_armour": "Every stable horse but the king's
 * and queen's wears iron horse armour, saddled and named, all black; the king's and queen's gold armour"): a horse put in
 * every stall of every saved castle template that has stables (the prebuilt castles had none, the 2026-11-18 audit).
 * A stall: a trough with hay beside it along the back wall; its horse one block out from the trough, room for its body
 * (three high over it clear, 0x.34, the block before it clear and a block beside it, a stall two wide or more). The two stalls nearest the "Stables" board (by the
 * door) get the king's and the queen's horses. Template horses already there are taken out first, so it can run again.
 * A tool: `gradlew :core:castleExport --tests "*CastleHorses" -Ps2.save=<castles dir>`.
 */
class CastleHorses {
   @Test
   @Tag("export")
   void horses() throws Exception {
      String dir = System.getProperty("s2.save", "");
      if (dir.isEmpty()) {
         return;
      }

      File[] files = new File(dir).listFiles((d, n) -> n.endsWith(".s2castle"));
      java.util.Arrays.sort(files);
      for (File f : files) {
         CastleTemplate t;
         try (InputStream in = new FileInputStream(f)) {
            t = CastleTemplate.read(in);
         }

         t.things.removeIf(k -> k.kind() == ChunkWork.Thing.ANIMAL && ChunkWork.Thing.horse(k.item()));
         List<int[]> stalls = stalls(t);
         if (!stalls.isEmpty()) {
            int[] board = board(t, stalls.get(0));
            stalls.sort(Comparator.comparingDouble(s -> Math.hypot(s[0] - board[0], s[2] - board[1])));
            for (int i = 0; i < stalls.size(); i++) {
               int[] s = stalls.get(i);
               int item = i == 0 ? ChunkWork.Thing.HORSE_KING : i == 1 ? ChunkWork.Thing.HORSE_QUEEN : ChunkWork.Thing.HORSE_KNIGHT;
               t.things.add(new ChunkWork.Thing(ChunkWork.Thing.ANIMAL, s[0], s[1], s[2], s[3], item));
            }
         }

         try (OutputStream out = new FileOutputStream(f)) {
            t.write(out);
         }

         System.out.println("CastleHorses: " + f.getName() + ": " + stalls.size() + " horses"
            + stalls.stream().map(s -> " (" + s[0] + "," + s[1] + "," + s[2] + ")").reduce("", String::concat));
      }
   }

   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** Each stall's horse: x, y, z (local) and the way it faces (out of the stall, 0 north to 3 west). */
   static List<int[]> stalls(CastleTemplate t) {
      List<int[]> out = new ArrayList<>();
      for (int x = 0; x < t.w; x++) {
         for (int z = 0; z < t.d; z++) {
            int[] b = t.blocks[x * t.d + z];
            for (int j = 0; j < b.length; j += 2) {
               if (t.kinds.get(b[j + 1]).material() != Material.TROUGH) {
                  continue;
               }

               int y = b[j];
               for (int w = 0; w < 4; w++) {
                  int dx = WAYS[w][0];
                  int dz = WAYS[w][1];
                  // (The back wall behind the trough, hay beside it along that wall, the horse's place out from it.)
                  boolean hay = at(t, x + dz, y, z + dx) == Material.HAY || at(t, x - dz, y, z - dx) == Material.HAY;
                  if (!hay || at(t, x - dx, y, z - dz) == null || at(t, x - dx, y + 1, z - dz) == null) {
                     continue;
                  }

                  int hx = x + dx;
                  int hz = z + dz;
                  // (A stall two wide: one side clear will do, the game sets the horse half a block over, clear of the fence.)
                  // (And the block before it clear: room to turn and walk out, no nook or feed pen.)
                  if (clear(t, hx, y, hz, 3) && clear(t, hx + dx, y, hz + dz, 2) && (clear(t, hx + dz, y, hz + dx, 2) || clear(t, hx - dz, y, hz - dx, 2))
                     && out.stream().noneMatch(s -> Math.abs(s[0] - hx) + Math.abs(s[2] - hz) < 3)) {
                     out.add(new int[]{hx, y, hz, w});
                  }
               }
            }
         }
      }

      return out;
   }

   /** The "Stables" board's place (by the stable's door), else the first stall's. */
   private static int[] board(CastleTemplate t, int[] first) {
      int[] best = {first[0], first[2]};
      double far = Double.MAX_VALUE;
      for (ChunkWork.Board b : t.boards) {
         if (b.lines().stream().anyMatch(s -> s.toLowerCase(java.util.Locale.ROOT).contains("stable"))) {
            double dd = Math.hypot(b.x() - first[0], b.z() - first[2]);
            if (dd < far) {
               far = dd;
               best = new int[]{b.x(), b.z()};
            }
         }
      }

      return best;
   }

   private static Material at(CastleTemplate t, int x, int y, int z) {
      if (x < 0 || z < 0 || x >= t.w || z >= t.d) {
         return null;
      }

      int[] b = t.blocks[x * t.d + z];
      for (int j = 0; j < b.length; j += 2) {
         if (b[j] == y) {
            return t.kinds.get(b[j + 1]).material();
         }
      }

      return null;
   }

   /** Nothing in the template at x, z from y for `high` blocks (carpet on the floor aside). */
   private static boolean clear(CastleTemplate t, int x, int y, int z, int high) {
      if (x < 0 || z < 0 || x >= t.w || z >= t.d) {
         return false;
      }

      for (int i = 0; i < high; i++) {
         if (at(t, x, y + i, z) != null) {
            return false;
         }
      }

      return true;
   }
}
