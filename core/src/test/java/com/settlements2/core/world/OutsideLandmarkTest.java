/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The user's LM-3 (2026-10-18 picks, built 2026-10-31): outside a settlement's walls no town hall, guild hall or church
 * (cathedrals are wards inside), and an inn or tavern there the small kind (two storeys, its least site).
 */
class OutsideLandmarkTest {
   @Test
   void smallerLandmarksOutsideTheWalls() {
      int inside = 0;
      int outside = 0;
      int small = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (long seed : new long[]{1L, 2L}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            CityPlan.Wall outer = null;
            for (CityPlan.Wall w : plan.walls()) {
               outer = "outer".equals(w.kind()) ? w : outer;
            }

            if (outer == null) {
               continue;
            }

            for (CityPlan.Plot p : plan.plots()) {
               if (p.footprint() == null || p.landmark() == null) {
                  continue;
               }

               double[] c = Shapes.centre(p.footprint());
               boolean in = Shapes.inside(outer.line(), c[0], c[1]);
               String where = tier + " " + seed + " " + p.landmark() + " at " + Math.round(c[0]) + ", " + Math.round(c[1]);
               if (java.util.Set.of("town_hall", "guild_hall", "church", "cathedral").contains(p.landmark())) {
                  inside += in ? 1 : 0;
                  assertTrue(in, where + " outside the walls");
               }

               if (!in && java.util.Set.of("inn", "tavern").contains(p.landmark())) {
                  outside++;
                  double[] box = Shapes.box(p.footprint());
                  // (The least sites: since 0y.4 the smallest of its templates' rooms (Prebuilt.rooms, the last), a block of
                  // slack for the frame.)
                  double[][] rooms = Prebuilt.rooms(p.landmark());
                  double most = Math.min(rooms[rooms.length - 1][0], rooms[rooms.length - 1][1]) + 1.0;
                  boolean fits = Math.min(box[2] - box[0], box[3] - box[1]) <= most;
                  small += fits ? 1 : 0;
                  assertTrue(fits, where + ": " + Math.round(box[2] - box[0]) + " x " + Math.round(box[3] - box[1]) + ", " + p.storeys() + " storeys");
               }
            }
         }
      }

      System.out.println("OutsideLandmarkTest: " + inside + " halls and churches inside; " + outside + " inns and taverns outside, " + small + " small");
      assertTrue(inside > 0, "halls and churches inside the walls");
   }

   /**
    * The user's 29th list, 1a.16 ("instead of landmarks and structures outside the wall cuting into the farmlands, can u
    * generate the farmlands after"; the pick "Fields after"): the fields are laid round what stands outside the walls,
    * a margin off it, not cut to its lot's edge. (Windmills left out: since 1m.80, the user's "i told u to add fields
    * around them", the fields come up to a mill's lot; WindmillFieldsTest.)
    */
   @Test
   void fieldsLaidRoundOutsideLandmarks() {
      org.locationtech.jts.geom.GeometryFactory g = new org.locationtech.jts.geom.GeometryFactory();
      int landmarks = 0;
      int touching = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (long seed : new long[]{1L, 2L, 3L}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            CityPlan.Wall outer = null;
            for (CityPlan.Wall w : plan.walls()) {
               outer = "outer".equals(w.kind()) ? w : outer;
            }

            if (outer == null) {
               continue;
            }

            java.util.List<org.locationtech.jts.geom.Geometry> fields = new java.util.ArrayList<>();
            for (CityPlan.Plot p : plan.plots()) {
               if (java.util.Set.of("field", "pasture", "orchard", "vineyard").contains(p.use()) && p.outline() != null && p.outline().size() >= 3) {
                  fields.add(polygon(g, p.outline()));
               }
            }

            for (CityPlan.Plot p : plan.plots()) {
               if (p.landmark() == null || "windmill".equals(p.landmark()) || p.outline() == null || p.outline().size() < 3) {
                  continue;
               }

               double[] c = Shapes.centre(p.outline());
               if (Shapes.inside(outer.line(), c[0], c[1])) {
                  continue;
               }

               landmarks++;
               org.locationtech.jts.geom.Geometry lot = polygon(g, p.outline());
               double near = Double.MAX_VALUE;
               for (org.locationtech.jts.geom.Geometry f : fields) {
                  near = Math.min(near, lot.distance(f));
               }

               if (near < FIELD_MARGIN) {
                  touching++;
                  where.append(' ').append(tier).append(seed).append(' ').append(p.landmark()).append(" (").append(Math.round(near * 10) / 10.0).append(')');
               }
            }
         }
      }

      System.out.println("OutsideLandmarkTest: " + landmarks + " landmarks outside the walls, " + touching + " with a field within " + FIELD_MARGIN
         + " blocks:" + where);
      assertTrue(landmarks >= 10 && touching == 0, touching + " of " + landmarks + " landmarks outside the walls with a field within " + FIELD_MARGIN + " blocks:" + where);
   }

   /**
    * How near (blocks) a field may come to a landmark's lot outside the walls (67 of 139 touched it, 0.0, before 1a.16;
    * after it two farmsteads came 1.2 and 1.9 near).
    */
   static final double FIELD_MARGIN = 1.0;

   private static org.locationtech.jts.geom.Geometry polygon(org.locationtech.jts.geom.GeometryFactory g, java.util.List<double[]> ring) {
      org.locationtech.jts.geom.Coordinate[] c = new org.locationtech.jts.geom.Coordinate[ring.size() + 1];
      for (int i = 0; i < ring.size(); i++) {
         c[i] = new org.locationtech.jts.geom.Coordinate(ring.get(i)[0], ring.get(i)[1]);
      }

      c[ring.size()] = c[0];
      return g.createPolygon(c).buffer(0.0);
   }
}
