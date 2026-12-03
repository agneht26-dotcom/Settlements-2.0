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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The user's tenth list, item 2 ("trees, farm crops, arnimal pens should be sectioned off diffrently"): the planner's
 * pastures fenced with a gate and a trough, its orchards in rows of trees inside a hedge, its vineyards in trellis
 * rows. Plains and hill towns and cities.
 */
class CountrysideTest {
   @Test
   void pasturesOrchardsAndVineyardsAreBuilt() {
      int pastures = 0;
      int penned = 0;
      int orchards = 0;
      int planted = 0;
      int vineyards = 0;
      int trellised = 0;
      int woodlots = 0;
      int wooded = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, List<ChunkWork.Block>> chunks = new HashMap<>();
            for (CityPlan.Plot plot : build.plan.plots()) {
               String use = plot.use();
               if (!"pasture".equals(use) && !"orchard".equals(use) && !"vineyard".equals(use) && !"woodlot".equals(use)) {
                  continue;
               }

               double[] box = Shapes.box(plot.outline());
               if ((box[2] - box[0]) * (box[3] - box[1]) < 100.0) {
                  continue; // (too small to tell)
               }

               int fences = 0;
               int gates = 0;
               int troughs = 0;
               int trunks = 0;
               int vines = 0;
               for (int cx = Math.floorDiv((int)box[0], 16); cx <= Math.floorDiv((int)box[2], 16); cx++) {
                  for (int cz = Math.floorDiv((int)box[1], 16); cz <= Math.floorDiv((int)box[3], 16); cz++) {
                     final int fx = cx;
                     final int fz = cz;
                     List<ChunkWork.Block> blocks = chunks.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), q -> build.chunk(fx, fz, real).blocks);
                     for (ChunkWork.Block k : blocks) {
                        if (!Shapes.inside(plot.outline(), k.x() + 0.5, k.z() + 0.5)) {
                           continue;
                        }

                        // (A pen's cobblestone wall since the 29th list's 1a.22, "use stone fence walls instead of oak fence".)
                        fences += k.material() == Material.FIELD_FENCE || k.material() == Material.FIELD_WALL ? 1 : 0;
                        gates += k.material() == Material.BALCONY_GATE ? 1 : 0;
                        troughs += k.material() == Material.TROUGH ? 1 : 0;
                        trunks += k.material() == Material.DOCK_POST ? 1 : 0;
                        vines += k.material() == Material.BUSH ? 1 : 0;
                     }
                  }
               }

               switch (use) {
                  case "pasture" -> {
                     pastures++;
                     penned += fences >= 8 && gates >= 1 && troughs <= 1 ? 1 : 0;

                  }
                  case "orchard" -> {
                     orchards++;
                     planted += trunks >= 3 ? 1 : 0;
                  }
                  case "woodlot" -> {
                     woodlots++;
                     wooded += trunks >= 8 ? 1 : 0;
                  }
                  default -> {
                     vineyards++;
                     trellised += fences >= 4 && vines >= 4 ? 1 : 0;
                  }
               }
            }
         }
      }

      }

      System.out.println("CountrysideTest: " + pastures + " pastures (" + penned + " fenced with a gate), " + orchards + " orchards (" + planted
         + " with trees), " + vineyards + " vineyards (" + trellised + " with trellises), " + woodlots + " woodlots (" + wooded + " wooded)");
      assertTrue(wooded >= woodlots * 0.8 && woodlots > 0, wooded + " of " + woodlots + " woodlots wooded");
      assertTrue(pastures + orchards + vineyards >= 4, "pastures, orchards and vineyards");
      assertTrue(penned >= pastures * 0.8, penned + " of " + pastures + " pastures penned");
      assertTrue(planted >= orchards * 0.8, planted + " of " + orchards + " orchards planted");
      assertTrue(trellised >= vineyards * 0.8, trellised + " of " + vineyards + " vineyards trellised");
   }
}
