/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A town's stone bridge over narrow water holds its deck level a few points past each bank and its one arch springs from
 * there, a half circle from the water to under the deck (6f for the towns, the user's pick of 2026-11-12, "Yes, towns
 * too"; the roads' bridges have had it since 2026-11-11, RoadBridgeTest).
 */
class TownLandingTest {
   /** Flat land 70 high, a brook 13 wide across x -6..6 (its water at 66, its bed 62). */
   static final TerrainSource BROOK = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return Math.abs(x) <= 6.5 ? 62.0 : 70.0;
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Math.abs(x) <= 6.5 ? 66.0 : Double.NaN;
      }
   };

   @Test
   void deckHeldPastTheBanks() {
      List<double[]> street = List.of(new double[]{-120.0, 0.5}, new double[]{120.0, 0.5});
      CityPlan plan = new CityPlan("test", "town", 0, 0, 2.75, List.of(), List.of(street), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
         List.of(), List.of());
      StreetLayout streets = StreetLayout.of(plan, GroundPlan.of(plan, BROOK), BROOK);
      assertEquals(1, streets.bridges.size(), "one bridge");
      StreetLayout.Bridge b = streets.bridges.get(0);
      assertEquals(StreetLayout.STONE, b.kind(), "a town's bridge in stone");
      int surface = 66;
      int extra = StreetLayout.landing(b.deck(), surface, b.water());
      assertTrue(extra >= 2, "a landing of " + extra);
      int wf = b.waterFrom();
      int wt = b.waterTo();
      for (int j = 0; j < extra; j++) {
         assertEquals(b.deck(), b.heights()[wf - j], 0.01, "the deck level " + j + " past the first bank");
         assertEquals(b.deck(), b.heights()[wt + j], 0.01, "the deck level " + j + " past the second bank");
      }

      assertTrue(b.heights()[wf - extra] < b.deck(), "the ramp down after the landing");
      assertEquals(1, b.arches().size(), "one arch");
      StreetLayout.Arch a = b.arches().get(0);
      System.out.println("TownLandingTest: deck " + b.deck() + ", water " + b.water() + " wide, landing " + extra + ", arch " + a.from() + ".." + a.to()
         + " over water " + (wf + 1) + ".." + (wt - 1) + ", springing at " + a.spring() + ", rise " + a.rise());
      assertTrue(a.from() < wf + 1 && a.to() > wt - 1, "the arch springs past the banks");
      assertTrue(a.spring() + a.rise() >= surface + 7, "its top well over the water: " + (a.spring() + a.rise()));
      assertTrue(a.spring() <= surface, "a full half circle down to the water: springing at " + a.spring());
   }
}
