/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A rectangular mass wholly inside a real footprint, with a proven two-wide approach. */
final class LandmarkSite {
   record Rect(int x, int z, int w, int d) {
      int area() { return this.w * this.d; }
   }

   final CityPlan.Plot plot;
   final Rect rect;
   final int facing;
   final int width;
   final int depth;
   final int aisle;
   final int streetDistance;
   final int streetHeight;
   final Material paving;
   final double angle;
   final boolean framed;
   final double originX,originZ;

   private LandmarkSite(CityPlan.Plot plot, Rect rect, int facing, int distance, int height, Material paving) {
      this.plot = plot;
      this.rect = rect;
      this.facing = facing;
      this.width = facing % 2 == 0 ? rect.w : rect.d;
      this.depth = facing % 2 == 0 ? rect.d : rect.w;
      this.aisle = (this.width - 2) / 2;
      this.streetDistance = distance;
      this.streetHeight = height;
      this.paving = paving;
      this.angle=0;this.originX=0;this.originZ=0;this.framed=false;
   }

   private LandmarkSite(CityPlan.Plot plot,int width,int depth,double originX,double originZ,double angle) {
      this.plot=plot;double[] box=Shapes.box(plot.footprint());
      this.rect=new Rect((int)Math.floor(box[0]),(int)Math.floor(box[1]),(int)Math.ceil(box[2]-box[0]),(int)Math.ceil(box[3]-box[1]));
      this.width=width;this.depth=depth;this.aisle=(width-2)/2;
      this.originX=originX;this.originZ=originZ;this.angle=angle;this.framed=true;
      this.facing=Math.floorMod((int)Math.round(angle/(Math.PI/2)),4);
      this.streetDistance=5;this.streetHeight=0;this.paving=Material.PAVING;
   }
   static LandmarkSite angled(CityPlan.Plot plot,int width,int depth,double x,double z,double angle) {
      return new LandmarkSite(plot,width,depth,x,z,angle);
   }

   int x(int u, int v) {
      if(this.framed) return this.rotated(u,v)[0];
      return switch (this.facing) {
         case 0 -> this.rect.x + u;
         case 1 -> this.rect.x + this.rect.w - 1 - v;
         case 2 -> this.rect.x + this.rect.w - 1 - u;
         default -> this.rect.x + v;
      };
   }

   int z(int u, int v) {
      if(this.framed) return this.rotated(u,v)[1];
      return switch (this.facing) {
         case 0 -> this.rect.z + v;
         case 1 -> this.rect.z + u;
         case 2 -> this.rect.z + this.rect.d - 1 - v;
         default -> this.rect.z + this.rect.d - 1 - u;
      };
   }

   /** Three reversible integer shears avoid two functional columns rounding onto one voxel. */
   private int[] rotated(int u,int v) {
      int quarter=(int)Math.round(this.angle/(Math.PI/2));double a=this.angle-quarter*Math.PI/2;
      double t=Math.tan(a/2),s=Math.sin(a);
      int x=u-(int)Math.round(t*v),z=v+(int)Math.round(s*x);x-=(int)Math.round(t*z);
      int rx=switch(Math.floorMod(quarter,4)) {case 1->-z;case 2->-x;case 3->z;default->x;};
      int rz=switch(Math.floorMod(quarter,4)) {case 1->x;case 2->-z;case 3->-x;default->z;};
      return new int[]{rx+(int)Math.floor(this.originX+.5*Math.cos(this.angle)-.5*Math.sin(this.angle)),
         rz+(int)Math.floor(this.originZ+.5*Math.sin(this.angle)+.5*Math.cos(this.angle))};
   }

   int[] local(int worldX,int worldZ) {
      int x=worldX-(int)Math.floor(this.originX+.5*Math.cos(this.angle)-.5*Math.sin(this.angle));
      int z=worldZ-(int)Math.floor(this.originZ+.5*Math.sin(this.angle)+.5*Math.cos(this.angle));
      int quarter=(int)Math.round(this.angle/(Math.PI/2));double a=this.angle-quarter*Math.PI/2;
      int rx=switch(Math.floorMod(quarter,4)) {case 1->z;case 2->-x;case 3->-z;default->x;};
      int rz=switch(Math.floorMod(quarter,4)) {case 1->-x;case 2->-z;case 3->x;default->z;};
      double t=Math.tan(a/2),s=Math.sin(a);
      rx+=(int)Math.round(t*rz);rz-=(int)Math.round(s*rx);rx+=(int)Math.round(t*rz);
      return new int[]{rx,rz};
   }

