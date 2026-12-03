/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A saved castle template beside a fresh export of it, block for block: how many blocks changed, of which kinds, and
 * where (by height band). `./gradlew :core:castleProbe --tests "*TemplateDiff*" -Ps2.dump=diff,town-square-temperate,...`
 * after `:core:castleExport` (no save).
 */
@Tag("probe")
class TemplateDiff {
   @Test
   void diff() throws Exception {
      String[] a = System.getProperty("s2.dump", "").split(",");
      if (!a[0].equals("diff")) {
         return;
      }

      // (`where:KIND`: each change from or to that kind listed with its place, x y z in the template.)
      String where = null;
      for (String t : a) {
         where = t.startsWith("where:") ? t.substring(6) : where;
      }

      for (int i = 1; i < a.length; i++) {
         if (a[i].startsWith("where:")) {
            continue;
         }

         // (`name@dir`: the saved one read from build/claude/dir instead, beside the resource's: what a past save changed.)
         // (`name%dir`: the export from build/claude/dir beside the fresh one: what a code change alone changes.)
         boolean pair = a[i].contains("%");
         String name = a[i].contains("@") ? a[i].substring(0, a[i].indexOf('@')) : pair ? a[i].substring(0, a[i].indexOf('%')) : a[i];
         CastleTemplate old = read(new File(a[i].contains("@") ? "build/claude/" + a[i].substring(a[i].indexOf('@') + 1) + "/" + name + ".s2castle"
            : pair ? "build/claude/" + a[i].substring(a[i].indexOf('%') + 1) + "/" + name + ".s2castle"
            : "src/main/resources/data/settlements2/castles/" + name + ".s2castle"));
         CastleTemplate now = read(new File(a[i].contains("@") ? "src/main/resources/data/settlements2/castles/" + name + ".s2castle"
            : "build/claude/templates/" + name + ".s2castle"));
         StringBuilder out = new StringBuilder(name + ": saved " + old.w + " x " + old.d + " base " + old.base + " front " + old.front + ", now " + now.w + " x " + now.d
            + " base " + now.base + " front " + now.front + "\n");
         // (The new one turned and shifted by the few blocks that line it up best with the saved one, by the blocks alike,
         // where the sample town's gate side moved; then the blocks' facings are left out, their own way of turning aside.)
         Map<Long, String> bare = blocks(old, true);
         int turn = 0;
         long shift = 0L;
         int best = -1;
         for (int t = 0; t < 4; t++) {
            Map<Long, String> tb = turnedBlocks(now, t);
            for (int dx = -3; dx <= 3; dx++) {
               for (int dz = -3; dz <= 3; dz++) {
                  long by = ((long)dx << 20) + dz;
                  int same = 0;
                  for (Map.Entry<Long, String> e : tb.entrySet()) {
                     if (e.getValue().equals(bare.get(e.getKey() + by))) {
                        same++;
                     }
                  }

                  if (same > best) {
                     best = same;
                     turn = t;
                     shift = by;
                  }
               }
            }
         }

         out.append("  lined up by turn ").append(turn).append(": ").append(best).append(" of ").append(bare.size()).append(" alike\n");
         Map<Long, String> was = turn == 0 ? blocks(old, false) : bare;
         Map<Long, String> is = new HashMap<>();
         final long by = shift;
         (turn == 0 ? blocks(now, false) : turnedBlocks(now, turn)).forEach((k, v) -> is.put(k + by, v));
         Map<String, Integer> kinds = new TreeMap<>();
         Map<Integer, Integer> bands = new TreeMap<>();
         // (Below 16 over the yard, the moss left out: where on the plan (3 by 3 columns a letter) and of which kinds.)
         Map<Integer, Integer> low = new HashMap<>();
         Map<String, Integer> lowKinds = new TreeMap<>();
         int changed = 0;
         java.util.Set<Long> keys = new java.util.HashSet<>(was.keySet());
         keys.addAll(is.keySet());
         int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
         for (long k : keys) {
            String o = was.getOrDefault(k, "-");
            String n = is.getOrDefault(k, "-");
            if (!o.equals(n)) {
               changed++;
               kinds.merge(o.replaceAll("/.*", "") + " > " + n.replaceAll("/.*", ""), 1, Integer::sum);
               int y = (int)(k >> 40);
               int x = (int)(k >> 20 & 0xFFFFF) - 1000;
               int z = (int)(k & 0xFFFFF) - 1000;
               if (where != null && (where.equals("ALL") || o.replaceAll("/.*", "").equals(where) || n.replaceAll("/.*", "").equals(where))) {
                  out.append("    at ").append(x).append(' ').append(y).append(' ').append(z).append(": ").append(o).append(" > ").append(n).append('\n');
               }
               bands.merge(Math.floorDiv(y, 8) * 8, 1, Integer::sum);
               boolean moss = o.replaceAll("/.*", "").replace("_MOSSY", "").equals(n.replaceAll("/.*", "").replace("_MOSSY", ""));
               if (y < 16 && !moss && x >= 0 && z >= 0 && x < 400 && z < 400) {
                  low.merge(x / 3 * 1000 + z / 3, 1, Integer::sum);
                  lowKinds.merge(o.replaceAll("/.*", "") + " > " + n.replaceAll("/.*", ""), 1, Integer::sum);
               }

               minX = Math.min(minX, x);
               maxX = Math.max(maxX, x);
               minZ = Math.min(minZ, z);
               maxZ = Math.max(maxZ, z);
            }
         }

         out.append("  ").append(changed).append(" of ").append(was.size()).append(" blocks changed, x ").append(minX).append("..").append(maxX).append(" z ").append(minZ)
            .append("..").append(maxZ).append("; by height over the yard ").append(bands).append("\n");
         kinds.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(30)
            .forEach(e -> out.append("    ").append(e.getValue()).append("  ").append(e.getKey()).append("\n"));
         if (Boolean.getBoolean("s2.lowMap") || System.getProperty("s2.dump", "").contains("lowmap")) {
            out.append("  below 16, no moss:\n");
            lowKinds.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(20)
               .forEach(e -> out.append("    ").append(e.getValue()).append("  ").append(e.getKey()).append("\n"));
            for (int cz = 0; cz * 3 < Math.max(old.d, now.d); cz++) {
               StringBuilder row = new StringBuilder("    ");
               for (int cx = 0; cx * 3 < Math.max(old.w, now.w); cx++) {
                  int c = low.getOrDefault(cx * 1000 + cz, 0);
                  boolean was0 = old.blocks[Math.min(old.w - 1, cx * 3) * old.d + Math.min(old.d - 1, cz * 3)] != null;
                  row.append(c == 0 ? (was0 ? '.' : ' ') : c < 4 ? '1' : c < 12 ? '2' : c < 30 ? '3' : '#');
               }

               out.append(row).append("\n");
            }
         }

         System.out.print(out);
      }
   }

