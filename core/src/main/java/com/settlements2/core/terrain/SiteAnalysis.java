/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import com.settlements2.core.Fast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * What a site's land is like, sampled on a square grid round a centre: heights, slope, water (sea, lakes, rivers with
 * their centre lines and widths), contour lines and peaks. The planner reads its shapes from here (PLAN §7.1).
 */
public final class SiteAnalysis {
   public enum WaterKind {
      NONE,
      SEA,
      LAKE,
      RIVER
   }

   /** A peak: where it is, how high, and how far it stands above the land that joins it to anything higher. */
   public record Peak(double x, double z, double height, double prominence) {
   }

   /** A river's centre line (block coordinates) with its width at each point. */
   public record River(List<double[]> line, List<Double> widths) {
   }

   public final double minX;
   public final double minZ;
   public final double step;
   public final int n;
   public final double[] height;
   public final double[] slope;
   public final WaterKind[] water;
   /** Distance (blocks) to the nearest land cell, for water cells; to the nearest water cell, for land cells. */
   public final double[] shoreDistance;
   public final List<River> rivers = new ArrayList<>();
   public final List<Peak> peaks = new ArrayList<>();
   public final int seaLevel;

   private SiteAnalysis(double minX, double minZ, double step, int n, int seaLevel) {
      this.minX = minX;
      this.minZ = minZ;
      this.step = step;
      this.n = n;
      this.seaLevel = seaLevel;
      this.height = new double[n * n];
      this.slope = new double[n * n];
      this.water = new WaterKind[n * n];
      this.shoreDistance = new double[n * n];
   }

   public double x(int i) {
      return this.minX + i * this.step;
   }

   public double z(int j) {
      return this.minZ + j * this.step;
   }

   public int index(int i, int j) {
      return i * this.n + j;
   }

   /** Samples a square of half-size `reach` round (cx, cz) every `step` blocks. */
   public static SiteAnalysis of(TerrainSource terrain, double cx, double cz, double reach, double step) {
      int n = (int)Math.ceil(reach * 2.0 / step) + 1;
      SiteAnalysis a = new SiteAnalysis(cx - reach, cz - reach, step, n, terrain.seaLevel());
      boolean[] wet = new boolean[n * n];
      for (int i = 0; i < n; i++) {
         for (int j = 0; j < n; j++) {
            int k = a.index(i, j);
            a.height[k] = terrain.height(a.x(i), a.z(j));
            wet[k] = terrain.water(a.x(i), a.z(j));
         }
      }

      for (int i = 0; i < n; i++) {
         for (int j = 0; j < n; j++) {
            int i0 = Math.max(0, i - 1);
            int i1 = Math.min(n - 1, i + 1);
            int j0 = Math.max(0, j - 1);
            int j1 = Math.min(n - 1, j + 1);
            double dx = (a.height[a.index(i1, j)] - a.height[a.index(i0, j)]) / ((i1 - i0) * step);
            double dz = (a.height[a.index(i, j1)] - a.height[a.index(i, j0)]) / ((j1 - j0) * step);
            a.slope[a.index(i, j)] = Math.sqrt(dx * dx + dz * dz);
         }
      }

      a.classifyWater(wet);
      a.shoreDistances(wet);
      a.findRivers();
      a.findPeaks();
      return a;
   }

