/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Prebuilt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Roads step 9 (docs/ROADS.md §11.17; the user's picks of 2026-11-11, docs/picks/roads-step9-roadside-2026-11-11.json,
 * "road side inns, but there should be a stable and a few housing structures and wells and a few farms"): the roadside
 * inns, small waystation hamlets beside the royal roads (R13: about every INN_APART blocks, by a river crossing where
 * one is near). Each is a lane off the road with the inn at its foot on one side and the stable on the other, a few houses
 * further along it, a well by the houses, and fields beyond: a hamlet's plan (CityPlan, tier
 * "hamlet": the village look) the towns' builder builds, our own templates only (the user's word). Worked out once from
 * the roads as saved (as RoadFurniture), so chunks made before and after a restart agree; the towns and the roads are
 * planned as before. A waystation stands clear of every road, its land off the towns' (`free`), on dry, gentle land.
 */
public final class Waystations {
   /** Blocks between two inns along a royal road (R13: about every 800 to 1200). */
   public static final double INN_APART = 1000.0;
   /** An inn's place is looked for this far before and after where it would fall (twice this ahead in spaced). */
   static final double SHIFT = 240.0;
   /** Places tried along the road this far apart. */
   static final double STEP = 12.0;
   /** Its lots stand this many blocks off the road's verge (v 0 is the verge's outer edge). */
   static final double GAP = 4.0;
   /** Its lane runs this far either side of its line (u 0). */
   static final double LANE_HALF = 1.5;
   /** The lots start this far either side of the lane's line. */
   static final double LANE_SIDE = 3.0;
   /** A house's lot: along the lane, back from it; its building's footprint inside it. */
   static final double HOUSE_ALONG = 14.0;
   /** How far a house's lot reaches over the front line towards the lane (to the street's paved edge: the doors' paths cross no seam). */
   static final double LOT_TO_LANE = 1.5;
   static final double HOUSE_DEEP = 16.0;
   static final double HOUSE_W = 9.0;
   static final double HOUSE_D = 10.0;
   /** Room between lots along the lane. */
   static final double APART = 3.0;
   /** The fields: so many strips, each this wide, this deep; beyond the lane's end and its well. */
   static final int STRIPS = 7;
   static final double STRIP = 10.0;
   static final double FIELD_DEEP = 28.0;
   /** The most the land may rise and fall over the hamlet (its lots and lane), and at its lane's foot from the road. */
   static final double ROUGH = 8.0;
   static final double FOOT_STEP = 2.0;
   /** A river crossing (a bridge) this near along the road is a good place for an inn (R13): its score this much better. */
   static final double CROSSING_NEAR = 200.0;
   static final double CROSSING_BONUS = 4.0;
   /** No inn this near a bridge's ramp along the road (the road stands high there). */
   static final double OFF_BRIDGE = 48.0;
   /** By a short bridge (over a brook: water under LONG_BRIDGE blocks across) this near only, from its ramps' ends (1k.15). */
   static final double OFF_SHORT = 16.0;
   static final int LONG_BRIDGE = RoadBridge.TIMBER_WIDE;
   /** The crops of its fields, in turn. */
   static final String[] CROPS = {"wheat", "carrots", "wheat", "potatoes", "wheat", "beetroots", "wheat"};

   /**
    * Where a waystation stands: its frame's foot (x, z), its frame's way along the road (ux, uz) and away from it (vx,
    * vz), square to the compass; its seed; and `back`, how far its lane runs on from its frame's foot to the road's verge
    * (0 by a road running square to the compass, more by a slanting one); `slant` the angle (radians, -45 to 45 degrees)
    * the frame's way away from the road must turn to be square to the road (1i.2: the hamlet's houses are turned by it).
    */
   public record Site(double x, double z, double ux, double uz, double vx, double vz, long seed, double back, double slant) {
      /** A site whose road runs square to its frame (no slant). */
      public Site(double x, double z, double ux, double uz, double vx, double vz, long seed, double back) {
         this(x, z, ux, uz, vx, vz, seed, back, 0.0);
      }

      /** The world point u blocks along the road and v away from it. */
      public double[] at(double u, double v) {
         return new double[]{this.x + this.ux * u + this.vx * v, this.z + this.uz * u + this.vz * v};
      }

      /** Its frame's {u, v} of a world point. */
      public double[] frame(double px, double pz) {
         double dx = px - this.x;
         double dz = pz - this.z;
         return new double[]{dx * this.ux + dz * this.uz, dx * this.vx + dz * this.vz};
      }

      /** Its box in the world {minX, minZ, maxX, maxZ}. */
      public double[] box() {
         double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         // (With its lane's run back to the road.)
         for (double[] c : new double[][]{{-U_EXT, 0.0}, {U_EXT, 0.0}, {-U_EXT, V_MAX}, {U_EXT, V_MAX}, {-LANE_SIDE, -this.back}, {LANE_SIDE, -this.back}}) {
            double[] p = this.at(c[0], c[1]);
            b[0] = Math.min(b[0], p[0]);
            b[1] = Math.min(b[1], p[1]);
            b[2] = Math.max(b[2], p[0]);
            b[3] = Math.max(b[3], p[1]);
         }

         return b;
      }

      /**
       * Its frame in pieces, FREE_ALONG along the road by FREE_DEEP back, each piece's box in the world: tighter than one
       * box round a frame set aslant (the towns' ground is asked about each).
       */
      public List<double[]> boxes() {
         return this.boxes(V_MAX);
      }

