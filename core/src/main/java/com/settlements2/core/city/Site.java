/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.geom.Point;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a city is planned: the land, its analysis, the centre (in blocks) the city's model is placed on, and the
 * scale (blocks per model unit). The planner works in model units round 0, 0; the site turns them into blocks.
 */
public final class Site {
   /** Blocks per model unit for dense cores of row houses (watabou's scale gives 5-6 block main streets). */
   public static final double DENSE_UNIT = 2.75;
   public final TerrainSource terrain;
   public final SiteAnalysis analysis;
   public final double cx;
   public final double cz;
   public final double unit;
   /**
    * Water read block by block (no pond filled) for the countryside's sites (Countryside.fineDry, the 35th list's 1g.26):
    * each block read once per plan, the blocks found wet listed so a site over one is refused unread.
    */
   public final java.util.Map<Long, Boolean> openWater = new java.util.concurrent.ConcurrentHashMap<>();
   public final List<double[]> wetFound = java.util.Collections.synchronizedList(new ArrayList<>());
   /** How many blocks were read so for this plan (for the tests). */
   public final java.util.concurrent.atomic.AtomicLong openReads = new java.util.concurrent.atomic.AtomicLong();

   public Site(TerrainSource terrain, SiteAnalysis analysis, double cx, double cz, double unit) {
      this.terrain = terrain;
      this.analysis = analysis;
      this.cx = cx;
      this.cz = cz;
      this.unit = unit;
   }

   /** Analyses the land round (x, z) far enough for a city of `patches` patches and its countryside. */
   public static Site analyse(TerrainSource terrain, double x, double z, int patches, double unit) {
      double reach = (60.0 + patches * 8.0 * 2.6) * unit * 0.75;
      SiteAnalysis analysis = SiteAnalysis.of(terrain, x, z, reach, Math.max(4.0, Math.round(unit * 2.0)));
      Site rough = new Site(terrain, analysis, x, z, unit);
      double[] centre = rough.bestCentre(patches);
      return new Site(terrain, analysis, centre[0], centre[1], unit);
   }

   public double bx(Point p) {
      return this.cx + p.x * this.unit;
   }

   public double bz(Point p) {
      return this.cz + p.y * this.unit;
   }

   /** Ground height (blocks) under a model point. */
   public double height(Point p) {
      return this.terrain.height(this.bx(p), this.bz(p));
   }

   /** Blocks from a model point to the nearest water (0 in water). */
   public double shore(Point p) {
      return this.water(p) ? 0.0 : this.analysis.shoreAt(this.bx(p), this.bz(p));
   }

   /** As shore, from the water map alone (cheap: no terrain asked); a cell's worth (a few blocks) rough. */
   public double shoreMapped(Point p) {
      return this.analysis.shoreAt(this.bx(p), this.bz(p));
   }

   /** Water, or barren ground (1o.14: no lot, field, hedge, pen or path is laid on an iceberg, an ice spike or a mushroom field). */
   public boolean water(Point p) {
      return this.terrain.unfit(this.bx(p), this.bz(p));
   }

   /** Whether it snows at p (TerrainSource.cold). */
   public boolean cold(Point p) {
      return this.terrain.cold(this.bx(p), this.bz(p));
   }

   /** Whether p lies on the sea (an ocean), not a river or a lake. */
   public boolean ocean(Point p) {
      return this.terrain.ocean(this.bx(p), this.bz(p));
   }

   public SiteAnalysis.WaterKind waterKind(Point p) {
      return this.analysis.waterAt(this.bx(p), this.bz(p));
   }

   /** Model point of a block position. */
   public Point toModel(double x, double z) {
      return new Point((x - this.cx) / this.unit, (z - this.cz) / this.unit);
   }

