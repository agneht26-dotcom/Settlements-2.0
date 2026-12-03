/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.locationtech.jts.algorithm.construct.MaximumInscribedCircle;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;

/**
 * How a market square's stalls stand (2026-11-16, the market square redone from the user's Gemini pictures, docs/references/
 * gemini/market-square): in rows that make aisles, two rows back to back with a narrow alley between them, the next pair
 * across a wide aisle that the fronts of both look onto; the square's middle left for a fountain with a walk round it;
 * a strip along the house fronts kept clear for the edging, a lane round the square and the streets' mouths (no
 * livestock pen since 2026-11-16, the user's word). Worked out in whole blocks, from the square's outline alone.
 * The same functions give the front of a pad (see {@link #rect}) back to the builder.
 */
public final class MarketLayout {
   private MarketLayout() {
   }

   /** A stall's pad: this many blocks each way (the stall templates are 8 x 8 at most, front north). */
   public static final int PAD = 8;
   /** The walk between two stalls side by side, and the alley between two rows back to back (the least a pad is kept from another). */
   public static final int SIDE_GAP = 3;
   public static final int BACK_GAP = 3;
   /** The aisle between two rows facing each other. */
   public static final int AISLE = 6;
   /** The strip kept clear inside the square's outline: the edging course and the lane round the square (blocks). */
   public static final int EDGE = 4;
   /** How far before a stall's front the walk is kept (blocks). */
   public static final int FRONT_WALK = 3;
   /** A group of this many stalls side by side, then a wider cross walk. */
   static final int GROUP = 3;
   static final int CROSS_GAP = 6;
   /** Half the side of the centrepiece's box, its walk round it included (a fountain 11 wide, a well-house 9 wide). */
   public static final int HALF_BIG = 9;
   public static final int HALF_SMALL = 8;
   /** Fewer stalls than this and the square keeps the old single row round its edge. */
   public static final int MIN_PADS = 3;
   /** Fewer stalls than this in rows and the single row round the edge is tried too (OpenSpaces.stalls), the more kept. */
   public static final int FEW_PADS = 5;
   /** What a centrepiece is worth, in stalls, when the layout chooses (lay). */
   static final int CENTRE_WORTH = 12;

   private static final GeometryFactory F = new GeometryFactory();

   /** A stall's pad: its north-west corner and the way its front faces (0 north, 1 east, 2 south, 3 west). */
   public record Pad(int x, int z, int front) {
   }

   /** The square's layout: the stalls (the nearest the middle first), the middle {x, z} and its box's half side (0: none). */
   public record Result(List<Pad> pads, int[] centre, int half) {
   }

   /**
    * A pad's four corners, the one its front is named by first, then clockwise (north-west, north-east, south-east,
    * south-west turned by the front): the planner's polygon carries its front in its vertex order, and {@link #front}
    * reads it back, so no other record has to.
    */
   public static double[][] rect(double x0, double z0, double x1, double z1, int front) {
      double[][] c = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
      double[][] out = new double[4][];
      for (int i = 0; i < 4; i++) {
         out[i] = c[(i + front) % 4];
      }

      return out;
   }

   /** The front a pad's corners name (see {@link #rect}), or -1 when they do not name one. */
   public static int front(List<double[]> pad) {
      if (pad.size() != 4) {
         return -1;
      }

      double mx = 0.0;
      double mz = 0.0;
      for (double[] v : pad) {
         mx += v[0] / 4.0;
         mz += v[1] / 4.0;
      }

      int[] at = new int[4];
      for (int i = 0; i < 4; i++) {
         double dx = pad.get(i)[0] - mx;
         double dz = pad.get(i)[1] - mz;
         if (Math.abs(dx) < 1e-6 || Math.abs(dz) < 1e-6) {
            return -1;
         }

         at[i] = dx < 0 ? (dz < 0 ? 0 : 3) : (dz < 0 ? 1 : 2);
      }

      for (int i = 1; i < 4; i++) {
         if (at[i] != (at[0] + i) % 4) {
            return -1;
         }
      }

      return at[0];
   }

   /** The unit step of a front: {dx, dz}. */
   public static int[] step(int front) {
      return switch (front) {
         case 0 -> new int[]{0, -1};
         case 1 -> new int[]{1, 0};
         case 2 -> new int[]{0, 1};
         default -> new int[]{-1, 0};
      };
   }

