/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * A castle's way up from the town to its gate, dressed (castle step G2, CA-11; the user's picks of 2026-10-20,
 * `docs/picks/castle-g.json`: "both", a grand stair outside and a paved ramp for carts, laid out as "the stair with a
 * ramp beside it"). `GroundPlan` lays the way (`GroundPlan.Way`): level with the gate to TOP out (the top landing, past
 * the gatehouse), then sloping evenly at most a block in two down or up to the town's street. Across it, from the
 * stair's side to the ramp's:
 * <ul>
 *    <li>a kerb, a block (KERB);</li>
 *    <li>the grand stair, 5 wide (STAIRS): weathered stone (`Material.BRIDGE`), its rises gathered into flights of up to
 *    FLIGHT steps with level landings between, each flight in the middle of its share of the way, meeting the ramp at
 *    the top landing and at the foot;</li>
 *    <li>a block between them (BETWEEN), as high as the higher of the two, with a stone balustrade along the climb;</li>
 *    <li>the cart ramp, 3 wide (CART): paving, sloping evenly, a slab at each rise;</li>
 *    <li>the ramp's kerb, a block (KERB).</li>
 * </ul>
 * A kerb carries a balustrade where the way stands over the ground beside it. Steps are laid only up the way.
 * (Castle step G2c.) A ramp left inside the gate (where the way out could not take the whole climb: `Way.inside`) is
 * paved like the bailey, 9 wide, with a kerb either side carrying a balustrade where it stands over the ground beside
 * it, and a lantern on a post every LAMP_EVERY blocks.
 * (Castle step G2b.) Lanterns stand on the balustrades at the middle of each landing between two flights (every 8
 * blocks on a way without flights), on a stone post where a kerb has no balustrade; and banners in the lord's colour on
 * posts either side of the stair's top and of the way's foot, facing the town.
 */
final class CastleWay {
   /** The top landing, level with the gate's floor, reaches this far out from the gate's point (past the gatehouse). */
   static final double TOP = 8.0;
   /** The stair: this far either side of the way's middle (5 wide). */
   static final double STAIR = 2.5;
   /** The block between the stair and the ramp reaches this far toward the ramp; then the ramp (3 wide) to RAMP. */
   static final double DIVIDER = 3.5;
   static final double RAMP = 6.5;
   /** The ramp's kerb reaches this far (and the stair's this far the other way: DIVIDER). */
   static final double EDGE = 7.5;
   /** A ramp inside a gate is level with it this far in (through the wall), and paved this far either side, then its kerb. */
   static final double INSIDE_TOP = 3.0;
   static final double INSIDE_HALF = 4.5;
   /** The most steps in a flight before a landing. */
   static final int FLIGHT = 3;

   /** What a block of a way is. */
   static final byte LANDING = 1;
   static final byte STAIRS = 2;
   static final byte BETWEEN = 3;
   static final byte CART = 4;
   static final byte KERB = 5;

   private CastleWay() {
   }

   /** A block on a way: the way, its lane, how far out from the gate and how far toward the ramp's side. */
   record Spot(GroundPlan.Way way, byte lane, double out, double side) {
   }

   /** The way a block's middle (px, pz) lies on and its lane, or null. */
   static Spot at(GroundPlan ground, double px, double pz) {
      for (GroundPlan.Way w : ground.ways()) {
         Spot s = spot(w, px, pz);
         if (s != null) {
            return s;
         }
      }

      return null;
   }

   /**
    * How far past its foot a way's floor runs on over the castle's own land to the street (the user's screenshot "needs a
    * propper ramp wen the eleveation changes", 2026-11-06: the way's last block and the street stood level, a block or more
    * of the castle's lot between them two to four lower, a ditch across the way's foot: blocks by the foot off the way's
    * coarse cells, GroundPlan's ramp, fell to the castle lot's own lower terrace).
    */
   static final double PAST = 3.0;

   /** The way whose foot a block's middle (px, pz) lies by (the last PAST of it or PAST past it, the way's width), or null. */
   static GroundPlan.Way past(GroundPlan ground, double px, double pz) {
      for (GroundPlan.Way w : ground.ways()) {
         if (w.inside()) {
            continue;
         }

         double rx = px - w.gx();
         double rz = pz - w.gz();
         double out = rx * w.ox() + rz * w.oz();
         double side = rx * w.ux() + rz * w.uz();
         if (out > w.length() - PAST && out <= w.length() + PAST && side >= -DIVIDER && side <= EDGE) {
            return w;
         }
      }

      return null;
   }

