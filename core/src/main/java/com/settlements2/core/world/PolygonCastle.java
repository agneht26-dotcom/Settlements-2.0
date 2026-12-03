/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.List;

/**
 * The polygon castle (the user, 2026-10-19 ~19:45, after the first castle building: "why does it look like square
 * shaped, can u make it pentagon or hexagon shaped instead?, also it should be atleast 2.5 times taller and upto 5 times
 * taller than current one, depending on the size of the castle"; answers in `docs/picks/answers-2026-10-17.json`
 * "castle_polygon_and_height", plan in `docs/CASTLES.md` §0 "The polygon castle"). This is its plan (step P1): a regular
 * pentagon for a city's, a town's or a market town's castle, a hexagon for a capital's, one flat side to the front
 * (toward the town, square to the world, with the gate passage and the grand stair), a ring of deep wings round a
 * courtyard a third of its width (the user's next word, "too much courtyard": wings two or three rooms deep), the keep,
 * the tallest, in the court's middle (one solid block with the keep rising from its middle where too small for a court
 * round it), a tower at every corner and every court corner, gate towers and flanking towers on long sides. The castle
 * wall is the same polygon a bailey out (`CastleWalls`). Floors are 8 high; the wings have 4 to 7 floors by size, all
 * alike; the whole castle, the keep's top, stands 2.5 to 4.5 times today's castle (about 40 over the yard) by its
 * footprint, never over the build height (the user's 75% of 6 times, 2026-10-19 ~21:00). The shell: `CastleShell`.
 */
final class PolygonCastle {
   /** The wings' roles: the front wing (the gate passage), the main wing(s) at the back, the others. */
   static final int FRONT = 0;
   static final int MAIN = 1;
   static final int WING = 2;
   static final String[] ROLE_NAMES = {"front", "main", "wing"};

   /** The towers' roles. */
   static final int CORNER = 0;
   static final int FLANK = 1;
   static final int STAIR = 2;
   static final int GATE = 3;
   static final int KEEP = 4;
   /** The least radius of a tower that carries a stair: 9 wide inside (the user's pick CR-61). */
   static final double STAIRED = 5.0;

   /** The inner part's own towers, at its corners on the band line (the 26th list's 0x.45). */
   static final int INNER = 5;
   static final String[] TOWER_NAMES = {"corner", "flank", "stair", "gate", "keep", "inner"};

   /** A floor's height (its floor block included; C1's were 6) and the ground floor's height over the yard. */
   static final int STOREY = 8;
   static final int PLINTH = 3;
   /** Today's castle (C1, 2026-10-19): about this high over the yard, its main wing's eaves and roof. */
   static final double TODAY = 40.0;
   /** The highest block a castle may reach (the overworld's build height is 319). */
   static final int BUILD_TOP = 316;
   /** The smallest building (its circumradius, blocks); under it, no building (the old keep stays). */
   static final double LEAST = 20.0;
   /** The court's circumradius, a share of the building's (the user: "too much courtyard"; a third of its width). */
   static final double COURT_SHARE = 1.0 / 3.0;
   /** Round the keep in the court's middle at least this much court is left; less, and the castle is one solid block. */
   static final double KEEP_CLEAR = 6.0;
   /**
    * The building's widest by tier (blocks; the user: 100 to 250 across, towns' 60 to 90; then the 26th list's 0x.24, a
    * capital's at most 200, a city's 160).
    */
   static final int CITY_MAX = 160;
   static final int CAPITAL_MAX = 200;
   static final int TOWN_MAX = 90;
   static final int MARKET_TOWN_MAX = 75;

   /** A wing: its side of the polygon, its outer edge a to b and its court edge ib to ia (a quad), role and floors. */
   record Wing(int side, double[] a, double[] b, double[] ib, double[] ia, int role, int storeys) {
      /** Whether a block's middle lies in the wing (inside its quad). */
      boolean contains(double x, double z) {
         return Shapes.inside(List.of(this.a, this.b, this.ib, this.ia), x, z);
      }
   }

   /**
    * A tower: its middle, its radius (round) or half width (square), its role, its top (the y of its roof's peak), whether
    * it is a lookout, and its shaft's top (the level its roof stands on; its roof the rest up to its top).
    */
   record Tower(double x, double z, double r, boolean round, int role, int top, boolean lookout, int shaft) {
      /** The same, its peak and shaft moved. */
      Tower at(int newTop, int newShaft) {
         return new Tower(this.x, this.z, this.r, this.round, this.role, newTop, this.lookout, newShaft);
      }

      boolean contains(double bx, double bz) {
         double dx = bx - this.x;
         double dz = bz - this.z;
         return this.round ? dx * dx + dz * dz <= this.r * this.r + this.r : Math.abs(dx) <= this.r && Math.abs(dz) <= this.r;
      }
   }

   /** The polygon's corners (5 or 6), its middle, outer circumradius, the court's, the wings' depth, the way the front faces. */
   final int n;
   final double cx;
   final double cz;
   final double radius;
   final double courtRadius;
   final double depth;
   final int front;
   /**
    * An oblong's stretch (P9, the user's pick "Oblong"): every corner moved this far out along the front, the same at every
    * radius, so the outer walls, the band, the court and the castle wall stay a uniform inset of each other; 0 for the rest.
    */
   final double stretch;
   final boolean solid;
   final boolean capital;
   /**
    * Its climate, and its roofs' pitch: a block up for each in, three in cold lands (half again the two of before: the
    * user's PN-9, "the roofs of snow settlement castles should be even taller", picked "double": four, the wings too; the
    * towers still clear the ridges, `clear`).
    */
   final Style.Climate climate;
   final int pitch;
   /** The yard's level, the ground floor's, the whole castle's top (the keep's peak). */
   final int base;
   final int floor;
   final int top;
   final double[][] outer;
   final double[][] court;
   /**
    * The band line (the 26th list's 0x.45: "i want the inner part of the castle to have more floors than the outer part,
    * and the inner part should have their own towers too, but keep the current height of the main castle structure the
    * same"; the user's answer, "outer lower, inner as now"): the polygon halfway through the wings (a solid castle's a
    * little over halfway out from its middle), its circumradius and corners; the outer part between it and the outer
    * walls has outerStoreys floors, a floor fewer than the inner part's (two fewer where the inner part has six or more).
    */
   final double bandRadius;
   final double[][] band;
   final int outerStoreys;
   /** The height every tower's shaft clears: the main roofs' ridge and two. */
   final int clear;
   final List<Wing> wings = new ArrayList<>();
   final List<Tower> towers = new ArrayList<>();

