/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

/**
 * The 36th list's 1h.12 (the user: "atleast 1 bridge should be built for towns, market towns, city and capital, even if
 * its not a river sided or split settlement"; picks "a bridge ... if they are near a river" and "River within its
 * fields: a river inside the town's land or its fields; a road from the nearest gate over it on a stone bridge"): a walled
 * town's road out ends END past its gate; with a river further out in its land, and no bridge in the town yet, the road
 * that meets a river soonest goes on over it to BANK past the far bank; one road only; none when a street already crosses
 * water, nor for a village (bridge off), nor over water with no dry bank before the road's end.
 */
class GateRoadBridgeTest {
   private static final CityPlan.Wall WALL = new CityPlan.Wall("outer",
      List.of(new double[]{-50, -50}, new double[]{50, -50}, new double[]{50, 50}, new double[]{-50, 50}),
      List.of(true, true, true, true), List.of(), List.of(new double[]{50, 0}, new double[]{-50, 0}));
   private static final List<double[]> EAST = List.of(new double[]{50, 0}, new double[]{650, 0});
   private static final List<double[]> WEST = List.of(new double[]{-50, 0}, new double[]{-650, 0});

   private static double end(GateRoads.Trimmed t, double sign) {
      for (List<double[]> r : t.roads()) {
         double[] e = r.get(r.size() - 1);
         if (Math.signum(e[0]) == sign) {
            return e[0];
         }
      }

      throw new AssertionError("no road that way");
   }

   @Test
   void aRoadOutIsCarriedOverTheRiver() {
      BiPredicate<Double, Double> river = (x, z) -> x >= 250.0 && x < 270.0;
      GateRoads.Trimmed plain = GateRoads.trim(List.of(EAST), List.of(WALL), List.of(), List.of(), river, List.of(), false);
      assertEquals(150.0, end(plain, 1.0), 1.0, "a village's (or none asked): END past the gate");

      GateRoads.Trimmed carried = GateRoads.trim(List.of(EAST), List.of(WALL), List.of(), List.of(), river, List.of(), true);
      double e = end(carried, 1.0);
      System.out.println("GateRoadBridgeTest: carried to " + e);
      assertTrue(e >= 270.0 + GateRoads.BANK - GateRoads.RIVER && e <= 270.0 + GateRoads.BANK + 2.0, "BANK past the far bank: " + e);
      assertFalse(river.test(e, 0.0), "its end on dry ground");
      List<double[]> r = carried.roads().get(0);
      assertTrue(GateRoads.wet(r, GateRoads.cumulative(r), 0.0, GateRoads.cumulative(r)[r.size() - 1], river), "over the river");
   }

   @Test
   void theRoadThatMeetsARiverSoonestOnly() {
      // (East: a river 350 past its gate; west: one 230 past: the west road is carried, the east one ends as before.)
      BiPredicate<Double, Double> rivers = (x, z) -> x >= 400.0 && x < 420.0 || x <= -280.0 && x > -300.0;
      GateRoads.Trimmed t = GateRoads.trim(List.of(EAST, WEST), List.of(WALL), List.of(), List.of(), rivers, List.of(), true);
      assertEquals(150.0, end(t, 1.0), 1.0, "the east road as before");
      assertTrue(end(t, -1.0) <= -300.0 - GateRoads.BANK + GateRoads.RIVER, "the west road over its river: " + end(t, -1.0));
   }

   @Test
   void noneWhereTheTownHasABridgeOrNoBank() {
      BiPredicate<Double, Double> river = (x, z) -> x >= 250.0 && x < 270.0 || x >= -4.0 && x < 4.0 && z > 10.0 && z < 20.0;
      List<double[]> street = List.of(new double[]{-30, 15}, new double[]{30, 15});
      GateRoads.Trimmed t = GateRoads.trim(List.of(EAST), List.of(WALL), List.of(), List.of(), river, List.of(street), true);
      assertEquals(150.0, end(t, 1.0), 1.0, "a street over water already: no other");

      // (Water to the road's end: no far bank, no bridge.)
      BiPredicate<Double, Double> sea = (x, z) -> x >= 600.0;
      GateRoads.Trimmed s = GateRoads.trim(List.of(EAST), List.of(WALL), List.of(), List.of(), sea, List.of(), true);
      assertEquals(150.0, end(s, 1.0), 1.0, "no bank before the end: as before");
   }

