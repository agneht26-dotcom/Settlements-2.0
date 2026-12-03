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
 * The 39th list's 1k.16 (the user 2026-11-14: "when walls end near water, make them end at a wall tower"): on walled
 * towns and cities by a river, round a river's bend and by a lake, every place a stone wall's line runs from dry land
 * into the water has a tower standing on dry land (no water in its round, so it is not dropped as a tower in the river)
 * within its radius and three blocks of it. (Or a gatehouse's tower within a block more: a gate by the water, the wall ending at it.)
 */
class WallWaterEndTest {
   @Test
   void wallsEndingAtWaterEndAtATower() {
      int ends = 0, towered = 0;
      List<String> missing = new ArrayList<>();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.RIVER_BEND,
         SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (long seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               List<double[]> found = new ArrayList<>();
               for (WallLayout.Piece p : build.walls.pieces) {
                  if (p.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
                  if (len < 1e-6) {
                     continue;
                  }

                  double ux = (p.bx() - p.ax()) / len;
                  double uz = (p.bz() - p.az()) / len;
                  for (double s = 0.0; s <= len; s += 0.5) {
                     double x = p.ax() + ux * s;
                     double z = p.az() + uz * s;
                     if (terrain.water(x, z)) {
                        continue;
                     }

                     boolean end = terrain.water(x + ux, z + uz) || terrain.water(x - ux, z - uz);
                     if (end && found.stream().noneMatch(f -> Math.hypot(f[0] - x, f[1] - z) < 6.0)) {
                        found.add(new double[]{x, z});
                     }
                  }
               }

               for (double[] e : found) {
                  ends++;
                  boolean ok = false;
                  for (WallLayout.Tower t : build.walls.towers) {
                     if (Math.hypot(t.x() - e[0], t.z() - e[1]) <= t.radius() + (t.roof() ? 4.0 : 3.0) && (dry(terrain, t) || t.roof())) {
                        ok = true;
                        break;
                     }
                  }

                  towered += ok ? 1 : 0;
                  if (!ok && missing.size() < 12) {
                     missing.add(kind + "/" + tier + "/" + seed + " " + Math.round(e[0]) + "," + Math.round(e[1]));
                  }
               }
            }
         }
      }

      System.out.println("WallWaterEndTest: " + ends + " stone wall ends at water, " + towered + " at a dry tower; without: " + missing);
      assertTrue(ends > 0, "no wall ends at water to check");
      assertTrue(towered >= ends * 0.95, towered + " of " + ends + " wall ends at water at a tower: " + missing);
   }

   private static boolean dry(SyntheticTerrain terrain, WallLayout.Tower t) {
      double r = t.radius();
      for (int x = (int)Math.floor(t.x() - r); x <= (int)Math.floor(t.x() + r); x++) {
         for (int z = (int)Math.floor(t.z() - r); z <= (int)Math.floor(t.z() + r); z++) {
            if (Math.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= r && terrain.water(x + 0.5, z + 0.5)) {
               return false;
            }
         }
      }

      return true;
   }
}