   int direction(int du, int dv) {
      if(this.angle!=0) {
         double dx=du*Math.cos(this.angle)-dv*Math.sin(this.angle),dz=du*Math.sin(this.angle)+dv*Math.cos(this.angle);
         return Math.abs(dx)>Math.abs(dz)?(dx>0?1:3):(dz>0?2:0);
      }
      int dx = this.x(du, dv) - this.x(0, 0);
      int dz = this.z(du, dv) - this.z(0, 0);
      return dx > 0 ? 1 : dx < 0 ? 3 : dz > 0 ? 2 : 0;
   }

   boolean lot(int x, int z) {
      if (!Shapes.inside(this.plot.outline(), x + 0.5, z + 0.5)) {
         return false;
      }
      for (List<double[]> shed : this.plot.sheds()) {
         if (Shapes.inside(shed, x + 0.5, z + 0.5)) {
            return false;
         }
      }
      return true;
   }

   /**
    * How far a great building's way in may run over its own lot to the street (blocks; S2: twice a house's PATH, a big
    * lot's building standing well back from its street, the user's 0v.4).
    */
   static final int REACH = 2 * Houses.PATH;

   static LandmarkSite find(CityPlan.Plot plot, int base, Houses.Around around, boolean hot) {
      List<LandmarkSite> all = findAll(plot, base, around, hot);
      return all.isEmpty() ? null : all.get(0);
   }

