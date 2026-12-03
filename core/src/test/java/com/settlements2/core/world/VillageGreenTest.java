/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/**
 * The village green redone from the user's Gemini pictures (2026-11-16): a big hand-built tree with seats round it (a
 * template), a pond with a stone rim (a template), worn desire-line paths from the lanes to the well, the pond, the tree
 * and the maypole instead of the regular ring and cross, and nothing on the doors.
 */
class VillageGreenTest {
   /** The path cells the old ring (1.5 in from the edge) and cross (a block each side of the middle) laid on a green. */
   private static int oldPath(List<double[]> outline) {
      double[] c = Shapes.centre(outline);
      double[] b = Shapes.box(outline);
      int n = 0;
      for (int x = (int)Math.floor(b[0]); x <= b[2]; x++) {
         for (int z = (int)Math.floor(b[1]); z <= b[3]; z++) {
            double px = x + 0.5;
            double pz = z + 0.5;
            if (Shapes.inside(outline, px, pz)
               && (Shapes.edge(px, pz, outline) < 1.5 || Math.abs(px - c[0]) < 1.0 || Math.abs(pz - c[1]) < 1.0)) {
               n++;
            }
         }
      }

      return n;
   }

   private static int cells(List<double[]> outline) {
      double[] b = Shapes.box(outline);
      int n = 0;
      for (int x = (int)Math.floor(b[0]); x <= b[2]; x++) {
         for (int z = (int)Math.floor(b[1]); z <= b[3]; z++) {
            n += Shapes.inside(outline, x + 0.5, z + 0.5) ? 1 : 0;
         }
      }

      return n;
   }

