/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The castle templates' stone steps walked on (the user's 30th list, 1b.9, and the screenshot "broken spiral stairs inside
 * castle towers" of 2026-10-31: a two-wide flight up into the floor over it): every step of stone stair (`STAIR` in a
 * stair's shape, right way up) with a block over it, one or two up, by template and height over the yard, and the other
 * stone steps right over or under a step (a second flight laid on the first). `./gradlew :core:castleProbe --tests
 * "*StairRoomProbe" -Ps2.dump=stairs` -> `build/claude/stair-room.txt` (`stairs@dir`: an older save's templates put in
 * `build/claude/dir`).
 */
@Tag("probe")
class StairRoomProbe {
   @Test
   void steps() throws Exception {
      // (`stairs@dir`: the templates in build/claude/dir instead, an older save.)
      String dump = System.getProperty("s2.dump", "");
      if (!dump.startsWith("stairs")) {
         return;
      }

      String dir = dump.contains("@") ? "build/claude/" + dump.substring(dump.indexOf('@') + 1) : "src/main/resources/data/settlements2/castles";

      StringBuilder out = new StringBuilder();
      File[] files = new File(dir).listFiles((d, n) -> n.endsWith(".s2castle"));
      java.util.Arrays.sort(files);
      for (File f : files) {
         CastleTemplate t;
         try (InputStream in = new FileInputStream(f)) {
            t = CastleTemplate.read(in);
         }

         Map<Long, ChunkWork.Block> at = new HashMap<>();
         for (int cx = 0; cx <= (t.w(0) - 1) / 16; cx++) {
            for (int cz = 0; cz <= (t.d(0) - 1) / 16; cz++) {
               ChunkWork work = new ChunkWork(cx, cz);
               t.place(0, t.base, 0, 0, work);
               for (ChunkWork.Block b : work.blocks) {
                  at.put(key(b.x(), b.y(), b.z()), b);
               }
            }
         }

         int steps = 0;
         Map<String, Integer> faults = new TreeMap<>();
         List<String> where = new ArrayList<>();
         for (ChunkWork.Block b : at.values()) {
            if (b.material() != Material.STAIR || b.shape() != Material.Shape.STAIRS) {
               continue;
            }

            steps++;
            ChunkWork.Block up1 = at.get(key(b.x(), b.y() + 1, b.z()));
            ChunkWork.Block up2 = at.get(key(b.x(), b.y() + 2, b.z()));
            String fault = null;
            if (up1 != null && up1.material() == Material.STAIR && up1.shape() == Material.Shape.STAIRS) {
               fault = "a step right over a step";
            } else if (solid(up1)) {
               fault = "a block on the step (" + up1.material() + ")";
            } else if (solid(up2)) {
               fault = "a block a head over the step (" + up2.material() + ")";
            }

            if (fault != null) {
               faults.merge(fault.replaceAll(" \\(.*", ""), 1, Integer::sum);
               if (where.size() < 12) {
                  where.add(String.format("%s at %d %d %d (+%d)", fault, b.x(), b.y(), b.z(), b.y() - t.base));
               }
            }
         }

         out.append(String.format("%s: %d steps, %s%n", f.getName().replace(".s2castle", ""), steps, faults));
         for (String w : where) {
            out.append("   ").append(w).append('\n');
         }
      }

      File file = new File(dump.contains("@") ? "build/claude/stair-room-" + dump.substring(dump.indexOf('@') + 1) + ".txt" : "build/claude/stair-room.txt");
      file.getParentFile().mkdirs();
      java.nio.file.Files.writeString(file.toPath(), out.toString());
      System.out.print(out);
   }

   /** Whether a block stops a head: anything but air, a carpet, a slab's or stair's air, a light, a rail's post. */
   private static boolean solid(ChunkWork.Block b) {
      return b != null && b.material() != Material.AIR && b.material() != Material.CARPET && b.material() != Material.LANTERN_HANGING
         && b.material() != Material.CHAIN && b.material() != Material.LANTERN;
   }

   private static long key(int x, int y, int z) {
      return ((long)y << 40) ^ ((long)(x & 0xfffff) << 20) ^ (z & 0xfffff);
   }
}
