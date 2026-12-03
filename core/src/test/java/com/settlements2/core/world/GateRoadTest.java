/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * R10, Roads step 1 (GateRoads; the user's pick "Farm track"): each road out of an outer gate ends about 100 blocks past
 * it, and nothing outside the walls that had a way loses it: every lot that fronted a road out as watabou made it still
 * fronts a road or a lane, and every farm track starts at a gate road's end.
 */
class GateRoadTest {
   @Test
   void gateRoadsEndPastTheGatesAndNothingIsCutOff() {
      int roads = 0;
      int tracks = 0;
      int lots = 0;
      int longest = 0;
      int bridged = 0;
      List<String> bad = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind land : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(land, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               if (settled.city() == null) {
                  continue;
               }

               String where = tier.id + " " + land + " " + seed;
               CityPlan before;
               CityPlan after;
               // (Gate roads alone: no lanes to the lots outside, OutsideLinks, 1m.28; planned here, not from the cache.)
               OutsideLinks.ON.set(false);
               com.settlements2.core.world.PlanCache.OWN.set(true);
               try {
                  GateRoads.OFF.set(true);
                  try {
                     before = settled.city().blocks();
                  } finally {
                     GateRoads.OFF.set(false);
                  }

                  after = settled.city().blocks();
               } finally {
                  OutsideLinks.ON.remove();
                  com.settlements2.core.world.PlanCache.OWN.remove();
               }
               List<CityPlan.Wall> outer = new ArrayList<>();
               for (CityPlan.Wall w : after.walls()) {
                  if ("outer".equals(w.kind()) || "palisade".equals(w.kind())) {
                     outer.add(w);
                  }
               }

               // Each road from an outer gate ends about END past it (a little more where it had to reach dry ground).
               List<double[]> endsOfGateRoads = new ArrayList<>();
               for (List<double[]> r : after.roads()) {
                  if (r.size() < 2 || !atGate(r.get(0), outer)) {
                     continue;
                  }

                  roads++;
                  double length = GateRoads.cumulative(r)[r.size() - 1];
                  longest = Math.max(longest, (int)length);
                  // (Or carried over a river in its land, one a town: 1h.12, GateRoadBridgeTest.)
                  boolean over = GateRoads.wet(r, GateRoads.cumulative(r), GateRoads.END, length, (x, z) -> terrain.water(x, z));
                  bridged += over ? 1 : 0;
                  if (length > GateRoads.END + 40.0 && !over) {
                     bad.add(where + ": a gate road " + (int)length + " long");
                  }

                  endsOfGateRoads.add(r.get(r.size() - 1));
               }

               // Every farm track starts at a gate road's end.
               for (List<double[]> l : after.lanes()) {
                  if (before.lanes().size() > 0 && containsLine(before.lanes(), l)) {
                     continue;
                  }

                  tracks++;
                  boolean joined = false;
                  for (double[] e : endsOfGateRoads) {
                     joined |= Math.hypot(e[0] - l.get(0)[0], e[1] - l.get(0)[1]) < 0.5;
                  }

                  if (!GateRoads.isTrack(after, l)) {
                     bad.add(where + ": a farm track not known as one (ChunkLayout paves it)");
                  }

                  if (!joined) {
                     bad.add(where + ": a farm track not starting at a gate road's end, at " + (int)l.get(0)[0] + ", " + (int)l.get(0)[1]);
                  }
               }

               // Nothing outside the walls that fronted a road out loses its way.
               List<List<double[]>> ways = new ArrayList<>(after.roads());
               ways.addAll(after.lanes());
               for (CityPlan.Plot q : before.plots()) {
                  if (q.outline() == null || q.outline().size() < 3 || inside(outer, q.outline())) {
                     continue;
                  }

                  if (near(before.roads(), q.outline()) > 8.0) {
                     continue;
                  }

                  lots++;
                  double d = near(ways, q.outline());
                  if (d > 8.0 + 0.01) {
                     bad.add(where + ": " + q.use() + (q.landmark() == null ? "" : " " + q.landmark()) + " at " + (int)q.outline().get(0)[0] + ", "
                        + (int)q.outline().get(0)[1] + " cut off (" + (int)d + " from a way)");
                  }
               }
            }
         }
      }

      System.out.println("GateRoadTest: " + roads + " gate roads (longest " + longest + ", " + bridged + " carried over a river), " + tracks + " farm tracks, " + lots
         + " outside lots on the roads out, all still on a way: " + bad.size() + " faults " + bad.subList(0, Math.min(10, bad.size())));
      assertTrue(roads > 20, "gate roads found: " + roads);
      assertTrue(tracks > 5, "farm tracks made: " + tracks);
      assertTrue(bad.isEmpty(), bad.size() + " faults: " + bad.subList(0, Math.min(10, bad.size())));
   }

   /**
    * In the build plan the chunks are made from (cut to its land, BuildPlan.of), the farm tracks are still known as such,
    * and a chunk on a track lays it as a dirt path following the land (not a trench or a bank).
    */
   @Test
   void tracksAreDirtPathsOnTheLand() {
      int tracks = 0;
      int on = 0;
      int path = 0;
      int worst = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         for (List<double[]> l : build.plan.lanes()) {
            if (!GateRoads.isTrack(build.plan, l)) {
               continue;
            }

            tracks++;
            double[] cum = GateRoads.cumulative(l);
            for (double f : new double[]{0.3, 0.7}) {
               double[] p = GateRoads.at(l, cum, cum[cum.length - 1] * f);
               int cx = Math.floorDiv((int)Math.floor(p[0]), 16);
               int cz = Math.floorDiv((int)Math.floor(p[1]), 16);
               ChunkWork w = build.chunk(cx, cz, real);
               for (ChunkWork.Column col : w.columns) {
                  if (Shapes.polyline(col.x() + 0.5, col.z() + 0.5, l) <= 0.8) {
                     on++;
                     path += col.top() == Material.DIRT_PATH ? 1 : 0;
                     worst = Math.max(worst, Math.abs(col.y() - real.ground(col.x(), col.z())));
                  }
               }
            }
         }
      }

      System.out.println("GateRoadTest tracks: " + tracks + " in the build plans, " + path + " of " + on + " columns on their lines dirt paths, at most "
         + worst + " blocks off the land");
      assertTrue(tracks >= 2, "farm tracks in the build plans: " + tracks);
      assertTrue(path >= on * 0.6, path + " of " + on + " track columns dirt paths");
      assertTrue(worst <= 4, "a track " + worst + " blocks off the land");
   }

   private static boolean atGate(double[] p, List<CityPlan.Wall> outer) {
      for (CityPlan.Wall w : outer) {
         for (double[] g : w.gates()) {
            if (Math.hypot(p[0] - g[0], p[1] - g[1]) <= 10.0) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean inside(List<CityPlan.Wall> outer, List<double[]> ring) {
      double x = 0.0;
      double z = 0.0;
      for (double[] v : ring) {
         x += v[0];
         z += v[1];
      }

      for (CityPlan.Wall w : outer) {
         if (Shapes.inside(w.line(), x / ring.size(), z / ring.size())) {
            return true;
         }
      }

      return false;
   }

   /** The least distance from any of the lot's corners to any of the ways. */
   private static double near(List<List<double[]>> ways, List<double[]> ring) {
      double best = Double.MAX_VALUE;
      for (List<double[]> w : ways) {
         if (w.size() < 2) {
            continue;
         }

         for (double[] v : ring) {
            best = Math.min(best, Shapes.polyline(v[0], v[1], w));
         }
      }

      return best;
   }

   private static boolean containsLine(List<List<double[]>> set, List<double[]> line) {
      for (List<double[]> l : set) {
         if (l.size() == line.size() && java.util.Arrays.equals(l.get(0), line.get(0)) && java.util.Arrays.equals(l.get(l.size() - 1), line.get(line.size() - 1))) {
            return true;
         }
      }

      return false;
   }
}
