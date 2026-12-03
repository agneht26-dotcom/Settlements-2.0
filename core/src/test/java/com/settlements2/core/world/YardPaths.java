/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The dirt paths from a market town's or town's castle towers' yard doors (the user's pick of 2026-11-05, 1b.14: the
 * mansion's "paths and real gate doors" on the castles): from the foot of each tower's yard steps (CastleShell.yardFeet)
 * a path three wide runs straight on out over the yard's grass, PATH_OUT blocks at most, stopping where the grass ends
 * (paving, a garden, a wall, a step in the ground; a market town's castle yard is paved all over) or the castle's line
 * comes near. Laid on the export's works at each
 * column's own ground, as YardGarden lays its plots, so the templates carry them.
 */
final class YardPaths {
   static final int PATH_OUT = 4;
   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   private YardPaths() {
   }

   /** Lays the paths on the works; returns what it did. */
   static String lay(List<ChunkWork> works, List<double[]> line, CastleShell shell, Style.Climate climate) {
      Map<Long, Integer> ground = new HashMap<>();
      Map<Long, Material> top = new HashMap<>();
      Map<Long, ChunkWork> owner = new HashMap<>();
      Map<Long, Material> at = new HashMap<>();
      for (ChunkWork w : works) {
         for (ChunkWork.Column c : w.columns) {
            if (mine(w, c.x(), c.z())) {
               ground.put(TemplateMend.key(c.x(), 0, c.z()), c.y());
               top.put(TemplateMend.key(c.x(), 0, c.z()), c.top());
               owner.put(TemplateMend.key(c.x(), 0, c.z()), w);
            }
         }

         for (ChunkWork.Block b : w.blocks) {
            if (mine(w, b.x(), b.z())) {
               long k = TemplateMend.key(b.x(), b.y(), b.z());
               if (b.material() == Material.AIR) {
                  at.remove(k);
               } else {
                  at.put(k, b.material());
               }
            }
         }
      }

      int base = shell.c.base;
      int doors = 0;
      Map<String, Integer> whys = new java.util.TreeMap<>();
      int blocks = 0;
      for (int[] f : shell.yardFeet()) {
         int sx = WAYS[f[2]][0];
         int sz = WAYS[f[2]][1];
         int rows = 0;
         for (boolean open = true; open && rows < PATH_OUT; rows += open ? 1 : 0) {
            for (int k = -1; k <= 1; k++) {
               open &= pathable(ground, top, at, line, base, climate != Style.Climate.HOT, f[0] + (rows + 1) * sx + k * sz, f[1] + (rows + 1) * sz + k * sx);
            }
         }

         for (int r = 1; r <= rows; r++) {
            for (int k = -1; k <= 1; k++) {
               int x = f[0] + r * sx + k * sz;
               int z = f[1] + r * sz + k * sx;
               int y = ground.get(TemplateMend.key(x, 0, z));
               owner.get(TemplateMend.key(x, 0, z)).blocks.add(new ChunkWork.Block(x, y, z, Material.DIRT_PATH));
               at.put(TemplateMend.key(x, y, z), Material.DIRT_PATH);
               blocks++;
            }
         }

         doors += rows > 0 ? 1 : 0;
         if (rows == 0) {
            int x = f[0] + sx;
            int z = f[1] + sz;
            Integer y = ground.get(TemplateMend.key(x, 0, z));
            String why = y == null ? "noground" : Math.abs(y - base) > 1 ? "dy" + (y - base) : !Shapes.inside(line, x + 0.5, z + 0.5) ? "out"
               : Shapes.edge(x + 0.5, z + 0.5, line) < 2.0 ? "edge" : "top=" + at.getOrDefault(TemplateMend.key(x, y, z), top.get(TemplateMend.key(x, 0, z)))
               + (at.containsKey(TemplateMend.key(x, y + 1, z)) ? "+over=" + at.get(TemplateMend.key(x, y + 1, z)) : "");
            whys.merge(why, 1, Integer::sum);
         }
      }

      return "PATHS " + doors + "/" + shell.yardFeet().size() + " doors, " + blocks + " blocks, the rest stopped by " + whys;
   }

   /**
    * Whether a path block can lie at (x, z): inside the castle's line, its ground bare grass near the yard's level (or the
    * land's own top, `natural`, but for a hot land's sand), open over it.
    */
   private static boolean pathable(Map<Long, Integer> ground, Map<Long, Material> top, Map<Long, Material> at, List<double[]> line, int base,
      boolean natural, int x, int z) {
      Integer y = ground.get(TemplateMend.key(x, 0, z));
      if (y == null || Math.abs(y - base) > 1 || !Shapes.inside(line, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, line) < 2.0) {
         return false;
      }

      Material onTop = at.getOrDefault(TemplateMend.key(x, y, z), top.get(TemplateMend.key(x, 0, z)));
      return (onTop == Material.GRASS || natural && onTop == Material.NATURAL) && !at.containsKey(TemplateMend.key(x, y + 1, z)) && !at.containsKey(TemplateMend.key(x, y + 2, z));
   }

   private static boolean mine(ChunkWork w, int x, int z) {
      return Math.floorDiv(x, 16) == w.chunkX && Math.floorDiv(z, 16) == w.chunkZ;
   }
}
