/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Camps;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.32 (the user's screenshot of 2026-11-14, 21:06: "no lamp post should generate right in front of the
 * raodside camp, put some beds inside those road side camp tents") and 1k.6 (beds in the pillagers' tents, the same
 * tent): no lamp on a travellers' camp or right before it, and a bed (head and foot) in each of its three tents.
 */
class CampLampBedTest {
   @Test
   void noLampBeforeACampAndABedInEachTent() {
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {6000, 0}});
      List<RoadLine> lines = List.of(trade);
      List<Waystations.Camp> camps = Waystations.camps(lines, RoadMergeTest.FLAT, box -> true, List.of(), RoadOptions.DEFAULT);
      List<RoadFurniture.Piece> road = RoadFurniture.of(lines, RoadOptions.DEFAULT);
      List<RoadFurniture.Piece> side = RoadFurniture.roadside(lines, road, List.of(), camps, RoadOptions.DEFAULT);
      List<RoadFurniture.Piece> built = new ArrayList<>(road);
      built.removeIf(p -> RoadFurniture.beforeCamp(p, camps));
      built.addAll(side);
      int before = 0;
      long campLamps = side.stream().filter(p -> p.kind() == RoadFurniture.Kind.CAMP_LAMP).count();
      for (RoadFurniture.Piece p : built) {
         before += RoadFurniture.beforeCamp(p, camps) ? 1 : 0;
      }

      int beds = 0, feet = 0;
      for (Waystations.Camp c : camps) {
         int[] b = c.box();
         List<ChunkWork.Block> blocks = new ArrayList<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               blocks.addAll(Camps.travellers(c.x(), c.z(), c.way(), c.base(), cx * 16, cz * 16));
            }
         }

         beds += (int)blocks.stream().filter(k -> k.material() == Material.BED_HEAD).count();
         feet += (int)blocks.stream().filter(k -> k.material() == Material.BED_FOOT).count();
      }

      System.out.println("CampLampBedTest: " + camps.size() + " camps, " + campLamps + " camp lamps, " + before + " lamps on or before a camp, "
         + beds + " beds");
      assertTrue(camps.size() >= 2, "camps along 6000 blocks of trade road: " + camps.size());
      assertTrue(campLamps >= 1, "camps keep a lamp, by their far end");
      assertEquals(0, before, "lamps on or right before a camp");
      assertEquals(3 * camps.size(), beds, "a bed in each of the three tents");
      assertEquals(beds, feet, "each bed whole");
   }
}
