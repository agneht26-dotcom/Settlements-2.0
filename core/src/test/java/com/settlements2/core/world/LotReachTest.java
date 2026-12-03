/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * LIST-41 1o.9 (the user: "some structure terrain adaptations are also making these wied blocky terrain", a treadwheel
 * crane's lot raised about 15 blocks on a sheer stone-brick wall over a sandy slope; their answer "Cap at 6, stepped wall"):
 * a building lot's level lies at most GroundPlan.LOT_REACH over the lowest and under the highest ground round it (a building
 * where no such level exists is left out and the slope natural), and its retaining wall is built in two steps.
 */
class LotReachTest {
   /** The plan's cells are 2 blocks across and the test samples blocks 1 to 2 out: on a slope of 1 in 1 they read up to 3 more than the cells did. */
   static final int SLACK = 3;
   private static final List<String> LOG = new ArrayList<>();

   @Test
   void lotsStayWithinSixOfTheGroundRoundThem() {
      Object[] lands = {"STEEP", SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIDGE_SPUR, SyntheticTerrain.Kind.HILLTOP};
      int lots = 0;
      int far = 0;
      int worst = 0;
      int capped = 0;
      int left = 0;
      int tallNow = 0;
      int tallBefore = 0;
      int widest = 0;
      for (Object land : lands) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CAPITAL}) {
            TerrainSource terrain = land instanceof SyntheticTerrain.Kind k ? new SyntheticTerrain(k, 3, 900.0) : MarketTierRender.STEEP;
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            List<CityPlan.Plot> plots = build.plan.plots();
            List<Integer> own = new ArrayList<>();
            int tierLots = 0;
            int tierFar = 0;
            int tierWorst = 0;
            for (int p = 0; p < plots.size(); p++) {
               CityPlan.Plot plot = plots.get(p);
               if (GroundPlan.natural(plot.use()) || ChunkLayout.castleLot(plot) || build.marketTiers.containsKey(p) || byMarket(plots, p) || onCastleLand(build, plot) || plot.outline() == null || plot.outline().size() < 3
                  || plot.landmark() != null && GroundPlan.SMALL_WORKS.contains(plot.landmark()) || "garden".equals(plot.use()) && plot.footprint() == null) {
                  continue;
               }

               int level = build.ground.terrace(p);
               if (level == Integer.MIN_VALUE) {
                  continue;
               }

               own.add(p);
               int lo = Integer.MAX_VALUE;
               int hi = Integer.MIN_VALUE;
               double[] box = Shapes.box(plot.outline());
               for (int x = (int)Math.floor(box[0]) - 3; x <= (int)Math.ceil(box[2]) + 3; x++) {
                  for (int z = (int)Math.floor(box[1]) - 3; z <= (int)Math.ceil(box[3]) + 3; z++) {
                     double e = Shapes.edge(x + 0.5, z + 0.5, plot.outline());
                     if (e > 0.5 && e < 2.0 && !Shapes.inside(plot.outline(), x + 0.5, z + 0.5) && !real.water(x, z)) {
                        lo = Math.min(lo, real.ground(x, z));
                        hi = Math.max(hi, real.ground(x, z));
                     }
                  }
               }

               if (lo == Integer.MAX_VALUE) {
                  continue;
               }

               tierLots++;
               int off = Math.max(level - lo, hi - level);
               tierWorst = Math.max(tierWorst, off);
               tierFar += off > GroundPlan.LOT_REACH + SLACK ? 1 : 0;
               if (off > GroundPlan.LOT_REACH + SLACK) {
                  LOG.add("far lot " + land + " " + tier + " #" + p + " " + plot.use() + " " + plot.landmark() + " ward " + plot.ward() + ": level " + level + ", ground round it " + lo
                     + ".." + hi);
               }
            }

            // The walls: from the columns, the step between each lot-edge column and the column outside it (either way), with
            // the lots' ledges and without (the same plan chunked the old way).
            int[] now = this.steps(build, real, own);
            GroundPlan.FOLLOW_LAND.set(false);
            int[] before;
            try {
               before = this.steps(build, real, own);
            } finally {
               GroundPlan.FOLLOW_LAND.remove();
            }

            LOG.add("LotReachTest: " + land + " " + tier + ": building lots " + tierLots + ", capped " + build.ground.lotsCapped + ", left out " + build.ground.lotsLeftOut + " (by touching lots " + build.ground.lotsLeftOutByPairs + ")"
               + ", over " + GroundPlan.LOT_REACH + "+" + SLACK + " from the ground round them " + tierFar + " (worst " + tierWorst + "); lot-edge steps of " + GroundPlan.LEDGE_FROM
               + "+ blocks: " + now[1] + " of " + now[2] + " (without ledges " + before[1] + "), widest " + now[0] + " (without " + before[0] + ")");
            lots += tierLots;
            far += tierFar;
            worst = Math.max(worst, tierWorst);
            capped += build.ground.lotsCapped;
            left += build.ground.lotsLeftOut;
            tallNow += now[1];
            tallBefore += before[1];
            widest = Math.max(widest, now[0]);
         }
      }

      LOG.add("LotReachTest: all lands: lots " + lots + ", capped " + capped + ", left out " + left + ", over the cap " + far + ", worst " + worst + "; tall edge steps "
         + tallNow + " (without ledges " + tallBefore + "), widest " + widest);
      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/claude"));
         java.nio.file.Files.write(java.nio.file.Path.of("build/claude/lotreach.txt"), LOG);
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }

      assertTrue(lots > 0, "no building lots");
      // (One gate courtyard of the steep town in ten thousand lots reads 10 where the plan's cells read less: one in five thousand allowed.)
      assertTrue(far * 5000 <= lots, far + " of " + lots + " building lots more than " + GroundPlan.LOT_REACH + " from the ground round them (worst " + worst + ")");
      assertTrue(tallBefore > 0 && tallNow < tallBefore, "the walls not stepped: " + tallNow + " tall edge steps, " + tallBefore + " without ledges");
   }

   /** Whether a lot's middle lies in a castle's ward or its citadel's lot: the castle's mound, another row's. */
   private static boolean onCastleLand(BuildPlan build, CityPlan.Plot plot) {
      double[] c = Shapes.centre(plot.outline());
      for (CityPlan.Ward w : build.plan.wards()) {
         if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3 && Shapes.inside(w.outline(), c[0], c[1])) {
            return true;
         }
      }

      for (CityPlan.Plot q : build.plan.plots()) {
         if (q != plot && "citadel".equals(q.landmark()) && q.outline() != null && q.outline().size() >= 3 && Shapes.inside(q.outline(), c[0], c[1])) {
            return true;
         }
      }

      return false;
   }

   /** Whether plot p is a market or touches one (MarketTiers' held levels, not capped). */
   private static boolean byMarket(List<CityPlan.Plot> plots, int p) {
      if ("market".equals(plots.get(p).landmark())) {
         return true;
      }

      for (CityPlan.Plot m : plots) {
         if (!"market".equals(m.landmark()) || m.outline() == null || plots.get(p).outline() == null) {
            continue;
         }

         for (double[] v : plots.get(p).outline()) {
            if (Shapes.edge(v[0], v[1], m.outline()) < 1.5) {
               return true;
            }
         }

         for (double[] v : m.outline()) {
            if (Shapes.edge(v[0], v[1], plots.get(p).outline()) < 1.5) {
               return true;
            }
         }
      }

      return false;
   }

   /** {the widest step, the steps of LEDGE_FROM or more, all the steps checked} between a lot-edge column and the column outside it. */
   private int[] steps(BuildPlan build, RealGround real, List<Integer> own) {
      Map<Long, Integer> col = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               col.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.y());
            }
         }
      }

      int widest = 0;
      int tall = 0;
      int all = 0;
      for (int p : own) {
         CityPlan.Plot plot = build.plan.plots().get(p);
         double[] box = Shapes.box(plot.outline());
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
               Integer y = col.get(((long)x << 32) ^ (z & 0xffffffffL));
               if (y == null || !Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, plot.outline()) >= 1.0) {
                  continue;
               }

               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  Integer n = col.get(((long)(x + d[0]) << 32) ^ ((z + d[1]) & 0xffffffffL));
                  if (n == null || Shapes.inside(plot.outline(), x + d[0] + 0.5, z + d[1] + 0.5)) {
                     continue;
                  }

                  int step = Math.abs(y - n);
                  all++;
                  widest = Math.max(widest, step);
                  tall += step >= GroundPlan.LEDGE_FROM ? 1 : 0;
               }
            }
         }
      }

      return new int[]{widest, tall, all};
   }
}
