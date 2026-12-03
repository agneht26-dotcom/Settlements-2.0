/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 *
 * Ported from TongDaWay's RoutePlanner height pipeline (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod; modified for
 * Settlements 2 in 2026): lockEnds,
 * markCliffBridges, the moving average, followGround, limitGrade and score. S2: on 1-block points (TongDaWay's were 4-8
 * apart) and the land as Settlements 2 plans on it (TerrainSource) instead of the generator's heights read per point;
 * the limits by road class (docs/ROADS.md §4); water spans bridged as Settlements 2's town bridges (R19-R22: the deck
 * high over the water on ramps, StreetLayout's rules); no limitRaisedRuns (it put a too-long bank back on the ground and undid the grade, §4's fix); heights quantised
 * to half blocks (a half step is a slab).
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.StreetLayout;
import java.util.ArrayList;
import java.util.List;

/** A road's heights along its line (docs/ROADS.md §4): worked out once, at plan time, never per chunk. */
public final class Profile {
   /** What a point of the road is. */
   public static final byte GROUND = 0;
   public static final byte BRIDGE = 1;
   public static final byte LOCKED = 2;
   /** A bridge's point over the water (its arches need where the water is); BRIDGE its ramps and the spans over land. */
   public static final byte WATER = 3;

   /** A drop of this many blocks within two is a cliff edge (a gap to bridge when the far side comes back up). */
   static final int CLIFF = 8;
   /** The far side of a gap is within this many blocks of the near edge's height. */
   static final int SAME_SIDE = 3;
   /**
    * Longest gap or water a bridge is planned over here (1m.40, the user, 2026-11-20: "change the max bridge length to
    * 256", was 64; StreetLayout builds it as a row of arches; wider water is closed to roads, Route.WIDE).
    */
   static final int SPAN = 256;
   /** Longest stretch of water along a shore laid as an embankment (a bay, 1m.11), not a bridge. */
   static final int BAY_SPAN = 64;
   /** The ends are held at their heights this many blocks in. */
   static final int HELD = 3;
   /** The moving average's radius. */
   static final int AVERAGE = 6;

   private Profile() {
   }

   /** Whether a point is on a bridge (its ramps, its deck over land or water). */
   public static boolean bridged(byte flag) {
      return flag == BRIDGE || flag == WATER;
   }

   /**
    * The road's line with its heights: the ends at startY and endY (NaN: their ground), bridges over water and gaps,
    * the rest following the land within the class's cut and fill and never steeper than its grade.
    */
   public static RoadLine of(List<double[]> line, TerrainSource land, RoadClass cls, double startY, double endY) {
      int n = line.size();
      double[] x = new double[n];
      double[] z = new double[n];
      double[] ground = new double[n];
      double[] water = new double[n];
      double[] y = new double[n];
      byte[] flag = new byte[n];
      for (int i = 0; i < n; i++) {
         x[i] = line.get(i)[0];
         z[i] = line.get(i)[1];
         double[] s = land.sample(x[i], z[i]);
         water[i] = s[1];
         if (!Double.isNaN(s[1])) {
            // (LIST-38 1j.2, the user: "bridges should only spawn if theres a water to cross." The plan's land is read every few
            // blocks and its water is the nearest sample's: dry land beside a pond or a brook read as water, and a bridge stood
            // there. Read block by block, as the towns' bridges are (fineWaterSurface): no water there, no bridge.)
            water[i] = land.fineWaterSurface(x[i], z[i]);
         }

         // (Over water the road's ground is the water's surface and a block: it is bridged, never laid on the bed.)
         ground[i] = Double.isNaN(water[i]) ? s[0] : Math.max(s[0], water[i] + 1.0);
         y[i] = ground[i];
      }

      bays(land, x, z, water);
      lockEnds(y, flag, Double.isNaN(startY) ? ground[0] : startY, Double.isNaN(endY) ? ground[n - 1] : endY);
      // (Cliffs first, as TongDaWay: a ravine with a river at the bottom is one high bridge from rim to rim.)
      cliffBridges(y, flag, ground);
      townBridges(y, flag, ground, water, cls);
      average(y, flag);
      followGround(y, flag, ground, cls.maxCutFill);
      limitGrade(y, flag, cls.maxGrade);
      for (int i = 0; i < n; i++) {
         y[i] = Math.round(y[i] * 2.0) / 2.0;
         if (flag[i] == LOCKED) {
            flag[i] = GROUND;
         }
      }

      return new RoadLine(cls, x, z, y, ground, flag);
   }

