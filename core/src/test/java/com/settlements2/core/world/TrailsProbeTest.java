/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1m.75 (the user's screenshot of 2026-11-20, pirate cove #252: "the path system on pirate coves or honestly none of
 * the settlement is working, i gave u a drawn screanshot for referance previously and u still cant do it"): the
 * user's cove had no laid street on its shore, and on a pillagers' or pirates' site only a laid street is a path to
 * join (1m.31), so no door's trail was laid at all (13 of a test cove's structures with its streets taken off). Now the
 * trails start at the door nearest the doors' middle where nothing joins: every structure is joined but two (a cove's
 * own, its streets kept or not, and a village's), the trails coarse dirt on the sand.
 */
class TrailsProbeTest {
   private static int[] probe(String name, SyntheticTerrain land, Tier tier, double x, double z, long seed, boolean bare) {
      var settled = SettlementPlanner.builtIn().plan(land, x, z, tier, seed);
      com.settlements2.core.city.CityPlan plan = settled.blocks();
      if (bare) {
         // (The user's cove #252: no street laid on its shore.)
         plan = new com.settlements2.core.city.CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(),
            java.util.List.of(), plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plan.plots(), java.util.List.of(), java.util.List.of(),
            plan.trees());
      }

      BuildPlan build = BuildPlan.of(plan, settled.land());
      RealGround real = new RealGround() {
         public int ground(int gx, int gz) {
            return (int)Math.round(land.height(gx + 0.5, gz + 0.5));
         }

         public boolean water(int gx, int gz) {
            return land.water(gx + 0.5, gz + 0.5);
         }
      };
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (var p : build.plan.plots()) {
         if (p.outline() != null) {
            for (double[] q : p.outline()) {
               box[0] = Math.min(box[0], q[0]);
               box[1] = Math.min(box[1], q[1]);
               box[2] = Math.max(box[2], q[0]);
               box[3] = Math.max(box[3], q[1]);
            }
         }
      }

      Map<Material, Integer> tops = new HashMap<>();
      for (int cx = Math.floorDiv((int)box[0], 16); cx <= Math.floorDiv((int)box[2], 16); cx++) {
         for (int cz = Math.floorDiv((int)box[1], 16); cz <= Math.floorDiv((int)box[3], 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               tops.merge(c.top(), 1, Integer::sum);
            }
         }
      }

      int joined = 0;
      int touching = 0;
      int none = 0;
      int structures = 0;
      for (var e : build.doorPaths.entrySet()) {
         if (e.getKey() >= (1 << 28) && e.getKey() != Integer.MAX_VALUE) {
            structures++;
            if (e.getValue().isEmpty()) {
               touching++;
            } else {
               joined++;
            }
         }
      }

      none = build.plan.plots().size() - structures;
      System.out.println("TrailsProbe " + name + ": " + build.plan.plots().size() + " plots; trails laid " + joined + ", touching/no door " + touching
         + ", not joined " + none + "; streets " + build.plan.streets().size() + ", lanes " + build.plan.lanes().size() + ", squares "
         + build.plan.squares().size() + ", wards " + build.plan.wards().size() + "; tops DIRT_PATH " + tops.getOrDefault(Material.DIRT_PATH, 0)
         + ", GRASS " + tops.getOrDefault(Material.GRASS, 0) + ", NATURAL " + tops.getOrDefault(Material.NATURAL, 0) + ", all " + tops);
      return new int[]{joined, none, tops.getOrDefault(Material.YARD_COARSE, 0) + tops.getOrDefault(Material.DIRT_PATH, 0)};
   }

   @Test
   void cove() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0);
      com.settlements2.core.world.Atlas.Options o = new com.settlements2.core.world.Atlas.Options();
      o.half = 3000.0;
      var sites = com.settlements2.core.world.Atlas.plan(land, 45L, o).sites.stream().filter(s -> s.tier() == Tier.COVE).toList();
      for (var s : sites.subList(0, Math.min(2, sites.size()))) {
         int[] laid = probe("cove " + s.id(), land, Tier.COVE, s.x(), s.z(), s.seed(), false);
         int[] bare = probe("cove " + s.id() + " with no streets", land, Tier.COVE, s.x(), s.z(), s.seed(), true);
         org.junit.jupiter.api.Assertions.assertTrue(laid[1] <= 2, laid[1] + " structures not joined (cove " + s.id() + ")");
         org.junit.jupiter.api.Assertions.assertTrue(bare[0] >= 5 && bare[1] <= 3, "cove " + s.id() + " with no streets: " + bare[0] + " trails, "
            + bare[1] + " structures not joined");
      }
   }

   @Test
   void village() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, Tier.VILLAGE.reach * 1.5);
      int[] v = probe("village", land, Tier.VILLAGE, 0, 0, 3L, false);
      org.junit.jupiter.api.Assertions.assertTrue(v[1] <= 2, v[1] + " structures not joined in a village");
   }
}
