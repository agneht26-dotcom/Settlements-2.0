/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;

/**
 * The castle's walls drawn round its building (the user, 2026-10-19: "can u not make it so the castle walls generate in
 * the shape of the castles building inside, but bigger?", their picture 4; `docs/CASTLES.md` steps B3 and P2). On the
 * land the planner grew for the castle (the citadel's patches, step B2), the polygon castle is fitted first (a pentagon,
 * a capital's a hexagon: `PolygonCastle`); the castle's wall is the same polygon grown out by the bailey ("as much as it
 * needs for wall side structures like stables, and the ramp ... so probably more than 30"), towers at its corners and
 * along its sides, its gate in the middle of the front side, facing the town. The rest of the land is the open castle green. The town's wall, where it ran along
 * the old castle line, runs out to the new wall instead (the user's answer: the castle stays part of the town's
 * defences), and the street that reached the old castle gate goes on across the green to the new one.
 */
public final class CastleWalls {
   private CastleWalls() {
   }

   /** From the building's footprint out to the wall's line (blocks): the wall buildings, a way round, the towers' reach. */
   public static final double BAILEY = 34.0;

   /**
    * The bailey by tier: a city's and a capital's BAILEY (the user: "more than 30"); a town's 20 and a market town's 16,
    * their castles smaller on land not grown for them.
    */
   public static double bailey(String tier) {
      return switch (tier) {
         case "town" -> 20.0;
         case "market_town" -> 16.0;
         default -> BAILEY;
      };
   }
   /** The least green kept between the wall's line and the edge of the castle's land. */
   public static final double RIM = 4.0;
   /**
    * Towers along the wall no farther apart than this (blocks): a corner tower and one or two along each side between
    * (the user's PN-2, 2026-10-27, "the walls around the castles have too many towers, reduce the amount": at 32 a
    * capital's wall had 28, a city's 23, a town's 13).
    */
   static final double TOWER_STEP = 56.0;
   /** No tower along the front side within this of the gate (the gatehouse's reach). */
   static final double GATE_CLEAR = 16.0;
   /**
    * The wall's line has a point at least this often (a tower's point one of them): the wall is built or left open (at a
    * river, GalleryTest) a stretch between two points at a time, so the stretches stay as short as when every point had
    * its tower.
    */
   static final double LINE_STEP = 32.0;
   /**
    * Within this of the old castle line an unbuilt stretch of another wall counts as left to it (the castle's line is its
    * built line, set back from the plan's in places: at 2 a stretch was missed, and the town wall ran out from the wrong
    * end, across the castle gate).
    */
   static final double ALONG = 6.0;

   /**
    * The world's switch (Castles v2 P10c1, `docs/CASTLES-PREBUILT-PLAN.md`): on, the castles are the prebuilt templates
    * (`CastleTemplate`), their wall's line the template's; off (the default), the authoring code plans them, as the tests,
    * the workbench and the export do. Set once by the game before any town is planned; a test that turns it on puts it back.
    */
   public static volatile boolean PREBUILT = false;
   /**
    * A test's own setting of PREBUILT, for its thread only (the tests run 14 classes side by side in one JVM since
    * 2026-11-09: a class turning it on must not turn it on under another's feet); null: PREBUILT.
    */
   private static final ThreadLocal<Boolean> PREBUILT_HERE = new ThreadLocal<>();

   /** Whether the castles are the prebuilt templates here: this thread's own setting (a test's), else PREBUILT. */
   public static boolean prebuilt() {
      Boolean here = PREBUILT_HERE.get();
      return here != null ? here : PREBUILT;
   }

   /** Sets PREBUILT for this thread only (a test's: `prebuiltHere(true)`, then `prebuiltHere(false)` in its finally). */
   public static void prebuiltHere(boolean on) {
      PREBUILT_HERE.set(on);
   }

   /**
    * The world's castles switch (the config's settlements.castles, the user's pick of 2026-11-19 "Castles on/off"): off,
    * no town, city or capital has a castle (its draw still made, so the rest of each plan stays as it was). Set by the
    * game from the world's saved atlas before any town is planned (Atlas.Options.castles).
    */
   public static volatile boolean CASTLES = true;
   /** A test's own setting of CASTLES, for its thread only; null: CASTLES. */
   private static final ThreadLocal<Boolean> CASTLES_HERE = new ThreadLocal<>();

   /** Whether the towns have their castles here: this thread's own setting (a test's), else CASTLES. */
   public static boolean castles() {
      Boolean here = CASTLES_HERE.get();
      return here != null ? here : CASTLES;
   }

   /** Sets CASTLES for this thread only (a test's: `castlesHere(false)`, then `castlesHere(null)` in its finally). */
   public static void castlesHere(Boolean on) {
      if (on == null) {
         CASTLES_HERE.remove();
      } else {
         CASTLES_HERE.set(on);
      }
   }

   /** Whether this thread has one of the planners' test hooks set (PlanCache then makes its own plans). */
   static boolean hooked() {
      return KEEP_PLACE.get() != null || AIM_OLD_GATE.get() != null || PROBE.get() != null || TRACE.get() != null || TRACE_STREETS.get() != null
         || PolygonCastle.SHAPE.get() != null || PolygonCastle.WIDEST.get() != null || PolygonCastle.TIGHT.get() != null || CastleTemplate.SHORT.get() != null
         || Castles.EXPORT_COLOUR.get() != null || WallLayout.SPURS.get() != null;
   }

   /**
    * The walls and the streets, the castle's drawn round its building; unchanged where there is none. `main`: the castle's
    * way out of its gate and the main street on from it (`mainStreet`), the houses kept off them; null where there is none.
    */
   public record Drawn(List<CityPlan.Wall> walls, List<List<double[]>> streets, List<double[]> main) {
      public Drawn(List<CityPlan.Wall> walls, List<List<double[]>> streets) {
         this(walls, streets, null);
      }
   }

   /**
    * The polygon castle's place on the castle's land (its old wall's line): {x, z, the building's circumradius, the front's
    * way} (PolygonCastle.fit: a bailey and a rim in from the land's line), its front toward the old gate; null where the
    * tier has none or none fits.
    */
   public static double[] footprint(List<double[]> land, String tier, double[] gate, java.util.function.BiPredicate<Double, Double> wet) {
      List<double[]> all = footprints(land, tier, gate, wet);
      return all.isEmpty() ? null : all.get(0);
   }

   /**
    * The castle's places to try in turn (`footprint`'s first): an oblong, then a square (P9's rectangles, each only where
    * the land runs on before its gate), then the pentagon (or the tier's own polygon); the last one taken whatever.
    */
   static List<double[]> footprints(List<double[]> land, String tier, double[] gate, java.util.function.BiPredicate<Double, Double> wet) {
      List<double[]> all = new ArrayList<>();
      int n = PolygonCastle.sides(tier, land);
      if (n == 0) {
         return all;
      }

      // (A square or an oblong with no land before its gate, its way out against the land's edge, the next instead; a
      // forced shape (the workbench's) that alone.)
      boolean forced = PolygonCastle.SHAPE.get() != null;
      if (n == 4 && PolygonCastle.oblong(tier, land)) {
         double[] fo = fitted(land, tier, 4, gate, wet, PolygonCastle.OBLONG);
         if (fo != null && (forced || PolygonCastle.clearBefore(land, 4, fo[0], fo[1], fo[4], (int)fo[3]))) {
            all.add(fo);
         }

         if (forced) {
            return all;
         }
      }

      if (n == 4) {
         double[] f4 = fitted(land, tier, 4, gate, wet, 0.0);
         boolean clear = f4 != null && (forced || PolygonCastle.clearBefore(land, 4, f4[0], f4[1], f4[4], (int)f4[3]));
         if (clear) {
            all.add(f4);
         }

         if (forced) {
            return all;
         }

         // (Core's one town castle, town-square-small (the user's pick of 2026-11-12, "adjust the walls so the towns square
         // small ... will fit"): where the biggest square left no green before its gate, a square of that template's own wall
         // where the land runs on before it; never the pentagon, which Core has no template for (its place took none: a castle
         // wall with no castle building, market towns COAST 3, HILLS 3 and LAKESIDE 2 in the castle probe). None here: the
         // land is grown over the town till one fits (`places`).)
         if (PolygonCastle.coreSquare(tier)) {
            if (!clear) {
               double[] fs = templateSquare(land, tier, gate, wet);
               if (TRACE.get() != null) {
                  trace("footprints: the biggest square " + (f4 == null ? "none" : "with no green before its gate") + "; the template's square "
                     + (fs == null ? "none" : String.format("at %.0f %.0f front %d", fs[0], fs[1], (int)fs[3])));
               }

               if (fs != null) {
                  all.add(fs);
               }
            }

            return all;
         }

         n = 5;
      }

      double[] f = fitted(land, tier, n, gate, wet, 0.0);
      if (f != null) {
         all.add(f);
      }

      return all;
   }

   /**
    * The castle of n sides fitted on the land: {x, z, the building's circumradius, the front's way, the wall's, n, an oblong's
    * stretch}, or null; `oblong` > 0 an oblong's, its stretch that share of the building's half depth (P9).
    */
   private static double[] fitted(List<double[]> land, String tier, int n, double[] gate, java.util.function.BiPredicate<Double, Double> wet, double oblong) {
      // The biggest wall that fits (no wider than the widest castle and its full bailey), then the building inside it by the
      // bailey rule.
      double full = bailey(tier);
      double[] f = PolygonCastle.fit(land, n, full, RIM, PolygonCastle.widest(tier), gate, wet, oblong);
      if (f == null) {
         return null;
      }

      double wall = f[2] + full / Math.cos(Math.PI / n);
      // (The export's tight city or capital: its wall where the tightest land puts it, 100 across inside the least bailey.)
      if (Boolean.TRUE.equals(PolygonCastle.TIGHT.get()) && city(tier)) {
         wall = Math.min(wall, LEAST_WIDTH / PolygonCastle.extent(n, 1.0) + LEAST_BAILEY / Math.cos(Math.PI / n));
      }

      double r = buildingRadius(tier, n, wall);
      return r < PolygonCastle.LEAST ? null : new double[]{f[0], f[1], r, f[3], wall, n, oblong * r * Math.cos(Math.PI / n)};
   }

   /**
    * A square of the tier's square template's own wall (`CastleTemplate.leastWall`, Core's town-square-small) on the land, a
    * rim in and off the water, its front toward `gate` and the land running on before it (`clearBefore`): the deepest such
    * middle (every 2 blocks), as `footprints`' {x, z, the building's circumradius, the front's way, the wall's, 4, 0}; null
    * where none stands.
    */
   static double[] templateSquare(List<double[]> land, String tier, double[] gate, java.util.function.BiPredicate<Double, Double> wet) {
      double least = CastleTemplate.leastWall(tier, 4);
      if (Double.isNaN(least)) {
         return null;
      }

      double wall = least + 0.5;
      double cos = Math.cos(Math.PI / 4);
      double[] box = Shapes.box(land);
      List<double[]> cands = new ArrayList<>();
      for (double x = Math.floor(box[0]); x <= box[2]; x += 2.0) {
         for (double z = Math.floor(box[1]); z <= box[3]; z += 2.0) {
            if (Shapes.inside(land, x, z)) {
               double bound = (Shapes.edge(x, z, land) - RIM) / cos;
               if (bound >= wall) {
                  cands.add(new double[]{x, z, bound});
               }
            }
         }
      }

      cands.sort((p, q) -> Double.compare(q[2], p[2]));
      for (double[] c : cands) {
         int front = gate == null ? 2 : Castles.way(gate[0] - c[0], gate[1] - c[1]);
         if (PolygonCastle.clearBefore(land, 4, c[0], c[1], wall, front) && PolygonCastle.fits(land, 4, c[0], c[1], wall, front, RIM, wet, 0.0)) {
            return new double[]{c[0], c[1], buildingRadius(tier, 4, wall), front, wall, 4, 0.0};
         }
      }

      return null;
   }

   /** The narrowest bailey of a city's or capital's castle (the user's ~21:00: narrower so the castle reaches 100 across). */
   static final double LEAST_BAILEY = 16.0;
   /** The least width of a city's or capital's castle (the user: "the castle should be atleast, 100x100 blocks"). */
   static final double LEAST_WIDTH = 100.0;

   private static boolean city(String tier) {
      return "city".equals(tier) || "capital".equals(tier);
   }

   /**
    * The building's circumradius inside a castle wall of circumradius `wall`: the full bailey where there is room; in a
    * city's or capital's narrower (down to LEAST_BAILEY) where the full one would leave the castle under 100 across; no
    * wider than the tier's widest.
    */
   public static double buildingRadius(String tier, int n, double wall) {
      double cos = Math.cos(Math.PI / n);
      double widest = PolygonCastle.widest(tier) / PolygonCastle.extent(n, 1.0);
      double full = wall - bailey(tier) / cos;
      if (!city(tier) || PolygonCastle.extent(n, full) >= LEAST_WIDTH) {
         return Math.min(full, widest);
      }

      double hundred = LEAST_WIDTH / PolygonCastle.extent(n, 1.0);
      return Math.min(Math.max(full, Math.min(hundred, wall - LEAST_BAILEY / cos)), widest);
   }

   /** Whether a wall's line is one drawn round a polygon castle. */
   static boolean drawn(List<double[]> line, double[] gate) {
      return PolygonCastle.ofWall(line, gate) != null;
   }

   /**
    * The same, and in the world the castle's road on into the town as its main street (`mainStreet`); `landmark` says
    * where a landmark's plot is (a church, a hall, a well: the street ends before one).
    */
   public static Drawn draw(List<CityPlan.Wall> walls, List<List<double[]>> streets, String tier, double[] middle, java.util.function.BiPredicate<Double, Double> wet,
      java.util.function.BiPredicate<Double, Double> built, java.util.function.BiPredicate<Double, Double> landmark) {
      Drawn d = draw(walls, streets, tier, middle, wet, built);
      return prebuilt() ? mainStreet(d, wet, built, landmark) : d;
   }

   /** How far the castle's main street runs through the houses at most (blocks). */
   static final double MAIN_MAX = 128.0;
   /** The houses kept this far off the main street's line (its paving's half, ChunkLayout.STREET_HALF, and 1.5). */
   static final double MAIN_CLEAR = ChunkLayout.STREET_HALF + 1.5;
   /** And this far off the way's line up to the castle (its cells reach 5 either side, Forecourt.WAY_LOW, and 2). */
   static final double WAY_CLEAR = 7.0;
   /** The way's stretch of `main` ends this far before the first houses on its line (its clearing reaches a block past). */
   static final double WAY_SHORT = WAY_CLEAR - 1.0;

