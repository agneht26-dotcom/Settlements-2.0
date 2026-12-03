/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The finger quay's two wings laid along the shore (the user's sketch of 2026-11-13: "the procedural dock platform should
 * align to the shore shape, each wing should align independantly ... the dock structure itself should be straight"):
 * either side of the straight dock house a quay as wide as the house's quay rows, on the water along the shore's own
 * line (the land smoothed first, so a block's bump does not make it wobble), and off it the fingers and slips straight
 * out the dock's way at their places across (DockSlips: so each slip keeps its width for its ship), each starting where
 * its wing's quay ends in the water there. A wing stops where the shore's band of water breaks off.
 *
 * In the dock's own frame: rows out along its way, `across` to its side (signed, as DockSlips' slips), the world cell
 * DockSlips.cellX / cellZ.
 */
public final class DockWings {
   /** A wing's quay in the column `across`: rows from..to. */
   public record Column(int across, int from, int to) {
   }

   /**
    * A finger or a slip: columns lo..hi across (lo <= hi), rows from..from + length - 1; `ok` its water deep enough for
    * its ship (a boats-only quay's: for a boat), `boat` deep enough for rowing boats (1m.45, the user's pick of
    * 2026-11-20, "Boats in shallow slips": Free TerraForged's shallow shelf, a slip too shallow for a ship takes boats).
    */
   public record Piece(int lo, int hi, int from, int length, boolean ok, boolean boat) {
   }

   /**
    * A slanting finger or slip (a wing along a slanting shore): the box from (across, row) `width` along the wing's line
    * (ua, ur) and `length` out from it (na, nr); `ok` its water deep enough.
    */
   public record Slant(double across, double row, double ua, double ur, double na, double nr, double width, double length, boolean ok) {
      /** Whether the cell at (across, row) (its middle) lies in the box. */
      public boolean contains(int a, int r) {
         double da = a + 0.5 - this.across;
         double dr = r + 0.5 - this.row;
         double t = da * this.ua + dr * this.ur;
         double n = da * this.na + dr * this.nr;
         return t >= 0.0 && t < this.width && n >= 0.0 && n < this.length;
      }
   }

   /**
    * One side's wing: its quay column by column out from the house; where its shore runs about square to the house its
    * fingers and slips straight out (ships lie in them), else (`slanted`) square to its shore (rowing boats only). The
    * user's pick of 2026-11-13, "(3) Mixed". Nearest the house first.
    */
   public record Wing(int side, List<Column> quay, List<Piece> fingers, List<Piece> slips, boolean slanted, List<Slant> slantFingers,
      List<Slant> slantSlips) {
   }

   /** A wing slanting more than this (rows a column of its water edge, fitted straight: about 25 degrees) is slanted. */
   static final double MIXED = 0.47;

   /** Rows searched for the shore's band before the house's land edge and past the fingers' ends. */
   static final int MARGIN = 24;

   private DockWings() {
   }

   /** Both wings of quay `s` whose house has its land edge on row `first` of dock `d`. */
   public static List<Wing> of(DockSlips s, WallLayout.Dock d, int first, TerrainSource terrain) {
      List<Wing> wings = new ArrayList<>();
      for (int side : new int[]{1, -1}) {
         wings.add(wing(s, d, first, side, terrain));
      }

      return wings;
   }

