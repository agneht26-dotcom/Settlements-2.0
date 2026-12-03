/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Barnacles by the sea (0k.22, the user's pick "tide band + fans"): towns and cities on a coast, seeds 1 and 2, their
 * walls' and docks' chunks built. The tide's band (Material.TIDE) and the barnacles (Material.BARNACLE) are there; every
 * barnacle hangs on a block, over the sea's open water, at its top water block (waterlogged) or one or two above it,
 * alone in its place. Towns
 * by a river or a lake get none. `core/build/barnacles.txt`.
 */
class BarnacleTest {
   @Test
   void barnaclesOnlyBySea() throws Exception {
      int tide = 0;
      int fans = 0;
      int bad = 0;
      int inland = 0;
      StringBuilder report = new StringBuilder();
      // (Islands left out: their towns' walls stand back from the shore and they have no docks.)
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE};
      for (SyntheticTerrain.Kind kind : kinds) {
         boolean sea = kind == SyntheticTerrain.Kind.COAST;
         for (Tier tier : sea ? new Tier[]{Tier.TOWN, Tier.CITY} : new Tier[]{Tier.TOWN}) {
            for (int seed = 1; seed <= (sea ? 2 : 1); seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = CastleTemplateTest.real(terrain);
               Set<Long> chunks = new HashSet<>();
               for (CityPlan.Wall w : build.plan.walls()) {
                  for (int i = 0; i + 1 < w.line().size(); i++) {
                     double[] a = w.line().get(i);
                     double[] b = w.line().get(i + 1);
                     int n = (int)Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / 8.0);
                     for (int k = 0; k <= n; k++) {
                        double x = a[0] + (b[0] - a[0]) * k / Math.max(1, n);
                        double z = a[1] + (b[1] - a[1]) * k / Math.max(1, n);
                        chunks.add(((long)Math.floorDiv((int)x, 16) << 32) | (Math.floorDiv((int)z, 16) & 0xffffffffL));
                     }
                  }
               }

               for (WallLayout.Dock d : build.walls.docks) {
                  chunks.add(((long)Math.floorDiv((int)Math.floor(d.x()), 16) << 32) | (Math.floorDiv((int)Math.floor(d.z()), 16) & 0xffffffffL));
               }

               int t = 0;
               int f = 0;
               for (long c : chunks) {
                  ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
                  Map<Long, Material> at = new HashMap<>();
                  Map<Long, Integer> count = new HashMap<>();
                  for (ChunkWork.Block b : work.blocks) {
                     if (b.material() != Material.AIR && b.material() != Material.WATER) {
                        at.put(key3(b.x(), b.y(), b.z()), b.material());
                        count.merge(key3(b.x(), b.y(), b.z()), 1, Integer::sum);
                     }
                  }

                  for (ChunkWork.Block b : work.blocks) {
                     t += b.material() == Material.TIDE ? 1 : 0;
                     if (b.material() != Material.BARNACLE) {
                        continue;
                     }

                     f++;
                     int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                     int[] w = ways[b.facing() & 3];
                     Material behind = at.get(key3(b.x() - w[0], b.y(), b.z() - w[1]));
                     int top = build.seaTop(b.x(), b.z());
                     boolean ok = behind != null && behind != Material.BARNACLE && real.water(b.x(), b.z()) && !real.river(b.x(), b.z())
                        && b.y() >= top && b.y() <= top + 2
                        && (b.y() == top) == ((b.facing() & Material.BARNACLE_WET) != 0) && count.get(key3(b.x(), b.y(), b.z())) == 1;
                     if (!ok) {
                        bad++;
                        if (report.length() < 2000) {
                           report.append(String.format("  %s %s %d: barnacle at %d %d %d (on %s, sea top %d)%n", kind, tier.id, seed, b.x(), b.y(), b.z(), behind, top));
                        }
                     }
                  }
               }

               tide += sea ? t : 0;
               fans += sea ? f : 0;
               inland += sea ? 0 : t + f;
               report.append(String.format("  %s %s %d: %d chunks, %d sea cells, %d docks, %d tide blocks, %d barnacles%n", kind, tier.id, seed, chunks.size(), build.sea.size(),
                  build.walls.docks.size(), t, f));
            }
         }
      }

      report.insert(0, String.format("by the sea %d tide blocks, %d barnacles, %d misplaced; by rivers and lakes %d%n", tide, fans, bad, inland));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "barnacles.txt"), report);
      System.out.print(report);
      assertTrue(tide > 0 && fans > 0 && bad == 0 && inland == 0, report.toString());
   }

   private static long key3(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }
}
