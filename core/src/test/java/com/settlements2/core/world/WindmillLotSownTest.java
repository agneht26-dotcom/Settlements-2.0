/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1o.1 (the user: "these fieldsaroun dthe wind mills looks soo mediocre, so add bigger fields(the ones we put around
 * settlement)"; city #27's windmill on its lot, a grass yard under its sails with one thin sown strip beside the mill): the
 * mill's own lot is sown like the ring's fields (ChunkLayout.field: strips, crops, balks, water rows), kept bare only
 * ChunkLayout.MILL_APRON (1) block round the mill's walls (Prebuilt.nearBase) and under its way in; the user's pick of 2026-12-01,
 * docs/picks/windmill-fields-2026-12-01.json, "Crops up to the mill". Measured as the share of the
 * open ground of the lot (inside it, off its path border, outside the walls' 1-block edge, off the way in), that is ploughed (farmland) or ditch, with
 * ChunkLayout.MILL_SOWN off and on.
 */
class WindmillLotSownTest {
   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   @Test
   void millLotsAreSownLikeTheRingFields() throws Exception {
      double[] sown = new double[2];
      int[] total = new int[2];
      int[] mills = new int[2];
      StringBuilder out = new StringBuilder("WindmillLotSownTest:" + System.lineSeparator());
      Object[][] cases = {{Tier.CITY, SyntheticTerrain.Kind.PLAINS, 2}, {Tier.CITY, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 6},
         {Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, 3}, {Tier.CAPITAL, SyntheticTerrain.Kind.HILLS, 5}};
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)cs[1], (Integer)cs[2], 1200.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, (Integer)cs[2]);
         CityPlan plan = settled.blocks();
         RealGround real = CastleTemplateTest.real(terrain);
         for (int pass = 0; pass < 2; pass++) {
            ChunkLayout.MILL_SOWN.set(pass == 1);
            try {
               BuildPlan build = BuildPlan.of(plan, settled.land());
               for (CityPlan.Plot plot : plan.plots()) {
                  if (!"windmill".equals(plot.landmark()) || plot.footprint() == null) {
                     continue;
                  }

                  double[] b = Shapes.box(plot.outline());
                  Map<Long, ChunkWork.Column> cols = new HashMap<>();
                  Set<Long> path = new HashSet<>();
                  Set<Long> crop = new HashSet<>();
                  List<ChunkWork.Template> mine = new ArrayList<>();
                  for (int cx = Math.floorDiv((int)b[0] - 2, 16); cx <= Math.floorDiv((int)Math.ceil(b[2]) + 2, 16); cx++) {
                     for (int cz = Math.floorDiv((int)b[1] - 2, 16); cz <= Math.floorDiv((int)Math.ceil(b[3]) + 2, 16); cz++) {
                        ChunkWork w = build.chunk(cx, cz, real);
                        for (ChunkWork.Column c : w.columns) {
                           cols.put(key(c.x(), c.z()), c);
                        }

                        for (ChunkWork.Block k : w.blocks) {
                           if (k.material() == Material.DIRT_PATH) {
                              path.add(key(k.x(), k.z()));
                           } else if (k.material() == Material.CROP) {
                              crop.add(key(k.x(), k.z()));
                           }
                        }

                        for (ChunkWork.Template t : w.templates) {
                           if (t.id().contains("windmill") && t.x() >= b[0] - 2 && t.x() <= b[2] && t.z() >= b[1] - 2 && t.z() <= b[3]) {
                              mine.add(t);
                           }
                        }
                     }
                  }

                  if (mine.isEmpty()) {
                     continue;
                  }

                  ChunkWork.Template t = mine.get(0);
                  String id = t.id().replaceAll("#.*$", "");
                  Prebuilt.Entry e = Prebuilt.ALL.stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
                  if (e == null) {
                     continue;
                  }

                  int all = 0;
                  int got = 0;
                  for (int x = (int)Math.floor(b[0]); x < b[2]; x++) {
                     for (int z = (int)Math.floor(b[1]); z < b[3]; z++) {
                        // (The lot's open ground: inside it, off its path border, outside the walls' 1-block edge, off the way in.)
                        if (!Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, plot.outline()) < 2.0
                           || Prebuilt.nearBase(e, t.rotation(), t.x(), t.z(), x, z, ChunkLayout.MILL_APRON) || path.contains(key(x, z)) || real.water(x, z)) {
                           continue;
                        }

                        ChunkWork.Column c = cols.get(key(x, z));
                        if (c == null) {
                           continue;
                        }

                        all++;
                        if (c.top() == Material.FARMLAND || crop.contains(key(x, z)) || c.top() == Material.FILL) {
                           got++;
                        }
                     }
                  }

                  if (all >= 40) {
                     sown[pass] += (double)got / all;
                     total[pass] += all;
                     mills[pass]++;
                     out.append(String.format("%s %s %d %s: mill %s, %d of %d columns sown (%.2f)%n", tier.id, cs[1], cs[2], pass == 1 ? "after " : "before", e.id(), got, all,
                        (double)got / all));
                  }
               }
            } finally {
               ChunkLayout.MILL_SOWN.set(true);
            }
         }
      }

      out.append(String.format("before: %d mills, mean sown share %.2f; after: %d mills, mean %.2f%n", mills[0], sown[0] / Math.max(1, mills[0]), mills[1],
         sown[1] / Math.max(1, mills[1])));
      System.out.println(out);
      java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/claude"));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build/claude/windmill-lot-sown.txt"), out.toString());
      assertTrue(mills[1] > 0, "no windmill measured");
      assertTrue(sown[1] / mills[1] >= 0.8, "a mill's open ground is mostly grass: sown share " + sown[1] / mills[1]);
      assertTrue(sown[1] / mills[1] > sown[0] / Math.max(1, mills[0]) + 0.1, "no more sown than before");
   }
}
