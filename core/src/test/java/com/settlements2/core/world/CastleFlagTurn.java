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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The user's 34th list, 1f.3 ("rotate flags on top of castles so it faces the camera when looking from the front view"):
 * in every saved castle template each tower flag's cloth, which ran from its pole toward the castle's back (seen edge on
 * from the front), turned a quarter about its pole, to run across the castle's front (as CastleShell now lays it).
 * A flag whose turned cloth would leave the template or meet another block stays as it was. A tool, run once:
 * `gradlew :core:castleExport --tests "*CastleFlagTurn" -Ps2.save=true`.
 */
class CastleFlagTurn {
   @Test
   @Tag("export")
   void turnFlags() throws Exception {
      String dir = System.getProperty("s2.save", "");
      if (dir.isEmpty()) {
         return;
      }

      File[] files = new File(dir).listFiles((d, n) -> n.endsWith(".s2castle"));
      int turned = 0;
      int kept = 0;
      for (File f : files) {
         CastleTemplate t;
         try (InputStream in = new FileInputStream(f)) {
            t = CastleTemplate.read(in);
         }

         // (The poles: each column's finials' top; the cloth by block.)
         Map<Long, Integer> poles = new HashMap<>();
         List<int[]> cloth = new ArrayList<>();
         for (int x = 0; x < t.w; x++) {
            for (int z = 0; z < t.d; z++) {
               int[] b = t.blocks[x * t.d + z];
               for (int j = 0; j < b.length; j += 2) {
                  Material m = t.kinds.get(b[j + 1]).material();
                  if (m == Material.ROOF_FINIAL) {
                     poles.merge(key(x, z), b[j], Math::max);
                  } else if (m == Material.FLAG_CLOTH) {
                     cloth.add(new int[]{x, b[j], z, b[j + 1]});
                  }
               }
            }
         }

         // (Each cloth block's pole: the nearest finial column in line with it, at least as high.)
         Map<Long, List<int[]>> flags = new HashMap<>();
         for (int[] c : cloth) {
            long best = Long.MIN_VALUE;
            int far = Integer.MAX_VALUE;
            for (Map.Entry<Long, Integer> p : poles.entrySet()) {
               int px = (int)(p.getKey() >> 32);
               int pz = (int)(long)p.getKey();
               int dd = Math.abs(px - c[0]) + Math.abs(pz - c[2]);
               if ((px == c[0] || pz == c[2]) && dd > 0 && dd <= 9 && p.getValue() >= c[1] && dd < far) {
                  far = dd;
                  best = p.getKey();
               }
            }

            if (best != Long.MIN_VALUE) {
               flags.computeIfAbsent(best, k -> new ArrayList<>()).add(c);
            }
         }

         for (Map.Entry<Long, List<int[]>> fl : flags.entrySet()) {
            int px = (int)(fl.getKey() >> 32);
            int pz = (int)(long)fl.getKey();
            List<int[]> to = new ArrayList<>();
            boolean ok = true;
            for (int[] c : fl.getValue()) {
               // (A quarter turn, as CastleShell's side from its back: (dx, dz) to (-dz, dx).)
               int dx = c[0] - px;
               int dz = c[2] - pz;
               int nx = px - dz;
               int nz = pz + dx;
               ok &= nx >= 0 && nz >= 0 && nx < t.w && nz < t.d && !has(t, nx, c[1], nz);
               to.add(new int[]{nx, c[1], nz, c[3]});
            }

            if (!ok) {
               kept++;
               continue;
            }

            for (int[] c : fl.getValue()) {
               remove(t, c[0], c[1], c[2]);
            }

            for (int[] c : to) {
               add(t, c[0], c[1], c[2], c[3]);
            }

            turned++;
         }

         try (OutputStream out = new FileOutputStream(f)) {
            t.write(out);
         }
      }

      System.out.println("CastleFlagTurn: " + files.length + " templates, " + turned + " flags turned, " + kept + " kept");
   }

   private static long key(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }

   private static boolean has(CastleTemplate t, int x, int y, int z) {
      int[] b = t.blocks[x * t.d + z];
      for (int j = 0; j < b.length; j += 2) {
         if (b[j] == y) {
            return true;
         }
      }

      return false;
   }

   private static void remove(CastleTemplate t, int x, int y, int z) {
      int[] b = t.blocks[x * t.d + z];
      int[] n = new int[b.length - 2];
      int k = 0;
      for (int j = 0; j < b.length; j += 2) {
         if (b[j] != y) {
            n[k++] = b[j];
            n[k++] = b[j + 1];
         }
      }

      t.blocks[x * t.d + z] = n;
   }

   private static void add(CastleTemplate t, int x, int y, int z, int kind) {
      int[] b = t.blocks[x * t.d + z];
      // (In height order, as the export writes a column.)
      int at = 0;
      while (at < b.length && b[at] < y) {
         at += 2;
      }

      int[] n = new int[b.length + 2];
      System.arraycopy(b, 0, n, 0, at);
      n[at] = y;
      n[at + 1] = kind;
      System.arraycopy(b, at, n, at + 2, b.length - at);
      t.blocks[x * t.d + z] = n;
   }
}
