/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Nothing is built on water: no building over it, no wall standing in it (walls go on the bank or shore). */
class DryLandTest {
   private static void assertDry(Model m, String what) {
      int buildings = 0;
      for (Patch patch : m.patches) {
         if (patch.ward == null) {
            continue;
         }

         for (Polygon b : patch.ward.geometry) {
            buildings++;
            for (Point v : Footprints.samples(b, 0.7, 0.0)) {
               assertFalse(m.site.water(v), what + ": a " + patch.ward.type() + " building over water at " + v.x + ", " + v.y);
            }
         }
      }

      assertTrue(buildings > 50, what + ": " + buildings + " buildings");
      List<CurtainWall> walls = new ArrayList<>(m.walls());
      if (m.citadel != null && m.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle) {
         walls.add(castle.wall);
      }

      // Every built stretch of wall stands on dry ground end to end (it is open across rivers), and so do its towers.
      for (CurtainWall w : walls) {
         List<Point> line = w.line();
         List<Boolean> built = w.lineSections();
         for (int j = 0; j < line.size(); j++) {
            if (!built.get(j)) {
               continue;
            }

            Point a = line.get(j);
            Point b = line.get((j + 1) % line.size());
            for (int t = 0; t <= 4; t++) {
               Point p = new Point(a.x + (b.x - a.x) * t / 4.0, a.y + (b.y - a.y) * t / 4.0);
               assertFalse(m.site.water(p), what + ": a wall stands in water at " + p.x + ", " + p.y);
            }
         }

         for (Point t : w.towers) {
            if (!w.drowned(t)) {
               Point at = w.builtPosition(t);
               assertFalse(m.site.water(at), what + ": a tower stands in water at " + at.x + ", " + at.y);
            }
         }
      }
   }

   @Test
   void citiesOnWetLandKeepDry() {
      for (Kind kind : new Kind[]{Kind.RIVER, Kind.RIVER_BEND, Kind.COAST, Kind.ISLAND, Kind.MOUNTAIN_VALLEY, Kind.LAKESIDE}) {
         for (long seed = 1; seed <= 3; seed++) {
            Site site = Site.analyse(new SyntheticTerrain(kind, seed, 900.0), 0, 0, 24, Site.DENSE_UNIT);
            Model m = new Model(new Model.Options().patches(24).seed(seed * 101).flags(true, true, true).site(site).rings(2));
            assertDry(m, kind + " seed " + seed);
         }
      }
   }

   @Test
   void waterArchetypesKeepDry() {
      CityPlanner planner = CityPlanner.builtIn();
      Object[][] cases = {{"river_split", Kind.RIVER}, {"river_bend", Kind.RIVER_BEND}, {"harbour", Kind.COAST}, {"harbour", Kind.LAKESIDE}};
      for (Object[] c : cases) {
         for (long seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain((Kind)c[1], seed, 900.0);
            CityPlanner.Planned p = planner.plan(terrain, 0, 0, Tier.CITY, seed, planner.recipe((String)c[0]));
            assertDry(p.model(), c[0] + " on " + c[1] + " seed " + seed);
         }
      }
   }
}
