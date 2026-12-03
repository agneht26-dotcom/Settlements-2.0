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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every lot of Gemini's pillager buildings gets its template in every climate (cold, temperate, hot each have their own
 * trimmed sizes and doors), on plains and hills, several seeds a tier (2026-11-04, after the merge). A bench (84 sites
 * on the cap's threads, too big for the suite): `./gradlew :core:castleBench --tests "*PillagerClimateSweepTest"`.
 */
@Tag("bench")
class PillagerClimateSweepTest {
   @Test
   void everyLotGetsItsTemplateInEveryClimate() throws Exception {
      List<Object[]> cases = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.SCOUT_CAMP, Tier.OUTPOST, Tier.WAR_CAMP, Tier.FORTRESS, Tier.CITADEL}) {
         for (Style.Climate climate : Style.Climate.values()) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
               for (int seed = 3; seed <= (tier == Tier.CITADEL ? 4 : 5); seed++) {
                  cases.add(new Object[]{tier, climate, kind, seed});
               }
            }
         }
      }

      Map<String, String> missing = new ConcurrentHashMap<>();
      Map<String, Integer> lotsBy = new ConcurrentHashMap<>();
      // (On the processors the JVM sees: the user's cap, 4 since 2026-11-29; it was 14.)
      new java.util.concurrent.ForkJoinPool(Runtime.getRuntime().availableProcessors()).submit(() -> cases.parallelStream().forEach(c -> {
         Tier tier = (Tier)c[0];
         Style.Climate climate = (Style.Climate)c[1];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)c[2];
         int seed = (int)c[3];
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land()).withStyle(new Style(climate, 0));
         Map<String, Integer> lots = new TreeMap<>();
         for (CityPlan.Plot p : build.plan.plots()) {
            if (p.landmark() != null && p.landmark().startsWith("pillager_")) {
               lots.merge(p.landmark(), 1, Integer::sum);
            }
         }

         // (The spiked gatehouses stand on the palisade's gates, not on lots (GateHouses, since 2026-11-04): each gate one,
         // counted as one wanted. Counted as templates without lots they made negative counts, 2026-11-29, the user's
         // pick "Fix both", docs/picks/pillager-sweep-2026-11-29.json.)
         for (GateHouses.House h : GateHouses.of(build.plan)) {
            lots.merge(h.kind(), 1, Integer::sum);
         }

         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         java.util.Set<String> placed = new java.util.HashSet<>();
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Template t : build.chunk(cx, cz, real).templates) {
                  if (t.prebuilt() && t.id().contains(":pillager_")) {
                     placed.add(t.id() + " " + t.x() + " " + t.y() + " " + t.z());
                  }
               }
            }
         }

         Map<String, Integer> unset = new TreeMap<>(lots);
         for (String t : placed) {
            unset.merge(t.split(" ")[0].replaceAll("^.*:", "").replaceAll("_(cold|hot|normal)$", ""), -1, Integer::sum);
         }

         unset.values().removeIf(v -> v == 0);
         String key = tier + " " + climate + " " + kind + " " + seed;
         lotsBy.put(key, lots.values().stream().mapToInt(Integer::intValue).sum());
         if (!unset.isEmpty()) {
            missing.put(key, unset.toString());
            // Each lot of a kind left without its template: its box, corners and first side's angle, and where that kind's
            // templates were set.
            StringBuilder why = new StringBuilder();
            for (String l : unset.keySet()) {
               for (CityPlan.Plot p : build.plan.plots()) {
                  if (l.equals(p.landmark())) {
                     double[] box = Shapes.box(p.outline());
                     double[] a = p.outline().get(0);
                     double[] e = p.outline().get(1);
                     why.append(String.format(" %s lot at %.0f,%.0f box %.1f x %.1f, %d corners, side %.1f deg;", l, (box[0] + box[2]) / 2.0,
                        (box[1] + box[3]) / 2.0, box[2] - box[0], box[3] - box[1], p.outline().size(), Math.toDegrees(Math.atan2(e[1] - a[1], e[0] - a[0]))));
                  }
               }

               for (String t : placed) {
                  if (t.split(" ")[0].contains(l)) {
                     why.append(" set ").append(t).append(";");
                  }
               }
            }

            System.out.println("PillagerClimateSweepTest: " + key + ":" + why);
         }
      })).get();

      System.out.println("PillagerClimateSweepTest: " + cases.size() + " sites, " + lotsBy.values().stream().mapToInt(Integer::intValue).sum()
         + " Gemini lots; without their template: " + new TreeMap<>(missing));
      assertTrue(missing.isEmpty(), "lots without their template: " + new TreeMap<>(missing));
   }

   /** A probe (not a guard): the sites of each tier in a world of the game's size (radius 8192). */
   @Test
   void outpostsInAWholeWorld() {
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         SyntheticTerrain land = new SyntheticTerrain(kind, 7, 8400.0);
         Atlas.Options o = new Atlas.Options();
         o.half = 8192.0;
         Atlas atlas = Atlas.plan(land, 42L, o);
         Map<Tier, Integer> kinds = new TreeMap<>();
         for (Atlas.Site c : atlas.sites) {
            kinds.merge(c.tier(), 1, Integer::sum);
         }

         System.out.println("PillagerClimateSweepTest: a whole " + kind + " world's sites by tier: " + kinds);
      }
   }
}
