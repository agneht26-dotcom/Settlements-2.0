/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import com.settlements2.core.Fast;
import com.settlements2.core.city.Site;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.List;

/**
 * What a site offers an archetype (PLAN §7.1-7.2), measured round a point for a city of a given radius: the nearest
 * river and its width, the best river loop, the nearest sea or lake, the best hill, how steep the land is and which
 * way it runs. And where each kind of city would put its middle.
 */
public final class SiteFeatures {
   public final TerrainSource terrain;
   public final SiteAnalysis analysis;
   public final double x;
   public final double z;
   /** The walled radius of the city planned (blocks). */
   public final double radius;
   public final double unit;
   public final int patches;

   public double riverDistance = Double.MAX_VALUE;
   public double riverWidth;
   public double[] riverPoint;
   /** Unit normal of the river at riverPoint. */
   public double[] riverNormal;
   /** Share of directions in which a river surrounds meanderPoint (0..1). */
   public double meanderScore;
   public double[] meanderPoint;
   /** The direction of the neck of land out of the loop (radians, x towards z). */
   public double meanderNeck;
   public double waterDistance = Double.MAX_VALUE;
   public SiteAnalysis.WaterKind waterKind = SiteAnalysis.WaterKind.NONE;
   /** The nearest open sea (the terrain's ocean, not a lake or river), blocks; MAX_VALUE where none is near (0y.6). */
   public double seaDistance = Double.MAX_VALUE;
   public SiteAnalysis.Peak peak;
   public double peakDistance = Double.MAX_VALUE;
   /** Mean gradient of the land within the radius (blocks per block). */
   public double meanSlope;
   /** The direction (radians, 0..pi) along which the land changes least: a valley's or a ridge's line. */
   public double valleyAngle;

   private SiteFeatures(TerrainSource terrain, SiteAnalysis analysis, double x, double z, int patches, double unit) {
      this.terrain = terrain;
      this.analysis = analysis;
      this.x = x;
      this.z = z;
      this.patches = patches;
      this.unit = unit;
      this.radius = radius(patches, unit);
   }

   /**
    * The walled radius of a city of this many patches (blocks), which the recipes' requirements are measured by (the
    * atlas's harbours, LIST-40 1n.14, read it before the site is planned).
    */
   public static double radius(int patches, double unit) {
      return (10.0 + patches * 3.0) * unit;
   }

   public static SiteFeatures measure(TerrainSource terrain, SiteAnalysis analysis, double x, double z, int patches, double unit) {
      SiteFeatures f = new SiteFeatures(terrain, analysis, x, z, patches, unit);
      f.measureRiver();
      f.measureMeander();
      f.measureWater();
      f.measurePeak();
      f.measureSlope();
      f.measureValley();
      return f;
   }

   private void measureRiver() {
      for (SiteAnalysis.River river : this.analysis.rivers) {
         List<double[]> line = river.line();
         for (int i = 0; i < line.size(); i++) {
            double[] p = line.get(i);
            double d = Fast.hypot(p[0] - this.x, p[1] - this.z);
            if (d < this.riverDistance) {
               double[] a = line.get(Math.max(0, i - 4));
               double[] b = line.get(Math.min(line.size() - 1, i + 4));
               double tx = b[0] - a[0];
               double tz = b[1] - a[1];
               double tl = Fast.hypot(tx, tz);
               if (tl < 1e-6) {
                  continue;
               }

               this.riverDistance = d;
               this.riverWidth = river.widths().get(i);
               this.riverPoint = p;
               this.riverNormal = new double[]{-tz / tl, tx / tl};
            }
         }
      }
   }

   private static final int RAYS = 32;

   /** Which of RAYS directions from (px, pz) meet river water within `length` blocks. */
   private boolean[] riverRays(double px, double pz, double length) {
      boolean[] hit = new boolean[RAYS];
      for (int k = 0; k < RAYS; k++) {
         double a = k * 2.0 * Math.PI / RAYS;
         double cos = Math.cos(a);
         double sin = Math.sin(a);
         for (double t = 6.0; t <= length; t += 6.0) {
            if (this.analysis.waterAt(px + cos * t, pz + sin * t) == SiteAnalysis.WaterKind.RIVER) {
               hit[k] = true;
               break;
            }
         }
      }

      return hit;
   }

