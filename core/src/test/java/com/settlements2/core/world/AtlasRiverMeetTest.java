/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.SiteFeatures;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.3 (the user: "dont generate any  large settlements on areas with 2 rivers at the same place"; their pick
 * "Market towns and up"): on plains with rivers that meet (three rivers along x, a stream into each every 800 blocks),
 * with Atlas.RIVER_MEETS on no market town, town, city or capital has a meeting of two rivers where its walls may come
 * (the fifth of its reach its plan may move and its biggest walled radius); with it off some do. Villages may stay. The
 * market towns and up on land with one river (straight, a bend) and on a synthetic world are counted with it off and on,
 * so a river town is not lost where one river runs.
 */
class AtlasRiverMeetTest {
   private static final int SEA = 63;
   private static final double HALF_WIDTH = 12.0;

   /** Three rivers along x, each with another meeting it every 800 blocks, those north and south by turns. */
   private static final class Rivers implements TerrainSource {
      final List<double[]> meets = new ArrayList<>();
      /** The streams: {x0, z0, x1, z1}, from where they meet a river. */
      final List<double[]> streams = new ArrayList<>();

      Rivers() {
         double[] mains = {-1200.0, 0.0, 1200.0};
         for (int m = 0; m < mains.length; m++) {
            for (int k = 0; k < 5; k++) {
               double x = -1600.0 + 800.0 * k + 260.0 * m;
               double z = main(x, mains[m]);
               this.meets.add(new double[]{x, z});
               // (Each a river 1500 blocks long, out past any town's walls, as Free TerraForged's rivers that meet come from
               // far off: a brook that rises within a town's ring is not read, Atlas.riverMeets.)
               double dz = (k + m) % 2 == 0 ? -1450.0 : 1450.0;
               this.streams.add(new double[]{x, z, x + 380.0, z + dz});
            }
         }
      }

      static double main(double x, double base) {
         return base + 60.0 * Math.sin(x / 300.0 + base / 500.0);
      }

      /** How far (x, z) is from the nearest river or stream's middle (blocks). */
      double river(double x, double z) {
         double d = Double.MAX_VALUE;
         for (double base : new double[]{-1200.0, 0.0, 1200.0}) {
            d = Math.min(d, Math.abs(z - main(x, base)));
         }

         for (double[] s : this.streams) {
            d = Math.min(d, Shapes.segment(x, z, new double[]{s[0], s[1]}, new double[]{s[2], s[3]}));
         }

         return d;
      }

      @Override
      public double height(double x, double z) {
         return this.river(x, z) < HALF_WIDTH ? SEA + 1.0 : SEA + 6.0 + 2.0 * Math.sin(x / 170.0) * Math.cos(z / 210.0);
      }

      @Override
      public int seaLevel() {
         return SEA;
      }

      @Override
      public double waterSurface(double x, double z) {
         // (Above the sea's level, as Free TerraForged's rivers run.)
         return this.river(x, z) < HALF_WIDTH ? SEA + 4.0 : Double.NaN;
      }
   }

   /** How far a walled site's walls may come from it: the fifth of its reach its plan may move and its biggest walled radius. */
   private static double walls(Tier t) {
      return t.maxMove() + SiteFeatures.radius(t.maxPatches, com.settlements2.core.city.Site.DENSE_UNIT);
   }

   private static Atlas plan(TerrainSource t, long seed, double half, boolean meets) {
      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas.RIVER_MEETS.set(meets);
      try {
         return Atlas.plan(t, seed, o);
      } finally {
         Atlas.RIVER_MEETS.remove();
      }
   }

   /** {market towns and up, of them with a meeting within their walls' reach, villages and hamlets, of them within 150 of one}. */
   private static int[] count(Rivers t, Atlas atlas, String what) {
      int[] c = new int[4];
      for (Atlas.Site s : atlas.sites) {
         double d = Double.MAX_VALUE;
         for (double[] m : t.meets) {
            d = Math.min(d, Math.hypot(m[0] - s.x(), m[1] - s.z()));
         }

         if (Atlas.RIVER_TIERS.contains(s.tier())) {
            c[0]++;
            if (d < walls(s.tier())) {
               // (Not the capital: every map keeps its capital, at a meeting only where no spot is left but those,
               // Atlas.riversLast, as on this map, meetings everywhere its 825 ring reaches.)
               c[1] += s.tier() == Tier.CAPITAL ? 0 : 1;
               System.out.println("AtlasRiverMeetTest: " + what + ": " + s.tier() + " " + s.id() + " at " + (int)s.x() + ", " + (int)s.z() + ", a meeting "
                  + (int)d + " off");
            }
         } else if (s.tier() == Tier.VILLAGE || s.tier() == Tier.HAMLET) {
            c[2]++;
            c[3] += d < 150.0 ? 1 : 0;
         }
      }

      return c;
   }

   private static int big(Atlas atlas) {
      int n = 0;
      for (Atlas.Site s : atlas.sites) {
         n += Atlas.RIVER_TIERS.contains(s.tier()) ? 1 : 0;
      }

      return n;
   }

