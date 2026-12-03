/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The user's 0y.25 (2026-10-29, built 2026-11-01): "bridges should always do 1 big arch instead of multiple smaller ones
 * for any bridge that is under 20 blocks in length": a stone bridge's arched stretch under StreetLayout.ONE_ARCH is one
 * arch from end to end, no pier; a longer one keeps its arches and piers.
 */
class OneArchTest {
   /** The arches over a stretch of `water` blocks of water, the deck 12 over its bed, 3 blocks of dry ramp each side. */
   private static List<StreetLayout.Arch> arches(int water, List<int[]> piers) {
      int n = water + 6;
      double[] heights = new double[n];
      double[] base = new double[n];
      for (int i = 0; i < n; i++) {
         heights[i] = 72.0;
         base[i] = i >= 3 && i < 3 + water ? 60.0 : 71.0;
      }

      List<StreetLayout.Arch> out = new ArrayList<>();
      StreetLayout.arches(heights, base, 3, 2 + water, 62, 8, water, out, piers);
      return out;
   }

   @Test
   void shortBridgesOneArch() {
      for (int water = 4; water < StreetLayout.ONE_ARCH; water += 3) {
         List<int[]> piers = new ArrayList<>();
         List<StreetLayout.Arch> a = arches(water, piers);
         assertEquals(1, a.size(), water + " of water: " + a.size() + " arches");
         assertTrue(piers.isEmpty(), water + " of water: " + piers.size() + " piers");
         assertTrue(a.get(0).from() == 3 && a.get(0).to() == 2 + water, "the arch from bank to bank");
      }

      List<int[]> piers = new ArrayList<>();
      assertTrue(arches(40, piers).size() >= 2 && !piers.isEmpty(), "a long bridge keeps its arches and piers");
   }

   /**
    * The user's screenshot of 2026-11-03 ("remove the additional pillars of the bridge, it only needs 2, at the either
    * side"): narrow water, the deck high over both banks, so its ramps run ARCH_GAP over the ground and the arched
    * stretch is over ONE_ARCH: still one arch from bank to bank and no pier, the ramps solid to it; and so over any water
    * narrower than a navigation arch (NAV_WATER).
    */
   @Test
   void highRampsOverNarrowWaterOneArch() {
      for (int water = 4; water < StreetLayout.NAV_WATER; water += 3) {
         int ramp = 10;
         int n = water + 2 * ramp;
         double[] heights = new double[n];
         double[] base = new double[n];
         for (int i = 0; i < n; i++) {
            heights[i] = 75.0;
            base[i] = i >= ramp && i < ramp + water ? 58.0 : 66.0;
         }

         List<int[]> piers = new ArrayList<>();
         List<StreetLayout.Arch> out = new ArrayList<>();
         StreetLayout.arches(heights, base, ramp, ramp + water - 1, 60, 8, water, out, piers);
         assertEquals(1, out.size(), water + " of water, high ramps: " + out.size() + " arches");
         assertTrue(piers.isEmpty(), water + " of water, high ramps: " + piers.size() + " piers");
         assertTrue(out.get(0).from() == ramp && out.get(0).to() == ramp + water - 1, "the arch from bank to bank");
      }
   }
}
