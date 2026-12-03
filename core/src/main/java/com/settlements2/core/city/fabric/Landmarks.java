/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.Fast;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.WardType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import org.locationtech.jts.algorithm.construct.MaximumInscribedCircle;
import org.locationtech.jts.geom.Geometry;

/**
 * The public buildings (PLAN §7.9.1), reserved on lots before anything else is built: the town hall on the market
 * square, guild halls, taverns and inns, a church in every quarter, barracks, a granary, a bathhouse, wizard towers
 * and, in a capital, an arena. A landmark wider than one lot takes its neighbours along the same street. The citadel,
 * the cathedral and the market square get landmark lots of their own.
 */
public final class Landmarks {
   /** Sizes in model units (blocks / 2.75): the frontage it needs and how deep the building is. */
   private record Spec(String name, double frontage, double depth, double back, double side) {
   }

   private static final double U = 2.75;
   /** Blocks more than Squaring's keep-out that a cut square stays from a gate's way (onGateWay). */
   private static final double GATE_WAY_SPARE = 1.0;
   /** Blocks of a landmark's front along its street at the least, else its front is its square's edge nearest it (cut). */
   private static final double MIN_FRONT = 4.0;
   /** What a cut square only reaching its side past the side's end adds to its score (cut: one facing a side first). */
   private static final double ASIDE_COST = 1000.0;
   /** Blocks more than Squaring's keep-out that a cut square stays from a wall's tower (byTower). */
   private static final double TOWER_SPARE = 2.0;
   /** Blocks past a wall's face within which a block side counts as under the wall, no street to front (underWall). */
   private static final double UNDER_WALL = 2.0;
   /** The least round a wizard tower's lot must hold, in blocks (WizardTower: an inscribed diameter of about 12). */
   private static final double WIZARD_ROUND = 12.5;
   private static final Spec TOWN_HALL = new Spec("town_hall", 18 / U, 16 / U, 0.0, 0.0);
   private static final Spec GUILD_HALL = new Spec("guild_hall", 14 / U, 14 / U, 0.0, 0.0);
   private static final Spec TAVERN = new Spec("tavern", 11 / U, 12 / U, 0.0, 0.0);
   private static final Spec INN = new Spec("inn", 15 / U, 13 / U, 0.0, 0.0);
   private static final Spec CHURCH = new Spec("church", 12 / U, 22 / U, 0.4, 0.4);
   private static final Spec BARRACKS = new Spec("barracks", 20 / U, 10 / U, 0.0, 0.0);
   private static final Spec GRANARY = new Spec("granary", 12 / U, 18 / U, 0.0, 0.0);
   private static final Spec BATHHOUSE = new Spec("bathhouse", 14 / U, 14 / U, 0.0, 0.0);
   private static final Spec GUARDHOUSE = new Spec("guardhouse", 8 / U, 9 / U, 0.0, 0.0);
   private static final Spec WIZARD_TOWER = new Spec("wizard_tower", 14 / U, 13 / U, 0.6, 0.3);
   /**
    * ChatGPT's prebuilt small public works (world/Prebuilt; the smaller of each kind's two templates, the bigger where the
    * lot holds it): the well 13 x 13, latrine 15 x 15 (communal 23 x 15), midden 17 x 17 (25 x 19), washhouse 19 x 23
    * (27 x 25), pavilion 19 x 21 (25 x 27).
    */
   // (The well its template, 9 x 11, and a block round it since the 35th list's 1g.28: it was cut for 13 x 13 and stood
   // in a square of bare ground three times its size.)
   private static final Spec WELL = new Spec("well", 11 / U, 13 / U, 0.0, 0.0);
   private static final Spec LATRINE = new Spec("latrine", 17 / U, 17 / U, 0.0, 0.0);
   private static final Spec MIDDEN = new Spec("midden", 19 / U, 19 / U, 0.0, 0.0);
   private static final Spec WASHHOUSE = new Spec("washhouse", 21 / U, 25 / U, 0.0, 0.0);
   private static final Spec PAVILION = new Spec("village_pavilion", 21 / U, 23 / U, 0.0, 0.0);
   /**
    * The small works in towns, in the order they are placed (the well first: the most wanted). The pavilion is a village's
    * (on its green, VillagePlanner): a town's blocks never held one in the tests (2026-10-29).
    */
   private static final List<Spec> SMALL = List.of(WELL, LATRINE, MIDDEN, WASHHOUSE);
   /**
    * Those that get one more among the patricians, in the rich ward: the well, and since the 29th list's 1a.18 ("1 more
    * rich verson of all of them to generate near all the rich/fancy/noble housing structures") the latrine and the midden,
    * set there in their rich copies (Prebuilt.RICH_FORM).
    */
   // (Not the washhouse: it needs a big lot, the mansions' among the patricians, MansionTest.)
   private static final Set<String> RICH_EXTRA = Set.of("well", "latrine", "midden");
   /** Blocks added to WORKS_APART for a town's small works (see near). */
   private static final double APART_SLACK = 10.0;
   /**
    * Blocks of a town's ground (inside its walls) to each small work: one about every 100 blocks (the user's pick of
    * 2026-10-29); the big ones, washhouses and pavilions, every 200 (the user's "density" pick, ~19:10).
    */
   private static final double WELL_AREA = 100.0 * 100.0;
   private static final double BIG_AREA = 200.0 * 200.0;
   private static final Set<String> BIG = Set.of("washhouse", "village_pavilion");

   /**
    * ChatGPT's landmark kinds built from these specs (docs/CHATGPT-MERGE.md): footprints along the world's axes (the
    * guardhouse, barracks, granary and bathhouse too since 2026-10-16: their builders need 8 x 9, 20 x 10, 10 x 16 and
    * 12 x 12, which slanting strips seldom gave them; the user's Core item "landmarks as straight as possible").
    */
   private static final Set<String> SQUARED = Set.of("town_hall", "guild_hall", "tavern", "inn", "church", "guardhouse", "barracks",
      "granary", "bathhouse", "well", "latrine", "midden", "washhouse", "village_pavilion");
   /**
    * Kinds kept at least SPREAD_APART from another of their kind (the user's LM-1, "1 in every 200 meters on a settlement,
    * but make sure theres atleast 1 of each kind inside the walls"; the pick "Same kind 200 apart", 2026-10-31,
    * docs/picks/core-lm1-spacing.json). Inns (one by each gate), guardhouses (at the gates), churches (SACRED_APART) and
    * the small works (their own density) keep their own rules.
    */
   static final Set<String> SPREAD = Set.of("guild_hall", "tavern", "barracks", "granary", "bathhouse", "wizard_tower", "town_hall");
   static final double SPREAD_APART = 200.0 / U;
   /** Kinds never placed outside a walled settlement's walls (LM-3). */
   private static final Set<String> INSIDE_ONLY = Set.of("town_hall", "guild_hall");
   /** Kinds built small outside the walls: their least site, two storeys (LM-3). */
   private static final Set<String> SMALL_OUTSIDE = Set.of("inn", "tavern");
   /** Churches, chapels and cathedrals stand at least this far apart (units: 350 blocks; 0y.23). */
   static final double SACRED_APART = 350.0 / U;
   /** How far a church's building may stand from the middle of its lot's front, and a cathedral's from its ward's. */
   static final double SACRED_SLACK = 24.0 / U;
   /** Landmarks of a kind are kept this far apart (units: about 110 blocks), each unit closer costing APART_COST. */
   private static final double APART = 40.0;
   private static final double APART_COST = 6.0;
   /**
    * A tavern stands at least this far from every inn (LM-2, 64 blocks between the buildings; 80 between their lots' middles,
    * as an inn's building stands deep in its lot: at 64, two pairs of a city were 55 and 61 apart).
    */
   static final double INN_APART = 80.0 / U;
   /** What a lot outside the walls costs a SPREAD kind none of which stands inside yet (LM-1). */
   static final double INSIDE_FIRST = 500.0;
   /** How strongly the major landmarks are drawn to the town hall (score per unit of distance). */
   private static final double MAJOR_PULL = 0.5;
   /** At most so many lots behind a landmark's lot taken for its depth (their houses go). */
   private static final int BACK_LOTS = 4;

   /**
    * The site each of ChatGPT's kinds is given (blocks: {least width along the street, least depth, most width, most
    * depth}): the room its builder asks for (LandmarkBuilder's "needs ...") and two blocks more each way (a slanting
    * street's frame loses a block or two), no more than makes a well-proportioned building (the user's screenshots of
    * 2026-10-17: "landmarks too wide", a church as wide as long under a great pyramid of roof; "landmarks too thing and
    * too long"). A church's site at least half again as deep as wide: its tower church wants 10 x 20.
    */
   private static final java.util.Map<String, double[]> SITE = java.util.Map.ofEntries(
      java.util.Map.entry("town_hall", new double[]{18, 17, 24, 24}),
      java.util.Map.entry("guild_hall", new double[]{14, 14, 19, 20}),
      java.util.Map.entry("tavern", new double[]{13, 14, 16, 17}),
      java.util.Map.entry("inn", new double[]{16, 15, 20, 22}),
      java.util.Map.entry("church", new double[]{11, 21, 14, 28}),
      java.util.Map.entry("barracks", new double[]{22, 12, 26, 16}),
      java.util.Map.entry("granary", new double[]{12, 18, 15, 22}),
      java.util.Map.entry("bathhouse", new double[]{14, 14, 18, 18}),
      java.util.Map.entry("guardhouse", new double[]{10, 11, 13, 14}),
      java.util.Map.entry("well", new double[]{11, 13, 13, 15}),
      java.util.Map.entry("latrine", new double[]{17, 17, 25, 19}),
      java.util.Map.entry("midden", new double[]{19, 18, 27, 20}),
      java.util.Map.entry("washhouse", new double[]{19, 23, 29, 27}),
      java.util.Map.entry("village_pavilion", new double[]{19, 21, 27, 29}));
   /**
    * A great building keeps this far (blocks) from the outer wall's line: a moat and its banks run there in cities,
    * capitals and moat towns, and a lot in their way is left open (its building lost); and INNER_KEEP from every other
    * wall (the inner rings, the castle's): by a wall its site is turned to follow it or cut for a tower or a stair, and
    * comes out too small for its builder.
    */
   private static final double WALL_KEEP = 16.0;
   private static final double INNER_KEEP = 8.0;
   /** Outside the walls a great building keeps this far (blocks) from a gate: a barbican's court and its moat stand there. */
   private static final double GATE_KEEP = 44.0;
   /** A landmark that finds no fitting site on its best lot tries the next best, so many times. */
   private static final int TRIES = 12;

   private final Fabric fabric;
   private final Model model;
   /** (Not final: the wells take their own stream while placed, see publicBuildings.) */
   private Rnd rnd;
   private final Set<Lot> taken = new HashSet<>();
   /** Where each kind of landmark already stands: the same kind keeps its distance (parishes, taverns, towers). */
   private final java.util.Map<String, List<Point>> placed = new java.util.HashMap<>();
   /** The kinds of which one stands inside the walls (LM-1). */
   private final Set<String> inside = new HashSet<>();
   /** The wards' blocks joined over their lanes for a mansion (join): their ground is their outline, lanes and all. */
   private final Set<Block> joined = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
   /** Whether each lot lies by a wall (byWall), worked out once. */
   private final java.util.Map<Lot, Boolean> walled = new java.util.IdentityHashMap<>();

   private Landmarks(Fabric fabric, Model model, Rnd rnd) {
      this.fabric = fabric;
      this.model = model;
      this.rnd = rnd;
   }

   public static void reserve(Fabric fabric, Model model, Rnd rnd) {
      Landmarks l = new Landmarks(fabric, model, rnd);
      // (The landmarks already set, a capital's arena's tavern and inn (Countryside.arenaFirst): the town's keep their
      // distance from them, LM-1 and LM-2; the first of a kind inside the walls still wherever it fits best.)
      for (Lot lot : fabric.lots) {
         if (lot.use == Lot.Use.LANDMARK && ("tavern".equals(lot.landmark) || "inn".equals(lot.landmark)) && lot.footprint != null) {
            l.placed.computeIfAbsent(lot.landmark, k -> new ArrayList<>()).add(mid(lot));
         }
      }

      l.wardLandmarks();
      l.publicBuildings();
      l.clearOpenLotsOfLandmarks();
   }

   /**
    * S2: an open lot (no house on it) a landmark's lot lies over is cut back to what is left (dropped where too little
    * is): a landmark's closed-over pad can reach into the open lots given back beside it, and the lots then overlapped
    * in their block (FabricTest, the harbour's set-back gate wards).
    */
   private void clearOpenLotsOfLandmarks() {
      for (Block block : this.fabric.blocks) {
         for (Lot mark : new ArrayList<>(block.lots)) {
            if (mark.use != Lot.Use.LANDMARK || mark.shape == null || mark.shape.size() < 3) {
               continue;
            }

            for (Lot built : new ArrayList<>(block.lots)) {
               if (built == mark || built.use == Lot.Use.LANDMARK || built.footprint == null && built.sheds.isEmpty() || built.shape == null || built.shape.size() < 3) {
                  continue;
               }

               // (A built lot: the landmark's pad cut back off it where its own building stays whole, else the lot cut
               // back off the pad where its house does; a gate ward's well reached over three shops, FabricTest.)
               Geometry b = Geo.of(built.shape);
               Geometry m = Geo.of(mark.shape);
               if (Geo.intersection(b, m).getArea() < 1e-6) {
                  continue;
               }

               Polygon cut = Geo.largest(Geo.difference(m, b));
               if (cut != null && this.keeps(cut, mark.footprint)) {
                  mark.shape = cut;
                  continue;
               }

               Polygon rest = Geo.largest(Geo.difference(b, m));
               if (rest != null && this.keeps(rest, built.footprint)) {
                  built.shape = rest;
               }
            }

            Geometry over = Geo.of(mark.shape);
            for (Lot open : new ArrayList<>(block.lots)) {
               if (open == mark || open.use == Lot.Use.LANDMARK || open.footprint != null || !open.sheds.isEmpty() || open.shape == null || open.shape.size() < 3) {
                  continue;
               }

               Geometry g = Geo.of(open.shape);
               if (Geo.intersection(g, over).getArea() < 1e-6) {
                  continue;
               }

               Polygon rest = Geo.largest(Geo.difference(g, over));
               if (rest != null && Math.abs(rest.square()) >= GIVE_AREA) {
                  open.shape = rest;
               } else {
                  block.lots.remove(open);
                  this.fabric.lots.remove(open);
               }
            }
         }
      }
   }

   /** Whether a lot's shape still holds its building's footprint (inside to a tenth of FabricTest's bound; none: kept). */
   private boolean keeps(Polygon shape, Polygon footprint) {
      if (footprint == null || footprint.size() < 3) {
         return true;
      }

      return Geo.difference(Geo.of(footprint), Geo.of(shape)).getArea() < 0.001;
   }

