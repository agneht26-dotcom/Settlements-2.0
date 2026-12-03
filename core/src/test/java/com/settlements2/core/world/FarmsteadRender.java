/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 1m.79: farmsteads' lots (the farmer's, the shepherd's) drawn from the blocks the game sets, their fields round the
 * building and its yard; the prebuilt building itself is placed from its template in game, here its box a block of
 * wall four high. `./gradlew :core:castleBench --tests "*FarmsteadRender"` -> `build/claude/renders/farmstead/`.
 */
@Tag("bench")
class FarmsteadRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/farmstead");
      dir.mkdirs();
      Object[][] cases = {{Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 1}, {Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 1}};
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)cs[1];
         int seed = (Integer)cs[2];
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         CityPlan plan = settled.blocks();
         BuildPlan build = BuildPlan.of(plan, settled.land());
         RealGround real = CastleTemplateTest.real(terrain);
         int n = 0;
         for (CityPlan.Plot p : plan.plots()) {
            if (p.landmark() == null || !ChunkLayout.FARM_YARDS.contains(p.landmark()) || p.footprint() == null) {
               continue;
            }

            double[] b = Shapes.box(p.outline());
            int x0 = (int)Math.floor(b[0]) - 12, z0 = (int)Math.floor(b[1]) - 12;
            int x1 = (int)Math.ceil(b[2]) + 12, z1 = (int)Math.ceil(b[3]) + 12;
            List<ChunkWork.Block> blocks = new ArrayList<>();
            List<ChunkWork.Column> cols = new ArrayList<>();
            List<ChunkWork.Template> templates = new ArrayList<>();
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
               for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  blocks.addAll(work.blocks);
                  cols.addAll(work.columns);
                  templates.addAll(work.templates);
               }
            }

            int lo = Integer.MAX_VALUE;
            for (ChunkWork.Column c : cols) {
               if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
                  lo = Math.min(lo, c.y());
               }
            }

            int y0 = lo - 2;
            BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 30, z1 - z0 + 1, Style.Climate.TEMPERATE);
            java.util.Map<Long, Integer> ground = new java.util.HashMap<>();
            for (ChunkWork.Column c : cols) {
               ground.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.y());
               for (int y = y0; y <= c.y(); y++) {
                  pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
               }
            }

            for (ChunkWork.Block bl : blocks) {
               pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
            }

            for (ChunkWork.Template t : templates) {
               if (!t.prebuilt() || !Shapes.inside(p.outline(), t.x() + t.w() / 2.0, t.z() + t.d() / 2.0)) {
                  continue;
               }

               for (int x = t.x(); x < t.x() + t.w(); x++) {
                  for (int z = t.z(); z < t.z() + t.d(); z++) {
                     int g = ground.getOrDefault(((long)x << 32) ^ (z & 0xffffffffL), t.y());
                     for (int y = g + 1; y <= g + 4; y++) {
                        pic.set(x, y, z, Material.WALL);
                     }
                  }
               }
            }

            String at = tier.id + "-" + kind.name().toLowerCase() + "-" + seed + "-" + p.landmark() + "-" + n++;
            ImageIO.write(BenchPicture.captioned(pic.isoFine(0, 10000, 3), at + " (the building's box drawn as wall)"), "png", new File(dir, at + ".png"));
         }
      }
   }
}