   @Test
   void noLargeSettlementWhereRiversMeet() {
      Rivers rivers = new Rivers();
      for (Tier t : Atlas.RIVER_TIERS) {
         System.out.println("AtlasRiverMeetTest: " + t + "'s ring " + (int)Atlas.riverRing(t) + ", its walls' reach " + (int)walls(t));
      }

      int[] off = count(rivers, plan(rivers, 3L, 2000.0, false), "off");
      Atlas onPlan = plan(rivers, 3L, 2000.0, true);
      int[] on = count(rivers, onPlan, "on");
      // (The user's pick of 2026-11-28, "Capital still placed": this map has no spot free of meetings for a capital, and
      // keeps one, there as its last resort (Atlas.riversLast); without it the map had none.)
      assertEquals(1, onPlan.sites.stream().filter(s -> s.tier() == Tier.CAPITAL).count(), "the capital kept");
      System.out.printf("AtlasRiverMeetTest: rivers meeting: off %d market towns and up, %d at a meeting; on %d, %d at a meeting; villages and hamlets off %d (%d by a meeting), on %d (%d)%n",
         off[0], off[1], on[0], on[1], off[2], off[3], on[2], on[3]);
      assertTrue(off[1] > 0, "no market town or bigger at a meeting even with the rule off: the test shows nothing");
      assertEquals(0, on[1], on[1] + " market towns and up at a meeting of rivers");

      // (One river: as many river towns with the rule as without; and a whole synthetic world.)
      TerrainSource[] lands = {new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, 3, 2200.0), new SyntheticTerrain(SyntheticTerrain.Kind.RIVER_BEND, 3, 2200.0),
         new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, 8, 2200.0), new SyntheticTerrain(SyntheticTerrain.Kind.RIVER_BEND, 8, 2200.0)};
      for (TerrainSource land : lands) {
         int a = big(plan(land, 3L, 2000.0, false));
         int b = big(plan(land, 3L, 2000.0, true));
         System.out.printf("AtlasRiverMeetTest: %s: market towns and up off %d, on %d%n", ((SyntheticTerrain)land).kind(), a, b);
      }

      TerrainSource world = new SyntheticWorld(5L);
      Atlas worldOff = plan(world, 5L, 4000.0, false);
      System.out.printf("AtlasRiverMeetTest: a synthetic world: market towns and up off %d, on %d%n", big(worldOff), big(plan(world, 5L, 4000.0, true)));
      // (Why a river town of the world placed with the rule off is refused with it on: each ring's runs, their lengths.)
      for (Atlas.Site s : worldOff.sites) {
         if (Atlas.RIVER_TIERS.contains(s.tier()) && Atlas.riverMeets(world, s.x(), s.z(), Atlas.riverRing(s.tier()))) {
            StringBuilder b = new StringBuilder();
            for (double f : Atlas.RIVER_RINGS) {
               b.append(" ring ").append((int)(Atlas.riverRing(s.tier()) * f)).append(": ").append(Atlas.riverRuns(world, s.x(), s.z(), Atlas.riverRing(s.tier()) * f))
                  .append(runs(world, s.x(), s.z(), Atlas.riverRing(s.tier()) * f));
            }

            System.out.println("AtlasRiverMeetTest: world: " + s.tier() + " " + s.id() + " at " + (int)s.x() + ", " + (int)s.z() + b);
         }
      }
   }

   /** How far (x, z) is from the nearest river but the middle one (blocks). */
   private static double far(Rivers r, double x, double z) {
      double d = Math.min(Math.abs(z - Rivers.main(x, -1200.0)), Math.abs(z - Rivers.main(x, 1200.0)));
      for (double[] s : r.streams) {
         d = Math.min(d, Shapes.segment(x, z, new double[]{s[0], s[1]}, new double[]{s[2], s[3]}));
      }

      return d;
   }

   /** The lengths of the wet runs on a ring (samples of Atlas.RIVER_STEP; no gaps joined), for the printout. */
   private static String runs(TerrainSource t, double x, double z, double radius) {
      int n = Math.max(24, (int)Math.ceil(2.0 * Math.PI * radius / Atlas.RIVER_STEP));
      boolean[] wet = new boolean[n];
      for (int k = 0; k < n; k++) {
         double a = k * 2.0 * Math.PI / n;
         wet[k] = t.water(x + Math.cos(a) * radius, z + Math.sin(a) * radius) && !t.ocean(x + Math.cos(a) * radius, z + Math.sin(a) * radius);
      }

      List<Integer> out = new ArrayList<>();
      int start = 0;
      while (start < n && wet[start]) {
         start++;
      }

      int len = 0;
      for (int k = 1; k <= n; k++) {
         if (wet[(start + k) % n]) {
            len++;
         } else if (len > 0) {
            out.add(len);
            len = 0;
         }
      }

      return " " + out;
   }

   @Test
   void ringCountsRuns() {
      Rivers rivers = new Rivers();
      double[] m = rivers.meets.get(7);
      // (Round a meeting: three runs; on one river away from any: two; on dry land: none.)
      int at = Atlas.riverRuns(rivers, m[0], m[1], 200.0);
      // (Beside the middle river, 150 blocks off it, where no other comes within 400 blocks.)
      double ox = -1900.0;
      while (far(rivers, ox, Rivers.main(ox, 0.0) + 150.0) < 400.0) {
         ox += 20.0;
      }

      int one = Atlas.riverRuns(rivers, ox, Rivers.main(ox, 0.0) + 150.0, 200.0);
      double dx = -1900.0;
      double dz = 600.0;
      while (rivers.river(dx, dz) < 150.0) {
         dx += 40.0;
      }

      int dry = Atlas.riverRuns(rivers, dx, dz, 100.0);
      System.out.println("AtlasRiverMeetTest: runs round a meeting " + at + ", by one river " + one + ", on dry land " + dry);
      assertTrue(at >= Atlas.RIVER_MEET, at + " runs round a meeting");
      assertTrue(one < Atlas.RIVER_MEET, one + " runs by one river");
      assertEquals(0, dry, "runs on dry land");
   }
}
