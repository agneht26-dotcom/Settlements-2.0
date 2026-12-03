/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Castles v2 P10b: a castle written as a template, read back and placed where it was made gives each chunk exactly the
 * blocks, ground, things and boards the authoring code gave it (so every castle test of that code holds for the template).
 */
class CastleTemplateTest {
   /** Flat land at the plains' level, no water (P10a: no hill's fill or ramp in a template). */
   static final TerrainSource FLAT = new TerrainSource() {
      @Override
      public double height(double x, double z) {
         return 69.0;
      }

      @Override
      public int seaLevel() {
         return 63;
      }

      @Override
      public double waterSurface(double x, double z) {
         return Double.NaN;
      }
   };

   /** The ring kept round a castle's wall: its moat and the gatehouse's way out. */
   static final int RING = 10;

   static RealGround real(TerrainSource terrain) {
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

   /** A town of a tier planned on flat land with its castle's shape forced, built in a climate. */
   static BuildPlan planned(Tier tier, String shape, int seed, Style.Climate climate) {
      return planned(tier, shape, seed, climate, false);
   }

   /**
    * The same, `alone`: the town taken away round its castle (only the castle's walls, its citadel's lot and the lots wholly inside its wall; no
    * streets, roads, lanes, squares, trees or bridges), so the ring round a template holds the castle's own blocks only
    * and no stub of the town's wall, its houses or its lamps.
    */
   static BuildPlan planned(Tier tier, String shape, int seed, Style.Climate climate, boolean alone) {
      return planned(tier, shape, seed, climate, alone, null);
   }

   /**
    * The same, its castle no wider than `widest` across (null: the tier's widest; 0: a city's or capital's tight castle,
    * `PolygonCastle.TIGHT`).
    */
   static BuildPlan planned(Tier tier, String shape, int seed, Style.Climate climate, boolean alone, Integer widest) {
      PolygonCastle.SHAPE.set(shape);
      PolygonCastle.WIDEST.set(widest == null || widest == 0 ? null : widest);
      PolygonCastle.TIGHT.set(widest != null && widest == 0);
      try {
         var settled = SettlementPlanner.builtIn().plan(FLAT, 0, 0, tier, seed);
         CityPlan plan = alone ? alone(settled.blocks()) : inner(settled.blocks());
         BuildPlan build = BuildPlan.of(plan, settled.land()).withStyle(new Style(climate, 0));
         // (Its castles made while the shape and size are forced: they read the tier's widest again.)
         build.castles();
         return build;
      } finally {
         PolygonCastle.SHAPE.remove();
         PolygonCastle.WIDEST.remove();
         PolygonCastle.TIGHT.remove();
      }
   }

   private static CityPlan alone(CityPlan plan) {
      List<CityPlan.Wall> walls = new ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         if (WallLayout.castleKind(w.kind())) {
            walls.add(w);
         }
      }

      List<CityPlan.Plot> plots = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         // (Only the citadel: the town's plots inside the castle's walls, a workshop or pens on its green, are the town's,
         // never the castle's; LIST-31 1c.8, the user: "wierd fences and settlement structures inside castle walls".)
         if ("citadel".equals(p.landmark())) {
            plots.add(p);
         }
      }

