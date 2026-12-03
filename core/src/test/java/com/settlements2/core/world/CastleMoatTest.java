/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14 (asked about the screenshot at 16990 194 7110): the moat "ends at the tower where an inner wall meets
 * the outer one": where the town's wall is left to the castle's, the castle's wall facing the country has the moat too.
 * Cities and capitals on plains with a moat and a castle on the town's edge: moat water before the middle of most of the
 * castle's pieces that join the moat, and none inside the castle.
 */
class CastleMoatTest {
   @Test
   void theMoatGoesOnRoundTheCastle() {
      int towns = 0;
      int pieces = 0;
      int wet = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 8; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            if (!build.walls.moat) {
               continue;
            }

            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            boolean counted = false;
            for (WallLayout.Piece p : build.walls.moatPieces) {
               if (build.walls.isOuter(p) || Math.hypot(p.bx() - p.ax(), p.bz() - p.az()) < 6.0) {
                  continue;
               }

               if (!counted) {
                  towns++;
                  counted = true;
               }

               pieces++;
               // The middle of the moat's water before the piece's middle.
               double o = p.half() + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH / 2.0;
               int x = (int)Math.floor((p.ax() + p.bx()) / 2.0 + p.ox() * o);
               int z = (int)Math.floor((p.az() + p.bz()) / 2.0 + p.oz() * o);
               Set<Integer> water = new HashSet<>();
               for (ChunkWork.Block k : build.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16), real).blocks) {
                  if (k.material() == Material.WATER && Math.abs(k.x() - x) <= 1 && Math.abs(k.z() - z) <= 1) {
                     water.add(k.y());
                  }
               }

               wet += water.isEmpty() ? 0 : 1;
               // Never inside the castle.
               for (ChunkWork.Block k : build.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16), real).blocks) {
                  if (k.material() == Material.WATER && BuildPlan.insideCastle(build.plan, k.x() + 0.5, k.z() + 0.5) && !real.water(k.x(), k.z())) {
                     assertTrue(false, "moat water inside a castle at " + k.x() + " " + k.y() + " " + k.z());
                  }
               }
            }
         }
      }

      System.out.println("CastleMoatTest: " + towns + " towns with the castle on the moat, " + pieces + " of its pieces, " + wet + " with water before them");
      assertTrue(towns >= 1, towns + " towns with the castle's wall on the moat");
      assertTrue(wet >= pieces * 0.6, wet + " of " + pieces + " castle pieces with the moat before them");
   }
}