      /** The pieces of its frame's first `deep` blocks back from the road. */
      public List<double[]> boxes(double deep) {
         int pieces = Math.max(1, (int)Math.round(FREE_DEEP * deep / V_MAX));
         List<double[]> out = new ArrayList<>(FREE_ALONG * pieces);
         for (int i = 0; i < FREE_ALONG; i++) {
            for (int j = 0; j < pieces; j++) {
               double u0 = -U_EXT + 2.0 * U_EXT * i / FREE_ALONG;
               double u1 = -U_EXT + 2.0 * U_EXT * (i + 1) / FREE_ALONG;
               double v0 = deep * j / pieces;
               double v1 = deep * (j + 1) / pieces;
               double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
               for (double[] c : new double[][]{{u0, v0}, {u1, v0}, {u0, v1}, {u1, v1}}) {
                  double[] p = this.at(c[0], c[1]);
                  b[0] = Math.min(b[0], p[0]);
                  b[1] = Math.min(b[1], p[1]);
                  b[2] = Math.max(b[2], p[0]);
                  b[3] = Math.max(b[3], p[1]);
               }

               out.add(b);
            }
         }

         return out;
      }

      /** Whether the stable stands on the left of the lane (u below 0) and the inn on the right; else mirrored. */
      boolean stableLeft() {
         return (this.seed >>> 7 & 1L) == 0L;
      }
   }

   /** The inn's room (blocks along the lane, back from it): its biggest template's, and the stable's and a well's. */
   static final double[] INN = room("inn", 25.0, 29.0);
   static final double[] STABLE = room("stable_village", 35.0, 41.0);
   static final double[] WELL = room("well", 11.0, 13.0);
   /** The lane's length: past the inn and two houses on its side, and the stable and two houses on the other. */
   static final double LANE_END = GAP + Math.max(INN[0] + 2.0 * (HOUSE_ALONG + APART) + WELL[0] + APART, STABLE[0] + 2.0 * (HOUSE_ALONG + APART)) + APART;
   /** The frame's extent either side of the lane (u): the stable's side the wider (either side, as the hamlet is mirrored). */
   static final double U_EXT = LANE_SIDE + Math.max(Math.max(STABLE[1], INN[1]), HOUSE_DEEP) + 2.0;
   static final double FIELDS_FROM = LANE_END + WELL[1] + APART;
   static final double V_MAX = FIELDS_FROM + FIELD_DEEP;
   /** The frame's pieces for the towns' ground (Site.boxes). */
   static final int FREE_ALONG = 4;
   static final int FREE_DEEP = 3;
   /** The inn's core: its lane's first stretch with the inn and the stable either side (Rules.deep for the core only). */
   public static final double CORE_V = GAP + Math.max(INN[0], STABLE[0]) + APART;

   /**
    * The rules places are found by: how far along the road from a bridge, how deep the inn's frame must be clear (V_MAX
    * all of it, CORE_V its core), the most a camp's land may rise and fall. RULES is the game's; others for the smoke's
    * comparison of what fits.
    */
   public record Rules(double offBridge, double deep, double campRough, double innApart, double campApart) {
      /** The inns and camps as far apart as they were before 1h.10's settings. */
      public Rules(double offBridge, double deep, double campRough) {
         this(offBridge, deep, campRough, INN_APART, CAMP_APART);
      }
   }

   public static final Rules RULES = new Rules(OFF_BRIDGE, V_MAX, Waystations.CAMP_ROUGH);

   /** The rules with the inns and camps as far apart as the settings say (1h.10). */
   public static Rules rules(RoadOptions opts) {
      return new Rules(OFF_BRIDGE, V_MAX, CAMP_ROUGH, opts.innApart(), opts.campApart());
   }

   private Waystations() {
   }

   /**
    * A kind's room along its front and back from it: its biggest template's (Prebuilt.rooms; the forms of the id's
    * start where it names one), else the given.
    */
   private static double[] room(String name, double along, double deep) {
      String kind = name.contains("_") ? name.substring(0, name.indexOf('_')) : name;
      double[][] rooms = Prebuilt.rooms(kind);
      if (name.contains("_")) {
         // (A stable's village form: the town's is wider than a waystation needs.)
         double[] best = null;
         for (double[] r : rooms) {
            if (r[0] <= along + 1e-6 && r[1] <= deep + 1e-6 && (best == null || r[0] * r[1] > best[0] * best[1])) {
               best = r;
            }
         }

         return best != null ? best : new double[]{along, deep};
      }

      return rooms.length > 0 ? rooms[0] : new double[]{along, deep};
   }

   /**
    * The waystations along the royal roads, about every INN_APART over the whole network (spaced), each the best place
    * within 2 SHIFT on either side of the road (gentle land, a bridge near), none where no place fits. `free` says
    * whether a box {minX, minZ, maxX, maxZ} is clear of the towns' land.
    */
   public static List<Site> of(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free) {
      return of(lines, land, free, RoadOptions.world());
   }

   /** As above by these settings (1h.10): none with the inns switched off, else as far apart as set. */
   public static List<Site> of(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free, RoadOptions opts) {
      return opts.inns() ? of(lines, land, free, rules(opts)) : new ArrayList<>();
   }

   /** As of(lines, land, free) by other rules (the smoke's comparison). */
   public static List<Site> of(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free, Rules rules) {
      List<Site> out = new ArrayList<>();
      return spaced(lines, RoadClass.ROYAL, rules.innApart(), 2.0 * SHIFT, (l, k, run, side, score) -> site(lines, l, k, run, side, land, free, out, score, rules),
         s -> new double[]{s.x(), s.z()}, out);
   }

   /** A place tried at point k of a line on its right (side 1) or left (-1): what is put there, or null; its score in score[0] (lower is better). */
   interface Fit<T> {
      T at(RoadLine l, int k, double[] run, int side, double[] score);
   }

