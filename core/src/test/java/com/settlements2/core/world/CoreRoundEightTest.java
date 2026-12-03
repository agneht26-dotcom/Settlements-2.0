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
 * The Core work's eighth round (M4 bugs): no house on a castle's ramp or the way up to it (the user's screenshots
 * "structures right in front of gate ramp" and "struct ures right in front of ramp", HANDOFF §3 item 0u.2).
 */
class CoreRoundEightTest {
   @Test
   void noHouseOnACastleRamp() {
      int ramps = 0;
      int left = 0;
      int built = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP}) {
         for (int seed : new int[]{3, 4, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int[] b = build.bounds();
            for (int x = b[0]; x <= b[2]; x += 2) {
               for (int z = b[1]; z <= b[3]; z += 2) {
                  ramps += build.ground.ramp(x + 0.5, z + 0.5) ? 1 : 0;
               }
            }

            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!build.onRamp(p)) {
                  continue;
               }

               left++;
               double[] box = Shapes.box(plot.footprint());
               for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        boolean house = k.material() == Material.HOUSE_WALL || k.material() == Material.HOUSE_WALL_RICH || k.material() == Material.HOUSE_WALL_POOR
                           || k.material() == Material.HOUSE_POST || k.material() == Material.HOUSE_POST_RICH;
                        built += house && Shapes.inside(plot.footprint(), k.x() + 0.5, k.z() + 0.5) ? 1 : 0;
                     }
                  }
               }
            }
         }
      }

      System.out.println("CoreRoundEightTest: " + ramps + " ramp samples, " + left + " house lots left by the ramps, " + built + " house blocks on them");
      assertTrue(built == 0, built + " house blocks on lots by a castle's ramp");
   }

   /** The pillagers' sites on dry ground: no river through a camp (the user's screenshot "pillager settlement spawning in water"). */
   @Test
   void pillagerSitesOnDryGround() {
      int camps = 0;
      int wet = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         SyntheticTerrain land = new SyntheticTerrain(kind, 3, 3200.0);
         Atlas.Options o = new Atlas.Options();
         o.half = 3000.0;
         for (Atlas.Site s : Atlas.plan(land, 42L, o).sites) {
            if (!s.tier().pillager || s.tier() == Tier.COVE) {
               continue;
            }

            camps++;
            boolean river = false;
            for (int dx = -20; dx <= 20 && !river; dx += 2) {
               for (int dz = -20; dz <= 20 && !river; dz += 2) {
                  river = dx * dx + dz * dz <= 400 && land.water(s.x() + dx + 0.5, s.z() + dz + 0.5);
               }
            }

            wet += river ? 1 : 0;
         }
      }

      System.out.println("CoreRoundEightTest: " + camps + " pillagers' sites by rivers and lakes, " + wet + " with water within 20 blocks");
      assertTrue(camps > 0 && wet <= camps / 10, wet + " of " + camps + " pillagers' sites with water in them");
   }
}