   /** A bridge whose points stand further than this off the line between its two ends is laid straight (straight). */
   static final double BENT = 0.75;
   /** At most this many times a road's bridges are laid straight and its heights worked out again. */
   static final int STRAIGHT_PASSES = 3;

   /**
    * The road's line with its heights (as `of`), every bridge one straight line from the foot of one ramp to the foot of
    * the other (1m.44, the user's list of 2026-11-20: "bridges of all type shouldnt curve, they should be a line, could be
    * diagonal or straight but a line"): a road's line curves at its corners (Smooth), and a corner over a river made a
    * curved bridge. Each bridge's points are laid again on the straight line between its ends (the road turns onto it on
    * the land there) and the heights worked out again on the new line; again while a bridge, its ramps grown onto the
    * curve, is still bent (at most STRAIGHT_PASSES).
    */
   public static RoadLine straight(List<double[]> line, TerrainSource land, RoadClass cls, double startY, double endY) {
      RoadLine r = of(line, land, cls, startY, endY);
      for (int pass = 0; pass < STRAIGHT_PASSES; pass++) {
         List<double[]> s = straightBridges(r);
         if (s == null) {
            break;
         }

         r = of(s, land, cls, startY, endY);
      }

      return r;
   }

   /** Road r's points with each bent bridge's laid on the line between its ends, a point a block; null where none is bent. */
   static List<double[]> straightBridges(RoadLine r) {
      int n = r.size();
      List<double[]> out = new ArrayList<>(n);
      boolean changed = false;
      int i = 0;
      while (i < n) {
         if (!bridged(r.flag[i])) {
            out.add(new double[]{r.x[i], r.z[i]});
            i++;
            continue;
         }

         int j = i;
         while (j + 1 < n && bridged(r.flag[j + 1])) {
            j++;
         }

         if (bent(r, i, j) > BENT) {
            double dx = r.x[j] - r.x[i];
            double dz = r.z[j] - r.z[i];
            int m = Math.max(1, (int)Math.ceil(Fast.hypot(dx, dz)));
            for (int k = 0; k <= m; k++) {
               out.add(k == m ? new double[]{r.x[j], r.z[j]} : new double[]{r.x[i] + dx * k / m, r.z[i] + dz * k / m});
            }

            changed = true;
         } else {
            for (int k = i; k <= j; k++) {
               out.add(new double[]{r.x[k], r.z[k]});
            }
         }

         i = j + 1;
      }

      return changed ? out : null;
   }

   /** How far the furthest of road r's points i..j stands off the line between points i and j. */
   static double bent(RoadLine r, int i, int j) {
      double dx = r.x[j] - r.x[i];
      double dz = r.z[j] - r.z[i];
      double len = Fast.hypot(dx, dz);
      double worst = 0.0;
      for (int k = i + 1; k < j; k++) {
         double px = r.x[k] - r.x[i];
         double pz = r.z[k] - r.z[i];
         worst = Math.max(worst, len < 1e-9 ? Fast.hypot(px, pz) : Math.abs(px * dz - pz * dx) / len);
      }

      return worst;
   }

   /** How far either side of a stretch of water a bay's dry side is looked for (1m.11). */
   static final int BAY_LOOK = 12;

