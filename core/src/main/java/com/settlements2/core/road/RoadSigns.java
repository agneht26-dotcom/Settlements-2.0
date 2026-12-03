/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.List;

/**
 * Roads step 8 (docs/ROADS.md §11.4; the user's R12): the BEWARE signs on a pillagers' rough track. A track runs from the
 * pillagers' site (its first point) to the villagers' road it joins (its last), so a traveller turning off the road meets
 * one sign a few blocks in, and another before the pillagers' land. Each stands on a post beside the track, clear of
 * every other road, its face toward the traveller coming from the road. Worked out once from all the roads, so a sign
 * stands where it does whichever chunk asks; a chunk is given the signs whose post stands in it.
 */
public final class RoadSigns {
   /** The first sign this many points (a block each) in from the road the track joins, or further while that is on a road. */
   static final int FROM_ROAD = 8;
   /** The second this many points out from the pillagers' end (on a track long enough for both). */
   static final int FROM_LAND = 40;
   /** The face looks this many points along toward the road. */
   static final int LOOK = 6;
   /** How far a sign may move along its track to stand clear of the other roads. */
   static final int SHIFT = 24;
   /** The text of a BEWARE sign, a line each. */
   public static final List<String> BEWARE = List.of("BEWARE!", "Pillagers", "ahead", "");

   /** A sign's post at x, z (on the land there), its face toward toX, toZ. */
   public record Sign(int x, int z, double toX, double toZ, List<String> lines) {
   }

   private RoadSigns() {
   }

   /** Every BEWARE sign of these roads (all of them: the other roads keep a sign off themselves). */
   public static List<Sign> beware(List<RoadLine> lines) {
      return beware(lines, RoadOptions.world());
   }

   /** As above by these settings: none with the BEWARE signs switched off (1h.10). */
   public static List<Sign> beware(List<RoadLine> lines, RoadOptions opts) {
      List<Sign> out = new ArrayList<>();
      if (!opts.beware()) {
         return out;
      }

      for (RoadLine l : lines) {
         int n = l.size();
         if (l.cls != RoadClass.PILLAGER || n < 2 * LOOK + 2) {
            continue;
         }

         // (From the road inward, then from the land outward; the second only where it stays well short of the first.)
         int road = -1;
         for (int k = n - 1 - FROM_ROAD; k >= Math.max(1, n - 1 - FROM_ROAD - SHIFT) && road < 0; k--) {
            Sign s = at(lines, l, k);
            if (s != null) {
               out.add(s);
               road = k;
            }
         }

         int last = (road < 0 ? n - 1 - FROM_ROAD : road) - 2 * LOOK;
         for (int k = FROM_LAND; k <= Math.min(last, FROM_LAND + SHIFT); k++) {
            Sign s = at(lines, l, k);
            if (s != null) {
               out.add(s);
               break;
            }
         }
      }

      return out;
   }

   /** Those of these signs whose posts stand in chunk cx, cz. */
   public static List<Sign> in(List<Sign> signs, int cx, int cz) {
      List<Sign> out = new ArrayList<>();
      for (Sign s : signs) {
         if (Math.floorDiv(s.x(), 16) == cx && Math.floorDiv(s.z(), 16) == cz) {
            out.add(s);
         }
      }

      return out;
   }

   /** The sign at point k of a track, on the right of a traveller from the road; null where it is not clear to stand. */
   static Sign at(List<RoadLine> lines, RoadLine l, int k) {
      int n = l.size();
      if (k < 1 || k > n - 2 || Profile.bridged(l.flag[k])) {
         return null;
      }

      double tx = l.x[k + 1] - l.x[k - 1];
      double tz = l.z[k + 1] - l.z[k - 1];
      double t = Fast.hypot(tx, tz);
      if (t < 1e-9) {
         return null;
      }

      // (On the right of a traveller from the road, who faces back along the line: right of a facing f is (-fz, fx).)
      double off = RoadChunk.half(l.cls) + 1.5;
      int x = (int)Math.floor(l.x[k] + tz / t * off);
      int z = (int)Math.floor(l.z[k] - tx / t * off);
      for (RoadLine o : lines) {
         double reach = RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5;
         if (o.nearest(x + 0.5, z + 0.5, o == l ? RoadChunk.half(l.cls) + 0.5 : reach) != null) {
            return null;
         }
      }

      int look = Math.min(n - 1, k + LOOK);
      return new Sign(x, z, l.x[look], l.z[look], BEWARE);
   }
}
