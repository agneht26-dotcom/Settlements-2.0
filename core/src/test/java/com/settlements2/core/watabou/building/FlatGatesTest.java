/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.geom.Point;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.70 (the user's screenshot of 2026-11-20, "raods not connecting to the castle gate properly, onlt generate gates if the
 * terrain is flat around the area": a city's west gate opened onto a mountainside, its ramp climbing and stopping, the road
 * beside it; their pick "No gate on steep land"): towns and market towns on hilly land, every wall's gates on land that
 * climbs no more than CurtainWall.GATE_STEEP within GATE_REACH in and out (a gate moves a little as the wall is smoothed:
 * SLACK more), but a wall's only gate where every entrance is steep.
 */
class FlatGatesTest {
   private static final double SLACK = 2.0;

   @Test
   void noGateOnSteepLand() {
      int gates = 0;
      int steep = 0;
      for (Tier tier : List.of(Tier.TOWN, Tier.MARKET_TOWN)) {
         for (SyntheticTerrain.Kind kind : List.of(SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.MOUNTAIN_VALLEY,
            SyntheticTerrain.Kind.RIDGE_SPUR)) {
            SyntheticTerrain land = new SyntheticTerrain(kind, 1, tier.reach * 1.5);
            Model model = SettlementPlanner.builtIn().plan(land, 0, 0, tier, 1).city().model();
            for (CurtainWall wall : model.walls()) {
               int here = 0;
               int high = 0;
               for (Point g : wall.gates) {
                  double c = wall.climb(model, g);
                  here++;
                  // (GATE_REACH itself marks water or a sharp turn of the wall, not the land's slope: CurtainWall.steep.)
                  if (c > CurtainWall.GATE_STEEP + SLACK && c < CurtainWall.GATE_REACH) {
                     high++;
                     System.out.println("FlatGatesTest: " + tier.id + " " + kind + " gate climbs " + String.format("%.1f", c) + " of " + wall.gates.size());
                  }
               }

               gates += here;
               steep += high;
               assertTrue(high == 0 || here == 1, tier.id + " " + kind + ": " + high + " steep gates of " + here);
            }
         }
      }

      System.out.println("FlatGatesTest: " + gates + " gates, " + steep + " steep (a wall's only gate)");
      assertTrue(gates > 8, "only " + gates + " gates");
      assertEquals(0, steep, steep + " steep gates");
   }
}
