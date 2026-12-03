/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.village.VillagePlan;
import com.settlements2.core.city.village.VillagePlanner;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.29 (the user's screenshots of 2026-11-19, "empty foundations for structures on hamlets"; /s2 here: "hamlet
 * settlements2:farmsteads; ground lot; lot house (farmstead), ward village, a building"): every farmstead lot of a
 * farmsteads hamlet has a building on it (a template or blocks over its footprint).
 */
class FarmsteadBuiltTest {
   @Test
   void everyFarmsteadIsBuilt() {
      List<String> empty = new ArrayList<>();
      int farmsteads = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
            VillagePlan v = VillagePlanner.plan(land, 0, 0, VillagePlan.Form.FARMSTEADS, seed);
            CityPlan plan = CityPlan.ofVillage(v, Tier.HAMLET);
            BuildPlan build = BuildPlan.of(plan, land);
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
            };
            List<ChunkWork> works = new ArrayList<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  works.add(build.chunk(cx, cz, real));
               }
            }

            for (CityPlan.Plot p : build.plan.plots()) {
               if (!"farmstead".equals(p.landmark()) || p.footprint() == null) {
                  continue;
               }

               farmsteads++;
               double[] c = Shapes.box(p.footprint());
               double mx = (c[0] + c[2]) / 2.0;
               double mz = (c[1] + c[3]) / 2.0;
               boolean built = false;
               for (ChunkWork w : works) {
                  for (ChunkWork.Template t : w.templates) {
                     built |= mx >= t.x() - 1 && mx <= t.x() + Math.max(t.w(), t.d()) + 1 && mz >= t.z() - 1 && mz <= t.z() + Math.max(t.w(), t.d()) + 1;
                  }

                  for (ChunkWork.Block k : w.blocks) {
                     built |= Shapes.inside(p.footprint(), k.x() + 0.5, k.z() + 0.5) && k.material() != Material.CROP;
                  }
               }

               if (!built) {
                  empty.add(kind + " " + seed + " at " + Math.round(mx) + " " + Math.round(mz) + " box " + Math.round(c[2] - c[0]) + "x" + Math.round(c[3] - c[1]));
               }
            }
         }
      }

      System.out.println("FarmsteadBuiltTest: " + farmsteads + " farmsteads, empty " + empty);
      assertTrue(farmsteads >= 6, "only " + farmsteads + " farmsteads");
      assertTrue(empty.isEmpty(), "farmsteads with nothing built: " + empty);
   }
   /** A farmstead whose template cannot fit (its lot cut to 7 x 7 blocks) is built as a house, not left bare (1m.29). */
   @Test
   void aFarmsteadWithNoRoomIsAHouse() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1200.0);
      VillagePlan v = VillagePlanner.plan(land, 0, 0, VillagePlan.Form.FARMSTEADS, 1);
      CityPlan plan = CityPlan.ofVillage(v, Tier.HAMLET);
      int at = -1;
      for (int i = 0; i < plan.plots().size(); i++) {
         if ("farmstead".equals(plan.plots().get(i).landmark()) && plan.plots().get(i).footprint() != null) {
            at = i;
            break;
         }
      }

      assertTrue(at >= 0, "no farmstead");
      CityPlan.Plot f = plan.plots().get(at);
      double[] c = Shapes.box(f.footprint());
      double mx = Math.floor((c[0] + c[2]) / 2.0);
      double mz = Math.floor((c[1] + c[3]) / 2.0);
      List<double[]> lot = List.of(new double[]{mx - 3, mz - 3}, new double[]{mx + 4, mz - 3}, new double[]{mx + 4, mz + 4}, new double[]{mx - 3, mz + 4});
      List<double[]> foot = List.of(new double[]{mx - 2, mz - 2}, new double[]{mx + 3, mz - 2}, new double[]{mx + 3, mz + 3}, new double[]{mx - 2, mz + 3});
      plan.plots().set(at, new CityPlan.Plot(f.use(), f.landmark(), f.crop(), f.storeys(), f.ward(), lot, List.of(lot.get(0), lot.get(1)), f.faces(), foot, List.of()));
      BuildPlan build = BuildPlan.of(plan, land);
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
      };
      int over = 0;
      for (int cx = Math.floorDiv((int)mx - 8, 16); cx <= Math.floorDiv((int)mx + 8, 16); cx++) {
         for (int cz = Math.floorDiv((int)mz - 8, 16); cz <= Math.floorDiv((int)mz + 8, 16); cz++) {
            for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
               over += Shapes.inside(foot, k.x() + 0.5, k.z() + 0.5) ? 1 : 0;
            }
         }
      }

      System.out.println("FarmsteadBuiltTest: a farmstead with no room: " + over + " blocks on its footprint");
      assertTrue(over > 20, "a farmstead with no room for its template left bare: " + over + " blocks");
   }
}
