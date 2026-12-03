/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.village;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.geom.Point;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;

/**
 * 1m.39 (the user's pick of 2026-11-19, "Arms ending at nothing", docs/picks/crossroads-arms-2026-11-19.json): every arm
 * of a crossroads village ends by a house or landmark, a little past the last (VillagePlanner.trimArms), and two or more
 * arms stay. The villages are the crossroads ones among the first plains seeds (CrossroadsProbe: 4, 11, 12, 14).
 */
class CrossroadsArmsTest {
   @Test
   void armsEndByABuilding() {
      List<String> bad = new ArrayList<>();
      int villages = 0;
      for (int seed = 1; seed <= 20; seed++) {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.VILLAGE, seed);
         VillagePlan v = settled.village();
         if (v == null || v.form != VillagePlan.Form.CROSSROADS) {
            continue;
         }

         villages++;
         if (v.roads.size() < 2) {
            bad.add("seed " + seed + ": " + v.roads.size() + " arms");
         }

         StringBuilder s = new StringBuilder("CrossroadsArmsTest: seed " + seed + ", " + v.roads.size() + " arms, ends");
         for (List<Point> road : v.roads) {
            Point end = road.get(road.size() - 1);
            double near = Double.MAX_VALUE;
            for (Lot l : v.fabric.lots) {
               if (l.use == Lot.Use.HOUSE || l.use == Lot.Use.LANDMARK) {
                  near = Math.min(near, Geo.of(l.shape).distance(Geo.F.createPoint(new Coordinate(end.x, end.y))));
               }
            }

            s.append(String.format(" %.0f %.0f (%.1f from a lot)", end.x, end.y, near));
            if (near > VillagePlanner.ARM_REACH + VillagePlanner.ARM_PAST * 1.5 + 0.5) {
               bad.add(String.format("seed %d: an arm ends at %.0f %.0f, %.1f from a building", seed, end.x, end.y, near));
            }
         }

         System.out.println(s);
      }

      assertTrue(villages >= 2, "only " + villages + " crossroads villages");
      assertTrue(bad.isEmpty(), "arms ending at nothing: " + bad);
   }
}