   /**
    * The castle's road on into the town as its main street (the user's 31st list, 1c.18, "structures right next to or
    * infront of the road from the castle, it should become the main road", pick "Becomes the main street": the castle's
    * road runs on from the castle green into the town as its main street, joining the main roads; houses face it, none
    * on it or across its end). Straight on from the gate along the castle's front: across the green and the street
    * before it to the first houses on its line (within APPROACH_MAX and a little), then a street through them to the
    * open street past them (three blocks clear of plots), the plots on it cleared (`clearedPlots`). A landmark's plot on
    * the line ends it before its front (the castle's road then leads up to the church or the hall); water, a wall, or no
    * street within MAIN_MAX leave none. The houses are kept off the way itself in any case (one stood on its edge).
    */
   static Drawn mainStreet(Drawn d, java.util.function.BiPredicate<Double, Double> wet, java.util.function.BiPredicate<Double, Double> built,
      java.util.function.BiPredicate<Double, Double> landmark) {
      CityPlan.Wall castle = null;
      List<List<double[]>> walls = new ArrayList<>();
      for (CityPlan.Wall w : d.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3 && !w.gates().isEmpty()) {
            castle = w;
         } else if (w.line().size() >= 2) {
            walls.add(w.line());
         }
      }

      double[] f = castle == null ? null : PolygonCastle.ofWall(castle.line(), castle.gates().get(0));
      if (f == null) {
         return d;
      }

      double[] g = castle.gates().get(0);
      int[] u = WAY_STEPS[(int)f[4]];
      double s2 = 4.0;
      while (s2 <= GroundPlan.APPROACH_MAX + 16.0 && !across(built, g, u, s2)) {
         s2 += 1.0;
      }

      if (s2 > GroundPlan.APPROACH_MAX + 16.0) {
         return new Drawn(d.walls(), d.streets(), List.of(g, at(g, u, GroundPlan.APPROACH_MAX)));
      }

      double[] short_ = at(g, u, Math.max(4.0, s2 - WAY_SHORT));
      List<double[]> way = List.of(g, short_);
      int free = 0;
      for (double s = s2; s <= s2 + MAIN_MAX; s += 1.0) {
         double end = Double.NaN;
         if (across(landmark, g, u, s)) {
            // (Up to a landmark's front: none if it stands right at the houses' edge.)
            if (s - s2 < 4.0) {
               return new Drawn(d.walls(), d.streets(), way);
            }

            end = s - 1.0;
         } else if (!across(built, g, u, s)) {
            free++;
            end = free >= 3 ? s - free + 2.0 : Double.NaN;
         } else {
            free = 0;
         }

         // (Across its whole width: off the water, the walls and the castle.)
         for (double a = -MAIN_CLEAR; a <= MAIN_CLEAR && Double.isNaN(end); a += 1.0) {
            double qx = g[0] + u[0] * s - u[1] * a;
            double qz = g[1] + u[1] * s + u[0] * a;
            boolean wall = false;
            for (List<double[]> w : walls) {
               wall |= Shapes.polyline(qx, qz, w) < 3.0;
            }

            if (wall || wet.test(qx, qz) || Shapes.inside(castle.line(), qx, qz)) {
               return new Drawn(d.walls(), d.streets(), way);
            }
         }

         if (!Double.isNaN(end)) {
            List<List<double[]>> st = new ArrayList<>(d.streets());
            st.add(List.of(at(g, u, s2 - 2.0), at(g, u, end)));
            return new Drawn(d.walls(), st, List.of(g, short_, at(g, u, end)));
         }
      }

