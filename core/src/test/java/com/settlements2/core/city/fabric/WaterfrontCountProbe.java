/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.26 check: how many waterside landmarks (Landmarks.WATER_ROOM: shipyards, harbour buildings and the
 * rest) the towns and cities by water get, by kind, outside their walls and in all; printed, to compare before and after
 * the wetland reading.
 */
class WaterfrontCountProbe {
   @Test
   void watersideLandmarks() {
      Map<String, int[]> byKind = new TreeMap<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
            for (int seed = 1; seed <= 2; seed++) {
               CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, tier, seed).blocks();
               for (CityPlan.Plot p : plan.plots()) {
                  if (p.landmark() != null && Landmarks.WATER_ROOM.containsKey(p.landmark())) {
                     int[] k = byKind.computeIfAbsent(p.landmark(), x -> new int[2]);
                     k[0]++;
                     k[1] += "countryside".equals(p.ward()) || "farm".equals(p.ward()) ? 1 : 0;
                  }
               }
            }
         }
      }

      int[] all = new int[2];
      byKind.forEach((kind, k) -> {
         all[0] += k[0];
         all[1] += k[1];
         System.out.printf("WaterfrontCountProbe: %-16s %3d (%d outside)%n", kind, k[0], k[1]);
      });
      System.out.println("WaterfrontCountProbe: all " + all[0] + " (" + all[1] + " outside)");
      try {
         StringBuilder s = new StringBuilder();
         byKind.forEach((kind, k) -> s.append(kind).append(' ').append(k[0]).append(" (").append(k[1]).append(" outside)\n"));
         s.append("all ").append(all[0]).append(" (").append(all[1]).append(" outside)\n");
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "waterfront-" + System.getProperty("s2.tag", "now") + ".txt"), s);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
      assertTrue(all[0] > 0);
   }
}
