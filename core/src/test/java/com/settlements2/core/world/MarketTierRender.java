/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The steep markets in tiers (MarketTiers, the user's pick of 2026-11-29 "Let the market step") drawn from the blocks the
 * game sets: RoughLandTest's steep town and the steep synthetic lands' towns, cities and capitals; how many markets were
 * cut, each one from four corners and from above, the stalls and the square's props drawn as boxes, and a side cut along
 * each flight (each row's ground and the blocks on it). `./gradlew :core:castleBench --tests "*MarketTierRender"` (`-Ps2.bench=drawn`: the drawn castles only) ->
 * `build/claude/renders/market-tiers/`.
 */
@Tag("bench")
class MarketTierRender {
   /** RoughLandTest's steep mountain. */
   static final TerrainSource STEEP = new TerrainSource() {
      public double height(double x, double z) {
         double r = Math.hypot(x - 260.0, z - 60.0);
         return 70.0 + 250.0 * Math.exp(-(r / 260.0) * (r / 260.0)) + 4.0 * Math.sin(x / 17.0) * Math.cos(z / 23.0);
      }

      public int seaLevel() {
         return 63;
      }

      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   @Test
   void render() throws Exception {
      for (boolean prebuilt : System.getProperty("s2.bench", "").contains("drawn") ? new boolean[]{false} : new boolean[]{true, false}) {
         this.render(prebuilt);
      }
   }

   private void render(boolean prebuilt) throws Exception {
      CastleWalls.prebuiltHere(prebuilt);
      try {
         File dir = new File("build/claude/renders/market-tiers");
         dir.mkdirs();
         StringBuilder report = new StringBuilder();
         int drawn = 0;
         Object[] lands = {"STEEP", SyntheticTerrain.Kind.MOUNTAIN_VALLEY, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.RIDGE_SPUR};
         for (Object land : lands) {
            for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
               TerrainSource terrain = land instanceof SyntheticTerrain.Kind k ? new SyntheticTerrain(k, 3, 900.0) : STEEP;
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               Set<MarketTiers.Market> markets = new LinkedHashSet<>(build.marketTiers.values());
               int all = 0;
               for (CityPlan.Plot p : settled.blocks().plots()) {
                  all += "market".equals(p.landmark()) ? 1 : 0;
               }

               String at = (prebuilt ? "" : "drawn-castles-") + land.toString().toLowerCase() + "-" + tier.id;
               report.append(at).append(": markets ").append(all).append(", in tiers ").append(markets.size()).append(", held neighbours' spread");
               List<CityPlan.Plot> plots = build.plan.plots();
               for (int q = 0; q < plots.size(); q++) {
                  CityPlan.Plot mk = plots.get(q);
                  if (!"market".equals(mk.landmark()) || build.ground.terrace(q) == Integer.MIN_VALUE || build.marketTiers.containsKey(q)) {
                     continue;
                  }

                  int lo = Integer.MAX_VALUE;
                  int hi = Integer.MIN_VALUE;
                  for (int o = 0; o < plots.size(); o++) {
                     CityPlan.Plot h = plots.get(o);
                     if (o == q || !GroundPlan.held(h) || build.ground.terrace(o) == Integer.MIN_VALUE || h.outline() == null || h.outline().size() < 3) {
                        continue;
                     }

                     boolean near = false;
                     for (double[] v : mk.outline()) {
                        near |= Shapes.edge(v[0], v[1], h.outline()) < 1.5;
                     }

                     for (double[] v : h.outline()) {
                        near |= Shapes.edge(v[0], v[1], mk.outline()) < 1.5;
                     }

                     if (near) {
                        lo = Math.min(lo, build.ground.terrace(o));
                        hi = Math.max(hi, build.ground.terrace(o));
                     }
                  }

                  report.append(' ').append(lo == Integer.MAX_VALUE ? "-" : String.valueOf(hi - lo)).append("(t").append(build.ground.terrace(q)).append(')');
               }

               report.append('\n');
               RealGround real = CastleTemplateTest.real(terrain);
               int n = 0;
               for (MarketTiers.Market m : markets) {
                  int before = settled.blocks().plots().get(m.tiers[0]).sheds().size();
                  report.append("  ").append(at).append('-').append(n).append(": levels ").append(java.util.Arrays.toString(m.levels)).append(" axis ").append(m.axis)
                     .append(" sign ").append(m.sign).append(" cuts ").append(java.util.Arrays.toString(m.cuts)).append(" flights ").append(m.flights.size())
                     .append(" stalls ").append(m.sheds.size()).append(" of ").append(before).append(" terraces ")
                     .append(java.util.Arrays.stream(m.tiers).map(build.ground::terrace).boxed().toList()).append('\n');
                  if (drawn < 8) {
                     this.draw(build, real, m, dir, at + "-" + n, report);
                     drawn++;
                  }
                  n++;
               }
            }
         }

         java.nio.file.Files.writeString(new File(dir, (prebuilt ? "" : "drawn-castles-") + "tiers.txt").toPath(), report);
         System.out.println("MARKETTIERS\n" + report);
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   private void draw(BuildPlan build, RealGround real, MarketTiers.Market m, File dir, String at, StringBuilder report) throws Exception {
      double[] b = Shapes.box(m.outline);
      int x0 = (int)Math.floor(b[0]) - 8;
      int z0 = (int)Math.floor(b[1]) - 8;
      int x1 = (int)Math.ceil(b[2]) + 8;
      int z1 = (int)Math.ceil(b[3]) + 8;
      List<ChunkWork.Block> blocks = new ArrayList<>();
      List<ChunkWork.Column> cols = new ArrayList<>();
      List<ChunkWork.Template> templates = new ArrayList<>();
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            blocks.addAll(work.blocks);
            cols.addAll(work.columns);
            templates.addAll(work.templates);
         }
      }

      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      Map<Long, ChunkWork.Column> ground = new HashMap<>();
      for (ChunkWork.Column c : cols) {
         if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
            lo = Math.min(lo, c.y());
            hi = Math.max(hi, c.y());
         }

         ground.put(MarketTiers.key(c.x(), c.z()), c);
      }

      int y0 = lo - 2;
      BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, hi - y0 + 14, z1 - z0 + 1, Style.Climate.TEMPERATE);
      for (ChunkWork.Column c : cols) {
         for (int y = y0; y <= c.y(); y++) {
            pic.set(c.x(), y, c.z(), y == c.y() && c.top() != null ? c.top() : Material.FILL);
         }
      }

      for (ChunkWork.Block bl : blocks) {
         pic.set(bl.x(), bl.y(), bl.z(), bl.material(), bl.shape(), bl.facing());
      }

      int boxes = 0;
      for (ChunkWork.Template t : templates) {
         if (!t.prebuilt() || !Shapes.inside(m.outline, t.x() + t.w() / 2.0, t.z() + t.d() / 2.0)) {
            continue;
         }

         boxes++;
         for (int x = t.x(); x < t.x() + t.w(); x++) {
            for (int z = t.z(); z < t.z() + t.d(); z++) {
               ChunkWork.Column c = ground.get(MarketTiers.key(x, z));
               int g = c == null ? t.y() : c.y();
               for (int y = g + 1; y <= g + 3; y++) {
                  pic.set(x, y, z, Material.WALL);
               }
            }
         }
      }

      report.append("    drawn: ").append(at).append(", the square's boxes (stalls, props) ").append(boxes).append('\n');
      // A side cut along each flight's middle lane: each row's ground and the blocks set on it.
      Map<Long, List<ChunkWork.Block>> on = new HashMap<>();
      for (ChunkWork.Block bl : blocks) {
         on.computeIfAbsent(MarketTiers.key(bl.x(), bl.z()), k -> new ArrayList<>()).add(bl);
      }

      for (MarketTiers.Flight f : m.flights) {
         int[] mid = f.stairs().get(1);
         report.append("    flight at ").append(mid[0]).append(' ').append(mid[1]).append(", ").append(f.stairs().size()).append(" stairs, ").append(f.walls().size()).append(" wall cells\n");
         for (int r = -9; r <= 9; r++) {
            int x = m.axis == 0 ? mid[0] + r * m.sign : mid[0];
            int z = m.axis == 1 ? mid[1] + r * m.sign : mid[1];
            ChunkWork.Column c = ground.get(MarketTiers.key(x, z));
            StringBuilder row = new StringBuilder();
            for (ChunkWork.Block bl : on.getOrDefault(MarketTiers.key(x, z), List.of())) {
               row.append(' ').append(bl.material()).append(bl.shape() != null ? "/" + bl.shape() + bl.facing() : "").append('@').append(bl.y());
            }

            report.append(String.format("      %+d (%d,%d) tier %d ground %s %s:%s%n", r, x, z, m.tier(x, z), c == null ? "-" : String.valueOf(c.y()), c == null ? "" : c.top(), row));
         }

         // Across it, lanes -4..4: each cell's column top and what is set on it (STEP stair, BANK_WALL, BANK_RAIL, RETAINING...).
         report.append("    across, lanes -4..4 (column y, its top's first letters, blocks set as first letters@y):\n");
         for (int r = -9; r <= 9; r++) {
            StringBuilder line = new StringBuilder(String.format("      %+3d", r));
            for (int l = -4; l <= 4; l++) {
               int x = m.axis == 0 ? mid[0] + r * m.sign : mid[0] + l;
               int z = m.axis == 0 ? mid[1] + l : mid[1] + r * m.sign;
               ChunkWork.Column c = ground.get(MarketTiers.key(x, z));
               StringBuilder cell = new StringBuilder(c == null ? "-" : c.y() + (c.top() == null ? "" : c.top().name().substring(0, Math.min(3, c.top().name().length()))));
               for (ChunkWork.Block bl : on.getOrDefault(MarketTiers.key(x, z), List.of())) {
                  String nm = bl.material().name();
                  cell.append(' ').append(nm, 0, Math.min(6, nm.length())).append('@').append(bl.y());
               }

               line.append(" | ").append(String.format("%-22s", cell));
            }

            report.append(line).append('\n');
         }
      }

      for (int v = 0; v < 4; v++) {
         ImageIO.write(BenchPicture.captioned(pic.isoFine(v, 10000, 4), at + " view " + v), "png", new File(dir, at + "-" + v + ".png"));
      }

      ImageIO.write(BenchPicture.captioned(pic.planFine(hi + 12, y0, 3), at + " from above"), "png", new File(dir, at + "-plan.png"));
   }
}
