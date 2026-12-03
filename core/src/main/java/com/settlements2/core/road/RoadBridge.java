/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.world.StreetLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Roads step 6b (docs/ROADS.md §11.15; the user's R19-R22): a road's bridge as one of Settlements 2's town stone bridges
 * (a StreetLayout.Bridge, its arches and piers by StreetLayout.arches, the CIR rules the towns' bridges follow), worked out
 * from the road's saved line alone: every chunk, and every start of the world, gets the same arches. A bridge is each run
 * of the line's points Profile marked a bridge (WATER over the water, BRIDGE on its ramps and over a gap), whole, never
 * the part a chunk sees.
 *
 * @param from    its first point's index in the road's line
 * @param to      its last point's index
 * @param bridge  the bridge: its line (the road's points from..to), heights, the water's indices, arches and piers
 * @param surface the water's surface under it (its top block; the land's lowest under a bridge over no water)
 */
public record RoadBridge(int from, int to, StreetLayout.Bridge bridge, int surface) {
   /**
    * The 36th list's 1h.19 (the user, 2026-11-12: "if it is a village and the river is less than 8 blocks wide, instead of
    * a stone arch bridge build a raised wooden bridge"; their pick "Lanes and hamlet tracks (trade and royal roads keep
    * stone arches)"): water narrower than this is crossed by a timber trestle on a lane or a track.
    */
   public static final int TIMBER_WIDE = 8;
   /**
    * A timber trestle's deck at most this high over the water (higher: a ravine's, or banks far above it, in stone). Under
    * a stone bridge's lowest deck (UNDER + CROWN), so a lane's stone bridge saved before 1h.19 stays stone: its chunks not
    * yet built match the ones that are.
    */
   public static final int TIMBER_HIGHEST = StreetLayout.UNDER + StreetLayout.CROWN - 1;

   /** The bridges along a road's line, in order. */
   public static List<RoadBridge> of(RoadLine l) {
      List<RoadBridge> out = new ArrayList<>();
      int n = l.size();
      // (A gate stretch's water is the town's: its bridge, if any, GateStretch.)
      int i = l.gate ? n : 0;
      while (i < n) {
         if (!Profile.bridged(l.flag[i])) {
            i++;
            continue;
         }

         int j = i;
         while (j + 1 < n && Profile.bridged(l.flag[j + 1])) {
            j++;
         }

         out.add(one(l, i, j));
         i = j + 1;
      }

      return out;
   }

   /**
    * The bridge over points a..b. Over the water the saved ground is the surface and a block (Profile), so the surface
    * comes back from it, and the ground under the arches there is a block under the surface (as the towns' arches
    * spring); elsewhere the land under the road.
    */
   private static RoadBridge one(RoadLine l, int a, int b) {
      int m = b - a + 1;
      List<double[]> line = new ArrayList<>(m);
      double[] heights = new double[m];
      double[] base = new double[m];
      int wf = m;
      int wt = -1;
      double top = Double.NEGATIVE_INFINITY;
      double high = Double.NEGATIVE_INFINITY;
      double low = Double.POSITIVE_INFINITY;
      for (int k = 0; k < m; k++) {
         int at = a + k;
         line.add(new double[]{l.x[at], l.z[at]});
         heights[k] = l.y[at];
         high = Math.max(high, l.y[at]);
         if (l.flag[at] == Profile.WATER) {
            wf = Math.min(wf, k);
            wt = Math.max(wt, k);
            top = Math.max(top, l.ground[at] - 1.0);
            base[k] = l.ground[at] - 2.0;
         } else {
            base[k] = l.ground[at];
         }

         low = Math.min(low, base[k]);
      }

      boolean water = wt >= 0;
      int wide = water ? wt - wf + 1 : 0;
      int surface = (int)Math.floor(water ? top : low);
      // (Its widest run of water: two streams whose ramps meet are one bridge, the land between them in it.)
      int widest = 0;
      int run = 0;
      for (int k = 0; k < m; k++) {
         run = l.flag[a + k] == Profile.WATER ? run + 1 : 0;
         widest = Math.max(widest, run);
      }

      if (water && timber(l.cls, widest, high - surface)) {
         // A timber trestle (1h.19): no arches nor piers, BridgeChunk's posts and beams under its deck.
         StreetLayout.Bridge bridge = new StreetLayout.Bridge(line, (int)Math.floor(high), RoadChunk.half(l.cls), heights, wide, StreetLayout.TIMBER,
            List.of(), List.of(), wf, wt, -1, -1, 0, List.of());
         return new RoadBridge(a, b, bridge, surface);
      }

      int under = Math.min(StreetLayout.UNDER_MAX, StreetLayout.UNDER + wide / StreetLayout.UNDER_PER);
      // (Wider the longer its water, as the towns' bridges: half a block each side every 16 blocks, at most 2.)
      double half = RoadChunk.half(l.cls) + Math.min(2.0, Math.floor(wide / 16.0) * 0.5);
      List<StreetLayout.Arch> arches = new ArrayList<>();
      List<int[]> piers = new ArrayList<>();
      StreetLayout.arches(heights, base, wf, wt, surface, under, wide, water ? Profile.landing(minimum(heights, wf, wt), surface, wide) : 0, arches, piers);
      StreetLayout.Bridge bridge = new StreetLayout.Bridge(line, (int)Math.floor(high), half, heights, wide, StreetLayout.STONE, arches, piers,
         water ? wf : 0, water ? wt : m - 1, -1, -1, 0, List.of());
      return new RoadBridge(a, b, bridge, surface);
   }

   /**
    * Whether a road of class `cls` crosses water `wide` across (its widest run) with its deck `above` blocks over the water
    * on a timber trestle (1h.19) rather than stone arches: Profile's heights and this bridge's kind both ask it.
    */
   public static boolean timber(RoadClass cls, int wide, double above) {
      return timber(cls, wide, above, RoadOptions.world().trestles());
   }

   /** As above, `trestles` whether timber trestles are built at all (1h.10's setting; off: stone bridges). */
   public static boolean timber(RoadClass cls, int wide, double above, boolean trestles) {
      return trestles && (cls == RoadClass.LANE || cls == RoadClass.TRACK) && wide > 0 && wide < TIMBER_WIDE && above <= TIMBER_HIGHEST;
   }

   /** Whether point k of the bridge (its own index) is over the water. */
   public boolean wet(int k) {
      return this.bridge.water() > 0 && k >= this.bridge.waterFrom() && k <= this.bridge.waterTo();
   }

   private static double minimum(double[] v, int from, int to) {
      double m = Double.POSITIVE_INFINITY;
      for (int k = from; k <= to; k++) {
         m = Math.min(m, v[k]);
      }

      return m;
   }
}
