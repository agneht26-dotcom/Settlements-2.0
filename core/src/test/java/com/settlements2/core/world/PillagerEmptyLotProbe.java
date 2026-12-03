/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A probe (2026-11-04): why a pillagers' lot stands without its template (PillagerClimateSweepTest's cases): each cell of
 * its footprint by what keeps it from the lot's level ground, and the sites LandmarkSite finds there.
 */
@Tag("bench")
class PillagerEmptyLotProbe {
   @Test
   void whyEmpty() throws Exception {
      Object[][] cases = {
         {Tier.WAR_CAMP, SyntheticTerrain.Kind.PLAINS, 4, "pillager_archery_range_large"},
         {Tier.FORTRESS, SyntheticTerrain.Kind.PLAINS, 3, "pillager_cookhouse_small"},
         {Tier.CITADEL, SyntheticTerrain.Kind.HILLS, 3, "pillager_fighting_pit_large"},
         {Tier.CITADEL, SyntheticTerrain.Kind.PLAINS, 4, "pillager_fighting_pit_large"},
         {Tier.WAR_CAMP, SyntheticTerrain.Kind.HILLS, 3, "pillager_ravager_stables_small"},
         {Tier.FORTRESS, SyntheticTerrain.Kind.HILLS, 3, "pillager_fighting_pit_small"}};
      Method around = ChunkLayout.class.getDeclaredMethod("around", int.class);
      around.setAccessible(true);
      Method owner = ChunkLayout.class.getDeclaredMethod("owner", int.class, int.class);
      owner.setAccessible(true);
      for (Object[] c : cases) {
         Tier tier = (Tier)c[0];
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)c[1], (int)c[2], 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, (int)c[2]);
         BuildPlan b = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int id = 0; id < b.plan.plots().size(); id++) {
            CityPlan.Plot plot = b.plan.plots().get(id);
            if (!c[3].equals(plot.landmark())) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            int base = b.ground.terrace(id);
            ChunkLayout layout = new ChunkLayout(b, Math.floorDiv((int)((box[0] + box[2]) / 2.0), 16), Math.floorDiv((int)((box[1] + box[3]) / 2.0), 16), real);
            Houses.Around a = (Houses.Around)around.invoke(layout, id);
            Map<String, Integer> why = new TreeMap<>();
            for (int x = (int)Math.floor(box[0]); x < (int)Math.ceil(box[2]); x++) {
               for (int z = (int)Math.floor(box[1]); z < (int)Math.ceil(box[3]); z++) {
                  if (!Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
                     continue;
                  }

                  int o = (int)owner.invoke(layout, x, z);
                  String k = o == id ? (a.height(x, z) == base ? "own, level" : "own, height " + (a.height(x, z) - base)) : o == -1 ? "street or ramp"
                     : o == -2 ? "walled, water or none" : "lot " + o + " " + b.plan.plots().get(o).landmark() + "/" + b.plan.plots().get(o).use();
                  why.merge(k, 1, Integer::sum);
               }
            }

            // The ring round the footprint, one to three blocks out: its owners and heights (the way in).
            Map<String, Integer> ring = new TreeMap<>();
            for (int x = (int)Math.floor(box[0]) - 3; x < (int)Math.ceil(box[2]) + 3; x++) {
               for (int z = (int)Math.floor(box[1]) - 3; z < (int)Math.ceil(box[3]) + 3; z++) {
                  if (Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
                     continue;
                  }

                  int o = (int)owner.invoke(layout, x, z);
                  String k = (o == id ? "own" : o == -1 ? "street" : o == -2 ? "none" : "lot " + b.plan.plots().get(o).landmark() + "/" + b.plan.plots().get(o).use())
                     + (a.street(x, z) ? " (street) " + (a.height(x, z) - base) : "");
                  ring.merge(k, 1, Integer::sum);
               }
            }

            var sites = LandmarkSite.findAll(plot, base, a, false);
            System.out.println("PillagerEmptyLotProbe: " + tier + " " + c[1] + " " + c[2] + " " + c[3] + " #" + id + " base " + base + " ramp " + b.onRamp(id)
               + " moat " + b.moatPlots.contains(id) + " faces " + plot.faces() + " footprint " + why + " ring " + ring + "; sites " + sites.size()
               + (sites.isEmpty() ? "" : " best " + sites.get(0).width + " x " + sites.get(0).depth + " facing " + sites.get(0).facing));
         }
      }
   }
}
