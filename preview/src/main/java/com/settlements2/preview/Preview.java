/*
 * Settlements 2 - preview tool: plans cities without Minecraft and writes PNG maps.
 * Licensed under the GNU General Public License v3.0.
 */
package com.settlements2.preview;

import com.settlements2.core.watabou.building.Model;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * ./gradlew :preview:run --args="--patches 24 --seed 7 --out city.png"
 * ./gradlew :preview:run --args="--atlas --out atlas.png"
 * ./gradlew :preview:run --args="--world --seed 11 --out world.png"
 */
public final class Preview {
   private Preview() {
   }

   public static void main(String[] args) throws IOException {
      Map<String, String> opts = new HashMap<>();
      for (int i = 0; i < args.length; i++) {
         if (args[i].startsWith("--")) {
            String key = args[i].substring(2);
            String value = i + 1 < args.length && !args[i + 1].startsWith("--") ? args[++i] : "true";
            opts.put(key, value);
         }
      }

      File out = new File(opts.getOrDefault("out", "build/preview/city.png"));
      if (out.getParentFile() != null) {
         out.getParentFile().mkdirs();
      }

      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, opts.containsKey("labels"));
      if (opts.containsKey("wet")) {
         wetCheck(opts);
         return;
      }

      if (opts.containsKey("world")) {
         // M4: a stretch of the world as the mod plans it, territories and all: --world --seed 11 [--half 1600] [--size 1200]
         long seed = Long.parseLong(opts.getOrDefault("seed", "11"));
         var world = new com.settlements2.core.terrain.SyntheticWorld(seed);
         com.settlements2.core.world.Atlas.Options o = new com.settlements2.core.world.Atlas.Options();
         o.half = 4096.0;
         var atlas = com.settlements2.core.world.Atlas.plan(world, seed, o);
         var capital = atlas.sites.get(0);
         double half = Double.parseDouble(opts.getOrDefault("half", "1600"));
         ImageIO.write(WorldRenderer.render(world, atlas, Double.parseDouble(opts.getOrDefault("x", String.valueOf(capital.x()))),
            Double.parseDouble(opts.getOrDefault("z", String.valueOf(capital.z()))), half, Integer.parseInt(opts.getOrDefault("size", "1200"))), "png", out);
         System.out.println("-> " + out);
         return;
      }

      if (opts.containsKey("tiers")) {
         tierAtlas(opts, out);
         return;
      }

      if (opts.containsKey("villages")) {
         villageAtlas(opts, out);
         return;
      }

      if (opts.containsKey("archetypes")) {
         archetypeAtlas(opts, out);
         return;
      }

