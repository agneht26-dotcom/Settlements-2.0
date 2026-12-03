/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The Core work's seventh round: the rich roofs by place (the user's Choices picks of 2026-10-16). A city on plains. */
class CoreRoundSevenTest {
   @Test
   void richRoofsByPlace() {
      Map<Style.Climate, Map<Material, Integer>> roofs = new EnumMap<>(Style.Climate.class);
      // (Two cities since 2026-10-18: one street a roll leaves a single city short of a kind by chance.)
      for (int seed : new int[]{3, 5}) {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, seed);
      BuildPlan base = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      for (Style.Climate climate : new Style.Climate[]{Style.Climate.TEMPERATE, Style.Climate.COLD}) {
         BuildPlan build = base.withStyle(new Style(climate, 0));
         Map<Material, Integer> count = roofs.computeIfAbsent(climate, c -> new EnumMap<>(Material.class));
         int[] b = build.bounds();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  if (Houses.roofing(k.material())) {
                     count.merge(k.material(), 1, Integer::sum);
                  }
               }
            }
         }

      }
      }

      System.out.println("CoreRoundSevenTest: " + roofs);
      Map<Material, Integer> t = roofs.get(Style.Climate.TEMPERATE);
      Map<Material, Integer> c = roofs.get(Style.Climate.COLD);
      // (One roof per street side since the user's answer of 2026-10-17: fewer rolls, so three of the rich wards' four kinds.)
      int rich = (t.containsKey(Material.ROOF_TILE) ? 1 : 0) + (t.containsKey(Material.ROOF_TILE_ROSE) ? 1 : 0) + (t.containsKey(Material.ROOF_TILE_BROWN) ? 1 : 0)
         + (t.containsKey(Material.ROOF_NETHER) ? 1 : 0);
      assertTrue(t.containsKey(Material.ROOF_COPPER) && t.containsKey(Material.ROOF_PRISMARINE) && rich >= 3, "temperate rich and noble roofs: " + t);
      assertTrue(c.containsKey(Material.ROOF_DARKWOOD) && c.containsKey(Material.ROOF_DARK), "cold roofs: " + c);
   }
}
