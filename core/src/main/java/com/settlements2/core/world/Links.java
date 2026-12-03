/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Bridges to the town's parts across water (user, 2026-10-13: "wards generated on the other shore need a bridge
 * connecting them"): the land of the ground plan is split into pieces by water; every piece with town on it (lots or
 * streets) that is not the main one is joined to the town already joined by a street across the narrowest water
 * between their town (at most 64 blocks of water, which {@link StreetLayout} bridges). Pieces nearest the main town
 * are joined first, so a far piece can join through a nearer one.
 */
final class Links {
   /** The most water a link may cross (a bridge's limit). */
   private static final double MAX_WATER = 64.0;
   /** The longest link (blocks). */
   private static final double MAX_LINK = 96.0;
   /**
    * The longest link from any of a piece's town to any of the town joined, where none of its town by the water can be
    * joined (its bank fields or open ground, its buildings back from it): the user's 34th list, 1f.15, "river settlement
    * should always build atleast 1 big bridge, ... river split settlements with only 1 or 2 structures on the other
    * shore, so theres no way to get there". Such pieces were never joined.
    */
   private static final double MAX_INLAND = 160.0;
   /** Pieces with less town than this many cells are left alone. */
   private static final int MIN_TOWN = 12;

   private Links() {
   }

   static List<List<double[]>> find(GroundPlan g, TerrainSource terrain) {
      int nx = g.nx;
      int nz = g.nz;
      int[] piece = new int[nx * nz];
      Arrays.fill(piece, -1);
      List<int[]> towns = new ArrayList<>(); // per piece: its town cells near water (shore town), then its town count
      List<Integer> townCount = new ArrayList<>();
      List<int[]> alls = new ArrayList<>(); // per piece: all its town cells
      int pieces = 0;
      ArrayDeque<Integer> queue = new ArrayDeque<>();
      for (int s = 0; s < nx * nz; s++) {
         if (piece[s] >= 0 || g.cellKind(s / nz, s % nz) == GroundPlan.WATER) {
            continue;
         }

         int id = pieces++;
         piece[s] = id;
         queue.add(s);
         int count = 0;
         List<Integer> shore = new ArrayList<>();
         List<Integer> all = new ArrayList<>();
         while (!queue.isEmpty()) {
            int c = queue.poll();
            int i = c / nz;
            int j = c % nz;
            byte k = g.cellKind(i, j);
            if (k == GroundPlan.STREET || k == GroundPlan.LOT) {
               count++;
               all.add(c);
               if (nearWater(g, i, j, 4)) {
                  shore.add(c);
               }
            }

            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int a = i + d[0];
               int b = j + d[1];
               if (a >= 0 && b >= 0 && a < nx && b < nz && piece[a * nz + b] < 0 && g.cellKind(a, b) != GroundPlan.WATER) {
                  piece[a * nz + b] = id;
                  queue.add(a * nz + b);
               }
            }
         }

         towns.add(thin(shore, 500));
         alls.add(thin(all, 400));
         townCount.add(count);
      }

      List<List<double[]>> links = new ArrayList<>();
      int main = -1;
      for (int p = 0; p < pieces; p++) {
         if (townCount.get(p) > 0 && (main < 0 || townCount.get(p) > townCount.get(main))) {
            main = p;
         }
      }

      if (main < 0) {
         return links;
      }

      boolean[] joined = new boolean[pieces];
      joined[main] = true;
      List<Integer> joinedShore = new ArrayList<>();
      List<Integer> joinedAll = new ArrayList<>();
      for (int c : towns.get(main)) {
         joinedShore.add(c);
      }

      for (int c : alls.get(main)) {
         joinedAll.add(c);
      }

