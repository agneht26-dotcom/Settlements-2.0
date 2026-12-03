/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The town wall's towers' roofs close up, temperate and snowy (the user's 29th list, 1a.21: "snow settlement wall towers
 * should also get the taller and sharper roofs ... place fences above the first 1 block"). A town on plains, its first
 * gate's towers drawn in both climates: build/claude/renders/tower-roofs/.
 */
@Tag("bench")
class TowerRoofBench {
   @Test
   void draw() throws Exception {
      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "tower-roofs");
      dir.mkdirs();
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan base = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      WallLayout.Gate g = base.walls.gates.get(0);
      for (Style.Climate climate : new Style.Climate[]{Style.Climate.TEMPERATE, Style.Climate.COLD}) {
         BuildPlan build = base.withStyle(new Style(climate, 0));
         int x0 = (int)Math.floor(g.x()) - 16;
         int z0 = (int)Math.floor(g.z()) - 16;
         int y0 = g.floor() - 4;
         BenchPicture pic = new BenchPicture(x0, y0, z0, 33, 48, 33, climate);
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x0 + 32, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z0 + 32, 16); cz++) {
               pic.lay(build.chunk(cx, cz, real));
            }
         }
         BufferedImage iso = pic.isoFine(0, y0 + 47, 6);
         ImageIO.write(BenchPicture.captioned(iso, "town gate towers, " + climate), "png", new File(dir, climate.name().toLowerCase() + ".png"));
      }
   }
}
