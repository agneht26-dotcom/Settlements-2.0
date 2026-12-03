/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The castle workbench (Castles v2, W1; the user, 2026-10-20: "u render multiple castles one after the other at
 * different sizes, biome variants and shapes"): towns of every size with a castle (market town, town, city, capital),
 * each planned as the game plans it on open land, its castle built in every climate (temperate, cold, hot), every chunk
 * over its walls laid out as the game lays it, and rendered: from the front and from the back, a cutaway of every floor
 * with rooms, and a sheet of top-down plans of every floor. The pictures go to `build/claude/renders/` (one folder a
 * case), with `bench.txt` listing every castle. Run with `./gradlew :core:castleBench` (`-Ps2.bench=capital,city-cold`
 * for some cases only); it is kept out of the normal test run (tag "bench").
 */
@Tag("bench")
class CastleBench {
   private static final Tier[] TIERS = {Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL};
   private static final int SEEDS = 3;
   /** Blocks round the castle's wall in its pictures (the way and the grand stair outside its gate). */
   private static final int MARGIN = 24;
   /** The widest a picture's isometric box is drawn (pixels, about). */
   private static final int WIDE = 2400;
   /** Each castle's front picture, small, for the galleries; names sort as seed then climate (cold, hot, temperate). */
   private final Map<String, BufferedImage> fronts = new java.util.concurrent.ConcurrentHashMap<>();

   @Test
   void renderCastles() throws Exception {
      System.setProperty("java.awt.headless", "true");
      // (-Ps2.prebuilt=true: the towns planned the world's way, their castles the templates', P10c4.)
      boolean pre = Boolean.getBoolean("s2.prebuilt");
      CastleWalls.prebuiltHere(pre);
      // (Castles fitted as the export fits the templates: toward the old castle gate, 0z.14.)
      CastleWalls.AIM_OLD_GATE.set(true);
      File root = new File(System.getProperty("s2.renders", "build/claude/renders"));
      root.mkdirs();
      String[] filter = System.getProperty("s2.bench", "").isBlank() ? new String[0] : System.getProperty("s2.bench").split(",");
      List<String> lines = Collections.synchronizedList(new ArrayList<>());
      ExecutorService pool = Executors.newFixedThreadPool(Math.min(14, Runtime.getRuntime().availableProcessors()));
      List<Future<?>> jobs = new ArrayList<>();
      // (-Ps2.variant=town-oblong-temperate,capital-v1-cold: the templates' own castles, planned as the export plans them,
      // by their full names; nothing else then. P11.)
      String[] variants = System.getProperty("s2.variant", "").isBlank() ? new String[0] : System.getProperty("s2.variant").split(",");
      for (Tier tier : variants.length == 0 ? new Tier[0] : TIERS) {
         boolean small = tier == Tier.MARKET_TOWN || tier == Tier.TOWN;
         String[] kinds = small ? new String[]{"square", "oblong", "polygon"} : new String[]{"v1", "v2", "v3"};
         for (int v = 0; v < 3; v++) {
            for (Object[] size : CastleExport.sizes(tier)) {
               for (Style.Climate climate : Style.Climate.values()) {
                  String name = tier.id + "-" + kinds[v] + size[0] + "-" + climate.name().toLowerCase();
                  if (java.util.Arrays.stream(variants).noneMatch(f -> f.trim().equals(name))) {
                     continue;
                  }

                  String shape = small ? kinds[v] : null;
                  int seed = small ? 1 : v + 1;
                  Integer widest = (Integer)size[1];
                  jobs.add(pool.submit(() -> {
                     // (The switch set in each job: it is the thread's own, CastleProbe.)
                     CastleWalls.prebuiltHere(pre);
                     try {
                        BuildPlan build = CastleTemplateTest.planned(tier, shape, seed, climate, true, widest);
                        this.render(build, CastleTemplateTest.real(CastleTemplateTest.FLAT), build.castles().get(0), name, climate, root, lines);
                     } finally {
                        CastleWalls.prebuiltHere(false);
                     }

                     return null;
                  }));
               }
            }
         }
      }

      // (Plains always; another test terrain only where a filter names it, e.g. town-hills-s3; seed 4 only when named.)
      for (Tier tier : variants.length > 0 ? new Tier[0] : TIERS) {
         for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
            String land = kind.name().toLowerCase();
            if (kind != SyntheticTerrain.Kind.PLAINS && java.util.Arrays.stream(filter).noneMatch(f -> java.util.List.of(f.toLowerCase().split("-")).contains(land))) {
               continue;
            }

            for (int seed = 1; seed <= SEEDS + 1; seed++) {
               int s = seed;
               String plan = tier.id + (kind == SyntheticTerrain.Kind.PLAINS ? "" : "-" + land) + "-s" + s;
               if (seed > SEEDS && java.util.Arrays.stream(filter).noneMatch(f -> f.contains("s" + s)) || !wanted(filter, plan, null)) {
                  continue;
               }

               jobs.add(pool.submit(() -> {
                  CastleWalls.prebuiltHere(pre);
                  try {
                     this.bench(tier, kind, s, plan, filter, root, lines);
                  } finally {
                     CastleWalls.prebuiltHere(false);
                  }

                  return null;
               }));
            }
         }
      }

      for (Future<?> f : jobs) {
         f.get();
      }

      pool.shutdown();
      // A gallery a size: its seeds down, the climates across, each castle from the front (on a whole run only).
      for (Tier tier : filter.length == 0 ? TIERS : new Tier[0]) {
         List<BufferedImage> tiles = new ArrayList<>();
         List<String> captions = new ArrayList<>();
         for (String name : new java.util.TreeSet<>(this.fronts.keySet())) {
            if (name.startsWith(tier.id + "-s")) {
               tiles.add(this.fronts.get(name));
               captions.add(name);
            }
         }

         if (!tiles.isEmpty()) {
            String many = switch (tier) {
               case MARKET_TOWN -> "market towns";
               case CITY -> "cities";
               default -> tier.id + "s";
            };
            write(BenchPicture.sheet(tiles, captions, 3, "The " + many + "' castles from the front (seeds down; cold, hot, temperate across)"),
               new File(root, "gallery-" + tier.id + ".png"));
         }
      }

      CastleWalls.prebuiltHere(false);
      CastleWalls.AIM_OLD_GATE.remove();
      Collections.sort(lines);
      Files.write(root.toPath().resolve("bench.txt"), lines);
      System.out.println("CastleBench: " + lines.size() + " castles rendered into " + root);
      lines.forEach(l -> System.out.println("  " + l));
   }

   /** Whether a case is wanted: any filter item whose words (split on '-') are all among the case's. */
   private static boolean wanted(String[] filter, String plan, String climate) {
      if (filter.length == 0) {
         return true;
      }

      List<String> words = new ArrayList<>(List.of(plan.replace("market_town", "market").split("-")));
      if (climate != null) {
         words.add(climate);
      }

      for (String item : filter) {
         boolean all = true;
         for (String w : item.trim().toLowerCase().split("-")) {
            all &= climate == null && List.of("temperate", "cold", "hot").contains(w) || words.contains(w);
         }

         if (all) {
            return true;
         }
      }

      return false;
   }

   private static RealGround real(TerrainSource terrain) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.floor(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
   }

   /** One town: planned once, its castles built and rendered in each climate. */
   private void bench(Tier tier, SyntheticTerrain.Kind kind, int seed, String plan, String[] filter, File root, List<String> lines) throws IOException {
      long t0 = System.nanoTime();
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan planned = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = real(settled.land());
      for (Style.Climate climate : Style.Climate.values()) {
         String cl = climate.name().toLowerCase();
         if (!wanted(filter, plan, cl)) {
            continue;
         }

         BuildPlan build = planned.withStyle(new Style(climate, 0));
         List<Castles> castles = build.castles();
         for (int ci = 0; ci < castles.size(); ci++) {
            Castles castle = castles.get(ci);
            if (castle.shell == null) {
               lines.add(plan + " " + cl + ": castle " + ci + " has no castle building (" + (castle.keep != null ? "the old keep" : "nothing") + ")");
               continue;
            }

            this.render(build, real, castle, plan + (castles.size() > 1 ? "-c" + ci : ""), climate, root, lines);
         }

         if (castles.isEmpty()) {
            lines.add(plan + " " + cl + ": no castle");
         }
      }

      System.out.println("CastleBench: " + plan + " done in " + (System.nanoTime() - t0) / 1_000_000_000L + " s");
   }

   private void render(BuildPlan build, RealGround real, Castles castle, String plan, Style.Climate climate, File root, List<String> lines) throws IOException {
      PolygonCastle c = castle.shell.c;
      String shape = (c.stretch > 0.0 ? "oblong" : c.n + "gon") + "-" + (c.solid ? "solid" : "court");
      String cl = climate.name().toLowerCase();
      String name = plan + "-" + cl + "-" + shape;
      File dir = new File(root, name);
      dir.mkdirs();
      // The box: the castle's wall and the building's reach, and the margin round them.
      double[] r = c.reach();
      double minX = r[0];
      double minZ = r[1];
      double maxX = r[2];
      double maxZ = r[3];
      for (double[] p : castle.line) {
         minX = Math.min(minX, p[0]);
         minZ = Math.min(minZ, p[1]);
         maxX = Math.max(maxX, p[0]);
         maxZ = Math.max(maxZ, p[1]);
      }

      int bx0 = (int)Math.floor(minX) - MARGIN;
      int bz0 = (int)Math.floor(minZ) - MARGIN;
      int bx1 = (int)Math.ceil(maxX) + MARGIN;
      int bz1 = (int)Math.ceil(maxZ) + MARGIN;
      List<ChunkWork> works = new ArrayList<>();
      int lowY = Integer.MAX_VALUE;
      int highY = Integer.MIN_VALUE;
      for (int cx = Math.floorDiv(bx0, 16); cx <= Math.floorDiv(bx1, 16); cx++) {
         for (int cz = Math.floorDiv(bz0, 16); cz <= Math.floorDiv(bz1, 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            works.add(work);
            for (ChunkWork.Column col : work.columns) {
               lowY = Math.min(lowY, col.y() - 4);
               highY = Math.max(highY, col.y());
            }

            for (ChunkWork.Block b : work.blocks) {
               if (b.x() >= bx0 && b.x() <= bx1 && b.z() >= bz0 && b.z() <= bz1) {
                  lowY = Math.min(lowY, b.y());
                  highY = Math.max(highY, b.y());
               }
            }
         }
      }

      lowY = Math.max(lowY, c.base - 48);
      BenchPicture pic = new BenchPicture(bx0, lowY, bz0, bx1 - bx0 + 1, highY - lowY + 2, bz1 - bz0 + 1, climate);
      for (int x = bx0; x <= bx1; x++) {
         for (int z = bz0; z <= bz1; z++) {
            pic.ground(x, z, real.ground(x, z), real.water(x, z) ? Material.WATER : Material.GRASS);
         }
      }

      Map<Material, Integer> counts = new EnumMap<>(Material.class);
      for (ChunkWork work : works) {
         pic.lay(work);
         for (ChunkWork.Block b : work.blocks) {
            counts.merge(b.material(), 1, Integer::sum);
         }
      }

      // From the front (the gate's side, with the side to its right) and from the back.
      int[] frontView = {3, 0, 1, 2};
      int front = frontView[c.front];
      int a = even(WIDE / (pic.w + pic.d));
      String caption = name + "  (" + c.n + "-gon" + (c.solid ? ", solid" : ", court") + ", " + Math.round(2 * c.radius) + " across, yard y" + c.base
         + ", top y" + c.top + ")";
      BufferedImage seen = pic.iso(front, Integer.MAX_VALUE, a);
      write(BenchPicture.captioned(seen, caption + "  from the front"), new File(dir, "front.png"));
      this.fronts.put(name, BenchPicture.scaled(seen, 640));
      write(BenchPicture.captioned(pic.iso((front + 2) % 4, Integer.MAX_VALUE, a), caption + "  from the back"), new File(dir, "back.png"));
      // The floors: every storey's level from the cellars up to the top; cutaways of those with wings, plans of all.
      int eaves = Integer.MIN_VALUE;
      for (int i = 0; i < c.wings.size(); i++) {
         eaves = Math.max(eaves, castle.shell.eaves(i));
      }

      int px0 = (int)Math.floor(r[0]) - 6;
      int pz0 = (int)Math.floor(r[1]) - 6;
      int pw = (int)Math.ceil(r[2]) + 6 - px0 + 1;
      int pd = (int)Math.ceil(r[3]) + 6 - pz0 + 1;
      BenchPicture inner = pic.crop(px0, pz0, pw, pd);
      int ca = even(WIDE / (inner.w + inner.d));
      int p = Math.max(1, 520 / Math.max(pw, pd));
      List<BufferedImage> plans = new ArrayList<>();
      List<String> captions = new ArrayList<>();
      int floors = 0;
      for (int k = -3; c.floor + k * PolygonCastle.STOREY < highY; k++) {
         int y = c.floor + k * PolygonCastle.STOREY;
         if (y < lowY || !inner.any(y, y + 3)) {
            continue;
         }

         String label = (k < 0 ? "cellar " + -k : k == 0 ? "ground floor" : "floor " + k) + " (y" + y + ")";
         plans.add(inner.plan(y + 3, y - 12, p));
         captions.add(label);
         if (y <= eaves) {
            write(BenchPicture.captioned(inner.iso(front, y + 3, ca), name + "  " + label + ", cut 3 over the floor"), new File(dir, String.format("cut-%02d.png", k + 3)));
         }

         floors++;
      }

      write(BenchPicture.sheet(plans, captions, 3, name + "  the floors from above (north up; walls cut 3 over each floor dark)"), new File(dir, "plans.png"));
      // (Each door in a slanting wall between wings close up, cut 3 over its floor: 1b.10.)
      int nd = 0;
      for (int[] d : castle.shell.slantDoorSpots()) {
         int y = c.floor + d[2] * PolygonCastle.STOREY;
         BenchPicture near = pic.crop(d[0] - 7, d[1] - 7, 15, 15);
         write(BenchPicture.captioned(near.plan(y + 3, y - 12, 32), name + "  door " + nd + " at " + d[0] + " " + d[1] + ", floor " + d[2]),
            new File(dir, String.format("slant-door-%02d.png", nd++)));
      }
      // (The major rooms' boxes, square to the world, R2: a line each.)
      java.nio.file.Files.write(new File(dir, "boxes.txt").toPath(), castle.shell.rooms.boxNotes());
      // Close looks at the parts asked for (-Ps2.zoom=dungeon,cell,cellar,crypt, a room of the castle by its name, as stores
      // or great_kitchen, or a garrison room as garrison-store): each block in its shape with the entities and signs, from
      // the front and the back cut over the part's floor, and from above (the user, 2026-10-20: "when working on a room zoom
      // into that room and do the render so we can see better").
      for (String asked : System.getProperty("s2.zoom", "").split(",")) {
         String part = asked.trim();
         if (part.equals("gallery") || part.equals("walkway")) {
            // (The court's galleries or the walkways round the outside walls, 0x.4: round a door onto one, 14 blocks either
            // way along its wall, from the wall to 7 out, ground floor to the eaves; seen from outside the wall, the corner
            // nearest. The front wing's first, its sides square to the world, where it has one.)
            boolean court = part.equals("gallery");
            int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            int[] b = null;
            for (int[] q : castle.shell.rooms.balconies) {
               boolean onCourt = c.inCourt(q[0] + ways[q[2]][0] + 0.5, q[1] + ways[q[2]][1] + 0.5);
               if (onCourt == court && (b == null || c.wings.get(b[4]).role() != PolygonCastle.FRONT && c.wings.get(q[4]).role() == PolygonCastle.FRONT)) {
                  b = q;
               }
            }

            if (b == null) {
               lines.add(name + ": no " + part + " to look at");
               continue;
            }

            int[] o = ways[b[2]];
            int[] side = {-o[1], o[0]};
            int x0 = Math.min(b[0] - o[0] - side[0] * 14, b[0] + o[0] * 7 + side[0] * 14);
            int x1 = Math.max(b[0] - o[0] - side[0] * 14, b[0] + o[0] * 7 + side[0] * 14);
            int z0 = Math.min(b[1] - o[1] - side[1] * 14, b[1] + o[1] * 7 + side[1] * 14);
            int z1 = Math.max(b[1] - o[1] - side[1] * 14, b[1] + o[1] * 7 + side[1] * 14);
            int wing = castle.shell.wing(b[0], b[1]);
            int top = (court ? castle.shell.eaves(wing) : c.floor + castle.shell.walkwayFloors(wing) * PolygonCastle.STOREY) + 3;
            BenchPicture zone = pic.crop(x0, c.floor - 1, z0, x1 - x0 + 1, top - c.floor + 2, z1 - z0 + 1);
            zone.clearEarth();
            // (Only the court's side: the wings' insides behind their court walls and the court's middle taken off.)
            for (int x = x0; x <= x1; x++) {
               for (int z = z0; z <= z1; z++) {
                  boolean inside = castle.shell.wing(x, z) >= 0 && castle.shell.cell(x, z) == 2;
                  boolean far = castle.shell.wing(x, z) < 0 && (court ? castle.shell.gallery(x, z) : castle.shell.walkway(x, z)) < 0 && c.towerAt(x + 0.5, z + 0.5) == null;
                  for (int y = c.floor + 1; y <= top + 1 && (inside || far); y++) {
                     zone.set(x, y, z, Material.AIR);
                  }
               }
            }
            // (Views: 0 from the south-east, 1 south-west, 2 north-west, 3 north-east.)
            int[][] from = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
            int view = -1;
            int other = -1;
            for (int v = 0; v < 4; v++) {
               if (from[v][0] * o[0] + from[v][1] * o[1] > 0) {
                  other = view < 0 ? other : v;
                  view = view < 0 ? v : view;
               }
            }

            int za = even(Math.max(4, Math.min(14, 1400 / (zone.w + zone.d + zone.h))));
            String title = name + "  " + part + " (wing " + wing + ", floors y" + (c.floor + 8) + " up, eaves y" + (top - 3) + ")";
            String looking = court ? ", from the court" : ", from outside";
            write(BenchPicture.captioned(zone.isoFine(view, Integer.MAX_VALUE, za), title + looking), new File(dir, "zoom-" + part + ".png"));
            write(BenchPicture.captioned(zone.isoFine(other, Integer.MAX_VALUE, za), title + looking + ", the other corner"), new File(dir, "zoom-" + part + "-side.png"));
            continue;
         }

         if (part.equals("balcony")) {
            // (A tower's balcony, 1b.14 step 3: round its door, 6 either side, 4 in and 5 out, 8 under and 6 over, seen from
            // outside both corners.)
            int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            int[] b = null;
            for (PolygonCastle.Tower t : c.towers) {
               for (int[] d : castle.shell.doorways(t)) {
                  if (b == null && d.length >= 6 && d[5] == 1) {
                     b = d;
                  }
               }
            }

            if (b == null) {
               lines.add(name + ": no balcony to look at");
               continue;
            }

            int[] o = ways[b[4]];
            int[] side = {-o[1], o[0]};
            int x0 = Math.min(b[0] - o[0] * 4 - side[0] * 6, b[0] + o[0] * 5 + side[0] * 6);
            int x1 = Math.max(b[0] - o[0] * 4 - side[0] * 6, b[0] + o[0] * 5 + side[0] * 6);
            int z0 = Math.min(b[1] - o[1] * 4 - side[1] * 6, b[1] + o[1] * 5 + side[1] * 6);
            int z1 = Math.max(b[1] - o[1] * 4 - side[1] * 6, b[1] + o[1] * 5 + side[1] * 6);
            BenchPicture zone = pic.crop(x0, b[2] - 8, z0, x1 - x0 + 1, 15, z1 - z0 + 1);
            zone.clearEarth();
            int[][] from = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
            int view = -1;
            int other = -1;
            for (int v = 0; v < 4; v++) {
               if (from[v][0] * o[0] + from[v][1] * o[1] > 0) {
                  other = view < 0 ? other : v;
                  view = view < 0 ? v : view;
               }
            }

            String title = name + "  balcony at " + b[0] + " " + b[2] + " " + b[1];
            write(BenchPicture.captioned(zone.isoFine(view, Integer.MAX_VALUE, 12), title), new File(dir, "zoom-balcony.png"));
            write(BenchPicture.captioned(zone.isoFine(other, Integer.MAX_VALUE, 12), title + ", the other corner"), new File(dir, "zoom-balcony-side.png"));
            continue;
         }

         if (part.startsWith("tower-")) {
            // (A tower of a role, tower-keep, tower-corner, tower-stair...: cut in half down its middle, each half seen from the
            // cut, the stair round its wall, 0x.10; the first of its role, not a lookout where another is.)
            PolygonCastle.Tower tw = null;
            for (PolygonCastle.Tower t : c.towers) {
               if (PolygonCastle.TOWER_NAMES[t.role()].equals(part.substring(6)) && (tw == null || tw.lookout() && !t.lookout())) {
                  tw = t;
               }
            }

            if (tw == null) {
               lines.add(name + ": no " + part + " to look at");
               continue;
            }

            int mx = (int)Math.floor(tw.x());
            int mz = (int)Math.floor(tw.z());
            int reach = (int)Math.ceil(tw.r()) + 3;
            int y0 = c.floor - 1;
            int h = tw.top() + 3 - y0;
            // (The west half seen from the south-east, its cut face east; the east half from the south-west.)
            BenchPicture west = pic.crop(mx - reach, y0, mz - reach, reach + 1, h, 2 * reach + 1);
            BenchPicture east = pic.crop(mx, y0, mz - reach, reach + 1, h, 2 * reach + 1);
            // (Only the tower and its roof's eave; and a copy of the west half without its floors, the stair on its own.)
            BenchPicture bare = pic.crop(mx - reach, y0, mz - reach, reach + 1, h, 2 * reach + 1);
            for (BenchPicture half : new BenchPicture[]{west, east, bare}) {
               half.clearEarth();
               for (int x = mx - reach; x <= mx + reach; x++) {
                  for (int z = mz - reach; z <= mz + reach; z++) {
                     boolean in = tw.contains(x + 0.5, z + 0.5);
                     boolean eave = Math.hypot(x + 0.5 - tw.x(), z + 0.5 - tw.z()) <= tw.r() + 2.5;
                     for (int y = y0; y < y0 + h; y++) {
                        Material m = half.at(x, y, z);
                        boolean floor = half == bare && in && (m == Material.HOUSE_FLOOR || m == Material.FLAT_ROOF || m == Material.LANTERN_HANGING)
                           && y <= castle.shell.shaftTop(tw);
                        if (m != null && (!in && !(eave && y > castle.shell.shaftTop(tw)) || floor)) {
                           half.set(x, y, z, Material.AIR);
                        }
                     }
                  }
               }
            }

            int za = even(Math.max(4, Math.min(12, 900 / h)));
            String title = name + "  " + part + " (r " + tw.r() + ", floor y" + c.floor + ", top floor y" + castle.shell.shaftTop(tw) + ", peak y" + tw.top() + ")";
            write(BenchPicture.captioned(west.isoFine(0, Integer.MAX_VALUE, za), title + ", west half from the cut"), new File(dir, "zoom-" + part + ".png"));
            write(BenchPicture.captioned(east.isoFine(1, Integer.MAX_VALUE, za), title + ", east half from the cut"), new File(dir, "zoom-" + part + "-east.png"));
            write(BenchPicture.captioned(bare.isoFine(0, Integer.MAX_VALUE, za), title + ", west half, its floors taken off: the stair"),
               new File(dir, "zoom-" + part + "-stair.png"));
            // (The top: the top storey and what stands on the deck, a dome's whole height (0z.18's dome stair), cut through
            // the middle, both halves.)
            int ty = castle.shell.shaftTop(tw) - CastleShell.STOREY - 1;
            int th = Math.min(PolygonCastle.BUILD_TOP, castle.shell.shaftTop(tw) + 40) - ty;
            BenchPicture topWest = pic.crop(mx - reach, ty, mz - reach, reach + 1, th, 2 * reach + 1);
            BenchPicture topEast = pic.crop(mx, ty, mz - reach, reach + 1, th, 2 * reach + 1);
            topWest.clearEarth();
            topEast.clearEarth();
            int tz = even(Math.max(4, Math.min(16, 900 / th)));
            write(BenchPicture.captioned(topWest.isoFine(0, Integer.MAX_VALUE, tz), title + ", its top, west half from the cut"), new File(dir, "zoom-" + part + "-top.png"));
            write(BenchPicture.captioned(topEast.isoFine(1, Integer.MAX_VALUE, tz), title + ", its top, east half from the cut"), new File(dir, "zoom-" + part + "-top-east.png"));
            continue;
         }

         // {x0, z0, x1, z1, the floor block's y, the cut's y}
         int[] at = switch (part) {
            case "" -> null;
            case "dungeon", "cell" -> {
               CastleDungeon dg = castle.shell.dungeon;
               int[] box = !dg.any() ? null : part.equals("cell") ? dg.cellBox() : dg.box();
               yield box == null ? null : new int[]{box[0], box[1], box[2], box[3], dg.floor, dg.floor + CastleDungeon.CELL_HEIGHT};
            }
            case "lookout" -> {
               // (The first lookout tower's top: its deck, parapet, posts and roof, R2.)
               PolygonCastle.Tower look = null;
               for (PolygonCastle.Tower t : c.towers) {
                  look = look == null && t.lookout() ? t : look;
               }

               int reach = look == null ? 0 : (int)Math.ceil(look.r()) + 3;
               yield look == null ? null : new int[]{(int)Math.floor(look.x()) - reach, (int)Math.floor(look.z()) - reach, (int)Math.floor(look.x()) + reach,
                  (int)Math.floor(look.z()) + reach, look.top() - c.roofHeight(look) - 10, look.top() + 2};
            }
            case "court", "court-2", "court-3" -> {
               // (The court and its galleries, 0x.4, and the keep's bridges, 0x.8: cut three over the first floor, or the
               // second or third.)
               if (c.court == null) {
                  yield null;
               }

               int k = part.equals("court") ? 1 : part.charAt(6) - '0';
               double[] cb = Shapes.box(java.util.Arrays.asList(c.court));
               yield new int[]{(int)Math.floor(cb[0]) - 3, (int)Math.floor(cb[1]) - 3, (int)Math.ceil(cb[2]) + 3, (int)Math.ceil(cb[3]) + 3,
                  c.floor + k * PolygonCastle.STOREY - 2, c.floor + k * PolygonCastle.STOREY + 3};
            }
            case "hub" -> {
               // (The keep's first bridge to a wing's gallery, 0x.8: from the keep's middle to the gallery and 6 beyond,
               // from the court up to over it.)
               if (castle.shell.hubs.isEmpty()) {
                  yield null;
               }

               double[] hub = castle.shell.hubs.get(0);
               double ex = c.keep.x() + hub[2] * (hub[4] + 6.0);
               double ez = c.keep.z() + hub[3] * (hub[4] + 6.0);
               int y = c.floor + (int)hub[1] * PolygonCastle.STOREY;
               yield new int[]{(int)Math.floor(Math.min(c.keep.x(), ex)) - 6, (int)Math.floor(Math.min(c.keep.z(), ez)) - 6,
                  (int)Math.ceil(Math.max(c.keep.x(), ex)) + 6, (int)Math.ceil(Math.max(c.keep.z(), ez)) + 6, c.floor, y + 4};
            }
            case "main-1", "main-2", "main-3", "main-4" -> {
               // (The main wing's whole floor k from above and the sides: the royal suite on floor 2, S4e; cut 4 over.)
               int k = part.charAt(5) - '0';
               int mw = castle.shell.rooms.main;
               int[] bx = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
               double[] rc = c.reach();
               for (int x = (int)Math.floor(rc[0]); x <= (int)Math.ceil(rc[2]); x++) {
                  for (int z = (int)Math.floor(rc[1]); z <= (int)Math.ceil(rc[3]); z++) {
                     if (castle.shell.wing(x, z) == mw) {
                        bx = new int[]{Math.min(bx[0], x), Math.min(bx[1], z), Math.max(bx[2], x), Math.max(bx[3], z)};
                     }
                  }
               }

               int fy = c.floor + k * PolygonCastle.STOREY;
               yield new int[]{bx[0], bx[1], bx[2], bx[3], fy, fy + 4};
            }
            case "throne-door" -> {
               // (The main wing's court door and the passage from it to the throne hall, R2: ten round the door, cut 4 over.)
               int[] dr = castle.shell.courtDoor[castle.shell.rooms.main];
               yield dr == null ? null : new int[]{dr[0] - 10, dr[1] - 10, dr[0] + 10, dr[1] + 10, c.floor, c.floor + 4};
            }
            case "throne" -> {
               // (The two-floor throne hall's dais, its throne, the queen's seat and the canopy, S4d: seven round the throne.)
               int[] st = castle.shell.rooms.throneSeat();
               yield st == null ? null : new int[]{st[0] - 7, st[1] - 7, st[0] + 7, st[1] + 7, c.floor, c.floor + 12};
            }
            case "hall", "hall-top" -> {
               // (The entrance hall and its grand stair: from its floor, cut over the first floor; or its whole height.)
               int[] hb = castle.shell.hallBox();
               yield hb == null ? null : new int[]{hb[0], hb[1], hb[2], hb[3], c.floor, part.equals("hall") ? c.floor + PolygonCastle.STOREY - 1
                  : castle.shell.eaves(castle.shell.wing(hb[0] + 1, hb[1] + 1))};
            }
            case "keep" -> {
               // (The keep's top: its top 40, and its flag over it, PN-1.)
               PolygonCastle.Tower kp = c.keep;
               int reach = (int)Math.ceil(kp.r()) + 14;
               int low = kp.top() - 40;

               yield new int[]{(int)Math.floor(kp.x()) - reach, (int)Math.floor(kp.z()) - reach, (int)Math.floor(kp.x()) + reach, (int)Math.floor(kp.z()) + reach,
                  low, kp.top() + 12};
            }
            case "attic" -> {
               // (The first hidden attic room, PN-6: its attic floor and up, ten round its ladder; the room under it too.)
               int[] ar = castle.shell.rooms.attics.isEmpty() ? null : castle.shell.rooms.attics.get(0);
               int y = ar == null ? 0 : c.floor + (ar[1] + 1) * PolygonCastle.STOREY;
               for (int[] at2 : castle.shell.rooms.attics) {
                  lines.add(name + ": attic over wing " + at2[0] + " floor " + at2[1] + ", its ladder at x " + at2[2] + " z " + at2[3] + ", attic floor y "
                     + (c.floor + (at2[1] + 1) * PolygonCastle.STOREY) + ", " + at2[4] + " chests");
               }

               yield ar == null ? null : new int[]{ar[2] - 10, ar[3] - 10, ar[2] + 10, ar[3] + 10, y - PolygonCastle.STOREY, y + 3};
            }
            case "hidden", "hidden-up" -> {
               // (The first hidden end room, PN-6: the room under it with the ladder (or, "-up", the hidden room itself), ten round the ladder.)
               for (int[] h : part.equals("hidden") ? castle.shell.rooms.hidden : java.util.List.<int[]>of()) {
                  lines.add(name + ": hidden end room in wing " + h[0] + " floor " + h[1] + " slot " + h[2] + ", its ladder at x " + h[3] + " z " + h[4]);
               }

               int[] hr = castle.shell.rooms.hidden.isEmpty() ? null : castle.shell.rooms.hidden.get(0);
               int y = hr == null ? 0 : c.floor + (hr[1] - (part.equals("hidden") ? 1 : 0)) * PolygonCastle.STOREY;
               yield hr == null ? null : new int[]{hr[3] - 10, hr[4] - 10, hr[3] + 10, hr[4] + 10, y, y + 4};
            }
            case "attic-up" -> {
               int[] ar = castle.shell.rooms.attics.isEmpty() ? null : castle.shell.rooms.attics.get(0);
               int y = ar == null ? 0 : c.floor + (ar[1] + 1) * PolygonCastle.STOREY;
               yield ar == null ? null : new int[]{ar[2] - 10, ar[3] - 10, ar[2] + 10, ar[3] + 10, y, y + 20};
            }
            case "gatehouse" -> {
               // (The castle wall's gatehouse, PN-5: the gate on the castle's own wall line, its towers and what stands
               // either side and behind it.)
               WallLayout.Gate gh = null;
               for (WallLayout.Gate g : build.walls.gates) {
                  gh = gh == null && g.kind() == WallLayout.Kind.STONE && Shapes.edge(g.x(), g.z(), castle.line) <= 3.0 ? g : gh;
               }

               yield gh == null ? null : new int[]{(int)Math.floor(gh.x()) - 34, (int)Math.floor(gh.z()) - 34, (int)Math.floor(gh.x()) + 34,
                  (int)Math.floor(gh.z()) + 34, gh.floor() - 1, gh.floor() + 28};
            }
            case "rod" -> {
               // (The lightning rod's tower top, PN-4: its roof and the rod over it.)
               PolygonCastle.Tower rt = castle.shell.rod;
               int reach = rt == null ? 0 : (int)Math.ceil(rt.r()) + 4;
               yield rt == null ? null : new int[]{(int)Math.floor(rt.x()) - reach, (int)Math.floor(rt.z()) - reach, (int)Math.floor(rt.x()) + reach,
                  (int)Math.floor(rt.z()) + reach, rt.top() - c.roofHeight(rt) - 6, rt.top() + 9};
            }
            case "cellar", "crypt" -> {
               CastleUndercroft u = part.equals("cellar") ? castle.shell.cellar : castle.shell.crypt;
               int[] box = u.any() ? u.box() : null;
               yield box == null ? null : new int[]{box[0], box[1], box[2], box[3], u.floor, u.floor + CastleUndercroft.HEIGHT - 1};
            }
            default -> part.startsWith("garrison-") ? garrisonRoom(castle, part.substring(9)) : part.startsWith("at_") ? box(part) : room(castle.shell, part);
         };
         if (at == null) {
            if (!part.isEmpty()) {
               lines.add(name + ": no " + part + " to look at");
            }

            continue;
         }

         // (-Ps2.cutUp=3 cuts that much higher: a room's arches and ceiling, P11.)
         at[5] += Integer.getInteger("s2.cutUp", 0);
         BenchPicture zone = pic.crop(at[0] - 2, at[4] - 1, at[1] - 2, at[2] - at[0] + 5, at[5] - at[4] + 2, at[3] - at[1] + 5);
         zone.clearEarth();
         if (part.equals("gatehouse")) {
            mockLodges(zone, build, castle, System.getProperty("s2.mock", ""));
         }
         // (A hub's look: the wings taken off over the floor, the court, the keep, the galleries and the bridge left.)
         for (int x = at[0] - 2; x <= at[2] + 2 && part.equals("hub"); x++) {
            for (int z = at[1] - 2; z <= at[3] + 2; z++) {
               for (int y = c.floor + 1; y <= at[5] && castle.shell.wing(x, z) >= 0; y++) {
                  zone.set(x, y, z, Material.AIR);
               }
            }
         }
         int za = even(Math.min(16, 1800 / (4 * (zone.w + zone.d))));
         String title = name + "  " + part + " (floor y" + at[4] + ", cut y" + at[5] + ", " + zone.things.size() + " entities)";
         write(BenchPicture.captioned(zone.isoFine(front, at[5], za), title + ", from the front"), new File(dir, "zoom-" + part + ".png"));
         write(BenchPicture.captioned(zone.isoFine((front + 2) % 4, at[5], za), title + ", from the back"), new File(dir, "zoom-" + part + "-back.png"));
         write(BenchPicture.captioned(zone.planFine(at[5], at[4], Math.max(2, 1000 / (4 * Math.max(zone.w, zone.d)))), title + ", from above, north up"),
            new File(dir, "zoom-" + part + "-plan.png"));
      }

      List<String> missing = new ArrayList<>();
      for (Material m : counts.keySet()) {
         if (!BenchPicture.coloured(m, climate)) {
            missing.add(m.name());
         }
      }

      lines.add(name + ": " + c.n + "-gon " + (c.solid ? "solid" : "court") + ", " + Math.round(2 * c.radius) + " across, " + c.wings.size() + " wings, "
         + c.towers.size() + " towers, yard y" + c.base + ", floor y" + c.floor + ", eaves y" + eaves + ", top y" + c.top + " (highest block y" + highY + "), "
         + floors + " floors, roofs " + castle.shell.roofing() + ", " + counts.values().stream().mapToInt(Integer::intValue).sum() + " blocks" + (missing.isEmpty() ? "" : ", no colour for " + missing));
   }

   /**
    * The first room of a kind in the castle (its name in `CastleRooms.NAMES`, spaces as underscores, no apostrophes), the
    * lowest found first: {x0, z0, x1, z1, its floor block's y, the cut 4 over it}; null where there is none. A name ending in
    * "-up" cuts under the floor two over it instead (a two-floor room's whole height: the throne hall's).
    */
   static int[] room(CastleShell s, String part) {
      boolean up = part.endsWith("-up");
      part = up ? part.substring(0, part.length() - 3) : part;
      // (A name ending in "-vault": cut just under the ceiling, the room's vault, ribs and arches in view.)
      boolean vault = part.endsWith("-vault");
      part = vault ? part.substring(0, part.length() - 6) : part;
      int kind = -1;
      for (int k = 0; k < CastleRooms.NAMES.length; k++) {
         if (CastleRooms.NAMES[k].replace(' ', '_').replace("'", "").equals(part)) {
            kind = k;
         }
      }

      if (kind < 0) {
         return null;
      }

      PolygonCastle c = s.c;
      double[] reach = c.reach();
      int floors = 0;
      for (PolygonCastle.Wing w : c.wings) {
         floors = Math.max(floors, w.storeys());
      }

      for (int k = 0; k < floors; k++) {
         for (int i = 0; i < c.wings.size(); i++) {
            if (k >= c.wings.get(i).storeys()) {
               continue;
            }

            for (int r = 0; r < s.rooms.rooms(i, k); r++) {
               if (s.rooms.kind(i, k, r) != kind) {
                  continue;
               }

               int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
               for (int x = (int)Math.floor(reach[0]); x <= (int)Math.ceil(reach[2]); x++) {
                  for (int z = (int)Math.floor(reach[1]); z <= (int)Math.ceil(reach[3]); z++) {
                     if (s.wing(x, z) == i && s.rooms.sameRoom(i, k, (int)s.rooms.place(i, x + 0.5, z + 0.5)[2], r)) {
                        box[0] = Math.min(box[0], x);
                        box[1] = Math.min(box[1], z);
                        box[2] = Math.max(box[2], x);
                        box[3] = Math.max(box[3], z);
                     }
                  }
               }

               if (box[2] >= box[0]) {
                  int y = c.floor + k * PolygonCastle.STOREY;
                  return new int[]{box[0], box[1], box[2], box[3], y, up ? y + 2 * PolygonCastle.STOREY - 1 : vault ? y + PolygonCastle.STOREY - 1 : y + 4};
               }
            }
         }
      }

      return null;
   }

   /** The first garrison room of a kind (its name in `Castles.ROOM_NAMES`), its ground storey cut 3 over the yard (under a stable's loft): as `room`. */
   /**
    * PN-5's mock-ups (the capital gatehouse's extensions, for the user to pick from pictures): "A" two-storey lodges along
    * the curtain wall either side of the gatehouse, "B" two-storey wings off the gatehouse's back flanking the way in; each
    * with a balcony on its upper floor (a deck on corbels, a railing, a door), hipped roofs in the castle's roofing.
    */
   private static void mockLodges(BenchPicture zone, BuildPlan build, Castles castle, String mock) {
      WallLayout.Gate g = null;
      for (WallLayout.Gate o : build.walls.gates) {
         g = g == null && o.kind() == WallLayout.Kind.STONE && Shapes.edge(o.x(), o.z(), castle.line) <= 3.0 ? o : g;
      }

      if (g == null || mock.isEmpty()) {
         return;
      }

      double r = 4.0;
      for (WallLayout.Tower t : build.walls.towers) {
         r = Math.hypot(t.x() - g.x(), t.z() - g.z()) < 16.0 ? t.radius() : r;
      }

      double off = g.half() + r + 0.5;
      // The way into the castle: across the wall, toward the inside of its line.
      double nx = -g.dz();
      double nz = g.dx();
      if (!Shapes.inside(castle.line, g.x() + nx * 8.0, g.z() + nz * 8.0)) {
         nx = -nx;
         nz = -nz;
      }

      final WallLayout.Gate gate = g;
      final double ix = nx;
      final double iz = nz;
      int y0 = g.floor();
      Material roof = castle.shell == null ? Material.ROOF_DARK : castle.shell.roofing();
      for (int s : new int[]{-1, 1}) {
         // {along from, along to, across from, across to} from the gate's middle, and the balcony's face (0 along, 1 across).
         double[] box = mock.equals("A") ? new double[]{off + r + 1.0, off + r + 13.0, castle.half, castle.half + 8.0}
            : new double[]{g.half() + 1.5, off + r, r, r + 11.0};
         boolean endFace = mock.equals("B");
         int storeys = 2;
         int top = y0 + storeys * Castles.STOREY;
         java.util.function.BiFunction<Double, Double, int[]> at = (a, c) -> new int[]{(int)Math.floor(gate.x() + gate.dx() * a * s + ix * c),
            (int)Math.floor(gate.z() + gate.dz() * a * s + iz * c)};
         for (double a = box[0]; a <= box[1]; a += 0.5) {
            for (double c = box[2]; c <= box[3]; c += 0.5) {
               int[] p = at.apply(a, c);
               boolean edgeA = a < box[0] + 0.5 || a > box[1] - 0.5;
               boolean edgeC = c < box[2] + 0.5 || c > box[3] - 0.5;
               for (int y = y0; y <= top + 8; y++) {
                  zone.set(p[0], y, p[1], Material.AIR);
               }

               for (int y = y0 + 1; y <= top; y++) {
                  int up = y - y0;
                  boolean corner = edgeA && edgeC;
                  boolean floorLine = up % Castles.STOREY == 0;
                  boolean window = (edgeA || edgeC) && !corner && (up % Castles.STOREY == 2 || up % Castles.STOREY == 3)
                     && Math.floorMod((int)Math.floor(edgeA ? c : a), 3) == 1;
                  Material m = !(edgeA || edgeC) ? (floorLine ? Material.HOUSE_FLOOR : Material.AIR)
                     : corner || floorLine || up == 1 ? Material.WALL_DARK : window ? Material.WINDOW : Material.WALL;
                  zone.set(p[0], y, p[1], m);
               }

               zone.set(p[0], y0, p[1], Material.HOUSE_FLOOR);
               // A hipped roof: its course k over the eaves a ring k in from the box's edge.
               double in = Math.min(Math.min(a - box[0], box[1] - a), Math.min(c - box[2], box[3] - c));
               int k = (int)Math.floor(in) + 1;
               zone.set(p[0], top + k, p[1], k == 1 ? Material.ROOF_TRIM : roof);
            }
         }

         // The balcony: on the end face (B, toward the bailey) or the face to the court (A), over the first floor.
         double fa = endFace ? box[3] + 0.5 : (box[0] + box[1]) / 2.0;
         int deck = y0 + Castles.STOREY;
         for (int w = -2; w <= 2; w++) {
            for (int d = 1; d <= 2; d++) {
               double a = endFace ? (box[0] + box[1]) / 2.0 + w : fa + w;
               double c = endFace ? box[3] + d : box[3] + d;
               int[] p = at.apply(a, c);
               zone.set(p[0], deck, p[1], Material.HOUSE_FLOOR);
               zone.set(p[0], deck - 1, p[1], Math.abs(w) == 2 ? Material.WALL_DARK : Material.AIR);
               if (Math.abs(w) == 2 || d == 2) {
                  zone.set(p[0], deck + 1, p[1], Material.FIELD_FENCE);
               }
            }
         }

         int[] door = at.apply(endFace ? (box[0] + box[1]) / 2.0 : fa, box[3]);
         zone.set(door[0], deck + 1, door[1], Material.DOOR_LOWER);
         zone.set(door[0], deck + 2, door[1], Material.DOOR_UPPER);
      }
   }

   private static int[] garrisonRoom(Castles castle, String part) {
      // (A name ending in "-whole": the room's building whole, three blocks round it, uncut.)
      boolean whole = part.endsWith("-whole");
      String name = whole ? part.substring(0, part.length() - 6) : part;
      for (int r = 0; r < castle.rooms.size(); r++) {
         if (Castles.ROOM_NAMES[castle.rooms.get(r).kind()].equals(name)) {
            int[] box = castle.roomBox(r);
            return whole ? new int[]{box[0] - 3, box[1] - 3, box[2] + 3, box[3] + 3, castle.base, castle.base + 16}
               : new int[]{box[0], box[1], box[2], box[3], castle.base, castle.base + 3};
         }
      }

      return null;
   }

   /** A box given by its numbers, "at_x0_z0_x1_z1_floorY_cutY" (a test's report of a place to look at): as `room`. */
   private static int[] box(String part) {
      String[] v = part.substring(3).split("_");
      return v.length < 6 ? null : new int[]{Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]),
         Integer.parseInt(v[4]), Integer.parseInt(v[5])};
   }

   private static int even(int a) {
      return Math.max(2, a - a % 2);
   }

   private static void write(BufferedImage img, File f) throws IOException {
      ImageIO.write(img, "png", f);
   }
}