      // (By the shores' town first, as before; where no piece is left joinable so, by all of it, 1f.15.)
      boolean inland = false;
      while (true) {
         // The nearest piece not yet joined, by the shortest link that crosses no more water than a bridge can.
         int bestPiece = -1;
         int[] bestPair = null;
         double bestLength = Double.MAX_VALUE;
         for (int p = 0; p < pieces; p++) {
            if (joined[p] || townCount.get(p) < MIN_TOWN) {
               continue;
            }

            // Candidate links no longer than MAX_LINK (MAX_INLAND inland), shortest first; the first that crosses little
            // enough water.
            List<double[]> pairs = new ArrayList<>();
            for (int a : inland ? alls.get(p) : towns.get(p)) {
               for (int b : inland ? joinedAll : joinedShore) {
                  double len = dist(g, a, b);
                  if (len <= (inland ? MAX_INLAND : MAX_LINK) && len < bestLength) {
                     pairs.add(new double[]{len, a, b});
                  }
               }
            }

            pairs.sort((u, v) -> Double.compare(u[0], v[0]));
            for (double[] pair : pairs) {
               if (pair[0] >= bestLength) {
                  break;
               }

               if (water(g, terrain, (int)pair[1], (int)pair[2]) <= MAX_WATER) {
                  bestLength = pair[0];
                  bestPair = new int[]{(int)pair[1], (int)pair[2]};
                  bestPiece = p;
                  break;
               }
            }
         }

         if (bestPiece < 0 && !inland) {
            inland = true;
            continue;
         }

         if (bestPiece < 0) {
            return links;
         }

         inland = false;

         // Each end three blocks back onto its own bank, so the street starts and ends on land.
         double[] a = point(g, bestPair[0]);
         double[] b = point(g, bestPair[1]);
         double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
         double ux = (b[0] - a[0]) / len;
         double uz = (b[1] - a[1]) / len;
         links.add(List.of(new double[]{a[0] - ux * 3.0, a[1] - uz * 3.0}, new double[]{b[0] + ux * 3.0, b[1] + uz * 3.0}));
         joined[bestPiece] = true;
         for (int c : towns.get(bestPiece)) {
            joinedShore.add(c);
         }

         for (int c : alls.get(bestPiece)) {
            joinedAll.add(c);
         }
      }
   }

   private static boolean nearWater(GroundPlan g, int i, int j, int r) {
      for (int a = Math.max(0, i - r); a <= Math.min(g.nx - 1, i + r); a++) {
         for (int b = Math.max(0, j - r); b <= Math.min(g.nz - 1, j + r); b++) {
            if (g.cellKind(a, b) == GroundPlan.WATER) {
               return true;
            }
         }
      }

      return false;
   }

   /** At most `max` of the cells, evenly picked. */
   private static int[] thin(List<Integer> cells, int max) {
      int step = Math.max(1, (cells.size() + max - 1) / max);
      int[] out = new int[(cells.size() + step - 1) / step];
      for (int k = 0; k < out.length; k++) {
         out[k] = cells.get(k * step);
      }

      return out;
   }

   private static double[] point(GroundPlan g, int c) {
      return new double[]{g.minX + (c / g.nz) * GroundPlan.STEP, g.minZ + (c % g.nz) * GroundPlan.STEP};
   }

   private static double dist(GroundPlan g, int a, int b) {
      return Fast.hypot((a / g.nz - b / g.nz) * (double)GroundPlan.STEP, (a % g.nz - b % g.nz) * (double)GroundPlan.STEP);
   }

   /** Blocks of water the straight line from a to b crosses. */
   private static double water(GroundPlan g, TerrainSource terrain, int a, int b) {
      double[] p = point(g, a);
      double[] q = point(g, b);
      double len = Fast.hypot(q[0] - p[0], q[1] - p[1]);
      int n = Math.max(1, (int)Math.ceil(len));
      int wet = 0;
      for (int k = 0; k <= n; k++) {
         double t = (double)k / n;
         if (terrain.water(p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t)) {
            wet++;
         }
      }

      return wet * len / n;
   }
}
