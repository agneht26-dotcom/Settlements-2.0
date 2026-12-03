/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SiteAnalysisTest {
   private static SiteAnalysis analyse(SyntheticTerrain.Kind kind, long seed) {
      return SiteAnalysis.of(new SyntheticTerrain(kind, seed, 700), 0, 0, 700, 8);
   }

   @Test
   void aRiverIsFoundAsOneLongCentreLine() {
      for (long seed = 1; seed <= 5; seed++) {
         SiteAnalysis a = analyse(SyntheticTerrain.Kind.RIVER, seed);
         assertFalse(a.rivers.isEmpty(), "seed " + seed);
         // Most of the river is one line, crossing the whole square (1400 blocks).
         assertTrue(a.rivers.get(0).line().size() * a.step > 1000, "seed " + seed + ": " + a.rivers.get(0).line().size());
         double w = a.rivers.get(0).widths().get(a.rivers.get(0).widths().size() / 2);
         assertTrue(w > 8 && w < 60, "width " + w);
      }
   }

   @Test
   void theSeaIsSeaAndTheIslandIsLand() {
      SiteAnalysis coast = analyse(SyntheticTerrain.Kind.ISLAND, 3);
      assertEquals(SiteAnalysis.WaterKind.SEA, coast.waterAt(-690, -690));
      assertEquals(SiteAnalysis.WaterKind.NONE, coast.waterAt(0, 0));
   }

   @Test
   void aHilltopHasItsPeakNearTheMiddle() {
      SiteAnalysis a = analyse(SyntheticTerrain.Kind.HILLTOP, 2);
      assertFalse(a.peaks.isEmpty());
      SiteAnalysis.Peak top = a.peaks.get(0);
      assertTrue(Math.hypot(top.x(), top.z()) < 80, "peak at " + top.x() + ", " + top.z());
      assertTrue(top.prominence() > 25, "prominence " + top.prominence());
   }

   @Test
   void plainsHaveNoWater() {
      SiteAnalysis a = analyse(SyntheticTerrain.Kind.PLAINS, 1);
      for (SiteAnalysis.WaterKind w : a.water) {
         assertEquals(SiteAnalysis.WaterKind.NONE, w);
      }
   }
}
