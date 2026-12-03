/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Roads step 9's roadside inn as the game builds it (the towns' builder on its plan, Waystations), beside a royal road
 * over gently rolling plains, written as a scene for tools/claude/NbtRender.java's --scene mode (its blocks by the
 * bench's names, its templates by id): `./gradlew :core:castleBench --tests "*WaystationRender"`, then
 * `java -cp core/build/classes/java/main tools/claude/NbtRender.java <client-extra.jar> core/src/main/resources/data/settlements2/prebuilt.tsv
 * neoforge/src/main/resources/data/settlements2_prebuilt/structure build/claude/renders/roadside --scene=core/build/claude/renders/roadside/waystation-1.scene`.
 */
@Tag("bench")
class WaystationRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/roadside");
      dir.mkdirs();
      Map<String, String> names = names();
      for (int seed = 1; seed <= 4; seed++) {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed >= 3 ? 1 : seed, 1000.0);
         // A royal road along x, its top on the land (as Profile lays it on gentle land); seed 4's slanting 42 degrees off
         // it, as the user's by the inn of the 36th list's screenshots (1h.35: the hamlet now stands square to the compass).
         double ang = seed == 4 ? Math.toRadians(42.0) : 0.0;
         double ca = Math.cos(ang);
         double sa = Math.sin(ang);
         List<double[]> pts = new ArrayList<>();
         for (int x = -700; x <= 700; x++) {
            pts.add(new double[]{x * ca, x * sa});
         }

         double[] xs = new double[pts.size()];
         double[] zs = new double[pts.size()];
         double[] ys = new double[pts.size()];
         double[] gs = new double[pts.size()];
         for (int i = 0; i < pts.size(); i++) {
            xs[i] = pts.get(i)[0];
            zs[i] = pts.get(i)[1];
            gs[i] = land.height(xs[i], zs[i]);
            ys[i] = Math.floor(gs[i]);
         }

         RoadLine royal = new RoadLine(RoadClass.ROYAL, xs, zs, ys, gs, new byte[pts.size()]);
         List<Waystations.Site> sites = Waystations.of(List.of(royal), land, box -> true);
         if (sites.isEmpty()) {
            System.out.println("WAYRENDER seed " + seed + ": no place");
            continue;
         }

         Waystations.Site s = sites.get(0);
         // (Seed 3: seed 1's with the stable's houses and four fields left out, as where a town's farm takes their room.)
         BuildPlan build = BuildPlan.of(seed == 3 ? Waystations.plan(s, Waystations.CORE | 1L << 1 | 1L << 2 | 1L << 3 | 1L << 7 | 1L << 8 | 1L << 9 | 1L << 10)
            : Waystations.plan(s), land);
         RealGround real = real(land);
         double[] box = s.box();
         int x0 = (int)Math.floor(Math.min(box[0], s.x() - 12)) - 14;
         int z0 = (int)Math.floor(Math.min(box[1], s.z() - 12)) - 14;
         int x1 = (int)Math.ceil(Math.max(box[2], s.x() + 12)) + 14;
         int z1 = (int)Math.ceil(Math.max(box[3], s.z() + 12)) + 14;
         Map<Long, ChunkWork.Column> cols = new HashMap<>();
         List<ChunkWork.Block> blocks = new ArrayList<>();
         List<ChunkWork.Template> templates = new ArrayList<>();
         List<ChunkWork.Tree> trees = new ArrayList<>();
         Set<String> seen = new HashSet<>();
         for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
            for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Column c : work.columns) {
                  cols.put(key(c.x(), c.z()), c);
               }

               blocks.addAll(work.blocks);
               trees.addAll(work.trees);
               for (ChunkWork.Template t : work.templates) {
                  if (t.prebuilt() && seen.add(t.id() + " " + t.x() + " " + t.y() + " " + t.z())) {
                     templates.add(t);
                  }
               }
            }
         }

         int lo = Integer.MAX_VALUE;
         int hi = Integer.MIN_VALUE;
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               ChunkWork.Column c = cols.get(key(x, z));
               int y = c != null ? c.y() : real.ground(x, z);
               lo = Math.min(lo, y);
               hi = Math.max(hi, y);
            }
         }

         int y0 = lo - 3;
         int sy = hi - y0 + 26;
         StringBuilder out = new StringBuilder();
         out.append("S ").append(x0).append(' ').append(y0).append(' ').append(z0).append(' ').append(x1 - x0 + 1).append(' ').append(sy).append(' ')
            .append(z1 - z0 + 1).append(" waystation-").append(seed).append('\n');
         double edge = RoadChunk.half(RoadClass.ROYAL) + RoadChunk.verge(RoadClass.ROYAL);
         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               ChunkWork.Column c = cols.get(key(x, z));
               int y = c != null ? c.y() : real.ground(x, z);
               String top = c != null && c.top() != null ? names.getOrDefault(c.top().name(), "grass_block") : "grass_block";
               double across = Math.abs(-sa * (x + 0.5) + ca * (z + 0.5));
               int along = (int)Math.round(ca * (x + 0.5) + sa * (z + 0.5));
               // (The road as the road layer lays it over all: paving, then its verge.)
               if (across <= edge) {
                  y = (int)ys[Math.max(0, Math.min(xs.length - 1, along + 700))];
                  top = across <= RoadChunk.half(RoadClass.ROYAL) ? "stone_bricks" : "coarse_dirt";
               }

               for (int k = y0; k < y; k++) {
                  out.append("B ").append(x).append(' ').append(k).append(' ').append(z).append(" dirt\n");
               }

               out.append("B ").append(x).append(' ').append(y).append(' ').append(z).append(' ').append(top).append('\n');
            }
         }

         for (ChunkWork.Block b : blocks) {
            if (Math.abs(-sa * (b.x() + 0.5) + ca * (b.z() + 0.5)) <= edge) {
               continue;
            }

            String n = names.get(b.material().name());
            if (n == null || n.equals("air") || n.equals("cave_air")) {
               continue;
            }

            out.append("B ").append(b.x()).append(' ').append(b.y()).append(' ').append(b.z()).append(' ').append(shaped(n, b.shape())).append('\n');
         }

         for (ChunkWork.Tree t : trees) {
            for (int k = 1; k <= 4; k++) {
               out.append("B ").append(t.x()).append(' ').append(t.y() + k).append(' ').append(t.z()).append(" oak_log\n");
            }

            for (int dx = -2; dx <= 2; dx++) {
               for (int dz = -2; dz <= 2; dz++) {
                  for (int k = 4; k <= 6; k++) {
                     if (Math.abs(dx) + Math.abs(dz) + (k - 4) <= 3 && !(dx == 0 && dz == 0 && k == 4)) {
                        out.append("B ").append(t.x() + dx).append(' ').append(t.y() + k).append(' ').append(t.z() + dz).append(" oak_leaves\n");
                     }
                  }
               }
            }
         }

         for (ChunkWork.Template t : templates) {
            out.append("T ").append(t.id().replaceAll("#.*", "")).append(' ').append(t.x()).append(' ').append(t.y()).append(' ').append(t.z()).append(' ')
               .append(t.rotation()).append('\n');
         }

         java.nio.file.Files.writeString(new File(dir, "waystation-" + seed + ".scene").toPath(), out);
         System.out.println("WAYRENDER seed " + seed + " " + s + " templates " + templates.size() + " blocks " + blocks.size() + " trees " + trees.size());
      }
   }

   /** A travellers' camp beside a trade road on the plains, as the road layer lays it (its ground levelled to its base). */
   @Test
   void camp() throws Exception {
      File dir = new File("build/claude/renders/roadside");
      dir.mkdirs();
      Map<String, String> names = names();
      SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 1000.0);
      int n = 1201;
      double[] xs = new double[n];
      double[] zs = new double[n];
      double[] ys = new double[n];
      double[] gs = new double[n];
      for (int i = 0; i < n; i++) {
         xs[i] = i - 600;
         gs[i] = land.height(xs[i], 0.0);
         ys[i] = Math.floor(gs[i]);
      }

      RoadLine trade = new RoadLine(RoadClass.TRADE, xs, zs, ys, gs, new byte[n]);
      List<Waystations.Camp> camps = Waystations.camps(List.of(trade), land, box -> true, List.of());
      Waystations.Camp c = camps.get(0);
      int[] box = c.box();
      int x0 = box[0] - 10;
      int z0 = Math.min(box[1], -6) - 10;
      int x1 = box[2] + 10;
      int z1 = Math.max(box[3], 6) + 10;
      int y0 = c.base() - 4;
      StringBuilder out = new StringBuilder();
      out.append("S ").append(x0).append(' ').append(y0).append(' ').append(z0).append(' ').append(x1 - x0 + 1).append(' ').append(16).append(' ')
         .append(z1 - z0 + 1).append(" camp-1\n");
      double edge = RoadChunk.half(RoadClass.TRADE) + RoadChunk.verge(RoadClass.TRADE);
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            boolean in = x >= box[0] && x <= box[2] && z >= box[1] && z <= box[3];
            int y = in ? c.base() : (int)Math.floor(land.height(x + 0.5, z + 0.5));
            String top = "grass_block";
            double across = Math.abs(z + 0.5);
            if (across <= edge) {
               y = (int)ys[Math.max(0, Math.min(n - 1, x + 600))];
               top = across <= RoadChunk.half(RoadClass.TRADE) ? "gravel" : "coarse_dirt";
            }

            for (int k = y0; k < y; k++) {
               out.append("B ").append(x).append(' ').append(k).append(' ').append(z).append(" dirt\n");
            }

            out.append("B ").append(x).append(' ').append(y).append(' ').append(z).append(' ').append(top).append('\n');
         }
      }

      String[] dyes = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown",
         "green", "red", "black"};
      for (int cx = Math.floorDiv(box[0], 16); cx <= Math.floorDiv(box[2], 16); cx++) {
         for (int cz = Math.floorDiv(box[1], 16); cz <= Math.floorDiv(box[3], 16); cz++) {
            for (ChunkWork.Block b : com.settlements2.core.world.Camps.travellers(c.x(), c.z(), c.way(), c.base(), cx * 16, cz * 16)) {
               String name = b.material() == Material.TENT_CLOTH ? dyes[b.facing() & 15] + "_wool" : b.material() == Material.FIRE_BASKET ? "campfire"
                  : names.get(b.material().name());
               if (name != null) {
                  out.append("B ").append(b.x()).append(' ').append(b.y()).append(' ').append(b.z()).append(' ').append(name).append('\n');
               }
            }
         }
      }

      java.nio.file.Files.writeString(new File(dir, "camp-1.scene").toPath(), out);
      System.out.println("CAMPRENDER " + c + " of " + camps.size());
   }

   private static RealGround real(TerrainSource land) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(land.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return land.water(x + 0.5, z + 0.5);
         }
      };
   }

   private static long key(int x, int z) {
      return (long)x << 32 | z & 0xFFFFFFFFL;
   }

   /** The bench's block for each material (bench-colours.tsv, the temperate palette), its game name. */
   private static Map<String, String> names() throws Exception {
      Map<String, String> out = new HashMap<>();
      try (BufferedReader r = new BufferedReader(new InputStreamReader(
         WaystationRender.class.getResourceAsStream("/com/settlements2/core/world/bench-colours.tsv"), StandardCharsets.UTF_8))) {
         for (String line = r.readLine(); line != null; line = r.readLine()) {
            String[] f = line.split("\t");
            if (!line.startsWith("#") && f.length >= 3 && f[1].equals("TEMPERATE")) {
               out.put(f[0], f[2].toLowerCase());
            }
         }
      }

      return out;
   }

   /** A block's name in a slab's or a stair's shape (near enough for its colour and height). */
   private static String shaped(String n, Material.Shape shape) {
      if (shape == Material.Shape.SLAB || shape == Material.Shape.SLAB_TOP || shape == Material.Shape.STAIRS || shape == Material.Shape.STAIRS_TOP) {
         if (n.endsWith("_slab") || n.endsWith("_stairs")) {
            return n;
         }

         String base = n.replace("_planks", "").replace("bricks", "brick").replace("_block", "");
         return base + (shape == Material.Shape.SLAB || shape == Material.Shape.SLAB_TOP ? "_slab" : "_stairs");
      }

      return n;
   }
}
