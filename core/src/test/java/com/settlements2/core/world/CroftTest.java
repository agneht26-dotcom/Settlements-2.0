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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1m.24 (the user's pick of 2026-11-19, "let the rest be used for the farm fields"): a market town's house lots by its
 * fields have their spare ground ploughed and sown (ChunkLayout.croft), never on or right by the house, its front yard or
 * its door path. S2_DITCH_DUMP=1 dumps a window round the first such house for tools/claude/terrace_sample.py.
 */
class CroftTest {
   @Test
   void houseLotsByTheFieldsAreSown() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1200.0);
      var settled = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.MARKET_TOWN, 1);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
      };
      Map<Long, ChunkWork.Column> cols = new HashMap<>();
      List<ChunkWork.Block> blocks = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               cols.put(key(c.x(), c.z()), c);
            }

            blocks.addAll(work.blocks);
         }
      }

      int sown = 0;
      int houses = 0;
      List<String> bad = new ArrayList<>();
      int[] first = null;
      for (CityPlan.Plot p : build.plan.plots()) {
         if (p.footprint() == null || !(p.landmark() == null ? ChunkLayout.CROFT_USES.contains(p.use()) : ChunkLayout.CROFT_LANDMARKS.contains(p.landmark()))) {
            continue;
         }

         double[] box = Shapes.box(p.outline());
         int here = 0;
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               ChunkWork.Column c = cols.get(key(x, z));
               if (c == null || c.top() != Material.FARMLAND || !Shapes.inside(p.outline(), x + 0.5, z + 0.5)) {
                  continue;
               }

               here++;
               // (A farmstead keeps FARM_YARD off the template it got, not off the footprint cut for its biggest form: 1m.79,
               // FarmsteadFieldsTest.)
               if (!(p.landmark() != null && ChunkLayout.FARM_YARDS.contains(p.landmark())) && Shapes.edge(x + 0.5, z + 0.5, p.footprint()) < ChunkLayout.CROFT_HOUSE - 0.01) {
                  bad.add("by the house " + x + " " + z);
               }
            }
         }

         if (here > 0) {
            houses++;
            sown += here;
            if (first == null) {
               first = new int[]{(int)Math.round((box[0] + box[2]) / 2), (int)Math.round((box[1] + box[3]) / 2)};
            }
         }
      }

      System.out.println("CroftTest: " + houses + " lots by the fields sown, " + sown + " blocks");
      if (first != null && "1".equals(System.getenv("S2_DITCH_DUMP"))) {
         dump("croft-market_town-plains-1", first, cols, blocks);
      }

      assertTrue(houses >= 3 && sown >= 100, houses + " lots, " + sown + " blocks sown");
      assertTrue(bad.isEmpty(), "crops by a house: " + bad.subList(0, Math.min(10, bad.size())));
   }

   private static void dump(String name, int[] at, Map<Long, ChunkWork.Column> cols, List<ChunkWork.Block> all) {
      ChunkWork.Column w = cols.get(key(at[0], at[1]));
      StringBuilder s = new StringBuilder("# sample " + at[0] + " " + (w == null ? 64 : w.y()) + " " + at[1] + "\n");
      for (ChunkWork.Column c : cols.values()) {
         if (Math.abs(c.x() - at[0]) <= 16 && Math.abs(c.z() - at[1]) <= 16) {
            s.append("C ").append(c.x()).append(' ').append(c.y()).append(' ').append(c.z()).append(' ').append(c.top()).append('\n');
         }
      }

      for (ChunkWork.Block k : all) {
         if (Math.abs(k.x() - at[0]) <= 16 && Math.abs(k.z() - at[1]) <= 16) {
            s.append("B ").append(k.x()).append(' ').append(k.y()).append(' ').append(k.z()).append(' ').append(k.material()).append(' ').append(k.shape())
               .append(' ').append(k.facing()).append('\n');
         }
      }

      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "terrace-samples"));
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "terrace-samples", name + ".txt"), s.toString());
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