   /** Places this far from a line's end at least (the merge's joins, a town's gate). */
   static final double LINE_END = 24.0;
   /** Places are `apart` blocks apart along the roads, about: this share of it in a straight line. */
   static final double APART_SHARE = 0.8;

   /**
    * Places along every line of a class, spaced over the whole network (the merge cuts roads into many short lines: marks
    * along each line on its own left most without any, 103 of 130 trade lines under 700 in the 4096 run of 2026-11-11):
    * the lines longest first; along each, wherever no place lies within APART_SHARE of `apart`, the best fit (either
    * side) within `window` further along is taken, and the search goes on past it. Into `out`, which is returned.
    */
   static <T> List<T> spaced(List<RoadLine> lines, RoadClass cls, double apart, double window, Fit<T> fit, java.util.function.Function<T, double[]> where,
      List<T> out) {
      List<RoadLine> order = new ArrayList<>();
      for (RoadLine l : lines) {
         if (l.cls == cls && l.size() >= 5) {
            order.add(l);
         }
      }

      // (A stable sort: lines of the same length keep their order, so the same roads always give the same places.)
      order.sort(java.util.Comparator.comparingDouble(RoadLine::length).reversed());
      double near = apart * APART_SHARE;
      for (RoadLine l : order) {
         int n = l.size();
         double[] run = new double[n];
         for (int k = 1; k < n; k++) {
            run[k] = run[k - 1] + Fast.hypot(l.x[k] - l.x[k - 1], l.z[k] - l.z[k - 1]);
         }

         double length = run[n - 1];
         int k = 0;
         while (k < n - 2 && run[k] < LINE_END) {
            k++;
         }

         while (k < n - 2 && run[k] <= length - LINE_END) {
            if (taken(l.x[k], l.z[k], near, out, where)) {
               k++;
               continue;
            }

            T best = null;
            double bestScore = Double.MAX_VALUE;
            int bestK = -1;
            double last = -Double.MAX_VALUE;
            int j = k;
            for (; j < n - 2 && run[j] <= Math.min(length - LINE_END, run[k] + window); j++) {
               if (run[j] - last < STEP) {
                  continue;
               }

               last = run[j];
               if (taken(l.x[j], l.z[j], near, out, where)) {
                  continue;
               }

               for (int side = -1; side <= 1; side += 2) {
                  double[] score = new double[1];
                  T t = fit.at(l, j, run, side, score);
                  if (t != null && score[0] < bestScore) {
                     bestScore = score[0];
                     best = t;
                     bestK = j;
                  }
               }
            }

            if (best != null) {
               out.add(best);
               k = bestK + 1;
            } else {
               k = Math.max(j, k + 1);
            }
         }
      }

      return out;
   }

   private static <T> boolean taken(double x, double z, double near, List<T> out, java.util.function.Function<T, double[]> where) {
      for (T t : out) {
         double[] p = where.apply(t);
         if (Fast.hypot(p[0] - x, p[1] - z) < near) {
            return true;
         }
      }

      return false;
   }

