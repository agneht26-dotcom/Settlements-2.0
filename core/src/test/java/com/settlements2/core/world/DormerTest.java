/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Pattern Book's T-11 (the user's pick, 2026-10-14, "for higher tier"): dormers on the long roofs of towns' and
 * cities' houses: a window standing on the wall plate (a beam), a wall over it, the dormer's ridge over that capped
 * with a slab, and the attic open behind the window. In a plains town and city.
 */
class DormerTest {
   @Test
   void dormersStandWhole() {
      int dormers = 0;
      int whole = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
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

         for (ChunkWork.Block k : at.values()) {
            ChunkWork.Block below = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
            if (k.material() != Material.WINDOW || below == null || below.material() != Material.BEAM) {
               continue;
            }

            dormers++;
            ChunkWork.Block over = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
            ChunkWork.Block ridge = at.get(GateStepTest.key(k.x(), k.y() + 2, k.z()));
            ChunkWork.Block cap = at.get(GateStepTest.key(k.x(), k.y() + 3, k.z()));
            // (The poor houses outside the walls in oak or birch since 2026-10-17: 0s.11.)
            boolean ok = over != null && (over.material() == Material.HOUSE_UPPER || over.material() == Material.HOUSE_UPPER_RICH
               || over.material() == Material.HOUSE_UPPER_POOR || over.material() == Material.HOUSE_UPPER_BIRCH || over.material() == Material.PLASTER)
               && ridge != null && Houses.roofing(ridge.material()) && ridge.shape() == Material.Shape.FULL
               && cap != null && Houses.roofing(cap.material()) && cap.shape() == Material.Shape.SLAB;
            whole += ok ? 1 : 0;
            if (!ok && where.length() < 600) {
               where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z());
            }
         }
      }

      System.out.println("DormerTest: " + dormers + " dormers, " + whole + " whole");
      assertTrue(dormers >= 50, dormers + " dormers");
      assertTrue(whole == dormers, whole + " of " + dormers + " dormers whole:" + where);
   }
}