      return new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), walls, List.of(), List.of(), List.of(), plan.wards(),
         plan.quarters(), plots, List.of(), List.of(), List.of());
   }

   /** The town's plan less its plots wholly inside a castle's walls but the citadel (see `alone`; LIST-31 1c.8). */
   private static CityPlan inner(CityPlan plan) {
      List<CityPlan.Plot> plots = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         boolean in = false;
         for (CityPlan.Wall w : plan.walls()) {
            boolean all = WallLayout.castleKind(w.kind()) && w.line().size() >= 3;
            for (double[] q : p.outline()) {
               all &= all && Shapes.inside(w.line(), q[0], q[1]);
            }

            in |= all;
         }

         if (!in || "citadel".equals(p.landmark())) {
            plots.add(p);
         }
      }

      return new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(), plan.roads(),
         plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /** The chunks' work over a castle's template box. */
   static List<ChunkWork> works(BuildPlan build, Castles castle) {
      double[] box = Shapes.box(castle.line);
      List<ChunkWork> works = new ArrayList<>();
      RealGround real = real(FLAT);
      for (int cx = Math.floorDiv((int)Math.floor(box[0]) - RING, 16); cx <= Math.floorDiv((int)Math.ceil(box[2]) + RING, 16); cx++) {
         for (int cz = Math.floorDiv((int)Math.floor(box[1]) - RING, 16); cz <= Math.floorDiv((int)Math.ceil(box[3]) + RING, 16); cz++) {
            works.add(build.chunk(cx, cz, real));
         }
      }

      return works;
   }

   /**
    * The chunks' work over a castle's template box with the town taken out of the ring round it: outside the castle's
    * line, a column keeps its blocks, things and boards only where the town-less build (`planned(..., true)`) builds
    * something there too (its wall's outer half, its towers, its gate), whole columns from the full build, so a tower's
    * rooms stay as the full build furnished them; the town's wall stubs, houses and lamps go (and in the columns kept, its
    * moat, dock posts, lamps and bushes where the town-less build has nothing). Its ground outside the line is the
    * town-less build's (no moat cut, no street).
    */
   static List<ChunkWork> works(BuildPlan build, BuildPlan alone, Castles castle) {
      List<ChunkWork> full = works(build, castle);
      List<ChunkWork> own = works(alone, alone.castles().get(0));
      // (And where the town's castle wall gives way to the template in the world, the full build's whole: a tower on the
      // line the town-less build has not, kept whole, not cut down the line; LIST-31 1c.12.)
      java.util.Set<Long> built = new java.util.HashSet<>(ChunkLayout.leftovers(build.walls, castle.line));
      java.util.Set<Long> at = new java.util.HashSet<>();
      for (ChunkWork w : own) {
         for (ChunkWork.Block b : w.blocks) {
            built.add(key(b.x(), b.z()));
            at.add(key3(b.x(), b.y(), b.z()));
         }
      }


      List<ChunkWork> out = new ArrayList<>();
      for (int i = 0; i < full.size(); i++) {
         ChunkWork w = full.get(i);
         ChunkWork m = new ChunkWork(w.chunkX, w.chunkZ);
         // (The ground: the full build's inside the line, the town-less build's outside it, no moat cut or street.)
         for (ChunkWork.Column c : w.columns) {
            if (Shapes.inside(castle.line, c.x() + 0.5, c.z() + 0.5)) {
               m.columns.add(c);
            }
         }

         for (ChunkWork.Column c : own.get(i).columns) {
            if (!Shapes.inside(castle.line, c.x() + 0.5, c.z() + 0.5)) {
               m.columns.add(c);
            }
         }

         for (ChunkWork.Block b : w.blocks) {
            // (In the ring, the town's moat, dock posts, street lamps and bushes go where the castle has nothing.)
            if (castles(castle, built, b.x(), b.z()) && (!TOWNS.contains(b.material()) || at.contains(key3(b.x(), b.y(), b.z()))
               || Shapes.inside(castle.line, b.x() + 0.5, b.z() + 0.5))) {
               m.blocks.add(b);
            }
         }

         // (Its beasts only its own, its stable's horses and its cats: any other is the town's, sheep or hens on a green the
         // castle stands over where the export stands it on the spot it was saved from, castle-export-places.txt.)
         for (ChunkWork.Thing t : w.things) {
            boolean beast = t.kind() == ChunkWork.Thing.ANIMAL && t.item() != ChunkWork.Thing.HORSE && t.item() != ChunkWork.Thing.CAT;
            if (castles(castle, built, t.x(), t.z()) && !beast) {
               m.things.add(t);
            }
         }

         for (ChunkWork.Board b : w.boards) {
            if (castles(castle, built, b.x(), b.z())) {
               m.boards.add(b);
            }
         }

         out.add(m);
      }

      return out;
   }

   /** The town's materials in a castle's column: its moat, dock posts, street lamps, bushes. */
   private static final java.util.EnumSet<Material> TOWNS = java.util.EnumSet.of(Material.WATER, Material.DOCK, Material.LAMP_FOOT, Material.LAMP_PILLAR,
      Material.LAMP_POST, Material.LAMP_CAP, Material.BUSH);

   /**
    * Whether a column is the castle's: one the town-less build builds on (inside its line too: the town's lots, pens and
    * workshops the full build laid on the castle's green stay out, LIST-31 1c.8, the user: "wierd fences and settlement
    * structures inside castle walls"), or one the town's castle wall gives way to it on (`ChunkLayout.leftovers`).
    */
   private static boolean castles(Castles castle, java.util.Set<Long> built, int x, int z) {
      return built.contains(key(x, z));
   }

   /**
    * Where a template placed back where it was made differs from the work it was made from (the work's own columns within
    * the template's keep): "" when none.
    */
   static String differences(CastleTemplate t, List<ChunkWork> works, int x0, int z0) {
      StringBuilder out = new StringBuilder();
      for (ChunkWork work : works) {
         ChunkWork placed = new ChunkWork(work.chunkX, work.chunkZ);
         t.place(x0, t.base, z0, 0, placed);
         Map<Long, List<String>> want = new HashMap<>();
         Map<Long, List<String>> got = new HashMap<>();
         List<String> wantRest = new ArrayList<>();
         List<String> gotRest = new ArrayList<>();
         for (ChunkWork.Column c : placed.columns) {
            got.computeIfAbsent(key(c.x(), c.z()), k -> new ArrayList<>()).add(c.toString());
         }

         for (ChunkWork.Block b : placed.blocks) {
            got.computeIfAbsent(key(b.x(), b.z()), k -> new ArrayList<>()).add(b.toString());
         }

         for (ChunkWork.Column c : work.columns) {
            if (kept(t, work, c.x(), c.z(), x0, z0)) {
               want.computeIfAbsent(key(c.x(), c.z()), k -> new ArrayList<>()).add(c.toString());
            }
         }

         for (ChunkWork.Block b : work.blocks) {
            if (kept(t, work, b.x(), b.z(), x0, z0)) {
               want.computeIfAbsent(key(b.x(), b.z()), k -> new ArrayList<>()).add(b.toString());
            }
         }

         for (ChunkWork.Thing th : work.things) {
            if (kept(t, work, th.x(), th.z(), x0, z0)) {
               wantRest.add(th.toString());
            }
         }

         for (ChunkWork.Board b : work.boards) {
            if (kept(t, work, b.x(), b.z(), x0, z0)) {
               wantRest.add(b.toString());
            }
         }

         placed.things.forEach(th -> gotRest.add(th.toString()));
         placed.boards.forEach(b -> gotRest.add(b.toString()));
         wantRest.sort(null);
         gotRest.sort(null);
         if (!want.equals(got) || !wantRest.equals(gotRest)) {
            int n = 0;
            for (Long k : want.keySet()) {
               if (!want.get(k).equals(got.get(k)) && n++ < 3) {
                  out.append(" chunk ").append(work.chunkX).append(",").append(work.chunkZ).append(" column ").append(k >> 32).append(",").append((int)(long)k)
                     .append(": ").append(want.get(k).size()).append(" made, ").append(got.get(k) == null ? 0 : got.get(k).size()).append(" placed;");
               }
            }

            if (!wantRest.equals(gotRest)) {
               out.append(" chunk ").append(work.chunkX).append(",").append(work.chunkZ).append(": things/boards ").append(wantRest.size()).append(" made, ")
                  .append(gotRest.size()).append(" placed;");
            }
         }
      }

      return out.toString();
   }

   /** Whether a column is the work's own and inside the template's keep (its wall and ring). */
   private static boolean kept(CastleTemplate t, ChunkWork work, int x, int z, int x0, int z0) {
      if (Math.floorDiv(x, 16) != work.chunkX || Math.floorDiv(z, 16) != work.chunkZ) {
         return false;
      }

      double px = x - x0 + 0.5;
      double pz = z - z0 + 0.5;
      return x - x0 >= 0 && z - z0 >= 0 && x - x0 < t.w && z - z0 < t.d
         && (Shapes.inside(t.line, px, pz) || Shapes.edge(px, pz, t.line) <= RING);
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   /** The template's corner where it was made (its wall's box less the ring). */
   static int[] corner(Castles castle) {
      double[] box = Shapes.box(castle.line);
      return new int[]{(int)Math.floor(box[0]) - RING, (int)Math.floor(box[1]) - RING};
   }

   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /**
    * P10b's turns: placed at each quarter turn, a castle keeps the same blocks of each kind, and what faces a way keeps
    * facing what it faced: a bed's foot toward its head, a door's upper half over its lower one the same way, what hangs on
    * a wall (banners, ladders, buttons, heads) with the wall behind it, a stair's step toward something one up, a painting,
    * frame or stand with a block behind it.
    */
   @Test
   void aTurnedTemplateFacesAsItWasMade() {
      BuildPlan build = planned(Tier.MARKET_TOWN, "polygon", 1, Style.Climate.TEMPERATE);
      Castles castle = build.castles().get(0);
      CastleTemplate t = CastleTemplate.of("market_town-polygon-temperate", "market_town", "polygon", Style.Climate.TEMPERATE, castle, works(build, castle), RING);
      Map<String, Integer> first = turned(t, 0);
      assertTrue(first.getOrDefault("doors whole", 0) > 10 && first.getOrDefault("bed feet before their heads", 0) > 3, "turn 0: " + first);
      for (int turn = 1; turn < 4; turn++) {
         Map<String, Integer> n = turned(t, turn);
         assertTrue(first.equals(n), "turn " + turn + " differs from turn 0: " + first + " / " + n);
      }
   }

   /**
    * A template placed turned at (0, 100, 0), counted: its blocks by material and shape, and how many of its beds, doors,
    * wall-hung blocks, stairs and things stand as they should (the same at every turn when it turns right).
    */
   static Map<String, Integer> turned(CastleTemplate t, int turn) {
      Map<Long, ChunkWork.Block> at = new HashMap<>();
      List<ChunkWork.Thing> things = new ArrayList<>();
      for (int cx = 0; cx <= (t.w(turn) - 1) / 16; cx++) {
         for (int cz = 0; cz <= (t.d(turn) - 1) / 16; cz++) {
            ChunkWork w = new ChunkWork(cx, cz);
            t.place(0, 100, 0, turn, w);
            for (ChunkWork.Block b : w.blocks) {
               at.put(key3(b.x(), b.y(), b.z()), b);
            }

            things.addAll(w.things);
         }
      }

      Map<String, Integer> n = new java.util.TreeMap<>();
      for (ChunkWork.Block b : at.values()) {
         n.merge(b.material() + "/" + b.shape(), 1, Integer::sum);
         int f = b.facing() & 3;
         if (b.facing() < 0) {
            continue;
         }

         int[] o = WAYS[f];
         ChunkWork.Block ahead = at.get(key3(b.x() + o[0], b.y(), b.z() + o[1]));
         ChunkWork.Block behind = at.get(key3(b.x() - o[0], b.y(), b.z() - o[1]));
         if (b.material() == Material.BED_FOOT) {
            n.merge("bed feet before their heads", ahead != null && ahead.material() == Material.BED_HEAD ? 1 : 0, Integer::sum);
         } else if (b.material() == Material.DOOR_LOWER) {
            ChunkWork.Block up = at.get(key3(b.x(), b.y() + 1, b.z()));
            n.merge("doors whole", up != null && up.material() == Material.DOOR_UPPER && (up.facing() & 3) == f ? 1 : 0, Integer::sum);
         } else if (b.material() == Material.WALL_BANNER || b.material() == Material.LADDER || b.material() == Material.BUTTON || b.material() == Material.WALL_HEAD) {
            n.merge(b.material() + " on a wall", behind != null && behind.material() != Material.AIR ? 1 : 0, Integer::sum);
         } else if (b.shape() == Material.Shape.STAIRS && b.facing() < 16) {
            ChunkWork.Block step = at.get(key3(b.x() + o[0], b.y() + 1, b.z() + o[1]));
            n.merge("stairs toward one up", step != null && step.material() != Material.AIR ? 1 : 0, Integer::sum);
         }
      }

      for (ChunkWork.Thing th : things) {
         if (th.facing() >= 0 && th.kind() <= ChunkWork.Thing.STAND) {
            int[] o = WAYS[th.facing() & 3];
            ChunkWork.Block behind = at.get(key3(th.x() - o[0], th.y(), th.z() - o[1]));
            n.merge("things with a block behind", behind != null && behind.material() != Material.AIR ? 1 : 0, Integer::sum);
         }
      }

      return n;
   }

   private static long key3(int x, int y, int z) {
      return ((long)x & 0x3FFFFF) << 42 | ((long)y & 0xFFFFF) << 22 | ((long)z & 0x3FFFFF);
   }

   /**
    * Every variant's template, in every climate, is in the core's resources, read once and kept (P10c's home); a city's
    * and a capital's only their hand-planned castle (B10: the old ones gone).
    */
   @Test
   void theTemplatesAreInTheResources() {
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (String v : CastleTemplate.allVariants(tier.id)) {
            for (Style.Climate climate : Style.Climate.values()) {
               String name = v + "-" + climate.name().toLowerCase();
               assertTrue(CastleTemplate.class.getResource(CastleTemplate.HOME + name + ".s2castle") != null, "no template " + name);
            }
         }
      }

      assertTrue(CastleTemplate.allVariants("market_town").size() == 6 && CastleTemplate.allVariants("town").size() == 6, "market towns' and towns' variants");
      // (Core plans every market town's and town's castle with town-square-small only, the user's pick of 2026-11-11.)
      assertTrue(!CastleTemplate.CORE || CastleTemplate.variants("market_town").equals(List.of("town-square-small"))
         && CastleTemplate.variants("town").equals(List.of("town-square-small")), "Core's town castle");
      for (String old : new String[]{"city-v1-temperate", "city-v2-small-cold", "capital-v3-medium-hot", "capital-v1-small-temperate"}) {
         assertTrue(CastleTemplate.class.getResource(CastleTemplate.HOME + old + ".s2castle") == null, "an old template still there: " + old);
      }

      CastleTemplate t = CastleTemplate.load("market_town-oblong-hot");
      assertTrue(t != null && t.w > 0 && t.d > 0 && "oblong".equals(t.shape) && t.climate == Style.Climate.HOT && CastleTemplate.load("market_town-oblong-hot") == t,
         "read once and kept");
      assertTrue(CastleTemplate.load("market_town-round-hot") == null, "none of a name not made");
   }

   @Test
   void aTemplateReadBackPlacesWhatItWasMadeFrom() throws IOException {
      for (String shape : new String[]{"oblong", "polygon"}) {
         BuildPlan build = planned(Tier.MARKET_TOWN, shape, 1, Style.Climate.HOT);
         assertTrue(!build.castles().isEmpty() && build.castles().get(0).shell != null, "a market town's " + shape + " castle on flat land");
         Castles castle = build.castles().get(0);
         assertTrue(("oblong".equals(shape)) == (castle.shell.c.stretch > 0.0), "the forced " + shape + ": stretch " + castle.shell.c.stretch);
         List<ChunkWork> works = works(build, castle);
         CastleTemplate t = CastleTemplate.of("market_town-" + shape + "-hot", "market_town", shape, Style.Climate.HOT, castle, works, RING);
         ByteArrayOutputStream bytes = new ByteArrayOutputStream();
         t.write(bytes);
         CastleTemplate back = CastleTemplate.read(new ByteArrayInputStream(bytes.toByteArray()));
         int[] c = corner(castle);
         String diff = differences(back, works, c[0], c[1]);
         assertTrue(diff.isEmpty(), shape + " (" + bytes.size() + " bytes):" + diff);
         int blocks = 0;
         for (int[] col : back.blocks) {
            blocks += col.length / 2;
         }

         assertTrue(blocks > 50_000 && !back.things.isEmpty(), shape + ": " + blocks + " blocks, " + back.things.size() + " things");
      }
   }

   /**
    * P10c3: every template's castle wall placed in the world as `CastleWalls` places it (turned to each front, moved by
    * whole blocks to an odd spot) is the template's own line turned: the same points (its gate one of them) and exactly
    * the template's turned columns inside it; every climate's template of a variant has the same line.
    */
   @Test
   void aPlacedTemplatesWallIsItsOwnLineTurned() {
      int checked = 0;
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (String v : CastleTemplate.variants(tier.id)) {
            CastleTemplate.Head h = CastleTemplate.head(v);
            assertTrue(h != null && h.wall() != null, v + ": no template, or its line reads back as no castle wall");
            for (Style.Climate climate : Style.Climate.values()) {
               CastleTemplate.Head o = CastleTemplate.headOf(v + "-" + climate.name().toLowerCase(), v);
               assertTrue(o != null && o.w() == h.w() && o.d() == h.d() && o.front() == h.front()
                  && java.util.Arrays.deepEquals(o.line().toArray(), h.line().toArray()), v + " " + climate + ": another line");
            }

            for (int front = 0; front < 4; front++) {
               CastleTemplate.Placing p = CastleTemplate.placed(h, 1037.3 + 13 * front, -2211.8 - 7 * front, front);
               List<double[]> land = List.of(new double[]{p.ox() - 500.0, p.oz() - 500.0}, new double[]{p.ox() + 900.0, p.oz() - 500.0},
                  new double[]{p.ox() + 900.0, p.oz() + 900.0}, new double[]{p.ox() - 500.0, p.oz() + 900.0});
               List<Boolean> sections = List.of(true, true, true, true);
               CityPlan.Wall old = new CityPlan.Wall("castle", land, sections, List.of(), List.of());
               CastleWalls.Drawn drawn = CastleWalls.draw(List.of(old), List.of(), old, null, p.place());
               List<double[]> line = drawn.walls().get(0).line();
               String at = v + " front " + front + " turn " + p.turn();
               assertTrue(line.size() == h.line().size(), at + ": " + line.size() + " points, the template's " + h.line().size());
               for (double[] q : h.line()) {
                  double[] t = CastleTemplate.turnedPoint(h.w(), h.d(), q[0], q[1], p.turn());
                  boolean found = false;
                  for (double[] r : line) {
                     found |= Math.abs(r[0] - p.ox() - t[0]) < 1e-6 && Math.abs(r[1] - p.oz() - t[1]) < 1e-6;
                  }

                  assertTrue(found, at + ": the template's point " + q[0] + ", " + q[1] + " is not on the placed line");
               }

               int wrong = 0;
               for (int x = 0; x < h.w(); x++) {
                  for (int z = 0; z < h.d(); z++) {
                     double[] t = CastleTemplate.turnedPoint(h.w(), h.d(), x + 0.5, z + 0.5, p.turn());
                     if (Shapes.inside(h.line(), x + 0.5, z + 0.5) != Shapes.inside(line, p.ox() + t[0], p.oz() + t[1])) {
                        wrong++;
                     }
                  }
               }

               assertTrue(wrong == 0, at + ": " + wrong + " columns inside one line and not the other");
               // (Read back from the line as the town's castle reads it: a template whose wall stands just there; seeds of one
               // size may stand a block apart in their boxes, so not always this one.)
               double[] back = PolygonCastle.ofWall(line, drawn.walls().get(0).gates().get(0));
               CastleTemplate.Placing again = CastleTemplate.placingOf(tier.id, back[1], back[2], (int)back[4], back[3], (int)back[0], back[5]);
               assertTrue(again != null && Math.abs(again.place()[0] - p.place()[0]) < 1e-4 && Math.abs(again.place()[1] - p.place()[1]) < 1e-4
                  && Math.abs(again.place()[4] - p.place()[4]) < 1e-4, at + ": read back as " + again);
               checked++;
            }
         }
      }

      System.out.println("CastleTemplateTest: " + checked + " placed template walls are their own lines turned");
   }

   /**
    * P10c3's pick: for a place as big as a template's wall, a template no bigger and within a block of it, every one of
    * that size taken by some land; a place smaller than all of them gets the smallest.
    */
   @Test
   void aPlaceGetsTheBiggestTemplateThatFits() {
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (String v : CastleTemplate.variants(tier.id)) {
            double[] wall = CastleTemplate.head(v).wall();
            java.util.Set<String> taken = new java.util.TreeSet<>();
            for (int hash = 0; hash < 60; hash++) {
               double[] place = {hash * 7.3, hash * -3.1, 0.0, 0, wall[3] + 0.01, wall[0], wall[5] == 0.0 ? 0.0 : wall[5] + 0.01};
               CastleTemplate.Placing p = CastleTemplate.placing(tier.id, place, hash);
               double[] got = CastleTemplate.head(p.variant()).wall();
               assertTrue(got[3] <= place[4] + 1e-6 && got[3] >= wall[3] - 1.0, v + ": picked " + p.variant() + " (wall " + got[3] + ")");
               taken.add(p.variant());
               // (What the town's castle reads back from the wall drawn there is this very placing.)
               double[] q = p.place();
               CastleTemplate.Placing again = CastleTemplate.placingOf(tier.id, q[0] + 1e-9, q[1] - 1e-9, (int)q[3], q[4] + 1e-9, (int)q[5], q[6]);
               assertTrue(again != null && again.variant().equals(p.variant()) && again.ox() == p.ox() && again.oz() == p.oz() && again.turn() == p.turn(),
                  v + ": placed as " + p + ", read back as " + again);
            }

            assertTrue(taken.contains(v), v + ": never picked for its own size, only " + taken);
            CastleTemplate.Placing tiny = CastleTemplate.placing(tier.id, new double[]{0.0, 0.0, 0.0, 0, 10.0, wall[0], wall[5] == 0.0 ? 0.0 : 1.0}, 0);
            assertTrue(tiny != null && CastleTemplate.variants(tier.id).contains(tiny.variant()), v + ": nothing for a tiny place");
         }
      }
   }

   /**
    * P10c4: towns planned in the world's way (`CastleWalls.PREBUILT`): each castle a template's, and on every column it owns
    * the chunks hold exactly the template's blocks, ground and things there, nothing of the town's; under its overhangs outside
    * its line (a drum's eaves) the town's own up to them, `Castles.townUnder` (0z.13).
    */
   @Test
   void inTheWorldTheCastleIsItsTemplate() {
      CastleWalls.prebuiltHere(true);
      try {
         int castles = 0;
         int columns = 0;
         for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
            for (int seed = 1; seed <= 3; seed++) {
               Style.Climate climate = Style.Climate.values()[(seed + tier.ordinal()) % 3];
               BuildPlan build = planned(tier, null, seed, climate);
               for (Castles castle : build.castles()) {
                  if (castle.building == null) {
                     continue;
                  }

                  String at = tier.id + " seed " + seed + " " + climate;
                  assertTrue(castle.template != null, at + ": no template for its castle");
                  castles++;
                  int roofs = 0;
                  for (ChunkWork work : works(build, castle)) {
                     ChunkWork laid = new ChunkWork(work.chunkX, work.chunkZ);
                     castle.template.place(castle.placing.ox(), castle.base, castle.placing.oz(), castle.placing.turn(), laid);
                     Map<String, Integer> want = new HashMap<>();
                     Map<String, Integer> got = new HashMap<>();
                     // (Its flags, banners and the lord's carpets in the settlement's one colour.)
                     int colour = Castles.colour(build.plan);
                     int lord = castle.template.lord();
                     for (ChunkWork.Block b : laid.blocks) {
                        if (castle.owns(b.x(), b.z()) && b.y() >= castle.townUnder(b.x(), b.z())) {
                           int f = b.facing();
                           int to = switch (b.material()) {
                              case FLAG_CLOTH -> colour;
                              case BANNER -> colour << 4 | (f & 15);
                              case WALL_BANNER -> colour << 2 | (f & 3);
                              case CARPET -> f == lord ? colour : f;
                              default -> f;
                           };
                           // (Its roofs in the castle's own roofing, P11.)
                           want.merge(ChunkLayout.roofed(castle, new ChunkWork.Block(b.x(), b.y(), b.z(), b.material(), b.shape(), to)).toString(), 1, Integer::sum);
                        }
                     }

                     for (ChunkWork.Block b : work.blocks) {
                        if (castle.owns(b.x(), b.z()) && b.y() >= castle.townUnder(b.x(), b.z())) {
                           got.merge(b.toString(), 1, Integer::sum);
                           roofs += b.material() == castle.roof ? 1 : 0;
                        }
                     }

                     // (1o.12: inside the castle's wall the ground is the castle's: the template's NATURAL tops are grass, and a column
                     // it lays no ground for is the yard's level, grass.)
                     java.util.Set<Long> laidAt = new java.util.HashSet<>();
                     for (ChunkWork.Column c : laid.columns) {
                        laidAt.add(((long)c.x() << 32) ^ (c.z() & 0xffffffffL));
                        if (castle.owns(c.x(), c.z()) && castle.townUnder(c.x(), c.z()) == Integer.MIN_VALUE) {
                           ChunkWork.Column w = c.top() == Material.NATURAL && Shapes.inside(castle.line, c.x() + 0.5, c.z() + 0.5)
                              ? new ChunkWork.Column(c.x(), c.z(), c.y(), Material.GRASS, c.fill()) : c;
                           want.merge(w.toString(), 1, Integer::sum);
                           columns++;
                        }
                     }

                     for (int wx = work.chunkX * 16; wx < work.chunkX * 16 + 16; wx++) {
                        for (int wz = work.chunkZ * 16; wz < work.chunkZ * 16 + 16; wz++) {
                           if (castle.owns(wx, wz) && castle.townUnder(wx, wz) == Integer.MIN_VALUE && Shapes.inside(castle.line, wx + 0.5, wz + 0.5)
                              && !laidAt.contains(((long)wx << 32) ^ (wz & 0xffffffffL))) {
                              want.merge(new ChunkWork.Column(wx, wz, castle.base + castle.template.yard(), Material.GRASS, false).toString(), 1, Integer::sum);
                           }
                        }
                     }

                     for (ChunkWork.Column c : work.columns) {
                        if (castle.owns(c.x(), c.z()) && castle.townUnder(c.x(), c.z()) == Integer.MIN_VALUE) {
                           got.merge(c.toString(), 1, Integer::sum);
                        }
                     }

                     for (ChunkWork.Thing t : laid.things) {
                        if (castle.owns(t.x(), t.z()) && t.y() >= castle.townUnder(t.x(), t.z())) {
                           want.merge(t.toString(), 1, Integer::sum);
                        }
                     }

                     for (ChunkWork.Thing t : work.things) {
                        if (castle.owns(t.x(), t.z()) && t.y() >= castle.townUnder(t.x(), t.z())) {
                           got.merge(t.toString(), 1, Integer::sum);
                        }
                     }

                     assertTrue(want.equals(got), at + " chunk " + work.chunkX + ", " + work.chunkZ + ": not the template's ("
                        + want.size() + " kinds wanted, " + got.size() + " laid)");
                  }

                  // (Roofed in its own roofing, whichever its template was made with: P3's picks, P11.)
                  assertTrue(roofs > 1000, at + ": roofed " + roofs + " blocks in its own " + castle.roof);
               }
            }
         }

         assertTrue(castles >= 8, "only " + castles + " castles planned");
         System.out.println("CastleTemplateTest: " + castles + " castles in the world are their templates (" + columns + " owned columns)");
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   /**
    * The user's "one flag colour": in a settlement every flag and banner (the castle template's, the town's, its houses')
    * is the settlement's one colour, the castle's lord colour too; the maypole's ribbons alone keep theirs.
    */
   @Test
   void aSettlementFliesOneColour() {
      CastleWalls.prebuiltHere(true);
      try {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CAPITAL}) {
            BuildPlan build = planned(tier, null, 2, Style.Climate.TEMPERATE);
            int colour = Castles.colour(build.plan);
            java.util.Set<Integer> seen = new java.util.TreeSet<>();
            int flags = 0;
            for (Castles castle : build.castles()) {
               assertTrue(castle.colour == colour, tier + ": the lord's colour " + castle.colour + ", the settlement's " + colour);
               for (ChunkWork work : works(build, castle)) {
                  for (ChunkWork.Block b : work.blocks) {
                     int c = switch (b.material()) {
                        case FLAG_CLOTH -> b.facing();
                        case BANNER -> b.facing() >> 4;
                        case WALL_BANNER -> b.facing() >> 2;
                        default -> -1;
                     };
                     if (c >= 0) {
                        seen.add(c);
                        flags++;
                     }
                  }
               }
            }

            assertTrue(flags > 20 && seen.equals(java.util.Set.of(colour)), tier + ": " + flags + " flags and banners in colours " + seen + ", the settlement's " + colour);
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }
}
