/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The user's 32nd list, 1d.10 (pick "Move the castle" to the capital's driest part): a capital whose castle land is a
 * lake shore's, creeks across it a few blocks apart (capital 0 of the user's world, 37% water, its wall with no castle
 * in it), has its castle on dry ground round the town, its building standing. (Here Q-E's next dry start already holds
 * it, 249 blocks off, with 1d.10's move off too; 1d.10 is for land with no other compact start, the user's capital 0
 * had one. The citadel note goes to a trace on the planner's own thread, so it is not read here.)
 */
class CastleDryMoveTest {
   @Test
   void wetCastleLandMovesTheCastle() {
      // (Set for every castle test after it on this JVM otherwise: CastleShellTest got no oblongs.)
      CastleWalls.prebuiltHere(true);
      try {
         SyntheticTerrain plains = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
         double[] dry = castleMiddle(SettlementPlanner.builtIn().plan(plains, 0, 0, Tier.CAPITAL, 1).blocks());
         assertNotNull(dry, "the capital has a castle wall on dry land");

         // (Creeks two blocks wide every eleven, over the castle's land and round it.)
         double reach = 130.0;
         TerrainSource wet = new TerrainSource() {
            boolean creek(double x, double z) {
               return Math.hypot(x - dry[0], z - dry[1]) < reach && Math.floorMod((int)Math.floor(x + z * 0.3), 11) < 2;
            }

            @Override
            public double height(double x, double z) {
               return plains.height(x, z) - (this.creek(x, z) ? 2.0 : 0.0);
            }

            @Override
            public int seaLevel() {
               return plains.seaLevel();
            }

            @Override
            public double waterSurface(double x, double z) {
               return this.creek(x, z) ? plains.height(x, z) - 0.5 : plains.waterSurface(x, z);
            }
         };

         CastleWalls.traceStart();
         var settled = SettlementPlanner.builtIn().plan(wet, 0, 0, Tier.CAPITAL, 1);
         String trace = CastleWalls.traceEnd();
         CityPlan plan = settled.blocks();
         String note = trace.lines().filter(l -> l.contains("citadel:")).findFirst().orElse("(no citadel note; trace " + trace.length() + " chars, first: " + trace.lines().findFirst().orElse("") + ")");
         System.out.println("CastleDryMoveTest: " + note);
         double[] moved = castleMiddle(plan);
         assertNotNull(moved, "the wet capital has a castle wall: " + note);
         System.out.println(String.format("CastleDryMoveTest: castle middle %.0f %.0f, on dry land %.0f %.0f (%.0f apart)", moved[0], moved[1], dry[0], dry[1],
            Math.hypot(moved[0] - dry[0], moved[1] - dry[1])));
         List<String> without = BuildPlan.of(plan, settled.land()).castlesWithoutBuilding();
         assertTrue(without.isEmpty(), "the wet capital's castle has its building: " + without + "; " + note);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   /** The middle of a plan's castle wall's ring, or null. */
   static double[] castleMiddle(CityPlan plan) {
      for (CityPlan.Wall w : plan.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            double x = 0.0;
            double z = 0.0;
            for (double[] p : w.line()) {
               x += p[0];
               z += p[1];
            }

            return new double[]{x / w.line().size(), z / w.line().size()};
         }
      }

      return null;
   }
}
