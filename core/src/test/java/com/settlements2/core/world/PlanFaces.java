/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * The outer face of a plan castle's outermost curtain (the city's and the capital's), as ChunkLayout lays the market
 * towns' and towns' castle walls: the user's picks of 2026-11-05, 0z.25 "full galleys on sides that doesnt have
 * settlement walls, stone machicolations on sides that are connected to settlement walls" (for the city and capital
 * castles "Yes, same rule"), and 1a.49 "outer wall of the castle walls should get rims, buttresses, arrow slits".
 * <ul>
 *    <li>each side of the ring whose middle lies on the gate's side of the castle's middle (toward the town) a roofed
 *    timber gallery from drum to drum, level with the walk, a block out on beams, its skin two out with posts and arrow
 *    loops, a lean-to roof from three out reaching back over the walk, drop hatches in its floor and lanterns inside;</li>
 *    <li>each side on the far half (the country, where the town's wall joins) a stone parapet a block out on corbels,
 *    open between them, merlons over the corbels;</li>
 *    <li>arrow slits in the face's outer row and a plinth of dark stone stairs along its foot on open ground.</li>
 * </ul>
 * Not within three blocks of a drum, nor eight of the gate; only where the walk is open over the wall and the air is
 * there outside it. Laid after the drums (PlanTowers).
 */
final class PlanFaces {
   static final int GALLERY = 1;
   static final int MACHICOLATED = 2;

   private final PlanBuilder b;
   /** What was laid, for the tests: each side's kind in the ring's order (0 too short), the blocks of each kind, the slits. */
   final List<Integer> sides = new ArrayList<>();
   int galleries;
   int machicolations;
   int slits;
   /** The stepped piers' columns laid (LIST-31 1c.13). */
   int piers;
   /** The walk's top block's level (absolute) and the gate's spot, for the tests. */
   int top;
   double[] gate;
   double[] centre;
   /** Each side's ends {ax, az, bx, bz}, for the tests. */
   final List<double[]> ends = new ArrayList<>();

   PlanFaces(PlanBuilder b) {
      this.b = b;
   }

   void lay() {
      CastlePlan.Ring ring = null;
      for (CastlePlan.Ring r : this.b.p.rings) {
         ring = ring == null || r.r() > ring.r() ? r : ring;
      }

      if (ring == null) {
         return;
      }

      double[][] o = ring.outer();
      double[] c = centre(o);
      this.centre = c;
      // (The outermost gate: the one farthest from the castle's middle.)
      for (CastlePlan.Door d : this.b.p.doors) {
         if (d.kind().equals("gate") && d.floor().equals("G") && d.pt() != null
            && (this.gate == null || Math.hypot(d.pt()[0] - c[0], d.pt()[1] - c[1]) > Math.hypot(this.gate[0] - c[0], this.gate[1] - c[1]))) {
            this.gate = d.pt();
         }
      }

      this.top = this.b.base + ring.height() - 1;
      for (int i = 0; i < o.length; i++) {
         double[] a = o[i];
         double[] e = o[(i + 1) % o.length];
         this.ends.add(new double[]{a[0], a[1], e[0], e[1]});
         double len = Math.hypot(e[0] - a[0], e[1] - a[1]);
         if (len < 4.0) {
            this.sides.add(0);
            continue;
         }

         double ux = (e[0] - a[0]) / len;
         double uz = (e[1] - a[1]) / len;
         double nx = -uz;
         double nz = ux;
         double mx = (a[0] + e[0]) / 2.0;
         double mz = (a[1] + e[1]) / 2.0;
         if ((mx - c[0]) * nx + (mz - c[1]) * nz < 0.0) {
            nx = -nx;
            nz = -nz;
         }

         int kind = this.gate == null || (mx - c[0]) * (this.gate[0] - c[0]) + (mz - c[1]) * (this.gate[1] - c[1]) > 0.0 ? GALLERY : MACHICOLATED;
         // (The gallery on a side square to the world only, its machicolations on a slanted one: the user, LIST-31 1c.1,
         // "these should only be on straight walls", a gallery stepping along a slanted wall.)
         if (kind == GALLERY && !ChunkLayout.square(ux, uz)) {
            kind = MACHICOLATED;
         }
         this.sides.add(kind);
         int in = facing(-nx, -nz);
         int out = facing(nx, nz);
         int way = facing(ux, uz);
         int x0 = (int)Math.floor(Math.min(a[0], e[0])) - 5;
         int x1 = (int)Math.ceil(Math.max(a[0], e[0])) + 5;
         int z0 = (int)Math.floor(Math.min(a[1], e[1])) - 5;
         int z1 = (int)Math.ceil(Math.max(a[1], e[1])) + 5;
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               double px = x + 0.5;
               double pz = z + 0.5;
               double t = (px - a[0]) * ux + (pz - a[1]) * uz;
               if (t < 0.0 || t > len) {
                  continue;
               }

               // (Out from the face: the wall's outer row, the row inside it, then one, two and three out.)
               double s = (px - a[0]) * nx + (pz - a[1]) * nz;
               int code = s <= -2.0 ? 0 : s <= -1.0 ? 5 : s <= 0.25 ? 1 : s <= 1.25 ? 2 : s <= 2.25 ? 3 : s <= 3.25 ? 4 : 0;
               int along = (int)Math.floor(t);
               // (The piers on a side square to the world only: on a slanted one they stepped out of line with the frame
               // over them, the user's 32nd list, 1d.4 and 1d.1, "messing up with wall decorations like buttresses".)
               if ((code == 2 || code == 3) && Math.floorMod(along, 7) <= 1 && ChunkLayout.square(ux, uz) && this.clear(a, ux, uz, along, len)) {
                  this.pier(x, z, code - 1, in);
               }

               if (code == 0 || kind == MACHICOLATED && code != 1 && code != 2) {
                  continue;
               }

               if (!this.clear(a, ux, uz, along, len)) {
                  continue;
               }

               boolean end = !this.clear(a, ux, uz, along - 1, len) || !this.clear(a, ux, uz, along + 1, len);
               this.column(x, z, code, kind, along, end, in, out, way);
            }
         }
      }
   }

   /** Whether the face is laid at a block `along` a side from its start a: on the side, off the drums by 3, off the gate by 8. */
   private boolean clear(double[] a, double ux, double uz, int along, double len) {
      if (along < 0 || along + 1 > len) {
         return false;
      }

      double px = a[0] + ux * (along + 0.5);
      double pz = a[1] + uz * (along + 0.5);
      if (this.gate != null && Math.hypot(px - this.gate[0], pz - this.gate[1]) < 8.0) {
         return false;
      }

      for (CastlePlan.Shape sh : this.b.p.shapes) {
         double[] c = sh.circle();
         if (sh.floor().equals("G") && sh.kind().equals("tower") && c != null && Math.hypot(px - c[0], pz - c[1]) <= c[2] + 3.0) {
            return false;
         }
      }

      return true;
   }

   /**
    * A stepped pier against the ring's face (ChunkLayout.buttresses' castle piers, the user's pick of LIST-31, 1c.2 and
    * 1c.13): `depth` 1 the row against the face, to three under the walk; 2 the row before it, to halfway; of the wall's
    * own stone, a stair sloping off the wall on each. On open ground only, where the column is free.
    */
   private void pier(int x, int z, int depth, int in) {
      int base = this.b.base;
      int crown = this.top - 3;
      int cap = depth == 1 ? crown : base + (crown - base) / 2;
      if (cap <= base + 1 || !this.solid(x, base, z) || this.b.at(x, base, z) == Material.WATER) {
         return;
      }

      for (int k = base + 1; k <= cap; k++) {
         if (!this.b.open(x, k, z)) {
            return;
         }
      }

      for (int k = base + 1; k < cap; k++) {
         this.b.put(x, k, z, Material.WALL);
      }

      this.b.put(new ChunkWork.Block(x, cap, z, Material.WALL, Material.Shape.STAIRS, in));
      this.piers++;
   }

   /** One column's blocks by its code (ChunkLayout's hoardings and the walk's top over a castle wall's gallery). */
   private void column(int x, int z, int code, int kind, int a, boolean end, int in, int out, int way) {
      int top = this.top;
      if (code == 1 || code == 5) {
         // (The wall's own rows: only where it is the open walk, stone to its top and the air over it.)
         if (!this.solid(x, top, z) || !this.air(x, z, top + 1, top + 7)) {
            return;
         }

         if (code == 1 && Math.floorMod(a, 7) == 3 && top - this.b.base >= 7 && this.solid(x, top - 4, z) && this.solid(x, top - 3, z)) {
            // An arrow slit in the face (1a.49): a sill and the slit over it.
            this.b.put(new ChunkWork.Block(x, top - 4, z, Material.WALL_DARK, Material.Shape.SLAB, -1));
            this.b.put(x, top - 3, z, Material.AIR);
            this.slits++;
         }

         if (kind == GALLERY) {
            // The gallery's lean-to roof reaching back over the walk: a stair on its outer row, a slab on the row inside it.
            this.b.put(code == 1 ? new ChunkWork.Block(x, top + 6, z, Material.BEAM, Material.Shape.STAIRS, in)
               : new ChunkWork.Block(x, top + 7, z, Material.BEAM, Material.Shape.SLAB, 0));
            this.galleries++;
         }

         return;
      }

      // (Outside the face: only where the air is there for it.)
      if (!this.air(x, z, top - 2, top + 5)) {
         return;
      }

      // The plinth along the wall's foot (1a.49), on open ground.
      int base = this.b.base;
      if (code == 2 && this.solid(x, base, z) && this.b.at(x, base, z) != Material.WATER && this.b.open(x, base + 1, z) && base + 1 < top - 3) {
         this.b.put(new ChunkWork.Block(x, base + 1, z, Material.WALL_DARK, Material.Shape.STAIRS, in));
      }

      if (kind == MACHICOLATED) {
         boolean corbel = Math.floorMod(a, 2) == 0;
         if (corbel) {
            this.b.put(new ChunkWork.Block(x, top - 2, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
            this.b.put(new ChunkWork.Block(x, top - 1, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
            this.b.put(x, top, z, Material.WALL_DARK);
         }

         this.b.put(x, top + 1, z, Material.WALL_DARK);
         if (corbel) {
            this.b.put(x, top + 2, z, Material.WALL_DARK);
         }

         if (Math.floorMod(a, 12) == 0) {
            this.b.put(new ChunkWork.Block(x, top + (corbel ? 3 : 2), z, Material.TORCH, Material.Shape.FULL, -1));
         }

         this.machicolations++;
         return;
      }

      boolean beam = Math.floorMod(a, 2) == 0;
      if (code == 2) {
         if (beam) {
            this.b.put(new ChunkWork.Block(x, top - 2, z, Material.BEAM, Material.Shape.STAIRS_TOP, in));
            this.b.put(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, out));
         }

         this.b.put(Math.floorMod(a, 4) == 3 ? new ChunkWork.Block(x, top, z, Material.SHUTTER, Material.Shape.FULL, in)
            : new ChunkWork.Block(x, top, z, Material.TIMBER));
         if (end) {
            this.b.put(x, top + 1, z, Material.TIMBER);
            this.b.put(x, top + 2, z, Material.TIMBER);
         } else if (Math.floorMod(a, 8) == 4) {
            this.b.put(new ChunkWork.Block(x, top + 4, z, Material.LANTERN_HANGING, Material.Shape.FULL, -1));
         }

         this.b.put(new ChunkWork.Block(x, top + 5, z, Material.BEAM, Material.Shape.STAIRS, in));
      } else if (code == 3) {
         if (beam) {
            this.b.put(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, out));
         }

         boolean post = end || Math.floorMod(a, 3) == 0;
         this.b.put(x, top, z, Material.TIMBER);
         // (The arrow loop at a guard's head, the second block over the floor: LIST-31 1c.4, "the holes should be on second
         // block so guards can shoot".)
         this.b.put(x, top + 1, z, post ? Material.TIMBER_POST : Material.TIMBER);
         this.b.put(x, top + 2, z, post ? Material.TIMBER_POST : Math.floorMod(a, 3) == 2 ? Material.TIMBER_RAIL : Material.TIMBER);
         this.b.put(new ChunkWork.Block(x, top + 3, z, Material.BEAM, Material.Shape.FULL, way));
         this.b.put(new ChunkWork.Block(x, top + 4, z, Material.BEAM, Material.Shape.STAIRS, in));
      } else {
         this.b.put(new ChunkWork.Block(x, top + 3, z, Material.BEAM, Material.Shape.STAIRS, in));
      }

      this.galleries++;
   }

   private boolean solid(int x, int y, int z) {
      Material m = this.b.at(x, y, z);
      return m != null && m != Material.AIR;
   }

   /** Whether a column is open from y0 to y1. */
   private boolean air(int x, int z, int y0, int y1) {
      for (int y = y0; y <= y1; y++) {
         if (!this.b.open(x, y, z)) {
            return false;
         }
      }

      return true;
   }

   /** The way (0 north to 3 west) nearest a direction. */
   static int facing(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? 1 : 3 : dz > 0 ? 2 : 0;
   }

   static double[] centre(double[][] poly) {
      double x = 0.0;
      double z = 0.0;
      for (double[] q : poly) {
         x += q[0];
         z += q[1];
      }

      return new double[]{x / poly.length, z / poly.length};
   }
}
