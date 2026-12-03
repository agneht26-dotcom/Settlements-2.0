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
import org.junit.jupiter.api.Test;

/**
 * Roads step 3 (docs/ROADS.md §11.4): the network by tier over a whole 8192-block atlas. Every villagers' settlement is
 * joined; the royal and trade roads have few loops and no long detours (the t-spanner); villages and hamlets branch off
 * with no loops, meeting the roads in T-junctions; it is planned well within the 30 s budget (§8). Drawn into
 * build/claude/renders/roads/network.png (royal gold, trade orange, lanes brown, tracks tan, pillagers' sites red).
 */
class NetworkTest {
   @Test
   void networkByTier() {
      SyntheticWorld land = new SyntheticWorld(7L);
      Atlas.Options o = new Atlas.Options();
      o.half = 8192.0;
      Atlas atlas = Atlas.plan(land, 7L, o);
      List<Network.Place> places = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         RoadClass c = Network.classOf(s.tier());
         if (c != null) {
            places.add(new Network.Place(s.id(), s.x(), s.z(), c));
         }
      }

      long t0 = System.nanoTime();
      Network n = Network.plan(places, land);
      long ms = (System.nanoTime() - t0) / 1_000_000L;
      draw(n, atlas, land);

      int[] byClass = new int[RoadClass.values().length];
      int upper = 0;
      int upperNodes = 0;
      for (Network.Edge e : n.edges) {
         byClass[e.cls().ordinal()]++;
         upper += e.cls().ordinal() <= RoadClass.TRADE.ordinal() ? 1 : 0;
      }

      for (Network.Node v : n.nodes) {
         upperNodes += v.cls().ordinal() <= RoadClass.TRADE.ordinal() ? 1 : 0;
      }

      // (Junctions on the royal and trade roads split them: each adds a node and an edge there, no loop.)
      int upperLoops = upper - upperNodes + 1;
      int allLoops = n.edges.size() - n.nodes.size() + n.pieces();

      // T-junctions: a lane or track meeting a road along it, at an angle.
      List<List<int[]>> adj = n.adjacency();
      int junctions = 0;
      int square = 0;
      for (Network.Node v : n.nodes) {
         if (v.site() >= 0) {
            continue;
         }

         junctions++;
         double[] road = null;
         double[] branch = null;
         for (int[] e : adj.get(v.id())) {
            Network.Node o2 = n.nodes.get(e[0]);
            double[] dir = {o2.x() - v.x(), o2.z() - v.z()};
            if (n.edges.get(e[1]).cls() == v.cls()) {
               road = dir;
            } else if (branch == null) {
               branch = dir;
            }
         }

         if (road != null && branch != null) {
            double cos = Math.abs(road[0] * branch[0] + road[1] * branch[1]) / Math.hypot(road[0], road[1]) / Math.hypot(branch[0], branch[1]);
            square += cos < 0.5 ? 1 : 0;
         }
      }

      // The spanner: the network's way between trade-level places near each other at most T times the straight road.
      int pairs = 0;
      int detours = 0;
      for (int a = 0; a < n.nodes.size(); a++) {
         for (int b = a + 1; b < n.nodes.size(); b++) {
            Network.Node p = n.nodes.get(a);
            Network.Node q = n.nodes.get(b);
            if (p.site() < 0 || q.site() < 0 || p.cls().ordinal() > 1 || q.cls().ordinal() > 1 || Math.hypot(p.x() - q.x(), p.z() - q.z()) > 2500.0) {
               continue;
            }

            pairs++;
            double direct = n.cost(p.x(), p.z(), q.x(), q.z(), RoadClass.TRADE);
            detours += n.way(a, b, Double.POSITIVE_INFINITY, RoadClass.TRADE) > direct * Network.T * 1.05 ? 1 : 0;
         }
      }

