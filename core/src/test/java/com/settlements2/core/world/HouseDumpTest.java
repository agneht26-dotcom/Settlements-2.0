/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Text dumps of sample buildings, layer by layer, for looking at a building without the game (the building handout,
 * `docs/handout/README.md` §8). Runs only with the environment variable S2_DUMP set; writes
 * `core/build/house-dumps/*.txt`: a town on plains (seed 3), the first buildings of each use and storey count.
 */
class HouseDumpTest {
   @Test
   void dumpSampleBuildings() throws IOException {
      Assumptions.assumeTrue(System.getenv("S2_DUMP") != null, "set S2_DUMP to write the dumps");
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
      Path dir = Path.of("build", "house-dumps");
      Files.createDirectories(dir);
      Map<String, Integer> taken = new HashMap<>();
      Map<Long, ChunkWork> chunks = new HashMap<>();
      int written = 0;
      for (int p = 0; p < build.plan.plots().size() && written < 12; p++) {
         CityPlan.Plot plot = build.plan.plots().get(p);
         int base = build.ground.terrace(p);
         if (!Houses.builds(plot) || build.moatPlots.contains(p) || base == Integer.MIN_VALUE) {
            continue;
         }

         String kind = plot.use() + "-" + plot.storeys();
         if (taken.merge(kind, 1, Integer::sum) > 2) {
            continue;
         }

         double[] box = Shapes.box(plot.footprint());
         int x0 = (int)Math.floor(box[0]) - 2;
         int z0 = (int)Math.floor(box[1]) - 2;
         int x1 = (int)Math.ceil(box[2]) + 1;
         int z1 = (int)Math.ceil(box[3]) + 1;
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         int top = base;
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
               int fcx = cx;
               int fcz = cz;
               ChunkWork work = chunks.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), k -> build.chunk(fcx, fcz, real));
               for (ChunkWork.Block k : work.blocks) {
                  if (k.x() >= x0 && k.x() <= x1 && k.z() >= z0 && k.z() <= z1 && k.y() >= base) {
                     at.put(key(k.x(), k.y(), k.z()), k);
                     top = Math.max(top, k.y());
                  }
               }
            }
         }

         Map<String, Character> legend = new LinkedHashMap<>();
         StringBuilder out = new StringBuilder();
         out.append("Plot ").append(p).append(": ").append(plot.use()).append(", ").append(plot.storeys()).append(" storeys, ward ").append(plot.ward())
            .append(", name ").append(Houses.name(plot)).append("\nx ").append(x0).append(" to ").append(x1).append(" (left to right), z ").append(z0)
            .append(" to ").append(z1).append(" (top to bottom, north at the top); the floor at y ").append(base).append("\n");
         for (int y = base; y <= top; y++) {
            out.append("\ny ").append(y).append(" (").append(y - base).append(" over the floor)\n");
            for (int z = z0; z <= z1; z++) {
               StringBuilder row = new StringBuilder();
               for (int x = x0; x <= x1; x++) {
                  ChunkWork.Block k = at.get(key(x, y, z));
                  row.append(k == null ? '.' : letter(legend, k));
               }

               out.append(row).append('\n');
            }
         }

         out.append("\nLegend (material, shape, facing: 0 north, 1 east, 2 south, 3 west):\n");
         legend.forEach((name, c) -> out.append("  ").append(c).append("  ").append(name).append('\n'));
         Files.writeString(dir.resolve("plot-" + p + "-" + kind + ".txt"), out.toString(), StandardCharsets.UTF_8);
         written++;
      }

      System.out.println("HouseDumpTest: " + written + " buildings written to " + dir.toAbsolutePath());
   }

   private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789#$%&*+=?@^~!<>";

   private static char letter(Map<String, Character> legend, ChunkWork.Block k) {
      String name = k.material() + (k.shape() == Material.Shape.FULL ? "" : " " + k.shape()) + (k.facing() < 0 ? "" : " " + (k.facing() & 3));
      return legend.computeIfAbsent(name, n -> legend.size() < LETTERS.length() ? LETTERS.charAt(legend.size()) : '?');
   }

   private static long key(int x, int y, int z) {
      return ((long)x & 0x3ffffff) << 38 | ((long)z & 0x3ffffff) << 12 | y & 0xfff;
   }
}
