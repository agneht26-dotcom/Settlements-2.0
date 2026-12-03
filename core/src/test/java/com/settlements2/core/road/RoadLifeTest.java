/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.road.RoadPosts.Post;
import com.settlements2.core.world.Style;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.6: the lamp by the road's class (the user's pick: cities and capitals, towns and market towns, villages and
 * hamlets), the templates' names per climate, the turn of a template toward its road, and the roadside life: sparse, each
 * with its whole footprint clear of every road, off the bridges and the other pieces, the same every time.
 */
class RoadLifeTest {
   @Test
   void lampsByTheSizeOfTheSettlementServed() {
      assertEquals(Post.LAMP_CITY, RoadPosts.lamp(RoadClass.ROYAL));
      assertEquals(Post.LAMP_TOWN, RoadPosts.lamp(RoadClass.TRADE));
      assertEquals(Post.LAMP_VILLAGE, RoadPosts.lamp(RoadClass.LANE));
      assertEquals(Post.LAMP_VILLAGE, RoadPosts.lamp(RoadClass.TRACK));
      assertEquals("lamp_city_cold", RoadPosts.name(Post.LAMP_CITY, Style.Climate.COLD));
      assertEquals("well_normal", RoadPosts.name(Post.WELL, Style.Climate.TEMPERATE));
      assertEquals("bench_hot", RoadPosts.name(Post.BENCH, Style.Climate.HOT));
   }

   @Test
   void aTemplateIsTurnedTowardItsRoad() {
      // (A 5-wide bench made facing north, its stand in the middle: road to the east, it runs north-south, its seat facing east.)
      assertArrayEquals(new int[]{10, 10}, RoadPosts.at(Post.BENCH, 10, 10, 0, 2, 0));
      assertArrayEquals(new int[]{8, 10}, RoadPosts.at(Post.BENCH, 10, 10, 0, 0, 0));
      assertArrayEquals(new int[]{10, 8}, RoadPosts.at(Post.BENCH, 10, 10, 1, 0, 0));
      assertArrayEquals(new int[]{10, 12}, RoadPosts.at(Post.BENCH, 10, 10, 1, 4, 0));
      // (Back from the road: a well's depth lies away from it, a lamp's front toward it.)
      assertArrayEquals(new int[]{10, 11}, RoadPosts.at(Post.WELL, 10, 10, 0, 1, 1));
      assertArrayEquals(new int[]{9, 10}, RoadPosts.at(Post.WELL, 10, 10, 1, 1, 1));
      assertArrayEquals(new int[]{10, 9}, RoadPosts.at(Post.LAMP_TOWN, 10, 10, 0, 0, 0));
      assertArrayEquals(new int[]{11, 10}, RoadPosts.at(Post.LAMP_TOWN, 10, 10, 1, 0, 0));
      assertEquals(0, RoadPosts.turns(0));
      assertEquals(3, RoadPosts.turns(3));
      for (Post p : Post.values()) {
         for (int arm = 0; arm < 4; arm++) {
            Set<Long> seen = new HashSet<>();
            for (int[] c : RoadPosts.cells(p, 0, 0, arm)) {
               assertTrue(seen.add((long)c[0] << 32 | c[1] & 0xFFFFFFFFL), p + " cells distinct");
            }

            assertEquals(p.width * p.depth, seen.size());
         }
      }
   }

   @Test
   void roadsideLifeIsSparseClearAndSteady() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {4000, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 400}, {3000, 400}, {3000, 2400}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{500, -800}, {500, -9}});
      RoadLine track = RoadMergeTest.line(RoadClass.TRACK, 64.0, new double[][]{{-600, -800}, {-600, 800}});
      for (int i = 0; i < royal.size(); i++) {
         if (royal.x[i] >= 1000 && royal.x[i] <= 1040) {
            royal.flag[i] = Profile.BRIDGE;
         }
      }

      List<RoadLine> roads = List.of(royal, trade, lane, track);
      List<RoadFurniture.Piece> pieces = RoadFurniture.of(roads);
      List<RoadHubs.Hub> hubs = RoadHubs.of(roads, RoadOptions.DEFAULT);
      List<RoadLife.Spot> spots = RoadLife.of(roads, pieces, hubs);
      assertEquals(spots, RoadLife.of(roads, pieces, hubs), "the same roads give the same spots");
      // (About one in 192 along the royal and trade roads and one in 288 on a lane: some, but far apart.)
      assertTrue(spots.size() >= 15 && spots.size() <= 60, "spots " + spots.size());
      Set<Post> kinds = new HashSet<>();
      int common = 0;
      for (RoadLife.Spot s : spots) {
         kinds.add(s.post());
         common += s.post() == Post.BENCH || s.post() == Post.CAMPFIRE ? 1 : 0;
         assertTrue(s.post().roadside(), "only roadside things: " + s);
         for (int[] c : RoadPosts.cells(s.post(), s.x(), s.z(), s.arm())) {
            for (RoadLine l : roads) {
               assertTrue(l.nearest(c[0] + 0.5, c[1] + 0.5, RoadChunk.half(l.cls)) == null, "off every road's paving: " + s + " cell " + c[0] + "," + c[1]);
            }
         }

         assertTrue(s.x() < 995 || s.x() > 1045 || Math.abs(s.z()) > 20, "none by the bridge: " + s);
         assertTrue(Math.abs(s.x() + 600) > 10 || s.z() > 800 || s.z() < -800, "none on a track: " + s);
         for (RoadLife.Spot o : spots) {
            assertTrue(o == s || Math.hypot(o.x() - s.x(), o.z() - s.z()) >= RoadLife.NEAR_SPOT, "spots far apart: " + s + " " + o);
         }

         for (RoadFurniture.Piece p : pieces) {
            assertTrue(Math.hypot(p.x() - s.x(), p.z() - s.z()) >= RoadLife.NEAR_PIECE, "off the lamps and milestones: " + s + " " + p);
         }
      }

      assertTrue(kinds.contains(Post.BENCH) && kinds.contains(Post.CAMPFIRE), "benches and campfires: " + kinds);
      assertTrue(common * 2 > spots.size(), "mostly benches and campfires: " + common + " of " + spots.size());
      List<RoadLife.Spot> here = RoadLife.in(spots, Math.floorDiv(spots.get(0).x(), 16), Math.floorDiv(spots.get(0).z(), 16));
      assertTrue(here.contains(spots.get(0)));
   }
}
