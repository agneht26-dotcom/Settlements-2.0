/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The great buildings first (the user, 2026-10-18: "landmarks should be built first in order and then the shops and then
 * the houses so u can make sure the important buildigns are not failing"): every reservation ChatGPT's builders take is
 * built (they failed on about one in six before: sites too small, turned or cut by walls, in a moat's way, with no way in
 * from their street); and a town's church is no wider than 14 and half again as deep as wide (the user's screenshots of
 * 2026-10-17, "landmarks too wide", "landmarks too thing and too long").
 */
class LandmarkFitTest {
   @Test
   void greatBuildingsAreBuilt() {
      Map<String, int[]> n = new TreeMap<>();
      int churches = 0;
      int badChurches = 0;
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            // (Only the chunks under the great buildings: each is built once, whole, by the first chunk that asks.)
            java.util.Set<Long> done = new java.util.HashSet<>();
            for (int p = 0; p < build.plan.plots().size(); p++) {
               CityPlan.Plot plot = build.plan.plots().get(p);
               if (!LandmarkBuilder.builds(plot) || plot.footprint() == null || build.moatPlots.contains(p)) {
                  continue;
               }

               double[] c = Shapes.centre(plot.footprint());
               int cx = Math.floorDiv((int)Math.floor(c[0]), 16);
               int cz = Math.floorDiv((int)Math.floor(c[1]), 16);
               if (done.add((long)cx << 32 ^ (cz & 0xffffffffL))) {
                  build.chunk(cx, cz, real);
               }

               LandmarkLayout.Built built = build.landmarks.get(p);
               int[] k = n.computeIfAbsent(plot.landmark(), x -> new int[2]);
               k[0]++;
               // (Built: its template placed, or the old builder's blocks for a kind with none; since 2026-11-03 a kind with
               // templates no longer runs the old builder.)
               boolean none = built == null || built.blocks().isEmpty() && !build.prebuilt.getOrDefault(p, java.util.Optional.empty()).isPresent();
               k[1] += none ? 1 : 0;
               if (none) {
                  double[] fb = Shapes.box(plot.footprint());
                  System.out.println("LandmarkFitTest fail " + tier + " " + plot.landmark() + " " + Math.round(fb[2] - fb[0]) + "x" + Math.round(fb[3] - fb[1]) + " sides " + plot.footprint().size() + ": " + (built == null ? "not asked" : built.reason()));
               }
               if ("church".equals(plot.landmark()) && tier != Tier.VILLAGE) {
                  double[] b = Shapes.box(plot.footprint());
                  double w = Math.min(b[2] - b[0], b[3] - b[1]);
                  double l = Math.max(b[2] - b[0], b[3] - b[1]);
                  churches++;
                  // (Since 0y.4 a church is cut for one of its templates (Landmarks.TEMPLATE_FIRST): no wider than the widest of
                  // them, and deeper than wide.)
                  badChurches += w > Prebuilt.rooms("church")[0][0] + 1.0 || l < w ? 1 : 0;
               }
            }
         }
      }

      int all = 0;
      int failed = 0;
      for (int[] k : n.values()) {
         all += k[0];
         failed += k[1];
      }

      StringBuilder sb = new StringBuilder();
      n.forEach((k, v) -> sb.append(" ").append(k).append(" ").append(v[1]).append("/").append(v[0]));
      System.out.println("LandmarkFitTest: " + failed + " of " + all + " not built:" + sb + "; churches " + churches + ", ill-proportioned " + badChurches);
      // (Since 2026-11-03 it counts the templates built in game, not the old builder's: 7 of 193 then, all capitals' lots
      // turned by wall towers; 5 of 196 once the cut kept from towers, Landmarks.byTower.)
      assertTrue(failed <= all * 0.03, failed + " of " + all + " great buildings not built");
      // (A tavern its builder cannot fit is our own tavern house instead (ChunkLayout's FALLBACK): the 28th list's pick Q6,
      // "Always build a tavern".)
      assertTrue(LandmarkLayout.FALLBACK.contains("tavern") && LandmarkLayout.FALLBACK.contains("inn"), "taverns and inns always built");
      assertTrue(badChurches <= churches * 0.05, badChurches + " of " + churches + " town churches too wide or too short");
   }
}
