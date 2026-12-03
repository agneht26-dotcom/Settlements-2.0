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
 * River docks are quays along the bank (the user's 34th list, 1f.1, their pick "Quay along the bank": "short jetties
 * out only on the sea and lakes, never across a river"): round river towns every dock on a river reaches no more than
 * WallLayout.QUAY_DEEP out over the water (a third of the river at most), and decks stand along the bank beside it.
 */
class RiverQuayTest {
   @Test
   void riverDocksAreQuays() {
      List<String> wrong = new ArrayList<>();
      int river = 0;
      int decks = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 3; seed <= 12; seed += 3) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (WallLayout.Dock d : build.walls.docks) {
               if (d.river() <= 0) {
                  continue;
               }

               river++;
               // (The quay's depth, a third of the river at most, and since the 35th list's 1g.24 a landing stage past it of
               // up to RIVER_LANDING where the river is wide enough: the jetty no further than a quarter across.)
               int deep = Math.max(2, Math.min(WallLayout.QUAY_DEEP, d.river() / 3));
               int allowed = deep + Math.max(0, Math.min(WallLayout.RIVER_LANDING, d.river() / 4 - deep));
               if (d.length() > WallLayout.GATE_WALK && d.length() - d.start() > allowed) {
                  wrong.add(tier + " " + seed + ": a river dock " + (d.length() - d.start()) + " out over a river " + d.river() + " wide");
               }

               // Decks along the bank beside it: off the jetty's own line.
               int cx = Math.floorDiv((int)Math.floor(d.x() + d.ox() * d.start()), 16);
               int cz = Math.floorDiv((int)Math.floor(d.z() + d.oz() * d.start()), 16);
               int beside = 0;
               for (int a = cx - 1; a <= cx + 1; a++) {
                  for (int b = cz - 1; b <= cz + 1; b++) {
                     for (ChunkWork.Block k : build.chunk(a, b, real).blocks) {
                        double rx = k.x() + 0.5 - d.x();
                        double rz = k.z() + 0.5 - d.z();
                        double across = -rx * d.oz() + rz * d.ox();
                        beside += k.material() == Material.DOCK && k.y() == d.deck() && Math.abs(across) > d.half() + 1.0 && Math.abs(across) <= 12.0 ? 1 : 0;
                     }
                  }
               }

               decks += beside;
               if (beside < 4) {
                  wrong.add(tier + " " + seed + ": a river dock with " + beside + " deck blocks along the bank");
               }
            }
         }
      }

      System.out.println("RiverQuayTest: " + river + " river docks, " + decks + " quay deck blocks along the banks");
      wrong.forEach(w -> System.out.println("RiverQuayTest " + w));
      assertTrue(river >= 2, river + " river docks");
      assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + wrong);
   }
}
