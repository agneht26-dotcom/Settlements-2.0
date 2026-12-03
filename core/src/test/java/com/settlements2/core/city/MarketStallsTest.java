/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;

/**
 * The 36th list's 1h.23 (the user: "amke the market stalls (atleast 1.5 times )bigger and also fix any obstructed doors
 * of market stalls, the amount of market stalls is how ever many fit"): every market square's stall pads are 8 by 8 (the
 * stalls were 5 x 5 at most); what each builds (its stall square to the world in its box's middle, ChunkLayout.stalls)
 * lies in the square, a walk of STALL_GAP from every other (at a corner two sides' end stalls met, shutting a booth's
 * side door) and off the square's middle; and as many as fit: every market of the towns planned has some.
 */
class MarketStallsTest {
   private static final CityPlanner PLANNER = CityPlanner.builtIn();

   @Test
   void stallsAreBiggerAndClearOfEachOther() {
      int markets = 0;
      int stalls = 0;
      List<String> bad = new ArrayList<>();
      List<String> each = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (long seed : new long[]{2, 4}) {
            Model m = PLANNER.plan(new SyntheticTerrain(Kind.PLAINS, seed, 900.0), 0, 0, tier, seed).model();
            double unit = m.site != null ? m.site.unit : 1.0;
            for (Lot lot : m.fabric.lots) {
               if (lot.use != Lot.Use.LANDMARK || !"market".equals(lot.landmark)) {
                  continue;
               }

               markets++;
               stalls += lot.sheds.size();
               each.add(tier.id + " " + seed + " " + lot.sheds.size() + "/" + Math.round(Math.abs(lot.shape.square()) * unit * unit));
               Geometry square = Geo.of(lot.shape);
               Point mid = lot.shape.centroid();
               List<Geometry> foots = new ArrayList<>();
               for (Polygon pad : lot.sheds) {
                  double w = Point.distance(pad.get(0), pad.get(1)) * unit;
                  double d = Point.distance(pad.get(1), pad.get(2)) * unit;
                  if (Math.abs(w - 8.0) > 0.01 || Math.abs(d - 8.0) > 0.01) {
                     bad.add(tier.id + " " + seed + ": a pad " + w + " x " + d);
                  }

                  double cx = (pad.get(0).x + pad.get(2).x) / 2.0;
                  double cy = (pad.get(0).y + pad.get(2).y) / 2.0;
                  double h = 4.0 / unit;
                  Geometry foot = Geo.quad(new Point(cx - h, cy - h), new Point(cx + h, cy - h), new Point(cx + h, cy + h), new Point(cx - h, cy + h));
                  if (!square.covers(foot)) {
                     bad.add(tier.id + " " + seed + ": a stall out of its square");
                  }

                  if (Math.hypot(cx - mid.x, cy - mid.y) * unit < 3.0 + 4.0) {
                     bad.add(tier.id + " " + seed + ": a stall on the square's middle");
                  }

                  // (Its corners kept clear, where the streets come in: OpenSpaces.STALL_CORNER.)
                  for (Point v : lot.shape) {
                     if (foot.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(v.x, v.y))) * unit < 4.0 - 1e-3) {
                        bad.add(tier.id + " " + seed + ": a stall in a corner of the square");
                     }
                  }

                  for (Geometry g : foots) {
                     if (foot.distance(g) * unit < 3.0 - 1e-3) {
                        bad.add(tier.id + " " + seed + ": two stalls " + Math.round(foot.distance(g) * unit * 10.0) / 10.0 + " apart");
                     }
                  }

                  foots.add(foot);
               }

               if (lot.sheds.isEmpty()) {
                  bad.add(tier.id + " " + seed + ": a market with no stall (" + Math.round(Math.abs(lot.shape.square()) * unit * unit) + " square blocks)");
               }
            }
         }
      }

      System.out.println("MarketStallsTest: " + markets + " markets, " + stalls + " stalls of 8 x 8; " + bad.size() + " faults " + bad.subList(0, Math.min(10, bad.size())) + "; stalls/square blocks " + each);
      assertTrue(markets >= 4, markets + " markets");
      assertTrue(bad.isEmpty(), bad.toString());
   }
}