   /** The citadel, the cathedral and the market square as landmark lots (their wards drew their own buildings). */
   private void wardLandmarks() {
      for (Patch patch : this.model.patches) {
         if (patch.ward == null || patch.water) {
            continue;
         }

         String name = switch (patch.ward.type()) {
            case CASTLE -> "citadel";
            case CATHEDRAL -> "cathedral";
            case MARKET -> "market";
            default -> null;
         };
         // (A castle's lot even where its ward drew no buildings: its castle is a template set on the lot (Castles.of), and with
         // no citadel lot its wall stood round bare ground; the user's 33rd list, 1e.6, "missing castle (3)", the game's log
         // of 2026-11-06/07: "a castle wall with no castle: the plan has no citadel plot", three cities and a capital.)
         if (name == null || patch.ward.geometry.isEmpty() && patch.ward.type() != WardType.MARKET && patch.ward.type() != WardType.CASTLE) {
            continue;
         }

         Polygon land = patch.ward.type() == WardType.MARKET ? patch.shape : patch.ward.getCityBlock();
         Lot lot = new Lot(copy(land), null, null, Frontage.PLAZA, Lot.Use.LANDMARK, patch, patch.ward.type());
         lot.landmark = name;
         lot.storeys = name.equals("market") ? 0 : 3;
         List<Polygon> parts = new ArrayList<>(patch.ward.geometry);
         parts.sort(Comparator.comparingDouble(p -> -Math.abs(p.square())));
         if (!parts.isEmpty() && !name.equals("market")) {
            lot.footprint = parts.remove(0);
         }

         // The great church (the user, 2026-10-15: "big cathedrals ... in big settlements"): a rectangle along the
         // world's axes in its block, as big as the tier allows, with room round it for its close and garden, where
         // ChatGPT's builder can raise its aisles, transepts and towers (twin west towers from 24 x 32).
         if (name.equals("cathedral")) {
            int n = this.model.nPatches;
            double a = n >= 26 ? 34.0 : n >= 14 ? 28.0 : 22.0;
            double b = n >= 26 ? 46.0 : n >= 14 ? 38.0 : 30.0;
            // (Never smaller than its smallest template's room (Prebuilt.rooms, 24 x 36): a town's 22 x 30 held none, and its
            // levelled, paved lot of some 57 x 79 stood empty inside the walls; the 35th list's 1g.29, "empty spaces, explain
            // why".)
            double[][] rooms = com.settlements2.core.world.Prebuilt.rooms("cathedral");
            if (rooms.length > 0) {
               double[] least = rooms[rooms.length - 1];
               a = Math.max(a, Math.min(least[0], least[1]));
               b = Math.max(b, Math.max(least[0], least[1]));
            }
            boolean great = n >= 15;
            // In cities and capitals (0s.8): its close four blocks wide where the block allows the whole church, narrower
            // where only that fits it; toward the side of its block nearest the plaza, its close there no wider than the
            // margin (centred in a big block its door was too far from any street for its builder's approach). A town's
            // as before.
            Point plaza = this.model.plaza != null ? this.model.plaza.shape.center() : this.model.center;
            Point toward = great ? nearestOnEdge(land, plaza) : land.centroid();
            // (Clear of the walls' keep-outs and towers first, as Squaring keeps a rectangle only so: a capital's by an
            // inner ring was turned aslant and no template fitted it, 2026-11-03; the user's pick "fix walls and plaza
            // now". The block as before where nothing fits so.)
            Polygon off = this.offWall(land);
            Polygon best = null;
            for (Polygon in : off != null ? List.of(off, land) : List.of(land)) {
               Point to = in == land ? toward : great ? nearestOnEdge(in, plaza) : in.centroid();
               for (double margin : great ? CLOSE : new double[]{CLOSE[0]}) {
                  Polygon r = axisRect(in, to, a, b, margin, -1);
                  r = r != null && in != land && this.byTower(Geo.of(r)) ? null : r;
                  best = r != null && (best == null || room(r) < room(best)) ? r : best;
                  if (best != null && room(best) <= 1) {
                     break;
                  }
               }

               if (best != null) {
                  break;
               }
            }

            Polygon square = best;
            if (square != null) {
               if (lot.footprint != null && !great) {
                  parts.add(lot.footprint);
               }

               lot.footprint = square;
               if (great) {
                  // (Its close open round it: the ward's other buildings left standing in it closed the great church's
                  // way to the street, and its builder found no approach.)
                  parts.clear();
               } else {
                  parts.removeIf(p -> !Geo.intersection(Geo.of(p), Geo.of(square)).isEmpty());
               }
            }

            // (Where its block holds no cathedral as an upright rectangle, the biggest church that fits, else a chapel: the
            // cathedral was left out and its whole levelled, paved block stood empty; the 35th list's 1g.29, the user's pick
            // "Church, else chapel", docs/picks/cathedral-fallback-2026-11-10.json.)
            if (lot.footprint == null || !holds(lot.footprint, "cathedral")) {
               Polygon small = null;
               String instead = null;
               for (String kind : new String[]{"church", "chapel"}) {
                  for (double[] r : com.settlements2.core.world.Prebuilt.rooms(kind)) {
                     for (Polygon in : off != null ? List.of(off, land) : List.of(land)) {
                        Polygon q = axisRect(in, in == land ? toward : in.centroid(), Math.min(r[0], r[1]), Math.max(r[0], r[1]), CLOSE[CLOSE.length - 1], -1);
                        if (q != null && holds(q, r[0] - com.settlements2.core.world.Prebuilt.SPARE, r[1] - com.settlements2.core.world.Prebuilt.SPARE)) {
                           small = q;
                           break;
                        }
                     }

                     if (small != null) {
                        break;
                     }
                  }

                  if (small != null) {
                     instead = kind;
                     break;
                  }
               }

               if (small != null) {
                  Polygon church = small;
                  lot.landmark = instead;
                  lot.footprint = church;
                  parts.removeIf(p -> !Geo.intersection(Geo.of(p), Geo.of(church)).isEmpty());
                  // (Its churchyard in the block, on the side away from it, as the option the user picked promised: the
                  // biggest upright rectangle of YARD at most, YARD_GAP off the church, toward the block's corner farthest
                  // from it; the church keeps the rest, its streets included.)
                  Polygon rest = Geo.largest(Geo.difference(Geo.of(lot.shape), Geo.of(church).buffer(YARD_GAP / U)));
                  if (rest != null) {
                     Point c = church.centroid();
                     Point far = rest.get(0);
                     for (Point v : rest) {
                        far = Point.distance(v, c) > Point.distance(far, c) ? v : far;
                     }

                     Polygon yard = axisRect(rest, far, YARD[0], YARD[1], 0.0, -1);
                     Polygon left = yard == null || !holds(yard, YARD_LEAST, YARD_LEAST) ? null
                        : Geo.largest(Geo.difference(Geo.of(lot.shape), Geo.of(yard)));
                     if (left != null && Geo.of(left).buffer(0.05).contains(Geo.of(church))) {
                        lot.shape = left;
                        parts.removeIf(p -> !Geo.intersection(Geo.of(p), Geo.of(yard)).isEmpty());
                        this.fabric.lots.add(new Lot(yard, null, null, Frontage.NONE, Lot.Use.CEMETERY, patch, patch.ward.type()));
                     }
                  }
               }
            }
         }

         lot.sheds.addAll(parts);
         this.fabric.lots.add(lot);
      }
   }

   /** A churchyard cut from a cathedral's block given a church (blocks): at most YARD, at least YARD_LEAST a side, YARD_GAP off it. */
   private static final double[] YARD = {24.0, 30.0};
   private static final double YARD_LEAST = 9.0;
   private static final double YARD_GAP = 5.0;

   /** Whether the axis rectangle `r` (model units) holds `kind`'s smallest template, either way round. */
   private static boolean holds(Polygon r, String kind) {
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms(kind);
      if (rooms.length == 0) {
         return true;
      }

      double[] least = rooms[rooms.length - 1];
      return holds(r, least[0] - com.settlements2.core.world.Prebuilt.SPARE, least[1] - com.settlements2.core.world.Prebuilt.SPARE);
   }

   /** Whether the axis rectangle `r` (model units) holds w x d blocks, either way round. */
   private static boolean holds(Polygon r, double w, double d) {
      double[] b = box(r);
      double x = (b[2] - b[0]) * U + 0.01;
      double z = (b[3] - b[1]) * U + 0.01;
      return x >= w && z >= d || x >= d && z >= w;
   }

