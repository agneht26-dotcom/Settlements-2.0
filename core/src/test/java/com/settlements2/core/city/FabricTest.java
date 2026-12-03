/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Block;
import com.settlements2.core.city.fabric.Fabric;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.geom.Point;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;

/** M3: wards cut into blocks and lots along their streets. */
class FabricTest {
   private static final CityPlanner PLANNER = CityPlanner.builtIn();

   private static Model city(String archetype, Kind kind, long seed) {
      return PLANNER.plan(new SyntheticTerrain(kind, seed, 900.0), 0, 0, Tier.CITY, seed, PLANNER.recipe(archetype)).model();
   }

   @Test
   void lotsTileTheirBlocksWithoutOverlap() {
      for (Object[] c : new Object[][]{{"concentric", Kind.PLAINS}, {"river_split", Kind.RIVER}, {"harbour", Kind.COAST}}) {
         Model m = city((String)c[0], (Kind)c[1], 2);
         Fabric f = m.fabric;
         assertEquals(0, f.failed, c[0] + ": wards the cutting failed on");
         assertTrue(f.lots.size() > 150, c[0] + ": " + f.lots.size() + " lots");
         for (Block block : f.blocks) {
            double sum = 0.0;
            Geometry union = Geo.F.createPolygon();
            for (Lot lot : block.lots) {
               Geometry g = Geo.of(lot.shape);
               sum += g.getArea();
               union = Geo.union(union, g);
            }

            // Lots do not overlap (their union is as big as their sum) and stay in the block.
            assertTrue(sum - union.getArea() < 0.05 * Math.max(1.0, sum), c[0] + ": lots overlap in a block (" + sum + " vs " + union.getArea() + ")");
            assertTrue(union.getArea() <= Geo.of(block.shape).getArea() * 1.02 + 0.5, c[0] + ": lots spill out of their block");
         }
      }
   }

   @Test
   void housesStandOnTheirLotsFacingTheStreet() {
      Model m = city("concentric", Kind.PLAINS, 4);
      int houses = 0;
      int built = 0;
      int fronting = 0;
      for (Lot lot : m.fabric.lots) {
         if (lot.footprint == null) {
            continue;
         }

         houses++;
         double outside = Geo.difference(Geo.of(lot.footprint), Geo.of(lot.shape)).getArea();
         // (An arena's lot has its corners cut, where its oval leaves its box empty: Countryside.cornersCut, 2026-11-18; its
         // box may stick out of it there, by no more than the four corners' triangles.)
         double corners = "arena".equals(lot.landmark) ? 2.0 * 0.24 * 0.24 * Geo.of(lot.footprint).getArea() + 0.5 : 0.01;
         assertTrue(outside < corners, "a house sticks out of its lot by " + outside + " (" + lot.landmark + ")");
         if (lot.frontA != null && lot.use != Lot.Use.LANDMARK) {
            // The house touches its street side (a square carved out of a corner may leave one set back).
            double d = Double.MAX_VALUE;
            for (Point v : lot.footprint) {
               d = Math.min(d, distance(v, lot.frontA, lot.frontB));
            }

            built++;
            fronting += d < 0.6 ? 1 : 0;
         }
      }

      assertTrue(houses > 200, houses + " houses");
      assertTrue(built > houses / 2, "most houses face a street");
      // (94%: squared to the world, a house on a slanting street with a narrow front cannot always reach it, and since
      // 2026-10-13 the way in at each gate is kept clear and walls run straight at gates.)
      assertTrue(fronting > built * 0.94, fronting + " of " + built + " street houses touch their street");
   }

   @Test
   void theCityIsBuiltUpButNotSolid() {
      Model m = city("concentric", Kind.PLAINS, 5);
      double lots = 0.0;
      double buildings = 0.0;
      for (Lot lot : m.fabric.lots) {
         if (lot.patch.withinWalls) {
            lots += Math.abs(lot.shape.square());
            if (lot.footprint != null) {
               buildings += Math.abs(lot.footprint.square());
            }

            for (var s : lot.sheds) {
               buildings += Math.abs(s.square());
            }
         }
      }

      double share = buildings / lots;
      assertTrue(share > 0.3 && share < 0.85, "built share inside the walls " + share);
      assertFalse(m.fabric.lanes.isEmpty(), "big wards are cut into blocks by lanes");
   }

