/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Pattern Book's T-12 and T-13 (user, 2026-10-14: "chimneys 3 x 3 on big buildings with a hole in the middle so the
 * campfire stays hidden; other chimneys 2 x 2 or 1 x 1, with no campfire"; "chimney insides with a cooker, furnace or
 * blast furnace"): every campfire stands in a chimney walled on its four sides with its top open; every building with a
 * chimney has its cooker at the breast's foot (a smoker in houses), facing a free block; small stacks are capped.
 */
class ChimneyTest {
   /** A chimney's stone: stone bricks, or the poor's cobblestone (0y.31). */
   static boolean stone(Material m) {
      return m == Material.CHIMNEY || m == Material.CHIMNEY_POOR;
   }

   @Test
   void chimneysBySizeWithHiddenFiresAndCookers() {
      int fires = 0;
      int chimneys = 0;
      int cookers = 0;
      int smokers = 0;
      int caps = 0;
      int poor = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         Map<Long, ChunkWork> chunks = new HashMap<>();
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!Houses.builds(plot) || build.moatPlots.contains(p) || build.ground.terrace(p) == Integer.MIN_VALUE) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            for (int cx = Math.floorDiv((int)Math.floor(box[0]) - 1, 16); cx <= Math.floorDiv((int)Math.ceil(box[2]) + 1, 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(box[1]) - 1, 16); cz <= Math.floorDiv((int)Math.ceil(box[3]) + 1, 16); cz++) {
                  int fx = cx;
                  int fz = cz;
                  chunks.computeIfAbsent(GateStepTest.col(cx, cz), k -> {
                     ChunkWork w = build.chunk(fx, fz, real);
                     for (ChunkWork.Block b : w.blocks) {
                        at.put(GateStepTest.key(b.x(), b.y(), b.z()), b);
                     }

                     return w;
                  });
               }
            }
         }

         // (A fire's side may stand in a chunk no house reached: a landmark's stack on a chunk's edge; and that chunk may
         // hold more of the stack's fires, whose sides stand in yet another: until no new chunk comes.)
         for (boolean grew = true; grew; ) {
            grew = false;
            java.util.List<ChunkWork.Block> fireBlocks = new java.util.ArrayList<>();
            for (ChunkWork.Block k : at.values()) {
               if (k.material() == Material.CAMPFIRE) {
                  fireBlocks.add(k);
               }
            }

            for (ChunkWork.Block k : fireBlocks) {
               for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  int fx = Math.floorDiv(k.x() + n[0], 16);
                  int fz = Math.floorDiv(k.z() + n[1], 16);
                  if (!chunks.containsKey(GateStepTest.col(fx, fz))) {
                     ChunkWork w = build.chunk(fx, fz, real);
                     chunks.put(GateStepTest.col(fx, fz), w);
                     for (ChunkWork.Block b : w.blocks) {
                        at.put(GateStepTest.key(b.x(), b.y(), b.z()), b);
                     }

                     grew = true;
                  }
               }
            }
         }

         for (ChunkWork.Block k : at.values()) {
            // Every stack smokes as the user's own chimneys do (2026-10-17): its fire open to the sky, beside it another fire
            // of the stack or an upside-down stair leaning in over it (its high side to the fire).
            if (k.material() == Material.CAMPFIRE) {
               fires++;
               for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  ChunkWork.Block side = at.get(GateStepTest.key(k.x() + n[0], k.y(), k.z() + n[1]));
                  int inward = n[0] > 0 ? 3 : n[0] < 0 ? 1 : n[1] > 0 ? 0 : 2;
                  assertTrue(side != null && (side.material() == Material.CAMPFIRE
                     || stone(side.material()) && side.shape() == Material.Shape.STAIRS_TOP && (side.facing() & 3) == inward),
                     "a fire seen from the side at " + k.x() + " " + k.y() + " " + k.z() + ": " + side);
               }

               assertTrue(at.get(GateStepTest.key(k.x(), k.y() + 1, k.z())) == null, "a fire shut over at " + k.x() + " " + k.y() + " " + k.z());
               caps++;
            }

            assertTrue(!stone(k.material()) || k.shape() != Material.Shape.SLAB, "a slab-capped stack (no smoke) at " + k.x() + " " + k.y() + " " + k.z());
         }

         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            int base = build.ground.terrace(p);
            if (!Houses.builds(plot) || build.moatPlots.contains(p) || base == Integer.MIN_VALUE) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            for (int x = (int)Math.floor(box[0]); x < (int)Math.ceil(box[2]); x++) {
               for (int z = (int)Math.floor(box[1]); z < (int)Math.ceil(box[3]); z++) {
                  ChunkWork.Block flue = at.get(GateStepTest.key(x, base + 2, z));
                  ChunkWork.Block foot = at.get(GateStepTest.key(x, base + 1, z));
                  if (flue == null || !stone(flue.material()) || !Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
                     continue;
                  }

                  chimneys++;
                  poor += flue.material() == Material.CHIMNEY_POOR ? 1 : 0;
                  int way = foot == null ? -1 : foot.material() == Material.FURNACE ? foot.facing() & 3
                     : foot.material() == Material.WORKSTATION && foot.facing() >= 16 ? foot.facing() / 16 - 1 : -1;
                  assertTrue(way >= 0, "no cooker at the foot of the chimney at " + x + " " + (base + 1) + " " + z + ": " + (foot == null ? "air" : foot.material()));
                  cookers++;
                  smokers += "house".equals(plot.use()) && foot.material() == Material.WORKSTATION && foot.facing() % 16 == 1 ? 1 : 0;
                  int fx = x + (way == 1 ? 1 : way == 3 ? -1 : 0);
                  int fz = z + (way == 2 ? 1 : way == 0 ? -1 : 0);
                  assertTrue(at.get(GateStepTest.key(fx, base + 1, fz)) == null, "something before the cooker at " + x + " " + (base + 1) + " " + z);
               }
            }
         }
      }

      System.out.println("ChimneyTest: " + chimneys + " chimneys, " + cookers + " cookers (" + smokers + " smokers in houses), " + fires + " hidden fires, " + caps
         + " capped, " + poor + " of cobblestone (the poor's, outside the walls)");
      assertTrue(chimneys >= 30, chimneys + " chimneys");
      // (The poor's houses outside the walls in cobblestone, the rest in stone bricks: 0y.31.)
      assertTrue(poor > 0 && poor < chimneys, poor + " poor chimneys of " + chimneys);
      assertTrue(fires >= chimneys * 0.9, fires + " fires for " + chimneys + " chimneys");
   }
}
