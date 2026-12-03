/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The plan castles' ground floor seen from above (the 32nd list's 1d.5/1d.6, the garden on the bailey's grass): every
 * block's ground, what lies on it and whether it is open over it. A probe (`gradlew :core:castleBench --tests
 * "*WardMapProbe" -Ps2.dump=wardmap`), not a test.
 */
class WardMapProbe {
   @Test
   @Tag("bench")
   void map() {
      if (!"wardmap".equals(System.getProperty("s2.dump"))) {
         return;
      }

      for (String key : new String[]{"city", "capital"}) {
         PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).climate(Style.Climate.TEMPERATE).build();
         PlanBuilder.Floor g = b.grids.get("G");
         StringBuilder out = new StringBuilder("WardMapProbe " + key + " (x " + b.x0 + ".., z " + b.z0 + "..)\n");
         int[] count = new int[8];
         for (int z = b.z0; z < b.z0 + b.d; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = b.x0; x < b.x0 + b.w; x++) {
               int i = b.index(x, z);
               Material m = b.at(x, b.base, z);
               boolean open = b.open(x, b.base + 1, z) && b.open(x, b.base + 2, z);
               char c;
               if (g.room[i] != 0) {
                  String id = g.rooms.get(g.room[i] - 1).id();
                  c = id.equals("kgarden") ? 'k' : open && m == Material.GRASS ? 'y' : '#';
               } else if (g.ground[i] == PlanBuilder.SOLID) {
                  c = '#';
               } else if (!open) {
                  c = 'x';
               } else if (m == Material.GRASS) {
                  c = g.ground[i] == PlanBuilder.COURT ? 'c' : g.ground[i] == PlanBuilder.WARD ? 'w' : g.ground[i] == PlanBuilder.OUT ? 'o' : 'a';
               } else if (m == null || m == Material.AIR) {
                  c = ' ';
               } else {
                  c = m == Material.FARMLAND ? 'f' : m == Material.GRAVEL ? ':' : m == Material.DIRT_PATH ? '=' : '-';
               }
               count["kywoc-=".indexOf(c) + 1]++;
               row.append(c);
            }
            out.append(String.format("%4d ", z)).append(row).append('\n');
         }
         System.out.println(out);
         System.out.println("WardMapProbe " + key + " counts k " + count[1] + " y " + count[2] + " w " + count[3] + " o " + count[4] + " c " + count[5]);
      }
   }
}
