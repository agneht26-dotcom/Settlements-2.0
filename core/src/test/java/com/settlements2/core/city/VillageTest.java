/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.city.village.VillagePlan;
import com.settlements2.core.city.village.VillagePlanner;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;

/** M3e: villages and hamlets (tiers V2 and V1). */
class VillageTest {
   private static VillagePlan village(Kind kind, VillagePlan.Form form, long seed) {
      return VillagePlanner.plan(new SyntheticTerrain(kind, seed, 900.0), 0, 0, form, seed);
   }

   private static List<Polygon> buildings(VillagePlan v) {
      List<Polygon> out = new ArrayList<>();
      for (Lot lot : v.fabric.lots) {
         if (lot.footprint != null) {
            out.add(lot.footprint);
         }

         out.addAll(lot.sheds);
      }

      return out;
   }

   @Test
   void everyFormHasHousesAndRoads() {
      for (VillagePlan.Form form : VillagePlan.Form.values()) {
         for (long seed = 1; seed <= 3; seed++) {
            VillagePlan v = village(Kind.PLAINS, form, seed);
            String what = form + " seed " + seed;
            assertFalse(v.roads.isEmpty(), what + ": no road");
            assertTrue(v.houses() >= (v.hamlet ? 1 : 8), what + ": " + v.houses() + " houses");
            assertTrue(v.houses() <= (v.hamlet ? 16 : 90), what + ": " + v.houses() + " houses, too many");
         }
      }
   }

   @Test
   void villagesHaveTheirLandmarks() {
      for (long seed = 1; seed <= 3; seed++) {
         VillagePlan v = village(Kind.PLAINS, VillagePlan.Form.GREEN, seed);
         List<String> landmarks = new ArrayList<>();
         for (Lot lot : v.fabric.lots) {
            if (lot.use == Lot.Use.LANDMARK) {
               landmarks.add(lot.landmark);
            }
         }

         assertTrue(landmarks.contains("church"), "seed " + seed + ": " + landmarks);
         assertNotNull(v.green, "a green village has a green");
      }
   }

   /**
    * The user's 35th list, 1g.34 ("should be only max 2 landmarks in hamlets and only max 5 landmarks in villages"; the
    * pick "Everything, mixed"): every landmark lot but the green, the square and the farmsteads' homes counts; a village
    * always has its church, and villages differ in what they picked.
    */
   @Test
   void landmarksCapped() {
      java.util.Set<String> seen = new java.util.TreeSet<>();
      java.util.Set<List<String>> mixes = new java.util.HashSet<>();
      for (Kind kind : new Kind[]{Kind.PLAINS, Kind.HILLS, Kind.RIVER, Kind.COAST}) {
         for (VillagePlan.Form form : VillagePlan.Form.values()) {
            for (long seed = 1; seed <= 6; seed++) {
               VillagePlan v = village(kind, form, seed);
               List<String> landmarks = new ArrayList<>();
               for (Lot lot : v.fabric.lots) {
                  if (lot.use == Lot.Use.LANDMARK && !List.of("village_green", "square", "farmstead").contains(lot.landmark)) {
                     landmarks.add(lot.landmark);
                  }
               }

               landmarks.sort(null);
               seen.addAll(landmarks);
               int cap = v.hamlet ? VillagePlanner.HAMLET_LANDMARKS : VillagePlanner.VILLAGE_LANDMARKS;
               assertTrue(landmarks.size() <= cap, kind + " " + form + " seed " + seed + ": " + landmarks);
               if (!v.hamlet) {
                  mixes.add(landmarks);
               }
            }
         }
      }

      System.out.println("VillageTest.landmarksCapped: kinds seen " + seen + ", " + mixes.size() + " different village mixes");
      assertTrue(mixes.size() >= 8, mixes.size() + " different village mixes");
   }

