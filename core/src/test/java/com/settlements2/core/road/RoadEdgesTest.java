/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.17/20/21/22 (the user's answer "By road class"): a royal road hedged both sides, unbroken but by its
 * ends and its bridge; a trade road's hedges and fences by turns; a lane's fences now and then; a pillagers' track's
 * fences now and then with a banner on some; a hamlets' track none; each edge just past the verge, joined block to block
 * on a slanting road, off every other road; the same roads give the same edges.
 */
class RoadEdgesTest {
   @Test
   void edgesByRoadClass() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {400, 0}});
      RoadLine trade = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 100}, {400, 100}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{0, 200}, {2000, 200}});
      RoadLine pillager = RoadMergeTest.line(RoadClass.PILLAGER, 64.0, new double[][]{{0, 300}, {3000, 300}});
      RoadLine track = RoadMergeTest.line(RoadClass.TRACK, 64.0, new double[][]{{0, 400}, {400, 400}});
      // (A bridge on the royal road at x 200 to 220.)
      for (int i = 0; i < royal.size(); i++) {
         if (royal.x[i] >= 200 && royal.x[i] <= 220) {
            royal.flag[i] = Profile.BRIDGE;
         }
      }

      List<RoadLine> roads = List.of(royal, trade, lane, pillager, track);
      List<RoadEdges.Edge> all = edges(roads, -1, 4000, -40, 440);
      List<RoadEdges.Edge> again = edges(roads, -1, 4000, -40, 440);
      assertEquals(all, again, "the same again");

      int[] royalSide = new int[2];
      int tradeHedge = 0;
      int tradeFence = 0;
      int laneFence = 0;
      int pillagerFence = 0;
      int banners = 0;
      for (RoadEdges.Edge e : all) {
         int row = Math.floorDiv(e.z() + 50, 100);
         double d = Math.abs(e.z() + 0.5 - row * 100);
         RoadClass cls = new RoadClass[]{RoadClass.ROYAL, RoadClass.TRADE, RoadClass.LANE, RoadClass.PILLAGER, RoadClass.TRACK}[row];
         assertTrue(d >= RoadEdges.off(cls) && d < RoadEdges.off(cls) + 1.0, "just past the verge: " + e);
         assertEquals(e.z() > row * 100 ? 0 : 2, e.face(), "facing the road: " + e);
         switch (cls) {
            case ROYAL -> {
               assertEquals(RoadEdges.Kind.HEDGE, e.kind());
               royalSide[e.z() > 0 ? 0 : 1]++;
               assertTrue(e.x() < 200 - RoadEdges.OFF_BRIDGE + 1 || e.x() > 220 + RoadEdges.OFF_BRIDGE - 1, "none by the bridge: " + e);
               assertTrue(e.x() >= RoadEdges.END_GAP - 1 && e.x() <= 400 - RoadEdges.END_GAP + 1, "none by its ends: " + e);
            }
            case TRADE -> {
               tradeHedge += e.kind() == RoadEdges.Kind.HEDGE ? 1 : 0;
               tradeFence += e.kind() == RoadEdges.Kind.FENCE ? 1 : 0;
            }
            // (A village's lane and a hamlet's track one kind since 1k.18: fences and hedges now and then, on one side a run.)
            case LANE -> {
               assertTrue(e.kind() == RoadEdges.Kind.FENCE || e.kind() == RoadEdges.Kind.HEDGE, "a lane's fence or hedge: " + e);
               laneFence++;
            }
            case TRACK -> assertTrue(e.kind() == RoadEdges.Kind.FENCE || e.kind() == RoadEdges.Kind.HEDGE, "a track's fence or hedge: " + e);
            case PILLAGER -> {
               pillagerFence += e.kind() == RoadEdges.Kind.FENCE ? 1 : 0;
               banners += e.kind() == RoadEdges.Kind.BANNER ? 1 : 0;
            }
         }
      }

      // The royal road: 400 less its ends and its bridge (about 30), each side.
      for (int s : royalSide) {
         assertTrue(s >= 330 && s <= 380, "the royal road hedged along each side: " + royalSide[0] + ", " + royalSide[1]);
      }

      assertTrue(tradeHedge > 120 && tradeFence > 120, "trade road hedges " + tradeHedge + " and fences " + tradeFence + " by turns");
      // A lane's and a pillagers' track's fences now and then: about one run in four, both sides.
      double laneShare = laneFence / (2.0 * (2000 - 2 * RoadEdges.END_GAP));
      assertTrue(laneShare > 0.05 && laneShare < 0.45, "a lane's fences and hedges now and then: " + laneShare);
      double pillagerShare = (pillagerFence + banners) / (2.0 * (3000 - 2 * RoadEdges.END_GAP));
      assertTrue(pillagerShare > 0.1 && pillagerShare < 0.45, "a pillagers' track's fences now and then: " + pillagerShare);
      assertTrue(banners >= 2 && banners < pillagerFence / 5, "a banner on some: " + banners + " of " + pillagerFence);
   }

   /** A road at 45 degrees: its edge cells joined side to side (a fence's posts join), none on the road or a crossing road. */
   @Test
   void slantingRoadAndACrossing() {
      RoadLine slant = RoadMergeTest.line(RoadClass.TRADE, 64.0, new double[][]{{0, 0}, {300, 300}});
      RoadLine cross = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{0, 300}, {300, 0}});
      List<RoadLine> roads = List.of(slant, cross);
      List<RoadEdges.Edge> all = edges(roads, -20, 320, -20, 320);
      Set<Long> at = new HashSet<>();
      for (RoadEdges.Edge e : all) {
         at.add((long)e.x() << 32 | e.z() & 0xffffffffL);
      }

      int lonely = 0;
      int slanting = 0;
      for (RoadEdges.Edge e : all) {
         double[] q = slant.nearest(e.x() + 0.5, e.z() + 0.5, 20.0);
         boolean mine = q != null && q[0] < RoadEdges.off(RoadClass.TRADE) + 1.0;
         double[] c = cross.nearest(e.x() + 0.5, e.z() + 0.5, RoadChunk.half(RoadClass.LANE) + RoadChunk.verge(RoadClass.LANE) + 1.5);
         assertTrue(c == null || !mine, "off the crossing road: " + e);
         if (!mine || e.kind() != RoadEdges.Kind.FENCE) {
            continue;
         }

         slanting++;
         boolean joined = false;
         for (int[] w : RoadFurniture.WAYS) {
            joined |= at.contains((long)(e.x() + w[0]) << 32 | e.z() + w[1] & 0xffffffffL);
         }

         lonely += joined ? 0 : 1;
      }

      assertTrue(slanting > 100, "fences along the slanting road: " + slanting);
      assertTrue(lonely <= slanting / 20, "joined side to side: " + lonely + " of " + slanting + " alone");
   }

   /**
    * LIST-38 1j.24 (the user, 2026-11-14: "the hedges of a road should extend like 5 blocks around the connected path"): a
    * path that joins a royal road gets the hedge turned about 5 blocks along both its sides, off the path and the road;
    * a lane that does not meet a hedged road gets none of it.
    */
   @Test
   void hedgesTurnAlongAJoiningPath() {
      RoadLine royal = RoadMergeTest.line(RoadClass.ROYAL, 64.0, new double[][]{{0, 0}, {400, 0}});
      RoadLine lane = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{200, 100}, {200, 0}});
      RoadLine alone = RoadMergeTest.line(RoadClass.LANE, 64.0, new double[][]{{300, 300}, {300, 200}});
      List<RoadLine> roads = List.of(royal, lane, alone);
      List<RoadEdges.Edge> all = edges(roads, -1, 400, -40, 340);
      int left = 0;
      int right = 0;
      int farthest = 0;
      for (RoadEdges.Edge e : all) {
         if (e.x() < 150 || e.x() > 250 || e.z() < 0 || e.z() > 20) {
            // (The royal road's own hedges, past the lane's turn.)
            continue;
         }

         double[] l = lane.nearest(e.x() + 0.5, e.z() + 0.5, 20.0);
         if (l != null && l[0] < RoadEdges.off(RoadClass.LANE) + 1.0) {
            assertEquals(RoadEdges.Kind.HEDGE, e.kind());
            assertTrue(l[0] >= RoadEdges.off(RoadClass.LANE), "off the path: " + e);
            assertTrue(royal.nearest(e.x() + 0.5, e.z() + 0.5, RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL) + 0.4) == null,
               "off the road: " + e);
            left += e.x() < 200 ? 1 : 0;
            right += e.x() >= 200 ? 1 : 0;
            farthest = Math.max(farthest, e.z());
         }
      }

      System.out.println("RoadEdgesTest: turned hedges left " + left + ", right " + right + ", farthest z " + farthest);
      assertTrue(left >= 4 && right >= 4, "hedges along both sides of the path: " + left + ", " + right);
      assertTrue(farthest >= (int)RoadEdges.off(RoadClass.ROYAL) + RoadEdges.TURN - 2 && farthest <= (int)RoadEdges.off(RoadClass.ROYAL) + RoadEdges.TURN + 1,
         "about 5 blocks out from the road's own hedge line: " + farthest);
      for (RoadEdges.Edge e : all) {
         if (e.z() > 100 - 40 && e.z() < 340 && e.x() > 250 && e.kind() == RoadEdges.Kind.HEDGE) {
            assertTrue(false, "none along a path that meets no hedged road: " + e);
         }
      }
   }

   private static List<RoadEdges.Edge> edges(List<RoadLine> roads, int minX, int maxX, int minZ, int maxZ) {
      List<RoadEdges.Edge> out = new ArrayList<>();
      for (int cx = Math.floorDiv(minX, 16); cx <= Math.floorDiv(maxX, 16); cx++) {
         for (int cz = Math.floorDiv(minZ, 16); cz <= Math.floorDiv(maxZ, 16); cz++) {
            out.addAll(RoadEdges.in(RoadChunk.near(roads, cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15), cx, cz));
         }
      }

      return out;
   }
}