      if (opts.containsKey("plan")) {
         // One archetype without the fallback, to see why it fails: --plan acropolis --kind HILLTOP --tier city --seed 3
         com.settlements2.core.city.archetype.CityPlanner planner = com.settlements2.core.city.archetype.CityPlanner.builtIn();
         com.settlements2.core.city.archetype.Recipe recipe = planner.recipe(opts.get("plan"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "PLAINS"));
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.getOrDefault("tier", "city"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
         int patches = com.settlements2.core.city.archetype.CityPlanner.patches(tier, seed);
         var f = com.settlements2.core.city.archetype.SiteFeatures.measure(terrain,
            com.settlements2.core.city.archetype.CityPlanner.analyse(terrain, 0, 0, patches), 0, 0, patches, com.settlements2.core.city.Site.DENSE_UNIT);
         var at = f.place(recipe.centre);
         com.settlements2.core.city.Site site = new com.settlements2.core.city.Site(terrain, f.analysis, at.x(), at.z(), f.unit);
         Model.Options o = com.settlements2.core.city.archetype.CityPlanner.options(recipe, tier, patches, seed, f, at).site(site);
         System.out.println(f + "\nplaced at " + at + ", " + patches + " patches, rings " + o.rings + ", gates " + o.maxGates + " approaches " + o.approaches);
         Model.DEBUG = opts.containsKey("verbose");
         if (opts.containsKey("failures")) {
            // The first few failed attempts drawn next to the output: <out>.fail-N.png
            int[] count = {0};
            Model.FAILURE_HOOK = (m, why) -> {
               if (count[0] < Integer.parseInt(opts.get("failures")) && m.patches != null) {
                  try {
                     ImageIO.write(renderer.renderAttempt(m, 900, Double.parseDouble(opts.getOrDefault("extent", "380")), why), "png", new File(out.getPath() + ".fail-" + count[0]++ + ".png"));
                  } catch (IOException e) {
                     throw new java.io.UncheckedIOException(e);
                  }
               }
            };
         }

         try {
            Model model = new Model(o);
            System.out.println("ok after " + model.attempts + " " + model.failures);
            renderer.debug = opts.containsKey("debug");
            double extent = Math.max(model.cityRadius * site.unit * 1.2, 250.0);
            BufferedImage img = renderer.renderOnSite(model, 1200, extent);
            var quarters = com.settlements2.core.city.Neighbourhoods.of(model, com.settlements2.core.city.archetype.StageRandom.of(seed, "names"));
            if (opts.containsKey("labels")) {
               labelQuarters(img, quarters, site.unit, extent);
            }

            for (var q : quarters) {
               System.out.println("  " + q.name() + " (" + q.type().name().toLowerCase() + ", " + q.patches().size() + ")");
            }

            ImageIO.write(img, "png", out);
         } catch (IllegalStateException e) {
            System.out.println(e.getMessage() + " / last: " + e.getCause());
         }

         return;
      }

      if (opts.containsKey("features")) {
         // What each terrain kind offers, and which archetypes fit it, per tier.
         com.settlements2.core.city.archetype.CityPlanner planner = com.settlements2.core.city.archetype.CityPlanner.builtIn();
         for (com.settlements2.core.terrain.SyntheticTerrain.Kind kind : com.settlements2.core.terrain.SyntheticTerrain.Kind.values()) {
            for (long seed = 1; seed <= 2; seed++) {
               com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
               for (com.settlements2.core.city.archetype.Tier tier : com.settlements2.core.city.archetype.Tier.values()) {
                  if (!tier.walled()) {
                     continue;
                  }

                  int patches = (tier.minPatches + tier.maxPatches) / 2;
                  var f = com.settlements2.core.city.archetype.SiteFeatures.measure(terrain,
                     com.settlements2.core.city.archetype.CityPlanner.analyse(terrain, 0, 0, patches), 0, 0, patches, com.settlements2.core.city.Site.DENSE_UNIT);
                  double[] w = planner.weights(f, tier);
                  StringBuilder fits = new StringBuilder();
                  for (int i = 0; i < w.length; i++) {
                     if (w[i] > 0) {
                        fits.append(' ').append(planner.recipes().get(i).path()).append(String.format("=%.0f", w[i]));
                     }
                  }

                  System.out.printf("%-16s s%d %-12s %s |%s%n", kind, seed, tier.id, f, fits);
               }
            }
         }

         return;
      }

      if (opts.containsKey("blocks")) {
         // M4: what the mod builds, block by block: --blocks town --kind HILLS --seed 3 [--span 320] [--px 2]
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.get("blocks"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "HILLS"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         // (--prebuilt: the castles as in the world, from their templates (the probes' way).)
         if (opts.containsKey("prebuilt")) {
            com.settlements2.core.world.CastleWalls.prebuiltHere(true);
         }

         // (--scale: the land's scale, 900 by default; the tests' probes plan on 1000.)
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, Double.parseDouble(opts.getOrDefault("scale", "900")));
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         var plan = settled.blocks();
         long t0 = System.nanoTime();
         var build = com.settlements2.core.world.BuildPlan.of(plan, settled.land());
         long t1 = System.nanoTime();
         // The view: the town's lots that are not farmland, unless a span is given round the centre.
         double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
         for (var p : plan.plots()) {
            if (!com.settlements2.core.world.GroundPlan.farmland(p.use())) {
               for (double[] v : p.outline()) {
                  b[0] = Math.min(b[0], v[0]);
                  b[1] = Math.min(b[1], v[1]);
                  b[2] = Math.max(b[2], v[0]);
                  b[3] = Math.max(b[3], v[1]);
               }
            }
         }

         // (--castle: the castle's walls and what they hold, 2026-10-19.)
         var castleWall = plan.walls().stream().filter(w -> "castle".equals(w.kind())).findFirst().orElse(null);
         if (opts.containsKey("castle") && castleWall != null) {
            b = com.settlements2.core.world.Shapes.box(castleWall.line());
         }

         // (--at X,Z: the view round that point, 1g.36.)
         if (opts.containsKey("at")) {
            String[] at = opts.get("at").split(",");
            double ax = Double.parseDouble(at[0]);
            double az = Double.parseDouble(at[1]);
            b = new double[]{ax - 60.0, az - 60.0, ax + 60.0, az + 60.0};
         }

         int span = Integer.parseInt(opts.getOrDefault("span", String.valueOf((int)Math.max(b[2] - b[0], b[3] - b[1]) + 40)));
         int px = Integer.parseInt(opts.getOrDefault("px", "2"));
         int x0 = (int)Math.floor((b[0] + b[2]) / 2.0) - span / 2;
         int z0 = (int)Math.floor((b[1] + b[3]) / 2.0) - span / 2;
         long t2 = System.nanoTime();
         ImageIO.write(BlockRenderer.render(build, terrain, x0, z0, span, px), "png", out);
         long t3 = System.nanoTime();
         int chunks = (span / 16 + 1) * (span / 16 + 1);
         System.out.printf("%s on %s seed %d: build plan %d ms (%d lamps, %d bridges, %d wall pieces); %d chunks laid out in %d ms -> %s%n", tier.id, kind, seed,
            (t1 - t0) / 1000000, build.streets.lamps.size(), build.streets.bridges.size(), build.walls.pieces.size(), chunks, (t3 - t2) / 1000000, out);
         return;
      }

      if (opts.containsKey("gate")) {
         // The user's shut gates (2026-10-13): one gate from above and face on from outside: --gate town --kind PLAINS
         // --seed 3 [--n 0]
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.get("gate"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "PLAINS"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         var plan = settled.blocks();
         var build = com.settlements2.core.world.BuildPlan.of(plan, settled.land());
         if (build.walls.gates.isEmpty()) {
            System.out.printf("%s on %s seed %d: no gates%n", tier.id, kind, seed);
            return;
         }

         var g = build.walls.gates.get(Integer.parseInt(opts.getOrDefault("n", "0")) % build.walls.gates.size());
         double nx = -g.dz();
         double nz = g.dx();
         if (nx * (g.x() - plan.centreX()) + nz * (g.z() - plan.centreZ()) < 0.0) {
            nx = -nx;
            nz = -nz;
         }

         int span = 48;
         BufferedImage top = BlockRenderer.render(build, terrain, (int)Math.floor(g.x()) - span / 2, (int)Math.floor(g.z()) - span / 2, span, 10);
         BufferedImage face = BlockRenderer.gate(build, terrain, g, nx, nz, 11, 22);
         BufferedImage img = new BufferedImage(top.getWidth() + face.getWidth() + 20, Math.max(top.getHeight(), face.getHeight()), BufferedImage.TYPE_INT_RGB);
         java.awt.Graphics2D gr = img.createGraphics();
         gr.setColor(java.awt.Color.WHITE);
         gr.fillRect(0, 0, img.getWidth(), img.getHeight());
         gr.drawImage(top, 0, 0, null);
         gr.drawImage(face, top.getWidth() + 20, 0, null);
         gr.dispose();
         ImageIO.write(img, "png", out);
         System.out.printf("%s on %s seed %d: gate %s at %.0f %.0f (%d of %d)%s, %s -> %s%n", tier.id, kind, seed, g.kind(), g.x(), g.z(),
            Integer.parseInt(opts.getOrDefault("n", "0")) % build.walls.gates.size(), build.walls.gates.size(),
            build.walls.pieces.stream().anyMatch(p -> p.timber() > 0) ? ", stone and timber walls" : "", g, out);
         return;
      }

      if ("shore".equals(opts.get("section"))) {
         // A sea wall seen from the water, its tide band and barnacles (0k.22): --section shore --tier town --kind COAST
         // --seed 2 [--n 0]: round the n-th barnacle of the walls' chunks.
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.getOrDefault("tier", "town"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "COAST"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         int n = Integer.parseInt(opts.getOrDefault("n", "0"));
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 1000.0);
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         var build = com.settlements2.core.world.BuildPlan.of(settled.blocks(), settled.land());
         var real = BlockRenderer.real(terrain);
         java.util.List<com.settlements2.core.world.ChunkWork.Block> found = new java.util.ArrayList<>();
         java.util.Set<Long> chunks = new java.util.LinkedHashSet<>();
         for (var w : build.plan.walls()) {
            for (double[] p : w.line()) {
               chunks.add(((long)Math.floorDiv((int)p[0], 16) << 32) | (Math.floorDiv((int)p[1], 16) & 0xffffffffL));
            }
         }

         for (long c : chunks) {
            for (var b : build.chunk((int)(c >> 32), (int)c, real).blocks) {
               if (b.material() == com.settlements2.core.world.Material.BARNACLE) {
                  found.add(b);
               }
            }
         }

         if (found.isEmpty()) {
            System.out.printf("%s on %s seed %d: no barnacles%n", tier.id, kind, seed);
            return;
         }

         var b = found.get(n % found.size());
         int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         int[] w = ways[b.facing() & 3];
         int top = build.seaTop(b.x(), b.z());
         ImageIO.write(BlockRenderer.elevation(build, terrain, b.x() - w[0], b.z() - w[1], -w[1], w[0], -w[0], -w[1], top - 4, 14, -20, 20, 1, 6,
            Integer.parseInt(opts.getOrDefault("px", "14"))), "png", out);
         System.out.printf("%s on %s seed %d: %d barnacles; shore at %d %d %d -> %s%n", tier.id, kind, seed, found.size(), b.x(), b.y(), b.z(), out);
         return;
      }

      if (opts.containsKey("section")) {
         // A cut from the side: --section castle|bridge --tier town --kind HILLS --seed 5 [--n 0]: through the castle's
         // gate (its ramp) or along a bridge (its ramps).
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.getOrDefault("tier", "town"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "HILLS"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         int n = Integer.parseInt(opts.getOrDefault("n", "0"));
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         var plan = settled.blocks();
         var build = com.settlements2.core.world.BuildPlan.of(plan, settled.land());
         double x;
         double z;
         double dx;
         double dz;
         int from;
         int to;
         if ("castle".equals(opts.get("section"))) {
            var castle = plan.walls().stream().filter(w -> "castle".equals(w.kind())).findFirst().orElse(null);
            if (castle == null || castle.gates().isEmpty()) {
               System.out.printf("%s on %s seed %d: no castle gate%n", tier.id, kind, seed);
               return;
            }

            double[] gp = castle.gates().get(n % castle.gates().size());
            var g = build.walls.gates.stream().min(java.util.Comparator.comparingDouble(q -> Math.hypot(q.x() - gp[0], q.z() - gp[1]))).orElseThrow();
            dx = -g.dz();
            dz = g.dx();
            if (!com.settlements2.core.world.Shapes.inside(castle.line(), g.x() + dx * 6.0, g.z() + dz * 6.0)) {
               dx = -dx;
               dz = -dz;
            }

            // (--side: the cut moved along the wall from the gate's middle, through a wing rather than the passage.)
            double side = Double.parseDouble(opts.getOrDefault("side", "0"));
            x = g.x() + g.dx() * (0.5 + side);
            z = g.z() + g.dz() * (0.5 + side);
            from = -16;
            to = Integer.parseInt(opts.getOrDefault("reach", "28"));
         } else if ("span".equals(opts.get("section"))) {
            // (A wall's span over a river, tower to tower, 0w.61 / 1g.20: --section span --tier city --kind RIVER --seed 1 [--n 0].)
            if (build.walls.spans.isEmpty()) {
               System.out.printf("%s on %s seed %d: no wall span%n", tier.id, kind, seed);
               return;
            }

            var s = build.walls.spans.get(n % build.walls.spans.size());
            double len = Math.hypot(s.bx() - s.ax(), s.bz() - s.az());
            dx = (s.bx() - s.ax()) / len;
            dz = (s.bz() - s.az()) / len;
            x = s.ax();
            z = s.az();
            from = -10;
            to = (int)Math.ceil(len) + 10;
         } else {
            if (build.streets.bridges.isEmpty()) {
               System.out.printf("%s on %s seed %d: no bridge%n", tier.id, kind, seed);
               return;
            }

            var b = build.streets.bridges.get(n % build.streets.bridges.size());
            double[] a = b.line().get(0);
            double[] e = b.line().get(b.line().size() - 1);
            double len = Math.hypot(e[0] - a[0], e[1] - a[1]);
            dx = (e[0] - a[0]) / len;
            dz = (e[1] - a[1]) / len;
            x = a[0];
            z = a[1];
            from = -8;
            to = (int)Math.ceil(len) + 8;
         }

         ImageIO.write(BlockRenderer.section(build, terrain, x, z, dx, dz, from, to, Integer.parseInt(opts.getOrDefault("px", "14"))), "png", out);
         System.out.printf("%s on %s seed %d: %s section from %.0f, %.0f -> %s%n", tier.id, kind, seed, opts.get("section"), x, z, out);
         return;
      }

      if (opts.containsKey("ground")) {
         // M4: the ground plan of one settlement: --ground town --kind HILLS --seed 3 [--size 600]
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.get("ground"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "HILLS"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         int size = Integer.parseInt(opts.getOrDefault("size", "600"));
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
         long t0 = System.nanoTime();
         var s = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         var plan = s.blocks();
         long t1 = System.nanoTime();
         var ground = com.settlements2.core.world.GroundPlan.of(plan, s.land());
         long t2 = System.nanoTime();
         ImageIO.write(GroundRenderer.render(plan, ground, terrain, size), "png", out);
         System.out.printf("%s on %s seed %d: plan %d ms, ground %d ms (%d x %d cells) -> %s%n", tier.id, kind, seed, (t1 - t0) / 1000000, (t2 - t1) / 1000000,
            ground.nx, ground.nz, out);
         return;
      }

      if (opts.containsKey("settlement")) {
         // One settlement as the tier atlas plans it, large: --settlement capital --kind COAST --seed 28758 [--debug]
         com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(opts.get("settlement"));
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.getOrDefault("kind", "PLAINS"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         int size = Integer.parseInt(opts.getOrDefault("size", "1600"));
         var s = com.settlements2.core.city.SettlementPlanner.builtIn().plan(new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0), 0, 0, tier, seed);
         renderer.debug = opts.containsKey("debug");
         if (s.village() != null) {
            ImageIO.write(renderer.renderVillage(s.village(), size, s.village().hamlet ? 120.0 : 190.0), "png", out);
            System.out.println(s.village().form + ": " + s.village().buildings() + " buildings -> " + out);
         } else {
            Model m = s.city().model();
            ImageIO.write(renderer.renderOnSite(m, size, Math.max(m.cityRadius * m.site.unit * 1.25, 250.0)), "png", out);
            System.out.println(s.city().recipe().name + (s.city().fallback() ? " (fallback)" : "") + ": " + count(m) + " buildings, " + m.patches.size()
               + " patches; squared " + m.squaring.squared + " (" + m.squaring.aligned + " turned to a wall), kept at an angle " + m.squaring.kept + " (" + m.squaring.cut
               + " cut along a wall), left out " + m.squaring.dropped + " (and " + m.squaring.droppedSheds + " sheds) -> " + out);
         }

         return;
      }

      if (opts.containsKey("site")) {
         // One city on one terrain kind, large: --site RIVER --seed 3 --patches 24 --rings 2 [--debug]
         com.settlements2.core.terrain.SyntheticTerrain.Kind kind = com.settlements2.core.terrain.SyntheticTerrain.Kind.valueOf(opts.get("site"));
         int patches = Integer.parseInt(opts.getOrDefault("patches", "24"));
         int rings = Integer.parseInt(opts.getOrDefault("rings", "2"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "3"));
         int size = Integer.parseInt(opts.getOrDefault("size", "1600"));
         double unit = com.settlements2.core.city.Site.DENSE_UNIT;
         com.settlements2.core.city.Site site = com.settlements2.core.city.Site.analyse(
            new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0), 0, 0, patches, unit);
         long modelSeed = Long.parseLong(opts.getOrDefault("mseed", String.valueOf(seed * 101)));
         Model model = new Model(new Model.Options().patches(patches).seed(modelSeed).flags(true, true, true).site(site).rings(rings));
         renderer.debug = opts.containsKey("debug");
         ImageIO.write(renderer.renderOnSite(model, size, Math.max(model.cityRadius * unit * 1.25, 300.0)), "png", out);
         System.out.println(kind + " seed " + seed + ": " + model.attempts + " retries " + model.failures + " -> " + out);
         return;
      }

      if (opts.containsKey("sites")) {
         siteAtlas(opts, out);
         return;
      }

      if (opts.containsKey("terrains")) {
         terrainAtlas(opts, out);
         return;
      }

      if (opts.containsKey("atlas")) {
         int[] sizes = {6, 10, 15, 24, 40};
         String[] names = {"Small town (6)", "Large town (10)", "Small city (15)", "Large city (24)", "Metropolis (40)"};
         int seeds = Integer.parseInt(opts.getOrDefault("seeds", "4"));
         long base = Long.parseLong(opts.getOrDefault("seed", "1"));
         int cell = Integer.parseInt(opts.getOrDefault("cell", "420"));
         BufferedImage sheet = new BufferedImage(cell * seeds, (cell + 24) * sizes.length, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = sheet.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setColor(new Color(0x2b2b2b));
         g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
         g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
         for (int row = 0; row < sizes.length; row++) {
            for (int col = 0; col < seeds; col++) {
               long seed = base + row * 1000L + col * 7919L;
               long t0 = System.nanoTime();
               Model model = new Model(sizes[row], seed);
               long ms = (System.nanoTime() - t0) / 1_000_000;
               g.drawImage(renderer.render(model, cell), col * cell, row * (cell + 24) + 24, null);
               g.setColor(Color.WHITE);
               String flags = (model.wall != null ? "walls " : "") + (model.citadel != null ? "citadel " : "") + (model.plaza != null ? "plaza" : "");
               g.drawString(names[row] + "  seed " + seed + "  " + flags + "  " + ms + " ms", col * cell + 6, row * (cell + 24) + 17);
            }
         }

         g.dispose();
         ImageIO.write(sheet, "png", out);
      } else {
         int patches = Integer.parseInt(opts.getOrDefault("patches", "15"));
         long seed = Long.parseLong(opts.getOrDefault("seed", "1"));
         int size = Integer.parseInt(opts.getOrDefault("size", "1600"));
         long t0 = System.nanoTime();
         Model model = new Model(patches, seed, bool(opts.get("plaza")), bool(opts.get("citadel")), bool(opts.get("walls")));
         long ms = (System.nanoTime() - t0) / 1_000_000;
         ImageIO.write(renderer.render(model, size), "png", out);
         System.out.println("Planned " + patches + " patches (seed " + seed + ") in " + ms + " ms, " + model.attempts + " retries -> " + out);
      }
   }

   /**
    * Every synthetic terrain kind with its site analysis (river centre lines in blue, peaks in red) and, for scale, a
    * city of the given size drawn at block scale on top. The city does not yet adapt to the land (that is M2).
    */
   private static void terrainAtlas(Map<String, String> opts, File out) throws IOException {
      com.settlements2.core.terrain.SyntheticTerrain.Kind[] kinds = com.settlements2.core.terrain.SyntheticTerrain.Kind.values();
      int cols = 5;
      int cell = Integer.parseInt(opts.getOrDefault("cell", "420"));
      double extent = Double.parseDouble(opts.getOrDefault("extent", "700"));
      int patches = Integer.parseInt(opts.getOrDefault("patches", "15"));
      long seed = Long.parseLong(opts.getOrDefault("seed", "3"));
      boolean city = !opts.containsKey("nocity");
      int rows = (kinds.length + cols - 1) / cols;
      BufferedImage sheet = new BufferedImage(cell * cols, (cell + 24) * rows, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = sheet.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2b2b));
      g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, false);
      for (int k = 0; k < kinds.length; k++) {
         com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kinds[k], seed + k, extent);
         long t0 = System.nanoTime();
         com.settlements2.core.terrain.SiteAnalysis analysis = com.settlements2.core.terrain.SiteAnalysis.of(terrain, 0, 0, extent, 8);
         long ms = (System.nanoTime() - t0) / 1_000_000;
         Model model = city ? new Model(patches, seed * 101 + k, true, true, true) : null;
         int col = k % cols;
         int row = k / cols;
         g.drawImage(renderer.renderOnTerrain(model, terrain, analysis, cell, extent, 2.75), col * cell, row * (cell + 24) + 24, null);
         g.setColor(Color.WHITE);
         g.drawString(kinds[k].name().toLowerCase().replace('_', ' ') + "  " + analysis.rivers.size() + " rivers, " + analysis.peaks.size()
            + " peaks  (analysis " + ms + " ms)", col * cell + 6, row * (cell + 24) + 17);
      }

      g.dispose();
      ImageIO.write(sheet, "png", out);
   }