   /**
    * 1m.11 (the user: "bridges that are generating on roads too close to water, but it servers no purpose cos the road is
    * not trying to cross any water or cliff"; their pick "Low embankment", docs/picks/bay-embankment-2026-11-19.json): a
    * stretch of water up to SPAN long, open water on one side of the road all BAY_LOOK blocks across at its middle and dry
    * land within them on the other, is a bay the road clips along a shore, not water it crosses (a river crossed runs on
    * either side, or reaches its banks on both): no bridge, the road laid on a low bank of fill at the water's surface and
    * a block (its ground there).
    */
   private static void bays(TerrainSource land, double[] x, double[] z, double[] water) {
      int n = x.length;
      int i = 0;
      while (i < n) {
         if (Double.isNaN(water[i])) {
            i++;
            continue;
         }

         int end = i;
         while (end + 1 < n && !Double.isNaN(water[end + 1])) {
            end++;
         }

         if (i > 0 && end < n - 1 && end - i + 1 <= BAY_SPAN && bay(land, x, z, i, end)) {
            for (int k = i; k <= end; k++) {
               water[k] = Double.NaN;
            }
         }

         i = end + 1;
      }
   }

   /** How far from straight across a river's channel is looked for up the inland side of a bay (1m.11). */
   static final double BAY_SLANT = 50.0;

   /** Whether every block for BAY_LOOK out from x, z along dx, dz is water. */
   private static boolean open(TerrainSource land, double x, double z, double dx, double dz) {
      for (int s = 1; s <= BAY_LOOK; s++) {
         if (Double.isNaN(land.fineWaterSurface(x + dx * s, z + dz * s))) {
            return false;
         }
      }

      return true;
   }

   /** Whether across the middle of water stretch i..end one side is open water for BAY_LOOK blocks and the other reaches land. */
   static boolean bay(TerrainSource land, double[] x, double[] z, int i, int end) {
      int n = x.length;
      int k = (i + end) / 2;
      double dx = x[Math.min(n - 1, end + 2)] - x[Math.max(0, i - 2)];
      double dz = z[Math.min(n - 1, end + 2)] - z[Math.max(0, i - 2)];
      double len = Fast.hypot(dx, dz);
      if (len < 1e-9) {
         return false;
      }

      double px = -dz / len;
      double pz = dx / len;
      boolean[] open = new boolean[2];
      for (int side = 0; side < 2; side++) {
         double sign = side == 0 ? 1.0 : -1.0;
         open[side] = open(land, x[k], z[k], sign * px, sign * pz);
      }

      if (open[0] == open[1]) {
         return false;
      }

      // (A river's mouth: its channel runs on inland, slantwise too; a ray up it, within BAY_SLANT of straight across,
      // stays in the water: a crossing, bridged. A bay's inland side is land on every one.)
      double sign = open[0] ? -1.0 : 1.0;
      for (double a = -BAY_SLANT; a <= BAY_SLANT + 1e-9; a += BAY_SLANT / 2.0) {
         double c = Math.cos(Math.toRadians(a));
         double s = Math.sin(Math.toRadians(a));
         double rx = sign * (px * c - pz * s);
         double rz = sign * (px * s + pz * c);
         if (open(land, x[k], z[k], rx, rz)) {
            return false;
         }
      }

      return true;
   }

   private static void lockEnds(double[] y, byte[] flag, double startY, double endY) {
      int n = y.length;
      for (int i = 0; i < Math.min(HELD, n); i++) {
         y[i] = startY;
         flag[i] = LOCKED;
         y[n - 1 - i] = endY;
         flag[n - 1 - i] = LOCKED;
      }
   }

   /**
    * A gap's far edge (1m.43: shared with RouteSpan, so a road shortcut over a gorge is one Profile bridges): from i, the
    * ground drops at least CLIFF within two blocks and comes back to within SAME_SIDE of i's height within SPAN, only
    * lower than both edges between; -1 when there is none. `ground` a point a block.
    */
   static int gapEnd(double[] ground, int i) {
      int n = ground.length;
      if (i < 0 || i >= n - 2) {
         return -1;
      }

      double edge = ground[i];
      double below = Math.min(ground[i + 1], ground[Math.min(n - 1, i + 2)]);
      if (below > edge - CLIFF) {
         return -1;
      }

      int other = -1;
      for (int j = i + 2; j < Math.min(n - 1, i + SPAN + 1); j++) {
         if (Math.abs(ground[j] - edge) <= SAME_SIDE) {
            other = j;
            break;
         }

         if (ground[j] > edge + SAME_SIDE) {
            break;
         }
      }

      if (other < 0) {
         return -1;
      }

      double lower = Math.min(edge, ground[other]);
      for (int k = i + 1; k < other; k++) {
         if (ground[k] >= lower) {
            return -1;
         }
      }

      return other;
   }