   private void measureMeander() {
      if (this.analysis.rivers.isEmpty()) {
         return;
      }

      // The city sits well inside the loop (half its radius from the water) and the river surrounds it: a point
      // beside a straight river sees it in at most half the directions.
      double step = this.radius / 4.0;
      double best = -1.0;
      for (double dx = -this.radius * 1.5; dx <= this.radius * 1.5; dx += step) {
         for (double dz = -this.radius * 1.5; dz <= this.radius * 1.5; dz += step) {
            double px = this.x + dx;
            double pz = this.z + dz;
            if (this.terrain.unfit(px, pz) || this.analysis.shoreAt(px, pz) < this.radius * 0.5) {
               continue;
            }

            boolean[] hit = this.riverRays(px, pz, this.radius * 2.5);
            int count = 0;
            for (boolean h : hit) {
               count += h ? 1 : 0;
            }

            double score = (double)count / RAYS;
            double rank = score - Fast.hypot(dx, dz) / this.radius * 0.1;
            if (rank > best) {
               best = rank;
               this.meanderScore = score;
               this.meanderPoint = new double[]{px, pz};
               this.meanderNeck = middleOfLongestGap(hit);
            }
         }
      }
   }

   /** The direction in the middle of the longest run of rays that met no river. */
   private static double middleOfLongestGap(boolean[] hit) {
      int bestStart = 0;
      int bestLen = 0;
      for (int s = 0; s < RAYS; s++) {
         int len = 0;
         while (len < RAYS && !hit[(s + len) % RAYS]) {
            len++;
         }

         if (len > bestLen) {
            bestLen = len;
            bestStart = s;
         }
      }

      return (bestStart + (bestLen - 1) / 2.0) * 2.0 * Math.PI / RAYS;
   }

   private void measureWater() {
      double reach = this.radius * 2.5;
      SiteAnalysis a = this.analysis;
      for (int i = 0; i < a.n; i++) {
         for (int j = 0; j < a.n; j++) {
            SiteAnalysis.WaterKind kind = a.water[a.index(i, j)];
            if (kind != SiteAnalysis.WaterKind.SEA && kind != SiteAnalysis.WaterKind.LAKE) {
               continue;
            }

            double d = Fast.hypot(a.x(i) - this.x, a.z(j) - this.z);
            if (d < reach && d < this.waterDistance) {
               this.waterDistance = d;
               this.waterKind = kind;
            }

            // (A frozen ocean is no harbour's sea: the 29th list's 1a.15, "no harbour settlement, if the ocean near it is
            // frozen ocean biome".)
            if (d < reach && d < this.seaDistance && kind == SiteAnalysis.WaterKind.SEA && this.terrain.ocean(a.x(i), a.z(j))
               && !this.terrain.frozenOcean(a.x(i), a.z(j))) {
               this.seaDistance = d;
            }
         }
      }
   }

   private void measurePeak() {
      double best = Double.NEGATIVE_INFINITY;
      for (SiteAnalysis.Peak p : this.analysis.peaks) {
         double d = Fast.hypot(p.x() - this.x, p.z() - this.z);
         if (d > this.radius * 1.5) {
            continue;
         }

         double score = p.prominence() - d / this.radius * 10.0;
         if (score > best) {
            best = score;
            this.peak = p;
            this.peakDistance = d;
         }
      }
   }

   private void measureSlope() {
      SiteAnalysis a = this.analysis;
      double sum = 0.0;
      int count = 0;
      for (int i = 0; i < a.n; i++) {
         for (int j = 0; j < a.n; j++) {
            int k = a.index(i, j);
            if (a.water[k] == SiteAnalysis.WaterKind.NONE && Fast.hypot(a.x(i) - this.x, a.z(j) - this.z) <= this.radius) {
               sum += a.slope[k];
               count++;
            }
         }
      }

      this.meanSlope = count == 0 ? 0.0 : sum / count;
   }

   private void measureValley() {
      double h0 = this.terrain.height(this.x, this.z);
      double best = Double.MAX_VALUE;
      for (int k = 0; k < 18; k++) {
         double a = k * Math.PI / 18.0;
         double cost = 0.0;
         for (double t : new double[]{-0.9, -0.6, -0.3, 0.3, 0.6, 0.9}) {
            double px = this.x + Math.cos(a) * t * this.radius;
            double pz = this.z + Math.sin(a) * t * this.radius;
            cost += Math.abs(this.terrain.height(px, pz) - h0) + (this.terrain.unfit(px, pz) ? 30.0 : 0.0);
         }

         if (cost < best) {
            best = cost;
            this.valleyAngle = a;
         }
      }
   }