   private static Wing wing(DockSlips s, WallLayout.Dock d, int first, int side, TerrainSource terrain) {
      int half = s.house.half();
      int outer = half;
      for (DockSlips.Finger f : s.fingers) {
         if (f.side() == side) {
            outer = Math.max(outer, Math.max(Math.abs(f.lo()), Math.abs(f.hi())));
         }
      }

      // The window: columns k = |across| - half (0 the house's own side column, kept as land for the smoothing), rows
      // r0 .. r0 + rows - 1.
      int r0 = first - MARGIN;
      int rows = s.house.depth + s.fingerLength() + 2 * MARGIN + s.house.quayTo + 2;
      int cols = outer - half + 2;
      boolean[][] land = new boolean[rows][cols];
      for (int i = 0; i < rows; i++) {
         for (int k = 0; k < cols; k++) {
            int a = side * (half + k);
            land[i][k] = !terrain.water(DockSlips.cellX(d, r0 + i, a) + 0.5, DockSlips.cellZ(d, r0 + i, a) + 0.5);
         }
      }

      boolean[][] smooth = new boolean[rows][cols];
      for (int i = 0; i < rows; i++) {
         for (int k = 0; k < cols; k++) {
            int n = 0;
            int all = 0;
            for (int di = -1; di <= 1; di++) {
               for (int dk = -1; dk <= 1; dk++) {
                  if (i + di >= 0 && i + di < rows && k + dk >= 0 && k + dk < cols) {
                     all++;
                     n += land[i + di][k + dk] ? 1 : 0;
                  }
               }
            }

            smooth[i][k] = 2 * n > all;
         }
      }

      // Distance from the land (chamfer 3-4, about three a block) over the water.
      int[][] far = new int[rows][cols];
      for (int i = 0; i < rows; i++) {
         for (int k = 0; k < cols; k++) {
            far[i][k] = smooth[i][k] ? 0 : Integer.MAX_VALUE / 2;
         }
      }

      for (int pass = 0; pass < 2; pass++) {
         for (int n = 0; n < rows * cols; n++) {
            int i = pass == 0 ? n / cols : rows - 1 - n / cols;
            int k = pass == 0 ? n % cols : cols - 1 - n % cols;
            for (int[] o : pass == 0 ? new int[][]{{-1, -1, 4}, {-1, 0, 3}, {-1, 1, 4}, {0, -1, 3}} : new int[][]{{1, 1, 4}, {1, 0, 3}, {1, -1, 4}, {0, 1, 3}}) {
               int ii = i + o[0];
               int kk = k + o[1];
               if (ii >= 0 && ii < rows && kk >= 0 && kk < cols) {
                  far[i][k] = Math.min(far[i][k], far[ii][kk] + o[2]);
               }
            }
         }
      }

      // The band: water within the quay's width of the land, joined to the house's side (beside it, or before its land
      // edge where the shore meets the house at its corner).
      int width = s.house.quayTo - s.house.quayFrom + 1;
      boolean[][] band = new boolean[rows][cols];
      ArrayDeque<int[]> todo = new ArrayDeque<>();
      for (int i = 0; i < rows; i++) {
         int r = r0 + i;
         if (r < first + s.house.depth && inBand(far, smooth, i, 1, width)) {
            band[i][1] = true;
            todo.add(new int[]{i, 1});
         }
      }

      while (!todo.isEmpty()) {
         int[] c = todo.poll();
         for (int di = -1; di <= 1; di++) {
            for (int dk = -1; dk <= 1; dk++) {
               int i = c[0] + di;
               int k = c[1] + dk;
               if (i >= 0 && i < rows && k >= 1 && k < cols - 1 && !band[i][k] && inBand(far, smooth, i, k, width)) {
                  band[i][k] = true;
                  todo.add(new int[]{i, k});
               }
            }
         }
      }

      // Column by column out from the house, until one has no quay.
      List<Column> quay = new ArrayList<>();
      int[] to = new int[cols];
      int last = 0;
      for (int k = 1; k < cols - 1; k++) {
         int lo = -1;
         int hi = -1;
         for (int i = 0; i < rows; i++) {
            if (band[i][k]) {
               lo = lo < 0 ? i : lo;
               hi = i;
            }
         }

         if (lo < 0) {
            break;
         }

         quay.add(new Column(side * (half + k), r0 + lo, r0 + hi));
         to[k] = r0 + hi;
         last = k;
      }

      // The fingers and slips straight out from the quay's water edge; each slip only with its outer finger, and only out
      // to where the quay goes.
      List<Piece> fingers = new ArrayList<>();
      List<Piece> slips = new ArrayList<>();
      for (int n = 0; n < s.slips.size(); n++) {
         DockSlips.Slip slip = s.slips.get(n);
         DockSlips.Finger f = s.fingers.get(n);
         if (slip.side() != side) {
            continue;
         }

         int fa = Math.max(Math.abs(f.lo()), Math.abs(f.hi())) - half;
         if (fa > last) {
            break;
         }

         int sFrom = edge(to, Math.abs(slip.lo()) - half, Math.abs(slip.hi()) - half) + 1;
         int fFrom = edge(to, Math.abs(f.lo()) - half, Math.abs(f.hi()) - half) + 1;
         int deep = s.boats ? 1 : slip.width() >= DockSlips.GALLEON_SLIP ? 4 : 3;
         int wet = 0;
         int boat = 0;
         int all = 0;
         for (int r = sFrom; r < sFrom + s.fingerLength(); r++) {
            for (int a = slip.lo(); a <= slip.hi(); a++) {
               all++;
               double depth = terrain.waterDepth(DockSlips.cellX(d, r, a) + 0.5, DockSlips.cellZ(d, r, a) + 0.5);
               wet += depth >= deep ? 1 : 0;
               boat += depth >= 1.0 ? 1 : 0;
            }
         }

         slips.add(new Piece(slip.lo(), slip.hi(), sFrom, s.fingerLength(), wet >= all * DockSlips.SLIP_WET, boat >= all * DockSlips.SLIP_WET));
         fingers.add(new Piece(f.lo(), f.hi(), fFrom, f.length(), true, true));
      }

      double[] line = line(quay);
      if (line == null || Math.abs(line[0]) <= MIXED) {
         return new Wing(side, List.copyOf(quay), List.copyOf(fingers), List.copyOf(slips), false, List.of(), List.of());
      }

      // Slanting: the fingers square to the wing's line, at the straight layout's places along it, the slips between
      // them for rowing boats; the quay only out to the last finger.
      double slope = line[0];
      double len = Fast.hypot(1.0, slope);
      double ua = side / len;
      double ur = side * slope / len;
      double na = -slope / len;
      double nr = 1.0 / len;
      double aa = side * (half + 0.5);
      double ar = slope * aa + line[1];
      double along = (last + 0.5) * len;
      List<Slant> sf = new ArrayList<>();
      List<Slant> ss = new ArrayList<>();
      double end = 0.0;
      for (int n = 0; n < s.slips.size(); n++) {
         DockSlips.Slip slip = s.slips.get(n);
         DockSlips.Finger f = s.fingers.get(n);
         if (slip.side() != side) {
            continue;
         }

         double t0 = Math.min(Math.abs(slip.lo()), Math.abs(slip.hi())) - half - 0.5;
         double t1 = t0 + slip.width();
         double f1 = t1 + (f.hi() - f.lo() + 1);
         if (f1 > along) {
            break;
         }

         Slant box = new Slant(aa + ua * t0, ar + ur * t0, ua, ur, na, nr, slip.width(), s.fingerLength(), true);
         int wet = 0;
         int all = 0;
         for (int r = (int)Math.floor(box.row() - 2 * (slip.width() + s.fingerLength())); r <= box.row() + 2 * (slip.width() + s.fingerLength()); r++) {
            for (int a = (int)Math.floor(box.across() - 2 * (slip.width() + s.fingerLength())); a <= box.across() + 2 * (slip.width() + s.fingerLength()); a++) {
               if (box.contains(a, r)) {
                  all++;
                  wet += terrain.waterDepth(DockSlips.cellX(d, r, a) + 0.5, DockSlips.cellZ(d, r, a) + 0.5) >= 1.0 ? 1 : 0;
               }
            }
         }

         ss.add(new Slant(box.across(), box.row(), ua, ur, na, nr, slip.width(), s.fingerLength(), all > 0 && wet >= all * DockSlips.SLIP_WET));
         sf.add(new Slant(aa + ua * t1, ar + ur * t1, ua, ur, na, nr, f.hi() - f.lo() + 1, f.length(), true));
         end = f1;
      }

      List<Column> kept = new ArrayList<>();
      for (Column c : quay) {
         if ((Math.abs(c.across()) - half - 0.5) * len <= end + 1.0) {
            kept.add(c);
         }
      }

      return new Wing(side, List.copyOf(kept), List.of(), List.of(), true, List.copyOf(sf), List.copyOf(ss));
   }

   /** A wing's line: the rows of its quay's water edge against its columns, fitted straight (slope, base), or null. */
   static double[] line(List<Column> quay) {
      if (quay.size() < 2) {
         return null;
      }

      double sa = 0.0;
      double sr = 0.0;
      double saa = 0.0;
      double sar = 0.0;
      for (Column c : quay) {
         sa += c.across();
         sr += c.to() + 1.0;
         saa += (double)c.across() * c.across();
         sar += c.across() * (c.to() + 1.0);
      }

      int m = quay.size();
      double slope = (m * sar - sa * sr) / Math.max(1e-9, m * saa - sa * sa);
      return new double[]{slope, (sr - slope * sa) / m};
   }

   private static boolean inBand(int[][] far, boolean[][] smooth, int i, int k, int width) {
      return !smooth[i][k] && far[i][k] <= 3 * width + 1;
   }

   /** The quay's furthest row over columns k0..k1 (in either order). */
   private static int edge(int[] to, int k0, int k1) {
      int e = Integer.MIN_VALUE;
      for (int k = Math.min(k0, k1); k <= Math.max(k0, k1); k++) {
         e = Math.max(e, to[Math.min(k, to.length - 1)]);
      }

      return e;
   }
}
