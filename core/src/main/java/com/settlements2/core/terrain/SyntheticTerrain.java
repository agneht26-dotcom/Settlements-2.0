/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import com.settlements2.core.Fast;
import java.util.List;

/**
 * Made-up land for previews and tests, centred on 0, 0, in blocks: Minecraft-like heights (sea at 63) shaped to put
 * a given kind of site in the middle - a river through it, a bend, a coast, an island, a hill, a valley, a ridge.
 */
public final class SyntheticTerrain implements TerrainSource {
   public enum Kind {
      PLAINS,
      HILLS,
      RIVER,
      RIVER_BEND,
      COAST,
      ISLAND,
      HILLTOP,
      MOUNTAIN_VALLEY,
      RIDGE_SPUR,
      LAKESIDE
   }

   private static final int SEA = 63;
   private final Kind kind;
   private final Noise noise;
   private final Noise warp;
   private final double angle;
   private final double size;
   private final long seed;

   /** size: about how far from the centre the site's features reach (the river's course, the coast's curve...). */
   public SyntheticTerrain(Kind kind, long seed, double size) {
      this.kind = kind;
      this.seed = seed;
      this.noise = new Noise(seed);
      this.warp = new Noise(seed * 31 + 7);
      this.angle = Math.floorMod(seed * 2654435761L, 6283L) / 1000.0;
      this.size = size;
   }

   public Kind kind() {
      return this.kind;
   }

   /** What makes this land: two made of the same are the same land (the tests' PlanCache). */
   public List<Object> key() {
      return List.of(this.kind, this.seed, this.size);
   }

   @Override
   public int seaLevel() {
      return SEA;
   }

   /** Woodland where a slow noise is high, about half the land (M8's bandit hideouts in the tests). */
   @Override
   public boolean forest(double x, double z) {
      return this.warp.fbm(x / 400.0 + 31.0, z / 400.0 - 17.0, 3, 0.5) > 0.0;
   }

   /** The sea of a coast or an island (a lake's water and a river's are not). */
   @Override
   public boolean ocean(double x, double z) {
      return (this.kind == Kind.COAST || this.kind == Kind.ISLAND) && this.water(x, z);
   }

   /** Rolling land: about sea + 3..15, gentle. */
   private double land(double x, double z) {
      return SEA + 9.0 + this.noise.fbm(x / 300.0, z / 300.0, 5, 0.5) * 8.0 + this.noise.fbm(x / 60.0 + 100, z / 60.0, 3, 0.5) * 1.5;
   }

   /** Distance from the river's winding centre line (along the rotated u axis, meandering in v). */
   private double riverDistance(double u, double v, double meander) {
      double centre = Math.sin(u / (this.size * 0.55)) * meander + this.warp.fbm(u / 500.0, 3.7, 3, 0.5) * this.size * 0.15;
      return Math.abs(v - centre);
   }

