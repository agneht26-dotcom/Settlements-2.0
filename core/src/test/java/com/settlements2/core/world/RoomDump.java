/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A castle template's rooms cell by cell, for ChatGPT's room guides (CO-15; the user's pick of 2026-11-05, "Castles become
 * NBT like mansions": its interiors redone in the castles' NBT, `tools/claude/castle_guide.py` draws and lists them):
 * each room's name, floor, feet height over the yard and cells, in the template's own coordinates (its corner 0, 0, which
 * are the castle NBT's x and z), and the towers' cells. Written by the castle exports with `-Ps2.rooms=true` as
 * `build/claude/templates/<name>.rooms.json`.
 */
final class RoomDump {
   private RoomDump() {
   }

   /** One room: its id, name, floor's name, feet height over the yard, cells (x, z). */
   private record Room(String id, String name, String floor, int feet, List<int[]> cells) {
   }

   /** A market town's or town's castle (CastleExport): its wings' rooms by CastleRooms, corner x0, z0. */
   static String castle(String name, CastleShell s, int x0, int z0) {
      CastleRooms rooms = s.rooms;
      double[] r = s.c.reach();
      Map<String, Room> got = new LinkedHashMap<>();
      List<int[]> towers = new ArrayList<>();
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            PolygonCastle.Tower tower = s.c.towerAt(x + 0.5, z + 0.5);
            if (tower != null) {
               towers.add(new int[]{x - x0, z - z0, s.c.towers.indexOf(tower)});
               continue;
            }

            int i = s.wing(x, z);
            if (i < 0 || s.cell(x, z) != 2) {
               continue;
            }

            for (int k = 0; k < s.roomStoreys(i, x, z); k++) {
               double[] p = rooms.place(i, x + 0.5, z + 0.5);
               int kind = rooms.kind(i, k, (int)p[2]);
               double[] span = rooms.span(i, k, p);
               String id = "w" + i + "-f" + k + "-s" + Math.round(span[0]);
               int feet = s.c.floor + k * CastleShell.STOREY + 1 - s.c.base;
               String floor = k == 0 ? "ground floor" : "floor " + k;
               got.computeIfAbsent(id, q -> new Room(q, CastleRooms.NAMES[kind], floor, feet, new ArrayList<>())).cells().add(new int[]{x - x0, z - z0});
            }
         }
      }

      return json(name, got, towers);
   }

   /** A city's or capital's castle (PlanExport): its plan's rooms by PlanBuilder's grids, corner x0, z0, yard at base. */
   static String plan(String name, PlanBuilder b, int x0, int z0) {
      Map<String, Room> got = new LinkedHashMap<>();
      for (PlanBuilder.Floor f : b.grids.values()) {
         for (int i = 0; i < f.room.length; i++) {
            if (f.room[i] == 0 || f.wall[i]) {
               continue;
            }

            CastlePlan.Room rr = f.rooms.get(f.room[i] - 1);
            if (!rr.built()) {
               continue;
            }

            int x = b.x0 + i % b.w;
            int z = b.z0 + i / b.w;
            got.computeIfAbsent(rr.id() + "@" + f.key, q -> new Room(q, rr.label(), f.key, rr.y0() + 1, new ArrayList<>())).cells().add(new int[]{x - x0, z - z0});
         }
      }

      return json(name, got, List.of());
   }

   private static String json(String name, Map<String, Room> rooms, List<int[]> towers) {
      StringBuilder sb = new StringBuilder("{\"name\": \"").append(name).append("\", \"rooms\": [");
      boolean first = true;
      for (Room r : rooms.values()) {
         sb.append(first ? "\n" : ",\n").append("  {\"id\": \"").append(r.id()).append("\", \"name\": \"").append(r.name().replace("\"", "'"))
            .append("\", \"floor\": \"").append(r.floor()).append("\", \"feet\": ").append(r.feet()).append(", \"cells\": [");
         for (int j = 0; j < r.cells().size(); j++) {
            int[] c = r.cells().get(j);
            sb.append(j == 0 ? "" : ",").append('[').append(c[0]).append(',').append(c[1]).append(']');
         }

         sb.append("]}");
         first = false;
      }

      sb.append("\n], \"towers\": [");
      for (int j = 0; j < towers.size(); j++) {
         int[] t = towers.get(j);
         sb.append(j == 0 ? "" : ",").append('[').append(t[0]).append(',').append(t[1]).append(',').append(t[2]).append(']');
      }

      return sb.append("]}\n").toString();
   }
}
