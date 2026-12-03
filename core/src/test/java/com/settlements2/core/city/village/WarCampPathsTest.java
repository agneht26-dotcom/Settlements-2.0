/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.village;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.geom.Point;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;

/**
 * 1m.19 (the user's screenshot of 2026-11-19, "trim the extra paths coming from pillager war camp settlements"): a war
 * camp's ways end a few blocks past its palisade's gates (VillagePlanner.trimOutside), each still through a gate.
 */
class WarCampPathsTest {
   @Test
   void waysEndByTheGates() {
      List<String> bad = new ArrayList<>();
      int camps = 0;
      for (int seed = 1; seed <= 4; seed++) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
            VillagePlan v = VillagePlanner.pillagers(land, 0, 0, Tier.WAR_CAMP, seed);
            if (v.palisade == null) {
               continue;
            }

            camps++;
            StringBuilder s = new StringBuilder("WarCampPathsTest: " + kind + " " + seed + ", " + v.roads.size() + " ways, " + v.palisadeGates.size()
               + " gates, ends out");
            for (List<Point> road : v.roads) {
               Point end = road.get(road.size() - 1);
               double out = Geo.of(v.palisade).distance(Geo.F.createPoint(new Coordinate(end.x, end.y)));
               s.append(String.format(" %.1f", out));
               if (out > (VillagePlanner.ARM_PAST + 1) * 1.5 + 0.5) {
                  bad.add(String.format("%s %d: a way ends %.1f units past the palisade", kind, seed, out));
               }
            }

            if (v.palisadeGates.size() < v.roads.size()) {
               bad.add(kind + " " + seed + ": " + v.roads.size() + " ways, " + v.palisadeGates.size() + " gates");
            }

            System.out.println(s);
         }
      }

      assertTrue(camps >= 4, "only " + camps + " camps with a palisade");
      assertTrue(bad.isEmpty(), "ways running on: " + bad);
   }
}
