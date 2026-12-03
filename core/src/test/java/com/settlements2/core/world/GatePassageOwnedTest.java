/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.22 (the user 2026-11-14, -206239 76 548103: a wall gate's middle part missing; in the save a
 * market town's gate kept its two towers, and through the opening lay a road's worn path at the street's level with
 * nothing over it): the roads clear everything over their own columns, so they keep off every block of a wall's gate,
 * its whole opening through the wall's depth (BuildPlan.roadKeepsOff, RoadBuilder.owned). With and without the gates
 * counted, over towns of four tiers.
 */
class GatePassageOwnedTest {
   @Test
   void roadsKeepOffWallGates() {
      int[] gates = new int[1];
      List<String> before = this.open(false, gates);
      List<String> after = this.open(true, gates);
      System.out.println("GatePassageOwnedTest: " + gates[0] / 2 + " wall gates; with blocks a road may clear: " + before.size() + " by the ground alone "
         + before + ", " + after.size() + " with the gates kept");
      assertEquals(List.of(), after);
   }

   private List<String> open(boolean kept, int[] gates) {
      BuildPlan.GATE_KEPT.set(kept);
      List<String> open = new ArrayList<>();
      try {
         for (String tier : new String[]{"market_town", "town", "city", "capital"}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
               for (int seed = 1; seed <= 2; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  for (WallLayout.Gate g : build.walls.gates) {
                     gates[0]++;
                     int bad = 0;
                     for (double a = -g.half(); a <= g.half(); a += 1.0) {
                        for (double d = -ChunkLayout.GATE_DEPTH; d <= ChunkLayout.GATE_DEPTH; d += 1.0) {
                           int x = (int)Math.floor(g.x() + g.dx() * a - g.dz() * d);
                           int z = (int)Math.floor(g.z() + g.dz() * a + g.dx() * d);
                           bad += build.roadKeepsOff(x, z) ? 0 : 1;
                        }
                     }

                     if (bad > 0) {
                        open.add(tier + "-" + kind + "-" + seed + " " + g.kind() + " gate " + Math.round(g.x()) + "," + Math.round(g.z()) + ": " + bad);
                     }
                  }
               }
            }
         }
      } finally {
         BuildPlan.GATE_KEPT.remove();
      }

      return open;
   }
}
