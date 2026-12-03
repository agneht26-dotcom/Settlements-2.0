/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.DockSlips;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The 36th list's 1h.5 (the user: "the same dock structure's village variant will be reused on the settlement's 2.0 : road
 * mod and connect it to the nearby open water, either wide enough river fo 40 blocks in width or for ocean"; their picks of
 * 2026-11-18, docs/picks/roadside-docks-2026-11-18.json: "where a road runs within ~128 blocks of the sea or a river 40+
 * wide, at least 2000 apart (like the lighthouses), a track from the road; a Spacing setting", and "Plus a fisher hamlet"):
 * a fisher hamlet at the shore, its lane down to the water, where the village dock house with its finger quay and boats
 * stands (DockSlips, archetype ROADSIDE, found by WallLayout's landing stage at the lane's end).
 *
 * Places are found from the roads: from points along each road every SAMPLE blocks, straight out each of the four ways
 * up to NEAR, the first water met; it is taken where it is the sea (an ocean biome) or a river at least RIVER_MIN across
 * (never a lake), its bank low enough for the lane to come down to a deck a block over the water, the land behind it dry
 * and fairly level for the hamlet and the water before it open for the dock. The nearest the road first; each at least
 * the setting apart and clear of the towns, the roads and the other roadside sites (`free`).
 */
public final class RoadsideDocks {
   /**
    * A roadside dock: `x`, `z` the shore block at its lane's end (the last dry block before the water), `way` the way from
    * it out over the water (0 north, -z; 1 east, +x; 2 south, +z; 3 west, -x), `river` its water's width (0: the sea).
    */
   public record Site(int x, int z, int way, int river, long seed) {
      /** Its box {minX, minZ, maxX, maxZ}: the hamlet, its lane's foot and the dock out over the water. */
      public int[] box() {
         double[] a = at(this, -(BACK + LANE), -WIDE);
         double[] b = at(this, OUT, WIDE);
         return new int[]{(int)Math.floor(Math.min(a[0], b[0])), (int)Math.floor(Math.min(a[1], b[1])), (int)Math.floor(Math.max(a[0], b[0])),
            (int)Math.floor(Math.max(a[1], b[1]))};
      }

      /** Where its track starts: its lane's foot, back from the shore on the land's side. */
      public double[] door() {
         return at(this, -(BACK + LANE), 0.0);
      }
   }

   /** Water this far from a road at most (the user's "~128"). */
   public static final int NEAR = 128;
   /** At least this many blocks between roadside docks (the user's pick; the Roads setting `dockSpacing`). */
   public static final int APART = 2000;
   /** A river this wide at least (the user's "a river 40+ wide"); the sea any width. */
   public static final int RIVER_MIN = 40;
   /** Road points looked out from this far apart. */
   static final int SAMPLE = 16;
   /** Places beside a road point looked from this far along the shore too (past the hamlet's half width and its quay). */
   static final int SHIFT = 48;
   /** The hamlet's depth back from the shore, its lane's run past it to its foot, its half width along the shore. */
   static final int BACK = 36;
   /**
    * The lane ends this far back from the shore (WallLayout's landing stage meets the water within its STAGE_NEAR): the
    * village dock house's land rows (DockSlips.landRows, 5) stand on the bank between it and the water.
    */
   static final int LANE_SHORT = 7;
   static final int LANE = 6;
   static final int HALF = 20;
   /** The dock's reach out over the water (the house, a push out, the fingers) and its quay's half width along the shore. */
   static final int OUT = 28;
   static final int WIDE = 34;
   /** The most the land may rise and fall under the hamlet. */
   static final double ROUGH = 6.0;
   /** The bank at most this far over the water's surface (the lane comes down a block a block to a deck a block over it). */
   static final double BANK = 3.0;
   /** Its track from the nearest road this long at most. */
   public static final double TRACK_MAX = NEAR + BACK + LANE + 64.0;
   static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   private RoadsideDocks() {
   }

   /** A point `u` out over the water from site s's shore block (negative: back on the land) and `v` across, on its frame. */
   static double[] at(Site s, double u, double v) {
      int[] w = WAYS[s.way()];
      return new double[]{s.x() + 0.5 + w[0] * u - w[1] * v, s.z() + 0.5 + w[1] * u + w[0] * v};
   }

   /** The places found, the places looked out from, and the shores met. */
   public record Found(List<Site> sites, int tried, int shores) {
   }

