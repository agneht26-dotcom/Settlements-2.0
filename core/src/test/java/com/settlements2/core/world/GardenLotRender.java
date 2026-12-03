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
 * The garden lots' gardens (1a.8, LotGarden) drawn from the blocks the game sets: in a town and a city, the biggest
 * garden lot of each kind (pleasure, kitchen, orchard), from two corners and from above; the planted trees (grown by the
 * game) stood in for by a trunk and a round crown. `./gradlew :core:castleBench --tests "*GardenLotRender"` ->
 * `build/claude/renders/garden-lots/`.
 */
@Tag("bench")
class GardenLotRender {
   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         File dir = new File("build/claude/renders/garden-lots");
         dir.mkdirs();
         StringBuilder report = new StringBuilder();
         for (String w : new String[]{"town", "city"}) {
            Tier tier = Tier.byId(w);
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
            CityPlan plan = settled.blocks();
            BuildPlan build = BuildPlan.of(plan, settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            int[] count = new int[7];
            CityPlan.Plot[] best = new CityPlan.Plot[7];
            double[] area = new double[7];
            for (CityPlan.Plot p : plan.plots()) {
               int kind;
               if (LotGarden.wanted(p)) {
                  LotGarden g = LotGarden.of(p, Style.Climate.TEMPERATE);
                  kind = g.full ? g.kind : 3;
               } else if (LotGarden.spareWanted(p, true)) {
                  kind = "workshop".equals(p.use()) ? 4 : "landmark".equals(p.use()) ? 5 : 6;
               } else {
                  continue;
               }
               count[kind]++;
               double[] b = Shapes.box(p.outline());
               double a = (b[2] - b[0]) * (b[3] - b[1]);
               if (a > area[kind] && a < 2500) {
                  area[kind] = a;
                  best[kind] = p;
               }
            }
            report.append(w).append(": garden lots pleasure ").append(count[0]).append(", kitchen ").append(count[1]).append(", orchard ").append(count[2]).append(", thin (meadow) ").append(count[3]).append(", spare: workshop ").append(count[4]).append(", landmark ")
               .append(count[5]).append(", other ").append(count[6]).append('\n');
            String[] names = {"pleasure", "kitchen", "orchard", "thin", "spare-workshop", "spare-landmark", "spare-other"};
            for (int k = 0; k < 7; k++) {
               if (best[k] == null) {
                  continue;
               }
               double[] b = Shapes.box(best[k].outline());
               int x0 = (int)Math.floor(b[0]) - 4;
               int z0 = (int)Math.floor(b[1]) - 4;
               int x1 = (int)Math.ceil(b[2]) + 4;
               int z1 = (int)Math.ceil(b[3]) + 4;
               List<ChunkWork.Block> blocks = new ArrayList<>();
               List<ChunkWork.Column> cols = new ArrayList<>();
               List<ChunkWork.Tree> trees = new ArrayList<>();
               for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
                  for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     blocks.addAll(work.blocks);
                     cols.addAll(work.columns);
                     trees.addAll(work.trees);
                  }
               }
               int lo = Integer.MAX_VALUE;
               for (ChunkWork.Column c : cols) {
                  if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
                     lo = Math.min(lo, c.y());
                  }
               }
               int y0 = lo - 2;
               BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 24, z1 - z0 + 1, Style.Climate.TEMPERATE);
               for (ChunkWork.Column c : cols) {
                  for (int y = y0; y <= c.y(); y++) {
                     pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
                  }
               }
               java.util.TreeMap<Integer, Integer> deepKinds = new java.util.TreeMap<>();
               int crops = 0;
               int deep = 0;
               int bushes = 0;
               int benches = 0;
               for (ChunkWork.Block bl : blocks) {
                  pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
                  if (Shapes.inside(best[k].outline(), bl.x() + 0.5, bl.z() + 0.5)) {
                     if (bl.material() == Material.CROP) {
                        crops++;
                        if (Shapes.edge(bl.x() + 0.5, bl.z() + 0.5, best[k].outline()) >= LotGarden.WORK_EDGE) { deep++; deepKinds.merge(bl.facing() & 15, 1, Integer::sum); }
                     }
                     bushes += bl.material() == Material.BUSH ? 1 : 0;
                     benches += bl.material() == Material.STAIR_WOOD ? 1 : 0;
                  }
               }
               report.append("    in lot: plants ").append(crops).append(" (").append(deep).append(" 3+ in ").append(deepKinds).append("), bush blocks ").append(bushes)
                  .append(", benches ").append(benches).append('\n');
               int inLot = 0;
               for (ChunkWork.Tree t : trees) {
                  inLot += Shapes.inside(best[k].outline(), t.x() + 0.5, t.z() + 0.5) ? 1 : 0;
                  for (int h = 0; h < 5; h++) {
                     pic.set(t.x(), t.y() + h, t.z(), Material.TIMBER_POST);
                  }
                  for (int dx = -2; dx <= 2; dx++) {
                     for (int dz = -2; dz <= 2; dz++) {
                        for (int dy = 3; dy <= 6; dy++) {
                           if (dx * dx + dz * dz + (dy - 4.5) * (dy - 4.5) <= 6.5 && !(dx == 0 && dz == 0 && dy < 5)) {
                              pic.set(t.x() + dx, t.y() + dy, t.z() + dz, Material.GARDEN_LEAVES);
                           }
                        }
                     }
                  }
               }
               String at = w + "-" + names[k];
               report.append("  ").append(at).append(" at ").append((int)b[0]).append(' ').append((int)b[1]).append(" size ")
                  .append((int)(b[2] - b[0])).append('x').append((int)(b[3] - b[1])).append(" ward ").append(best[k].ward()).append(" trees ").append(inLot).append('\n');
               for (int v = 0; v < 4; v += 2) {
                  ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 5), at + " view " + v), "png", new File(dir, at + "-" + v + ".png"));
               }
               ImageIO.write(BenchPicture.captioned(pic.planFine(lo + 12, y0, 2), at + " from above"), "png", new File(dir, at + "-plan.png"));
            }
         }
         java.nio.file.Files.writeString(new File(dir, "lots.txt").toPath(), report);
         System.out.println("GARDENLOTS\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
