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
 * Common ground (the user's picks of 2026-10-18, OC-1 to OC-4): villages' greens get a well, a maypole, a pond, the
 * stocks, an old tree with a bench, a market cross and a pinfold where they fit, sheep on them; some village house lots
 * stay open commons with a tree and sheep or a cow; a town's biggest square gets a market cross.
 */
class CommonsTest {
   private static Map<String, Integer> count(Tier tier, int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<String, Integer> n = new HashMap<>();
      for (Commons.Piece p : build.commons()) {
         n.merge("piece " + p.kind(), 1, Integer::sum);
      }

      for (CityPlan.Plot p : build.plan.plots()) {
         n.merge(p.use(), 1, Integer::sum);
      }

      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Block k : work.blocks) {
               n.merge(k.material().name(), 1, Integer::sum);
            }

            for (ChunkWork.Thing t : work.things) {
               if (t.kind() == ChunkWork.Thing.ANIMAL) {
                  n.merge(t.item() == ChunkWork.Thing.COW ? "cows" : "sheep", 1, Integer::sum);
               }
            }
         }
      }

      return n;
   }

   @Test
   void greensCommonsAndCrosses() {
      Map<String, Integer> villages = new HashMap<>();
      for (int seed = 1; seed <= 8; seed++) {
         count(Tier.VILLAGE, seed).forEach((k, v) -> villages.merge(k, v, Integer::sum));
      }

      Map<String, Integer> town = count(Tier.TOWN, 3);
      System.out.println("CommonsTest: villages wells " + villages.get("piece 0") + ", maypoles " + villages.get("piece 1") + ", ponds " + villages.get("piece 2")
         + ", stocks " + villages.get("piece 3") + ", old trees " + villages.get("piece 4") + ", crosses " + villages.get("piece 5") + ", pinfolds "
         + villages.get("piece 6") + ", commons " + villages.get("vacant") + " (trees " + villages.get("piece 9") + "), sheep " + villages.get("sheep")
         + ", cows " + villages.get("cows") + ", banners " + villages.get("WALL_BANNER") + ", chains " + villages.get("CHAIN") + "; town crosses "
         + town.get("piece 5"));
      // (A green's well only where no other well stands within Commons.WELL_APART since LIST-38 1j.18, the user: "wells too
      // close to eachother"; WellSpacingTest checks the spacing: 2 on these 8 greens, was 4+.)
      assertTrue(villages.getOrDefault("piece 0", 0) >= 1, "village wells");
      assertTrue(villages.getOrDefault("piece 1", 0) >= 1 && villages.getOrDefault("WALL_BANNER", 0) >= 4, "maypoles with their banners");
      assertTrue(villages.getOrDefault("piece 3", 0) + villages.getOrDefault("piece 4", 0) >= 2, "stocks, old trees");
      // (The green's old tree in the middle and a pond since 2026-11-16, the Gemini pictures; no fountain on a village's green.)
      assertTrue(villages.getOrDefault("piece 2", 0) >= 1, "ponds on the greens: " + villages);
      assertTrue(villages.getOrDefault("vacant", 0) >= 3 && villages.getOrDefault("piece 9", 0) >= 1, "open commons with trees");
      assertTrue(villages.getOrDefault("sheep", 0) + villages.getOrDefault("cows", 0) >= 4, "beasts grazing");
      assertTrue(town.getOrDefault("piece 5", 0) >= 1, "a town's market column");
   }
}
