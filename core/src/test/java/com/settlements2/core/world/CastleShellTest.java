/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The polygon castle's shell (`docs/CASTLES.md` §0 "The polygon castle", P2b): its outer walls whole up to the eaves
 * (but the gate passage's mouth and the doors), no glass beside a door (the user's rule), its doors in place, and every
 * floor of every wing reached on foot from the foot of the grand stair (up its steps, through the gate passage or the
 * front door, across the court, through the court doors and the openings between wings, up the stairs). Step D: every
 * room of every floor stood in, every bed whole (its foot behind its head), nothing heavy on a chest's lid, and in each
 * castle with a court its throne on the main wing's ground floor, water, a treasury chest and the garden's trees.
 */
class CastleShellTest {
   static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   static final Set<Material> PASSABLE = Set.of(Material.DOOR_LOWER, Material.DOOR_UPPER, Material.LANTERN_HANGING, Material.WALL_BANNER, Material.CARPET,
      Material.LADDER, Material.COBWEB);
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   @Test
   void thePolygonCastleStandsWholeAndEveryFloorIsReached() {
      Map<String, Integer> n = new HashMap<>();
      StringBuilder faults = new StringBuilder();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      // (Market towns too: their squares and oblongs, P9, walked as the rest.)
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            walk(tier, kinds[(seed - 1) % kinds.length], seed, seed == 1, n, faults);
         }
      }

      // (And an oblong in every climate, 2026-11-11: the towns re-sized by 1g.2, no stall counts, left none among the
      // seeds above, the oblong being one four-sided castle in three by its land; a sweep of 72 towns found 12, town 2
      // on the plains one of them.)
      walk(Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 2, true, n, faults);

      System.out.println("CastleShellTest: " + n + faults);
      assertTrue(n.getOrDefault("castles", 0) >= 5, "polygon castles " + n);
      assertTrue(n.getOrDefault("oblongs", 0) >= 3, "oblongs walked in every climate " + n);
      assertTrue(faults.length() == 0, faults.toString());
   }

   /** The castles of one settlement walked (`check`), in every climate when `climates` (the cold half-timber and belfries, the hot terracotta, C4). */
   private static void walk(Tier tier, SyntheticTerrain.Kind kind, int seed, boolean climates, Map<String, Integer> n, StringBuilder faults) {
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan planned = BuildPlan.of(settled.blocks(), settled.land());
      for (Style.Climate climate : climates ? Style.Climate.values() : new Style.Climate[]{null}) {
         BuildPlan build = climate == null ? planned : planned.withStyle(new Style(climate, 0));
         for (Castles castle : build.castles()) {
            check(castle, " " + tier.id + seed + " " + kind.name().toLowerCase() + (climate == null ? "" : " " + climate), n, faults);
         }
      }
   }

   /** One castle's checks (the walk, its rooms, flags, cells), its faults added after `label` and its shape. */
   static void check(Castles castle, String label, Map<String, Integer> n, StringBuilder faults) {
      CastleShell s = castle.shell;
      if (s == null) {
         return;
      }

      PolygonCastle c = s.c;
      String at = label + " (" + (c.stretch > 0.0 ? "oblong " : "") + c.n + "-gon" + (c.solid ? ", solid" : "") + "):";
      n.merge("castles", 1, Integer::sum);
      n.merge(c.stretch > 0.0 ? "oblongs" : c.n == 4 ? "squares" : "polygons", 1, Integer::sum);
      double[] r = c.reach();
      Map<Long, Material> blocks = new HashMap<>();
      Map<Long, Integer> facings = new HashMap<>();
      for (ChunkWork.Block k : s.blocks((int)Math.floor(r[0]) - 10, (int)Math.floor(r[1]) - 10, (int)Math.ceil(r[2]) + 10, (int)Math.ceil(r[3]) + 10)) {
         blocks.put(key(k.x(), k.y(), k.z()), k.material());
         facings.put(key(k.x(), k.y(), k.z()), k.facing());
      }

      n.merge("blocks", blocks.size(), Integer::sum);
      // The flags held, in the lord's colour (the 26th list's "broken flags on castles", PN-1): each flag's cloth
      // (the cloth joined to it) beside a pole that runs down to a block, and every finial on a block.
      Set<Long> seenCloth = new HashSet<>();
      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         long kk = e.getKey();
         int fx = (int)(kk >> 40);
         int fy = (int)((kk >> 20) & 0xFFFFF);
         int fz = (int)(kk << 44 >> 44);
         if (e.getValue() == Material.ROOF_FINIAL && blocks.get(key(fx, fy - 1, fz)) == null) {
            faults.append(at).append(" a finial over air at ").append(fx).append(", ").append(fy).append(", ").append(fz).append('\n');
         }

         if (e.getValue() != Material.FLAG_CLOTH || !seenCloth.add(kk)) {
            continue;
         }

         n.merge("flags", 1, Integer::sum);
         boolean held = false;
         boolean coloured = true;
         java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
         todo.add(new int[]{fx, fy, fz});
         while (!todo.isEmpty()) {
            int[] p = todo.poll();
            n.merge("flag cloth", 1, Integer::sum);
            coloured &= facings.get(key(p[0], p[1], p[2])) >= 0;
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
               long nk = key(p[0] + d[0], p[1] + d[1], p[2] + d[2]);
               Material nm = blocks.get(nk);
               if (nm == Material.FLAG_CLOTH && seenCloth.add(nk)) {
                  todo.add(new int[]{p[0] + d[0], p[1] + d[1], p[2] + d[2]});
               } else if (nm == Material.ROOF_FINIAL && d[1] == 0) {
                  int y = p[1];
                  while (blocks.get(key(p[0] + d[0], y, p[2] + d[2])) == Material.ROOF_FINIAL) {
                     y--;
                  }

                  held |= blocks.get(key(p[0] + d[0], y, p[2] + d[2])) != null;
               }
            }
         }

         if (!held || !coloured) {
            faults.append(at).append(" flag at ").append(fx).append(", ").append(fy).append(", ").append(fz)
               .append(held ? " without a colour" : " not held by a pole on the roof").append('\n');
         }
      }

      int holes = 0;
      int steps = 0;
      int doors = 0;
      int glassByDoors = 0;
      String glassAt = "";
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            int i = s.wing(x, z);
            if (i >= 0 && s.cell(x, z) == 2 && s.step(x, z) && c.towerAt(x + 0.5, z + 0.5) == null) {
               // The inner part's wall over the outer part's roof, whole from the outer eaves to the inner (0x.45).
               n.merge("step columns", 1, Integer::sum);
               for (int y = c.floor + c.outerStoreys * PolygonCastle.STOREY + 1; y <= s.eaves(i); y++) {
                  steps += blocks.get(key(x, y, z)) == null ? 1 : 0;
               }

               continue;
            }

            if (i < 0 || s.cell(x, z) != 1 || !s.looksOut(x, z) || c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            // (Each wall to its own eaves: the outer part's lower, 0x.45.)
            for (int y = c.floor + 1; y <= s.eaves(i, x, z); y++) {
               boolean mouth = CastleShell.in(s.passage, x, z) && y - c.floor <= 5;
               if (blocks.get(key(x, y, z)) == null && !mouth) {
                  holes++;
               }
            }
         }
      }

      if (steps > 0 || c.outerStoreys >= c.wings.get(0).storeys()) {
         faults.append(at).append(" ").append(steps).append(" holes in its inner part's wall over the outer roof (outer part ").append(c.outerStoreys)
            .append(" floors, inner ").append(c.wings.get(0).storeys()).append(");");
      }

      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         doors += e.getValue() == Material.DOOR_LOWER ? 1 : 0;
         if (e.getValue() != Material.WINDOW) {
            continue;
         }

         long k = e.getKey();
         int x = (int)(k >> 40);
         int y = (int)((k >> 20) & 0xFFFFF);
         int z = (int)(k & 0xFFFFF);
         y = y >= 1 << 19 ? y - (1 << 20) : y;
         z = z >= 1 << 19 ? z - (1 << 20) : z;
         for (int[] d : WAYS) {
            for (int dy = -1; dy <= 1; dy++) {
               Material m = blocks.get(key(x + d[0], y + dy, z + d[1]));
               if (m == Material.DOOR_LOWER || m == Material.DOOR_UPPER) {
                  glassByDoors++;
                  glassAt = glassAt.isEmpty() ? " at " + x + " " + y + " " + z : glassAt;
               }
            }
         }
      }

      // The roof closed: no column of a wing topped by the attic's planks; neighbouring roof columns (not walls) within
      // the pitch and a slab of each other (the user's screenshots of ~21:00: cliffs where wings met, open valleys).
      Map<Long, int[]> tops = new HashMap<>();
      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         long k = e.getKey();
         int x = (int)(k >> 40);
         int y = (int)((k >> 20) & 0xFFFFF);
         int z = (int)(k & 0xFFFFF);
         y = y >= 1 << 19 ? y - (1 << 20) : y;
         z = z >= 1 << 19 ? z - (1 << 20) : z;
         long col = ((long)x << 32) ^ (z & 0xffffffffL);
         int[] t = tops.get(col);
         if (t == null || y > t[0]) {
            tops.put(col, new int[]{y, e.getValue().ordinal()});
         }
      }

      int open = 0;
      int cliffs = 0;
      for (int x = (int)Math.floor(r[0]); x <= (int)Math.ceil(r[2]); x++) {
         for (int z = (int)Math.floor(r[1]); z <= (int)Math.ceil(r[3]); z++) {
            if (s.wing(x, z) < 0 || s.cell(x, z) != 2 || CastleShell.in(s.passage, x, z) || c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            int[] t = tops.get(((long)x << 32) ^ (z & 0xffffffffL));
            open += t == null || Material.values()[t[1]] == Material.HOUSE_FLOOR ? 1 : 0;
            for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
               // (Not across the step where the inner part rises a floor or two over the outer part: 0x.45.)
               if (s.wing(x + d[0], z + d[1]) < 0 || s.cell(x + d[0], z + d[1]) != 2 || nearTower(c, x, z) || nearTower(c, x + d[0], z + d[1])
                  || standsUp(s, x, z) || standsUp(s, x + d[0], z + d[1]) || s.step(x, z) || s.step(x + d[0], z + d[1])
                  || s.outerPart(x, z) != s.outerPart(x + d[0], z + d[1]) || s.terrace(x, z) >= 0 || s.terrace(x + d[0], z + d[1]) >= 0) {
                  continue;
               }

               int[] u = tops.get(((long)(x + d[0]) << 32) ^ ((z + d[1]) & 0xffffffffL));
               if (t != null && u != null && Math.abs(t[0] - u[0]) > s.pitch + 1) {
                  cliffs++;
               }


            }
         }
      }

      // No side gaps under the roof's steps (the 26th list's "holes in castle roof", 1699 103 2397: on slanting
      // slopes a stair over air beside a lower step let the sky in through its open half).
      int gaps = 0;
      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         Material m = e.getValue();
         if ((m == Material.ROOF_DARK || m == Material.ROOF_COPPER || m == Material.ROOF_TERRACOTTA) && facings.get(e.getKey()) >= 0) {
            long kk = e.getKey();
            int gx = (int)(kk >> 40);
            int gy = (int)((kk >> 20) & 0xFFFFF);
            int gz = (int)(kk << 44 >> 44);
            // (A side gap: air under the stair beside a lower step of the roof, where the stair's open half
            // shows the sky; a stair at the eaves over a room is closed by its own solid bottom. Not a walkway's
            // hoarding: a pent roof over a gallery, open under it, 0x.4.)
            boolean lower = false;
            for (int[] dd : WAYS) {
               Material nb = blocks.get(key(gx + dd[0], gy - 1, gz + dd[1]));
               lower |= nb == Material.ROOF_DARK || nb == Material.ROOF_COPPER || nb == Material.ROOF_TERRACOTTA;
            }

            if (lower && c.towerAt(gx + 0.5, gz + 0.5) == null && !nearTower(c, gx, gz) && s.walkway(gx, gz) < 0 && blocks.get(key(gx, gy - 1, gz)) == null) {
               gaps++;
            }
         }
      }

      n.merge("roof side gaps", gaps, Integer::sum);
      cliffs += gaps;
      n.merge("roof columns open to the attic", open, Integer::sum);
      n.merge("roof cliffs", cliffs, Integer::sum);
      if (open > 0 || cliffs > 0) {
         faults.append(at).append(" its roof open over ").append(open).append(" columns, ").append(cliffs).append(" cliffs;");
      }

      n.merge("holes in outer walls", holes, Integer::sum);
      n.merge("doors", doors, Integer::sum);
      n.merge("glass beside doors", glassByDoors, Integer::sum);
      if (holes > 0) {
         faults.append(at).append(" ").append(holes).append(" holes in its outer walls;");
      }

      if (glassByDoors > 0) {
         faults.append(at).append(" glass beside a door").append(glassAt).append(";");
      }

      Set<Long> stood = new HashSet<>();
      int missing = walk(s, blocks, n, stood);
      if (missing > 0) {
         faults.append(at).append(" ").append(missing).append(" floors not reached;");
      }

      rooms(s, blocks, facings, stood, n, faults, at);
      // PN-6 and PN-10: the hidden attic rooms (none under a flat roof, at least one in a court castle): each its ladder up through the attic's
      // floor, stood in over it, a loot chest; cobwebs in them.
      int cobwebs = 0;
      for (Material m : blocks.values()) {
         cobwebs += m == Material.COBWEB ? 1 : 0;
      }

      n.merge("attic rooms", s.rooms.attics.size(), Integer::sum);
      // (A solid castle's small pyramid may have no stretch with standing room: town3's.)
      if (!s.flat() && !c.solid && s.rooms.attics.isEmpty()) {
         faults.append(at).append(" no hidden attic room;");
      }

      for (int[] a : s.rooms.attics) {
         int eaves = c.floor + (a[1] + 1) * CastleShell.STOREY;
         boolean hole = blocks.get(key(a[2], eaves, a[3])) == Material.LADDER;
         boolean up = stood.contains(key(a[2], eaves + 1, a[3]));
         if (!hole || !up || a[4] < 1) {
            faults.append(at).append(" attic room over wing ").append(a[0]).append(hole ? "" : " no ladder through its floor")
               .append(up ? "" : " not reached").append(a[4] < 1 ? " no chest" : "").append(";");
         }
      }

      // PN-6: the hidden end rooms: the ladder up through the floor, stood in over it, a chest; shut: walking on its floor
      // (no ladder) never leads out of its slot.
      for (int[] h : s.rooms.hidden) {
         int floorY = c.floor + h[1] * CastleShell.STOREY;
         boolean hole = blocks.get(key(h[3], floorY, h[4])) == Material.LADDER;
         boolean up = stood.contains(key(h[3], floorY + 1, h[4]));
         boolean chest = false;
         boolean leak = false;
         int[] out = null;
         Set<Long> seen = new HashSet<>();
         ArrayDeque<int[]> todo = new ArrayDeque<>();
         todo.add(new int[]{h[3], h[4]});
         seen.add(key(h[3], 0, h[4]));
         while (!todo.isEmpty() && !leak && seen.size() < 4000) {
            int[] q = todo.poll();
            chest |= blocks.get(key(q[0], floorY + 1, q[1])) == Material.LOOT_CHEST;
            leak = s.wing(q[0], q[1]) != h[0] || (int)s.rooms.place(h[0], q[0] + 0.5, q[1] + 0.5)[2] != h[2];
            out = leak ? q : out;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int nx = q[0] + d[0];
               int nz = q[1] + d[1];
               boolean through = !solid(blocks, c, nx, floorY + 1, nz) && !solid(blocks, c, nx, floorY + 2, nz) || blocks.get(key(nx, floorY + 1, nz)) == Material.LOOT_CHEST;
               if (through && seen.add(key(nx, 0, nz))) {
                  todo.add(new int[]{nx, nz});
               }
            }
         }

         if (!hole || !up || !chest || leak) {
            faults.append(at).append(" hidden end room in wing ").append(h[0]).append(" floor ").append(h[1]).append(hole ? "" : " no ladder through its floor")
               .append(up ? "" : " not reached").append(chest ? "" : " no chest").append(leak ? " open to the rest at " + out[0] + ", " + out[1] + " (" + blocks.get(key(out[0], floorY + 1, out[1])) + ")" : "").append(" ladder ").append(h[3]).append(",").append(h[4]).append(";");
         }
      }

      if (!s.rooms.attics.isEmpty() && cobwebs < s.rooms.attics.size()) {
         faults.append(at).append(" ").append(cobwebs).append(" cobwebs in its attic rooms;");
      }
      // Step E3: the crypt under the chapel, down the flight under its wing's stair, its tombs.
      boolean crypt = false;
      int tombs = 0;
      for (long q : stood) {
         int qx = (int)(q >> 40);
         int qy = (int)((q >> 20) & 0xFFFFF);
         int qz = (int)(q & 0xFFFFF);
         qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
         qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
         crypt |= qy == s.crypt.floor + 1 && s.crypt.room(qx, qz);
      }

      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         long q = e.getKey();
         int qx = (int)(q >> 40);
         int qy = (int)((q >> 20) & 0xFFFFF);
         int qz = (int)(q & 0xFFFFF);
         qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
         qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
         tombs += e.getValue() == Material.STEP && qy == s.crypt.floor + 1 && s.crypt.room(qx, qz) ? 1 : 0;
      }

      // Step E4: the cellars under the main wing, down the flight under its stair, their casks.
      boolean cellar = false;
      int casks = 0;
      for (long q : stood) {
         int qx = (int)(q >> 40);
         int qy = (int)((q >> 20) & 0xFFFFF);
         int qz = (int)(q & 0xFFFFF);
         qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
         qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
         cellar |= qy == s.cellar.floor + 1 && s.cellar.room(qx, qz);
      }

      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         long q = e.getKey();
         int qx = (int)(q >> 40);
         int qy = (int)((q >> 20) & 0xFFFFF);
         int qz = (int)(q & 0xFFFFF);
         qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
         qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
         casks += e.getValue() == Material.BARREL && qy > s.cellar.floor && qy <= s.cellar.floor + 2 && s.cellar.casks(qx, qz) ? 1 : 0;
      }

      n.merge(cellar ? "cellars reached" : "cellars not reached", 1, Integer::sum);
      n.merge("casks", casks, Integer::sum);
      if (!cellar || casks == 0) {
         faults.append(at).append(s.cellar.any() ? "" : " no cellar").append(cellar ? "" : " its cellar not reached")
            .append(casks > 0 ? "" : " no casks").append(";");
      }

      n.merge(crypt ? "crypts reached" : "crypts not reached", 1, Integer::sum);
      n.merge("tomb blocks", tombs, Integer::sum);
      if (!crypt || tombs == 0) {
         faults.append(at).append(s.crypt.any() ? "" : " no crypt").append(crypt ? "" : " its crypt not reached")
            .append(tombs > 0 ? "" : " no tombs").append(";");
      }

      // Step E1: the dungeon's corridors reached on foot, down the keep's spiral.
      if (s.dungeon.any()) {
         boolean down = false;
         for (long q : stood) {
            int qx = (int)(q >> 40);
            int qy = (int)((q >> 20) & 0xFFFFF);
            int qz = (int)(q & 0xFFFFF);
            qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
            qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
            down |= qy == s.dungeon.floor + 1 && s.dungeon.corridor(qx, qz);
         }

         n.merge(down ? "dungeons reached" : "dungeons not reached", 1, Integer::sum);
         if (!down) {
            faults.append(at).append(" its dungeon not reached;");
         }

         // Step E2: the treasure vault under the guard room, down the spiral's second turn and through the iron
         // door in the wall round its foot (stood in outside that wall), its treasury chests there.
         int[] m = CastleShell.middle(c.keep);
         boolean vault = false;
         for (long q : stood) {
            int qx = (int)(q >> 40);
            int qy = (int)((q >> 20) & 0xFFFFF);
            int qz = (int)(q & 0xFFFFF);
            qy = qy >= 1 << 19 ? qy - (1 << 20) : qy;
            qz = qz >= 1 << 19 ? qz - (1 << 20) : qz;
            vault |= qy == s.dungeon.vault + 1 && s.dungeon.guardRoom(qx, qz) && Math.max(Math.abs(qx - m[0]), Math.abs(qz - m[1])) > 3;
         }

         Integer door = facings.get(key(m[0] + 3, s.dungeon.vault + 1, m[1]));
         boolean iron = blocks.get(key(m[0] + 3, s.dungeon.vault + 1, m[1])) == Material.DOOR_LOWER && door != null
            && (door & Material.DOOR_IRON) != 0 && blocks.get(key(m[0] + 4, s.dungeon.vault + 2, m[1] - 1)) == Material.BUTTON
            && blocks.get(key(m[0] + 2, s.dungeon.vault + 2, m[1] - 1)) == Material.BUTTON;
         boolean gold = false;
         int reach = (int)Math.ceil(c.keep.r()) + 1;
         for (int gx = m[0] - reach; gx <= m[0] + reach && !gold; gx++) {
            for (int gz = m[1] - reach; gz <= m[1] + reach && !gold; gz++) {
               gold = blocks.get(key(gx, s.dungeon.vault + 1, gz)) == Material.LOOT_CHEST;
            }
         }

         n.merge(vault ? "vaults reached" : "vaults not reached", 1, Integer::sum);
         if (!vault || !iron || !gold) {
            faults.append(at).append(vault ? "" : " its vault not reached").append(iron ? "" : " no iron door with its buttons")
               .append(gold ? "" : " no treasure in its vault").append(";");
         }

         // The 26th list's 0x.21: every cell an iron door with a button by it, a bed and a cauldron; 0x.31: the
         // corridors and their cells a block clear of the crypt and the cellars (the jail apart from the stores).
         int cellDoors = 0;
         int buttons = 0;
         int beds = 0;
         int cauldrons = 0;
         int touching = 0;
         // (The 36th list's 1h.2: no bars right beside a cell's iron door, at its height: they read as a gap.)
         int barsBeside = 0;
         int y1 = s.dungeon.floor + 1;
         for (Map.Entry<Long, Material> e : blocks.entrySet()) {
            long k = e.getKey();
            int x = (int)(k >> 40);
            int y = (int)((k >> 20) & 0xFFFFF);
            int z = (int)(k << 44 >> 44);
            y = y >= 1 << 19 ? y - (1 << 20) : y;
            boolean underKeep = c.towerAt(x + 0.5, z + 0.5) == c.keep;
            if (underKeep || y < y1 - 1 || y > y1 + 1) {
               continue;
            }

            Integer f = facings.get(k);
            boolean cellDoor = y == y1 && e.getValue() == Material.DOOR_LOWER && f != null && (f & Material.DOOR_IRON) != 0;
            cellDoors += cellDoor ? 1 : 0;
            if (cellDoor) {
               for (int[] d : WAYS) {
                  for (int yy = y; yy <= y + 1; yy++) {
                     barsBeside += blocks.get(key(x + d[0], yy, z + d[1])) == Material.PORTCULLIS ? 1 : 0;
                  }
               }
            }

            buttons += y == y1 + 1 && e.getValue() == Material.BUTTON ? 1 : 0;
            beds += y == y1 && e.getValue() == Material.BED_HEAD ? 1 : 0;
            cauldrons += y == y1 && e.getValue() == Material.TROUGH ? 1 : 0;
            if (y == y1 && (e.getValue() == Material.PORTCULLIS || s.dungeon.corridor(x, z))) {
               for (int[] d : WAYS) {
                  touching += s.crypt.covers(x + d[0], z + d[1]) || s.cellar.covers(x + d[0], z + d[1]) ? 1 : 0;
               }
            }
         }

         n.merge("cells", cellDoors, Integer::sum);
         if (cellDoors == 0 || buttons != cellDoors || beds != cellDoors || cauldrons != cellDoors || touching > 0 || barsBeside > 0) {
            faults.append(at).append(" its cells: ").append(cellDoors).append(" iron doors, ").append(buttons).append(" buttons, ").append(beds)
               .append(" beds, ").append(cauldrons).append(" cauldrons, ").append(touching).append(" blocks by the crypt or the cellars, ")
               .append(barsBeside).append(" bars beside a door;");
         }
      }
   }

   /**
    * Step D's rooms: every room of every floor stood in (from the walk), every bed's foot behind its head, nothing heavy on
    * a chest's lid (a candle, a carpet, a lantern or a flower pot is fine), and in a castle with a court its throne (a
    * stair on a step in the main wing), water, a treasury chest and the garden's trees.
    */
   static void rooms(CastleShell s, Map<Long, Material> blocks, Map<Long, Integer> facings, Set<Long> stood, Map<String, Integer> n, StringBuilder faults,
      String at) {
      PolygonCastle c = s.c;
      CastleRooms rooms = s.rooms;
      Set<Long> visited = new HashSet<>();
      for (long k : stood) {
         int x = (int)(k >> 40);
         int y = (int)((k >> 20) & 0xFFFFF);
         int z = (int)(k & 0xFFFFF);
         y = y >= 1 << 19 ? y - (1 << 20) : y;
         z = z >= 1 << 19 ? z - (1 << 20) : z;
         int i = s.wing(x, z);
         int up = y - c.floor - 1;
         if (i < 0 || up < 0 || up % CastleShell.STOREY != 0) {
            continue;
         }

         int floor = up / CastleShell.STOREY;
         // (Stood in a room only where the floor has rooms: not on the outer part's roof over its last floor.)
         if (floor >= s.roomStoreys(i, x, z)) {
            continue;
         }

         int r = (int)rooms.place(i, x + 0.5, z + 0.5)[2];
         visited.add(((long)i << 40) ^ ((long)floor << 20) ^ r);
      }

      // (The rooms that are there: a run's slice of a floor with a block of room in it; at a wing's end by a corner the
      // inner part's top floors have none, the outer part being lower there, PN-9.)
      Set<Long> there = new HashSet<>();
      double[] span = c.reach();
      for (int x = (int)Math.floor(span[0]); x <= (int)Math.ceil(span[2]); x++) {
         for (int z = (int)Math.floor(span[1]); z <= (int)Math.ceil(span[3]); z++) {
            int i = s.wing(x, z);
            if (i < 0 || s.cell(x, z) != 2 || c.towerAt(x + 0.5, z + 0.5) != null) {
               continue;
            }

            int r = (int)rooms.place(i, x + 0.5, z + 0.5)[2];
            for (int floor = 0; floor < s.roomStoreys(i, x, z); floor++) {
               there.add(((long)i << 40) ^ ((long)floor << 20) ^ r);
            }
         }
      }

      int all = 0;
      int unvisited = 0;
      StringBuilder lost = new StringBuilder();
      for (int i = 0; i < c.wings.size(); i++) {
         for (int floor = 0; floor < c.wings.get(i).storeys(); floor++) {
            int count = rooms.rooms(i, floor);
            for (int r = 0; r < count; r++) {
               if (!rooms.whole(i, floor) && !there.contains(((long)i << 40) ^ ((long)floor << 20) ^ r)) {
                  // (None but a filler room may fall wholly on such slices: no asked room lost; a room a slice or two
                  // long is there if any of its slices is.)
                  int kind = rooms.kind(i, floor, r);
                  boolean kept = false;
                  for (int o = 0; o < count; o++) {
                     kept |= rooms.kind(i, floor, o) == kind && there.contains(((long)i << 40) ^ ((long)floor << 20) ^ o);
                  }

                  if (!kept && kind != CastleRooms.GUEST && kind != CastleRooms.SERVANTS && kind != CastleRooms.STORES) {
                     lost.append(" ").append(CastleRooms.NAMES[kind]).append(" (wing ").append(i).append(" floor ").append(floor).append(")");
                  }

                  continue;
               }

               // (A squeezed end room filled solid, PN-6: none to stand in; a hidden one is reached up its ladder like any room.)
               if (!rooms.whole(i, floor) && rooms.shut(i, floor, r) == 1) {
                  n.merge("end rooms filled", 1, Integer::sum);
                  continue;
               }

               if (!rooms.whole(i, floor) && rooms.shut(i, floor, r) == 2) {
                  n.merge("hidden end rooms", 1, Integer::sum);
               }

               all++;
               boolean got = false;
               if (rooms.whole(i, floor)) {
                  // (A whole floor is one room: any of its parts stood in.)
                  for (int q = 0; q < 64 && !got; q++) {
                     got = visited.contains(((long)i << 40) ^ ((long)floor << 20) ^ q);
                  }
               } else {
                  got = visited.contains(((long)i << 40) ^ ((long)floor << 20) ^ r);
               }

               if (!got && !rooms.whole(i, floor)) {
                  // (A room squeezed to a strip beside a tower and filled with its furniture, like PN-6's end rooms: nowhere
                  // in it to stand, nor missed. Only its blocks where the floor has rooms: not the outer part's roof beside
                  // it, PN-9.)
                  double[] reach = c.reach();
                  boolean any = false;
                  boolean filled = true;
                  for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]) && filled; x++) {
                     for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]) && filled; z++) {
                        if (s.wing(x, z) == i && s.cell(x, z) == 2 && c.towerAt(x + 0.5, z + 0.5) == null && (int)rooms.place(i, x + 0.5, z + 0.5)[2] == r
                           && floor < s.roomStoreys(i, x, z)) {
                           any = true;
                           filled = solid(blocks, c, x, c.floor + 1 + floor * CastleShell.STOREY, z);
                        }
                     }
                  }

                  if (any && filled) {
                     n.merge("squeezed rooms filled", 1, Integer::sum);
                     continue;
                  }
               }

               if (!got) {
                  unvisited++;
                  if (n.getOrDefault("room detail", 0) < 8) {
                     n.merge("room detail", 1, Integer::sum);
                     // (Where it lies: its inner blocks' count and bounds.)
                     double[] reach = c.reach();
                     int cells = 0;
                     int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                     for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
                        for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
                           if (s.wing(x, z) == i && s.cell(x, z) == 2 && (int)rooms.place(i, x + 0.5, z + 0.5)[2] == r) {
                              cells++;
                              box = new int[]{Math.min(box[0], x), Math.min(box[1], z), Math.max(box[2], x), Math.max(box[3], z)};
                           }
                        }
                     }

                     System.out.println("CastleShellTest room miss:" + at + " wing " + i + " floor " + floor + " room " + r + " of " + count + " ("
                        + CastleRooms.NAMES[rooms.kind(i, floor, r)] + "), " + cells + " inner blocks in x " + box[0] + ".." + box[2] + ", z " + box[1] + ".." + box[3]);
                  }
               }
            }
         }
      }

      n.merge("rooms", all, Integer::sum);
      if (lost.length() > 0) {
         faults.append(at).append(" rooms on no floor:").append(lost).append(";");
      }

      n.merge("rooms not stood in", unvisited, Integer::sum);
      if (unvisited > 0) {
         faults.append(at).append(" ").append(unvisited).append(" rooms not stood in;");
      }

      int beds = 0;
      int halfBeds = 0;
      int chests = 0;
      int covered = 0;
      boolean throne = false;
      boolean water = false;
      boolean treasury = false;
      boolean trees = false;
      Set<Material> light = Set.of(Material.CANDLE, Material.CARPET, Material.LANTERN, Material.LANTERN_HANGING, Material.FLOWER_POT, Material.WALL_BANNER);
      for (Map.Entry<Long, Material> e : blocks.entrySet()) {
         long k = e.getKey();
         int x = (int)(k >> 40);
         int y = (int)((k >> 20) & 0xFFFFF);
         int z = (int)(k & 0xFFFFF);
         y = y >= 1 << 19 ? y - (1 << 20) : y;
         z = z >= 1 << 19 ? z - (1 << 20) : z;
         Material m = e.getValue();
         if (m == Material.BED_HEAD) {
            beds++;
            int way = facings.get(k) & 3;
            if (blocks.get(key(x - WAYS[way][0], y, z - WAYS[way][1])) != Material.BED_FOOT) {
               halfBeds++;
            }
         }

         if (m == Material.CHEST || m == Material.LOOT_CHEST) {
            chests++;
            Material over = blocks.get(key(x, y + 1, z));
            if (over != null && over != Material.AIR && !light.contains(over)) {
               covered++;
               if (n.getOrDefault("chest detail", 0) < 5) {
                  n.merge("chest detail", 1, Integer::sum);
                  System.out.println("CastleShellTest chest covered:" + at + " " + x + "," + y + "," + z + " by " + over);
               }
            }
         }

         throne |= m == Material.STAIR && blocks.get(key(x, y - 1, z)) == Material.STEP && s.wing(x, z) == rooms.main;
         water |= m == Material.WATER;
         treasury |= m == Material.LOOT_CHEST;
         trees |= m == Material.GARDEN_LOG;
      }

      n.merge("beds", beds, Integer::sum);
      n.merge("beds without their foot", halfBeds, Integer::sum);
      n.merge("chests", chests, Integer::sum);
      n.merge("chests covered", covered, Integer::sum);
      if (halfBeds > 0) {
         faults.append(at).append(" ").append(halfBeds).append(" beds without their foot;");
      }

      if (covered > 0) {
         faults.append(at).append(" ").append(covered).append(" chests with something on their lid;");
      }

      if (!c.solid) {
         n.merge("thrones", throne ? 1 : 0, Integer::sum);
         if (!throne || !water || !treasury || !trees) {
            faults.append(at).append(throne ? "" : " no throne").append(water ? "" : " no water").append(treasury ? "" : " no treasury chest")
               .append(trees ? "" : " no garden trees").append(";");
         }
      }
   }

   /** Walks the castle from the grand stair's foot; returns the floors of its wings not reached. */
   static int walk(CastleShell s, Map<Long, Material> blocks, Map<String, Integer> n) {
      return walk(s, blocks, n, new HashSet<>());
   }

   /** The same, and the places stood on into `stood`. */
   static int walk(CastleShell s, Map<Long, Material> blocks, Map<String, Integer> n, Set<Long> stood) {
      PolygonCastle c = s.c;
      double[] reach = c.reach();
      int hi = c.top;
      int mx = (s.stair[0] + s.stair[2]) / 2;
      int mz = (s.stair[1] + s.stair[3]) / 2;
      int[] start = null;
      for (int k = 0; k < 10 && start == null; k++) {
         int x = mx + WAYS[c.front][0] * k;
         int z = mz + WAYS[c.front][1] * k;
         if (!CastleShell.in(s.stair, x, z)) {
            start = new int[]{x, c.base + 1, z};
         }
      }

      ArrayDeque<int[]> queue = new ArrayDeque<>();
      Set<Long> seen = new HashSet<>();
      queue.add(start);
      seen.add(key(start[0], start[1], start[2]));
      while (!queue.isEmpty()) {
         int[] p = queue.poll();
         stood.add(key(p[0], p[1], p[2]));
         // (Up and down a ladder, should a part have one: its blocks hold one at any height.)
         for (int dy : new int[]{1, -1}) {
            int y = p[1] + dy;
            boolean ladder = blocks.get(key(p[0], p[1], p[2])) == Material.LADDER || blocks.get(key(p[0], y, p[2])) == Material.LADDER;
            if (ladder && y > c.base && y <= hi && !solid(blocks, c, p[0], y, p[2]) && !solid(blocks, c, p[0], y + 1, p[2]) && seen.add(key(p[0], y, p[2]))) {
               queue.add(new int[]{p[0], y, p[2]});
            }
         }

         for (int[] d : WAYS) {
            int x = p[0] + d[0];
            int z = p[2] + d[1];
            if (x < reach[0] - 12 || x > reach[2] + 12 || z < reach[1] - 12 || z > reach[3] + 12) {
               continue;
            }

            for (int dy = 1; dy >= -3; dy--) {
               int y = p[1] + dy;
               if (y <= Math.min(s.dungeon.any() ? s.dungeon.vault : c.base, s.crypt.any() || s.cellar.any() ? s.crypt.floor : c.base) || y > hi) {
                  continue;
               }

               boolean clear = true;
               for (int h = y; h <= Math.max(y, p[1]) + 1; h++) {
                  clear &= !solid(blocks, c, x, h, z);
               }

               if (dy == 1) {
                  clear &= !solid(blocks, c, p[0], p[1] + 2, p[2]);
               }

               boolean held = solid(blocks, c, x, y - 1, z) || blocks.get(key(x, y, z)) == Material.LADDER;
               if (clear && held && seen.add(key(x, y, z))) {
                  queue.add(new int[]{x, y, z});
                  break;
               }
            }
         }
      }

      int missing = 0;
      for (int i = 0; i < c.wings.size(); i++) {
         for (int k = 0; k < c.wings.get(i).storeys(); k++) {
            boolean got = false;
            int y = c.floor + k * CastleShell.STOREY + 1;
            for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]) && !got; x++) {
               for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]) && !got; z++) {
                  got = s.wing(x, z) == i && stood.contains(key(x, y, z));
               }
            }

            n.merge(got ? "floors reached" : "floors not reached", 1, Integer::sum);
            if (!got && n.getOrDefault("detail", 0) < 10) {
               n.merge("detail", 1, Integer::sum);
               System.out.println("CastleShellTest miss: wing " + i + " " + PolygonCastle.ROLE_NAMES[c.wings.get(i).role()] + " floor " + k + " of "
                  + c.wings.get(i).storeys() + " stair " + java.util.Arrays.toString(s.stairs[i]) + " door " + java.util.Arrays.toString(s.courtDoor[i]));
            }

            missing += got ? 0 : 1;
         }
      }

      // Every tower's top floor (its platform, or the floor under its roof; a lookout's deck, R2) reached, up its stair.
      for (PolygonCastle.Tower t : c.towers) {
         int y = t.lookout() ? s.shaftTop(t) - 3 : s.shaftTop(t) + 1;
         boolean got = false;
         for (int x = (int)Math.floor(t.x() - t.r()); x <= (int)Math.ceil(t.x() + t.r()) && !got; x++) {
            for (int z = (int)Math.floor(t.z() - t.r()); z <= (int)Math.ceil(t.z() + t.r()) && !got; z++) {
               got = t.contains(x + 0.5, z + 0.5) && stood.contains(key(x, y, z));
            }
         }

         n.merge(got ? "tower tops reached" : "tower tops not reached", 1, Integer::sum);
         if (!got && n.getOrDefault("tower detail", 0) < 8) {
            n.merge("tower detail", 1, Integer::sum);
            int lowest = Integer.MAX_VALUE;
            int highest = Integer.MIN_VALUE;
            for (long k : stood) {
               int kx = (int)(k >> 40);
               int ky = (int)((k >> 20) & 0xFFFFF);
               int kz = (int)(k & 0xFFFFF);
               ky = ky >= 1 << 19 ? ky - (1 << 20) : ky;
               kz = kz >= 1 << 19 ? kz - (1 << 20) : kz;
               if (t.contains(kx + 0.5, kz + 0.5)) {
                  lowest = Math.min(lowest, ky);
                  highest = Math.max(highest, ky);
               }
            }

            System.out.println("CastleShellTest tower miss: " + PolygonCastle.TOWER_NAMES[t.role()] + " r " + t.r() + " at " + Math.round(t.x()) + "," + Math.round(t.z())
               + " shaft top " + s.shaftTop(t) + (t.lookout() ? " lookout (wants " + y + ")" : " (wants " + y + ")") + " doors " + s.doorways(t).size() + " stood inside " + lowest + ".." + highest + " floor " + c.floor);
         }

         missing += got ? 0 : 1;
      }

      n.merge("places stood", stood.size(), Integer::sum);
      return missing;
   }

   /** Whether a roof block holds a dormer or a chimney (they stand up from the roof). */
   static boolean standsUp(CastleShell s, int x, int z) {
      int i = s.wing(x, z);
      return i >= 0 && (s.dormer(i, x, z) > 0 || s.chimney(i, x, z));
   }

   /** Whether a block is under a tower's roof's eave (its cone or pyramid stands out over the wing's roof there). */
   static boolean nearTower(PolygonCastle c, int x, int z) {
      for (PolygonCastle.Tower t : c.towers) {
         if (Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.r() * 1.5 + 2.0) {
            return true;
         }
      }

      return false;
   }

   static boolean solid(Map<Long, Material> blocks, PolygonCastle c, int x, int y, int z) {
      Material m = blocks.get(key(x, y, z));
      if (y <= c.base) {
         // (Under the yard the ground, but where the dungeon is carved: step E1.)
         return m == null || m != Material.AIR && !PASSABLE.contains(m);
      }

      return m != null && m != Material.AIR && !PASSABLE.contains(m);
   }
}
