/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import java.io.File;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The market-town and town castles' private rooms walled off (the user's 30th list, 1b.11, "theres missing walls inbetween
 * some rooms", and the screenshot "missing walls for some rooms inside castles" of 2026-10-31: a royal bedchamber open to
 * the corridor beside it): from each private room (`CastleRooms.wayIn` 1 or more), the air a body fits in on its floor
 * (two high) walked without passing a door; every other room reached that way is listed, with where it was entered.
 * `./gradlew :core:castleProbe --tests "*RoomWallProbe" -Ps2.dump=rooms` -> `build/claude/room-walls.txt`.
 */
@Tag("probe")
class RoomWallProbe {
   @Test
   void rooms() throws Exception {
      if (!System.getProperty("s2.dump", "").startsWith("rooms") && !System.getProperty("s2.dump", "").startsWith("arches")) {
         return;
      }

      java.nio.file.Files.deleteIfExists(new File("build/claude/arches-map.txt").toPath());

      StringBuilder out = new StringBuilder();
      int open = 0;
      Map<String, Integer> tally = new TreeMap<>();
      java.util.List<String> unreached = new java.util.ArrayList<>();
      StringBuilder gapOut = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         for (String shape : new String[]{"square", "oblong", "polygon"}) {
            for (Integer widest : new Integer[]{null, 60}) {
               for (Style.Climate climate : Style.Climate.values()) {
                  String name = tier.id + "-" + shape + (widest == null ? "" : "-small") + "-" + climate.name().toLowerCase();
                  BuildPlan build = CastleTemplateTest.planned(tier, shape, 1, climate, true, widest);
                  CastleShell s = build.castles().get(0).shell;
                  CastleRooms rooms = s.rooms;
                  double[] r = s.c.reach();
                  Map<Long, ChunkWork.Block> got = new HashMap<>();
                  for (ChunkWork.Block k : s.blocks((int)Math.floor(r[0]), (int)Math.floor(r[1]), (int)Math.ceil(r[2]), (int)Math.ceil(r[3]))) {
                     got.put(CastleShellTest.key(k.x(), k.y(), k.z()), k);
                  }

                  // (Each room's blocks by floor: "wing/floor/first slot" its name.)
                  Map<Integer, Map<Long, String>> roomAt = new HashMap<>();
                  Map<String, Integer> kinds = new HashMap<>();
                  for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
                     for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
                        int i = s.wing(x, z);
                        if (i < 0 || s.cell(x, z) != 2 || s.c.towerAt(x + 0.5, z + 0.5) != null) {
                           continue;
                        }

                        double[] span = null;
                        for (int k = 0; k < s.roomStoreys(i, x, z); k++) {
                           double[] p = rooms.place(i, x + 0.5, z + 0.5);
                           int kind = rooms.kind(i, k, (int)p[2]);
                           span = rooms.span(i, k, p);
                           String id = CastleRooms.NAMES[kind] + " (wing " + i + ", floor " + k + ", from " + Math.round(span[0]) + ")";
                           roomAt.computeIfAbsent(k, q -> new HashMap<>()).put(key(x, z), id);
                           kinds.put(id, kind);
                        }
                     }
                  }

                  // (`rooms-map,<name>,<floor>`: that castle's floor drawn: a room by its letter where a body fits, # a block, D a
                  // door, . air off the rooms, the legend after.)
                  String[] dm = System.getProperty("s2.dump", "").split(",");
                  if (dm.length == 3 && dm[1].equals(name)) {
                     int fk = Integer.parseInt(dm[2]);
                     int y = s.c.floor + fk * CastleShell.STOREY + 1;
                     Map<String, Character> letters = new java.util.LinkedHashMap<>();
                     StringBuilder map = new StringBuilder(name + " floor " + fk + " (y " + y + ") from x " + (int)Math.floor(r[0]) + " z " + (int)Math.floor(r[1]) + "\n");
                     for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
                        for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
                           ChunkWork.Block b = got.get(CastleShellTest.key(x, y, z));
                           String id = roomAt.getOrDefault(fk, Map.of()).get(key(x, z));
                           char ch;
                           if (b != null && (b.material() == Material.DOOR_LOWER || b.material() == Material.DOOR_UPPER)) {
                              ch = 'D';
                           } else if (clear(got, key(x, z), y)) {
                              ch = id == null ? (got.get(CastleShellTest.key(x, y - 1, z)) == null ? ' ' : '.') : letters.computeIfAbsent(id, v -> (char)('a' + letters.size() % 26));
                           } else {
                              ch = '#';
                           }

                           map.append(ch);
                        }

                        map.append("\n");
                     }

                     letters.forEach((id, ch) -> map.append(ch).append(' ').append(id).append("\n"));
                     java.nio.file.Files.writeString(new File("build/claude/room-map.txt").toPath(), map.toString());
                  }