   /** Whether the site has a named feature: flat, hilly, river, meander, sea, lake, water, peak. */
   public boolean has(String feature) {
      return switch (feature) {
         case "flat" -> this.meanSlope < 0.08;
         case "hilly" -> this.meanSlope > 0.15;
         case "river" -> this.riverDistance < this.radius * 0.6;
         case "meander" -> this.meanderScore >= 0.6;
         case "sea" -> this.waterKind == SiteAnalysis.WaterKind.SEA && this.waterDistance < this.radius * 1.5;
         case "lake" -> this.waterKind == SiteAnalysis.WaterKind.LAKE && this.waterDistance < this.radius * 1.5;
         case "water" -> this.waterDistance < this.radius * 1.5;
         case "peak" -> this.peak != null && this.peak.prominence() >= 15.0 && this.peakDistance < this.radius;
         default -> false;
      };
   }

   /** Whether every requirement the recipe gives holds here. */
   public boolean meets(Recipe.Requires r) {
      if (r.riverMinWidth() >= 0.0
         && (this.riverDistance > r.riverMaxDistance() * this.radius || this.riverWidth < r.riverMinWidth() || this.riverWidth > r.riverMaxWidth())) {
         return false;
      }

      if (r.meanderMinScore() >= 0.0 && this.meanderScore < r.meanderMinScore()) {
         return false;
      }

      if (r.water() && this.waterDistance > r.waterMaxDistance() * this.radius) {
         return false;
      }

      if (r.sea() && this.seaDistance > r.waterMaxDistance() * this.radius) {
         return false;
      }

      if (r.peakMinProminence() >= 0.0
         && (this.peak == null || this.peak.prominence() < r.peakMinProminence() || this.peakDistance > r.peakMaxDistance() * this.radius)) {
         return false;
      }

      return r.maxSlope() < 0.0 || this.meanSlope <= r.maxSlope();
   }

   /** Where the city's middle goes, and the direction (radians) its citadel should face if the recipe asks. */
   public record Placement(double x, double z, double facing) {
   }

   /** The best flat middle at most `limit` blocks from the site (where a recipe's own choice is too far). */
   public Placement near(double limit) {
      double[] flat = new Site(this.terrain, this.analysis, this.x, this.z, this.unit).bestCentre(this.patches, limit);
      return new Placement(flat[0], flat[1], 0.0);
   }

   public Placement place(Recipe.Centre centre) {
      double[] flat = new Site(this.terrain, this.analysis, this.x, this.z, this.unit).bestCentre(this.patches);
      Placement fallback = new Placement(flat[0], flat[1], 0.0);
      return switch (centre) {
         case FLAT -> fallback;
         case RIVER -> this.riverBank(fallback);
         case MEANDER -> this.meanderPoint == null ? fallback : new Placement(this.meanderPoint[0], this.meanderPoint[1], this.meanderNeck);
         case SHORE -> this.shore(fallback);
         case PEAK -> this.peak == null ? fallback : new Placement(this.peak.x(), this.peak.z(), 0.0);
         case HILL_FOOT -> this.hillFoot(fallback);
      };
   }

   private Placement riverBank(Placement fallback) {
      if (this.riverPoint == null) {
         return fallback;
      }

      Placement best = fallback;
      double bestScore = Double.MAX_VALUE;
      for (SiteAnalysis.River river : this.analysis.rivers) {
         List<double[]> line = river.line();
         for (int i = 4; i + 4 < line.size(); i += 2) {
            double[] p = line.get(i);
            if (Fast.hypot(p[0] - this.x, p[1] - this.z) > this.radius * 0.6) {
               continue;
            }

            double[] a = line.get(i - 4);
            double[] b = line.get(i + 4);
            double tl = Fast.hypot(b[0] - a[0], b[1] - a[1]);
            if (tl < 1e-6) {
               continue;
            }

            double nx = -(b[1] - a[1]) / tl;
            double nz = (b[0] - a[0]) / tl;
            double off = river.widths().get(i) / 2.0 + 6.0 * this.unit;
            for (int side : new int[]{1, -1}) {
               double px = p[0] + nx * off * side;
               double pz = p[1] + nz * off * side;
               if (this.terrain.unfit(px, pz)) {
                  continue;
               }

               double score = this.terrain.slope(px, pz, 8.0) * 40.0 + Fast.hypot(px - this.x, pz - this.z) / this.radius * 3.0;
               if (score < bestScore) {
                  bestScore = score;
                  best = new Placement(px, pz, 0.0);
               }
            }
         }
      }

      return best;
   }

