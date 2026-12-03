/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;

/**
 * What the streets carry besides their paving: lamps and bridges.
 * <ul>
 *    <li>Lamps (M4-12): placed so every street cell is within twelve blocks (by Manhattan distance) of a lantern three
 *    blocks up, so every street has some block light and mobs cannot spawn on it. A lamp stands at the street's edge
 *    (beside a lot), not in the way.</li>
 *    <li>Bridges: where a street or road crosses water up to 64 blocks wide, a deck raised over the water (user,
 *    2026-10-13: "raised with a ramp like in TongDaWay bridges"), never below either bank, a ramp down onto each bank at
 *    a block for every block and a half. Since 2026-10-17 (0t.34, docs/BRIDGES.md: the user's picks BR-1 to BR-10 and
 *    BR-12, by the rules Create: Infinite Railways publishes in its settings, written our own way) a stone bridge's
 *    underside stands at least 8 blocks over the water, more over wider water ("so ships can pass through"), on arches
 *    sized to their height and a wide flat navigation arch over a wide river; the ramps on arches too where they run 5
 *    or more over the ground. A small settlement's bridge over a stream is a timber trestle or a packhorse bridge, a
 *    boat's height over the water.</li>
 * </ul>
 */
public final class StreetLayout {
   /**
    * Lamps are within this many blocks (Manhattan) of every street cell: a lantern three blocks up, light 15, leaves
    * the air over a street cell 12 blocks away at light 1.
    */
   // (16 since 2026-10-15, was 12: user, "theres too many lantens on some of the settlements, turn it down a bit cos we
   // have civi lis mod to stop monster spawn".)
   static final int LAMP_REACH = 16;

   public record Lamp(int x, int z, int floor) {
   }

   /**
    * A bridge: its line (in blocks, a point a block) from the foot of one ramp to the foot of the other, the deck's
    * height (its top block), half its width, the height of its surface at each point of the line, the water's width
    * under it, its kind (STONE, TIMBER, PACKHORSE), and a stone one's arches and piers along its line (by index: piers
    * {from, to}, both ends in); the indices of its water's first and last points; and a great bridge's buildings (BR-6,
    * BR-7, BR-8): its gate tower's middle index (or -1), its chapel's middle index and side (+1 to the right of the line's
    * way, -1 to its left; -1 and 0 for none), and its houses' footprints.
    */
   public record Bridge(List<double[]> line, int deck, double half, double[] heights, int water, int kind, List<Arch> arches, List<int[]> piers,
      int waterFrom, int waterTo, int towerAt, int chapelAt, int chapelSide, List<List<double[]>> houses) {
      public Bridge(List<double[]> line, int deck, double half, double[] heights, int water, int kind, List<Arch> arches, List<int[]> piers) {
         this(line, deck, half, heights, water, kind, arches, piers, 0, line.size() - 1, -1, -1, 0, List.of());
      }

      /** The same bridge with its buildings. */
      Bridge with(int tower, int chapel, int side, List<List<double[]>> homes) {
         return new Bridge(this.line, this.deck, this.half, this.heights, this.water, this.kind, this.arches, this.piers, this.waterFrom, this.waterTo, tower,
            chapel, side, homes);
      }

      /** Its way over the water, snapped to the world's axis it runs nearest: {dx, dz}; null where it runs aslant. */
      public int[] axis() {
         double[] a = this.line.get(this.waterFrom);
         double[] b = this.line.get(this.waterTo);
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double len = Fast.hypot(dx, dz);
         if (len < 1e-9 || Math.max(Math.abs(dx), Math.abs(dz)) / len < AXIS) {
            return null;
         }

         return Math.abs(dx) >= Math.abs(dz) ? new int[]{dx > 0 ? 1 : -1, 0} : new int[]{0, dz > 0 ? 1 : -1};
      }

      /** How far its built width reaches out from its line at index i on `side` (+1 right, -1 left): the deck, wider under its buildings. */
      public double edge(int i, int side) {
         double e = this.half;
         if (this.towerAt >= 0 && Math.abs(i - this.towerAt) <= TOWER_HALF) {
            e = Math.max(e, this.half + TOWER_OUT);
         }

         if (this.chapelAt >= 0 && side == this.chapelSide && Math.abs(i - this.chapelAt) <= CHAPEL_HALF) {
            e = Math.max(e, this.half + CHAPEL_DEEP);
         }

         if (!this.houses.isEmpty() && i > this.waterFrom + 1 && i < this.waterTo - 1 && (this.towerAt < 0 || Math.abs(i - this.towerAt) > TOWER_HALF)
            && (this.chapelAt < 0 || Math.abs(i - this.chapelAt) > CHAPEL_HALF + 1)) {
            e = Math.max(e, this.half + HOUSE_DEEP);
         }

         return e;
      }
      /** The pier at index i, or null. */
      public int[] pier(int i) {
         for (int[] p : this.piers) {
            if (i >= p[0] && i <= p[1]) {
               return p;
            }
         }

         return null;
      }

      /** The arch over index i, or null. */
      public Arch arch(int i) {
         for (Arch a : this.arches) {
            if (i >= a.from() && i <= a.to()) {
               return a;
            }
         }

         return null;
      }
   }

   /**
    * An arch's opening, over the line's indices `from` to `to` (both in): its springing height and its rise (a semicircle
    * at half its span, a flatter segment below that).
    */
   public record Arch(int from, int to, double spring, double rise) {
      /** The top of the opening over index i (the highest air under the masonry). */
      public double top(double i) {
         double half = (this.to - this.from + 1) / 2.0;
         double mid = (this.from + this.to) / 2.0;
         double r = (half * half + this.rise * this.rise) / (2.0 * this.rise);
         double u = Math.min(half, Math.abs(i - mid));
         return this.spring + this.rise - r + Math.sqrt(Math.max(0.0, r * r - u * u));
      }