   /**
    * Gaps: where the ground drops at least CLIFF within two blocks and comes back to about the same height within SPAN,
    * only lower between, one straight span from edge to edge.
    */
   private static void cliffBridges(double[] y, byte[] flag, double[] ground) {
      int n = y.length;
      for (int i = 1; i < n - 2; i++) {
         if (flag[i] != GROUND) {
            continue;
         }

         int other = gapEnd(ground, i);
         if (other < 0) {
            continue;
         }

         double edge = ground[i];
         boolean clear = true;
         for (int k = i + 1; k < other; k++) {
            clear &= flag[k] == GROUND;
         }

         if (!clear) {
            continue;
         }

         for (int k = i; k <= other; k++) {
            y[k] = edge + (ground[other] - edge) * (k - i) / (other - i);
            flag[k] = BRIDGE;
         }

         i = other;
      }
   }

   /**
    * Water up to SPAN wide: a town bridge (R19-R22, every class; StreetLayout.bridges' rules): its deck at the banks'
    * height, or UNDER (more over wider water) and the arches' CROWN over the water, whichever is higher; ramps back from
    * each bank a block every RAMP_RUN while over the land (at most RAMP_MAX), exempt from the class's grade. A ramp meeting
    * another bridge's runs on with the higher of the two, and where it runs back to that bridge's water the deck holds
    * between them at the lower of the two decks; one that would reach a road's held end comes down to it steeper
    * (the end is the town's height). The points over the water are WATER (a cliff span's too), the banks and ramps BRIDGE.
    */
   private static void townBridges(double[] y, byte[] flag, double[] ground, double[] water, RoadClass cls) {
      int n = y.length;
      double run = StreetLayout.RAMP_RUN;
      int i = 0;
      while (i < n) {
         if (Double.isNaN(water[i])) {
            i++;
            continue;
         }

         int end = i;
         double top = water[i];
         boolean free = flag[i] == GROUND;
         while (end + 1 < n && !Double.isNaN(water[end + 1])) {
            end++;
            top = Math.max(top, water[end]);
            free &= flag[end] == GROUND;
         }

         int a = i - 1;
         int b = end + 1;
         int wide = end - i + 1;
         if (!free) {
            // (Under a cliff span already, a ravine's river: the span carries it; its points over the water marked.)
            for (int k = i; k <= end; k++) {
               if (flag[k] == BRIDGE) {
                  flag[k] = WATER;
               }
            }

            i = end + 1;
            continue;
         }

         if (a < 0 || b >= n || wide > SPAN) {
            // (Starts or ends in the water, or wider than a town bridge: 6e's.)
            i = end + 1;
            continue;
         }

         int surface = (int)Math.floor(top);
         // (1h.19: a lane's or a hamlet track's over a stream under TIMBER_WIDE a timber trestle (RoadBridge.timber), its
         // underside a boat's height as the towns' timber bridges, a block of deck over that, no level landing.)
         double timberDeck = Math.round(Math.max(Math.max(y[a], y[b]), surface + StreetLayout.SMALL_UNDER + 1));
         boolean timber = RoadBridge.timber(cls, wide, timberDeck - surface);
         int under = Math.min(StreetLayout.UNDER_MAX, StreetLayout.UNDER + wide / StreetLayout.UNDER_PER);
         double deck = timber ? timberDeck : Math.round(Math.max(Math.max(y[a], y[b]), surface + under + StreetLayout.CROWN));
         for (int k = i; k <= end; k++) {
            y[k] = deck;
            flag[k] = WATER;
         }

         // (6f, the user's "ramps starting from further away" of 2026-11-11: over narrow water the deck runs on level a few
         // points over each bank, so the one arch can widen over them to a full half circle under the deck.)
         int extra = timber ? 0 : landing(deck, surface, wide);
         // (None on a side where the ramp would reach a held end: that ramp comes down to it, steeper, from the bank.)
         int reach = extra + (int)Math.ceil(Math.max(0.0, deck - Math.min(ground[a], ground[b])) * run) + 1;
         int la = a;
         boolean heldA = false;
         for (int k = a; k >= Math.max(0, a - reach); k--) {
            heldA |= flag[k] == LOCKED;
         }

         boolean heldB = false;
         for (int k = b; k <= Math.min(n - 1, b + reach); k++) {
            heldB |= flag[k] == LOCKED;
         }

         // (Only while the point beyond is land too, so the ramp starts on land: a landing running up to the next water, or
         // the last bridge's, stops a point short; it had flagged that water a ramp, and the next bridge was not built.)
         while (!heldA && la > 0 && a - la < extra && Double.isNaN(water[la]) && flag[la] != LOCKED && flag[la] != WATER && flag[la - 1] != LOCKED
            && Double.isNaN(water[la - 1]) && flag[la - 1] != WATER) {
            ramp(y, flag, la, deck);
            la--;
         }

         int lb = b;
         while (!heldB && lb < n - 1 && lb - b < extra && Double.isNaN(water[lb]) && flag[lb] != LOCKED && flag[lb] != WATER && flag[lb + 1] != LOCKED
            && Double.isNaN(water[lb + 1]) && flag[lb + 1] != WATER) {
            ramp(y, flag, lb, deck);
            lb++;
         }

         // The ramps: the bank a block under the deck's RAMP_RUN, then down a block every RAMP_RUN while over the land.
         int from = la;
         while (from > 0 && la - from < StreetLayout.RAMP_MAX && deck - (la - from + 2) / run > ground[from - 1] + 0.5 && Double.isNaN(water[from - 1])
            && flag[from - 1] != LOCKED && flag[from - 1] != WATER) {
            from--;
         }

         int to = lb;
         while (to < n - 1 && to - lb < StreetLayout.RAMP_MAX && deck - (to + 2 - lb) / run > ground[to + 1] + 0.5 && Double.isNaN(water[to + 1])
            && flag[to + 1] != LOCKED && flag[to + 1] != WATER) {
            to++;
         }

         if (flag[la] == LOCKED || from > 0 && flag[from - 1] == LOCKED && deck - (la - from + 2) / run > y[from - 1] + 0.5) {
            steeper(y, flag, from > 0 && flag[from - 1] == LOCKED ? from - 1 : la, la + 1, deck);
         } else {
            for (int k = from; k <= la; k++) {
               ramp(y, flag, k, Math.max(Math.min(deck, deck - (la + 1 - k) / run), Math.min(deck, ground[k])));
            }

            if (from > 0 && flag[from - 1] == WATER) {
               // (Ramps meeting the last bridge's: one deck on across the land between, at the lower of the two, not down
               // and up again; arched over by StreetLayout.arches where it stands ARCH_GAP over the land.)
               double level = Math.min(deck, y[from - 1]);
               for (int k = from; k <= a; k++) {
                  y[k] = Math.max(y[k], level);
               }
            }
         }

         if (flag[lb] == LOCKED || to < n - 1 && flag[to + 1] == LOCKED && deck - (to + 2 - lb) / run > y[to + 1] + 0.5) {
            steeper(y, flag, to < n - 1 && flag[to + 1] == LOCKED ? to + 1 : lb, lb - 1, deck);
         } else {
            for (int k = lb; k <= to; k++) {
               ramp(y, flag, k, Math.max(Math.min(deck, deck - (k - lb + 1) / run), Math.min(deck, ground[k])));
            }
         }

         i = end + 1;
      }
   }

