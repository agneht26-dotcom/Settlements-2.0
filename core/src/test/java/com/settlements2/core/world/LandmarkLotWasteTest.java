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
 * The 39th list's 1k.36 (the user's screenshots of 2026-11-14 evening, "still alot of wasted areas around this landmarks
 * ... trim the wasted areas", and their answer of 2026-11-15, "shrink the lot, do it for every landmark structure that
 * gets extra space"): over hamlets to cities, each landmark's lot against its template's footprint, and the open garden
 * lots beside it (what a landmark gave back that no house took), and each placed template against its square and lot.
 */
class LandmarkLotWasteTest {
   /** A landmark's lot may be at most this many times its template's footprint (its yard and way in). */
   static final double SPARE = 2.0;

   @Test
   void landmarkLotsFitTheirTemplates() {
      List<String> worst = new ArrayList<>();
      java.util.Map<String, double[]> kinds = new java.util.TreeMap<>();
      int lots = 0, over = 0;
      double lotArea = 0.0, printArea = 0.0, gardenArea = 0.0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
         for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            for (long seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1200.0);
               CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
               List<CityPlan.Plot> gardens = plan.plots().stream().filter(p -> "garden".equalsIgnoreCase(p.use()) && p.footprint() == null).toList();
               for (CityPlan.Plot plot : plan.plots()) {
                  if (plot.landmark() == null || plot.footprint() == null || plot.landmark().contains("citadel") || plot.landmark().contains("castle")) {
                     continue;
                  }

                  double lot = area(plot.outline());
                  double print = area(plot.footprint());
                  double beside = 0.0;
                  for (CityPlan.Plot g : gardens) {
                     if (touches(g.outline(), plot.outline())) {
                        beside += area(g.outline());
                     }
                  }

                  lots++;
                  lotArea += lot;
                  printArea += print;
                  gardenArea += beside;
                  double ratio = lot / Math.max(1.0, print);
                  if (ratio > SPARE) {
                     over++;
                  }

                  double[] k = kinds.computeIfAbsent(plot.landmark() + (Prebuilt.has(plot.landmark()) ? " (template)" : ""), s -> new double[4]);
                  k[0]++;
                  k[1] += lot;
                  k[2] += print;
                  k[3] += beside;
                  worst.add(String.format("%5.2f %s %s/%s/%d lot %.0f print %.0f gardens beside %.0f", ratio, plot.landmark(), kind, tier, seed, lot, print, beside));
               }
            }
         }
      }

      worst.sort(java.util.Comparator.reverseOrder());
      System.out.println("LandmarkLotWasteTest: " + lots + " landmark lots, " + over + " over " + SPARE + "x their footprint; lots "
         + Math.round(lotArea) + ", footprints " + Math.round(printArea) + ", open gardens beside them " + Math.round(gardenArea));
      kinds.forEach((s, k) -> System.out.println(String.format("LandmarkLotWasteTest kind %s: %d lots, lot/footprint %.2f, gardens beside %.0f a lot", s, (int)k[0],
         k[1] / Math.max(1.0, k[2]), k[3] / k[0])));
      worst.stream().limit(15).forEach(w -> System.out.println("LandmarkLotWasteTest: " + w));
      assertTrue(lots > 0, "no landmark lots");
      // (A measure: cathedrals' closes and farmsteads' yards are their own; 36 of 641 over in 2026-11-15's plans.)
      assertTrue(over <= lots * 0.07, over + " of " + lots + " landmark lots over " + SPARE + "x their footprint: " + worst.subList(0, Math.min(8, worst.size())));
   }

   /**
    * The second answer (2026-11-15, "check if u are giving them more space than they actualy need"): each placed template's
    * own size (w x d, from its NBT) against the square planned for it and its whole lot.
    */
   @Test
   void templatesAgainstTheirSquares() {
      java.util.Map<String, double[]> kinds = new java.util.TreeMap<>();
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1200.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         java.util.Set<Long> done = new java.util.HashSet<>();
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (plot.footprint() == null || !Prebuilt.has(plot.landmark()) || plot.landmark().contains("citadel")) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            for (int cx = Math.floorDiv((int)Math.floor(box[0]), 16); cx <= Math.floorDiv((int)Math.floor(box[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(box[1]), 16); cz <= Math.floorDiv((int)Math.floor(box[3]), 16); cz++) {
                  if (done.add(((long)cx << 32) ^ (cz & 0xffffffffL))) {
                     build.chunk(cx, cz, real);
                  }
               }
            }

            var placed = build.prebuilt.get(p);
            if (placed == null || placed.isEmpty()) {
               continue;
            }

            double t = placed.get().w() * (double)placed.get().d();
            double[] k = kinds.computeIfAbsent(plot.landmark(), s -> new double[4]);
            k[0]++;
            k[1] += t;
            k[2] += area(plot.footprint());
            k[3] += area(plot.outline());
         }
      }

      double[] all = new double[4];
      kinds.forEach((s, k) -> {
         System.out.println(String.format("LandmarkLotWasteTest placed %s: %d, square/template %.2f, lot/template %.2f", s, (int)k[0], k[2] / k[1], k[3] / k[1]));
         for (int i = 0; i < 4; i++) {
            all[i] += k[i];
         }
      });
      System.out.println(String.format("LandmarkLotWasteTest placed all: %d, square/template %.2f, lot/template %.2f", (int)all[0], all[2] / all[1], all[3] / all[1]));
      // (1k.36: one of the biggest templates that fit, Prebuilt.BIG_FIT: square/template 1.31 before, 1.23 after; as many
      // placed, 182. A yard of one block instead of PAD_GAP's two left 48 unplaced: kept.)
      assertTrue(all[0] >= 175, "templates placed: " + (int)all[0]);
      assertTrue(all[2] / all[1] <= 1.26, String.format("the squares %.2f times their templates", all[2] / all[1]));
   }

   private static double area(List<double[]> poly) {
      double s = 0.0;
      for (int i = 0; i < poly.size(); i++) {
         double[] a = poly.get(i);
         double[] b = poly.get((i + 1) % poly.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }

   /** Whether two outlines share a corner or an edge (within a block). */
   private static boolean touches(List<double[]> a, List<double[]> b) {
      for (double[] p : a) {
         if (Shapes.edge(p[0], p[1], b) <= 1.0) {
            return true;
         }
      }

      return false;
   }
}
