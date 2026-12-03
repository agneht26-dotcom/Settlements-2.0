/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Style;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Roads step 8 (docs/ROADS.md §11.4, the user's R12): the pillagers' rough tracks. Each pillagers' site joins a
 * villagers' road by a track of its own, never another pillagers' track nor each other; on each track a BEWARE sign a few
 * blocks in from the road and another before their land, beside the track and clear of every road, on the right of a
 * traveller from the road and facing them; the track rough (earth and loose stone, no ruts).
 */
class RoadSignsTest {
   @Test
   void pillagersJoinAVillagersRoad() {
      SyntheticWorld land = new SyntheticWorld(7L);
      // (A town and its village; two pillagers' sites near each other, a third alone with no villagers' road near.)
      List<Network.Place> places = List.of(new Network.Place(0, 0.0, 0.0, RoadClass.TRADE), new Network.Place(1, 600.0, 0.0, RoadClass.LANE),
         new Network.Place(2, 300.0, 400.0, RoadClass.PILLAGER), new Network.Place(3, 340.0, 460.0, RoadClass.PILLAGER),
         new Network.Place(4, -500.0, -700.0, RoadClass.PILLAGER));
      Network n = Network.plan(places, land);
      // (The third, 860 from the nearest road, gets none: a pillagers' road is 500 at most, 1m.36.)
      assertEquals(2, n.pieces(), "every place joined but the far pillagers' site");
      assertEquals(n.nodes.size() - 2, n.edges.size(), "no loops");
      for (Network.Node v : n.nodes) {
         if (v.site() < 2) {
            continue;
         }

         List<Network.Edge> own = n.edges.stream().filter(e -> e.a() == v.id() || e.b() == v.id()).toList();
         if (v.site() == 4) {
            assertEquals(0, own.size(), "no track to the far pillagers' site");
            continue;
         }

         assertEquals(1, own.size(), "one track to pillagers' site " + v.site());
         Network.Edge e = own.get(0);
         assertEquals(RoadClass.PILLAGER, e.cls(), "a pillagers' track");
         Network.Node to = n.nodes.get(e.a() == v.id() ? e.b() : e.a());
         assertTrue(to.cls() != RoadClass.PILLAGER, "joins a villagers' road, not another pillagers' site or track: " + to);
      }

      // (With no villagers' road at all, the pillagers' sites stay apart.)
      Network apart = Network.plan(List.of(new Network.Place(0, 0.0, 0.0, RoadClass.PILLAGER), new Network.Place(1, 300.0, 0.0, RoadClass.PILLAGER)), land);
      assertEquals(0, apart.edges.size(), "pillagers never joined to each other");
   }

   @Test
   void bewareSigns() {
      // A track (101 points, a block apart) from the pillagers' land (x 0) east to a royal road running north-south at x 100.
      RoadLine track = RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{0, 0}, {100, 0}});
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{100, -200}, {100, 200}});
      List<RoadSigns.Sign> signs = RoadSigns.beware(List.of(track, royal));
      assertEquals(2, signs.size(), "a sign by the road and one by the land: " + signs);
      RoadSigns.Sign road = signs.get(0);
      RoadSigns.Sign far = signs.get(1);
      // (Coming from the road the traveller faces west: their right is north, -z.)
      // (FROM_ROAD in, or a little further while the joined road's verge still reaches it: 1k.13 made royal roads 9 wide,
      // and the sign moved a block in.)
      assertTrue(road.x() <= 100 - RoadSigns.FROM_ROAD && road.x() >= 100 - RoadSigns.FROM_ROAD - 3, "the first a few blocks in from the road: " + road);
      // (Half the track's width and a block and a half out: further since the pillagers' tracks were made twice as wide, 1j.25.)
      int side = (int)Math.floor(-(RoadChunk.half(RoadClass.PILLAGER) + 1.5));
      assertEquals(side, road.z(), "beside the track on the traveller's right");
      assertEquals(RoadSigns.FROM_LAND, far.x(), "the second before the pillagers' land");
      assertEquals(side, far.z());
      for (RoadSigns.Sign s : signs) {
         assertTrue(s.toX() > s.x() + 0.5, "facing the traveller from the road: " + s);
         assertEquals(RoadSigns.BEWARE, s.lines());
         clear(s, List.of(track, royal), track);
      }

      assertEquals(List.of(road), RoadSigns.in(signs, Math.floorDiv(road.x(), 16), Math.floorDiv(road.z(), 16)), "a chunk gets the sign in it");
      assertTrue(RoadSigns.in(signs, 50, 50).isEmpty());

      // A side lane along the track by the road: the first sign moves further in, still clear of every road.
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{80, -6}, {100, -6}});
      List<RoadSigns.Sign> moved = RoadSigns.beware(List.of(track, royal, lane));
      assertEquals(2, moved.size(), "both signs still: " + moved);
      assertTrue(moved.get(0).x() < road.x() && moved.get(0).x() >= road.x() - RoadSigns.SHIFT, "moved in from the lane: " + moved.get(0));
      clear(moved.get(0), List.of(track, royal, lane), track);

      // None on the villagers' roads, on a track too short, or over a bridge.
      assertTrue(RoadSigns.beware(List.of(RoadMergeTest.line(RoadClass.TRACK, 64.0, new double[][]{{0, 0}, {100, 0}}), royal)).isEmpty(), "hamlets' tracks have none");
      assertTrue(RoadSigns.beware(List.of(RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{0, 0}, {10, 0}}))).isEmpty(), "too short for a sign");
      track.flag[100 - RoadSigns.FROM_ROAD] = Profile.WATER;
      assertNull(RoadSigns.at(List.of(track, royal), track, 100 - RoadSigns.FROM_ROAD), "none on a bridge");
   }

   @Test
   void roughTrack() {
      Map<RoadChunk.Top, Integer> temperate = new EnumMap<>(RoadChunk.Top.class);
      Map<RoadChunk.Top, Integer> hot = new EnumMap<>(RoadChunk.Top.class);
      for (int x = 0; x < 100; x++) {
         for (int z = 0; z < 100; z++) {
            temperate.merge(RoadChunk.rough(x, z, Style.Climate.TEMPERATE), 1, Integer::sum);
            hot.merge(RoadChunk.rough(x, z, Style.Climate.HOT), 1, Integer::sum);
         }
      }

      System.out.println("RoadSignsTest: rough track tops, temperate " + temperate + "; hot " + hot);
      assertEquals(List.of(RoadChunk.Top.COARSE_DIRT, RoadChunk.Top.LAND, RoadChunk.Top.DIRT_PATH, RoadChunk.Top.COBBLESTONE,
         RoadChunk.Top.MOSSY_COBBLESTONE), List.copyOf(temperate.keySet()).stream().sorted((a, b) -> order(a) - order(b)).toList(), "earth and loose stone");
      assertTrue(temperate.get(RoadChunk.Top.COARSE_DIRT) > 3000 && temperate.get(RoadChunk.Top.COARSE_DIRT) < 5000, "mostly trodden earth");
      assertTrue(!hot.containsKey(RoadChunk.Top.MOSSY_COBBLESTONE) && !hot.containsKey(RoadChunk.Top.DIRT_PATH), "no moss in the desert");
      assertEquals(0, RoadChunk.verge(RoadClass.PILLAGER), "no verge");
   }

   private static int order(RoadChunk.Top t) {
      return List.of(RoadChunk.Top.COARSE_DIRT, RoadChunk.Top.LAND, RoadChunk.Top.DIRT_PATH, RoadChunk.Top.COBBLESTONE,
         RoadChunk.Top.MOSSY_COBBLESTONE).indexOf(t);
   }

   /** The sign's post off every road's band (its own track's paving included). */
   private static void clear(RoadSigns.Sign s, List<RoadLine> lines, RoadLine own) {
      for (RoadLine o : lines) {
         double reach = o == own ? RoadChunk.half(o.cls) + 0.5 : RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5;
         assertNull(o.nearest(s.x() + 0.5, s.z() + 0.5, reach), "the post clear of the " + o.cls + " road: " + s);
      }
   }
}
