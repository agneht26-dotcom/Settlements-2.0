/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.List;

/**
 * A churchyard's graves (the user, 2026-10-15, HANDOFF §3 0s.9: "graveyards should always be near church/chapel"):
 * the planner's cemetery lots (a town church's courtyard or garden behind it, a village church's or chapel's
 * neighbouring lot) were grass and a tree. Now: a fence round the lot with a gate on the side toward the church, a
 * gravel path from the gate to the lot's middle, and rows of graves either side of it (a headstone of the rich wall's
 * stone, whole or a slab high by turns, a name board on its face and the grave's slab before it), clear of the fence
 * and the path. All from the plot and the block's place, so every chunk agrees. (The name boards: the user's 26th list,
 * 0x.32, "all graves should get a signboard with a name on it".) Since 2026-10-31 the graveyard is the biggest square the lot
 * holds, on grass (coarse dirt in hot lands), the rest of the lot left grass (the user's 0y.29: "graveyards should be
 * adjacent to a church, chapel, cathedral and should be square shaped and should be on grass/dirt ground").
 */
final class Graveyard {
   /** A square narrower than this (blocks) leaves the graveyard the lot's own shape. */
   static final int SQUARE_MIN = 7;
   /** Graves so many blocks apart along x, and z. */
   static final int ROW = 3;
   static final int FILE = 4;

   private Graveyard() {
   }

   /** The names on the graves: old English and northern first names, surnames from the old trades. */
   static final String[] FIRST = {"Aldric", "Bertram", "Cuthbert", "Edith", "Godwin", "Hilda", "Osric", "Wulfric", "Aelfric", "Mildred",
      "Rowena", "Edmund", "Agnes", "Leofric", "Matilda", "Oswin", "Elfrida", "Hugh", "Isolde", "Wystan", "Ethel", "Baldric", "Gunnhild",
      "Theobald", "Maud", "Eadric", "Sigrid", "Walter", "Alys", "Dunstan"};
   static final String[] LAST = {"Smith", "Fletcher", "Cooper", "Thatcher", "Miller", "Baker", "Mason", "Carter", "Tanner", "Weaver",
      "Fuller", "Chandler", "Brewer", "Wright", "Shepherd", "Fisher", "Hayward", "Reeve", "Turner", "Potter"};

   /** A grave's name board's lines, from its place. */
   static List<String> name(int x, int z) {
      int h = Math.floorMod(x * 73856093 ^ z * 19349663, 1 << 20);
      return List.of("Here lies", FIRST[h % FIRST.length], LAST[(h / FIRST.length) % LAST.length]);
   }

   /** Whether a headstone's name board has room on its face (the block before it): inside the lot, off the fence and the path. */
   private static boolean face(List<double[]> o, double[] gate, double[] mid, int x, int z) {
      return Shapes.inside(o, x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, o) >= 1.0 && Shapes.segment(x + 0.5, z + 0.5, gate, mid) >= 1.0;
   }

   /** Whether a block of the lot is clear for a grave: inside it, off its fence and its path. */
   private static boolean clear(List<double[]> o, double[] gate, double[] mid, int x, int z) {
      return Shapes.inside(o, x + 0.5, z + 0.5) && Shapes.edge(x + 0.5, z + 0.5, o) >= 1.5 && Shapes.segment(x + 0.5, z + 0.5, gate, mid) >= 1.5;
   }

   static boolean builds(CityPlan.Plot plot) {
      return "cemetery".equals(plot.use()) && plot.outline() != null && plot.outline().size() >= 3;
   }