   /**
    * The waystation at point k of a royal line on its right (side 1) or left (-1), or null where it does not fit; its
    * score (the land's rise and fall, less CROSSING_BONUS by a bridge) put in score[0].
    */
   static Site site(List<RoadLine> lines, RoadLine l, int k, double[] run, int side, TerrainSource land, Predicate<double[]> free, List<Site> made,
      double[] score, Rules rules) {
      int n = l.size();
      if (k < 2 || k > n - 3) {
         return null;
      }

      // (Never by a bridge's ramp or deck; a crossing a little way off is good, R13. LIST-39 1k.15: since 1j.2 every brook is
      // bridged, and no inn stood within OFF_BRIDGE of any of them (the user's world: none at all, 970 places turned down
      // by a bridge in the 4096 smoke): OFF_BRIDGE by a long bridge, whose ramps raise the road, OFF_SHORT by a short one.)
      boolean crossing = false;
      int runFrom = -1;
      for (int j = 0; j < n; j++) {
         if (Profile.bridged(l.flag[j])) {
            runFrom = runFrom < 0 || !Profile.bridged(l.flag[j - 1]) ? j : runFrom;
            int wet = 0;
            for (int m = runFrom; m < n && Profile.bridged(l.flag[m]); m++) {
               wet += l.flag[m] == Profile.WATER ? 1 : 0;
            }

            double off = wet >= LONG_BRIDGE ? rules.offBridge() : Math.min(rules.offBridge(), OFF_SHORT);
            double d = Math.abs(run[j] - run[k]);
            if (d < off) {
               return no(0);
            }

            crossing |= d < CROSSING_NEAR;
         }
      }

      int a = Math.max(0, k - 6);
      int b = Math.min(n - 1, k + 6);
      double tx = l.x[b] - l.x[a];
      double tz = l.z[b] - l.z[a];
      double t = Fast.hypot(tx, tz);
      if (t < 1e-9) {
         return null;
      }

      tx /= t;
      tz /= t;
      // (Right of a way (fx, fz) is (-fz, fx); the lane's foot past the paving and the verge.)
      double vx = -tz * side;
      double vz = tx * side;
      double edge = RoadChunk.half(l.cls) + RoadChunk.verge(l.cls);
      double fx = l.x[k] + vx * edge;
      double fz = l.z[k] + vz * edge;
      long seed = Math.floorMod((long)Math.floor(fx) * 341873128712L + (long)Math.floor(fz) * 132897987541L, Long.MAX_VALUE);
      seed ^= seed >>> 29;
      seed *= 0x9E3779B97F4A7C15L;
      // The frame square to the compass (the 36th list's screenshots 1h.34/1h.35, "wat is this empty space for": by a
      // slanting road the hamlet stood aslant, and as the templates turn by quarter turns only and LandmarkSite finds
      // their room square to the compass, its stable and wells were left unbuilt, paved, and its inn a building the size
      // of its lot): away from the road the nearest of the four ways, and set back from the verge just so far that its
      // near corner stays off it (and a block more); its lane runs on from its foot to the road.
      boolean alongX = Math.abs(vx) >= Math.abs(vz);
      double wx = alongX ? Math.signum(vx) : 0.0;
      double wz = alongX ? 0.0 : Math.signum(vz);
      double cos = vx * wx + vz * wz;
      double sin = Math.abs(vx * wz - vz * wx);
      double back = sin < 1e-9 ? 0.0 : U_EXT * sin / cos + 1.0;
      // (Right-handed whichever side: v is u turned a quarter, as along the road.)
      // (1i.2, the user's 37th list: "don't be afraid to set roadside sites' procedural houses diagonally, turned to the road".
      // The inn, stable and well are templates and stay square to the compass; the houses are built from polygons, so each
      // is turned by the slant of the road from its frame.)
      double slant = Math.atan2(wx * vz - wz * vx, wx * vx + wz * vz);
      Site s = new Site(fx + wx * back, fz + wz * back, wz, -wx, wx, wz, seed, back, slant);
      double[] box = s.box();
      for (Site o : made) {
         if (Fast.hypot(o.x() - s.x(), o.z() - s.z()) < rules.innApart() * 0.5) {
            return no(1);
         }
      }

      // (The lane's foot near the road's top first: one read.)
      if (Math.abs(land.height(fx, fz) - l.y[k]) > FOOT_STEP) {
         return no(2);
      }

      for (double[] piece : s.boxes(rules.deep())) {
         if (!free.test(piece)) {
            return no(3);
         }
      }

      // Clear of every road: its own stays on the near side of the verge's edge along the hamlet's front; others keep
      // their paving and verge out of the hamlet's frame.
      for (RoadLine o : lines) {
         double reach = o == l ? 0.0 : RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 2.0;
         for (int i : o.segments(box[0] - reach - 2.0, box[1] - reach - 2.0, box[2] + reach + 2.0, box[3] + reach + 2.0, 0.0)) {
            for (int j = i - 1; j <= i; j++) {
               double[] f = s.frame(o.x[j], o.z[j]);
               if (Math.abs(f[0]) > U_EXT + reach || f[1] > rules.deep() + reach) {
                  continue;
               }

               if (o == l ? f[1] > -edge + 1.5 : f[1] > -reach) {
                  return no(4);
               }
            }
         }
      }

      // The land: dry over the whole frame, gently rising and falling over its lots and lane, its lane's foot near the road's top.
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double u = -U_EXT; u <= U_EXT; u += 4.0) {
         for (double v = 0.0; v <= rules.deep(); v += 4.0) {
            double[] p = s.at(u, v);
            if (land.unfit(p[0], p[1])) {
               return no(5);
            }

            if (v <= Math.min(FIELDS_FROM, rules.deep())) {
               double h = land.height(p[0], p[1]);
               lo = Math.min(lo, h);
               hi = Math.max(hi, h);
               if (hi - lo > ROUGH) {
                  return no(6);
               }
            }
         }
      }

