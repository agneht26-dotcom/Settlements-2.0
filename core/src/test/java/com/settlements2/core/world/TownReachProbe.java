/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 1m.69 (the user's named screenshot of 2026-11-20, "missing walls and structures on a settlement": a market town's east
 * end past the land it shares with a village, its ward's lots dropped and its wall never built): how far each tier's town
 * stands from its site, its walls and towers and its lots that are not fields, on every kind of land, seeds 1 to
 * s2.seeds; against its core (Territory.CORE of its land) and that less CityPlan.CLIP_MARGIN. `castleBench
 * -Ps2.bench=reach[,tiers]`.
 */
@Tag("bench")
class TownReachProbe {
   private static final Set<String> FIELDS = Set.of("field", "orchard", "pasture", "vineyard");

   @Test
   void reach() throws Exception {
      String bench = System.getProperty("s2.bench", "");
      if (!bench.startsWith("reach")) {
         return;
      }

      String[] parts = bench.split(",");
      List<Tier> tiers = new ArrayList<>();
      for (int i = 1; i < parts.length; i++) {
         tiers.add(Tier.byId(parts[i]));
      }

      if (tiers.isEmpty()) {
         tiers = List.of(Tier.HAMLET, Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN);
      }

      int seeds = Integer.getInteger("s2.seeds", 3);
      ExecutorService pool = Executors.newFixedThreadPool(12);
      List<Future<String>> lines = new ArrayList<>();
      for (Tier tier : tiers) {
         for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
            for (int seed = 1; seed <= seeds; seed++) {
               final int s = seed;
               lines.add(pool.submit(() -> measure(tier, kind, s)));
            }
         }
      }

      for (Future<String> f : lines) {
         System.out.println("TownReachProbe: " + f.get());
      }

      pool.shutdown();
   }

   private static String measure(Tier tier, SyntheticTerrain.Kind kind, int seed) {
      double land = tier.reach * tier.landFactor();
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, land * 1.5);
      CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
      double wall = 0.0;
      for (CityPlan.Wall w : plan.walls()) {
         for (double[] p : w.line()) {
            wall = Math.max(wall, Math.hypot(p[0], p[1]));
         }

         for (double[] p : w.towers()) {
            wall = Math.max(wall, Math.hypot(p[0], p[1]));
         }
      }

      double lots = 0.0;
      for (CityPlan.Plot p : plan.plots()) {
         if (FIELDS.contains(p.use())) {
            continue;
         }

         for (double[] q : p.outline()) {
            lots = Math.max(lots, Math.hypot(q[0], q[1]));
         }
      }

      double core = land * com.settlements2.core.city.Territory.CORE;
      return String.format("%s %s %d: walls %.0f lots %.0f; core %.0f, less the margin %.0f%s", tier.id, kind, seed, wall, lots, core,
         core - CityPlan.CLIP_MARGIN, Math.max(wall, lots) > core - CityPlan.CLIP_MARGIN ? "  PAST" : "");
   }
}
