/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.Fast;
import com.settlements2.core.city.Footprints;
import com.settlements2.core.city.Site;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.ArrayList;
import java.util.List;

/**
 * Buildings square to the world, clear of the walls and not too small (user, 2026-10-13: "generate most structures
 * in 90 degree angles, especially small ones, so the walls won't be diagonal"; "walls along river borders: adjust
 * the spacing of structures"; "some of the structures seem really small"; "buildings too close to a settlement wall
 * should align to the wall, only inside the wall"; "the structure to wall distance should be just 2 blocks"). Runs
 * last, after the walls settle onto the banks:
 * <ul>
 *    <li>each footprint and shed becomes the largest rectangle of about its size that fits in its lot, near the
 *    street: along x and z, or, inside a wall and within eight blocks of it, along the wall (so the side facing the
 *    wall follows it); big ones keep their angle if squaring would lose more than a third of them;</li>
 *    <li>nothing stands within two blocks of a built wall's face, or of a tower;</li>
 *    <li>houses are at least 7 x 6 blocks (user, 2026-10-13: "a house should be at least 7x6 or 6x7"), sheds 4 x 4,
 *    market stalls 3 x 3: grown within the lot, or left out;</li>
 *    <li>a long building on a slanting street that would keep its angle becomes a row of houses instead, each square
 *    to the world and stepped along the street (user, 2026-10-13: "long structure that is not aligned to grid").</li>
 * </ul>
 * Everything stays dry and inside its lot, and a lot's sheds never overlap its house.
 */
public final class Squaring {
   private static final double HOUSE_MIN = 6.0;
   /** A house's longer side is at least this (7 x 6, or 6 x 7). */
   private static final double HOUSE_LONG = 7.0;
   private static final double LANDMARK_MIN = 5.0;
   /** A wizard's tower: ChatGPT's needs a round about 12 blocks across. */
   private static final double WIZARD_MIN = 12.5;
   /** ChatGPT's kinds, whose rectangles along the world's axes stay as they are wherever they are dry and clear. */
   // (And every kind built from a template on a square cut for it, Landmarks.cut: turned to a wall, its square lost the
   // room its template needs and the lot stood empty; the user's 0w.56, "landmarks left unbuilt", 21 of about 400.)
   private static final java.util.Set<String> KEPT_KINDS = java.util.Set.of("town_hall", "guild_hall", "tavern", "inn", "church", "guardhouse",
      "barracks", "granary", "bathhouse", "stable", "building_site", "mage_tower", "librarian", "well", "latrine", "midden", "washhouse",
      "farmer", "shepherd", "tree_farm", "mine_entrance", "customs_house", "ferryhouse", "fish_market", "harbour_crane", "harbourmaster",
      "lighthouse", "net_shop", "ropewalk", "shipyard", "smokehouse", "warehouse", "weighhouse", "village_pavilion", "chapel", "smithy", "cooper",
      "bell_tower", "market_hall", "capital_market_hall", "wizard_tower", "mansion", "mansion_fortified",
      // (The big trades' squares, Landmarks.BIG_TRADES, 2026-11-12.)
      "armour_shop", "weapon_shop", "tool_shop", "butcher", "fishmonger", "leather_goods", "ranger", "apothecary", "baker", "armourer",
      "weaponsmith", "toolsmith", "mason", "fletcher", "tannery", "cartographer", "fisherman");
   /** A building this long (blocks) that keeps its slant is cut into a row. */
   private static final double LONG = 16.0;
   private static final double SHED_MIN = 4.0;
   /** A market stall's least side: its pad 8 x 8, the booth's and room for the canopy's 8 x 6 (tools/claude/market_stalls.py; the 36th list's 1h.23; 5 x 5 before, 1g.2). */
   private static final double STALL_MIN = 8.0;
   /** The walk kept between two market stalls (blocks; 1g.2; 3 since 1h.23, OpenSpaces.STALL_GAP: no door shut by another). */
   private static final double STALL_WALK = 3.0;
   /**
    * An awkward landmark's (a triangle, a sharp corner) least side when squared again at any size it fits (blocks): 5,
    * the stalls' least before 1h.23, which it shared till then.
    */
   private static final double AWKWARD_MIN = 5.0;
   /** Kept clear round the square's middle (blocks; OpenSpaces.STALL_MIDDLE). */
   private static final double STALL_MIDDLE = 3.0;
   /** Blocks kept clear of a wall's face (and a tower's). */
   public static final double WALL_GAP = 2.0;
   /** Inside a wall, a building this many blocks (or nearer) beyond the gap is turned to the wall. */
   private static final double ALIGN_REACH = 8.0;
   /** A wall's direction is read over this many blocks each way along it. */
   private static final double SMOOTH = 8.0;
   /** Blocks kept clear inside a gate, straight in from it (a castle's: room for the ramp up to its platform). */
   private static final double APPROACH = 6.0;
   public static final double CASTLE_APPROACH = 16.0;
   /** Blocks kept clear outside a castle's gate, straight out from it: the way up to it from the town. */
   public static final double CASTLE_APPROACH_OUT = 32.0;
   /**
    * Proportions tried, as powers of its own length over width: its own (1), turned (marked by index 1), square (0),
    * between (0.5), and longer (1.5).
    */
   private static final double[] ASPECTS = {1.0, 1.0, 0.0, 0.5, 1.5};
   /** Below this many square blocks a building is small: squared even if it shrinks to 35%. */
   private static final double SMALL = 80.0;

   /**
    * A built wall, model units: its closed line, which pieces stand (null: all), how far its face is from the line
    * (blocks: half its thickness), its towers with their radius (blocks), its gates with half their width (blocks),
    * and whether every building inside it follows it (a castle: user, 2026-10-13, "the structures inside the
    * separately walled segments should follow the shape of the walls surrounding them").
    */
   public record Wall(List<Point> line, List<Boolean> sections, double half, List<Point> towers, double towerRadius, List<Point> gates, double gateHalf,
      boolean follow) {
      public Wall(List<Point> line, List<Boolean> sections, double half, List<Point> towers, double towerRadius) {
         this(line, sections, half, towers, towerRadius, List.of(), 0.0, false);
      }
   }

   public int squared;
   /** Buildings turned to a wall instead of the world's axes. */
   public int aligned;
   public int kept;
   /** Buildings left out: main buildings, and sheds or stalls. */
   public int dropped;
   public int droppedSheds;

   private final Site site;
   private final double unit;
   private final List<Wall> wallList;
   /** Built pieces and towers, model units: {ax, az, bx, bz, clearance} (a tower: a = b). */
   private final List<double[]> walls = new ArrayList<>();