   private static String bytes(String id) throws IOException {
      Path p = Path.of("..", "neoforge", "src", "main", "resources", "data", "settlements2_prebuilt", "structure", id.substring(id.indexOf(':') + 1) + ".nbt");
      try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(p))) {
         return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
      }
   }

   @Test
   void greenFromTheReferences() throws IOException {
      int greens = 0;
      int oldTrees = 0;
      int ponds = 0;
      int entriesTotal = 0;
      int entriesJoined = 0;
      int newPath = 0;
      int oldPath = 0;
      List<String> faults = new ArrayList<>();
      for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.HAMLET}) {
         for (int seed = 1; seed <= (tier == Tier.VILLAGE ? 20 : 6); seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            CityPlan plan = settled.blocks();
            BuildPlan build = BuildPlan.of(plan, settled.land());
            List<Commons.Piece> pieces = build.commons();
            for (CityPlan.Plot plot : plan.plots()) {
               if (!"village_green".equals(plot.landmark())) {
                  continue;
               }

               greens++;
               String tag = tier + " " + seed;
               List<double[]> outline = plot.outline();
               double[] c = Shapes.centre(outline);
               List<Commons.Piece> mine = new ArrayList<>();
               Set<Long> path = new HashSet<>();
               for (Commons.Piece p : pieces) {
                  if (Shapes.inside(outline, p.x() + 0.5, p.z() + 0.5)) {
                     if (p.kind() == Commons.PATH) {
                        path.add(Commons.cell(p.x(), p.z()));
                     } else {
                        mine.add(p);
                     }
                  }
               }

               StringBuilder kinds = new StringBuilder();
               for (Commons.Piece p : mine) {
                  kinds.append(p.kind()).append('@').append(p.x()).append(',').append(p.z()).append(' ');
               }

               double[] gb = Shapes.box(outline);
               System.out.println("VillageGreenTest green " + tag + " box " + (int)(gb[2] - gb[0]) + "x" + (int)(gb[3] - gb[1]) + " cells " + cells(outline) + ": " + kinds);
               boolean tree = mine.stream().anyMatch(p -> p.kind() == Commons.OLD_TREE);
               oldTrees += tree ? 1 : 0;
               boolean smallTree = mine.stream().anyMatch(p -> p.kind() == Commons.SMALL_TREE);
               if (!tree && !smallTree) {
                  faults.add(tag + ": no tree on the green");
               }

               ponds += mine.stream().anyMatch(p -> p.kind() == Commons.POND) ? 1 : 0;
               // Fewer path cells than the regular ring and cross, and not a green paved over.
               int old = oldPath(outline);
               oldPath += old;
               newPath += path.size();
               if (path.size() >= old) {
                  faults.add(tag + ": " + path.size() + " path cells, the ring and cross had " + old);
               }

               if (path.size() > cells(outline) * 0.4) {
                  faults.add(tag + ": the green is mostly path");
               }

               // The lanes: each way in joins a goal (the tree, the well, the pond or the maypole) along path cells.
               List<Commons.Piece> goals = mine.stream().filter(p -> p.kind() == Commons.OLD_TREE || p.kind() == Commons.SMALL_TREE
                  || p.kind() == Commons.WELL || p.kind() == Commons.MAYPOLE || p.kind() == Commons.POND).toList();
               for (double[] e : Commons.entries(plan, outline, c)) {
                  entriesTotal++;
                  int ex = (int)Math.floor(e[0]);
                  int ez = (int)Math.floor(e[1]);
                  Set<Long> seen = new HashSet<>();
                  ArrayDeque<int[]> todo = new ArrayDeque<>();
                  for (int dx = -2; dx <= 2; dx++) {
                     for (int dz = -2; dz <= 2; dz++) {
                        if (path.contains(Commons.cell(ex + dx, ez + dz)) && seen.add(Commons.cell(ex + dx, ez + dz))) {
                           todo.add(new int[]{ex + dx, ez + dz});
                        }
                     }
                  }

                  boolean joined = false;
                  while (!todo.isEmpty() && !joined) {
                     int[] q = todo.poll();
                     for (Commons.Piece g : goals) {
                        int reach = Commons.HALF[g.kind()] + 2;
                        joined |= Math.abs(g.x() - q[0]) <= reach && Math.abs(g.z() - q[1]) <= reach;
                     }

                     for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                           if (path.contains(Commons.cell(q[0] + dx, q[1] + dz)) && seen.add(Commons.cell(q[0] + dx, q[1] + dz))) {
                              todo.add(new int[]{q[0] + dx, q[1] + dz});
                           }
                        }
                     }
                  }

                  entriesJoined += joined ? 1 : 0;
                  if (!joined) {
                     faults.add(tag + ": the way in at " + ex + ", " + ez + " reaches no goal");
                  }
               }

               // Nothing on a door or in the green's edge strip, where the lanes and doors come in.
               for (Commons.Piece p : mine) {
                  if (Shapes.edge(p.x() + 0.5, p.z() + 0.5, outline) < Commons.EDGE_KEEP) {
                     faults.add(tag + ": piece " + p.kind() + " at the green's edge");
                  }
               }

               for (CityPlan.Plot h : plan.plots()) {
                  if (h.footprint() == null || h.front() == null || h.front().isEmpty() || !"house".equals(h.use())) {
                     continue;
                  }

                  double fx = h.front().stream().mapToDouble(q -> q[0]).average().orElse(0.0);
                  double fz = h.front().stream().mapToDouble(q -> q[1]).average().orElse(0.0);
                  for (Commons.Piece p : mine) {
                     if (Math.abs(p.x() + 0.5 - fx) <= Commons.HALF[p.kind()] + 1 && Math.abs(p.z() + 0.5 - fz) <= Commons.HALF[p.kind()] + 1) {
                        faults.add(tag + ": piece " + p.kind() + " at " + p.x() + ", " + p.z() + " on a house's front");
                     }
                  }
               }
            }
         }
      }

      System.out.println("VillageGreenTest: " + greens + " greens, old trees " + oldTrees + ", ponds " + ponds + ", path cells " + newPath + " (the ring and cross: "
         + oldPath + "), ways in joined " + entriesJoined + " of " + entriesTotal + ", faults " + faults);
      assertTrue(greens >= 6, "greens " + greens);
      assertTrue(oldTrees >= 3, "big trees " + oldTrees);
      assertTrue(ponds >= 3, "ponds " + ponds);
      assertTrue(entriesTotal >= 6, "ways in " + entriesTotal);
      assertTrue(faults.isEmpty(), faults.toString());
   }

   /** The templates of every climate exist; the pond's has a stone rim, water, lily pads and reeds; the big tree its seats and a lantern. */
   @Test
   void templatesOfEveryClimate() throws IOException {
      for (Style.Climate climate : Style.Climate.values()) {
         assertTrue(Prebuilt.of("green_tree_big", climate).size() >= 2, "big trees " + climate);
         assertTrue(Prebuilt.of("green_tree_small", climate).size() >= 2, "small trees " + climate);
         assertTrue(Prebuilt.of("green_pond", climate).size() >= 2, "ponds " + climate);
         for (Prebuilt.Entry e : Prebuilt.of("green_pond", climate)) {
            String b = bytes(e.id());
            assertTrue(b.contains("water") && b.contains("lily_pad") && b.contains("sugar_cane"), e.id());
            assertTrue(b.contains("cobblestone") || b.contains("cobbled_deepslate") || b.contains("sandstone"), e.id() + " has no stone rim");
         }

         for (Prebuilt.Entry e : Prebuilt.of("green_tree_big", climate)) {
            String b = bytes(e.id());
            assertTrue(b.contains("_leaves") && b.contains("_wood") && b.contains("_stairs"), e.id());
            assertTrue(e.sx() == 15 && e.sz() == 15 && e.sy() >= 12 && e.sy() <= 20, e.id() + " is " + e.sx() + "x" + e.sy() + "x" + e.sz());
         }
      }
   }
}
