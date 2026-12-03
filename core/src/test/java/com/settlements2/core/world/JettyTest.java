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
 * The Pattern Book's T-4 (the user's pick, 2026-10-14): jettied upper storeys, "the street face of the upper storeys a
 * block out over the street side, carried on upside-down stairs (corbels) at each post": the ground storey set back a
 * row under them. In a plains town and city: every corbel under a jetty's face (a block over it), open under it, the
 * ground storey's wall behind it, and the space under the jetty clear for the door.
 */
class JettyTest {
   @Test
   void upperStoreysOverhangOnCorbels() {
      int corbels = 0;
      int carried = 0;
      int doors = 0;
      int doorsClear = 0;
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int[] b = build.bounds();
         int cx0 = Math.floorDiv(b[0], 16);
         int cz0 = Math.floorDiv(b[1], 16);
         // (The middle of the settlement: enough houses.)
         for (int cx = cx0 + (Math.floorDiv(b[2], 16) - cx0) / 3; cx <= cx0 + 2 * (Math.floorDiv(b[2], 16) - cx0) / 3; cx++) {
            for (int cz = cz0 + (Math.floorDiv(b[3], 16) - cz0) / 3; cz <= cz0 + 2 * (Math.floorDiv(b[3], 16) - cz0) / 3; cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         for (ChunkWork.Block k : at.values()) {
            if (k.material() == Material.CORBEL && k.shape() == Material.Shape.STAIRS_TOP) {
               // A jetty's corbel: its facing toward the ground storey's wall; the jetty's post or beam over it.
               int n = k.facing() & 3;
               ChunkWork.Block over = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
               ChunkWork.Block under = at.get(GateStepTest.key(k.x(), k.y() - 1, k.z()));
               ChunkWork.Block wall = at.get(GateStepTest.key(k.x() + ways[n][0], k.y(), k.z() + ways[n][1]));
               ChunkWork.Block behindOver = at.get(GateStepTest.key(k.x() + ways[n][0], k.y() + 1, k.z() + ways[n][1]));
               corbels++;
               carried += over != null && under == null && wall != null && behindOver != null ? 1 : 0;
            }

            // A door under a jetty (the jetty's face over the block before it, a storey up: its beam or a post), the way
            // before it open two high.
            if (k.material() == Material.DOOR_LOWER) {
               int n = k.facing() & 3;
               ChunkWork.Block jettyBeam = at.get(GateStepTest.key(k.x() + ways[n][0], k.y() + 3, k.z() + ways[n][1]));
               ChunkWork.Block underBeam = at.get(GateStepTest.key(k.x() + ways[n][0], k.y() + 2, k.z() + ways[n][1]));
               if (jettyBeam != null && (jettyBeam.material() == Material.BEAM || jettyBeam.material() == Material.HOUSE_POST
                  || jettyBeam.material() == Material.HOUSE_POST_RICH) && (underBeam == null || underBeam.material() == Material.CORBEL)) {
                  doors++;
                  ChunkWork.Block a = at.get(GateStepTest.key(k.x() + ways[n][0], k.y(), k.z() + ways[n][1]));
                  ChunkWork.Block c = at.get(GateStepTest.key(k.x() + ways[n][0], k.y() + 1, k.z() + ways[n][1]));
                  doorsClear += a == null && c == null ? 1 : 0;
               }
            }
         }
      }

      System.out.println("JettyTest: " + corbels + " corbels (" + carried + " under a jetty, open below, the ground storey behind), "
         + doors + " doors under a jetty (" + doorsClear + " with the way before them clear)");
      assertTrue(corbels >= 100, corbels + " corbels");
      // (Balconies' corbels (T-15) stand on their own against the wall: over them the deck, the wall behind them too.)
      assertTrue(carried >= corbels * 0.9, carried + " of " + corbels + " corbels carrying a jetty");
      assertTrue(doors >= 20, doors + " doors under a jetty");
      assertTrue(doorsClear == doors, doorsClear + " of " + doors + " doors under a jetty with the way before them clear");
   }
}