      System.out.println("NetworkTest: " + places.size() + " settlements, " + n.nodes.size() + " nodes, edges royal " + byClass[0] + " trade " + byClass[1]
         + " lane " + byClass[2] + " track " + byClass[3] + "; loops " + upperLoops + " in the royal and trade roads, " + allLoops + " in all; "
         + junctions + " junctions, " + square + " of them at a wide angle; " + detours + " of " + pairs + " near pairs over T; planned in " + ms + " ms");
      assertEquals(1, n.pieces(), "every villagers' settlement joined");
      assertEquals(upperLoops, allLoops, "lanes and tracks add no loops");
      assertTrue(upper <= 1.8 * (upperNodes - 1), "sparse: " + upper + " royal and trade roads for " + upperNodes + " places");
      assertTrue(junctions > 10 && square >= junctions * 0.8, "T-junctions: " + square + " of " + junctions);
      assertTrue(detours <= pairs * 0.05, "few detours over T: " + detours + " of " + pairs);
      assertTrue(ms < 30_000L, "within the 30 s budget: " + ms + " ms");
   }

   /**
    * Roads step 4c: the only royal or trade place of an area (no spanner for it) is joined all the same, its villages and
    * hamlets branching off it with no loops (the 1024 atlas of RoadPlanTest had one left with no road, its villages joined
    * among themselves). By hand, and that atlas.
    */
   @Test
   void aLonePlaceIsJoined() {
      SyntheticWorld land = new SyntheticWorld(7L);
      List<Network.Place> places = List.of(new Network.Place(0, 0.0, 0.0, RoadClass.TRADE), new Network.Place(1, 300.0, 0.0, RoadClass.LANE),
         new Network.Place(2, -400.0, 100.0, RoadClass.LANE), new Network.Place(3, 0.0, 500.0, RoadClass.LANE), new Network.Place(4, 600.0, 600.0, RoadClass.LANE),
         new Network.Place(5, 200.0, -300.0, RoadClass.TRACK), new Network.Place(6, -700.0, -200.0, RoadClass.TRACK));
      Network n = Network.plan(places, land);
      boolean joined = n.edges.stream().anyMatch(e -> e.a() == 0 || e.b() == 0);
      assertTrue(joined, "the town has a road");
      assertEquals(1, n.pieces(), "every place joined");
      assertEquals(n.nodes.size() - 1, n.edges.size(), "no loops");

      Atlas.Options o = new Atlas.Options();
      o.half = 1024.0;
      Atlas atlas = Atlas.plan(land, 7L, o);
      Network a = Network.plan(Network.places(atlas), land);
      assertEquals(1, a.pieces(), "every villagers' settlement of the 1024 atlas joined");
      // (No loops but the major pillagers' chain, 1h.36: each of its links closes one.)
      long chained = a.edges.stream().filter(e -> a.nodes.get(e.a()).cls() == RoadClass.PILLAGER && a.nodes.get(e.b()).cls() == RoadClass.PILLAGER).count();
      assertEquals(a.nodes.size() - 1 + chained, a.edges.size(), "no loops in the 1024 atlas but the pillagers' chain");
   }

   /**
    * The 36th list's 1h.36 (the user's picks "all mojor ones in a chain", "Citadel, fortress, war camp"): the major
    * pillagers' sites joined in chains of pillagers' tracks (each linked to two at most, no loop), besides each one's own
    * track to the villagers' roads; the minor sites keep only their own track. Since 1m.36 (docs/picks/
    * pillager-roads-500-2026-11-19.json) every pillagers' road is Network.PILLAGER_MAX or shorter: links only between
    * sites that near, a track only to a road that near.
    */
   @Test
   void majorPillagersInOneChain() {
      SyntheticWorld land = new SyntheticWorld(7L);
      List<Network.Place> places = new java.util.ArrayList<>(List.of(new Network.Place(0, 0.0, 0.0, RoadClass.ROYAL),
         new Network.Place(1, 1200.0, 200.0, RoadClass.ROYAL), new Network.Place(2, 500.0, -400.0, RoadClass.LANE)));
      // (Three majors in a row each within 500 of the next, two far off: two links.)
      double[][] majors = {{-600.0, 700.0}, {-300.0, 950.0}, {150.0, 1150.0}, {-900.0, -800.0}, {2600.0, 1100.0}};
      for (int i = 0; i < majors.length; i++) {
         places.add(new Network.Place(10 + i, majors[i][0], majors[i][1], RoadClass.PILLAGER, true));
      }

      double[][] minors = {{-200.0, 300.0}, {1000.0, -600.0}, {200.0, -2900.0}};
      for (int i = 0; i < minors.length; i++) {
         places.add(new Network.Place(20 + i, minors[i][0], minors[i][1], RoadClass.PILLAGER));
      }

      Network n = Network.plan(places, land);
      int[] chain = new int[40];
      int links = 0;
      int[] parent = new int[n.nodes.size()];
      for (int i = 0; i < parent.length; i++) {
         parent[i] = i;
      }

      for (Network.Edge e : n.edges) {
         Network.Node a = n.nodes.get(e.a());
         Network.Node b = n.nodes.get(e.b());
         if (a.cls() == RoadClass.PILLAGER || b.cls() == RoadClass.PILLAGER) {
            assertTrue(Math.hypot(a.x() - b.x(), a.z() - b.z()) <= Network.PILLAGER_MAX + 1e-6, "a pillagers' road over 500: " + a + " " + b);
         }

         if (a.cls() == RoadClass.PILLAGER && b.cls() == RoadClass.PILLAGER) {
            assertEquals(RoadClass.PILLAGER, e.cls(), "a pillagers' track");
            assertTrue(a.site() >= 10 && a.site() < 20 && b.site() >= 10 && b.site() < 20, "only the major sites chained: " + a.site() + " " + b.site());
            chain[a.site()]++;
            chain[b.site()]++;
            links++;
            int ra = e.a();
            while (parent[ra] != ra) {
               ra = parent[ra];
            }

            int rb = e.b();
            while (parent[rb] != rb) {
               rb = parent[rb];
            }

            assertTrue(ra != rb, "no loop in the chain");
            parent[ra] = rb;
         }
      }

      assertEquals(2, links, "the three majors within 500 of each other chained, the far ones not");
      for (int i = 0; i < majors.length; i++) {
         assertTrue(chain[10 + i] <= 2, "each major site linked to two at most: " + chain[10 + i]);
      }

      int own = 0;
      int none = 0;
      for (Network.Node v : n.nodes) {
         if (v.cls() == RoadClass.PILLAGER) {
            long k = n.edges.stream().filter(e -> (e.a() == v.id() || e.b() == v.id()) && n.nodes.get(e.a() == v.id() ? e.b() : e.a()).cls() != RoadClass.PILLAGER).count();
            assertTrue(k <= 1, "one track at most to the villagers' roads: site " + v.site());
            own += (int)k;
            none += k == 0 ? 1 : 0;
         }
      }

      System.out.println("NetworkTest: pillagers' sites with a track to the villagers' roads " + own + ", without (none within 500) " + none + "; chain links " + links);
      assertTrue(own >= 1 && none >= 2, "the near ones with a track, the far ones (2600 1100, 200 -2900) without: " + own + ", " + none);
   }

   private static void draw(Network n, Atlas atlas, SyntheticWorld land) {
      int size = 1024;
      double half = atlas.half;
      double scale = 2.0 * half / size;
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      for (int px = 0; px < size; px++) {
         for (int pz = 0; pz < size; pz++) {
            double x = atlas.centreX - half + (px + 0.5) * scale;
            double z = atlas.centreZ - half + (pz + 0.5) * scale;
            if (land.water(x, z)) {
               img.setRGB(px, pz, 0x2B4F7A);
            } else {
               int g = (int)Math.max(40, Math.min(200, 60 + (land.height(x, z) - 60.0) * 1.2));
               img.setRGB(px, pz, (g * 9 / 10) << 16 | g << 8 | (g * 8 / 10));
            }
         }
      }

      Graphics2D gr = img.createGraphics();
      gr.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      Color[] colours = {new Color(240, 200, 40), new Color(230, 120, 30), new Color(120, 70, 30), new Color(200, 170, 120), new Color(140, 30, 30)};
      float[] widths = {4f, 3f, 1.6f, 1f, 1f};
      for (int cls = RoadClass.values().length - 1; cls >= 0; cls--) {
         gr.setColor(colours[cls]);
         gr.setStroke(new BasicStroke(widths[cls]));
         for (Network.Edge e : n.edges) {
            if (e.cls().ordinal() == cls) {
               Network.Node a = n.nodes.get(e.a());
               Network.Node b = n.nodes.get(e.b());
               gr.drawLine(px(a.x(), atlas, scale), px(a.z(), atlas, scale, true), px(b.x(), atlas, scale), px(b.z(), atlas, scale, true));
            }
         }
      }

      for (Atlas.Site s : atlas.sites) {
         int x = px(s.x(), atlas, scale);
         int z = px(s.z(), atlas, scale, true);
         RoadClass c = Network.classOf(s.tier());
         int r = c == null ? 3 : 6 - c.ordinal();
         gr.setColor(c == null ? new Color(200, 30, 30) : Color.WHITE);
         gr.fillOval(x - r / 2, z - r / 2, r, r);
      }

      gr.dispose();
      try {
         File out = new File("build/claude/renders/roads/network.png");
         out.getParentFile().mkdirs();
         javax.imageio.ImageIO.write(img, "png", out);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   private static int px(double v, Atlas atlas, double scale) {
      return (int)((v - atlas.centreX + atlas.half) / scale);
   }

   private static int px(double v, Atlas atlas, double scale, boolean z) {
      return (int)((v - atlas.centreZ + atlas.half) / scale);
   }
}