   private void publicBuildings() {
      int houses = 0;
      for (Lot lot : this.fabric.lots) {
         houses += lot.footprint != null && lot.use != Lot.Use.LANDMARK ? 1 : 0;
      }

      int n = this.model.nPatches;
      boolean town = n >= 8;
      boolean city = n >= 14;
      boolean capital = n >= 26;
      Point centre = this.model.plaza != null ? this.model.plaza.shape.centroid() : this.model.center;
      // (S2: a pillagers' site planned as a villagers' town: their buildings in place of the villagers' landmarks, and no
      // nobles' mansion; Model.Options.pillagerKinds.)
      if (this.model.options.pillagerKinds != null) {
         this.pillagers(centre);
         return;
      }

      // The town hall faces the market square (or the nearest busy street), in the administration ward if any.
      // (The nobles' mansion first, in the ward the plan made for it (Model.growMansion): a landmark's lot there before it
      // closed its square, 2026-11-03.)
      this.mansion(centre);
      this.place(TOWN_HALL, lot -> (lot.front == Frontage.PLAZA ? 0.0 : 30.0) + (lot.ward == WardType.ADMINISTRATION ? 0.0 : 10.0)
         + Point.distance(mid(lot), centre) * 0.2);

      // The major landmarks together, in one ward if they can be (the user's 0t.21, 2026-10-16: the guild hall, the town
      // hall, the cathedral if any, else the church): the first guild hall and, with no cathedral, the first church drawn
      // to the town hall.
      List<Point> halls = this.placed.getOrDefault(TOWN_HALL.name(), List.of());
      Point hall = halls.isEmpty() ? null : halls.get(0);

      // Guild halls on the main streets of the merchants' wards.
      int guilds = capital ? 3 : city ? 2 : town ? 1 : 0;
      for (int i = 0; i < guilds; i++) {
         double pull = i == 0 && hall != null ? MAJOR_PULL : 0.0;
         this.place(GUILD_HALL, lot -> (lot.ward == WardType.MERCHANT ? 0.0 : 20.0) + busy(lot) + Point.distance(mid(lot), centre) * 0.1 + this.rnd.nextFloat() * 5.0
            + (pull > 0.0 ? Point.distance(mid(lot), hall) * pull : 0.0));
      }

      // Inns by the gates; taverns on busy streets, about one per sixty buildings.
      // (Twenty to forty-five blocks from the gate, not at it: the lots by a gate are in a moat's way, and the moat takes
      // them. Merge of ChatGPT's inns, 2026-10-15.)
      for (Point gate : this.model.border.gates) {
         this.place(INN, lot -> {
            double d = Point.distance(mid(lot), gate) * U;
            return (d < 20.0 ? (20.0 - d) * 2.0 : d > 45.0 ? d - 45.0 : 0.0) / U + busy(lot) + (lot.ward == WardType.GATE ? 0.0 : 5.0);
         });
      }

      int taverns = Math.max(1, Math.round(houses / 60.0f)) - this.model.border.gates.size();
      // (At least 64 blocks from every inn: the user's 0w.56 and LM-2, 2026-10-31; where no lot is that far, one tavern fewer
      // since 2026-10-31, but the first inside the walls, below.)
      List<Point> inns = this.placed.getOrDefault(INN.name(), List.of());
      for (int i = 0; i < taverns; i++) {
         this.place(TAVERN, lot -> {
            double s = busy(lot) + this.rnd.nextFloat() * 25.0 + (lot.ward == WardType.PATRICIATE ? 20.0 : 0.0);
            // (The first tavern inside a town's walls only as far from the inns as it can: the user's pick "Inside first",
            // 2026-10-31, where a small town's inns by its gates leave no lot inside 64 from them; LM-1 over LM-2.)
            boolean first = this.model.wall != null && this.within(lot) && !this.inside.contains(TAVERN.name());
            for (Point inn : inns) {
               double d = Point.distance(mid(lot), inn);
               s += d < INN_APART ? (first ? 0.0 : Double.POSITIVE_INFINITY) + (INN_APART - d) * APART_COST : 0.0;
            }

            return s;
         });
      }

      // A guardhouse inside each gate of a town wall.
      if (this.model.wall != null) {
         for (Point gate : this.model.wall.gates) {
            this.place(GUARDHOUSE, lot -> lot.patch.withinWalls ? Point.distance(mid(lot), gate) : Double.POSITIVE_INFINITY);
         }
      }

      // Parish churches, about one per five wards, spread over the city (kept apart from each other and from the
      // cathedral), on a street near the middle of their parish.
      List<Point> churches = this.placed.computeIfAbsent(CHURCH.name(), k -> new ArrayList<>());
      boolean cathedral = this.model.patches.stream().anyMatch(p -> p.ward != null && p.ward.type() == WardType.CATHEDRAL);
      if (cathedral) {
         this.model.patches.stream().filter(p -> p.ward != null && p.ward.type() == WardType.CATHEDRAL).forEach(p -> churches.add(p.shape.centroid()));
      }

      // (The cathedrals' own buildings, for the 350 blocks: a cathedral stands off its ward's middle, toward the plaza.)
      List<Point> sacred = new ArrayList<>();
      for (Lot lot : this.fabric.lots) {
         // (And the church or chapel built in a cathedral's block too small for one, 1g.29.)
         if (lot.use == Lot.Use.LANDMARK && ("cathedral".equals(lot.landmark) || lot.ward == WardType.CATHEDRAL && lot.footprint != null)) {
            sacred.add((lot.footprint != null ? lot.footprint : lot.shape).centroid());
         }
      }

      // (With no cathedral the first church stands with the town hall; with one, every church away from the town hall
      // as from the cathedral: 0t.21.)
      int parishes = Math.max(1, Math.round(n / 5.0f));
      for (int i = 0; i < parishes; i++) {
         boolean first = i == 0 && !cathedral && hall != null;
         this.place(CHURCH, lot -> {
            if (!lot.patch.withinCity) {
               return Double.POSITIVE_INFINITY;
            }

            double s = busy(lot) * 0.3 + this.rnd.nextFloat() * 4.0 + Point.distance(mid(lot), centre) * 0.02;
            // (Nor outside the walls where they leave out a ward of the city: LM-3. After the draw, so the stream stays.)
            if (this.outside(lot)) {
               return Double.POSITIVE_INFINITY;
            }

            // (Churches, chapels and the cathedral all of a kind, none within SACRED_APART of another: the user, 2026-10-29,
            // 0y.23. The first always stands; checked after the draw above, so the draws of the rest stay as they were.)
            // (A church's lot is measured at its front, its building a little behind: SACRED_SLACK more for that.)
            for (List<Point> them : List.of(churches, sacred)) {
               for (Point p : them) {
                  if (Point.distance(mid(lot), p) < SACRED_APART + SACRED_SLACK) {
                     return Double.POSITIVE_INFINITY;
                  }
               }
            }

            double d = hall == null ? Double.POSITIVE_INFINITY : Point.distance(mid(lot), hall);
            return s + (first ? d * MAJOR_PULL : cathedral && d < APART ? (APART - d) * APART_COST : 0.0);
         });
      }

      // Barracks fill the military wards' busiest sides.
      for (Patch patch : this.model.patches) {
         if (patch.ward != null && patch.ward.type() == WardType.MILITARY) {
            for (int i = 0; i < 2; i++) {
               this.place(BARRACKS, lot -> lot.patch == patch ? busy(lot) : Double.POSITIVE_INFINITY);
            }
         }
      }

      if (town) {
         this.place(GRANARY, lot -> busy(lot) * 0.5 + Point.distance(mid(lot), centre) * 0.05 + this.rnd.nextFloat() * 10.0);
      }

      if (city) {
         // (Among the patricians round the mansion where there are both, 1f.9.)
         this.place(BATHHOUSE, lot -> busy(lot) + (this.mansionAt() != null ? this.rich(lot.ward, mid(lot)) : Point.distance(mid(lot), centre) * 0.1)
            + this.rnd.nextFloat() * 10.0);
      }

      // The small public works, ChatGPT's prebuilt ones (the user's pick of 2026-10-29, docs/picks/prebuilt-landmarks.json:
      // "1 like every 100ms for towns and up, but 1 extra for rich areas"): of each kind one to about every 100 by 100
      // blocks of the town (washhouses and pavilions every 200), spread apart, off the main streets on lots of about their
      // size; a well more among the patricians. Last, on their own random stream, so nothing planned before them moves.
      // (Market towns too, 4 wards and up: they are towns.)
      if (n >= 4) {
         // (The waterfront first, on its own stream: the docks' blocks are no bigger than its squares, and the small
         // works then find their lots round it.)
         this.waterfront(centre, city);
         // (A city's five widest workshops next, so the small works find their lots round them: wideTrades.)
         if (this.cityTier(city)) {
            this.wideTrades(centre, capital);
         }

         Rnd wr = new Rnd(
            (Double.doubleToLongBits(centre.x) * 31 ^ Double.doubleToLongBits(centre.y) * 17 ^ n) & 0x7fffffffL);
         Rnd keep = this.rnd;
         this.rnd = wr;
         double area = 0.0;
         for (Patch patch : this.model.patches) {
            area += patch.withinCity && !patch.water ? Math.abs(patch.shape.square()) : 0.0;
         }
         double ground = area * U * U;
         boolean rich = this.model.patches.stream().anyMatch(p -> p.ward != null && p.ward.type() == WardType.PATRICIATE);
         for (Spec spec : SMALL) {
            int each = Math.max(1, (int)Math.round(ground / (BIG.contains(spec.name()) ? BIG_AREA : WELL_AREA)));
            // (Not among the patricians but their own extra: their big lots are the mansions', MansionTest.)
            // (Two of a kind WORKS_APART apart at least: the user's 29th list, 1a.18. The score drawn first all the same,
            // so the random stream runs as before.)
            for (int i = 0; i < each; i++) {
               List<Point> set = this.placed(spec.name());
               this.place(spec, lot -> {
                  double v = lot.patch.withinCity && lot.ward != WardType.PATRICIATE ? side(lot) + fit(lot, spec) + wr.nextFloat() * 6.0
                     : Double.POSITIVE_INFINITY;
                  return near(set, lot) ? Double.POSITIVE_INFINITY : v;
               });
            }
            if (rich && RICH_EXTRA.contains(spec.name())) {
               List<Point> set = this.placed(spec.name());
               this.place(spec, lot -> {
                  double v = lot.ward == WardType.PATRICIATE ? side(lot) + fit(lot, spec) + wr.nextFloat() * 6.0 : Double.POSITIVE_INFINITY;
                  return near(set, lot) ? Double.POSITIVE_INFINITY : v;
               });
            }
         }
         this.rnd = keep;
         this.bigWorks(centre, capital ? 2 : city ? 2 : 1, capital ? 3 : city ? 2 : 1);
         // (A mine entrance outside the walls of every town, city and capital: the user's pick of 2026-10-31, "every
         // towns, city, and capital, but outside walls"; plugged, the mineshafts under them come in Extra.)
         this.fabric.outside.add("mine_entrance");
         // (The farmer's and the shepherd's farmsteads among the fields outside, ChatGPT's: the user's pick of 2026-10-31,
         // "Farms out, library in"; a town one of each, a city two farmers, a capital two of each. Countryside.outside.)
         int farmers = city ? 2 : 1;
         int shepherds = capital ? 2 : 1;
         for (int i = 0; i < Math.max(farmers, shepherds); i++) {
            if (i < farmers) {
               this.fabric.outside.add("farmer");
            }

            if (i < shepherds) {
               this.fabric.outside.add("shepherd");
            }
         }
      }

      // Light fantasy: wizards' towers, apart in gardens, on the heights or among the patricians. ChatGPT's mage towers
      // (the user's pick of 2026-10-31, "Replace, bigger plots"): a square cut from a town block (not the patricians': their
      // mansions' lots) for the biggest form the town's size takes (Prebuilt.place sets the biggest that fits); our round
      // tower only where no block has room. Last, on their own random stream, so nothing planned before them moves.
      // (Cities and capitals only, by their tier, not their wards: the planner grows a town to 14 wards at times. LIST-38
      // 1j.4, the user 2026-11-14: "no mage or wizard tower in towns and market towns.")
      String mageTier = this.model != null && this.model.options != null ? this.model.options.tier : null;
      boolean mageCapital = mageTier == null ? capital : mageTier.equals(com.settlements2.core.city.archetype.Tier.CAPITAL.id);
      int towers = mageCapital ? 2 : this.cityTier(city) ? 1 : 0;
      Rnd keepMage = this.rnd;
      this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 11 ^ Double.doubleToLongBits(centre.y) * 5 ^ 0x3a9e) & 0x7fffffffL);
      boolean[] mage = new boolean[towers];
      for (int i = 0; i < towers; i++) {
         mage[i] = this.cut("mage_tower", capital ? MAGE_ROOM : city ? java.util.Arrays.copyOfRange(MAGE_ROOM, 1, 4) : java.util.Arrays.copyOfRange(MAGE_ROOM, 2, 4),
            b -> -(this.model.site == null ? 0.0 : this.model.site.height(b.shape.centroid()) * 0.3) + this.rise(b) * LEVEL_COST
               + this.rich(b.patch.ward.type(), b.shape.centroid()));
      }

      for (int i = 0; i < towers; i++) {
         if (!mage[i]) {
            this.place(WIZARD_TOWER, lot -> (lot.ward == WardType.PATRICIATE ? 0.0 : 15.0) - (this.model.site == null ? 0.0 : this.model.site.height(mid(lot)) * 0.3)
               + this.rich(lot.ward, mid(lot)) + this.rnd.nextFloat() * 8.0);
         }
      }
      this.rnd = keepMage;

      // The librarian's (ChatGPT's reading hall, else its house; the same pick): one in a city or a capital, a square cut
      // from a town block near the middle; none where no block has room. Last, on its own stream; its houses counted.
      if (city) {
         Rnd keepBooks = this.rnd;
         this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 7 ^ Double.doubleToLongBits(centre.y) * 13 ^ 0xb00c) & 0x7fffffffL);
         this.cut("librarian", LIBRARY_ROOM, b -> (this.mansionAt() != null ? this.rich(b.patch.ward.type(), b.shape.centroid())
            : Point.distance(b.shape.centroid(), centre)) + this.rise(b) * LEVEL_COST);
         this.rnd = keepBooks;
      }

      // The other trades' shops and workshops, ChatGPT's (17 to 43 blocks wide: no shop lot holds one): the user's pick of
      // 2026-11-12 (docs/picks/interiors-docks-2026-11-12.json big_trades_fit), "Join lots only", as the stables, a square
      // cut from a town block taking the houses it touches. Claude's reading of the count: one of each trade in a town, two
      // in a city or a capital, about half of them in a market town; the shops near the middle, the workshops out toward
      // the edge; none where no block has room (that lot's trade stays our own shop). Last, on their own stream.
      if (n >= 4) {
         Rnd keepTrades = this.rnd;
         this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 19 ^ Double.doubleToLongBits(centre.y) * 23 ^ 0x7ade) & 0x7fffffffL);
         int each = city ? 2 : 1;
         for (int i = 0; i < each; i++) {
            for (String kind : BIG_TRADES) {
               if (!town && !this.rnd.bool(0.5)) {
                  continue;
               }

               if (com.settlements2.core.world.Prebuilt.rooms(kind).length == 0) {
                  continue;
               }

               // (The smiths', the mason's and the tannery's, 31 to 35 blocks across, find no town block (more lots, up
               // to 32, found none either). Not cut to fit (the user, 2026-11-12, after the cut copies: "ok dont cut them,
               // i dont want all types of shops spawning in towns then"): none in a town or a market town; in a city or a
               // capital the first of each before the small works (wideTrades), a second here where a block holds it.)
               boolean wide = WIDE_TRADES.contains(kind);
               if (wide && (!this.cityTier(city) || i == 0)) {
                  continue;
               }

               boolean shop = BIG_SHOPS.contains(kind);
               ToDoubleFunction<Block> score = b -> (shop ? 1.0 : -1.0) * Point.distance(b.shape.centroid(), centre) + this.rise(b) * LEVEL_COST;
               this.cut(kind, rooms(kind, this.model), score, null, BIG_LOTS);
            }
         }

         this.rnd = keepTrades;
      }

      // (A capital's arena stands outside the walls since 2026-10-29: Countryside.arena.)
   }

   /**
    * Whether the settlement is a city or a capital by its tier, `city` (its wards) where it has none: the planner grows a
    * town to a city's 14 wards at times, and the five widest workshops stay out of towns (the user, 2026-11-12: "i dont
    * want all types of shops spawning in towns then, atleast they would spawn in cities and capitals right?").
    */
   private boolean cityTier(boolean city) {
      String tier = this.model != null && this.model.options != null ? this.model.options.tier : null;
      return tier == null ? city
         : tier.equals(com.settlements2.core.city.archetype.Tier.CITY.id) || tier.equals(com.settlements2.core.city.archetype.Tier.CAPITAL.id);
   }

   /**
    * A city's or a capital's five widest workshops (WIDE_TRADES), one of each, before the small works (the user's pick of
    * 2026-11-12, docs/picks/interiors-docks-2026-11-12.json five_big_workshops_room, "Five before small works": placed
    * after them, a square of 37 x 40 and its way to the street met a well's, a latrine's, a midden's or a washhouse's lot
    * in nearly every ward, 1075 of 1600 tries, and the cities got none). On a town block where one holds it, else on a
    * ward's blocks joined over the lanes between them, as the mansion's (joinCut; "Join two blocks in cities",
    * five_big_workshops_cities), the outermost ward first. One form each since 2026-11-12 (the user: "Capitals use the small
    * form"; the bigger "works" forms are in docs/backup/works-forms-2026-11-12/). On their own random stream, so nothing
    * planned before them moves.
    */
   private void wideTrades(Point centre, boolean capital) {
      Rnd keep = this.rnd;
      this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 29 ^ Double.doubleToLongBits(centre.y) * 7 ^ 0x51de) & 0x7fffffffL);
      for (String kind : WIDE_TRADES) {
         double[][] rooms = rooms(kind, this.model);
         if (rooms.length == 0) {
            continue;
         }

         ToDoubleFunction<Block> score = b -> -Point.distance(b.shape.centroid(), centre) + this.rise(b) * LEVEL_COST;
         if (this.cut(kind, rooms, score, null, BIG_LOTS)) {
            continue;
         }

         double[][] joined = capital ? rooms : new double[][]{rooms[rooms.length - 1]};
         List<Patch> wards = new ArrayList<>();
         for (Patch patch : this.model.patches) {
            if (patch != this.model.mansion && patch.withinCity && !patch.water && patch.ward != null) {
               wards.add(patch);
            }
         }

         wards.sort(Comparator.comparingDouble(p -> -Point.distance(p.shape.centroid(), centre)));
         for (Patch patch : wards) {
            if (this.joinCut(kind, joined, score, patch)) {
               break;
            }
         }
      }

      this.rnd = keep;
   }

   /** The trades built from ChatGPT's big templates on squares of their own (2026-11-12): the shops, then the workshops. */
   public static final List<String> BIG_SHOPS = List.of("armour_shop", "weapon_shop", "tool_shop", "butcher", "fishmonger", "leather_goods", "ranger",
      "apothecary", "baker");
   public static final List<String> BIG_TRADES = java.util.stream.Stream.concat(BIG_SHOPS.stream(), java.util.stream.Stream.of("armourer",
      "weaponsmith", "toolsmith", "mason", "fletcher", "tannery", "cartographer", "fisherman")).toList();
   /** The big trades too wide for any town block (31 to 35 blocks): cities' and capitals' only, on joined blocks. */
   public static final List<String> WIDE_TRADES = List.of("armourer", "weaponsmith", "toolsmith", "mason", "tannery");

   /** The pillagers' buildings' landmark names begin so (PillagerKinds.landmark). */
   public static final String PILLAGER = "pillager_";

   /**
    * S2: a pillagers' site planned as a villagers' town (Model.Options.pillagerKinds; the redesign,
    * docs/PILLAGERS-REDESIGN.md, the user's pick pillager_kinds): its buildings in place of the villagers' landmarks, each
    * its template's square cut from a town block inside the walls, in their order: the centre (the fortress's captain's
    * mansion) nearest the market square, the rest round it, the levellest blocks first. None outside the walls; no
    * random draws. A site with a fort (the citadel's, Model.Options.pillagerFort) has its square first, by the market
    * square (pillagerFort), the buildings off it (PillagerPlanner lays out the fort's own inside: the town's blocks
    * there held its buildings badly, the forge left out of three in four, 2026-11-04).
    */
   private void pillagers(Point centre) {
      boolean walled = this.model.wall != null;
      Geometry off = null;
      if (this.model.options.pillagerFort > 0.0) {
         Polygon fort = this.pillagerFort(centre);
         this.fabric.pillagerFort = fort;
         if (fort == null) {
            // (No fort: it and all it holds short, so the planner tries a bigger plan before one without.)
            this.fabric.pillagersShort.add(FORT);
            this.fabric.pillagersShort.addAll(this.model.options.pillagerFortKinds);
         } else {
            off = Geo.of(fort).buffer((FORT_WALL / 2.0 + FORT_MARGIN) / U);
         }
      }

      boolean first = true;
      Geometry keepOff = off;
      for (String kind : this.model.options.pillagerKinds) {
         double[] room = this.model.options.pillagerRooms.get(kind);
         if (room == null) {
            continue;
         }

         // (The fighting pit's well pulled to the square as the mansion is: 1a.3, PillagerKinds.byPit. Not its supply
         // depot, a big building: pulled, it took lots the mansion and the barracks needed, across 24 fortresses and
         // citadels.)
         double pull = first || com.settlements2.core.city.PillagerKinds.byPit(kind) && com.settlements2.core.city.PillagerKinds.work(kind) ? 1.0 : 0.1;
         ToDoubleFunction<Block> score = b -> walled && !b.patch.withinWalls || keepOff != null && Geo.of(b.shape).intersects(keepOff)
            ? Double.POSITIVE_INFINITY : Point.distance(b.shape.centroid(), centre) * pull + this.rise(b) * LEVEL_COST;
         // (Anything else thrown while one is cut: that one short, so the planner tries a bigger plan, not a site that
         // seems whole and holds none.)
         boolean done;
         try {
            done = this.cut(kind, new double[][]{room}, score, null, first ? MANSION_LOTS : BIG_LOTS);
         } catch (RuntimeException e) {
            done = false;
         }

         // (Short inside: the planner tries a bigger plan first; the biggest it may make sets it just outside the walls, as
         // the villagers' big ones, Countryside.outside.)
         if (!done) {
            this.fabric.pillagersShort.add(kind);
            this.fabric.outside.add(kind);
         }

         first = false;
      }
   }

   /** What a pillagers' site lacks with no room for its fort (Fabric.pillagersShort). */
   public static final String FORT = "pillager_fort";
   /** The fort's wall's thickness (blocks: an inner ring's, WallLayout.profile). */
   public static final double FORT_WALL = 3.0;
   /**
    * How far (blocks) the fort's wall keeps off the town's walls, and from the market square's middle (the fighting
    * pit's ground: the large pit 23 across and a ring round it; the rest of the square may lie inside the fort, the
    * square 60 across and the fort beside the whole of it fitted only towns 450 across, 2026-11-04).
    */
   private static final double FORT_OFF_WALL = 8.0;
   public static final double FORT_OFF_MIDDLE = 22.0;
   /** How far (blocks) the site's other buildings keep off the fort's wall. */
   private static final double FORT_MARGIN = 6.0;
   /** At most so many of a fort's square's samples (13 x 13) may stand in water. */
   private static final int FORT_WET = 2;

   /** The fort's square's places are tried this far apart (model units), and what a block of its rise and of its way to
    * the pit's ground costs it. */
   private static final double FORT_STEP = 1.0;
   private static final double FORT_RISE_COST = 1.0;
   private static final double FORT_FAR_COST = 0.5;
   /**
    * How far (blocks) the fort's middle may stand off the market square's line square on before that costs it as far
    * (its gate keeps near its side's middle, PillagerPlanner.fortSlack: off the line, it opened on a lane 45 blocks
    * from the square, 2026-11-04).
    */
   private static final double FORT_ALIGN = 10.0;

   /**
    * The fort's square (its wall's line, model units; Model.Options.pillagerFort blocks inside it, the user's pick "B:
    * walled fort ~150"), by the market square (round `centre` with none), so the square stays the town's middle with
    * the fighting pit on it before the fort: of the places FORT_STEP apart inside the town's wall (FORT_OFF_WALL in),
    * FORT_OFF_MIDDLE off the square's middle, across no other wall, off the gates' ways in, and dry, the one nearest
    * the pit's ground, most square on to it (FORT_ALIGN) and levellest. (Beside the whole square, square on, it fitted only towns 450 across and their
    * lumpy walls not always, 2026-11-04.) Null where none.
    */
   private Polygon pillagerFort(Point centre) {
      if (this.model.wall == null || this.model.wall.shape == null || this.model.wall.shape.size() < 3) {
         return null;
      }

      double half = (this.model.options.pillagerFort + FORT_WALL) / U / 2.0;
      double[] pb = this.model.plaza != null ? box(this.model.plaza.shape) : new double[]{centre.x, centre.y, centre.x, centre.y};
      double mx = (pb[0] + pb[2]) / 2.0;
      double mz = (pb[1] + pb[3]) / 2.0;
      double pit = FORT_OFF_MIDDLE / U;
      Geometry border = Geo.of(this.model.wall.shape).buffer(-FORT_OFF_WALL / U);
      double[] wb = box(this.model.wall.shape);
      double keep = FORT_OFF_WALL / U;
      Polygon best = null;
      double bestScore = Double.POSITIVE_INFINITY;
      for (double cx = wb[0] + keep + half; cx <= wb[2] - keep - half; cx += FORT_STEP) {
         for (double cz = wb[1] + keep + half; cz <= wb[3] - keep - half; cz += FORT_STEP) {
            // (The gap between the square and the pit's ground, a box round the square's middle: none may overlap.)
            double gx = Math.max(0.0, Math.abs(cx - mx) - half - pit);
            double gz = Math.max(0.0, Math.abs(cz - mz) - half - pit);
            if (gx <= 0.0 && gz <= 0.0) {
               continue;
            }

            double far = (Fast.hypot(gx, gz) + Math.max(0.0, (gx >= gz ? Math.abs(cz - mz) : Math.abs(cx - mx)) - FORT_ALIGN / U)) * U;
            if (far * FORT_FAR_COST >= bestScore) {
               continue;
            }

            Polygon sq = new Polygon(List.of(new Point(cx - half, cz - half), new Point(cx + half, cz - half), new Point(cx + half, cz + half),
               new Point(cx - half, cz + half)));
            Geometry g = Geo.of(sq);
            if (!border.contains(g) || this.onGateWay(g)) {
               continue;
            }

            boolean across = false;
            for (com.settlements2.core.watabou.building.CurtainWall w : this.model.walls()) {
               across |= w != null && w != this.model.wall && w.shape != null && w.shape.size() >= 3 && Geo.of(w.shape).getBoundary().intersects(g);
            }

            if (across) {
               continue;
            }

            int wet = 0;
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            if (this.model.site != null) {
               for (int i = 0; i <= 12; i++) {
                  for (int j = 0; j <= 12; j++) {
                     Point q = new Point(cx - half + half * i / 6.0, cz - half + half * j / 6.0);
                     wet += this.model.site.water(q) ? 1 : 0;
                     double h = this.model.site.height(q);
                     lo = Math.min(lo, h);
                     hi = Math.max(hi, h);
                  }
               }
            }

            if (wet > FORT_WET) {
               continue;
            }

            double sc = far * FORT_FAR_COST + (this.model.site != null ? hi - lo : 0.0) * FORT_RISE_COST;
            if (sc < bestScore) {
               bestScore = sc;
               best = sq;
            }
         }
      }

      return best;
   }

   /** The nobles' mansions' kinds, our own templates (the user's picks of 2026-11-03, docs/picks/core-0y4-landmarks.json mansion_merge). */
   public static final Set<String> MANSIONS = Set.of("mansion", "mansion_fortified");
   /** At most so many lots a mansion's square may take (their houses go; what it does not need goes back as lots). */
   private static final int MANSION_LOTS = 48;
   /** What a block outside the nobles' ward costs the plain mansion's square (cut's score units). */
   private static final double NOBLES_FIRST = 30.0;
   /** What a unit off its ward's middle costs the mansion's square there (1f.9; a block's rise costs LEVEL_COST). */
   private static final double HEART_PULL = 0.5;
   /**
    * The rich landmarks drawn round the mansion among the patricians (1f.9): the bathhouse, the mage's or wizard's tower and
    * the library; RICH_PULL is what a lot or block outside the nobles' ward costs them, and RICH_NEAR what a unit off the
    * mansion does.
    */
   static final Set<String> RICH = Set.of("bathhouse", "mage_tower", "wizard_tower", "librarian");
   private static final double RICH_PULL = 25.0;
   private static final double RICH_NEAR = 0.3;

   /** Where the nobles' mansion stands (null: none, or no nobles' ward). */
   private Point mansionAt() {
      if (this.model.patches.stream().noneMatch(p -> p.ward != null && p.ward.type() == WardType.PATRICIATE)) {
         return null;
      }

      for (String m : MANSIONS) {
         List<Point> at = this.placed.getOrDefault(m, List.of());
         if (!at.isEmpty()) {
            return at.get(0);
         }
      }

      return null;
   }

   /** A rich landmark's pull toward the mansion among the patricians (1f.9): 0 where there is none. */
   private double rich(WardType ward, Point at) {
      Point m = this.mansionAt();
      return m == null ? 0.0 : (ward == WardType.PATRICIATE ? 0.0 : RICH_PULL) + Point.distance(at, m) * RICH_NEAR;
   }

   /**
    * The nobles' mansion (the user's picks of 2026-11-03, docs/picks/core-0y4-landmarks.json mansion_merge: "1 per
    * settlements towns and up", "Every one without a castle", "inside only, make adjustments if it doesnt fit"): one a
    * settlement, its template's square cut from a town block inside the walls. A town, city or capital with a castle has
    * the plain one, in the nobles' ward where there is one; a town or market town without a castle the fortified one in
    * its stead. Never outside the walls. Before the waterfront and the big works, which want the same big blocks; on its
    * own random stream.
    */
   private void mansion(Point centre) {
      boolean castle = this.fabric.lots.stream().anyMatch(l -> "citadel".equals(l.landmark));
      // (By the settlement's tier, Model.Options: the plain one towns and up, the fortified one market towns too.)
      String kind = !castle ? this.model.options.mansionFortified != null ? "mansion_fortified" : null
         : this.model.options.mansionPlain != null ? "mansion" : null;
      if (kind == null) {
         return;
      }

      Rnd keep = this.rnd;
      this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 3 ^ Double.doubleToLongBits(centre.y) * 19 ^ 0x4a51) & 0x7fffffffL);
      boolean walled = this.model.wall != null;
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms(kind);
      // (In the middle of the nobles' ward, the user's 34th list, 1f.9: "on rich/fancy/noble wards/segments, put mansion in
      // the center, then rich landmarks around it and fill in the empty space left with appropriate houses"; it was the
      // block nearest the town's middle.)
      Point heart = this.model.mansion != null ? this.model.mansion.shape.centroid() : centre;
      ToDoubleFunction<Block> score = b -> walled && !b.patch.withinWalls ? Double.POSITIVE_INFINITY
         : (b.patch == this.model.mansion || b.patch.ward.type() == WardType.PATRICIATE ? 0.0 : NOBLES_FIRST)
            + Point.distance(b.shape.centroid(), b.patch == this.model.mansion ? heart : centre) * (b.patch == this.model.mansion ? HEART_PULL : 0.1)
            + this.rise(b) * LEVEL_COST;
      // (In the ward the plan made for it first (Model.growMansion), on one of its blocks, else on its blocks joined.)
      Patch own = this.model.mansion;
      boolean done = false;
      if (own != null) {
         List<Block> blocks = new ArrayList<>();
         for (Block b : this.fabric.blocks) {
            if (b.patch == own) {
               blocks.add(b);
            }
         }

         done = this.cut(kind, rooms, score, null, MANSION_LOTS, blocks) || this.joinCut(kind, rooms, score, own);
      }

      done = done || this.cut(kind, rooms, score, null, MANSION_LOTS);
      if (!done) {
         // (Where no block holds its square (the user: "make adjustments if it doesnt fit"): a ward's blocks joined over the
         // lanes between them, the best ward first; the lanes then stop at its grounds. A square on the world's axes seldom
         // fits one block of a slanting ward: 7 of 19 towns, 2026-11-03.)
         List<Patch> wards = new ArrayList<>();
         for (Patch patch : this.model.patches) {
            if (patch != own && patch.withinCity && !patch.water && patch.ward != null) {
               wards.add(patch);
            }
         }

         wards.sort(Comparator.comparingDouble(p -> Point.distance(p.shape.centroid(), centre)));
         for (Patch patch : wards) {
            if (this.joinCut(kind, rooms, score, patch)) {
               done = true;
               break;
            }
         }
      }

      // (Still none: the planner plans the town bigger, CityPlanner.plan.)
      this.fabric.mansionMissing = !done;
      this.rnd = keep;
   }

   /** Kind's square on patch's blocks joined (join); false (nothing changed) where they do not hold it. */
   private boolean joinCut(String kind, double[][] rooms, ToDoubleFunction<Block> score, Patch patch) {
      Block m = this.join(patch);
      if (m == null || Double.isInfinite(score.applyAsDouble(m))) {
         return false;
      }

      this.joined.add(m);
      if (this.cut(kind, rooms, score, null, MANSION_LOTS, List.of(m))) {
         this.joinIn(m, kind);
         return true;
      }

      this.joined.remove(m);
      return false;
   }

   /**
    * Patch's blocks as one (mansion), joined over the lanes between them: its outline, the street sides of its blocks
    * (not their lanes') and all their lots; null where it has fewer than two blocks.
    */
   private Block join(Patch patch) {
      List<Block> parts = new ArrayList<>();
      for (Block b : this.fabric.blocks) {
         if (b.patch == patch && !b.lots.isEmpty()) {
            parts.add(b);
         }
      }

      if (parts.size() < 2) {
         return null;
      }

      Geometry g = Geo.F.createPolygon();
      for (Block b : parts) {
         g = Geo.union(g, Geo.of(b.shape));
      }

      double close = Fabric.LANE * 0.6;
      Geometry closed = g.buffer(close).buffer(-close);
      Polygon shape = Geo.largest(closed);
      if (shape == null) {
         return null;
      }

      // S2: (1j.27: a ward's blocks that do not join into one piece: only those of its largest piece are joined, the others
      // keep their own lots; the joined block's shape was that piece, and the other pieces' lots stood outside it, FabricTest's
      // lots in their blocks. Refusing the whole ward cost the market towns their mansions' and halls' joins: MarketTownTest,
      // TierSizeTest.)
      if (Geo.polygons(closed).size() > 1) {
         Geometry main = Geo.of(shape);
         parts.removeIf(b -> Geo.intersection(Geo.of(b.shape), main).getArea() < Math.abs(b.shape.square()) * 0.9);
         if (parts.size() < 2) {
            return null;
         }

         g = Geo.F.createPolygon();
         for (Block b : parts) {
            g = Geo.union(g, Geo.of(b.shape));
         }

         shape = Geo.largest(g.buffer(close).buffer(-close));
         if (shape == null) {
            return null;
         }
      }

      List<Block.Side> sides = new ArrayList<>();
      for (Block b : parts) {
         for (Block.Side side : b.sides) {
            if (side.faces() != Frontage.LANE) {
               sides.add(side);
            }
         }
      }

      Block m = new Block(Fabric.ccw(shape), sides, patch);
      for (Block b : parts) {
         m.lots.addAll(b.lots);
      }

      return m;
   }

   /**
    * Joined block m, where kind's square was cut, in its blocks' stead (join); the lanes through its ward stopped at the
    * landmark's lot.
    */
   private void joinIn(Block m, String kind) {
      this.fabric.blocks.removeIf(b -> b.patch == m.patch);
      this.fabric.blocks.add(m);
      Lot at = null;
      for (Lot l : m.lots) {
         l.block = m;
         at = kind.equals(l.landmark) ? l : at;
      }

      if (at == null) {
         return;
      }

      Geometry keepOut = Geo.of(at.shape);
      List<Point[]> lanes = new ArrayList<>();
      for (Point[] lane : this.fabric.lanes) {
         Geometry line = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{new org.locationtech.jts.geom.Coordinate(lane[0].x, lane[0].y),
            new org.locationtech.jts.geom.Coordinate(lane[1].x, lane[1].y)});
         if (!line.intersects(keepOut)) {
            lanes.add(lane);
            continue;
         }

         Geometry rest = line.difference(keepOut);
         for (int i = 0; i < rest.getNumGeometries(); i++) {
            org.locationtech.jts.geom.Coordinate[] c = rest.getGeometryN(i).getCoordinates();
            if (c.length >= 2 && c[0].distance(c[c.length - 1]) > 1.0) {
               lanes.add(new Point[]{new Point(c[0].x, c[0].y), new Point(c[c.length - 1].x, c[c.length - 1].y)});
            }
         }
      }

      this.fabric.lanes.clear();
      this.fabric.lanes.addAll(lanes);
   }

   /**
    * The big prebuilt ones, ChatGPT's stables and building sites (the user's picks of 2026-10-30,
    * docs/picks/prebuilt-landmarks.json: "Inside, replacing houses"; "Outside the walls there" where no block has room):
    * `stables` and `sites` squares on the world's axes cut from town blocks, each taking every house lot it touches; the
    * stables first, near a gate, the building sites out at the edge. What finds no room goes in the fabric's `outside` for
    * Countryside to set just outside the walls. On their own random stream, after the small works, so nothing planned
    * before them moves.
    */
   private void bigWorks(Point centre, int stables, int sites) {
      Rnd keep = this.rnd;
      this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 13 ^ Double.doubleToLongBits(centre.y) * 7 ^ 0x5eed) & 0x7fffffffL);
      List<Point> gates = this.model.wall != null && this.model.wall.gates != null ? this.model.wall.gates : List.of();
      for (int k = 0; k < stables + sites; k++) {
         boolean stable = k < stables;
         String kind = stable ? "stable" : "building_site";
         double[][] sizes = stable ? STABLE_ROOM : SITE_ROOM;
         if (!this.cut(kind, sizes, b -> {
            Point c = b.shape.centroid();
            if (!stable) {
               return -Point.distance(c, centre);
            }

            double d = gates.isEmpty() ? -Point.distance(c, centre) : Double.MAX_VALUE;
            for (Point g : gates) {
               d = Math.min(d, Point.distance(c, g));
            }

            return d;
         })) {
            this.fabric.outside.add(kind);
         }
      }

      this.rnd = keep;
   }

   /** The room (blocks, across x and along z either way round) a stable's and a building site's square must hold: the
    * bigger template (town stable 41 x 47, hall works 45 x 49) first, else the smaller (village stable 33 x 39, house
    * frame 35 x 39), a block round each. (Trimmed to what they build 2026-11-02, tools/claude/prebuilt_trim.py.) */
   static final double[][] STABLE_ROOM = {{43.0, 49.0}, {35.0, 41.0}};
   /** A mage tower's (ChatGPT's): the grand (20 x 21) for a capital, the archmage's (19 x 22) for a city, the adept's
    * (17 x 20) or the apprentice's (15 x 18) in a town; a block round each. (Trimmed to what they build 2026-11-02, tools/claude/prebuilt_trim.py.) */
   static final double[][] MAGE_ROOM = {{22.0, 23.0}, {21.0, 24.0}, {19.0, 22.0}, {17.0, 20.0}};
   /** A librarian's (ChatGPT's): the reading hall (23 x 32), else the house (19 x 26), a block round each. */
   static final double[][] LIBRARY_ROOM = {{25.0, 34.0}, {21.0, 28.0}};
   /**
    * What a block of rise (between a town block's lowest and highest corner) costs a mage tower's or a library's square
    * (in the cut's score units, model units): a template stands on one level, so on a slope it often fits no form.
    */
   private static final double LEVEL_COST = 2.0;

   /** The rise (blocks) from block b's lowest corner to its highest; 0 with no site. */
   private double rise(Block b) {
      if (this.model.site == null) {
         return 0.0;
      }

      double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
      for (Point p : b.shape) {
         double h = this.model.site.height(p);
         lo = Math.min(lo, h);
         hi = Math.max(hi, h);
      }

      return hi - lo;
   }
   static final double[][] SITE_ROOM = {{47.0, 51.0}, {37.0, 41.0}};
   /** A mine entrance's (outside the walls only): the communal one (30 x 30) first, else the village one (29 x 25), a
    * block round each. (Trimmed to what they build 2026-11-02, tools/claude/prebuilt_trim.py.) */
   static final double[][] MINE_ROOM = {{32.0, 32.0}, {31.0, 27.0}};
   /**
    * ChatGPT's waterfront buildings by tier (the user's picks of 2026-10-30/31, docs/picks/prebuilt-landmarks.json
    * `waterfront`, `waterfront_where`, `waterfront_rivers`): a harbour village's, then what a town (a market town too) adds,
    * then a city's and a capital's.
    */
   public static final List<String> WATER_VILLAGE = List.of("net_shop", "smokehouse");
   // (The shipyard from towns up, the user's pick of 2026-10-31 ~09:25, "Towns and up": a town's the small one.)
   static final List<String> WATER_TOWN = List.of("harbourmaster", "warehouse", "harbour_crane", "weighhouse", "ferryhouse", "shipyard");
   static final List<String> WATER_CITY = List.of("lighthouse", "customs_house", "ropewalk", "fish_market");
   /** The ones a town on a river or a lake gets too (the rest on the sea only). */
   static final Set<String> WATER_RIVER = Set.of("net_shop", "smokehouse", "shipyard", "weighhouse", "ropewalk", "fish_market");
   /**
    * Their fronts face the water, not the street (ChatGPT's: the shipyard's slipway and apron, the ferry house's boat bay):
    * on the shore outside the walls only, front to the water (Countryside.outside).
    */
   public static final Set<String> WATER_FACING = Set.of("shipyard", "ferryhouse");
   /**
    * Each one's room (blocks, across its front and back from it; the template's and a block round it): the bigger (port)
    * one first, then the smaller (quay, village) one. A town takes the smaller only. (Trimmed to what they build 2026-11-02, tools/claude/prebuilt_trim.py.)
    */
   public static final java.util.Map<String, double[][]> WATER_ROOM = java.util.Map.ofEntries(
      java.util.Map.entry("net_shop", new double[][]{{45.0, 37.0}, {31.0, 31.0}}),
      java.util.Map.entry("smokehouse", new double[][]{{43.0, 41.0}, {35.0, 33.0}}),
      java.util.Map.entry("harbourmaster", new double[][]{{40.0, 42.0}, {32.0, 34.0}}),
      java.util.Map.entry("warehouse", new double[][]{{47.0, 55.0}, {39.0, 45.0}}),
      java.util.Map.entry("harbour_crane", new double[][]{{22.0, 49.0}, {18.0, 37.0}}),
      java.util.Map.entry("weighhouse", new double[][]{{37.0, 45.0}, {29.0, 37.0}}),
      java.util.Map.entry("ferryhouse", new double[][]{{47.0, 47.0}, {39.0, 39.0}}),
      // (A lighthouse's room as deep as its templates and a block round, every climate's since their front aprons were cut:
      // the 39th list's 1k.37, "trim the extra area around lighthouse structures"; it was a square, 39 and 33.)
      java.util.Map.entry("lighthouse", new double[][]{{39.0, 29.0}, {33.0, 25.0}}),
      java.util.Map.entry("shipyard", new double[][]{{51.0, 59.0}, {42.0, 47.0}}),
      java.util.Map.entry("customs_house", new double[][]{{45.0, 51.0}, {37.0, 41.0}}),
      java.util.Map.entry("ropewalk", new double[][]{{41.0, 79.0}, {33.0, 63.0}}),
      java.util.Map.entry("fish_market", new double[][]{{45.0, 59.0}, {37.0, 47.0}}));

   /** The waterfront kinds a town of this size gets on its water (none with no water). */
   static List<String> waterKinds(Model model, boolean city) {
      if (model.waterbody.isEmpty() && model.rivers.isEmpty()) {
         return List.of();
      }

      boolean sea = model.onSea();
      List<String> kinds = new ArrayList<>(WATER_VILLAGE);
      kinds.addAll(WATER_TOWN);
      if (city) {
         kinds.addAll(WATER_CITY);
      }

      kinds.removeIf(k -> !sea && !WATER_RIVER.contains(k));
      return kinds;
   }

   /** A waterfront kind's rooms for a town of this size, the bigger first. */
   public static double[][] waterRoom(String kind, boolean city) {
      double[][] room = WATER_ROOM.get(kind);
      return city ? room : new double[][]{room[1]};
   }

   /**
    * The waterfront (the user's pick "docks ward, if there isn't enough place then shore outside the walls"): each kind cut
    * from a block of the docks ward on the water, its houses going; what finds no room there goes to Countryside for the
    * shore outside the walls. On its own random stream, before the small works, so the public buildings before it stay.
    */
   private void waterfront(Point centre, boolean city) {
      List<String> kinds = waterKinds(this.model, city);
      if (kinds.isEmpty()) {
         return;
      }

      Rnd keep = this.rnd;
      this.rnd = new Rnd((Double.doubleToLongBits(centre.x) * 7 ^ Double.doubleToLongBits(centre.y) * 13 ^ 0xd0c5) & 0x7fffffffL);
      for (String kind : kinds) {
         if (WATER_FACING.contains(kind) || !this.cut(kind, waterRoom(kind, city), b -> b.patch.ward.type() == WardType.DOCKS && this.model.waterSides(b.patch) > 0 ? 0.0
            : Double.POSITIVE_INFINITY)) {
            this.fabric.outside.add(kind);
         }
      }

      this.rnd = keep;
   }

   /** At most so many lots a big one's square may take (their houses go), and how far (blocks) it may stand off its street. */
   private static final int BIG_LOTS = 16;
   private static final double BIG_REACH = 14.0;

   /**
    * Kind's square on the best town block by `score` (lower is better, with a little for the lots it takes): of `sizes`
    * the first that fits, off the walls' keep-outs, near one of its street sides, touching no landmark; every lot it
    * touches becomes the landmark's lot. False where no block has room.
    */
   private boolean cut(String kind, double[][] sizes, ToDoubleFunction<Block> score) {
      return this.cut(kind, sizes, score, null, BIG_LOTS);
   }

   /**
    * As cut, on `at`'s block only, on its street side, the square drawn toward its frontage's middle, taking at most
    * `most` lots (`at` null: every block and side, as cut).
    */
   private boolean cut(String kind, double[][] sizes, ToDoubleFunction<Block> score, Lot at, int most) {
      return this.cut(kind, sizes, score, at, most, this.fabric.blocks);
   }

   /** As cut, `at` null, on the blocks `among` only. */
   /** A block's lots joined into one shape and kept off the walls (cut), with a fingerprint of the lots' corners and the joining it was made from. */
   private record LotsShape(long print, int count, boolean joined, Polygon shape, Polygon free) {
   }

   /** Each block's joined lots as cut last made them (cut). */
   private final java.util.Map<Block, LotsShape> lotsShapes = new java.util.IdentityHashMap<>();

   /** A fingerprint of the shapes' corners in order (their points can move in place, so not the objects). */
   private static long print(List<Polygon> shapes) {
      long h = 1125899906842597L;
      for (Polygon shape : shapes) {
         h = h * 31 + shape.size();
         for (Point q : shape) {
            h = h * 31 + Double.doubleToLongBits(q.x);
            h = h * 31 + Double.doubleToLongBits(q.y);
         }
      }

      return h;
   }

   private boolean cut(String kind, double[][] sizes, ToDoubleFunction<Block> score, Lot at, int most, List<Block> among) {
      for (double[] size : sizes) {
         Block best = null;
         Polygon bestRect = null;
         Block.Side bestSide = null;
         List<Lot> bestLots = null;
         Geometry bestReach = null;
         double bestScore = Double.POSITIVE_INFINITY;
         for (Block b : at != null ? List.of(at.block) : among) {
            if (b == null || b.patch == null || at == null && !b.patch.withinCity || b.patch.ward == null || b.lots.isEmpty()) {
               continue;
            }

            // (A lot the landmark's own score chose (at) stands wherever that score allows.)
            WardType t = b.patch.ward.type();
            // (The nobles' own ward is the mansions', MANSIONS.)
            if (at == null && (t == WardType.SLUM || t == WardType.PATRICIATE && !MANSIONS.contains(kind) && !RICH.contains(kind) && !kind.startsWith(PILLAGER)
               || t == WardType.MARKET
               || t == WardType.CASTLE
               || t == WardType.CATHEDRAL)) {
               continue;
            }

            // (A block its kind may never stand on (the waterfront's off the docks), before the geometry: the waterfront's
            // squares cost seconds a plan where every block was tried.)
            if (Double.isInfinite(score.applyAsDouble(b))) {
               continue;
            }

            // (Too small even before the walls' keep-outs: cheap, first.)
            double[] box = box(b.shape);
            if (Math.max(box[2] - box[0], box[3] - box[1]) * U < size[1] || Math.min(box[2] - box[0], box[3] - box[1]) * U < size[0]) {
               continue;
            }

            // (The block's lots, not its outline: lanes run through some blocks between their lots. A ward's blocks joined
            // for a mansion (join) over their lanes too.)
            // S2: (Kept per block while its lots and its joining are as they were: every kind and size of landmark tried every
            // block's union again, a lot at a time, and with 1j.27's lots given back the river_bend town planned in 40 s, 17
            // before; the same shape, made once.)
            List<Polygon> shapes = new ArrayList<>();
            for (Lot l : b.lots) {
               if (l.shape != null && l.shape.size() >= 3) {
                  shapes.add(l.shape);
               }
            }

            boolean joinedHere = this.joined.contains(b);
            LotsShape kept = this.lotsShapes.get(b);
            Polygon lotsShape;
            Polygon free;
            long print = print(shapes);
            if (kept != null && kept.joined == joinedHere && kept.count == shapes.size() && kept.print == print) {
               lotsShape = kept.shape;
               free = kept.free;
            } else {
               Geometry ground = joinedHere ? Geo.of(b.shape) : Geo.F.createPolygon();
               for (Polygon shape : shapes) {
                  ground = Geo.union(ground, Geo.of(shape));
               }

               // (S2: a pillagers' building passes over a block whose lots' shapes JTS cannot close (a hole it cannot place,
               // a fortress on hills, 2026-11-03): thrown, the whole landmark pass stopped and the site lost every building.
               // The villagers' as before.)
               try {
                  lotsShape = Geo.largest(ground.buffer(0.2).buffer(-0.2));
               } catch (org.locationtech.jts.geom.TopologyException e) {
                  if (!kind.startsWith(PILLAGER)) {
                     throw e;
                  }

                  continue;
               }

               free = lotsShape == null ? null : this.offWall(lotsShape);
               this.lotsShapes.put(b, new LotsShape(print, shapes.size(), joinedHere, lotsShape, free));
            }

            // (A waterfront one's square round what already stands there: the docks' wells, latrines and taverns.)
            if (free != null && WATER_ROOM.containsKey(kind)) {
               Geometry g = Geo.of(free);
               for (Lot l : b.lots) {
                  if (l.shape != null && l.shape.size() >= 3 && (l.use == Lot.Use.LANDMARK || this.taken.contains(l))) {
                     g = Geo.difference(g, Geo.of(l.shape).buffer(0.3));
                  }
               }

               free = Geo.largest(g);
            }

            if (free == null) {
               continue;
            }

            // (On `at`'s block: drawn toward its own front first, then toward each street side's middle, as near to it as
            // they stand; a lot of the block's taken by another landmark in the way of the first.)
            Point seedFront = at != null && at.frontA != null && at.frontB != null ? new Point((at.frontA.x + at.frontB.x) / 2.0, (at.frontA.y + at.frontB.y) / 2.0)
               : null;
            List<Block.Side> sides = new ArrayList<>();
            List<Point> towards = new ArrayList<>();
            if (seedFront != null && at.side != null) {
               sides.add(at.side);
               towards.add(seedFront);
            }

            for (Block.Side side : b.sides) {
               sides.add(side);
               towards.add(new Point((side.a().x + side.b().x) / 2.0, (side.a().y + side.b().y) / 2.0));
            }

            for (int si = 0; si < sides.size(); si++) {
               Block.Side side = sides.get(si);
               if (side == null || side.faces() == null || !side.faces().fronted || side.faces() == Frontage.WATER || side.faces() == Frontage.WALL
                  || this.underWall(side)) {
                  continue;
               }

               // (The templates' narrow side is their front: it goes along the street, their depth away from it.)
               Point toward = towards.get(si);
               boolean alongX = Math.abs(side.b().x - side.a().x) >= Math.abs(side.b().y - side.a().y);
               Polygon r = axisRect(free, toward, size[0], size[1], 0.0, alongX ? 0 : 1);
               if (r == null) {
                  continue;
               }

               double w = Math.abs(r.get(1).x - r.get(0).x) * U;
               double d = Math.abs(r.get(2).y - r.get(1).y) * U;
               if ((alongX ? w : d) < size[0] - 0.01 || (alongX ? d : w) < size[1] - 0.01) {
                  continue;
               }

               Geometry rg = Geo.of(r);
               Geometry street = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
                  new org.locationtech.jts.geom.Coordinate(side.a().x, side.a().y), new org.locationtech.jts.geom.Coordinate(side.b().x, side.b().y)});
               if (rg.distance(street) * U > BIG_REACH) {
                  continue;
               }

               // (And the ground between it and its street, so its way in runs over its own lot.)
               List<org.locationtech.jts.geom.Coordinate> hull = new ArrayList<>();
               for (Point q : r) {
                  hull.add(new org.locationtech.jts.geom.Coordinate(q.x, q.y));
                  Point on = nearestOnSegment(q, side.a(), side.b());
                  hull.add(new org.locationtech.jts.geom.Coordinate(on.x, on.y));
               }

               Geometry reach = Geo.F.createMultiPointFromCoords(hull.toArray(org.locationtech.jts.geom.Coordinate[]::new)).convexHull();
               List<Lot> lots = new ArrayList<>();
               boolean ok = true;
               for (Lot l : b.lots) {
                  if (l.shape == null || l.shape.size() < 3 || Geo.apart(l.shape, reach)) {
                     continue;
                  }

                  Geometry lotShape = Geo.of(l.shape);
                  if (!lotShape.intersects(reach) || Geo.intersection(lotShape, reach).getArea() < 0.05) {
                     continue;
                  }

                  ok &= l.use != Lot.Use.LANDMARK && !this.taken.contains(l);
                  lots.add(l);
               }

               if (!ok || lots.isEmpty() || lots.size() > most) {
                  continue;
               }

               // (Every half unit of its square dry, as Squaring keeps a square only so: a river city's tavern square over a
               // stream was squared smaller there and its template no longer fitted, 2026-11-02.)
               boolean wet = false;
               for (Point q : com.settlements2.core.city.Footprints.samples(r, 0.5, 0.1)) {
                  wet |= this.model.site != null && this.model.site.water(q);
               }

               if (wet) {
                  continue;
               }

               // (Nor over a gate's way in or a castle's approach, which Squaring keeps clear: a river city's tavern square across
               // its castle's approach was squared smaller there and its template no longer fitted, 2026-11-02. Nor by a wall's
               // tower: a capital's inner rings' towers stand out past INNER_KEEP, and squares by them were turned, 2026-11-03.)
               if (this.onGateWay(rg) || this.byTower(rg)) {
                  continue;
               }

               // (Its square, wherever on the block it went, held to LM-1 as its seed lot was in best().)
               if (SPREAD.contains(kind) && !(at != null && this.within(at) && !this.inside.contains(kind))
                  && this.placed.getOrDefault(kind, List.of()).stream().anyMatch(p -> Point.distance(r.centroid(), p) < SPREAD_APART)) {
                  continue;
               }

               double sc = score.applyAsDouble(b) + lots.size() * 2.0 + this.rnd.nextFloat() * 4.0
                  + (seedFront != null ? Point.distance(r.centroid(), seedFront) * 10.0 : 0.0);
               // (Nor into a gate's pad, whose ground is the gate's street: see onGatePad. After its draw, so the squares
               // tried after it draw as they did and only a square on a pad goes elsewhere.)
               if (this.onGatePad(rg)) {
                  continue;
               }

               // (A side it stands across from before one it only reaches past its end, where its front would be a point:
               // see the front below.)
               double ex = side.b().x - side.a().x;
               double ey = side.b().y - side.a().y;
               double along = ((r.centroid().x - side.a().x) * ex + (r.centroid().y - side.a().y) * ey) / Math.max(1e-9, ex * ex + ey * ey);
               sc += along < 0.0 || along > 1.0 ? ASIDE_COST : 0.0;
               for (Point p : this.placed.getOrDefault(kind, List.of())) {
                  double dd = Point.distance(r.centroid(), p);
                  sc += dd < APART ? (APART - dd) * APART_COST : 0.0;
               }

               if (sc < bestScore) {
                  bestScore = sc;
                  best = b;
                  bestRect = r;
                  bestSide = side;
                  bestLots = lots;
                  bestReach = reach;
               }
            }
         }

         if (best == null) {
            continue;
         }

         // The ground it needs: its square and the way to its street, a little round them. What else of the lots it took
         // reaches their street goes back as lots, their houses kept where they still fit (the user, 2026-11-02: "give back
         // the spare ground for all landmarks and all type of settlements"); the rest is the landmark's yard.
         List<Lot> back = new ArrayList<>();
         Polygon shape = this.padded(Geo.of(bestRect), bestReach, bestLots, this.joined.contains(best) ? Fabric.LANE * 0.6 : 0.3, back, best, !MANSIONS.contains(kind) && !this.joined.contains(best));

         // (A mansion's lot is its square and what it took round it, however they lie: its square stands on its block's lots
         // (free), and none it did not take reaches into it. Held to cover it, a mansion found its square and lost it in 3
         // of 19 towns, 2026-11-03.)
         if (shape == null && MANSIONS.contains(kind)) {
            shape = bestRect;
         }

         if (shape == null || !MANSIONS.contains(kind) && !Geo.of(shape).buffer(0.05).covers(Geo.of(bestRect))) {
            continue;
         }

         // (Its square whole within it: a sliver of it may lie on a lot it only brushed, not taken; FabricTest.)
         Polygon whole = Geo.largest(Geo.union(Geo.of(shape), Geo.of(bestRect)));
         shape = whole != null ? whole : shape;

         Lot first = bestLots.get(0);
         // (Its front only as long as its square along the street, not the block's whole side: the street before a great
         // building's front is held at its level (GroundPlan.landmarkPads), and a side's length of it so on a slope ended
         // in a cliff, StreetClimbTest.)
         double t0 = 1.0;
         double t1 = 0.0;
         double sx = bestSide.b().x - bestSide.a().x;
         double sy = bestSide.b().y - bestSide.a().y;
         double s2 = Math.max(1e-9, sx * sx + sy * sy);
         for (Point q : bestRect) {
            double t = Math.max(0.0, Math.min(1.0, ((q.x - bestSide.a().x) * sx + (q.y - bestSide.a().y) * sy) / s2));
            t0 = Math.min(t0, t);
            t1 = Math.max(t1, t);
         }

         Point fa = new Point(bestSide.a().x + sx * t0, bestSide.a().y + sy * t0);
         Point fb = new Point(bestSide.a().x + sx * t1, bestSide.a().y + sy * t1);
         // (A square by the end of its side, near enough to reach it but not across from it, had its front squeezed to the
         // side's corner, a point, and the street round that corner was held at its level, a step on a slope
         // (StreetClimbTest, 2026-11-03): its front then is its own edge nearest the street.)
         if ((t1 - t0) * Math.sqrt(s2) * U < MIN_FRONT) {
            double near = Double.MAX_VALUE;
            for (int e = 0; e < bestRect.size(); e++) {
               Point p = bestRect.get(e);
               Point q = bestRect.get((e + 1) % bestRect.size());
               double dd = Point.distance(nearestOnSegment(new Point((p.x + q.x) / 2.0, (p.y + q.y) / 2.0), bestSide.a(), bestSide.b()),
                  new Point((p.x + q.x) / 2.0, (p.y + q.y) / 2.0));
               if (dd < near) {
                  near = dd;
                  fa = p;
                  fb = q;
               }
            }
         }
         Lot lot = new Lot(shape, fa, fb, bestSide.faces(), Lot.Use.LANDMARK, first.patch, first.ward);
         lot.landmark = kind;
         lot.side = bestSide;
         lot.order = first.order;
         lot.block = best;
         lot.storeys = 1;
         lot.footprint = bestRect;
         this.placed.computeIfAbsent(kind, k -> new ArrayList<>()).add(bestRect.centroid());
         // (A mage tower's or a library's houses still count toward the town's size, all but the one it stands for: else
         // the planner, the town too small, grows its site again into another plan. Model.buildingCount, as the big shop
         // lots. Not ours cut for their templates, TEMPLATE_FIRST, since 2026-11-02: counted so, the houses they took kept a
         // town too small from growing, a market town a third smaller than before; the town grows to its real count.)
         // (And a big trade's, 2026-11-12.)
         if (kind.equals("mage_tower") || kind.equals("librarian")) {
            int gone = -1;
            for (Lot l : bestLots) {
               gone += (l.footprint != null ? 1 : 0) + l.sheds.size();
            }

            for (Lot l : back) {
               gone -= (l.footprint != null ? 1 : 0) + l.sheds.size();
            }

            this.fabric.joined += Math.max(0, gone);
         }

         this.taken.addAll(bestLots);
         best.lots.removeAll(bestLots);
         best.lots.add(lot);
         best.lots.addAll(back);
         this.fabric.lots.removeAll(bestLots);
         this.fabric.lots.add(lot);
         this.fabric.lots.addAll(back);
         return true;
      }

      return false;
   }

   /**
    * The landmark's lot out of the `lots` it took: its square and the way to its street (`reach`) with PAD_GAP round them
    * (`close`: the closing of hairline gaps), which the ground plan levels as one pad. S2: (1j.27, "wasted space on this
    * landmark ... if there is empty areas, there should be houses": its lot was every taken lot's ground that no house was
    * given back on, 2-3 times its template.) What the lots had past it goes into `back`: the houses of giveBack (rebuilt where
    * they fit), the rest, where `shrink`, open garden lots of their own; without `shrink` it stays the landmark's yard.
    */
   private Polygon padded(Geometry square, Geometry reach, List<Lot> lots, double close, List<Lot> back, Block block, boolean shrink) {
      Geometry need = Geo.union(square, reach).buffer(GIVE_GAP / U);
      Geometry union = Geo.F.createPolygon();
      for (Lot l : lots) {
         Lot given = giveBack(l, need, shrink);
         // (A piece past its block's shape (a lot of a joined ward, over a lane) stays the landmark's: FabricTest keeps lots in their blocks.)
         if (given != null && shrink && Geo.difference(Geo.of(given.shape), Geo.of(block.shape)).getArea() > 0.5) {
            given = null;
         }

         if (given != null) {
            back.add(given);
            union = Geo.union(union, Geo.difference(Geo.of(l.shape), Geo.of(given.shape)));
         } else {
            union = Geo.union(union, Geo.of(l.shape));
         }
      }

      if (shrink) {
         Geometry pad = Geo.union(square, reach).buffer(PAD_GAP / U);
         // (Only what lies in the block: the lots of a joined ward reach past its shape over its lanes, and the pieces there were
         // dropped with the lot's smaller parts before; FabricTest keeps the lots in their blocks.)
         Geometry spare = Geo.intersection(Geo.difference(union, pad), Geo.of(block.shape));
         union = Geo.intersection(union, pad);
         for (Polygon rest : Geo.polygons(spare)) {
            if (Math.abs(rest.square()) >= GIVE_AREA) {
               Lot open = new Lot(rest, null, null, Frontage.NONE, Lot.Use.GARDEN, lots.get(0).patch, lots.get(0).ward);
               open.block = block;
               open.storeys = 1;
               back.add(open);
            }
         }
      }

      return Geo.largest(union.buffer(close).buffer(-close));
   }

   /** Ground (blocks) kept round a template's square and its way in when the rest of its lots goes back. */
   public static final double GIVE_GAP = 3.0;
   /** Ground (blocks) a landmark's own lot keeps round its template's square and its way in; the rest of its lots goes back. */
   static final double PAD_GAP = 2.0;
   /** The least a lot given back keeps: its ground (units squared, about 6 by 6 blocks) and its street front (units). */
   private static final double GIVE_AREA = 36.0 / (U * U);
   private static final double GIVE_FRONT = 4.0 / U;

   /**
    * What of lot `l` a landmark does not need (`need`) as a lot of its own on the same street (its front the part of the
    * old one left), its house kept where most of it stands clear of `need` (cut to what is left), else none (an open
    * lot); null where too little is left or it no longer reaches its street.
    */
   public static Lot giveBack(Lot l, Geometry need) {
      return giveBack(l, need, false);
   }

   /** As giveBack; with `rebuild` a house the cut took most of is built again at the front of what is left (1j.27). */
   static Lot giveBack(Lot l, Geometry need, boolean rebuild) {
      if (l.frontA == null || l.frontB == null || l.shape == null || l.shape.size() < 3) {
         return null;
      }

      Geometry rest = Geo.difference(Geo.of(l.shape), need);
      Geometry front = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{new org.locationtech.jts.geom.Coordinate(l.frontA.x, l.frontA.y),
         new org.locationtech.jts.geom.Coordinate(l.frontB.x, l.frontB.y)}).difference(need);
      org.locationtech.jts.geom.LineString run = null;
      for (int i = 0; i < front.getNumGeometries(); i++) {
         if (front.getGeometryN(i) instanceof org.locationtech.jts.geom.LineString ls && (run == null || ls.getLength() > run.getLength())) {
            run = ls;
         }
      }

      if (run == null || run.getLength() < GIVE_FRONT) {
         return null;
      }

      Point a = new Point(run.getCoordinateN(0).x, run.getCoordinateN(0).y);
      Point b = new Point(run.getCoordinateN(run.getNumPoints() - 1).x, run.getCoordinateN(run.getNumPoints() - 1).y);
      // (The same way round as the old front.)
      if (Point.distance(a, l.frontA) > Point.distance(b, l.frontA)) {
         Point t = a;
         a = b;
         b = t;
      }

      Polygon piece = null;
      Geometry mid = Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate((a.x + b.x) / 2.0, (a.y + b.y) / 2.0));
      for (Polygon q : Geo.polygons(rest)) {
         if (Geo.of(q).distance(mid) < 0.1 && (piece == null || Math.abs(q.square()) > Math.abs(piece.square()))) {
            piece = q;
         }
      }

      if (piece == null || Math.abs(piece.square()) < GIVE_AREA) {
         return null;
      }

      Lot given = new Lot(piece, a, b, l.front, l.use, l.patch, l.ward);
      given.side = l.side;
      given.order = l.order;
      given.block = l.block;
      given.storeys = l.storeys;
      if (l.footprint != null) {
         Polygon fp = Geo.largest(Geo.intersection(Geo.of(l.footprint), Geo.of(piece)));
         given.footprint = fp != null && Math.abs(fp.square()) >= Math.max(1.0, Math.abs(l.footprint.square()) * 0.6) ? fp : null;
      }

      // (No house left on it: the landmark's yard, not an empty lot of its own; one held the road beside a village church
      // at its own level, the road a cliff between them, StreetClimbTest.)
      // S2: (1j.27: a house the cut took the most of is built again at the front of what is left, as deep as it was, where
      // it fits, rather than the ground going empty.)
      if (rebuild && given.footprint == null && l.footprint != null) {
         double fx = b.x - a.x;
         double fy = b.y - a.y;
         double fl = Math.max(1e-9, Fast.hypot(fx, fy));
         double nx = -fy / fl;
         double ny = fx / fl;
         Point c = piece.centroid();
         if ((c.x - a.x) * nx + (c.y - a.y) * ny < 0.0) {
            nx = -nx;
            ny = -ny;
         }

         double deep = 0.0;
         for (Point q : l.footprint) {
            deep = Math.max(deep, (q.x - a.x) * nx + (q.y - a.y) * ny);
         }

         if (deep > 0.5) {
            Polygon house = Geo.largest(Geo.intersection(Geo.of(piece), Geo.quad(new Point(a.x - nx * 0.1, a.y - ny * 0.1), new Point(b.x - nx * 0.1, b.y - ny * 0.1),
               new Point(b.x + nx * deep, b.y + ny * deep), new Point(a.x + nx * deep, a.y + ny * deep))));
            if (house != null && Math.abs(house.square()) >= Math.max(1.0, Math.abs(l.footprint.square()) * 0.6)) {
               given.footprint = house;
            }
         }
      }

      if (given.footprint == null) {
         return null;
      }

      for (Polygon shed : l.sheds) {
         if (Geo.of(piece).buffer(0.01).covers(Geo.of(shed))) {
            given.sheds.add(shed);
         }
      }

      return given;
   }

   private static Point nearestOnSegment(Point p, Point a, Point b) {
      double dx = b.x - a.x;
      double dy = b.y - a.y;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
      return new Point(a.x + dx * t, a.y + dy * t);
   }

   /**
    * Whether ground comes within a gate's keep-out of the way in at any gate, or of a castle's approach (Squaring's: in
    * from the gate APPROACH blocks, CASTLE_APPROACH into a castle and CASTLE_APPROACH_OUT out of it, as wide as the widest
    * gate and a block each side), with GATE_WAY_SPARE blocks more for the walls settling after.
    */
   private boolean onGateWay(Geometry here) {
      if (this.model == null) {
         return false;
      }

      com.settlements2.core.watabou.building.CurtainWall castle = this.model.citadel != null
         && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle c ? c.wall : null;
      List<com.settlements2.core.watabou.building.CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (castle != null && !walls.contains(castle)) {
         walls.add(castle);
      }

      double keep = (3.5 + 1.0 + GATE_WAY_SPARE) / U;
      for (com.settlements2.core.watabou.building.CurtainWall w : walls) {
         if (w == null || w.shape == null || w.shape.size() < 3 || w.gates == null) {
            continue;
         }

         boolean follow = w == castle;
         for (Point g : w.gates) {
            double[] in = Squaring.inward(w.shape, g, 8.0 / U);
            if (in == null) {
               continue;
            }

            double into = (follow ? Squaring.CASTLE_APPROACH : 6.0) / U;
            double out = follow ? Squaring.CASTLE_APPROACH_OUT / U : 0.0;
            Geometry way = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
               new org.locationtech.jts.geom.Coordinate(g.x - in[0] * out, g.y - in[1] * out),
               new org.locationtech.jts.geom.Coordinate(g.x + in[0] * into, g.y + in[1] * into)});
            if (here.distance(way) < keep) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Whether a square reaches farther than BuildPlan.RAMP_EDGE into a gate's pad (GroundPlan.gatePad: level with the gate's floor,
    * then easing back, its ground the gate's street whatever lot it crosses): a template there is never built, its lot
    * on a ramp (BuildPlan.onRamp). Three cities' inns by their barbicans' courts, 26 to 36 blocks out, stood unbuilt so,
    * 2026-11-11. Not a castle's gates (their approach is onGateWay's), nor a pillagers' site's (their lots keep their
    * own ground).
    */
   private boolean onGatePad(Geometry here) {
      if (this.model == null || this.model.options == null || this.model.options.tier == null || here.isEmpty()
         || java.util.Arrays.stream(com.settlements2.core.city.archetype.Tier.values()).anyMatch(k -> k.pillager && k.id.equals(this.model.options.tier))) {
         return false;
      }

      com.settlements2.core.watabou.building.CurtainWall castle = this.model.citadel != null
         && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle c ? c.wall : null;
      Geometry inner = here.buffer(-com.settlements2.core.world.BuildPlan.RAMP_EDGE / U);
      if (inner.isEmpty()) {
         return false;
      }

      Point mid = Geo.largest(here) == null ? null : Geo.largest(here).centroid();
      for (com.settlements2.core.watabou.building.CurtainWall w : this.model.walls()) {
         if (w == null || w == castle || w.shape == null || w.shape.size() < 3 || w.gates == null) {
            continue;
         }

         for (Point g : w.gates) {
            double[] in = Squaring.inward(w.shape, g, 8.0 / U);
            if (in == null) {
               continue;
            }

            double climb = this.model.site == null || mid == null ? 0.0 : Math.abs(this.model.site.height(mid) - this.model.site.height(g));
            // (The way out through the gate along the world's axis nearer the wall's way there: the walls are made square
            // at their gates after the lots are cut (CurtainWall.squareGates), a city's barbican with them. Only outside
            // the wall: inside, onGateWay keeps the way in clear, and no template there stood on a pad.)
            boolean axis = Math.abs(in[0]) >= Math.abs(in[1]);
            double sx = axis ? -Math.signum(in[0]) : 0.0;
            double sz = axis ? 0.0 : -Math.signum(in[1]);
            double[] pad = com.settlements2.core.world.GroundPlan.gatePad(this.model.options.tier, w == this.model.wall, true, climb);
            double half = pad[2] / U;
            double reach = pad[3] / U;
            org.locationtech.jts.geom.Coordinate[] box = {
               new org.locationtech.jts.geom.Coordinate(g.x - sz * half, g.y + sx * half),
               new org.locationtech.jts.geom.Coordinate(g.x - sz * half + sx * reach, g.y + sx * half + sz * reach),
               new org.locationtech.jts.geom.Coordinate(g.x + sz * half + sx * reach, g.y - sx * half + sz * reach),
               new org.locationtech.jts.geom.Coordinate(g.x + sz * half, g.y - sx * half),
               new org.locationtech.jts.geom.Coordinate(g.x - sz * half, g.y + sx * half)};
            if (inner.intersects(Geo.F.createPolygon(box))) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Whether most of a block side lies under a wall as built (its half width and UNDER_WALL blocks past its face): a side
    * along a capital's inner ring is a street in the plan, but the wall stands on it in the world, and a template fronting
    * it had no way out (a town hall, a guild hall and a barracks unbuilt, 2026-11-03).
    */
   private boolean underWall(Block.Side side) {
      if (this.model == null || this.model.options == null) {
         return false;
      }

      com.settlements2.core.watabou.building.CurtainWall castle = this.model.citadel != null
         && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle c ? c.wall : null;
      List<com.settlements2.core.watabou.building.CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (castle != null && !walls.contains(castle)) {
         walls.add(castle);
      }

      int under = 0;
      for (int k = 1; k <= 5; k++) {
         double t = (k - 0.5) / 5.0;
         Point q = new Point(side.a().x + (side.b().x - side.a().x) * t, side.a().y + (side.b().y - side.a().y) * t);
         boolean hit = false;
         for (com.settlements2.core.watabou.building.CurtainWall w : walls) {
            if (w == null || hit) {
               continue;
            }

            double half = w == castle ? Math.max(this.model.options.wallHalf, 2.0) : this.model.options.wallHalf;
            List<Point> line = w.line();
            List<Boolean> built = w.lineSections();
            for (int i = 0; i < line.size() && !hit; i++) {
               if (built != null && i < built.size() && !built.get(i)) {
                  continue;
               }

               Point on = nearestOnSegment(q, line.get(i), line.get((i + 1) % line.size()));
               hit = Point.distance(q, on) * U < half + UNDER_WALL;
            }
         }

         under += hit ? 1 : 0;
      }

      return under >= 3;
   }

   /**
    * Whether ground comes within a wall tower's keep-out (Squaring's: the tower's radius as Model gives it and
    * Squaring.WALL_GAP), with TOWER_SPARE blocks more for the walls settling after: its towers, bank towers and gatehouses.
    */
   private boolean byTower(Geometry here) {
      if (this.model == null || this.model.options == null) {
         return false;
      }

      com.settlements2.core.watabou.building.CurtainWall castle = this.model.citadel != null
         && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle c ? c.wall : null;
      List<com.settlements2.core.watabou.building.CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (castle != null && !walls.contains(castle)) {
         walls.add(castle);
      }

      for (com.settlements2.core.watabou.building.CurtainWall w : walls) {
         if (w == null) {
            continue;
         }

         double half = w == castle ? Math.max(this.model.options.wallHalf, 2.0) : this.model.options.wallHalf;
         double keep = (Math.max(2.5, half + 2.0) + 2.0 + Squaring.WALL_GAP + TOWER_SPARE) / U;
         List<Point> points = new ArrayList<>(w.towers);
         points.addAll(w.bankTowers);
         for (Point t : points) {
            if (here.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(t.x, t.y))) < keep) {
               return true;
            }
         }

         // (A gate: its gatehouse's two towers beside the opening, as Squaring places them, radius max(3, half + 2) and
         // the gate's half width, a block and their radius along the wall from its middle; kept from as a disc round it.)
         double r = Math.max(3.0, half + 2.0);
         double gate = (2.0 * half >= 4.0 ? 3.5 : 2.5) + 1.0 + 2.0 * r + Squaring.WALL_GAP + TOWER_SPARE;
         for (Point g : w.gates == null ? List.<Point>of() : w.gates) {
            if (here.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(g.x, g.y))) < Math.max(keep, gate / U)) {
               return true;
            }
         }
      }

      return false;
   }

   /** A shape with the walls' keep-outs (WALL_KEEP, INNER_KEEP: see byWall) cut away; its largest piece, or null. */
   private Polygon offWall(Polygon shape) {
      Geometry g = Geo.of(shape);
      List<com.settlements2.core.watabou.building.CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (this.model.citadel != null && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle) {
         walls.add(castle.wall);
      }

      for (com.settlements2.core.watabou.building.CurtainWall w : walls) {
         if (w == null || w.shape == null || w.shape.size() < 3) {
            continue;
         }

         List<Point> ring = new ArrayList<>(w.shape);
         ring.add(ring.get(0));
         Geometry line = Geo.F.createLineString(ring.stream().map(p -> new org.locationtech.jts.geom.Coordinate(p.x, p.y))
            .toArray(org.locationtech.jts.geom.Coordinate[]::new));
         g = Geo.difference(g, line.buffer((w == this.model.wall ? WALL_KEEP : INNER_KEEP) / U + 0.05));
      }

      return Geo.largest(g);
   }

   private static double[] box(Polygon shape) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point p : shape) {
         b[0] = Math.min(b[0], p.x);
         b[1] = Math.min(b[1], p.y);
         b[2] = Math.max(b[2], p.x);
         b[3] = Math.max(b[3], p.y);
      }

      return b;
   }

   /**
    * How badly a lot's size suits a small landmark (a well): its ground's area against the spec's, a point for every
    * (spec's area) more or less, so the well takes a lot of about its own size (not a big house's, nor three small ones).
    */
   private static double fit(Lot lot, Spec spec) {
      double want = spec.frontage() * spec.depth();
      return Math.abs(Math.abs(lot.shape.square()) - want) / want * 2.0;
   }

   /** Off the market and the main streets (their lots are the shops'): a well's place is a side street's. */
   private static double side(Lot lot) {
      return lot.front == Frontage.PLAZA || lot.front == Frontage.ARTERY ? 12.0 : 0.0;
   }

   private static Point mid(Lot lot) {
      return lot.frontA == null ? lot.shape.centroid() : new Point((lot.frontA.x + lot.frontB.x) / 2.0, (lot.frontA.y + lot.frontB.y) / 2.0);
   }

   /** Lower for busier streets. */
   private static double busy(Lot lot) {
      return switch (lot.front) {
         case PLAZA -> 0.0;
         case ARTERY -> 2.0;
         case STREET -> 6.0;
         case LANE -> 10.0;
         default -> 14.0;
      };
   }

   /**
    * The best street lot (lowest score) with room for the landmark: it and its neighbours along the same side,
    * merged until the frontage is enough, with the building across their front.
    */
   /**
    * A landmark on the best lot by `score` (the great buildings are placed first, before shops and houses take their
    * ground: the user, 2026-10-18, "landmarks should be built first in order and then the shops and then the houses so u
    * can make sure the important buildigns are not failing"): where that lot cannot give its builder a fitting site
    * (see SITE), the next best, up to TRIES.
    */
   private void place(Spec spec, ToDoubleFunction<Lot> given) {
      // (No town hall or guild hall outside the walls: the user's LM-3, "the landmarks outside the walls should be smaller
      // or lower tier than the ones inside". Churches too, in CHURCH's score; a cathedral is a ward's.)
      // (The given score drawn for every lot all the same: it draws from the random stream.)
      ToDoubleFunction<Lot> score = INSIDE_ONLY.contains(spec.name()) ? lot -> {
         double v = given.applyAsDouble(lot);
         return this.outside(lot) ? Double.POSITIVE_INFINITY : v;
      } : given;
      Set<Lot> refused = new HashSet<>();
      int tries = TRIES;
      for (int t = 0; t < tries; t++) {
         Lot best = this.best(spec, score, refused);
         if (best != null && this.build(spec, best)) {
            return;
         }

         if (best == null) {
            break;
         }

         refused.add(best);
      }

      // (One of ours built from its template with no room on any lot tried: just outside the walls, TEMPLATE_FIRST. Not
      // where no lot was allowed at all (a church too near another, a tavern near an inn), nor a hall (LM-3) or a gate's
      // guardhouse.)
      if (!refused.isEmpty() && TEMPLATE_FIRST.contains(spec.name()) && !INSIDE_ONLY.contains(spec.name()) && !spec.name().equals("guardhouse")
         && com.settlements2.core.world.Prebuilt.rooms(spec.name()).length > 0) {
         this.fabric.outside.add(spec.name());
      }
   }

   /** The middles of the lots already holding a landmark of this kind. */
   private List<Point> placed(String kind) {
      List<Point> out = new ArrayList<>();
      for (Lot lot : this.fabric.lots) {
         if (kind.equals(lot.landmark)) {
            out.add(lot.shape.centroid());
         }
      }

      return out;
   }

   /**
    * Whether a lot's middle lies within WORKS_APART blocks of any of `set`, APART_SLACK more: the square a work is built
    * on is grown from the lot into its neighbours, its middle a few blocks off the lot's.
    */
   private static boolean near(List<Point> set, Lot lot) {
      if (set.isEmpty()) {
         return false;
      }

      Point c = lot.shape.centroid();
      for (Point q : set) {
         if (Point.distance(c, q) * U < com.settlements2.core.city.village.VillagePlanner.WORKS_APART + APART_SLACK) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether a lot lies inside the walls (anywhere, where the settlement has none): LM-1. (By its patch since 2026-10-31:
    * the wall's shape is in the model's units, the lots' middles were never inside it.)
    */
   private boolean within(Lot lot) {
      return this.model == null || this.model.wall == null || lot.patch == null || lot.patch.withinWalls;
   }

   /** Whether a lot lies outside a walled settlement's walls (LM-3). */
   private boolean outside(Lot lot) {
      return this.model != null && this.model.wall != null && lot.patch != null && !lot.patch.withinWalls;
   }

   private Lot best(Spec spec, ToDoubleFunction<Lot> score, Set<Lot> refused) {
      Lot best = null;
      double bestScore = Double.POSITIVE_INFINITY;
      for (Lot lot : this.fabric.lots) {
         if (lot.side == null || this.taken.contains(lot) || refused.contains(lot) || lot.use == Lot.Use.LANDMARK || lot.ward == WardType.SLUM) {
            continue;
         }

         // (Out of a moat's way: see WALL_KEEP. Once a lot: the small works ask it of every lot a hundred times.)
         if (SITE.containsKey(spec.name()) && this.walled.computeIfAbsent(lot, l -> this.byWall(Geo.of(l.shape)))) {
            continue;
         }

         double s = score.applyAsDouble(lot);
         // (ChatGPT's builders need their depth behind the door: a lot shallower than the kind's depth is much worse.)
         if (SQUARED.contains(spec.name())) {
            double depth = Math.abs(lot.shape.square()) / Math.max(1e-6, lot.frontage());
            s += Math.max(0.0, spec.depth() * 1.1 - depth) * 20.0;
         }

         // (LM-1's "at least one of each kind inside the walls": a lot outside costs INSIDE_FIRST while none of its kind stands
         // inside.)
         if (SPREAD.contains(spec.name()) && this.model != null && this.model.wall != null && !this.within(lot) && !this.inside.contains(spec.name())) {
            s += INSIDE_FIRST;
         }

         // (Within SPREAD_APART of another of its kind: never, LM-1; but the first of its kind inside the walls, wherever the
         // others stand.)
         if (SPREAD.contains(spec.name()) && !(this.within(lot) && !this.inside.contains(spec.name()))) {
            boolean near = false;
            for (Point p : this.placed.getOrDefault(spec.name(), List.of())) {
               near |= Point.distance(mid(lot), p) < SPREAD_APART;
            }

            if (near) {
               continue;
            }
         }

         for (Point p : this.placed.getOrDefault(spec.name(), List.of())) {
            // Closer than about 110 blocks to another of its kind: much worse (the user's 0t.20, 2026-10-16: "the same
            // landmarks not close to each other"; 70 blocks and a gentler cost until then).
            double d = Point.distance(mid(lot), p);
            if (d < APART) {
               s += (APART - d) * APART_COST;
            }
         }

         if (s < bestScore) {
            bestScore = s;
            best = lot;
         }
      }

      return bestScore < Double.POSITIVE_INFINITY ? best : null;
   }

   /** Whether ground comes within WALL_KEEP of the outer wall's line, or INNER_KEEP of another wall's. */
   private boolean byWall(Geometry here) {
      if (this.model == null) {
         return false;
      }

      List<com.settlements2.core.watabou.building.CurtainWall> walls = new ArrayList<>(this.model.walls());
      if (this.model.citadel != null && this.model.citadel.ward instanceof com.settlements2.core.watabou.wards.Castle castle) {
         walls.add(castle.wall);
      }

      // (Before an outer gate, outside the wall: see GATE_KEEP.)
      if (this.model.wall != null && this.model.wall.shape != null && this.model.wall.gates != null) {
         Point c = Geo.largest(here) == null ? null : Geo.largest(here).centroid();
         boolean outside = c != null && !this.model.wall.shape.contains(c);
         for (Point g : this.model.wall.gates) {
            if (outside && here.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(g.x, g.y))) * U < GATE_KEEP) {
               return true;
            }
         }
      }

      for (com.settlements2.core.watabou.building.CurtainWall w : walls) {
         if (w == null || w.shape == null || w.shape.size() < 3) {
            continue;
         }

         List<Point> ring = new ArrayList<>(w.shape);
         ring.add(ring.get(0));
         Geometry line = Geo.F.createLineString(ring.stream().map(p -> new org.locationtech.jts.geom.Coordinate(p.x, p.y))
            .toArray(org.locationtech.jts.geom.Coordinate[]::new));
         if (here.distance(line) * U < (w == this.model.wall ? WALL_KEEP : INNER_KEEP)) {
            return true;
         }
      }

      return false;
   }

   /**
    * The landmarks built from our own templates (0y.4, the user's picks of 2026-11-02: "Template first", "Biggest that
    * fits", "take more neighboring house lots, and if still not enough space, put them just outside walls"): the lot is
    * cut for the biggest of the kind's templates that fits (Prebuilt.rooms) on the chosen lot's block at its street,
    * taking as many of the block's lots as it covers; where none fits on any of the TRIES best lots, outside the walls
    * (Countryside.outside).
    */
   public static final Set<String> TEMPLATE_FIRST = Set.of("town_hall", "guild_hall", "tavern", "inn", "church", "chapel", "guardhouse", "barracks",
      "granary", "bathhouse", "smithy", "cooper", "bell_tower", "market_hall", "capital_market_hall", "wizard_tower");

   /**
    * A kind's rooms to cut for (Prebuilt.rooms, biggest first) by the settlement's size (the user's pick of 2026-11-02,
    * docs/picks/core-0y4-landmarks.json lot_use: "smaller (or medium sized if theres a medium version) in towns"): cities
    * and capitals from the biggest; market towns and towns from the middle one where a kind has three or more, else the
    * smaller, never a bigger.
    */
   static double[][] rooms(String kind, Model model) {
      double[][] all = com.settlements2.core.world.Prebuilt.rooms(kind);
      if (model == null || model.nPatches >= CITY_PATCHES || all.length < 2) {
         return all;
      }

      return java.util.Arrays.copyOfRange(all, all.length >= 3 ? all.length / 2 : 1, all.length);
   }

   /** From this many patches a settlement is a city (publicBuildings). */
   static final int CITY_PATCHES = 14;

   /** A kind's rooms outside the walls (Countryside.outside): an inn's or a tavern's the smallest only (LM-3). */
   static double[][] outsideRooms(String kind) {
      double[][] rooms = com.settlements2.core.world.Prebuilt.rooms(kind);
      return SMALL_OUTSIDE.contains(kind) && rooms.length > 0 ? new double[][]{rooms[rooms.length - 1]} : rooms;
   }

   /** The landmark built on `seed` and its neighbours; false (nothing changed) where its builder's site does not fit. */
   private boolean build(Spec spec, Lot seed) {
      // (The big small works, washhouses and pavilions, cut so too: the great buildings' lots left them none.)
      double[][] rooms = TEMPLATE_FIRST.contains(spec.name()) || BIG.contains(spec.name()) ? rooms(spec.name(), this.model) : new double[0][];
      if (rooms.length > 0) {
         // (An inn or a tavern outside the walls the smallest of its templates, LM-3.)
         if (SMALL_OUTSIDE.contains(spec.name()) && this.outside(seed)) {
            rooms = new double[][]{rooms[rooms.length - 1]};
         }

         if (!this.cut(spec.name(), rooms, b -> 0.0, seed, Integer.MAX_VALUE)) {
            return false;
         }

         if (this.model != null && this.model.wall != null && this.within(seed)) {
            this.inside.add(spec.name());
         }

         return true;
      }

      // Neighbours along the same side, taking the next one either way until the frontage is enough.
      List<Lot> row = new ArrayList<>();
      for (Lot lot : seed.block.lots) {
         if (lot.side == seed.side) {
            row.add(lot);
         }
      }

      row.sort(Comparator.comparingInt(l -> l.order));
      int lo = row.indexOf(seed);
      int hi = lo;
      double frontage = seed.frontage();
      // (ChatGPT's kinds take more of the street: their mass must fit along the world's axes inside the lot; those with a
      // SITE at least its least width and a block more.)
      double[] site = SITE.get(spec.name());
      double wanted = site != null ? Math.max(spec.frontage() * 1.3, (site[0] + 1.0) / U) : spec.frontage() * (SQUARED.contains(spec.name()) ? 1.3 : 0.9);
      while (frontage < wanted) {
         boolean right = hi + 1 < row.size() && !this.taken.contains(row.get(hi + 1)) && row.get(hi + 1).use != Lot.Use.LANDMARK;
         boolean left = lo - 1 >= 0 && !this.taken.contains(row.get(lo - 1)) && row.get(lo - 1).use != Lot.Use.LANDMARK;
         if (right && (!left || this.rnd.bool())) {
            frontage += row.get(++hi).frontage();
         } else if (left) {
            frontage += row.get(--lo).frontage();
         } else {
            break;
         }
      }

      List<Lot> parts = new ArrayList<>(row.subList(lo, hi + 1));
      Geometry union = Geo.F.createPolygon();
      for (Lot lot : parts) {
         union = Geo.union(union, Geo.of(lot.shape));
      }

      Polygon shape = Geo.largest(union);
      if (shape == null) {
         return false;
      }

      Lot first = parts.get(0);
      Lot last = parts.get(parts.size() - 1);
      // ChatGPT's builders fit their mass along the world's axes (docs/CHATGPT-MERGE.md): a strip at a street's slant
      // left them too little room, so these kinds get the biggest such rectangle in the lot, near its street, its
      // frontage along the street and its depth away from it (an inn's rear stable yard wants 20). Where the lot is too
      // shallow the lots behind it in the block are taken too, their houses gone (the user, 2026-10-15: "cant you
      // remove some houses to make space for landmarks?").
      Polygon square = null;
      if (SQUARED.contains(spec.name())) {
         Point front = first.frontA != null && last.frontB != null
            ? new Point((first.frontA.x + last.frontB.x) * 0.5, (first.frontA.y + last.frontB.y) * 0.5) : shape.centroid();
         boolean alongX = first.frontA == null || last.frontB == null || Math.abs(last.frontB.x - first.frontA.x) >= Math.abs(last.frontB.y - first.frontA.y);
         // (Outside the walls an inn or a tavern the small kind: its least site, LM-3.)
         boolean small = SMALL_OUTSIDE.contains(spec.name()) && this.outside(seed);
         double deep = site != null ? site[small ? 1 : 3] : Math.max(spec.depth() * U * 1.3, spec.name().equals("inn") ? 21.0 : 0.0);
         double broad = site != null ? site[small ? 0 : 2] : spec.frontage() * U * 1.3;
         double need = site != null ? site[1] : spec.depth() * U + 1.0;
         for (int grow = 0; ; grow++) {
            square = axisRect(shape, front, broad, deep, 0.0, alongX ? 0 : 1);
            double depth = square == null ? 0.0 : (alongX ? square.get(2).y - square.get(1).y : square.get(1).x - square.get(0).x) * U;
            if (depth >= need || grow == BACK_LOTS) {
               break;
            }

            // The lot straight behind: away from the street (beyond the lot's own middle), the least to the side.
            Lot back = null;
            double nearest = Double.MAX_VALUE;
            Geometry here = Geo.of(shape);
            Point mid = shape.centroid();
            double nx = alongX ? 0.0 : Math.signum(mid.x - front.x);
            double nz = alongX ? Math.signum(mid.y - front.y) : 0.0;
            for (Lot lot : first.block.lots) {
               if (parts.contains(lot) || this.taken.contains(lot) || lot.use == Lot.Use.LANDMARK || lot.side == first.side
                  || Geo.of(lot.shape).distance(here) > 0.3) {
                  continue;
               }

               Point c = lot.shape.centroid();
               double away = (c.x - mid.x) * nx + (c.y - mid.y) * nz;
               double aside = Math.abs((c.x - front.x) * nz) + Math.abs((c.y - front.y) * nx);
               if (away > 0.0 && aside < nearest) {
                  nearest = aside;
                  back = lot;
               }
            }

            // (Closed over hairline gaps between the lots, or the union falls apart and only one piece is kept.)
            Geometry joined = back == null ? null : Geo.union(union, Geo.of(back.shape)).buffer(0.3).buffer(-0.3);
            Polygon grown = joined == null ? null : Geo.largest(joined);
            if (grown == null) {
               break;
            }

            parts.add(back);
            union = joined;
            shape = grown;
         }

         // (The builder's site checked before any lot is taken: too narrow or too shallow, or the lots taken for it
         // reaching a wall, the next lot is tried.)
         if (site != null && this.byWall(Geo.of(shape))) {
            return false;
         }

         if (site != null) {
            double w = square == null ? 0.0 : (alongX ? square.get(1).x - square.get(0).x : square.get(2).y - square.get(1).y) * U;
            double d = square == null ? 0.0 : (alongX ? square.get(2).y - square.get(1).y : square.get(1).x - square.get(0).x) * U;
            if (w < site[0] - 0.01 || d < site[1] - 0.01) {
               return false;
            }

            // (Nor too far back from its street, as cut's squares (BIG_REACH): in an odd-shaped run of lots the biggest
            // rectangle lay 28 blocks behind the street, past the reach a template's way in may run, and a river city's well
            // stood unbuilt, 2026-11-03.)
            if (first.frontA != null && last.frontB != null) {
               Geometry street = Geo.F.createLineString(new org.locationtech.jts.geom.Coordinate[]{
                  new org.locationtech.jts.geom.Coordinate(first.frontA.x, first.frontA.y), new org.locationtech.jts.geom.Coordinate(last.frontB.x, last.frontB.y)});
               if (Geo.of(square).distance(street) * U > BIG_REACH) {
                  return false;
               }
            }
         }
      }

      // S2: (1j.27) Its lot its square, its way to the street and PAD_GAP round them; the houses the row had past that go back
      // (padded), the rest becomes gardens.
      List<Lot> given = new ArrayList<>();
      Point fa = first.frontA;
      Point fb = last.frontB;
      if (square != null && fa != null && fb != null) {
         List<org.locationtech.jts.geom.Coordinate> hull = new ArrayList<>();
         for (Point q : square) {
            hull.add(new org.locationtech.jts.geom.Coordinate(q.x, q.y));
            Point on = nearestOnSegment(q, fa, fb);
            hull.add(new org.locationtech.jts.geom.Coordinate(on.x, on.y));
         }

         Geometry reach = Geo.F.createMultiPointFromCoords(hull.toArray(org.locationtech.jts.geom.Coordinate[]::new)).convexHull();
         Polygon padded = this.padded(Geo.of(square), reach, parts, 0.3, given, first.block, true);
         Polygon whole = padded == null ? null : Geo.largest(Geo.union(Geo.of(padded), Geo.of(square)));
         if (whole != null) {
            shape = whole;
            // (Its front only as long as its square along the street, as cut's.)
            double sx = fb.x - fa.x;
            double sy = fb.y - fa.y;
            double s2 = Math.max(1e-9, sx * sx + sy * sy);
            double t0 = 1.0;
            double t1 = 0.0;
            for (Point q : square) {
               double t = Math.max(0.0, Math.min(1.0, ((q.x - fa.x) * sx + (q.y - fa.y) * sy) / s2));
               t0 = Math.min(t0, t);
               t1 = Math.max(t1, t);
            }

            if ((t1 - t0) * Math.sqrt(s2) * U >= MIN_FRONT) {
               Point na = new Point(fa.x + sx * t0, fa.y + sy * t0);
               fb = new Point(fa.x + sx * t1, fa.y + sy * t1);
               fa = na;
            }
         } else {
            given.clear();
         }
      }

      Lot landmark = new Lot(shape, fa, fb, first.front, Lot.Use.LANDMARK, first.patch, first.ward);
      landmark.landmark = spec.name();
      landmark.side = first.side;
      landmark.order = first.order;
      landmark.block = first.block;
      landmark.storeys = spec.name().equals("wizard_tower") ? 5 + this.rnd.nextInt(0, 3) : 2 + this.rnd.nextInt(0, 2);
      // (A small inn or tavern outside the walls two storeys: LM-3.)
      if (SMALL_OUTSIDE.contains(spec.name()) && this.outside(seed)) {
         landmark.storeys = 2;
      }
      Polygon fp = Fabric.frontStrip(landmark, spec.depth(), Math.min(spec.side(), landmark.frontage() * 0.2), spec.back());
      if (spec.name().equals("wizard_tower") && fp != null) {
         Polygon tower = Geo.largest(Geo.intersection(Geo.of(round(fp)), Geo.of(shape)));
         fp = tower != null ? tower : fp;
         // (ChatGPT's tower needs a round of about 12 blocks inside its lot for its stair and rooms: a smaller one, the
         // next lot is tried.)
         if (new MaximumInscribedCircle(Geo.of(fp), 0.05).getRadiusLine().getLength() * 2.0 * U < WIZARD_ROUND) {
            return false;
         }
      }

      if (square != null) {
         fp = square;
      }

      landmark.footprint = fp;
      this.placed.computeIfAbsent(spec.name(), k -> new ArrayList<>()).add(mid(landmark));
      if (this.model != null && this.model.wall != null && this.within(landmark)) {
         this.inside.add(spec.name());
      }
      this.taken.addAll(parts);
      first.block.lots.removeAll(parts);
      first.block.lots.add(landmark);
      this.fabric.lots.removeAll(parts);
      this.fabric.lots.add(landmark);
      first.block.lots.addAll(given);
      this.fabric.lots.addAll(given);
      return true;
   }

   /**
    * The biggest rectangle along the world's axes (whole blocks: model units of 1 / U) inside `shape` and at least
    * `margin` blocks in from its edge, at most `a` x `b` blocks (`a` along x when `turn` is 0, along z when 1, either way
    * round when -1), slid toward `toward` (each block of distance costing two of area); null when none is 5 x 7 blocks.
    */
   /** A great cathedral's room (blocks): its twin west towers from TWIN_ROOM, its aisles and transepts from FULL_ROOM. */
   static final int[] TWIN_ROOM = {24, 32};
   static final int[] FULL_ROOM = {16, 28};

   /**
    * How much of a great cathedral fits in a shape as an axis-aligned rectangle `margin` blocks in from its edges
    * (axisRect, as wardLandmarks lays it): 0 the whole with its twin towers, 1 its aisles and transepts, 2 neither.
    */
   public static int cathedralRoom(Polygon shape, double margin) {
      Polygon r = axisRect(shape, shape.centroid(), 34.0, 46.0, margin, -1);
      return r == null ? 2 : room(r);
   }

   /** The point of a shape's outline nearest p. */
   private static Point nearestOnEdge(Polygon shape, Point p) {
      Point best = shape.get(0);
      double near = Double.MAX_VALUE;
      for (int i = 0; i < shape.size(); i++) {
         Point a = shape.get(i);
         Point b = shape.get((i + 1) % shape.size());
         double dx = b.x - a.x;
         double dy = b.y - a.y;
         double len2 = dx * dx + dy * dy;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2));
         Point q = new Point(a.x + dx * t, a.y + dy * t);
         double d = Fast.hypot(q.x - p.x, q.y - p.y);
         if (d < near) {
            near = d;
            best = q;
         }
      }

      return best;
   }

   /** The close's widths tried round a great cathedral, widest first (blocks). */
   private static final double[] CLOSE = {4.0, 2.0, 1.0};

   /** How much of a great cathedral an axis-aligned rectangle holds (see cathedralRoom). */
   private static int room(Polygon r) {
      double w = Math.abs(r.get(1).x - r.get(0).x) * U;
      double d = Math.abs(r.get(2).y - r.get(1).y) * U;
      double lo = Math.min(w, d) + 1e-6;
      double hi = Math.max(w, d) + 1e-6;
      return lo >= TWIN_ROOM[0] && hi >= TWIN_ROOM[1] ? 0 : lo >= FULL_ROOM[0] && hi >= FULL_ROOM[1] ? 1 : 2;
   }

   public static Polygon axisRect(Polygon shape, Point toward, double a, double b, double margin, int turn) {
      double cell = 1.0 / U;
      double minX = Double.MAX_VALUE;
      double minY = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double maxY = -Double.MAX_VALUE;
      for (Point p : shape) {
         minX = Math.min(minX, p.x);
         minY = Math.min(minY, p.y);
         maxX = Math.max(maxX, p.x);
         maxY = Math.max(maxY, p.y);
      }

      int w = (int)Math.floor((maxX - minX) / cell);
      int d = (int)Math.floor((maxY - minY) / cell);
      if (w < 5 || d < 5 || w > 600 || d > 600) {
         return null;
      }

      // (A cell counts when all its corners are inside, so the rectangle never sticks out of the lot. Each row's two lines
      // of corners crossed with the outline once, as `inside` does point by point: the same answer, a row at a time (it
      // asked every corner of every cell round the whole outline, 45% of a steep capital's plan with the big trades'
      // squares, 2026-11-12).)
      boolean[][] in = new boolean[w][d];
      double[] xa = new double[w];
      double[] xb = new double[w];
      for (int x = 0; x < w; x++) {
         xa[x] = minX + x * cell + 1e-6;
         xb[x] = minX + (x + 1) * cell - 1e-6;
      }

      for (int z = 0; z < d; z++) {
         double[] lo = crossings(shape, minY + z * cell + 1e-6);
         double[] hi = crossings(shape, minY + (z + 1) * cell - 1e-6);
         for (int x = 0; x < w; x++) {
            in[x][z] = odd(lo, xa[x]) && odd(lo, xb[x]) && odd(hi, xa[x]) && odd(hi, xb[x])
               && (margin <= 0.0 || edge(shape, new Point(minX + (x + 0.5) * cell, minY + (z + 0.5) * cell)) >= margin * cell);
         }
      }

      double tx = (toward.x - minX) / cell;
      double tz = (toward.y - minY) / cell;
      int[] heights = new int[w];
      int[] stack = new int[w + 1];
      int[] pick = null;
      double best = -Double.MAX_VALUE;
      for (int z = 0; z < d; z++) {
         for (int x = 0; x < w; x++) {
            heights[x] = in[x][z] ? heights[x] + 1 : 0;
         }

         int size = 0;
         for (int x = 0; x <= w; x++) {
            int h = x == w ? 0 : heights[x];
            while (size > 0 && heights[stack[size - 1]] > h) {
               int depth = heights[stack[--size]];
               int left = size == 0 ? 0 : stack[size - 1] + 1;
               int width = x - left;
               if (width < 5 || depth < 5 || width < 7 && depth < 7) {
                  continue;
               }

               for (int t = Math.max(0, turn); t < (turn < 0 ? 2 : turn + 1); t++) {
                  int rw = (int)Math.min(width, t == 0 ? a : b);
                  int rd = (int)Math.min(depth, t == 0 ? b : a);
                  int top = z - depth + 1;
                  int lx = Math.max(left, Math.min(left + width - rw, (int)Math.round(tx - rw * 0.5)));
                  int lz = Math.max(top, Math.min(top + depth - rd, (int)Math.round(tz - rd * 0.5)));
                  double score = rw * rd - Fast.hypot(lx + rw * 0.5 - tx, lz + rd * 0.5 - tz) * 2.0;
                  if (score > best) {
                     best = score;
                     pick = new int[]{lx, lz, rw, rd};
                  }
               }
            }

            stack[size++] = x;
         }
      }

      if (pick == null) {
         return null;
      }

      double x0 = minX + pick[0] * cell;
      double z0 = minY + pick[1] * cell;
      double x1 = x0 + pick[2] * cell;
      double z1 = z0 + pick[3] * cell;
      return Polygon.of(new Point(x0, z0), new Point(x1, z0), new Point(x1, z1), new Point(x0, z1));
   }

   /** Where `shape`'s edges cross the line at height y, as `inside` reckons them (an edge whose ends lie either side). */
   private static double[] crossings(Polygon shape, double y) {
      double[] out = new double[shape.size()];
      int n = 0;
      for (int i = 0, j = shape.size() - 1; i < shape.size(); j = i++) {
         Point p = shape.get(i);
         Point q = shape.get(j);
         if (p.y > y != q.y > y) {
            out[n++] = (q.x - p.x) * (y - p.y) / (q.y - p.y) + p.x;
         }
      }

      return java.util.Arrays.copyOf(out, n);
   }

   /** Whether a point at x on that line is inside: an odd number of its crossings beyond it (as `inside`). */
   private static boolean odd(double[] crossings, double x) {
      boolean in = false;
      for (double c : crossings) {
         if (x < c) {
            in = !in;
         }
      }

      return in;
   }

   /** Whether c lies inside `shape` (even-odd crossings). */
   private static boolean inside(Polygon shape, Point c) {
      boolean in = false;
      for (int i = 0, j = shape.size() - 1; i < shape.size(); j = i++) {
         Point p = shape.get(i);
         Point q = shape.get(j);
         if (p.y > c.y != q.y > c.y && c.x < (q.x - p.x) * (c.y - p.y) / (q.y - p.y) + p.x) {
            in = !in;
         }
      }

      return in;
   }

   /** Distance from c to the nearest edge of `shape`. */
   private static double edge(Polygon shape, Point c) {
      double best = Double.MAX_VALUE;
      for (int i = 0; i < shape.size(); i++) {
         Point p = shape.get(i);
         Point q = shape.get((i + 1) % shape.size());
         double dx = q.x - p.x;
         double dy = q.y - p.y;
         double len2 = dx * dx + dy * dy;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((c.x - p.x) * dx + (c.y - p.y) * dy) / len2));
         best = Math.min(best, Fast.hypot(c.x - (p.x + dx * t), c.y - (p.y + dy * t)));
      }

      return best;
   }

   /**
    * A tower's round footprint in the square the strip gives: 32 sides (user, 2026-10-13: the octagons came out as
    * uneven rings of markers; "shouldn't they be even circles").
    */
   private static Polygon round(Polygon strip) {
      Point c = strip.centroid();
      double r = Math.sqrt(Math.abs(strip.square())) * 0.45;
      Polygon out = new Polygon();
      for (int k = 0; k < 32; k++) {
         double a = k * Math.PI / 16.0 + Math.PI / 32.0;
         out.add(new Point(c.x + Math.cos(a) * r, c.y + Math.sin(a) * r));
      }

      return out;
   }

   private static Polygon copy(Polygon p) {
      Polygon out = new Polygon();
      for (Point v : p) {
         out.add(new Point(v.x, v.y));
      }

      return out;
   }
}