   private Squaring(Site site, List<Wall> wallList) {
      this.site = site;
      this.unit = site.unit;
      this.wallList = wallList;
      for (Wall w : wallList) {
         double clear = (w.half() + WALL_GAP) / this.unit;
         List<Point> line = w.line();
         for (int i = 0; i < line.size(); i++) {
            if (w.sections() == null || w.sections().get(i)) {
               Point a = line.get(i);
               Point b = line.get((i + 1) % line.size());
               this.walls.add(new double[]{a.x, a.y, b.x, b.y, clear});
            }
         }

         for (Point t : w.towers()) {
            this.walls.add(new double[]{t.x, t.y, t.x, t.y, (w.towerRadius() + WALL_GAP) / this.unit});
         }

         // The way in at each gate kept clear: straight in from it, as wide as the gate and a block more each side.
         for (Point g : w.gates()) {
            // And the gatehouse's two towers beside the opening, as WallLayout builds them (user, 2026-10-14: a house
            // pressed against a gate tower, its roof over the gate's court): radius max(3, half + 2), standing the gate's
            // half width, half a block and their radius each way along the wall from its middle.
            double[] along = w.half() >= 1.0 ? alongAt(line, g, SMOOTH / this.unit) : null;
            if (along != null) {
               double radius = Math.max(3.0, w.half() + 2.0);
               double off = (w.gateHalf() + 0.5 + 0.5 + radius) / this.unit;
               for (int side : new int[]{1, -1}) {
                  double tx = g.x + along[0] * off * side;
                  double tz = g.y + along[1] * off * side;
                  this.walls.add(new double[]{tx, tz, tx, tz, (radius + WALL_GAP) / this.unit});
               }
            }

            double[] in = inward(line, g, SMOOTH / this.unit);
            if (in != null) {
               double length = (w.follow() ? CASTLE_APPROACH : APPROACH) / this.unit;
               this.walls.add(new double[]{g.x, g.y, g.x + in[0] * length, g.y + in[1] * length, (w.gateHalf() + 1.0) / this.unit});
               if (w.follow()) {
                  // And the way to a castle's gate from the town (its approach ramp: GroundPlan.approach).
                  double out = CASTLE_APPROACH_OUT / this.unit;
                  this.walls.add(new double[]{g.x, g.y, g.x - in[0] * out, g.y - in[1] * out, (w.gateHalf() + 1.0) / this.unit});
               }
            }
         }
      }
   }

   /** A closed line's direction at a point on it (a unit vector; null if unclear). */
   static double[] alongAt(List<Point> line, Point g, double reach) {
      if (line.size() < 3) {
         return null;
      }

      int k = 0;
      double best = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         Point a = line.get(i);
         Point b = line.get((i + 1) % line.size());
         double d = segment(g.x, g.y, a.x, a.y, b.x, b.y);
         if (d < best) {
            best = d;
            k = i;
         }
      }