   /** The roadside docks near `lines` on `land`, off `free` boxes, by `opts` (none where they are off). */
   public static Found find(TerrainSource land, List<RoadLine> lines, Predicate<int[]> free, RoadOptions opts, long seed) {
      List<Site> out = new ArrayList<>();
      if (!opts.docks() || lines.isEmpty()) {
         return new Found(out, 0, 0);
      }

      int tried = 0;
      List<double[]> shores = new ArrayList<>();
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (RoadLine l : lines) {
         double run = SAMPLE;
         for (int k = 1; k < l.size(); k++) {
            run += Fast.hypot(l.x[k] - l.x[k - 1], l.z[k] - l.z[k - 1]);
            if (run < SAMPLE) {
               continue;
            }

            run = 0.0;
            tried++;
            int px = (int)Math.floor(l.x[k]);
            int pz = (int)Math.floor(l.z[k]);
            for (int way = 0; way < 4; way++) {
               // (Also from beside the road along the shore, SHIFT and twice that either way: where the road runs down to the
               // water, to a ford or a bridge, the hamlet beside it rather than on it.)
               for (int shift : new int[]{0, -SHIFT, SHIFT, -2 * SHIFT, 2 * SHIFT}) {
                  int sx = px - WAYS[way][1] * shift;
                  int sz = pz + WAYS[way][0] * shift;
                  double[] h = shore(land, sx, sz, way);
                  // (Each shore once, whichever road point met it; its distance from the road counts the shift.)
                  if (h != null && seen.add((long)(int)h[0] << 32 | (int)h[1] & 0xFFFFFFFFL)) {
                     h[4] = Fast.hypot(h[4], shift);
                     shores.add(h);
                  }
               }
            }
         }
      }

      // The nearest the road first, then by place: every start finds the same.
      shores.sort((a, b) -> a[4] != b[4] ? Double.compare(a[4], b[4]) : a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
      for (double[] h : shores) {
         int x = (int)h[0];
         int z = (int)h[1];
         boolean apart = true;
         for (Site s : out) {
            apart &= Fast.hypot(s.x() - x, s.z() - z) >= opts.dockApart();
         }

         if (!apart) {
            continue;
         }

         Site s = new Site(x, z, (int)h[2], (int)h[3], seed ^ ((long)x * 0x9E3779B97F4A7C15L + z) ^ 0x5D0C);
         // (Not within Atlas.WETLAND_CLEAR of a Free TerraForged wetland, 1m.67.)
         if (fits(land, s) && free.test(s.box()) && Lighthouses.clear(lines, s.box(), Lighthouses.ROAD_GAP)
            && !land.wetlandNear(x, z, com.settlements2.core.world.Atlas.WETLAND_CLEAR)) {
            out.add(s);
         }
      }

      return new Found(out, tried, shores.size());
   }

   /**
    * Straight out `way` from road point px, pz: the shore {x, z, way, river width (0 the sea), its distance} where the
    * first water met is the sea or a river RIVER_MIN across, far enough out for the hamlet between it and the road; else
    * null.
    */
   static double[] shore(TerrainSource land, int px, int pz, int way) {
      int[] w = WAYS[way];
      if (land.water(px + 0.5, pz + 0.5)) {
         return null;
      }

      for (int t = 1; t <= NEAR; t++) {
         double qx = px + 0.5 + w[0] * t;
         double qz = pz + 0.5 + w[1] * t;
         if (!land.water(qx, qz)) {
            continue;
         }

         // (The hamlet and its lane's foot between the road and the shore.)
         if (t - 1 < BACK + LANE + 4) {
            return null;
         }

         int sx = px + w[0] * (t - 1);
         int sz = pz + w[1] * (t - 1);
         if (land.ocean(qx, qz)) {
            return new double[]{sx, sz, way, 0, t};
         }

         int across = 0;
         while (across < 4 * RIVER_MIN && land.water(qx + w[0] * across, qz + w[1] * across)) {
            across++;
         }

         if (across < RIVER_MIN) {
            return null;
         }

         return new double[]{sx, sz, way, across, t};
      }

      return null;
   }

   /**
    * Whether the hamlet and its dock fit at site s: a river's water is a river (not a lake), the bank low, the land behind
    * dry and fairly level, the water before it open.
    */
   static boolean fits(TerrainSource land, Site s) {
      double[] w0 = at(s, 1.0, 0.0);
      double surface = land.waterSurface(w0[0], w0[1]);
      double[] shore = at(s, 0.0, 0.0);
      if (Double.isNaN(surface) || land.height(shore[0], shore[1]) - surface > BANK) {
         return false;
      }

      if (s.river() > 0 && SiteAnalysis.of(land, w0[0], w0[1], 320.0, 8.0).waterAt(w0[0], w0[1]) != SiteAnalysis.WaterKind.RIVER) {
         return false;
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (double u = -BACK; u <= -2.0; u += 4.0) {
         for (double v = -HALF; v <= HALF; v += 4.0) {
            double[] p = at(s, u, v);
            if (land.water(p[0], p[1])) {
               return false;
            }

            double y = land.height(p[0], p[1]);
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
         }
      }

      if (hi - lo > ROUGH) {
         return false;
      }

      // (Open water before it: straight out, and either side of the house.)
      for (double u = 2.0; u <= 14.0; u += 4.0) {
         for (double v = -8.0; v <= 8.0; v += 8.0) {
            double[] p = at(s, u, v);
            if (!land.water(p[0], p[1])) {
               return false;
            }
         }
      }

      return true;
   }

   /** Room between a hut's lot and the lane's line, a hut's lot along the lane and back from it, its house. */
   static final double LANE_SIDE = 3.0;
   static final double HUT_ALONG = 12.0;
   static final double HUT_DEEP = 14.0;
   static final double HUT_W = 9.0;
   static final double HUT_D = 8.0;
   /** The well's room (its template 9 x 11 and a block round). */
   static final double[] WELL = {11.0, 13.0};
   /**
    * The drying rack's room (the user's pick of 2026-11-18, the stockfish rack, docs/picks/drying-rack-2026-11-18.json: its
    * template 5 across its front and 9 back, a block spare), and how far it stands back from the shore and off the lane:
    * on the well's side between the well and the water, clear of the dock house's half width (DockSlips.House.VILLAGE).
    */
   static final double[] RACK = {6.0, 10.0};
   static final double RACK_SHORE = 2.0;
   static final double RACK_SIDE = 9.0;

   /**
    * A roadside dock's plan, tier "hamlet" as the inns', archetype DockSlips.ROADSIDE: a lane from its foot straight down
    * to the shore block, where WallLayout's landing stage finds the water and DockSlips puts the village dock house and
    * its finger quay; three fishermen's huts and a well beside the lane (fishermen: workshops of the docks ward, as a
    * harbour's fishers, Houses.fisher), and a drying rack by the water (RACK).
    */
   public static CityPlan plan(Site s) {
      List<CityPlan.Plot> plots = new ArrayList<>();
      // (Huts back from the shore on both sides, clear of the dock house's land rows; the well on the left nearer the water.)
      plots.add(hut(s, -BACK, 1.0));
      plots.add(hut(s, -BACK + HUT_ALONG + 3.0, 1.0));
      plots.add(hut(s, -BACK, -1.0));
      double u0 = -BACK + HUT_ALONG + 3.0;
      // (The house's land rows and its half width clear: LANE_SHORT back and DockSlips.House.VILLAGE.half() + 1 across.)
      List<double[]> foot = rect(s, u0, -(LANE_SIDE + WELL[1]), u0 + WELL[0], -LANE_SIDE);
      List<double[]> outline = rect(s, u0 - 1.0, -(LANE_SIDE + WELL[1] + 1.0), u0 + WELL[0] + 1.0, -LANE_SIDE + 1.0);
      List<double[]> front = List.of(at(s, u0, -LANE_SIDE), at(s, u0 + WELL[0], -LANE_SIDE));
      plots.add(new CityPlan.Plot("landmark", "well", null, 1, "farm", outline, front, "none", foot, List.of()));
      // (The drying rack by the water on the well's side, its front toward the lane.)
      double r1 = -RACK_SHORE;
      double r0 = r1 - RACK[0];
      List<double[]> rackFoot = rect(s, r0, -(RACK_SIDE + RACK[1]), r1, -RACK_SIDE);
      List<double[]> rackOutline = rect(s, r0 - 1.0, -(RACK_SIDE + RACK[1] + 1.0), r1 + 1.0, -RACK_SIDE + 1.0);
      List<double[]> rackFront = List.of(at(s, r0, -RACK_SIDE), at(s, r1, -RACK_SIDE));
      plots.add(new CityPlan.Plot("landmark", "drying_rack", null, 1, "docks", rackOutline, rackFront, "none", rackFoot, List.of()));
      List<double[]> lane = List.of(s.door(), at(s, -LANE_SHORT, 0.0));
      double[] c = at(s, -BACK / 2.0, 0.0);
      return new CityPlan(DockSlips.ROADSIDE, "hamlet", c[0], c[1], 2.75, List.of(), List.of(lane), List.of(), List.of(), List.of(), List.of(), plots,
         List.of(), List.of(), List.of());
   }

   /**
    * A fisherman's hut's lot on `side` of the lane from `u` along it toward the water: a workshop of the docks ward
    * (Houses.fisher), its house at the lot's front; nudged a block where its number would make it no fisher (Houses.lot's
    * even ones are).
    */
   private static CityPlan.Plot hut(Site s, double u, double side) {
      for (double nudge = 0.0; ; nudge += 1.0) {
         double a = u + nudge;
         double near = LANE_SIDE * side;
         double far = (LANE_SIDE + HUT_DEEP) * side;
         List<double[]> outline = rect(s, a, Math.min(near - 1.5 * side, far), a + HUT_ALONG, Math.max(near - 1.5 * side, far));
         double mid = (LANE_SIDE + 1.5 + HUT_D / 2.0) * side;
         List<double[]> foot = rect(s, a + (HUT_ALONG - HUT_W) / 2.0, mid - HUT_D / 2.0, a + (HUT_ALONG + HUT_W) / 2.0, mid + HUT_D / 2.0);
         List<double[]> front = List.of(at(s, a, near), at(s, a + HUT_ALONG, near));
         CityPlan.Plot p = new CityPlan.Plot("workshop", null, null, 1, "docks", outline, front, "none", foot, List.of());
         double[] b = box(foot);
         if (Math.floorMod((int)Math.floor(b[0]) * 73 + (int)Math.floor(b[1]) * 151, 1 << 16) % 2 == 0 || nudge >= 1.0) {
            return p;
         }
      }
   }

   /** The frame's rectangle u0..u1 x v0..v1 as a ring of world points (in turn whichever way the site faces). */
   private static List<double[]> rect(Site s, double u0, double v0, double u1, double v1) {
      List<double[]> ring = new ArrayList<>();
      ring.add(at(s, u0, v0));
      ring.add(at(s, u1, v0));
      ring.add(at(s, u1, v1));
      ring.add(at(s, u0, v1));
      return ring;
   }

   private static double[] box(List<double[]> ring) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] q : ring) {
         b[0] = Math.min(b[0], q[0]);
         b[1] = Math.min(b[1], q[1]);
         b[2] = Math.max(b[2], q[0]);
         b[3] = Math.max(b[3], q[1]);
      }

