/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.1, the user's pick "palisade + fort" ("remove the second stone wall of pillager bastide settlement,
 * and move the palliside wal into the place of the middle stone wall ... so only 1 stone wall and 1 palliside remains"):
 * a pillager citadel has one palisade (on the town wall's line, with its gates) and one stone wall, its fort's square;
 * built, no stone wall pieces but the fort's. Citadels on plains and hills, seeds 1 to 3; `core/build/citadel-walls.txt`.
 */
class CitadelWallsTest {
   @Test
   void onePalisadeOneStoneFort() throws Exception {
      int citadels = 0;
      int right = 0;
      StringBuilder report = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITADEL, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            citadels++;
            int palisades = 0;
            int stone = 0;
            int gates = 0;
            for (CityPlan.Wall w : build.plan.walls()) {
               palisades += "palisade".equals(w.kind()) ? 1 : 0;
               gates += "palisade".equals(w.kind()) ? w.gates().size() : 0;
               stone += !"palisade".equals(w.kind()) ? 1 : 0;
            }

            int stonePieces = 0;
            int palisadePieces = 0;
            for (WallLayout.Piece p : build.walls.pieces) {
               stonePieces += p.kind() == WallLayout.Kind.PALISADE ? 0 : 1;
               palisadePieces += p.kind() == WallLayout.Kind.PALISADE ? 1 : 0;
            }

            boolean ok = palisades == 1 && stone == 1 && gates > 0 && palisadePieces > 0 && stonePieces > 0;
            right += ok ? 1 : 0;
            report.append(String.format("  %s %d: %d palisade (%d gates, %d pieces), %d stone (%d pieces)%s%n", kind, seed, palisades, gates, palisadePieces, stone,
               stonePieces, ok ? "" : "  WRONG"));
         }
      }

      report.insert(0, String.format("%d of %d citadels with one palisade and one stone fort%n", right, citadels));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "citadel-walls.txt"), report);
      System.out.print(report);
      assertTrue(right == citadels, report.toString());
   }
}
