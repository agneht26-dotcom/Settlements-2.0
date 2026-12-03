/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * ChatGPT's landmarks audited (the user's 0s.21: "appropriate decorations and beds and workbenches if they dont already
 * have any, fix any unreachable workstations, beds etc."): per kind, its beds, workstations, chests, light and
 * decorations, and how many beds and workstations have no free block before them.
 */
class LandmarkAuditTest {
   static long key(int x, int y, int z) { return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF); }

   @Test
   void landmarksFurnished() {
      Map<String, Map<String, Integer>> kinds = new TreeMap<>();
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!LandmarkBuilder.builds(plot) || plot.footprint() == null) {
               continue;
            }

            double[] mid = Shapes.centre(plot.footprint());
            build.chunk(Math.floorDiv((int)Math.floor(mid[0]), 16), Math.floorDiv((int)Math.floor(mid[1]), 16), real);
            LandmarkLayout.Built built = build.landmarks.get(p);
            if (built == null || built.blocks().isEmpty()) {
               continue;
            }

            Map<String, Integer> c = kinds.computeIfAbsent((tier.walled() ? "" : "village ") + plot.landmark(), k -> new TreeMap<>());
            c.merge("built", 1, Integer::sum);
            // (Graves: ChatGPT's churchyard headstones, a rich wall block over a paving slab beside it.)
            int graves = 0;
            for (ChunkWork.Block k : built.blocks()) {
               if (k.material() == Material.PAVING && k.shape() == Material.Shape.SLAB) {
                  graves++;
               }
            }

            c.merge("with graves", graves > 0 ? 1 : 0, Integer::sum);
            c.merge("graves", graves, Integer::sum);
            for (ChunkWork.Thing k : built.things()) {
               c.merge(k.kind() == ChunkWork.Thing.PAINTING ? "painting" : k.kind() == ChunkWork.Thing.FRAME ? "frame" : "stand", 1, Integer::sum);
            }
            Map<Long, ChunkWork.Block> at = new HashMap<>();
            for (ChunkWork.Block k : built.blocks()) {
               at.put(key(k.x(), k.y(), k.z()), k);
            }

            for (ChunkWork.Block k : built.blocks()) {
               String m = k.material().name();
               c.merge(m, 1, Integer::sum);
               // Beds and workstations with nothing walkable before them: no free block beside them at their level.
               boolean usable = k.material() == Material.BED_HEAD || k.material() == Material.WORKSTATION || k.material() == Material.CHEST
                  || k.material() == Material.FURNACE || k.material() == Material.SACRED_STATION;
               if (usable) {
                  boolean free = false;
                  for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     ChunkWork.Block side = at.get(key(k.x() + n[0], k.y(), k.z() + n[1]));
                     ChunkWork.Block over = at.get(key(k.x() + n[0], k.y() + 1, k.z() + n[1]));
                     ChunkWork.Block under = at.get(key(k.x() + n[0], k.y() - 1, k.z() + n[1]));
                     free |= (side == null || side.material() == Material.CARPET) && over == null && under != null;
                  }

                  c.merge(free ? m + " reachable" : m + " SHUT IN", 1, Integer::sum);
               }
            }
         }
      }

      for (var e : kinds.entrySet()) {
         StringBuilder line = new StringBuilder("LandmarkAuditTest: " + e.getKey() + ":");
         for (String m : new String[]{"built", "BED_HEAD", "BED_HEAD reachable", "BED_HEAD SHUT IN", "WORKSTATION", "WORKSTATION SHUT IN", "SACRED_STATION",
            "CHEST", "CHEST SHUT IN", "FURNACE", "BARREL", "LANTERN", "LANTERN_HANGING", "SACRED_CANDLE", "CANDLE", "CARPET", "FLOWER_POT", "TABLE",
            "BENCH", "BOOKSHELF", "BANNER", "painting", "frame", "with graves", "graves", "SACRED_STATION SHUT IN", "FURNACE SHUT IN"}) {
            if (e.getValue().containsKey(m)) {
               line.append(' ').append(m).append(' ').append(e.getValue().get(m));
            }
         }

         System.out.println(line);
      }
   }
}