                  // (`arches-map,<name>,<floor>`: that floor's room walls by what the rooms' code makes of them: P an arcade's pillar,
                  // h its haunch, a its arch, D a door, F its frame, A an archway, # a wall, the wing's number in its rooms; each
                  // wing's slant after: 1b.10, archways in angled walls.)
                  if (dm.length == 3 && dm[0].equals("arches-map") && (dm[1].equals(name) || dm[1].equals("ALL"))) {
                     int fk = Integer.parseInt(dm[2]);
                     java.lang.reflect.Field of = CastleRooms.class.getDeclaredField("openings");
                     of.setAccessible(true);
                     @SuppressWarnings("unchecked")
                     Map<Long, int[]> ops = (Map<Long, int[]>)of.get(rooms);
                     java.lang.reflect.Field bf = CastleRooms.class.getDeclaredField("band");
                     bf.setAccessible(true);
                     double[] band = (double[])bf.get(rooms);
                     StringBuilder map = new StringBuilder(name + " floor " + fk + " from x " + (int)Math.floor(r[0]) + " z " + (int)Math.floor(r[1]) + "\n");
                     for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
                        for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
                           int i = s.wing(x, z);
                           char ch = ' ';
                           if (i >= 0 && s.cell(x, z) == 2 && s.c.towerAt(x + 0.5, z + 0.5) == null && fk < s.roomStoreys(i, x, z)) {
                              double[] p = rooms.place(i, x + 0.5, z + 0.5);
                              int arch = rooms.solidArch(i, fk, p);
                              int[] op = ops.get(((long)(x & 0xFFFFFFF) << 36) | ((long)(z & 0xFFFFFFF) << 8) | (fk & 0xFF));
                              int line = rooms.lineAt(i, fk, x, z);
                              ch = arch == 1 ? 'P' : arch >= 3 ? 'h' : arch == 2 ? 'a' : op != null && line > 0 ? "DFAA#".charAt(op[0]) : line == 1 ? '#'
                                 : (char)('0' + i % 10);
                           } else if (i >= 0 || s.cell(x, z) > 0) {
                              ch = '.';
                              for (java.util.List<int[]> os : s.openings) {
                                 for (int[] o : os) {
                                    ch = o[0] == x && o[1] == z ? (s.c.towerAt(x + 0.5, z + 0.5) != null ? 'o' : 'O') : ch;
                                 }
                              }
                           }

                           map.append(ch);
                        }

