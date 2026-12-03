/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The spiked gatehouses (GateHouses; the user's pick of 2026-11-04, "All palisade gates"): every gate of an outpost's,
 * a war camp's and the citadel's outer palisade gets exactly one, the small in the camps and the large on the citadel's
 * where no bend comes into it, and no tent, ger or fire stands on its ground.
 */
class GateHousesTest {
   @Test
   void everyPalisadeGateHasItsGatehouse() {
      int gates = 0;
      int large = 0;
      for (Tier tier : new Tier[]{Tier.OUTPOST, Tier.WAR_CAMP, Tier.CITADEL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            int seed = 1;
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan b = BuildPlan.of(settled.blocks(), settled.land());
            int wanted = 0;
            for (CityPlan.Wall w : b.plan.walls()) {
               if ("palisade".equals(w.kind()) && w.line().size() >= 3) {
                  wanted += w.gates().size();
               }
            }

            String site = tier + " " + kind + " " + seed;
            assertTrue(wanted > 0, site + " has palisade gates");
            assertEquals(wanted, b.gatehouses.size(), site + ": a gatehouse for each palisade gate");
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (GateHouses.House h : b.gatehouses) {
               Set<String> set = new HashSet<>();
               for (int cx = Math.floorDiv(h.x0(), 16); cx <= Math.floorDiv(h.x0() + h.w() - 1, 16); cx++) {
                  for (int cz = Math.floorDiv(h.z0(), 16); cz <= Math.floorDiv(h.z0() + h.d() - 1, 16); cz++) {
                     for (ChunkWork.Template t : b.chunk(cx, cz, real).templates) {
                        if (t.id().contains("spiked_gatehouse") && h.inside(t.x(), t.z(), 0.0)) {
                           set.add(t.id() + " " + t.x() + " " + t.y() + " " + t.z() + " " + t.rotation());
                        }
                     }
                  }
               }

               assertEquals(1, set.size(), site + ": one template on the gate at " + h.gx() + ", " + h.gz() + " " + set);
               assertTrue(set.iterator().next().contains(h.kind()), site + ": " + set + " is a " + h.kind());
               large += h.kind().endsWith("large") ? 1 : 0;
               for (CityPlan.Plot p : b.plan.plots()) {
                  if (p.landmark() == null && Set.of("tent", "ger", "campfire").contains(p.use()) && p.outline() != null) {
                     double[] box = Shapes.box(p.outline());
                     assertTrue(box[2] <= h.x0() || box[0] >= h.x0() + h.w() || box[3] <= h.z0() || box[1] >= h.z0() + h.d(),
                        site + ": a " + p.use() + " on the gatehouse at " + h.gx() + ", " + h.gz());
                  }
               }
            }

            gates += wanted;
            System.out.println("GateHousesTest: " + site + " gates " + wanted + " houses " + b.gatehouses);
         }
      }

      System.out.println("GateHousesTest: " + gates + " gates, " + large + " large");
      assertTrue(large > 0, "the citadel's outer palisade has large ones");
   }
}