   /**
    * The graveyard on `plot` (its ground at `base`) in the chunk at x0, z0; `church` the middle of its church (the gate
    * faces it), or null (the gate then faces the lot's front, else its first side).
    */
   static void blocks(CityPlan.Plot plot, double[] church, boolean hot, int base, int x0, int z0, List<ChunkWork.Block> out, List<ChunkWork.Board> boards) {
      List<double[]> o = square(plot.outline(), church);
      if (!roomy(o)) {
         // (A sliver left between houses: no fence round nothing, it stays grass.)
         return;
      }

      double[] mid = Shapes.centre(o);
      double[] toward = church != null ? church : plot.front() != null && !plot.front().isEmpty() ? Shapes.centre(plot.front()) : o.get(0);
      double[] gate = nearest(o, toward);
      if (o != plot.outline()) {
         // (A square's gate in the middle of its side toward the church, its path straight in to the middle block.)
         double ax = o.get(0)[0];
         double az = o.get(0)[1];
         double bx = o.get(2)[0];
         double bz = o.get(2)[1];
         mid = new double[]{Math.floor((ax + bx) / 2.0) + 0.5, Math.floor((az + bz) / 2.0) + 0.5};
         double[][] sides = {{mid[0], az}, {bx, mid[1]}, {mid[0], bz}, {ax, mid[1]}};
         double near = Double.MAX_VALUE;
         for (double[] m : sides) {
            double d = Fast.hypot(m[0] - toward[0], m[1] - toward[1]);
            if (d < near) {
               near = d;
               gate = m;
            }
         }
      }

      // (The rows from the square's corner, its first grave a block and a half in; a lot's on the world's grid.)
      int ox = o != plot.outline() ? (int)Math.round(o.get(0)[0]) + 1 : 0;
      int oz = o != plot.outline() ? (int)Math.round(o.get(0)[1]) + 1 : 0;
      // The gate faces out of the lot, along the nearer axis.
      double gx = gate[0] - mid[0];
      double gz = gate[1] - mid[1];
      int facing = Math.abs(gx) >= Math.abs(gz) ? (gx > 0 ? 1 : 3) : (gz > 0 ? 2 : 0);
      for (int x = x0; x < x0 + 16; x++) {
         for (int z = z0; z < z0 + 16; z++) {
            double px = x + 0.5;
            double pz = z + 0.5;
            if (!Shapes.inside(o, px, pz)) {
               continue;
            }

            double edge = Shapes.edge(px, pz, o);
            double path = Shapes.segment(px, pz, gate, mid);
            if (o != plot.outline()) {
               out.add(new ChunkWork.Block(x, base, z, hot ? Material.YARD_COARSE : Material.NATURAL, Material.Shape.FULL, -1));
            }

            if (edge < ChunkLayout.RING) {
               boolean way = Fast.hypot(px - gate[0], pz - gate[1]) < 1.2;
               out.add(new ChunkWork.Block(x, base + 1, z, way ? Material.BALCONY_GATE : Material.FIELD_FENCE, Material.Shape.FULL, way ? facing : -1));
               continue;
            }

            if (path < 1.0 && edge >= ChunkLayout.RING) {
               out.add(new ChunkWork.Block(x, base, z, Material.GRAVEL, Material.Shape.FULL, -1));
               continue;
            }

            // The headstone, then its name board on its south face, then the grave's slab (each laid by the chunk it is in).
            boolean grave = Math.floorMod(x - ox, ROW) == 0 && Math.floorMod(z - oz, FILE) == 0 && edge >= 1.5 && path >= 1.5;
            if (grave) {
               boolean whole = Math.floorMod((x - ox) / ROW + (z - oz) / FILE, 2) == 0;
               out.add(new ChunkWork.Block(x, base + 1, z, Material.HOUSE_WALL_RICH, whole ? Material.Shape.FULL : Material.Shape.SLAB_TOP, -1));
            } else if (Math.floorMod(x - ox, ROW) == 0 && Math.floorMod(z - 1 - oz, FILE) == 0 && Shapes.inside(o, px, pz) && edge >= 1.0 && path >= 1.0
               && clear(o, gate, mid, x, z - 1)) {
               boards.add(new ChunkWork.Board(x, base + 1, z, 2, false, name(x, z - 1)));
            } else if (Math.floorMod(x - ox, ROW) == 0 && Math.floorMod(z - 2 - oz, FILE) == 0 && clear(o, gate, mid, x, z) && clear(o, gate, mid, x, z - 1)
               && clear(o, gate, mid, x, z - 2)) {
               out.add(new ChunkWork.Block(x, base + 1, z, Material.PAVING, Material.Shape.SLAB, -1));
            } else if (Math.floorMod(x - ox, ROW) == 0 && Math.floorMod(z + 1 - oz, FILE) == 0 && Shapes.inside(o, px, pz) && edge >= 1.0 && path >= 1.0
               && clear(o, gate, mid, x, z + 1) && !face(o, gate, mid, x, z + 2)) {
               // (The fence or the path right before a headstone: its name board on its back.)
               boards.add(new ChunkWork.Board(x, base + 1, z, 0, false, name(x, z + 1)));
            }
         }
      }
   }

