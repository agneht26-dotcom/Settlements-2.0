/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1m.66 (the user's named screenshot of 2026-11-20, "desert settlement wall tower block pallete is wrong, fix that", then
 * their pick "C with flat roofs": red brick towers, flat battlement tops): a hot market town's wall towers and gatehouse
 * towers are of WALL_TOWER (red brick in hot lands), with no cone roof over their battlements and their flags flying from
 * their decks; the same town in a temperate land keeps its stone and its roofs.
 */
class DesertTowersTest {
   private static final Set<Material> ROOFS = EnumSet.of(Material.ROOF, Material.ROOF_DARK);

   @Test
   void hotTownTowersBrickAndFlat() {
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 5, 1000.0);
      CityPlan plan = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.MARKET_TOWN, 5).blocks();
      int[] hot = this.count(plan, land, Style.Climate.HOT);
      int[] temperate = this.count(plan, land, Style.Climate.TEMPERATE);
      System.out.printf("DesertTowersTest hot: brick %d, dark %d, roofs %d, flags %d; temperate: brick %d, dark %d, roofs %d, flags %d%n",
         hot[0], hot[1], hot[2], hot[3], temperate[0], temperate[1], temperate[2], temperate[3]);
      assertTrue(hot[0] > 200, "hot towers of brick: " + hot[0]);
      assertEquals(0, hot[1], "no dark stone in a hot town's towers");
      assertEquals(0, hot[2], "no cone roofs over a hot town's towers");
      assertTrue(hot[3] > 0, "the hot towers fly their flags");
      assertEquals(0, temperate[0], "no brick towers in a temperate town");
      assertTrue(temperate[2] > 100, "a temperate town's towers keep their roofs: " + temperate[2]);
      assertTrue(temperate[3] > 0, "and their flags");
   }

   /** {tower brick, tower dark stone, roof blocks over the towers, flag cloth over them} round the town's big stone towers. */
   private int[] count(CityPlan plan, SyntheticTerrain land, Style.Climate climate) {
      BuildPlan build = BuildPlan.of(plan, land).withStyle(new Style(climate, 0));
      RealGround real = CastleTemplateTest.real(land);
      int[] out = new int[4];
      java.util.Set<Long> seen = new java.util.HashSet<>();
      for (WallLayout.Tower t : build.walls.towers) {
         if (t.kind() != WallLayout.Kind.STONE || t.radius() < 2.5 || !t.roof()) {
            continue;
         }

         double reach = t.radius() + 4.0;
         for (int cx = Math.floorDiv((int)Math.floor(t.x() - reach), 16); cx <= Math.floorDiv((int)Math.ceil(t.x() + reach), 16); cx++) {
            for (int cz = Math.floorDiv((int)Math.floor(t.z() - reach), 16); cz <= Math.floorDiv((int)Math.ceil(t.z() + reach), 16); cz++) {
               for (ChunkWork.Block b : build.chunk(cx, cz, real).blocks) {
                  double d = Math.hypot(b.x() + 0.5 - t.x(), b.z() + 0.5 - t.z());
                  long key = ((long)b.x() << 40) ^ ((long)b.y() << 20) ^ (b.z() & 0xFFFFF) ^ ((long)b.material().ordinal() << 56);
                  if (d > reach || !seen.add(key)) {
                     continue;
                  }

                  if (d <= t.radius() + 1.0 && b.y() <= t.top() + 2) {
                     out[0] += b.material() == Material.WALL_TOWER ? 1 : 0;
                     out[1] += b.material() == Material.WALL_DARK && d <= t.radius() - 0.5 && b.y() > t.top() - 6 ? 1 : 0;
                  }

                  out[2] += ROOFS.contains(b.material()) && b.y() > t.top() && d <= t.radius() + 2.0 ? 1 : 0;
                  out[3] += b.material() == Material.FLAG_CLOTH && b.y() > t.top() ? 1 : 0;
               }
            }
         }
      }

      return out;
   }
}
