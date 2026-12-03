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
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Railings across a way (the 30th list's 1b.5, "fences blocking the way on arcade", the user's screenshots of 2026-10-30 on a
 * city castle's arcade top): in the saved castle templates, every railing block (parapet, timber or bridge rail) with ground
 * a body stands on at its own height on both sides along a row of the grid, the railing itself on something. Listed by
 * template with a slice round each group. `./gradlew :core:castleProbe --tests "*RailingProbe" -Ps2.dump=rails[,names]`
 * -> `build/claude/railings.txt`.
 */
@Tag("probe")
class RailingProbe {
   static final Set<Material> RAILS = Set.of(Material.PARAPET, Material.TIMBER_RAIL, Material.BRIDGE_RAIL);

   @Test
   void rails() throws Exception {
      String[] dm = System.getProperty("s2.dump", "").split(",");
      if (!dm[0].equals("rails") && !dm[0].equals("rails-map")) {
         return;
      }

      // (`rails-map,<name>,<y>`: that template's whole slice at y, R a railing, # solid, _ ground to stand on, . a drop.)
      if (dm[0].equals("rails-map")) {
         CastleTemplate t;
         // (A fourth part "built": the fresh export's template, not the saved one.)
         String from = dm.length > 3 && dm[3].equals("built") ? "build/claude/templates/" : "src/main/resources/data/settlements2/castles/";
         try (InputStream in = new FileInputStream(new File(from + dm[1] + ".s2castle"))) {
            t = CastleTemplate.read(in);
         }

         Map<Long, Material> m = new HashMap<>();
         for (int x = 0; x < t.w; x++) {
            for (int z = 0; z < t.d; z++) {
               int[] col = t.blocks[x * t.d + z];
               for (int j = 0; col != null && j + 1 < col.length; j += 2) {
                  m.put(key(x, col[j], z), t.kinds.get(col[j + 1]).material());
               }
            }
         }

         int y = Integer.parseInt(dm[2]);
         StringBuilder map = new StringBuilder(dm[1] + " at y " + y + ", " + t.w + " x " + t.d + "\n");
         for (int z = 0; z < t.d; z++) {
            for (int x = 0; x < t.w; x++) {
               Material b = m.get(key(x, y, z));
               map.append(b == Material.BALCONY_GATE ? 'G' : rail(b) ? 'R' : solid(m, x, y, z) ? '#' : stand(m, x, y, z) ? '_' : m.containsKey(key(x, y - 1, z)) || b != null ? '.' : ' ');
            }

            map.append('\n');
         }

         // (Every gate in it, at any height, with the blocks round it at its height: 1b.5's gates must not open over a drop.)
         for (Map.Entry<Long, Material> e : m.entrySet()) {
            if (e.getValue() != Material.BALCONY_GATE) {
               continue;
            }

            int gy = (int)(e.getKey() >> 40);
            int gx = (int)((e.getKey() >> 20) & 0xFFFFF) - 1000;
            int gz = (int)(e.getKey() & 0xFFFFF) - 1000;
            map.append("gate at ").append(gx).append(' ').append(gy).append(' ').append(gz).append(':');
            for (int z = gz - 1; z <= gz + 1; z++) {
               map.append(' ');
               for (int x = gx - 1; x <= gx + 1; x++) {
                  Material b = m.get(key(x, gy, z));
                  map.append(b == Material.BALCONY_GATE ? 'G' : rail(b) ? 'R' : solid(m, x, gy, z) ? '#' : stand(m, x, gy, z) ? '_' : '.');
               }
            }

            map.append('\n');
         }

         java.nio.file.Files.writeString(new File("build/claude/rails-map.txt").toPath(), map.toString());
         return;
      }

      File dir = new File("src/main/resources/data/settlements2/castles");
      StringBuilder out = new StringBuilder();
      for (File f : dir.listFiles()) {
         String name = f.getName().replace(".s2castle", "");
         if (dm.length > 1 && java.util.Arrays.stream(dm).skip(1).noneMatch(name::equals)) {
            continue;
         }

         CastleTemplate t;
         try (InputStream in = new FileInputStream(f)) {
            t = CastleTemplate.read(in);
         }

         Map<Long, Material> m = new HashMap<>();
         for (int x = 0; x < t.w; x++) {
            for (int z = 0; z < t.d; z++) {
               int[] col = t.blocks[x * t.d + z];
               if (col == null) {
                  continue;
               }

               for (int j = 0; j + 1 < col.length; j += 2) {
                  m.put(key(x, col[j], z), t.kinds.get(col[j + 1]).material());
               }
            }
         }

         List<int[]> found = new ArrayList<>();
         for (Map.Entry<Long, Material> e : m.entrySet()) {
            if (!rail(e.getValue())) {
               continue;
            }

            int y = (int)(e.getKey() >> 40);
            int x = (int)((e.getKey() >> 20) & 0xFFFFF) - 1000;
            int z = (int)(e.getKey() & 0xFFFFF) - 1000;
            if (!solid(m, x, y - 1, z) || rail(m.get(key(x, y - 1, z)))) {
               continue;
            }

            for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
               if (stand(m, x + d[0], y, z + d[1]) && stand(m, x - d[0], y, z - d[1])) {
                  found.add(new int[]{x, y, z, d[0]});
                  break;
               }
            }
         }

         out.append(name).append(": ").append(found.size()).append(" railing blocks with ground both sides\n");
         found.sort(java.util.Comparator.comparingInt((int[] q) -> q[1]).thenComparingInt(q -> q[0]).thenComparingInt(q -> q[2]));
         // (A slice round each group: groups by 6 blocks apart at one height.)
         List<int[]> shown = new ArrayList<>();
         for (int[] q : found) {
            boolean near = false;
            for (int[] s : shown) {
               near |= s[1] == q[1] && Math.abs(s[0] - q[0]) <= 6 && Math.abs(s[2] - q[2]) <= 6;
            }

            out.append("  ").append(q[0]).append(' ').append(q[1]).append(' ').append(q[2]).append(q[3] == 1 ? " (ground east and west)" : " (ground north and south)").append('\n');
            if (near || shown.size() >= 12) {
               continue;
            }

            shown.add(q);
            out.append("    slice at y ").append(q[1]).append(" (R railing, # solid, _ ground to stand on, . air over a drop, X the block):\n");
            for (int z = q[2] - 5; z <= q[2] + 5; z++) {
               out.append("    ");
               for (int x = q[0] - 8; x <= q[0] + 8; x++) {
                  Material b = m.get(key(x, q[1], z));
                  char ch = x == q[0] && z == q[2] ? 'X' : rail(b) ? 'R' : solid(m, x, q[1], z) ? '#' : stand(m, x, q[1], z) ? '_' : '.';
                  out.append(ch);
               }

               out.append('\n');
            }
         }
      }

      java.nio.file.Files.writeString(new File("build/claude/railings.txt").toPath(), out.toString());
   }

   private static boolean rail(Material b) {
      return b != null && RAILS.contains(b);
   }

   private static long key(int x, int y, int z) {
      return ((long)y << 40) | ((long)(x + 1000) << 20) | (z + 1000);
   }

   private static boolean solid(Map<Long, Material> m, int x, int y, int z) {
      Material b = m.get(key(x, y, z));
      return b != null && b != Material.AIR && !CastleShellTest.PASSABLE.contains(b);
   }

   /** A body stands there: two clear over something solid (not a railing's top). */
   private static boolean stand(Map<Long, Material> m, int x, int y, int z) {
      return !solid(m, x, y, z) && !solid(m, x, y + 1, z) && solid(m, x, y - 1, z) && !rail(m.get(key(x, y - 1, z)));
   }
}