   private static CastleTemplate read(File f) throws Exception {
      try (InputStream in = new FileInputStream(f)) {
         return CastleTemplate.read(in);
      }
   }

   /** Every block of a template turned `turn` quarter turns, by its turned place, its kind's text without its facing. */
   private static Map<Long, String> turnedBlocks(CastleTemplate t, int turn) {
      Map<Long, String> got = new HashMap<>();
      for (int x = 0; x < t.w; x++) {
         for (int z = 0; z < t.d; z++) {
            int[] col = t.blocks[x * t.d + z];
            if (col == null) {
               continue;
            }

            int[] at = t.turned(x, z, turn);
            for (int j = 0; j + 1 < col.length; j += 2) {
               CastleTemplate.Kind k = t.kinds.get(col[j + 1]);
               got.put(((long)col[j] << 40) | ((long)(at[0] + 1000) << 20) | (at[1] + 1000), k.material() + "/" + k.shape());
            }
         }
      }

      return got;
   }

   /** Every block of a template, by place (y, x, z packed), as its kind's text (`bare`: without its facing). */
   private static Map<Long, String> blocks(CastleTemplate t, boolean bare) {
      Map<Long, String> got = new HashMap<>();
      for (int x = 0; x < t.w; x++) {
         for (int z = 0; z < t.d; z++) {
            int[] col = t.blocks[x * t.d + z];
            if (col == null) {
               continue;
            }

            for (int j = 0; j + 1 < col.length; j += 2) {
               CastleTemplate.Kind k = t.kinds.get(col[j + 1]);
               got.put(((long)col[j] << 40) | ((long)(x + 1000) << 20) | (z + 1000), k.material() + "/" + k.shape() + (bare ? "" : "/" + k.facing()));
            }
         }
      }

      return got;
   }
}
