/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The castles' forecourt gardens in the world (the user's 30th list, 1b.7, `Forecourt`), rendered from the blocks the
 * chunks emit (the rule of 2026-10-20: render and judge it first): for each town named, the castle and 30 round it from
 * the corner nearest its gate's side, a top-down plan, and a close look at the way's foot.
 * `./gradlew :core:castleBench --tests "*ForecourtBench" -Ps2.bench=town-plains-1,city-hills-2` ->
 * `build/claude/renders/forecourt-world/`.
 */
@Tag("bench")
class ForecourtBench {
   @Test
   void forecourts() throws Exception {
      CastleWalls.prebuiltHere(true);
      String words = System.getProperty("s2.bench", "");
      if (words.isBlank() || !words.contains("-")) {
         words = "town-plains-1,market_town-plains-2,city-mountain_valley-1,market_town-hills-1,capital-plains-2";
      }

      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "forecourt-world");
      dir.mkdirs();
      List<BufferedImage> tiles = new ArrayList<>();
      List<String> captions = new ArrayList<>();
      try {
         for (String at : words.split(",")) {
            String[] p = at.trim().split("-");
            Tier tier = Tier.byId(p[0]);
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, Integer.parseInt(p[2]));
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            if (build.castles().isEmpty()) {
               continue;
            }

            Castles c = build.castles().get(0);
            RealGround real = CastleTemplateTest.real(terrain);
            double[] box = Shapes.box(c.line);
            double[] foot = null;
            for (GroundPlan.Way w : build.ground.ways()) {
               if (!w.inside() && c.gate != null && Math.hypot(w.gx() - c.gate[0], w.gz() - c.gate[1]) < 8.0) {
                  foot = new double[]{w.gx() + w.ox() * w.length(), w.gz() + w.oz() * w.length()};
                  box = new double[]{Math.min(box[0], foot[0]), Math.min(box[1], foot[1]), Math.max(box[2], foot[0]), Math.max(box[3], foot[1])};
               }
            }

            // (-Ps2.zoom=N: N round it instead, to see the castle's main street on into the town, 1c.18.)
            int m = System.getProperty("s2.zoom", "").matches("[0-9]+") ? Integer.parseInt(System.getProperty("s2.zoom")) : 30;
            int x0 = (int)Math.floor(box[0]) - m;
            int z0 = (int)Math.floor(box[1]) - m;
            int x1 = (int)Math.ceil(box[2]) + m;
            int z1 = (int)Math.ceil(box[3]) + m;
            int y0 = c.base - 40;
            BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 150, z1 - z0 + 1, build.style.climate());
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
               for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                  pic.lay(build.chunk(cx, cz, real));
               }
            }

            double[] mid = Shapes.centre(c.line);
            double ox = c.gate == null ? 1.0 : c.gate[0] - mid[0];
            double oz = c.gate == null ? 1.0 : c.gate[1] - mid[1];
            int view = ox >= 0 ? (oz >= 0 ? 0 : 3) : (oz >= 0 ? 1 : 2);
            BufferedImage iso = pic.iso(view, y0 + 149, 4);
            tiles.add(iso);
            captions.add(at);
            ImageIO.write(BenchPicture.captioned(iso, at + ": the castle from its gate's side"), "png", new File(dir, at + "-iso.png"));
            ImageIO.write(BenchPicture.captioned(pic.plan(y0 + 149, y0, 3), at + ": from above"), "png", new File(dir, at + "-plan.png"));
            if (foot != null) {
               int fx = (int)Math.floor(foot[0]) - 24;
               int fz = (int)Math.floor(foot[1]) - 24;
               BenchPicture near = pic.crop(fx, fz, 49, 49);
               ImageIO.write(BenchPicture.captioned(near.isoFine(view, y0 + 149, 2), at + ": the way's foot, close"), "png", new File(dir, at + "-foot.png"));
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      if (!tiles.isEmpty()) {
         ImageIO.write(BenchPicture.sheet(tiles, captions, 2, "Castle forecourts in the world (1b.7)"), "png", new File(dir, "sheet.png"));
      }
   }
}