   /** The quarters' names written over a city drawn by renderOnSite. */
   private static void labelQuarters(BufferedImage img, List<com.settlements2.core.city.Neighbourhoods.Neighbourhood> quarters, double unit, double extent) {
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setFont(new Font(Font.SERIF, Font.BOLD | Font.ITALIC, Math.max(11, img.getWidth() / 90)));
      double scale = img.getWidth() / (2.0 * extent);
      for (var q : quarters) {
         float x = (float)(img.getWidth() / 2.0 + q.centre().x * unit * scale);
         float y = (float)(img.getHeight() / 2.0 + q.centre().y * unit * scale);
         int w = g.getFontMetrics().stringWidth(q.name());
         g.setColor(new Color(255, 250, 235, 200));
         g.fillRoundRect((int)(x - w / 2.0) - 3, (int)y - g.getFontMetrics().getAscent(), w + 6, g.getFontMetrics().getHeight(), 6, 6);
         g.setColor(new Color(0x3a2a1a));
         g.drawString(q.name(), x - w / 2.0f, y);
      }

      g.dispose();
   }

   /**
    * M3 acceptance: every villager tier, V1 hamlet to V6 capital, one row each, on varied land; the planner chooses
    * the archetype (or village form) the site suits.
    */
   private static void tierAtlas(Map<String, String> opts, File out) throws IOException {
      int cols = Integer.parseInt(opts.getOrDefault("seeds", "5"));
      int cell = Integer.parseInt(opts.getOrDefault("cell", "420"));
      long base = Long.parseLong(opts.getOrDefault("seed", "1"));
      var tiers = com.settlements2.core.city.archetype.Tier.values();
      var kinds = new com.settlements2.core.terrain.SyntheticTerrain.Kind[]{com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER, com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.COAST, com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLTOP};
      var planner = com.settlements2.core.city.SettlementPlanner.builtIn();
      BufferedImage sheet = new BufferedImage(cell * cols, (cell + 34) * tiers.length, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = sheet.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2b2b));
      g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, false);
      String[] names = {"V1 hamlet", "V2 village", "V3 market town", "V4 town", "V5 city", "V6 capital"};
      for (int row = 0; row < tiers.length; row++) {
         for (int col = 0; col < cols; col++) {
            long seed = base + row * 1000L + col * 7919L;
            var kind = kinds[col % kinds.length];
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
            long t0 = System.nanoTime();
            var s = planner.plan(terrain, 0, 0, tiers[row], seed);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            BufferedImage img;
            String what;
            int buildings;
            if (s.village() != null) {
               img = renderer.renderVillage(s.village(), cell, tiers[row] == com.settlements2.core.city.archetype.Tier.HAMLET ? 120.0 : 190.0);
               what = s.village().form.name().toLowerCase().replace('_', ' ');
               buildings = s.village().buildings();
            } else {
               Model m = s.city().model();
               img = renderer.renderOnSite(m, cell, Math.max(m.cityRadius * m.site.unit * 1.25, 250.0));
               what = s.city().recipe().name + (s.city().fallback() ? " (fallback)" : "");
               buildings = count(m);
            }

            g.drawImage(img, col * cell, row * (cell + 34) + 34, null);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString(names[row] + ": " + what, col * cell + 6, row * (cell + 34) + 15);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(new Color(0xc8c8c8));
            g.drawString(kind.name().toLowerCase().replace('_', ' ') + ", " + buildings + " buildings, " + ms + " ms", col * cell + 6, row * (cell + 34) + 29);
         }
      }

      g.dispose();
      ImageIO.write(sheet, "png", out);
   }

   /** M3e: each village and hamlet form, one row each, on plains, hills and river land. */
   private static void villageAtlas(Map<String, String> opts, File out) throws IOException {
      int cols = Integer.parseInt(opts.getOrDefault("seeds", "6"));
      int cell = Integer.parseInt(opts.getOrDefault("cell", "340"));
      long base = Long.parseLong(opts.getOrDefault("seed", "1"));
      var forms = com.settlements2.core.city.village.VillagePlan.Form.values();
      var kinds = new com.settlements2.core.terrain.SyntheticTerrain.Kind[]{com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS, com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER};
      BufferedImage sheet = new BufferedImage(cell * cols, (cell + 34) * forms.length, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = sheet.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2b2b));
      g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, false);
      for (int row = 0; row < forms.length; row++) {
         for (int col = 0; col < cols; col++) {
            long seed = base + row * 1000L + col * 7919L;
            var kind = kinds[col % kinds.length];
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
            long t0 = System.nanoTime();
            var plan = com.settlements2.core.city.village.VillagePlanner.plan(terrain, 0, 0, forms[row], seed);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            double extent = plan.hamlet ? 120.0 : 190.0;
            g.drawImage(renderer.renderVillage(plan, cell, extent), col * cell, row * (cell + 34) + 34, null);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString((plan.hamlet ? "Hamlet: " : "Village: ") + forms[row].name().toLowerCase().replace('_', ' '), col * cell + 6, row * (cell + 34) + 15);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(new Color(0xc8c8c8));
            g.drawString(kind.name().toLowerCase() + ", " + plan.houses() + " houses, " + plan.buildings() + " buildings" + (plan.palisade != null ? ", palisade" : "")
               + ", " + ms + " ms", col * cell + 6, row * (cell + 34) + 29);
         }
      }

      g.dispose();
      ImageIO.write(sheet, "png", out);
   }

   /** The column's tier for an archetype, or the next of its tiers the site suits. */
   private static com.settlements2.core.city.archetype.Tier suitedTier(com.settlements2.core.city.archetype.Recipe recipe,
      com.settlements2.core.terrain.SyntheticTerrain terrain, int col) {
      List<com.settlements2.core.city.archetype.Tier> tiers = new java.util.ArrayList<>(recipe.tiers);
      for (int k = 0; k < tiers.size(); k++) {
         com.settlements2.core.city.archetype.Tier t = tiers.get((col + k) % tiers.size());
         int n = (t.minPatches + t.maxPatches) / 2;
         var f = com.settlements2.core.city.archetype.SiteFeatures.measure(terrain,
            com.settlements2.core.city.archetype.CityPlanner.analyse(terrain, 0, 0, n), 0, 0, n, com.settlements2.core.city.Site.DENSE_UNIT);
         if (f.meets(recipe.requires)) {
            return t;
         }
      }

      return tiers.get(col % tiers.size());
   }

   /** Buildings standing on water (any test point under them wet), and those whose middle is wet. */
   private static int[] wetBuildings(Model model) {
      int any = 0;
      int middle = 0;
      for (com.settlements2.core.watabou.building.Patch patch : model.patches) {
         if (patch.ward == null) {
            continue;
         }

         for (com.settlements2.core.watabou.geom.Polygon b : patch.ward.geometry) {
            boolean wet = false;
            for (com.settlements2.core.watabou.geom.Point v : com.settlements2.core.city.Footprints.samples(b, 0.7, 0.0)) {
               wet |= model.site.water(v);
            }

            any += wet ? 1 : 0;
            middle += model.site.water(b.center()) ? 1 : 0;
         }
      }

      return new int[]{any, middle};
   }

   /** Every atlas city (archetypes and sites) checked for buildings on water. */
   private static void wetCheck(Map<String, String> opts) {
      com.settlements2.core.city.archetype.CityPlanner planner = com.settlements2.core.city.archetype.CityPlanner.builtIn();
      int cols = Integer.parseInt(opts.getOrDefault("seeds", "6"));
      long base = Long.parseLong(opts.getOrDefault("seed", "1"));
      int total = 0;
      int buildings = 0;
      int moved = 0;
      int dropped = 0;
      int walls = 0;
      List<com.settlements2.core.city.archetype.Recipe> recipes = planner.recipes();
      for (int row = 0; row < recipes.size(); row++) {
         com.settlements2.core.city.archetype.Recipe recipe = recipes.get(row);
         StringBuilder line = new StringBuilder(String.format("%-18s", recipe.path()));
         for (int col = 0; col < cols; col++) {
            long seed = base + row * 1000L + col * 7919L;
            var kinds = SHOWN_ON.get(recipe.path());
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kinds.get(col % kinds.size()), seed, 900.0);
            var p = planner.plan(terrain, 0, 0, suitedTier(recipe, terrain, col), seed, recipe);
            int[] wet = wetBuildings(p.model());
            walls += wetWalls(p.model());
            moved += p.model().buildingsMoved;
            dropped += p.model().buildingsDropped;
            total += wet[0];
            buildings += count(p.model());
            line.append(String.format(" %3d/%-2d", wet[0], wet[1]));
         }

         System.out.println(line);
      }

      for (com.settlements2.core.terrain.SyntheticTerrain.Kind kind : com.settlements2.core.terrain.SyntheticTerrain.Kind.values()) {
         StringBuilder line = new StringBuilder(String.format("%-18s", "site " + kind.name().toLowerCase()));
         for (long seed = 1; seed <= cols; seed++) {
            var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
            var site = com.settlements2.core.city.Site.analyse(terrain, 0, 0, 24, com.settlements2.core.city.Site.DENSE_UNIT);
            Model m = new Model(new Model.Options().patches(24).seed(seed * 101).flags(true, true, true).site(site).rings(2));
            int[] wet = wetBuildings(m);
            walls += wetWalls(m);
            moved += m.buildingsMoved;
            dropped += m.buildingsDropped;
            total += wet[0];
            buildings += count(m);
            line.append(String.format(" %3d/%-2d", wet[0], wet[1]));
         }

         System.out.println(line);
      }

      // And every walled tier of the tier atlas (its five terrains).
      var settlements = com.settlements2.core.city.SettlementPlanner.builtIn();
      var kinds = new com.settlements2.core.terrain.SyntheticTerrain.Kind[]{com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER, com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.COAST, com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLTOP};
      var tiers = com.settlements2.core.city.archetype.Tier.values();
      for (int row = 0; row < tiers.length; row++) {
         if (!tiers[row].walled()) {
            continue;
         }

         StringBuilder line = new StringBuilder(String.format("%-18s", "tier " + tiers[row].id));
         for (int col = 0; col < 5; col++) {
            long seed = base + row * 1000L + col * 7919L;
            Model m = settlements.plan(new com.settlements2.core.terrain.SyntheticTerrain(kinds[col], seed, 900.0), 0, 0, tiers[row], seed).city().model();
            int[] wet = wetBuildings(m);
            walls += wetWalls(m);
            total += wet[0];
            buildings += count(m);
            line.append(String.format(" %3d/%-2d", wet[0], wet[1]));
         }

         System.out.println(line);
      }

      System.out.println("buildings on water: " + total + " of " + buildings + " (each cell: touching water / middle in water); the last check moved "
         + moved + " and left out " + dropped);
      System.out.println("built wall stretches crossing water: " + walls);
   }

   /** Built wall sections (and the citadel's) with any point in the water. */
   private static int wetWalls(Model m) {
      List<com.settlements2.core.watabou.building.CurtainWall> walls = new java.util.ArrayList<>(m.walls());
      if (m.citadel != null && m.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle) {
         walls.add(castle.wall);
      }

      int n = 0;
      for (var w : walls) {
         List<com.settlements2.core.watabou.geom.Point> line = w.line();
         for (int j = 0; j < line.size(); j++) {
            if (!w.lineSections().get(j)) {
               continue;
            }

            var a = line.get(j);
            var b = line.get((j + 1) % line.size());
            boolean wet = false;
            for (int t = 0; t <= 4; t++) {
               wet |= m.site.water(new com.settlements2.core.watabou.geom.Point(a.x + (b.x - a.x) * t / 4.0, a.y + (b.y - a.y) * t / 4.0));
            }

            n += wet ? 1 : 0;
         }
      }

      return n;
   }

   private static int count(Model m) {
      return m.buildingCount();
   }

   /** The terrain kinds each archetype is shown on. */
   private static final Map<String, List<com.settlements2.core.terrain.SyntheticTerrain.Kind>> SHOWN_ON = Map.of(
      "concentric", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS, com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLS),
      "castle_and_market", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLTOP, com.settlements2.core.terrain.SyntheticTerrain.Kind.RIDGE_SPUR),
      "river_split", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER),
      "river_bend", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER_BEND),
      "harbour", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.COAST, com.settlements2.core.terrain.SyntheticTerrain.Kind.LAKESIDE),
      "acropolis", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.HILLTOP),
      "bastide", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS),
      "high_street", List.of(com.settlements2.core.terrain.SyntheticTerrain.Kind.MOUNTAIN_VALLEY, com.settlements2.core.terrain.SyntheticTerrain.Kind.PLAINS));

   /**
    * M2: the first 8 archetypes, one row each, on terrains that suit them, a tier and seed per column (the
    * acceptance atlas of M2).
    */
   private static void archetypeAtlas(Map<String, String> opts, File out) throws IOException {
      com.settlements2.core.city.archetype.CityPlanner planner = com.settlements2.core.city.archetype.CityPlanner.builtIn();
      int cols = Integer.parseInt(opts.getOrDefault("seeds", "6"));
      int cell = Integer.parseInt(opts.getOrDefault("cell", "340"));
      long base = Long.parseLong(opts.getOrDefault("seed", "1"));
      String only = opts.get("only");
      List<com.settlements2.core.city.archetype.Recipe> rows = new java.util.ArrayList<>();
      for (com.settlements2.core.city.archetype.Recipe r : planner.recipes()) {
         if (only == null || only.equals(r.path())) {
            rows.add(r);
         }
      }

      BufferedImage sheet = new BufferedImage(cell * cols, (cell + 34) * rows.size(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = sheet.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2b2b));
      g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, false);
      renderer.debug = opts.containsKey("debug");
      for (int row = 0; row < rows.size(); row++) {
         com.settlements2.core.city.archetype.Recipe recipe = rows.get(row);
         List<com.settlements2.core.terrain.SyntheticTerrain.Kind> kinds = SHOWN_ON.get(recipe.path());
         List<com.settlements2.core.city.archetype.Tier> tiers = new java.util.ArrayList<>(recipe.tiers);
         for (int col = 0; col < cols; col++) {
            long seed = base + row * 1000L + col * 7919L;
            com.settlements2.core.terrain.SyntheticTerrain.Kind kind = kinds.get(col % kinds.size());
            com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, seed, 900.0);
            com.settlements2.core.city.archetype.Tier tier = suitedTier(recipe, terrain, col);

            long t0 = System.nanoTime();
            com.settlements2.core.city.archetype.CityPlanner.Planned p = planner.plan(terrain, 0, 0, tier, seed, recipe);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            Model model = p.model();
            double unit = p.site().unit;
            double extent = Math.max(model.cityRadius * unit * 1.2, 250.0);
            g.drawImage(renderer.renderOnSite(model, cell, extent), col * cell, row * (cell + 34) + 34, null);
            g.setColor(p.fallback() ? new Color(0xff8080) : Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString((p.fallback() ? "FALLBACK " : "") + recipe.name, col * cell + 6, row * (cell + 34) + 15);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(new Color(0xc8c8c8));
            g.drawString(kind.name().toLowerCase().replace('_', ' ') + ", " + tier.id.replace('_', ' ') + " " + model.nPatches + "p, "
               + model.walls().size() + " walls, " + model.gates.size() + " gates, " + ms + " ms, r" + model.attempts, col * cell + 6, row * (cell + 34) + 29);
         }
      }

      g.dispose();
      ImageIO.write(sheet, "png", out);
   }

   /**
    * M2: a city planned on each synthetic terrain (rivers with bridges, water left as water, growth in order of the
    * land, the citadel on high ground, nested wall rings).
    */
   private static void siteAtlas(Map<String, String> opts, File out) throws IOException {
      com.settlements2.core.terrain.SyntheticTerrain.Kind[] kinds = com.settlements2.core.terrain.SyntheticTerrain.Kind.values();
      int cols = 5;
      int cell = Integer.parseInt(opts.getOrDefault("cell", "460"));
      int patches = Integer.parseInt(opts.getOrDefault("patches", "24"));
      int rings = Integer.parseInt(opts.getOrDefault("rings", "2"));
      long seed = Long.parseLong(opts.getOrDefault("seed", "3"));
      double unit = com.settlements2.core.city.Site.DENSE_UNIT;
      int rows = (kinds.length + cols - 1) / cols;
      BufferedImage sheet = new BufferedImage(cell * cols, (cell + 24) * rows, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = sheet.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(new Color(0x2b2b2b));
      g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
      g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
      MapRenderer renderer = new MapRenderer(MapRenderer.Palette.COLOUR, false);
      for (int k = 0; k < kinds.length; k++) {
         double size = 900.0;
         com.settlements2.core.terrain.SyntheticTerrain terrain = new com.settlements2.core.terrain.SyntheticTerrain(kinds[k], seed + k, size);
         long t0 = System.nanoTime();
         com.settlements2.core.city.Site site = com.settlements2.core.city.Site.analyse(terrain, 0, 0, patches, unit);
         Model model = new Model(new Model.Options().patches(patches).seed(seed * 101 + k).flags(true, true, true).site(site).rings(rings));
         long ms = (System.nanoTime() - t0) / 1_000_000;
         double extent = Math.max(model.cityRadius * unit * 1.25, 300.0);
         int col = k % cols;
         int row = k / cols;
         g.drawImage(renderer.renderOnSite(model, cell, extent), col * cell, row * (cell + 24) + 24, null);
         g.setColor(Color.WHITE);
         g.drawString(kinds[k].name().toLowerCase().replace('_', ' ') + "  " + model.walls().size() + " walls, " + model.bridges.size() + " bridges, "
            + ms + " ms, " + model.attempts + " retries", col * cell + 6, row * (cell + 24) + 17);
      }

      g.dispose();
      ImageIO.write(sheet, "png", out);
   }

   private static Boolean bool(String s) {
      return s == null ? null : Boolean.parseBoolean(s);
   }
}