   @Test
   void nothingStandsInWaterNorOnAnother() {
      for (Kind kind : new Kind[]{Kind.RIVER, Kind.RIVER_BEND, Kind.COAST, Kind.LAKESIDE, Kind.HILLS}) {
         for (long seed = 1; seed <= 3; seed++) {
            for (boolean hamlet : new boolean[]{true, false}) {
               VillagePlan v = VillagePlanner.plan(new SyntheticTerrain(kind, seed, 900.0), 0, 0, hamlet, seed);
               String what = kind + " seed " + seed + " " + v.form;
               assertTrue(v.houses() >= 1, what + ": no houses (the site is in water?)");
               for (Lot lot : v.fabric.lots) {
                  List<Polygon> own = new ArrayList<>(lot.sheds);
                  if (lot.footprint != null) {
                     own.add(lot.footprint);
                  }

                  for (Polygon b : own) {
                     for (Point p : Footprints.samples(b, 0.5, 0.1)) {
                        assertFalse(v.site.water(p), what + ": a " + (lot.landmark != null ? lot.landmark : lot.use) + " stands in water at " + p.x + ", "
                           + p.y);
                     }
                  }
               }

               for (Lot lot : v.fabric.lots) {
                  if (lot.footprint == null) {
                     // Fields, pastures and gardens are on dry land too (a parcel cut by a river is two).
                     int wet = 0;
                     List<Point> at = Footprints.samples(lot.shape, 1.0, -0.6);
                     for (Point p : at) {
                        wet += v.site.water(p) ? 1 : 0;
                     }

                     assertTrue(wet <= at.size() / 10, what + ": a " + lot.use + " is " + wet + "/" + at.size() + " in water");
                  }
               }

               List<Polygon> all = buildings(v);

               for (int i = 0; i < all.size(); i++) {
                  for (int j = i + 1; j < all.size(); j++) {
                     double both = Geo.intersection(Geo.of(all.get(i)), Geo.of(all.get(j))).getArea();
                     assertTrue(both < 0.05, what + ": two buildings overlap by " + both);
                  }
               }
            }
         }
      }
   }

   @Test
   void fieldsLeaveBuildingsAndRoadsAlone() {
      for (long seed = 1; seed <= 4; seed++) {
         VillagePlan v = VillagePlanner.plan(new SyntheticTerrain(Kind.PLAINS, seed, 900.0), 0, 0, false, seed);
         Geometry built = Geo.F.createPolygon();
         for (Polygon b : buildings(v)) {
            built = Geo.union(built, Geo.of(b));
         }

         int fields = 0;
         for (Lot lot : v.fabric.lots) {
            if (lot.use == Lot.Use.FIELD || lot.use == Lot.Use.PASTURE || lot.use == Lot.Use.ORCHARD || lot.use == Lot.Use.VINEYARD) {
               fields++;
               double under = Geo.intersection(Geo.of(lot.shape), built).getArea();
               assertTrue(under < 0.05, "seed " + seed + ": a " + lot.use + " covers a building by " + under);
            }
         }

         assertTrue(fields >= 4, "seed " + seed + ": only " + fields + " fields");
      }
   }

   @Test
   void palisadesGoRoundTheMiddle() {
      int seen = 0;
      for (long seed = 1; seed <= 40 && seen < 3; seed++) {
         VillagePlan v = VillagePlanner.plan(new SyntheticTerrain(Kind.PLAINS, seed, 900.0), 0, 0, false, seed);
         if (v.palisade == null) {
            continue;
         }

         seen++;
         assertTrue(Geo.of(v.palisade).contains(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(0.0, 0.0))),
            "seed " + seed + ": the middle is outside the palisade");
         assertFalse(v.palisadeGates.isEmpty(), "seed " + seed + ": no gate where the roads pass");
      }

      assertTrue(seen > 0, "no village in 40 had a palisade");
   }

   @Test
   void plansAreRepeatable() {
      VillagePlan a = VillagePlanner.plan(new SyntheticTerrain(Kind.RIVER, 5, 900.0), 0, 0, false, 5);
      VillagePlan b = VillagePlanner.plan(new SyntheticTerrain(Kind.RIVER, 5, 900.0), 0, 0, false, 5);
      assertEquals(a.form, b.form);
      assertEquals(a.fabric.lots.size(), b.fabric.lots.size());
      for (int i = 0; i < a.fabric.lots.size(); i++) {
         Polygon p = a.fabric.lots.get(i).shape;
         Polygon q = b.fabric.lots.get(i).shape;
         assertEquals(p.size(), q.size());
         assertEquals(p.get(0).x, q.get(0).x, 1e-9);
         assertEquals(p.get(0).y, q.get(0).y, 1e-9);
      }
   }

   @Test
   void theSettlementPlannerPicksByTier() {
      SettlementPlanner planner = SettlementPlanner.builtIn();
      SyntheticTerrain terrain = new SyntheticTerrain(Kind.PLAINS, 2, 900.0);
      SettlementPlanner.Settlement hamlet = planner.plan(terrain, 0, 0, Tier.HAMLET, 2);
      assertNull(hamlet.city());
      assertTrue(hamlet.village().hamlet);
      SettlementPlanner.Settlement town = planner.plan(terrain, 0, 0, Tier.MARKET_TOWN, 2);
      assertNull(town.village());
      assertNotNull(town.city());
      CityPlan v = planner.plan(terrain, 0, 0, Tier.VILLAGE, 2).blocks();
      assertFalse(v.plots().isEmpty());
      assertFalse(v.streets().isEmpty(), "a village's roads are its streets");
   }
}
