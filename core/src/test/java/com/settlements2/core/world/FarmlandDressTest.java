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
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The fields dressed from the user's Gemini pictures of open-field farming (2026-11-16, FarmlandDress): a few villages and
 * a town planned, the fields and their edges laid chunk by chunk: strips of more than one crop with grass balks between,
 * more than one strip direction in a settlement (the furlongs turned), hedges, walls or fences on the edges, farm yards
 * (barn, hay stack, scarecrow) placed on level ground and never on a crop or a path, and every irrigation ditch holding
 * its water.
 */
class FarmlandDressTest {
   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** One settlement's chunks laid: the fields' box (as the picture probe takes it) and the chunks round each farm yard. */
   private record Laid(BuildPlan build, List<ChunkWork> works, Map<Long, ChunkWork.Column> columns, Map<Long, List<ChunkWork.Block>> blocks) {
   }

   private static Laid lay(Tier tier, int seed, Style.Climate climate) {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
      CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed).blocks();
      BuildPlan build = BuildPlan.of(plan, land).withStyle(new Style(climate, 0));
      RealGround real = CastleTemplateTest.real(land);
      double[] box = AreaDumpProbe.box(plan, "farm");
      assertTrue(box != null, tier + " " + seed + " has fields");
      Set<Long> chunks = new HashSet<>();
      List<ChunkWork> works = new ArrayList<>();
      Map<Long, ChunkWork.Column> columns = new HashMap<>();
      Map<Long, List<ChunkWork.Block>> blocks = new HashMap<>();
      List<int[]> want = new ArrayList<>();
      for (int cx = Math.floorDiv((int)box[0] - 2, 16); cx <= Math.floorDiv((int)box[2] + 2, 16); cx++) {
         for (int cz = Math.floorDiv((int)box[1] - 2, 16); cz <= Math.floorDiv((int)box[3] + 2, 16); cz++) {
            want.add(new int[]{cx, cz});
         }
      }

      for (FarmlandDress.Site s : FarmlandDress.sites(build)) {
         for (int cx = Math.floorDiv(s.x() - 2, 16); cx <= Math.floorDiv(s.x() + FarmlandDress.PAD + 2, 16); cx++) {
            for (int cz = Math.floorDiv(s.z() - 2, 16); cz <= Math.floorDiv(s.z() + FarmlandDress.PAD + 2, 16); cz++) {
               want.add(new int[]{cx, cz});
            }
         }
      }

      for (int[] c : want) {
         if (!chunks.add(key(c[0], c[1]))) {
            continue;
         }

         ChunkWork work = build.chunk(c[0], c[1], real);
         works.add(work);
         for (ChunkWork.Column col : work.columns) {
            columns.put(key(col.x(), col.z()), col);
         }

         for (ChunkWork.Block k : work.blocks) {
            blocks.computeIfAbsent(key(k.x(), k.z()), q -> new ArrayList<>()).add(k);
         }
      }

