/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The user's 0w.43 and RF-4 (built 2026-10-31): houses in cold lands under steep roofs, two blocks up for each one across,
 * so their ridges stand about twice as high over the eaves as the same houses' elsewhere.
 */
class SnowRoofTest {
   @Test
   void coldRoofsRiseTwoForOne() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<Style.Climate, Long> rise = new HashMap<>();
      for (Style.Climate climate : new Style.Climate[]{Style.Climate.TEMPERATE, Style.Climate.COLD}) {
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(climate, 0));
         Map<Long, Integer> top = new HashMap<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  // The roof's cover or its trim: since 0y.14 the ridge of a wooden roof is a log of the posts' wood, so
                  // a house's middle tops out in that log (the cold lands' roadside houses since 1a.9 brought them into
                  // this town); a thatched roof has none.
                  if (Houses.roofing(k.material()) || trim(k.material())) {
                     top.merge(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y(), Math::max);
                  }
               }
            }
         }

         long sum = 0;
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            int base = build.ground.terrace(p);
            if (!Houses.builds(plot) || base == Integer.MIN_VALUE) {
               continue;
            }

            double[] c = Shapes.centre(plot.footprint());
            Integer y = top.get(((long)(int)Math.floor(c[0]) << 32) ^ ((int)Math.floor(c[1]) & 0xffffffffL));
            sum += y == null ? 0 : y - base - plot.storeys() * Houses.STOREY;
         }

         rise.put(climate, sum);
      }

      System.out.println("SnowRoofTest: roofs over the eaves at the houses' middles, " + rise);
      long t = rise.get(Style.Climate.TEMPERATE);
      long c = rise.get(Style.Climate.COLD);
      assertTrue(t > 0 && c >= t * 1.7, "cold roofs " + c + " blocks over the eaves, temperate " + t);
   }

   /** The roof trim's logs (0y.14): along the eaves, up the gables and along the ridge. */
   static boolean trim(Material m) {
      return m == Material.ROOF_LOG || m == Material.ROOF_LOG_RICH || m == Material.ROOF_LOG_POOR || m == Material.ROOF_LOG_SHOP;
   }
}
