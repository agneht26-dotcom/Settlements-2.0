/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "dock gates sometimes are not generating, and leave weird holes where they dont" (seen in their world:
 * a castle's water gate at a corner of its wall, its way in running into the wall's other arm, which was cut back ten
 * blocks from the gate and left a breach). A water gate stands on a straight stretch of its wall: the wall runs on
 * unbroken each side of it, and nothing of the wall stands in its way in.
 */
class DockWallTest {
   /** The distance from (x, z) to the segment a-b. */
   static double segment(double x, double z, double ax, double az, double bx, double bz) {
      double vx = bx - ax;
      double vz = bz - az;
      double l = vx * vx + vz * vz;
      double t = l < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - ax) * vx + (z - az) * vz) / l));
      return Math.hypot(x - ax - vx * t, z - az - vz * t);
   }

   /** Whether a wall piece or a tower stands on (x, z). */
   /** Whether (x, z) lies under a bridge (within its half and the cut's clearance). */
   static boolean underBridge(BuildPlan build, double x, double z) {
      for (StreetLayout.Bridge b : build.streets.bridges) {
         if (Shapes.polyline(x, z, b.line()) <= b.half() + WallLayout.BRIDGE_CLEAR + 1.0) {
            return true;
         }
      }

      return false;
   }

   static boolean walled(WallLayout walls, double x, double z) {
      for (WallLayout.Piece p : walls.pieces) {
         if (segment(x, z, p.ax(), p.az(), p.bx(), p.bz()) <= p.half() + 1.0) {
            return true;
         }
      }

      for (WallLayout.Tower t : walls.towers) {
         if (Math.hypot(x - t.x(), z - t.z()) <= t.radius() + 1.0) {
            return true;
         }
      }

      return false;
   }

   @Test
   void waterGatesStandOnAStraightStretchOfAnUnbrokenWall() {
      int docks = 0;
      StringBuilder bad = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed : new int[]{3, 5, 8}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               String what = kind + " " + tier + "/" + seed;
               for (WallLayout.Dock d : build.walls.docks) {
                  // The wall line the gate stands on, and the point of it nearest the gate.
                  List<double[]> line = null;
                  int seg = -1;
                  double near = 4.0;
                  for (CityPlan.Wall w : build.plan.walls()) {
                     int m = w.line().size();
                     for (int j = 0; j < m; j++) {
                        double[] a = w.line().get(j);
                        double[] b = w.line().get((j + 1) % m);
                        double e = segment(d.x(), d.z(), a[0], a[1], b[0], b[1]);
                        if (e < near) {
                           near = e;
                           line = w.line();
                           seg = j;
                        }
                     }
                  }

                  if (line == null) {
                     continue;
                  }

                  docks++;
                  // Along the line both ways from the gate, from 7 to 14 blocks (past the gate's towers): walled.
                  int m = line.size();
                  for (int way = -1; way <= 1; way += 2) {
                     int j = seg;
                     double[] at = {d.x(), d.z()};
                     double walked = 0.0;
                     while (walked < 14.0) {
                        double[] a = line.get(j);
                        double[] b = line.get((j + 1) % m);
                        double[] end = way > 0 ? b : a;
                        double len = Math.hypot(end[0] - at[0], end[1] - at[1]);
                        double step = Math.min(1.0, len);
                        if (len < 1e-6) {
                           j = way > 0 ? (j + 1) % m : (j + m - 1) % m;
                           continue;
                        }

                        at = new double[]{at[0] + (end[0] - at[0]) / len * step, at[1] + (end[1] - at[1]) / len * step};
                        walked += step;
                        // (A gap where a raised bridge crosses the wall's line is the bridge's way, a tower each side: BR-12.)
                        if (walked >= 7.0 && !walled(build.walls, at[0], at[1]) && !terrain.water(at[0], at[1]) && !underBridge(build, at[0], at[1])) {
                           bad.append("\n  ").append(what).append(": a breach at ").append((int)at[0]).append(", ").append((int)at[1])
                              .append(" beside the water gate at ").append((int)d.x()).append(", ").append((int)d.z());
                           walked = 99.0;
                        }
                     }
                  }

                  // The way in: 3 to 8 blocks in from the gate, straight, no wall.
                  for (double o = 3.0 + d.face(); o <= 8.0 + d.face(); o += 1.0) {
                     double x = d.x() - d.ox() * o;
                     double z = d.z() - d.oz() * o;
                     boolean blocked = false;
                     for (WallLayout.Piece p : build.walls.pieces) {
                        blocked |= segment(x, z, p.ax(), p.az(), p.bx(), p.bz()) <= p.half();
                     }

                     if (blocked) {
                        bad.append("\n  ").append(what).append(": a wall in the way in at ").append((int)x).append(", ").append((int)z)
                           .append(" of the water gate at ").append((int)d.x()).append(", ").append((int)d.z());
                        break;
                     }
                  }
               }
            }
         }
      }

      System.out.println("DockWallTest: " + docks + " water gates" + bad);
      assertTrue(docks >= 10, docks + " water gates");
      assertTrue(bad.length() == 0, "water gates:" + bad);
   }
}