   /** The floor of a block by way w's foot (see past): the stair's floor up to the foot (its last flight may reach in), the foot's beyond. */
   static int pastHeight(GroundPlan.Way w, double px, double pz) {
      double out = (px - w.gx()) * w.ox() + (pz - w.gz()) * w.oz();
      int stair = out <= w.length() ? stair(w, out) : Integer.MIN_VALUE;
      return stair != Integer.MIN_VALUE ? stair : (int)Math.round(w.end());
   }

   /** A block's middle (px, pz) on a way, with its lane, or null off it. */
   static Spot spot(GroundPlan.Way w, double px, double pz) {
      double rx = px - w.gx();
      double rz = pz - w.gz();
      double out = rx * w.ox() + rz * w.oz();
      if (out <= (w.inside() ? INSIDE_TOP : 4.0) || out > w.length() + 0.5) {
         return null;
      }

      double side = rx * w.ux() + rz * w.uz();
      if (w.inside()) {
         return Math.abs(side) > INSIDE_HALF + 1.0 ? null : new Spot(w, Math.abs(side) <= INSIDE_HALF ? CART : KERB, out, side);
      }

      if (side < -DIVIDER || side > (out > TOP ? EDGE : DIVIDER + 1.0)) {
         return null;
      }

      byte lane = out <= TOP ? LANDING : side < -STAIR ? KERB : side <= STAIR ? STAIRS : side <= DIVIDER ? BETWEEN : side <= RAMP ? CART : KERB;
      return new Spot(w, lane, out, side);
   }

   /**
    * The stair's floor `out` from the gate: the gate's floor on the top landing, then down (or up) in flights of up to
    * FLIGHT steps, each in the middle of its share of the way, to the way's end; MIN_VALUE where the way is too short
    * for its flights (the stair then follows the ramp).
    */
   static int stair(GroundPlan.Way w, double out) {
      int foot = (int)Math.round(w.end());
      int rises = Math.abs(foot - w.floor());
      double run = w.length() - TOP;
      if (rises == 0) {
         return w.floor();
      }

      int flights = (rises + FLIGHT - 1) / FLIGHT;
      double share = run / flights;
      if (share < FLIGHT + 2.0) {
         return Integer.MIN_VALUE;
      }

      double x = out - TOP;
      if (x <= 0.0) {
         return w.floor();
      }

      if (x >= run) {
         return foot;
      }

      int i = Math.min(flights - 1, (int)Math.floor(x / share));
      int steps = i < flights - 1 ? FLIGHT : rises - FLIGHT * (flights - 1);
      double q = x - i * share - (share - steps) / 2.0;
      int done = i * FLIGHT + (int)Math.max(0.0, Math.min(steps, Math.floor(q) + 1.0));
      return w.floor() + Integer.signum(foot - w.floor()) * done;
   }

   /** The ramp's floor at a block (the ground's target). */
   static int ramp(GroundPlan ground, double px, double pz) {
      return (int)Math.round(ground.target(px, pz));
   }

   /** A block's floor on its way: the stair and its kerb by the flights, the block between them the higher, the rest the ramp. */
   static int height(GroundPlan ground, Spot s, double px, double pz) {
      int ramp = ramp(ground, px, pz);
      if (s.way().inside()) {
         return ramp;
      }

      int stair = stair(s.way(), s.out());
      if (stair == Integer.MIN_VALUE || s.lane() == LANDING || s.lane() == CART || s.lane() == KERB && s.side() > 0.0) {
         return ramp;
      }

      return s.lane() == BETWEEN ? Math.max(stair, ramp) : stair;
   }

   /**
    * Whether a block between the stair and the ramp carries the balustrade between them: along the whole climb (from
    * past the top landing to a block short of the way's end) where the way climbs two or more and has its flights.
    */
   static boolean railed(Spot s) {
      GroundPlan.Way w = s.way();
      return s.lane() == BETWEEN && Math.abs((int)Math.round(w.end()) - w.floor()) >= 2 && stair(w, s.out()) != Integer.MIN_VALUE
         && s.out() > TOP + 1.0 && s.out() < w.length() - 1.0;
   }

