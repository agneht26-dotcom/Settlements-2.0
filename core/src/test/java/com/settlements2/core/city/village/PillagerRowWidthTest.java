/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.village;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.7 (the user's screenshot of 2026-11-19, "decrease the width of smaller pilager settlements"): a scout camp's and a
 * hideout's way, the room between the lots either side of it, about four blocks (VillagePlanner.PILLAGER_ROW_HALF), was
 * five and a half.
 */
class PillagerRowWidthTest {
   @Test
   void smallSitesWaysAreNarrow() {
      double sum = 0.0;
      int n = 0;
      for (Tier tier : new Tier[]{Tier.SCOUT_CAMP, Tier.HIDEOUT}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
            VillagePlan v = VillagePlanner.pillagers(land, 0, 0, tier, seed);
            for (com.settlements2.core.city.fabric.Lot l : v.fabric.lots) {
               // (A lot fronting a road: within six blocks of the road's line; units of 2.75 blocks.)
               double near = Double.MAX_VALUE;
               for (List<com.settlements2.core.watabou.geom.Point> road : v.roads) {
                  org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[road.size()];
                  for (int i = 0; i < road.size(); i++) {
                     c[i] = new org.locationtech.jts.geom.Coordinate(road.get(i).x, road.get(i).y);
                  }

                  near = Math.min(near, com.settlements2.core.city.fabric.Geo.of(l.shape).distance(com.settlements2.core.city.fabric.Geo.F.createLineString(c)) * v.site.unit);
               }

               if (near < 6.0) {
                  sum += near;
                  n++;
               }
            }
         }
      }

      double room = n == 0 ? 0.0 : 2.0 * sum / n;
      System.out.println(String.format("PillagerRowWidthTest: %d lots by the ways, room between them %.1f blocks", n, room));
      assertTrue(n >= 6, "only " + n + " lots by the ways");
      assertTrue(room <= 4.6, String.format("the way %.1f blocks between its lots", room));
   }
}
