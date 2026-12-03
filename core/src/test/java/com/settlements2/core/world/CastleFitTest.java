/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.4 (city 70 of the user's world of 2026-11-19 on a narrow coast strip, its castle wall empty; the pick "Plan it a size
 * smaller"): a city whose castle stands empty is planned again a size smaller, and the town it becomes has its castle; a
 * city whose castle stands is kept. (No synthetic land found reproduces city 70's crowded castle land, cities on strips
 * 220 to 340 wide all held their castles and narrower ones planned no city at all, so the empty castle is told by a
 * stand-in for the city size only.)
 */
class CastleFitTest {
   /** Flat land 70 high on a strip `half` either side of z = 0 and 700 along x; sea round it. */
   static TerrainSource strip(double half) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return Math.abs(z) < half && Math.abs(x) < 700.0 ? 70.0 : 50.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return Math.abs(z) < half && Math.abs(x) < 700.0 ? Double.NaN : 63.0;
         }
      };
   }

   @Test
   void emptyCastleMeansASizeSmaller() {
      CastleWalls.prebuiltHere(true);
      try {
         CastleFit.Made kept = CastleFit.plan(SettlementPlanner.builtIn(), strip(150.0), 0, 0, Tier.CITY, 7L, s -> BuildPlan.of(s.blocks(), s.land()));
         assertEquals(Tier.CITY, kept.settlement().tier(), "a city whose castle stands stays a city");
         assertNull(kept.why());
         assertTrue(CastleFit.empty(kept.build()).isEmpty(), "its castle stands: " + CastleFit.empty(kept.build()));

         // (The city's castle said to stand empty: planned again as a town, whose own castle stands.)
         CastleFit.Made m = CastleFit.plan(SettlementPlanner.builtIn(), strip(150.0), 0, 0, Tier.CITY, 7L, s -> BuildPlan.of(s.blocks(), s.land()),
            b -> "city".equals(b.plan.tier()) ? List.of("stand-in: no building") : CastleFit.empty(b));
         System.out.println("CastleFitTest: " + m.settlement().tier().id + " (" + m.why() + ")");
         assertEquals(Tier.TOWN, m.settlement().tier(), "a city with an empty castle planned as a town");
         assertNotNull(m.why());
         assertTrue(m.why().contains("as a city"), m.why());
         assertTrue(CastleFit.empty(m.build()).isEmpty(), "the town's castle stands: " + CastleFit.empty(m.build()));
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   /** With castles turned off (the world setting), a city stays a city: no castle is looked for. */
   @Test
   void castlesOffKeepsTheSize() {
      CastleWalls.prebuiltHere(true);
      CastleWalls.castlesHere(false);
      try {
         CastleFit.Made m = CastleFit.plan(SettlementPlanner.builtIn(), strip(150.0), 0, 0, Tier.CITY, 7L, s -> BuildPlan.of(s.blocks(), s.land()),
            b -> List.of("stand-in: no building"));
         assertEquals(Tier.CITY, m.settlement().tier(), "castles off: the city kept");
         assertNull(m.why());
         assertTrue(CastleFit.empty(m.build()).isEmpty(), "castles off: no castle wall left standing: " + CastleFit.empty(m.build()));
      } finally {
         CastleWalls.castlesHere(null);
         CastleWalls.prebuiltHere(false);
      }
   }
}
