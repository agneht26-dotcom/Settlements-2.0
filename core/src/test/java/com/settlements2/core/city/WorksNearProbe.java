/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;

/**
 * 1a.18's small public works (well, latrine, midden, washhouse, pavilion, stable): how many stand with no house within
 * 24 blocks, and how many pairs of a kind stand under 48 apart. A probe (`gradlew :core:castleBench --tests
 * "*WorksNearProbe" -Ps2.dump=works`).
 */
class WorksNearProbe {
   private static final Set<String> WORKS = Set.of("well", "latrine", "midden", "washhouse", "village_pavilion", "stable");

   @Test
   @Tag("bench")
   void works() {
      if (!"works".equals(System.getProperty("s2.dump"))) {
         return;
      }

      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.MARKET_TOWN, Tier.TOWN}) {
         int works = 0;
         int lonely = 0;
         int close = 0;
         StringBuilder far = new StringBuilder();
         java.util.Map<String, Integer> uses = new java.util.TreeMap<>();
         for (String kind : new String[]{"PLAINS", "HILLS"}) {
            for (int seed = 1; seed <= 6; seed++) {
               CityPlan plan = SettlementPlanner.builtIn().plan(new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(kind), seed, 1000.0), 0, 0, tier, seed).blocks();
               List<Geometry> houses = new ArrayList<>();
               List<CityPlan.Plot> set = new ArrayList<>();
               for (CityPlan.Plot p : plan.plots()) {
                  uses.merge(p.use() + (p.footprint() == null ? "" : "+f"), 1, Integer::sum);
                  if ((Set.of("house", "shop", "workshop").contains(p.use()) || "farmer".equals(p.landmark()) || "shepherd".equals(p.landmark())) && (p.footprint() != null && p.footprint().size() >= 3 || p.outline() != null && p.outline().size() >= 3)) {
                     houses.add(shape(p.footprint() != null && p.footprint().size() >= 3 ? p.footprint() : p.outline()));
                  } else if ("landmark".equals(p.use()) && WORKS.contains(p.landmark())) {
                     set.add(p);
                  }
               }

               for (int i = 0; i < set.size(); i++) {
                  CityPlan.Plot p = set.get(i);
                  Geometry g = shape(p.footprint() != null && p.footprint().size() >= 3 ? p.footprint() : p.outline());
                  double near = Double.MAX_VALUE;
                  for (Geometry h : houses) {
                     near = Math.min(near, g.distance(h));
                  }

                  works++;
                  if (near > 24.0) {
                     lonely++;
                     far.append(' ').append(kind.charAt(0)).append(seed).append(':').append(p.landmark()).append('=').append(near == Double.MAX_VALUE ? "none" : String.valueOf((int)near));
                  }

                  for (int k = i + 1; k < set.size(); k++) {
                     CityPlan.Plot q = set.get(k);
                     if (q.landmark().equals(p.landmark()) && g.getCentroid().distance(shape(q.outline()).getCentroid()) < 48.0) {
                        close++;
                        far.append(" pair:").append(kind.charAt(0)).append(seed).append(':').append(p.landmark()).append('=').append((int)g.getCentroid().distance(shape(q.outline()).getCentroid()));
                     }
                  }
               }
            }
         }

         System.out.println("WorksNearProbe " + tier.id + ": works " + works + ", no house within 24: " + lonely + ", pairs under 48: " + close + far);
      }
   }

   private static Geometry shape(List<double[]> line) {
      Coordinate[] c = new Coordinate[line.size() + 1];
      for (int i = 0; i < line.size(); i++) {
         c[i] = new Coordinate(line.get(i)[0], line.get(i)[1]);
      }

      c[line.size()] = c[0];
      return Geo.F.createPolygon(c).buffer(0);
   }
}
