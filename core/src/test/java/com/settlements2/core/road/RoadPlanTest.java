/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Atlas;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Roads step 4 (docs/ROADS.md §11.4), the trunk roads: every road of the network routed over the land from the edge of
 * one settlement's land to the next's, keeping out of every settlement's land, the lanes meeting the roads they join;
 * the same plan on one thread and on eight. A 2048-block atlas (the hold smoke run's radius); the whole 8192 one, timed
 * and drawn, is the bench below.
 */
class RoadPlanTest {
   @Test
   void trunksKeepOutOfTheTownsAndMeetTheirRoads() {
      Result one = plan(7L, 2048.0, 1);
      Result eight = plan(7L, 2048.0, 8);
      check(one);
      // (The same roads whatever the threads.)
      assertEquals(one.plan.trunks.length, eight.plan.trunks.length);
      for (int r = 0; r < one.plan.trunks.length; r++) {
         RoadLine a = one.plan.trunks[r].line;
         RoadLine b = eight.plan.trunks[r].line;
         assertEquals(a == null, b == null, "road " + r);
         if (a != null) {
            assertEquals(a.size(), b.size(), "road " + r);
            assertEquals(a.x[a.size() / 2], b.x[b.size() / 2], 1e-9, "road " + r);
         }
      }
   }

   /**
    * Step 4b: with every settlement planned first (the user's pick: a new world waits for every plan), roads run from
    * the end of one of a settlement's roads to one of the next's, never deep in a lot or inside the walls.
    */
   @Test
   void withEveryPlanKnown() {
      long seed = 7L;
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = 1024.0;
      Atlas atlas = Atlas.plan(land, seed, o);
      long t0 = System.nanoTime();
      com.settlements2.core.city.CityPlan[] plans = new com.settlements2.core.city.CityPlan[atlas.sites.size()];
      com.settlements2.core.world.GroundPlan[] grounds = new com.settlements2.core.world.GroundPlan[atlas.sites.size()];
      atlas.sites.parallelStream().forEach(s -> {
         var settlement = com.settlements2.core.city.SettlementPlanner.builtIn().plan(land, s.x(), s.z(), s.tier(), s.seed());
         plans[s.id()] = settlement.blocks(atlas.territory(s));
         // (Its ground as the game builds it, for the roads' heights: step 5's joins.)
         grounds[s.id()] = com.settlements2.core.world.BuildPlan.of(plans[s.id()], settlement.land(), s.moat(), atlas.territory(s)).ground;
      });
      long planMs = (System.nanoTime() - t0) / 1_000_000L;
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      t0 = System.nanoTime();
      FutureGround future = new FutureGround(land, java.util.Arrays.asList(grounds));
      RoadPlan plan = RoadPlan.route(atlas, n, land, 8, id -> plans[id], null, future);
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      int failed = 0;
      int deep = 0;
      int edge = 0;
      int offEnd = 0;
      int points = 0;
      int ends = 0;
      int stepped = 0;
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t.line == null) {
            failed++;
            continue;
         }

         for (int i = 0; i < t.line.size(); i++) {
            points++;
            double x = t.line.x[i];
            double z = t.line.z[i];
            for (Atlas.Site s : atlas.sites) {
               PlanCost c = plan.cost(s.id());
               if (c != null && c.closed(x, z)) {
                  edge++;
                  deep += c.closed(x + 4, z) && c.closed(x - 4, z) && c.closed(x, z + 4) && c.closed(x, z - 4) ? 1 : 0;
               }
            }
         }

         // Its ends at a settlement: one of that settlement's road ends.
         List<Integer> chain = n.roads.get(t.road).nodes();
         for (int k : new int[]{0, chain.size() - 1}) {
            Network.Node v = n.nodes.get(chain.get(k));
            if (v.site() < 0) {
               continue;
            }

            double[] e = k == 0 ? t.from : t.to;
            boolean at = false;
            for (double[] s : PlanCost.ends(plans[v.site()])) {
               at |= Math.hypot(s[0] - e[0], s[1] - e[1]) < 1e-6;
            }

            offEnd += at || PlanCost.ends(plans[v.site()]).isEmpty() ? 0 : 1;
            // (And at the town's height there: the road's heights read over the future ground.)
            int i = k == 0 ? 0 : t.line.size() - 1;
            ends++;
            stepped += Math.abs(t.line.y[i] - future.height(t.line.x[i], t.line.z[i])) > 1.0 ? 1 : 0;
         }
      }

      String line = "RoadPlanTest plans " + (int)atlas.half + ": " + atlas.sites.size() + " sites planned in " + planMs + " ms; " + plan.trunks.length + " roads, " + failed
         + " not routed, " + deep + " of " + points + " points deep in a lot or inside walls (" + edge + " on a lot's edge), " + offEnd + " ends not at a road end, " + stepped + " of " + ends + " ends off their town's height by more than a block; routed in " + ms + " ms";
      System.out.println(line);
      try {
         File out = new File("build/claude/renders/roads/roadplan-plans.txt");
         out.getParentFile().mkdirs();
         java.nio.file.Files.writeString(out.toPath(), line + System.lineSeparator());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      draw(new Result(atlas, land, plan, ms), "trunks-plans.png");
      assertEquals(0, failed, "roads not routed");
      assertEquals(0, deep, "points deep in a lot");
      assertEquals(0, offEnd, "ends not at a road end");
      assertEquals(0, stepped, "ends off their town's height");
   }

   /** The whole 8192 atlas of NetworkTest, routed on 8 threads as in a new world, timed and drawn. */
   @Tag("bench")
   @Test
   void whole8192() {
      Result r = plan(7L, 8192.0, 8);
      check(r);
      draw(r, "trunks.png");
   }

   record Result(Atlas atlas, SyntheticWorld land, RoadPlan plan, long ms) {
   }

   /**
    * LIST-38 1j.23 (the user: "this hamlet settlement got no roads connected ,even though theres road going nearby, fix
    * that."): a village's lane or hamlet's track with no route found is routed again to the nearest road within reach; the
    * other roads stay as they were.
    */
   @Test
   void aVillageOrHamletWithNoRouteJoinsTheRoadNearby() {
      Result res = plan(7L, 2048.0, 4);
      RoadPlan plan = res.plan;
      int failedFor = -1;
      RoadPlan.Trunk was = null;
      for (int r = 0; r < plan.trunks.length && failedFor < 0; r++) {
         RoadPlan.Trunk t = plan.trunks[r];
         if (t.line != null && (t.cls == RoadClass.LANE || t.cls == RoadClass.TRACK) && plan.network.nodes.get(plan.network.roads.get(r).nodes().get(0)).site() >= 0) {
            failedFor = r;
            was = t;
         }
      }

      assertTrue(failedFor >= 0, "a village's or hamlet's road in the plan");
      // (Its route lost, as where the search failed.)
      double[][] before = new double[plan.trunks.length][];
      for (int r = 0; r < plan.trunks.length; r++) {
         before[r] = plan.trunks[r].line == null ? null : new double[]{plan.trunks[r].line.size(), plan.trunks[r].line.x[0]};
      }

      plan.trunks[failedFor] = new RoadPlan.Trunk(failedFor, was.cls, was.from, was.to, java.util.List.of(), null, 0L);
      java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
      try {
         plan.rejoin(pool);
      } finally {
         pool.shutdownNow();
      }

      RoadPlan.Trunk now = plan.trunks[failedFor];
      assertTrue(now.line != null, "routed again to a road nearby");
      assertEquals(was.from[0], now.line.x[0], 40.0, "from the same end");
      double near = Double.MAX_VALUE;
      for (int r = 0; r < plan.trunks.length; r++) {
         RoadPlan.Trunk o = plan.trunks[r];
         if (r != failedFor && o.line != null && o.cls != RoadClass.PILLAGER) {
            for (int i = 0; i < o.line.size(); i++) {
               near = Math.min(near, Math.hypot(o.line.x[i] - now.to[0], o.line.z[i] - now.to[1]));
            }
         }

         if (r != failedFor) {
            assertEquals(before[r] == null, o.line == null, "road " + r + " as it was");
            if (o.line != null) {
               assertEquals(before[r][0], o.line.size(), 0.0, "road " + r + " as it was");
            }
         }
      }

      assertTrue(near < 1e-6, "its end on a road routed: " + near);
      assertTrue(Math.hypot(now.to[0] - was.from[0], now.to[1] - was.from[1]) <= RoadPlan.REJOIN_REACH, "within reach");
   }

   static Result plan(long seed, double half, int threads) {
      SyntheticWorld land = new SyntheticWorld(seed);
      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas atlas = Atlas.plan(land, seed, o);
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      Network n = Network.plan(places, land);
      long t0 = System.nanoTime();
      RoadPlan plan = RoadPlan.route(atlas, n, land, threads);
      return new Result(atlas, land, plan, (System.nanoTime() - t0) / 1_000_000L);
   }

   static void check(Result res) {
      RoadPlan plan = res.plan;
      int[] count = new int[RoadClass.values().length];
      double[] length = new double[RoadClass.values().length];
      int failed = 0;
      int deep = 0;
      int points = 0;
      long sum = 0;
      long most = 0;
      int junctionEnds = 0;
      int missed = 0;
      double worst = 0.0;
      String firstDeep = "";
      double deepest = 0.0;
      String firstMiss = "";
      int single = 0;
      for (RoadPlan.Trunk t : plan.trunks) {
         single += t.line != null && t.line.size() == 1 ? 1 : 0;
         sum += t.nanos;
         most = Math.max(most, t.nanos);
         if (t.line == null) {
            failed++;
            continue;
         }

         count[t.cls.ordinal()]++;
         length[t.cls.ordinal()] += t.line.length();
         // Kept out of every settlement's land: no point deeper than NOGO in one.
         // (How far into a settlement's land each point is, where the raster says it is near the kept part: the raster's
         // cells are 8 blocks, so a point within one cell of NOGO is as far as the routing can tell.)
         int inside = 0;
         double depth = 0.0;
         for (int i = 0; i < t.line.size(); i++) {
            points++;
            double x = t.line.x[i];
            double z = t.line.z[i];
            if (!plan.kept(x, z) && !plan.kept(x + 8, z) && !plan.kept(x - 8, z) && !plan.kept(x, z + 8) && !plan.kept(x, z - 8)) {
               continue;
            }

            for (Atlas.Site s : res.atlas.sites) {
               var terr = res.atlas.territory(s);
               if (Math.hypot(x - terr.x(), z - terr.z()) > terr.reach()) {
                  continue;
               }

               double m = RoadPlan.NOGO - 16.0;
               while (m < terr.reach() && terr.owns(x, z, m + 2.0)) {
                  m += 2.0;
               }

               depth = Math.max(depth, m);
               if (m > RoadPlan.NOGO + RoadPlan.CELL) {
                  inside++;
               }
            }
         }

         deepest = Math.max(deepest, depth);
         if (inside > 0 && firstDeep.isEmpty()) {
            firstDeep = " (first: road " + t.road + " " + t.cls + " " + Math.round(t.line.length()) + " long, " + inside + " points, at most " + Math.round(depth) + " in)";
         }

         deep += inside;

         // A road ending at a junction ends on the road it joins.
         List<Integer> chain = plan.network.roads.get(t.road).nodes();
         for (int end = 0; end < 2; end++) {
            int node = end == 0 ? chain.get(0) : chain.get(chain.size() - 1);
            Integer on = plan.network.on.get(node);
            if (plan.network.nodes.get(node).site() >= 0 || on == null || plan.trunks[on].line == null) {
               continue;
            }

            junctionEnds++;
            int i = end == 0 ? 0 : t.line.size() - 1;
            double[] near = plan.trunks[on].line.nearest(t.line.x[i], t.line.z[i], 64.0);
            double d = near == null ? 64.0 : near[0];
            worst = Math.max(worst, d);
            if (d > 2.0) {
               missed++;
               if (firstMiss.isEmpty()) {
                  double[] a = plan.at[node];
                  firstMiss = " (first: road " + t.road + " " + t.cls + " end " + end + " at node " + node + " on road " + on + " " + plan.trunks[on].cls + ", in its nodes "
                     + plan.network.roads.get(on).nodes().contains(node) + ", its point " + (a == null ? "none" : Math.round(a[0]) + " " + Math.round(a[1])) + ", the end "
                     + Math.round(t.line.x[i]) + " " + Math.round(t.line.z[i]) + ")";
               }
            }
         }
      }

      String line = "RoadPlanTest " + (int)res.atlas.half + ": " + plan.trunks.length + " roads (royal " + count[0] + " " + Math.round(length[0]) + " blocks, trade " + count[1]
         + " " + Math.round(length[1]) + ", lane " + count[2] + " " + Math.round(length[2]) + ", track " + count[3] + " " + Math.round(length[3]) + "), " + failed
         + " not routed, " + single + " of one point (two lands meet there); " + deep + " of " + points + " points more than NOGO + a cell into a settlement's land, the deepest " + Math.round(deepest) + firstDeep + "; " + junctionEnds + " junction ends, " + missed
         + " off their road (worst " + Math.round(worst) + ")" + firstMiss + "; routed in " + res.ms + " ms (" + sum / 1_000_000L + " ms of routing, the longest " + most / 1_000_000L + ")";
      System.out.println(line);
      try {
         File out = new File("build/claude/renders/roads/roadplan-" + (int)res.atlas.half + ".txt");
         out.getParentFile().mkdirs();
         java.nio.file.Files.writeString(out.toPath(), line + System.lineSeparator());
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }

      assertTrue(failed <= plan.trunks.length / 50, failed + " of " + plan.trunks.length + " roads not routed");
      assertEquals(0, deep, "points deeper than NOGO + a cell in a settlement's land");
      assertEquals(0, missed, "junction ends off their road");
   }

   static void draw(Result res, String name) {
      Atlas atlas = res.atlas;
      SyntheticWorld land = res.land;
      int size = 1400;
      double half = atlas.half;
      double scale = 2.0 * half / size;
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      for (int px = 0; px < size; px++) {
         for (int pz = 0; pz < size; pz++) {
            double x = atlas.centreX - half + (px + 0.5) * scale;
            double z = atlas.centreZ - half + (pz + 0.5) * scale;
            int rgb;
            if (land.water(x, z)) {
               rgb = 0x2B4F7A;
            } else {
               int g = (int)Math.max(40, Math.min(200, 60 + (land.height(x, z) - 60.0) * 1.2));
               rgb = (g * 9 / 10) << 16 | g << 8 | (g * 8 / 10);
            }

            if (res.plan.kept(x, z)) {
               // (Settlements' land, kept out of: shaded.)
               rgb = (((rgb >> 16) & 255) * 3 / 4 + 60) << 16 | (((rgb >> 8) & 255) * 3 / 4) << 8 | ((rgb & 255) * 3 / 4);
            }

            img.setRGB(px, pz, rgb);
         }
      }

      Graphics2D gr = img.createGraphics();
      gr.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      // The straight edges faint, the routed roads over them.
      gr.setColor(new Color(255, 255, 255, 50));
      gr.setStroke(new BasicStroke(1f));
      for (Network.Edge e : res.plan.network.edges) {
         Network.Node a = res.plan.network.nodes.get(e.a());
         Network.Node b = res.plan.network.nodes.get(e.b());
         gr.drawLine(px(a.x(), atlas.centreX, half, scale), px(a.z(), atlas.centreZ, half, scale), px(b.x(), atlas.centreX, half, scale), px(b.z(), atlas.centreZ, half, scale));
      }

      Color[] colours = {new Color(240, 200, 40), new Color(230, 120, 30), new Color(120, 70, 30), new Color(200, 170, 120), new Color(140, 30, 30)};
      float[] widths = {3.5f, 2.5f, 1.6f, 1f, 1f};
      for (int cls = RoadClass.values().length - 1; cls >= 0; cls--) {
         gr.setColor(colours[cls]);
         gr.setStroke(new BasicStroke(widths[cls]));
         for (RoadPlan.Trunk t : res.plan.trunks) {
            if (t.cls.ordinal() != cls) {
               continue;
            }

            if (t.line == null) {
               gr.setColor(Color.RED);
               gr.drawLine(px(t.from[0], atlas.centreX, half, scale), px(t.from[1], atlas.centreZ, half, scale), px(t.to[0], atlas.centreX, half, scale), px(t.to[1], atlas.centreZ, half, scale));
               gr.setColor(colours[cls]);
               continue;
            }

            java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
            for (int i = 0; i < t.line.size(); i++) {
               double x = (t.line.x[i] - atlas.centreX + half) / scale;
               double z = (t.line.z[i] - atlas.centreZ + half) / scale;
               if (i == 0) {
                  path.moveTo(x, z);
               } else {
                  path.lineTo(x, z);
               }
            }

            gr.draw(path);
         }
      }

      for (Atlas.Site s : atlas.sites) {
         int x = px(s.x(), atlas.centreX, half, scale);
         int z = px(s.z(), atlas.centreZ, half, scale);
         RoadClass c = Network.classOf(s.tier());
         int r = c == null ? 3 : 6 - c.ordinal();
         gr.setColor(c == null ? new Color(200, 30, 30) : Color.WHITE);
         gr.fillOval(x - r / 2, z - r / 2, r, r);
      }

      gr.dispose();
      try {
         File out = new File("build/claude/renders/roads/" + name);
         out.getParentFile().mkdirs();
         javax.imageio.ImageIO.write(img, "png", out);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   private static int px(double v, double centre, double half, double scale) {
      return (int)((v - centre + half) / scale);
   }
}
