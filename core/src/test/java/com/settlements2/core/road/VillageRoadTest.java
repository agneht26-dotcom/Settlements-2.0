/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.world.Style;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.18 (the user 2026-11-14: "i want village and hamlet roads to be same, only need 1 type for village
 * and hamlets, i want it to be 5 blocks in width, 3 dirt path block in middle and 1 block of coarse dirt on each side,
 * with fences and hedges from time to time alternating on each side, i also want lamp posts every 32 blocks alternating
 * on sides"): a lane's and a track's cross-section, edges and lamps.
 */
class VillageRoadTest {
   @Test
   void lanesAndTracksOneKind() {
      RoadChunk.Land ground = RoadChunkTest.land(RoadMergeTest.FLAT);
      RoadChunk.Climates climates = (x, z) -> Style.Climate.TEMPERATE;
      for (RoadClass cls : new RoadClass[]{RoadClass.LANE, RoadClass.TRACK}) {
         RoadLine l = RoadMergeTest.line(cls, 64.0, new double[][]{{0, 0.5}, {1600, 0.5}});
         List<RoadLine> lines = List.of(l);
         // The cross-section at x 400 to 415: z by its top.
         Map<Integer, String> across = new TreeMap<>();
         for (RoadChunk.Column c : RoadChunk.chunk(lines, 25, 0, ground, null, climates, RoadMergeTest.FLAT)) {
            if (c.kind() == RoadChunk.PAVED && c.x() == 404) {
               across.put(c.z(), c.top().name());
            }
         }

         for (RoadChunk.Column c : RoadChunk.chunk(lines, 25, -1, ground, null, climates, RoadMergeTest.FLAT)) {
            if (c.kind() == RoadChunk.PAVED && c.x() == 404) {
               across.put(c.z(), c.top().name());
            }
         }

         List<RoadFurniture.Piece> lamps = RoadFurniture.of(lines, RoadOptions.DEFAULT).stream().filter(p -> p.kind() == RoadFurniture.Kind.LAMP).toList();
         int left = (int)lamps.stream().filter(p -> p.z() < 0).count();
         int hedges = 0, fences = 0, north = 0, south = 0;
         for (int cx = 0; cx < 100; cx++) {
            for (int cz = -1; cz <= 0; cz++) {
               for (RoadEdges.Edge e : RoadEdges.in(lines, cx, cz, RoadOptions.DEFAULT)) {
                  hedges += e.kind() == RoadEdges.Kind.HEDGE ? 1 : 0;
                  fences += e.kind() == RoadEdges.Kind.FENCE ? 1 : 0;
                  north += e.z() < 0 ? 1 : 0;
                  south += e.z() > 0 ? 1 : 0;
               }
            }
         }

         System.out.println("VillageRoadTest " + cls + ": across " + across + "; " + lamps.size() + " lamps (" + left + " north), edges " + hedges
            + " hedge " + fences + " fence, " + north + " north " + south + " south");
         assertEquals(5, across.size(), cls + " 5 wide: " + across);
         assertEquals(List.of("COARSE_DIRT", "DIRT_PATH", "DIRT_PATH", "DIRT_PATH", "COARSE_DIRT"), List.copyOf(across.values()), cls + ": " + across);
         // (1600 blocks at 32: about 50, a few short of the ends.)
         assertTrue(lamps.size() >= 44 && lamps.size() <= 51, cls + " lamps every 32: " + lamps.size());
         assertTrue(left > lamps.size() / 3 && left < lamps.size() * 2 / 3, cls + " lamps alternating sides: " + left + " of " + lamps.size());
         assertTrue(hedges > 0 && fences > 0, cls + " hedges and fences: " + hedges + ", " + fences);
         assertTrue(north > 0 && south > 0, cls + " on both sides: " + north + ", " + south);
         assertTrue(hedges + fences < 1600 / 2, cls + " from time to time, not all along: " + (hedges + fences));
      }
   }
}
