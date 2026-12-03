/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Pattern Book's T-1, T-3 and T-10 (the user's picks, 2026-10-14): stripped-log beams along the storey lines and
 * under the eaves, lying along their walls (the posts stay bark logs); drip lines of upside-down stairs outside along the
 * storey lines between storeys; upside-down stairs under the eaves on buildings of two storeys or more; ridges capped
 * with slabs. In the plains town of HouseTest.
 */
class FacadeTest {
   @Test
   void beamsDripLinesEavesAndRidges() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      int[] b = build.bounds();
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
            }
         }
      }

      int houses = 0;
      // (Only the blocks over the houses and their eaves, a block and a half round each: the landmarks are templates since
      // 0y.4 step 3, 2026-11-02, and their roofs were counted here before as if the houses'.)
      java.util.Set<Long> over = new java.util.HashSet<>();
      // (Each column inside a house's footprint, to its house, for the ridge's top: see ridges below.)
      Map<Long, Integer> owner = new HashMap<>();
      for (int id = 0; id < build.plan.plots().size(); id++) {
         CityPlan.Plot p = build.plan.plots().get(id);
         if (!Houses.builds(p)) {
            continue;
         }

         houses++;
         double[] box = Shapes.box(p.footprint());
         for (int x = (int)Math.floor(box[0]) - 2; x <= (int)Math.ceil(box[2]) + 2; x++) {
            for (int z = (int)Math.floor(box[1]) - 2; z <= (int)Math.ceil(box[3]) + 2; z++) {
               if (Shapes.inside(p.footprint(), x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, p.footprint()) <= 1.5) {
                  over.add(((long)x << 32) ^ (z & 0xffffffffL));
               }

               if (Shapes.inside(p.footprint(), x + 0.5, z + 0.5)) {
                  owner.put(((long)x << 32) ^ (z & 0xffffffffL), id);
               }
            }
         }
      }

      // Each house's roof top: its highest roof block or roof log.
      Map<Integer, Integer> top = new HashMap<>();
      for (ChunkWork.Block k : at.values()) {
         Integer id = owner.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
         if (id != null && (Houses.roofing(k.material()) || k.material().name().startsWith("ROOF_LOG"))) {
            top.merge(id, k.y(), Math::max);
         }
      }

      int beams = 0;
      int lying = 0;
      int drips = 0;
      int eaves = 0;
      int ridges = 0;
      int ridgeLogs = 0;
      for (ChunkWork.Block k : at.values()) {
         if (!over.contains(((long)k.x() << 32) ^ (k.z() & 0xffffffffL))) {
            continue;
         }

         if (k.material() == Material.BEAM) {
            beams++;
            // Lying along its wall: the blocks either side along its axis are wall too (a beam, a post or a window), not air.
            int dx = k.facing() == 1 ? 1 : 0;
            int dz = k.facing() == 2 ? 1 : 0;
            ChunkWork.Block a = at.get(GateStepTest.key(k.x() + dx, k.y(), k.z() + dz));
            ChunkWork.Block c = at.get(GateStepTest.key(k.x() - dx, k.y(), k.z() - dz));
            lying += a != null && c != null ? 1 : 0;
         }

         drips += k.material() == Material.STAIR_WOOD && k.shape() == Material.Shape.STAIRS_TOP ? 1 : 0;
         eaves += Houses.roofing(k.material()) && k.shape() == Material.Shape.STAIRS_TOP ? 1 : 0;
         ridges += Houses.roofing(k.material()) && k.shape() == Material.Shape.SLAB ? 1 : 0;
         Integer id = owner.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
         ridgeLogs += id != null && k.material().name().startsWith("ROOF_LOG") && k.y() == top.get(id) ? 1 : 0;
      }

      System.out.println("FacadeTest: " + houses + " houses, " + beams + " beams (" + lying + " lying along their wall), " + drips + " drip-line stairs, "
         + eaves + " eave stairs, " + ridges + " ridge slabs, " + ridgeLogs + " ridge logs");
      assertTrue(beams >= houses * 10, beams + " beams in " + houses + " houses");
      assertTrue(lying >= beams * 0.9, lying + " of " + beams + " beams lying along their wall");
      assertTrue(drips >= houses * 5, drips + " drip-line stairs in " + houses + " houses");
      assertTrue(eaves >= houses * 5, eaves + " eave stairs in " + houses + " houses");
      // (3 a house since 2026-11-02: counted over the houses alone they were 4.0 a house before 0y.4 too, 540 in 134; the
      // landmarks' roofs made up the 5. 3.6 then, 378 in 104.)
      // (Slabs or the ridge's log since 2026-11-11: the roof trim's logs run along the ridge since 0y.14, the user's picks
      // of 2026-11-02, uncapped, so only thatch, dormers and wings kept their slabs; the town re-sized by 1g.2 has 84 small
      // slum houses without dormers, 0.5 slabs a house, and fell to 2.3 slabs a house, 760 in 325.)
      assertTrue(ridges + ridgeLogs >= houses * 3, ridges + " ridge slabs and " + ridgeLogs + " ridge logs in " + houses + " houses");
   }
}
