/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.16 (the user's game log of 2026-11-26: "319 roads between 351 settlements planned ...; 7 not found", New
 * World (109) 3, no reason given). The search ends only two ways with no route: SHUT (no way out of an end within its box,
 * even across wide water: an end closed in) or CAPPED (it opened its cap of states). Across a long stretch of sea it is
 * capped: each block of water costs a bridge's, so the search opens all the land round before it crosses. The 8192 test
 * worlds lose no road; the 4096 one of seed 7 with its land lowered 10 blocks (more sea, islands, as FreeTerraForged's
 * coasts) lost a lane 3090 blocks across the sea, capped, though a way was there (since the atlas's sea rule of 2026-11-29
 * seed 7 loses none: seed 8 now, a royal road and a lane 3707 and 3628 blocks apart across the sea). With RoadPlan.ROUGH_ON such a road is
 * searched again on rough cells (Route.rough) and found, crossing the sea, so RoadMerge ends it at each shore (6e) as a
 * road that found no way round; the roads not found are counted by why for the log.
 */
class RoadLostTest {
   @Test
   void roadsCappedAcrossTheSeaAreFoundRoughly() {
      Wet land = new Wet(new SyntheticWorld(8L), 10.0);
      Atlas.Options o = new Atlas.Options();
      o.half = 4096.0;
      Atlas atlas = Atlas.plan(land, 8L, o);
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      int[][] count = new int[2][5];
      StringBuilder out = new StringBuilder("RoadLostTest: wet 4096 world of seed 8, " + atlas.sites.size() + " sites, " + n.roads.size() + " roads:");
      RoadPlan now = null;
      for (int k = 0; k < 2; k++) {
         RoadPlan.ROUGH_ON.set(k == 1);
         RoadPlan plan;
         long t0 = System.nanoTime();
         try {
            plan = RoadPlan.route(atlas, n, land, 3);
         } finally {
            RoadPlan.ROUGH_ON.remove();
         }

         long ms = (System.nanoTime() - t0) / 1_000_000L;
         out.append(k == 0 ? "\n  before" : "\n  now").append(" (routed in ").append(ms).append(" ms):");
         for (RoadPlan.Trunk t : plan.trunks) {
            if (t.line == null) {
               count[k][0]++;
               count[k][t.lost == Route.SHUT ? 1 : t.lost == Route.CAPPED ? 2 : 3]++;
               out.append("\n    not found: road ").append(t.road).append(' ').append(t.cls).append(" from ").append(Math.round(t.from[0])).append(", ")
                  .append(Math.round(t.from[1])).append(" to ").append(Math.round(t.to[0])).append(", ").append(Math.round(t.to[1])).append(", ")
                  .append(Math.round(Math.hypot(t.to[0] - t.from[0], t.to[1] - t.from[1]))).append(" apart, widest water on the way ").append(widest(land, t.from, t.to))
                  .append(": ").append(t.lost == Route.SHUT ? "an end shut in" : t.lost == Route.CAPPED ? "the search gave up at its cap" : "other");
            } else if (t.rough) {
               count[k][4]++;
               out.append("\n    found roughly: road ").append(t.road).append(' ').append(t.cls).append(", ").append(Math.round(t.line.length())).append(" blocks, ")
                  .append(t.across ? "across wide water" : "round it").append(", in ").append(t.nanos / 1_000_000L).append(" ms");
            }
         }

         now = plan;
      }

      // The roads found roughly across the sea: RoadMerge ends them at each shore (WideWater), no road laid on the sea.
      List<RoadLine> lines = new ArrayList<>();
      for (RoadPlan.Trunk t : now.trunks) {
         if (t.rough) {
            lines.add(t.line);
         }
      }

      List<RoadLine> cut = WideWater.cut(lines, land);
      int wet = 0;
      for (RoadLine l : cut) {
         int run = 0;
         for (int i = 0; i < l.size(); i++) {
            run = l.flag[i] != Profile.WATER && land.water(l.x[i], l.z[i]) ? run + 1 : 0;
            wet = Math.max(wet, run);
         }
      }

      out.append("\n  not found: before ").append(count[0][0]).append(" (shut in ").append(count[0][1]).append(", capped ").append(count[0][2]).append(", other ")
         .append(count[0][3]).append("), now ").append(count[1][0]).append(" (shut in ").append(count[1][1]).append(", capped ").append(count[1][2]).append(", other ")
         .append(count[1][3]).append("); found roughly now ").append(count[1][4]).append(", ended at the shores in ").append(cut.size()).append(" pieces, the widest water left on one ")
         .append(wet);
      System.out.println(out);
      assertTrue(count[0][2] > 0, "a road capped across the sea in the wet world, as before");
      // (The roads shut in may be found now: a junction on a road found roughly moves onto its line, out of the shut-in spot;
      // on the coast-and-rivers atlas, two lanes ending at road 1's junctions were. None newly shut in.)
      assertTrue(count[1][1] <= count[0][1], "a road newly shut in");
      assertEquals(0, count[1][2], "roads given up at the cap");
      assertEquals(count[0][2], count[1][4], "each capped road found roughly");
      assertTrue(wet <= Profile.BAY_SPAN, "a rough road laid on the sea: " + wet);
   }

   /** The longest run of water (blocks, every 4) on the straight way between two points. */
   private static int widest(TerrainSource land, double[] a, double[] b) {
      double d = Math.hypot(b[0] - a[0], b[1] - a[1]);
      int run = 0;
      int most = 0;
      for (double s = 0.0; s <= d; s += 4.0) {
         double f = d < 1e-9 ? 0.0 : s / d;
         run = land.water(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f) ? run + 4 : 0;
         most = Math.max(most, run);
      }

      return most;
   }

   /** SyntheticWorld's land lowered `drop` blocks: more sea, and islands. */
   record Wet(SyntheticWorld land, double drop) implements TerrainSource {
      @Override
      public double height(double x, double z) {
         return this.land.height(x, z) - this.drop;
      }

      @Override
      public int seaLevel() {
         return this.land.seaLevel();
      }

      @Override
      public double waterSurface(double x, double z) {
         return this.height(x, z) < this.seaLevel() ? this.seaLevel() : Double.NaN;
      }

      @Override
      public boolean ocean(double x, double z) {
         return this.height(x, z) < this.seaLevel() - 6.0;
      }
   }
}
