/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * A town's wall pieces, moat pieces and towers on a grid of CELL-block squares (the performance pass, the user's pick of
 * 2026-11-25, "Wall lookup index"; docs/perf/profiles-2026-11-25.md): ChunkLayout.walled tested a point past its chunk's
 * near window (the door paths look up to three chunks off) against every piece of the walls, over half of a big town's
 * chunk building. Each piece is listed in every square its reach touches (the farthest a point it answers for can be,
 * plus a block for rounding), so the square a point is in lists every piece that can answer for it: the same answers.
 * Made once per wall layout, on the first ask (the walls are finished by then: BuildPlan.make).
 */
final class WallIndex {
   /** A square's side (blocks). */
   static final int CELL = 16;
   /**
    * Added to every reach: a point a test lets in lies within its reach, give or take rounding (2: BuildPlan.onWalls asks
    * BuildPlan.WALL_SPARE past a piece's, a tower's and a moat's own reach, LIST-40 1n.1).
    */
   private static final double SLACK = 2.0;
   private static final WallLayout.Piece[] NO_PIECES = new WallLayout.Piece[0];
   private static final WallLayout.Tower[] NO_TOWERS = new WallLayout.Tower[0];
   /** The grid's first square and its size (squares). */
   private final int gx;
   private final int gz;
   private final int w;
   private final int h;
   private final WallLayout.Piece[][] pieces;
   private final WallLayout.Piece[][] moat;
   private final WallLayout.Tower[][] towers;

   /** The index of `walls`, made on the first ask (two threads asking at once may each make one: they are alike). */
   static WallIndex of(WallLayout walls) {
      WallIndex index = walls.index;
      if (index == null) {
         index = new WallIndex(walls);
         walls.index = index;
      }

      return index;
   }

   private WallIndex(WallLayout walls) {
      List<WallLayout.Piece> moatPieces = walls.moat ? walls.moatPieces : List.of();
      double x0 = Double.MAX_VALUE;
      double z0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      double z1 = -Double.MAX_VALUE;
      for (WallLayout.Piece p : walls.pieces) {
         double r = pieceReach(p);
         x0 = Math.min(x0, Math.min(p.ax(), p.bx()) - r);
         z0 = Math.min(z0, Math.min(p.az(), p.bz()) - r);
         x1 = Math.max(x1, Math.max(p.ax(), p.bx()) + r);
         z1 = Math.max(z1, Math.max(p.az(), p.bz()) + r);
      }

      for (WallLayout.Piece p : moatPieces) {
         double r = moatReach(p);
         x0 = Math.min(x0, Math.min(p.ax(), p.bx()) - r);
         z0 = Math.min(z0, Math.min(p.az(), p.bz()) - r);
         x1 = Math.max(x1, Math.max(p.ax(), p.bx()) + r);
         z1 = Math.max(z1, Math.max(p.az(), p.bz()) + r);
      }

      for (WallLayout.Tower t : walls.towers) {
         double r = towerReach(t);
         x0 = Math.min(x0, t.x() - r);
         z0 = Math.min(z0, t.z() - r);
         x1 = Math.max(x1, t.x() + r);
         z1 = Math.max(z1, t.z() + r);
      }

      if (x0 > x1) {
         this.gx = 0;
         this.gz = 0;
         this.w = 0;
         this.h = 0;
         this.pieces = new WallLayout.Piece[0][];
         this.moat = new WallLayout.Piece[0][];
         this.towers = new WallLayout.Tower[0][];
         return;
      }

      this.gx = Math.floorDiv((int)Math.floor(x0), CELL);
      this.gz = Math.floorDiv((int)Math.floor(z0), CELL);
      this.w = Math.floorDiv((int)Math.floor(x1), CELL) - this.gx + 1;
      this.h = Math.floorDiv((int)Math.floor(z1), CELL) - this.gz + 1;
      this.pieces = this.grid(walls.pieces, false);
      this.moat = this.grid(moatPieces, true);
      List<List<WallLayout.Tower>> cells = new ArrayList<>(this.w * this.h);
      for (int i = 0; i < this.w * this.h; i++) {
         cells.add(null);
      }

      for (WallLayout.Tower t : walls.towers) {
         double r = towerReach(t);
         this.mark(cells, t, t.x() - r, t.z() - r, t.x() + r, t.z() + r);
      }

      this.towers = new WallLayout.Tower[cells.size()][];
      for (int i = 0; i < cells.size(); i++) {
         this.towers[i] = cells.get(i) == null ? NO_TOWERS : cells.get(i).toArray(NO_TOWERS);
      }
   }