   Tower keep;
   /** The front side's two corners, its middle (where the gate passage runs) and its way out. */
   final double[] frontA;
   final double[] frontB;

   /** The way back from the front (unit), the way across it (unit). */
   private final double[] back;
   private final double[] across;

   private PolygonCastle(int n, double cx, double cz, double radius, int front, int base, boolean capital, Style.Climate climate, int hash, double stretch) {
      this.n = n;
      this.cx = cx;
      this.cz = cz;
      this.stretch = stretch;
      this.radius = radius;
      this.front = front;
      this.base = base;
      this.floor = base + PLINTH;
      this.capital = capital;
      int[] out = WAYS[front];
      this.back = new double[]{-out[0], -out[1]};
      this.across = new double[]{-this.back[1], this.back[0]};
      this.climate = climate;
      this.pitch = climate == Style.Climate.COLD ? 4 : 1;
      // Its size: 0 for a castle 100 across to 1 for the biggest, 200 (the user's 26th list, 0x.24: "make the max size
      // for a castle 200x200"); a town's or a market town's, under 100 across, counts 0.
      double t = Math.max(0.0, Math.min(1.0, (this.extent() - 100.0) / 100.0));
      boolean small = this.extent() < 100.0;
      double cos = Math.cos(Math.PI / n);
      // The keep thicker than before, the hub of the castle (0x.8: "they should be thicker, cos they are supposed to
      // connect to the actual castles liek a hub with pathways to the entire castle").
      double keepR = 10.0 + 4.0 * t;
      // The court a third of the width, the wings deep round it; one solid block where no court is left round the keep.
      double inner = this.radius * COURT_SHARE;
      this.solid = inner * cos < keepR + KEEP_CLEAR;
      if (!this.solid) {
         // (The user's pick CR-64, "thicker (about twice today's width)", and their answer of 2026-10-20 16:27, "twice in
         // capitals only": a capital's keep twice as thick as before F1's (9 + 3t), a city's half again; the court grown
         // round it, a capital's to 15 clear round the keep, a city's to 11.)
         keepR = (capital ? 2.0 : 1.5) * (9.0 + 3.0 * t);
         inner = Math.max(inner, (keepR + (capital ? 15.0 : 11.0)) / cos);
      }

      this.courtRadius = this.solid ? 0.0 : inner;
      this.depth = (this.radius - this.courtRadius) * cos;
      this.outer = this.corners(this.radius);
      this.court = this.solid ? null : this.corners(this.courtRadius);
      this.bandRadius = this.solid ? this.radius * 0.55 : (this.radius + this.courtRadius) / 2.0;
      this.band = this.corners(this.bandRadius);
      // The heights (the 26th list: 0x.8 "the center towers are too tall", 0x.12 "towns should get smaller castles, and
      // less tall", 0x.18 "you can decrease the height of the castle a bit", 0x.25 "the towers shouldnt be lower that the
      // main castle structure, and the side towers shouldnt be taller than the center tower"): the wings' floors (a
      // town's one fewer than before); the main roofs' ridge over their eaves; every tower's shaft clear of that ridge,
      // its peak varied over that; the keep, lower than before, its shaft over every other tower's peak.
      int floors = small ? 3 : (int)Math.round(4.0 + 2.0 * t);
      this.outerStoreys = Math.max(2, floors - (floors >= 6 ? 2 : 1));
      int clear = Math.max(this.floor + floors * STOREY + this.rise(), this.floor + this.outerStoreys * STOREY + this.outerRise()) + 2;
      this.clear = clear;
      // (The user's pick CR-64, the keep "no more than half again the castle's height", and their answer of 2026-10-20
      // 16:27, "the roofs' ridge": the keep's top at most 1.5 times the main roofs' ridge over the yard, every other
      // tower's peak 4 under it, their roofs lower where that cuts them.)
      // (Raised CAP_RAISE for a market town's or town's sharp roofs, 1b.14: the user's "Raise the cap", 2026-11-05, so
      // the 2 up per 1 in roofs show; not where the towers are flat, nor a capital's set tops.)
      int cap = base + (int)Math.round(1.5 * (clear - 2 - base)) + (this.capital || climate == Style.Climate.HOT ? 0 : CAP_RAISE);
      // The wings: one on each side, the front's the one facing the front, the main one(s) at the back.
      int frontSide = n - 1;
      // (A solid castle's wings meet in its middle: an oblong's on a ridge along it, its long wings trapezoids.)
      double[][] hub = this.corners(0.0);
      for (int k = 0; k < n; k++) {
         double[] a = this.outer[k];
         double[] b = this.outer[(k + 1) % n];
         int role = k == frontSide ? FRONT : this.isBack(k) ? MAIN : WING;
         // (Every wing as high as the others: where a taller one met a lower one, its roof stopped in a cliff over its
         // attic, the user's screenshots of ~21:00.)
         double[] ia = this.solid ? hub[k] : this.court[k];
         double[] ib = this.solid ? hub[(k + 1) % n] : this.court[(k + 1) % n];
         this.wings.add(new Wing(k, a, b, ib, ia, role, Math.max(3, floors)));
      }

      this.frontA = this.outer[frontSide];
      this.frontB = this.outer[0];
      // The towers. Round under cones in cold lands, square and battlemented in hot ones, mixed in temperate. Sized and
      // raised by ring, none at random (the user's 30th list, 1b.1: "give up on random/varied tower radius for castle
      // keeps, instead it should follow ring based rules, like inner ring towers have less radius and height"; picked "A:
      // corners a floor taller", `docs/picks/core-2026-11-04-lists.json`): every corner the same, every inner tower the
      // same and thinner; their heights set below, once all stand (`heights`).
      boolean round = climate == Style.Climate.COLD || climate == Style.Climate.TEMPERATE && (hash >> 1) % 3 != 0;
      double cornerR = 6.0 + 2.0 * t + (capital ? 1.0 : 0.0);
      // (Every outer tower an open lookout under a pointed roof: the user's 1b.2, "make all the outer towers be lookout
      // towers", in place of R2's one in three.)
      for (int k = 0; k < n; k++) {
         this.towers.add(new Tower(this.outer[k][0], this.outer[k][1], cornerR, round, CORNER, 0, true, 0));
      }

      // Flanking towers in the middle of long sides (not the front: its gate towers), on the outer ring too. (Every tower
      // that carries a stair at least 9 wide inside, radius 5: the user's pick CR-61, "towers made at least 9 wide inside
      // where they carry a stair".)
      double flankR = Math.max(STAIRED, cornerR - 2.0);
      for (int k = 0; k < n; k++) {
         double[] m = mid(this.outer[k], this.outer[(k + 1) % n]);
         double side = this.stretch == 0.0 ? 2.0 * this.radius * Math.sin(Math.PI / n)
            : Fast.hypot(this.outer[(k + 1) % n][0] - this.outer[k][0], this.outer[(k + 1) % n][1] - this.outer[k][1]);
         if (k != frontSide && side > 70.0) {
            this.towers.add(new Tower(m[0], m[1], flankR, !round, FLANK, 0, true, 0));
         }
      }

      // The inner part's own towers at its corners on the band line, clear of the court's stair turrets and the keep: one
      // size, under the corners' (1b.1, in place of PN-11's few bigger by a pattern), none where it does not fit.
      double innerR = STAIRED;
      double fromCourt = this.solid ? Double.MAX_VALUE : this.bandRadius - this.courtRadius;
      for (int k = 0; k < n; k++) {
         double fromKeep = this.stretch == 0.0 ? this.bandRadius : Fast.hypot(this.band[k][0] - cx, this.band[k][1] - cz);
         if (fromCourt >= innerR + 6.0 && fromKeep >= keepR + innerR + 4.0) {
            this.towers.add(new Tower(this.band[k][0], this.band[k][1], innerR, round, INNER, 0, false, 0));
         }
      }

      // (No stair turrets at the court's corners, nor R5's turrets off the keep: the user's word of 2026-10-20 18:24, "why are
      // there towers around the center keep?, i never asked for them", `docs/picks/castles-v2.json`.)

      // The gate towers either side of the passage, out before the front.
      double[] fm = mid(this.frontA, this.frontB);
      double g = Math.max(STAIRED, 4.0 + t);
      // (Clear of the corner towers: drawn in toward the gate where the front is short, a small town's; none where even
      // that leaves no room beside the passage or the front door.)
      double half = Fast.hypot(this.frontB[0] - this.frontA[0], this.frontB[1] - this.frontA[1]) / 2.0;
      double off = Math.min(2.5 + g + 1.5, half - cornerR - g - 1.0);
      // (Each an open lookout under its roof: the user's 32nd list, 1d.8, "castle front gate should be open lookout tower
      // with a roof", picked for every castle's front gate pair.)
      for (int s : new int[]{-1, 1}) {
         if (off >= (this.solid ? 1.5 : 3.0) + g) {
            this.towers.add(new Tower(fm[0] + this.across[0] * s * off, fm[1] + this.across[1] * s * off, g, round, GATE, 0, true, 0));
         }
      }

      // (No inner tower crowding a gate tower: a small castle's front band corner comes close to them.)
      this.towers.removeIf(o -> o.role() == INNER && this.towers.stream()
         .anyMatch(q -> q.role() == GATE && Fast.hypot(q.x() - o.x(), q.z() - o.z()) < q.r() + o.r() + 3.0));
      this.heights(cap);

      // The keep in the middle (of the court, or of the solid block), the tallest: its peak 4 over every other tower's (0x.25:
      // "the side towers shouldnt be taller than the center tower"), the whole about 1.75 to 3 times today's castle (2.5 to
      // 4.5 before, the user's 0x.8 and 0x.18), first in the list.
      int highest = 0;
      for (Tower o : this.towers) {
         highest = Math.max(highest, o.top());
      }

      boolean keepRound = climate != Style.Climate.HOT;
      int target = base + (int)Math.round(TODAY * (1.75 + 1.25 * t));
      this.top = Math.min(BUILD_TOP, Math.min(cap, Math.max(target, highest + 4)));
      // (Its shaft clear of the roofs' ridge, its roof the rest: a keep kept under the cap takes a lower roof.)
      int keepRoof = Math.max(1, Math.min(this.roofRise(keepR, keepRound), this.top - clear));
      this.keep = new Tower(cx, cz, keepR, keepRound, KEEP, this.top, false, this.top - keepRoof);
      this.towers.add(0, this.keep);
   }