      return direction(line, k, g, reach);
   }

   /** The way into a closed line at a point on it: across its direction there, towards the inside (null if unclear). */
   static double[] inward(List<Point> line, Point g, double reach) {
      if (line.size() < 3) {
         return null;
      }

      int k = 0;
      double best = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         Point a = line.get(i);
         Point b = line.get((i + 1) % line.size());
         double d = segment(g.x, g.y, a.x, a.y, b.x, b.y);
         if (d < best) {
            best = d;
            k = i;
         }
      }

      double[] u = direction(line, k, g, reach);
      if (u == null) {
         return null;
      }

      double nx = -u[1];
      double nz = u[0];
      double probe = reach * 0.25;
      if (Footprints.inside(line, g.x + nx * probe, g.y + nz * probe)) {
         return new double[]{nx, nz};
      }

      return Footprints.inside(line, g.x - nx * probe, g.y - nz * probe) ? new double[]{-nx, -nz} : null;
   }

   /** Squares the lots' buildings, clear of the walls. */
   public static Squaring apply(List<Lot> lots, Site site, List<Wall> walls) {
      Squaring s = new Squaring(site, walls);
      for (int i = 0; i < lots.size(); i++) {
         Lot lot = lots.get(i);
         if (!s.lot(lot, true)) {
            continue;
         }

         // A long building that would keep its slant: its lot is cut into a row of narrower ones, a house on each.
         List<Lot> row = s.row(lot);
         if (row.size() < 2) {
            s.lot(lot, false);
            continue;
         }

         lots.remove(i);
         lots.addAll(i, row);
         if (lot.block != null) {
            int at = lot.block.lots.indexOf(lot);
            if (at >= 0) {
               lot.block.lots.remove(at);
               lot.block.lots.addAll(at, row);
            }
         }

         for (Lot part : row) {
            s.lot(part, false);
         }

         s.rows++;
         i += row.size() - 1;
      }

      return s;
   }

   /** Long buildings made rows of houses. */
   public int rows;

   /**
    * The two corners of a four-sided lot a row of houses is laid along: the ends of its street side, or, for a lot
    * with no street side (a slum building, cut out by alleys), of its longest side. Null for any other lot.
    */
   private static int[] base(Lot lot) {
      if (lot.shape.size() != 4) {
         return null;
      }

      if (lot.frontA != null) {
         int ia = corner(lot, lot.frontA);
         int ib = corner(lot, lot.frontB);
         return ia < 0 || ib < 0 || (ia + 1) % 4 != ib && (ib + 1) % 4 != ia ? null : new int[]{ia, ib};
      }

      int best = longest(lot.shape);
      return new int[]{best, (best + 1) % 4};
   }

   private static int longest(Polygon shape) {
      int best = 0;
      for (int i = 1; i < shape.size(); i++) {
         if (Point.distance(shape.get(i), shape.get((i + 1) % shape.size())) > Point.distance(shape.get(best), shape.get((best + 1) % shape.size()))) {
            best = i;
         }
      }

      return best;
   }

   /**
    * The line a row of houses is laid along on a lot: {a point on it x, z, its direction x, z, from, to} (model units
    * along the direction): its street side, or its longest side, over the whole of the lot.
    */
   private static double[] along(Lot lot) {
      int k = longest(lot.shape);
      Point a = lot.frontA != null ? lot.frontA : lot.shape.get(k);
      Point b = lot.frontA != null ? lot.frontB : lot.shape.get((k + 1) % lot.shape.size());
      double len = Point.distance(a, b);
      if (len < 1e-9) {
         return null;
      }

      double dx = (b.x - a.x) / len;
      double dz = (b.y - a.y) / len;
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (Point v : lot.shape) {
         double t = (v.x - a.x) * dx + (v.y - a.y) * dz;
         lo = Math.min(lo, t);
         hi = Math.max(hi, t);
      }

      return new double[]{a.x, a.y, dx, dz, lo, hi};
   }

   /**
    * How many houses square to the world a lot has room for side by side along its street (or its longest side): each
    * needs the width a 6 x 7 house takes along a line at that slant, and a block between.
    */
   private int houses(Lot lot) {
      double[] line = along(lot);
      if (line == null || lot.shape.size() < 4) {
         return 0;
      }

      double f = line[5] - line[4];
      double cos = Math.abs(line[2]);
      double sin = Math.abs(line[3]);
      double need = (Math.min(HOUSE_MIN * cos + HOUSE_LONG * sin, HOUSE_LONG * cos + HOUSE_MIN * sin) + 1.0) / this.unit;
      // (A long one is cut in two at least, even where a house square to the world has not quite the room: two short
      // slanting houses read better than one long one.)
      return Math.max((int)Math.floor(f / need), f * this.unit >= LONG ? 2 : 0);
   }

   private static int corner(Lot lot, Point p) {
      for (int i = 0; i < lot.shape.size(); i++) {
         if (Point.distance(lot.shape.get(i), p) < 0.05) {
            return i;
         }
      }

      return -1;
   }

   /**
    * A lot cut across its street side (or its longest side) into `houses(lot)` lots, each with its share of the
    * building: a plain four-sided lot between its side edges (so the parts tile it whatever their slant), any other
    * across the line of its street side.
    */
   private List<Lot> row(Lot lot) {
      int n = this.houses(lot);
      int[] base = base(lot);
      double[] line = along(lot);
      org.locationtech.jts.geom.Geometry whole = Geo.of(lot.footprint);
      org.locationtech.jts.geom.Geometry land = Geo.of(lot.shape);
      double reach = 0.0;
      for (Point v : lot.shape) {
         reach = Math.max(reach, Point.distance(v, lot.shape.get(0)));
      }

      List<Lot> row = new ArrayList<>();
      for (int k = 0; k < n; k++) {
         double t0 = (double)k / n;
         double t1 = (double)(k + 1) / n;
         Polygon shape;
         Point f0 = null;
         Point f1 = null;
         if (base != null) {
            boolean forward = (base[0] + 1) % 4 == base[1];
            Point a = lot.shape.get(base[0]);
            Point b = lot.shape.get(base[1]);
            // Behind b and behind a.
            Point c = lot.shape.get(forward ? (base[1] + 1) % 4 : (base[1] + 3) % 4);
            Point d = lot.shape.get((base[1] + 2) % 4);
            Point p0 = between(a, b, t0);
            Point p1 = between(a, b, t1);
            Point p2 = between(d, c, t1);
            Point p3 = between(d, c, t0);
            shape = forward ? Polygon.of(p0, p1, p2, p3) : Polygon.of(p1, p0, p3, p2);
            f0 = p0;
            f1 = p1;
         } else {
            // A strip across the line, from t0 to t1 of the length of the lot along it.
            double s0 = line[4] + (line[5] - line[4]) * t0;
            double s1 = line[4] + (line[5] - line[4]) * t1;
            double nx = -line[3] * reach * 2.0;
            double nz = line[2] * reach * 2.0;
            Point q0 = new Point(line[0] + line[2] * s0, line[1] + line[3] * s0);
            Point q1 = new Point(line[0] + line[2] * s1, line[1] + line[3] * s1);
            shape = Geo.largest(Geo.intersection(land, Geo.of(Polygon.of(new Point(q0.x - nx, q0.y - nz), new Point(q1.x - nx, q1.y - nz),
               new Point(q1.x + nx, q1.y + nz), new Point(q0.x + nx, q0.y + nz)))));
            if (shape == null) {
               continue;
            }

            if (lot.frontA != null) {
               // Its share of the street side, if the strip reaches it.
               double flen = Point.distance(lot.frontA, lot.frontB);
               double g0 = Math.max(0.0, Math.min(flen, s0));
               double g1 = Math.max(0.0, Math.min(flen, s1));
               if (g1 - g0 > 0.2) {
                  f0 = new Point(line[0] + line[2] * g0, line[1] + line[3] * g0);
                  f1 = new Point(line[0] + line[2] * g1, line[1] + line[3] * g1);
               }
            }
         }

         Lot part = new Lot(shape, lot.frontA == null ? null : f0, lot.frontA == null ? null : f1, lot.front, lot.use, lot.patch, lot.ward);
         part.landmark = lot.landmark;
         part.storeys = lot.storeys;
         part.crop = lot.crop;
         part.side = lot.side;
         part.order = lot.order;
         part.block = lot.block;
         part.footprint = Geo.largest(Geo.intersection(whole, Geo.of(shape)));
         if (part.footprint == null && (part.use == Lot.Use.HOUSE || part.use == Lot.Use.SHOP || part.use == Lot.Use.WORKSHOP)) {
            part.use = Lot.Use.GARDEN;
         }

         for (Polygon shed : lot.sheds) {
            Point m = shed.centroid();
            if (inside(shape, m.x, m.y)) {
               part.sheds.add(shed);
            }
         }

         row.add(part);
      }

      return row;
   }

   private static Point between(Point a, Point b, double t) {
      return new Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t);
   }

   /** The wall pieces near the lot being squared, whether water is near it, and the frame its buildings take. */
   private List<double[]> near = new ArrayList<>();
   private boolean wetNear;
   private double ux = 1.0;
   private double uz = 0.0;
   private boolean alongWall;
   /** By a wall: the way to it, across its direction. */
   private double towardX;
   private double towardZ;
   /** Buildings that could not turn to a wall cut so their side facing it runs along it. */
   public int cut;

   /**
    * Squares one lot's buildings. With `mayRow`: returns true, the lot untouched, if its building is a long one that
    * would keep its slant and its street side has room for two or more houses square to the world (see {@link #row}).
    */
   private boolean lot(Lot lot, boolean mayRow) {
      if (lot.footprint == null && lot.sheds.isEmpty()) {
         return false;
      }

      double x0 = Double.MAX_VALUE;
      double z0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      double z1 = -Double.MAX_VALUE;
      List<Point> all = new ArrayList<>(lot.shape);
      if (lot.footprint != null) {
         all.addAll(lot.footprint);
      }

      for (Polygon shed : lot.sheds) {
         all.addAll(shed);
      }

      for (Point v : all) {
         x0 = Math.min(x0, v.x);
         z0 = Math.min(z0, v.y);
         x1 = Math.max(x1, v.x);
         z1 = Math.max(z1, v.y);
      }

      this.near = new ArrayList<>();
      for (double[] w : this.walls) {
         double r = w[4] + 0.5;
         if (Math.max(w[0], w[2]) >= x0 - r && Math.min(w[0], w[2]) <= x1 + r && Math.max(w[1], w[3]) >= z0 - r && Math.min(w[1], w[3]) <= z1 + r) {
            this.near.add(w);
         }
      }

      // Whether any water lies on the lot (looked for every block; the site's analysis misses narrow streams).
      this.wetNear = false;
      double step = 1.0 / this.unit;
      for (double x = x0; x <= x1 + 1e-9 && !this.wetNear; x += step) {
         for (double z = z0; z <= z1 + 1e-9 && !this.wetNear; z += step) {
            this.wetNear = this.site.water(new Point(x, z));
         }
      }

      this.frame(lot);
      if (lot.footprint != null) {
         boolean landmark = lot.use == Lot.Use.LANDMARK;
         int keptBefore = this.kept;
         // (A landmark takes what room its lot has: a guardhouse by a gate may be smaller than a house.)
         // (A wizard's tower no smaller than its builder's round: squared to 8 x 8 it was never built, 2026-10-29.)
         double least = "wizard_tower".equals(lot.landmark) ? WIZARD_MIN : landmark ? LANDMARK_MIN : HOUSE_MIN;
         Polygon fp = this.square(lot, lot.footprint, least, landmark ? least : HOUSE_LONG, List.of(), landmark);
         if (mayRow && fp == lot.footprint && this.kept > keptBefore && !landmark && !this.alongWall && this.houses(lot) >= 2) {
            this.kept = keptBefore;
            return true;
         }

         // S2 (the user's pick of 2026-11-11, "Shorten to green", docs/picks/long-slanting-houses-2026-11-11.json, from
         // RichSlantRender's nobles' houses by the walls and in deep lots): a nobles' house still long and slanting to the
         // world, one that makes no row (its street side too short for two and no square one fitting: their deep lots, more
         // since the mansion's neighbours are theirs, 1g.18) or one turned to a wall, is cut to under LONG along its slant,
         // kept at its street end; the rest of the lot is its garden. (27 of 1427 houses were long and slanting, 21 of them
         // the nobles'.) The other wards' houses turned to a wall keep their length.
         if (fp != null && !landmark && lot.ward == com.settlements2.core.watabou.wards.WardType.PATRICIATE) {
            Polygon cut = this.shortened(lot, fp);
            if (cut != null) {
               fp = cut;
               this.shortened++;
            }
         }

         if (fp == null) {
            // (A landmark is only ever left out if it stands in water, or on a wall.)
            lot.footprint = null;
            if (lot.use == Lot.Use.HOUSE || lot.use == Lot.Use.SHOP || lot.use == Lot.Use.WORKSHOP) {
               lot.use = Lot.Use.GARDEN;
            }

            this.dropped++;
         } else {
            lot.footprint = fp;
         }
      }

      List<Polygon> sheds = new ArrayList<>();
      boolean stalls = "market".equals(lot.landmark);
      if (stalls) {
         // S2: a market's stalls are templates turned by quarter turns only (1g.2): squared to the world's axes, never
         // along a wall.
         this.ux = 1.0;
         this.uz = 0.0;
         this.alongWall = false;
      }

      for (Polygon shed : lot.sheds) {
         if (stalls && axisRect(shed)) {
            // (The 36th list's 1h.23: a stall's pad is already what it builds, 8 x 8 and square to the world, a walk
            // from the others (OpenSpaces.row): kept as it is where it is dry, clear of the walls and of the market's
            // building, else left out; squared again it came out 5 x 5 and two met.)
            boolean apart = true;
            for (Polygon q : sheds) {
               apart &= Geo.of(shed).distance(Geo.of(q)) >= STALL_WALK / this.unit - 1e-6;
            }

            if (apart && this.dry(shed) && this.clear(shed) && (lot.footprint == null || !this.overlaps(shed, List.of(lot.footprint)))) {
               sheds.add(shed);
            } else {
               this.droppedSheds++;
            }

            continue;
         }

         List<Polygon> taken = new ArrayList<>(sheds);
         if (stalls) {
            // (A walk of STALL_WALK blocks kept round each stall already set: 1g.2.)
            taken.clear();
            for (Polygon q : sheds) {
               double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
               for (Point v : q) {
                  box[0] = Math.min(box[0], v.x);
                  box[1] = Math.min(box[1], v.y);
                  box[2] = Math.max(box[2], v.x);
                  box[3] = Math.max(box[3], v.y);
               }

               double g = STALL_WALK / this.unit;
               taken.add(this.rect((box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0, box[2] - box[0] + 2.0 * g, box[3] - box[1] + 2.0 * g));
            }
         }

         if (lot.footprint != null) {
            taken.add(lot.footprint);
         }

         // (1h.23: a stall's pad that was moved or cut is squared again as the 8 x 8 it builds, about its middle.)
         Polygon from = stalls ? this.rect(shed.centroid().x, shed.centroid().y, STALL_MIN / this.unit, STALL_MIN / this.unit) : shed;
         Polygon sq = this.square(lot, from, stalls ? STALL_MIN : SHED_MIN, stalls ? STALL_MIN : SHED_MIN, taken, false);
         if (sq != null && stalls && !axisRect(sq)) {
            sq = null;
         }

         // (1h.23: a pad moved off water and squared again keeps off the square's middle, its well or cross.)
         if (sq != null && stalls && Geo.of(sq).distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(lot.shape.centroid().x,
            lot.shape.centroid().y))) < STALL_MIDDLE / this.unit) {
            sq = null;
         }

         if (sq != null) {
            sheds.add(sq);
         } else {
            this.droppedSheds++;
         }
      }

      lot.sheds.clear();
      lot.sheds.addAll(sheds);
      return false;
   }

   /**
    * The frame the lot's buildings are squared to: the world's axes, or, for a lot inside a wall and close to it, the
    * wall's direction there (over about eight units of it, so a kink does not tilt the houses).
    */
   private void frame(Lot lot) {
      this.ux = 1.0;
      this.uz = 0.0;
      this.alongWall = false;
      Point c = lot.footprint != null ? lot.footprint.centroid() : lot.shape.centroid();
      double best = Double.MAX_VALUE;
      // Inside a castle every building follows its wall (the castle's walls first, however far).
      boolean inCastle = false;
      for (Wall w : this.wallList) {
         inCastle |= w.follow() && w.line().size() >= 3 && Footprints.inside(w.line(), c.x, c.y);
      }

      for (Wall w : this.wallList) {
         List<Point> line = w.line();
         if (line.size() < 3 || !Footprints.inside(line, c.x, c.y) || inCastle && !w.follow()) {
            continue;
         }

         double reach = w.follow() ? Double.MAX_VALUE / 4.0 : (w.half() + WALL_GAP + ALIGN_REACH) / this.unit;
         for (int i = 0; i < line.size(); i++) {
            if (w.sections() != null && !w.sections().get(i)) {
               continue;
            }

            Point a = line.get(i);
            Point b = line.get((i + 1) % line.size());
            double d = segment(c.x, c.y, a.x, a.y, b.x, b.y);
            if (d < best && d <= reach + this.radius(lot)) {
               // The wall's direction there, over SMOOTH blocks each way along it (its vertices may be a unit apart,
               // or far apart on a palisade).
               double[] u = direction(line, i, c, SMOOTH / this.unit);
               if (u != null) {
                  best = d;
                  this.ux = u[0];
                  this.uz = u[1];
                  this.alongWall = true;
                  // Which way the wall is from the building: across its direction, towards the piece.
                  double vx = b.x - a.x;
                  double vz = b.y - a.y;
                  double l2 = vx * vx + vz * vz;
                  double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((c.x - a.x) * vx + (c.y - a.y) * vz) / l2));
                  double side = (a.x + t * vx - c.x) * -this.uz + (a.y + t * vz - c.y) * this.ux;
                  this.towardX = side >= 0.0 ? -this.uz : this.uz;
                  this.towardZ = side >= 0.0 ? this.ux : -this.ux;
               }
            }
         }
      }
   }

   /** Long slanting houses cut to under LONG (see `lot`). */
   public int shortened;

   /**
    * A long building more than 8 degrees off the world's axes cut to LONG less a block along its longest side, from the
    * end nearer its lot's street (S2, 2026-11-11); null where it is not long and slanting, or the cut would leave it
    * thinner than a house.
    */
   private Polygon shortened(Lot lot, Polygon b) {
      double bestLen = -1.0;
      double dx = 1.0;
      double dz = 0.0;
      for (int i = 0; i < b.size(); i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % b.size());
         double len = Point.distance(p, q);
         if (len > bestLen) {
            bestLen = len;
            dx = (q.x - p.x) / len;
            dz = (q.y - p.y) / len;
         }
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (Point p : b) {
         lo = Math.min(lo, p.x * dx + p.y * dz);
         hi = Math.max(hi, p.x * dx + p.y * dz);
      }

      double off = Math.abs(Math.IEEEremainder(Math.atan2(dz, dx), Math.PI / 2.0));
      if ((hi - lo) * this.unit < LONG || off <= Math.toRadians(8.0)) {
         return null;
      }

      // (The street's end: the end of the long side nearer the middle of the lot's front.)
      boolean fromLow = true;
      if (lot.frontA != null && lot.frontB != null) {
         double f = ((lot.frontA.x + lot.frontB.x) * dx + (lot.frontA.y + lot.frontB.y) * dz) / 2.0;
         fromLow = Math.abs(f - lo) <= Math.abs(f - hi);
      }

      double limit = fromLow ? lo + (LONG - 1.0) / this.unit : hi - (LONG - 1.0) / this.unit;
      List<Point> out = new ArrayList<>();
      for (int i = 0; i < b.size(); i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % b.size());
         double up = p.x * dx + p.y * dz;
         double uq = q.x * dx + q.y * dz;
         boolean inP = fromLow ? up <= limit : up >= limit;
         boolean inQ = fromLow ? uq <= limit : uq >= limit;
         if (inP) {
            out.add(p);
         }

         if (inP != inQ) {
            double t = (limit - up) / (uq - up);
            out.add(new Point(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t));
         }
      }

      if (out.size() < 3) {
         return null;
      }

      // (Still a house: as wide across as the least one.)
      double lo2 = Double.MAX_VALUE;
      double hi2 = -Double.MAX_VALUE;
      for (Point p : out) {
         lo2 = Math.min(lo2, -p.x * dz + p.y * dx);
         hi2 = Math.max(hi2, -p.x * dz + p.y * dx);
      }

      return (hi2 - lo2) * this.unit >= HOUSE_MIN - 1e-6 ? new Polygon(out) : null;
   }

   /** Half the lot's diagonal (model units). */
   private double radius(Lot lot) {
      double x0 = Double.MAX_VALUE;
      double z0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      double z1 = -Double.MAX_VALUE;
      for (Point v : lot.shape) {
         x0 = Math.min(x0, v.x);
         z0 = Math.min(z0, v.y);
         x1 = Math.max(x1, v.x);
         z1 = Math.max(z1, v.y);
      }

      return Fast.hypot(x1 - x0, z1 - z0) / 2.0;
   }

   /**
    * The building squared (to the lot's frame), or itself if squaring loses too much and it fits where it is, or null
    * if it cannot stand (by a wall, or too small to grow). `taken`: what it must not overlap.
    */
   private Polygon square(Lot lot, Polygon b, double minBlocks, double longBlocks, List<Polygon> taken, boolean keepAlways) {
      // A landmark already a rectangle along the world's axes (ChatGPT's kinds, Landmarks.axisRect) stays as it is where
      // it is dry and clear of the walls: squared again it only came out smaller. (By a wall it still turns to follow it:
      // the user, 2026-10-13.)
      // (The great cathedral keeps its rectangle by a wall too: it keeps its close from it, and built aslant it lost its
      // towers or more: 0s.8.)
      // (S2, 2026-10-18: ChatGPT's kinds keep theirs by a wall as well: turned to it they lost the room their builders need,
      // and the user's 0v.4 asks that the great buildings never fail; they stand back from the walls, Landmarks.byWall.)
      // (S2: and the pillagers' buildings, Landmarks.pillagers: each its template's square.)
      if (keepAlways && (!this.alongWall || "cathedral".equals(lot.landmark) || KEPT_KINDS.contains(lot.landmark)
         || lot.landmark != null && lot.landmark.startsWith(Landmarks.PILLAGER)) && axisRect(b) && this.dry(b)
         && this.clear(b)) {
         this.kept++;
         return b;
      }

      double min = minBlocks / this.unit;
      // Its longer side at least this.
      double minLong = longBlocks / this.unit;
      // Its size along its own longest side and across.
      Point a0 = b.get(0);
      double bestLen = -1.0;
      double dx = 1.0;
      double dz = 0.0;
      for (int i = 0; i < b.size(); i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % b.size());
         double len = Point.distance(p, q);
         if (len > bestLen) {
            bestLen = len;
            dx = (q.x - p.x) / len;
            dz = (q.y - p.y) / len;
         }
      }

      double lo1 = Double.MAX_VALUE;
      double hi1 = -Double.MAX_VALUE;
      double lo2 = Double.MAX_VALUE;
      double hi2 = -Double.MAX_VALUE;
      for (Point p : b) {
         double u = (p.x - a0.x) * dx + (p.y - a0.y) * dz;
         double v = -(p.x - a0.x) * dz + (p.y - a0.y) * dx;
         lo1 = Math.min(lo1, u);
         hi1 = Math.max(hi1, u);
         lo2 = Math.min(lo2, v);
         hi2 = Math.max(hi2, v);
      }

      double along = Math.max(min, hi1 - lo1);
      double across = Math.max(min, hi2 - lo2);
      // Squared to the frame: the long side along the frame's first axis if it ran nearer that.
      boolean alongU = Math.abs(dx * this.ux + dz * this.uz) >= Math.abs(-dx * this.uz + dz * this.ux);
      double wu = alongU ? along : across;
      double wv = alongU ? across : along;
      double area = Math.abs(b.square());
      Point c0 = b.centroid();
      Point lc = lot.shape.centroid();
      Point front = lot.frontA == null ? null : new Point((lot.frontA.x + lot.frontB.x) / 2.0, (lot.frontA.y + lot.frontB.y) / 2.0);
      if (Math.max(wu, wv) < minLong) {
         if (wu >= wv) {
            wu = minLong;
         } else {
            wv = minLong;
         }
      }

      double[] best = this.candidates(lot, c0, lc, front, wu, wv, area, min, minLong, taken);
      // A triangle or a sharp corner never stays (user, 2026-10-13: "avoid triangular structures as much as
      // possible"): squared at any size it fits; a landmark at least 3 x 3 blocks.
      boolean awkward = awkward(b);
      if (awkward && best == null && keepAlways) {
         best = this.candidates(lot, c0, lc, front, wu, wv, area, Math.min(min, AWKWARD_MIN / this.unit), Math.min(min, AWKWARD_MIN / this.unit), taken);
      }

      double blocks = area * this.unit * this.unit;
      double keep = blocks < SMALL || lot.ward == com.settlements2.core.watabou.wards.WardType.SLUM ? 0.35 : blocks < 2.5 * SMALL ? 0.45 : 0.6;
      if (this.alongWall) {
         // By a wall, following it matters more than size.
         keep = Math.min(keep, 0.4);
      }
      if (best != null && (awkward || best[2] * best[3] >= keep * Math.max(area, min * min))) {
         if (front != null && taken.isEmpty()) {
            this.slide(lot, best, taken);
         }

         this.squared++;
         this.aligned += this.alongWall ? 1 : 0;
         return this.rect(best[0], best[1], best[2], best[3]);
      }

      // Not squared: as it was, if it is big enough, dry, clear of the walls and of what is taken.
      boolean dry = this.dry(b);
      if (dry && !awkward && this.clear(b) && (keepAlways || (hi1 - lo1 >= min - 1e-9 && hi2 - lo2 >= min - 1e-9
         && Math.max(hi1 - lo1, hi2 - lo2) >= minLong - 1e-9 && !this.overlaps(b, taken)))) {
         this.kept++;
         return this.alongWall ? this.facing(b, min) : b;
      }

      if (keepAlways && dry) {
         // A landmark too near a wall: squared smaller if it can be, else drawn in towards its middle until it clears
         // the wall (a guardhouse by a gate).
         if (best != null) {
            this.squared++;
            this.aligned += this.alongWall ? 1 : 0;
            return this.rect(best[0], best[1], best[2], best[3]);
         }

         Point c = b.centroid();
         for (double f = 0.9; f >= 0.45; f -= 0.1) {
            List<Point> in = new ArrayList<>();
            for (Point v : b) {
               in.add(new Point(c.x + (v.x - c.x) * f, c.y + (v.y - c.y) * f));
            }

            Polygon smaller = new Polygon(in);
            if (this.clear(smaller)) {
               this.kept++;
               return smaller;
            }
         }

         // Its middle is on the wall (the wall was made straight through its lot at a gate): left out.
         return null;
      }

      return null;
   }

   /** Whether `b` is a rectangle along the world's axes. */
   private static boolean axisRect(Polygon b) {
      if (b.size() != 4) {
         return false;
      }

      for (int i = 0; i < 4; i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % 4);
         if (Math.abs(p.x - q.x) > 1e-9 && Math.abs(p.y - q.y) > 1e-9) {
            return false;
         }
      }

      return true;
   }

   /**
    * A main building moved along its frame, as far as it stays in its lot and clear, towards its street until it
    * touches it (squared to the world, a house on a slanting street would otherwise stand back from it).
    */
   private void slide(Lot lot, double[] r, List<Polygon> taken) {
      double[] street = {lot.frontA.x, lot.frontA.y, lot.frontB.x, lot.frontB.y};
      for (int pass = 0; pass < 6; pass++) {
         double d = distance(this.rect(r[0], r[1], r[2], r[3]), street);
         if (d < 0.2) {
            return;
         }

         double bestD = d;
         double bx = r[0];
         double bz = r[1];
         // Along the frame's four ways, and straight at the street's nearest point.
         double[] to = nearest(r[0], r[1], street);
         double tx = to[0] - r[0];
         double tz = to[1] - r[1];
         double tl = Math.max(1e-9, Fast.hypot(tx, tz));
         for (int k = 0; k < 5; k++) {
            double wx = k == 0 ? this.ux : k == 1 ? -this.ux : k == 2 ? -this.uz : k == 3 ? this.uz : tx / tl;
            double wz = k == 0 ? this.uz : k == 1 ? -this.uz : k == 2 ? this.ux : k == 3 ? -this.ux : tz / tl;
            if (distance(this.rect(r[0] + wx * 0.05, r[1] + wz * 0.05, r[2], r[3]), street) >= d) {
               continue;
            }

            // How far it can go that way, then the step on the way that brings it nearest the street.
            double lo = 0.0;
            double hi = 3.0 * d;
            if (this.fits(lot, r[0] + wx * hi, r[1] + wz * hi, r[2], r[3], taken)) {
               lo = hi;
            } else {
               for (int i = 0; i < 6; i++) {
                  double mid = (lo + hi) / 2.0;
                  if (this.fits(lot, r[0] + wx * mid, r[1] + wz * mid, r[2], r[3], taken)) {
                     lo = mid;
                  } else {
                     hi = mid;
                  }
               }
            }

            for (int j = 1; j <= 6; j++) {
               double t = lo * j / 6.0;
               double e = distance(this.rect(r[0] + wx * t, r[1] + wz * t, r[2], r[3]), street);
               if (e < bestD - 1e-6) {
                  bestD = e;
                  bx = r[0] + wx * t;
                  bz = r[1] + wz * t;
               }
            }
         }

         if (bx == r[0] && bz == r[1]) {
            return;
         }

         r[0] = bx;
         r[1] = bz;
      }
   }

   /**
    * The best rectangle in the lot's frame for a building of about wu x wv (model units), at least `min` each way:
    * {middle x, z, size along u, v}, or null. Where it stood, then towards the lot's middle, then towards the street;
    * its own proportions, turned, then squarer and longer ones of the same area.
    */
   private double[] candidates(Lot lot, Point c0, Point lc, Point front, double wu, double wv, double area, double min, double minLong,
      List<Polygon> taken) {
      double[] best = null;
      double bestScore = -Double.MAX_VALUE;
      for (int k = 0; k < 7; k++) {
         double t = k < 5 ? k * 0.25 : (k - 4) * 0.2;
         Point to = k < 5 ? lc : front;
         if (to == null) {
            continue;
         }

         double cx = c0.x + (to.x - c0.x) * t;
         double cz = c0.y + (to.y - c0.y) * t;
         for (int o = 0; o < ASPECTS.length; o++) {
            double f = ASPECTS[o];
            double eu = o == 1 ? wv : Math.sqrt(wu * wv) * Math.pow(wu / wv, 0.5 * f);
            double ev = o == 1 ? wu : wu * wv / eu;
            double s = this.fit(lot, cx, cz, eu, ev, taken);
            if (s <= 0.0 || s * eu < min - 1e-9 || s * ev < min - 1e-9 || s * Math.max(eu, ev) < minLong - 1e-9) {
               continue;
            }

            double got = s * s * eu * ev;
            double score = got * (o == 0 ? 1.0 : 0.9) - (front == null ? 0.0 : 0.02 * Fast.hypot(cx - front.x, cz - front.y) * area);
            if (score > bestScore) {
               bestScore = score;
               best = new double[]{cx, cz, s * eu, s * ev};
            }
         }
      }

      return best;
   }

   /** A shape that reads badly in blocks: fewer than four corners, or a corner sharper than 60 degrees. */
   public static boolean awkward(Polygon b) {
      int n = b.size();
      int corners = 0;
      for (int i = 0; i < n; i++) {
         Point p = b.get((i + n - 1) % n);
         Point q = b.get(i);
         Point r = b.get((i + 1) % n);
         double ax = p.x - q.x;
         double az = p.y - q.y;
         double bx = r.x - q.x;
         double bz = r.y - q.y;
         double la = Fast.hypot(ax, az);
         double lb = Fast.hypot(bx, bz);
         if (la < 1e-9 || lb < 1e-9) {
            continue;
         }

         double cos = (ax * bx + az * bz) / (la * lb);
         if (cos < -0.996) {
            continue; // straight on: not a corner
         }

         corners++;
         if (cos > 0.5) {
            return true; // sharper than 60 degrees
         }
      }

      return corners < 4;
   }

   /**
    * A building by a wall that keeps its angle, with the shape of the wall on its side facing it (user, 2026-10-13):
    * the corner nearest the wall cut off along the wall's direction, level with the next corner, if that loses at
    * most a third of it and leaves it `min` across.
    */
   private Polygon facing(Polygon b, double min) {
      int n = b.size();
      double[] h = new double[n];
      double top = -Double.MAX_VALUE;
      for (int i = 0; i < n; i++) {
         h[i] = b.get(i).x * this.towardX + b.get(i).y * this.towardZ;
         top = Math.max(top, h[i]);
      }

      double next = -Double.MAX_VALUE;
      for (int i = 0; i < n; i++) {
         if (h[i] < top - 1e-6) {
            next = Math.max(next, h[i]);
         }
      }

      if (next == -Double.MAX_VALUE || top - next < 0.3) {
         // Already square to the wall (or as good as).
         return b;
      }

      // The polygon on the side of the line h = next away from the wall.
      List<Point> out = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % n);
         double hp = h[i] - next;
         double hq = h[(i + 1) % n] - next;
         if (hp <= 1e-9) {
            out.add(p);
         }

         if (hp > 1e-9 && hq < -1e-9 || hp < -1e-9 && hq > 1e-9) {
            double t = hp / (hp - hq);
            out.add(new Point(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t));
         }
      }

      if (out.size() < 4) {
         return b;
      }

      Polygon cutOff = new Polygon(out);
      if (awkward(cutOff)) {
         return b;
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (Point p : cutOff) {
         double u = p.x * this.ux + p.y * this.uz;
         lo = Math.min(lo, u);
         hi = Math.max(hi, u);
      }

      double deep = next;
      for (double v : h) {
         deep = Math.min(deep, v);
      }

      // (Measured along its own longest side too: a slanting cut could leave a house under the six blocks it needs across,
      // found 2026-10-17 by a crooked slum house of 13.7 x 5.8.)
      if (Math.abs(cutOff.square()) < Math.abs(b.square()) * 2.0 / 3.0 || hi - lo < min || next - deep < min || across(cutOff) < min - 1e-9) {
         return b;
      }

      this.cut++;
      return cutOff;
   }

   /** A polygon's width across its longest side. */
   private static double across(Polygon b) {
      double best = -1.0;
      double dx = 1.0;
      double dz = 0.0;
      for (int i = 0; i < b.size(); i++) {
         Point p = b.get(i);
         Point q = b.get((i + 1) % b.size());
         double len = Point.distance(p, q);
         if (len > best) {
            best = len;
            dx = (q.x - p.x) / len;
            dz = (q.y - p.y) / len;
         }
      }

      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (Point p : b) {
         double v = -p.x * dz + p.y * dx;
         lo = Math.min(lo, v);
         hi = Math.max(hi, v);
      }

      return hi - lo;
   }

   /** The point of a segment {ax, az, bx, bz} nearest (x, z). */
   private static double[] nearest(double x, double z, double[] s) {
      double vx = s[2] - s[0];
      double vz = s[3] - s[1];
      double l2 = vx * vx + vz * vz;
      double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - s[0]) * vx + (z - s[1]) * vz) / l2));
      return new double[]{s[0] + t * vx, s[1] + t * vz};
   }

   /** The rectangle eu x ev round (cx, cz) in the lot's frame. */
   private Polygon rect(double cx, double cz, double eu, double ev) {
      double ax = this.ux * eu / 2.0;
      double az = this.uz * eu / 2.0;
      double bx = -this.uz * ev / 2.0;
      double bz = this.ux * ev / 2.0;
      return Polygon.of(new Point(cx - ax - bx, cz - az - bz), new Point(cx + ax - bx, cz + az - bz), new Point(cx + ax + bx, cz + az + bz),
         new Point(cx - ax + bx, cz - az + bz));
   }

   /** The largest scale (up to 1) at which the rectangle of size eu x ev round (cx, cz) fits; 0 if none. */
   private double fit(Lot lot, double cx, double cz, double eu, double ev, List<Polygon> taken) {
      if (!this.fits(lot, cx, cz, eu * 0.3, ev * 0.3, taken)) {
         return 0.0;
      }

      if (this.fits(lot, cx, cz, eu, ev, taken)) {
         return 1.0;
      }

      double lo = 0.3;
      double hi = 1.0;
      for (int i = 0; i < 7; i++) {
         double mid = (lo + hi) / 2.0;
         if (this.fits(lot, cx, cz, eu * mid, ev * mid, taken)) {
            lo = mid;
         } else {
            hi = mid;
         }
      }

      return lo;
   }

   private boolean fits(Lot lot, double cx, double cz, double eu, double ev, List<Polygon> taken) {
      Polygon r = this.rect(cx, cz, eu, ev);
      for (Point c : r) {
         if (!inside(lot.shape, c.x, c.y)) {
            return false;
         }
      }

      for (Point v : lot.shape) {
         // A notch of the lot reaching into it: the lot's corner strictly inside the rectangle.
         double lu = (v.x - cx) * this.ux + (v.y - cz) * this.uz;
         double lv = -(v.x - cx) * this.uz + (v.y - cz) * this.ux;
         if (Math.abs(lu) < eu / 2.0 - 1e-6 && Math.abs(lv) < ev / 2.0 - 1e-6) {
            return false;
         }
      }

      if (!this.clear(r) || this.overlaps(r, taken)) {
         return false;
      }

      if (this.wetNear) {
         // Dry all over and a little round (a tenth of a unit): a grid of points about a block apart (a stream can
         // pass between the corners).
         double m = 0.1;
         int nu = Math.max(2, (int)Math.ceil((eu + 2 * m) * this.unit) + 1);
         int nv = Math.max(2, (int)Math.ceil((ev + 2 * m) * this.unit) + 1);
         for (int i = 0; i < nu; i++) {
            for (int j = 0; j < nv; j++) {
               double a = -eu / 2.0 - m + (eu + 2 * m) * i / (nu - 1);
               double b = -ev / 2.0 - m + (ev + 2 * m) * j / (nv - 1);
               if (this.site.water(new Point(cx + this.ux * a - this.uz * b, cz + this.uz * a + this.ux * b))) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** Whether a building is dry all over. */
   private boolean dry(Polygon b) {
      for (Point p : Footprints.samples(b, 0.5, 0.1)) {
         if (this.site.water(p)) {
            return false;
         }
      }

      return true;
   }

   /** Whether a building keeps WALL_GAP blocks from every built wall's face and tower. */
   private boolean clear(Polygon b) {
      for (double[] w : this.near) {
         if (distance(b, w) < w[4]) {
            return false;
         }
      }

      return true;
   }

   private boolean overlaps(Polygon b, List<Polygon> taken) {
      for (Polygon t : taken) {
         if (Footprints.overlap(b, t)) {
            return true;
         }
      }

      return false;
   }

   /** Distance from a polygon to a segment {ax, az, bx, bz} (0 if they cross or the segment is inside). */
   private static double distance(Polygon p, double[] s) {
      if (inside(p, s[0], s[1]) || inside(p, s[2], s[3])) {
         return 0.0;
      }

      double best = Double.MAX_VALUE;
      for (int i = 0; i < p.size(); i++) {
         Point a = p.get(i);
         Point b = p.get((i + 1) % p.size());
         if (cross(a.x, a.y, b.x, b.y, s[0], s[1], s[2], s[3])) {
            return 0.0;
         }

         best = Math.min(best, segment(a.x, a.y, s[0], s[1], s[2], s[3]));
         best = Math.min(best, segment(s[0], s[1], a.x, a.y, b.x, b.y));
      }

      return best;
   }

   private static boolean cross(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz) {
      double d1 = (dx - cx) * (az - cz) - (dz - cz) * (ax - cx);
      double d2 = (dx - cx) * (bz - cz) - (dz - cz) * (bx - cx);
      double d3 = (bx - ax) * (cz - az) - (bz - az) * (cx - ax);
      double d4 = (bx - ax) * (dz - az) - (bz - az) * (dx - ax);
      return d1 * d2 < 0 && d3 * d4 < 0;
   }

   /**
    * The direction of a closed line near piece i, from the point `reach` before the point of piece i nearest c to the
    * point `reach` after it (along the line), or null if the line is too short.
    */
   private static double[] direction(List<Point> line, int i, Point c, double reach) {
      int n = line.size();
      Point a = line.get(i);
      Point b = line.get((i + 1) % n);
      double vx = b.x - a.x;
      double vz = b.y - a.y;
      double len = Fast.hypot(vx, vz);
      double t = len < 1e-12 ? 0.0 : Math.max(0.0, Math.min(len, ((c.x - a.x) * vx + (c.y - a.y) * vz) / len));
      Point fore = walk(line, i, t, reach, 1);
      Point back = walk(line, i, t, reach, -1);
      double d = Point.distance(back, fore);
      return d < 1e-6 ? null : new double[]{(fore.x - back.x) / d, (fore.y - back.y) / d};
   }

   /** The point `dist` along a closed line from `t` along piece i, forwards (1) or backwards (-1). */
   private static Point walk(List<Point> line, int i, double t, double dist, int way) {
      int n = line.size();
      int k = i;
      Point a = line.get(k);
      Point b = line.get((k + 1) % n);
      double len = Point.distance(a, b);
      // Where on piece k the walk starts, from a.
      double at = t;
      double go = dist;
      for (int steps = 0; steps < n; steps++) {
         double left = way > 0 ? len - at : at;
         if (go <= left) {
            break;
         }

         go -= left;
         k = Math.floorMod(k + way, n);
         a = line.get(k);
         b = line.get((k + 1) % n);
         len = Point.distance(a, b);
         at = way > 0 ? 0.0 : len;
      }

      at += way * go;
      double f = len < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, at / len));
      return new Point(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f);
   }

   private static double segment(double px, double pz, double ax, double az, double bx, double bz) {
      double vx = bx - ax;
      double vz = bz - az;
      double l2 = vx * vx + vz * vz;
      double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - ax) * vx + (pz - az) * vz) / l2));
      return Fast.hypot(px - ax - t * vx, pz - az - t * vz);
   }

   private static boolean inside(List<Point> poly, double x, double z) {
      boolean in = false;
      for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
         Point a = poly.get(i);
         Point b = poly.get(j);
         if ((a.y > z) != (b.y > z) && x < (b.x - a.x) * (z - a.y) / (b.y - a.y) + a.x) {
            in = !in;
         }
      }

      return in;
   }
}