      return b;
   }

   /** Whether a box {minX, minZ, maxX, maxZ} meets one of these docks' boxes, `gap` round them (the inns and camps keep off them). */
   public static boolean meets(List<Site> sites, double[] b, double gap) {
      for (Site s : sites) {
         int[] o = s.box();
         if (b[2] + gap >= o[0] && b[0] - gap <= o[2] + 1 && b[3] + gap >= o[1] && b[1] - gap <= o[3] + 1) {
            return true;
         }
      }

      return false;
   }

   /** The sites as numbers to save with the world: x, z, way, river and the seed's two halves, six a site. */
   public static int[] encode(List<Site> sites) {
      int[] out = new int[sites.size() * 6];
      for (int i = 0; i < sites.size(); i++) {
         Site s = sites.get(i);
         out[i * 6] = s.x();
         out[i * 6 + 1] = s.z();
         out[i * 6 + 2] = s.way();
         out[i * 6 + 3] = s.river();
         out[i * 6 + 4] = (int)(s.seed() >>> 32);
         out[i * 6 + 5] = (int)s.seed();
      }

      return out;
   }

   /** The sites `encode` wrote (none from a world saved before them). */
   public static List<Site> decode(int[] data) {
      List<Site> out = new ArrayList<>();
      for (int i = 0; data != null && i + 5 < data.length; i += 6) {
         out.add(new Site(data[i], data[i + 1], data[i + 2], data[i + 3], (long)data[i + 4] << 32 | data[i + 5] & 0xFFFFFFFFL));
      }

      return out;
   }
}
