/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Probe (1m.39, the user's list of 2026-11-19 morning, "remove the extra path of cross road village crossroads
 * settlement"): crossroads villages from above, 3 pixels a block: ways brown, buildings grey, the plan's roads' points
 * red. Run with S2_CROSS_PROBE=1 -> build/claude/renders/crossroads/.
 */
class CrossroadsProbe {
   @Test
   @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "S2_CROSS_PROBE", matches = "1")
   void probe() throws Exception {
      File dir = new File("build/claude/renders/crossroads");
      dir.mkdirs();
      int found = 0;
      for (int seed = 1; seed <= 40 && found < 4; seed++) {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.VILLAGE, seed);
         if (settled.village() == null || settled.village().form != com.settlements2.core.city.village.VillagePlan.Form.CROSSROADS) {
            continue;
         }

         found++;
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         int w = b[2] - b[0] + 1;
         int h = b[3] - b[1] + 1;
         BufferedImage img = new BufferedImage(w * 3, h * 3, BufferedImage.TYPE_INT_RGB);
         Map<Long, Integer> high = new HashMap<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  int rgb = switch (c.top()) {
                     case DIRT_PATH -> 0x9a7a40;
                     case YARD_COARSE -> 0x7a5a30;
                     case GRAVEL -> 0x909090;
                     case COBBLE, PAVING -> 0xb0b0b0;
                     case FARMLAND -> 0x604020;
                     default -> 0x60a040;
                  };
                  this.px(img, c.x() - b[0], c.z() - b[1], rgb);
               }

               for (ChunkWork.Block k : work.blocks) {
                  high.merge(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), k.y(), Math::max);
               }

               for (ChunkWork.Template t : work.templates) {
                  boolean turned = t.rotation() % 2 == 1;
                  for (int x = 0; x < (turned ? t.d() : t.w()); x++) {
                     for (int z = 0; z < (turned ? t.w() : t.d()); z++) {
                        this.px(img, t.x() + x - b[0], t.z() + z - b[1], 0x303030);
                     }
                  }
               }
            }
         }

         for (long k : high.keySet()) {
            int x = (int)(k >> 32);
            int z = (int)k;
            if (img.getRGB((x - b[0]) * 3, (z - b[1]) * 3) == (0xff000000 | 0x60a040)) {
               this.px(img, x - b[0], z - b[1], 0x404040);
            }
         }

         StringBuilder s = new StringBuilder("CrossroadsProbe: village seed " + seed + ", " + settled.village().roads.size() + " roads:");
         for (var road : settled.village().roads) {
            s.append(String.format("%n   %d points, %.0f %.0f to %.0f %.0f", road.size(), road.get(0).x, road.get(0).y, road.get(road.size() - 1).x,
               road.get(road.size() - 1).y));
         }

         System.out.println(s);
         ImageIO.write(img, "png", new File(dir, "crossroads-seed" + seed + ".png"));
      }
   }

   private void px(BufferedImage img, int x, int z, int rgb) {
      for (int i = 0; i < 3; i++) {
         for (int j = 0; j < 3; j++) {
            int a = x * 3 + i;
            int c = z * 3 + j;
            if (a >= 0 && c >= 0 && a < img.getWidth() && c < img.getHeight()) {
               img.setRGB(a, c, rgb);
            }
         }
      }
   }
}
