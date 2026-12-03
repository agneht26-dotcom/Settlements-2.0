/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;

/**
 * A market square on a steep slope in tiers joined by flights (the user's pick of 2026-11-29, "Let the market step": "a big
 * market square on a steep slope gets two levels joined by a few steps, so it meets both neighbours";
 * docs/picks/steep-market-2026-11-29.json). A market is levelled as one lot, and the great buildings round it are held
 * level with their own streets: where two of them stand more than 2 x APART apart (RoughLandTest's steep town: an inn at
 * 101 and a guardhouse at 121 on either side of its market), no one level meets both within APART, and the square stood a
 * cliff under one and over the other. Such a market is cut across, along the world axis nearest the way from its lowest
 * held neighbour to its highest, into tiers, each APART or less from the next and from the held lots it touches; each tier
 * a lot of its own (the market's index kept for the lowest, the others added at the end of the plots), held at its height
 * (GroundPlan's `held`); between two tiers a flight three blocks wide, walled, of stone brick (the terrace-stairs pick of
 * 2026-11-19, look A, "the walled 3-wide stone-brick flight with landings everywhere else": a market's inside is neither a
 * main street nor a castle's way), cut into the deeper of the two, and a parapet along the upper tier's edge. The square's
 * dress is laid once from its whole outline (one fountain), each piece of it on the tier it stands on; a stall or a piece
 * across a tier's edge or a flight is left out. Where the cut cannot be made (the held lots overlap along the axis, a tier
 * too shallow, no room for a flight) the market is left as it was.
 */
final class MarketTiers {
   /** Each tier stands at most this far from the next and from each held lot beside it (RoughLandTest's measure). */
   static final int APART = 6;
   /** At most so many tiers. */
   static final int MAX_TIERS = 4;
   /**
    * A tier between two others at least this deep along the cut's axis (blocks): a landing between their flights. (Beside
    * the flights a two-deep landing is a parapet's row and a ledge a block wide under the next tier's face; four deep,
    * RoughLandTest's steep town's market fell back to two tiers 8 apart, and the tiers and the garden cut with them stood
    * more than APART from each other: 120 lot pairs over 6 against its 17, 2026-11-29. The ledge kept.)
    */
   static final int MIN_LANDING = 2;
   /** With fewer tiers than the rise wants, a bank between two at most this high (blocks). */
   static final int MAX_BANK = 10;
   /** A cut keeps this far inside the held lots' own reaches along the axis (blocks), so neither touches the next tier. */
   static final double MARGIN = 1.0;
   /** A lot touches the market where a point of the market's outline is this near it (RoughLandTest's measure). */
   static final double NEAR = 1.5;
   /** A flight's stairs this many blocks wide, a wall each side. */
   static final int WIDE = 3;

   private static final GeometryFactory F = new GeometryFactory();

   /** A tiered market's flight: its stair blocks {x, z, y, facing}, its walls' and rails' cells {x, z, top} (a rail at top + 1). */
   record Flight(List<int[]> stairs, List<int[]> walls) {
   }

   /** A market in tiers. */
   static final class Market {
      /** The square's whole outline, and the stalls kept (whole, in their order). */
      final List<double[]> outline;
      final List<List<double[]>> sheds;
      /** The tiers' plots, lowest first, and their heights. */
      final int[] tiers;
      final int[] levels;
      /** The cut: along x (0) or z (1), up the way of t = sign x coordinate; the cuts' t, lowest first. */
      final int axis;
      final int sign;
      final int[] cuts;
      final List<Flight> flights = new ArrayList<>();
      /** The flights' cells: the column's top there (the stairs' foot, the walls' tops). */
      final Map<Long, Integer> tops = new HashMap<>();
      /** Cells kept clear of the square's dress and stalls: the flights and a block round them, and the cuts' two rows. */
      final Set<Long> clear = new HashSet<>();
      /** Rails a block over the ground {x, z, y}: along each upper tier's edge, and on each flight's walls. */
      final List<int[]> rails = new ArrayList<>();

