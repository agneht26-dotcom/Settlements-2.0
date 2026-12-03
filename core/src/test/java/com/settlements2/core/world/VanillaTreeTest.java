/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The planted trees as real Minecraft trees (the user's 34th list, 1f.16; their picks of 2026-11-09,
 * docs/picks/list34-trees.json): the commons' trees, the green's old tree (a bench round its trunk) and the woodlots'
 * full-grown band are tree markers the game grows as the biome's own trees, each trunk in its own chunk's work,
 * TREE_MARGIN in from its sides, on open ground (nothing of ours on its foot or over it), and none of the old hand-built
 * crowns left there.
 */
class VanillaTreeTest {
   @Test
   void plantedTreesAreMarkers() {
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER};
      List<String> wrong = new ArrayList<>();
      int trees = 0;
      int greens = 0;
      int commons = 0;
      int woods = 0;
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= (tier == Tier.VILLAGE ? 8 : 2); seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[(seed - 1) % 3], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, Integer> pieces = new HashMap<>();
            for (Commons.Piece p : build.commons()) {
               if (p.kind() == Commons.OLD_TREE || p.kind() == Commons.COMMON_TREE) {
                  pieces.put(key(p.x(), p.z()), p.kind());
               }
            }

            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  Map<Long, List<ChunkWork.Block>> columns = new HashMap<>();
                  for (ChunkWork.Block k : work.blocks) {
                     columns.computeIfAbsent(key(k.x(), k.z()), q -> new ArrayList<>()).add(k);
                  }

                  for (ChunkWork.Tree t : work.trees) {
                     trees++;
                     String at = tier + " " + seed + " tree " + t.x() + " " + t.y() + " " + t.z();
                     if (Math.floorDiv(t.x(), 16) != cx || Math.floorDiv(t.z(), 16) != cz) {
                        wrong.add(at + ": not in its chunk " + cx + " " + cz);
                     }

                     if (!ChunkWork.treeRoom(t.x(), t.z())) {
                        wrong.add(at + ": nearer than " + ChunkWork.TREE_MARGIN + " to its chunk's side");
                     }

                     for (ChunkWork.Block k : columns.getOrDefault(key(t.x(), t.z()), List.of())) {
                        if (k.y() >= t.y()) {
                           wrong.add(at + ": " + k.material() + " at " + k.y() + " on its trunk's column");
                        }
                     }

                     Integer kind = pieces.get(key(t.x(), t.z()));
                     greens += kind != null && kind == Commons.OLD_TREE ? 1 : 0;
                     commons += kind != null && kind == Commons.COMMON_TREE ? 1 : 0;
                     woods += kind == null ? 1 : 0;
                  }
               }
            }

            for (CityPlan.Plot p : build.plan.plots()) {
               if ("woodlot".equals(p.use()) && p.outline() == null) {
                  wrong.add(tier + " " + seed + ": a woodlot without an outline");
               }
            }
         }
      }

      System.out.println("VanillaTreeTest: " + trees + " trees (" + greens + " greens' old trees, " + commons + " commons' trees, " + woods
         + " woodlots' full-grown)");
      wrong.stream().limit(20).forEach(w -> System.out.println("VanillaTreeTest " + w));
      assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + wrong.stream().limit(10).toList());
      // (The greens' trees are hand-built templates since 2026-11-16, the village green redone from the user's Gemini
      // pictures: VillageGreenTest checks them; the commons' and woodlots' trees still grow as the game's own.)
      assertTrue(greens == 0 && commons + woods >= 2, greens + " greens' old trees, " + commons + " commons' trees, " + woods + " woodlots' trees");
      assertTrue(commons >= 2, commons + " commons' trees");
      assertTrue(woods >= 10, woods + " woodlots' full-grown trees");
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
