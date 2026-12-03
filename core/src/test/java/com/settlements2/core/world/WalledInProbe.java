/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.36 ("walled of segments, with no gate, fix that"; a capital's market shut in a triangle between two
 * walls, one of them "unnecessary"): the plan's ground on a block grid, its standing walls as barriers and their gates as
 * openings, flooded from outside the town; every pocket of ground the flood never reaches (POCKET blocks or more) is shut
 * in, with what stands in it and the wall sections round it. Cities and capitals on every kind of land, seeds 1 to SEEDS.
 * Written to `core/build/walled-in.txt`.
 */
@Tag("probe") // (a probe of many cities on 12 threads: `castleProbe`, not the tests; it ran the tests' JVM out of memory)
class WalledInProbe {
   static final int POCKET = 50;
   static final int SEEDS = Integer.getInteger("s2.walledSeeds", 6);
   /** Only these land kinds (comma list; all when empty). */
   static final String KINDS = System.getProperty("s2.walledKinds", "");

   @Test
   void noGroundIsWalledIn() throws Exception {
      List<String> names = new ArrayList<>();
      List<Future<String>> lines = new ArrayList<>();
      ExecutorService pool = Executors.newFixedThreadPool(12);
      try {
         for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
            for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
               if (!KINDS.isEmpty() && !java.util.Arrays.asList(KINDS.split(",")).contains(kind.name())) {
                  continue;
               }

               for (int seed = 1; seed <= SEEDS; seed++) {
                  int s = seed;
                  names.add(tier.id + " " + kind + " " + seed);
                  lines.add(pool.submit(() -> {
                     CastleWalls.prebuiltHere(true);
                     WallPockets.TRACE.set(new StringBuilder());
                     try {
                        return walledIn(SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, s, 1000.0), 0, 0, tier, s).blocks(), tier.id + "-" + kind.name().toLowerCase() + "-" + s) + (WallPockets.TRACE.get().length() > 0 ? "\n   opened: " + WallPockets.TRACE.get().toString().trim().replace("\n", "\n   opened: ") : "");
                     } finally {
                        WallPockets.TRACE.remove();
                        CastleWalls.prebuiltHere(false);
                     }
                  }));
               }
            }
         }

         StringBuilder report = new StringBuilder();
         int shut = 0;
         for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).get();
            report.append(names.get(i)).append(": ").append(line).append('\n');
            shut += line.startsWith("0 ") ? 0 : 1;
         }

         report.append(shut).append(" of ").append(lines.size()).append(" settlements with ground walled in\n");
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "walled-in.txt"), report);
         System.out.print(report);
         assertEquals(0, shut, shut + " settlements with ground walled in (core/build/walled-in.txt)");
      } finally {
         pool.shutdownNow();
      }
   }

   /** "N pockets walled in" and, per pocket, its size, middle, what stands in it and the wall sections round it. */
   static String walledIn(CityPlan plan, String name) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Wall w : plan.walls()) {
         double[] wb = Shapes.box(w.line());
         b[0] = Math.min(b[0], wb[0]);
         b[1] = Math.min(b[1], wb[1]);
         b[2] = Math.max(b[2], wb[2]);
         b[3] = Math.max(b[3], wb[3]);
      }

      if (b[0] > b[2]) {
         return "0 pockets (no walls)";
      }

      int x0 = (int)Math.floor(b[0]) - 8;
      int z0 = (int)Math.floor(b[1]) - 8;
      int w = (int)Math.ceil(b[2]) + 8 - x0;
      int d = (int)Math.ceil(b[3]) + 8 - z0;
      // (Each wall block's section: "kind#index", -1 none.)
      int[] owner = new int[w * d];
      java.util.Arrays.fill(owner, -1);
      List<String> sections = new ArrayList<>();
      for (CityPlan.Wall wl : plan.walls()) {
         List<double[]> line = wl.line();
         for (int i = 0; i < line.size(); i++) {
            boolean standing = wl.sections() == null || i >= wl.sections().size() || wl.sections().get(i);
            if (!standing) {
               continue;
            }

            int id = sections.size();
            sections.add(wl.kind() + "#" + i);
            double[] p = line.get(i);
            double[] q = line.get((i + 1) % line.size());
            int n = (int)Math.ceil(Math.hypot(q[0] - p[0], q[1] - p[1]) * 2.0) + 1;
            for (int k = 0; k <= n; k++) {
               double x = p[0] + (q[0] - p[0]) * k / n;
               double z = p[1] + (q[1] - p[1]) * k / n;
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     int cx = (int)Math.floor(x) + dx - x0;
                     int cz = (int)Math.floor(z) + dz - z0;
                     if (cx >= 0 && cz >= 0 && cx < w && cz < d) {
                        owner[cx * d + cz] = id;
                     }
                  }
               }
            }
         }
      }

      // (The gates open: four blocks round each.)
      for (CityPlan.Wall wl : plan.walls()) {
         for (double[] g : wl.gates()) {
            for (int dx = -4; dx <= 4; dx++) {
               for (int dz = -4; dz <= 4; dz++) {
                  int cx = (int)Math.floor(g[0]) + dx - x0;
                  int cz = (int)Math.floor(g[1]) + dz - z0;
                  if (cx >= 0 && cz >= 0 && cx < w && cz < d) {
                     owner[cx * d + cz] = -1;
                  }
               }
            }
         }
      }

      boolean[] seen = new boolean[w * d];
      flood(owner, seen, w, d, 0, 0, null);
      boolean[] shut = new boolean[w * d];
      int pockets = 0;
      StringBuilder which = new StringBuilder();
      for (int s = 0; s < w * d; s++) {
         if (seen[s] || owner[s] >= 0) {
            continue;
         }

         List<Integer> cells = new ArrayList<>();
         flood(owner, seen, w, d, s / d, s % d, cells);
         if (cells.size() < POCKET) {
            continue;
         }

         pockets++;
         for (int c : cells) {
            shut[c] = true;
         }

         TreeSet<String> round = new TreeSet<>();
         double sx = 0.0;
         double sz = 0.0;
         java.util.Set<Integer> in = new java.util.HashSet<>(cells);
         for (int c : cells) {
            int cx = c / d;
            int cz = c % d;
            sx += cx + x0 + 0.5;
            sz += cz + z0 + 0.5;
            for (int[] nb : new int[][]{{cx + 1, cz}, {cx - 1, cz}, {cx, cz + 1}, {cx, cz - 1}}) {
               if (nb[0] >= 0 && nb[1] >= 0 && nb[0] < w && nb[1] < d && owner[nb[0] * d + nb[1]] >= 0) {
                  round.add(sections.get(owner[nb[0] * d + nb[1]]));
               }
            }
         }

         TreeSet<String> stands = new TreeSet<>();
         for (CityPlan.Plot p : plan.plots()) {
            for (double[] v : sample(p.outline())) {
               int k = ((int)Math.floor(v[0]) - x0) * d + (int)Math.floor(v[1]) - z0;
               if (in.contains(k)) {
                  stands.add(p.use() + (p.landmark() != null ? ":" + p.landmark() : "") + "/" + p.ward());
                  break;
               }
            }
         }

         for (List<double[]> sq : plan.squares()) {
            for (double[] v : sample(sq)) {
               int k = ((int)Math.floor(v[0]) - x0) * d + (int)Math.floor(v[1]) - z0;
               if (in.contains(k)) {
                  stands.add("square");
                  break;
               }
            }
         }

         which.append(String.format(" | %d blocks at %.0f,%.0f, holds %s, walls %s", cells.size(), sx / cells.size(), sz / cells.size(), stands, round));
      }

      if (pockets > 0) {
         picture(plan, name, owner, shut, w, d, x0, z0);
      }

      return pockets + " pockets walled in" + which;
   }

   /** The walled-in pockets drawn: ground white, standing walls black, sections left down grey, gates red, pockets orange, lots' outlines blue. */
   private static void picture(CityPlan plan, String name, int[] owner, boolean[] shut, int w, int d, int x0, int z0) {
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, d, java.awt.image.BufferedImage.TYPE_INT_RGB);
      for (int x = 0; x < w; x++) {
         for (int z = 0; z < d; z++) {
            int k = x * d + z;
            img.setRGB(x, z, owner[k] >= 0 ? 0x101010 : shut[k] ? 0xf08a24 : 0xf4f4f0);
         }
      }

      java.awt.Graphics2D g = img.createGraphics();
      g.setColor(new java.awt.Color(0x6f9fd8));
      for (CityPlan.Plot p : plan.plots()) {
         java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
         for (int i = 0; i < p.outline().size(); i++) {
            double[] v = p.outline().get(i);
            if (i == 0) {
               path.moveTo(v[0] - x0, v[1] - z0);
            } else {
               path.lineTo(v[0] - x0, v[1] - z0);
            }
         }
         path.closePath();
         g.draw(path);
      }

      for (CityPlan.Wall wl : plan.walls()) {
         for (int i = 0; i < wl.line().size(); i++) {
            boolean standing = wl.sections() == null || i >= wl.sections().size() || wl.sections().get(i);
            double[] a = wl.line().get(i);
            double[] c = wl.line().get((i + 1) % wl.line().size());
            g.setColor(standing ? Color.BLACK : new java.awt.Color(0xb0b0b0));
            g.drawLine((int)a[0] - x0, (int)a[1] - z0, (int)c[0] - x0, (int)c[1] - z0);
            if (standing && i % 5 == 0) {
               g.setColor(new java.awt.Color(0x2050c0));
               g.drawString(wl.kind() + "#" + i, (int)((a[0] + c[0]) / 2) - x0, (int)((a[1] + c[1]) / 2) - z0);
            }
         }

         g.setColor(Color.RED);
         for (double[] gt : wl.gates()) {
            g.fillOval((int)gt[0] - x0 - 4, (int)gt[1] - z0 - 4, 9, 9);
         }
      }

      g.dispose();
      try {
         java.io.File dir = new java.io.File("build/claude/renders/walled-in");
         dir.mkdirs();
         javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, name + ".png"));
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   private static final class Color {
      static final java.awt.Color BLACK = java.awt.Color.BLACK;
      static final java.awt.Color RED = java.awt.Color.RED;
   }

   /** A polygon's corners and the points every two blocks along and inside it (its middle). */
   private static List<double[]> sample(List<double[]> poly) {
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < poly.size(); i++) {
         double[] p = poly.get(i);
         double[] q = poly.get((i + 1) % poly.size());
         int n = Math.max(1, (int)(Math.hypot(q[0] - p[0], q[1] - p[1]) / 2.0));
         for (int k = 0; k < n; k++) {
            out.add(new double[]{p[0] + (q[0] - p[0]) * k / n, p[1] + (q[1] - p[1]) * k / n});
         }
      }

      double[] box = Shapes.box(poly);
      for (double x = box[0] + 1.0; x < box[2]; x += 2.0) {
         for (double z = box[1] + 1.0; z < box[3]; z += 2.0) {
            if (Shapes.inside(poly, x, z)) {
               out.add(new double[]{x, z});
            }
         }
      }

      return out;
   }

   private static void flood(int[] owner, boolean[] seen, int w, int d, int sx, int sz, List<Integer> cells) {
      ArrayDeque<int[]> queue = new ArrayDeque<>();
      queue.add(new int[]{sx, sz});
      seen[sx * d + sz] = true;
      while (!queue.isEmpty()) {
         int[] c = queue.poll();
         if (cells != null) {
            cells.add(c[0] * d + c[1]);
         }

         int[][] next = {{c[0] + 1, c[1]}, {c[0] - 1, c[1]}, {c[0], c[1] + 1}, {c[0], c[1] - 1}};
         for (int[] nb : next) {
            if (nb[0] < 0 || nb[1] < 0 || nb[0] >= w || nb[1] >= d) {
               continue;
            }

            int k = nb[0] * d + nb[1];
            if (!seen[k] && owner[k] < 0) {
               seen[k] = true;
               queue.add(nb);
            }
         }
      }
   }
}