      /** Its span (blocks). */
      public int span() {
         return this.to - this.from + 1;
      }
   }

   /** A great bridge runs this near a world axis or nearer (the cosine: within about 8 degrees) to carry buildings. */
   static final double AXIS = 0.99;
   /** Water this wide or more makes a city's or capital's stone bridge a great one (BR-6, BR-7, BR-8). */
   static final int GRAND_WATER = 16;
   /** Its gate tower: this many blocks either side of its middle along the bridge, reaching TOWER_OUT past the deck. */
   static final int TOWER_HALF = 3;
   static final double TOWER_OUT = 2.0;
   /** Its chapel: CHAPEL_HALF either side of its pier's middle, CHAPEL_DEEP out past the deck. */
   static final int CHAPEL_HALF = 2;
   static final double CHAPEL_DEEP = 6.0;
   /** Its houses: HOUSE_DEEP out past the deck, HOUSE_LONG along it, a gap of a block between. */
   static final double HOUSE_DEEP = 5.0;
   static final int HOUSE_LONG = 6;

   /** The bridges' kinds: stone arches, a timber trestle, a packhorse bridge (one humped arch). */
   public static final int STONE = 0;
   public static final int TIMBER = 1;
   public static final int PACKHORSE = 2;

   /** A ramp rises a block for every this many blocks. */
   public static final double RAMP_RUN = 1.5;
   /** At most this many blocks of ramp at each end (the 8 blocks under a bridge need long ones). */
   public static final int RAMP_MAX = 48;
   /**
    * A stone bridge's underside (its arches' crowns) over the water: at least UNDER blocks (the user, 2026-10-17:
    * "atleast 8 blocks from water to the bridge bottom ... depending on the bridge length and/or river width it should be
    * even higher, so ships can pass through"), a block more for every UNDER_PER blocks of water, at most UNDER_MAX.
    */
   public static final int UNDER = 8;
   public static final int UNDER_PER = 8;
   public static final int UNDER_MAX = 16;
   /** Masonry over an arch's crown, the deck's top block in it (CIR: two rows at least, then the deck). */
   public static final int CROWN = 3;
   /** A ramp stands on arches where it runs this many blocks or more over the ground (CIR's bridgeMinGap); lower, solid. */
   public static final int ARCH_GAP = 5;
   /** An arch's span: this many times the bridge's height there (CIR's archSpanPerHeight), SPAN_MIN to SPAN_MAX. */
   static final double SPAN_PER_HEIGHT = 1.4;
   static final int SPAN_MIN = 10;
   static final int SPAN_MAX = 64;
   /** A bridge's arched stretch shorter than this is one arch (0y.25). */
   static final int ONE_ARCH = 20;
   /** Piers at least PIER_MIN thick, and a span's PIER_RATIO-th (CIR's archPierThickness, archPierSpanRatio). */
   static final int PIER_MIN = 3;
   static final int PIER_RATIO = 8;
   /** A navigation arch (BR-3) over water this wide or more: NAV_SHARE of it, NAV_MIN to NAV_MAX, rising NAV_RISE of its span. */
   public static final int NAV_WATER = 24;
   static final double NAV_SHARE = 0.6;
   static final int NAV_MIN = 16;
   static final int NAV_MAX = 64;
   static final double NAV_RISE = 0.15;
   /** A small settlement's bridge over this much water or less: a timber trestle or a packhorse bridge (BR-9, BR-10). */
   static final int SMALL_SPAN = 8;
   /**
    * Its underside over the water: room for a boat and its rider, by the bridge rules on ramps like the big ones (the
    * user's 0y.15 of 2026-11-02, "Small ones 6 over"; was 4).
    */
   public static final int SMALL_UNDER = 6;

   public final List<Lamp> lamps = new ArrayList<>();
   public final List<Bridge> bridges = new ArrayList<>();

   public static StreetLayout of(CityPlan plan, GroundPlan ground, TerrainSource terrain) {
      StreetLayout s = new StreetLayout();
      List<double[]> gates = new ArrayList<>();
      for (CityPlan.Wall w : plan.walls()) {
         gates.addAll(w.gates());
      }

      s.lamps(ground, gates);
      List<List<double[]>> lines = new ArrayList<>(plan.streets());
      lines.addAll(plan.roads());
      // A bridge that leads from a gate is as wide as the gate (user, 2026-10-14): eight blocks in cities and capitals,
      // six elsewhere, between its rails.
      double gateHalf = ("city".equals(plan.tier()) || "capital".equals(plan.tier()) ? 4.0 : 3.0) + 1.0;
      boolean small = "hamlet".equals(plan.tier()) || "village".equals(plan.tier()) || "market_town".equals(plan.tier());
      boolean rural = "hamlet".equals(plan.tier()) || "village".equals(plan.tier());
      for (List<double[]> line : lines) {
         List<double[]> on = continued(line, lines, terrain);
         s.bridges(on, ground, terrain, gates, gateHalf, small, rural, 2.0, on != line);
      }

      // The lanes between the houses too, on narrower decks (the user's 0y.15, "the paths inside and ouside of the walls").
      for (List<double[]> line : plan.lanes()) {
         List<double[]> on = continued(line, plan.lanes(), terrain);
         s.bridges(on, ground, terrain, gates, gateHalf, small, rural, LANE_HALF, on != line);
      }

      if ("city".equals(plan.tier()) || "capital".equals(plan.tier())) {
         s.grand(plan);
      }

      return s;
   }