   /** Whether a block is the grand stair's (its steps are stairs): the stair, its kerb and the top landing. */
   static boolean grand(Spot s) {
      return !s.way().inside() && s.lane() == STAIRS || s.lane() == LANDING || s.lane() == KERB && s.side() < 0.0;
   }

   /** A block's surface: paving on the cart ramp, weathered stone elsewhere; inside the gate the bailey's paving. */
   static Material surface(Spot s) {
      return s.way().inside() ? Material.YARD_PAVING : s.lane() == CART ? Material.PAVING : Material.BRIDGE;
   }

   /** What stands on a way's kerb or the block between its lanes, a row out: nothing, a lantern or a banner. */
   static final int NO_POST = 0;
   static final int LAMP = 1;
   static final int BANNER = 2;

   /** Blocks between lanterns on a way without flights. */
   static final int LAMP_EVERY = 8;

   /**
    * What stands at a block `out` from the gate on a way's kerb or between its lanes: a banner on the first row past
    * the top landing and on the last before the way's end; a lantern in the middle of each landing between two flights
    * (or every LAMP_EVERY blocks on a way without them).
    */
   static int post(GroundPlan.Way w, double out) {
      if (w.inside()) {
         double x = out - INSIDE_TOP;
         double run = w.length() - INSIDE_TOP;
         return x > 2.0 && x < run - 1.0 && Math.floorMod((int)Math.floor(x), LAMP_EVERY) == LAMP_EVERY / 2 ? LAMP : NO_POST;
      }

      double x = out - TOP;
      double run = w.length() - TOP;
      if (x <= 0.0 || x > run - 1.0) {
         return NO_POST;
      }

      if (x <= 1.0 || x > run - 2.0) {
         return BANNER;
      }

      int rises = Math.abs((int)Math.round(w.end()) - w.floor());
      int flights = (rises + FLIGHT - 1) / FLIGHT;
      if (flights >= 2 && stair(w, out) != Integer.MIN_VALUE) {
         double share = run / flights;
         double k = Math.rint(x / share);
         return k >= 1.0 && k <= flights - 1 && Math.abs(x - k * share) < 0.5 ? LAMP : NO_POST;
      }

      return x > 2.0 && x < run - 2.0 && Math.floorMod((int)Math.floor(x), LAMP_EVERY) == LAMP_EVERY / 2 ? LAMP : NO_POST;
   }

   /** A standing banner's rotation (0 to 15) to face out of the way, toward the town. */
   static int bannerRotation(GroundPlan.Way w) {
      // (A banner's rotation 0 faces south, 4 west, 8 north, 12 east.)
      int f = Math.abs(w.ox()) >= Math.abs(w.oz()) ? w.ox() > 0.0 ? 1 : 3 : w.oz() > 0.0 ? 2 : 0;
      return (f + 2) % 4 * 4;
   }

   /** The way up a way (0 north, 1 east, 2 south, 3 west: toward its higher end), or -1 on a level way. */
   static int up(GroundPlan.Way w) {
      int d = (int)Math.round(w.end()) - w.floor();
      if (d == 0) {
         return -1;
      }

      // (Out from the gate where the town stands higher, in toward it where the castle does.)
      double vx = d > 0 ? w.ox() : -w.ox();
      double vz = d > 0 ? w.oz() : -w.oz();
      return Math.abs(vx) >= Math.abs(vz) ? vx > 0.0 ? 1 : 3 : vz > 0.0 ? 2 : 0;
   }

   /** The way out of the way across a kerb (toward the ramp's side or the stair's), as a grid step {dx, dz}. */
   static int[] beyond(Spot s) {
      double sign = s.side() < 0.0 ? -1.0 : 1.0;
      double vx = s.way().ux() * sign;
      double vz = s.way().uz() * sign;
      return Math.abs(vx) >= Math.abs(vz) ? new int[]{vx > 0.0 ? 1 : -1, 0} : new int[]{0, vz > 0.0 ? 1 : -1};
   }
}