   /**
    * Water bodies by connected component: one touching the edge of the sampled square and big is the sea; a long thin
    * one (its area small for its length) is a river; the rest are lakes.
    */
   private void classifyWater(boolean[] wet) {
      int[] comp = new int[this.n * this.n];
      java.util.Arrays.fill(comp, -1);
      java.util.Arrays.fill(this.water, WaterKind.NONE);
      int next = 0;
      for (int start = 0; start < wet.length; start++) {
         if (!wet[start] || comp[start] >= 0) {
            continue;
         }

         List<Integer> cells = new ArrayList<>();
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         queue.add(start);
         comp[start] = next;
         boolean edge = false;
         int minI = Integer.MAX_VALUE;
         int maxI = Integer.MIN_VALUE;
         int minJ = Integer.MAX_VALUE;
         int maxJ = Integer.MIN_VALUE;
         while (!queue.isEmpty()) {
            int k = queue.poll();
            cells.add(k);
            int i = k / this.n;
            int j = k % this.n;
            edge |= i == 0 || j == 0 || i == this.n - 1 || j == this.n - 1;
            minI = Math.min(minI, i);
            maxI = Math.max(maxI, i);
            minJ = Math.min(minJ, j);
            maxJ = Math.max(maxJ, j);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int a = i + d[0];
               int b = j + d[1];
               if (a >= 0 && b >= 0 && a < this.n && b < this.n && wet[this.index(a, b)] && comp[this.index(a, b)] < 0) {
                  comp[this.index(a, b)] = next;
                  queue.add(this.index(a, b));
               }
            }
         }

         // Mean width = area / length, with the length taken as the box's diagonal: a river is long and thin.
         double length = Fast.hypot(maxI - minI + 1, maxJ - minJ + 1);
         double meanWidth = cells.size() / length;
         WaterKind kind;
         if (meanWidth < Math.max(3.0, length * 0.18) && length > 12) {
            kind = WaterKind.RIVER;
         } else if (edge && cells.size() > this.n * this.n * 0.04) {
            kind = WaterKind.SEA;
         } else {
            kind = WaterKind.LAKE;
         }

         for (int k : cells) {
            this.water[k] = kind;
         }

         next++;
      }
   }

   /** Breadth-first distances (in blocks) from every cell to the nearest cell of the other kind (water or land). */
   private void shoreDistances(boolean[] wet) {
      double[] toWater = this.distanceTo(wet);
      boolean[] dry = new boolean[wet.length];
      for (int k = 0; k < wet.length; k++) {
         dry[k] = !wet[k];
      }

      double[] toLand = this.distanceTo(dry);
      for (int k = 0; k < wet.length; k++) {
         this.shoreDistance[k] = wet[k] ? toLand[k] : toWater[k];
      }
   }

   /** Chamfer distance (blocks) to the nearest cell where `target` is true. */
   private double[] distanceTo(boolean[] target) {
      int n = this.n;
      double[] d = new double[n * n];
      double inf = 1e9;
      for (int k = 0; k < d.length; k++) {
         d[k] = target[k] ? 0.0 : inf;
      }

      double s = this.step;
      double diag = this.step * Math.sqrt(2.0);
      for (int i = 0; i < n; i++) {
         for (int j = 0; j < n; j++) {
            int k = this.index(i, j);
            if (i > 0) {
               d[k] = Math.min(d[k], d[this.index(i - 1, j)] + s);
            }

            if (j > 0) {
               d[k] = Math.min(d[k], d[this.index(i, j - 1)] + s);
            }

            if (i > 0 && j > 0) {
               d[k] = Math.min(d[k], d[this.index(i - 1, j - 1)] + diag);
            }

            if (i > 0 && j < n - 1) {
               d[k] = Math.min(d[k], d[this.index(i - 1, j + 1)] + diag);
            }
         }
      }

      for (int i = n - 1; i >= 0; i--) {
         for (int j = n - 1; j >= 0; j--) {
            int k = this.index(i, j);
            if (i < n - 1) {
               d[k] = Math.min(d[k], d[this.index(i + 1, j)] + s);
            }

            if (j < n - 1) {
               d[k] = Math.min(d[k], d[this.index(i, j + 1)] + s);
            }

            if (i < n - 1 && j < n - 1) {
               d[k] = Math.min(d[k], d[this.index(i + 1, j + 1)] + diag);
            }

            if (i < n - 1 && j > 0) {
               d[k] = Math.min(d[k], d[this.index(i + 1, j - 1)] + diag);
            }
         }
      }

      return d;
   }

   /**
    * River centre lines: the river cells thinned to a one-cell skeleton (Zhang-Suen), traced from end to end into
    * lines (short side twigs dropped). Width at each point = twice the distance to the bank.
    */
   private void findRivers() {
      int n = this.n;
      boolean[] skel = new boolean[n * n];
      for (int k = 0; k < skel.length; k++) {
         skel[k] = this.water[k] == WaterKind.RIVER;
      }

      thin(skel, n);
      boolean[] used = new boolean[n * n];
      // Trace from the ends (cells with one neighbour) first, then whatever loops are left.
      for (int pass = 0; pass < 2; pass++) {
         for (int start = 0; start < skel.length; start++) {
            if (!skel[start] || used[start] || pass == 0 && this.neighbours(skel, start) != 1) {
               continue;
            }

            List<Integer> chain = this.trace(start, skel, used);
            if (chain.size() * this.step < 32.0) {
               continue;
            }

            List<double[]> line = new ArrayList<>();
            List<Double> widths = new ArrayList<>();
            for (int k : chain) {
               line.add(new double[]{this.x(k / n), this.z(k % n)});
               widths.add(this.shoreDistance[k] * 2.0);
            }

            this.rivers.add(new River(line, widths));
         }
      }

      this.rivers.sort((a, b) -> Integer.compare(b.line().size(), a.line().size()));
   }

   private int neighbours(boolean[] skel, int k) {
      int i = k / this.n;
      int j = k % this.n;
      int c = 0;
      for (int di = -1; di <= 1; di++) {
         for (int dj = -1; dj <= 1; dj++) {
            int a = i + di;
            int b = j + dj;
            if ((di != 0 || dj != 0) && a >= 0 && b >= 0 && a < this.n && b < this.n && skel[this.index(a, b)]) {
               c++;
            }
         }
      }

      return c;
   }

   /** Follows the skeleton from `start` while there is an unused neighbour (straight neighbours preferred). */
   private List<Integer> trace(int start, boolean[] skel, boolean[] used) {
      List<Integer> out = new ArrayList<>();
      int k = start;
      while (k >= 0) {
         used[k] = true;
         out.add(k);
         int i = k / this.n;
         int j = k % this.n;
         int next = -1;
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            int a = i + d[0];
            int b = j + d[1];
            if (a >= 0 && b >= 0 && a < this.n && b < this.n && skel[this.index(a, b)] && !used[this.index(a, b)]) {
               next = this.index(a, b);
               break;
            }
         }

         k = next;
      }

      return out;
   }

   /** Zhang-Suen thinning of a binary image to a one-cell-wide skeleton. */
   static void thin(boolean[] img, int n) {
      boolean changed = true;
      List<Integer> remove = new ArrayList<>();
      while (changed) {
         changed = false;
         for (int step = 0; step < 2; step++) {
            remove.clear();
            for (int i = 1; i < n - 1; i++) {
               for (int j = 1; j < n - 1; j++) {
                  if (!img[i * n + j]) {
                     continue;
                  }

                  // Neighbours P2..P9 clockwise from north (i-1 is "north").
                  boolean[] p = {
                     img[(i - 1) * n + j], img[(i - 1) * n + j + 1], img[i * n + j + 1], img[(i + 1) * n + j + 1],
                     img[(i + 1) * n + j], img[(i + 1) * n + j - 1], img[i * n + j - 1], img[(i - 1) * n + j - 1]
                  };
                  int b = 0;
                  int a = 0;
                  for (int q = 0; q < 8; q++) {
                     b += p[q] ? 1 : 0;
                     a += !p[q] && p[(q + 1) % 8] ? 1 : 0;
                  }

                  if (b < 2 || b > 6 || a != 1) {
                     continue;
                  }

                  boolean c1 = step == 0 ? !(p[0] && p[2] && p[4]) : !(p[0] && p[2] && p[6]);
                  boolean c2 = step == 0 ? !(p[2] && p[4] && p[6]) : !(p[0] && p[4] && p[6]);
                  if (c1 && c2) {
                     remove.add(i * n + j);
                  }
               }
            }

            for (int k : remove) {
               img[k] = false;
            }

            changed |= !remove.isEmpty();
         }
      }
   }

   /**
    * Peaks: the highest land within 64 blocks that also stands at least 12 blocks above the lowest land within 240
    * blocks (so broad hills count, not only sharp tops). Prominence here is that relief.
    */
   private void findPeaks() {
      int near = Math.max(2, (int)Math.round(64.0 / this.step));
      int far = Math.max(near + 1, (int)Math.round(240.0 / this.step));
      for (int i = 0; i < this.n; i++) {
         for (int j = 0; j < this.n; j++) {
            int k = this.index(i, j);
            if (this.water[k] != WaterKind.NONE) {
               continue;
            }

            double h = this.height[k];
            boolean top = true;
            for (int a = Math.max(0, i - near); a <= Math.min(this.n - 1, i + near) && top; a++) {
               for (int b = Math.max(0, j - near); b <= Math.min(this.n - 1, j + near); b++) {
                  double o = this.height[this.index(a, b)];
                  // Ties broken by index, so a flat top gives one peak.
                  if (o > h || o == h && this.index(a, b) < k) {
                     top = false;
                     break;
                  }
               }
            }

            if (!top) {
               continue;
            }

            double low = h;
            for (int a = Math.max(0, i - far); a <= Math.min(this.n - 1, i + far); a += 2) {
               for (int b = Math.max(0, j - far); b <= Math.min(this.n - 1, j + far); b += 2) {
                  low = Math.min(low, this.height[this.index(a, b)]);
               }
            }

            if (h - low >= 12.0) {
               this.peaks.add(new Peak(this.x(i), this.z(j), h, h - low));
            }
         }
      }

      this.peaks.sort((a, b) -> Double.compare(b.prominence(), a.prominence()));
   }

   public WaterKind waterAt(double x, double z) {
      int i = (int)Math.round((x - this.minX) / this.step);
      int j = (int)Math.round((z - this.minZ) / this.step);
      if (i < 0 || j < 0 || i >= this.n || j >= this.n) {
         return WaterKind.NONE;
      }

      return this.water[this.index(i, j)];
   }

   /** Blocks to the nearest water (on land) or to the nearest land (in water); far outside the sampled square, 0. */
   public double shoreAt(double x, double z) {
      int i = Math.max(0, Math.min(this.n - 1, (int)Math.round((x - this.minX) / this.step)));
      int j = Math.max(0, Math.min(this.n - 1, (int)Math.round((z - this.minZ) / this.step)));
      return this.shoreDistance[this.index(i, j)];
   }

   public double heightAt(double x, double z) {
      int i = Math.max(0, Math.min(this.n - 1, (int)Math.round((x - this.minX) / this.step)));
      int j = Math.max(0, Math.min(this.n - 1, (int)Math.round((z - this.minZ) / this.step)));
      return this.height[this.index(i, j)];
   }
}
