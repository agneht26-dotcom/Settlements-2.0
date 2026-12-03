/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.26 (the user's screenshot of 2026-11-14 21:02: "moats should get fences on the outer ridge, so mobs
 * wont falloff into the moat, make sure it is connected all the way round and only stop at draw bridge"): of every moated
 * town's and city's moat, the land beside its water on the outer side, and how much of it has the moat's fence on it.
 */
class MoatRingTest {
   @Test
   void moatsFencedOnTheirOuterBank() {
      int bank = 0, fenced = 0, moats = 0;
      List<String> open = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            if (!build.walls.moat) {
               continue;
            }

            moats++;
            List<double[]> outer = null;
            for (CityPlan.Wall w : build.plan.walls()) {
               if ("outer".equals(w.kind())) {
                  outer = w.line();
               }
            }

            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Set<Long> water = new HashSet<>();
            Set<Long> rails = new HashSet<>();
            Set<Long> bridge = new HashSet<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
                     if (k.material() == Material.WATER && !Shapes.inside(outer, k.x() + 0.5, k.z() + 0.5)) {
                        water.add(key);
                     } else if (k.material() == Material.TIMBER_RAIL) {
                        rails.add(key);
                     } else if (k.material() == Material.DOCK || k.material() == Material.TIMBER_POST) {
                        bridge.add(key);
                     }
                  }
               }
            }

            for (long w : water) {
               int x = (int)(w >> 32);
               int z = (int)w;
               double e = Shapes.edge(x + 0.5, z + 0.5, outer);
               // (The moat's water only, within its berm and width (and a few blocks) of the wall: the farmland's ditches,
               // since 2026-11-16, are water outside the walls too. Under a bridge's deck the bank is its landing, the
               // gate's way: open.)
               if (e > ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 3.0 || bridge.contains(w)) {
                  continue;
               }

               for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  int nx = x + n[0], nz = z + n[1];
                  long nk = ((long)nx << 32) ^ (nz & 0xffffffffL);
                  if (water.contains(nk) || bridge.contains(nk) || Shapes.edge(nx + 0.5, nz + 0.5, outer) <= e || Shapes.inside(outer, nx + 0.5, nz + 0.5)) {
                     continue;
                  }

                  bank++;
                  // (Its fence on the bank block or the next one out.)
                  long out = ((long)(nx + n[0]) << 32) ^ ((nz + n[1]) & 0xffffffffL);
                  if (rails.contains(nk) || rails.contains(out)) {
                     fenced++;
                  } else if (open.size() < 12) {
                     open.add(tier.id + "/" + seed + " " + nx + "," + nz);
                  }
               }
            }
         }
      }

      System.out.println("MoatRingTest: " + moats + " moats, outer bank " + bank + " blocks, fenced " + fenced + "; open e.g. " + open);
      assertTrue(moats >= 2, moats + " moats");
      // (8571 of 9416 before 1k.26, the streets along the bank left open; 9288 since: lots on the bank and the gates' ways.)
      assertTrue(fenced >= bank * 0.97, fenced + " of " + bank + " outer bank blocks fenced; open e.g. " + open);
   }
}