                        map.append("\n");
                     }

                     for (int i = 0; i < band.length; i++) {
                        map.append("wing ").append(i).append(" slant ").append(String.format("%.3f", band[i])).append("\n");
                     }

                     java.nio.file.Files.writeString(new File("build/claude/arches-map.txt").toPath(), map.toString(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                  }

                  // (`rooms-at,<name>,<floor>,x0,z0,x1,z1`: each block of that strip: its place in its wing and what the rooms' code
                  // makes of it there, and the blocks up from its floor.)
                  String[] da = System.getProperty("s2.dump", "").split(",");
                  if (da.length == 7 && da[0].equals("rooms-at") && da[1].equals(name)) {
                     java.util.List<ChunkWork.Block> every = s.blocks((int)Math.floor(r[0]), (int)Math.floor(r[1]), (int)Math.ceil(r[2]), (int)Math.ceil(r[3]));
                     int fk = Integer.parseInt(da[2]);
                     int y = s.c.floor + fk * CastleShell.STOREY;
                     StringBuilder dbg = new StringBuilder();
                     for (int x = Integer.parseInt(da[3]); x <= Integer.parseInt(da[5]); x++) {
                        for (int z = Integer.parseInt(da[4]); z <= Integer.parseInt(da[6]); z++) {
                           int i = s.wing(x, z);
                           dbg.append(x).append(' ').append(z).append(": wing ").append(i).append(" cell ").append(s.cell(x, z));
                           if (i >= 0) {
                              double[] p = rooms.place(i, x + 0.5, z + 0.5);
                              dbg.append(" place ").append(java.util.Arrays.toString(java.util.Arrays.stream(p).map(v -> Math.round(v * 100) / 100.0).toArray()));
                              for (String mname : new String[]{"line", "solidArch", "boxPart", "arcade"}) {
                                 try {
                                    java.lang.reflect.Method m = CastleRooms.class.getDeclaredMethod(mname, int.class, int.class, double[].class);
                                    m.setAccessible(true);
                                    dbg.append(' ').append(mname).append(' ').append(m.invoke(rooms, i, fk, p));
                                 } catch (ReflectiveOperationException e) {
                                    dbg.append(' ').append(mname).append(" ?");
                                 }
                              }

                              dbg.append(" kind ").append(CastleRooms.NAMES[rooms.kind(i, fk, (int)p[2])]).append(" whole ").append(rooms.whole(i, fk))
                                 .append(" storeys ").append(s.roomStoreys(i, x, z)).append(" onStair ").append(s.onStair(i, x, z))
                                 .append(" passage ").append(CastleShell.in(s.passage, x, z));
                              for (String fname : new String[]{"clear", "clearLow", "clearAt", "openings"}) {
                                 try {
                                    java.lang.reflect.Field f = CastleRooms.class.getDeclaredField(fname);
                                    f.setAccessible(true);
                                    Object set = f.get(rooms);
                                    long k2 = (long)x << 32 | (z & 0xffffffffL);
                                    long k3 = ((long)x << 40) ^ ((long)z << 8) ^ fk;
                                    java.lang.reflect.Method km2 = CastleRooms.class.getDeclaredMethod("key", int.class, int.class);
                                    km2.setAccessible(true);
                                    java.lang.reflect.Method km3 = CastleRooms.class.getDeclaredMethod("key", int.class, int.class, int.class);
                                    km3.setAccessible(true);
                                    Object a2 = km2.invoke(null, x, z);
                                    Object a3 = km3.invoke(null, x, z, fk);
                                    if (set instanceof Set<?> st) {
                                       dbg.append(' ').append(fname).append(st.contains(a2) ? "+" : "").append(st.contains(a3) ? "#" : "");
                                    } else if (set instanceof Map<?, ?> mp) {
                                       Object o = mp.get(a3);
                                       dbg.append(' ').append(fname).append(o instanceof int[] ia ? java.util.Arrays.toString(ia) : "-");
                                    }
                                 } catch (ReflectiveOperationException e) {
                                    dbg.append(' ').append(fname).append(" ?").append(e);
                                 }
                              }
                           }

                           dbg.append(" | blocks");
                           for (int h = 0; h <= 4; h++) {
                              ChunkWork.Block b = got.get(CastleShellTest.key(x, y + h, z));
                              dbg.append(' ').append(b == null ? "-" : b.material() + (b.shape() == Material.Shape.FULL ? "" : "/" + b.shape()));
                           }

                           dbg.append(" | in order at h1:");
                           for (ChunkWork.Block b : every) {
                              if (b.x() == x && b.z() == z && b.y() == y + 1) {
                                 dbg.append(' ').append(b.material());
                              }
                           }

                           dbg.append('\n');
                        }
                     }

                     java.nio.file.Files.writeString(new File("build/claude/room-at.txt").toPath(), dbg.toString());
                  }

                  // (Each private room's openings: its blocks a body stands in beside one of another room's, or of the air off the
                  // rooms, with no door between; side by side ones one opening, by its width and what is through it.)
                  Set<String> pairs = new java.util.TreeSet<>();
                  for (Map.Entry<Integer, Map<Long, String>> fl : roomAt.entrySet()) {
                     int y = s.c.floor + fl.getKey() * CastleShell.STOREY + 1;
                     Map<Long, String> at = fl.getValue();
                     Map<String, Set<Long>> cells = new TreeMap<>();
                     at.forEach((q, id) -> cells.computeIfAbsent(id, v -> new HashSet<>()).add(q));
                     for (Map.Entry<String, Set<Long>> room : cells.entrySet()) {
                        if (CastleRooms.wayIn(kinds.get(room.getKey())) < 1) {
                           continue;
                        }

                        // (The blocks just outside the room a body passes into from one of its own.)
                        Map<Long, String> through = new HashMap<>();
                        for (long q : room.getValue()) {
                           if (!clear(got, q, y)) {
                              continue;
                           }

                           int x = (int)(q >> 32);
                           int z = (int)q;
                           for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                              long n = key(x + d[0], z + d[1]);
                              if (room.getValue().contains(n) || !clear(got, n, y)) {
                                 continue;
                              }

                              boolean floored = got.get(CastleShellTest.key(x + d[0], y - 1, z + d[1])) != null;
                              String other = at.get(n);
                              through.put(n, other != null ? other : floored ? "the floor off the rooms" : "the air (no floor)");
                           }
                        }

                        Set<Long> done = new HashSet<>();
                        for (Map.Entry<Long, String> e : through.entrySet()) {
                           if (!done.add(e.getKey())) {
                              continue;
                           }

                           int width = 1;
                           ArrayDeque<Long> todo = new ArrayDeque<>(java.util.List.of(e.getKey()));
                           while (!todo.isEmpty()) {
                              long q = todo.poll();
                              int x = (int)(q >> 32);
                              int z = (int)q;
                              for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                                 long n = key(x + d[0], z + d[1]);
                                 if (through.containsKey(n) && done.add(n)) {
                                    width++;
                                    todo.add(n);
                                 }
                              }
                           }

                           pairs.add(String.format("%s: %d wide to %s at %d %d %d", room.getKey(), width, e.getValue(), (int)(e.getKey() >> 32), y,
                              (int)(long)e.getKey()));
                        }
                     }
                  }

                  // (Every room a body fits in reached on foot from the grand stair's foot, through doors, up stairs and ladders:
                  // the walls of 1b.11 shut none off.)
                  Map<Long, Material> mats = new HashMap<>();
                  for (ChunkWork.Block k : s.blocks((int)Math.floor(r[0]) - 10, (int)Math.floor(r[1]) - 10, (int)Math.ceil(r[2]) + 10, (int)Math.ceil(r[3]) + 10)) {
                     mats.put(CastleShellTest.key(k.x(), k.y(), k.z()), k.material());
                  }

                  Set<Long> stood = new HashSet<>();
                  CastleShellTest.walk(s, mats, new HashMap<>(), stood);
                  Map<String, int[]> reached = new TreeMap<>();
                  for (Map.Entry<Integer, Map<Long, String>> fl : roomAt.entrySet()) {
                     int y = s.c.floor + fl.getKey() * CastleShell.STOREY + 1;
                     for (Map.Entry<Long, String> e : fl.getValue().entrySet()) {
                        if (!clear(got, e.getKey(), y)) {
                           continue;
                        }

                        int[] rc = reached.computeIfAbsent(e.getValue(), v -> new int[2]);
                        rc[0]++;
                        rc[1] += stood.contains(CastleShellTest.key((int)(e.getKey() >> 32), y, (int)(long)e.getKey())) ? 1 : 0;
                     }
                  }

                  for (Map.Entry<String, int[]> e : reached.entrySet()) {
                     if (e.getValue()[1] == 0) {
                        unreached.add(name + ": " + e.getKey() + " (" + e.getValue()[0] + " blocks to stand in) not reached");
                     }
                  }

                  // (Every open block on a cross wall's line, by what leaves it open, and whether a private room is on either side.)
                  gaps(s, rooms, got, name, tally, gapOut);
                  open += pairs.size();
                  out.append(name).append(": ").append(pairs.size()).append(" openings out of private rooms\n");
                  for (String p : pairs) {
                     out.append("   ").append(p).append('\n');
                  }
               }
            }
         }
      }

      out.append("open: ").append(open).append('\n');
      tally.forEach((t, nn) -> gapOut.insert(0, t + ": " + nn + "\n"));
      java.nio.file.Files.writeString(new File("build/claude/room-reach.txt").toPath(), String.join("\n", unreached) + "\nunreached: " + unreached.size() + "\n");
      java.nio.file.Files.writeString(new File("build/claude/room-gaps.txt").toPath(), gapOut.toString());
      File file = new File("build/claude/room-walls.txt");
      file.getParentFile().mkdirs();
      java.nio.file.Files.writeString(file.toPath(), out.toString());
      System.out.print(out);
   }

   /** The open blocks on castle s's cross walls' lines, by cause (`clear` all floors, `clearLow`, `clearAt`, a doorway left open). */
   private static void gaps(CastleShell s, CastleRooms rooms, Map<Long, ChunkWork.Block> got, String name, Map<String, Integer> tally,
      StringBuilder gapOut) throws Exception {
      java.lang.reflect.Method line = CastleRooms.class.getDeclaredMethod("line", int.class, int.class, double[].class);
      line.setAccessible(true);
      java.lang.reflect.Method k2 = CastleRooms.class.getDeclaredMethod("key", int.class, int.class);
      k2.setAccessible(true);
      java.lang.reflect.Method k3 = CastleRooms.class.getDeclaredMethod("key", int.class, int.class, int.class);
      k3.setAccessible(true);
      Map<String, Set<?>> sets = new TreeMap<>();
      for (String f : new String[]{"clear", "clearLow", "clearAt", "wallGaps"}) {
         try {
            java.lang.reflect.Field fd = CastleRooms.class.getDeclaredField(f);
            fd.setAccessible(true);
            sets.put(f, (Set<?>)fd.get(rooms));
         } catch (NoSuchFieldException e) {
            sets.put(f, Set.of());
         }
      }

      java.lang.reflect.Field of = CastleRooms.class.getDeclaredField("openings");
      of.setAccessible(true);
      Map<?, ?> openings = (Map<?, ?>)of.get(rooms);
      double[] r = s.c.reach();
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            int i = s.wing(x, z);
            if (i < 0 || s.cell(x, z) != 2 || s.c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            double[] p = rooms.place(i, x + 0.5, z + 0.5);
            for (int k = 0; k < s.roomStoreys(i, x, z); k++) {
               int ln = (int)line.invoke(rooms, i, k, p);
               int y = s.c.floor + k * CastleShell.STOREY + 1;
               if (rooms.whole(i, k) || ln == 0 || !clear(got, key(x, z), y)) {
                  continue;
               }

               Object o = openings.get(k3.invoke(null, x, z, k));
               if (o instanceof int[] ia && (ia[0] == 2 || ia[0] == 3)) {
                  continue;
               }

               String cause0 = s.hallPlace(x, z) != null ? "stair hall" : s.onStair(i, x, z) ? "stair" : sets.get("wallGaps").contains(k3.invoke(null, x, z, k)) ? "a way's gap"
                  : sets.get("clear").contains(k2.invoke(null, x, z)) ? "clear"
                  : k == 0 && sets.get("clearLow").contains(k2.invoke(null, x, z)) ? "clearLow"
                  : sets.get("clearAt").contains(k3.invoke(null, x, z, k)) ? "clearAt" : s.onStair(i, x, z) ? "stair" : "line " + ln;
               String cause = cause0 + (o instanceof int[] ib && ib[0] <= 1 ? " (a door's or frame's place)" : "");
               int slot = (int)p[2];
               int way = Math.max(CastleRooms.wayIn(rooms.kind(i, k, slot)), slot > 0 ? CastleRooms.wayIn(rooms.kind(i, k, slot - 1)) : 0);
               String t = cause + (way >= 1 ? " private" : " public") + " floor " + (k == 0 ? "0" : "1+");
               tally.merge(t, 1, Integer::sum);
               gapOut.append(name).append(' ').append(x).append(' ').append(y).append(' ').append(z).append(": ").append(t).append(" between ")
                  .append(slot > 0 ? CastleRooms.NAMES[rooms.kind(i, k, slot - 1)] : "-").append(" / ").append(CastleRooms.NAMES[rooms.kind(i, k, slot)])
                  .append('\n');
            }
         }
      }
   }

   /** Whether a body passes a block at foot height y: no block there nor over it but air, a carpet or a light; no door. */
   private static boolean clear(Map<Long, ChunkWork.Block> got, long q, int y) {
      int x = (int)(q >> 32);
      int z = (int)q;
      for (int h = 0; h < 2; h++) {
         ChunkWork.Block b = got.get(CastleShellTest.key(x, y + h, z));
         if (b == null || b.material() == Material.AIR || b.material() == Material.CARPET || b.material() == Material.LANTERN_HANGING
            || b.material() == Material.CHAIN) {
            continue;
         }

         return false;
      }

      return true;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }
}