      Market(List<double[]> outline, List<List<double[]>> sheds, int[] tiers, int[] levels, int axis, int sign, int[] cuts) {
         this.outline = outline;
         this.sheds = sheds;
         this.tiers = tiers;
         this.levels = levels;
         this.axis = axis;
         this.sign = sign;
         this.cuts = cuts;
      }

      /** The tier (0 lowest) of block x, z by the cuts alone. */
      int tier(int x, int z) {
         double t = this.sign * ((this.axis == 0 ? x : z) + 0.5);
         int k = 0;
         while (k < this.cuts.length && t > this.cuts[k]) {
            k++;
         }

         return k;
      }

      /** The height of the tier block x, z stands on, or Integer.MIN_VALUE off the square. */
      int levelAt(int x, int z) {
         return Shapes.inside(this.outline, x + 0.5, z + 0.5) ? this.levels[this.tier(x, z)] : Integer.MIN_VALUE;
      }

      /** Whether the box x0..x0+w-1, z0..z0+d-1 stands on one tier, inside the square, clear of its flights and edges. */
      boolean fits(int x0, int z0, int w, int d) {
         int tier = this.tier(x0, z0);
         for (int x = x0; x < x0 + w; x++) {
            for (int z = z0; z < z0 + d; z++) {
               if (this.tier(x, z) != tier || this.clear.contains(key(x, z))) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   /** The plan with its steep markets in tiers, the tiers' heights, and each tier's market. */
   final CityPlan plan;
   final Map<Integer, Integer> held = new HashMap<>();
   final Map<Integer, Market> byPlot = new HashMap<>();

   private MarketTiers(CityPlan plan) {
      this.plan = plan;
   }

   /** The plan's steep markets cut into tiers, from the ground as first levelled; null where none needs it. */
   static MarketTiers split(CityPlan plan, GroundPlan ground) {
      List<CityPlan.Plot> plots = plan.plots();
      List<CityPlan.Plot> out = null;
      MarketTiers made = null;
      for (int m = 0; m < plots.size(); m++) {
         CityPlan.Plot market = plots.get(m);
         if (!"market".equals(market.landmark()) || market.outline() == null || market.outline().size() < 3 || market.footprint() != null
            || ground.terrace(m) == Integer.MIN_VALUE) {
            continue;
         }

         Cut cut = cut(plots, ground, m);
         if (cut == null) {
            continue;
         }

         if (out == null) {
            out = new ArrayList<>(plots);
            made = new MarketTiers(plan);
         }

         int[] ids = new int[cut.pieces.size()];
         for (int k = 0; k < ids.length; k++) {
            CityPlan.Plot piece = new CityPlan.Plot(market.use(), market.landmark(), market.crop(), market.storeys(), market.ward(), cut.pieces.get(k),
               cut.front == k ? market.front() : null, market.faces(), null, cut.sheds.get(k));
            if (k == 0) {
               ids[k] = m;
               out.set(m, piece);
            } else {
               ids[k] = out.size();
               out.add(piece);
            }
         }

         for (Map.Entry<Integer, List<List<double[]>>> e : cut.sliced.entrySet()) {
            CityPlan.Plot lot = out.get(e.getKey());
            if (lot != plots.get(e.getKey())) {
               continue; // (sliced already, by another market)
            }

            for (int j = 0; j < e.getValue().size(); j++) {
               CityPlan.Plot piece = new CityPlan.Plot(lot.use(), lot.landmark(), lot.crop(), lot.storeys(), lot.ward(), e.getValue().get(j), null, lot.faces(), null, List.of());
               if (j == 0) {
                  out.set(e.getKey(), piece);
               } else {
                  out.add(piece);
               }
            }
         }

         Market tiered = new Market(market.outline(), cut.kept, ids, cut.levels, cut.axis, cut.sign, cut.cuts);
         tiered.flights.addAll(cut.flights);
         tiered.tops.putAll(cut.tops);
         tiered.clear.addAll(cut.clear);
         tiered.rails.addAll(cut.rails);
         for (int k = 0; k < ids.length; k++) {
            made.held.put(ids[k], cut.levels[k]);
            made.byPlot.put(ids[k], tiered);
         }
      }

      if (made == null) {
         return null;
      }

      MarketTiers result = new MarketTiers(new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), out, plan.lanes(), plan.squares(), plan.trees()));
      result.held.putAll(made.held);
      result.byPlot.putAll(made.byPlot);
      return result;
   }

   /** A market's cut: its tiers' outlines, heights and stalls, the cuts, the piece holding its front, its flights. */
   private static final class Cut {
      int axis;
      int sign;
      int[] cuts;
      int[] levels;
      int front = 0;
      final List<List<double[]>> pieces = new ArrayList<>();
      final List<List<List<double[]>>> sheds = new ArrayList<>();
      final List<List<double[]>> kept = new ArrayList<>();
      final List<Flight> flights = new ArrayList<>();
      final Map<Long, Integer> tops = new HashMap<>();
      final Set<Long> clear = new HashSet<>();
      final List<int[]> rails = new ArrayList<>();
      /** The open lots round it cut with it: each lot's index to its pieces. */
      final Map<Integer, List<List<double[]>>> sliced = new HashMap<>();
   }

   /** How market m is cut into tiers, or null where it needs none or cannot be cut. */
   private static Cut cut(List<CityPlan.Plot> plots, GroundPlan ground, int m) {
      CityPlan.Plot market = plots.get(m);
      List<double[]> ring = dense(market.outline());
      double[] box = Shapes.box(market.outline());
      // The lots round it and where each touches it; the great buildings among them, held level with their streets.
      List<Integer> heldBy = new ArrayList<>();
      List<List<double[]>> contacts = new ArrayList<>();
      List<Integer> others = new ArrayList<>();
      List<List<double[]>> otherAt = new ArrayList<>();
      for (int q = 0; q < plots.size(); q++) {
         CityPlan.Plot o = plots.get(q);
         if (q == m || ground.terrace(q) == Integer.MIN_VALUE || o.outline() == null || o.outline().size() < 3) {
            continue;
         }

         double[] b = Shapes.box(o.outline());
         if (b[0] > box[2] + NEAR || b[2] < box[0] - NEAR || b[1] > box[3] + NEAR || b[3] < box[1] - NEAR) {
            continue;
         }

         List<double[]> at = new ArrayList<>();
         for (double[] v : ring) {
            if (Shapes.edge(v[0], v[1], o.outline()) < NEAR) {
               at.add(v);
            }
         }

         if (!at.isEmpty()) {
            (GroundPlan.held(o) ? heldBy : others).add(q);
            (GroundPlan.held(o) ? contacts : otherAt).add(at);
         }
      }

      if (heldBy.size() < 2) {
         return null;
      }

      int lowK = 0;
      int highK = 0;
      for (int k = 1; k < heldBy.size(); k++) {
         lowK = ground.terrace(heldBy.get(k)) < ground.terrace(heldBy.get(lowK)) ? k : lowK;
         highK = ground.terrace(heldBy.get(k)) > ground.terrace(heldBy.get(highK)) ? k : highK;
      }

      int lo = ground.terrace(heldBy.get(lowK));
      int hi = ground.terrace(heldBy.get(highK));
      if (hi - lo <= 2 * APART) {
         return null;
      }

      double[] a = Shapes.centre(contacts.get(lowK));
      double[] b = Shapes.centre(contacts.get(highK));
      int axis = Math.abs(b[0] - a[0]) >= Math.abs(b[1] - a[1]) ? 0 : 1;
      int sign = (axis == 0 ? b[0] - a[0] : b[1] - a[1]) >= 0 ? 1 : -1;
      List<double[]> lowReach = contacts.get(lowK);
      List<double[]> highReach = contacts.get(highK);

      // (The most tiers the rise wants, each APART from the next; failing room for them, fewer, two at the least, the
      // lowest and highest APART from the held lots, the banks between them higher, at most MAX_BANK.)
      int n = (int)Math.ceil((hi - lo) / (double)APART);
      for (int k = Math.min(MAX_TIERS, n - 1); k >= 2; k--) {
         Cut cut = new Cut();
         cut.axis = axis;
         cut.sign = sign;
         if (attempt(cut, k, n, lo, hi, market, box, heldBy, contacts, lowReach, highReach, ground)) {
            slice(cut, plots, others, otherAt);
            return finish(cut, market, box);
         }
      }

      return null;
   }

   /** Market m cut into k tiers (see cut): whether they could be laid. */
   private static boolean attempt(Cut cut, int k, int n, int lo, int hi, CityPlan.Plot market, double[] box, List<Integer> heldBy, List<List<double[]>> contacts,
      List<double[]> lowReach, List<double[]> highReach, GroundPlan ground) {
      double lowTop = -Double.MAX_VALUE;
      for (double[] v : lowReach) {
         lowTop = Math.max(lowTop, t(cut, v[0], v[1]));
      }

      double highFoot = Double.MAX_VALUE;
      for (double[] v : highReach) {
         highFoot = Math.min(highFoot, t(cut, v[0], v[1]));
      }

      cut.levels = new int[k];
      if (k >= n - 1) {
         for (int i = 0; i < k; i++) {
            cut.levels[i] = lo + (int)Math.round((hi - lo) * (i + 1) / (double)(k + 1));
         }
      } else {
         double bank = (hi - lo - 2.0 * APART) / (k - 1);
         if (bank > MAX_BANK) {
            return false;
         }

         for (int i = 0; i < k; i++) {
            cut.levels[i] = lo + APART + (int)Math.round(bank * i);
         }
      }

      cut.cuts = new int[k - 1];
      if (k == 2) {
         if (highFoot - lowTop < 2 * MARGIN) {
            return false;
         }

         cut.cuts[0] = (int)Math.round((lowTop + highFoot) / 2.0);
      } else {
         int first = (int)Math.ceil(lowTop + MARGIN);
         int last = (int)Math.floor(highFoot - MARGIN);
         if (last - first < (k - 2) * MIN_LANDING) {
            return false;
         }

         for (int i = 0; i < k - 1; i++) {
            cut.cuts[i] = (int)Math.round(first + (last - first) * i / (double)(k - 2));
         }
      }

      // The tiers' outlines: the square between each two cuts, each one piece.
      Geometry whole = polygon(market.outline()).buffer(0);
      double big = 1e5;
      for (int i = 0; i < k; i++) {
         double from = i == 0 ? -big : cut.cuts[i - 1];
         double to = i == k - 1 ? big : cut.cuts[i];
         double c0 = cut.sign > 0 ? from : -to;
         double c1 = cut.sign > 0 ? to : -from;
         Envelope slab = cut.axis == 0 ? new Envelope(c0, c1, -big, big) : new Envelope(-big, big, c0, c1);
         Geometry g = whole.intersection(F.toGeometry(slab));
         if (g.getNumGeometries() != 1 || !(g.getGeometryN(0) instanceof Polygon piece) || piece.getArea() < 16.0 || piece.getNumInteriorRing() > 0) {
            return false;
         }

         Coordinate[] c = piece.getExteriorRing().getCoordinates();
         List<double[]> line = new ArrayList<>();
         for (int j = 0; j < c.length - 1; j++) {
            line.add(new double[]{c[j].x, c[j].y});
         }

         cut.pieces.add(line);
         cut.sheds.add(new ArrayList<>());
      }

      // Every held lot it touches within APART of each tier it touches.
      for (int h = 0; h < heldBy.size(); h++) {
         int level = ground.terrace(heldBy.get(h));
         for (double[] v : contacts.get(h)) {
            int tier = tierOf(cut, t(cut, v[0], v[1]));
            if (Math.abs(cut.levels[tier] - level) > APART) {
               return false;
            }
         }
      }

      if (market.front() != null && market.front().size() >= 2) {
         double[] f = Shapes.centre(market.front());
         cut.front = tierOf(cut, t(cut, f[0], f[1]));
      }

      for (int i = 0; i + 1 < k; i++) {
         if (!flight(cut, market.outline(), box, i)) {
            return false;
         }
      }

      return true;
   }

   /**
    * The open lots round the square (gardens, yards, courtyards, vacant ground: no building) that a cut runs across,
    * cut on the same lines, so each piece stands at its own tier's side (a garden along the square from beside an inn
    * at 101 to the guardhouse at 121, one level, stood 9 over the inn, or 8 under the top tier, RoughLandTest's steep
    * town, 2026-11-29: the garden steps with the square).
    */
   private static void slice(Cut cut, List<CityPlan.Plot> plots, List<Integer> others, List<List<double[]>> otherAt) {
      for (int o = 0; o < others.size(); o++) {
         CityPlan.Plot lot = plots.get(others.get(o));
         if (lot.footprint() != null || lot.landmark() != null || !OPEN.contains(lot.use())) {
            continue;
         }

         double lo = Double.MAX_VALUE;
         double hi = -Double.MAX_VALUE;
         for (double[] v : lot.outline()) {
            lo = Math.min(lo, t(cut, v[0], v[1]));
            hi = Math.max(hi, t(cut, v[0], v[1]));
         }

         boolean across = false;
         for (int c : cut.cuts) {
            across |= lo < c - 1.0 && hi > c + 1.0;
         }

         if (!across) {
            continue;
         }

         List<List<double[]>> pieces = new ArrayList<>();
         Geometry whole = polygon(lot.outline()).buffer(0);
         double big = 1e5;
         for (int i = 0; i <= cut.cuts.length; i++) {
            double from = i == 0 ? -big : cut.cuts[i - 1];
            double to = i == cut.cuts.length ? big : cut.cuts[i];
            double c0 = cut.sign > 0 ? from : -to;
            double c1 = cut.sign > 0 ? to : -from;
            Envelope slab = cut.axis == 0 ? new Envelope(c0, c1, -big, big) : new Envelope(-big, big, c0, c1);
            Geometry g = whole.intersection(F.toGeometry(slab));
            for (int j = 0; j < g.getNumGeometries(); j++) {
               if (g.getGeometryN(j) instanceof Polygon piece && piece.getArea() >= 4.0 && piece.getNumInteriorRing() == 0) {
                  Coordinate[] c = piece.getExteriorRing().getCoordinates();
                  List<double[]> line = new ArrayList<>();
                  for (int q = 0; q < c.length - 1; q++) {
                     line.add(new double[]{c[q].x, c[q].y});
                  }

                  pieces.add(line);
               }
            }
         }

         if (pieces.size() >= 2) {
            cut.sliced.put(others.get(o), pieces);
         }
      }
   }

   /** The open lots a cut may run across (see slice). */
   static final Set<String> OPEN = Set.of("garden", "yard", "courtyard", "vacant");

   /** The cut's clear rows and its stalls. */
   private static Cut finish(Cut cut, CityPlan.Plot market, double[] box) {
      // The cuts' two rows either side kept clear (the edge's parapet, the bank under it).
      for (int x = (int)Math.floor(box[0]) - 1; x <= (int)Math.ceil(box[2]) + 1; x++) {
         for (int z = (int)Math.floor(box[1]) - 1; z <= (int)Math.ceil(box[3]) + 1; z++) {
            double t = t(cut, x + 0.5, z + 0.5);
            for (int c : cut.cuts) {
               if (Math.abs(t - c) < 2.0) {
                  cut.clear.add(key(x, z));
               }
            }
         }
      }

      // The stalls: each on the tier it stands on whole, clear of the flights and the edges; the rest left out.
      for (List<double[]> shed : market.sheds()) {
         double[] sb = Shapes.box(shed);
         int x0 = (int)Math.round(sb[0]);
         int z0 = (int)Math.round(sb[1]);
         int w = (int)Math.round(sb[2]) - x0;
         int d = (int)Math.round(sb[3]) - z0;
         int tier = tierOf(cut, t(cut, x0 + 0.5, z0 + 0.5));
         boolean ok = w > 0 && d > 0;
         for (int x = x0; ok && x < x0 + w; x++) {
            for (int z = z0; ok && z < z0 + d; z++) {
               ok = tierOf(cut, t(cut, x + 0.5, z + 0.5)) == tier && !cut.clear.contains(key(x, z));
            }
         }

         if (ok) {
            cut.kept.add(shed);
            cut.sheds.get(tier).add(shed);
         }
      }

      return cut;
   }

   /**
    * The flight between tiers i and i + 1 at cut i: three stairs wide with a wall each side, where the cut crosses the
    * square longest, cut into the deeper of the two tiers (up into the upper as a sunk way, or out over the lower as a
    * walled ramp), and the parapet along the upper tier's edge but at the flight's head. Whether it found room.
    */
   private static boolean flight(Cut cut, List<double[]> outline, double[] box, int i) {
      int low = cut.levels[i];
      int high = cut.levels[i + 1];
      int rise = high - low;
      int c = cut.cuts[i];
      // The cells along the cut: w across the axis, both sides of the cut on the square.
      int w0 = (int)Math.floor(cut.axis == 0 ? box[1] : box[0]) - 1;
      int w1 = (int)Math.ceil(cut.axis == 0 ? box[3] : box[2]) + 1;
      List<Integer> edge = new ArrayList<>();
      for (int w = w0; w <= w1; w++) {
         if (on(cut, outline, c - 1, w) && on(cut, outline, c, w)) {
            edge.add(w);
         }
      }

      // The longest run of them.
      int bestFrom = 0;
      int bestLen = 0;
      for (int s = 0; s < edge.size(); ) {
         int e = s;
         while (e + 1 < edge.size() && edge.get(e + 1) == edge.get(e) + 1) {
            e++;
         }

         if (e - s + 1 > bestLen) {
            bestLen = e - s + 1;
            bestFrom = edge.get(s);
         }

         s = e + 1;
      }

      if (bestLen < WIDE + 2) {
         return false;
      }

      int facing = cut.axis == 0 ? (cut.sign > 0 ? 1 : 3) : (cut.sign > 0 ? 2 : 0);
      int mid = bestFrom + bestLen / 2;
      for (int off = 0; off <= bestLen / 2; off++) {
         for (int side : off == 0 ? new int[]{0} : new int[]{-off, off}) {
            int wm = mid + side;
            if (wm - 2 < bestFrom || wm + 2 > bestFrom + bestLen - 1) {
               continue;
            }

            int upRoom = room(cut, outline, c, 1, wm);
            int downRoom = room(cut, outline, c - 1, -1, wm);
            for (boolean up : upRoom >= downRoom ? new boolean[]{true, false} : new boolean[]{false, true}) {
               if ((up ? upRoom : downRoom) < rise + 1) {
                  continue;
               }

               List<int[]> stairs = new ArrayList<>();
               List<int[]> walls = new ArrayList<>();
               for (int j = 1; j <= rise; j++) {
                  // (Row u along the axis in t: sunk into the upper tier, stair j at c + j - 1; over the lower, at c - (rise - j) - 1.)
                  int u = up ? c + j - 1 : c - (rise - j) - 1;
                  int y = low + j;
                  for (int lane = -1; lane <= 1; lane++) {
                     int[] xz = world(cut, u, wm + lane);
                     stairs.add(new int[]{xz[0], xz[1], y, facing});
                  }

                  for (int lane : new int[]{-2, 2}) {
                     int[] xz = world(cut, u, wm + lane);
                     walls.add(new int[]{xz[0], xz[1], up ? high : y});
                  }
               }

               boolean free = true;
               for (List<int[]> part : List.of(stairs, walls)) {
                  for (int[] s : part) {
                     free &= !cut.clear.contains(key(s[0], s[1]));
                  }
               }

               if (!free) {
                  continue;
               }

               Flight f = new Flight(stairs, walls);
               cut.flights.add(f);
               for (int[] s : stairs) {
                  cut.tops.put(key(s[0], s[1]), s[2] - 1);
               }

               for (int[] s : walls) {
                  if (!up) {
                     cut.tops.put(key(s[0], s[1]), s[2]);
                  }

                  cut.rails.add(new int[]{s[0], s[1], s[2] + 1});
               }

               // Kept clear: the flight, a block round it and its foot's and head's rows.
               for (int u = (up ? c - 2 : c - rise - 2); u <= (up ? c + rise + 1 : c + 1); u++) {
                  for (int lane = -3; lane <= 3; lane++) {
                     int[] xz = world(cut, u, wm + lane);
                     cut.clear.add(key(xz[0], xz[1]));
                  }
               }

               // The parapet along the upper tier's edge, but at the stairs' head.
               for (int w : edge) {
                  // (Not over the stairs; nor on a sunk way's walls, which carry their own.)
                  if (Math.abs(w - wm) <= 1 || up && Math.abs(w - wm) == 2) {
                     continue;
                  }

                  int[] xz = world(cut, c, w);
                  cut.rails.add(new int[]{xz[0], xz[1], high + 1});
               }

               return true;
            }
         }
      }

      return false;
   }

   /** How many rows from row u on, stepping `step` along the axis, cells wm - 2..wm + 2 all lie on the square on u's tier. */
   private static int room(Cut cut, List<double[]> outline, int u, int step, int wm) {
      int tier = tierOf(cut, u + 0.5);
      int rows = 0;
      for (int r = u; rows < 2 * APART + 2; r += step) {
         for (int lane = -2; lane <= 2; lane++) {
            if (!on(cut, outline, r, wm + lane) || tierOf(cut, r + 0.5) != tier) {
               return rows;
            }
         }

         rows++;
      }

      return rows;
   }

   /** Whether the block at row u (along the axis, in t) and w across it lies on the square. */
   private static boolean on(Cut cut, List<double[]> outline, int u, int w) {
      int[] xz = world(cut, u, w);
      return Shapes.inside(outline, xz[0] + 0.5, xz[1] + 0.5);
   }

   /** The block {x, z} at row u along the axis (its middle at t = u + 0.5) and w across it. */
   private static int[] world(Cut cut, int u, int w) {
      int along = cut.sign > 0 ? u : -u - 1;
      return cut.axis == 0 ? new int[]{along, w} : new int[]{w, along};
   }

   /** The coordinate along the cut's axis, up the slope. */
   private static double t(Cut cut, double x, double z) {
      return cut.sign * (cut.axis == 0 ? x : z);
   }

   /** The tier at t along the axis. */
   private static int tierOf(Cut cut, double t) {
      int k = 0;
      while (k < cut.cuts.length && t > cut.cuts[k]) {
         k++;
      }

      return k;
   }

   /** Whether two outlines touch: a corner of either within NEAR of the other's edge. */
   private static boolean touch(List<double[]> a, List<double[]> b) {
      for (double[] v : a) {
         if (Shapes.edge(v[0], v[1], b) < NEAR) {
            return true;
         }
      }

      for (double[] v : b) {
         if (Shapes.edge(v[0], v[1], a) < NEAR) {
            return true;
         }
      }

      return false;
   }

   /** An outline's points a block apart round it. */
   private static List<double[]> dense(List<double[]> o) {
      List<double[]> ring = new ArrayList<>();
      for (int i = 0; i < o.size(); i++) {
         double[] a = o.get(i);
         double[] b = o.get((i + 1) % o.size());
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
         for (int k = 0; k < n; k++) {
            ring.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
         }
      }

      return ring;
   }

   private static Geometry polygon(List<double[]> outline) {
      Coordinate[] c = new Coordinate[outline.size() + 1];
      for (int i = 0; i < outline.size(); i++) {
         c[i] = new Coordinate(outline.get(i)[0], outline.get(i)[1]);
      }

      c[outline.size()] = c[0];
      return F.createPolygon(c);
   }

   static long key(int x, int z) {
      return (long)x << 32 | (z & 0xffffffffL);
   }
}
