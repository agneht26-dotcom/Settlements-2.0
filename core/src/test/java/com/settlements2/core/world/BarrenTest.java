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
import com.settlements2.core.road.RoadClass;
import com.settlements2.core.road.Route;
import com.settlements2.core.terrain.Barren;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.14 (the user: "there shouldnt be structures or roads or settlements parts on this biome, or biome feature";
 * their pick: frozen ocean's icebergs, ice spikes and mushroom fields, TerrainSource.barren): a land with a barren patch of
 * dry ground (an iceberg is packed ice with no water over it) has no site cell, no planned lot, field or pen and no road
 * cell on it; with the Barren switch off the same land has some (the test shows something).
 */
class BarrenTest {

   /** Dry land with a barren patch where `patch` holds. */
   private record Patchy(TerrainSource base, BiPredicate<Double, Double> patch) implements TerrainSource {
      @Override
      public double height(double x, double z) {
         return this.base.height(x, z);
      }

      @Override
      public int seaLevel() {
         return this.base.seaLevel();
      }

      @Override
      public double waterSurface(double x, double z) {
         return this.base.waterSurface(x, z);
      }

      @Override
      public boolean ocean(double x, double z) {
         return this.base.ocean(x, z);
      }

      @Override
      public boolean forest(double x, double z) {
         return this.base.forest(x, z);
      }

      @Override
      public boolean barren(double x, double z) {
         return this.patch.test(x, z);
      }
   }

   private static TerrainSource plains(BiPredicate<Double, Double> patch) {
      return new Patchy(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 1000.0), patch);
   }

   private static Atlas atlas(TerrainSource t) {
      Atlas.Options o = new Atlas.Options();
      o.half = 2000.0;
      return Atlas.plan(t, 7L, o);
   }

   private static int onPatch(Atlas a, BiPredicate<Double, Double> patch) {
      int n = 0;
      for (Atlas.Site s : a.sites) {
         if (patch.test(s.x(), s.z())) {
            n++;
         }
      }

      return n;
   }

   @Test
   void noSiteOnBarrenGround() {
      // (Icebergs: the whole east of x = 300; an ice-spikes patch inland, 500 across.)
      BiPredicate<Double, Double> patch = (x, z) -> x > 300.0 || Math.hypot(x + 900.0, z - 600.0) < 250.0;
      TerrainSource land = plains(patch);
      int off;
      Barren.ON.set(false);
      try {
         off = onPatch(atlas(land), patch);
      } finally {
         Barren.ON.remove();
      }

      Atlas on = atlas(land);
      int after = onPatch(on, patch);
      System.out.printf("BarrenTest: atlas: off %d sites on barren ground, on %d of %d%n", off, after, on.sites.size());
      assertTrue(off > 0, "no site on the barren patch even with the check off: the test shows nothing");
      assertEquals(0, after, after + " sites on barren ground");
      assertTrue(on.sites.size() > 3, "no sites on the rest of the land");
   }

   /** The planned lots, fields and pens with an outline point on barren ground. */
   private static int plotsOnPatch(TerrainSource land, BiPredicate<Double, Double> patch, double[] depth) {
      var settled = SettlementPlanner.builtIn().plan(land, 0.0, 0.0, Tier.CITY, 3);
      CityPlan plan = settled.blocks();
      int bad = 0;
      java.util.Map<String, Integer> uses = new java.util.TreeMap<>();
      for (CityPlan.Plot p : plan.plots()) {
         boolean on = false;
         for (double[] q : p.outline()) {
            if (patch.test(q[0], q[1])) {
               on = true;
               depth[0] = Math.max(depth[0], q[0] - 80.0);
            }
         }

         if (on) {
            bad++;
            uses.merge(String.valueOf(p.use()), 1, Integer::sum);
         }
      }

      System.out.println("BarrenTest: city: " + plan.plots().size() + " plots, " + bad + " touch barren ground " + uses + ", deepest " + Math.round(depth[0]) + " blocks in");
      return bad;
   }

   @Test
   void noPlotOnBarrenGround() {
      // (The barren patch begins inside the city's fields.)
      BiPredicate<Double, Double> patch = (x, z) -> x > 80.0;
      TerrainSource land = plains(patch);
      int off;
      Barren.ON.set(false);
      try {
         off = plotsOnPatch(land, patch, new double[1]);
      } finally {
         Barren.ON.remove();
      }

      double[] depth = new double[1];
      int on = plotsOnPatch(land, patch, depth);
      assertTrue(off > 0, "no plot on the barren patch even with the check off: the test shows nothing");
      assertEquals(0, on, on + " plots on barren ground, the deepest " + depth[0] + " blocks in");
   }

   @Test
   void noRoadOnBarrenGround() {
      BiPredicate<Double, Double> patch = (x, z) -> Math.abs(x - 300.0) < 60.0 && Math.abs(z) < 150.0;
      TerrainSource land = plains(patch);
      double[] from = {0.0, 0.0};
      double[] to = {600.0, 0.0};
      Barren.ON.set(false);
      List<double[]> off;
      try {
         off = Route.find(land, from, to, RoadClass.TRADE, Route.Cost.OPEN);
      } finally {
         Barren.ON.remove();
      }

      int across = 0;
      for (double[] p : off) {
         across += patch.test(p[0], p[1]) ? 1 : 0;
      }

      List<double[]> on = Route.find(land, from, to, RoadClass.TRADE, Route.Cost.OPEN);
      int bad = 0;
      for (double[] p : on) {
         bad += patch.test(p[0], p[1]) ? 1 : 0;
      }

      System.out.println("BarrenTest: road: off " + across + " cells on barren ground of " + off.size() + ", on " + bad + " of " + on.size());
      assertTrue(across > 0, "the road misses the patch even with the check off: the test shows nothing");
      assertFalse(on.isEmpty(), "no road round the patch");
      assertEquals(0, bad, bad + " road cells on barren ground");
   }
}
