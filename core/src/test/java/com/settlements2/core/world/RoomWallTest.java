/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The castles' rooms walled off from each other (the 30th list's 1b.11, "theres missing walls inbetween some rooms", and the
 * screenshot "missing walls for some rooms inside castles" of 2026-10-31): on three market-town and town castles every block
 * of a room's wall stands but its door, its frame, an archway and the gaps it leaves on purpose (`CastleRooms.leftOpen`: the
 * block in from a way, a doorless cut's clear zones, the ground floor's stair place, the entrance hall); every door laid out
 * is drawn (the clear zones round doors had wiped them, five blocks of wall with them, and the old stair places had no walls
 * over the ground floor); every room a body fits in is reached on foot; and the gaps left on purpose stay few. And every
 * name board in a wing names the room it hangs in (1b.13).
 */
class RoomWallTest {
   /**
    * The most of the three castles' room wall blocks a body may pass through, left open on purpose, as a share of them (56
    * when written; 75 blocks until 2026-11-11, when the castles of the towns re-sized since 1g.18 and 1g.2 came out a few
    * blocks bigger, 742 wall blocks, and left 78 open, 10.5 in a hundred, 1 to 3 more in each of several wings and floors;
    * 65 of 728 at 1g.1, 8.9).
    */
   static final double MOST_LEFT_OPEN = 0.11;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void roomsAreWalledAndReached() {
      StringBuilder faults = new StringBuilder();
      Map<String, Integer> n = new TreeMap<>();
      Object[][] castles = {{Tier.TOWN, "polygon", null, Style.Climate.TEMPERATE}, {Tier.MARKET_TOWN, "square", null, Style.Climate.TEMPERATE},
         {Tier.MARKET_TOWN, "polygon", 60, Style.Climate.COLD}};
      for (Object[] o : castles) {
         BuildPlan build = CastleTemplateTest.planned((Tier)o[0], (String)o[1], 1, (Style.Climate)o[3], true, (Integer)o[2]);
         CastleShell s = build.castles().get(0).shell;
         CastleRooms rooms = s.rooms;
         String at = ((Tier)o[0]).id + "-" + o[1] + (o[2] == null ? "" : "-small") + "-" + ((Style.Climate)o[3]).name().toLowerCase() + ":";
         double[] r = s.c.reach();
         Map<Long, Material> blocks = new HashMap<>();
         for (ChunkWork.Block b : s.blocks((int)Math.floor(r[0]) - 10, (int)Math.floor(r[1]) - 10, (int)Math.ceil(r[2]) + 10, (int)Math.ceil(r[3]) + 10)) {
            blocks.put(CastleShellTest.key(b.x(), b.y(), b.z()), b.material());
         }

         // (Every name board in a wing names the room it hangs in, on its side of the door, 1b.13: "the sign boards are placed
         // on the oppsosite side of the door for a room".)
         for (ChunkWork.Board b : s.boards((int)Math.floor(r[0]) - 10, (int)Math.floor(r[1]) - 10, (int)Math.ceil(r[2]) + 10, (int)Math.ceil(r[3]) + 10)) {
            int i = s.wing(b.x(), b.z());
            int k = Math.floorDiv(b.y() - s.c.floor - 1, CastleShell.STOREY);
            if (i < 0 || s.cell(b.x(), b.z()) != 2 || k < 0 || k >= s.roomStoreys(i, b.x(), b.z())) {
               continue;
            }

            n.merge("boards in rooms", 1, Integer::sum);
            int kind = rooms.kind(i, k, (int)rooms.place(i, b.x() + 0.5, b.z() + 0.5)[2]);
            if (!b.lines().equals(CastleRooms.boardLines(kind)) && !b.lines().equals(java.util.List.of("Entrance Hall"))) {
               faults.append(at).append(" a board ").append(b.lines()).append(" in the ").append(CastleRooms.NAMES[kind]).append(" at ").append(b.x())
                  .append(' ').append(b.y()).append(' ').append(b.z()).append(';');
            }
         }

         // (Every door in a slanting wall between wings, 1b.10, "for the rooms that have archways, if their wall is on an angle
         // then give them a door instead of a archway": drawn, shut in on both sides, open ground before and behind it.)
         for (int[] d : s.slantDoorSpots()) {
            n.merge("slant doors", 1, Integer::sum);
            int y = s.c.floor + d[2] * CastleShell.STOREY + 1;
            int w = s.slantDoor(d[0], d[1], d[2])[1];
            int[] ahead = WAYS[w];
            int[] side = WAYS[(w + 1) % 4];
            int deep = s.slantDoor(d[0] - ahead[0], d[1] - ahead[1], d[2]) != null && s.slantDoor(d[0] - ahead[0], d[1] - ahead[1], d[2])[0] == 1 ? 2 : 1;
            boolean ok = blocks.get(CastleShellTest.key(d[0], y, d[1])) == Material.DOOR_LOWER;
            for (int h = 0; h < 2; h++) {
               ok &= CastleShellTest.solid(blocks, s.c, d[0] + side[0], y + h, d[1] + side[1]) && CastleShellTest.solid(blocks, s.c, d[0] - side[0], y + h, d[1] - side[1]);
               for (int t = -1; t <= deep; t++) {
                  ok &= t == 0 || !CastleShellTest.solid(blocks, s.c, d[0] - ahead[0] * t, y + h, d[1] - ahead[1] * t);
               }
            }

            if (!ok) {
               faults.append(at).append(" a door in a slanting wall not whole at ").append(d[0]).append(' ').append(y).append(' ').append(d[1]).append(';');
            }
         }

         Set<Long> stood = new HashSet<>();
         CastleShellTest.walk(s, blocks, new HashMap<>(), stood);
         // (Each room's blocks a body stands in, and how many of them were stood on: by wing, floor and its first slot's start.)
         Map<String, int[]> reached = new TreeMap<>();
         for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
            for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
               int i = s.wing(x, z);
               if (i < 0 || s.cell(x, z) != 2 || s.c.towerAt(x + 0.5, z + 0.5) != null) {
                  continue;
               }

               for (int k = 0; k < s.roomStoreys(i, x, z); k++) {
                  int y = s.c.floor + k * CastleShell.STOREY + 1;
                  boolean passable = !CastleShellTest.solid(blocks, s.c, x, y, z) && !CastleShellTest.solid(blocks, s.c, x, y + 1, z);
                  double[] p = rooms.place(i, x + 0.5, z + 0.5);
                  if (passable && rooms.lineAt(i, k, x, z) == 0) {
                     int[] rc = reached.computeIfAbsent(CastleRooms.NAMES[rooms.kind(i, k, (int)p[2])] + " (wing " + i + ", floor " + k + ", from "
                        + Math.round(rooms.span(i, k, p)[0]) + ")", q -> new int[2]);
                     rc[0]++;
                     rc[1] += stood.contains(CastleShellTest.key(x, y, z)) ? 1 : 0;
                  }

                  int line = rooms.lineAt(i, k, x, z);
                  if (rooms.whole(i, k) || line == 0) {
                     continue;
                  }

                  int[] op = rooms.openingAt(x, z, k);
                  boolean left = rooms.leftOpen(i, k, x, z);
                  if (op != null && op[0] == 0 && !left) {
                     n.merge("doors", 1, Integer::sum);
                     if (blocks.get(CastleShellTest.key(x, y, z)) != Material.DOOR_LOWER) {
                        faults.append(at).append(" a door not drawn at ").append(x).append(' ').append(y).append(' ').append(z).append(" (")
                           .append(blocks.get(CastleShellTest.key(x, y, z))).append(");");
                     }
                  }

                  if (left) {
                     n.merge("left open", passable ? 1 : 0, Integer::sum);
                     continue;
                  }

                  // (A door, its frame, an archway; a doorway's row with no door fitting it stays open, three high.)
                  if (op != null && op[0] <= 3 || line == 2 && op == null) {
                     continue;
                  }

                  n.merge("wall blocks", 1, Integer::sum);
                  if (passable) {
                     faults.append(at).append(" a room's wall missing at ").append(x).append(' ').append(y).append(' ').append(z).append(';');
                  }
               }
            }
         }

         // (A room of one block a body fits in is a sliver by a tower or a wall, nothing to reach.)
         for (Map.Entry<String, int[]> e : reached.entrySet()) {
            n.merge("rooms", 1, Integer::sum);
            if (e.getValue()[0] >= 2 && e.getValue()[1] == 0) {
               faults.append(at).append(' ').append(e.getKey()).append(" not reached (").append(e.getValue()[0]).append(" blocks to stand in);");
            }
         }
      }

      System.out.println("RoomWallTest: " + n);
      assertTrue(faults.length() == 0, faults.toString());
      assertTrue(n.getOrDefault("doors", 0) >= 60 && n.getOrDefault("wall blocks", 0) >= 500, "too few doors or walls: " + n);
      assertTrue(n.getOrDefault("slant doors", 0) >= 3, "too few doors in slanting walls between wings: " + n);
      assertTrue(n.getOrDefault("left open", 0) <= n.getOrDefault("wall blocks", 0) * MOST_LEFT_OPEN, "too many blocks of the rooms' walls left open: " + n);
   }
}
