/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The towns' bridges one straight line (1m.44, the user's list of 2026-11-20: "bridges of all type shouldnt curve, they
 * should be a line"; their pick of 2026-11-20, "Short ramps with steps"): the ramps straight on from the water span,
 * where the street bends away first short and stepped. BridgeBendProbe's bent ones (their ramps 1.5 to 7 blocks off the
 * span's line, following the street): each bridge's points on its span's line, and no point more than a block over the
 * next (stairs, not a wall, where the ramp is short).
 */
class TownBridgeLineTest {
   @Test
   void townBridgesAreStraightAndStepped() {
      Object[][] runs = {{SyntheticTerrain.Kind.RIVER_BEND, Tier.TOWN, 1}, {SyntheticTerrain.Kind.RIVER_BEND, Tier.TOWN, 2}, {SyntheticTerrain.Kind.RIVER, Tier.CITY, 3}};
      int bridges = 0;
      int steps = 0;
      List<String> bad = new ArrayList<>();
      for (Object[] run : runs) {
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)run[0], (Integer)run[2], 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)run[1], (Integer)run[2]);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (StreetLayout.Bridge b : build.streets.bridges) {
            bridges++;
            List<double[]> l = b.line();
            double off = BridgeBendProbe.off(l, l.get(b.waterFrom()), l.get(b.waterTo()));
            String at = run[0] + " " + run[1] + " " + run[2] + " bridge at " + (int)l.get(0)[0] + "," + (int)l.get(0)[1];
            if (off > 0.1) {
               bad.add(at + ": " + Math.round(off * 10) / 10.0 + " off its span's line");
            }

            double[] h = b.heights();
            for (int i = 1; i < h.length; i++) {
               if (Math.abs(h[i] - h[i - 1]) > 1.0 + 1e-6) {
                  bad.add(at + ": a climb of " + Math.abs(h[i] - h[i - 1]) + " at point " + i);
                  break;
               }
            }

            int here = 0;
            for (int i = 0; i < h.length; i++) {
               here += ChunkLayout.rampStep(b, i) >= 0 ? 1 : 0;
            }

            steps += here;
            System.out.println(at + " to " + (int)l.get(l.size() - 1)[0] + "," + (int)l.get(l.size() - 1)[1] + ": " + here + " stair steps");
         }
      }

      System.out.println("town bridges: " + bridges + ", " + steps + " stair steps; bad " + bad);
      assertTrue(bridges > 0, "bridges were planned");
      assertTrue(bad.isEmpty(), "town bridges bent or with a wall in a ramp: " + bad);
   }
}
