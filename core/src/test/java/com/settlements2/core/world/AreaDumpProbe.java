/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One area of a planned settlement as the game would build it, dumped for a picture (2026-11-16, the exteriors redone from
 * the user's Gemini pictures: a village green, a market square, the fields round a village). A probe, not a test:
 *
 *    gradlew :core:castleBench --tests "*AreaDumpProbe" -Ps2.dump=area -Ps2.bench=KIND,TIER,SEED,CLIMATE[,x0,z0,x1,z1]
 *
 * KIND market (the plot with the market's stalls), green (the village green's plot), square (the town's biggest square), farm (the fields nearest the middle) or box
 * (the given box), or a landmark's name (its lot); TIER village, town, city...; CLIMATE temperate, cold or hot. Writes core/build/claude/area-KIND.tsv
 * for `python tools/claude/area_render.py` (columns C x z y top fill; blocks B x y z material shape facing; templates T id
 * x y z rotation w d prebuilt; trees R x y z big; things E kind x y z facing; the box X x0 z0 x1 z1 climate).
 */
class AreaDumpProbe {
   /** Ground kept round the area (blocks). */
   static final int MARGIN = 6;
   /** The box round the outer half of the longest dock (not a finger quay's). */
   static double[] dockBox(BuildPlan build) {
      WallLayout.Dock best = null;
      for (int i = 0; i < build.walls.docks.size(); i++) {
         WallLayout.Dock d = build.walls.docks.get(i);
         if ((build.walls.finger == null || build.walls.finger.dock() != i) && d.river() == 0 && (best == null || d.length() - d.start() > best.length() - best.start())) {
            best = d;
         }
      }

      if (best == null) {
         return null;
      }

      double ax = best.x() + best.ox() * best.start();
      double az = best.z() + best.oz() * best.start();
      double bx = best.x() + best.ox() * (best.length() + 1);
      double bz = best.z() + best.oz() * (best.length() + 1);
      return new double[]{Math.min(ax, bx) - 4, Math.min(az, bz) - 4, Math.max(ax, bx) + 4, Math.max(az, bz) + 4};
   }

   /** KIND gate: the box round the town's first gate, GATE_HALF either side (1m.66, its gate towers). */
   static final int GATE_HALF = 16;

   static double[] gateBox(BuildPlan build) {
      if (build.walls.gates.isEmpty()) {
         return null;
      }

      WallLayout.Gate g = build.walls.gates.get(0);
      return new double[]{g.x() - GATE_HALF, g.z() - GATE_HALF, g.x() + GATE_HALF, g.z() + GATE_HALF};
   }

   /** The fields' box at most this far from the biggest field's middle. */
   static final int FARM_HALF = 48;

   @Test
   @Tag("bench")
   void area() throws IOException {
      if (!"area".equals(System.getProperty("s2.dump"))) {
         return;
      }

      String[] a = System.getProperty("s2.bench", "green,village,1,temperate").split(",");
      String kind = a[0];
      Tier tier = Tier.valueOf(a.length > 1 ? a[1].toUpperCase(Locale.ROOT) : "VILLAGE");
      int seed = a.length > 2 ? Integer.parseInt(a[2]) : 1;
      Style.Climate climate = Style.Climate.valueOf(a.length > 3 ? a[3].toUpperCase(Locale.ROOT) : "TEMPERATE");
      // (KIND dock: the longest jetty's end of a coast town, the 1h.25 shelter and ladders.)
      // (KIND bridge: a box of a town on a river's bend, its bridges (1m.44's straight ramps with steps).)
      SyntheticTerrain land = new SyntheticTerrain("dock".equals(kind) ? SyntheticTerrain.Kind.COAST : "bridge".equals(kind) ? SyntheticTerrain.Kind.RIVER_BEND : SyntheticTerrain.Kind.PLAINS, seed,
         "dock".equals(kind) ? 900.0 : 1000.0);
      // (KIND roadside_dock: the Roads mod's fisher hamlet and village dock, 1h.5, found from a grid of roads on a coast.)
      com.settlements2.core.road.RoadsideDocks.Site dockSite = null;
      if ("roadside_dock".equals(kind)) {
         land = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 900.0);
         java.util.List<com.settlements2.core.road.RoadLine> roads = new java.util.ArrayList<>();
         for (double c = -800.0; c <= 800.0; c += 200.0) {
            for (boolean alongX : new boolean[]{true, false}) {
               double[] x = new double[1601];
               double[] z = new double[1601];
               double[] y = new double[1601];
               for (int i = 0; i < 1601; i++) {
                  x[i] = alongX ? -800.0 + i : c;
                  z[i] = alongX ? c : -800.0 + i;
               }
               roads.add(new com.settlements2.core.road.RoadLine(com.settlements2.core.road.RoadClass.TRADE, x, z, y, y.clone(), new byte[1601]));
            }
         }
         var found = com.settlements2.core.road.RoadsideDocks.find(land, roads, b -> true, com.settlements2.core.road.RoadOptions.DEFAULT, seed).sites();
         dockSite = found.isEmpty() ? null : found.get(0);
      }

      CityPlan plan = dockSite != null ? com.settlements2.core.road.RoadsideDocks.plan(dockSite) : SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed).blocks();
      if (dockSite != null) {
         int[] sb = dockSite.box();
         a = new String[]{kind, a.length > 1 ? a[1] : "village", String.valueOf(seed), climate.name(), String.valueOf(sb[0]), String.valueOf(sb[1]), String.valueOf(sb[2]),
            String.valueOf(sb[3])};
      }
      double[] box = a.length >= 8
         ? new double[]{Double.parseDouble(a[4]), Double.parseDouble(a[5]), Double.parseDouble(a[6]), Double.parseDouble(a[7])}
         : "dock".equals(kind) ? dockBox(BuildPlan.of(plan, land)) : "gate".equals(kind) ? gateBox(BuildPlan.of(plan, land)) : box(plan, kind);
      if (box == null) {
         System.out.println("AreaDumpProbe: no " + kind + " in " + tier + " seed " + seed);
         return;
      }

      int x0 = (int)Math.floor(box[0]) - MARGIN;
      int z0 = (int)Math.floor(box[1]) - MARGIN;
      int x1 = (int)Math.ceil(box[2]) + MARGIN;
      int z1 = (int)Math.ceil(box[3]) + MARGIN;
      BuildPlan build = BuildPlan.of(plan, land).withStyle(new Style(climate, 0));
      RealGround real = CastleTemplateTest.real(land);
      StringBuilder out = new StringBuilder();
      out.append("X\t").append(x0).append('\t').append(z0).append('\t').append(x1).append('\t').append(z1).append('\t').append(climate.name().toLowerCase(Locale.ROOT)).append('\n');
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : work.columns) {
               if (in(c.x(), c.z(), x0, z0, x1, z1)) {
                  out.append("C\t").append(c.x()).append('\t').append(c.z()).append('\t').append(c.y()).append('\t').append(c.top()).append('\t').append(c.fill()).append('\n');
               }
            }

            for (ChunkWork.Block k : work.blocks) {
               if (in(k.x(), k.z(), x0, z0, x1, z1)) {
                  out.append("B\t").append(k.x()).append('\t').append(k.y()).append('\t').append(k.z()).append('\t').append(k.material()).append('\t').append(k.shape()).append('\t').append(k.facing()).append('\n');
               }
            }

            for (ChunkWork.Template t : work.templates) {
               out.append("T\t").append(t.id()).append('\t').append(t.x()).append('\t').append(t.y()).append('\t').append(t.z()).append('\t').append(t.rotation()).append('\t').append(t.w()).append('\t').append(t.d()).append('\t').append(t.prebuilt()).append('\n');
            }

            for (ChunkWork.Tree t : work.trees) {
               if (in(t.x(), t.z(), x0, z0, x1, z1)) {
                  out.append("R\t").append(t.x()).append('\t').append(t.y()).append('\t').append(t.z()).append('\t').append(t.big()).append('\n');
               }
            }

            for (ChunkWork.Thing t : work.things) {
               if (in(t.x(), t.z(), x0, z0, x1, z1)) {
                  out.append("E\t").append(t.kind()).append('\t').append(t.x()).append('\t').append(t.y()).append('\t').append(t.z()).append('\t').append(t.facing()).append('\n');
               }
            }
         }
      }

      Path p = Path.of("build", "claude", "area-" + kind + ".tsv");
      Files.createDirectories(p.getParent());
      Files.writeString(p, out.toString(), StandardCharsets.UTF_8);
      System.out.printf("AreaDumpProbe: %s %s seed %d %s, box x %d..%d z %d..%d -> %s%n", kind, tier, seed, climate, x0, x1, z0, z1, p.toAbsolutePath());
   }

   private static boolean in(int x, int z, int x0, int z0, int x1, int z1) {
      return x >= x0 && x <= x1 && z >= z0 && z <= z1;
   }

   /** The area's box {x0, z0, x1, z1}, or null. */
   static double[] box(CityPlan plan, String kind) {
      switch (kind) {
         case "green": {
            for (CityPlan.Plot p : plan.plots()) {
               if ("village_green".equals(p.landmark())) {
                  return Shapes.box(p.outline());
               }
            }

            return null;
         }
         case "market": {
            // The plot that holds the market's stalls (ChunkLayout.stalls: landmark "market"); the biggest if several.
            double area = 0.0;
            double[] out = null;
            for (CityPlan.Plot p : plan.plots()) {
               if ("market".equals(p.landmark()) && p.outline() != null) {
                  double[] b = Shapes.box(p.outline());
                  double ar = (b[2] - b[0]) * (b[3] - b[1]);
                  if (ar > area) {
                     area = ar;
                     out = b;
                  }
               }
            }

            return out;
         }
         case "square": {
            List<double[]> best = null;
            double area = 0.0;
            for (List<double[]> sq : plan.squares()) {
               double[] b = Shapes.box(sq);
               double ar = (b[2] - b[0]) * (b[3] - b[1]);
               if (ar > area) {
                  area = ar;
                  best = sq;
               }
            }

            return best == null ? null : Shapes.box(best);
         }
         case "farm": {
            CityPlan.Plot big = null;
            double area = 0.0;
            for (CityPlan.Plot p : plan.plots()) {
               if (BuildPlan.FARM_USES.contains(p.use()) && p.outline() != null) {
                  double[] b = Shapes.box(p.outline());
                  double ar = (b[2] - b[0]) * (b[3] - b[1]);
                  if (ar > area) {
                     area = ar;
                     big = p;
                  }
               }
            }

            if (big == null) {
               return null;
            }

            double[] c = Shapes.centre(big.outline());
            double[] out = null;
            for (CityPlan.Plot p : plan.plots()) {
               if (BuildPlan.FARM_USES.contains(p.use()) && p.outline() != null) {
                  double[] b = Shapes.box(p.outline());
                  double[] cut = {Math.max(b[0], c[0] - FARM_HALF), Math.max(b[1], c[1] - FARM_HALF), Math.min(b[2], c[0] + FARM_HALF), Math.min(b[3], c[1] + FARM_HALF)};
                  if (cut[0] < cut[2] && cut[1] < cut[3]) {
                     out = out == null ? cut : new double[]{Math.min(out[0], cut[0]), Math.min(out[1], cut[1]), Math.max(out[2], cut[2]), Math.max(out[3], cut[3])};
                  }
               }
            }

            return out;
         }
         default: {
            // (Any landmark by its name, its lot: arena, windmill ... 2026-11-18.)
            for (CityPlan.Plot p : plan.plots()) {
               if (kind.equals(p.landmark()) && p.outline() != null) {
                  return Shapes.box(p.outline());
               }
            }

            return null;
         }
      }
   }
}
