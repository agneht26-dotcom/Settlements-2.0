/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Core work's tenth round, the user's balcony picks of 2026-10-17 (docs/WALLS.md §6): bartizans at the walls' corners
 * and on long stretches (WB-4), town balconies on towers (WB-5). Cities on plains and hills. (The timber hoardings, WB-3,
 * are gone from the town walls since 0z.25; the castle walls' galleries and parapets: CastleFacesTest.)
 */
class CoreRoundTenTest {
   @Test
   void bartizansAndBalconies() {
      int bartizans = 0;
      int balconies = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         SyntheticTerrain terrain = new SyntheticTerrain(kind, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         for (ChunkWork.Block k : at.values()) {
            // A bartizan's peak: a lone finial on its dark roof (a tower's spire is two finials or more).
            ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
            ChunkWork.Block over = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
            ChunkWork.Block under2 = at.get(GateStepTest.key(k.x(), k.y() - 2, k.z()));
            // A town balcony's rail: flowers on its fence (WB-5), out from a wall tower (the houses' street balconies, T-15,
            // have them too).
            boolean byTower = build.walls.towers.stream().anyMatch(t -> Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z()) <= t.radius() + 4.0);
            balconies += byTower && k.material() == Material.FLOWER_POT && under != null && under.material() == Material.TIMBER_RAIL ? 1 : 0;
            bartizans += k.material() == Material.ROOF_FINIAL && over == null && under != null && under.material() == Material.ROOF_DARK && under2 != null
               && under2.material() == Material.ROOF_DARK ? 1 : 0;
         }
      }

      System.out.println("CoreRoundTenTest: " + bartizans + " bartizans, " + balconies + " town balconies");
      assertTrue(bartizans > 0, "no bartizans");
      // (None since the user's LIST-31 1c.6, "no balconies on settlement walls": WB-5 withdrawn.)
      assertEquals(0, balconies, "town balconies");
   }
}