   /**
    * The towers' heights by ring (the user's 30th list, picked "A: corners a floor taller", 2026-11-04): each ring's towers
    * alike. Every shaft clears only the roofs round it, two over the highest roof block under its roof's eave (no longer
    * the main roofs' ridge, 1b.12: "towns and market town castles ... less floors on the towers, basicaly reducing the
    * height of the towers"); the inner ring's peak under the corners' by a floor (1b.1); the front door's pair the lowest
    * (1b.3, picked "Lower, keep stairs"); all under the keep's cap. A ring under the cap takes a lower roof, never a lower
    * shaft.
    */
   private void heights(int cap) {
      int[] shaft = new int[INNER + 1];
      int[] rise = new int[INNER + 1];
      boolean[] has = new boolean[INNER + 1];
      for (Tower o : this.towers) {
         // (Its shaft two over its clearance, a lookout's deck two over it, four under its shaft: a tower stands out of the
         // roofs round it, its lookout sees over them.)
         int ring = o.role() == FLANK ? CORNER : o.role();
         shaft[ring] = Math.max(shaft[ring], Math.max(this.floor + STOREY, this.clearance(o) + (o.lookout() ? 4 : 2)));
         rise[ring] = Math.max(rise[ring], this.roofRise(o.r(), o.round(), o.lookout()));
         has[ring] = true;
      }

      int least = cap - 4;
      int inner = shaft[INNER] + rise[INNER];
      int outer = Math.min(least, Math.max(shaft[CORNER] + rise[CORNER], has[INNER] ? inner + STOREY : 0));
      if (has[INNER]) {
         inner = Math.max(shaft[INNER] + 2, Math.min(inner, outer - STOREY));
      }

      int gate = Math.max(shaft[GATE] + 2, Math.min(shaft[GATE] + rise[GATE], (has[INNER] ? inner : outer) - 4));
      int[] peak = {outer, outer, 0, gate, 0, inner};
      this.towers.replaceAll(o -> {
         int ring = o.role() == FLANK ? CORNER : o.role();
         int p = Math.min(least, peak[ring]);
         // (An outer tower's shaft up to its full roof under the ring's peak: the corners a floor taller, not their roofs.)
         int s = ring == CORNER ? Math.max(shaft[CORNER], p - this.roofRise(o.r(), o.round(), o.lookout())) : shaft[ring];
         // (A cold land's square tower's pyramid at its full pitch, 2 up per 1 in, over the cap if need be: under it the
         // shaft's clearance squashed it to a block up per block in, LIST-31 1c.14, the user: "even tho the castle is in a
         // snow biome the roofs are not taller or sharper".)
         if (this.climate == Style.Climate.COLD && !o.round() && !this.capital && peak[ring] > 0) {
            p = Math.max(p, s + this.roofRise(o.r(), o.round(), o.lookout()));
         }
         return o.at(Math.max(p, s + 1), s);
      });
   }

