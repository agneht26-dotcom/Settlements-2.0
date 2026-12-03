/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The empty ground inside a settlement's walls (the user's 29th list, 1a.8: "settlements should get more decorations
 * like, flowers, hedges, trees etc on the empty spaces between the structures and paths, this goes for any structure that
 * is inside any walls"): each settlement's ground inside its biggest wall, built as the game builds it, from above, its
 * empty columns (grass or natural ground with nothing on it or over it within four blocks) red, and the empty patches'
 * sizes. `./gradlew :core:castleBench --tests "*EmptyGroundRender" -Ps2.bench=town` (town, city and capital when left
 * out) -> `build/claude/renders/empty-ground/`.
 */
@Tag("bench")
class EmptyGroundRender {
   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         String words = System.getProperty("s2.bench", "");
         File dir = new File("build/claude/renders/empty-ground");
         dir.mkdirs();
         StringBuilder report = new StringBuilder();
         // (`seed=N` among the words: that seed, else 1.)
         int seed = 1;
         StringBuilder tiers = new StringBuilder();
         for (String w : words.split(",")) {
            if (w.trim().startsWith("seed=")) {
               seed = Integer.parseInt(w.trim().substring(5));
            } else if (!w.isBlank()) {
               tiers.append(tiers.length() > 0 ? "," : "").append(w.trim());
            }
         }