   /** The square's polygon from its outline in blocks; null when it is none. */
   public static Polygon polygon(List<double[]> outline) {
      if (outline == null || outline.size() < 3) {
         return null;
      }

      Coordinate[] c = new Coordinate[outline.size() + 1];
      for (int i = 0; i < outline.size(); i++) {
         c[i] = new Coordinate(outline.get(i)[0], outline.get(i)[1]);
      }

      c[outline.size()] = new Coordinate(c[0]);
      try {
         Geometry g = F.createPolygon(c);
         if (!g.isValid()) {
            g = g.buffer(0.0);
         }

         if (g instanceof Polygon p && !p.isEmpty()) {
            return p;
         }

         if (g instanceof org.locationtech.jts.geom.MultiPolygon mp && !mp.isEmpty()) {
            Polygon best = null;
            for (int i = 0; i < mp.getNumGeometries(); i++) {
               Polygon q = (Polygon)mp.getGeometryN(i);
               if (best == null || q.getArea() > best.getArea()) {
                  best = q;
               }
            }

            return best;
         }
      } catch (IllegalArgumentException e) {
         return null;
      }

      return null;
   }

   /** An axis box x0..x1 by z0..z1 (blocks, the far sides open) as a JTS box. */
   public static Geometry box(double x0, double z0, double x1, double z1) {
      return F.createPolygon(new Coordinate[]{new Coordinate(x0, z0), new Coordinate(x1, z0), new Coordinate(x1, z1), new Coordinate(x0, z1), new Coordinate(x0, z0)});
   }

   /** The pad's front strip: FRONT_WALK deep, as wide as the pad, before its front. */
   public static Geometry strip(int x, int z, int front) {
      return switch (front) {
         case 0 -> box(x, z - FRONT_WALK, x + PAD, z);
         case 1 -> box(x + PAD, z, x + PAD + FRONT_WALK, z + PAD);
         case 2 -> box(x, z + PAD, x + PAD, z + PAD + FRONT_WALK);
         default -> box(x - FRONT_WALK, z, x, z + PAD);
      };
   }

   /**
    * A grid of whole blocks over the square's box, each cell on or off, with sums over any box in a step (a summed-area
    * table), so that a pad is tried in a constant time: its cells all on, none blocked.
    */
   private static final class Mask {
      final int x0;
      final int z0;
      final int w;
      final int d;
      final int[] p;

