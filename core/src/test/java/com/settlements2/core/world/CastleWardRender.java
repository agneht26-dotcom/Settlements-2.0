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
 * 1m.77: the castle ward's demesne fields and town houses (CastleSpare, LotGarden.FIELDS) drawn from the blocks the game
 * sets (the prebuilt castle itself is placed from its template, not drawn here). `./gradlew :core:castleBench --tests
 * "*CastleWardRender"` -> `build/claude/renders/castle-ward/`.
 */
@Tag("bench")
class CastleWardRender {
   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         File dir = new File("build/claude/renders/castle-ward");
         dir.mkdirs();
         StringBuilder report = new StringBuilder();
         Object[][] cases = {{Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2}};
         for (Object[] cs : cases) {
            Tier tier = (Tier)cs[0];
            SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)cs[1];
            int seed = (Integer)cs[2];
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            CityPlan plan = settled.blocks();
            BuildPlan build = BuildPlan.of(plan, settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            double[] b = null;
            for (CityPlan.Plot p : plan.plots()) {
               if ("citadel".equals(p.landmark())) {
                  b = Shapes.box(p.outline());
               }
            }

            if (b == null) {
               continue;
            }

            // (At most 160 blocks across, round the field corner CastleFieldsTest found in the city: a 4 GB heap.)
            int mx = tier == Tier.CITY ? 209 : (int)((b[0] + b[2]) / 2.0);
            int mz = tier == Tier.CITY ? 159 : (int)((b[1] + b[3]) / 2.0);
            int x0 = Math.max((int)Math.floor(b[0]) - 4, mx - 80);
            int z0 = Math.max((int)Math.floor(b[1]) - 4, mz - 80);
            int x1 = Math.min((int)Math.ceil(b[2]) + 4, mx + 80);
            int z1 = Math.min((int)Math.ceil(b[3]) + 4, mz + 80);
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
            for (ChunkWork.Column c : cols) {
               if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
                  lo = Math.min(lo, c.y());
               }
            }

            int y0 = lo - 2;
            BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 48, z1 - z0 + 1, Style.Climate.TEMPERATE);
            for (ChunkWork.Column c : cols) {
               for (int y = y0; y <= c.y(); y++) {
                  pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
               }
            }

            for (ChunkWork.Block bl : blocks) {
               pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
            }

            String at = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
            report.append(at).append(": citadel box ").append((int)b[0]).append(' ').append((int)b[1]).append(" .. ").append((int)b[2]).append(' ')
               .append((int)b[3]).append('\n');
            // (What stands over a field's corner in CastleFieldsTest's city: the blocks within 3 of 209, 159.)
            if (tier == Tier.CITY) {
               for (ChunkWork.Block bl : blocks) {
                  if (Math.abs(bl.x() - 209) <= 3 && Math.abs(bl.z() - 159) <= 3 && bl.material() != Material.CROP) {
                     report.append("   ").append(bl.x()).append(',').append(bl.y()).append(',').append(bl.z()).append(' ').append(bl.material()).append('\n');
                  }
               }

               for (CityPlan.Plot p : plan.plots()) {
                  if (Shapes.inside(p.outline(), 209.5, 159.5)) {
                     report.append("   plot at 209,159: ").append(p.use()).append(' ').append(p.landmark()).append(' ').append(p.ward()).append('\n');
                  }
               }

               for (CityPlan.Wall w : plan.walls()) {
                  report.append(String.format("   wall %s %.1f off 209,159%n", w.kind(), Shapes.polyline(209.5, 159.5, w.line())));
               }

               for (WallLayout.Piece k : build.walls.pieces) {
                  double d = Shapes.polyline(209.5, 159.5, List.of(new double[]{k.ax(), k.az()}, new double[]{k.bx(), k.bz()}));
                  if (d < 12.0) {
                     report.append(String.format("   piece %.1f,%.1f..%.1f,%.1f half %.1f kind %s %.1f off%n", k.ax(), k.az(), k.bx(), k.bz(), k.half(), k.kind(), d));
                  }
               }

               for (WallLayout.Tower t : build.walls.towers) {
                  if (Math.hypot(t.x() - 209.5, t.z() - 159.5) < 30.0) {
                     report.append(String.format("   tower %.1f,%.1f r %.1f kind %s%n", t.x(), t.z(), t.radius(), t.kind()));
                  }
               }
            }

            for (int v = 0; v < 4; v += 2) {
               ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 2), at + " castle ward, view " + v), "png", new File(dir, at + "-" + v + ".png"));
            }

            ImageIO.write(BenchPicture.captioned(pic.planFine(lo + 30, y0, 2), at + " castle ward from above"), "png", new File(dir, at + "-plan.png"));
         }

         java.nio.file.Files.writeString(new File(dir, "ward.txt").toPath(), report);
         System.out.println("CASTLEWARD\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