   /**
    * How many points past each bank a bridge's deck holds level (6f): over water narrower than a navigation arch, enough
    * that the one arch, widened over them, is a half circle from a block under the water to CROWN under the deck.
    */
   static int landing(double deck, int surface, int wide) {
      return StreetLayout.landing(deck, surface, wide);
   }

   /** A ramp's point: on another bridge's ramp the higher of the two. */
   private static void ramp(double[] y, byte[] flag, int k, double h) {
      y[k] = flag[k] == BRIDGE ? Math.max(y[k], h) : h;
      flag[k] = BRIDGE;
   }

   /**
    * A ramp from a held end (`lock`, kept) straight up to the deck at `edge` (the first point over the water, kept): the
    * points between evenly, steeper than RAMP_RUN where the end is too near the water.
    */
   private static void steeper(double[] y, byte[] flag, int lock, int edge, double deck) {
      int step = edge > lock ? 1 : -1;
      int span = Math.abs(edge - lock);
      for (int k = lock + step; k != edge; k += step) {
         if (flag[k] == LOCKED) {
            continue;
         }

         y[k] = y[lock] + (deck - y[lock]) * Math.abs(k - lock) / span;
         flag[k] = BRIDGE;
      }
   }

   /** The moving average over the points not held (TongDaWay's, AVERAGE either side; bridges and the ends kept). */
   private static void average(double[] y, byte[] flag) {
      int n = y.length;
      if (n < 2 * AVERAGE + 1) {
         return;
      }

      double[] was = y.clone();
      for (int i = 1; i < n - 1; i++) {
         if (flag[i] != GROUND) {
            continue;
         }

         double sum = 0.0;
         for (int j = i - AVERAGE; j <= i + AVERAGE; j++) {
            sum += was[Math.max(0, Math.min(n - 1, j))];
         }

         y[i] = sum / (2 * AVERAGE + 1);
      }
   }