   private WallLayout.Piece[][] grid(List<WallLayout.Piece> list, boolean moat) {
      List<List<WallLayout.Piece>> cells = new ArrayList<>(this.w * this.h);
      for (int i = 0; i < this.w * this.h; i++) {
         cells.add(null);
      }

      for (WallLayout.Piece p : list) {
         double r = moat ? moatReach(p) : pieceReach(p);
         this.mark(cells, p, Math.min(p.ax(), p.bx()) - r, Math.min(p.az(), p.bz()) - r, Math.max(p.ax(), p.bx()) + r, Math.max(p.az(), p.bz()) + r);
      }

      WallLayout.Piece[][] grid = new WallLayout.Piece[cells.size()][];
      for (int i = 0; i < cells.size(); i++) {
         grid[i] = cells.get(i) == null ? NO_PIECES : cells.get(i).toArray(NO_PIECES);
      }

      return grid;
   }

   /** Lists `o` in every square its box (x0, z0)-(x1, z1) touches. */
   private <T> void mark(List<List<T>> cells, T o, double x0, double z0, double x1, double z1) {
      int ax = Math.floorDiv((int)Math.floor(x0), CELL) - this.gx;
      int az = Math.floorDiv((int)Math.floor(z0), CELL) - this.gz;
      int bx = Math.floorDiv((int)Math.floor(x1), CELL) - this.gx;
      int bz = Math.floorDiv((int)Math.floor(z1), CELL) - this.gz;
      for (int z = az; z <= bz; z++) {
         for (int x = ax; x <= bx; x++) {
            int i = z * this.w + x;
            if (cells.get(i) == null) {
               cells.set(i, new ArrayList<>());
            }

            cells.get(i).add(o);
         }
      }
   }

   /** The square x, z is in (-1: off the grid, no piece reaches it). */
   private int cell(double x, double z) {
      if (!(x >= -1.0e9 && x <= 1.0e9 && z >= -1.0e9 && z <= 1.0e9)) {
         return -1;
      }

      int cx = Math.floorDiv((int)Math.floor(x), CELL) - this.gx;
      int cz = Math.floorDiv((int)Math.floor(z), CELL) - this.gz;
      return cx < 0 || cz < 0 || cx >= this.w || cz >= this.h ? -1 : cz * this.w + cx;
   }

   /** The wall pieces that can stand over x, z (ChunkLayout.walled's test: within half + 0.5 of the piece's line). */
   WallLayout.Piece[] pieces(double x, double z) {
      int i = this.cell(x, z);
      return i < 0 ? NO_PIECES : this.pieces[i];
   }

   /** The moat pieces whose band can take in x, z (none where the walls have no moat). */
   WallLayout.Piece[] moat(double x, double z) {
      int i = this.cell(x, z);
      return i < 0 ? NO_PIECES : this.moat[i];
   }

   /** The towers that can stand over x, z (all of the walls' towers, those in a river too: the caller leaves those out). */
   WallLayout.Tower[] towers(double x, double z) {
      int i = this.cell(x, z);
      return i < 0 ? NO_TOWERS : this.towers[i];
   }

   private static double pieceReach(WallLayout.Piece p) {
      return p.half() + 0.5 + SLACK;
   }

   private static double moatReach(WallLayout.Piece p) {
      return p.half() + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 0.5 + SLACK;
   }

   private static double towerReach(WallLayout.Tower t) {
      return t.radius() + 0.5 + SLACK;
   }
}
