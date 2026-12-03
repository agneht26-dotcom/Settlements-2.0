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
 * The user's picks of 2026-10-15 (docs/ROOFS.md; HANDOFF §3 item 0r): the houses' roofs by ward and tier (R-1, R-2 tile
 * in three tones on the rich wards' houses, R-6 thatch on the slums' and outside the walls), the castle's towers capped
 * in copper (R-5), and the great buildings' gardens (G-1 to G-7): trees, a gravel path with beds and benches, a hedge and
 * a fountain in big yards; nothing of a garden on its building's footprint. A capital and a city.
 */
class GardenTest {
   @Test
   void roofsAndGardens() {
      Map<String, Integer> n = new HashMap<>();
      int onFootprint = 0;
      int gardens = 0;
      for (Tier tier : new Tier[]{Tier.CAPITAL, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 5);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (CityPlan.Plot plot : build.plan.plots()) {
            gardens += Garden.wanted(plot, build.plan.tier()) ? 1 : 0;
         }

         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               Map<Long, Material> tops = new HashMap<>();
               for (ChunkWork.Column c : work.columns) {
                  tops.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.top());
                  n.merge("top " + c.top(), 1, Integer::sum);
               }

               // (The gardens' trees Minecraft's own since 2026-11-19: counted as their trunks' feet.)
               for (ChunkWork.Tree t : work.trees) {
                  if (t.kind() != null) {
                     n.merge("GARDEN_LOG", 1, Integer::sum);
                     n.merge("GARDEN_LEAVES", 1, Integer::sum);
                     Material top = tops.get(((long)t.x() << 32) ^ (t.z() & 0xffffffffL));
                     onFootprint += top == Material.FOUNDATION_LANDMARK ? 1 : 0;
                  }
               }

               for (ChunkWork.Block k : work.blocks) {
                  n.merge(k.material().name(), 1, Integer::sum);
                  boolean garden = k.material() == Material.GARDEN_LOG || k.material() == Material.GARDEN_LEAVES || k.material() == Material.GARDEN_PLANT;
                  Material top = tops.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                  onFootprint += garden && top == Material.FOUNDATION_LANDMARK ? 1 : 0;
               }
            }
         }
      }

      System.out.println("GardenTest: " + gardens + " gardens; roofs: tile " + n.getOrDefault("ROOF_TILE", 0) + ", rose " + n.getOrDefault("ROOF_TILE_ROSE", 0)
         + ", brown " + n.getOrDefault("ROOF_TILE_BROWN", 0) + ", thatch " + n.getOrDefault("ROOF_THATCH", 0) + ", shingles " + n.getOrDefault("ROOF", 0)
         + ", copper " + n.getOrDefault("ROOF_COPPER", 0) + "; garden trunks' blocks " + n.getOrDefault("GARDEN_LOG", 0) + ", leaves " + n.getOrDefault("GARDEN_LEAVES", 0)
         + ", path blocks " + n.getOrDefault("top GRAVEL", 0) + ", fountain spouts " + n.getOrDefault("TROUGH", 0) + ", on a footprint " + onFootprint);
      assertTrue(gardens >= 2, gardens + " gardens");
      // (Two tones or more of the rich wards' four since the roofs go by street side, the user's answer of 2026-10-17: fewer
      // picks in a city.)
      int tones = (n.getOrDefault("ROOF_TILE", 0) > 0 ? 1 : 0) + (n.getOrDefault("ROOF_TILE_ROSE", 0) > 0 ? 1 : 0) + (n.getOrDefault("ROOF_TILE_BROWN", 0) > 0 ? 1 : 0)
         + (n.getOrDefault("ROOF_NETHER", 0) > 0 ? 1 : 0);
      assertTrue(tones >= 2, "tile roofs in " + tones + " tones");
      assertTrue(n.getOrDefault("ROOF_THATCH", 0) > 0, "thatch");
      assertTrue(n.getOrDefault("ROOF_COPPER", 0) > 0, "copper tower caps");
      assertTrue(n.getOrDefault("GARDEN_LOG", 0) > 0 && n.getOrDefault("GARDEN_LEAVES", 0) > 0, "garden trees");
      assertTrue(n.getOrDefault("top GRAVEL", 0) > 0, "garden paths");
      assertTrue(onFootprint == 0, onFootprint + " garden blocks on a building's footprint");
   }
}
