/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 0w.1, the user's pick FM-1 (2026-10-18): "u can use hedges on plains/normal biomes and stone walls on cold/snow biomes
 * as well. also your fence doesnt connect most of the time, build them properly and build them only for flatter
 * terrain". On hills: a field's edge is a hedge in temperate lands, a stone wall in cold ones, a fence in hot ones; and
 * each post meets the posts beside it at a common height (stacked where the next one stands a step up).
 */
class FieldEdgeTest {
   @Test
   void edgesByClimateAndJoined() {
      Map<Style.Climate, Material> wanted = Map.of(Style.Climate.TEMPERATE, Material.FIELD_HEDGE, Style.Climate.COLD, Material.FIELD_WALL,
         Style.Climate.HOT, Material.FIELD_FENCE);
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 4, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 4);
         BuildPlan base = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (Style.Climate climate : Style.Climate.values()) {
            BuildPlan build = base.withStyle(new Style(climate, 0));
            Map<Material, Integer> edges = new EnumMap<>(Material.class);
            Map<Long, Set<Integer>> columns = new HashMap<>();
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (ChunkLayout.fieldEdge(k.material()) || k.material() == Material.BALCONY_GATE) {
                        edges.merge(k.material(), 1, Integer::sum);
                        if (k.material() == wanted.get(climate) || k.material() == Material.BALCONY_GATE) columns.computeIfAbsent(((long)k.x() << 32) ^ (k.z() & 0xffffffffL), q -> new HashSet<>()).add(k.y());
                     }
                  }
               }
            }

            // Side by side posts (a field's, or its gate's) sharing no height: a break in the line.
            int pairs = 0;
            int broken = 0;
            for (Map.Entry<Long, Set<Integer>> e : columns.entrySet()) {
               int x = (int)(e.getKey() >> 32);
               int z = (int)(long)e.getKey().intValue();
               for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
                  Set<Integer> n = columns.get(((long)(x + d[0]) << 32) ^ ((z + d[1]) & 0xffffffffL));
                  if (n == null) {
                     continue;
                  }

                  pairs++;
                  Set<Integer> shared = new HashSet<>(e.getValue());
                  shared.retainAll(n);
                  broken += shared.isEmpty() ? 1 : 0;
               }
            }

            System.out.println("FieldEdgeTest: " + tier + " " + climate + ": " + edges + "; " + pairs + " posts side by side, " + broken + " not meeting");
            // (Pastures keep their wooden fences: FIELD_FENCE is theirs too, and the field edges of the other climates none.)
            assertTrue(edges.getOrDefault(wanted.get(climate), 0) > 100, tier + " " + climate + " " + edges);
            // (FIELD_WALL is the pens' stone wall in every climate too since the user's "stone pen walls", LIST-29 `873c9f5e`:
            // only the hedge is kept to its climate.)
            assertTrue(wanted.get(climate) == Material.FIELD_HEDGE || !edges.containsKey(Material.FIELD_HEDGE), tier + " " + climate + " " + edges);

            // (Hot lands' field fences are the same blocks as the vineyards' trellis posts, rows that step with the land, and
            // the walls' and camps' fences: not measured there.)
            assertTrue(climate == Style.Climate.HOT || broken <= pairs / 100, broken + " of " + pairs + " side by side posts not meeting");
         }
      }
   }
}