   @Override
   public double height(double x, double z) {
      double cos = Math.cos(this.angle);
      double sin = Math.sin(this.angle);
      double u = x * cos + z * sin;
      double v = -x * sin + z * cos;
      double r = Math.sqrt(x * x + z * z);
      double base = this.land(x, z);
      return switch (this.kind) {
         case PLAINS -> SEA + 6.0 + (base - SEA - 9.0) * 0.4;
         case HILLS -> base + this.noise.fbm(x / 180.0 + 50, z / 180.0, 4, 0.5) * 22.0 + 6.0;
         case RIVER -> this.valley(base, this.riverDistance(u, v, this.size * 0.12), 14.0, 120.0);
         case RIVER_BEND -> this.valley(base + 4.0, this.bendDistance(u, v), 16.0, 140.0);
         case COAST -> {
            // Sea on one side, a bay biting into the land near the middle.
            double shore = v + this.size * 0.25 * Math.exp(-(u * u) / (this.size * this.size * 0.12)) - this.size * 0.15
               + this.warp.fbm(u / 400.0, 1.3, 4, 0.5) * this.size * 0.12;
            yield shore > 0.0 ? SEA - 6.0 - Math.min(20.0, shore / 15.0) : Math.min(base, SEA + 1.0 - shore / 9.0);
         }
         case ISLAND -> {
            double edge = this.size * 0.55 * (1.0 + this.warp.fbm(Math.atan2(z, x) * 1.3, 2.0, 3, 0.5) * 0.35);
            yield r < edge ? Math.min(base + 2.0, SEA + 2.0 + (edge - r) / 8.0) : SEA - 4.0 - Math.min(16.0, (r - edge) / 12.0);
         }
         case HILLTOP -> base + 40.0 * Math.exp(-(r * r) / (this.size * this.size * 0.18)) - 2.0;
         case MOUNTAIN_VALLEY -> {
            // A valley floor along u between mountain flanks, a stream down it.
            double flank = Math.max(0.0, Math.abs(v) - this.size * 0.3);
            double h = base + flank * 0.35 + this.noise.fbm(x / 150.0, z / 150.0, 5, 0.55) * 18.0 * Math.min(1.0, flank / 100.0);
            yield this.valley(h, this.riverDistance(u, v, this.size * 0.05), 5.0, 30.0);
         }
         case RIDGE_SPUR -> {
            // A ridge running in from far away (negative u) to a rounded end at the middle, falling away on all sides.
            double d = segmentDistance(u, v, -this.size * 2.0, 0.0, 0.0, 0.0);
            double t = Math.min(1.0, d / (this.size * 0.45));
            double shoulder = 1.0 - t * t * (3.0 - 2.0 * t);
            yield base - 4.0 + 34.0 * shoulder + (d < this.size * 0.2 ? 2.0 : 0.0);
         }
         case LAKESIDE -> {
            double lake = Fast.hypot(u, v - this.size * 0.6) - this.size * 0.55 + this.warp.fbm(u / 300.0, v / 300.0, 3, 0.5) * 60.0;
            yield lake < 0.0 ? SEA - 3.0 - Math.min(10.0, -lake / 12.0) : Math.min(base, SEA + 1.0 + lake / 10.0);
         }
      };
   }

   /**
    * Distance from the bend's river: it comes in from far out on +u, loops round the middle at radius `loopR` and goes
    * back out, leaving a neck of land on the +u side between the two arms.
    */
   private double bendDistance(double u, double v) {
      double loopR = this.size * 0.45;
      double open = 0.5;
      double a = Math.atan2(v, u);
      double r = Fast.hypot(u, v);
      double arc = Math.abs(a) >= open ? Math.abs(r - loopR) : Double.MAX_VALUE;
      double e1x = loopR * Math.cos(open);
      double e1y = loopR * Math.sin(open);
      double in = segmentDistance(u, v, e1x, e1y, this.size * 1.6, this.size * 0.7);
      double out = segmentDistance(u, v, e1x, -e1y, this.size * 1.6, -this.size * 0.7);
      return Math.min(arc, Math.min(in, out)) + this.warp.fbm(u / 200.0, v / 200.0, 2, 0.5) * 6.0;
   }

   private static double segmentDistance(double px, double py, double ax, double ay, double bx, double by) {
      double dx = bx - ax;
      double dy = by - ay;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (py - ay) * dy) / len2));
      return Fast.hypot(px - (ax + dx * t), py - (ay + dy * t));
   }

   /** Land cut by a river: the bed below sea level within `width`, banks eased up over `blend`. */
   private double valley(double land, double distance, double width, double blend) {
      if (distance < width) {
         return SEA - 3.0 - (1.0 - distance / width) * 2.0;
      }

      double t = Math.min(1.0, (distance - width) / blend);
      double eased = t * t * (3.0 - 2.0 * t);
      return SEA + 1.0 + (land - SEA - 1.0) * eased;
   }

   @Override
   public double waterSurface(double x, double z) {
      return this.height(x, z) < SEA ? SEA : Double.NaN;
   }
}
