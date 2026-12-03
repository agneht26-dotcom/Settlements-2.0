/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The export's mends (P11 step 6, `CastleTemplateCheckTest`): on a castle's chunk work, before it becomes a template, a
 * hanging lantern's chain that stops short of the ceiling over it (an open roof or a higher ceiling than the room's) is
 * run on up to it (four blocks at most); and a loose piece the template's edge cuts off (eight blocks or fewer hanging
 * on nothing: the end of a gate stair's wall past the ring) is left out. Made in the export, so a save keeps them. And
 * the user's 28th list: no candle on a chest, three on a barrel (0z.21); a door's sides walled where a slanting wall left
 * them open, a way round the shut door (0z.16); railings that met at their corners joined (0z.15).
 */
final class TemplateMend {
   private TemplateMend() {
   }

   /** Mends the works where the template keeps its columns (inside `line`, or within `ring` of it); what it did, "" when nothing. */
   static String mend(List<ChunkWork> works, List<double[]> line, int ring, int base) {
      Map<Long, Material> at = new HashMap<>();
      Map<Long, ChunkWork> owner = new HashMap<>();
      Map<Long, Integer> ground = new HashMap<>();
      Map<Long, Boolean> kept = new HashMap<>();
      Map<Long, ChunkWork.Block> blk = new HashMap<>();
      Map<Long, ChunkWork> chunks = new HashMap<>();
      for (ChunkWork w : works) {
         chunks.put(key(w.chunkX, 0, w.chunkZ), w);
         for (ChunkWork.Column c : w.columns) {
            if (mine(w, c.x(), c.z()) && keeps(kept, line, ring, c.x(), c.z())) {
               ground.put(key(c.x(), 0, c.z()), c.y());
            }
         }

         for (ChunkWork.Block b : w.blocks) {
            if (mine(w, b.x(), b.z()) && keeps(kept, line, ring, b.x(), b.z())) {
               long k = key(b.x(), b.y(), b.z());
               if (b.material() == Material.AIR) {
                  at.remove(k);
                  blk.remove(k);
               } else {
                  at.put(k, b.material());
                  blk.put(k, b);
               }

               owner.put(key(b.x(), 0, b.z()), w);
            }
         }
      }

      // Chains run on up to the ceiling.
      int chains = 0;
      for (Map.Entry<Long, Material> e : new HashMap<>(at).entrySet()) {
         if (e.getValue() != Material.CHAIN && e.getValue() != Material.LANTERN_HANGING) {
            continue;
         }

         long k = e.getKey();
         int x = x(k);
         int y = y(k);
         int z = z(k);
         if (at.containsKey(key(x, y + 1, z))) {
            continue;
         }

         int top = -1;
         for (int u = y + 2; u <= y + 4 && top < 0; u++) {
            top = at.containsKey(key(x, u, z)) ? u : -1;
         }

         if (top < 0) {
            continue;
         }

         ChunkWork w = owner.get(key(x, 0, z));
         for (int u = y + 1; u < top; u++) {
            w.blocks.add(new ChunkWork.Block(x, u, z, Material.CHAIN));
            at.put(key(x, u, z), Material.CHAIN);
            chains++;
         }
      }

      // Candles: none on a chest, three on a barrel (0z.21: "no candles on top of chests, but put more candles on top of
      // barrels like 3 on 1 barrel").
      int offChests = 0;
      int onBarrels = 0;
      for (Map.Entry<Long, ChunkWork.Block> e : new HashMap<>(blk).entrySet()) {
         ChunkWork.Block b = e.getValue();
         Material under = at.get(key(b.x(), b.y() - 1, b.z()));
         if (b.material() != Material.CANDLE || under == null) {
            continue;
         }

         ChunkWork w = owner.get(key(b.x(), 0, b.z()));
         if (under == Material.CHEST || under == Material.LOOT_CHEST || under == Material.SUPPLY_CHEST) {
            w.blocks.add(new ChunkWork.Block(b.x(), b.y(), b.z(), Material.AIR));
            at.remove(e.getKey());
            blk.remove(e.getKey());
            offChests++;
         } else if (under == Material.BARREL && b.facing() != 3) {
            w.blocks.add(new ChunkWork.Block(b.x(), b.y(), b.z(), Material.CANDLE, b.shape(), 3));
            onBarrels++;
         }
      }

      // Doors walled at their sides (0z.16: "castle doors should have blocks on either side, right now theres a gap and u
      // cna basicaly get inside even tho the doors are closed"): a door in a slanting wall stood between two blocks that
      // met at their corners only, its sides open, a way round it. Each open side (two high) where the wall runs on from it
      // (a block of wall two high beside it: on along the door's line, or a step in or out) is walled in that wall's stone;
      // never a cell before or behind a door.
      Set<Long> ways = new HashSet<>();
      List<ChunkWork.Block> doors = blk.values().stream().filter(b -> b.material() == Material.DOOR_LOWER && b.facing() >= 0).toList();
      for (ChunkWork.Block d : doors) {
         int[] f = WAYS[d.facing() & 3];
         ways.add(key(d.x() + f[0], d.y(), d.z() + f[1]));
         ways.add(key(d.x() - f[0], d.y(), d.z() - f[1]));
      }

      int sides = 0;
      for (ChunkWork.Block d : doors) {
         int[] f = WAYS[d.facing() & 3];
         for (int sign = -1; sign <= 1; sign += 2) {
            int[] o = {f[1] * sign, f[0] * sign};
            int sx = d.x() + o[0];
            int sz = d.z() + o[1];
            long lo = key(sx, d.y(), sz);
            long hi = key(sx, d.y() + 1, sz);
            if (at.containsKey(lo) || at.containsKey(hi) || ways.contains(lo) || !keeps(kept, line, ring, sx, sz)) {
               continue;
            }

            Material wall = null;
            for (int[] n : new int[][]{o, f, {-f[0], -f[1]}}) {
               Material a = at.get(key(sx + n[0], d.y(), sz + n[1]));
               Material b = at.get(key(sx + n[0], d.y() + 1, sz + n[1]));
               if (a != null && WALLS.contains(a) && b != null && WALLS.contains(b)) {
                  wall = a;
                  break;
               }
            }

            ChunkWork w = chunks.get(key(Math.floorDiv(sx, 16), 0, Math.floorDiv(sz, 16)));
            if (wall == null || w == null) {
               continue;
            }

            for (int y = d.y(); y <= d.y() + 1; y++) {
               w.blocks.add(new ChunkWork.Block(sx, y, sz, wall));
               at.put(key(sx, y, sz), wall);
            }

            owner.putIfAbsent(key(sx, 0, sz), w);
            sides++;
         }
      }

      // Railings joined (0z.15: "u really have trouble connecting fences, here theres gaps between fence on the arcades"): a
      // parapet or a fence run stepping across a slanting edge met its next piece at their corners only, and walls and fences
      // join only face to face. Where two touch at a corner with nothing in either cell between them, one is added in the
      // cell between them that stands on something (the terrace's side, not over the drop), the one with more under its
      // neighbours where both do; never on a stair or a ladder, nor by a door.
      int joined = 0;
      List<ChunkWork.Block> rails = blk.values().stream().filter(b -> RAILS.contains(b.material())).toList();
      for (ChunkWork.Block a : rails) {
         for (int[] dg : new int[][]{{1, 1}, {1, -1}}) {
            ChunkWork.Block b = blk.get(key(a.x() + dg[0], a.y(), a.z() + dg[1]));
            if (b == null || b.material() != a.material()) {
               continue;
            }

            int[][] corners = {{a.x() + dg[0], a.z()}, {a.x(), a.z() + dg[1]}};
            if (at.containsKey(key(corners[0][0], a.y(), corners[0][1])) || at.containsKey(key(corners[1][0], a.y(), corners[1][1]))) {
               continue;
            }

            int[] best = null;
            int most = -1;
            for (int[] q : corners) {
               // (On a block, or on the ground itself: a garden's fence.)
               Material under = at.get(key(q[0], a.y() - 1, q[1]));
               boolean onGround = under == null && Integer.valueOf(a.y() - 1).equals(ground.get(key(q[0], 0, q[1])));
               if (under == null && !onGround || under != null && (RAILS.contains(under) || UNDER_NOT.contains(under))
                  || at.containsKey(key(q[0], a.y() + 1, q[1])) || !keeps(kept, line, ring, q[0], q[1]) || byDoor(at, q[0], a.y(), q[1])
                  || gateWay(blk, q[0], a.y(), q[1])) {
                  continue;
               }

               int held = 0;
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     held += at.containsKey(key(q[0] + dx, a.y() - 1, q[1] + dz))
                        || Integer.valueOf(a.y() - 1).equals(ground.get(key(q[0] + dx, 0, q[1] + dz))) ? 1 : 0;
                  }
               }

               if (held > most) {
                  most = held;
                  best = q;
               }
            }

            ChunkWork w = best == null ? null : chunks.get(key(Math.floorDiv(best[0], 16), 0, Math.floorDiv(best[1], 16)));
            if (w == null) {
               continue;
            }

            ChunkWork.Block add = new ChunkWork.Block(best[0], a.y(), best[1], a.material(), a.shape(), a.facing());
            w.blocks.add(add);
            at.put(key(best[0], a.y(), best[1]), a.material());
            blk.put(key(best[0], a.y(), best[1]), add);
            owner.putIfAbsent(key(best[0], 0, best[1]), w);
            joined++;
         }
      }

      // Loose pieces of eight or fewer left out.
      Set<Long> held = new HashSet<>();
      ArrayDeque<Long> todo = new ArrayDeque<>();
      for (Long k : at.keySet()) {
         Integer g = ground.get(key(x(k), 0, z(k)));
         if (y(k) <= (g == null ? base : g) + 1) {
            held.add(k);
            todo.add(k);
         }
      }

      spread(at, held, todo);
      Set<Long> loose = new HashSet<>();
      Set<Long> seen = new HashSet<>();
      for (Long k : at.keySet()) {
         if (held.contains(k) || seen.contains(k)) {
            continue;
         }

         Set<Long> piece = new HashSet<>();
         piece.add(k);
         ArrayDeque<Long> q = new ArrayDeque<>(List.of(k));
         spread(at, piece, q);
         seen.addAll(piece);
         if (piece.size() <= 8) {
            loose.addAll(piece);
         }
      }

      for (long k : loose) {
         ChunkWork w = owner.get(key(x(k), 0, z(k)));
         w.blocks.removeIf(b -> b.x() == x(k) && b.y() == y(k) && b.z() == z(k));
      }

      return chains == 0 && loose.isEmpty() && offChests == 0 && onBarrels == 0 && sides == 0 && joined == 0 ? ""
         : "mended: " + chains + " chain blocks, " + loose.size() + " loose blocks left out, " + offChests + " candles off chests, " + onBarrels
            + " barrels with three, " + sides + " door sides walled, " + joined + " railing corners joined";
   }

   /** The railings joined at their corners (0z.15): stone parapets and timber or bridge rails. */
   private static final Set<Material> RAILS = Set.of(Material.PARAPET, Material.TIMBER_RAIL, Material.BRIDGE_RAIL);
   /** What a railing's corner is never laid on: a stair's or a street's step, a ladder, water. */
   private static final Set<Material> UNDER_NOT = Set.of(Material.STAIR, Material.STAIR_WOOD, Material.STEP, Material.STEP_WOOD, Material.LADDER,
      Material.WATER);

   /** Whether a door stands within a block of (x, y, z), at its height or the one over it. */
   /** Whether (x, y, z) is the way before or behind a gate in a railing (the 30th list's 1b.5): no rail joined across it. */
   private static boolean gateWay(Map<Long, ChunkWork.Block> blk, int x, int y, int z) {
      for (int w = 0; w < 4; w++) {
         ChunkWork.Block g = blk.get(key(x - WAYS[w][0], y, z - WAYS[w][1]));
         if (g != null && g.material() == Material.BALCONY_GATE && (g.facing() & 3) % 2 == w % 2) {
            return true;
         }
      }

      return false;
   }

   private static boolean byDoor(Map<Long, Material> at, int x, int y, int z) {
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
               Material m = at.get(key(x + dx, y + dy, z + dz));
               if (m == Material.DOOR_LOWER || m == Material.DOOR_UPPER) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** The ways a door faces, 0 north to 3 west. */
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** What a door's side is walled in: the stone or the house wall it stands in. */
   private static final Set<Material> WALLS = Set.of(Material.WALL, Material.WALL_DARK, Material.WALL_MOSSY, Material.HOUSE_WALL,
      Material.HOUSE_WALL_RICH, Material.HOUSE_WALL_POOR, Material.HOUSE_UPPER, Material.HOUSE_UPPER_RICH, Material.HOUSE_UPPER_BIRCH, Material.PLASTER);

   /** Through every block's faces, edges and corners. */
   private static void spread(Map<Long, Material> at, Set<Long> got, ArrayDeque<Long> todo) {
      while (!todo.isEmpty()) {
         long k = todo.poll();
         for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
               for (int dz = -1; dz <= 1; dz++) {
                  long n = key(x(k) + dx, y(k) + dy, z(k) + dz);
                  if (at.containsKey(n) && got.add(n)) {
                     todo.add(n);
                  }
               }
            }
         }
      }
   }

   private static boolean mine(ChunkWork w, int x, int z) {
      return Math.floorDiv(x, 16) == w.chunkX && Math.floorDiv(z, 16) == w.chunkZ;
   }

   /** As `CastleTemplate.of` keeps a column: its middle inside the line, or within `ring` of it. */
   private static boolean keeps(Map<Long, Boolean> kept, List<double[]> line, int ring, int x, int z) {
      return kept.computeIfAbsent(key(x, 0, z), k -> Shapes.inside(line, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, line) <= ring);
   }

   static long key(int x, int y, int z) {
      return ((long)x & 0x3FFFFF) << 42 | ((long)y & 0xFFFFF) << 22 | (long)z & 0x3FFFFF;
   }

   static int x(long k) {
      return (int)(k >> 42);
   }

   static int y(long k) {
      return (int)(k << 22 >> 44);
   }

   static int z(long k) {
      return (int)(k << 42 >> 42);
   }
}
