/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.6 (the user: "leave the area surrounding the cave entrance empty(no fields or strucures) with hede around and
 * no roads going over the cave entrance"): the plan kept off the caves' mouths (Caves.off). A town planned on plains; a
 * mouth 7 across opens on one of its roads out, halfway along, and one 5 across in a house's middle outside the wall.
 * With the switch off the road is laid over its mouth and the house stands; on, the road goes round the mouth clear of
 * the ground kept round it and its hedge, its ends where they were, nothing is laid where it ran there (by the shops
 * lining it, their open ground left as it lies too), and the house is left out (its lot bare): nothing laid or placed
 * on either mouth's kept ground.
 */
class CaveRoadTest {
   @Test
   void roadsGoRoundHousesKeepOff() {
      SyntheticTerrain plain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(plain, 0, 0, Tier.TOWN, 3);
      CityPlan plan = settled.blocks();
      List<double[]> wall = Caves.townWall(plan);
      assertNotNull(wall, "the town has a wall");
      // (A road's point, as the plan is built, a third to three quarters along it, well out from the wall and its gate's
      // levelled approach, no landmark's lot by it: a landmark keeps its ground, the mouth filled under it as before. Lots
      // line the roads out: their open ground is kept off the mouth as the land is, ChunkLayout.caveGround.)
      BuildPlan base = BuildPlan.of(plan, settled.land());
      CityPlan built = base.plan;
      double[] onRoad = null;
      for (List<double[]> r : built.roads()) {
         for (double share = 0.3; share <= 0.75 && onRoad == null; share += 0.05) {
            double[] q = along(r, share);
            boolean free = q != null && !Shapes.inside(wall, q[0], q[1]) && Shapes.edge(q[0], q[1], wall) > 20.0;
            for (CityPlan.Plot p : free ? built.plots() : List.<CityPlan.Plot>of()) {
               free &= p.landmark() == null || !Shapes.inside(p.outline(), q[0], q[1]) && Shapes.edge(q[0], q[1], p.outline()) > 8.0;
            }

            onRoad = free ? q : null;
         }
      }

      assertNotNull(onRoad, "a road out");
      // (A house outside the wall still built once the plan is built, away from that road's mouth and out past the moat's
      // band: the moat is the town's works, dug through the lots in its way as before.)
      int house = -1;
      for (int i = 0; i < built.plots().size() && house < 0; i++) {
         CityPlan.Plot p = built.plots().get(i);
         if (Houses.builds(p)) {
            double[] m = Shapes.centre(p.footprint());
            if (!Shapes.inside(wall, m[0], m[1]) && Shapes.edge(m[0], m[1], wall) > 40.0 && Shapes.inside(p.footprint(), m[0], m[1])
               && Fast.hypot(m[0] - onRoad[0], m[1] - onRoad[1]) > 40.0) {
               house = i;
            }
         }
      }

      assertTrue(house >= 0, "a house outside the wall");
      Set<Long> roadMouth = disc(onRoad, 3);
      Set<Long> houseMouth = disc(Shapes.centre(built.plots().get(house).footprint()), 2);
      Set<Long> mouths = new HashSet<>(roadMouth);
      mouths.addAll(houseMouth);
      CaveHedgeTest.CaveLand land = new CaveHedgeTest.CaveLand(settled.land(), mouths);
      BuildPlan on = BuildPlan.of(plan, land);
      BuildPlan off;
      int offPaths;
      int[] offKept;
      Caves.ON.set(false);
      try {
         off = BuildPlan.of(plan, land);
         offPaths = paths(off, plain, onRoad, off.plan.roads());
         offKept = kept(off, plain, mouths);
      } finally {
         Caves.ON.set(true);
      }

      int onPaths = paths(on, plain, onRoad, off.plan.roads());
      int[] onKept = kept(on, plain, mouths);
      double offNear = nearest(off.plan.roads(), roadMouth);
      double onNear = nearest(on.plan.roads(), roadMouth);
      double need = Caves.KEEP + 1 + Caves.ROAD_HALF;
      int ends = 0;
      assertEquals(off.plan.roads().size(), on.plan.roads().size(), "as many roads");
      for (int i = 0; i < on.plan.roads().size(); i++) {
         List<double[]> a = off.plan.roads().get(i);
         List<double[]> b = on.plan.roads().get(i);
         ends += same(a.get(0), b.get(0)) && same(a.get(a.size() - 1), b.get(b.size() - 1)) ? 1 : 0;
      }

      boolean offHouse = off.plan.plots().get(house).footprint() != null;
      boolean onHouse = on.plan.plots().get(house).footprint() != null;
      String said = "CaveRoadTest: road's nearest to its mouth's blocks: off " + Math.round(offNear * 10) / 10.0 + ", on " + Math.round(onNear * 10) / 10.0
         + " (clear of the kept ground and hedge past " + need + "); road ends kept " + ends + " of " + on.plan.roads().size() + "; road columns on the"
         + " kept ground: off " + offPaths + ", on " + onPaths + "; the house by a mouth: off " + (offHouse ? "built" : "left out") + ", on "
         + (onHouse ? "built" : "left out") + "; on both mouths' kept ground, columns laid off " + offKept[0] + ", on " + onKept[0]
         + ", blocks placed (but the hedge) off " + offKept[1] + ", on " + onKept[1];
      System.out.println(said);
      assertTrue(offNear < 1.0, "before, the road ran over the mouth: " + said);
      assertTrue(onNear > need, "the road goes round: " + said);
      assertEquals(on.plan.roads().size(), ends, "every road's ends kept: " + said);
      assertTrue(offPaths > 0, "before, the road laid over the mouth: " + said);
      assertEquals(0, onPaths, "no road on the mouth's kept ground: " + said);
      assertTrue(offHouse, "before, the house stood: " + said);
      assertTrue(!onHouse && on.plan.plots().get(house).landmark() == null, "the house left out: " + said);
      assertNull(on.plan.plots().get(house).footprint(), "its lot bare");
      assertTrue(offKept[0] > 0, "before, the mouths' ground was laid: " + said);
      assertEquals(0, onKept[0], "no column laid on the mouths' kept ground: " + said);
      assertEquals(0, onKept[1], "nothing placed on the mouths' kept ground (\"empty\"): " + said);
   }

   /** The real ground: the plains as they lie. */
   private static RealGround real(SyntheticTerrain plain) {
      return new RealGround() {
         public int ground(int x, int z) {
            return (int)Math.round(plain.height(x + 0.5, z + 0.5));
         }

         public boolean water(int x, int z) {
            return plain.water(x + 0.5, z + 0.5);
         }
      };
   }

   /**
    * The columns laid {0} and the blocks placed {1} (but the hedge, FIELD_HEDGE) on the ground kept round the mouths'
    * blocks (within Caves.KEEP), in the chunks round them.
    */
   private static int[] kept(BuildPlan build, SyntheticTerrain plain, Set<Long> mouths) {
      Set<Long> keep = new HashSet<>();
      Set<Long> chunks = new HashSet<>();
      for (long k : mouths) {
         int x = (int)(k >> 32);
         int z = (int)k;
         for (int dx = -Caves.KEEP; dx <= Caves.KEEP; dx++) {
            for (int dz = -Caves.KEEP; dz <= Caves.KEEP; dz++) {
               keep.add(Caves.key(x + dx, z + dz));
               chunks.add(Caves.key(Math.floorDiv(x + dx, 16), Math.floorDiv(z + dz, 16)));
            }
         }
      }

      RealGround real = real(plain);
      int[] n = new int[2];
      for (long c : chunks) {
         ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
         for (ChunkWork.Column col : work.columns) {
            n[0] += keep.contains(Caves.key(col.x(), col.z())) ? 1 : 0;
         }

         for (ChunkWork.Block k : work.blocks) {
            n[1] += k.material() != Material.FIELD_HEDGE && keep.contains(Caves.key(k.x(), k.z())) ? 1 : 0;
         }
      }

      return n;
   }

   /** The point `share` of the way along a line, or null for a short one. */
   private static double[] along(List<double[]> line, double share) {
      double length = 0.0;
      for (int i = 1; i < line.size(); i++) {
         length += Fast.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
      }

      if (length < 60.0) {
         return null;
      }

      double left = length * share;
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         double d = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (d >= left) {
            return new double[]{a[0] + (b[0] - a[0]) * left / d, a[1] + (b[1] - a[1]) * left / d};
         }

         left -= d;
      }

      return null;
   }

   /** The nearest any of the roads comes to a block of `cells` (its middle). */
   private static double nearest(List<List<double[]>> roads, Set<Long> cells) {
      double best = Double.MAX_VALUE;
      for (List<double[]> r : roads) {
         for (long c : cells) {
            best = Math.min(best, Shapes.polyline((c >> 32) + 0.5, (int)c + 0.5, r));
         }
      }

      return best;
   }

   /**
    * The columns laid within Caves.KEEP of the road's mouth (its blocks within 3 of `at`, grown by KEEP) under the road as it
    * was (within ChunkLayout's 1.5 of one of `roads`).
    */
   private static int paths(BuildPlan build, SyntheticTerrain plain, double[] at, List<List<double[]>> roads) {
      RealGround real = real(plain);
      int n = 0;
      int cx = Math.floorDiv((int)Math.floor(at[0]), 16);
      int cz = Math.floorDiv((int)Math.floor(at[1]), 16);
      double reach = 3 + Caves.KEEP * Math.sqrt(2.0);
      for (int i = -1; i <= 1; i++) {
         for (int j = -1; j <= 1; j++) {
            for (ChunkWork.Column c : build.chunk(cx + i, cz + j, real).columns) {
               boolean near = Fast.hypot(c.x() + 0.5 - (Math.floor(at[0]) + 0.5), c.z() + 0.5 - (Math.floor(at[1]) + 0.5)) <= reach;
               boolean road = false;
               for (List<double[]> r : roads) {
                  road |= Shapes.polyline(c.x() + 0.5, c.z() + 0.5, r) <= Caves.ROAD_HALF;
               }

               n += near && road ? 1 : 0;
            }
         }
      }

      return n;
   }

   private static boolean same(double[] a, double[] b) {
      return a[0] == b[0] && a[1] == b[1];
   }

   /** The blocks within r of the block holding point m. */
   private static Set<Long> disc(double[] m, int r) {
      int cx = (int)Math.floor(m[0]);
      int cz = (int)Math.floor(m[1]);
      Set<Long> out = new HashSet<>();
      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            if (dx * dx + dz * dz <= r * r) {
               out.add(Caves.key(cx + dx, cz + dz));
            }
         }
      }

      return out;
   }
}
