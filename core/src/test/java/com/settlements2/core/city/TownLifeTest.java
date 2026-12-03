/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;

/** M3b-d: landmarks, open spaces and the farmland round the town. */
class TownLifeTest {
   private static final CityPlanner PLANNER = CityPlanner.builtIn();

   private static Model city(Tier tier, long seed) {
      return PLANNER.plan(new SyntheticTerrain(Kind.PLAINS, seed, 900.0), 0, 0, tier, seed, PLANNER.recipe("concentric")).model();
   }

   private static Map<String, Integer> landmarks(Model m) {
      Map<String, Integer> out = new TreeMap<>();
      for (Lot lot : m.fabric.lots) {
         if (lot.use == Lot.Use.LANDMARK) {
            out.merge(lot.landmark, 1, Integer::sum);
         }
      }

      return out;
   }

   @Test
   void citiesHaveTheirPublicBuildings() {
      Model m = city(Tier.CITY, 3);
      Map<String, Integer> l = landmarks(m);
      assertEquals(1, l.getOrDefault("town_hall", 0), "one town hall: " + l);
      // (Two parish churches or more until 2026-10-31; since the user's 0y.23 churches, chapels and cathedrals stand 350
      // apart, so a city may keep its cathedral only: SacredApartTest.)
      assertTrue(l.getOrDefault("church", 0) + l.getOrDefault("cathedral", 0) >= 1, "a church or cathedral: " + l);
      assertTrue(l.getOrDefault("inn", 0) >= 1, "inns by the gates: " + l);
      assertTrue(l.getOrDefault("granary", 0) == 1 && l.getOrDefault("bathhouse", 0) == 1, l.toString());
      assertTrue(l.getOrDefault("windmill", 0) >= 1, "windmills: " + l);
      // A landmark's building is on its own lot.
      for (Lot lot : m.fabric.lots) {
         if (lot.use == Lot.Use.LANDMARK && lot.footprint != null && lot.side != null) {
            double outside = Geo.difference(Geo.of(lot.footprint), Geo.of(lot.shape)).getArea();
            // (A sliver under 0.05 square units, under a block, is rounding where lots were joined: an inn's 0.016,
            // 2026-10-19.)
            assertTrue(outside < 0.05, lot.landmark + " sticks out of its lot by " + outside);
         }
      }
   }

   @Test
   void capitalsHaveAnArenaAndWizards() {
      Map<String, Integer> l = landmarks(city(Tier.CAPITAL, 3));
      assertEquals(1, l.getOrDefault("arena", 0), l.toString());
      // (ChatGPT's mage towers in their place where a block has room, the pick of 2026-10-31.)
      assertEquals(2, l.getOrDefault("wizard_tower", 0) + l.getOrDefault("mage_tower", 0), l.toString());
      assertTrue(l.getOrDefault("tavern", 0) >= 5, "taverns, about one per sixty houses: " + l);
   }

   /** LIST-38 1j.4 (the user 2026-11-14): no mage or wizard tower in towns and market towns. */
   @Test
   void noMageTowersBelowCities() {
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
         for (long seed = 1; seed <= 3; seed++) {
            Map<String, Integer> l = landmarks(city(tier, seed));
            assertEquals(0, l.getOrDefault("wizard_tower", 0) + l.getOrDefault("mage_tower", 0), tier + " " + seed + ": " + l);
         }
      }

      Map<String, Integer> c = landmarks(city(Tier.CITY, 3));
      assertEquals(1, c.getOrDefault("wizard_tower", 0) + c.getOrDefault("mage_tower", 0), c.toString());
   }

   @Test
   void marketsHaveStallsAndFieldsLeaveBuildingsAlone() {
      Model m = city(Tier.CITY, 4);
      List<Geometry> buildings = new ArrayList<>();
      int fields = 0;
      boolean stalls = false;
      List<String> counts = new ArrayList<>();
      for (Lot lot : m.fabric.lots) {
         if ("market".equals(lot.landmark)) {
            // (A market in rows round its fountain, 2026-11-16, MarketLayout: as many 8 x 8 stalls as fit, five or more in
            // rows; six was the old single row round the edge.)
            stalls |= lot.sheds.size() >= com.settlements2.core.city.fabric.MarketLayout.FEW_PADS;
            counts.add(lot.sheds.size() + " on " + Math.round(Math.abs(lot.shape.square())));
         }

         if (lot.footprint != null) {
            buildings.add(Geo.of(lot.footprint));
         }

         fields += lot.use == Lot.Use.FIELD ? 1 : 0;
      }

      for (var p : m.patches) {
         if (p.ward != null) {
            for (Polygon b : p.ward.geometry) {
               buildings.add(Geo.of(b));
            }
         }
      }

      assertTrue(stalls, "stall rows on the market square: " + counts);
      assertTrue(fields > 30, fields + " fields round a city on plains");
      for (Lot lot : m.fabric.lots) {
         if (lot.use == Lot.Use.FIELD || lot.use == Lot.Use.PASTURE || lot.use == Lot.Use.ORCHARD || lot.use == Lot.Use.VINEYARD) {
            Geometry g = Geo.of(lot.shape);
            for (Geometry b : buildings) {
               assertFalse(Geo.intersection(g, b).getArea() > 0.05, "a field over a building");
            }
         }
      }

      assertFalse(m.fabric.squares.isEmpty(), "a square where main streets meet");
      assertFalse(m.fabric.trees.isEmpty(), "trees");
   }
}
