/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A castle's forecourt garden (the user's 30th list, 1b.7: "the way leading to castle should have gardens, hedges and
 * fountains", pick "A: Hedged avenue", `docs/previews/castle-way-up-styles.png`; with 1b.6's pick "A in the ring with more
 * gardens and decorations on both sides"). In the world only (the templates' castles): the castle's land outside its wall
 * is no longer stone-paved (0s.19 changed there) but grass, and in front of the castle, inside the town's wall, a garden:
 * <ul>
 * <li>along both sides of the way up to the gate (`CastleWay`), from past its top landing to its foot, a hedge two high
 * and two thick with an opening every AVENUE_GAP blocks and a lamp at each side of each opening; behind each hedge a row
 * of trees, then a row of flowers;</li>
 * <li>by the way's foot, on each side where there is room, a fountain in a ring of gravel, benches round it facing it
 * (the mock-up's one fountain stood on the way's line at its foot; in the world the way meets the town's street there);</li>
 * <li>on the rest of the land before the castle, rows of flowers and trees on the lawn, and a hedge along the land's edge
 * with openings;</li>
 * <li>behind the castle and outside the town's wall, grass with a few trees.</li>
 * </ul>
 * Kept clear: the way, the town's gates (Garden.GATE_CLEAR), the walls and their stairs, the castle's wall and its
 * template's blocks out past it. Laid out from the plan alone, so chunks agree. Its blocks are a Garden's (`Garden.court`).
 */
final class Forecourt {
   /** The way's cells reach this far either side of its middle (GroundPlan.approach: the stair's side, the ramp's). */
   static final double WAY_LOW = -5.0;
   static final double WAY_HIGH = CastleWay.EDGE + 1.5;
   /** The avenue's hedge: this thick beside the way, an opening two wide every AVENUE_GAP blocks along it. */
   static final double HEDGE = 2.0;
   static final int AVENUE_GAP = 9;
   /** The avenue's trees this far out from the way's edge, every TREE_EVERY blocks; its flowers from FLOWERS a block wide. */
   static final double TREE_ROW = 4.5;
   static final int TREE_EVERY = 6;
   static final double FLOWERS = 7.0;
   /** The fountains' middles this far out from the way's edge; the gravel ring round the rim this wide. */
   static final double FOUNTAIN_OUT = 7.5;
   static final double RING = 1.5;
   /** The other flower rows, every ROWS blocks; trees on the rest of the lawn GRID apart, behind the castle BACK apart. */
   static final int ROWS = 5;
   static final double GRID = 8.0;
   static final double BACK = 13.0;
   /** Kept this far from a wall's face and from its stairs. */
   static final double WALL_CLEAR = 2.5;
   static final int FLIGHT_CLEAR = 3;
   /** A hedge along the land's edge only this far from the castle wall and on, with an opening every EDGE_GAP blocks. */
   static final double EDGE_HEDGE_OFF = 6.0;
   static final int EDGE_GAP = 12;
   /**
    * The avenue on a square or the town's open street ground before the gate (1e.5) runs on past the way's end while its
    * middle line is on such ground, this far out from the gate at most; LOT_CLEAR blocks off the town's lots (their doors).
    */
   static final double AVENUE_REACH = 32.0;
   /**
    * The garden path from the way's top to the nearest street (LIST-34 1f.22): this far either side of its line (3 wide),
    * the garden's beds, hedges and trunks LINK_CLEAR off it; looked for within LINK_MAX of the gate.
    */
   static final double LINK_HALF = 1.5;
   static final double LINK_CLEAR = 1.5;
   static final double LINK_MAX = 96.0;
   static final int LOT_CLEAR = 2;
   /**
    * Off a square, no avenue where the open ground MOUTH_OUT blocks out beside it runs on as a street (lots both sides of
    * it within MOUTH_SPAN along the way): it would hedge off that street's mouth.
    */
   static final double MOUTH_OUT = 6.0;
   static final int MOUTH_SPAN = 10;
   /** The avenue off the castle's land in runs of open ground this far along the way either side of each block. */
   static final int RUN = 2;

   final List<Garden.Tree> trees = new ArrayList<>();
   final List<int[]> benches = new ArrayList<>();
   final List<double[]> fountains = new ArrayList<>();
   final boolean hot;
   private final Castles castle;
   private final List<CityPlan.Plot> plots = new ArrayList<>();
   /** The town's lots on the castle's land (CastleSpare, 1m.30): no part of the garden on them. */
   private final List<CityPlan.Plot> spare = new ArrayList<>();
   private final GroundPlan.Way way;
   private final double[] mid;
   private final double ox;
   private final double oz;
   private final List<double[]> outer;
   private final List<WallLayout.Piece> pieces = new ArrayList<>();
   private final List<int[]> flights = new ArrayList<>();
   private final List<double[]> gates = new ArrayList<>();
   private final List<List<double[]>> streets = new ArrayList<>();
   /** The town's squares by the way, and its streets there that cross it (kept clear of the avenue on a square). */
   private final List<List<double[]>> squares = new ArrayList<>();
   private final List<List<double[]>> crossing = new ArrayList<>();
   private final double basin;
   private final GroundPlan ground;
   /** How far out from the gate the avenue runs on a square or the street ground (1e.5), the way's length at least. */
   private final double reach;
   /** The garden path on to the nearest street, {from, to}, or null. */
   final double[][] link;
   /** The parterre on the rest of the land before the castle (LIST-34 1f.13, Garden.parterre), laid from (pox, poz); its beds that fit. */
   private final int pox;
   private final int poz;
   private final double[] po;
   /** The parterre's beds' middles within this many blocks of the way up to the castle's gate (from its foot), flanking the avenue. */
   static final double PARTERRE_REACH = 34.0;
   private final Map<Long, Boolean> beds = new ConcurrentHashMap<>();

   private Forecourt(Castles castle, CityPlan plan, GroundPlan ground, WallLayout walls, List<double[]> outer, Style.Climate climate) {
      this.castle = castle;
      this.hot = climate == Style.Climate.HOT;
      this.basin = this.hot ? Garden.POOL_R : Garden.BASIN_R;
      this.ground = ground;
      this.outer = outer;
      this.mid = Shapes.centre(castle.line);
      for (CityPlan.Plot p : plan.plots()) {
         if ("castle".equals(p.ward()) && p.outline().size() >= 3) {
            this.plots.add(p);
         }
      }

      for (CityPlan.Plot p : plan.plots()) {
         if (!"castle".equals(p.ward()) && !"citadel".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
            double[] c = Shapes.centre(p.outline());
            for (CityPlan.Plot q : this.plots) {
               if (Shapes.inside(q.outline(), c[0], c[1])) {
                  this.spare.add(p);
                  break;
               }
            }
         }
      }

      // (The way out of its gate: the one laid from it, else straight out from its middle.)
      GroundPlan.Way found = null;
      for (GroundPlan.Way w : ground.ways()) {
         if (!w.inside() && castle.gate != null && Fast.hypot(w.gx() - castle.gate[0], w.gz() - castle.gate[1]) < 8.0) {
            found = w;
         }
      }

      this.way = found;
      double[] g = castle.gate != null ? castle.gate : this.mid;
      double len = Math.max(1e-6, Fast.hypot(g[0] - this.mid[0], g[1] - this.mid[1]));
      this.ox = found != null ? found.ox() : (g[0] - this.mid[0]) / len;
      this.oz = found != null ? found.oz() : (g[1] - this.mid[1]) / len;
      double[] box = this.box();
      for (WallLayout.Piece pc : walls.pieces) {
         if (Math.max(pc.ax(), pc.bx()) >= box[0] - 20 && Math.min(pc.ax(), pc.bx()) <= box[2] + 20 && Math.max(pc.az(), pc.bz()) >= box[1] - 20
            && Math.min(pc.az(), pc.bz()) <= box[3] + 20) {
            this.pieces.add(pc);
         }
      }

      for (WallStairs.Flight f : walls.flights) {
         this.flights.add(f.box());
      }

      // (Its way's bend on to the town's street over its land, 1d.7: kept clear.)
      for (double[] bd : ground.bends()) {
         if (Math.max(bd[0], bd[2]) >= box[0] - 20 && Math.min(bd[0], bd[2]) <= box[2] + 20 && Math.max(bd[1], bd[3]) >= box[1] - 20
            && Math.min(bd[1], bd[3]) <= box[3] + 20) {
            this.streets.add(List.of(new double[]{bd[0], bd[1]}, new double[]{bd[2], bd[3]}));
         }
      }

      // (The town's gates, not the castle's own: its way is kept by the way's own width.)
      for (WallLayout.Gate q : walls.gates) {
         if (castle.gate == null || Fast.hypot(q.x() - castle.gate[0], q.z() - castle.gate[1]) > 8.0) {
            this.gates.add(new double[]{q.x(), q.z()});
         }
      }

      // (The squares the way runs over, and the streets across them: the user's 33rd list, 1e.5, "no garden for castle gate
      // path", a gate opening onto the town's square had none.)
      if (found != null) {
         double ex = found.gx() + found.ox() * found.length();
         double ez = found.gz() + found.oz() * found.length();
         double[] span = {Math.min(found.gx(), ex) - 30, Math.min(found.gz(), ez) - 30, Math.max(found.gx(), ex) + 30, Math.max(found.gz(), ez) + 30};
         for (List<double[]> sq : plan.squares()) {
            double[] b = Shapes.box(sq);
            if (sq.size() >= 3 && b[2] >= span[0] && b[0] <= span[2] && b[3] >= span[1] && b[1] <= span[3]) {
               this.squares.add(sq);
            }
         }

         List<List<double[]>> ways = new ArrayList<>(plan.streets());
         ways.addAll(plan.lanes());
         for (List<double[]> st : ways) {
            for (int i = 0; i + 1 < st.size(); i++) {
               double[] a = st.get(i);
               double[] e = st.get(i + 1);
               double sl = Fast.hypot(e[0] - a[0], e[1] - a[1]);
               if (sl < 1e-6 || Math.max(a[0], e[0]) < span[0] || Math.min(a[0], e[0]) > span[2] || Math.max(a[1], e[1]) < span[1]
                  || Math.min(a[1], e[1]) > span[3]) {
                  continue;
               }

               // (Not the way's own street running on along it.)
               boolean along = Math.abs(((e[0] - a[0]) * found.ox() + (e[1] - a[1]) * found.oz()) / sl) > 0.9
                  && Math.abs((a[0] - found.gx()) * found.ux() + (a[1] - found.gz()) * found.uz() - (WAY_LOW + WAY_HIGH) / 2.0) < 6.0;
               if (!along) {
                  this.crossing.add(List.of(a, e));
               }
            }
         }
      }

      this.link = found != null && this.streets.isEmpty() ? this.link(found, plan) : null;
      // (Its avenue on open ground past the way's end: the way's middle line out from it while on a square or street.)
      double reach = 0.0;
      if (found != null) {
         reach = found.length();
         double m = (WAY_LOW + WAY_HIGH) / 2.0;
         for (double out = Math.ceil(found.length()); out <= AVENUE_REACH; out += 1.0) {
            if (!this.open(found.gx() + found.ox() * out + found.ux() * m, found.gz() + found.oz() * out + found.uz() * m)) {
               break;
            }

            reach = out;
         }
      }

      this.reach = reach;
      // (The parterre's grid from the castle's gate, so its beds lie square to it.)
      this.po = castle.gate != null ? castle.gate : this.mid;
      this.pox = (int)Math.floor(this.po[0]) - Garden.PARTERRE / 2;
      this.poz = (int)Math.floor(this.po[1]) - Garden.PARTERRE / 2;
      this.fountains();
      this.plant(climate);
      this.seats();
   }

   /**
    * A garden path from the way's top landing to the nearest of the town's streets (the user's 34th list, 1f.22, "no paths
    * from castle gates to nearby main road": a way running far out over the castle's land, its foot away from the town,
    * and the garden between it and the street): straight from the way's middle line past its top landing to the nearest
    * point of a street nearer the gate than the way's foot (LINK_MAX at most), over the castle's land, the way or open
    * ground only, clear of the walls, the castle and its gates; null where there is none (the way's foot is the nearest).
    */
   private double[][] link(GroundPlan.Way w, CityPlan plan) {
      double m = (WAY_LOW + WAY_HIGH) / 2.0;
      double[] from = {w.gx() + w.ox() * (CastleWay.TOP + 2.0) + w.ux() * m, w.gz() + w.oz() * (CastleWay.TOP + 2.0) + w.uz() * m};
      double[] foot = {w.gx() + w.ox() * w.length(), w.gz() + w.oz() * w.length()};
      List<double[]> ends = new ArrayList<>();
      for (List<double[]> st : plan.streets()) {
         for (int i = 0; i + 1 < st.size(); i++) {
            double[] a = st.get(i);
            double[] b = st.get(i + 1);
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double l2 = dx * dx + dz * dz;
            double t = l2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((from[0] - a[0]) * dx + (from[1] - a[1]) * dz) / l2));
            double[] q = {a[0] + dx * t, a[1] + dz * t};
            double d = Fast.hypot(q[0] - from[0], q[1] - from[1]);
            if (d <= LINK_MAX && d + 8.0 < Fast.hypot(foot[0] - from[0], foot[1] - from[1])) {
               ends.add(new double[]{q[0], q[1], d});
            }
         }
      }

      ends.sort(java.util.Comparator.comparingDouble(e -> e[2]));
      for (double[] e : ends) {
         boolean ok = true;
         for (double s = 0.0; ok && s <= e[2]; s += 1.0) {
            double px = from[0] + (e[0] - from[0]) * s / Math.max(1e-6, e[2]);
            double pz = from[1] + (e[1] - from[1]) * s / Math.max(1e-6, e[2]);
            double a = this.fromWay(px, pz);
            boolean way = !Double.isNaN(a) && a < 0.5;
            ok = (way || this.land(px, pz) || this.open(px, pz)) && this.clear(px, pz, LINK_HALF) && !Shapes.inside(this.castle.line, px, pz)
               && Shapes.edge(px, pz, this.castle.line) >= this.castle.half + 1.0;
         }

         if (ok) {
            return new double[][]{from, {e[0], e[1]}};
         }
      }

      return null;
   }

   /** Whether a point is within `half` of the garden path to the street (1f.22). */
   private boolean linked(double px, double pz, double half) {
      return this.link != null && Shapes.segment(px, pz, this.link[0], this.link[1]) <= half;
   }

   /** Whether a point is open ground before the gate: a square by the way, or the town's street ground. */
   private boolean open(double px, double pz) {
      return this.ground.kind(px, pz) == GroundPlan.STREET || this.square(px, pz);
   }

   /** Whether a point is on a square by the way. */
   private boolean square(double px, double pz) {
      for (List<double[]> sq : this.squares) {
         if (Shapes.inside(sq, px, pz)) {
            return true;
         }
      }

      return false;
   }

   /** Whether open ground at a point is a street's width along the way: ground not open within MOUTH_SPAN both ways. */
   private boolean narrow(double px, double pz) {
      boolean ahead = false;
      boolean back = false;
      for (int t = 1; t <= MOUTH_SPAN; t++) {
         ahead |= !this.open(px + this.way.ox() * t, pz + this.way.oz() * t);
         back |= !this.open(px - this.way.ox() * t, pz - this.way.oz() * t);
      }

      return ahead && back;
   }

   /** How far a point {out, aside} on the way's axes is out from its edge beside it (negative on it), at any length. */
   private static double aside(double[] w) {
      return w[1] < WAY_LOW ? WAY_LOW - w[1] : w[1] > WAY_HIGH ? w[1] - WAY_HIGH : -1.0;
   }

   /**
    * Whether a point is the avenue's ground on a town square the way runs over (1e.5): in a square or on the town's open
    * street ground, beside the way (out to its flowers) and on past its end over such ground (`reach`), off the streets
    * and lanes crossing there, and LOT_CLEAR blocks off the town's lots (so off their doors); in a run of such ground (or
    * the castle's land) RUN blocks along the way either side, no stub of hedge alone at a street's crossing.
    */
   private boolean squareAvenue(double px, double pz) {
      if (!this.avenueGround(px, pz)) {
         return false;
      }

      for (int d = -RUN; d <= RUN; d++) {
         double qx = px + this.way.ox() * d;
         double qz = pz + this.way.oz() * d;
         if (d != 0 && !this.avenueGround(qx, qz) && !this.land(qx, qz)) {
            return false;
         }
      }

      return true;
   }

   /** Whether a point may take the avenue on a square or the street ground (`squareAvenue`, but for its run). */
   private boolean avenueGround(double px, double pz) {
      double[] w = this.onWay(px, pz);
      if (w == null) {
         return false;
      }

      double a = aside(w);
      if (a < 0.5 || a >= FLOWERS + 1.0 || w[0] < CastleWay.TOP + 1.0 || w[0] > this.reach + 0.5) {
         return false;
      }

      if (!this.open(px, pz) || Shapes.inside(this.castle.line, px, pz) || this.castle.placing != null
         && CastleTemplate.covers(this.castle.placing, (int)Math.floor(px), (int)Math.floor(pz))) {
         return false;
      }

      for (List<double[]> st : this.crossing) {
         if (Shapes.polyline(px, pz, st) <= ChunkLayout.STREET_HALF + 1.5) {
            return false;
         }
      }

      for (List<double[]> st : this.streets) {
         if (Shapes.polyline(px, pz, st) <= ChunkLayout.STREET_HALF + 0.5) {
            return false;
         }
      }

      if (!this.front(px, pz) || !this.clear(px, pz, 0.0)) {
         return false;
      }

      // (Not across a street's mouth, off a square: open ground out beside it running on as a street.)
      if (!this.square(px, pz)) {
         double side = Math.signum(w[1] - (WAY_LOW + WAY_HIGH) / 2.0);
         double qx = px + this.way.ux() * side * MOUTH_OUT;
         double qz = pz + this.way.uz() * side * MOUTH_OUT;
         if (this.open(qx, qz) && this.narrow(qx, qz)) {
            return false;
         }
      }

      // (Off the town's lots round it, the castle's own land aside: no hedge before a house's door.)
      for (int dx = -LOT_CLEAR; dx <= LOT_CLEAR; dx++) {
         for (int dz = -LOT_CLEAR; dz <= LOT_CLEAR; dz++) {
            double qx = px + dx;
            double qz = pz + dz;
            if (this.ground.kind(qx, qz) == GroundPlan.LOT && !this.open(qx, qz) && !this.ward(qx, qz)) {
               return false;
            }
         }
      }

      return true;
   }

   /** Whether a point is on a castle-ward lot. */
   private boolean ward(double px, double pz) {
      for (CityPlan.Plot p : this.plots) {
         if (Shapes.inside(p.outline(), px, pz)) {
            return true;
         }
      }

      return false;
   }

   /** What a block of a town square by the way holds (1e.5): the avenue's hedge, its lamps, its flowers; YARD elsewhere. */
   int squareRole(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      // (The avenue's own test first: it turns most blocks away at once, and the street's blocks are asked of it all.)
      if (!this.squareAvenue(px, pz) || this.land(px, pz)) {
         return Garden.YARD;
      }

      double[] w = this.onWay(px, pz);
      double a = aside(w);
      boolean open = opening(w[0]);
      if (a < HEDGE) {
         boolean lamp = a < 1.0 && !open && (opening(w[0] + 1.0) || opening(w[0] - 1.0));
         return open ? Garden.YARD : lamp ? Garden.LAMP : Garden.HEDGE;
      }

      // (The flower bed just behind the hedge on a square: no lawn of trees between them there.)
      return a < HEDGE + 1.0 && !open ? Garden.BED : Garden.YARD;
   }

   static Forecourt of(Castles castle, CityPlan plan, GroundPlan ground, WallLayout walls, List<double[]> outer, Style.Climate climate) {
      return new Forecourt(castle, plan, ground, walls, outer, climate);
   }

   /** The castle-ward lots' box, {min x, min z, max x, max z}. */
   private double[] box() {
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Plot p : this.plots) {
         double[] b = Shapes.box(p.outline());
         box[0] = Math.min(box[0], b[0]);
         box[1] = Math.min(box[1], b[1]);
         box[2] = Math.max(box[2], b[2]);
         box[3] = Math.max(box[3], b[3]);
      }

      return box;
   }

   /** The castle-ward lot a point is on (off its footprint and sheds), or null. */
   private CityPlan.Plot plot(double px, double pz) {
      for (CityPlan.Plot p : this.plots) {
         if (!Shapes.inside(p.outline(), px, pz) || p.footprint() != null && Shapes.inside(p.footprint(), px, pz)) {
            continue;
         }

         for (List<double[]> shed : p.sheds()) {
            if (Shapes.inside(shed, px, pz)) {
               return null;
            }
         }

         return p;
      }

      return null;
   }

   /** {out from the gate along the way, aside toward the ramp}, or null without a way. */
   private double[] onWay(double px, double pz) {
      if (this.way == null) {
         return null;
      }

      double rx = px - this.way.gx();
      double rz = pz - this.way.gz();
      return new double[]{rx * this.way.ox() + rz * this.way.oz(), rx * this.way.ux() + rz * this.way.uz()};
   }

   /** How far a point is out from the way's edge beside it (negative on the way), or NaN off its length. */
   private double fromWay(double px, double pz) {
      double[] w = this.onWay(px, pz);
      if (w == null || w[0] < 0.0 || w[0] > this.way.length() + 1.0) {
         return Double.NaN;
      }

      return w[1] < WAY_LOW ? WAY_LOW - w[1] : w[1] > WAY_HIGH ? w[1] - WAY_HIGH : -1.0;
   }

   /** Whether a point is the castle's land outside its wall: on a castle-ward lot, off the way and its bend, the wall and its template. */
   boolean land(double px, double pz) {
      if (this.plot(px, pz) == null || Shapes.inside(this.castle.line, px, pz) || Shapes.edge(px, pz, this.castle.line) < this.castle.half + 1.0) {
         return false;
      }

      // (Not the town's lots on it, 1m.30: they hold their own ground, ChunkLayout; the batch of 2026-11-20, ForecourtTest,
      // had a fountain's ring under one.)
      for (CityPlan.Plot p : this.spare) {
         if (Shapes.inside(p.outline(), px, pz)) {
            return false;
         }
      }

      double a = this.fromWay(px, pz);
      if (!Double.isNaN(a) && a < 0.5) {
         return false;
      }

      for (List<double[]> st : this.streets) {
         if (Shapes.polyline(px, pz, st) <= ChunkLayout.STREET_HALF + 0.5) {
            return false;
         }
      }

      return this.castle.placing == null || !CastleTemplate.covers(this.castle.placing, (int)Math.floor(px), (int)Math.floor(pz));
   }

   /** Whether a point is clear of the walls (their faces and stairs) and the town's gates. */
   private boolean clear(double px, double pz, double more) {
      for (WallLayout.Piece pc : this.pieces) {
         if (Shapes.segment(px, pz, new double[]{pc.ax(), pc.az()}, new double[]{pc.bx(), pc.bz()}) <= pc.half() + WALL_CLEAR + more) {
            return false;
         }
      }

      for (int[] b : this.flights) {
         if (px >= b[0] - FLIGHT_CLEAR - more && px <= b[2] + 1 + FLIGHT_CLEAR + more && pz >= b[1] - FLIGHT_CLEAR - more && pz <= b[3] + 1 + FLIGHT_CLEAR + more) {
            return false;
         }
      }

      for (double[] q : this.gates) {
         if (Fast.hypot(px - q[0], pz - q[1]) <= Garden.GATE_CLEAR + more) {
            return false;
         }
      }

      return true;
   }

   /** Whether a point is before the castle (its front half, inside the town's wall): the garden's own ground. */
   private boolean front(double px, double pz) {
      return (px - this.mid[0]) * this.ox + (pz - this.mid[1]) * this.oz > 0.0 && (this.outer == null || Shapes.inside(this.outer, px, pz));
   }

   /** Whether a point is garden ground: land before the castle, clear of the walls and gates. */
   private boolean garden(double px, double pz) {
      return this.land(px, pz) && this.front(px, pz) && this.clear(px, pz, 0.0) && !this.linked(px, pz, LINK_HALF + LINK_CLEAR);
   }

   /** Whether the parterre's bed of cell (cx, cz) fits (cached: chunks ask again and again). */
   private boolean bedFits(int cx, int cz) {
      return this.beds.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), k -> {
         // (Along the way up to the gate only, PARTERRE_REACH: the lawn and its trees beyond.)
         double bx = this.pox + cx * Garden.PARTERRE + Garden.PARTERRE / 2.0 + Garden.WALK / 2.0;
         double bz = this.poz + cz * Garden.PARTERRE + Garden.PARTERRE / 2.0 + Garden.WALK / 2.0;
         double[] end = this.way == null ? this.po : new double[]{this.way.gx() + this.way.ox() * this.way.length(), this.way.gz() + this.way.oz() * this.way.length()};
         return Shapes.polyline(bx, bz, List.of(this.po, end)) <= PARTERRE_REACH && Garden.bedOn(cx, cz, this.pox, this.poz, this::parterreGround);
      });
   }

   /**
    * Whether block (x, z) can hold the parterre: garden ground before the castle, off the avenue and its flowers, the
    * fountains and their rings, three blocks or more in from the land's edge and from the castle's wall.
    */
   private boolean parterreGround(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.land(px, pz) || !this.garden(px, pz)) {
         return false;
      }

      for (double[] f : this.fountains) {
         if (Fast.hypot(px - f[0], pz - f[1]) <= this.basin + 1.0 + RING + 1.0) {
            return false;
         }
      }

      double a = this.fromWay(px, pz);
      if (!Double.isNaN(a) && a < FLOWERS + 2.0) {
         return false;
      }

      CityPlan.Plot p = this.plot(px, pz);
      return p != null && Shapes.edge(px, pz, p.outline()) >= 3.0 && Shapes.edge(px, pz, this.castle.line) >= 3.0;
   }

   /** Whether a tree with its trunk at (x, z) and this reach would stand in the parterre. */
   private boolean inParterre(int x, int z, int reach) {
      for (int dx = -reach - 1; dx <= reach + 1; dx++) {
         for (int dz = -reach - 1; dz <= reach + 1; dz++) {
            if (this.parterreGround(x + dx, z + dz) && Garden.parterre(x + dx, z + dz, this.pox, this.poz, this::bedFits) >= 0) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether an opening of the avenue's hedge is at `out` along the way. */
   private static boolean opening(double out) {
      int k = (int)Math.floor(out - CastleWay.TOP - 1.0);
      return Math.floorMod(k, AVENUE_GAP) >= AVENUE_GAP - 2;
   }

   /** What a block of the castle's land holds (Garden's roles: YARD, PATH, BED, HEDGE, BASIN, RIM, SPOUT, LAMP). */
   int role(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.land(px, pz)) {
         // (Off the castle's land: the avenue on a town square the way runs over, 1e.5.)
         return this.squareRole(x, z);
      }

      for (double[] f : this.fountains) {
         double d = Fast.hypot(px - f[0], pz - f[1]);
         if (!this.hot && d < 0.6) {
            return Garden.SPOUT;
         }

         if (d <= this.basin) {
            return Garden.BASIN;
         }

         if (d <= this.basin + 1.0) {
            return Garden.RIM;
         }

         if (d <= this.basin + 1.0 + RING) {
            return Garden.PATH;
         }
      }

      if (this.linked(px, pz, LINK_HALF) && this.front(px, pz)) {
         return Garden.PATH;
      }

      if (this.trunk(x, z) || !this.garden(px, pz)) {
         return Garden.YARD;
      }

      double a = this.fromWay(px, pz);
      double[] w = this.onWay(px, pz);
      if (!Double.isNaN(a) && w[0] >= CastleWay.TOP + 1.0 && w[0] <= this.way.length() + 0.5 && a < FLOWERS + 1.0) {
         // The avenue: the hedge (lamps at its openings' sides), the trees' lawn, the flowers.
         boolean open = opening(w[0]);
         if (a < HEDGE) {
            boolean lamp = a < 1.0 && !open && (opening(w[0] + 1.0) || opening(w[0] - 1.0));
            return open ? Garden.YARD : lamp ? Garden.LAMP : Garden.HEDGE;
         }

         return a >= FLOWERS && !open ? Garden.BED : Garden.YARD;
      }

      // The rest before the castle: rows of flowers along the way (breaking where the avenue's hedge opens), and a hedge
      // along the land's edge with openings.
      CityPlan.Plot p = this.plot(px, pz);
      if (Shapes.edge(px, pz, this.castle.line) >= EDGE_HEDGE_OFF && this.edgeHedge(x, z, p.outline())) {
         return Math.floorMod(along(px, pz, p.outline()) ? x : z, EDGE_GAP) < 2 ? Garden.YARD : Garden.HEDGE;
      }

      if (Shapes.edge(px, pz, p.outline()) < 3.0) {
         return Garden.YARD;
      }

      // The castle gate garden's parterre (LIST-34 1f.13, "better gardens and properly connected hedges in front of the
      // castle"): where its beds fit; the rows of flowers elsewhere.
      if (this.parterreGround(x, z)) {
         int pr = Garden.parterre(x, z, this.pox, this.poz, this::bedFits);
         if (pr >= 0) {
            return pr;
         }
      }

      if (w != null) {
         double side = Math.abs(w[1] - (WAY_LOW + WAY_HIGH) / 2.0);
         return Math.floorMod((int)Math.floor(side), ROWS) == 0 && !opening(w[0]) ? Garden.BED : Garden.YARD;
      }

      return Math.floorMod(x, ROWS) == 0 && Math.floorMod(z, AVENUE_GAP) < AVENUE_GAP - 2 ? Garden.BED : Garden.YARD;
   }

   /**
    * Whether block (x, z) is on the hedge along the land's edge (its plot's `outline`): the band a block in from it, and
    * where the edge runs slanted each diagonal step's inner corner (the one inside the land, nearer the edge), so the hedge
    * is joined side to side (the user's 31st list, 1c.9, "the castle entrance hedes should connect propperly": on a
    * slanted edge its blocks stood corner to corner, in short loose stretches). Where the inner corner can take no hedge
    * (a trunk, ground kept clear) the outer one does.
    */
   private boolean edgeHedge(int x, int z, List<double[]> outline) {
      if (this.band(x, z, outline)) {
         return true;
      }

      // (The avenue's hedge and its lamps count as the hedge here too: where the avenue's hedge ended by a slanted edge, a
      // lamp at its opening touched the edge's hedge corner to corner only; market town PLAINS 2 in ForecourtTest, once its
      // castle was Core's town-square-small.)
      boolean step = false;
      for (int dx = -1; dx <= 1; dx += 2) {
         for (int dz = -1; dz <= 1; dz += 2) {
            if (this.joins(x + dx, z, outline) && this.joins(x, z + dz, outline) && !this.joins(x + dx, z + dz, outline)) {
               double e = Shapes.edge(x + 0.5, z + 0.5, outline);
               double o = Shapes.edge(x + dx + 0.5, z + dz + 0.5, outline);
               step |= !this.hedgeable(x + dx, z + dz, outline) || e < o || e == o && dx > 0;
            }
         }
      }

      return step && this.hedgeable(x, z, outline);
   }

   /** Whether block (x, z) is on the edge's band or the avenue's hedge (`edgeHedge`'s corners). */
   private boolean joins(int x, int z, List<double[]> outline) {
      return this.band(x, z, outline) || this.avenueHedge(x, z);
   }

   /** Whether block (x, z) holds the avenue's hedge or one of its lamps, as `role` lays them. */
   private boolean avenueHedge(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (this.linked(px, pz, LINK_HALF) && this.front(px, pz) || this.trunk(x, z) || !this.garden(px, pz)) {
         return false;
      }

      double a = this.fromWay(px, pz);
      if (Double.isNaN(a)) {
         return false;
      }

      double[] w = this.onWay(px, pz);
      return w[0] >= CastleWay.TOP + 1.0 && w[0] <= this.way.length() + 0.5 && a < FLOWERS + 1.0 && a < HEDGE && !opening(w[0]);
   }

   /** Whether block (x, z) is in the land's edge band a block in from `outline` and can take a hedge. */
   private boolean band(int x, int z, List<double[]> outline) {
      return Shapes.edge(x + 0.5, z + 0.5, outline) < 1.0 && this.hedgeable(x, z, outline);
   }

   /** Whether block (x, z) can take the edge's hedge: inside `outline`, the forecourt's garden, no trunk, off the castle. */
   private boolean hedgeable(int x, int z, List<double[]> outline) {
      double px = x + 0.5;
      double pz = z + 0.5;
      return Shapes.inside(outline, px, pz) && this.garden(px, pz) && !this.trunk(x, z) && Shapes.edge(px, pz, this.castle.line) >= EDGE_HEDGE_OFF;
   }

   /** Whether the edge of `outline` nearest (px, pz) runs more along x than z (its hedge's openings counted along it). */
   private static boolean along(double px, double pz, List<double[]> outline) {
      double best = Double.MAX_VALUE;
      boolean onX = true;
      for (int i = 0; i < outline.size(); i++) {
         double[] a = outline.get(i);
         double[] b = outline.get((i + 1) % outline.size());
         double d = Shapes.segment(px, pz, a, b);
         if (d < best) {
            best = d;
            onX = Math.abs(b[0] - a[0]) >= Math.abs(b[1] - a[1]);
         }
      }

      return onX;
   }


   /** Whether a tree's trunk stands on block x, z. */
   private boolean trunk(int x, int z) {
      for (Garden.Tree t : this.trees) {
         if (t.x() == x && t.z() == z) {
            return true;
         }
      }

      return false;
   }

   /** Whether a fountain (with its ring and a block round) fits at (cx, cz): all of it garden ground. */
   private boolean fits(double cx, double cz) {
      double r = this.basin + 1.0 + RING + 1.0;
      for (int x = (int)Math.floor(cx - r); x <= (int)Math.ceil(cx + r); x++) {
         for (int z = (int)Math.floor(cz - r); z <= (int)Math.ceil(cz + r); z++) {
            if (Fast.hypot(x + 0.5 - cx, z + 0.5 - cz) <= r && !this.garden(x + 0.5, z + 0.5)) {
               return false;
            }
         }
      }

      for (double[] f : this.fountains) {
         if (Fast.hypot(cx - f[0], cz - f[1]) < 2.0 * r + 2.0) {
            return false;
         }
      }

      return true;
   }

   /**
    * The fountains: one each side of the way by its foot (the nearest place to the foot that fits, back up to the top
    * landing), on a block's middle; without a way, one before the gate where it fits nearest it.
    */
   private void fountains() {
      if (this.way != null) {
         for (int side = -1; side <= 1; side += 2) {
            double aside = side < 0 ? WAY_LOW - FOUNTAIN_OUT : WAY_HIGH + FOUNTAIN_OUT;
            for (double out = this.way.length() - 5.0; out >= CastleWay.TOP + 6.0; out -= 2.0) {
               double cx = Math.floor(this.way.gx() + this.way.ox() * out + this.way.ux() * aside) + 0.5;
               double cz = Math.floor(this.way.gz() + this.way.oz() * out + this.way.uz() * aside) + 0.5;
               if (this.fits(cx, cz)) {
                  this.fountains.add(new double[]{cx, cz});
                  break;
               }
            }
         }

         return;
      }

      double[] g = this.castle.gate != null ? this.castle.gate : this.mid;
      double[] box = this.box();
      double[] best = null;
      double near = Double.MAX_VALUE;
      for (int x = (int)Math.floor(box[0]); x <= box[2]; x += 2) {
         for (int z = (int)Math.floor(box[1]); z <= box[3]; z += 2) {
            double d = Fast.hypot(x + 0.5 - g[0], z + 0.5 - g[1]);
            if (d < near && d > 10.0 && this.fits(x + 0.5, z + 0.5)) {
               near = d;
               best = new double[]{x + 0.5, z + 0.5};
            }
         }
      }

      if (best != null) {
         this.fountains.add(best);
      }
   }

   /** The trees: the avenue's rows, a jittered grid on the rest of the lawn before the castle, a few behind it. */
   private void plant(Style.Climate climate) {
      int main = climate == Style.Climate.HOT ? Garden.PALM : climate == Style.Climate.COLD ? Garden.SPRUCE : Garden.CHERRY;
      if (this.way != null) {
         for (int side = -1; side <= 1; side += 2) {
            double aside = side < 0 ? WAY_LOW - TREE_ROW : WAY_HIGH + TREE_ROW;
            for (double out = CastleWay.TOP + 3.5; out <= this.way.length() - 1.0; out += TREE_EVERY) {
               int tx = (int)Math.floor(this.way.gx() + this.way.ox() * out + this.way.ux() * aside);
               int tz = (int)Math.floor(this.way.gz() + this.way.oz() * out + this.way.uz() * aside);
               this.tryTree(tx, tz, main, 1.0, true);
            }
         }
      }

      double[] box = this.box();
      int n = 0;
      for (double x = box[0] + GRID / 2.0; x < box[2]; x += GRID) {
         for (double z = box[1] + GRID / 2.0; z < box[3]; z += GRID) {
            int h = Garden.hash((int)Math.floor(x), (int)Math.floor(z));
            int tx = (int)Math.floor(x + (h % 3) - 1);
            int tz = (int)Math.floor(z + (h / 3 % 3) - 1);
            double a = this.fromWay(tx + 0.5, tz + 0.5);
            if (!Double.isNaN(a) && a < FLOWERS + 2.0) {
               continue;
            }

            int species = climate == Style.Climate.HOT ? Garden.PALM : climate == Style.Climate.COLD ? Garden.SPRUCE : n % 3 == 2 ? Garden.AZALEA : Garden.CHERRY;
            if (this.inParterre(tx, tz, species == Garden.PALM ? 3 : 2)) {
               continue;
            }

            if (this.tryTree(tx, tz, species, 3.0, true)) {
               n++;
            }
         }
      }

      for (double x = box[0] + BACK / 2.0; x < box[2]; x += BACK) {
         for (double z = box[1] + BACK / 2.0; z < box[3]; z += BACK) {
            int h = Garden.hash((int)Math.floor(x), (int)Math.floor(z));
            int tx = (int)Math.floor(x + (h % 5) - 2);
            int tz = (int)Math.floor(z + (h / 5 % 5) - 2);
            if (!this.front(tx + 0.5, tz + 0.5)) {
               this.tryTree(tx, tz, climate == Style.Climate.HOT ? Garden.PALM : climate == Style.Climate.COLD ? Garden.SPRUCE : Garden.AZALEA, 4.0, false);
            }
         }
      }
   }

   /**
    * A tree where it has room: its crown over the castle's land (garden ground before the castle, `before`; else any of
    * it clear of the walls and gates), clear of the way, the fountains and the other trees.
    */
   private boolean tryTree(int x0, int z0, int species, double gap, boolean before) {
      // (At the nearest spot kept in from its chunk's sides: Minecraft's tree is grown whole in its chunk, Garden.inChunk.)
      int[] at = Garden.inChunk(x0, z0, species);
      int x = at[0];
      int z = at[1];
      int reach = species == Garden.PALM ? 3 : 2;
      for (int dx = -reach; dx <= reach; dx++) {
         for (int dz = -reach; dz <= reach; dz++) {
            double px = x + dx + 0.5;
            double pz = z + dz + 0.5;
            if (!this.land(px, pz) || (before ? !this.garden(px, pz) : !this.clear(px, pz, 0.0))) {
               return false;
            }
         }
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      double a = this.fromWay(px, pz);
      if (!Double.isNaN(a) && a < reach + 1.5) {
         return false;
      }

      for (double[] f : this.fountains) {
         if (Fast.hypot(px - f[0], pz - f[1]) < this.basin + 1.0 + RING + reach + 1.0) {
            return false;
         }
      }

      for (Garden.Tree t : this.trees) {
         if (Fast.hypot(t.x() - x, t.z() - z) < reach + t.reach() + gap) {
            return false;
         }
      }

      int h = Garden.hash(x, z);
      this.trees.add(new Garden.Tree(x, z, species, species == Garden.PALM ? 5 + h % 2 : 4 + h % 2));
      return true;
   }

   /** Benches round each fountain, just past its gravel ring, facing it: on its four sides where the lawn has room. */
   private void seats() {
      double at = this.basin + 1.0 + RING + 1.0;
      for (double[] f : this.fountains) {
         double[][] dirs = {{this.ox, this.oz}, {-this.ox, -this.oz}, {-this.oz, this.ox}, {this.oz, -this.ox}};
         for (double[] d : dirs) {
            int x = (int)Math.floor(f[0] + d[0] * at);
            int z = (int)Math.floor(f[1] + d[1] * at);
            if (!this.garden(x + 0.5, z + 0.5) || this.trunk(x, z)) {
               continue;
            }

            double a = this.fromWay(x + 0.5, z + 0.5);
            if (!Double.isNaN(a) && a < HEDGE + 1.0) {
               continue;
            }

            // (Its back away from the fountain: facing as Garden's benches, by the way out of it.)
            double bx = d[0];
            double bz = d[1];
            int facing = Math.abs(bx) >= Math.abs(bz) ? (bx > 0 ? 1 : 3) : (bz > 0 ? 2 : 0);
            this.benches.add(new int[]{x, z, facing});
         }
      }
   }
}
