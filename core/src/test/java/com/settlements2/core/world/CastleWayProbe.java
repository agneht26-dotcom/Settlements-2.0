/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The user's 32nd list, 1d.7 ("castle path and main road should merge, if theres elevation change, then builld a stair
 * ramp"; "castle path not connecting to the main path"): for each castle's way out of its gate, how long it runs (and
 * whether it stopped at GroundPlan's APPROACH_MAX), whether a street lies just past its foot and how far above or below,
 * and whether a wall stands across it. A probe (`gradlew :core:castleBench --tests "*CastleWayProbe" -Ps2.dump=ways`), not
 * a test.
 */
class CastleWayProbe {
   @Test
   @Tag("bench")
   void ways() {
      if (!"ways".equals(System.getProperty("s2.dump"))) {
         return;
      }

      CastleWalls.prebuiltHere(true);
      // (-Ps2.bench=capital-plains-2,city-hills-1,...: only those towns.)
      java.util.Set<String> only = new java.util.HashSet<>(java.util.Arrays.asList(System.getProperty("s2.bench", "").split(",")));
      only.remove("");
      int all = 0;
      int capped = 0;
      int street = 0;
      int walled = 0;
      for (String tier : new String[]{"capital", "city", "town", "market_town"}) {
         for (String kind : new String[]{"plains", "hills", "river", "coast", "mountain_valley"}) {
            for (int seed = 1; seed <= 3; seed++) {
               if (!only.isEmpty() && !only.contains(tier + "-" + kind + "-" + seed)) {
                  continue;
               }

               SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(kind.toUpperCase()), seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               GroundPlan g = build.ground;
               for (double[] bd : g.bends()) {
                  System.out.println(String.format("CastleWayProbe %s-%s-%d: bend from %.0f %.0f to %.0f %.0f (%.0f long)", tier, kind, seed, bd[0], bd[1], bd[2], bd[3],
                     Math.hypot(bd[2] - bd[0], bd[3] - bd[1])));
               }

               for (GroundPlan.Way w : g.ways()) {
                  if (w.inside()) {
                     continue;
                  }

                  all++;
                  boolean cap = Math.abs(w.length() - GroundPlan.APPROACH_MAX) <= GroundPlan.STEP;
                  // (Not where its bend turns off at its end, 1d.7.)
                  for (double[] bd : g.bends()) {
                     cap &= Math.hypot(bd[0] - (w.gx() + w.ox() * w.length()), bd[1] - (w.gz() + w.oz() * w.length())) > 6.0;
                  }
                  capped += cap ? 1 : 0;
                  // (Past its foot: the first street block within 10 out and 6 aside, not the way's own.)
                  String past = "none";
                  double gap = Double.NaN;
                  for (double d = 1.0; d <= 10.0 && past.equals("none"); d += 1.0) {
                     for (double s = -6.0; s <= 6.0; s += 1.0) {
                        double px = w.gx() + w.ox() * (w.length() + d) + w.ux() * s;
                        double pz = w.gz() + w.oz() * (w.length() + d) + w.uz() * s;
                        if (g.covers(px, pz) && g.kind(px, pz) == GroundPlan.STREET && CastleWay.at(g, px, pz) == null) {
                           past = String.format("%.0f out", d);
                           gap = g.target(px, pz) - w.end();
                           break;
                        }
                     }
                  }

                  street += past.equals("none") ? 0 : 1;
                  // (A wall piece across the way from 12 out of its gate to 6 past its foot: not the castle's own.)
                  int across = 0;
                  double[] a = {w.gx() + w.ox() * 12.0, w.gz() + w.oz() * 12.0};
                  double[] b = {w.gx() + w.ox() * (w.length() + 6.0), w.gz() + w.oz() * (w.length() + 6.0)};
                  for (WallLayout.Piece p : build.walls.pieces) {
                     if (crosses(a, b, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()})) {
                        across++;
                     }
                  }

                  walled += across > 0 ? 1 : 0;
                  if (cap) {
                     // (Its line on past the cap, every 2 blocks from 56 out: n natural, s street, l lot, f farm, w water;
                     // upper case on the castle's ward, r a ramp.)
                     StringBuilder line = new StringBuilder();
                     for (double d = 56.0; d <= 130.0; d += 2.0) {
                        double px = w.gx() + w.ox() * d;
                        double pz = w.gz() + w.oz() * d;
                        char ch = "nslfw".charAt(g.kind(px, pz));
                        boolean castle = false;
                        for (com.settlements2.core.city.CityPlan.Ward ward : build.plan.wards()) {
                           castle |= "castle".equals(ward.type()) && ward.outline() != null && ward.outline().size() >= 3
                              && Shapes.inside(ward.outline(), px, pz);
                        }
                        line.append(g.ramp(px, pz) ? 'r' : castle ? Character.toUpperCase(ch) : ch);
                     }
                     System.out.println("CastleWayProbe   past the cap (56 to 130 out): " + line);
                     // (The town's walls its line crosses, how far out, and whether at a gate.)
                     for (com.settlements2.core.city.CityPlan.Wall wall : build.plan.walls()) {
                        if ("castle".equals(wall.kind()) || wall.line().size() < 3) {
                           continue;
                        }
                        boolean in = Shapes.inside(wall.line(), w.gx() + w.ox() * 6.0, w.gz() + w.oz() * 6.0);
                        for (double d = 8.0; d <= 130.0; d += 2.0) {
                           double px = w.gx() + w.ox() * d;
                           double pz = w.gz() + w.oz() * d;
                           if (Shapes.inside(wall.line(), px, pz) != in) {
                              double near = Double.MAX_VALUE;
                              for (double[] gt : wall.gates()) {
                                 near = Math.min(near, Math.hypot(gt[0] - px, gt[1] - pz));
                              }
                              System.out.println(String.format("CastleWayProbe   crosses the %s wall %.0f out, its nearest gate %.0f off", wall.kind(), d, near));
                              break;
                           }
                        }
                     }
                  }
                  System.out.println(String.format("CastleWayProbe %s-%s-%d: way at %.0f %.0f out %.2f %.2f, length %.0f%s, floor %d, end %.1f; street past its foot: %s%s; wall pieces across %d",
                     tier, kind, seed, w.gx(), w.gz(), w.ox(), w.oz(), w.length(), cap ? " (CAPPED)" : w.length() > GroundPlan.APPROACH_MAX ? " (past the cap)" : "", w.floor(), w.end(), past,
                     Double.isNaN(gap) ? "" : String.format(" (%+.1f)", gap), across));
               }
            }
         }
      }

      System.out.println("CastleWayProbe: " + all + " ways, " + capped + " capped, " + street + " with a street past the foot, " + walled + " with a wall across");
   }

   /** Whether the segments a-b and c-d cross. */
   private static boolean crosses(double[] a, double[] b, double[] c, double[] d) {
      double d1 = cross(c, d, a);
      double d2 = cross(c, d, b);
      double d3 = cross(a, b, c);
      double d4 = cross(a, b, d);
      return d1 * d2 < 0.0 && d3 * d4 < 0.0;
   }

   private static double cross(double[] o, double[] p, double[] q) {
      return (p[0] - o[0]) * (q[1] - o[1]) - (p[1] - o[1]) * (q[0] - o[0]);
   }
}