   /** The road kept within `limit` blocks of the land, with a light 3-point pass after the first clamp. */
   private static void followGround(double[] y, byte[] flag, double[] ground, int limit) {
      int n = y.length;
      for (int pass = 0; pass < 2; pass++) {
         for (int i = 0; i < n; i++) {
            if (flag[i] == GROUND) {
               y[i] = Math.max(ground[i] - limit, Math.min(ground[i] + limit, y[i]));
            }
         }

         if (pass == 0) {
            double[] was = y.clone();
            for (int i = 1; i < n - 1; i++) {
               if (flag[i] == GROUND) {
                  y[i] = (was[i - 1] + was[i] + was[i + 1]) / 3.0;
               }
            }
         }
      }
   }

   /** Forward and backward passes: never more than `grade` up or down a block; the held and bridged points stay. */
   private static void limitGrade(double[] y, byte[] flag, double grade) {
      int n = y.length;
      for (int pass = 0; pass < 6; pass++) {
         for (int i = 1; i < n; i++) {
            if (flag[i] == GROUND) {
               y[i] = Math.max(y[i - 1] - grade, Math.min(y[i - 1] + grade, y[i]));
            }
         }

         for (int i = n - 2; i >= 0; i--) {
            if (flag[i] == GROUND) {
               y[i] = Math.max(y[i + 1] - grade, Math.min(y[i + 1] + grade, y[i]));
            }
         }
      }
   }

   /**
    * How good a road is, lower better (TongDaWay's score, per block): its length, twice its earthwork, one and a half
    * times its bridges, four times its climb.
    */
   public static double score(RoadLine r) {
      double length = 0.0;
      double earth = 0.0;
      double bridges = 0.0;
      double climb = 0.0;
      for (int i = 0; i < r.size(); i++) {
         if (i > 0) {
            length += Fast.hypot(r.x[i] - r.x[i - 1], r.z[i] - r.z[i - 1]);
            climb += Math.abs(r.y[i] - r.y[i - 1]);
         }

         if (bridged(r.flag[i])) {
            bridges += 1.0;
         } else {
            earth += Math.abs(r.y[i] - r.ground[i]);
         }
      }

      return length + 2.0 * earth + 1.5 * bridges + 4.0 * climb;
   }
}
