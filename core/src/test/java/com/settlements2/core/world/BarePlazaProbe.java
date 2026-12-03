/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.34 ("explain these empty areas": bare paved plazas of ~25 x 20 to ~100 x 100 in the user's world): the big
 * connected patches of a settlement's paved ground (street kind) with no building on them, their size and what the plan
 * says is there (BuildPlan.here at a cell of each). `./gradlew :core:castleBench --tests "*BarePlazaProbe"`.
 */
@Tag("bench")
class BarePlazaProbe {
   @Test
   void barePavedPatches() {
      // (-Ps2.bench=towns: market towns and towns on every test terrain, seeds 1-3 (the 38th list's 1j.31/1j.32, bare
      // plateaus beside open town walls in two market towns); otherwise the cities and capital of 1j.34.)
      List<Object[]> runs = new ArrayList<>();
      if ("towns".equals(System.getProperty("s2.bench"))) {
         for (Tier t : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN}) {
            for (SyntheticTerrain.Kind k : SyntheticTerrain.Kind.values()) {
               for (int s = 1; s <= 3; s++) {
                  runs.add(new Object[]{t, s, k});
               }
            }
         }
      } else {
         runs.add(new Object[]{Tier.CITY, 2, SyntheticTerrain.Kind.PLAINS});
         runs.add(new Object[]{Tier.CITY, 4, SyntheticTerrain.Kind.PLAINS});
         runs.add(new Object[]{Tier.CAPITAL, 2, SyntheticTerrain.Kind.PLAINS});
      }

      runs.parallelStream().forEach(run -> {
         Tier tier = (Tier)run[0];
         int seed = (Integer)run[1];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)run[2];
         SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         GroundPlan g = build.ground;
         int[] b = g.bounds();
         int nx = (b[2] - b[0]) / GroundPlan.STEP + 1;
         int nz = (b[3] - b[1]) / GroundPlan.STEP + 1;
         boolean[] seen = new boolean[nx * nz];
         for (int i = 0; i < nx; i++) {
            for (int j = 0; j < nz; j++) {
               if (seen[i * nz + j] || g.cellKind(i, j) != GroundPlan.STREET) {
                  continue;
               }

               // The patch: street cells joined side by side; its "wide" cells those with street all round within 3 cells
               // (a plaza, not a street's length).
               int cells = 0;
               int wide = 0;
               java.util.Map<String, Integer> under = new java.util.TreeMap<>();
               int[] box = {i, j, i, j};
               int[] at = null;
               ArrayDeque<int[]> todo = new ArrayDeque<>();
               todo.add(new int[]{i, j});
               seen[i * nz + j] = true;
               while (!todo.isEmpty()) {
                  int[] c = todo.poll();
                  cells++;
                  boolean all = true;
                  for (int di = -3; di <= 3 && all; di++) {
                     for (int dj = -3; dj <= 3 && all; dj++) {
                        int a = c[0] + di;
                        int d = c[1] + dj;
                        all = a >= 0 && d >= 0 && a < nx && d < nz && g.cellKind(a, d) == GroundPlan.STREET;
                     }
                  }

                  if (all) {
                     wide++;
                     at = at == null ? c : at;
                     String h = build.here(b[0] + c[0] * GroundPlan.STEP, b[1] + c[1] * GroundPlan.STEP);
                     h = h.replaceAll("[(]shaped [^)]*[)]", "").replaceFirst("^[^;]*; ", "");
                     under.merge(h, 1, Integer::sum);
                  }

                  box[0] = Math.min(box[0], c[0]);
                  box[1] = Math.min(box[1], c[1]);
                  box[2] = Math.max(box[2], c[0]);
                  box[3] = Math.max(box[3], c[1]);
                  int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                  for (int[] w : ways) {
                     int a = c[0] + w[0];
                     int d = c[1] + w[1];
                     if (a >= 0 && d >= 0 && a < nx && d < nz && !seen[a * nz + d] && g.cellKind(a, d) == GroundPlan.STREET) {
                        seen[a * nz + d] = true;
                        todo.add(new int[]{a, d});
                     }
                  }
               }

               // (Wide ground of 400 blocks or more: 100 cells of 2 x 2.)
               if (wide * GroundPlan.STEP * GroundPlan.STEP >= 400 && at != null) {
                  double x = b[0] + at[0] * GroundPlan.STEP;
                  double z = b[1] + at[1] * GroundPlan.STEP;
                  System.out.println("BarePlazaProbe: " + tier.id + " " + kind + " " + seed + ": plaza ground " + wide * 4 + " blocks (patch " + cells * 4 + ", box "
                     + (box[2] - box[0]) * 2 + " x " + (box[3] - box[1]) * 2 + ") at " + (int)x + " " + (int)z + ": " + build.here(x, z));
                  // (1j.31/1j.32: how far the patch's middle is from an open stretch of the outer wall and from a built one.)
                  double open = Double.MAX_VALUE;
                  double shut = Double.MAX_VALUE;
                  for (var w : settled.blocks().walls()) {
                     if (!"outer".equals(w.kind()) && !"palisade".equals(w.kind())) {
                        continue;
                     }

                     int m = w.line().size();
                     for (int k = 0; k < m; k++) {
                        double[] a = w.line().get(k);
                        double[] q = w.line().get((k + 1) % m);
                        double d = Shapes.segment(x, z, a, q);
                        if (k < w.sections().size() && w.sections().get(k)) {
                           shut = Math.min(shut, d);
                        } else {
                           open = Math.min(open, d);
                        }
                     }
                  }

                  System.out.println(String.format("BarePlazaProbe:    the outer wall: open %.0f away, built %.0f away", open, shut));
                  // (A picture, 2 px a block, 140 blocks round the patch's middle: natural green, street grey, lot tan, farm
                  // yellow, water blue, the patch's middle magenta; the outer wall built red, open orange.)
                  try {
                     int r = 140;
                     java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(4 * r, 4 * r, java.awt.image.BufferedImage.TYPE_INT_RGB);
                     int[] col = {0x5a8a3a, 0x9a9a9a, 0xc8a878, 0xd8c848, 0x3a6ad8};
                     for (int px = 0; px < 2 * r; px++) {
                        for (int pz = 0; pz < 2 * r; pz++) {
                           int ci = ((int)x - r + px - b[0]) / GroundPlan.STEP;
                           int cj = ((int)z - r + pz - b[1]) / GroundPlan.STEP;
                           int rgb = 0x202020;
                           if (ci >= 0 && cj >= 0 && ci < nx && cj < nz) {
                              rgb = col[Math.min(4, Math.max(0, g.cellKind(ci, cj)))];
                           }
                           img.setRGB(2 * px, 2 * pz, rgb);
                           img.setRGB(2 * px + 1, 2 * pz, rgb);
                           img.setRGB(2 * px, 2 * pz + 1, rgb);
                           img.setRGB(2 * px + 1, 2 * pz + 1, rgb);
                        }
                     }

                     java.awt.Graphics2D gr = img.createGraphics();
                     gr.setStroke(new java.awt.BasicStroke(3f));
                     for (var w : settled.blocks().walls()) {
                        int m = w.line().size();
                        for (int k = 0; k < m; k++) {
                           double[] a = w.line().get(k);
                           double[] q = w.line().get((k + 1) % m);
                           boolean built = k < w.sections().size() && w.sections().get(k);
                           boolean outer = "outer".equals(w.kind()) || "palisade".equals(w.kind());
                           gr.setColor(!outer ? new java.awt.Color(0x8030a0) : built ? java.awt.Color.RED : java.awt.Color.ORANGE);
                           gr.drawLine((int)(2 * (a[0] - x + r)), (int)(2 * (a[1] - z + r)), (int)(2 * (q[0] - x + r)), (int)(2 * (q[1] - z + r)));
                        }
                     }

                     gr.setColor(java.awt.Color.MAGENTA);
                     gr.fillOval(2 * r - 6, 2 * r - 6, 12, 12);
                     java.io.File out = new java.io.File("build/claude/bare/" + tier.id + "_" + kind + "_" + seed + "_" + (int)x + "_" + (int)z + ".png");
                     out.getParentFile().mkdirs();
                     javax.imageio.ImageIO.write(img, "png", out);
                  } catch (java.io.IOException e) {
                     throw new RuntimeException(e);
                  }
                  under.entrySet().stream().sorted((p1, p2) -> p2.getValue() - p1.getValue()).limit(6)
                     .forEach(e -> System.out.println("BarePlazaProbe:    " + e.getValue() * 4 + " blocks: " + e.getKey()));
               }
            }
         }
      });
   }
}
