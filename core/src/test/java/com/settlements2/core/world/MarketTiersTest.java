/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The steep market in tiers (MarketTiers, the user's pick of 2026-11-29, "Let the market step"; docs/picks/
 * steep-market-2026-11-29.json): RoughLandTest's steep town's market, between an inn at 101 and a guardhouse at 121, is cut
 * into tiers, each at most APART from the next and from every held lot it touches, each tier's lot at its tier's height;
 * between each two a flight three stairs wide rising a block a row from the lower tier to the upper, laid by the chunks
 * as stairs on columns a block under them.
 */
class MarketTiersTest {
   @Test
   void steepMarketSteps() {
      TerrainSource steep = new TerrainSource() {
         public double height(double x, double z) {
            double r = Math.hypot(x - 260.0, z - 60.0);
            return 70.0 + 250.0 * Math.exp(-(r / 260.0) * (r / 260.0)) + 4.0 * Math.sin(x / 17.0) * Math.cos(z / 23.0);
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return Double.NaN;
         }
      };
      var settled = SettlementPlanner.builtIn().plan(steep, 0, 0, Tier.TOWN, 3);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      Set<MarketTiers.Market> markets = new LinkedHashSet<>(build.marketTiers.values());
      assertFalse(markets.isEmpty(), "the steep town's market is cut into tiers");
      List<CityPlan.Plot> plots = build.plan.plots();
      RealGround real = CastleTemplateTest.real(steep);
      for (MarketTiers.Market m : markets) {
         assertTrue(m.tiers.length >= 2 && m.tiers.length <= MarketTiers.MAX_TIERS, "tiers " + m.tiers.length);
         assertEquals(m.tiers.length - 1, m.flights.size(), "a flight between each two tiers");
         for (int k = 0; k < m.tiers.length; k++) {
            assertEquals(m.levels[k], build.ground.terrace(m.tiers[k]), "tier " + k + "'s lot at its height");
            if (k > 0) {
               int rise = m.levels[k] - m.levels[k - 1];
               assertTrue(rise > 0 && rise <= MarketTiers.APART, "tier " + k + " rises " + rise);
            }

            // Every held lot it touches within APART of it.
            List<double[]> tier = plots.get(m.tiers[k]).outline();
            for (int o = 0; o < plots.size(); o++) {
               CityPlan.Plot h = plots.get(o);
               if (!GroundPlan.held(h) || "market".equals(h.landmark()) || build.ground.terrace(o) == Integer.MIN_VALUE || h.outline() == null || h.outline().size() < 3) {
                  continue;
               }

               boolean near = false;
               for (double[] v : tier) {
                  near |= Shapes.edge(v[0], v[1], h.outline()) < MarketTiers.NEAR;
               }

               for (double[] v : h.outline()) {
                  near |= Shapes.edge(v[0], v[1], tier) < MarketTiers.NEAR;
               }

               if (near) {
                  int d = Math.abs(build.ground.terrace(o) - m.levels[k]);
                  assertTrue(d <= MarketTiers.APART, "tier " + k + " at " + m.levels[k] + " beside " + h.landmark() + " at " + build.ground.terrace(o));
               }
            }
         }

         // Each flight: three stairs a row, a block higher each row, from a block over the lower tier to the upper's height,
         // set by the chunks as stairs on a column a block under each.
         for (int i = 0; i < m.flights.size(); i++) {
            MarketTiers.Flight f = m.flights.get(i);
            int low = m.levels[i];
            int high = m.levels[i + 1];
            TreeMap<Integer, Integer> perY = new TreeMap<>();
            for (int[] s : f.stairs()) {
               perY.merge(s[2], 1, Integer::sum);
            }

            assertEquals(high - low, perY.size(), "flight " + i + " rows");
            assertEquals(low + 1, perY.firstKey(), "flight " + i + "'s first stair a block over the lower tier");
            assertEquals(high, perY.lastKey(), "flight " + i + "'s last stair at the upper tier's height");
            for (int n : perY.values()) {
               assertEquals(MarketTiers.WIDE, n, "flight " + i + " three stairs wide");
            }

            Map<Long, Integer> tops = new HashMap<>();
            Map<Long, List<ChunkWork.Block>> set = new HashMap<>();
            Set<Long> chunks = new LinkedHashSet<>();
            for (int[] s : f.stairs()) {
               chunks.add(MarketTiers.key(Math.floorDiv(s[0], 16), Math.floorDiv(s[1], 16)));
            }

            for (long c : chunks) {
               ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
               for (ChunkWork.Column col : work.columns) {
                  tops.put(MarketTiers.key(col.x(), col.z()), col.y());
               }

               for (ChunkWork.Block b : work.blocks) {
                  set.computeIfAbsent(MarketTiers.key(b.x(), b.z()), q -> new ArrayList<>()).add(b);
               }
            }

            for (int[] s : f.stairs()) {
               long at = MarketTiers.key(s[0], s[1]);
               assertEquals(s[2] - 1, tops.get(at), "the column under the stair at " + s[0] + " " + s[1]);
               boolean stair = false;
               for (ChunkWork.Block b : set.getOrDefault(at, List.of())) {
                  stair |= b.y() == s[2] && b.material() == Material.STEP && b.shape() == Material.Shape.STAIRS && b.facing() == s[3];
               }

               assertTrue(stair, "a stair at " + s[0] + " " + s[2] + " " + s[1]);
            }
         }
      }
   }
}