   /**
    * The great bridges' buildings (the user's picks BR-6, BR-7, BR-8 of 2026-10-17; Charles Bridge's and Monnow Bridge's
    * gate towers, Old London Bridge's and Ponte Vecchio's houses and shops, the bridge chapels of London and Wakefield): on
    * a city's or capital's stone bridges over GRAND_WATER or more, running near a world axis, a gate tower at the town
    * end of each; on the widest a row of houses and shops along each side (a capital's always, a city's over 24 or more of
    * water); on the next widest (or the same) a chapel on a pier over the water, on the side away from the town's middle.
    */
   private void grand(CityPlan plan) {
      List<Integer> great = new ArrayList<>();
      for (int i = 0; i < this.bridges.size(); i++) {
         Bridge b = this.bridges.get(i);
         if (b.kind() == STONE && b.water() >= GRAND_WATER && b.axis() != null && b.waterTo() - b.waterFrom() > 2 * (TOWER_HALF + 2)) {
            great.add(i);
         }
      }

      great.sort((p, q) -> this.bridges.get(q).water() != this.bridges.get(p).water() ? Integer.compare(this.bridges.get(q).water(), this.bridges.get(p).water())
         : Integer.compare(p, q));
      boolean capital = "capital".equals(plan.tier());
      for (int g = 0; g < great.size(); g++) {
         int i = great.get(g);
         Bridge b = this.bridges.get(i);
         double[] from = b.line().get(b.waterFrom());
         double[] to = b.line().get(b.waterTo());
         boolean nearFrom = Fast.hypot(from[0] - plan.centreX(), from[1] - plan.centreZ()) <= Fast.hypot(to[0] - plan.centreX(), to[1] - plan.centreZ());
         int tower = nearFrom ? b.waterFrom() + TOWER_HALF + 1 : b.waterTo() - TOWER_HALF - 1;
         // The chapel on the pier over the water nearest the bridge's middle, away from the tower.
         int chapel = -1;
         int side = 0;
         if (g == Math.min(1, great.size() - 1)) {
            int mid = (b.waterFrom() + b.waterTo()) / 2;
            for (int[] p : b.piers()) {
               int c = (p[0] + p[1]) / 2;
               if (c > b.waterFrom() + CHAPEL_HALF + 1 && c < b.waterTo() - CHAPEL_HALF - 1 && Math.abs(c - tower) > TOWER_HALF + CHAPEL_HALF + 2
                  && (chapel < 0 || Math.abs(c - mid) < Math.abs(chapel - mid))) {
                  chapel = c;
               }
            }

            if (chapel >= 0) {
               // (The side away from the town's middle: the river's view.)
               int[] ax = b.axis();
               double[] at = b.line().get(chapel);
               double rx = -ax[1];
               double rz = ax[0];
               side = (plan.centreX() - at[0]) * rx + (plan.centreZ() - at[1]) * rz > 0.0 ? -1 : 1;
            }
         }

         List<List<double[]>> homes = g == 0 && (capital || b.water() >= 24) ? this.houses(b, tower, chapel) : List.of();
         this.bridges.set(i, b.with(tower, chapel, side, homes));
      }
   }

   /**
    * A great bridge's houses (BR-7): along its deck over the water, both sides, HOUSE_LONG blocks each with a block between,
    * HOUSE_DEEP deep out from the deck's edge, clear of its tower and its chapel; rectangles on the world's axes.
    */
   private List<List<double[]>> houses(Bridge b, int tower, int chapel) {
      int[] ax = b.axis();
      List<List<double[]>> out = new ArrayList<>();
      for (int side : new int[]{-1, 1}) {
         double rx = -ax[1] * side;
         double rz = ax[0] * side;
         int s = b.waterFrom() + 2;
         while (s + HOUSE_LONG - 1 <= b.waterTo() - 2) {
            int e = s + HOUSE_LONG - 1;
            boolean clear = (tower < 0 || e < tower - TOWER_HALF - 1 || s > tower + TOWER_HALF + 1)
               && (chapel < 0 || e < chapel - CHAPEL_HALF - 2 || s > chapel + CHAPEL_HALF + 2);
            if (!clear) {
               s++;
               continue;
            }

            // A rectangle on the world's axes from the line's point at s, snapped to whole blocks (the house's grid).
            double[] p = b.line().get(s);
            double near = b.half() + 0.5;
            double far = b.half() + HOUSE_DEEP + 0.5;
            double ax0 = Math.floor(p[0] - ax[0] * 0.5 + rx * near);
            double az0 = Math.floor(p[1] - ax[1] * 0.5 + rz * near);
            List<double[]> fp = new ArrayList<>();
            fp.add(new double[]{ax0, az0});
            fp.add(new double[]{ax0 + ax[0] * HOUSE_LONG, az0 + ax[1] * HOUSE_LONG});
            fp.add(new double[]{ax0 + ax[0] * HOUSE_LONG + rx * HOUSE_DEEP, az0 + ax[1] * HOUSE_LONG + rz * HOUSE_DEEP});
            fp.add(new double[]{ax0 + rx * HOUSE_DEEP, az0 + rz * HOUSE_DEEP});
            out.add(fp);
            s = e + 2;
         }
      }

      return out;
   }

   /** No street lamp within this many blocks of another (1k.31). */
   static final double LAMP_SPACE = 8.0;

   /** Lamps keep this many blocks from a gate (not in its way). */
   static final double GATE_CLEAR = 7.0;

