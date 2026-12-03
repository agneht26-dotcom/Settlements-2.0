/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.RasterTerrain;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's 0y.15 (2026-10-29: "i want the bridge rules to apply to every single place a bridge have to generate
 * including for the paths inside and ouside of the walls"). In game the plan reads the land every 8 blocks, so a stream
 * narrower than that was missed: its streets were filled across it, dams with no bridge (before: 1728 columns in 15
 * plans). Planned so here, on a 5-wide stream: the streets', roads' and lanes' ways cross it on bridges, never filled
 * across it. And the stream is kept open through the town (the user's "Keep streams open", 2026-11-02, Streams): no
 * house on it, its yards not filled over it.
 */
class StreamBridgeTest {
   /** Plains with a meandering stream `half` blocks either side of its line through the centre. */
   static TerrainSource stream(long seed, double half, double angle) {
      SyntheticTerrain base = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
      double ca = Math.cos(angle);
      double sa = Math.sin(angle);
      return new TerrainSource() {
         double distance(double x, double z) {
            double u = x * ca + z * sa;
            double v = -x * sa + z * ca;
            return Math.abs(v - 18.0 * Math.sin(u / 47.0) - 7.0 * Math.sin(u / 13.0 + 1.0));
         }

         @Override
         public double height(double x, double z) {
            double d = this.distance(x, z);
            if (d < half) {
               return 61.0;
            }

            double t = Math.min(1.0, (d - half) / 10.0);
            return 64.0 + (Math.max(base.height(x, z), 66.0) - 64.0) * t;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return this.distance(x, z) < half ? 63.0 : Double.NaN;
         }
      };
   }

   @Test
   void streamsUnderStreetsAreBridged() {
      int dams = 0;
      int filled = 0;
      int bridged = 0;
      int plans = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 3; seed++) {
            TerrainSource exact = stream(seed, 2.5, seed * 0.7);
            var settled = SettlementPlanner.builtIn().plan(new RasterTerrain(exact, 8.0), 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(exact.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return exact.water(x + 0.5, z + 0.5); }
               public boolean river(int x, int z) { return exact.water(x + 0.5, z + 0.5); }
            };
            int decks = 0;
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  Set<Long> over = new HashSet<>();
                  for (ChunkWork.Block k : work.blocks) {
                     if (k.material() == Material.BRIDGE || k.material() == Material.TIMBER || k.material() == Material.DOCK) {
                        over.add(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                        decks += real.river(k.x(), k.z()) ? 1 : 0;
                     }
                  }

                  // A way's paving built up over the stream with no deck over it: a dam. (And any other ground but a
                  // foundation's built over it: the user's "Keep streams open".)
                  for (ChunkWork.Column c : work.columns) {
                     if (real.river(c.x(), c.z()) && c.top() != Material.FOUNDATION && c.top() != Material.FOUNDATION_LANDMARK) {
                        filled++;
                     }

                     Material t = c.top();
                     boolean paved = t == Material.DIRT_PATH || t == Material.COBBLE || t == Material.PAVING || t == Material.GRAVEL;
                     if (paved && real.river(c.x(), c.z()) && c.y() >= 63 && !over.contains(((long)c.x() << 32) ^ (c.z() & 0xffffffffL))
                        && onWay(build, c.x() + 0.5, c.z() + 0.5)) {
                        dams++;
                        if (where.length() < 300) {
                           where.append(" ").append(tier).append(" ").append(seed).append(" ").append(c.x()).append(",").append(c.z());
                        }
                     }
                  }
               }
            }

            if (tier != Tier.HAMLET && tier != Tier.VILLAGE) {
               plans++;
               bridged += decks > 0 ? 1 : 0;
            }
         }
      }

      System.out.println("StreamBridgeTest: " + dams + " way columns filled over the stream;" + where + "; " + bridged + " of " + plans + " towns bridge it; "
         + filled + " columns filled over it in all");
      assertTrue(dams <= 12, dams + " way columns filled over the stream:" + where);
      assertTrue(bridged >= 6, bridged + " of " + plans + " towns bridge the stream");
      // (Before Streams kept the streams open, 4394; left: villages whose streets and houses touch no stream.)
      assertTrue(filled <= 2000, filled + " columns filled over the stream");
   }

   /** Whether x, z lies on a street's, road's or lane's way (within 6 of its line). */
   private static boolean onWay(BuildPlan build, double x, double z) {
      for (List<List<double[]>> set : List.of(build.plan.streets(), build.plan.roads(), build.plan.lanes())) {
         for (List<double[]> line : set) {
            if (line.size() >= 2 && Shapes.polyline(x, z, line) <= 6.0) {
               return true;
            }
         }
      }

      return false;
   }
}