      return new Laid(build, works, columns, blocks);
   }

   @Test
   void patchworkBalksHedgesAndWater() {
      Object[][] cases = {{Tier.VILLAGE, 1, Style.Climate.TEMPERATE}, {Tier.VILLAGE, 2, Style.Climate.TEMPERATE}, {Tier.VILLAGE, 1, Style.Climate.COLD},
         {Tier.VILLAGE, 1, Style.Climate.HOT}, {Tier.TOWN, 1, Style.Climate.TEMPERATE}};
      int ditches = 0;
      int bridges = 0;
      int yards = 0;
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         int seed = (Integer)cs[1];
         Style.Climate climate = (Style.Climate)cs[2];
         String name = tier + " " + seed + " " + climate;
         Laid laid = lay(tier, seed, climate);

         // More than one strip direction in the settlement: the furlongs turned.
         List<double[]> ways = new ArrayList<>();
         for (CityPlan.Plot p : laid.build().plan.plots()) {
            if ("field".equals(p.use()) && p.outline() != null && p.outline().size() >= 3) {
               FarmlandDress.Frame f = FarmlandDress.frame(p.outline());
               boolean seen = false;
               for (double[] w : ways) {
                  seen |= Math.abs(w[0] * f.dz() - w[1] * f.dx()) < 0.2;
               }

               if (!seen) {
                  ways.add(new double[]{f.dx(), f.dz()});
               }
            }
         }

         assertTrue(ways.size() >= 2, name + ": the furlongs run more than one way (" + ways.size() + ")");

         // Crops: more than one kind laid, grass balks between the strips, hedges / walls / fences on the edges.
         Set<Integer> crops = new HashSet<>();
         int balks = 0;
         int edges = 0;
         int water = 0;
         int planks = 0;
         Material edge = climate == Style.Climate.TEMPERATE ? Material.FIELD_HEDGE : climate == Style.Climate.COLD ? Material.FIELD_WALL : Material.FIELD_FENCE;
         for (Map.Entry<Long, List<ChunkWork.Block>> e : laid.blocks().entrySet()) {
            for (ChunkWork.Block k : e.getValue()) {
               if (k.material() == Material.CROP && k.facing() <= Material.CROP_BUSH) {
                  crops.add(k.facing());
               } else if (k.material() == edge) {
                  edges++;
               } else if (k.material() == Material.WATER) {
                  water++;
               } else if (k.material() == Material.DOCK) {
                  planks++;
               }

               if (k.material() == Material.CROP && (k.facing() == Material.CROP_MEADOW || k.facing() == Material.CROP_FLOWER)) {
                  balks++;
               }
            }
         }

         assertTrue(crops.size() >= 2, name + ": more than one crop (" + crops + ")");
         assertTrue(balks > 20, name + ": grass balks with meadow and flowers (" + balks + ")");
         assertTrue(edges > 20, name + ": " + edge + " on the field edges (" + edges + ")");
         ditches += water;
         bridges += planks;

         // Every ditch's water stays in it: its column a block under it, each of its four neighbours as high or water at the same height.
         int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
         for (Map.Entry<Long, List<ChunkWork.Block>> e : laid.blocks().entrySet()) {
            for (ChunkWork.Block k : e.getValue()) {
               if (k.material() != Material.WATER || laid.columns().get(key(k.x(), k.z())) == null || laid.columns().get(key(k.x(), k.z())).y() != k.y() - 1
                  || laid.columns().get(key(k.x(), k.z())).top() != Material.FILL) {
                  continue;
               }

               for (int[] d : dirs) {
                  ChunkWork.Column n = laid.columns().get(key(k.x() + d[0], k.z() + d[1]));
                  if (n == null) {
                     continue;
                  }

                  boolean wet = false;
                  for (ChunkWork.Block o : laid.blocks().getOrDefault(key(k.x() + d[0], k.z() + d[1]), List.of())) {
                     wet |= o.y() == k.y() && (o.material() == Material.WATER || o.material() == Material.DOCK);
                  }

                  assertTrue(n.y() >= k.y() || wet, name + ": the ditch water at " + k.x() + ", " + k.y() + ", " + k.z() + " would run out to " + (k.x() + d[0]) + ", " + (k.z() + d[1]));
               }
            }
         }

         // The farm yards: a barn, hay and a scarecrow each, on level ground, no crop or path on the pad.
         for (FarmlandDress.Site s : FarmlandDress.sites(laid.build())) {
            yards++;
            List<FarmlandDress.Piece> pieces = FarmlandDress.pieces(s, climate);
            assertEquals(3, pieces.size(), name + ": a barn, a hay stack and a scarecrow");
            Set<String> ids = new HashSet<>();
            for (FarmlandDress.Piece pc : pieces) {
               ids.add(pc.id());
               assertTrue(pc.x() >= s.x() && pc.x() + pc.w() <= s.x() + FarmlandDress.PAD && pc.z() >= s.z() && pc.z() + pc.d() <= s.z() + FarmlandDress.PAD,
                  name + ": " + pc.id() + " inside its pad");
            }

            assertTrue(ids.stream().anyMatch(i -> i.contains("field_barn")) && ids.stream().anyMatch(i -> i.contains("field_scarecrow")), name + ": barn and scarecrow");
            boolean templated = false;
            for (ChunkWork w : laid.works()) {
               for (ChunkWork.Template t : w.templates) {
                  templated |= t.id().contains("field_barn");
               }
            }

            assertTrue(templated, name + ": the barn template is set");
            for (int x = s.x(); x < s.x() + FarmlandDress.PAD; x++) {
               for (int z = s.z(); z < s.z() + FarmlandDress.PAD; z++) {
                  ChunkWork.Column c = laid.columns().get(key(x, z));
                  assertTrue(c != null, name + ": the pad is laid");
                  assertEquals(s.base(), c.y(), name + ": the pad is level at " + x + ", " + z);
                  assertTrue(c.top() != Material.DIRT_PATH && c.top() != Material.FARMLAND, name + ": no path or farmland on the pad at " + x + ", " + z + " (" + c.top() + ")");
                  for (ChunkWork.Block k : laid.blocks().getOrDefault(key(x, z), List.of())) {
                     assertFalse(k.material() == Material.CROP && k.facing() <= Material.CROP_BUSH, name + ": no crop on the pad at " + x + ", " + z);
                     assertFalse(k.material() == Material.WATER, name + ": no water on the pad");
                     assertFalse(edge == k.material(), name + ": no hedge or fence on the pad");
                  }
               }
            }
         }
      }

      assertTrue(ditches > 0, "some irrigation ditch is dug");
      assertTrue(bridges > 0, "planks across a ditch now and then");
      assertTrue(yards > 0, "some farm yard is placed");
   }
}