   @Test
   void buildingsKeepTwoBlocksFromTheWallAndTurnToIt() {
      // User, 2026-10-13: "the structure to wall distance should be just 2 blocks"; buildings inside and near a wall
      // follow it.
      for (long seed : new long[]{3, 7}) {
         Model m = city("concentric", Kind.PLAINS, seed);
         double unit = m.site.unit;
         double half = 2.0; // a city's wall
         int near = 0;
         int turned = 0;
         for (Lot lot : m.fabric.lots) {
            List<com.settlements2.core.watabou.geom.Polygon> all = new java.util.ArrayList<>(lot.sheds);
            if (lot.footprint != null) {
               all.add(lot.footprint);
            }

            for (com.settlements2.core.watabou.geom.Polygon b : all) {
               Geometry g = Geo.of(b);
               for (com.settlements2.core.watabou.building.CurtainWall w : m.walls()) {
                  List<Point> line = w.line();
                  List<Boolean> built = w.lineSections();
                  for (int i = 0; i < line.size(); i++) {
                     if (built != null && !built.get(i)) {
                        continue;
                     }

                     Point a = line.get(i);
                     Point c = line.get((i + 1) % line.size());
                     Geometry piece = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{new org.locationtech.jts.geom.Coordinate(a.x, a.y),
                        new org.locationtech.jts.geom.Coordinate(c.x, c.y)});
                     double blocks = g.distance(piece) * unit;
                     assertTrue(blocks >= half + 2.0 - 0.3, seed + ": a building " + blocks + " blocks from the wall's line (" + lot.use + " " + lot.landmark + " shed " + (b != lot.footprint) + " wall " + m.walls().indexOf(w) + " of " + m.walls().size() + ")");
                  }
               }
            }

            // A house inside the wall and close to it has a side along the wall's line there (turned to it, or cut).
            if (lot.footprint == null || m.wall == null || lot.use == Lot.Use.LANDMARK) {
               continue;
            }

            Point c = lot.footprint.centroid();
            List<Point> line = m.wall.line();
            if (!Footprints.inside(line, c.x, c.y)) {
               continue;
            }

            int k = -1;
            double d = Double.MAX_VALUE;
            for (int i = 0; i < line.size(); i++) {
               // (Where the town's wall is left to the castle's, the castle's wall is the one a house follows.)
               double e = m.wall.lineSections().get(i) ? distance(c, line.get(i), line.get((i + 1) % line.size())) : Double.MAX_VALUE;
               if (e < d) {
                  d = e;
                  k = i;
               }
            }

            if (d * unit > half + 2.0 + 6.0) {
               continue;
            }

            near++;
            Point a = line.get(k);
            Point b = line.get((k + 1) % line.size());
            double wall = Math.atan2(b.y - a.y, b.x - a.x);
            for (int i = 0; i < lot.footprint.size(); i++) {
               Point p = lot.footprint.get(i);
               Point q = lot.footprint.get((i + 1) % lot.footprint.size());
               double side = Math.atan2(q.y - p.y, q.x - p.x);
               double off = Math.abs(Math.IEEEremainder(side - wall, Math.PI / 2.0));
               if (off < Math.toRadians(12.0)) {
                  turned++;
                  break;
               }
            }
         }

         assertTrue(m.squaring.aligned > 10 && m.squaring.cut > 0, seed + ": " + m.squaring.aligned + " buildings turned to the wall, " + m.squaring.cut + " cut");
         // (At least 8 by the wall to judge by: the gates moved to flatter ground leave seed 3 with 9.)
         // (Nine in ten, rounded down: a shop just at the reach's edge may stay square to the world; with nine by the wall
         // one may, since the landmarks moved apart on 2026-10-17.)
         assertTrue(near >= 8 && turned >= (int)(near * 0.9), seed + ": " + turned + " of " + near + " houses by the wall follow it");
      }
   }

   @Test
   void housesAreBigEnoughAndLongSlantingOnesBecomeRows() {
      // User, 2026-10-13: "a house should be at least 7x6 or 6x7"; "long structure that is not aligned to grid" (a
      // long building on a slanting street is cut into a row of houses, each square to the world where it has room).
      int rows = 0;
      int houses = 0;
      int longSlanting = 0;
      for (long seed : new long[]{1, 2, 3}) {
         Model m = city("concentric", Kind.PLAINS, seed);
         double unit = m.site.unit;
         rows += m.squaring.rows;
         for (Lot lot : m.fabric.lots) {
            if (lot.footprint == null || lot.use == Lot.Use.LANDMARK) {
               continue;
            }

            houses++;
            // Its size along its longest side and across it.
            int n = lot.footprint.size();
            double longest = 0.0;
            double dx = 1.0;
            double dz = 0.0;
            for (int i = 0; i < n; i++) {
               Point a = lot.footprint.get(i);
               Point b = lot.footprint.get((i + 1) % n);
               double len = Point.distance(a, b);
               if (len > longest) {
                  longest = len;
                  dx = (b.x - a.x) / len;
                  dz = (b.y - a.y) / len;
               }
            }

            double lo1 = Double.MAX_VALUE;
            double hi1 = -Double.MAX_VALUE;
            double lo2 = Double.MAX_VALUE;
            double hi2 = -Double.MAX_VALUE;
            for (Point v : lot.footprint) {
               lo1 = Math.min(lo1, v.x * dx + v.y * dz);
               hi1 = Math.max(hi1, v.x * dx + v.y * dz);
               lo2 = Math.min(lo2, -v.x * dz + v.y * dx);
               hi2 = Math.max(hi2, -v.x * dz + v.y * dx);
            }

            double along = (hi1 - lo1) * unit;
            double across = (hi2 - lo2) * unit;
            assertTrue(Math.min(along, across) >= 6.0 - 0.05 && Math.max(along, across) >= 7.0 - 0.05,
               seed + ": a " + lot.use + " of " + along + " x " + across + " blocks");
            double slant = Math.abs(Math.IEEEremainder(Math.atan2(dz, dx), Math.PI / 2.0));
            longSlanting += slant > Math.toRadians(8.0) && along >= 16.0 ? 1 : 0;
         }
      }

      assertTrue(rows >= 5, rows + " long buildings were made rows");
      // What is left long and slanting follows a wall (see buildingsKeepTwoBlocksFromTheWallAndTurnToIt).
      assertTrue(longSlanting * 100 <= houses, longSlanting + " of " + houses + " houses are long and slanting");
   }

   @Test
   void noTriangularBuildingsAndCastlesFollowTheirWalls() {
      // User, 2026-10-13: "avoid triangular structures as much as possible"; the buildings inside a separately walled
      // part "should follow the shape of the walls surrounding them".
      int inCastle = 0;
      int following = 0;
      for (long seed : new long[]{2, 4, 6, 8}) {
         Model m = city(seed % 4 == 0 ? "castle_and_market" : "concentric", Kind.PLAINS, seed);
         for (Lot lot : m.fabric.lots) {
            if (lot.footprint != null && lot.use != Lot.Use.LANDMARK) {
               assertFalse(com.settlements2.core.city.fabric.Squaring.awkward(lot.footprint), seed + ": a triangular or sharp house " + lot.footprint);
            }

            for (com.settlements2.core.watabou.geom.Polygon shed : lot.sheds) {
               assertFalse(com.settlements2.core.city.fabric.Squaring.awkward(shed), seed + ": a triangular shed or stall");
            }
         }

         if (m.citadel == null || !(m.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle)) {
            continue;
         }

         List<Point> line = castle.wall.line();
         for (Lot lot : m.fabric.lots) {
            // (Not the castle's own lot: its keep is built by `Castles`, whose ranges follow the castle's walls, CastleBuildTest;
            // since 2026-10-18 a city's castle is grown from several patches and the planner's notional keep rectangle no
            // longer sits square to one wall.)
            if (lot.footprint == null || !Footprints.inside(line, lot.footprint.centroid().x, lot.footprint.centroid().y) || "citadel".equals(lot.landmark)) {
               continue;
            }

            inCastle++;
            Point c = lot.footprint.centroid();
            int k = 0;
            double d = Double.MAX_VALUE;
            for (int i = 0; i < line.size(); i++) {
               double e = distance(c, line.get(i), line.get((i + 1) % line.size()));
               if (e < d) {
                  d = e;
                  k = i;
               }
            }

            double wall = Math.atan2(line.get((k + 1) % line.size()).y - line.get(k).y, line.get((k + 1) % line.size()).x - line.get(k).x);
            for (int i = 0; i < lot.footprint.size(); i++) {
               Point p = lot.footprint.get(i);
               Point q = lot.footprint.get((i + 1) % lot.footprint.size());
               if (Math.abs(Math.IEEEremainder(Math.atan2(q.y - p.y, q.x - p.x) - wall, Math.PI / 2.0)) < Math.toRadians(15.0)) {
                  following++;
                  break;
               }
            }
         }
      }

      assertTrue(following >= inCastle * 0.75, following + " of " + inCastle + " buildings in castles follow their walls");
   }

   private static double distance(Point p, Point a, Point b) {
      double dx = b.x - a.x;
      double dy = b.y - a.y;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
      return Math.hypot(p.x - a.x - dx * t, p.y - a.y - dy * t);
   }

   @Test
   void blockPlanCarriesTheLots() {
      var p = PLANNER.plan(new SyntheticTerrain(Kind.PLAINS, 6, 900.0), 0, 0, Tier.TOWN, 6, PLANNER.recipe("concentric"));
      CityPlan plan = p.blocks();
      assertFalse(plan.plots().isEmpty());
      List<CityPlan.Plot> shops = plan.plots().stream().filter(x -> x.use().equals("shop")).toList();
      assertFalse(shops.isEmpty(), "shops on the main streets");
      for (CityPlan.Plot x : plan.plots()) {
         assertTrue(x.outline().size() >= 3);
      }
   }
}
