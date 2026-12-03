/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The capital's ring drums close up (1b.4/1b.8, the thicker and taller towers): its east outer drum and the inner drum
 * behind it cut through their middles (the ladder, the floors, the lights, the doors from the walks), and the east corner
 * from above at the ground floor and at the outer walk (the lean-tos, the walk flights and the ward between the rings).
 * `./gradlew :core:castleBench --tests "*PlanDrumBench"` (`-Ps2.bench=capital-cold` for a climate) ->
 * `build/claude/renders/plan-capital-drums/`.
 */
@Tag("bench")
class PlanDrumBench {
   @Test
   void drums() throws IOException {
      String only = System.getProperty("s2.bench", "");
      Style.Climate climate = only.endsWith("cold") ? Style.Climate.COLD : only.endsWith("hot") ? Style.Climate.HOT : Style.Climate.TEMPERATE;
      CastlePlan p = CastlePlan.load("capital");
      PlanBuilder b = new PlanBuilder(p, 0).climate(climate).build();
      File dir = new File(new File(System.getProperty("s2.renders", "build/claude/renders")), "plan-capital-drums");
      dir.mkdirs();
      BenchPicture pic = b.picture(climate, 4, 100);
      String name = "capital " + climate.name().toLowerCase();
      // (The east drums: the ground floor's tower circles furthest east, outer and inner.)
      CastlePlan.Shape outer = null;
      CastlePlan.Shape inner = null;
      for (CastlePlan.Shape s : p.shapes) {
         if (s.floor().equals("G") && s.kind().equals("tower") && s.circle() != null && Math.abs(s.circle()[1]) < 2.0) {
            if (s.circle()[2] >= 10.5 && (outer == null || s.circle()[0] > outer.circle()[0])) {
               outer = s;
            } else if (s.circle()[2] >= 8.5 && s.circle()[2] < 10.5 && (inner == null || s.circle()[0] > inner.circle()[0])) {
               inner = s;
            }
         }
      }

      for (CastlePlan.Shape s : new CastlePlan.Shape[]{outer, inner}) {
         if (s == null) {
            continue;
         }
         int cx = (int)Math.floor(s.circle()[0]);
         int cz = (int)Math.floor(s.circle()[1]);
         int r = (int)Math.ceil(s.circle()[2]) + 3;
         String which = s == outer ? "outer" : "inner";
         // (The south half, seen from the north: the cut through the middle shows the inside.)
         BenchPicture half = pic.crop(cx - r, -4, cz, 2 * r + 1, 104, r + 1);
         write(BenchPicture.captioned(half.isoFine(3, 10000, 2), name + " " + which + " drum at " + cx + " " + cz + ", cut through its middle, from the north-east"),
            new File(dir, which + "-cut-v3.png"));
         write(BenchPicture.captioned(half.isoFine(2, 10000, 2), name + " " + which + " drum, cut through its middle, from the north-west"),
            new File(dir, which + "-cut-v2.png"));
         // (Each of its floors from above, a sheet.)
         BenchPicture whole = pic.crop(cx - r, -4, cz - r, 2 * r + 1, 104, 2 * r + 1);
         java.util.List<BufferedImage> plans = new java.util.ArrayList<>();
         java.util.List<String> captions = new java.util.ArrayList<>();
         for (int y = 0; y <= b.rims.getOrDefault(s, 0) - b.base + 4; y++) {
            boolean floor = false;
            for (int x = cx - 3; x <= cx + 3 && !floor; x++) {
               for (int z = cz - 3; z <= cz + 3 && !floor; z++) {
                  Material m = pic.at(x, y, z);
                  floor = m == Material.HOUSE_FLOOR || m == Material.WALL && y > 0 && pic.at(x, y + 1, z) == null;
               }
            }
            if (floor || y == 0) {
               plans.add(whole.plan(y + 3, y - 1, 12));
               captions.add("y" + y);
            }
         }
         write(BenchPicture.sheet(plans, captions, 4, name + " " + which + " drum, each floor from above, cut 3 over it"), new File(dir, which + "-floors.png"));
      }

      // (The east corner from above: the ground floor and the outer walk's level.)
      if (outer != null) {
         int cx = (int)Math.floor(outer.circle()[0]);
         BenchPicture corner = pic.crop(cx - 50, -4, -40, 66, 104, 81);
         write(BenchPicture.captioned(BenchPicture.scaled(corner.plan(3, -1, 10), 900), name + " east corner from above, cut at y3 (the ground floor)"),
            new File(dir, "corner-g.png"));
         write(BenchPicture.captioned(BenchPicture.scaled(corner.plan(21, 14, 10), 900), name + " east corner from above, cut at y21 (the outer walk)"),
            new File(dir, "corner-walk.png"));
         write(BenchPicture.captioned(corner.isoFine(1, 22, 2), name + " east corner, cut at y22, from the south-west"), new File(dir, "corner-iso.png"));
      }
   }

   private static void write(BufferedImage img, File f) throws IOException {
      ImageIO.write(img, "png", f);
   }
}
