/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.locationtech.jts.geom.Geometry;

/**
 * The city's open spaces (PLAN §7.10): small squares where three or more main streets meet, stall rows on the
 * market squares, churchyards behind the churches, and trees in squares, gardens and churchyards.
 */
public final class OpenSpaces {
   private OpenSpaces() {
   }

   public static void lay(Fabric f, Model m, Rnd rnd) {
      squares(f, m, rnd);
      spindle(f, m, rnd);
      stalls(f, m, rnd);
      churchyards(f);
      trees(f, rnd);
   }

   /** Squares at the busiest junctions inside the city, kept apart from the market and from each other. */
   private static void squares(Fabric f, Model m, Rnd rnd) {
      int limit = m.nPatches < 8 ? 0 : m.nPatches < 14 ? 1 : m.nPatches < 26 ? 3 : 6;
      if (limit == 0) {
         return;
      }

      Map<Point, Set<Point>> links = new IdentityHashMap<>();
      for (Polygon artery : m.arteries) {
         for (int i = 1; i < artery.size(); i++) {
            links.computeIfAbsent(artery.get(i - 1), k -> new LinkedHashSet<>()).add(artery.get(i));
            links.computeIfAbsent(artery.get(i), k -> new LinkedHashSet<>()).add(artery.get(i - 1));
         }
      }

      Point centre = m.plaza != null ? m.plaza.shape.centroid() : m.center;
      List<Point> chosen = new ArrayList<>();
      List<Point> candidates = new ArrayList<>();
      for (Map.Entry<Point, Set<Point>> e : links.entrySet()) {
         Point v = e.getKey();
         // (Inside an inner ring's gate is a fine place for one; at the town gates the street leaves town.)
         if (e.getValue().size() < 3 || m.border.gates.contains(v) || m.plaza != null && m.plaza.shape.containsPoint(v)) {
            continue;
         }

         boolean inside = true;
         for (Patch p : m.patchByVertex(v)) {
            inside &= p.withinCity && !p.water;
         }

         if (inside && Point.distance(v, centre) > 6.0) {
            candidates.add(v);
         }
      }

      // The most-travelled first: more streets meeting, nearer the middle.
      candidates.sort(java.util.Comparator.comparingDouble(v -> -links.get(v).size() * 10.0 + Point.distance(v, centre) * 0.1));
      // Then a square just inside each town gate, where the street from it first bends or meets another.
      if (m.wall != null) {
         for (Point gate : m.wall.gates) {
            for (Point next : links.getOrDefault(gate, Set.of())) {
               boolean inside = true;
               for (Patch p : m.patchByVertex(next)) {
                  inside &= p.withinWalls && !p.water;
               }

               if (inside && !candidates.contains(next) && !(m.plaza != null && m.plaza.shape.containsPoint(next))) {
                  candidates.add(next);
               }
            }
         }
      }

      for (Point v : candidates) {
         if (chosen.size() >= limit) {
            break;
         }

         boolean apart = true;
         for (Point c : chosen) {
            apart &= Point.distance(c, v) > 15.0;
         }

         if (!apart) {
            continue;
         }

         // (Not where it would bite into a landmark's building, at its biggest: an inn by a gate, a corner of its
         // template's square cut away, was squared and turned to the wall and its template no longer fitted, 2026-11-02.)
         Geometry reach = Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(v.x, v.y)).buffer(3.0);
         boolean bites = false;
         for (Lot lot : f.lots) {
            bites |= lot.use == Lot.Use.LANDMARK && lot.footprint != null && lot.footprint.size() >= 3 && reach.intersects(Geo.of(lot.footprint));
         }

         if (bites) {
            continue;
         }

         chosen.add(v);
         double r = 2.2 + rnd.nextFloat() * 0.8;
         Polygon square = new Polygon();
         for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4.0 + Math.PI / 8.0;
            square.add(new Point(v.x + Math.cos(a) * r, v.y + Math.sin(a) * r));
         }

