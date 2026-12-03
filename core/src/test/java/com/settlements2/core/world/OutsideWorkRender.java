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
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The work landmarks outside the walls (1a.9/1a.10: mines, stables, building sites, shipyards, ferry houses, inns and
 * taverns standing outside) drawn from the blocks the game sets, with what stands round them: each one's lot, its
 * strip out to the road and its neighbours, from above and from a corner. `./gradlew :core:castleBench --tests
 * "*OutsideWorkRender" [-Ps2.bench=town,city]` -> `build/claude/renders/outside-works/` (works.txt lists them all).
 */
@Tag("bench")
class OutsideWorkRender {
   static final Set<String> WORKS = Set.of("mine_entrance", "stable", "building_site", "shipyard", "ferry_house", "inn", "tavern");

   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         File dir = new File("build/claude/renders/outside-works");
         dir.mkdirs();
         String bench = System.getProperty("s2.bench", "town,city");
         StringBuilder report = new StringBuilder();
         for (String w : bench.split(",")) {
            Tier tier = Tier.byId(w.trim());
            if (tier == null) {
               continue;
            }

            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
            CityPlan plan = settled.blocks();
            BuildPlan build = BuildPlan.of(plan, settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            CityPlan.Wall outer = null;
            for (CityPlan.Wall wall : plan.walls()) {
               outer = "outer".equals(wall.kind()) ? wall : outer;
            }

            report.append(w).append(": landmarks outside\n");
            for (SignPosts.Post post : build.signs) {
               if (post.arms().stream().anyMatch(a -> SignPosts.HAMLET_NAMES.containsValue(a.name()))) {
                  report.append("  hamlet post at ").append(post.x()).append(' ').append(post.z()).append(':');
                  for (SignPosts.Arm a : post.arms()) {
                     report.append(' ').append(a.name()).append(' ').append(a.distance()).append('m');
                  }

                  report.append('\n');
               }
            }

            int drawn = 0;
            for (CityPlan.Plot p : plan.plots()) {
               if (p.footprint() == null || p.landmark() == null) {
                  continue;
               }

               double[] c = Shapes.centre(p.footprint());
               if (outer == null || Shapes.inside(outer.line(), c[0], c[1])) {
                  continue;
               }

               double[] lot = Shapes.box(p.outline());
               double[] foot = Shapes.box(p.footprint());
               boolean work = WORKS.contains(p.landmark());
               int houses = 0;
               for (CityPlan.Plot q : plan.plots()) {
                  if ("house".equals(q.use()) && q.footprint() != null) {
                     double[] h = Shapes.centre(q.footprint());
                     boolean near = h[0] > lot[0] - 40 && h[0] < lot[2] + 40 && h[1] > lot[1] - 40 && h[1] < lot[3] + 40;
                     houses += near && !Shapes.inside(outer == null ? List.of() : outer.line(), h[0], h[1]) ? 1 : 0;
                  }
               }
               report.append(work ? "  * " : "    ").append(p.landmark()).append(" at ").append(Math.round(c[0])).append(' ').append(Math.round(c[1]))
                  .append(" lot ").append(Math.round(lot[2] - lot[0])).append('x').append(Math.round(lot[3] - lot[1])).append(" footprint ")
                  .append(Math.round(foot[2] - foot[0])).append('x').append(Math.round(foot[3] - foot[1])).append(" use ").append(p.use()).append(" ward ")
                  .append(p.ward()).append(" houses near ").append(houses).append('\n');
               if (!work || drawn >= 4) {
                  continue;
               }

               drawn++;
               int x0 = (int)Math.floor(lot[0]) - 28;
               int z0 = (int)Math.floor(lot[1]) - 28;
               int x1 = (int)Math.ceil(lot[2]) + 28;
               int z1 = (int)Math.ceil(lot[3]) + 28;
               List<ChunkWork.Block> blocks = new ArrayList<>();
               List<ChunkWork.Column> cols = new ArrayList<>();
               for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
                  for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                     ChunkWork work2 = build.chunk(cx, cz, real);
                     blocks.addAll(work2.blocks);
                     cols.addAll(work2.columns);
                  }
               }

               int lo = Integer.MAX_VALUE;
               for (ChunkWork.Column col : cols) {
                  if (col.x() >= x0 && col.x() <= x1 && col.z() >= z0 && col.z() <= z1) {
                     lo = Math.min(lo, col.y());
                  }
               }

               if (lo == Integer.MAX_VALUE) {
                  continue;
               }

               int y0 = lo - 2;
               BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 32, z1 - z0 + 1, Style.Climate.TEMPERATE);
               for (ChunkWork.Column col : cols) {
                  for (int y = y0; y <= col.y(); y++) {
                     pic.set(col.x(), y, col.z(), y == col.y() && col.top() != null ? col.top() : Material.FILL);
                  }
               }

               for (ChunkWork.Block bl : blocks) {
                  pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
               }

               String at = w + "-" + p.landmark() + "-" + drawn;
               ImageIO.write(BenchPicture.captioned(pic.isoFine(0, 10000, 4), at), "png", new File(dir, at + "-0.png"));
               ImageIO.write(BenchPicture.captioned(pic.planFine(lo + 16, y0, 2), at + " from above"), "png", new File(dir, at + "-plan.png"));
            }
         }

         java.nio.file.Files.writeString(new File(dir, "works.txt").toPath(), report);
         System.out.println("OUTSIDEWORKS\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
