/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Roads step 6e (docs/ROADS.md §11.16; the user's pick of 2026-11-11: "if it can go round it, then go around. if not
 * just stop the road there for now, later we will have a custom dock structure + current procedural dock around it"):
 * no road crosses water wider than a town bridge's SPAN. Route goes round it where it can; where it could not, the road
 * is cut here at each such crossing into pieces ending on the shores, left for the docks.
 */
public final class WideWater {
   /** A piece shorter than this many points (a block each) is left out: no stub of road at a shore. */
   static final int SHORTEST = 8;

   private WideWater() {
   }

   /**
    * The lines with each unbridged crossing of water longer than Profile.BAY_SPAN cut out, the pieces ending on the shores.
    * (Bridges, up to Profile.SPAN, are WATER points and never cut. An unbridged stretch is a bay's bank, up to BAY_SPAN;
    * 1m.40 raised SPAN to 256 and this limit with it, and the 4096 hold run of 2026-11-20 had 8 roads laid on the water
    * over 64 blocks, the widest 255: back to 64, as before.)
    */
   public static List<RoadLine> cut(List<RoadLine> lines, TerrainSource land) {
      List<RoadLine> out = new ArrayList<>(lines.size());
      for (RoadLine l : lines) {
         int n = l.size();
         int from = 0;
         int k = 0;
         boolean cut = false;
         while (k < n) {
            if (!wet(l, k, land)) {
               k++;
               continue;
            }

            int a = k;
            while (k < n && wet(l, k, land)) {
               k++;
            }

            if (k - a > Profile.BAY_SPAN) {
               piece(l, from, a - 1, out);
               from = k;
               cut = true;
            }
         }

         if (!cut) {
            out.add(l);
         } else {
            piece(l, from, n - 1, out);
         }
      }

      return out;
   }

   /** Whether point k is over water with no town bridge (Profile's WATER flag) to carry it. */
   private static boolean wet(RoadLine l, int k, TerrainSource land) {
      return l.flag[k] != Profile.WATER && land.water(l.x[k], l.z[k]);
   }

   private static void piece(RoadLine l, int a, int b, List<RoadLine> out) {
      if (b - a + 1 >= SHORTEST) {
         out.add(new RoadLine(l.cls, Arrays.copyOfRange(l.x, a, b + 1), Arrays.copyOfRange(l.z, a, b + 1), Arrays.copyOfRange(l.y, a, b + 1),
            Arrays.copyOfRange(l.ground, a, b + 1), Arrays.copyOfRange(l.flag, a, b + 1)));
      }
   }
}