   /**
    * The biggest square of whole blocks inside the lot `o` (the nearest `toward` among the biggest, or the lot's
    * middle), as an outline; the lot itself where none is SQUARE_MIN wide.
    */
   static List<double[]> square(List<double[]> o, double[] toward) {
      double[] box = Shapes.box(o);
      int x0 = (int)Math.floor(box[0]);
      int z0 = (int)Math.floor(box[1]);
      int w = (int)Math.ceil(box[2]) - x0;
      int l = (int)Math.ceil(box[3]) - z0;
      if (w <= 0 || l <= 0) {
         return o;
      }

      // (The side of the biggest square of inside blocks ending at each block, as in the classic table.)
      int[][] side = new int[w + 1][l + 1];
      double[] at = toward != null ? toward : Shapes.centre(o);
      int best = 0;
      double near = Double.MAX_VALUE;
      int bx = 0;
      int bz = 0;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            double px = x0 + i - 0.5;
            double pz = z0 + j - 0.5;
            if (!Shapes.inside(o, px, pz)) {
               continue;
            }

            int s = 1 + Math.min(side[i - 1][j - 1], Math.min(side[i - 1][j], side[i][j - 1]));
            side[i][j] = s;
            double d = Fast.hypot(x0 + i - s / 2.0 - at[0], z0 + j - s / 2.0 - at[1]);
            if (s > best || s == best && d < near) {
               best = s;
               near = d;
               bx = x0 + i;
               bz = z0 + j;
            }
         }
      }

      if (best < SQUARE_MIN) {
         return o;
      }

      return List.of(new double[]{bx - best, bz - best}, new double[]{bx, bz - best}, new double[]{bx, bz}, new double[]{bx - best, bz});
   }

   /** Whether the lot has room for graves: some block two or more in from its edge. */
   static boolean roomy(List<double[]> o) {
      double[] box = Shapes.box(o);
      for (double x = Math.floor(box[0]) + 0.5; x < box[2]; x += 1.0) {
         for (double z = Math.floor(box[1]) + 0.5; z < box[3]; z += 1.0) {
            if (Shapes.inside(o, x, z) && Shapes.edge(x, z, o) >= 2.0) {
               return true;
            }
         }
      }

      return false;
   }

   /** The point of the closed outline `o` nearest `p`. */
   private static double[] nearest(List<double[]> o, double[] p) {
      double[] best = o.get(0);
      double d = Double.MAX_VALUE;
      for (int i = 0; i < o.size(); i++) {
         double[] a = o.get(i);
         double[] b = o.get((i + 1) % o.size());
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double len2 = dx * dx + dz * dz;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dz) / len2));
         double[] q = {a[0] + dx * t, a[1] + dz * t};
         double e = Fast.hypot(p[0] - q[0], p[1] - q[1]);
         if (e < d) {
            d = e;
            best = q;
         }
      }

      return best;
   }
}