   private void lamps(GroundPlan g, List<double[]> gates) {
      // Greedy cover of the street cells, row by row: for the first dark cell, the lamp goes on the street's edge
      // (a cell beside a lot) within reach of it that lights the most dark cells.
      boolean[] lit = new boolean[g.nx * g.nz];
      int r = LAMP_REACH / GroundPlan.STEP;
      for (int i = 0; i < g.nx; i++) {
         for (int j = 0; j < g.nz; j++) {
            if (g.cellKind(i, j) != GroundPlan.STREET || lit[i * g.nz + j]) {
               continue;
            }

            int[] best = {i, j};
            int bestCount = -1;
            // A street cell beside a lot and away from the gates; failing that, any street cell away from them; failing
            // that, any.
            for (int pass = 0; pass < 3 && bestCount < 0; pass++) {
               for (int di = -r; di <= r; di++) {
                  for (int dj = -r; dj <= r; dj++) {
                     int a = i + di;
                     int b = j + dj;
                     if (Math.abs(di) + Math.abs(dj) > r || a < 1 || b < 1 || a >= g.nx - 1 || b >= g.nz - 1 || g.cellKind(a, b) != GroundPlan.STREET
                        || pass == 0 && !edge(g, a, b) || pass < 2 && nearGate(g, a, b, gates) || this.crowded(g, a, b)) {
                        continue;
                     }

                     int count = 0;
                     for (int ei = -r; ei <= r; ei++) {
                        for (int ej = -r + Math.abs(ei); ej <= r - Math.abs(ei); ej++) {
                           int u = a + ei;
                           int v = b + ej;
                           if (u >= 0 && v >= 0 && u < g.nx && v < g.nz && g.cellKind(u, v) == GroundPlan.STREET && !lit[u * g.nz + v]) {
                              count++;
                           }
                        }
                     }

                     if (count > bestCount) {
                        bestCount = count;
                        best = new int[]{a, b};
                     }
                  }
               }
            }

            for (int ei = bestCount < 0 ? 1 : -r; ei <= (bestCount < 0 ? 0 : r); ei++) {
               for (int ej = -r + Math.abs(ei); ej <= r - Math.abs(ei); ej++) {
                  int u = best[0] + ei;
                  int v = best[1] + ej;
                  if (u >= 0 && v >= 0 && u < g.nx && v < g.nz) {
                     lit[u * g.nz + v] = true;
                  }
               }
            }

            lit[i * g.nz + j] = true;
            // (None within LAMP_SPACE of another: the 39th list's 1k.31, the user's screenshot of 2026-11-14, "lamp posts
            // too close to eachother, this happens within settlements", and their answer "no another lamppost within 8
            // block radius for within the settlements".)
            int lx = g.minX + best[0] * GroundPlan.STEP;
            int lz = g.minZ + best[1] * GroundPlan.STEP;
            // (A cell within LAMP_SPACE of a lamp is no candidate, above: the next best takes it. Skipping the lamp there
            // and counting its cells lit left streets dark, WorldTest.)
            if (bestCount >= 0) {
               this.lamps.add(new Lamp(lx, lz, (int)Math.round(g.cellTarget(best[0], best[1]))));
            }
         }
      }
   }

   /** Whether a cell is within LAMP_SPACE of a lamp laid already (1k.31). */
   private boolean crowded(GroundPlan g, int a, int b) {
      int x = g.minX + a * GroundPlan.STEP;
      int z = g.minZ + b * GroundPlan.STEP;
      return this.lamps.stream().anyMatch(o -> Fast.hypot(o.x() - x, o.z() - z) < LAMP_SPACE);
   }

   /** Whether a cell is within GATE_CLEAR of a gate. */
   private static boolean nearGate(GroundPlan g, int a, int b, List<double[]> gates) {
      double x = g.minX + a * GroundPlan.STEP;
      double z = g.minZ + b * GroundPlan.STEP;
      for (double[] p : gates) {
         if (Fast.hypot(p[0] - x, p[1] - z) < GATE_CLEAR) {
            return true;
         }
      }

      return false;
   }

   /** Whether a street cell borders a lot. */
   private static boolean edge(GroundPlan g, int a, int b) {
      return g.cellKind(a + 1, b) == GroundPlan.LOT || g.cellKind(a - 1, b) == GroundPlan.LOT || g.cellKind(a, b + 1) == GroundPlan.LOT
         || g.cellKind(a, b - 1) == GroundPlan.LOT;
   }

   /** A bridge whose bank is within this many blocks of a gate takes the gate's width. */
   static final double BY_GATE = 40.0;

   /**
    * A line with the way on from an end that lies in water (streets meeting at a crossing in a stream, 0y.15): the
    * straightest other line from there carries on, so the run over the water reaches a bank and gets its bridge. (The
    * other line, starting in the water, finds the same crossing; bridges() keeps one.) The line itself where neither
    * end is wet or nothing carries on.
    */
   private static List<double[]> continued(List<double[]> line, List<List<double[]>> lines, TerrainSource terrain) {
      if (line.size() < 2) {
         return line;
      }

      List<double[]> out = new ArrayList<>(line);
      int was = out.size();
      if (wet(terrain, line.get(0))) {
         List<double[]> on = onward(line.get(0), line.get(1), line, lines);
         for (int i = 1; on != null && i < on.size(); i++) {
            out.add(0, on.get(i));
         }
      }

      if (wet(terrain, line.get(line.size() - 1))) {
         List<double[]> on = onward(line.get(line.size() - 1), line.get(line.size() - 2), line, lines);
         for (int i = 1; on != null && i < on.size(); i++) {
            out.add(on.get(i));
         }
      }

      return out.size() == was ? line : out;
   }

   /** The other line from `at` running on most nearly straight from `inner` through it, its points from `at` away. */
   private static List<double[]> onward(double[] at, double[] inner, List<double[]> self, List<List<double[]>> lines) {
      double dx = at[0] - inner[0];
      double dz = at[1] - inner[1];
      double dl = Math.max(1e-9, Fast.hypot(dx, dz));
      List<double[]> best = null;
      double straightest = 0.0;
      for (List<double[]> l : lines) {
         if (l == self || l.size() < 2) {
            continue;
         }

         List<double[]> way = null;
         if (Fast.hypot(l.get(0)[0] - at[0], l.get(0)[1] - at[1]) <= 1.5) {
            way = l;
         } else if (Fast.hypot(l.get(l.size() - 1)[0] - at[0], l.get(l.size() - 1)[1] - at[1]) <= 1.5) {
            way = new ArrayList<>(l);
            java.util.Collections.reverse(way);
         }

         if (way == null) {
            continue;
         }

         double wx = way.get(1)[0] - way.get(0)[0];
         double wz = way.get(1)[1] - way.get(0)[1];
         double straight = (wx * dx + wz * dz) / (dl * Math.max(1e-9, Fast.hypot(wx, wz)));
         if (straight > straightest) {
            straightest = straight;
            best = way;
         }
      }

      return best;
   }