      return new Drawn(d.walls(), d.streets(), way);
   }

   /** The point `s` out from `g` along `u`. */
   private static double[] at(double[] g, int[] u, double s) {
      return new double[]{g[0] + u[0] * s, g[1] + u[1] * s};
   }

   /** Whether `on` holds anywhere across a street's paving `s` out from `g` along `u`. */
   private static boolean across(java.util.function.BiPredicate<Double, Double> on, double[] g, int[] u, double s) {
      for (double a = -ChunkLayout.STREET_HALF; a <= ChunkLayout.STREET_HALF; a += 1.0) {
         if (on.test(g[0] + u[0] * s - u[1] * a, g[1] + u[1] * s + u[0] * a)) {
            return true;
         }
      }

      return false;
   }

   /** Whether (x, z) is on `main` (`mainStreet`'s): its first stretch the way (WAY_CLEAR), the rest the street (MAIN_CLEAR). */
   static boolean onMain(List<double[]> main, double x, double z) {
      for (int i = 0; i + 1 < main.size(); i++) {
         if (Shapes.segment(x, z, main.get(i), main.get(i + 1)) <= (i == 0 ? WAY_CLEAR : MAIN_CLEAR)) {
            return true;
         }
      }

      return false;
   }

   /** The walls and streets with the castle's wall drawn round its polygon castle, off the water (`wet`). */
   public static Drawn draw(List<CityPlan.Wall> walls, List<List<double[]>> streets, String tier, double[] middle, java.util.function.BiPredicate<Double, Double> wet,
      java.util.function.BiPredicate<Double, Double> built) {
      CityPlan.Wall castle = null;
      for (CityPlan.Wall w : walls) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            castle = w;
         }
      }

      // (The gate toward the old castle gate, where the town's main street reached the castle, but where that side looks
      // away from the town's middle (more than FACING off it): then toward the middle (the user's 28th list, 0z.14, pick
      // "Gate faces the town"). The street from the old gate runs on across the green to the new one.)
      double[] old = castle == null || castle.gates().isEmpty() ? null : castle.gates().get(0);
      double[] aim = old != null ? old : middle != null ? middle : new double[]{0.0, 0.0};
      if (old != null && middle != null && !Boolean.TRUE.equals(AIM_OLD_GATE.get())) {
         double[] c = Shapes.centre(castle.line());
         int[] side = WAY_STEPS[Castles.way(old[0] - c[0], old[1] - c[1])];
         double off = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, (side[0] * (middle[0] - c[0]) + side[1] * (middle[1] - c[1]))
            / Math.max(1e-6, Fast.hypot(middle[0] - c[0], middle[1] - c[1]))))));
         aim = off > FACING ? middle : old;
      }
      Places first = places(castle, tier, aim, wet);
      // (A city's or capital's castle whose own template cannot stand on its land (a lake or creeks across it, its great
      // castle wanting ~200 blocks dry): a town's castle there, or failing that a market town's (the user's pick of
      // 2026-11-05, "A town's castle there"; capital 2 of the smoke world). CastleTemplate.placingOf reads it back so.)
      if (prebuilt() && city(tier) && castle != null && first.all().isEmpty()) {
         String smaller = standsOn(castle, "town", aim, wet) ? "town" : "market_town";
         SMALLER.set(smaller);
         return draw(walls, streets, smaller, middle, wet, built);
      }
      TRACE_STREETS.set(TRACE.get() != null ? streets : null);
      if (TRACE.get() != null) {
         trace("draw: places " + first.all().size() + ", aim " + java.util.Arrays.toString(aim) + ", middle " + java.util.Arrays.toString(middle));
      }
      List<double[]> all = first.all();

      // (The template export: the castle on the very place its template was saved from, so a re-export changes what was
      // changed in the building and not its size, its front or its rooms when the sample town round it has changed: the
      // castle's own choices go by its wall to the last digit and by its blocks' places.)
      boolean kept = !prebuilt() && KEEP_PLACE.get() != null && castle != null;
      if (kept) {
         all = List.of(KEEP_PLACE.get().clone());
      }

      if (all.isEmpty()) {
         if (TRACE.get() != null && castle != null) {
            trace(landMap(castle.line(), walls, wet, middle, tier));
         }

         first.mark();
         return new Drawn(walls, streets);
      }

      // (The town's wall "in the ring" (the user's pick for 1b.6, 2026-11-04: the castle's back walls the town's, its
      // front half and gate inside the town): of the places whose way out the town's wall leaves clear and that open
      // inside the town's wall, in the world the one with the shortest runs out from the town's wall to the castle (the
      // plan castles, the templates' source, the first: their shapes in `footprints`' order, oblongs among them); the gate
      // aimed as above first, then (in the world) at the town's middle.)
      if (PolygonCastle.SHAPE.get() == null) {
         List<java.util.function.Supplier<Places>> tries = new ArrayList<>();
         Places aimed = new Places(all, first.overhang(), first.grownBy());
         tries.add(() -> aimed);
         if (prebuilt() && !kept && middle != null && aim != middle) {
            CityPlan.Wall land = castle;
            tries.add(() -> places(land, tier, middle, wet));
         }

         // (Then the other ways the gate may face (a template turns by quarters only): a gate aimed at the town's middle
         // from beside the town looked past it, out over the castle's land, where no join of the town's wall could take
         // it in (1b.6, 20 of 80 in CastleTownMap). Tried only where none of the places above opens inside the town.)
         int turned = tries.size();
         if (!kept) {
            CityPlan.Wall land = castle;
            double[] c = Shapes.centre(castle.line());
            int way = Castles.way(aim[0] - c[0], aim[1] - c[1]);
            for (int k = 1; k < 4; k++) {
               int[] s = WAY_STEPS[(way + k) % 4];
               double[] far = {c[0] + s[0] * FAR_AIM, c[1] + s[1] * FAR_AIM};
               tries.add(() -> places(land, tier, far, wet));
            }
         }

         int crossed = crossings(walls);
         // (Each try's places worked out once, when first needed.)
         List<Places> made = new ArrayList<>();
         for (int ti = 0; ti < tries.size(); ti++) {
            made.add(null);
         }

         // (The plan castles take their shapes in `footprints`' order whichever way the gate faces (an oblong, a square,
         // then the pentagon: P9's "rectangular, completely straight castles" for towns), the aimed way first; the world's
         // by tries as before, the shortest arms in the first try with any.)
         for (int rank = prebuilt() ? -1 : 0; rank < (prebuilt() ? 0 : 3); rank++) {
            for (int ti = 0; ti < tries.size(); ti++) {
               if (made.get(ti) == null) {
                  made.set(ti, tries.get(ti).get());
               }

               Places t = made.get(ti);
               Drawn best = null;
               double least = Double.MAX_VALUE;
               for (double[] f : t.all()) {
                  if (rank >= 0 && (f[6] > 0.0 ? 0 : (int)f[5] == 4 ? 1 : 2) != rank) {
                     continue;
                  }

                  // (A turned place whose gate looks out past the town's wall, as the ring leaves it, is skipped before it is
                  // drawn; the aimed ones are drawn as before.)
                  if (ti >= turned && !looksIn(walls, castle.line(), f)) {
                     if (TRACE.get() != null) {
                        trace(String.format("place %.0f %.0f r%.0f front %d n %d: looks out past the town's wall", f[0], f[1], f[2], (int)f[3], (int)f[5]));
                     }
                     continue;
                  }

                  // (Core's town castle: a place whose gate, seen from its own middle, looks away from the town's middle is
                  // skipped. A square turns by quarters, and the gate aimed at the old one from where it stands could face
                  // past the town: market town HILLS 2's faced east of a town lying to its south.)
                  if (PolygonCastle.coreSquare(tier) && middle != null && awayFrom(f, middle)) {
                     if (TRACE.get() != null) {
                        trace(String.format("place %.0f %.0f r%.0f front %d n %d: its gate looks away from the town's middle", f[0], f[1], f[2], (int)f[3], (int)f[5]));
                     }
                     continue;
                  }

                  Drawn d = draw(walls, streets, castle, old, f, built, true);
                  if (TRACE.get() != null) {
                     trace(String.format("place %.0f %.0f r%.0f front %d n %d: approach clear %b, opens inside %b, crossings %s, arms %.0f", f[0], f[1], f[2],
                        (int)f[3], (int)f[5], approachClear(d, castle), opensInside(d), crossings(d.walls()) + "/" + crossed, arms(d)));
                  }
                  if (approachClear(d, castle) && opensInside(d) && crossings(d.walls()) <= crossed) {
                     if (!prebuilt()) {
                        t.mark();
                        return d;
                     }

                     double arms = arms(d);
                     if (arms < least) {
                        least = arms;
                        best = d;
                     }
                  }
               }

               if (best != null) {
                  t.mark();
                  return best;
               }
            }
         }

         // (Where no place opens inside the town with its wall in the ring: the town's wall taken all the way round the
         // castle, so the whole castle stands inside it (`enclose`), in the world only. The user's pick for Q-B
         // (2026-11-05, "Castle wholly inside the town wall"): capital MOUNTAIN_VALLEY 1 in CastleTownMap, where the
         // town's wall met the castle's land at a corner right on the gate's line, so no run out could leave it.)
         if (prebuilt() && !kept) {
            for (double[] f : first.all()) {
               Drawn d = draw(walls, streets, castle, old, f, built, true, true, wet);
               if (d == null) {
                  if (TRACE.get() != null) {
                     trace(String.format("enclose %.0f %.0f r%.0f front %d n %d: no way round", f[0], f[1], f[2], (int)f[3], (int)f[5]));
                  }

                  continue;
               }

               if (TRACE.get() != null) {
                  trace(String.format("enclose %.0f %.0f r%.0f front %d n %d: approach clear %b, opens inside %b, crossings %s", f[0], f[1], f[2], (int)f[3],
                     (int)f[5], approachClear(d, castle), opensInside(d), crossings(d.walls()) + "/" + crossed));
               }

               if (approachClear(d, castle) && opensInside(d) && crossings(d.walls()) <= crossed) {
                  first.mark();
                  return d;
               }
            }
         }
      }

      // (Else the first whose way out is clear with the wall joined as before (rerouted to the corners of a rectangle's
      // long front, a run of it crossed before an oblong's gate). The last taken whatever.)
      first.mark();
      for (int i = 0; i < all.size(); i++) {
         Drawn d = draw(walls, streets, castle, old, all.get(i), built, false);
         if (i == all.size() - 1 || PolygonCastle.SHAPE.get() != null || approachClear(d, castle)) {
            return d;
         }
      }

      return new Drawn(walls, streets);
   }

   /** Whether the gate of the castle at place f, seen from its own middle, looks away from `middle` (more than a right angle off). */
   static boolean awayFrom(double[] f, double[] middle) {
      int[] w = WAY_STEPS[Math.floorMod((int)f[3], 4)];
      double dx = middle[0] - f[0];
      double dz = middle[1] - f[1];
      return w[0] * dx + w[1] * dz < 0.0;
   }

   /** How far off an aim for one way of the gate stands (blocks): every place's front then faces that way. */
   static final double FAR_AIM = 100000.0;

   /**
    * Whether the gate of the castle at place f looks into the town, as far as the town's outer walls show it: its line
    * straight out crosses an odd number of times what is left of them once the ring takes the stretch along the castle's
    * land (`reroute`'s, whose runs out to the castle keep off that line, `reaches`); true where the town has no outer
    * wall. Where it crosses an even number, no join of the ring takes the gate in (the advisor's count, 1b.6).
    */
   static boolean looksIn(List<CityPlan.Wall> walls, List<double[]> land, double[] f) {
      int n = (int)f[5];
      double[][] wc = PolygonCastle.corners(n, f[0], f[1], f[4], (int)f[3], f[6]);
      double[] fr = frame(wc);
      boolean walled = false;
      for (CityPlan.Wall w : walls) {
         if (!"outer".equals(w.kind()) || w.line().size() < 3) {
            continue;
         }

         walled = true;
         List<double[]> line = w.line();
         int m = line.size();
         int hits = 0;
         for (int i = 0; i < m; i++) {
            double[] p = line.get(i);
            double[] q = line.get((i + 1) % m);
            boolean along = i < w.sections().size() && !w.sections().get(i) && Shapes.edge(p[0], p[1], land) < ALONG
               && Shapes.edge(q[0], q[1], land) < ALONG && Shapes.edge((p[0] + q[0]) / 2.0, (p[1] + q[1]) / 2.0, land) < ALONG;
            hits += !along && acrossWay(fr, p, q) ? 1 : 0;
         }

         if (hits % 2 == 1) {
            return true;
         }
      }

      return !walled;
   }

   /**
    * A castle's places for one aim of its gate: `footprints`', and in the world the templates' (P10c3: each place's line
    * the template's for it, turned and moved there; the places a template fits first, in their order (P10c5), those it
    * overhangs only where none fits); `overhang` how far the best overhanging one does (NaN where one fits), `grownBy`
    * how far the land was grown for one to fit.
    */
   record Places(List<double[]> all, double overhang, int grownBy) {
      /** Its fit told: CastleTemplate.SHORT, and the benches' PROBE. */
      void mark() {
         if (!prebuilt()) {
            return;
         }

         if (!Double.isNaN(this.overhang)) {
            CastleTemplate.SHORT.set(this.overhang);
         } else {
            CastleTemplate.SHORT.remove();
         }

         if (PROBE.get() != null) {
            PROBE.get()[0] = this.grownBy;
            PROBE.get()[1] = Double.isNaN(this.overhang) ? 0 : 1;
         }
      }
   }

   private static Places places(CityPlan.Wall castle, String tier, double[] aim, java.util.function.BiPredicate<Double, Double> wet) {
      List<double[]> all = castle == null ? new ArrayList<>() : footprints(castle.line(), tier, aim, wet);
      if (!prebuilt()) {
         return new Places(all, Double.NaN, 0);
      }

      List<double[]> fitting = new ArrayList<>();
      List<double[]> over = new ArrayList<>();
      double overhang = Double.MAX_VALUE;
      for (double[] f : all) {
         CastleTemplate.Placing p = CastleTemplate.placing(tier, f, PolygonCastle.landHash(castle.line()));
         if (p != null) {
            (p.place()[4] <= f[4] + 1e-6 ? fitting : over).add(p.place());
            overhang = Math.min(overhang, p.place()[4] - f[4]);
         }
      }

      // (None fits: the castle's land grown out over the town, off the water, until one does (the user's pick "P10 no
      // template fits": houses may go); the houses it then stands on are cleared, `clearedPlots`. Also where no place
      // was found at all: a coast town's castle land too narrow for any shape kept its bare wall with no castle in it,
      // 0x.11, town COAST 3 in the probe.)
      int grownBy = 0;
      for (double by = 4.0; castle != null && fitting.isEmpty() && by <= GROW_MOST; by += 4.0) {
         List<double[]> land = grown(castle.line(), by);
         for (double[] f : footprints(land, tier, aim, wet)) {
            CastleTemplate.Placing p = CastleTemplate.placing(tier, f, PolygonCastle.landHash(castle.line()));
            if (p != null && p.place()[4] <= f[4] + 1e-6) {
               fitting.add(p.place());
            }
         }
         grownBy = fitting.isEmpty() ? 0 : (int)by;
      }

      boolean overhangs = fitting.isEmpty() && !over.isEmpty();
      if (TRACE.get() != null && castle != null) {
         trace(String.format("places for aim %.0f %.0f: %d on the land (%s), %d fit, %d overhang, grown by %d", aim[0], aim[1], all.size(),
            landTold(castle.line(), wet), fitting.size(), over.size(), grownBy));
         if (all.isEmpty()) {
            // (What the tier's least template needs against the biggest dry wall on the land, and on it grown by GROW_MOST.)
            int sides = PolygonCastle.sides(tier, castle.line());
            double[] dry = PolygonCastle.fit(castle.line(), sides, 0.0, RIM, 100000, aim, wet, 0.0);
            double[] grownDry = PolygonCastle.fit(grown(castle.line(), GROW_MOST), sides, 0.0, RIM, 100000, aim, wet, 0.0);
            trace(String.format("the least %s template of %d sides needs a wall circumradius %.0f; the biggest dry wall on the land %s, on it grown by %.0f %s",
               tier, sides, CastleTemplate.leastWall(tier, sides), dry == null ? "none" : String.format("%.0f at %.0f %.0f", dry[2], dry[0], dry[1]), GROW_MOST,
               grownDry == null ? "none" : String.format("%.0f at %.0f %.0f", grownDry[2], grownDry[0], grownDry[1])));
         }
      }

      return new Places(fitting.isEmpty() ? over : fitting, overhangs ? overhang : Double.NaN, grownBy);
   }

   /**
    * How many times the town's walls cross themselves: a run out round the castle may add none (one doubling back over the
    * town's wall closed the gate's forecourt off from the town, market town RIVER 2 in CastleTownMap).
    */
   static int crossings(List<CityPlan.Wall> walls) {
      int n = 0;
      for (CityPlan.Wall w : walls) {
         if ("castle".equals(w.kind())) {
            continue;
         }

         List<double[]> l = w.line();
         int m = l.size();
         for (int a = 0; a < m; a++) {
            for (int b = a + 2; b < m; b++) {
               if (a == 0 && b == m - 1) {
                  continue;
               }

               if (crosses(l.get(a), l.get((a + 1) % m), l.get(b), l.get((b + 1) % m))) {
                  n++;
               }
            }
         }
      }

      return n;
   }

   /** The length of the town's walls' runs out to the castle: their stretches with one end on the castle wall's line. */
   static double arms(Drawn d) {
      List<double[]> line = null;
      for (CityPlan.Wall w : d.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            line = w.line();
         }
      }

      double sum = 0.0;
      for (CityPlan.Wall w : d.walls()) {
         if (line == null || "castle".equals(w.kind())) {
            continue;
         }

         List<double[]> l = w.line();
         for (int k = 0; k < l.size(); k++) {
            double[] a = l.get(k);
            double[] b = l.get((k + 1) % l.size());
            if (Shapes.edge(a[0], a[1], line) < 1.5 != Shapes.edge(b[0], b[1], line) < 1.5) {
               sum += Fast.hypot(b[0] - a[0], b[1] - a[1]);
            }
         }
      }

      return sum;
   }

   /**
    * The template export's: true, the castle fitted toward the old castle gate, as the saved templates were made before
    * 0z.14 (the world's toward the town's middle; a template is placed by quarter turns, so its own fit need not change).
    */
   static final ThreadLocal<Boolean> AIM_OLD_GATE = new ThreadLocal<>();

   /**
    * For the benches (CastleTownMap), where set: the last castle's {its land grown by (blocks) for a template to fit, 1
    * where a template overhangs its land (none fits), the town's plots cleared for it}.
    */
   static final ThreadLocal<int[]> PROBE = new ThreadLocal<>();

   /** For the benches, where set: why each place was or was not taken. */
   static final ThreadLocal<StringBuilder> TRACE = new ThreadLocal<>();
   /** The town's streets while a castle's places are traced (`ring`'s line tells how far out its gate's line meets one). */
   private static final ThreadLocal<List<List<double[]>>> TRACE_STREETS = new ThreadLocal<>();

   private static void trace(String s) {
      if (TRACE.get() != null) {
         TRACE.get().append(s).append('\n');
      }
   }

   /**
    * The mod's (Q-E's "missing castle", 2026-11-05): this thread's castle trace started, the next plans' castles traced into
    * it (a town planned again where its castle came out with no building, the trace written beside the log).
    */
   public static void traceStart() {
      TRACE.set(new StringBuilder());
   }

   /** The tier whose castle this thread's last city or capital took, its own not standing on its land (null none). */
   private static final ThreadLocal<String> SMALLER = new ThreadLocal<>();

   /** The mod's (for its log): the tier whose castle the city or capital drawn last on this thread took, null none. */
   public static String smaller() {
      String s = SMALLER.get();
      SMALLER.remove();
      return s;
   }

   /** A line for this thread's castle trace, where one is kept (the town plan's: how its citadel was chosen). */
   public static void note(String s) {
      trace(s);
   }

   /** The mod's: this thread's castle trace ended, what it held. */
   public static String traceEnd() {
      StringBuilder sb = TRACE.get();
      TRACE.remove();
      TRACE_STREETS.remove();
      SMALLER.remove();
      return sb == null ? "" : sb.toString();
   }

   /**
    * The castle's land drawn for a trace, a character every 4 blocks (north up): # its dry land, ~ its water, o the town's
    * outer wall, , water outside it, . dry land outside it, M the town's middle; with the least wall a castle needs there.
    */
   private static String landMap(List<double[]> land, List<CityPlan.Wall> walls, java.util.function.BiPredicate<Double, Double> wet, double[] middle,
      String tier) {
      int n = PolygonCastle.sides(tier, land);
      double cos = Math.cos(Math.PI / Math.max(3, n));
      StringBuilder sb = new StringBuilder(String.format("land map (every 4 blocks, north up), %d sides, the least wall's circumradius %.0f (its ground "
         + "inside every 4 and its line off the water, %.0f in from the land's edge):%n", n, PolygonCastle.LEAST + bailey(tier) / cos, RIM));
      double[] box = Shapes.box(land);
      double margin = 32.0;
      for (double z = Math.floor(box[1]) - margin; z <= box[3] + margin; z += 4.0) {
         sb.append(String.format("%6.0f ", z));
         for (double x = Math.floor(box[0]) - margin; x <= box[2] + margin; x += 4.0) {
            boolean w = wet != null && wet.test(x, z);
            char c = Shapes.inside(land, x, z) ? w ? '~' : '#' : w ? ',' : '.';
            for (CityPlan.Wall o : walls) {
               if ("outer".equals(o.kind()) && o.line().size() >= 3 && Shapes.edge(x, z, o.line()) < 2.0) {
                  c = 'o';
               }
            }

            if (middle != null && Math.abs(x - middle[0]) < 2.0 && Math.abs(z - middle[1]) < 2.0) {
               c = 'M';
            }

            sb.append(c);
         }

         sb.append('\n');
      }

      return sb.append(String.format("x from %.0f, every 4%n", Math.floor(box[0]) - margin)).toString();
   }

   /** The castle's land told for a trace: its points, its box, its area and how much of it is water (sampled every 2). */
   private static String landTold(List<double[]> land, java.util.function.BiPredicate<Double, Double> wet) {
      double[] box = Shapes.box(land);
      int in = 0;
      int water = 0;
      double deepest = 0.0;
      for (double x = Math.floor(box[0]); x <= box[2]; x += 2.0) {
         for (double z = Math.floor(box[1]); z <= box[3]; z += 2.0) {
            if (Shapes.inside(land, x, z)) {
               in++;
               water += wet != null && wet.test(x, z) ? 1 : 0;
               deepest = Math.max(deepest, Shapes.edge(x, z, land));
            }
         }
      }

      return String.format("%d points, box %.0f %.0f to %.0f %.0f, %d blocks, %d%% water, deepest %.0f in from its edge", land.size(), box[0], box[1],
         box[2], box[3], in * 4, in == 0 ? 0 : water * 100 / in, deepest);
   }

   /**
    * The template export's: the place its castle was saved from ({x, z, r, front, wall, n, stretch}, `footprints`'s), null
    * for the planner's own fit (the sample town has changed since, its castle land with it; the templates stay as tested).
    */
   static final ThreadLocal<double[]> KEEP_PLACE = new ThreadLocal<>();

   /** The most the side of the old castle gate may look off the town's middle for the castle's gate to stay on it (degrees). */
   static final double FACING = 50.0;

   /** The four ways' steps (Castles.way: 0 north, 1 east, 2 south, 3 west). */
   private static final int[][] WAY_STEPS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /**
    * The town planner's (Q-E, the user's pick of 2026-11-05 "Move it to dry ground"): whether a castle can stand on this
    * castle wall's land, off the water: the places `draw` tries first are not none (in the world a template that fits or
    * overhangs, the land grown to GROW_MOST); true where the tier has no castle.
    */
   public static boolean standsOn(CityPlan.Wall castle, String tier, double[] aim, java.util.function.BiPredicate<Double, Double> wet) {
      return PolygonCastle.sides(tier) == 0 || castle.line().size() < 3 || !places(castle, tier, aim, wet).all().isEmpty();
   }

   /** How far out before the castle's gate the street from the old gate turns in to it (blocks). */
   static final double LINK_OUT = 12.0;

   /** The most a castle's land is grown over the town where no template fits it (blocks). */
   static final double GROW_MOST = 24.0;

   /** A closed polygon grown out by `by` blocks (each corner along its edges' outward normals, mitred, the mitre held to 2x). */
   static List<double[]> grown(List<double[]> poly, double by) {
      double sign = area(poly) > 0.0 ? 1.0 : -1.0;
      int m = poly.size();
      List<double[]> out = new ArrayList<>();
      for (int i = 0; i < m; i++) {
         double[] p = poly.get((i + m - 1) % m);
         double[] q = poly.get(i);
         double[] r = poly.get((i + 1) % m);
         double[] n1 = normal(p, q, sign);
         double[] n2 = normal(q, r, sign);
         double nx = n1[0] + n2[0];
         double nz = n1[1] + n2[1];
         double len = Fast.hypot(nx, nz);
         if (len < 1e-9) {
            out.add(new double[]{q[0] + n1[0] * by, q[1] + n1[1] * by});
            continue;
         }

         double cos = Math.max(0.5, (nx * n1[0] + nz * n1[1]) / len);
         out.add(new double[]{q[0] + nx / len * by / cos, q[1] + nz / len * by / cos});
      }

      return out;
   }

   /** The outward unit normal of edge a-b of a polygon wound `sign` (area's sign). */
   private static double[] normal(double[] a, double[] b, double sign) {
      double dx = b[0] - a[0];
      double dz = b[1] - a[1];
      double len = Math.max(1e-9, Fast.hypot(dx, dz));
      return new double[]{dz / len * sign, -dx / len * sign};
   }

   /**
    * The town's plots without those a castle in the world stands across (P10c5, the user's "houses moved or removed"): a plot
    * not wholly inside a castle wall's line that reaches inside it, within 3 blocks of it, or onto a column its template's
    * blocks stand on in any climate (its gate's apron and bridge, P10c7); never the citadel's own lot, the castle's land.
    * Unchanged off the world's way.
    */
   public static List<CityPlan.Plot> clearedPlots(List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, String tier) {
      return clearedPlots(plots, walls, List.of(), tier);
   }

   /**
    * The same, and the plots the street on to a castle's gate crosses (a street ending at its gate) cleared too (0z.14:
    * the gate turned toward the town may leave no way to it but across the houses or gardens past the castle's green).
    */
   public static List<CityPlan.Plot> clearedPlots(List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, List<List<double[]>> streets, String tier) {
      return clearedPlots(plots, walls, streets, null, tier);
   }

   /**
    * The same, and the plots on the castle's way (WAY_CLEAR either side of its line) and on its main street (MAIN_CLEAR),
    * `main` as `mainStreet` drew them (null: none; 1c.18).
    */
   public static List<CityPlan.Plot> clearedPlots(List<CityPlan.Plot> plots, List<CityPlan.Wall> walls, List<List<double[]>> streets, List<double[]> main,
      String tier) {
      if (!prebuilt()) {
         return plots;
      }

      List<List<double[]>> links = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         if ("castle".equals(w.kind()) && !w.gates().isEmpty()) {
            double[] g = w.gates().get(0);
            for (List<double[]> st : streets) {
               double[] e = st.get(st.size() - 1);
               if (st.size() >= 2 && Fast.hypot(e[0] - g[0], e[1] - g[1]) < 1.0) {
                  links.add(st);
               }
            }
         }
      }

      // (Each castle wall's template, read back as the town's castle will: its blocks may stand out past the line, its
      // gate's apron and bridge.)
      List<CityPlan.Wall> castles = new ArrayList<>();
      List<CastleTemplate.Placing> placings = new ArrayList<>();
      for (CityPlan.Wall w : walls) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            double[] d = w.gates().isEmpty() ? null : PolygonCastle.ofWall(w.line(), w.gates().get(0));
            castles.add(w);
            placings.add(d == null ? null : CastleTemplate.placingOf(tier, d[1], d[2], (int)d[4], d[3], (int)d[0], d[5]));
         }
      }

      List<CityPlan.Plot> out = new ArrayList<>();
      for (CityPlan.Plot plot : plots) {
         boolean keep = true;
         for (int k = 0; k < castles.size() && keep && !plot.outline().isEmpty() && !"citadel".equals(plot.landmark()); k++) {
            List<double[]> line = castles.get(k).line();
            CastleTemplate.Placing p = placings.get(k);
            boolean all = true;
            boolean near = false;
            for (double[] q : plot.outline()) {
               boolean in = Shapes.inside(line, q[0], q[1]);
               all &= in;
               near |= in || Shapes.edge(q[0], q[1], line) < 3.0;
            }

            // (Any of its columns under the template's blocks.)
            double[] box = Shapes.box(plot.outline());
            for (int x = (int)Math.floor(box[0]); x <= box[2] && !near && p != null; x++) {
               for (int z = (int)Math.floor(box[1]); z <= box[3] && !near; z++) {
                  near = Shapes.inside(plot.outline(), x + 0.5, z + 0.5) && CastleTemplate.covers(p, x, z);
               }
            }

            keep = all || !near;
         }

         // (Not across the street on to the castle's gate: by a block either side of its line.)
         for (int k = 0; k < links.size() && keep && !plot.outline().isEmpty() && !"citadel".equals(plot.landmark()); k++) {
            double[] box = Shapes.box(plot.outline());
            for (int x = (int)Math.floor(box[0]); x <= box[2] && keep; x++) {
               for (int z = (int)Math.floor(box[1]); z <= box[3] && keep; z++) {
                  keep = !Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || Shapes.polyline(x + 0.5, z + 0.5, links.get(k)) > 1.5;
               }
            }
         }

         // (Nor on the castle's way, nor on its main street, 1c.18.)
         if (keep && main != null && !plot.outline().isEmpty() && !"citadel".equals(plot.landmark())) {
            double[] box = Shapes.box(plot.outline());
            for (int x = (int)Math.floor(box[0]); x <= box[2] && keep; x++) {
               for (int z = (int)Math.floor(box[1]); z <= box[3] && keep; z++) {
                  keep = !Shapes.inside(plot.outline(), x + 0.5, z + 0.5) || !onMain(main, x + 0.5, z + 0.5);
               }
            }
         }

         if (keep) {
            out.add(plot);
         }
      }

      if (PROBE.get() != null) {
         PROBE.get()[2] = plots.size() - out.size();
      }

      return out;
   }

   /** How far out before a castle's gate, and how far either side of its way out, no other wall may stand (the grand stair
    * and the cart ramp beside it, down a slope, run on up to about 30). */
   static final double APPROACH_LONG = 40.0;
   static final double APPROACH_WIDE = 8.0;

   /** Whether no wall but the castle's stands in the approach before its gate (APPROACH_LONG out, APPROACH_WIDE aside). */
   private static boolean approachClear(Drawn d, CityPlan.Wall old) {
      CityPlan.Wall castle = null;
      for (CityPlan.Wall w : d.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            castle = w;
         }
      }

      if (castle == null || castle.gates().isEmpty()) {
         return true;
      }

      double[] g = castle.gates().get(0);
      double[] c = Shapes.centre(castle.line());
      double len = Fast.hypot(g[0] - c[0], g[1] - c[1]);
      double ox = (g[0] - c[0]) / len;
      double oz = (g[1] - c[1]) / len;
      for (CityPlan.Wall w : d.walls()) {
         if (w == castle) {
            continue;
         }

         List<double[]> line = w.line();
         for (int i = 0; i < line.size() && i < w.sections().size(); i++) {
            if (!w.sections().get(i)) {
               continue;
            }

            double[] p = line.get(i);
            double[] q = line.get((i + 1) % line.size());
            int steps = Math.max(1, (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1])));
            for (int k = 0; k <= steps; k++) {
               double x = p[0] + (q[0] - p[0]) * k / steps - g[0];
               double z = p[1] + (q[1] - p[1]) * k / steps - g[1];
               double out = x * ox + z * oz;
               double side = Math.abs(-x * oz + z * ox);
               if (out >= 0.0 && out <= APPROACH_LONG && side <= APPROACH_WIDE) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** How far out before a castle's gate its way out is looked at, inside the town's wall or not (blocks). */
   static final double WAY_OUT = 5.0;

   /**
    * Whether the castle's gate opens inside the town: its way out (WAY_OUT before the gate) inside an outer wall's line;
    * true where the town has no outer wall. The user's 30th list, 1b.6: 26 of 80 castles' gates opened outside the
    * town's wall, with no way in from the town.
    */
   static boolean opensInside(Drawn d) {
      CityPlan.Wall castle = null;
      for (CityPlan.Wall w : d.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            castle = w;
         }
      }

      if (castle == null || castle.gates().isEmpty()) {
         return true;
      }

      double[] g = castle.gates().get(0);
      double[] c = Shapes.centre(castle.line());
      double len = Math.max(1e-6, Fast.hypot(g[0] - c[0], g[1] - c[1]));
      double x = g[0] + (g[0] - c[0]) / len * WAY_OUT;
      double z = g[1] + (g[1] - c[1]) / len * WAY_OUT;
      boolean walled = false;
      for (CityPlan.Wall w : d.walls()) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3) {
            walled = true;
            if (Shapes.inside(w.line(), x, z)) {
               return true;
            }
         }
      }

      return !walled;
   }

   /** The walls and streets with the castle's wall drawn round the polygon castle of one place (`footprints`'). */
   static Drawn draw(List<CityPlan.Wall> walls, List<List<double[]>> streets, CityPlan.Wall castle, double[] old, double[] f) {
      return draw(walls, streets, castle, old, f, null, true);
   }

   /**
    * The same, the street from the old gate kept off the town's plots where `built` (null: none) says one is; `ring`: the
    * town's wall joined "in the ring" (`ring`) where it can be, else as before (`path`).
    */
   static Drawn draw(List<CityPlan.Wall> walls, List<List<double[]>> streets, CityPlan.Wall castle, double[] old, double[] f,
      java.util.function.BiPredicate<Double, Double> built, boolean ring) {
      return draw(walls, streets, castle, old, f, built, ring, false, null);
   }

   /** The same, the town's outer wall taken all the way round the castle where `enclose` can (`enclose`), off the water. */
   static Drawn draw(List<CityPlan.Wall> walls, List<List<double[]>> streets, CityPlan.Wall castle, double[] old, double[] f,
      java.util.function.BiPredicate<Double, Double> built, boolean ring, boolean enclose, java.util.function.BiPredicate<Double, Double> wet) {
      List<double[]> land = castle.line();
      int n = (int)f[5];
      double[][] wc = PolygonCastle.corners(n, f[0], f[1], f[4], (int)f[3], f[6]);
      // The gate in the middle of the front side (from the last corner to the first).
      double[] gate = PolygonCastle.mid(wc[n - 1], wc[0]);
      // The line round the corners, the tower points along each side, the gate a corner of it too; wound as the old line.
      List<double[]> line = new ArrayList<>();
      List<double[]> towers = new ArrayList<>();
      for (int k = 0; k < n; k++) {
         double[] a = wc[k];
         double[] e = wc[(k + 1) % n];
         double len = Fast.hypot(e[0] - a[0], e[1] - a[1]);
         // (The line's points where every one had its tower, at LINE_STEP; the towers on those nearest an even spacing at
         // TOWER_STEP, PN-2.)
         int lineSteps = Math.max(1, (int)Math.ceil(len / LINE_STEP));
         int steps = Math.max(1, (int)Math.ceil(len / TOWER_STEP));
         java.util.Set<Integer> towered = new java.util.HashSet<>();
         for (int j = 1; j < steps; j++) {
            towered.add((int)Math.round((double)j / steps * lineSteps));
         }

         boolean front = k == n - 1;
         List<double[]> run = new ArrayList<>();
         run.add(a);
         towers.add(a);
         for (int s = 1; s < lineSteps; s++) {
            double t = (double)s / lineSteps;
            double[] p = {a[0] + (e[0] - a[0]) * t, a[1] + (e[1] - a[1]) * t};
            // (No point within a gatehouse's reach of the gate.)
            if (front && Fast.hypot(p[0] - gate[0], p[1] - gate[1]) < GATE_CLEAR) {
               continue;
            }

            run.add(p);
            if (towered.contains(s)) {
               towers.add(p);
            }
         }

         if (front) {
            run.add(gate);
         }

         run.sort(java.util.Comparator.comparingDouble(p -> Fast.hypot(p[0] - a[0], p[1] - a[1])));

         line.addAll(run);
      }

      if (area(line) * area(land) < 0.0) {
         java.util.Collections.reverse(line);
      }

      List<Boolean> sections = new ArrayList<>();
      for (int i = 0; i < line.size(); i++) {
         sections.add(true);
      }

      List<CityPlan.Wall> out = new ArrayList<>();
      boolean enclosed = false;
      for (CityPlan.Wall w : walls) {
         if (w == castle) {
            out.add(new CityPlan.Wall("castle", line, sections, towers, List.of(gate)));
            continue;
         }

         // (Enclosing: null where the town's outer wall cannot go round the castle; none at all where no outer wall
         // touched its land.)
         CityPlan.Wall r = reroute(w, land, wc, ring, streets, walls, enclose, wet);
         if (r == null) {
            return null;
         }

         enclosed |= r != w && "outer".equals(w.kind());
         out.add(cut(r, line));
      }

      if (enclose && !enclosed) {
         return null;
      }

      // The street on from the old gate to the new one, across the green (0z.14, the gate turned toward the town): straight
      // where that keeps out of the castle, else by a point out before the gate (it comes in square to it), else round the
      // front corner nearer the old gate too; the way with the fewest blocks inside the castle wall, off the castle's land
      // or on the town's plots (its houses), the simpler where they tie.
      List<List<double[]>> st = new ArrayList<>(streets);
      if (old != null) {
         double ox = gate[0] - f[0];
         double oz = gate[1] - f[1];
         double len = Math.max(1e-6, Fast.hypot(ox, oz));
         double[] c = Fast.hypot(wc[0][0] - old[0], wc[0][1] - old[1]) < Fast.hypot(wc[n - 1][0] - old[0], wc[n - 1][1] - old[1]) ? wc[0] : wc[n - 1];
         double cx = c[0] - f[0];
         double cz = c[1] - f[1];
         double cl = Math.max(1e-6, Fast.hypot(cx, cz));
         List<List<double[]>> ways = new ArrayList<>();
         ways.add(List.of(old, gate));
         for (double by : new double[]{LINK_OUT, 8.0, 5.0}) {
            double[] before = out(land, gate, ox / len, oz / len, by);
            ways.add(List.of(old, before, gate));
            ways.add(List.of(old, out(land, c, cx / cl, cz / cl, by), before, gate));
            // (Or square across the green: along one way, then the other, to the point before the gate.)
            ways.add(List.of(old, new double[]{before[0], old[1]}, before, gate));
            ways.add(List.of(old, new double[]{old[0], before[1]}, before, gate));
         }

         List<double[]> best = ways.get(0);
         int least = Integer.MAX_VALUE;
         for (List<double[]> w : ways) {
            int bad = astray(w, line, land, gate, built);
            if (bad < least) {
               least = bad;
               best = w;
            }
         }

         st.add(best);
      }

      return new Drawn(out, st);
   }

   /**
    * A point out from `p` along the way (ux, uz), `most` blocks or less: the farthest that stays on the castle's land
    * (the green, not the town's houses past it); `p` itself where none does.
    */
   private static double[] out(List<double[]> land, double[] p, double ux, double uz, double most) {
      for (double by = most; by >= 2.0; by -= 1.0) {
         double[] q = {p[0] + ux * by, p[1] + uz * by};
         if (Shapes.inside(land, q[0], q[1])) {
            return q;
         }
      }

      return p;
   }

   /** The point of the stretch a-b nearest p. */
   private static double[] closest(double[] p, double[] a, double[] b) {
      double ex = b[0] - a[0];
      double ez = b[1] - a[1];
      double ll = ex * ex + ez * ez;
      double t = ll < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p[0] - a[0]) * ex + (p[1] - a[1]) * ez) / ll));
      return new double[]{a[0] + ex * t, a[1] + ez * t};
   }

   /**
    * How many of a street's blocks (sampled about every block) go astray: inside the castle wall's line (but by its gate)
    * or off the castle's land (none: not asked), or on a plot of the town's (`built`, null for none).
    */
   private static int astray(List<double[]> way, List<double[]> line, List<double[]> land, double[] gate, java.util.function.BiPredicate<Double, Double> built) {
      int bad = 0;
      for (int k = 0; k + 1 < way.size(); k++) {
         double[] a = way.get(k);
         double[] b = way.get(k + 1);
         int steps = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
         for (int i = 0; i <= steps; i++) {
            double t = (double)i / steps;
            double x = a[0] + (b[0] - a[0]) * t;
            double z = a[1] + (b[1] - a[1]) * t;
            boolean in = Fast.hypot(x - gate[0], z - gate[1]) > 2.0 && Shapes.inside(line, x, z);
            bad += in || !land.isEmpty() && !Shapes.inside(land, x, z) || built != null && built.test(x, z) ? 1 : 0;
         }
      }

      return bad;
   }

   /**
    * A wall with whatever of it runs inside the castle wall left unbuilt (the user's 26th list, 0x.13: "there are walls
    * going through castles", a town wall and its towers across a castle's yard at -1497 177 1305; on coasts the town's
    * outer and ring walls crossed the new castle line): each stretch split where it crosses the castle's line, the pieces
    * inside it left to the castle's own wall, its towers and gates inside dropped.
    */
   static CityPlan.Wall cut(CityPlan.Wall w, List<double[]> castle) {
      List<double[]> line = w.line();
      int m = line.size();
      if (m < 2) {
         return w;
      }

      List<double[]> out = new ArrayList<>();
      List<Boolean> built = new ArrayList<>();
      boolean changed = false;
      for (int i = 0; i < m; i++) {
         double[] p = line.get(i);
         double[] q = line.get((i + 1) % m);
         boolean section = i < w.sections().size() && w.sections().get(i);
         // Where the stretch crosses the castle's line, in order along it.
         List<Double> ts = new ArrayList<>();
         ts.add(0.0);
         for (int k = 0; k < castle.size(); k++) {
            double t = cross(p, q, castle.get(k), castle.get((k + 1) % castle.size()));
            if (t > 1e-6 && t < 1.0 - 1e-6) {
               ts.add(t);
            }
         }

         ts.add(1.0);
         ts.sort(null);
         for (int j = 0; j + 1 < ts.size(); j++) {
            double a = ts.get(j);
            double b = ts.get(j + 1);
            if (b - a < 1e-6) {
               continue;
            }

            double mx = p[0] + (q[0] - p[0]) * (a + b) / 2.0;
            double mz = p[1] + (q[1] - p[1]) * (a + b) / 2.0;
            boolean inside = Shapes.inside(castle, mx, mz) && Shapes.edge(mx, mz, castle) > 0.5;
            out.add(j == 0 ? p : new double[]{p[0] + (q[0] - p[0]) * a, p[1] + (q[1] - p[1]) * a});
            built.add(section && !inside);
            changed |= section && inside || j > 0;
         }
      }

      if (!changed) {
         return w;
      }

      List<double[]> towers = new ArrayList<>();
      for (double[] t : w.towers()) {
         if (!(Shapes.inside(castle, t[0], t[1]) && Shapes.edge(t[0], t[1], castle) > 2.0)) {
            towers.add(t);
         }
      }

      List<double[]> gates = new ArrayList<>();
      for (double[] g : w.gates()) {
         if (!(Shapes.inside(castle, g[0], g[1]) && Shapes.edge(g[0], g[1], castle) > 2.0)) {
            gates.add(g);
         }
      }

      return new CityPlan.Wall(w.kind(), out, built, towers, gates);
   }

   /** Where along p to q (0 to 1) the stretch crosses the segment a to b, or NaN. */
   static double cross(double[] p, double[] q, double[] a, double[] b) {
      double rx = q[0] - p[0];
      double rz = q[1] - p[1];
      double sx = b[0] - a[0];
      double sz = b[1] - a[1];
      double den = rx * sz - rz * sx;
      if (Math.abs(den) < 1e-9) {
         return Double.NaN;
      }

      double t = ((a[0] - p[0]) * sz - (a[1] - p[1]) * sx) / den;
      double u = ((a[0] - p[0]) * rz - (a[1] - p[1]) * rx) / den;
      return u >= 0.0 && u <= 1.0 ? t : Double.NaN;
   }

   /**
    * A wall that left a stretch to the old castle line: that stretch replaced by a run out to the new castle wall, along
    * its town-facing side (left to it) and back; unchanged where it shares nothing with the old line.
    */
   /** The longest stretch of a town wall between two runs along the old castle line that joins them into one (blocks). */
   static final double STUB = 8.0;

   static CityPlan.Wall reroute(CityPlan.Wall w, List<double[]> land, double[][] wc) {
      return reroute(w, land, wc, false, List.of(), List.of());
   }

   /** A stretch of a town's wall this short between two runs along the old castle line (no gate on it) joins them (blocks). */
   static final double MERGE = 20.0;
   /** The longest unbuilt stretch of a town's wall between two such runs that joins them, its points at most GAP_NEAR off the castle's land (blocks). */
   static final double GAP_MERGE = 120.0;
   static final double GAP_NEAR = 24.0;
   /** The most of a town's wall past a run's end taken into the run where it stood across the castle gate's line (blocks). */
   static final double EXTEND = 60.0;
   /** How far past the castle gate's line a long stretch of a town's wall taken into the run is cut (blocks). */
   static final double SPLIT_PAST = 20.0;
   /** The ring's runs out have a tower at least this often (blocks), none within TOWER_NEAR of another. */
   static final double ARM_TOWERS = 40.0;
   static final double TOWER_NEAR = 6.0;

   static CityPlan.Wall reroute(CityPlan.Wall w, List<double[]> land, double[][] wc, boolean ring, List<List<double[]>> streets,
      List<CityPlan.Wall> walls) {
      return reroute(w, land, wc, ring, streets, walls, false, null);
   }

   /**
    * The same; where `enclose`, a town's outer wall goes all the way round the castle (`enclose`), off the water (`wet`,
    * null for none): null where it cannot (more than one run along the old castle line, or no way round).
    */
   static CityPlan.Wall reroute(CityPlan.Wall w, List<double[]> land, double[][] wc, boolean ring, List<List<double[]>> streets,
      List<CityPlan.Wall> walls, boolean enclose, java.util.function.BiPredicate<Double, Double> wet) {
      enclose &= ring && "outer".equals(w.kind());
      List<double[]> line = w.line();
      int m = line.size();
      boolean[] along = new boolean[m];
      boolean any = false;
      for (int i = 0; i < m; i++) {
         double[] p = line.get(i);
         double[] q = line.get((i + 1) % m);
         along[i] = !w.sections().get(i) && Shapes.edge(p[0], p[1], land) < ALONG && Shapes.edge(q[0], q[1], land) < ALONG
            && Shapes.edge((p[0] + q[0]) / 2.0, (p[1] + q[1]) / 2.0, land) < ALONG;
         any |= along[i];
      }

      if (!any) {
         return w;
      }

      // (A stretch of the town's own wall next to such a run whose far end stands in the castle gate's way (APPROACH_WIDE
      // + 2 aside, APPROACH_LONG + 3 out) joins the run, so the run goes round it; never one ending within 5 of the wall's
      // own gates. The user's pick "B9 town gate wall": a town's outer wall ran up past its castle's gate from a town gate
      // below.)
      for (boolean grew = true; grew; ) {
         grew = false;
         for (int i = 0; i < m; i++) {
            if (along[i]) {
               continue;
            }

            double[] far = along[(i + m - 1) % m] ? line.get((i + 1) % m) : along[(i + 1) % m] ? line.get(i) : null;
            // (Or a short stub of its own between two such runs: each run was taken round the castle on its own, the second
            // back out from the far corner across the gate to the stub; 0x.42, market town COAST 2 in the probe.)
            double[] p = line.get(i);
            double[] q = line.get((i + 1) % m);
            boolean stub = along[(i + m - 1) % m] && along[(i + 1) % m] && Fast.hypot(q[0] - p[0], q[1] - p[1]) < STUB
               && !nearGate(w, p, 5.0) && !nearGate(w, q, 5.0);
            if (stub || far != null && inApproach(wc, far, APPROACH_LONG + 3.0, APPROACH_WIDE + 2.0) && !nearGate(w, far, 5.0)) {
               along[i] = true;
               grew = true;
            }
         }
      }

      // (Whether the runs out of the ring must cross the gate's line out an odd number of times, so the gate opens inside
      // this outer wall: where the rest of it crosses that line an even number (the gate looked past the town over the
      // castle's land: 19 of 80 in CastleTownMap); an even number where it crosses odd. Unknown (null) on other walls, and
      // where more than one run goes along the old line.)
      // (In the ring, two runs along the old line with a short stretch of the town's wall between them, no gate on it, are
      // one run, so the ring takes the castle's land in one sweep: the town's wall touched it twice, a few blocks apart,
      // and each run out was taken on its own, crossing the other; market town LAKESIDE 2 in CastleTownMap.)
      for (int i = 0; ring && i < m; i++) {
         if (along[i] || !along[(i + m - 1) % m]) {
            continue;
         }

         double length = 0.0;
         boolean gated = false;
         // (Or a longer stretch, unbuilt all the way and near the castle's land: the old castle's own wall stood there, a
         // few of its points a little more than ALONG off the land, so one run was read as several, each taken out to the
         // castle on its own, their arms meeting on its corners in a star; 1g.19, the user's capital 6 at -203046, 544292.)
         boolean open = true;
         double off = 0.0;
         int k = i;
         for (int steps = 0; !along[k] && steps < m; steps++, k = (k + 1) % m) {
            double[] p = line.get(k);
            double[] q = line.get((k + 1) % m);
            length += Fast.hypot(q[0] - p[0], q[1] - p[1]);
            gated |= nearGate(w, p, 5.0) || nearGate(w, q, 5.0);
            open &= !w.sections().get(k);
            off = Math.max(off, Shapes.edge(q[0], q[1], land));
         }

         if (!gated && (length < MERGE || open && length <= GAP_MERGE && off <= GAP_NEAR)) {
            for (int j = i; !along[j]; j = (j + 1) % m) {
               along[j] = true;
            }
         }
      }

      Boolean odd = null;
      if (ring && !enclose && "outer".equals(w.kind())) {
         double[] fr = frame(wc);
         int runs = 0;
         int rest = 0;
         for (int i = 0; i < m; i++) {
            runs += along[i] && !along[(i + m - 1) % m] ? 1 : 0;
            rest += !along[i] && acrossWay(fr, line.get(i), line.get((i + 1) % m)) ? 1 : 0;
         }

         odd = runs == 1 ? rest % 2 == 0 : null;
         // (Where the rest of the wall leaves the gate outside and stands across its line a little past the run's end
         // (no gate on the way there, EXTEND at most): that stretch joins the run, so the gate's way runs on into the
         // town where it stood; the town's wall stood across the way up a few blocks past where it met the castle's
         // land, town HILLS 1 in CastleTownMap.)
         if (Boolean.TRUE.equals(odd)) {
            int first = -1;
            for (int i = 0; i < m; i++) {
               first = along[i] && !along[(i + m - 1) % m] ? i : first;
            }

            int last = first;
            while (along[(last + 1) % m] && (last + 1) % m != first) {
               last = (last + 1) % m;
            }

            int[] best = null;
            double[] cut = null;
            double least = EXTEND;
            for (int dir : new int[]{1, -1}) {
               double length = 0.0;
               int k = dir > 0 ? (last + 1) % m : (first + m - 1) % m;
               for (int steps = 0; steps < m && !along[k]; steps++, k = (k + dir + m) % m) {
                  // (The walk goes from `from` to `to` along this stretch.)
                  double[] from = line.get(dir > 0 ? k : (k + 1) % m);
                  double[] to = line.get(dir > 0 ? (k + 1) % m : k);
                  double seg = Fast.hypot(to[0] - from[0], to[1] - from[1]);
                  if (nearGate(w, from, 5.0)) {
                     break;
                  }

                  if (acrossWay(fr, from, to)) {
                     double sa = -(from[0] - fr[0]) * fr[3] + (from[1] - fr[1]) * fr[2];
                     double sb = -(to[0] - fr[0]) * fr[3] + (to[1] - fr[1]) * fr[2];
                     double t = sa / (sa - sb);
                     double into = seg * t + SPLIT_PAST;
                     // (A long stretch is cut SPLIT_PAST past the gate's line; a short one taken whole.)
                     if (into < seg - 2.0) {
                        double[] at = {from[0] + (to[0] - from[0]) * into / seg, from[1] + (to[1] - from[1]) * into / seg};
                        if (length + into <= least && !nearGate(w, at, 5.0)) {
                           least = length + into;
                           best = new int[]{dir, k};
                           cut = at;
                        }
                     } else if (length + seg <= least && !nearGate(w, to, 5.0)) {
                        least = length + seg;
                        best = new int[]{dir, k};
                        cut = null;
                     }

                     break;
                  }

                  length += seg;
                  if (length > least) {
                     break;
                  }
               }
            }

            if (best == null && TRACE.get() != null) {
               trace(String.format("  extend: none within %.0f (no stretch across the gate's line, or a gate on the way)", EXTEND));
            }

            if (best != null && cut != null) {
               // (The cut a new point of the wall's line, its two halves walled as the stretch was; then joined as above.)
               List<double[]> cl = new ArrayList<>(line);
               List<Boolean> cs = new ArrayList<>(w.sections());
               cl.add(best[1] + 1, cut);
               cs.add(best[1] + 1, best[1] < cs.size() ? cs.get(best[1]) : Boolean.TRUE);
               if (TRACE.get() != null) {
                  trace(String.format("  extend %d: cut the town's wall at %.0f %.0f, %.0f past the run's end", best[0], cut[0], cut[1], least));
               }

               return reroute(new CityPlan.Wall(w.kind(), cl, cs, w.towers(), w.gates()), land, wc, ring, streets, walls, enclose, wet);
            }

            if (best != null) {
               int k = best[0] > 0 ? (last + 1) % m : (first + m - 1) % m;
               while (true) {
                  along[k] = true;
                  if (k == best[1]) {
                     break;
                  }

                  k = (k + best[0] + m) % m;
               }

               odd = false;
            }
         }
      }

      // (All the way round the castle from one run along the old line only.)
      if (enclose) {
         int runs = 0;
         for (int i = 0; i < m; i++) {
            runs += along[i] && !along[(i + m - 1) % m] ? 1 : 0;
         }

         if (runs != 1) {
            if (TRACE.get() != null) {
               trace("  enclose: " + runs + " runs along the old castle line, not one");
            }

            return null;
         }
      }

      // Start the walk just after a stretch along the old line ends, so every such run is whole.
      int start = 0;
      for (int i = 0; i < m; i++) {
         if (along[i] && !along[(i + 1) % m]) {
            start = (i + 1) % m;
         }
      }

      List<double[]> nl = new ArrayList<>();
      List<Boolean> ns = new ArrayList<>();
      List<List<double[]>> runsOut = new ArrayList<>();
      // (The walk starts at the run's far end: slid, it is left out, the way round's last point running on along its
      // stretch.)
      int dropFirst = 0;
      for (int k = 0; k < m; k++) {
         int i = (start + k) % m;
         if (!along[i]) {
            nl.add(line.get(i));
            ns.add(w.sections().get(i));
            continue;
         }

         // A run from point i to point j + 1 along the old line.
         int j = i;
         int steps = 0;
         while (along[(j + 1) % m] && steps < m) {
            j = (j + 1) % m;
            steps++;
         }

         double[] j1 = line.get(i);
         double[] j2 = line.get((j + 1) % m);
         double[] mid = line.get((i + (steps + 1) / 2) % m);
         // (A run's end at the edge of the gate's way steps aside out of it first.)
         double[] n1 = aside(wc, j1);
         double[] n2 = aside(wc, j2);
         boolean slid1 = false;
         boolean slid2 = false;
         List<double[]> path = null;
         if (enclose) {
            // (All the way round the castle from the run's ends, in place of the run; an end standing in the gate's way
            // (the town's wall crossed the gate's line there) first slid back along the town's wall out of it, the
            // stretch it left going too.)
            List<double[]> old = new ArrayList<>();
            for (int r = 0; r <= steps + 1; r++) {
               old.add(line.get((i + r) % m));
            }

            List<List<double[]>> bars = barriers(streets, walls, w, along, land);
            double[] c1 = slide(wc, w, i, -1);
            double[] c2 = slide(wc, w, (j + 1) % m, 1);
            for (int tryNo = 0; tryNo < 4 && path == null; tryNo++) {
               boolean s1 = (tryNo & 1) != 0;
               boolean s2 = (tryNo & 2) != 0;
               if (s1 && c1 == null || s2 && c2 == null) {
                  continue;
               }

               // (The old run with the wall's points a slid end passed.)
               List<double[]> o = new ArrayList<>();
               if (s1) {
                  o.add(c1);
                  for (int q = (int)c1[2]; q >= 1; q--) {
                     o.add(line.get((i - q + m) % m));
                  }
               }

               o.addAll(old);
               if (s2) {
                  for (int q = 1; q <= (int)c2[2]; q++) {
                     o.add(line.get((j + 1 + q) % m));
                  }

                  o.add(c2);
               }

               path = enclose(wc, land, o, bars, wet);
               slid1 = s1;
               slid2 = s2;
            }

            if (path == null) {
               return null;
            }

            // (A slid end the way round's own first or last point, on the stretch it left.)
            if (slid1) {
               path.add(0, new double[]{c1[0], c1[1], 1.0});
               // (The wall's points it passed, last walked, off the new line.)
               for (int q = 0; q < (int)c1[2]; q++) {
                  nl.remove(nl.size() - 1);
                  ns.remove(ns.size() - 1);
               }
            }

            if (slid2) {
               path.add(new double[]{c2[0], c2[1], 1.0});
               dropFirst = 1 + (int)c2[2];
            }

            n1 = j1;
            n2 = j2;
         } else if (ring) {
            path = ring(wc, n1, n2, odd, odd == null ? streets : barriers(streets, walls, w, along, land));
         }

         if (path == null) {
            path = path(wc, n1, n2, mid);
         }

         // (The ring's runs out, end to the castle's corner, for their towers.)
         if (ring) {
            List<double[]> out1 = new ArrayList<>(List.of(j1));
            List<double[]> out2 = new ArrayList<>();
            out1.add(n1);
            int c1 = 0;
            while (c1 < path.size() && path.get(c1).length > 2) {
               out1.add(path.get(c1++));
            }

            int c2 = path.size() - 1;
            while (c2 > c1 && path.get(c2).length > 2) {
               c2--;
            }

            if (c1 < path.size()) {
               out1.add(path.get(c1));
               out2.addAll(path.subList(c2, path.size()));
               out2.add(n2);
               out2.add(j2);
               runsOut.add(out1);
               runsOut.add(out2);
            } else if (enclose) {
               // (All the way round the castle: one run, end to end, for its towers.)
               List<double[]> round = new ArrayList<>();
               if (!slid1) {
                  round.add(j1);
               }

               for (double[] pt : path) {
                  round.add(new double[]{pt[0], pt[1]});
               }

               if (!slid2) {
                  round.add(j2);
               }

               runsOut.add(round);
            }
         }

         // (A slid end's old corner left out: the town's wall runs on along its stretch to the way round's first point.)
         if (!slid1) {
            nl.add(j1);
            ns.add(true);
         }

         if (n1 != j1) {
            nl.add(n1);
            ns.add(true);
         }

         // (Between two of the castle's corners the castle's own wall; from a point of a run out (three long: `wrap`'s) or
         // the last, the town's.)
         for (int p = 0; p < path.size(); p++) {
            double[] pt = path.get(p);
            boolean via = pt.length > 2;
            nl.add(via ? new double[]{pt[0], pt[1]} : pt);
            ns.add(p + 1 >= path.size() || via || path.get(p + 1).length > 2 ? Boolean.TRUE : Boolean.FALSE);
         }

         if (n2 != j2) {
            nl.add(n2);
            ns.add(true);
         }

         k += steps;
      }

      for (int q = 0; q < dropFirst; q++) {
         nl.remove(0);
         ns.remove(0);
      }

      // (Its towers on the new line only: those of the stretch along the old castle line stood alone in the green, one
      // before the castle's gate.)
      List<double[]> towers = new ArrayList<>();
      for (double[] t : w.towers()) {
         if (Shapes.edge(t[0], t[1], nl) < 1.0) {
            towers.add(t);
         }
      }

      // (And on the ring's runs out: at their ends and bends, and along them no farther apart than ARM_TOWERS, none at
      // the castle's corner (its own tower) nor by a gate; a run round the castle's land stood 200 blocks long and bare.)
      for (List<double[]> run : runsOut) {
         // (The end at the castle's corner (its own tower there); none on a run all the way round the castle.)
         double[] last = run.get(run.size() - 1);
         double[] castleEnd = Shapes.edge(run.get(0)[0], run.get(0)[1], List.of(wc)) < 0.5 ? run.get(0)
            : !enclose || Shapes.edge(last[0], last[1], List.of(wc)) < 0.5 ? last : null;
         List<double[]> spots = new ArrayList<>();
         for (int i = 0; i + 1 < run.size(); i++) {
            double[] a = run.get(i);
            double[] b = run.get(i + 1);
            spots.add(a);
            int parts = (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / ARM_TOWERS);
            for (int k = 1; k < parts; k++) {
               spots.add(new double[]{a[0] + (b[0] - a[0]) * k / parts, a[1] + (b[1] - a[1]) * k / parts});
            }
         }

         spots.add(run.get(run.size() - 1));
         for (double[] t : spots) {
            boolean near = castleEnd != null && Fast.hypot(t[0] - castleEnd[0], t[1] - castleEnd[1]) < TOWER_NEAR || nearGate(w, t, 5.0);
            for (int k = 0; k < towers.size() && !near; k++) {
               near = Fast.hypot(t[0] - towers.get(k)[0], t[1] - towers.get(k)[1]) < TOWER_NEAR;
            }

            if (!near) {
               towers.add(new double[]{t[0], t[1]});
            }
         }
      }

      return new CityPlan.Wall(w.kind(), nl, ns, towers, w.gates());
   }

   /** How far toward the gate (of the castle's reach out from its middle) a corner may stand and be on the back's run. */
   static final double RING_SIDE = 0.2;
   /** What each corner of the castle's back the town's wall leaves out costs, in blocks of the runs out to it. */
   static final double RING_MISS = 25.0;
   /** The town's wall takes no corner further toward the gate than this (of the castle's reach): the front half stays in. */
   static final double RING_HALF = 0.5;

   /**
    * The user's pick for 1b.6 (2026-11-04, "A in the ring with more gardens and decorations on both sides", picture
    * `docs/previews/castle-approach-options.png`): the town's wall takes the castle's sides from one corner to another,
    * none of them further toward the gate than RING_HALF of the castle's reach (a run on to the front corners left the
    * whole castle outside the town), so its front half and gate stand inside the town. Of the runs of corners the two
    * runs out reach straight (`reaches`: clear of the gate's way and of its line out however far, not through the castle,
    * not crossing each other), the one with the shortest runs out, RING_MISS more for each corner of the castle's back
    * (those no further toward the gate than RING_SIDE of its reach) it leaves out: the whole back where it can. j1 runs out
    * to the run's first corner. Null where none does.
    */
   static List<double[]> ring(double[][] wc, double[] j1, double[] j2) {
      return ring(wc, j1, j2, null, List.of());
   }

   /**
    * The same, where `odd` says whether the runs out must cross the gate's line out an odd number of times (null: as they
    * come; `reroute`'s): straight runs never cross it, so where they must (or none reaches) the town's wall wraps round
    * the castle's land instead (`wrap`).
    */
   static List<double[]> ring(double[][] wc, double[] j1, double[] j2, Boolean odd, List<List<double[]>> streets) {
      int n = wc.length;
      double[] f = frame(wc);
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      double reach = 1e-6;
      for (double[] c : wc) {
         reach = Math.max(reach, Fast.hypot(c[0] - cx, c[1] - cz));
      }

      // (The front side runs from the last corner to the first: the back's corners are a run in their own order, ka to kb.)
      int ka = -1;
      int kb = -1;
      int ea = -1;
      int eb = -1;
      for (int k = 0; k < n; k++) {
         double t = ((wc[k][0] - cx) * f[2] + (wc[k][1] - cz) * f[3]) / reach;
         if (t < RING_SIDE) {
            ka = ka < 0 ? k : ka;
            kb = k;
         }

         if (t < RING_HALF) {
            ea = ea < 0 ? k : ea;
            eb = k;
         }
      }

      if (ka < 0) {
         return null;
      }

      List<double[]> best = null;
      double least = Double.MAX_VALUE;
      // (Traced: why the cheapest run that failed did.)
      double cheapest = Double.MAX_VALUE;
      String why = "none tried";
      for (int lo = ea; lo <= eb && !Boolean.TRUE.equals(odd); lo++) {
         for (int hi = lo + 1; hi <= eb; hi++) {
            int missed = 0;
            for (int k = ka; k <= kb; k++) {
               missed += k < lo || k > hi ? 1 : 0;
            }

            for (int turn = 0; turn < 2; turn++) {
               double[] a = wc[turn == 0 ? lo : hi];
               double[] e = wc[turn == 0 ? hi : lo];
               double cost = Fast.hypot(j1[0] - a[0], j1[1] - a[1]) + Fast.hypot(j2[0] - e[0], j2[1] - e[1]) + RING_MISS * missed;
               if (TRACE.get() != null && cost < cheapest) {
                  String w = crosses(j1, a, e, j2) ? "crosses" : !clearOfGate(wc, j1, a) || !clearOfGate(wc, e, j2) ? "clearOfGate"
                     : acrossWay(f, j1, a) || acrossWay(f, e, j2) ? "acrossWay" : throughCastle(wc, j1, a) || throughCastle(wc, e, j2) ? "throughCastle" : null;
                  if (w != null) {
                     cheapest = cost;
                     why = w + String.format(" (%d..%d)", lo, hi);
                  }
               }

               if (cost >= least || crosses(j1, a, e, j2) || !reaches(wc, f, j1, a) || !reaches(wc, f, e, j2)) {
                  continue;
               }

               least = cost;
               best = new ArrayList<>();
               for (int k = lo; k <= hi; k++) {
                  best.add(wc[k]);
               }

               if (turn == 1) {
                  java.util.Collections.reverse(best);
               }
            }
         }
      }

      if (best == null && odd != null) {
         best = wrap(wc, j1, j2, odd, streets, ka, kb);
      }

      if (best == null && TRACE.get() != null) {
         // (Which side of the gate's line each end is on, and how far out that line meets the first street.)
         double s1 = -(j1[0] - f[0]) * f[3] + (j1[1] - f[1]) * f[2];
         double s2 = -(j2[0] - f[0]) * f[3] + (j2[1] - f[1]) * f[2];
         trace(String.format("  ring j1 %.0f %.0f, j2 %.0f %.0f: no run reached; cheapest failed on %s; ends %s; street out %.0f", j1[0], j1[1], j2[0], j2[1],
            why, s1 * s2 > 0.0 ? "ONE SIDE" : "both sides", streetOut(f)));
      }

      return best;
   }

   /**
    * What a run out of the town's wall round the castle's land may not cross (`wrap`'s): the streets, and the town's walls
    * (wall w but its runs along the old castle line, `along`; the others but their stretches along the castle's land).
    */
   private static List<List<double[]>> barriers(List<List<double[]>> streets, List<CityPlan.Wall> walls, CityPlan.Wall w, boolean[] along,
      List<double[]> land) {
      List<List<double[]>> all = new ArrayList<>(streets);
      for (CityPlan.Wall v : walls) {
         if ("castle".equals(v.kind())) {
            continue;
         }

         List<double[]> line = v.line();
         int m = line.size();
         for (int i = 0; i < m; i++) {
            double[] p = line.get(i);
            double[] q = line.get((i + 1) % m);
            boolean skip = v == w ? along[i] : Shapes.edge(p[0], p[1], land) < ALONG && Shapes.edge(q[0], q[1], land) < ALONG;
            if (!skip) {
               all.add(List.of(p, q));
            }
         }
      }

      return all;
   }

   /** A run's end slides at most this far back along the town's wall out of the gate's band (blocks). */
   static final double SLIDE_MOST = 64.0;

   /**
    * Where a run's end (the wall's point `from`) stands in the band before the castle's gate (out from it, less than
    * WRAP_SIDE aside: the town's wall crossed the gate's line there), the first point along the town's wall from it (`dir`
    * 1 on, -1 back), a block at a time, out of it: {x, z, the wall's points passed on the way}; null where the end is not
    * in it, or no such point is within SLIDE_MOST (a stretch on the way not walled, or a gate of the town's wall on it).
    */
   private static double[] slide(double[][] wc, CityPlan.Wall w, int from, int dir) {
      double[] f = frame(wc);
      List<double[]> line = w.line();
      int m = line.size();
      double[] end = line.get(from);
      if (!inBand(f, end)) {
         return null;
      }

      double gone = 0.0;
      int v = from;
      for (int q = 0; q < m / 2 && gone < SLIDE_MOST; q++) {
         int nv = (v + dir + m) % m;
         if (!w.sections().get(dir > 0 ? v : nv)) {
            if (TRACE.get() != null) {
               trace(String.format("  slide %.0f %.0f: a stretch not walled %.0f along", end[0], end[1], gone));
            }

            return null;
         }

         double[] a = line.get(v);
         double[] b = line.get(nv);
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         for (double d = 1.0; d < len + 1.0; d += 1.0) {
            double t = Math.min(d, len) / Math.max(1e-6, len);
            double[] p = {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
            if (nearGate(w, p, 5.0)) {
               if (TRACE.get() != null) {
                  trace(String.format("  slide %.0f %.0f: a gate of the town's wall %.0f along", end[0], end[1], gone + d));
               }

               return null;
            }

            if (!inBand(f, p)) {
               if (TRACE.get() != null) {
                  trace(String.format("  slide %.0f %.0f: to %.0f %.0f, %.0f along, %d of the wall's points passed", end[0], end[1], p[0], p[1], gone + d, q));
               }

               return new double[]{p[0], p[1], q};
            }
         }

         gone += len;
         v = nv;
      }

      if (TRACE.get() != null) {
         trace(String.format("  slide %.0f %.0f: still in the gate's band %.0f along", end[0], end[1], gone));
      }

      return null;
   }

   /** Whether a point stands out before the castle's gate (frame f), less than WRAP_SIDE from its line out. */
   private static boolean inBand(double[] f, double[] p) {
      double x = p[0] - f[0];
      double z = p[1] - f[1];
      return x * f[2] + z * f[3] > 0.0 && Math.abs(-x * f[3] + z * f[2]) < WRAP_SIDE;
   }

   /** A town's wall all the way round the castle keeps at least this far off the castle's wall (its corner towers, the
    * galleries and plinths on its faces, the paths from its doors) (blocks). */
   static final double ENCLOSE_CLEAR = 16.0;
   /** Where the castle's land's own edges stand nearer, it bends at points this far out from the castle's corners. */
   static final double ENCLOSE_HUG = 24.0;
   /** Water is let under it this near its two ends (they may stand on a river's bank). */
   static final double ENCLOSE_WET_END = 6.0;

   /**
    * The town's wall taken all the way round the castle (the user's pick for Q-B, 2026-11-05, "Castle wholly inside the
    * town wall"), from the first point of `old` (the run of the town's wall along the castle's land it takes the place
    * of) to its last: along the castle's land's own far edges where they keep ENCLOSE_CLEAR off the castle (the fields
    * and the river keep to them), else by points ENCLOSE_HUG out from the castle's corners. Crossing no barrier
    * (`barriers`'), off the water (`wet`), clear of the way before the gate and of its line out, with the whole castle and
    * its gate's way out between the old run and the new. The bends are three long ({x, z, 1}); the shortest; null where
    * none.
    */
   private static List<double[]> enclose(double[][] wc, List<double[]> land, List<double[]> old, List<List<double[]>> barriers,
      java.util.function.BiPredicate<Double, Double> wet) {
      double[] j1 = old.get(0);
      double[] j2 = old.get(old.size() - 1);
      int n = wc.length;
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      List<List<double[]>> tries = new ArrayList<>();
      // (The castle's land's edges from its corner at one end round to its corner at the other, both ways; the way
      // along the old run leaves the castle outside and is passed over.)
      int a1 = nearest(land, j1);
      int a2 = nearest(land, j2);
      int k = land.size();
      if (a1 >= 0 && a2 >= 0 && a1 != a2) {
         for (int dir : new int[]{1, -1}) {
            List<double[]> p = new ArrayList<>();
            for (int v = a1; ; v = (v + dir + k) % k) {
               double[] c = land.get(v);
               if (Fast.hypot(c[0] - j1[0], c[1] - j1[1]) > 0.5 && Fast.hypot(c[0] - j2[0], c[1] - j2[1]) > 0.5) {
                  p.add(c);
               }

               if (v == a2) {
                  break;
               }
            }

            tries.add(p);
         }
      }

      int edges = tries.size();
      // (Else the castle's corners pushed out, from any one round either way to any other.)
      double[][] hug = new double[n][];
      for (int c = 0; c < n; c++) {
         double len = Math.max(1e-6, Fast.hypot(wc[c][0] - cx, wc[c][1] - cz));
         hug[c] = new double[]{wc[c][0] + (wc[c][0] - cx) / len * ENCLOSE_HUG, wc[c][1] + (wc[c][1] - cz) / len * ENCLOSE_HUG};
      }

      for (int dir : new int[]{1, -1}) {
         for (int a = 0; a < n; a++) {
            for (int b = 0; b < n; b++) {
               List<double[]> p = new ArrayList<>();
               for (int v = a; ; v = (v + dir + n) % n) {
                  p.add(hug[v]);
                  if (v == b) {
                     break;
                  }
               }

               tries.add(p);
            }
         }
      }

      List<double[]> best = null;
      double least = Double.MAX_VALUE;
      java.util.Map<String, Integer> why = new java.util.TreeMap<>();
      for (int t = 0; t < tries.size(); t++) {
         if (t == edges && best != null) {
            break;
         }

         List<double[]> full = new ArrayList<>();
         full.add(j1);
         full.addAll(tries.get(t));
         full.add(j2);
         double len = 0.0;
         for (int s = 0; s + 1 < full.size(); s++) {
            len += Fast.hypot(full.get(s + 1)[0] - full.get(s)[0], full.get(s + 1)[1] - full.get(s)[1]);
         }

         if (len >= least) {
            continue;
         }

         String bad = unfit(wc, full, old, barriers, wet);
         if (TRACE.get() != null && t < edges) {
            double near = Double.MAX_VALUE;
            for (double[] c : wc) {
               near = Math.min(near, Shapes.edge(c[0], c[1], full));
            }

            trace(String.format("  enclose: the land's edges %s, %.0f long, %.0f off the castle's nearest corner: %s", t == 0 ? "one way" : "the other way",
               len, near, bad == null ? "fit" : bad));
         }

         if (bad != null) {
            why.merge((t < edges ? "edges " : "hug ") + bad, 1, Integer::sum);
            continue;
         }

         least = len;
         best = full.subList(1, full.size() - 1);
      }

      if (TRACE.get() != null) {
         trace(best != null ? String.format("  enclose j1 %.0f %.0f, j2 %.0f %.0f: ROUND the castle, %d bends, %.0f long", j1[0], j1[1], j2[0], j2[1], best.size(), least)
            : String.format("  enclose j1 %.0f %.0f, j2 %.0f %.0f: no way round %s", j1[0], j1[1], j2[0], j2[1], why));
      }

      if (best == null) {
         return null;
      }

      List<double[]> out = new ArrayList<>();
      for (double[] p : best) {
         out.add(new double[]{p[0], p[1], 1.0});
      }

      return out;
   }

   /** The point of a line nearest p, within ALONG of it; -1 where none is. */
   private static int nearest(List<double[]> line, double[] p) {
      int best = -1;
      double least = ALONG;
      for (int i = 0; i < line.size(); i++) {
         double d = Fast.hypot(line.get(i)[0] - p[0], line.get(i)[1] - p[1]);
         if (d < least) {
            least = d;
            best = i;
         }
      }

      return best;
   }

   /** Why a way all round the castle (`enclose`'s, `full` from end to end) will not do; null where it will. */
   private static String unfit(double[][] wc, List<double[]> full, List<double[]> old, List<List<double[]>> barriers,
      java.util.function.BiPredicate<Double, Double> wet) {
      List<double[]> castle = List.of(wc);
      double[] f = frame(wc);
      double[] j1 = full.get(0);
      double[] j2 = full.get(full.size() - 1);
      int legs = full.size() - 1;
      for (int s = 0; s < legs; s++) {
         double[] p = full.get(s);
         double[] q = full.get(s + 1);
         double len = Math.max(1e-6, Fast.hypot(q[0] - p[0], q[1] - p[1]));
         if (!clearOfGate(wc, p, q)) {
            return "in the way before the gate";
         }

         // (A leg from an end on the gate's line itself is looked at from a block along it.)
         double[] pa = s == 0 ? new double[]{p[0] + (q[0] - p[0]) / len, p[1] + (q[1] - p[1]) / len} : p;
         double[] qa = s == legs - 1 ? new double[]{q[0] - (q[0] - p[0]) / len, q[1] - (q[1] - p[1]) / len} : q;
         if (acrossWay(f, pa, qa)) {
            return "across the gate's line";
         }

         if (!(s == 0 && inBand(f, j1)) && !(s == legs - 1 && inBand(f, j2)) && inWay(f, p, q)) {
            return "in the gate's way further out";
         }

         for (List<double[]> b : barriers) {
            for (int i = 0; i + 1 < b.size(); i++) {
               // (Not the stretch a leg's end stands on: a slid end's own.)
               double[] e1 = closest(p, b.get(i), b.get(i + 1));
               double[] e2 = closest(q, b.get(i), b.get(i + 1));
               boolean touches = Fast.hypot(e1[0] - p[0], e1[1] - p[1]) < 0.5 || Fast.hypot(e2[0] - q[0], e2[1] - q[1]) < 0.5;
               if (!touches && crosses(p, q, b.get(i), b.get(i + 1))) {
                  return String.format("across a street or wall (%.0f %.0f to %.0f %.0f, leg %d of %d)", b.get(i)[0], b.get(i)[1], b.get(i + 1)[0],
                     b.get(i + 1)[1], s + 1, legs);
               }
            }
         }

         for (int t = 0; t + 1 < s; t++) {
            if (crosses(p, q, full.get(t), full.get(t + 1))) {
               return "across itself";
            }
         }

         int steps = Math.max(1, (int)Math.ceil(len));
         for (int i = 0; i <= steps; i++) {
            double x = p[0] + (q[0] - p[0]) * i / steps;
            double z = p[1] + (q[1] - p[1]) * i / steps;
            if (Shapes.inside(castle, x, z) || Shapes.edge(x, z, castle) < ENCLOSE_CLEAR) {
               return "near the castle";
            }

            if (wet != null && Fast.hypot(x - j1[0], z - j1[1]) > ENCLOSE_WET_END && Fast.hypot(x - j2[0], z - j2[1]) > ENCLOSE_WET_END && wet.test(x, z)) {
               return "over water";
            }
         }
      }

      // (The castle and its gate's way out between the old run and the new.)
      List<double[]> between = new ArrayList<>(full);
      for (int r = old.size() - 2; r >= 1; r--) {
         between.add(old.get(r));
      }

      for (double[] c : wc) {
         if (!Shapes.inside(between, c[0], c[1])) {
            return "castle left out";
         }
      }

      if (!Shapes.inside(between, f[0] + f[2] * WAY_OUT, f[1] + f[3] * WAY_OUT)) {
         return "gate left out";
      }

      return null;
   }

   /** A run out round the castle's land keeps off the way before its gate this far out (the longest way up, GroundPlan's
    * APPROACH_MAX, and a margin for its foot, the town's wall and its towers) and this far either side of the gate's line. */
   static final double WRAP_FAR = GroundPlan.APPROACH_MAX + 10.0;
   static final double WRAP_SIDE = 14.0;
   /** A run out passes the castle's corners this far out from them (their towers, the template's blocks past its wall). */
   static final double WRAP_HUG = 8.0;

   /**
    * The town's wall wrapped round the castle's land (1b.6, where no straight run out takes the gate into the town: it
    * looked past the town over the castle's land): the town's wall runs from its ends to a run of the castle's corners
    * (any but the front side's own, the front corners too: the castle's whole side then walls the town) by the shortest
    * ways that keep off the castle, off the way before the gate (out to WRAP_FAR, WRAP_SIDE aside: the way runs on
    * across the castle's land inside the town and the wall passes beyond its foot) and off the streets, bending at the
    * corners of that way's far end and at points WRAP_HUG out from the castle's corners; crossing the gate's line an odd
    * number of times in all where `odd`, an even number where not. The bends are three long ({x, z, 1}); the cheapest
    * (both ways' length, RING_MISS for each of the back's corners ka..kb left out) whose two runs cross neither each other
    * nor themselves; null where none.
    */
   private static List<double[]> wrap(double[][] wc, double[] j1, double[] j2, boolean odd, List<List<double[]>> streets, int ka, int kb) {
      int n = wc.length;
      double[] f = frame(wc);
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      // (The points: 0 j1, 1 j2, 2-3 the way's far corners, then the castle's corners pushed out, then the corners.)
      List<double[]> at = new ArrayList<>();
      at.add(j1);
      at.add(j2);
      for (double side : new double[]{1.0, -1.0}) {
         double out = WRAP_FAR + 0.5;
         double by = side * (WRAP_SIDE + 0.5);
         at.add(new double[]{f[0] + f[2] * out - f[3] * by, f[1] + f[3] * out + f[2] * by});
      }

      for (double[] c : wc) {
         double len = Math.max(1e-6, Fast.hypot(c[0] - cx, c[1] - cz));
         at.add(new double[]{c[0] + (c[0] - cx) / len * WRAP_HUG, c[1] + (c[1] - cz) / len * WRAP_HUG});
      }

      for (double[] c : wc) {
         at.add(c);
      }

      int all = at.size();
      int corner = 4 + n;
      // (Which two points a run may go straight between, and whether it crosses the gate's line out on the way.)
      boolean[][] open = new boolean[all][all];
      boolean[][] across = new boolean[all][all];
      for (int i = 0; i < all; i++) {
         for (int k = i + 1; k < all; k++) {
            if (i >= corner || i < 2 && k < 2) {
               continue;
            }

            double[] p = at.get(i);
            double[] q = at.get(k);
            boolean ok = !throughCastle(wc, p, q) && !inWay(f, p, q);
            for (int s = 0; ok && s < streets.size(); s++) {
               List<double[]> st = streets.get(s);
               for (int t = 0; ok && t + 1 < st.size(); t++) {
                  ok = !crosses(p, q, st.get(t), st.get(t + 1));
               }
            }

            open[i][k] = ok;
            open[k][i] = ok;
            across[i][k] = acrossWay(f, p, q);
            across[k][i] = across[i][k];
         }
      }

      int[][] from1 = new int[all * 2][];
      double[] to1 = shortest(open, across, at, 0, 1, corner, from1);
      int[][] from2 = new int[all * 2][];
      double[] to2 = shortest(open, across, at, 1, 0, corner, from2);
      List<double[]> best = null;
      double least = Double.MAX_VALUE;
      for (int lo = 0; lo < n; lo++) {
         for (int hi = lo + 1; hi < n; hi++) {
            int missed = 0;
            for (int k = ka; k <= kb; k++) {
               missed += k < lo || k > hi ? 1 : 0;
            }

            for (int turn = 0; turn < 2; turn++) {
               int a = corner + (turn == 0 ? lo : hi);
               int e = corner + (turn == 0 ? hi : lo);
               for (int p1 = 0; p1 < 2; p1++) {
                  for (int p2 = 0; p2 < 2; p2++) {
                     double cost = to1[a * 2 + p1] + to2[e * 2 + p2] + RING_MISS * missed;
                     if ((p1 + p2) % 2 == 1 != odd || cost >= least) {
                        continue;
                     }

                     List<double[]> arm1 = arm(from1, at, a * 2 + p1);
                     List<double[]> arm2 = arm(from2, at, e * 2 + p2);
                     if (tangled(arm1, arm2)) {
                        continue;
                     }

                     least = cost;
                     best = new ArrayList<>();
                     for (int k = 1; k + 1 < arm1.size(); k++) {
                        best.add(new double[]{arm1.get(k)[0], arm1.get(k)[1], 1.0});
                     }

                     List<double[]> run = new ArrayList<>();
                     for (int k = lo; k <= hi; k++) {
                        run.add(wc[k]);
                     }

                     if (turn == 1) {
                        java.util.Collections.reverse(run);
                     }

                     best.addAll(run);
                     for (int k = arm2.size() - 2; k >= 1; k--) {
                        best.add(new double[]{arm2.get(k)[0], arm2.get(k)[1], 1.0});
                     }
                  }
               }
            }
         }
      }

      if (TRACE.get() != null) {
         int reach1 = 0;
         int reach2 = 0;
         for (int k = corner; k < all; k++) {
            reach1 += to1[k * 2] < Double.MAX_VALUE || to1[k * 2 + 1] < Double.MAX_VALUE ? 1 : 0;
            reach2 += to2[k * 2] < Double.MAX_VALUE || to2[k * 2 + 1] < Double.MAX_VALUE ? 1 : 0;
         }

         StringBuilder ends = new StringBuilder();
         for (int k = corner; k < all; k++) {
            ends.append(String.format(" %d:%s%s/%s%s", k - corner, to1[k * 2] < Double.MAX_VALUE ? "e" : "-", to1[k * 2 + 1] < Double.MAX_VALUE ? "o" : "-",
               to2[k * 2] < Double.MAX_VALUE ? "e" : "-", to2[k * 2 + 1] < Double.MAX_VALUE ? "o" : "-"));
         }
         trace("    wrap ends (from j1 even/odd / from j2 even/odd):" + ends);
         trace(best != null ? String.format("  ring j1 %.0f %.0f, j2 %.0f %.0f: WRAPPED round the castle's land, %d points, %.0f long", j1[0], j1[1], j2[0],
            j2[1], best.size(), least) : String.format("  ring j1 %.0f %.0f, j2 %.0f %.0f: no wrap (odd %b; corners reached from j1 %d, from j2 %d of %d)", j1[0],
            j1[1], j2[0], j2[1], odd, reach1, reach2, n));
      }

      return best;
   }

   /**
    * The shortest ways from point `start` over the open runs (`wrap`'s), each point twice (an even or odd number of
    * crossings of the gate's line so far: index point * 2 + odd); `other` the other end (never passed), the points from
    * `corner` on ends only. Fills `from` with each state's last step; returns the lengths (MAX_VALUE: none reaches it).
    */
   private static double[] shortest(boolean[][] open, boolean[][] across, List<double[]> at, int start, int other, int corner, int[][] from) {
      int all = at.size();
      double[] dist = new double[all * 2];
      java.util.Arrays.fill(dist, Double.MAX_VALUE);
      boolean[] done = new boolean[all * 2];
      dist[start * 2] = 0.0;
      while (true) {
         int u = -1;
         for (int s = 0; s < all * 2; s++) {
            if (!done[s] && dist[s] < Double.MAX_VALUE && (u < 0 || dist[s] < dist[u])) {
               u = s;
            }
         }

         if (u < 0) {
            return dist;
         }

         done[u] = true;
         int i = u / 2;
         if (i >= corner || i == other) {
            continue;
         }

         for (int k = 0; k < all; k++) {
            if (k == i || k == other || !open[i][k]) {
               continue;
            }

            int v = k * 2 + ((u % 2) ^ (across[i][k] ? 1 : 0));
            double d = dist[u] + Fast.hypot(at.get(k)[0] - at.get(i)[0], at.get(k)[1] - at.get(i)[1]);
            if (d < dist[v]) {
               dist[v] = d;
               from[v] = new int[]{u};
            }
         }
      }
   }

   /** The points of a shortest way (`shortest`'s) from its start to state `end`, in order. */
   private static List<double[]> arm(int[][] from, List<double[]> at, int end) {
      List<double[]> way = new ArrayList<>();
      int s = end;
      for (int guard = 0; guard <= from.length; guard++) {
         way.add(0, at.get(s / 2));
         if (from[s] == null) {
            break;
         }

         s = from[s][0];
      }

      return way;
   }

   /** Whether two runs out (their points in order) cross each other, or one itself. */
   private static boolean tangled(List<double[]> a, List<double[]> b) {
      List<double[][]> parts = new ArrayList<>();
      for (List<double[]> w : List.of(a, b)) {
         for (int i = 0; i + 1 < w.size(); i++) {
            parts.add(new double[][]{w.get(i), w.get(i + 1)});
         }
      }

      for (int i = 0; i < parts.size(); i++) {
         for (int k = i + 1; k < parts.size(); k++) {
            if (crosses(parts.get(i)[0], parts.get(i)[1], parts.get(k)[0], parts.get(k)[1])) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a run from p to q passes through the way before the castle's gate (frame f), out to WRAP_FAR, WRAP_SIDE aside. */
   private static boolean inWay(double[] f, double[] p, double[] q) {
      int steps = Math.max(1, (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1])));
      for (int k = 0; k <= steps; k++) {
         double x = p[0] + (q[0] - p[0]) * k / steps - f[0];
         double z = p[1] + (q[1] - p[1]) * k / steps - f[1];
         double out = x * f[2] + z * f[3];
         if (out > 0.0 && out < WRAP_FAR && Math.abs(-x * f[3] + z * f[2]) < WRAP_SIDE) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether a straight run of the town's wall from p to q may join the castle: clear of the way before its gate
    * (`clearOfGate`) and of the gate's line out however far (a town wall across the way up stood on its stair where the
    * way ran on past APPROACH_LONG), not through the castle. Frame f: `frame`'s.
    */
   private static boolean reaches(double[][] wc, double[] f, double[] p, double[] q) {
      return clearOfGate(wc, p, q) && !acrossWay(f, p, q) && !throughCastle(wc, p, q);
   }

   /** How far out from the gate (frame f) its straight line first meets a traced street (NaN where none, or untraced). */
   private static double streetOut(double[] f) {
      List<List<double[]>> streets = TRACE_STREETS.get();
      double near = Double.NaN;
      if (streets == null) {
         return near;
      }

      for (List<double[]> st : streets) {
         for (int i = 0; i + 1 < st.size(); i++) {
            double[] a = st.get(i);
            double[] b = st.get(i + 1);
            double sa = -(a[0] - f[0]) * f[3] + (a[1] - f[1]) * f[2];
            double sb = -(b[0] - f[0]) * f[3] + (b[1] - f[1]) * f[2];
            if (sa * sb > 0.0) {
               continue;
            }

            double t = Math.abs(sa) + Math.abs(sb) < 1e-9 ? 0.0 : sa / (sa - sb);
            double out = (a[0] + (b[0] - a[0]) * t - f[0]) * f[2] + (a[1] + (b[1] - a[1]) * t - f[1]) * f[3];
            if (out > 0.0 && (Double.isNaN(near) || out < near)) {
               near = out;
            }
         }
      }

      return near;
   }

   /** Whether a run from p to q crosses the line straight out of the castle's gate (frame f), at any distance out. */
   private static boolean acrossWay(double[] f, double[] p, double[] q) {
      double sp = -(p[0] - f[0]) * f[3] + (p[1] - f[1]) * f[2];
      double sq = -(q[0] - f[0]) * f[3] + (q[1] - f[1]) * f[2];
      if (sp * sq >= 0.0) {
         return false;
      }

      double t = sp / (sp - sq);
      double x = p[0] + (q[0] - p[0]) * t - f[0];
      double z = p[1] + (q[1] - p[1]) * t - f[1];
      return x * f[2] + z * f[3] > 0.0;
   }

   /**
    * The way the town's wall takes along the castle wall: from one corner of the castle wall's side nearest the old
    * stretch's middle (the town's side, where its gate is) to the other, j1 running out to the nearer corner and j2 to the
    * other (paired so the two runs out do not cross). The runs end at the corner towers, clear of the gate in the side's
    * middle (a run reaching the castle wall beside the gate stood across the gate's way).
    */
   static List<double[]> path(double[][] wc, double[] j1, double[] j2, double[] mid) {
      int n = wc.length;
      int side = 0;
      double near = Double.MAX_VALUE;
      for (int s = 0; s < n; s++) {
         double d = Shapes.segment(mid[0], mid[1], wc[s], wc[(s + 1) % n]);
         if (d < near) {
            near = d;
            side = s;
         }
      }

      double[] ca = wc[side];
      double[] cb = wc[(side + 1) % n];
      boolean straight = Fast.hypot(j1[0] - ca[0], j1[1] - ca[1]) + Fast.hypot(j2[0] - cb[0], j2[1] - cb[1])
         <= Fast.hypot(j1[0] - cb[0], j1[1] - cb[1]) + Fast.hypot(j2[0] - ca[0], j2[1] - ca[1]);
      List<double[]> plain = straight ? List.of(ca, cb) : List.of(cb, ca);
      if (clearOfGate(wc, j1, plain.get(0)) && clearOfGate(wc, plain.get(1), j2)) {
         return plain;
      }

      // (A run out across the gate's way (the user's pick "B9 gate wall": a capital's outer wall left its castle at the
      // corner by the gate and ran on before it): the town's wall taken on round the castle over the gate's side too
      // (the front, the last corner to the first), so the gate looks into the town; of those ways the one with the
      // shortest runs out that miss the gate's way, cross neither each other nor the castle.)
      List<double[]> best = plain;
      double least = Double.MAX_VALUE;
      for (int s = 0; s < n; s++) {
         for (int k = 2; k <= n; k++) {
            boolean mine = false;
            boolean front = false;
            List<double[]> chain = new ArrayList<>();
            for (int i = 0; i < k; i++) {
               chain.add(wc[(s + i) % n]);
               if (i + 1 < k) {
                  mine |= (s + i) % n == side;
                  front |= (s + i) % n == n - 1;
               }
            }

            if (!mine || !front) {
               continue;
            }

            for (int turn = 0; turn < 2; turn++) {
               List<double[]> c = new ArrayList<>(chain);
               if (turn == 1) {
                  java.util.Collections.reverse(c);
               }

               double[] a = c.get(0);
               double[] e = c.get(c.size() - 1);
               double cost = Fast.hypot(j1[0] - a[0], j1[1] - a[1]) + Fast.hypot(j2[0] - e[0], j2[1] - e[1]);
               if (cost < least && clearOfGate(wc, j1, a) && clearOfGate(wc, e, j2) && !crosses(j1, a, e, j2) && !throughCastle(wc, j1, a)
                  && !throughCastle(wc, e, j2)) {
                  least = cost;
                  best = c;
               }
            }
         }
      }

      return best;
   }

   /**
    * A point at the edge of the way before the castle's gate (APPROACH_LONG + 3 out, APPROACH_WIDE + 3 aside) moved
    * straight aside to APPROACH_WIDE + 3 from its middle line, on its own side; any other point as it is.
    */
   private static double[] aside(double[][] wc, double[] p) {
      double[] f = frame(wc);
      double x = p[0] - f[0];
      double z = p[1] - f[1];
      double out = x * f[2] + z * f[3];
      double side = -x * f[3] + z * f[2];
      double to = APPROACH_WIDE + 3.0;
      if (out < APPROACH_LONG - 6.0 || out > APPROACH_LONG + 3.0 || Math.abs(side) >= to) {
         return p;
      }

      double by = (side < 0.0 ? -to : to) - side;
      return new double[]{p[0] - f[3] * by, p[1] + f[2] * by};
   }

   /** The castle gate's middle and the unit way out of it: {x, z, out x, out z}. */
   private static double[] frame(double[][] wc) {
      int n = wc.length;
      double[] gate = PolygonCastle.mid(wc[n - 1], wc[0]);
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      double len = Fast.hypot(gate[0] - cx, gate[1] - cz);
      return new double[]{gate[0], gate[1], (gate[0] - cx) / len, (gate[1] - cz) / len};
   }

   /** Whether a point stands in the way before the castle's gate: `along` out, `wide` aside. */
   private static boolean inApproach(double[][] wc, double[] p, double along, double wide) {
      int n = wc.length;
      double[] gate = PolygonCastle.mid(wc[n - 1], wc[0]);
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      double len = Fast.hypot(gate[0] - cx, gate[1] - cz);
      double ox = (gate[0] - cx) / len;
      double oz = (gate[1] - cz) / len;
      double x = p[0] - gate[0];
      double z = p[1] - gate[1];
      double out = x * ox + z * oz;
      return out >= 0.0 && out <= along && Math.abs(-x * oz + z * ox) <= wide;
   }

   /** Whether a point is within `reach` of one of a wall's gates. */
   private static boolean nearGate(CityPlan.Wall w, double[] p, double reach) {
      for (double[] g : w.gates()) {
         if (Fast.hypot(g[0] - p[0], g[1] - p[1]) < reach) {
            return true;
         }
      }

      return false;
   }

   /** Whether a run from p to q keeps out of the way before the castle's gate (APPROACH_LONG out, APPROACH_WIDE aside). */
   private static boolean clearOfGate(double[][] wc, double[] p, double[] q) {
      int n = wc.length;
      double[] gate = PolygonCastle.mid(wc[n - 1], wc[0]);
      double cx = 0.0;
      double cz = 0.0;
      for (double[] c : wc) {
         cx += c[0] / n;
         cz += c[1] / n;
      }

      double len = Fast.hypot(gate[0] - cx, gate[1] - cz);
      double ox = (gate[0] - cx) / len;
      double oz = (gate[1] - cz) / len;
      int steps = Math.max(1, (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1])));
      for (int k = 0; k <= steps; k++) {
         double x = p[0] + (q[0] - p[0]) * k / steps - gate[0];
         double z = p[1] + (q[1] - p[1]) * k / steps - gate[1];
         double out = x * ox + z * oz;
         if (out >= 0.0 && out <= APPROACH_LONG && Math.abs(-x * oz + z * ox) <= APPROACH_WIDE) {
            return false;
         }
      }

      return true;
   }

   /** Whether segments a-b and c-d cross. */
   private static boolean crosses(double[] a, double[] b, double[] c, double[] d) {
      double d1 = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
      double d2 = (b[0] - a[0]) * (d[1] - a[1]) - (b[1] - a[1]) * (d[0] - a[0]);
      double d3 = (d[0] - c[0]) * (a[1] - c[1]) - (d[1] - c[1]) * (a[0] - c[0]);
      double d4 = (d[0] - c[0]) * (b[1] - c[1]) - (d[1] - c[1]) * (b[0] - c[0]);
      return d1 * d2 < 0.0 && d3 * d4 < 0.0;
   }

   /** Whether a run from p to q passes through the castle (a point of it, not its ends, inside the castle wall). */
   private static boolean throughCastle(double[][] wc, double[] p, double[] q) {
      List<double[]> line = List.of(wc);
      int steps = Math.max(2, (int)Math.ceil(Fast.hypot(q[0] - p[0], q[1] - p[1])));
      for (int k = 1; k < steps; k++) {
         double x = p[0] + (q[0] - p[0]) * k / steps;
         double z = p[1] + (q[1] - p[1]) * k / steps;
         if (Shapes.inside(line, x, z) && Shapes.edge(x, z, line) > 1.0) {
            return true;
         }
      }

      return false;
   }

   private static double area(List<double[]> line) {
      double a = 0.0;
      for (int i = 0; i < line.size(); i++) {
         double[] p = line.get(i);
         double[] q = line.get((i + 1) % line.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return a;
   }
}
