/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import com.settlements2.core.world.Shapes;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1m.73 (the user's screenshots of 2026-11-20: "taverns should get the ground block that is underneath them", and of a
 * roadside inn on sand, "they are getting grass blocks even though they have sand for ground"; the user's pick "C: Inns
 * and taverns only", roadside inns included): a roadside inn's hamlet lays none of its ground as grass, but as the land's
 * own (NATURAL: ChunkBuilder keeps the land's top block, sand on sand); a village's tavern's lot likewise, while its
 * houses' lots stay grass.
 */
class InnGroundTest {
   private static final RealGround GROUND = new RealGround() {
      @Override
      public int ground(int x, int z) {
         return 63;
      }

      @Override
      public boolean water(int x, int z) {
         return false;
      }
   };

   /** {grass, the land's own} columns of the chunks over `box` ({x0, z0, x1, z1}) inside `outline` (null: all). */
   private static int[] count(BuildPlan build, double[] box, List<double[]> outline) {
      int[] n = new int[2];
      for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.ceil(box[2]), 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.ceil(box[3]), 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, GROUND).columns) {
               if (outline == null || Shapes.inside(outline, c.x() + 0.5, c.z() + 0.5)) {
                  n[0] += c.top() == Material.GRASS ? 1 : 0;
                  n[1] += c.top() == Material.NATURAL ? 1 : 0;
               }
            }
         }
      }

      return n;
   }

   private static double[] box(List<double[]> outline) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] p : outline) {
         b[0] = Math.min(b[0], p[0]);
         b[1] = Math.min(b[1], p[1]);
         b[2] = Math.max(b[2], p[0]);
         b[3] = Math.max(b[3], p[1]);
      }

      return b;
   }

   @Test
   void roadsideInnsOnTheLandsGround() {
      RoadLine road = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {2400.0, 0}});
      List<Waystations.Site> sites = Waystations.of(List.of(road), RoadMergeTest.FLAT, box -> true);
      assertTrue(!sites.isEmpty(), "a roadside inn");
      int[] n = count(BuildPlan.of(Waystations.plan(sites.get(0)), RoadMergeTest.FLAT), sites.get(0).box(), null);
      System.out.println("InnGroundTest: a roadside inn's hamlet: " + n[0] + " grass columns, " + n[1] + " of the land's own ground");
      assertTrue(n[0] == 0, n[0] + " grass columns in a roadside inn's hamlet");
      assertTrue(n[1] > 100, "only " + n[1] + " columns of the land's own ground");
   }

   @Test
   void tavernsOnTheLandsGround() {
      int taverns = 0;
      for (int seed = 1; seed <= 12 && taverns < 2; seed++) {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, Tier.VILLAGE.reach * 1.5);
         CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.VILLAGE, seed).blocks();
         CityPlan.Plot tavern = null;
         CityPlan.Plot house = null;
         for (CityPlan.Plot p : plan.plots()) {
            tavern = tavern == null && ("tavern".equals(p.landmark()) || "inn".equals(p.landmark())) ? p : tavern;
            house = house == null && "house".equals(p.use()) && p.outline() != null ? p : house;
         }

         if (tavern == null || house == null) {
            continue;
         }

         BuildPlan build = BuildPlan.of(plan, land);
         int[] t = count(build, box(tavern.outline()), tavern.outline());
         int[] h = count(build, box(house.outline()), house.outline());
         System.out.println("InnGroundTest: village " + seed + ": its " + tavern.landmark() + "'s lot " + t[0] + " grass, " + t[1] + " the land's own; a house's lot "
            + h[0] + " grass, " + h[1] + " the land's own");
         assertTrue(t[0] == 0, "the " + tavern.landmark() + "'s lot has " + t[0] + " grass columns (village " + seed + ")");
         assertTrue(t[1] > 0, "the " + tavern.landmark() + "'s lot has none of the land's own ground (village " + seed + ")");
         assertTrue(h[1] == 0 || h[0] > 0, "a house's lot laid as the land's own too (village " + seed + ")");
         taverns++;
      }

      assertTrue(taverns > 0, "no village with a tavern");
   }
}