   /** A lane's bridge: its deck this far either side of its line (a street's is 2). */
   static final double LANE_HALF = 1.5;

   private void bridges(List<double[]> line, GroundPlan ground, TerrainSource terrain, List<double[]> gates, double gateHalf, boolean small, boolean rural,
      double narrowest, boolean carried) {
      // Walk the line a block at a time; each run over water between two banks is a bridge. (The water read block by
      // block along it, fineWaterSurface: the plan's land is read every 8 blocks in game, and a stream narrower than that
      // under a street was filled across, a dam with no bridge; the user's 0y.15, "the bridge rules to apply to every
      // single place a bridge have to generate".)
      List<double[]> pts = new ArrayList<>();
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
         for (int k = 0; k < n; k++) {
            pts.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
         }
      }

      if (!line.isEmpty()) {
         pts.add(line.get(line.size() - 1));
      }

      int k = 0;
      while (k < pts.size()) {
         if (!wet(terrain, pts.get(k))) {
            k++;
            continue;
         }

         int start = k;
         while (k < pts.size() && wet(terrain, pts.get(k))) {
            k++;
         }

         if (start == 0 || k >= pts.size() || k - start > 64) {
            continue; // starts or ends in the water, or too wide: no bridge
         }

         double[] a = pts.get(start - 1);
         double[] b = pts.get(k);
         if (carried && this.crossed(a, b)) {
            continue; // the same crossing as a bridge already laid (a line carried on over it, continued)
         }

         double water = terrain.fineWaterSurface(pts.get((start + k) / 2)[0], pts.get((start + k) / 2)[1]);
         int wide = k - start;
         // Its kind: in a hamlet, a village or a market town over a stream, a timber trestle, or in a hamlet or a village
         // over a narrow one every other a packhorse bridge (by its place); else stone arches.
         int kind = !small || wide > SMALL_SPAN ? STONE : rural && wide <= 6 && Math.floorMod((int)Math.floor(a[0]) * 31 + (int)Math.floor(a[1]) * 17, 2) == 0
            ? PACKHORSE : TIMBER;
         // The underside over the water: a stone bridge's 8 blocks and more over wider water (user, 2026-10-17), its arches'
         // crown rows and deck over that; a small bridge a boat's height (the user, 2026-10-14, before: "increase in width
         // and ramp height according to the length of the bridge").
         int under = kind == STONE ? Math.min(UNDER_MAX, UNDER + wide / UNDER_PER) : SMALL_UNDER;
         int surface = (int)Math.floor(water);
         int deck = (int)Math.round(Math.max(Math.max(height(ground, terrain, a), height(ground, terrain, b)), surface + under + (kind == STONE ? CROWN : 1)));
         double run = RAMP_RUN;
         // (6f in the towns too, the user's pick of 2026-11-12, "Yes, towns too": over narrow water a stone bridge's deck
         // runs on level a few points past each bank, so its one arch widens over them to a half circle under the deck;
         // none on a side whose ramp would run off the street's end or into water, where it comes down from the bank.)
         int extra = kind == STONE ? landing(deck, surface, wide) : 0;
         int heldA = extra > 0 && fits(ground, terrain, pts, start - 1, -1, extra, deck, run) ? extra : 0;
         int heldB = extra > 0 && fits(ground, terrain, pts, k, 1, extra, deck, run) ? extra : 0;
         // The ramps: back from each bank while the deck, coming down a block every RAMP_RUN blocks (past its level
         // landing), is still above the ground; straight on along the water span's line, on the street's own ground
         // (1m.44, the user's list of 2026-11-20: "bridges of all type shouldnt curve, they should be a line"; their pick
         // "Short ramps with steps"): where the street bends away first, the ramp's foot is there, its last part stair
         // steps (ramp, stepped).
         double ul = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         double ux = ul < 1e-9 ? 0.0 : (b[0] - a[0]) / ul;
         double uz = ul < 1e-9 ? 0.0 : (b[1] - a[1]) / ul;
         List<double[]> rampA = ramp(line, ground, terrain, a, -ux, -uz, deck, heldA, run, narrowest, 0, heldA == 0 ? deck - 1 / run : deck);
         List<double[]> rampB = ramp(line, ground, terrain, b, ux, uz, deck, heldB, run, narrowest, 1, heldB == 0 ? deck - 1 / run : deck);

         // Over the water straight from bank to bank (user, 2026-10-15: bridges "kinked" mid-river where their street
         // bends there), a point a block, and the ramps on that line.
         List<double[]> span = new ArrayList<>();
         List<Double> hs = new ArrayList<>();
         double[] stepsA = stepped(rampA, ground, terrain, deck, heldA, run);
         for (int s = rampA.size(); s >= 1; s--) {
            span.add(rampA.get(s - 1));
            hs.add(stepsA[s - 1]);
         }

         int waterFrom = span.size();
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
         for (int t = 0; t <= n; t++) {
            span.add(new double[]{a[0] + (b[0] - a[0]) * t / n, a[1] + (b[1] - a[1]) * t / n});
            hs.add(t == 0 && heldA == 0 || t == n && heldB == 0 ? deck - 1 / run : (double)deck);
         }

         int waterTo = span.size() - 1;
         double[] stepsB = stepped(rampB, ground, terrain, deck, heldB, run);
         for (int s = 1; s <= rampB.size(); s++) {
            span.add(rampB.get(s - 1));
            hs.add(stepsB[s - 1]);
         }

         double[] heights = new double[span.size()];
         for (int i = 0; i < span.size(); i++) {
            heights[i] = Math.max(Math.min(deck, hs.get(i)), Math.min(deck, height(ground, terrain, span.get(i))));
         }

         double half = narrowest;
         for (double[] g : gates) {
            if (Math.min(Fast.hypot(g[0] - a[0], g[1] - a[1]), Fast.hypot(g[0] - b[0], g[1] - b[1])) <= BY_GATE) {
               half = gateHalf;
            }
         }

         // Wider the longer it is: half a block each side every 16 blocks of water, at most 2 (a packhorse bridge three
         // wide, its parapets low).
         half += Math.min(2.0, Math.floor((k - start) / 16.0) * 0.5);
         if (kind == PACKHORSE) {
            half = 1.5;
         }

         // The ground under each point: the bed under the water, the street or the land beside it.
         double[] base = new double[span.size()];
         for (int i = 0; i < span.size(); i++) {
            base[i] = wet(terrain, span.get(i)) ? terrain.height(span.get(i)[0], span.get(i)[1]) : height(ground, terrain, span.get(i));
         }

         List<Arch> arches = new ArrayList<>();
         List<int[]> piers = new ArrayList<>();
         if (kind == STONE) {
            arches(heights, base, waterFrom + 1, waterTo - 1, surface, under, wide, heldA, heldB, arches, piers);
         } else if (kind == PACKHORSE) {
            // One humped arch from bank to bank, springing at the water.
            double rise = Math.max(2.0, Math.min((waterTo - waterFrom - 1) / 2.0, deck - 1 - surface));
            arches.add(new Arch(waterFrom + 1, waterTo - 1, surface, rise));
         }

         this.bridges.add(new Bridge(span, deck, half, heights, wide, kind, arches, piers, waterFrom, waterTo, -1, -1, 0, List.of()));
      }
   }

   /**
    * A stone bridge's arches and piers along its line (BR-1, BR-3; CIR's published rules, written our own way): the
    * stretch over the water and wherever its ramps run ARCH_GAP or more over the ground is carried on arches, the rest of
    * the ramps solid. Over water NAV_WATER wide or more, a wide flat navigation arch in the middle; the other arches span
    * SPAN_PER_HEIGHT times the bridge's height over the ground where they stand, semicircles where they fit under its
    * deck (a flatter segment where not), their crowns CROWN under the deck's top (over the water `under` over it); piers
    * PIER_MIN thick or a span's PIER_RATIO-th, laid from the middle out to the abutments. Indices wf to wt are the water.
    */
   public static void arches(double[] heights, double[] base, int wf, int wt, int surface, int under, int wide, List<Arch> arches, List<int[]> piers) {
      arches(heights, base, wf, wt, surface, under, wide, 0, arches, piers);
   }

   /**
    * The same, the one arch over narrow water widened by up to `landing` points over each bank (the roads' bridges, 6f:
    * their deck held level that far past the water, so the arch can be a full half circle under it).
    */
   public static void arches(double[] heights, double[] base, int wf, int wt, int surface, int under, int wide, int landing, List<Arch> arches,
      List<int[]> piers) {
      arches(heights, base, wf, wt, surface, under, wide, landing, landing, arches, piers);
   }

   /** The same with a landing of its own over each bank (a town's bridge: none where its ramp comes down from the bank). */
   public static void arches(double[] heights, double[] base, int wf, int wt, int surface, int under, int wide, int landingA, int landingB,
      List<Arch> arches, List<int[]> piers) {
      int n = heights.length;
      int lo = -1;
      int hi = -1;
      for (int i = 0; i < n; i++) {
         if (i >= wf && i <= wt || heights[i] - base[i] >= ARCH_GAP) {
            lo = lo < 0 ? i : lo;
            hi = i;
         }
      }

      if (lo < 0 || hi - lo + 1 < 4) {
         return;
      }

      // (Over water narrower than a navigation arch's NAV_WATER: one big arch from bank to bank, the ramps solid to it,
      // its two piers the banks: the user's screenshots of 2026-11-03, "remove the additional pillars of the bridge, it
      // only needs 2, at the either side", a short town bridge on three piers in the water, a middle one and one by each
      // bank; its high ramps had made its arched stretch over ONE_ARCH.)
      boolean narrow = wf <= wt && wt - wf + 1 < NAV_WATER;
      if (narrow && hi - lo + 1 >= ONE_ARCH) {
         lo = Math.max(lo, wf - landingA);
         hi = Math.min(hi, wt + landingB);
      }

      // (Under ONE_ARCH long: one big arch from end to end, the user's 0y.25, "bridges should always do 1 big arch instead
      // of multiple smaller ones for any bridge that is under 20 blocks in length".)
      if (hi - lo + 1 < ONE_ARCH || narrow) {
         double crown = minimum(heights, lo, hi) - CROWN;
         double floor = Math.max(minimum(base, lo, hi), wf <= wt ? surface - 1 : -1e9);
         double rise = Math.max(2.0, Math.min((hi - lo + 1) / 2.0, crown - floor));
         arches.add(new Arch(lo, hi, crown - rise, rise));
         return;
      }

      int mid = wf <= wt ? (wf + wt) / 2 : (lo + hi) / 2;
      int left;
      int right;
      if (wide >= NAV_WATER) {
         int nav = Math.max(NAV_MIN, Math.min(NAV_MAX, Math.min((int)Math.round(wide * NAV_SHARE), wide - 2 * PIER_MIN)));
         int from = mid - nav / 2;
         int to = from + nav - 1;
         double crown = Math.min(minimum(heights, from, to) - CROWN, surface + under);
         double rise = Math.max(2.0, nav * NAV_RISE);
         arches.add(new Arch(from, to, crown - rise, rise));
         int p = Math.max(PIER_MIN, (int)Math.round(nav / (double)PIER_RATIO));
         piers.add(new int[]{from - p, from - 1});
         piers.add(new int[]{to + 1, to + p});
         left = from - p - 1;
         right = to + p + 1;
      } else {
         int p = PIER_MIN;
         piers.add(new int[]{mid - p / 2, mid - p / 2 + p - 1});
         left = mid - p / 2 - 1;
         right = mid - p / 2 + p;
      }

      // Outward from the middle: an arch, a pier, an arch, ... until the abutment, where the last arch ends.
      for (int side : new int[]{-1, 1}) {
         int at = side < 0 ? left : right;
         while (side < 0 ? at >= lo : at <= hi) {
            double height = heights[at] - base[at];
            int span = Math.max(SPAN_MIN, Math.min(SPAN_MAX, (int)Math.round(SPAN_PER_HEIGHT * height)));
            int far = side < 0 ? Math.max(lo, at - span + 1) : Math.min(hi, at + span - 1);
            int from = Math.min(at, far);
            int to = Math.max(at, far);
            if (to - from + 1 < 4) {
               break;
            }

            double crown = minimum(heights, from, to) - CROWN;
            double floor = Math.max(minimum(base, from, to), from <= wt && to >= wf ? surface - 1 : -1e9);
            double rise = Math.max(2.0, Math.min((to - from + 1) / 2.0, crown - floor));
            arches.add(new Arch(from, to, crown - rise, rise));
            int p = Math.max(PIER_MIN, (int)Math.round((to - from + 1) / (double)PIER_RATIO));
            if (side < 0 ? from - p < lo : to + p > hi) {
               break;
            }

            piers.add(side < 0 ? new int[]{from - p, from - 1} : new int[]{to + 1, to + p});
            at = side < 0 ? from - p - 1 : to + p + 1;
         }
      }
   }

   /** The least of values[from..to]. */
   private static double minimum(double[] values, int from, int to) {
      double m = Double.MAX_VALUE;
      for (int i = Math.max(0, from); i <= Math.min(values.length - 1, to); i++) {
         m = Math.min(m, values[i]);
      }

      return m;
   }

   /** Two crossings of the same water whose banks are within this many blocks of each other share one bridge. */
   static final double TWIN = 24.0;

   /**
    * The plan with one bridge where two streets cross the same water side by side (user, 2026-10-13: "more than one
    * wall connecting the gates to the next shore": two streets fanning out from a gate each had a bridge, eleven
    * blocks apart). The later street is led over the earlier one's crossing: from its bank to the other's, across,
    * and back to its own way on the far bank, if both ways along the banks are dry.
    */
   static CityPlan shareCrossings(CityPlan plan, TerrainSource terrain) {
      List<double[][]> kept = new ArrayList<>();
      boolean[] changed = {false};
      List<List<double[]>> streets = new ArrayList<>();
      for (List<double[]> line : plan.streets()) {
         streets.add(share(line, terrain, kept, changed));
      }

      List<List<double[]>> roads = new ArrayList<>();
      for (List<double[]> line : plan.roads()) {
         roads.add(share(line, terrain, kept, changed));
      }

      return !changed[0] ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), streets, roads,
         plan.bridges(), plan.wards(), plan.quarters(), plan.plots(), plan.lanes(), plan.squares(), plan.trees());
   }

   private static List<double[]> share(List<double[]> line, TerrainSource terrain, List<double[][]> kept, boolean[] changed) {
      // The line a block at a time, with the corners it had.
      List<double[]> pts = new ArrayList<>();
      List<Boolean> corner = new ArrayList<>();
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
         for (int k = 0; k < n; k++) {
            pts.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
            corner.add(k == 0);
         }
      }

      if (line.size() < 2) {
         return line;
      }

      pts.add(line.get(line.size() - 1));
      corner.add(true);
      List<double[]> out = new ArrayList<>();
      boolean moved = false;
      int k = 0;
      while (k < pts.size()) {
         if (!wet(terrain, pts.get(k))) {
            if (corner.get(k)) {
               out.add(pts.get(k));
            }

            k++;
            continue;
         }

         int start = k;
         while (k < pts.size() && wet(terrain, pts.get(k))) {
            k++;
         }

         if (start == 0 || k >= pts.size() || k - start > 64) {
            // No bridge here: the line as it was.
            for (int i = start; i < k; i++) {
               if (corner.get(i)) {
                  out.add(pts.get(i));
               }
            }

            continue;
         }

         double[] a = pts.get(start - 1);
         double[] b = pts.get(k);
         double[][] twin = null;
         boolean same = false;
         for (double[][] c : kept) {
            double straight = Math.max(Fast.hypot(a[0] - c[0][0], a[1] - c[0][1]), Fast.hypot(b[0] - c[1][0], b[1] - c[1][1]));
            double turned = Math.max(Fast.hypot(a[0] - c[1][0], a[1] - c[1][1]), Fast.hypot(b[0] - c[0][0], b[1] - c[0][1]));
            if (Math.min(straight, turned) <= 1.5) {
               same = true; // the same crossing (streets that have merged)
               twin = null;
               break;
            }

            if (twin == null && Math.min(straight, turned) <= TWIN) {
               double[][] way = straight <= turned ? c : new double[][]{c[1], c[0]};
               if (dry(terrain, a, way[0]) && dry(terrain, way[1], b)) {
                  twin = way;
               }
            }
         }

         if (!corner.get(start - 1)) {
            out.add(a);
         }

         if (twin != null) {
            out.add(twin[0]);
            out.add(twin[1]);
            moved = true;
         } else {
            if (!same) {
               kept.add(new double[][]{a, b});
            }

            for (int i = start; i < k; i++) {
               if (corner.get(i)) {
                  out.add(pts.get(i));
               }
            }
         }

         if (!corner.get(k)) {
            out.add(b);
         }
      }

      changed[0] |= moved;
      return moved ? out : line;
   }

   /** Whether the straight way from a to b is dry all along. */
   private static boolean dry(TerrainSource terrain, double[] a, double[] b) {
      int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1])));
      for (int i = 0; i <= n; i++) {
         if (wet(terrain, new double[]{a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n})) {
            return false;
         }
      }

      return true;
   }

   /** Whether a bridge already crosses from bank a to bank b (either way, within a block and a half). */
   private boolean crossed(double[] a, double[] b) {
      for (Bridge br : this.bridges) {
         double[] p = br.line().get(Math.max(0, br.waterFrom()));
         double[] q = br.line().get(Math.min(br.line().size() - 1, br.waterTo()));
         double straight = Math.max(Fast.hypot(a[0] - p[0], a[1] - p[1]), Fast.hypot(b[0] - q[0], b[1] - q[1]));
         double turned = Math.max(Fast.hypot(a[0] - q[0], a[1] - q[1]), Fast.hypot(b[0] - p[0], b[1] - p[1]));
         if (Math.min(straight, turned) <= 1.5) {
            return true;
         }
      }

      return false;
   }

   /** Whether a point of a street's line lies on water, read block by block (TerrainSource.fineWaterSurface). */
   private static boolean wet(TerrainSource terrain, double[] p) {
      return !Double.isNaN(terrain.fineWaterSurface(p[0], p[1]));
   }

   /** A ramp's points keep within this of their street's line (or its half width less half a block, the more). */
   static final double RAMP_ON = 0.75;
   /** A short ramp's last steps may stand this far past its street's edge (where the street bends away at the bank). */
   static final double STEPS_OUT = 4.0;

   /**
    * A town bridge's ramp from bank point `bank` (1m.44): the points a block apart straight on along (dx, dz), while the
    * deck coming down from it (past its landing `held`; `off` 0 on the first bank's side, 1 on the second's, as the
    * heights count) is still above the ground, the land dry, and the point on the street (within RAMP_ON, or its half
    * width less half a block, of `street`'s line), at most RAMP_MAX past the landing. Where that leaves too few points for
    * stair steps down from the bank's own height `top`, a few more while they stay within STEPS_OUT past the street's edge
    * (or past its end).
    * Nearest the bank first.
    */
   private static List<double[]> ramp(List<double[]> street, GroundPlan ground, TerrainSource terrain, double[] bank, double dx, double dz, int deck, int held,
      double run, double half, int off, double top) {
      List<double[]> out = new ArrayList<>();
      double on = Math.max(RAMP_ON, half - 0.5);
      for (int s = 1; s <= RAMP_MAX + held; s++) {
         double[] q = {bank[0] + dx * s, bank[1] + dz * s};
         if (wet(terrain, q) || deck - Math.max(0, s + off - held) / run <= height(ground, terrain, q) + 0.5
            || Shapes.polyline(q[0], q[1], street) > on) {
            break;
         }

         out.add(q);
      }

      // (A block a step from the foot up must reach the bank's height.)
      while (out.size() < RAMP_MAX + held) {
         int n = out.size();
         double foot = n == 0 ? height(ground, terrain, bank) : height(ground, terrain, out.get(n - 1));
         if (Math.floor(foot) + 1 + n >= top) {
            break;
         }

         double[] q = {bank[0] + dx * (n + 1), bank[1] + dz * (n + 1)};
         // (Past the street's end (a lane ending at the bank) on down to the ground.)
         if (wet(terrain, q) || Shapes.polyline(q[0], q[1], street) > half + STEPS_OUT && !pastEnd(street, q)) {
            break;
         }

         out.add(q);
      }

      return out;
   }

   /** Whether q lies past either end of `street` (its nearest point there one of its ends). */
   private static boolean pastEnd(List<double[]> street, double[] q) {
      double d = Shapes.polyline(q[0], q[1], street);
      double[] f = street.get(0);
      double[] l = street.get(street.size() - 1);
      return Math.min(Fast.hypot(q[0] - f[0], q[1] - f[1]), Fast.hypot(q[0] - l[0], q[1] - l[1])) <= d + 1e-6;
   }

   /**
    * A ramp's heights (its points nearest the bank first): coming down a block every `run` points past its landing
    * `held`, and from its foot up a block a point (the stair steps where the ramp is short, 1m.44), the lower.
    */
   private static double[] stepped(List<double[]> ramp, GroundPlan ground, TerrainSource terrain, int deck, int held, double run) {
      int n = ramp.size();
      double[] h = new double[n];
      int foot = n == 0 ? 0 : (int)Math.floor(height(ground, terrain, ramp.get(n - 1))) + 1;
      for (int s = 1; s <= n; s++) {
         h[s - 1] = Math.min(deck - Math.max(0, s + 1 - held) / run, foot + (n - s));
      }

      return h;
   }

   /**
    * How many points past each bank a stone bridge's deck holds level (6f; the roads' bridges, Profile, and the towns'):
    * over water narrower than a navigation arch, enough that the one arch, widened over them, is a half circle from a
    * block under the water to CROWN under the deck.
    */
   public static int landing(double deck, int surface, int wide) {
      if (wide >= NAV_WATER) {
         return 0;
      }

      double rise = deck - CROWN - (surface - 1);
      return Math.max(0, (int)Math.ceil((2.0 * rise - wide) / 2.0));
   }

   /**
    * Whether a town bridge's landing of `extra` points and the ramp down from it fit on the street past the bank at
    * `bank` (stepping `dir`): dry land all the way, the street not ending first.
    */
   private static boolean fits(GroundPlan ground, TerrainSource terrain, List<double[]> pts, int bank, int dir, int extra, int deck, double run) {
      int reach = extra + (int)Math.ceil(Math.max(0.0, deck - height(ground, terrain, pts.get(bank))) * run) + 1;
      for (int i = 1; i <= reach; i++) {
         int at = bank + dir * i;
         if (at < 0 || at >= pts.size() || wet(terrain, pts.get(at))) {
            return false;
         }
      }

      return true;
   }

   private static double height(GroundPlan ground, TerrainSource terrain, double[] p) {
      return ground.covers(p[0], p[1]) && ground.weight(p[0], p[1]) > 0.5 ? ground.target(p[0], p[1]) : terrain.height(p[0], p[1]);
   }
}
