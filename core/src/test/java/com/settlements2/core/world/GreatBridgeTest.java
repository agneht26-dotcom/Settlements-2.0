/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The great bridges' buildings (the user's picks BR-6, BR-7, BR-8 of 2026-10-17): on cities' and capitals' stone bridges
 * a gate tower at the town end with the road open through it; on the widest, houses and shops along both sides, the road
 * open between; a chapel with a bell on a pier.
 */
class GreatBridgeTest {
   @Test
   void towersHousesAndAChapel() {
      int great = 0;
      int towers = 0;
      int passages = 0;
      int chapels = 0;
      int bells = 0;
      int houses = 0;
      int walls = 0;
      int doors = 0;
      int blockedRoad = 0;
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 3; seed <= 12; seed++) { // (to 12 since 2026-10-18: the bigger castles turned the rivers' crossings off the axes)
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (StreetLayout.Bridge b : build.streets.bridges) {
               if (b.towerAt() < 0) {
                  continue;
               }

               great++;
               Map<Long, ChunkWork.Block> at = new HashMap<>();
               double[] box = Shapes.box(b.line());
               for (int cx = Math.floorDiv((int)box[0] - 12, 16); cx <= Math.floorDiv((int)box[2] + 12, 16); cx++) {
                  for (int cz = Math.floorDiv((int)box[1] - 12, 16); cz <= Math.floorDiv((int)box[3] + 12, 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                     }
                  }
               }

               int deck = b.deck();
               double[] t = b.line().get(b.towerAt());
               int tx = (int)Math.floor(t[0]);
               int tz = (int)Math.floor(t[1]);
               // Its vault over the road and its roof.
               ChunkWork.Block vault = at.get(GateStepTest.key(tx, deck + 5, tz));
               ChunkWork.Block roof = at.get(GateStepTest.key(tx, deck + ChunkLayout.BRIDGE_TOWER, tz));
               towers += vault != null && vault.material() == Material.BRIDGE && roof != null && roof.material() == Material.BRIDGE ? 1 : 0;
               boolean open = true;
               for (int k = deck + 1; k <= deck + 3; k++) {
                  ChunkWork.Block q = at.get(GateStepTest.key(tx, k, tz));
                  open &= q == null || q.material() == Material.LANTERN_HANGING;
               }

               passages += open ? 1 : 0;
               if (b.chapelAt() >= 0) {
                  chapels++;
                  for (ChunkWork.Block k : at.values()) {
                     bells += k.material() == Material.BELL && k.y() == deck + 8 ? 1 : 0;
                  }
               }

               if (!b.houses().isEmpty()) {
                  houses += b.houses().size();
                  for (java.util.List<double[]> fp : b.houses()) {
                     int w = 0;
                     int dd = 0;
                     for (ChunkWork.Block k : at.values()) {
                        if (k.y() > deck && Shapes.inside(fp, k.x() + 0.5, k.z() + 0.5)) {
                           w += Houses.roofing(k.material()) || k.material().name().startsWith("HOUSE_") ? 1 : 0;
                           dd += k.material() == Material.DOOR_LOWER ? 1 : 0;
                        }
                     }

                     walls += w;
                     doors += dd > 0 ? 1 : 0;
                     double[] fb = Shapes.box(fp);
                     if (dd == 0) {
                        System.out.println(String.format("GreatBridgeTest: %s %d house with no door, %.0f %.0f to %.0f %.0f, deck %d, %d wall blocks", tier.id, seed, fb[0],
                           fb[1], fb[2], fb[3], deck, w));
                     }

                  }

                  // The road between the houses open: nothing on the deck's middle line a block or two over it.
                  for (int i = b.waterFrom() + 2; i < b.waterTo() - 1; i++) {
                     if (Math.abs(i - b.towerAt()) <= StreetLayout.TOWER_HALF) {
                        continue;
                     }

                     double[] p = b.line().get(i);
                     for (int k = deck + 1; k <= deck + 2; k++) {
                        ChunkWork.Block q = at.get(GateStepTest.key((int)Math.floor(p[0]), k, (int)Math.floor(p[1])));
                        blockedRoad += q != null && q.material() != Material.LANTERN_HANGING && q.material() != Material.LANTERN ? 1 : 0;
                     }
                  }
               }
            }
         }
      }

      System.out.println("GreatBridgeTest: " + great + " great bridges, " + towers + " gate towers, " + passages + " open through, " + chapels + " chapels ("
         + bells + " bells), " + houses + " houses (" + walls + " wall and roof blocks, " + doors + " doors), road blocked at " + blockedRoad);
      assertTrue(great >= 2 && towers == great && passages == great, towers + " towers and " + passages + " passages on " + great + " great bridges");
      assertTrue(chapels >= 1 && bells >= 1, chapels + " chapels, " + bells + " bells");
      assertTrue(houses >= 4 && walls > houses * 40 && doors >= houses, houses + " houses, " + walls + " wall blocks, " + doors + " doors");
      assertTrue(blockedRoad == 0, "the road on the bridge blocked at " + blockedRoad);
   }
}