   /**
    * How high a tower's shaft must reach to stand clear of the roofs round it: two over the highest roof block within its
    * eave (a block out from its wall), the building's roofs as `CastleShell` builds them.
    */
   int clearance(Tower o) {
      int high = this.base;
      double reach = o.r() + 1.5;
      for (int x = (int)Math.floor(o.x() - reach) - 1; x <= (int)Math.ceil(o.x() + reach) + 1; x++) {
         for (int z = (int)Math.floor(o.z() - reach) - 1; z <= (int)Math.ceil(o.z() + reach) + 1; z++) {
            double dx = x + 0.5 - o.x();
            double dz = z + 0.5 - o.z();
            if (o.round() ? Fast.hypot(dx, dz) <= reach : Math.max(Math.abs(dx), Math.abs(dz)) <= reach) {
               high = Math.max(high, this.roofTop(x, z));
            }
         }
      }

      return high + 2;
   }

   /** The wing (index) a block lies in, or -1 (`CastleShell.wing`). */
   int wingAt(int x, int z) {
      for (int i = 0; i < this.wings.size(); i++) {
         if (this.wings.get(i).contains(x + 0.5, z + 0.5)) {
            return i;
         }
      }

      return -1;
   }

   /**
    * The highest block of the building's roof over a block (`CastleShell`'s roof column): its eaves and the roof's rise
    * there (a pyramid's no more than PYRAMID_CAP), a parapet row's a block over the eaves; a hot land's flat roof its
    * eaves and parapet; the yard's level outside the building.
    */
   int roofTop(int x, int z) {
      int i = this.wingAt(x, z);
      if (i < 0) {
         return this.base;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      int storeys = this.wings.get(i).storeys();
      int eaves = this.floor + (this.outerPart(px, pz) ? Math.min(storeys, this.outerStoreys) : storeys) * STOREY;
      if (this.climate == Style.Climate.HOT) {
         return eaves + 1;
      }

      double d = this.roofDepth(i, px, pz);
      boolean valley = this.towardValley(i, px, pz);
      if (d < 1.5 && !valley) {
         return eaves + 1;
      }

      int rise = (int)Math.floor((d - 1.0) * this.pitch);
      rise = valley ? Math.max(1, rise) : rise;
      return eaves + (this.solid ? Math.min(CastleShell.PYRAMID_CAP, rise) : rise);
   }

   /** A point's distance to wing i's stretch of the band line. */
   double bandLine(int i, double x, double z) {
      int k = this.wings.get(i).side();
      return Shapes.segment(x, z, this.band[k], this.band[(k + 1) % this.n]);
   }

   /**
    * Whether wing i's inner part has floors over the outer part's eaves: there the walkways go on along its wall over the
    * outer roof (the user left CR-63's "only on the floors the outer ring has" unticked), the outer roof starting a
    * terrace's depth (GALLERY) out from that wall.
    */
   boolean terraced(int i) {
      return this.wings.get(i).storeys() > this.outerStoreys;
   }

   /**
    * A point's depth into wing i's roof: the outer part's from the nearer of its outer side and the band line (where it
    * meets the inner part's wall), the inner part's from the nearer of the band line and its court side (a solid castle's
    * inner part a pyramid from the band line).
    */
   double roofDepth(int i, double x, double z) {
      Wing w = this.wings.get(i);
      double band = this.bandLine(i, x, z) - (this.outerPart(x, z) && this.terraced(i) ? CastleShell.GALLERY : 0.0);
      if (this.outerPart(x, z)) {
         return Math.min(Shapes.segment(x, z, w.a(), w.b()), band);
      }

      return this.solid ? band : Math.min(band, Shapes.segment(x, z, w.ia(), w.ib()));
   }

   /** A point's distance to the outer part's valley (the band line, where its roof meets the inner part's wall); MAX_VALUE inside. */
   double valley(int i, double x, double z) {
      return this.outerPart(x, z) ? this.bandLine(i, x, z) - (this.terraced(i) ? CastleShell.GALLERY : 0.0) : Double.MAX_VALUE;
   }

   /** Whether a point's roof falls to the valley (nearer it than to the outer or the court side). */
   boolean towardValley(int i, double x, double z) {
      Wing w = this.wings.get(i);
      double v = this.valley(i, x, z);
      return v < Double.MAX_VALUE && v < Math.min(Shapes.segment(x, z, w.a(), w.b()), Shapes.segment(x, z, w.ia(), w.ib()));
   }

   /**
    * The inner part's roofs' rise over its eaves (CastleShell's): a solid castle's pyramid from the band line up to its cap,
    * a ring's from the band line and the court to their ridge.
    */
   int rise() {
      double cos = Math.cos(Math.PI / this.n);
      double half = this.solid ? this.bandRadius * cos : (this.bandRadius - this.courtRadius) * cos / 2.0;
      int r = (int)Math.floor((half - 1.0) * this.pitch);
      return this.solid ? Math.min(CastleShell.PYRAMID_CAP, r) : r;
   }

   /** The outer part's roofs' rise over its eaves: from the outer walls and the band line to their ridge. */
   int outerRise() {
      double half = (this.radius - this.bandRadius) * Math.cos(Math.PI / this.n) / 2.0;
      return (int)Math.floor((half - 1.0) * this.pitch);
   }

   /** Whether a point lies in the outer part (inside the outer walls, outside the band line). */
   boolean outerPart(double x, double z) {
      return Shapes.inside(java.util.Arrays.asList(this.outer), x, z) && !Shapes.inside(java.util.Arrays.asList(this.band), x, z);
   }

   /**
    * A tower's top: 0 a cone (round), 1 a pyramid (square), 2 flat and battlemented (every hot land's tower, a capital's
    * too: the 26th list's 0x.22, "the desert settlements should get a flat roof castle", and the user's pick, most desert
    * towers flat and battlemented).
    */
   int topKind(Tower t) {
      return this.topKind(t.round(), t.lookout());
   }

   /** (A lookout's roof is pointed in every climate: the user's R2, terracotta over the desert's.) */
   private int topKind(boolean round, boolean lookout) {
      return this.climate == Style.Climate.HOT && !lookout ? 2 : round ? 0 : 1;
   }

   /** A tower's roof's height over its shaft (its peak is the tower's top), as `heights` set them. */
   int roofHeight(Tower t) {
      return Math.max(1, t.top() - t.shaft());
   }

   private int roofRise(double r, boolean round) {
      return this.roofRise(r, round, false);
   }

   private int roofRise(double r, boolean round, boolean lookout) {
      double spire = this.capital ? 1.5 : 1.0;
      if (lookout && this.climate != Style.Climate.COLD) {
         // (A lookout's pointed roof, about its width high, as in R2.)
         return Math.min(ROOF_MOST, (int)Math.round((r + 1.0) * 1.5 * spire));
      }

      return switch (this.topKind(round, lookout)) {
         // (Cold lands' cones the user's R1, 0x.22's "snowy settlements should get a tapered and taller roofs": a tall
         // spire flaring out at its eaves, a capital's no taller; twice as tall since PN-9 ("double"), up to twice the
         // others' cap; the widest towers' at most ROOF_MOST high.)
         // (Market-town and town castles' cones and pyramids 2 up per 1 in, SHARP: the user's mansion technique "sharp
         // tower roofs + tip", 1b.14, the pick "2 up per 1 in" of 2026-11-05 from docs/previews/roof-pitch-options.png;
         // the shafts unchanged, the peaks a few blocks taller. A capital's as it was: its tops are set.)
         case 0 -> this.climate == Style.Climate.COLD ? Math.min(2 * ROOF_MOST, (int)Math.round((r + 1.0) * 5.4))
            : Math.min(ROOF_MOST, (int)Math.round((r + 1.0) * (this.capital ? 1.6 * spire : SHARP)));
         case 1 -> Math.min(ROOF_MOST, (int)Math.round((r + 1.0) * (this.capital ? 1.2 * spire : SHARP)));
         default -> 2;
      };
   }

   /** A market-town or town castle's cone and pyramid: this many up per block in (1b.14). */
   static final double SHARP = 2.0;
   /** How much higher CR-64's cap stands for SHARP roofs (blocks). */
   static final int CAP_RAISE = 5;

   /** The highest a tower's roof rises over its shaft (a wide keep's spire stays about twice a tower's width). */
   static final int ROOF_MOST = 34;

   private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

   /** The polygon's corners at a circumradius, world blocks: one flat side to the front, the rest round from it. */
   double[][] corners(double r) {
      return corners(this.n, this.cx, this.cz, r, this.front, this.stretch);
   }

   /**
    * A regular n-gon's corners round (x, z) at circumradius r, its flat side toward `front` (0 north to 3 west): the front
    * side runs from the last corner to the first.
    */
   static double[][] corners(int n, double x, double z, double r, int front) {
      return corners(n, x, z, r, front, 0.0);
   }

   /** The same, an oblong's: each corner `stretch` farther out along the front (a 0-radius one's the ridge, ±stretch). */
   static double[][] corners(int n, double x, double z, double r, int front, double stretch) {
      int[] out = WAYS[front];
      double[] back = {-out[0], -out[1]};
      double[] across = {-back[1], back[0]};
      double[][] c = new double[n][];
      for (int k = 0; k < n; k++) {
         // (Angle 0 along `across`, 90 degrees `back`.)
         double a = Math.toRadians(-90.0 + 180.0 / n + k * 360.0 / n);
         double u = r * Math.cos(a) + (stretch == 0.0 ? 0.0 : stretch * Math.signum(Math.cos(a)));
         double v = r * Math.sin(a);
         c[k] = new double[]{x + across[0] * u + back[0] * v, z + across[1] * u + back[1] * v};
      }

      return c;
   }

   /** The polygon castle of a tier round (x, z), its circumradius and front given (as `CastleWalls` drew its wall round it). */
   static PolygonCastle of(int n, double x, double z, double radius, int front, int base, String tier, Style.Climate climate, int hash) {
      return of(n, x, z, radius, front, base, tier, climate, hash, 0.0);
   }

   /** The same, an oblong's (its stretch, as its wall's). */
   static PolygonCastle of(int n, double x, double z, double radius, int front, int base, String tier, Style.Climate climate, int hash, double stretch) {
      return new PolygonCastle(n, x, z, radius, front, base, "capital".equals(tier), climate, hash, stretch);
   }

   /** The sides by tier: a capital's castle a hexagon, the rest pentagons; 0 for a tier with none. */
   static int sides(String tier) {
      return switch (tier) {
         case "capital" -> 6;
         case "city", "town", "market_town" -> 5;
         default -> 0;
      };
   }

   /**
    * The sides of the castle on this land: a town's or a market town's square two times in three (the user's go of
    * 2026-10-27: "rectangular, completely straight castles for the smaller ones", two of their three variants; its front
    * flat to a cardinal way, so every wall runs straight), a pentagon the third; by the land's own shape, the same each
    * time.
    */
   static int sides(String tier, List<double[]> land) {
      int n = sides(tier);
      if (n == 5 && !"city".equals(tier)) {
         String forced = SHAPE.get();
         if (forced == null && coreSquare()) {
            return 4;
         }

         return forced != null ? "polygon".equals(forced) ? 5 : 4 : Math.floorMod(landHash(land), 3) < 2 ? 4 : 5;
      }

      return n;
   }

   /**
    * Whether a town's or market town's castle is planned square (the user's pick of 2026-11-11, CastleTemplate.CORE): in
    * the world, where the castles are the templates and Core has only town-square-small; the authoring code's own castles
    * (the tests, the workbench, the export) keep their three shapes.
    */
   static boolean coreSquare() {
      return CastleTemplate.CORE && CastleWalls.prebuilt();
   }

   /** The same for a tier: a town's or a market town's castle, Core's town-square-small. */
   static boolean coreSquare(String tier) {
      return coreSquare() && ("town".equals(tier) || "market_town".equals(tier));
   }

   /**
    * The workbench's and the tests' shape for the castles planned on this thread (P10a: every variant on demand, not left
    * to a land's hash): "square", "oblong" or "polygon" (a town's or market town's; a city's and a capital's are always
    * their polygon); null: by the land. Forced, a shape has no fallback.
    */
   static final ThreadLocal<String> SHAPE = new ThreadLocal<>();

   /**
    * Whether a town's or a market town's four-sided castle is the oblong (the user's pick for P9's second rectangle, "Oblong":
    * about 3:2, the gate on a long side), one of its two rectangles; the other the square.
    */
   static boolean oblong(String tier, List<double[]> land) {
      String forced = SHAPE.get();
      if (forced == null && coreSquare()) {
         return false;
      }

      return sides(tier, land) == 4 && (forced != null ? "oblong".equals(forced) : Math.floorMod(landHash(land), 3) == 1);
   }

   /** An oblong's stretch, a share of its building's half depth (3:2 with the half depth 1, the half width 1.5). */
   static final double OBLONG = 0.5;

   static int landHash(List<double[]> land) {
      int h = 0;
      for (double[] p : land) {
         h = h * 31 + (int)Math.floor(p[0]) * 17 + (int)Math.floor(p[1]);
      }

      return h;
   }

   /** The widest by tier (blocks); 0 for a tier with none; no wider than a forced `WIDEST`. */
   static int widest(String tier) {
      int w = switch (tier) {
         case "capital" -> CAPITAL_MAX;
         case "city" -> CITY_MAX;
         case "town" -> TOWN_MAX;
         case "market_town" -> MARKET_TOWN_MAX;
         default -> 0;
      };
      Integer forced = WIDEST.get();
      return forced == null || w == 0 ? w : Math.min(w, forced);
   }

   /**
    * The export's smaller templates (P10, picks "P10 small land"): the castles planned on this thread no wider than this
    * (blocks across); null: the tier's widest.
    */
   static final ThreadLocal<Integer> WIDEST = new ThreadLocal<>();
   /**
    * The export's small city and capital templates: true, the castle as the tightest land makes it (100 across inside the
    * least bailey, `CastleWalls.LEAST_BAILEY`), so it fits where little room is left.
    */
   static final ThreadLocal<Boolean> TIGHT = new ThreadLocal<>();

   /**
    * A castle wall drawn round a polygon castle (`CastleWalls.draw`) read back: {n, x, z, the wall's circumradius, the
    * front's way}; null for any other wall. Its corners are where the line turns; the front faces its gate.
    */
   static double[] ofWall(List<double[]> line, double[] gate) {
      List<double[]> corners = new ArrayList<>();
      int m = line.size();
      for (int i = 0; i < m; i++) {
         double[] p = line.get((i + m - 1) % m);
         double[] q = line.get(i);
         double[] r = line.get((i + 1) % m);
         double ax = q[0] - p[0];
         double az = q[1] - p[1];
         double bx = r[0] - q[0];
         double bz = r[1] - q[1];
         double turn = Math.abs(Math.atan2(ax * bz - az * bx, ax * bx + az * bz));
         if (turn > Math.toRadians(5.0)) {
            corners.add(q);
         }
      }

      int n = corners.size();
      if (n < 4 || n > 6 || gate == null) {
         return null;
      }

      double x = 0.0;
      double z = 0.0;
      for (double[] c : corners) {
         x += c[0] / n;
         z += c[1] / n;
      }

      double r = 0.0;
      for (double[] c : corners) {
         r += Fast.hypot(c[0] - x, c[1] - z) / n;
      }

      for (double[] c : corners) {
         if (Math.abs(Fast.hypot(c[0] - x, c[1] - z) - r) > 0.5) {
            return null;
         }
      }

      // (An oblong's: its front a long side; its half depth from the sides beside the front, its stretch the rest of the
      // front's half, r the square's circumradius for that depth.)
      int front = Castles.way(gate[0] - x, gate[1] - z);
      double stretch = 0.0;
      if (n == 4) {
         int[] out = WAYS[front];
         int f = 0;
         double best = -Double.MAX_VALUE;
         for (int k = 0; k < n; k++) {
            double[] sm = mid(corners.get(k), corners.get((k + 1) % n));
            double d = (sm[0] - x) * out[0] + (sm[1] - z) * out[1];
            if (d > best) {
               best = d;
               f = k;
            }
         }

         double[] fa = corners.get(f);
         double[] fb = corners.get((f + 1) % n);
         double[] fc = corners.get((f + 2) % n);
         double half = Fast.hypot(fb[0] - fa[0], fb[1] - fa[1]) / 2.0;
         double deep = Fast.hypot(fc[0] - fb[0], fc[1] - fb[1]) / 2.0;
         if (half - deep > 0.5) {
            stretch = half - deep;
            r = deep / Math.cos(Math.PI / n);
         }
      }

      return new double[]{n, x, z, r, front, stretch};
   }

   /** Whether side k (from corner k to k + 1) is at the back: a hexagon's back side, a pentagon's two sides at its apex. */
   private boolean isBack(int k) {
      return this.n % 2 == 0 ? k == this.n / 2 - 1 : k == (this.n - 1) / 2 - 1 || k == (this.n - 1) / 2;
   }

   /** The building's widest, across its corners (blocks). */
   double extent() {
      // (An oblong's across its long diagonal.)
      double h = this.radius * Math.cos(Math.PI / this.n);
      return this.stretch == 0.0 ? extent(this.n, this.radius) : 2.0 * Fast.hypot(h + this.stretch, h);
   }

   static double extent(int n, double radius) {
      return n % 2 == 0 ? 2.0 * radius : 2.0 * radius * Math.sin(Math.PI * (n - 1) / (2.0 * n));
   }

   static double[] mid(double[] a, double[] b) {
      return new double[]{(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0};
   }

   /** The wing a block's middle lies in, or null. */
   Wing wingAt(double x, double z) {
      for (Wing w : this.wings) {
         if (w.contains(x, z)) {
            return w;
         }
      }

      return null;
   }

   /** Whether a block's middle lies in the court. */
   boolean inCourt(double x, double z) {
      return this.court != null && Shapes.inside(java.util.Arrays.asList(this.court), x, z);
   }

   /** The tower a block's middle lies in (the keep first), or null. */
   Tower towerAt(double x, double z) {
      for (Tower t : this.towers) {
         if (t.contains(x, z)) {
            return t;
         }
      }

      return null;
   }

   /** The castle wall's corners round the building, the bailey out (an offset polygon: the same middle, a wider radius). */
   double[][] wallCorners(double bailey) {
      return this.corners(this.radius + bailey / Math.cos(Math.PI / this.n));
   }

   /**
    * The polygon castle on a castle's land (the old castle line), its wall the bailey out and a rim inside the land: a
    * hexagon for a capital, a pentagon for a city, a town or a market town, as big as fits up to the tier's widest; its
    * front toward `gate` (the old castle gate, or the town's middle). Null for other tiers or where none fits.
    */
   static PolygonCastle plan(List<double[]> land, double[] gate, String tier, int base, Style.Climate climate, int hash, double bailey, double rim) {
      boolean capital = "capital".equals(tier);
      int max = switch (tier) {
         case "capital" -> CAPITAL_MAX;
         case "city" -> CITY_MAX;
         case "town" -> TOWN_MAX;
         case "market_town" -> MARKET_TOWN_MAX;
         default -> 0;
      };
      if (max == 0) {
         return null;
      }

      int n = sides(tier, land);
      double[] fit = fit(land, n, bailey, rim, max, gate, null);
      if (fit == null) {
         return null;
      }

      double r = CastleWalls.buildingRadius(tier, n, fit[2] + bailey / Math.cos(Math.PI / n));
      return r < LEAST ? null : new PolygonCastle(n, fit[0], fit[1], r, (int)fit[3], base, capital, climate, hash, 0.0);
   }

   /**
    * The biggest regular n-gon whose wall (the bailey out) stands inside the land at least `rim` from its line, and off
    * the water (`wet`, null: anywhere; a river runs through the castle's land: a city's new wall crossed one): {x, z, the
    * building's circumradius, the front's way}. Its front faces the gate from where it stands; up to `max` across.
    */
   static double[] fit(List<double[]> land, int n, double bailey, double rim, int max, double[] gate, java.util.function.BiPredicate<Double, Double> wet) {
      return fit(land, n, bailey, rim, max, gate, wet, 0.0);
   }

   /**
    * The same, an oblong's (`oblong` > 0: its stretch that share of the building's half depth; its long diagonal held to
    * the tier's widest, as a square's is).
    */
   static double[] fit(List<double[]> land, int n, double bailey, double rim, int max, double[] gate, java.util.function.BiPredicate<Double, Double> wet,
      double oblong) {
      double cos = Math.cos(Math.PI / n);
      double extra = bailey / cos;
      double cap = max / (oblong == 0.0 ? extent(n, 1.0) : 2.0 * cos * Fast.hypot(1.0 + oblong, 1.0)) + extra;
      double[] box = Shapes.box(land);
      double[] best = null;
      double bestR = 0.0;
      // The candidates' middles every 2 blocks, by how big an inscribed circle allows (an n-gon holds its incircle).
      List<double[]> cands = new ArrayList<>();
      for (double x = Math.floor(box[0]); x <= box[2]; x += 2.0) {
         for (double z = Math.floor(box[1]); z <= box[3]; z += 2.0) {
            if (!Shapes.inside(land, x, z)) {
               continue;
            }

            double bound = (Shapes.edge(x, z, land) - rim) / cos;
            if (bound > LEAST + extra) {
               cands.add(new double[]{x, z, Math.min(bound, cap)});
            }
         }
      }

      cands.sort((p, q) -> Double.compare(q[2], p[2]));
      for (double[] c : cands) {
         if (c[2] <= bestR + 0.5) {
            break;
         }

         int front = gate == null ? 2 : Castles.way(gate[0] - c[0], gate[1] - c[1]);
         double lo = grow(land, n, c, bestR, front, rim, wet, oblong, extra);
         if (lo <= 0.0) {
            continue;
         }

         bestR = lo;
         best = new double[]{c[0], c[1], lo - extra, front};
      }

      return best == null || best[2] < LEAST ? null : best;
   }

   /** The widest wall's circumradius over `least` that fits round a candidate middle {x, z, bound}, its front given; 0 if none. */
   private static double grow(List<double[]> land, int n, double[] c, double least, int front, double rim, java.util.function.BiPredicate<Double, Double> wet,
      double oblong, double extra) {
      double cos = Math.cos(Math.PI / n);
      if (!fits(land, n, c[0], c[1], least + 0.5, front, rim, wet, oblong * Math.max(0.0, least + 0.5 - extra) * cos)) {
         return 0.0;
      }

      double lo = least + 0.5;
      double hi = c[2];
      while (hi - lo > 0.5) {
         double m = (lo + hi) / 2.0;
         if (fits(land, n, c[0], c[1], m, front, rim, wet, oblong * Math.max(0.0, m - extra) * cos)) {
            lo = m;
         } else {
            hi = m;
         }
      }

      return lo;
   }

   /** How far the castle's land should run on straight out before its gate, for the way out (see `clearBefore`). */
   static final double FRONT_CLEAR = 20.0;

   /**
    * Whether the land runs on FRONT_CLEAR straight out from the middle of the front of a wall of circumradius r, three off
    * its edge (where a town's wall may stand).
    */
   static boolean clearBefore(List<double[]> land, int n, double x, double z, double r, int front) {
      int[] out = WAYS[front];
      double mid = r * Math.cos(Math.PI / n);
      for (double k = 0.0; k <= FRONT_CLEAR; k += 2.0) {
         double px = x + out[0] * (mid + k);
         double pz = z + out[1] * (mid + k);
         if (!Shapes.inside(land, px, pz) || Shapes.edge(px, pz, land) < 3.0) {
            return false;
         }
      }

      return true;
   }

   /**
    * Whether an n-gon of circumradius r (the wall's) round (x, z), its front to `front`, keeps `rim` inside the land, its
    * line and the ground inside it (every 4 blocks) off the water.
    */
   static boolean fits(List<double[]> land, int n, double x, double z, double r, int front, double rim, java.util.function.BiPredicate<Double, Double> wet,
      double stretch) {
      int[] out = WAYS[front];
      double[] back = {-out[0], -out[1]};
      double[] across = {-back[1], back[0]};
      double[][] cs = corners(n, x, z, r, front, stretch);
      double[] prev = null;
      double[] first = null;
      for (int k = 0; k <= n; k++) {
         double[] p = cs[k % n];
         if (prev != null) {
            double len = Fast.hypot(p[0] - prev[0], p[1] - prev[1]);
            int steps = Math.max(1, (int)Math.ceil(len / 2.0));
            for (int s = 0; s < steps; s++) {
               double sx = prev[0] + (p[0] - prev[0]) * s / steps;
               double sz = prev[1] + (p[1] - prev[1]) * s / steps;
               if (!Shapes.inside(land, sx, sz) || Shapes.edge(sx, sz, land) < rim || wet != null && wet.test(sx, sz)) {
                  return false;
               }
            }
         }

         prev = p;
         first = first == null ? p : first;
      }

      if (wet != null) {
         // (Inside: within the incircle's radius of the middle, an oblong's of its ridge.)
         for (double a = -r - stretch; a <= r + stretch; a += 4.0) {
            for (double b = -r - stretch; b <= r + stretch; b += 4.0) {
               double u = Math.max(0.0, Math.abs(a * across[0] + b * across[1]) - stretch);
               double v = a * back[0] + b * back[1];
               if (u * u + v * v <= r * r * Math.cos(Math.PI / n) * Math.cos(Math.PI / n) && wet.test(x + a, z + b)) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** The castle's whole reach: its corners and towers, a box {x0, z0, x1, z1}. */
   double[] reach() {
      double[] r = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] p : this.outer) {
         r[0] = Math.min(r[0], p[0]);
         r[1] = Math.min(r[1], p[1]);
         r[2] = Math.max(r[2], p[0]);
         r[3] = Math.max(r[3], p[1]);
      }

      for (Tower t : this.towers) {
         r[0] = Math.min(r[0], t.x() - t.r());
         r[1] = Math.min(r[1], t.z() - t.r());
         r[2] = Math.max(r[2], t.x() + t.r());
         r[3] = Math.max(r[3], t.z() + t.r());
      }

      return r;
   }
}
