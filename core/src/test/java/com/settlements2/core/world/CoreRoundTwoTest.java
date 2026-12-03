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
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Core work's second round (HANDOFF §3 item 0u): paved ground only in the rich wards of towns and up, castles and
 * military wards (0s.19); torches on the battlements (0t.11); in hot lands the walls' towers in the trim's stone and less
 * farmland round the big settlements (0t.24, 0t.25). A city on plains.
 */
class CoreRoundTwoTest {
   private record Built(List<ChunkWork.Column> columns, List<ChunkWork.Block> blocks) {
   }

   private static Built build(BuildPlan build, SyntheticTerrain terrain) {
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      List<ChunkWork.Column> columns = new ArrayList<>();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            columns.addAll(work.columns);
            blocks.addAll(work.blocks);
         }
      }

      return new Built(columns, blocks);
   }

   @Test
   void pavingTorchesAndHotLands() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 5);
      BuildPlan base = BuildPlan.of(settled.blocks(), settled.land());
      Built temperate = build(base, terrain);

      // Paved ground: some, and only on the paved wards' lots or in a castle (streets elsewhere keep their cobbles).
      List<List<double[]>> pavedLots = new ArrayList<>();
      for (CityPlan.Plot plot : base.plan.plots()) {
         if (ChunkLayout.paved(plot, base.plan.tier())) {
            pavedLots.add(plot.outline());
         }
      }

      List<List<double[]>> castles = new ArrayList<>();
      for (CityPlan.Wall w : base.plan.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            castles.add(w.line());
         }
      }

      int paved = 0;
      int stray = 0;
      for (ChunkWork.Column c : temperate.columns()) {
         if (c.top() != Material.YARD_PAVING) {
            continue;
         }

         paved++;
         double px = c.x() + 0.5;
         double pz = c.z() + 0.5;
         boolean ok = pavedLots.stream().anyMatch(o -> Shapes.inside(o, px, pz)) || castles.stream().anyMatch(o -> Shapes.inside(o, px, pz));
         stray += ok ? 0 : 1;
      }

      int torches = 0;
      for (ChunkWork.Block k : temperate.blocks()) {
         torches += k.material() == Material.TORCH ? 1 : 0;
      }

      // Hot lands: the same plan built hot farms about half the land (fields' columns).
      Built hot = build(base.withStyle(new Style(Style.Climate.HOT, 0)), terrain);
      int farmTemperate = 0;
      int farmHot = 0;
      for (ChunkWork.Column c : temperate.columns()) {
         farmTemperate += c.top() == Material.FARMLAND ? 1 : 0;
      }

      for (ChunkWork.Column c : hot.columns()) {
         farmHot += c.top() == Material.FARMLAND ? 1 : 0;
      }

      System.out.println("CoreRoundTwoTest: " + pavedLots.size() + " paved lots, " + castles.size() + " castles, " + paved + " paved columns ("
         + stray + " astray), " + torches + " torches; farmland temperate " + farmTemperate + ", hot " + farmHot);
      assertTrue(paved > 0 && stray == 0, paved + " paved columns, " + stray + " outside the paved wards and castles");
      assertTrue(torches > 10, torches + " torches on the battlements");
      assertTrue(farmTemperate > 0 && farmHot < farmTemperate * 0.75, "hot farmland " + farmHot + " of " + farmTemperate);
   }
}