      Mask(int x0, int z0, int w, int d, boolean[][] on) {
         this.x0 = x0;
         this.z0 = z0;
         this.w = w;
         this.d = d;
         this.p = new int[(w + 1) * (d + 1)];
         for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
               this.p[(x + 1) * (d + 1) + z + 1] = (on[x][z] ? 1 : 0) + this.p[x * (d + 1) + z + 1] + this.p[(x + 1) * (d + 1) + z] - this.p[x * (d + 1) + z];
            }
         }
      }

      /** The cells on in the box x, z, bw by bd (world blocks); cells off the grid count as off. */
      int sum(int x, int z, int bw, int bd) {
         int ax = Math.max(0, x - this.x0);
         int az = Math.max(0, z - this.z0);
         int bx = Math.min(this.w, x - this.x0 + bw);
         int bz = Math.min(this.d, z - this.z0 + bd);
         if (bx <= ax || bz <= az) {
            return 0;
         }

         return this.p[bx * (this.d + 1) + bz] - this.p[ax * (this.d + 1) + bz] - this.p[bx * (this.d + 1) + az] + this.p[ax * (this.d + 1) + az];
      }

      boolean all(int x, int z, int bw, int bd) {
         return this.sum(x, z, bw, bd) == bw * bd;
      }

      boolean none(int x, int z, int bw, int bd) {
         return this.sum(x, z, bw, bd) == 0;
      }
   }

   /** The cells (unit squares) of the box that lie inside the geometry. */
   private static Mask cover(Geometry g, Envelope env) {
      int x0 = (int)Math.floor(env.getMinX());
      int z0 = (int)Math.floor(env.getMinY());
      int w = (int)Math.ceil(env.getMaxX()) - x0;
      int d = (int)Math.ceil(env.getMaxY()) - z0;
      PreparedGeometry pg = PreparedGeometryFactory.prepare(g);
      boolean[][] on = new boolean[w][d];
      for (int x = 0; x < w; x++) {
         for (int z = 0; z < d; z++) {
            on[x][z] = pg.covers(box(x0 + x, z0 + z, x0 + x + 1, z0 + z + 1));
         }
      }

      return new Mask(x0, z0, w, d, on);
   }

   /** A mask of the boxes (x0, z0, x1, z1 in world blocks, the far sides open): the cells inside any of them. */
   private static Mask boxes(Envelope env, List<int[]> list) {
      int x0 = (int)Math.floor(env.getMinX());
      int z0 = (int)Math.floor(env.getMinY());
      int w = (int)Math.ceil(env.getMaxX()) - x0;
      int d = (int)Math.ceil(env.getMaxY()) - z0;
      boolean[][] on = new boolean[w][d];
      for (int[] b : list) {
         for (int x = Math.max(b[0], x0); x < Math.min(b[2], x0 + w); x++) {
            for (int z = Math.max(b[1], z0); z < Math.min(b[3], z0 + d); z++) {
               on[x - x0][z - z0] = true;
            }
         }
      }

      return new Mask(x0, z0, w, d, on);
   }

   /** The layout of the square with this outline (blocks), or one with no pads when nothing fits. */
   public static Result lay(List<double[]> outline) {
      Polygon sq = polygon(outline);
      Result none = new Result(List.of(), null, 0);
      if (sq == null) {
         return none;
      }

      Geometry field = sq.buffer(-EDGE);
      if (field.isEmpty() || field.getArea() < 2.0 * PAD * PAD) {
         return none;
      }

      Envelope env = sq.getEnvelopeInternal();
      Mask inField = cover(field, env);
      Mask inSquare = cover(sq, env);
      int[] mid = middle(field);
      // (A centrepiece is worth a few stalls: the choice with the best score, stalls counted one each, the centrepiece
      // CENTRE_WORTH. A square with no room for one has stalls and nothing else.)
      Result best = none;
      int bestScore = -1;
      for (int half : new int[]{HALF_BIG, HALF_SMALL, 0}) {
         int[] c = mid;
         int[] centre = null;
         if (half > 0) {
            c = fit(inField, half, mid);
            if (c == null) {
               continue;
            }

            centre = new int[]{c[0] - half, c[1] - half, c[0] + half, c[1] + half};
         }

         List<int[]> taken = new ArrayList<>();
         if (centre != null) {
            taken.add(centre);
         }

         List<Pad> pads = rows(inSquare, inField, boxes(env, taken), c, env);
         if (pads.size() < MIN_PADS) {
            continue;
         }

         int score = pads.size() + (half > 0 ? CENTRE_WORTH : 0);
         if (score > bestScore) {
            bestScore = score;
            best = new Result(pads, half > 0 ? c : null, half);
         }
      }

      return best;
   }

   /** The square's middle (whole blocks): its field's centre of mass, or its widest point when that lies outside. */
   private static int[] middle(Geometry field) {
      Coordinate m = field.getCentroid().getCoordinate();
      Geometry core = field.buffer(-HALF_SMALL);
      if (core.isEmpty() || !core.contains(F.createPoint(m))) {
         m = MaximumInscribedCircle.getCenter(field, 0.5).getCoordinate();
      }

      return new int[]{(int)Math.round(m.x), (int)Math.round(m.y)};
   }

   /** How far (blocks) the centrepiece may be moved off the square's middle to fit. */
   static final int FIT_REACH = 12;

   /** The nearest whole-block point to `from` (within FIT_REACH) where a box of this half side lies inside the field, or null. */
   private static int[] fit(Mask field, int half, int[] from) {
      int[] best = null;
      double near = Double.MAX_VALUE;
      for (int dx = -FIT_REACH; dx <= FIT_REACH; dx++) {
         for (int dz = -FIT_REACH; dz <= FIT_REACH; dz++) {
            double d = Fast.hypot(dx, dz);
            if (d < near && field.all(from[0] + dx - half, from[1] + dz - half, 2 * half, 2 * half)) {
               near = d;
               best = new int[]{from[0] + dx, from[1] + dz};
            }
         }
      }

      return best;
   }

   /** The rows: every phase of the lattice, both ways, the one that keeps the most stalls (the first on a tie, the symmetric phases first). */
   private static List<Pad> rows(Mask square, Mask field, Mask blocked, int[] c, Envelope env) {
      int periodAcross = 2 * PAD + BACK_GAP + AISLE;
      int periodAlong = GROUP * (PAD + SIDE_GAP) - SIDE_GAP + CROSS_GAP;
      List<Pad> best = new ArrayList<>();
      for (int way = 0; way < 2; way++) {
         // (way 0: rows along x, fronts north and south; way 1: rows along z, fronts west and east.)
         int cAlong = way == 0 ? c[0] : c[1];
         int cAcross = way == 0 ? c[1] : c[0];
         // The symmetric phases: the middle in the middle of an aisle, and in the middle of a cross walk.
         int acrossSym = Math.floorMod(cAcross + AISLE / 2, periodAcross);
         int alongSym = Math.floorMod(cAlong - (GROUP * (PAD + SIDE_GAP) - SIDE_GAP + CROSS_GAP / 2), periodAlong);
         for (int da = 0; da < periodAcross; da++) {
            int across = Math.floorMod(acrossSym + (da % 2 == 0 ? da / 2 : -(da + 1) / 2), periodAcross);
            for (int dl = 0; dl < periodAlong; dl++) {
               int along = Math.floorMod(alongSym + (dl % 2 == 0 ? dl / 2 : -(dl + 1) / 2), periodAlong);
               List<Pad> got = lattice(way, along, across, field, square, blocked, env);
               if (got.size() > best.size()) {
                  best = got;
               }
            }
         }
      }

      int cx = c[0];
      int cz = c[1];
      List<Pad> sorted = new ArrayList<>(best);
      sorted.sort(Comparator.comparingDouble((Pad p) -> Fast.hypot(p.x() + PAD / 2.0 - cx, p.z() + PAD / 2.0 - cz)).thenComparingInt(Pad::x).thenComparingInt(Pad::z));
      return sorted;
   }

   /** One phase of one way's lattice: the pads in the field, off the centrepiece, their fronts' walks in the square. */
   private static List<Pad> lattice(int way, int along, int across, Mask field, Mask square, Mask blocked, Envelope env) {
      List<Pad> got = new ArrayList<>();
      int periodAcross = 2 * PAD + BACK_GAP + AISLE;
      int periodAlong = GROUP * (PAD + SIDE_GAP) - SIDE_GAP + CROSS_GAP;
      int lo = (int)Math.floor(way == 0 ? env.getMinX() : env.getMinY()) - periodAlong;
      int hi = (int)Math.ceil(way == 0 ? env.getMaxX() : env.getMaxY());
      int loAcross = (int)Math.floor(way == 0 ? env.getMinY() : env.getMinX()) - periodAcross;
      int hiAcross = (int)Math.ceil(way == 0 ? env.getMaxY() : env.getMaxX());
      int l0 = lo + Math.floorMod(along - lo, periodAlong);
      for (int pair = 0; ; pair++) {
         int a0 = loAcross + Math.floorMod(across - loAcross, periodAcross) + pair * periodAcross;
         if (a0 > hiAcross) {
            break;
         }

         for (int k = 0; ; k++) {
            // (The k-th stall's place along the row: groups of three, a cross walk between the groups.)
            int at = l0 + k / GROUP * periodAlong + k % GROUP * (PAD + SIDE_GAP);
            if (at > hi) {
               break;
            }

            for (int row = 0; row < 2; row++) {
               int a = a0 + row * (PAD + BACK_GAP);
               int x = way == 0 ? at : a;
               int z = way == 0 ? a : at;
               int front = way == 0 ? (row == 0 ? 0 : 2) : (row == 0 ? 3 : 1);
               if (!field.all(x, z, PAD, PAD) || !blocked.none(x, z, PAD, PAD)) {
                  continue;
               }

               // The walk before the front: three deep, as wide as the pad.
               int wx = front == 1 ? x + PAD : front == 3 ? x - FRONT_WALK : x;
               int wz = front == 2 ? z + PAD : front == 0 ? z - FRONT_WALK : z;
               int ww = front % 2 == 1 ? FRONT_WALK : PAD;
               int wd = front % 2 == 1 ? PAD : FRONT_WALK;
               if (!square.all(wx, wz, ww, wd) || !blocked.none(wx, wz, ww, wd)) {
                  continue;
               }

               got.add(new Pad(x, z, front));
            }
         }
      }

      return got;
   }
}
