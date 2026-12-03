/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;

/**
 * The user's 29th list, 1a.39 ("if theres any empty spaces inside pillager settlements, just fill them with tents and
 * other basic pillager structures. you can also reuse our procedural house structure we made for villagers, just change
 * the block pallete"; the pick "Tents + works + houses"): inside a stronghold's town wall the town's lots too small for
 * a tent of their own are joined and tented, its wide bare ground too, and big house lots get a dark stone house; no
 * tent on another nor on a street.
 */
class PillagerFillTest {
   static final GeometryFactory G = new GeometryFactory();

   static Geometry poly(List<double[]> r) {
      Coordinate[] c = new Coordinate[r.size() + 1];
      for (int i = 0; i < r.size(); i++) {
         c[i] = new Coordinate(r.get(i)[0], r.get(i)[1]);
      }

      c[r.size()] = c[0];
      return G.createPolygon(c).buffer(0.0);
   }

   @Test
   void strongholdsFilled() {
      for (Tier tier : new Tier[]{Tier.CITADEL, Tier.FORTRESS}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
         CityPlan plan = settled.blocks();
         Geometry inside = null;
         for (CityPlan.Wall w : plan.walls()) {
            // (A citadel's town wall is its palisade since the 35th list's 1g.1; the smallest ring is the town's either way.)
            if (("outer".equals(w.kind()) || "town".equals(w.kind()) || "palisade".equals(w.kind())) && w.line().size() >= 3) {
               Geometry g = poly(w.line());
               inside = inside == null || g.getArea() < inside.getArea() ? g : inside;
            }
         }

         assertTrue(inside != null, tier + " has a town wall");
         // (1a.36, "atleast 1.5 times bigger": the citadel's fort about 225 square inside its wall, was 150.)
         if (tier == Tier.CITADEL) {
            double fort = 0.0;
            for (CityPlan.Wall w : plan.walls()) {
               if ("ring".equals(w.kind()) && w.line().size() >= 3) {
                  double[] box = Shapes.box(w.line());
                  // (1k.3: the fort's wall a pentagon, as wide as the old square across, its other way 0.95 of it.)
                  fort = Math.max(fort, Math.max(box[2] - box[0], box[3] - box[1]));
               }
            }

            assertTrue(fort >= 220.0, "the citadel's fort " + fort + " across");
         }
         double yards = 0.0;
         int houses = 0;
         List<Geometry> tents = new ArrayList<>();
         for (CityPlan.Plot p : plan.plots()) {
            if (p.outline() == null || p.outline().size() < 3) {
               continue;
            }

            Geometry g = poly(p.outline());
            if (!inside.contains(g.getInteriorPoint())) {
               continue;
            }

            if ("yard".equals(p.use())) {
               yards += g.getArea();
            } else if ("house".equals(p.use()) && Houses.PILLAGER.equals(p.ward())) {
               houses++;
            } else if ("tent".equals(p.use()) && p.footprint() != null) {
               tents.add(poly(p.footprint()));
            }
         }

         double share = yards / inside.getArea();
         int overlaps = 0;
         for (int i = 0; i < tents.size(); i++) {
            for (int k = i + 1; k < tents.size(); k++) {
               overlaps += tents.get(i).intersection(tents.get(k)).getArea() > 0.5 ? 1 : 0;
            }
         }

         int onStreets = 0;
         for (List<double[]> st : plan.streets()) {
            if (st.size() < 2) {
               continue;
            }

            Geometry line = G.createLineString(st.stream().map(v -> new Coordinate(v[0], v[1])).toArray(Coordinate[]::new));
            for (Geometry t : tents) {
               onStreets += t.intersects(line) ? 1 : 0;
            }
         }

         System.out.printf("PillagerFillTest: %s: %d tents, %d dark houses, yards %.0f of %.0f inside (%.2f), %d overlaps, %d on streets%n", tier,
            tents.size(), houses, yards, inside.getArea(), share, overlaps, onStreets);
         // (Before 1a.39 the yards held 0.42 of a citadel's inside, no houses; now 0.28, a fortress 0.31.)
         // (0.34 since 1j.27: a landmark's spare ground given back as garden lots with no house, the camp's open yards with
         // tents on them, a citadel 0.335.)
         assertTrue(share < 0.34, tier + ": yards " + share + " of the inside");
         assertTrue(houses >= 3, tier + ": " + houses + " dark houses");
         assertTrue(overlaps == 0 && onStreets == 0, tier + ": " + overlaps + " tents on tents, " + onStreets + " on streets");

         // The dark houses built in the pillagers' stone, never the villagers' plaster or timber walls.
         if (tier == Tier.CITADEL) {
            BuildPlan build = BuildPlan.of(plan, settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Material, Integer> n = new HashMap<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     n.merge(k.material(), 1, Integer::sum);
                  }
               }
            }

            int dark = n.getOrDefault(Material.ROOF_DARK, 0);
            int plaster = n.getOrDefault(Material.HOUSE_WALL, 0) + n.getOrDefault(Material.HOUSE_UPPER, 0);
            System.out.println("PillagerFillTest: citadel: " + dark + " dark roof blocks, " + plaster + " house plaster");
            assertTrue(dark > 100 && plaster == 0, dark + " dark roof blocks, " + plaster + " house plaster in a citadel");
         }
      }
   }
}
