/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A plan castle's blocks over a small box, level by level, and the rooms of each floor's grid there: for finding what
 * built a block the user shows (the 32nd list's 1d.3). A probe (`gradlew :core:castleBench --tests "*PlanSpotProbe"
 * -Ps2.dump=spot -Ps2.bench=capital,x0,x1,z0,z1,y0,y1`, builder coordinates, y over the yard), not a test.
 */
class PlanSpotProbe {
   @Test
   @Tag("bench")
   void spot() {
      if (!"spot".equals(System.getProperty("s2.dump"))) {
         return;
      }

      String[] a = System.getProperty("s2.bench", "capital,-50,-40,15,25,30,36").split(",");
      int x0 = Integer.parseInt(a[1]);
      int x1 = Integer.parseInt(a[2]);
      int z0 = Integer.parseInt(a[3]);
      int z1 = Integer.parseInt(a[4]);
      int y0 = Integer.parseInt(a[5]);
      int y1 = Integer.parseInt(a[6]);
      PlanBuilder b = new PlanBuilder(CastlePlan.load(a[0]), 0).climate(Style.Climate.TEMPERATE).build();
      StringBuilder out = new StringBuilder("PlanSpotProbe " + a[0] + "\n");
      Map<String, Character> code = new LinkedHashMap<>();
      for (int y = y0; y <= y1; y++) {
         out.append("== y ").append(y).append('\n');
         for (int z = z0; z <= z1; z++) {
            StringBuilder row = new StringBuilder(String.format("%4d ", z));
            for (int x = x0; x <= x1; x++) {
               Material m = b.at(x, y, z);
               if (m == null || m == Material.AIR) {
                  row.append(m == null ? '.' : ' ');
               } else {
                  String k = m.name();
                  row.append(code.computeIfAbsent(k, n -> (char)(code.size() < 26 ? 'A' + code.size() : 'a' + code.size() - 26)));
               }
            }
            out.append(row).append('\n');
         }
      }
      out.append("legend ").append(code).append('\n');
      for (Map.Entry<String, PlanBuilder.Floor> e : b.grids.entrySet()) {
         PlanBuilder.Floor f = e.getValue();
         out.append("== floor ").append(e.getKey()).append('\n');
         Map<String, Character> rc = new LinkedHashMap<>();
         for (int z = z0; z <= z1; z++) {
            StringBuilder row = new StringBuilder(String.format("%4d ", z));
            for (int x = x0; x <= x1; x++) {
               int i = b.index(x, z);
               if (i < 0 || f.room[i] == 0) {
                  row.append(i >= 0 && f.ground[i] != 0 ? (char)('0' + f.ground[i]) : '.');
                  continue;
               }
               CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
               String k = r.id() + " y0 " + r.y0() + " h " + r.h() + " " + r.status();
               char c = rc.computeIfAbsent(k, n -> (char)(rc.size() < 26 ? 'A' + rc.size() : 'a' + rc.size() - 26));
               row.append(f.wall[i] ? Character.toLowerCase(c) : c);
            }
            out.append(row).append('\n');
         }
         out.append("rooms ").append(rc).append('\n');
      }
      System.out.println(out);
   }

   /**
    * Every room whose wall stands a block off an open walk (the walk's floor solid, open two over it, in no room): its
    * id, floor, kind and how many of its wall blocks do, per plan castle (`-Ps2.dump=walkwalls`).
    */
   @Test
   @Tag("bench")
   void walkWalls() {
      if (!"walkwalls".equals(System.getProperty("s2.dump"))) {
         return;
      }

      for (String key : new String[]{"city", "capital"}) {
         PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).climate(Style.Climate.TEMPERATE).build();
         StringBuilder out = new StringBuilder("PlanSpotProbe walkwalls " + key + "\n");
         for (Map.Entry<String, PlanBuilder.Floor> e : b.grids.entrySet()) {
            PlanBuilder.Floor f = e.getValue();
            Map<String, int[]> by = new LinkedHashMap<>();
            for (int i = 0; i < f.room.length; i++) {
               if (f.room[i] == 0 || !f.wall[i]) {
                  continue;
               }
               CastlePlan.Room r = f.rooms.get(f.room[i] - 1);
               int x = b.x0 + i % b.w;
               int z = b.z0 + i / b.w;
               int y = b.base + r.y0();
               for (int[] sd : PlanBuilder.SIDES) {
                  int j = b.index(x + sd[0], z + sd[1]);
                  if (j < 0 || f.room[j] != 0) {
                     continue;
                  }
                  Material floor = b.at(x + sd[0], y, z + sd[1]);
                  if (floor != null && floor != Material.AIR && b.open(x + sd[0], y + 1, z + sd[1]) && b.open(x + sd[0], y + 2, z + sd[1])) {
                     int[] n = by.computeIfAbsent(r.id() + " (" + r.status() + ", y0 " + r.y0() + ")", k -> new int[2]);
                     n[0]++;
                     if (b.at(x, y + 1, z) == Material.DOOR_LOWER) {
                        n[1]++;
                     }
                     break;
                  }
               }
            }
            by.forEach((k, n) -> out.append("  ").append(e.getKey()).append(' ').append(k).append(": ").append(n[0]).append(" wall blocks on a walk, ").append(n[1]).append(" doors\n"));
         }
         System.out.println(out);
      }
   }
}
