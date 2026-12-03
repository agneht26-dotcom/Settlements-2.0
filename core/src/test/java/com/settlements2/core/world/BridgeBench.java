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
 * The stone bridges of river towns, rendered from the blocks the chunks emit (the rule of 2026-10-20: render and judge
 * it first): each bridge and 6 round it from two sides, captioned with its water's width, arches and piers (the user's
 * screenshot of 2026-11-03, "remove the additional pillars of the bridge, it only needs 2, at the either side").
 * `./gradlew :core:castleBench --tests "*BridgeBench" -Ps2.bench=town-river-4,market_town-stream8-2` (streamN: plains with a
 * stream N blocks either side of its line, StreamBridgeTest.stream) ->
 * `build/claude/renders/bridges/`.
 */
@Tag("bench")
class BridgeBench {
   @Test
   void bridges() throws Exception {
      String words = System.getProperty("s2.bench", "");
      if (words.isBlank() || !words.contains("-")) {
         words = "market_town-stream6-1,town-stream8-2,town-stream10-3,city-stream11-1,town-river-4";
      }

      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "bridges");
      dir.mkdirs();
      List<BufferedImage> tiles = new ArrayList<>();
      List<String> captions = new ArrayList<>();
      for (String at : words.split(",")) {
         String[] p = at.trim().split("-");
         Tier tier = Tier.byId(p[0]);
         com.settlements2.core.terrain.TerrainSource terrain = p[1].startsWith("stream")
            ? StreamBridgeTest.stream(Integer.parseInt(p[2]), Double.parseDouble(p[1].substring(6)), 0.6)
            : new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, Integer.parseInt(p[2]));
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = CastleTemplateTest.real(terrain);
         int i = 0;
         for (StreetLayout.Bridge bridge : build.streets.bridges) {
            if (bridge.kind() != StreetLayout.STONE) {
               continue;
            }

            double[] box = Shapes.box(bridge.line());
            int x0 = (int)Math.floor(box[0]) - 6;
            int z0 = (int)Math.floor(box[1]) - 6;
            int x1 = (int)Math.ceil(box[2]) + 6;
            int z1 = (int)Math.ceil(box[3]) + 6;
            int y0 = bridge.deck() - 30;
            BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 50, z1 - z0 + 1, build.style.climate());
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
               for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                  pic.lay(build.chunk(cx, cz, real));
               }
            }

            String name = at + " bridge " + i + ": water " + (bridge.waterTo() - bridge.waterFrom() + 1) + ", " + bridge.arches().size() + " arches, "
               + bridge.piers().size() + " piers";
            System.out.println("BridgeBench: " + name);
            for (int view : new int[]{0, 2}) {
               BufferedImage iso = pic.iso(view, y0 + 49, 10);
               tiles.add(iso);
               captions.add(name + " (view " + view + ")");
               ImageIO.write(BenchPicture.captioned(iso, name), "png", new File(dir, at + "-" + i + "-v" + view + ".png"));
            }

            i++;
         }
      }

      if (!tiles.isEmpty()) {
         ImageIO.write(BenchPicture.sheet(tiles, captions, 2, "Stone bridges: one arch over narrow water"), "png", new File(dir, "sheet.png"));
      }
   }
}
