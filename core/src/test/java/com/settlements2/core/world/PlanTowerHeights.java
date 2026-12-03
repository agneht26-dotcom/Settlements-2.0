/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The city's and capital's planned castles' towers by height, in each climate: each drum's ring (its distance from the
 * middle), radius, rim (the top of its masonry) and its roof's peak, and the keep's highest block, so the order of the
 * rings and the keep over them can be read at a glance. `./gradlew :core:castleProbe --tests "*PlanTowerHeights*"` ->
 * `build/claude/plan-tower-heights.txt`.
 */
@Tag("probe")
class PlanTowerHeights {
   @Test
   void heights() throws Exception {
      List<String> out = new ArrayList<>();
      for (String key : new String[]{"capital", "city"}) {
         for (Style.Climate climate : Style.Climate.values()) {
            CastlePlan p = CastlePlan.load(key);
            PlanBuilder b = new PlanBuilder(p, PlanExport.BASE).climate(climate).build();
            CastlePlan.Keep k = p.keep;
            int keepTop = Integer.MIN_VALUE;
            for (ChunkWork.Block bl : b.blocks.values()) {
               if (Math.abs(bl.x() + 0.5 - k.centre()[0]) <= k.half() + 2 && Math.abs(bl.z() + 0.5 - k.centre()[1]) <= k.half() + 2) {
                  keepTop = Math.max(keepTop, bl.y() - b.base);
               }
            }

            out.add(key + " " + climate.name().toLowerCase() + ": keep tower " + k.tower() + " lookout " + k.lookout() + ", highest block " + keepTop);
            List<String> rows = new ArrayList<>();
            for (Map.Entry<CastlePlan.Shape, Integer> e : b.rims.entrySet()) {
               double[] c = e.getKey().circle();
               Integer peak = b.roofs.peaks.get(e.getKey());
               rows.add(String.format("  at %5.1f r%4.1f rim %3d peak %s", Math.hypot(c[0], c[1]), c[2], e.getValue() - b.base, peak == null ? "-" : String.valueOf(peak - b.base)));
            }

            rows.stream().distinct().sorted().forEach(out::add);
         }
      }

      File f = new File("build/claude/plan-tower-heights.txt");
      f.getParentFile().mkdirs();
      Files.write(f.toPath(), out);
      out.forEach(System.out::println);
   }
}
