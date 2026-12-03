/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The cove's shack on stilts and its rum tavern drawn from their blocks (1f.25, docs/COVES.md; the rule to render and
 * judge each structure): each on flat ground facing east (+x), from the four corners and cut two over its deck.
 * `./gradlew :core:castleBench --tests "*CoveShackRender"`; into build/claude/renders/cove-shacks/.
 */
@Tag("bench")
class CoveShackRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/cove-shacks");
      dir.mkdirs();
      int base = 64;
      for (String use : new String[]{"stilts", "rumtavern"}) {
         List<double[]> outline = List.of(new double[]{0, 0}, new double[]{7, 0}, new double[]{7, 7}, new double[]{0, 7});
         List<double[]> front = List.of(new double[]{7, 0}, new double[]{7, 7});
         CityPlan.Plot plot = new CityPlan.Plot(use, null, null, 1, "camp", outline, front, "camp", outline, List.of());
         List<ChunkWork.Block> out = new ArrayList<>();
         for (int x0 : new int[]{-16, 0}) {
            for (int z0 : new int[]{-16, 0}) {
               Camps.blocks(plot, base, 1, x0, z0, out, new ArrayList<>(), false, new ArrayList<>(), null);
            }
         }

         BenchPicture pic = new BenchPicture(-3, base - 1, -3, 13, 16, 13, Style.Climate.TEMPERATE);
         for (int x = -3; x < 10; x++) {
            for (int z = -3; z < 10; z++) {
               pic.set(x, base, z, Material.GRAVEL);
            }
         }

         for (ChunkWork.Block b : out) {
            pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
         }

         for (int v = 0; v < 4; v++) {
            ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 8), use + "  view " + v), "png", new File(dir, use + "-view" + v + ".png"));
         }

         ImageIO.write(BenchPicture.captioned(pic.isoFine(3, base + Camps.SHACK_DECK + 2, 8), use + "  cut two over the deck"), "png",
            new File(dir, use + "-cut.png"));
         System.out.println("COVESHACK " + use + " blocks " + out.size());
      }
   }
}
