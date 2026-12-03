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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Core work's third round, from the user's named screenshots of 2026-10-17 (HANDOFF §3 item 0u.6): no thatch inside
 * the walls; the great buildings' chimneys smoke on a hay bale (CS-3); nothing of ours on a landmark's way in. A city on
 * plains.
 */
class CoreRoundThreeTest {
   @Test
   void thatchSmokeAndWaysIn() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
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

      List<double[]> outer = null;
      for (CityPlan.Wall w : build.plan.walls()) {
         outer = "outer".equals(w.kind()) ? w.line() : outer;
      }

      int thatch = 0;
      int inside = 0;
      int plumes = 0;
      for (ChunkWork.Block k : at.values()) {
         if (k.material() == Material.ROOF_THATCH) {
            thatch++;
            inside += outer != null && Shapes.inside(outer, k.x() + 0.5, k.z() + 0.5) ? 1 : 0;
         }

         ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
         plumes += k.material() == Material.CAMPFIRE && under != null && under.material() == Material.HAY ? 1 : 0;
      }

      // The landmarks' ways in: no hedge, garden tree, plant, fence or bench of ours on them.
      int ways = 0;
      int blocked = 0;
      for (LandmarkLayout.Built built : build.landmarks.values()) {
         if (built.way().isEmpty()) {
            continue;
         }

         ways++;
         java.util.Set<Long> own = new java.util.HashSet<>();
         for (ChunkWork.Block k : built.blocks()) {
            own.add(GateStepTest.key(k.x(), k.y(), k.z()));
         }

         for (ChunkWork.Block k : at.values()) {
            long col = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
            boolean obstacle = k.material() == Material.BUSH || k.material() == Material.GARDEN_LEAVES || k.material() == Material.GARDEN_LOG
               || k.material() == Material.FIELD_FENCE || k.material() == Material.STAIR_WOOD;
            if (obstacle && built.way().contains(col) && k.y() > built.base() && k.y() <= built.base() + 3 && !own.contains(GateStepTest.key(k.x(), k.y(), k.z()))) {
               blocked++;
            }
         }
      }

      System.out.println("CoreRoundThreeTest: thatch " + thatch + " (" + inside + " inside the outer wall), " + plumes + " plumes on hay, " + ways
         + " landmarks' ways in, " + blocked + " blocks on them");
      assertTrue(outer != null && inside == 0, inside + " thatch blocks inside the outer wall");
      // (Since 0y.4 the great buildings are our templates (Landmarks.TEMPLATE_FIRST), their plumes inside them: LandmarkExport
      // lays LandmarkLayout.smoke before they are saved. The chimneys of any built here still smoke.)
      long templates = build.prebuilt.values().stream().filter(o -> o.isPresent()
         && com.settlements2.core.city.fabric.Landmarks.TEMPLATE_FIRST.contains(o.get().entry().kind())).count();
      assertTrue(plumes > 0 || templates > 0, "no great building's chimney smokes");
      assertTrue(ways > 0 && blocked == 0, blocked + " obstacles on " + ways + " landmarks' ways in");
   }
}
