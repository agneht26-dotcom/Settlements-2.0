/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.16 (the user: "i saw roads going too close to settlements that doesnt need connecting, so it needs
 * better settlement avoiding"; picks: "forbidden", 32 blocks from the edge): every settlement planned, the roads
 * routed twice, without the band and with it (PlanCost.BAND from the edge of a settlement's built ground closed to a
 * road not joining it; one with no way round routed with it dear): with it, few of the roads' points lie in the band
 * of a settlement they do not join (where a road's smoothing cuts a corner, or one had no way round), and every road is
 * still routed.
 */
class RoadBandTest {
   @Test
   void roadsKeepOffTheSettlementsTheyDoNotJoin() {
      // (The first of these maps with a road passing a settlement it does not join: since 1m.69's wider spacing (the
      // user's pick "Looser cap (75%)", 2026-11-21) seed 7's map has none.)
      SyntheticWorld land = null;
      Atlas atlas = null;
      com.settlements2.core.city.CityPlan[] plans = null;
      Network n = null;
      RoadPlan without = null;
      RoadPlan with = null;
      int[] a = null;
      int[] b = null;
      for (long seed : new long[]{7L, 3L, 5L, 11L, 13L}) {
         land = new SyntheticWorld(seed);
         Atlas.Options o = new Atlas.Options();
         o.half = 1024.0;
         atlas = Atlas.plan(land, seed, o);
         plans = this.plans(land, atlas);
         List<Network.Place> places = new ArrayList<>();
         for (Atlas.Site s : atlas.sites) {
            RoadClass c = Network.classOf(s.tier());
            if (c != null) {
               places.add(new Network.Place(s.id(), s.x(), s.z(), c));
            }
         }

         n = Network.plan(places, land);
         com.settlements2.core.city.CityPlan[] planned = plans;
         without = RoadPlan.route(atlas, n, land, 8, id -> planned[id], null, null, 1.0, List.of());
         a = this.count(atlas, n, without);
         System.out.println("RoadBandTest: seed " + seed + ", " + a[0] + " points in the band of a settlement a road does not join");
         if (a[0] == 0) {
            continue;
         }

         with = RoadPlan.route(atlas, n, land, 8, id -> planned[id], null, null, PlanCost.BAND_FACTOR, List.of());
         b = this.count(atlas, n, with);
         // (And one of those roads with a way round: on seed 3's map, since the atlas's sea and river rules of 2026-11-29,
         // the one such road's end lies in another's band, so it goes in dear, the same with the band as without: 629 of 629.)
         if (b[0] - b[5] < a[0]) {
            break;
         }

         System.out.println("RoadBandTest: seed " + seed + ": its " + (b[0] - b[5]) + " are all on roads with an end in another's band");
      }

      com.settlements2.core.city.CityPlan[] plans0 = plans;
      if (with == null) {
         with = RoadPlan.route(atlas, n, land, 8, id -> plans0[id], null, null, PlanCost.BAND_FACTOR, List.of());
         b = this.count(atlas, n, with);
      }

      System.out.println("RoadBandTest: " + n.roads.size() + " roads; points in the band of a settlement they do not join: " + a[0] + " of " + a[1]
         + " without the band, " + b[0] + " of " + b[1] + " with it (BAND " + (int)PlanCost.BAND + " closed, else x" + PlanCost.BAND_FACTOR + "); not routed " + a[2] + " / "
         + b[2] + "; length " + a[3] + " / " + b[3] + "; " + b[4] + " routed with the band dear (no way round: an end in another's band), " + b[5]
         + " points in a band on the others");
      System.out.println("RoadBandTest with the band: " + this.why(atlas, n, with));
      assertEquals(a[2], b[2], "roads not routed");
      assertTrue(a[0] > 0, "no road came near a settlement it does not join: the test shows nothing");
      // (A road that found its way round has none in a band, smoothing aside; one whose end lies in another's band
      // went in dear, to its end: counted, not failed.)
      assertTrue(b[5] <= 3, "points in a band on roads routed round the bands: " + b[5]);
      assertTrue(b[0] < a[0], "the band keeps the roads off: " + b[0] + " of " + a[0]);

      // (Structures, the pick "All structures": a 24-block box laid across the middle of the longest road; routed again,
      // it keeps BAND off the box, or, with no way round, goes by it dear.)
      RoadPlan.Trunk longest = null;
      for (RoadPlan.Trunk t : with.trunks) {
         if (t.line != null && (longest == null || t.line.size() > longest.line.size())) {
            longest = t;
         }
      }

      int mid = longest.line.size() / 2;
      int mx = (int)Math.floor(longest.line.x[mid]);
      int mz = (int)Math.floor(longest.line.z[mid]);
      int[] box = {mx - 12, mz - 12, mx + 11, mz + 11};
      RoadPlan kept = RoadPlan.route(atlas, n, land, 8, id -> plans0[id], null, null, PlanCost.BAND_FACTOR, List.of(box));
      RoadPlan.Trunk again = kept.trunks[longest.road];
      int close = 0;
      for (int i = 0; again.line != null && i < again.line.size(); i++) {
         double dx = Math.max(0.0, Math.max(box[0] - again.line.x[i], again.line.x[i] - (box[2] + 1)));
         double dz = Math.max(0.0, Math.max(box[1] - again.line.z[i], again.line.z[i] - (box[3] + 1)));
         close += Math.hypot(dx, dz) < PlanCost.BAND - 2.0 ? 1 : 0;
      }

      System.out.println("RoadBandTest structure: a box at " + mx + "," + mz + " across road " + longest.road + " (" + longest.line.size() + " points): routed again "
         + (again.line == null ? "not at all" : again.line.size() + " points, " + close + " within " + (int)PlanCost.BAND + " of the box" + (again.near ? " (no way round: dear)" : "")));
      assertTrue(kept.byStructure(mx, mz), "the box's cells kept off");
      assertTrue(again.line != null, "the road still routed");
      assertTrue(again.near || close == 0, close + " points within BAND of the box");
   }

   private com.settlements2.core.city.CityPlan[] plans(SyntheticWorld land, Atlas atlas) {
      com.settlements2.core.city.CityPlan[] plans = new com.settlements2.core.city.CityPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         plans[s.id()] = settlement.blocks(atlas.territory(s));
      });
      return plans;
   }

   /**
    * Where the points left in a band are: how far from the built ground (blocks, to 4), and how many on another road
    * (within 6 of another road's line: a road may keep to one routed before it).
    */
   private String why(Atlas atlas, Network n, RoadPlan plan) {
      java.util.Map<Integer, Integer> depth = new java.util.TreeMap<>();
      int onOther = 0;
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            continue;
         }

         Set<Integer> joined = new HashSet<>();
         for (int node : n.roads.get(t.road).nodes()) {
            if (n.nodes.get(node).site() >= 0) {
               joined.add(n.nodes.get(node).site());
            }
         }

         for (int i = 0; i < t.line.size(); i++) {
            double x = t.line.x[i];
            double z = t.line.z[i];
            for (Atlas.Site s : atlas.sites) {
               PlanCost c = plan.cost(s.id());
               if (c == null || joined.contains(s.id()) || !c.near(x, z)) {
                  continue;
               }

               int d = 99;
               for (int dx = -40; dx <= 40; dx += 2) {
                  for (int dz = -40; dz <= 40; dz += 2) {
                     if (c.closed(x + dx, z + dz)) {
                        d = Math.min(d, (int)Math.round(Math.hypot(dx, dz)));
                     }
                  }
               }

               depth.merge(d / 4 * 4, 1, Integer::sum);
               boolean other = false;
               for (RoadPlan.Trunk u : plan.trunks) {
                  if (u != t && u.line != null) {
                     for (int k = 0; k < u.line.size() && !other; k++) {
                        other = Math.hypot(u.line.x[k] - x, u.line.z[k] - z) < 6.0;
                     }
                  }
               }

               onOther += other ? 1 : 0;
               break;
            }
         }
      }

      int raw = 0;
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            continue;
         }

         Set<Integer> joined = new HashSet<>();
         for (int node : n.roads.get(t.road).nodes()) {
            if (n.nodes.get(node).site() >= 0) {
               joined.add(n.nodes.get(node).site());
            }
         }

         for (double[] p : t.route) {
            for (Atlas.Site s : atlas.sites) {
               PlanCost c = plan.cost(s.id());
               if (c != null && !joined.contains(s.id()) && c.near(p[0], p[1])) {
                  raw++;
                  break;
               }
            }
         }
      }

      // (Per road: its in-band points' places along its line, and how far they lie off the route's own polyline.)
      StringBuilder where = new StringBuilder();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            continue;
         }

         Set<Integer> joined = new HashSet<>();
         for (int node : n.roads.get(t.road).nodes()) {
            if (n.nodes.get(node).site() >= 0) {
               joined.add(n.nodes.get(node).site());
            }
         }

         int first = -1;
         int last = -1;
         int count = 0;
         double off = 0.0;
         for (int i = 0; i < t.line.size(); i++) {
            for (Atlas.Site s : atlas.sites) {
               PlanCost c = plan.cost(s.id());
               if (c != null && !joined.contains(s.id()) && c.near(t.line.x[i], t.line.z[i])) {
                  first = first < 0 ? i : first;
                  last = i;
                  count++;
                  double best = Double.MAX_VALUE;
                  for (int k = 0; k + 1 < t.route.size(); k++) {
                     double[] a = t.route.get(k);
                     double[] b = t.route.get(k + 1);
                     double dx = b[0] - a[0];
                     double dz = b[1] - a[1];
                     double l2 = dx * dx + dz * dz;
                     double u = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((t.line.x[i] - a[0]) * dx + (t.line.z[i] - a[1]) * dz) / l2));
                     best = Math.min(best, Math.hypot(t.line.x[i] - a[0] - dx * u, t.line.z[i] - a[1] - dz * u));
                  }

                  off = Math.max(off, best);
                  break;
               }
            }
         }

         if (count > 0) {
            where.append(" [road ").append(t.road).append(" ").append(t.cls).append(": ").append(count).append(" points, ").append(first).append("..").append(last)
               .append(" of ").append(t.line.size()).append(", off its route by up to ").append(Math.round(off)).append("; route ").append(t.route.size())
               .append(" points, from ").append(Math.round(t.from[0])).append(",").append(Math.round(t.from[1])).append(" route[0] ")
               .append(Math.round(t.route.get(0)[0])).append(",").append(Math.round(t.route.get(0)[1])).append("]");
         }
      }

      return "distance from the built ground (to 4) " + depth + ", " + onOther + " on another road; " + raw + " of the routes' own points (before smoothing) in a band;" + where;
   }

   /**
    * {points in an unjoined settlement's band, points, roads not routed, blocks long, roads routed with the band dear,
    * points in a band on the roads routed round the bands}.
    */
   private int[] count(Atlas atlas, Network n, RoadPlan plan) {
      int in = 0;
      int points = 0;
      int failed = 0;
      int near = 0;
      int strict = 0;
      double length = 0.0;
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            failed++;
            continue;
         }

         near += t.near ? 1 : 0;
         Set<Integer> joined = new HashSet<>();
         for (int node : n.roads.get(t.road).nodes()) {
            if (n.nodes.get(node).site() >= 0) {
               joined.add(n.nodes.get(node).site());
            }
         }

         for (int i = 0; i < t.line.size(); i++) {
            points++;
            if (i > 0) {
               length += Math.hypot(t.line.x[i] - t.line.x[i - 1], t.line.z[i] - t.line.z[i - 1]);
            }

            for (Atlas.Site s : atlas.sites) {
               PlanCost c = plan.cost(s.id());
               if (c != null && !joined.contains(s.id()) && c.near(t.line.x[i], t.line.z[i])) {
                  in++;
                  strict += t.near ? 0 : 1;
                  break;
               }
            }
         }
      }

      return new int[]{in, points, failed, (int)length, near, strict};
   }
}