      score[0] = hi - lo - (crossing ? CROSSING_BONUS : 0.0);
      return s;
   }

   /**
    * A waystation's plan: the lane from the road's verge out to its end (a street), the inn at its foot on one side
    * and the stable on the other, their fronts to the lane, two houses past each, one well by the
    * inn's houses, STRIPS fields beyond. Tier "hamlet": the hamlet's look and houses.
    */
   public static CityPlan plan(Site s) {
      return plan(s, ALL);
   }

   /** Every plot kept: bit i for plot i of plan's order (0 the inn, 1-2 its houses, 3 its well, 4 the stable, 5-6 its houses, 7-13 the fields). */
   public static final long ALL = (1L << 14) - 1L;
   /** The plots always kept (the inn and the stable): the core. */
   public static final long CORE = 1L | 1L << 4;
   /** The plots on the lane, by number, with the lane's end past each (the lane goes no further than its last kept plot). */
   static final int[] ON_LANE = {1, 2, 3, 5, 6};

   /**
    * A waystation's plan with only the plots of `keep` (and always the core): where the towns' farms, fields or water
    * leave no room for some houses, wells or fields (the 4096 run of 2026-11-11: the whole hamlet fitted nowhere by the
    * royal roads), those are left out and the lane ends past the last plot kept on it.
    */
   public static CityPlan plan(Site s, long keep) {
      keep |= CORE;
      double m = s.stableLeft() ? 1.0 : -1.0;
      List<CityPlan.Plot> plots = new ArrayList<>();
      // The inn on the right (u > 0 unmirrored), its front on the lane at the foot.
      double v = GAP;
      plots.add(work(s, m, "inn", v, INN, 1.0));
      v += INN[0] + APART;
      for (int h = 0; h < 2; h++) {
         plots.add(house(s, m, v, 1.0, h));
         v += HOUSE_ALONG + APART;
      }

      plots.add(work(s, m, "well", v, WELL, 1.0));
      // The stable on the left, two houses past it.
      v = GAP;
      plots.add(work(s, m, "stable", v, STABLE, -1.0));
      v += STABLE[0] + APART;
      for (int h = 0; h < 2; h++) {
         plots.add(house(s, m, v, -1.0, h + 2));
         v += HOUSE_ALONG + APART;
      }

      // (No second well at the lane's end: it stood a few blocks from the first, LIST-38 1j.18, the user 2026-11-14: "wells too
      // close to eachother, i have already told u many times, that shouldnt happen.")
      // The fields beyond, strips back from the lane's end.
      double total = STRIPS * STRIP;
      for (int f = 0; f < STRIPS; f++) {
         double u0 = -total / 2.0 + f * STRIP;
         plots.add(new CityPlan.Plot("field", null, CROPS[(int)Math.floorMod(f + (s.seed() >>> 11), (long)CROPS.length)], 0, "farm",
            rect(s, m, u0 + 0.5, FIELDS_FROM, u0 + STRIP - 0.5, V_MAX), null, "none", null, List.of()));
      }

      double end = laneEnd(keep);
      List<CityPlan.Plot> kept = new ArrayList<>();
      for (int i = 0; i < plots.size(); i++) {
         if ((keep >>> i & 1L) != 0L) {
            kept.add(plots.get(i));
         }
      }

      // (From a block into the road's verge: past its frame's foot by its run back to the road, by a slanting road.)
      List<double[]> lane = List.of(s.at(0.0, -1.0 - s.back()), s.at(0.0, end));
      double[] c = s.at(0.0, V_MAX / 2.0);
      return new CityPlan("settlements2:waystation", "hamlet", c[0], c[1], 2.75, List.of(), List.of(lane), List.of(), List.of(), List.of(), List.of(), kept,
         List.of(), List.of(), List.of());
   }

   /** How far the lane runs for the plots of `keep`: to its end where a field is kept, else past the last plot kept beside it. */
   static double laneEnd(long keep) {
      if ((keep >>> 7) != 0L) {
         return LANE_END;
      }

      double end = GAP + Math.max(INN[0], STABLE[0]);
      for (int i : ON_LANE) {
         if ((keep >>> i & 1L) != 0L) {
            end = Math.max(end, onLane(i)[1]);
         }
      }

      return end + APART;
   }

   /** Plot i's stretch of the lane {from, to} (i in ON_LANE), as plan lays them. */
   static double[] onLane(int i) {
      double v = i <= 3 ? GAP + INN[0] + APART : GAP + STABLE[0] + APART;
      int n = i <= 3 ? i - 1 : i - 5;
      v += n * (HOUSE_ALONG + APART);
      return new double[]{v, v + (i == 3 ? WELL[0] : HOUSE_ALONG)};
   }

   /**
    * NOT USED in the game (the user's pick of 2026-11-12, "Whole hamlet only": an inn only where all of it fits).
    * Which plots of a waystation fit (a keep mask for plan): each past the core whose lot (its outline's box) is clear of
    * the towns' ground (`free`) and dry. Fields and houses are only kept as a few: fewer than KEEP_HOUSES houses or
    * KEEP_FIELDS fields and the waystation is not built (-1).
    */
   public static long keep(Site s, TerrainSource land, Predicate<double[]> free) {
      CityPlan all = plan(s, ALL);
      long keep = CORE;
      int houses = 0;
      int fields = 0;
      for (int i = 0; i < all.plots().size(); i++) {
         if ((CORE >>> i & 1L) != 0L) {
            continue;
         }

         double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (double[] q : all.plots().get(i).outline()) {
            b[0] = Math.min(b[0], q[0]);
            b[1] = Math.min(b[1], q[1]);
            b[2] = Math.max(b[2], q[0]);
            b[3] = Math.max(b[3], q[1]);
         }

         boolean fits = free.test(b);
         for (double x = b[0]; fits && x <= b[2]; x += 4.0) {
            for (double z = b[1]; fits && z <= b[3]; z += 4.0) {
               fits = !land.unfit(x, z);
            }
         }

         if (fits) {
            keep |= 1L << i;
            houses += i == 1 || i == 2 || i == 5 || i == 6 ? 1 : 0;
            fields += i >= 7 ? 1 : 0;
         }
      }

      return houses < KEEP_HOUSES || fields < KEEP_FIELDS ? -1L : keep;
   }

   /** A waystation has at least this many houses and fields ("a few houses ... a few farms", the user's pick). */
   static final int KEEP_HOUSES = 2;
   static final int KEEP_FIELDS = 2;

   /** A landmark's lot beside the lane on `onSide` (1 the inn's, -1 the stable's), from v along it, its room {along, deep}. */
   private static CityPlan.Plot work(Site s, double m, String kind, double v, double[] room, double onSide) {
      double near = LANE_SIDE * onSide;
      double far = (LANE_SIDE + room[1]) * onSide;
      List<double[]> foot = rect(s, m, Math.min(near, far), v, Math.max(near, far), v + room[0]);
      List<double[]> outline = grow(s, m, Math.min(near, far), v, Math.max(near, far), v + room[0], 1.0);
      List<double[]> front = List.of(s.at(near * m, v), s.at(near * m, v + room[0]));
      return new CityPlan.Plot("landmark", kind, null, 1, "farm", outline, front, "none", foot, List.of());
   }

   /** A house's lot beside the lane on `onSide`, from v along it; its building's footprint at the lot's front, a storey or two. */
   private static CityPlan.Plot house(Site s, double m, double v, double onSide, int which) {
      double near = LANE_SIDE * onSide;
      // (1i.2: the footprint turned by the road's slant about its middle, pushed out from the lane where its corner would
      // come within half a block of it; the lot grown to hold it.)
      double c = Math.abs(Math.cos(s.slant()));
      double sn = Math.abs(Math.sin(s.slant()));
      double halfAcross = (HOUSE_D * c + HOUSE_W * sn) / 2.0;
      double mid = Math.max(LANE_SIDE + 2.0 + HOUSE_D / 2.0, LANE_SIDE + 0.5 + halfAcross);
      double far = Math.max(LANE_SIDE + HOUSE_DEEP, mid + halfAcross + 0.5) * onSide;
      // (The lot reaches the lane's paved edge, a block nearer than the front line: else a block of no one's lay between its yard and the
      // street, the door's path could not cross it, and the door turned to a side of the house.)
      double reach = (LANE_SIDE - LOT_TO_LANE) * onSide;
      List<double[]> outline = rect(s, m, Math.min(reach, far), v, Math.max(reach, far), v + HOUSE_ALONG);
      double[] mid2 = s.at(mid * onSide * m, v + HOUSE_ALONG / 2.0);
      List<double[]> foot = new ArrayList<>();
      double cs = Math.cos(s.slant());
      double sw = Math.sin(s.slant());
      for (double[] k : new double[][]{{-1.0, -1.0}, {1.0, -1.0}, {1.0, 1.0}, {-1.0, 1.0}}) {
         // (The corner's offset in the frame: across the lane (mirrored as the lots are), then along it; turned in the world.)
         double ox = s.ux() * k[0] * HOUSE_D / 2.0 * m + s.vx() * k[1] * HOUSE_W / 2.0;
         double oz = s.uz() * k[0] * HOUSE_D / 2.0 * m + s.vz() * k[1] * HOUSE_W / 2.0;
         foot.add(new double[]{mid2[0] + ox * cs - oz * sw, mid2[1] + ox * sw + oz * cs});
      }

      List<double[]> front = List.of(s.at(near * m, v), s.at(near * m, v + HOUSE_ALONG));
      int storeys = (int)(s.seed() >>> (20 + which) & 1L) + 1;
      return new CityPlan.Plot("house", null, null, storeys, "farm", outline, front, "none", foot, List.of());
   }

   /** The frame's rectangle u0..u1 x v0..v1 (u mirrored by m) as a ring of world points. */
   private static List<double[]> rect(Site s, double m, double u0, double v0, double u1, double v1) {
      List<double[]> ring = new ArrayList<>();
      ring.add(s.at(u0 * m, v0));
      ring.add(s.at(u1 * m, v0));
      ring.add(s.at(u1 * m, v1));
      ring.add(s.at(u0 * m, v1));
      return ring;
   }

   /** rect() grown by `by` all round, not past the road side (v 0). */
   private static List<double[]> grow(Site s, double m, double u0, double v0, double u1, double v1, double by) {
      return rect(s, m, u0 - by, Math.max(0.0, v0 - by), u1 + by, v1 + by);
   }

   /**
    * Blocks between two travellers' camps along a trade road (the user's picks of 2026-11-11: our pillagers' tents, "Fewer,
    * ~1500": trade roads only, none on the royal roads; docs/picks/roads-step9-looks-2026-11-11.json).
    */
   public static final double CAMP_APART = 1500.0;
   /** A camp is looked for this far before and after where it would fall (twice this ahead in spaced). */
   static final double CAMP_SHIFT = 160.0;
   /** A camp this far from an inn's lane at least. */
   static final double CAMP_OFF_INN = 300.0;
   /**
    * The most the land may rise and fall under a camp (it levels its own ground; 2 found 4 camps at 4096, 4 twice as many,
    * the 2026-11-11 run's comparison).
    */
   static final double CAMP_ROUGH = 4.0;
   /** A camp's road-side edge this many blocks past its road's verge. */
   public static final int CAMP_GAP = 3;

   /**
    * A travellers' camp (Camps.travellers): its road-side corner (x, z), the side its road lies on (0 north, 1 east, 2 south,
    * 3 west), the ground it is laid on.
    */
   public record Camp(int x, int z, int way, int base) {
      /** How far round its box no lamp stands (the 39th list's 1k.32: "no lamp post should generate right in front of the raodside camp"). */
      public static final int CLEAR = 4;

      /** Whether x, z is on the camp or right before it (its box and CLEAR round it): no lamp there. */
      public boolean fronts(int x, int z) {
         int[] b = this.box();
         return x >= b[0] - CLEAR && x <= b[2] + CLEAR && z >= b[1] - CLEAR && z <= b[3] + CLEAR;
      }

      /** Its blocks' box {minX, minZ, maxX, maxZ}. */
      public int[] box() {
         int[] away = away(this.way);
         int[] along = {away[1], -away[0]};
         int ax = this.x + along[0] * (com.settlements2.core.world.Camps.CAMP_ALONG - 1);
         int az = this.z + along[1] * (com.settlements2.core.world.Camps.CAMP_ALONG - 1);
         int bx = this.x + away[0] * (com.settlements2.core.world.Camps.CAMP_DEEP - 1);
         int bz = this.z + away[1] * (com.settlements2.core.world.Camps.CAMP_DEEP - 1);
         int fx = ax + bx - this.x;
         int fz = az + bz - this.z;
         return new int[]{Math.min(Math.min(this.x, ax), Math.min(bx, fx)), Math.min(Math.min(this.z, az), Math.min(bz, fz)),
            Math.max(Math.max(this.x, ax), Math.max(bx, fx)), Math.max(Math.max(this.z, az), Math.max(bz, fz))};
      }

      /** Whether its box, with the way out to the road (LIST-38 1j.22: CAMP_GAP toward it), touches the chunk. */
      public boolean touches(int cx, int cz) {
         int[] b = this.box();
         int[] away = away(this.way);
         b[0] -= away[0] > 0 ? CAMP_GAP : 0;
         b[2] += away[0] < 0 ? CAMP_GAP : 0;
         b[1] -= away[1] > 0 ? CAMP_GAP : 0;
         b[3] += away[1] < 0 ? CAMP_GAP : 0;
         return b[2] >= cx * 16 && b[0] <= cx * 16 + 15 && b[3] >= cz * 16 && b[1] <= cz * 16 + 15;
      }
   }

   /** The world step away from a road lying on side `way` (0 north to 3 west). */
   static int[] away(int way) {
      return new int[]{way == 1 ? -1 : way == 3 ? 1 : 0, way == 0 ? 1 : way == 2 ? -1 : 0};
   }

   /**
    * The travellers' camps along the trade roads, about every CAMP_APART over the whole network (spaced), each the flattest
    * place within 2 CAMP_SHIFT on either side, clear of the roads, the towns' land (`free`), water and the inns.
    */
   public static List<Camp> camps(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free, List<Site> inns) {
      return camps(lines, land, free, inns, RoadOptions.world());
   }

   /** As above by these settings (1h.10): none with the camps switched off, else as far apart as set. */
   public static List<Camp> camps(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free, List<Site> inns, RoadOptions opts) {
      return opts.camps() ? camps(lines, land, free, inns, rules(opts)) : new ArrayList<>();
   }

   /** As camps(lines, land, free, inns) by other rules (the smoke's comparison). */
   public static List<Camp> camps(List<RoadLine> lines, TerrainSource land, Predicate<double[]> free, List<Site> inns, Rules rules) {
      List<Camp> out = new ArrayList<>();
      return spaced(lines, RoadClass.TRADE, rules.campApart(), 2.0 * CAMP_SHIFT, (l, k, run, side, score) -> camp(lines, l, k, run, side, land, free, inns, out, score,
         rules), c -> new double[]{c.x(), c.z()}, out);
   }

   /** The camp at point k of a line on its right (side 1) or left (-1), or null where it does not fit; its land's rise and fall in score[0]. */
   static Camp camp(List<RoadLine> lines, RoadLine l, int k, double[] run, int side, TerrainSource land, Predicate<double[]> free, List<Site> inns,
      List<Camp> made, double[] score, Rules rules) {
      int n = l.size();
      if (k < 2 || k > n - 3) {
         return null;
      }

      for (int j = 0; j < n; j++) {
         if (Profile.bridged(l.flag[j]) && Math.abs(run[j] - run[k]) < rules.offBridge()) {
            return no(8);
         }
      }

      int a = Math.max(0, k - 6);
      int b = Math.min(n - 1, k + 6);
      double tx = l.x[b] - l.x[a];
      double tz = l.z[b] - l.z[a];
      double t = Fast.hypot(tx, tz);
      if (t < 1e-9) {
         return null;
      }

      // (Away from the road: its right (-tz, tx) or left, set square to the world, nearest that way.)
      double nx = -tz / t * side;
      double nz = tx / t * side;
      int way = Math.abs(nx) >= Math.abs(nz) ? nx > 0.0 ? 3 : 1 : nz > 0.0 ? 0 : 2;
      int[] away = away(way);
      int[] along = {away[1], -away[0]};
      double edge = RoadChunk.half(l.cls) + RoadChunk.verge(l.cls);
      int half = com.settlements2.core.world.Camps.CAMP_ALONG / 2;
      int x = (int)Math.floor(l.x[k] + away[0] * (edge + CAMP_GAP) - along[0] * half);
      int z = (int)Math.floor(l.z[k] + away[1] * (edge + CAMP_GAP) - along[1] * half);
      Camp c = new Camp(x, z, way, 0);
      int[] box = c.box();
      for (Camp o : made) {
         if (Math.abs(o.x() - x) < rules.campApart() * 0.5 && Math.abs(o.z() - z) < rules.campApart() * 0.5) {
            return no(9);
         }
      }

      for (Site i : inns) {
         double[] ib = i.box();
         if (Fast.hypot(i.x() - x, i.z() - z) < CAMP_OFF_INN || box[2] >= ib[0] && box[0] <= ib[2] && box[3] >= ib[1] && box[1] <= ib[3]) {
            return no(10);
         }
      }

      if (!free.test(new double[]{box[0], box[1], box[2] + 1.0, box[3] + 1.0})) {
         return no(11);
      }

      // Every block of it clear of every road's paving and verge (a block more), dry, on land rising and falling little.
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      double sum = 0.0;
      int count = 0;
      for (int px = box[0]; px <= box[2]; px++) {
         for (int pz = box[1]; pz <= box[3]; pz++) {
            double cx = px + 0.5;
            double cz = pz + 0.5;
            if ((px - box[0]) % 4 == 0 || (pz - box[1]) % 4 == 0 || px == box[2] || pz == box[3]) {
               for (RoadLine o : lines) {
                  if (o.nearest(cx, cz, RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5) != null) {
                     return no(12);
                  }
               }
            }

            if ((px - box[0]) % 2 == 0 && (pz - box[1]) % 2 == 0) {
               if (land.unfit(cx, cz)) {
                  return no(13);
               }

               double h = land.height(cx, cz);
               lo = Math.min(lo, h);
               hi = Math.max(hi, h);
               sum += h;
               count++;
               if (hi - lo > rules.campRough()) {
                  return no(14);
               }
            }
         }
      }

      score[0] = hi - lo;
      return new Camp(x, z, way, (int)Math.floor(sum / count));
   }

   /**
    * Why places were turned down (for the log; counted over every place tried): inns 0 by a bridge, 1 near another inn,
    * 2 the lane's foot off the road's top, 3 on a town's ground, 4 a road through it, 5 wet, 6 too rough; camps 8 by a
    * bridge, 9 near another camp, 10 near an inn, 11 on a town's ground, 12 a road through it, 13 wet, 14 too rough.
    */
   public static final java.util.concurrent.atomic.AtomicIntegerArray WHY = new java.util.concurrent.atomic.AtomicIntegerArray(16);

   private static <T> T no(int why) {
      WHY.incrementAndGet(why);
      return null;
   }

   /**
    * Every place tried along a royal line, STEP apart (for the smoke's picture of why inns fit or not): {x, z, why}, a
    * point 20 off the road on the side tried, why -1 where an inn fits, else WHY's number. Not while inns are being found
    * (WHY is shared).
    */
   public static List<double[]> tried(List<RoadLine> lines, RoadLine l, TerrainSource land, Predicate<double[]> free) {
      List<double[]> out = new ArrayList<>();
      int n = l.size();
      if (n < 5) {
         return out;
      }

      double[] run = new double[n];
      for (int k = 1; k < n; k++) {
         run[k] = run[k - 1] + Fast.hypot(l.x[k] - l.x[k - 1], l.z[k] - l.z[k - 1]);
      }

      double last = -Double.MAX_VALUE;
      for (int k = 2; k < n - 2; k++) {
         if (run[k] < LINE_END || run[k] > run[n - 1] - LINE_END || run[k] - last < STEP) {
            continue;
         }

         last = run[k];
         int a = Math.max(0, k - 6);
         int b = Math.min(n - 1, k + 6);
         double t = Math.max(1e-9, Fast.hypot(l.x[b] - l.x[a], l.z[b] - l.z[a]));
         for (int side = -1; side <= 1; side += 2) {
            int[] before = new int[WHY.length()];
            for (int j = 0; j < before.length; j++) {
               before[j] = WHY.get(j);
            }

            Site s = site(lines, l, k, run, side, land, free, List.of(), new double[1], RULES);
            int why = -1;
            for (int j = 0; j < before.length; j++) {
               why = WHY.get(j) != before[j] ? j : why;
            }

            why = s == null && why < 0 ? 15 : why;
            out.add(new double[]{l.x[k] - (l.z[b] - l.z[a]) / t * side * 20.0, l.z[k] + (l.x[b] - l.x[a]) / t * side * 20.0, why});
         }
      }

      return out;
   }

   /** The inns and camps as saved with a world (found once, when its roads are planned: finding them needs every town's plan). */
   public record Saved(List<Site> sites, List<Camp> camps) {
   }

   /** 2 since the frames stand square to the compass, each with its lane's run back to the road (the 36th list's 1h.35); 3 with each frame's slant (1i.2). */
   static final long STORE_VERSION = 3L;

   /** The inns and camps as one array, stamped (with the atlas's stamp): exact, so a reopened world builds the same. */
   public static long[] encode(List<Site> sites, List<Camp> camps, long stamp) {
      long[] out = new long[4 + sites.size() * 9 + camps.size() * 2];
      out[0] = STORE_VERSION;
      out[1] = stamp;
      out[2] = sites.size();
      out[3] = camps.size();
      int i = 4;
      for (Site s : sites) {
         out[i++] = Double.doubleToRawLongBits(s.x());
         out[i++] = Double.doubleToRawLongBits(s.z());
         out[i++] = Double.doubleToRawLongBits(s.ux());
         out[i++] = Double.doubleToRawLongBits(s.uz());
         out[i++] = Double.doubleToRawLongBits(s.vx());
         out[i++] = Double.doubleToRawLongBits(s.vz());
         out[i++] = s.seed();
         out[i++] = Double.doubleToRawLongBits(s.back());
         out[i++] = Double.doubleToRawLongBits(s.slant());
      }

      for (Camp c : camps) {
         out[i++] = (long)c.x() << 32 | c.z() & 0xFFFFFFFFL;
         out[i++] = (long)c.way() << 32 | c.base() & 0xFFFFFFFFL;
      }

      return out;
   }

   /** The inns and camps read back, or null when the array is of another version, another atlas or broken. */
   public static Saved decode(long[] d, long stamp) {
      if (d == null || d.length < 4 || d[0] != STORE_VERSION || d[1] != stamp || d[2] < 0L || d[3] < 0L || d.length != 4L + d[2] * 9L + d[3] * 2L) {
         return null;
      }

      List<Site> sites = new ArrayList<>();
      int i = 4;
      for (int n = 0; n < d[2]; n++, i += 9) {
         sites.add(new Site(Double.longBitsToDouble(d[i]), Double.longBitsToDouble(d[i + 1]), Double.longBitsToDouble(d[i + 2]), Double.longBitsToDouble(d[i + 3]),
            Double.longBitsToDouble(d[i + 4]), Double.longBitsToDouble(d[i + 5]), d[i + 6], Double.longBitsToDouble(d[i + 7]), Double.longBitsToDouble(d[i + 8])));
      }

      List<Camp> camps = new ArrayList<>();
      for (int n = 0; n < d[3]; n++, i += 2) {
         camps.add(new Camp((int)(d[i] >> 32), (int)d[i], (int)(d[i + 1] >> 32), (int)d[i + 1]));
      }

      return new Saved(List.copyOf(sites), List.copyOf(camps));
   }

   /** The waystations whose frames may touch a chunk. */
   public static List<Site> in(List<Site> sites, int cx, int cz) {
      List<Site> out = new ArrayList<>();
      for (Site s : sites) {
         double[] b = s.box();
         if (b[2] >= cx * 16 - 32 && b[0] <= cx * 16 + 47 && b[3] >= cz * 16 - 32 && b[1] <= cz * 16 + 47) {
            out.add(s);
         }
      }

      return out;
   }
}