   /** The distance from a point to a line (blocks). */
   private static double off(List<double[]> line, double x, double z) {
      double best = Double.MAX_VALUE;
      for (int i = 0; i + 1 < line.size(); i++) {
         double[] a = line.get(i);
         double[] b = line.get(i + 1);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
         best = Math.min(best, Math.hypot(x - a[0] - dx * t, z - a[1] - dz * t));
      }

      return best;
   }

   /**
    * In planned towns set back from a river (its land reaching over it, no street crossing it): a gate road is carried
    * over, a stone bridge on it, and the bridge, its ramps included, ends before the road does (the Roads mod's road
    * joins it on the ground, no step at the join).
    */
   @Test
   void aPlannedTownsRoadIsCarriedOnAStoneBridge() {
      int carried = 0;
      int tried = 0;
      List<String> bad = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.MARKET_TOWN}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            for (double[] at : new double[][]{{260, 0}, {-260, 0}, {0, 260}, {0, -260}}) {
               if (terrain.water(at[0], at[1])) {
                  continue;
               }

               var settled = SettlementPlanner.builtIn().plan(terrain, at[0], at[1], tier, seed);
               if (settled.city() == null) {
                  continue;
               }

               tried++;
               String where = tier.id + " " + seed + " at " + (int)at[0] + "," + (int)at[1];
               CityPlan plan = settled.city().blocks();
               BuildPlan build = null;
               for (int k = 0; k < plan.roads().size(); k++) {
                  List<double[]> r = plan.roads().get(k);
                  double[] cum = GateRoads.cumulative(r);
                  double length = cum[r.size() - 1];
                  if (r.size() < 2 || !GateRoads.wet(r, cum, GateRoads.END, length, (x, z) -> terrain.water(x, z))) {
                     continue;
                  }

                  carried++;
                  if (build == null) {
                     build = BuildPlan.of(settled.blocks(), settled.land());
                  }

                  // (The road as built: its gate's end run straight out from the gate's front and back onto it
                  // (BuildPlan.frontRoads, 1n.9), the bridge laid on that; the planned one lay up to 6 off it, 2026-11-29.)
                  if (build.plan.roads().size() == plan.roads().size()) {
                     r = build.plan.roads().get(k);
                  }

                  double[] end = r.get(r.size() - 1);
                  StreetLayout.Bridge on = null;
                  double nearest = Double.MAX_VALUE;
                  for (StreetLayout.Bridge br : build.streets.bridges) {
                     double far = 0.0;
                     for (double[] p : br.line()) {
                        far = Math.max(far, off(r, p[0], p[1]));
                     }

                     nearest = Math.min(nearest, far);
                     // (Within 8: over the water a bridge runs straight from bank to bank where its road bends, StreetLayout.)
                     if (far <= 8.0) {
                        on = br;
                     }
                  }

                  if (on == null) {
                     double[] river = GateRoads.river(r, cum, GateRoads.END, length, (x, z) -> terrain.water(x, z));
                     bad.add(where + ": a road " + (int)length + " long carried over water with no bridge on it (its water "
                        + (river == null ? "none found" : (int)river[0] + " to " + (int)river[1]) + " along it; the nearest bridge off it by "
                        + Math.round(nearest) + ")");
                     continue;
                  }

                  if (on.kind() != StreetLayout.STONE) {
                     bad.add(where + ": its bridge of kind " + on.kind());
                  }

                  double[] a = on.line().get(0);
                  double[] z = on.line().get(on.line().size() - 1);
                  double left = Math.min(Math.hypot(a[0] - end[0], a[1] - end[1]), Math.hypot(z[0] - end[0], z[1] - end[1]));
                  System.out.println("GateRoadBridgeTest: " + where + " carried " + (int)length + " long, its bridge " + on.line().size()
                     + " points, ending " + Math.round(left * 10.0) / 10.0 + " before the road's end");
                  if (left < 1.0) {
                     bad.add(where + ": the bridge's ramp runs to the road's end (" + left + ")");
                  }
               }
            }
         }
      }

      System.out.println("GateRoadBridgeTest planned: " + tried + " towns by a river, " + carried + " roads carried; " + bad);
      assertTrue(carried >= 1, "no planned town by a river had a road carried over it (" + tried + " tried)");
      assertTrue(bad.isEmpty(), bad.toString());
   }
}
