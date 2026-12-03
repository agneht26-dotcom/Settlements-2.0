/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Where the town's wall meets its castle, drawn close from the blocks the game sets (the user's 29th list, 1a.4: "better
 * transition wer castle wall meets the settlement walls"; 2026-11-09: "i think the castle wall is joined to the
 * settlement wall now, but do check"): each settlement with a castle planned as CastleTownMap plans it, and at each end of
 * a town wall piece that comes within reach of the castle's line, a box round it from two corners. `./gradlew
 * :core:castleBench --tests "*CastleJoinRender" -Ps2.bench=town,city` (town, city and capital when left out; `seeds=a-b`
 * too) -> `build/claude/renders/castle-join/<tier>-<terrain>-<seed>-<n>-<view>.png`, and each join's gap (the blocks
 * along the line from the wall's end to the castle's nearest built block with no wall block on them) in `joins.txt`.
 */
@Tag("bench")
class CastleJoinRender {
   /** The box drawn round a join (blocks across), and its height over the lowest ground in it. */
   private static final int HALF = 14;
   private static final int HIGH = 34;
   /** Whether to draw each join close too (the word `close` in -Ps2.bench). */
   private boolean close;

   @Test
   void render() throws Exception {
      CastleWalls.prebuiltHere(true);
      try {
         String words = System.getProperty("s2.bench", "");
         List<Tier> tiers = new ArrayList<>();
         int[] seeds = {1, 2};
         for (String w : (words.replace("close", "").replace(",,", ",").replaceAll("^,|,$", "").isBlank() ? "town,city,capital" + (words.contains("close") ? ",close" : "") : words).split(",")) {
            if (w.trim().equals("close")) {
               this.close = true;
               continue;
            }
            if (w.trim().startsWith("seeds=")) {
               String[] r = w.trim().substring(6).split("-");
               seeds = new int[]{Integer.parseInt(r[0]), Integer.parseInt(r[r.length - 1])};
               continue;
            }
            tiers.add(Tier.byId(w.trim()));
         }

         File dir = new File("build/claude/renders/castle-join");
         dir.mkdirs();
         StringBuilder report = new StringBuilder();
         for (Tier tier : tiers) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
               for (int seed = seeds[0]; seed <= seeds[1]; seed++) {
                  report.append(this.town(tier, kind, seed, dir)).append('\n');
               }
            }
         }
         java.nio.file.Files.writeString(new File(dir, "joins.txt").toPath(), report);
         System.out.println("CASTLEJOIN\n" + report);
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
      List<Castles> castles = build.castles();
      if (castles.isEmpty()) {
         return at + ": no castle";
      }

      RealGround real = CastleTemplateTest.real(terrain);
      // The joins: town wall pieces' ends near a castle's line.
      List<double[]> joins = new ArrayList<>();
      for (WallLayout.Piece p : build.walls.pieces) {
         double[][] ends = {{p.ax(), p.az()}, {p.bx(), p.bz()}};
         for (int i = 0; i < 2; i++) {
            double[] e = ends[i];
            double[] o = ends[1 - i];
            for (Castles c : castles) {
               // A join: this end at the castle, the other end leading away from it.
               if (Shapes.edge(e[0], e[1], c.line) <= c.half + 6.0 && Shapes.edge(o[0], o[1], c.line) > c.half + 6.0) {
                  joins.add(new double[]{e[0], e[1], p.half(), e[0] - o[0], e[1] - o[1]});
               }
            }
         }
      }

      StringBuilder out = new StringBuilder(at + ": " + joins.size() + " joins");
      // The whole castle with its surroundings, from above and from two corners.
      for (Castles c : castles) {
         double[] bb = Shapes.box(c.line);
         int bx0 = (int)Math.floor(bb[0]) - 20;
         int bz0 = (int)Math.floor(bb[1]) - 20;
         int bx1 = (int)Math.ceil(bb[2]) + 20;
         int bz1 = (int)Math.ceil(bb[3]) + 20;
         List<ChunkWork.Block> all = new ArrayList<>();
         List<ChunkWork.Column> allCols = new ArrayList<>();
         for (int cx = Math.floorDiv(bx0, 16); cx <= Math.floorDiv(bx1, 16); cx++) {
            for (int cz = Math.floorDiv(bz0, 16); cz <= Math.floorDiv(bz1, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               all.addAll(work.blocks);
               allCols.addAll(work.columns);
            }
         }
         int lo = Integer.MAX_VALUE;
         int hi = Integer.MIN_VALUE;
         for (ChunkWork.Column col : allCols) {
            if (col.x() >= bx0 && col.x() <= bx1 && col.z() >= bz0 && col.z() <= bz1) {
               lo = Math.min(lo, col.y());
            }
         }
         for (ChunkWork.Block b : all) {
            hi = Math.max(hi, b.y());
         }
         int y0 = lo - 2;
         BenchPicture pic = new BenchPicture(bx0, y0, bz0, bx1 - bx0 + 1, hi - y0 + 2, bz1 - bz0 + 1, Style.Climate.TEMPERATE);
         for (ChunkWork.Column col : allCols) {
            for (int y = y0; y <= col.y(); y++) {
               pic.set(col.x(), y, col.z(), y == col.y() && col.top() != null ? col.top() : Material.FILL);
            }
         }
         for (ChunkWork.Block b : all) {
            pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
         }
         ImageIO.write(BenchPicture.captioned(pic.plan(hi + 1, y0, 4), at + " castle from above, north up, x " + bx0 + ".." + bx1 + " z " + bz0 + ".." + bz1), "png",
            new File(dir, at + "-plan.png"));
         for (int v = 0; v < 4; v += 2) {
            ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 2), at + " castle view " + v), "png", new File(dir, at + "-whole-" + v + ".png"));
         }
      }
      if (!this.close) {
         return out.toString();
      }
      int n = 0;
      for (double[] j : joins) {
         int jx = (int)Math.floor(j[0]);
         int jz = (int)Math.floor(j[1]);
         List<ChunkWork.Block> blocks = new ArrayList<>();
         List<ChunkWork.Column> cols = new ArrayList<>();
         for (int cx = Math.floorDiv(jx - HALF, 16); cx <= Math.floorDiv(jx + HALF, 16); cx++) {
            for (int cz = Math.floorDiv(jz - HALF, 16); cz <= Math.floorDiv(jz + HALF, 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               blocks.addAll(work.blocks);
               cols.addAll(work.columns);
            }
         }

         int low = Integer.MAX_VALUE;
         for (ChunkWork.Column c : cols) {
            if (Math.abs(c.x() - jx) <= HALF && Math.abs(c.z() - jz) <= HALF) {
               low = Math.min(low, c.y());
            }
         }
         if (low == Integer.MAX_VALUE) {
            continue;
         }

         int y0 = low - 2;
         BenchPicture pic = new BenchPicture(jx - HALF, y0, jz - HALF, 2 * HALF + 1, HIGH, 2 * HALF + 1, Style.Climate.TEMPERATE);
         for (ChunkWork.Column c : cols) {
            for (int y = y0; y <= c.y(); y++) {
               pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
            }
         }
         for (ChunkWork.Block b : blocks) {
            pic.set(b.x(), b.y(), b.z(), b.material(), b.shape(), b.facing());
         }

         n++;
         for (int v = 0; v < 4; v++) {
            ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 6), at + " join " + n + " at " + jx + " " + jz + "  view " + v), "png",
               new File(dir, at + "-" + n + "-" + v + ".png"));
         }
         // Past the wall's end toward the castle, each step a column with a block 4 over the ground in reach of the line
         // (# yes, . a gap), from 3 back inside the wall to 10 past its end.
         double len = Math.hypot(j[3], j[4]);
         StringBuilder walk = new StringBuilder();
         java.util.Map<Long, Integer> ground = new java.util.HashMap<>();
         for (ChunkWork.Column c : cols) {
            ground.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.y());
         }
         java.util.Map<Long, Integer> tall = new java.util.HashMap<>();
         for (ChunkWork.Block b : blocks) {
            tall.merge(((long)b.x() << 32) ^ (b.z() & 0xffffffffL), b.y(), Math::max);
         }
         for (int t = -3; t <= 10; t++) {
            if (t == 0) {
               walk.append('|');
            }
            boolean any = false;
            for (int s = -1; s <= 1 && !any; s++) {
               int x = (int)Math.floor(j[0] + j[3] / len * t - j[4] / len * s);
               int z = (int)Math.floor(j[1] + j[4] / len * t + j[3] / len * s);
               long key = ((long)x << 32) ^ (z & 0xffffffffL);
               Integer g = ground.get(key);
               Integer top = tall.get(key);
               any = top != null && top >= (g == null ? Integer.MAX_VALUE - 9 : g) + 4 || g == null && top != null;
            }
            walk.append(any ? '#' : '.');
         }
         out.append(String.format("; %d at %d %d %s", n, jx, jz, walk));
      }
      return out.toString();
   }
}