   /**
    * The rivers as model-unit polylines, each point with its half-width (model units): {x, y, halfWidth}.
    */
   public List<List<double[]>> riversInModel() {
      List<List<double[]>> out = new ArrayList<>();
      for (SiteAnalysis.River river : this.analysis.rivers) {
         List<double[]> line = new ArrayList<>();
         for (int i = 0; i < river.line().size(); i++) {
            double[] q = river.line().get(i);
            Point m = this.toModel(q[0], q[1]);
            line.add(new double[]{m.x, m.y, river.widths().get(i) / 2.0 / this.unit});
         }

         out.add(smooth(line, 4));
      }

      return out;
   }

   /** The skeleton's pixel staircase taken out: a few passes of a 1-2-1 average, the ends kept. */
   static List<double[]> smooth(List<double[]> line, int passes) {
      List<double[]> cur = line;
      for (int pass = 0; pass < passes && cur.size() > 2; pass++) {
         List<double[]> next = new ArrayList<>(cur.size());
         next.add(cur.get(0));
         for (int i = 1; i < cur.size() - 1; i++) {
            double[] a = cur.get(i - 1);
            double[] b = cur.get(i);
            double[] c = cur.get(i + 1);
            next.add(new double[]{(a[0] + 2.0 * b[0] + c[0]) / 4.0, (a[1] + 2.0 * b[1] + c[1]) / 4.0, (a[2] + 2.0 * b[2] + c[2]) / 4.0});
         }

         next.add(cur.get(cur.size() - 1));
         cur = next;
      }

      return cur;
   }

   /**
    * A good middle for the city near (cx, cz): dry, flat, near (not in) water, within a quarter of the city's reach.
    * Lower score is better.
    */
   public double[] bestCentre(int patches) {
      return this.bestCentre(patches, Double.MAX_VALUE);
   }

   /** The same, at most `limit` blocks from (cx, cz) (the site itself if nothing there will do). */
   public double[] bestCentre(int patches, double limit) {
      double reach = Math.min(limit, (10.0 + patches * 3.0) * this.unit);
      // Out at sea or in a lake: look farther, then settle for any dry ground, before giving up.
      for (int widen = 0; widen < 4; widen++) {
         double[] best = this.bestCentre(reach, 12.0 * this.unit);
         if (best == null && (widen == 3 || reach >= limit)) {
            best = this.bestCentre(reach, 0.0);
         }

         if (best != null || reach >= limit) {
            return best != null ? best : new double[]{this.cx, this.cz};
         }

         reach = Math.min(limit, reach * 2.0);
      }

      return new double[]{this.cx, this.cz};
   }

   /** The best dry, flat point within reach at least room from the water, or null. */
   private double[] bestCentre(double reach, double room) {
      double[] best = null;
      double bestScore = Double.MAX_VALUE;
      double step = Math.max(8.0, reach / 10.0);
      for (double dx = -reach; dx <= reach; dx += step) {
         for (double dz = -reach; dz <= reach; dz += step) {
            double x = this.cx + dx;
            double z = this.cz + dz;
            if (dx * dx + dz * dz > reach * reach || this.terrain.unfit(x, z)) {
               continue;
            }

            double shore = this.distanceToWater(x, z, 40.0 * this.unit);
            if (shore < room) {
               continue; // room for the plaza and its blocks before the water
            }

            double score = this.terrain.slope(x, z, 8.0) * 40.0 + Fast.hypot(dx, dz) / reach * 6.0 + (shore < 200.0 ? -2.0 : 0.0);
            if (score < bestScore) {
               bestScore = score;
               best = new double[]{x, z};
            }
         }
      }

      return best;
   }

   private double distanceToWater(double x, double z, double max) {
      for (double r = 4.0; r <= max; r += 4.0) {
         for (int a = 0; a < 16; a++) {
            double ang = a * Math.PI / 8.0;
            if (this.terrain.unfit(x + Math.cos(ang) * r, z + Math.sin(ang) * r)) {
               return r;
            }
         }
      }

      return max;
   }
}
