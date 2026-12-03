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
 * 1o.1: a windmill's lot before and after it is sown like the ring's fields (ChunkLayout.MILL_SOWN), drawn from the blocks the
 * game sets; the mill's walls are marked with cobblestone (the template itself is placed from its NBT, not drawn here).
 * `./gradlew :core:castleBench --tests "*WindmillLotRender"` -> `build/claude/renders/windmill-lot/`.
 */
@Tag("bench")
class WindmillLotRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/windmill-lot");
      dir.mkdirs();
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 1200.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, 2);
      CityPlan plan = settled.blocks();
      RealGround real = CastleTemplateTest.real(terrain);
      for (int pass = 0; pass < 2; pass++) {
         ChunkLayout.MILL_SOWN.set(pass == 1);
         try {
            BuildPlan build = BuildPlan.of(plan, settled.land());
            CityPlan.Plot mill = null;
            for (CityPlan.Plot p : plan.plots()) {
               if ("windmill".equals(p.landmark()) && p.footprint() != null && mill == null) {
                  mill = p;
               }
            }

            if (mill == null) {
               continue;
            }

            double[] c = Shapes.centre(mill.outline());
            int x0 = (int)c[0] - 40;
            int z0 = (int)c[1] - 40;
            int x1 = (int)c[0] + 40;
            int z1 = (int)c[1] + 40;
            List<ChunkWork.Block> blocks = new ArrayList<>();
            List<ChunkWork.Column> cols = new ArrayList<>();
            ChunkWork.Template tpl = null;
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
               for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  blocks.addAll(work.blocks);
                  cols.addAll(work.columns);
                  for (ChunkWork.Template t : work.templates) {
                     if (t.id().contains("windmill") && tpl == null) {
                        tpl = t;
                     }
                  }
               }
            }

            int lo = Integer.MAX_VALUE;
            for (ChunkWork.Column col : cols) {
               if (col.x() >= x0 && col.x() <= x1 && col.z() >= z0 && col.z() <= z1) {
                  lo = Math.min(lo, col.y());
               }
            }

            int y0 = lo - 2;
            BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 24, z1 - z0 + 1, Style.Climate.TEMPERATE);
            for (ChunkWork.Column col : cols) {
               for (int y = y0; y <= col.y(); y++) {
                  pic.set(col.x(), y, col.z(), y == col.y() && col.top() != null ? col.top() : Material.FILL);
               }
            }

            for (ChunkWork.Block bl : blocks) {
               pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
            }

            if (tpl != null) {
               String id = tpl.id().replaceAll("#.*$", "");
               Prebuilt.Entry e = Prebuilt.ALL.stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
               for (ChunkWork.Column col : cols) {
                  if (e != null && col.x() >= tpl.x() && col.x() < tpl.x() + tpl.w() && col.z() >= tpl.z() && col.z() < tpl.z() + tpl.d()
                     && Prebuilt.nearBase(e, tpl.rotation(), tpl.x(), tpl.z(), col.x(), col.z(), 0)) {
                     for (int y = col.y() + 1; y <= col.y() + 6; y++) {
                        pic.set(col.x(), y, col.z(), Material.COBBLE);
                     }
                  }
               }
            }

            String at = pass == 1 ? "after" : "before";
            for (int v = 0; v < 4; v += 2) {
               ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 3), "city windmill lot " + at + ", view " + v), "png", new File(dir, at + "-" + v + ".png"));
            }

            ImageIO.write(BenchPicture.captioned(pic.planFine(lo + 20, y0, 4), "city windmill lot " + at + " from above"), "png", new File(dir, at + "-plan.png"));
         } finally {
            ChunkLayout.MILL_SOWN.set(true);
         }
      }
   }
}
