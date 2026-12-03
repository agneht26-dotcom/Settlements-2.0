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
 * The 1m list's 1m.12 (the user 2026-11-19: "fery house landmark wasting too much ground, trim the extra space from both
 * the template and the ground it takes", the same for the Harbour Office): the waterfront landmarks' lots against their
 * placed templates, on water towns and cities.
 */
class WaterLandmarkLotTest {
   @Test
   void waterLandmarkLots() {
      List<String> rows = new ArrayList<>();
      List<String> bad = new ArrayList<>();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST}) {
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1200.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               java.util.Set<Long> done = new java.util.HashSet<>();
               for (int p = 0; p < build.plan.plots().size(); p++) {
                  CityPlan.Plot plot = build.plan.plots().get(p);
                  if (plot.landmark() == null || !java.util.Set.of("ferryhouse", "harbourmaster").contains(plot.landmark())) {
                     continue;
                  }

                  String t = "-";
                  if (plot.footprint() != null && Prebuilt.has(plot.landmark())) {
                     double[] box = Shapes.box(plot.footprint());
                     for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.floor(box[2]), 16); cx++) {
                        for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.floor(box[3]), 16); cz++) {
                           if (done.add(((long)cx << 32) ^ (cz & 0xffffffffL))) {
                              build.chunk(cx, cz, real);
                           }
                        }
                     }

                     var placed = build.prebuilt.get(p);
                     t = placed == null || placed.isEmpty() ? "none" : placed.get().w() + "x" + placed.get().d();
                  }

                  double[] lb = Shapes.box(plot.outline());
                  // (The ring round its lot, RING blocks wide: in a field, on another lot, or open ground (by its ground kind).)
                  int field = 0, other = 0, water = 0;
                  java.util.Map<Byte, Integer> open = new java.util.TreeMap<>();
                  for (double x = lb[0] - RING; x <= lb[2] + RING; x += 2.0) {
                     for (double z = lb[1] - RING; z <= lb[3] + RING; z += 2.0) {
                        if (x >= lb[0] && x <= lb[2] && z >= lb[1] && z <= lb[3]) {
                           continue;
                        }

                        if (terrain.water(x, z)) {
                           water++;
                           continue;
                        }

                        String on = null;
                        for (CityPlan.Plot q : build.plan.plots()) {
                           if (q != plot && Shapes.inside(q.outline(), x, z)) {
                              on = q.crop() != null || "farm".equalsIgnoreCase(q.use()) || "field".equalsIgnoreCase(q.use()) ? "field" : q.use();
                              break;
                           }
                        }

                        if ("field".equals(on)) {
                           field++;
                        } else if (on != null) {
                           other++;
                        } else {
                           byte k = build.ground.covers(x, z) ? build.ground.kind(x, z) : (byte)-1;
                           // (Open natural ground the plan levels (its weight), as 10 + how far out from the lot in 8s.)
                           if (k == GroundPlan.NATURAL && build.ground.weight(x, z) > 0.01) {
                              double out = Math.max(Math.max(lb[0] - x, x - lb[2]), Math.max(lb[1] - z, z - lb[3]));
                              k = (byte)(10 + (int)(out / 8.0));
                           }

                           open.merge(k, 1, Integer::sum);
                        }
                     }
                  }

                  // (1m.12, the user's pick: no fields round it, then houses: at least HOUSES of the ring's samples on lots.)
                  if (field * 10 < field + other + water + open.values().stream().mapToInt(Integer::intValue).sum() && other < HOUSES) {
                     bad.add(plot.landmark() + " " + kind + "/" + tier.id + "/" + seed + ": lots " + other);
                  }

                  double[] fb = plot.footprint() == null ? null : Shapes.box(plot.footprint());
                  rows.add(String.format("%s %s/%s/%d ward %s use %s: lot %.0f (%.0fx%.0f), square %s, template %s", plot.landmark(), kind, tier.id, seed,
                     plot.ward(), plot.use(), area(plot.outline()), lb[2] - lb[0], lb[3] - lb[1],
                     fb == null ? "-" : String.format("%.0f (%.0fx%.0f)", area(plot.footprint()), fb[2] - fb[0], fb[3] - fb[1]), t)
                     + " ring: fields " + field + ", lots " + other + ", water " + water + ", open " + open);
               }
            }
         }
      }

      rows.forEach(r -> System.out.println("WaterLandmarkLotTest: " + r));
      assertTrue(bad.isEmpty(), "waterfront landmarks with no fields and no houses round them: " + bad);
   }

   static final double RING = 24.0;
   /** The least of the ring's samples (every 2 blocks) on lots round one with no fields (before 1m.12: 0 to 40). */
   static final int HOUSES = 150;

   private static double area(List<double[]> poly) {
      double s = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] a = poly.get(i);
         double[] b = poly.get((i + 1) % poly.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }
}