         carve(f, square);
         f.squares.add(square);
      }
   }

   /**
    * A high-street town's market: the main street widened into a spindle in the middle of the town (Thame, Chipping
    * Campden), cut out of the lots either side, with its stalls.
    */
   private static void spindle(Fabric f, Model m, Rnd rnd) {
      if (m.options.seeds != Model.SeedPattern.AXIS || m.axis.isEmpty() || m.plaza != null) {
         return;
      }

      double ux = Math.cos(m.options.axisAngle);
      double uy = Math.sin(m.options.axisAngle);
      Point c = m.center;
      double half = 6.0 + rnd.nextFloat() * 3.0;
      double width = 2.6 + rnd.nextFloat() * 0.8;
      Polygon lens = new Polygon();
      int n = 10;
      for (int k = 0; k <= n; k++) {
         double t = -half + 2.0 * half * k / n;
         double w = width * (1.0 - (t / half) * (t / half)) + 0.6;
         lens.add(new Point(c.x + ux * t - uy * w, c.y + uy * t + ux * w));
      }

      for (int k = n; k >= 0; k--) {
         double t = -half + 2.0 * half * k / n;
         double w = width * (1.0 - (t / half) * (t / half)) + 0.6;
         lens.add(new Point(c.x + ux * t + uy * w, c.y + uy * t - ux * w));
      }

      carve(f, lens);
      Patch patch = m.core != null ? m.core : m.patches.get(0);
      Lot market = new Lot(lens, null, null, Frontage.ARTERY, Lot.Use.LANDMARK, patch, patch.ward.type());
      market.landmark = "market";
      market.storeys = 0;
      f.lots.add(market);
   }

   /** The square taken out of the lots it touches; a lot or house left too small goes. */
   private static void carve(Fabric f, Polygon square) {
      Geometry sq = Geo.of(square);
      List<Lot> gone = new ArrayList<>();
      for (Lot lot : f.lots) {
         Geometry g = Geo.of(lot.shape);
         if (!g.intersects(sq)) {
            continue;
         }

         double before = g.getArea();
         Polygon rest = Geo.largest(Geo.difference(g, sq));
         if (rest == null || Math.abs(rest.square()) < before * 0.3) {
            gone.add(lot);
            continue;
         }

         lot.shape = rest;
         if (lot.footprint != null) {
            Geometry fp = Geo.of(lot.footprint);
            Polygon left = Geo.largest(Geo.difference(fp, sq));
            if (left == null || Math.abs(left.square()) < fp.getArea() * 0.5) {
               lot.footprint = null;
               lot.use = lot.use == Lot.Use.LANDMARK ? Lot.Use.LANDMARK : Lot.Use.VACANT;
            } else {
               lot.footprint = left;
            }
         }

         lot.sheds.removeIf(s -> Geo.of(s).intersects(sq));
      }

      f.lots.removeAll(gone);
      for (Block b : f.blocks) {
         b.lots.removeAll(gone);
      }
   }

   /**
    * A market stall's pad along the square's edge and in from it (blocks): the stall templates are 8 x 8 at most (the 36th
    * list's 1h.23, the user: "amke the market stalls (atleast 1.5 times )bigger"; they were 5 x 5 at most, 1g.2).
    */
   static final double STALL_WIDE = 8.0;
   static final double STALL_DEEP = 8.0;
   /** The walk between two stalls (blocks), and kept clear round each (1h.23: no stall's door shut by another). */
   static final double STALL_GAP = 3.0;
   /** Kept clear at each corner of the square's edge, where the streets come in (blocks). */
   static final double STALL_CORNER = 4.0;
   /** 1h.23: kept clear round the square's middle (its well, cross or fountain, 3 across at most), blocks. */
   static final double STALL_MIDDLE = 3.0;

   /**
    * Stalls round the edge of each market square, facing in, the well or cross left in the middle (the user's pick of
    * 2026-11-10 night, docs/picks/stalls-forms-2026-11-10.json: "round the edges, but just enough that fits in the
    * available space of a settlement market area"; it replaces the second row of 2026-10-14): on each side of the square
    * as many 8 x 8 pads as fit (5 x 5 before the 36th list's 1h.23) with a walk between them, spaced evenly, its corners kept clear for the streets coming in.
    * None of them is counted as a building when the town is sized (Fabric.extraStalls): the market's furniture never
    * makes a town bigger or smaller.
    */
   private static void stalls(Fabric f, Model m, Rnd rnd) {
      double unit = m.site != null ? m.site.unit : 1.0;
      for (Lot lot : f.lots) {
         if (lot.use != Lot.Use.LANDMARK || !"market".equals(lot.landmark)) {
            continue;
         }

         // (2026-11-16: rows that make aisles round a centrepiece, MarketLayout. A square with room for few in rows, a
         // spindle market, a narrow or odd one, keeps whichever has more stalls, those or the single row round its edge:
         // the user's "how ever many fit".)
         // (The rows stand round the square's own fountain (MarketDress), so the ward's statue or fountain (watabou's
         // Market.createGeometry, the lot's one shed until now) goes with them: kept, it was squared into a stall in the
         // middle, and the rows' stalls that met it were left out by Squaring, 4 of 5 and 3 of 6 in TownLifeTest's city.)
         List<Polygon> grid = rows(m, lot);
         if (grid.size() >= MarketLayout.FEW_PADS) {
            lot.sheds.clear();
            lot.sheds.addAll(grid);
            continue;
         }

         int before = lot.sheds.size();
         double area = Math.abs(lot.shape.square());
         double in = area < 120.0 ? 0.9 : 1.6;
         Polygon ring = Geo.largest(Geo.of(lot.shape).buffer(-in));
         if (ring != null) {
            row(f, lot, ring, unit, new ArrayList<>());
         }

         List<Polygon> old = new ArrayList<>(lot.sheds.subList(before, lot.sheds.size()));
         lot.sheds.subList(before, lot.sheds.size()).clear();
         if (old.size() <= grid.size()) {
            lot.sheds.clear();
         }

         lot.sheds.addAll(old.size() > grid.size() ? old : grid);
      }
   }

   /**
    * The market's stalls in rows (MarketLayout, worked out in whole blocks): each pad its 8 x 8 box, its corners ordered so
    * that the first names its front (MarketLayout.rect). Empty when fewer than MarketLayout.MIN_PADS fit.
    */
   private static List<Polygon> rows(Model m, Lot lot) {
      double unit = m.site != null ? m.site.unit : 1.0;
      double ox = m.site != null ? m.site.bx(new Point(0.0, 0.0)) : 0.0;
      double oz = m.site != null ? m.site.bz(new Point(0.0, 0.0)) : 0.0;
      List<double[]> outline = new ArrayList<>();
      for (Point v : lot.shape) {
         outline.add(new double[]{ox + v.x * unit, oz + v.y * unit});
      }

      MarketLayout.Result r = MarketLayout.lay(outline);
      List<Polygon> pads = new ArrayList<>();
      if (r.pads().size() < MarketLayout.MIN_PADS) {
         return pads;
      }

      for (MarketLayout.Pad p : r.pads()) {
         Polygon pad = new Polygon();
         for (double[] v : MarketLayout.rect(p.x(), p.z(), p.x() + MarketLayout.PAD, p.z() + MarketLayout.PAD, p.front())) {
            pad.add(new Point((v[0] - ox) / unit, (v[1] - oz) / unit));
         }

         pads.add(pad);
      }

      return pads;
   }

   /**
    * One row of stalls round a ring, inward of it, side by side (S2, 1g.2). A pad is kept (1h.23) only where what is built
    * on it, the stall square to the world and as wide as the pad in the middle of its box (ChunkLayout.stalls), lies in
    * the square, STALL_GAP from every stall kept before it (at a corner the next side's first stall met the last one's;
    * a booth's side door must open on the walk) and STALL_MIDDLE from the square's middle; `kept` those kept so far.
    */
   private static void row(Fabric f, Lot lot, Polygon ring, double unit, List<Geometry> kept) {
      double wide = STALL_WIDE / unit;
      double deep = STALL_DEEP / unit;
      double gap = STALL_GAP / unit;
      double corner = STALL_CORNER / unit;
      Geometry square = Geo.of(lot.shape);
      Point middle = lot.shape.centroid();
      int m = ring.size();
      for (int i = 0; i < m; i++) {
         Point a = ring.get(i);
         Point b = ring.get((i + 1) % m);
         double len = Point.distance(a, b);
         // (1h.23: a pinwheel. The side's stalls from its first corner on; its last corner left for the next side's first
         // stall, as deep as a stall and a walk: centred, an 8-deep stall on each side of a middling square met the next
         // side's near the middle, and most were dropped.)
         double end = len - Math.max(corner, deep + gap);
         double room = end - corner;
         int n = (int)Math.floor((room + gap) / (wide + gap));
         // (Spread evenly from the first corner to the room's end: the first at the corner, the last at the end.)
         double step = n > 1 ? (room - wide) / (n - 1) : 0.0;
         for (int k = 0; k < n; k++) {
            place(lot, a, b, len, corner + k * step, wide, deep, gap, unit, square, middle, kept);
         }
      }

      // (Then as many more as fit, the user's "how ever many fit": along each side again a block at a time, wherever one
      // is clear of the rest; a small square's even spacing left room for more. Its corners kept clear, where the streets
      // come in.)
      for (int i = 0; i < m; i++) {
         Point a = ring.get(i);
         Point b = ring.get((i + 1) % m);
         double len = Point.distance(a, b);
         for (double t = corner; t + wide <= len - corner + 1e-9; t += 1.0 / unit) {
            if (place(lot, a, b, len, t, wide, deep, gap, unit, square, middle, kept)) {
               t += wide + gap - 1.0 / unit;
            }
         }
      }
   }

   /**
    * A stall's pad `t` along the side from `a` to `b`, inward of it, if it is clear: what is built, the stall square to the
    * world as wide as the pad in the middle of its place along the side, in the square, STALL_MIDDLE from its middle and
    * `gap` from every pad kept (1h.23). The pad is that square (Squaring keeps it as it is: squared again it came out 5
    * x 5, and two met).
    */
   private static boolean place(Lot lot, Point a, Point b, double len, double t, double wide, double deep, double gap, double unit, Geometry square,
      Point middle, List<Geometry> kept) {
      double ux = (b.x - a.x) / len;
      double uy = (b.y - a.y) / len;
      // Inward (the ring is counter-clockwise).
      double nx = -uy;
      double ny = ux;
      double cx = a.x + ux * t + (ux * wide + nx * deep) / 2.0;
      double cy = a.y + uy * t + (uy * wide + ny * deep) / 2.0;
      double h = Math.max(wide, deep) / 2.0;
      // (Its front toward the square's middle, named by its first corner: MarketLayout.rect.)
      double fx = middle.x - cx;
      double fy = middle.y - cy;
      int front = Math.abs(fx) >= Math.abs(fy) ? (fx >= 0.0 ? 1 : 3) : (fy >= 0.0 ? 2 : 0);
      Polygon stall = new Polygon();
      for (double[] v : MarketLayout.rect(cx - h, cy - h, cx + h, cy + h, front)) {
         stall.add(new Point(v[0], v[1]));
      }
      Geometry foot = Geo.of(stall);
      if (!square.covers(foot) || foot.distance(Geo.F.createPoint(new org.locationtech.jts.geom.Coordinate(middle.x, middle.y))) < STALL_MIDDLE / unit) {
         return false;
      }

      for (Geometry g : kept) {
         if (foot.distance(g) < gap - 1e-6) {
            return false;
         }
      }

      kept.add(foot);
      lot.sheds.add(stall);
      return true;
   }

   /**
    * The courtyard or garden behind a church is its churchyard; a chapel's too (the user's 0t.32, 2026-10-16: "graveyards
    * near the church, chapel or cathedral"; only churches had one). A cathedral's lot is its whole block (no lot beside
    * it): its churchyard is to be laid in its own grounds (HANDOFF §3 item 0u).
    */
   private static void churchyards(Fabric f) {
      for (Lot church : new ArrayList<>(f.lots)) {
         if (church.use != Lot.Use.LANDMARK || !java.util.Set.of("church", "chapel").contains(church.landmark) || church.block == null) {
            continue;
         }

         Geometry c = Geo.of(church.shape);
         Lot best = null;
         for (Lot lot : church.block.lots) {
            if ((lot.use == Lot.Use.COURTYARD || lot.use == Lot.Use.GARDEN) && Geo.of(lot.shape).distance(c) < 0.1
               && (best == null || Math.abs(lot.shape.square()) > Math.abs(best.shape.square()))) {
               best = lot;
            }
         }

         // (None open beside it: a vacant lot touching it, else the biggest house, shop or workshop touching it gives way
         // to the churchyard, the room for its rows of graves; found 2026-10-17, town churches with shops and workshops all
         // round and no graves.)
         for (Lot lot : best == null ? church.block.lots : List.<Lot>of()) {
            if (lot.use == Lot.Use.VACANT && Geo.of(lot.shape).distance(c) < 0.1
               && (best == null || Math.abs(lot.shape.square()) > Math.abs(best.shape.square()))) {
               best = lot;
            }
         }

         for (Lot lot : best == null ? church.block.lots : List.<Lot>of()) {
            if ((lot.use == Lot.Use.HOUSE || lot.use == Lot.Use.SHOP || lot.use == Lot.Use.WORKSHOP) && Geo.of(lot.shape).distance(c) < 0.1
               && (best == null || Math.abs(lot.shape.square()) > Math.abs(best.shape.square()))) {
               best = lot;
            }
         }

         if (best != null) {
            best.use = Lot.Use.CEMETERY;
            best.footprint = null;
            best.sheds.clear();
         }
      }
   }

   /** Trees: a few round each square, scattered in patricians' gardens and churchyards. */
   private static void trees(Fabric f, Rnd rnd) {
      for (Polygon square : f.squares) {
         Point c = square.centroid();
         int n = 2 + rnd.nextInt(0, 3);
         for (int k = 0; k < n; k++) {
            double a = rnd.nextFloat() * 2.0 * Math.PI;
            f.trees.add(new Point(c.x + Math.cos(a) * 1.3, c.y + Math.sin(a) * 1.3));
         }
      }

      for (Lot lot : f.lots) {
         double per = lot.use == Lot.Use.GARDEN ? 10.0 : lot.use == Lot.Use.CEMETERY ? 8.0 : 0.0;
         if (per == 0.0) {
            continue;
         }

         int n = (int)(Math.abs(lot.shape.square()) / per);
         double[] box = box(lot.shape);
         for (int k = 0, tries = 0; k < n && tries < n * 10; tries++) {
            double x = box[0] + rnd.nextFloat() * (box[2] - box[0]);
            double y = box[1] + rnd.nextFloat() * (box[3] - box[1]);
            if (com.settlements2.core.city.Footprints.inside(lot.shape, x, y)) {
               f.trees.add(new Point(x, y));
               k++;
            }
         }
      }
   }

   static double[] box(Polygon p) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point v : p) {
         b[0] = Math.min(b[0], v.x);
         b[1] = Math.min(b[1], v.y);
         b[2] = Math.max(b[2], v.x);
         b[3] = Math.max(b[3], v.y);
      }

      return b;
   }
}
