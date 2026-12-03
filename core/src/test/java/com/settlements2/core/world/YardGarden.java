/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A market or town castle's kitchen garden (the user's 28th list, 0z.19, pick Q16: "a kitchen garden by the kitchen where
 * a yard fits"), laid by the export on the castle's chunk work before it becomes a template, as TemplateMend's mends. These
 * castles are solid (no court): the garden goes in the yard between the building and the curtain wall, on the biggest
 * clear stretch nearest the great kitchen: a fenced plot of crop rows on farmland with a water row down its middle (the
 * farmland kept wet), a gate on the side toward the kitchen. Clear: two yard blocks round it with nothing built on them
 * (doors, the towers' yard steps, the walls), off the way in from the gate to the castle's middle.
 */
final class YardGarden {
   /** The plot's sizes tried, fence included, the biggest first: {across x, deep z}. */
   static final int[][] SIZES = {{9, 11}, {11, 9}, {9, 9}, {7, 11}, {11, 7}, {7, 9}, {9, 7}, {7, 7}};
   /** The yard kept clear round the plot, and the headroom over a yard block (nothing standing in it). */
   static final int MARGIN = 2;
   /** The yard kept clear round the plot where none fits with MARGIN. */
   static final int NARROW = 1;
   static final int HEADROOM = 4;
   /** No plot within this of the gate, nor within this half-width of the way from the gate to the castle's middle. */
   static final double GATE_CLEAR = 14.0;
   static final double WAY_HALF = 6.0;
   private static final Set<Material> SURFACE = Set.of(Material.YARD_PAVING, Material.PAVING, Material.GRASS, Material.GRAVEL, Material.DIRT_PATH);

   private YardGarden() {
   }

   /**
    * Lays the garden on the works; `kitchen` the great kitchen's box {x0, z0, x1, z1} or null (then nearest the castle's
    * middle), `middle` the castle's middle. Returns what it did ("" when no plot fits).
    */
   static String lay(List<ChunkWork> works, List<double[]> line, double[] gate, double[] middle, int[] kitchen, Style.Climate climate) {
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
      double[] box = Shapes.box(line);
      int x0 = (int)Math.floor(box[0]);
      int z0 = (int)Math.floor(box[1]);
      int w = (int)Math.ceil(box[2]) - x0 + 1;
      int d = (int)Math.ceil(box[3]) - z0 + 1;
      // (The yard's open blocks: inside the wall, its surface bare, nothing over it.)
      boolean[] open = new boolean[w * d];
      int yard = Integer.MIN_VALUE;
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < d; j++) {
            int x = x0 + i;
            int z = z0 + j;
            Integer y = ground.get(TemplateMend.key(x, 0, z));
            if (y == null || !Shapes.inside(line, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, line) < 1.0) {
               continue;
            }
            Material onTop = at.getOrDefault(TemplateMend.key(x, y, z), top.get(TemplateMend.key(x, 0, z)));
            boolean bare = onTop != null && SURFACE.contains(onTop);
            for (int h = 1; h <= HEADROOM && bare; h++) {
               bare = !at.containsKey(TemplateMend.key(x, y + h, z));
            }
            open[i * d + j] = bare;
         }
      }
      // (The yard's level: the most common ground of its open blocks; a plot stands on it all.)
      Map<Integer, Integer> levels = new HashMap<>();
      for (int i = 0; i < w * d; i++) {
         if (open[i]) {
            levels.merge(ground.get(TemplateMend.key(x0 + i / d, 0, z0 + i % d)), 1, Integer::sum);
         }
      }
      for (Map.Entry<Integer, Integer> e : levels.entrySet()) {
         yard = yard == Integer.MIN_VALUE || e.getValue() > levels.get(yard) ? e.getKey() : yard;
      }
      double[] aim = kitchen != null ? new double[]{(kitchen[0] + kitchen[2] + 1) / 2.0, (kitchen[1] + kitchen[3] + 1) / 2.0} : middle;
      int[] best = null;
      double bestFar = Double.MAX_VALUE;
      // (With MARGIN clear round it first; where none fits, with NARROW: the yards of the towers by ring left no 11
      // blocks square open in 8 of 36 polygon castles, their band round the building 10 at most.)
      for (int margin : new int[]{MARGIN, NARROW}) {
         for (int[] size : SIZES) {
            for (int i = 0; i + size[0] <= w; i++) {
               for (int j = 0; j + size[1] <= d; j++) {
                  if (!fits(open, ground, w, d, x0, z0, i, j, size, yard, gate, middle, margin)) {
                     continue;
                  }
                  double far = Math.hypot(x0 + i + size[0] / 2.0 - aim[0], z0 + j + size[1] / 2.0 - aim[1]);
                  if (far < bestFar) {
                     bestFar = far;
                     best = new int[]{x0 + i, z0 + j, size[0], size[1]};
                  }
               }
            }
            if (best != null) {
               break;
            }
         }
         if (best != null) {
            break;
         }
      }
      if (best == null) {
         return "";
      }
      lay(best, yard, aim, climate, owner);
      return "kitchen garden " + best[2] + " x " + best[3] + " at " + best[0] + " " + best[1];
   }

   /** Whether a plot (corner i, j in the box) and its margin are open yard, all on the yard's level, off the gate's way. */
   private static boolean fits(boolean[] open, Map<Long, Integer> ground, int w, int d, int x0, int z0, int i, int j, int[] size, int yard,
      double[] gate, double[] middle, int margin) {
      for (int a = i - margin; a < i + size[0] + margin; a++) {
         for (int b = j - margin; b < j + size[1] + margin; b++) {
            if (a < 0 || b < 0 || a >= w || b >= d || !open[a * d + b]) {
               return false;
            }
            int x = x0 + a;
            int z = z0 + b;
            boolean plot = a >= i && a < i + size[0] && b >= j && b < j + size[1];
            if (plot && ground.get(TemplateMend.key(x, 0, z)) != yard) {
               return false;
            }
            if (gate != null && (Math.hypot(x + 0.5 - gate[0], z + 0.5 - gate[1]) < GATE_CLEAR
               || Shapes.segment(x + 0.5, z + 0.5, gate, middle) < WAY_HALF)) {
               return false;
            }
         }
      }
      return true;
   }

   /** The fence, its gate toward the aim, and the rows: along the plot's long side, water down the middle row. */
   private static void lay(int[] p, int y, double[] aim, Style.Climate climate, Map<Long, ChunkWork> owner) {
      int x0 = p[0];
      int z0 = p[1];
      int x1 = p[0] + p[2] - 1;
      int z1 = p[1] + p[3] - 1;
      int mx = (x0 + x1) / 2;
      int mz = (z0 + z1) / 2;
      // (The gate: the side's middle nearest the aim; WAYS 0 north, 1 east, 2 south, 3 west.)
      int[][] mids = {{mx, z0, 0}, {x1, mz, 1}, {mx, z1, 2}, {x0, mz, 3}};
      int[] gate = mids[0];
      for (int[] m : mids) {
         gate = Math.hypot(m[0] + 0.5 - aim[0], m[1] + 0.5 - aim[1]) < Math.hypot(gate[0] + 0.5 - aim[0], gate[1] + 0.5 - aim[1]) ? m : gate;
      }
      boolean rowsX = p[2] >= p[3];
      int[] crops = climate == Style.Climate.HOT ? new int[]{Material.CROP_GRAIN, Material.CROP_VINE, Material.CROP_GRAIN}
         : climate == Style.Climate.COLD ? new int[]{Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_ROOTS_A}
         : new int[]{Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C};
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            if (edge) {
               put(owner, x == gate[0] && z == gate[1] ? new ChunkWork.Block(x, y + 1, z, Material.BALCONY_GATE, Material.Shape.FULL, gate[2] % 2 == 0 ? 0 : 1)
                  : new ChunkWork.Block(x, y + 1, z, Material.FIELD_FENCE, Material.Shape.FULL, -1));
               continue;
            }
            // (Rows along the long side: the middle row water, the others crops, a kind per row.)
            int row = rowsX ? z - z0 : x - x0;
            int middle = rowsX ? mz - z0 : mx - x0;
            if (row == middle) {
               put(owner, new ChunkWork.Block(x, y, z, Material.WATER, Material.Shape.FULL, -1));
            } else {
               put(owner, new ChunkWork.Block(x, y, z, Material.FARMLAND, Material.Shape.FULL, -1));
               put(owner, new ChunkWork.Block(x, y + 1, z, Material.CROP, Material.Shape.FULL, crops[Math.abs(row - middle) % crops.length]));
            }
         }
      }
   }

   private static void put(Map<Long, ChunkWork> owner, ChunkWork.Block b) {
      owner.get(TemplateMend.key(b.x(), 0, b.z())).blocks.add(b);
   }

   private static boolean mine(ChunkWork w, int x, int z) {
      return Math.floorDiv(x, 16) == w.chunkX && Math.floorDiv(z, 16) == w.chunkZ;
   }
}