   /** Share of directions meeting sea or lake water within the radius. */
   private double openWater(double px, double pz) {
      int hits = 0;
      for (int k = 0; k < RAYS; k++) {
         double a = k * 2.0 * Math.PI / RAYS;
         for (double t = 6.0; t <= this.radius; t += 6.0) {
            SiteAnalysis.WaterKind w = this.analysis.waterAt(px + Math.cos(a) * t, pz + Math.sin(a) * t);
            if (w == SiteAnalysis.WaterKind.SEA || w == SiteAnalysis.WaterKind.LAKE) {
               hits++;
               break;
            }
         }
      }

      return (double)hits / RAYS;
   }

   private Placement shore(Placement fallback) {
      Placement best = fallback;
      double bestScore = Double.MAX_VALUE;
      double step = this.radius / 8.0;
      for (double dx = -this.radius * 1.5; dx <= this.radius * 1.5; dx += step) {
         for (double dz = -this.radius * 1.5; dz <= this.radius * 1.5; dz += step) {
            double px = this.x + dx;
            double pz = this.z + dz;
            double shore = this.analysis.shoreAt(px, pz);
            if (this.terrain.unfit(px, pz) || shore < 6.0 * this.unit || shore > 14.0 * this.unit) {
               continue;
            }

            double open = this.openWater(px, pz);
            if (open < 0.1) {
               continue; // the water is a river, not a bay
            }

            // A bay wraps round about 40% of the view.
            double score = Math.abs(open - 0.4) * 10.0 + this.terrain.slope(px, pz, 8.0) * 40.0 + Fast.hypot(dx, dz) / this.radius * 2.0;
            if (score < bestScore) {
               bestScore = score;
               best = new Placement(px, pz, 0.0);
            }
         }
      }

      return best;
   }

   private Placement hillFoot(Placement fallback) {
      if (this.peak == null) {
         return fallback;
      }

      Placement best = fallback;
      double bestScore = Double.MAX_VALUE;
      for (double f : new double[]{0.5, 0.7, 0.9}) {
         for (int k = 0; k < 24; k++) {
            double a = k * 2.0 * Math.PI / 24.0;
            double px = this.peak.x() + Math.cos(a) * f * this.radius;
            double pz = this.peak.z() + Math.sin(a) * f * this.radius;
            if (this.terrain.unfit(px, pz) || this.analysis.shoreAt(px, pz) < 10.0 * this.unit) {
               continue;
            }

            double drop = this.peak.height() - this.terrain.height(px, pz);
            double score = this.terrain.slope(px, pz, 8.0) * 40.0 - drop * 0.05 + Fast.hypot(px - this.x, pz - this.z) / this.radius * 2.0;
            if (score < bestScore) {
               bestScore = score;
               best = new Placement(px, pz, Math.atan2(this.peak.z() - pz, this.peak.x() - px));
            }
         }
      }

      return best;
   }

   /**
    * Up to `count` directions (radians) roads could come from: land on that side, well spread. Until the realm's
    * roads exist (M7) the city makes its own.
    */
   public List<Double> approaches(double cx, double cz, int count, Rnd rnd) {
      List<Double> valid = new ArrayList<>();
      for (int k = 0; k < 24; k++) {
         double a = k * 2.0 * Math.PI / 24.0;
         boolean dry = true;
         for (double f : new double[]{1.3, 1.8}) {
            dry &= !this.terrain.unfit(cx + Math.cos(a) * this.radius * f, cz + Math.sin(a) * this.radius * f);
         }

         if (dry) {
            valid.add(a);
         }
      }

      List<Double> out = new ArrayList<>();
      if (valid.isEmpty() || count <= 0) {
         return out;
      }

      out.add(valid.get(rnd.nextInt(0, valid.size())));
      while (out.size() < count) {
         double best = -1.0;
         Double pick = null;
         for (double a : valid) {
            double gap = Double.MAX_VALUE;
            for (double b : out) {
               gap = Math.min(gap, Math.abs(Math.IEEEremainder(a - b, 2.0 * Math.PI)));
            }

            if (gap > best) {
               best = gap;
               pick = a;
            }
         }

         if (pick == null || best < Math.toRadians(50.0)) {
            break;
         }

         out.add(pick);
      }

      return out;
   }

   @Override
   public String toString() {
      return String.format("slope %.3f, river %s, meander %.2f, water %s, peak %s", this.meanSlope,
         this.riverPoint == null ? "-" : String.format("%.0f@%.0f", this.riverWidth, this.riverDistance), this.meanderScore,
         this.waterDistance == Double.MAX_VALUE ? "-" : String.format("%s@%.0f", this.waterKind, this.waterDistance),
         this.peak == null ? "-" : String.format("%.0f@%.0f", this.peak.prominence(), this.peakDistance));
   }
}
