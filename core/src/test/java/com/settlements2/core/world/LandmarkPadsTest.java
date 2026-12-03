/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 38th list's 1j.35 ("structure foundation without a structure", the user's evening screenshots of 2026-11-14 in a
 * city, two hamlets and a village): a landmark lot whose template finds no fit, or whose kind has none, must never be
 * left as a bare stone-brick pad with its marker. Counts, on flat and on hilly land, the landmark lots that are built
 * nowhere and the pad cells left on them.
 */
class LandmarkPadsTest {
   @Test
   void noLandmarkLotLeftABarePad() {
      Map<String, Integer> missing = new TreeMap<>();
      int pads = 0, lots = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
         for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, 5, 1200.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 5);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (plot.footprint() == null || "citadel".equals(plot.landmark())) {
                  continue;
               }
               double[] box = Shapes.box(plot.footprint());
               int cx0 = Math.floorDiv((int)Math.floor(box[0]), 16), cz0 = Math.floorDiv((int)Math.floor(box[1]), 16);
               int cx1 = Math.floorDiv((int)Math.floor(box[2]), 16), cz1 = Math.floorDiv((int)Math.floor(box[3]), 16);
               lots++;
               int here = 0;
               for (int cx = cx0; cx <= cx1; cx++) {
                  for (int cz = cz0; cz <= cz1; cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Block k : work.blocks) {
                        if ((k.material() == Material.MARKER_LANDMARK || k.material() == Material.MARKER) && Shapes.inside(plot.footprint(), k.x() + .5, k.z() + .5)) {
                           here++;
                        }
                     }
                  }
               }
               if (here > 0) {
                  pads += here;
                  missing.merge(kind + " " + tier + " " + (plot.landmark() == null ? "house " + plot.use() : plot.landmark()), 1, Integer::sum);
               }
            }
         }
      }

      missing.forEach((k, v) -> System.out.println("LandmarkPadsTest: a bare pad on " + v + " x " + k));
      System.out.println("LandmarkPadsTest: " + pads + " marker blocks on " + missing.values().stream().mapToInt(Integer::intValue).sum()
         + " of " + lots + " lots (the castle's court left out: its chiselled stone is the castle's)");
      assertTrue(lots > 0, "no landmark lots planned");
      assertTrue(pads == 0, pads + " marker blocks of bare landmark pads: " + missing);
   }
}
