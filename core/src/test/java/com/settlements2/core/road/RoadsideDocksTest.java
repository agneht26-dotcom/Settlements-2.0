/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.world.BuildPlan;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The roadside docks (the user's 1h.5, picks of 2026-11-18: within ~128 of a road by the sea or a river 40+ wide, at least
 * 2000 apart, a fisher hamlet; RoadsideDocks): found by the sea and by a wide river, never by a lake; each plan's lane
 * reaches the water, where the village dock house with its finger quay stands (DockSlips, archetype ROADSIDE), its huts
 * and well on dry land; the sites apart and saved and read back the same.
 */
class RoadsideDocksTest {
   /** Straight roads across the land every `step` blocks, both ways, over -r..r. */
   static List<RoadLine> grid(double r, double step) {
      List<RoadLine> out = new ArrayList<>();
      for (double c = -r; c <= r; c += step) {
         for (boolean alongX : new boolean[]{true, false}) {
            int n = (int)(2 * r) + 1;
            double[] x = new double[n];
            double[] z = new double[n];
            double[] y = new double[n];
            for (int i = 0; i < n; i++) {
               x[i] = alongX ? -r + i : c;
               z[i] = alongX ? c : -r + i;
            }

            out.add(new RoadLine(RoadClass.TRADE, x, z, y, y.clone(), new byte[n]));
         }
      }

      return out;
   }

   /**
    * A river `wide` blocks across running north-south through x = 0 (its bed 4 under the sea, the banks a block over it,
    * rising gently), the synthetic ones (28 and 32 across) being under RIVER_MIN; `wide` 0: the sea's land of `base`.
    */
   static com.settlements2.core.terrain.TerrainSource river(int wide, SyntheticTerrain base) {
      return new com.settlements2.core.terrain.TerrainSource() {
         public double height(double x, double z) {
            if (base != null) {
               return base.height(x, z);
            }

            double d = Math.abs(x) - wide / 2.0;
            return d < 0.0 ? 59.0 : 63.5 + Math.min(6.0, d / 30.0);
         }

         public int seaLevel() {
            return 63;
         }

         public double waterSurface(double x, double z) {
            return base != null ? base.waterSurface(x, z) : this.height(x, z) < 63.0 ? 63.0 : Double.NaN;
         }

         public boolean ocean(double x, double z) {
            return base != null && base.ocean(x, z);
         }
      };
   }

   @Test
   void docksBySeaAndWideRiverNotLake() {
      RoadOptions opts = RoadOptions.DEFAULT;
      int sea = 0;
      int river = 0;
      int racks = 0;
      int sites = 0;
      for (String kind : new String[]{"COAST", "RIVER60", "RIVER44", "RIVER30", "LAKESIDE"}) {
         for (int seed : new int[]{1, 2, 3}) {
            com.settlements2.core.terrain.TerrainSource land = kind.startsWith("RIVER") ? river(Integer.parseInt(kind.substring(5)), null)
               : river(0, new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(kind), seed, 900.0));
            List<RoadLine> roads = grid(800.0, 200.0);
            RoadsideDocks.Found found = RoadsideDocks.find(land, roads, b -> true, opts, seed);
            if ("RIVER30".equals(kind)) {
               assertTrue(found.sites().isEmpty(), "a river 30 across: " + found.sites());
               continue;
            }

            if ("LAKESIDE".equals(kind)) {
               for (RoadsideDocks.Site s : found.sites()) {
                  assertTrue(s.river() == 0 && land.ocean(s.x() + 0.5 + RoadsideDocks.WAYS[s.way()][0] * 2, s.z() + 0.5 + RoadsideDocks.WAYS[s.way()][1] * 2),
                     "lakeside seed " + seed + ": a dock by the lake " + s);
               }
               continue;
            }

            for (int i = 0; i < found.sites().size(); i++) {
               RoadsideDocks.Site s = found.sites().get(i);
               for (int j = 0; j < i; j++) {
                  RoadsideDocks.Site o = found.sites().get(j);
                  assertTrue(Math.hypot(s.x() - o.x(), s.z() - o.z()) >= opts.dockApart(), "apart: " + s + " / " + o);
               }

               assertTrue(s.river() == 0 || s.river() >= RoadsideDocks.RIVER_MIN, "a wide river: " + s);
               sea += s.river() == 0 ? 1 : 0;
               river += s.river() > 0 ? 1 : 0;
               // Its plan: the village dock house with its quay at the lane's end, the huts and the well on dry land.
               CityPlan plan = RoadsideDocks.plan(s);
               BuildPlan build = BuildPlan.of(plan, land);
               assertNotNull(build.walls.finger, kind + " seed " + seed + ": the dock house and its quay at " + s + "; docks " + build.walls.docks);
               for (CityPlan.Plot p : plan.plots()) {
                  for (double[] q : p.footprint()) {
                     assertTrue(!land.water(q[0], q[1]), kind + " seed " + seed + ": a " + p.use() + " on the water at " + q[0] + ", " + q[1]);
                  }
               }

               // The drying rack (the user's pick of 2026-11-18, the stockfish rack): planned in every hamlet, its template set
               // where its ground allows (counted below).
               sites++;
               boolean rack = false;
               final com.settlements2.core.terrain.TerrainSource ground = land;
               com.settlements2.core.world.RealGround real = new com.settlements2.core.world.RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(ground.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return ground.water(x + 0.5, z + 0.5); }
               };
               for (CityPlan.Plot p : plan.plots()) {
                  if ("drying_rack".equals(p.landmark())) {
                     double[] c = com.settlements2.core.world.Shapes.centre(p.footprint());
                     var work = build.chunk(Math.floorDiv((int)Math.floor(c[0]), 16), Math.floorDiv((int)Math.floor(c[1]), 16), real);
                     var t = work.templates.stream().filter(w -> w.prebuilt() && w.id().contains("drying_rack")).findFirst();
                     rack = t.isPresent();
                     System.out.println("RoadsideDocksTest: " + kind + " seed " + seed + " drying rack " + (rack ? t.get().id() + " at " + t.get().x()
                        + " " + t.get().y() + " " + t.get().z() + " turns " + t.get().rotation() : "not set"));
                  }
               }
               racks += rack ? 1 : 0;

               System.out.println("RoadsideDocksTest: " + kind + " seed " + seed + ": " + s + ", house at " + build.walls.finger.x() + " " + build.walls.finger.z()
                  + " push " + build.walls.finger.push());
            }
         }
      }

      System.out.println("RoadsideDocksTest: by the sea " + sea + ", by a river " + river + ", drying racks " + racks + " of " + sites);
      assertTrue(racks * 4 >= sites * 3, "drying racks set in " + racks + " of " + sites + " hamlets");
      assertTrue(sea > 0, "no roadside dock by the sea");
      assertTrue(river > 0, "no roadside dock by a wide river");
   }

   @Test
   void savedAndReadBack() {
      List<RoadsideDocks.Site> sites = List.of(new RoadsideDocks.Site(-120, 340, 2, 0, 0x123456789ABCDEFL), new RoadsideDocks.Site(9000, -7, 1, 55, -5L));
      assertEquals(sites, RoadsideDocks.decode(RoadsideDocks.encode(sites)));
      assertEquals(List.of(), RoadsideDocks.decode(new int[0]));
   }
}