   /**
    * Every site with a street approach, the best first (S2: the builder takes the first its kind fits, so a site good
    * enough faced another way is not lost: the user's 0v.4, "make sure the important buildigns are not failing").
    */
   static List<LandmarkSite> findAll(CityPlan.Plot plot, int base, Houses.Around around, boolean hot) {
      List<LandmarkSite> found = new ArrayList<>();
      List<Double> scores = new ArrayList<>();
      if (around == null || plot.footprint() == null || plot.footprint().size() < 3 || plot.outline() == null) {
         return found;
      }
      double[] box = Shapes.box(plot.footprint());
      int x0 = (int)Math.floor(box[0]), z0 = (int)Math.floor(box[1]);
      int w = (int)Math.ceil(box[2]) - x0, d = (int)Math.ceil(box[3]) - z0;
      // Bounds prevent malformed input from allocating an unbounded raster during chunk generation.
      if (w < 5 || d < 5 || w > 192 || d > 192) {
         return found;
      }
      boolean[][] in = new boolean[w][d];
      for (int x = 0; x < w; x++) {
         for (int z = 0; z < d; z++) {
            double px = x0 + x + 0.5, pz = z0 + z + 0.5;
            in[x][z] = Shapes.inside(plot.footprint(), px, pz) && Shapes.inside(plot.outline(), px, pz)
               && around.height(x0 + x, z0 + z) == base && !around.street(x0 + x, z0 + z);
            // (An arena's lot has its corners cut, Countryside.cornersCut, and its templates nothing in theirs: its site is its
            // footprint's box, the corners on the open ground round it.)
            in[x][z] |= "arena".equals(plot.landmark()) && Shapes.inside(plot.footprint(), px, pz) && !Shapes.inside(plot.outline(), px, pz);
            for (List<double[]> shed : plot.sheds()) {
               in[x][z] &= !Shapes.inside(shed, px, pz);
            }
         }
      }
      List<Rect> candidates = new ArrayList<>();
      int[] heights = new int[w];
      for (int z = 0; z < d; z++) {
         for (int x = 0; x < w; x++) {
            heights[x] = in[x][z] ? heights[x] + 1 : 0;
         }
         int[] stack = new int[w + 1];
         int size = 0;
         for (int x = 0; x <= w; x++) {
            int h = x == w ? 0 : heights[x];
            while (size > 0 && heights[stack[size - 1]] > h) {
               int depth = heights[stack[--size]];
               int left = size == 0 ? 0 : stack[size - 1] + 1;
               int width = x - left;
               if (width >= 5 && depth >= 5 && (width >= 7 || depth >= 7)) {
                  candidates.add(new Rect(x0 + left, z0 + z - depth + 1, width, depth));
               }
            }
            stack[size++] = x;
         }
      }
      candidates.sort(Comparator.comparingInt(Rect::area).reversed().thenComparingInt(Rect::x).thenComparingInt(Rect::z));
      LandmarkSite best = null;
      double bestScore = -Double.MAX_VALUE;
      double[] front = plot.front() == null || plot.front().isEmpty() ? null : Shapes.centre(plot.front());
      int examined = 0;
      boolean open = "none".equals(plot.faces());
      for (Rect rect : candidates) {
         if (examined++ == 256) {
            break;
         }
         for (int facing = 0; facing < 4; facing++) {
            LandmarkSite site = new LandmarkSite(plot, rect, facing, 0, base, Material.PAVING);
            if (site.width < (hot ? 6 : 5) || site.depth < (hot ? 8 : 7)) {
               continue;
            }
            int distance = 0, streetHeight = base;
            Material paving = Material.DIRT_PATH;
            // (S2: each of the two columns may meet the street at its own step, a slanting street's edge; both over the
            // lot's own level ground until then. They had to meet it together, which a slanting street never allowed: the
            // user's 0v.4, "make sure the important buildigns are not failing".)
            int[] reach = new int[2];
            int[] reachHeight = {base, base};
            boolean[] ok = {true, true};
            for (int s = 1; s <= REACH && ok[0] && ok[1] && (reach[0] == 0 || reach[1] == 0); s++) {
               for (int k = 0; k < 2; k++) {
                  if (reach[k] != 0) {
                     continue;
                  }

                  int cx = site.x(site.aisle + k, -s), cz = site.z(site.aisle + k, -s);
                  int h = around.height(cx, cz);
                  if (open && s > 1 && !site.lot(cx, cz) && !around.street(cx, cz)) {
                     // (A lot in open country, a stable or building site outside the walls: its own ground runs to the
                     // road, whose blocks the fields may cover; the way in ends at its edge.)
                     reach[k] = s - 1;
                     reachHeight[k] = base;
                  } else if (h == Houses.Around.BLOCKED) {
                     // (A hairline gap between the lot and its street, ground of no lot on the ground plan's coarser grid:
                     // stepped over where the street lies right behind it.)
                     int nx = site.x(site.aisle + k, -s - 1), nz = site.z(site.aisle + k, -s - 1);
                     int nh = around.height(nx, nz);
                     if (nh != Houses.Around.BLOCKED && around.street(nx, nz) && Math.abs(nh - base) <= 1) {
                        reach[k] = s + 1;
                        reachHeight[k] = nh;
                     } else {
                        ok[k] = false;
                     }
                  } else if (around.street(cx, cz)) {
                     if (Math.abs(h - base) <= 1 && (h == base || s > 1)) {
                        reach[k] = s;
                        reachHeight[k] = h;
                        if (k == 0) {
                           Material material = around.paving(cx, cz);
                           paving = material == Material.COBBLE || material == Material.PAVING || material == Material.GRAVEL ? material : Material.DIRT_PATH;
                        }
                     } else {
                        ok[k] = false;
                     }
                  } else if (h != base || !site.lot(cx, cz)) {
                     ok[k] = false;
                  }
               }
            }

            if (reach[0] != 0 && reach[1] != 0) {
               distance = Math.max(reach[0], reach[1]);
               streetHeight = reach[0] >= reach[1] ? reachHeight[0] : reachHeight[1];
            }
            if (distance == 0) {
               continue;
            }
            // Prefer the street side; east-facing sanctuary is the tie-break, never a reason to lose access.
            double alignment = front == null ? 0.0 : Fast.hypot(site.x(site.aisle, 0) - front[0], site.z(site.aisle, 0) - front[1]);
            double score = rect.area() - alignment * 2.0 - distance * 2.0 + (facing == 3 ? 1.0 : 0.0);
            if (score > bestScore) {
               bestScore = score;
               best = new LandmarkSite(plot, rect, facing, distance, streetHeight, paving);
            }

            found.add(new LandmarkSite(plot, rect, facing, distance, streetHeight, paving));
            scores.add(score);
         }
      }

      // (The best first, as before; the rest by their score.)
      Integer[] order = new Integer[found.size()];
      for (int i = 0; i < order.length; i++) {
         order[i] = i;
      }

      java.util.Arrays.sort(order, (a, b) -> Double.compare(scores.get(b), scores.get(a)));
      List<LandmarkSite> sorted = new ArrayList<>();
      if (best != null) {
         sorted.add(best);
      }

      for (int i : order) {
         if (found.get(i).rect != (best == null ? null : best.rect) || found.get(i).facing != (best == null ? -1 : best.facing)) {
            sorted.add(found.get(i));
         }
      }

      return sorted;
   }
}
