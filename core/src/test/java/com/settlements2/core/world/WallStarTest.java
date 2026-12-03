// Settlements 2, a Minecraft mod. Copyright (C) 2026 the Settlements 2 authors.
// This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
// License as published by the Free Software Foundation, version 3 of the License. It comes WITHOUT ANY WARRANTY; see the GNU General Public License (LICENSE) for more details.

package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1g.19, the user's screenshot "wierd walls in front of castle gate" (capital 6 at -203046, 544292, planned on the jar of
 * 2026-11-09): the town's outer wall had one unbuilt stretch beside the old castle land, but a few of its points stood a
 * little more than ALONG off that land, so it was read as several runs along it; each run was taken out to the castle on
 * its own (the ring), and their built arms met at the castle's corners in a star (six walls on two corners before the
 * gate). An unbuilt stretch of the town's wall between two runs along the castle's land, no gate on it, joins them: one
 * sweep, two arms.
 */
class WallStarTest {
   @Test
   void oneUnbuiltStretchBesideTheCastleLandIsOneRun() {
      // The old castle land: a square north of the town (x 0..120, z 0..120); the new castle wall inside it, its gate on
      // the south side (wc[3] to wc[0]), facing the town.
      List<double[]> land = List.of(new double[]{0, 0}, new double[]{120, 0}, new double[]{120, 120}, new double[]{0, 120});
      double[][] wc = {{90, 90}, {90, 30}, {30, 30}, {30, 90}};
      // The town's outer wall round the town below and up round the castle land's west, north and east sides, unbuilt
      // there (the old castle's own wall stood on them), two of the north side's points 9 off the land (past ALONG).
      double[][] pts = {
         {-200, 400}, {-200, 120}, {0, 120},
         {0, 60}, {0, 0}, {30, 0}, {40, -9}, {50, -9}, {60, 0}, {120, 0}, {120, 60}, {120, 120},
         {320, 120}, {320, 400}};
      List<double[]> line = new ArrayList<>();
      List<Boolean> built = new ArrayList<>();
      for (int i = 0; i < pts.length; i++) {
         line.add(pts[i]);
         // (Segment i, from point i to i + 1: unbuilt from the castle land's south-west corner to its south-east one.)
         built.add(i < 2 || i >= 11);
      }

      CityPlan.Wall w = new CityPlan.Wall("outer", line, built, List.of(), List.of(new double[]{60, 400}));
      CityPlan.Wall r = CastleWalls.reroute(w, land, wc, true, List.of(), List.of());
      StringBuilder told = new StringBuilder();
      int arms = 0;
      for (int i = 0; i < r.line().size(); i++) {
         double[] p = r.line().get(i);
         double[] q = r.line().get((i + 1) % r.line().size());
         told.append(String.format(" %.0f,%.0f%s", p[0], p[1], r.sections().get(i) ? "+" : "-"));
         // (A built stretch from off the castle's wall onto one of its corners: an arm.)
         if (r.sections().get(i) && corner(wc, q) && !onCastle(wc, p)) {
            arms++;
         }

         if (r.sections().get(i) && corner(wc, p) && !onCastle(wc, q)) {
            arms++;
         }
      }

      System.out.println("WallStarTest: " + arms + " arms;" + told);
      assertEquals(2, arms, "the town's wall runs out to the castle once on each side:" + told);
   }

   private static boolean corner(double[][] wc, double[] p) {
      for (double[] c : wc) {
         if (Math.hypot(c[0] - p[0], c[1] - p[1]) < 1.0) {
            return true;
         }
      }

      return false;
   }

   private static boolean onCastle(double[][] wc, double[] p) {
      List<double[]> poly = List.of(wc);
      return Shapes.edge(p[0], p[1], poly) < 1.0;
   }
}
