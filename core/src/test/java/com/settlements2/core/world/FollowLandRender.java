/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.7 + 1o.8 + 1o.9 before and after (GroundPlan.FOLLOW_LAND off and on): the steepest field and the most raised
 * building lot of a steep capital, each from one corner and cut through its middle. `./gradlew :core:castleBench --tests
 * "*FollowLandRender"` -> `build/claude/renders/follow-land/`.
 */
@Tag("bench")
class FollowLandRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/follow-land");
      dir.mkdirs();
      TerrainSource terrain = MarketTierRender.STEEP;
      int[] field = null;
      int[] lot = null;
      for (boolean after : new boolean[]{false, true}) {
         GroundPlan.FOLLOW_LAND.set(after);
         try {
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CAPITAL, 3);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            if (!after) {
               double bestField = -1;
               double bestLot = -1;
               List<CityPlan.Plot> plots = build.plan.plots();
               for (int p = 0; p < plots.size(); p++) {
                  CityPlan.Plot plot = plots.get(p);
                  if (plot.outline() == null || plot.outline().size() < 3) {
                     continue;
                  }

                  double[] c = Shapes.centre(plot.outline());
                  double[] box = Shapes.box(plot.outline());
                  if ("field".equals(plot.use())) {
                     double s = Math.abs(real.ground((int)box[0], (int)box[1]) - real.ground((int)box[2], (int)box[3]));
                     if (s > bestField) {
                        bestField = s;
                        field = new int[]{(int)c[0], (int)c[1]};
                     }
                  } else if (!GroundPlan.natural(plot.use()) && !ChunkLayout.castleLot(plot) && build.ground.terrace(p) != Integer.MIN_VALUE) {
                     double s = build.ground.terrace(p) - real.ground((int)box[0], (int)box[1]);
                     if (s > bestLot) {
                        bestLot = s;
                        lot = new int[]{(int)c[0], (int)c[1]};
                     }
                  }
               }

               System.out.println("FollowLandRender: field at " + field[0] + " " + field[1] + " (slope " + bestField + "), lot at " + lot[0] + " " + lot[1] + " (raised " + bestLot + ")");
            }

            this.draw(build, real, field[0], field[1], 26, dir, "field-" + (after ? "after" : "before"));
            this.draw(build, real, lot[0], lot[1], 22, dir, "lot-" + (after ? "after" : "before"));
         } finally {
            GroundPlan.FOLLOW_LAND.remove();
         }
      }
   }

   private void draw(BuildPlan build, RealGround real, int mx, int mz, int r, File dir, String name) throws Exception {
      int x0 = mx - r;
      int z0 = mz - r;
      int x1 = mx + r;
      int z1 = mz + r;
      List<ChunkWork.Block> blocks = new ArrayList<>();
      List<ChunkWork.Column> cols = new ArrayList<>();
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            blocks.addAll(work.blocks);
            cols.addAll(work.columns);
         }
      }

      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (ChunkWork.Column c : cols) {
         if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
            lo = Math.min(lo, c.y());
            hi = Math.max(hi, c.y());
         }
      }

      // The whole piece, and a cut: only the three rows of blocks through its middle.
      for (int cut = 0; cut < 2; cut++) {
         int zl = cut == 0 ? z0 : mz - 1;
         int zh = cut == 0 ? z1 : mz + 1;
         int y0 = lo - 2;
         BenchPicture pic = new BenchPicture(x0, y0, zl, x1 - x0 + 1, hi - y0 + 14, zh - zl + 1, Style.Climate.HOT);
         for (ChunkWork.Column c : cols) {
            if (c.z() < zl || c.z() > zh || c.x() < x0 || c.x() > x1) {
               continue;
            }

            for (int y = y0; y <= c.y(); y++) {
               pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
            }
         }

         for (ChunkWork.Block bl : blocks) {
            if (bl.z() >= zl && bl.z() <= zh && bl.x() >= x0 && bl.x() <= x1 && bl.y() >= y0) {
               pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
            }
         }

         String at = name + (cut == 0 ? "" : "-cut");
         ImageIO.write(BenchPicture.captioned(pic.isoFine(cut == 0 ? 0 : 0, 10000, 4), at), "png", new File(dir, at + ".png"));
      }
   }
}