         for (String w : (tiers.length() == 0 ? "town,city,capital" : tiers.toString()).split(",")) {
            Tier tier = Tier.byId(w.trim());
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
               report.append(this.town(tier, kind, seed, dir)).append('\n');
            }
         }
         java.nio.file.Files.writeString(new File(dir, "empty.txt").toPath(), report);
         System.out.println("EMPTYGROUND\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   private String town(Tier tier, SyntheticTerrain.Kind kind, int seed, File dir) throws Exception {
      String at = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      CityPlan plan = settled.blocks();
      BuildPlan build = BuildPlan.of(plan, settled.land());
      List<double[]> ring = null;
      double best = 0;
      for (CityPlan.Wall wall : plan.walls()) {
         double[] b = Shapes.box(wall.line());
         double area = (b[2] - b[0]) * (b[3] - b[1]);
         if (area > best) {
            best = area;
            ring = wall.line();
         }
      }

      if (ring == null) {
         return at + ": no wall";
      }

      double[] bb = Shapes.box(ring);
      int x0 = (int)Math.floor(bb[0]) - 2;
      int z0 = (int)Math.floor(bb[1]) - 2;
      int x1 = (int)Math.ceil(bb[2]) + 2;
      int z1 = (int)Math.ceil(bb[3]) + 2;
      RealGround real = CastleTemplateTest.real(terrain);
      Map<Long, ChunkWork.Column> cols = new HashMap<>();
      Map<Long, Integer> highest = new HashMap<>();
      Map<Long, Integer> lowest = new HashMap<>();
      List<ChunkWork.Block> all = new ArrayList<>();
      List<ChunkWork.Column> allCols = new ArrayList<>();
      Set<Long> trees = new HashSet<>();
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               cols.put(key(c.x(), c.z()), c);
            }
            for (ChunkWork.Block b : work.blocks) {
               highest.merge(key(b.x(), b.z()), b.y(), Math::max);
               lowest.merge(key(b.x(), b.z()), b.y(), Math::min);
            }
            for (ChunkWork.Template t : work.templates) {
               for (int x = t.x(); x < t.x() + t.size(); x++) {
                  for (int z = t.z(); z < t.z() + t.size(); z++) {
                     highest.merge(key(x, z), t.y() + 8, Math::max);
                  }
               }
            }
            for (ChunkWork.Tree t : work.trees) {
               trees.add(key(t.x(), t.z()));
               for (int dx = -2; dx <= 2; dx++) {
                  for (int dz = -2; dz <= 2; dz++) {
                     highest.merge(key(t.x() + dx, t.z() + dz), t.y() + 4, Math::max);
                  }
               }
            }
            all.addAll(work.blocks);
            allCols.addAll(work.columns);
         }
      }

      // The empty columns inside the ring: grass or natural ground, nothing set on it or over it within four blocks.
      Set<Long> empty = new HashSet<>();
      int inside = 0;
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            if (!Shapes.inside(ring, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, ring) < 4.0) {
               continue;
            }
            inside++;
            ChunkWork.Column c = cols.get(key(x, z));
            if (c == null || c.top() != Material.GRASS && c.top() != Material.NATURAL && c.top() != null) {
               continue;
            }
            Integer hi = highest.get(key(x, z));
            if (hi != null && hi >= c.y() + 1) {
               continue;
            }
            empty.add(key(x, z));
         }
      }

      // Whose ground each empty column is: the lot's use it lies in, or none (between the lots).
      Map<String, Integer> byUse = new java.util.TreeMap<>();
      List<double[]> boxes = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         boxes.add(Shapes.box(p.outline()));
      }
      for (long k : empty) {
         double x = (int)(k >> 32) + 0.5;
         double z = (int)k + 0.5;
         String use = "between lots";
         for (int i = 0; i < boxes.size(); i++) {
            double[] b = boxes.get(i);
            if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3] && Shapes.inside(plan.plots().get(i).outline(), x, z)) {
               CityPlan.Plot p = plan.plots().get(i);
               use = p.use() + (p.landmark() != null ? " " + p.landmark() : "") + (p.ward() != null ? " [" + p.ward() + "]" : "");
               use = p.use() + (p.landmark() != null ? ":" + p.landmark() : "");
               break;
            }
         }
         byUse.merge(use, 1, Integer::sum);
      }
      StringBuilder uses = new StringBuilder();
      byUse.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(14)
         .forEach(e -> uses.append(e.getKey()).append(' ').append(e.getValue()).append(", "));

      // The patches (4-connected) and their sizes.
      List<Integer> sizes = new ArrayList<>();
      Set<Long> seen = new HashSet<>();
      for (long k : empty) {
         if (!seen.add(k)) {
            continue;
         }
         int n = 0;
         ArrayDeque<Long> todo = new ArrayDeque<>(List.of(k));
         while (!todo.isEmpty()) {
            long q = todo.pop();
            n++;
            int qx = (int)(q >> 32);
            int qz = (int)q;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               long r = key(qx + d[0], qz + d[1]);
               if (empty.contains(r) && seen.add(r)) {
                  todo.add(r);
               }
            }
         }
         sizes.add(n);
      }
      sizes.sort(java.util.Comparator.reverseOrder());
      int[] buckets = new int[5];
      int[] blocksIn = new int[5];
      for (int s : sizes) {
         int b = s < 10 ? 0 : s < 50 ? 1 : s < 200 ? 2 : s < 1000 ? 3 : 4;
         buckets[b]++;
         blocksIn[b] += s;
      }

      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (ChunkWork.Column c : allCols) {
         lo = Math.min(lo, c.y());
      }
      for (ChunkWork.Block b : all) {
         hi = Math.max(hi, b.y());
      }
      BenchPicture pic = new BenchPicture(x0, lo - 1, z0, x1 - x0 + 1, Math.max(4, hi - lo + 3), z1 - z0 + 1, Style.Climate.TEMPERATE);
      for (ChunkWork.Column c : allCols) {
         pic.set(c.x(), c.y(), c.z(), c.top() != null ? c.top() : Material.FILL);
      }
      for (ChunkWork.Block b : all) {
         pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
      }
      BufferedImage img = pic.plan(hi + 1, lo - 1, 3);
      for (long k : empty) {
         int x = (int)(k >> 32) - x0;
         int z = (int)k - z0;
         for (int a = 0; a < 3; a++) {
            for (int b = 0; b < 3; b++) {
               img.setRGB(x * 3 + a, z * 3 + b, 0xe0302a);
            }
         }
      }
      for (long k : trees) {
         int x = (int)(k >> 32) - x0;
         int z = (int)k - z0;
         for (int a = -3; a < 6; a++) {
            for (int b = -3; b < 6; b++) {
               if (x * 3 + a >= 0 && z * 3 + b >= 0 && x * 3 + a < img.getWidth() && z * 3 + b < img.getHeight()) {
                  img.setRGB(x * 3 + a, z * 3 + b, 0x2f8a2f);
               }
            }
         }
      }
      ImageIO.write(BenchPicture.captioned(img, at + " empty ground inside the wall red (" + empty.size() + " of " + inside + ")"), "png",
         new File(dir, at + ".png"));
      return String.format("%s: inside %d, empty %d (%.0f%%); patches <10: %d (%d blocks), 10-49: %d (%d), 50-199: %d (%d), 200-999: %d (%d), 1000+: %d (%d); biggest %s",
         at, inside, empty.size(), 100.0 * empty.size() / Math.max(1, inside), buckets[0], blocksIn[0], buckets[1], blocksIn[1], buckets[2], blocksIn[2],
         buckets[3], blocksIn[3], buckets[4], blocksIn[4], sizes.subList(0, Math.min(8, sizes.size()))) + " | by lot: " + uses;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }
}
