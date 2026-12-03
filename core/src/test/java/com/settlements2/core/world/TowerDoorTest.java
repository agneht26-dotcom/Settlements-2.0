/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14: "wall gates have doors on the foot of it on the outside of the wall, which shouldnt happen": a
 * tower's door at its foot opens into the town (inside a wall, or a barbican's court), never outside every wall.
 */
class TowerDoorTest {
   @Test
   void footDoorsOpenIntoTheTown() {
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed : new int[]{3, 5}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            List<double[]> outer = null;
            for (CityPlan.Wall w : build.plan.walls()) {
               if ("outer".equals(w.kind())) outer = w.line();
            }
            int towers = 0, foot = 0, out = 0;
            StringBuilder where = new StringBuilder();
            java.util.Set<Long> done = new java.util.HashSet<>();
            for (WallLayout.Tower t : build.walls.towers) {
               if (t.kind() != WallLayout.Kind.STONE || t.radius() < 2.5) continue;
               towers++;
               int cx = Math.floorDiv((int)Math.floor(t.x()), 16), cz = Math.floorDiv((int)Math.floor(t.z()), 16);
               List<ChunkWork.Block> bl = new ArrayList<>();
               for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) bl.addAll(build.chunk(cx + a, cz + b, real).blocks);
               int ground = (int)Math.round(build.ground.target(t.x(), t.z()));
               for (ChunkWork.Block k : bl) {
                  if (k.material() != Material.DOOR_LOWER) continue;
                  double d = Math.hypot(k.x() + 0.5 - t.x(), k.z() + 0.5 - t.z());
                  if (d > t.radius() + 1.5 || k.y() > ground + 4) continue;
                  long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
                  if (!done.add(key)) continue;
                  foot++;
                  // The ground the door opens onto: its neighbour away from the tower, the way it faces or the other.
                  int dx = k.facing() % 4 == 1 ? 1 : k.facing() % 4 == 3 ? -1 : 0;
                  int dz = k.facing() % 4 == 2 ? 1 : k.facing() % 4 == 0 ? -1 : 0;
                  double ax = k.x() + dx + 0.5, az = k.z() + dz + 0.5, bx2 = k.x() - dx + 0.5, bz2 = k.z() - dz + 0.5;
                  // (Chosen once: a door facing north or south has both neighbours at one x, and `fx == ax` always took the first.)
                  boolean aFar = Math.hypot(ax - t.x(), az - t.z()) > Math.hypot(bx2 - t.x(), bz2 - t.z());
                  double fx = aFar ? ax : bx2;
                  double fz = aFar ? az : bz2;
                  boolean enclosed = false;
                  for (CityPlan.Wall w : build.plan.walls()) enclosed |= Shapes.inside(w.line(), fx, fz);
                  for (WallLayout.Barbican bb : build.walls.barbicans) {
                     double rx = fx - bb.x(), rz = fz - bb.z();
                     double out2 = rx * bb.ox() + rz * bb.oz(), across = Math.abs(rx * bb.dx() + rz * bb.dz());
                     enclosed |= out2 >= -1 && out2 <= bb.to() + 1 && across <= bb.half() + 1;
                  }
                  if (!enclosed) {
                     out++;
                     double g = Double.MAX_VALUE;
                     for (WallLayout.Gate q : build.walls.gates) g = Math.min(g, Math.hypot(q.x() - t.x(), q.z() - t.z()));
                     WallLayout.Piece np = null; double nd = Double.MAX_VALUE;
                     for (WallLayout.Piece pc : build.walls.pieces) {
                        if (pc.kind() != WallLayout.Kind.STONE) continue;
                        double dd = Shapes.segment(t.x(), t.z(), new double[]{pc.ax(), pc.az()}, new double[]{pc.bx(), pc.bz()});
                        if (dd < nd) { nd = dd; np = pc; }
                     }
                     boolean inIn = Shapes.inside(outer, t.x() - np.ox() * 6, t.z() - np.oz() * 6);
                     if (where.length() < 900) where.append(String.format(" [%d,%d,%d t %.0f,%.0f gate %.0f r%.1f o %.2f,%.2f inward-in %b top %d]", k.x(), k.y(), k.z(), t.x(), t.z(), g, t.radius(), np.ox(), np.oz(), inIn, t.top()));
                  }
               }
            }
            System.out.println("TowerDoorTest " + tier + "/" + seed + ": " + towers + " towers, " + foot + " foot doors, " + out + " outside" + where);
            assertTrue(foot >= towers * 0.6, tier + "/" + seed + ": " + foot + " foot doors for " + towers + " towers");
            assertEquals(0, out, tier + "/" + seed + ": foot doors outside the town:" + where);
         }
      }
   }
}
