/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.road.GateStretch;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1m.71 (the user's screenshot of 2026-11-20, "road connecting to wall gates are broken and obstructed by structures":
 * a capital's road out of its south gate squeezed between houses; their pick "A: Rejoin the road"): BuildPlan.frontRoads
 * runs each road FRONT straight out of its gate, then back onto the road as planned, which the gate ward's lots were laid
 * along; clearGateRoads cuts the few lots still in its way back to its band. Along every gate road's first GateRoads.END
 * blocks past the walls no lot (fields, pastures and vineyards aside) and no building comes within its band, but a
 * landmark's whose building would have to move (none here).
 */
class GateRoadClearTest {
   private static final Set<String> OPEN = Set.of("field", "pasture", "vineyard");
   /** The polygon band's arcs stand a little inside the true band. */
   private static final double SLACK = 0.1;
   /** Sampled from this far out from the gate (the gate's own depth before it). */
   private static final double FROM = 6.0;

   @Test
   void gateRoadsClear() {
      int roads = 0;
      int cut = 0;
      int dropped = 0;
      int intoLots = 0;
      int intoBuildings = 0;
      for (Object[] t : new Object[][]{{Tier.CAPITAL, 2}, {Tier.CITY, 1}, {Tier.TOWN, 2}, {Tier.MARKET_TOWN, 1}}) {
         Tier tier = (Tier)t[0];
         int seed = (Integer)t[1];
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, tier.reach * 1.5);
         CityPlan raw = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed).blocks();
         CityPlan fronted = BuildPlan.frontRoads(raw);
         CityPlan plan = BuildPlan.clearGateRoads(fronted);
         for (int i = 0; i < plan.plots().size(); i++) {
            CityPlan.Plot a = fronted.plots().get(i);
            CityPlan.Plot b = plan.plots().get(i);
            cut += a.outline() != b.outline() ? 1 : 0;
            dropped += a.footprint() != null && b.footprint() == null ? 1 : 0;
         }

         List<List<double[]>> walls = GateStretch.walls(plan);
         for (List<double[]> road : GateStretch.gateRoads(plan)) {
            roads++;
            double[] cum = GateRoads.cumulative(road);
            for (double s = FROM; s <= Math.min(GateRoads.END, cum[cum.length - 1]); s += 1.0) {
               double[] q = GateRoads.at(road, cum, s);
               for (CityPlan.Plot p : plan.plots()) {
                  if (OPEN.contains(p.use()) || p.outline() == null || p.outline().size() < 3 || inside(walls, Shapes.centre(p.outline()))) {
                     continue;
                  }

                  boolean landmarkKept = p.landmark() != null && p.footprint() != null && near(p.footprint(), q) < GroundPlan.ROAD_CLEAR + BuildPlan.ROAD_KEEP;
                  if (near(p.outline(), q) < GroundPlan.ROAD_CLEAR - SLACK && !landmarkKept) {
                     intoLots++;
                     System.out.println("GateRoadClearTest: " + tier.id + " " + p.use() + " " + p.ward() + "'s lot " + String.format("%.2f", near(p.outline(), q))
                        + " from the road at " + (int)q[0] + ", " + (int)q[1]);
                  }

                  if (p.footprint() != null && near(p.footprint(), q) < GroundPlan.ROAD_CLEAR + SLACK) {
                     intoBuildings++;
                     System.out.println("GateRoadClearTest: " + tier.id + " " + p.use() + "/" + p.landmark() + "'s building " + String.format("%.2f", near(p.footprint(), q))
                        + " from the road at " + (int)q[0] + ", " + (int)q[1]);
                  }
               }
            }

            // (Rejoined: past the way back onto it, the road is the planned one.)
            List<double[]> planned = null;
            for (List<double[]> r : raw.roads()) {
               if (Math.hypot(r.get(r.size() - 1)[0] - road.get(road.size() - 1)[0], r.get(r.size() - 1)[1] - road.get(road.size() - 1)[1]) < 0.5) {
                  planned = r;
               }
            }

            assertTrue(planned != null, tier.id + ": a gate road with no planned road under it");
            for (int k = 3; k < road.size(); k++) {
               assertTrue(Shapes.polyline(road.get(k)[0], road.get(k)[1], planned) < 0.5, tier.id + ": the road leaves the planned one at " + (int)road.get(k)[0]
                  + ", " + (int)road.get(k)[1]);
            }
         }
      }

      System.out.println("GateRoadClearTest: " + roads + " gate roads; " + cut + " lots cut back, " + dropped + " buildings left out; into the band: " + intoLots
         + " lot samples, " + intoBuildings + " building samples");
      assertTrue(roads >= 10, "only " + roads + " gate roads");
      assertEquals(0, intoLots, intoLots + " samples of a lot in a gate road's band");
      assertEquals(0, intoBuildings, intoBuildings + " samples of a building in a gate road's band");
   }

   /** How near q is to the ring (negative inside it). */
   private static double near(List<double[]> ring, double[] q) {
      double e = Shapes.edge(q[0], q[1], ring);
      return Shapes.inside(ring, q[0], q[1]) ? -e : e;
   }

   private static boolean inside(List<List<double[]>> walls, double[] p) {
      for (List<double[]> w : walls) {
         if (Shapes.inside(w, p[0], p[1])) {
            return true;
         }
      }

      return false;
   }
}
