/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.fabric.MarketLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

/**
 * What a market square is dressed with besides its stalls (2026-11-16, redone from the user's Gemini pictures, docs/
 * references/gemini/market-square): its paving laid with intent (an edging course along the house fronts, a lane round the
 * square, gravel walks before the stalls and across between them, stone and cobble in patches elsewhere), a centrepiece
 * (a fountain, prebuilt) in its middle (no well-house and no livestock pen: the user, 2026-11-16), goods behind the stalls, carts, a
 * weighing beam, lamp posts, a tree or two on grass with a bench. Worked out from the square's outline and its stalls' pads
 * alone (so every chunk agrees), in whole blocks, once per square.
 */
final class MarketDress {
   /** The templates' boxes (blocks, front north): their kinds are the tsv's `kind` column. */
   static final String FOUNTAIN = "market_fountain";
   static final String CART = "market_cart";
   static final String WEIGH = "market_weigh";
   static final String GOODS = "market_goods";
   static final String BENCH = "market_bench";
   static final String LAMP = "market_lamp";
   static final String HITCH = "market_hitch";
   /** The hitching post's box (blocks, front north): its rail at the back, the trough and hay in front. */
   static final int HITCH_W = 4;
   static final int HITCH_D = 2;
   /** The bunting's poles stand this high above the paving, the string along their tops (the pennants a block below it). */
   static final int BUNTING_POLE = 6;
   /** The fountain's side (13 since the user's fountain pictures of 2026-11-16, tools/claude/market_square.py). */
   static final int FOUNTAIN_SIZE = 13;
   static final int CART_W = 5;
   static final int CART_D = 3;
   static final int WEIGH_SIZE = 3;
   static final int GOODS_SIZE = 2;
   static final int BENCH_W = 3;
   /** A tree's grass island, side (blocks). */
   static final int ISLAND = 5;
   /** Lamp posts at least this far apart (blocks). */
   static final int LAMP_APART = 10;

   /** A prebuilt piece: its kind, its box's corner x, z and its size w by d as turned (front toward `front`); `pick` chooses among a kind's forms. */
   record Prop(String kind, int x, int z, int w, int d, int front, int pick) {
   }

   private static final GeometryFactory F = new GeometryFactory();
   private static final int IN = 1;
   private static final int FIELD = 2;
   private static final int PAD = 4;
   private static final int WALK = 8;
   private static final int CENTRE = 16;
   private static final int PROP = 32;
   private static final int CROSS = 64;
   private static final int ISLE = 128;

   private static final Map<String, MarketDress> CACHE = new ConcurrentHashMap<>();
   static final MarketDress EMPTY = new MarketDress();

   private final Map<Long, Material> paving = new HashMap<>();
   private final List<Prop> props = new ArrayList<>();
   private final List<int[]> trees = new ArrayList<>();
   /** The bunting's spans {x1, z1, x2, z2, facing}: pole to pole across an aisle, along x or z (facing 1 along x, 0 along z). */
   private final List<int[]> bunting = new ArrayList<>();
   private int[] fronts = new int[0];
   /** The centrepiece's middle cell {x, z}, or null. */
   private int[] centre;

   private int gx;
   private int gz;
   private int gw;
   private int gd;
   private int[] flags;
   private double[] edge;

   private MarketDress() {
   }

   List<Prop> props() {
      return this.props;
   }

   List<int[]> trees() {
      return this.trees;
   }

   /** The bunting's spans {x1, z1, x2, z2, facing}: each end a pole's cell, the cells between the string's (over the aisle). */
   List<int[]> bunting() {
      return this.bunting;
   }

   int[] centre() {
      return this.centre;
   }

   /** The paving of the cell, or null where the plan's own stays. */
   Material paving(int x, int z) {
      return this.paving.get(key(x, z));
   }

   /** The k-th stall's front (0 north, 1 east, 2 south, 3 west), the way its pad names it or, where it names none, one free before it. */
   int front(int k) {
      return k >= 0 && k < this.fronts.length ? this.fronts[k] : 0;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private static long mix(long h) {
      h ^= h >>> 33;
      h *= 0xff51afd7ed558ccdL;
      h ^= h >>> 33;
      h *= 0xc4ceb9fe1a85ec53L;
      h ^= h >>> 33;
      return h;
   }

   /** The square's dress, made once: its outline and its stalls' pads, as the plot has them. */
   static MarketDress of(List<double[]> outline, List<List<double[]>> sheds) {
      if (outline == null || outline.size() < 3) {
         return EMPTY;
      }

      StringBuilder sb = new StringBuilder();
      for (double[] v : outline) {
         sb.append(Math.round(v[0] * 100.0)).append(',').append(Math.round(v[1] * 100.0)).append(';');
      }

      sb.append('|');
      for (List<double[]> s : sheds) {
         sb.append(Math.round(s.get(0)[0] * 100.0)).append(',').append(Math.round(s.get(0)[1] * 100.0)).append(';');
      }

      if (CACHE.size() > 256) {
         CACHE.clear();
      }

      return CACHE.computeIfAbsent(sb.toString(), k -> {
         MarketDress d = new MarketDress();
         d.build(outline, sheds);
         return d;
      });
   }

   private int idx(int x, int z) {
      int lx = x - this.gx;
      int lz = z - this.gz;
      return lx < 0 || lz < 0 || lx >= this.gw || lz >= this.gd ? -1 : lx * this.gd + lz;
   }

   private int at(int x, int z) {
      int i = this.idx(x, z);
      return i < 0 ? 0 : this.flags[i];
   }

   private void mark(int x, int z, int bit) {
      int i = this.idx(x, z);
      if (i >= 0) {
         this.flags[i] |= bit;
      }
   }

   private void build(List<double[]> outline, List<List<double[]>> sheds) {
      Polygon sq = MarketLayout.polygon(outline);
      if (sq == null) {
         return;
      }

      org.locationtech.jts.geom.Envelope env = sq.getEnvelopeInternal();
      this.gx = (int)Math.floor(env.getMinX());
      this.gz = (int)Math.floor(env.getMinY());
      this.gw = (int)Math.ceil(env.getMaxX()) - this.gx;
      this.gd = (int)Math.ceil(env.getMaxY()) - this.gz;
      this.flags = new int[this.gw * this.gd];
      this.edge = new double[this.gw * this.gd];
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            Point p = F.createPoint(new Coordinate(x + 0.5, z + 0.5));
            if (sq.contains(p)) {
               double e = sq.getExteriorRing().distance(p);
               int i = this.idx(x, z);
               this.edge[i] = e;
               this.flags[i] = IN | (e >= MarketLayout.EDGE ? FIELD : 0);
            }
         }
      }

      MarketLayout.Result lay = MarketLayout.lay(outline);
      long seed = mix(lay.centre() != null ? lay.centre()[0] * 73L + lay.centre()[1] * 151L : (long)(env.getMinX() * 31 + env.getMinY() * 17));
      int mx = lay.centre() != null ? lay.centre()[0] : (int)Math.round((env.getMinX() + env.getMaxX()) / 2.0);
      int mz = lay.centre() != null ? lay.centre()[1] : (int)Math.round((env.getMinY() + env.getMaxY()) / 2.0);

      // The stalls: their pads, fronts and the walks before them.
      List<int[]> pads = new ArrayList<>();
      this.fronts = new int[sheds.size()];
      for (int k = 0; k < sheds.size(); k++) {
         double[] b = box(sheds.get(k));
         int x0 = (int)Math.round(b[0]);
         int z0 = (int)Math.round(b[1]);
         int w = (int)Math.round(b[2]) - x0;
         int d = (int)Math.round(b[3]) - z0;
         int f = MarketLayout.front(sheds.get(k));
         if (f < 0) {
            double nx = mx - (b[0] + b[2]) / 2.0;
            double nz = mz - (b[1] + b[3]) / 2.0;
            f = Math.abs(nx) >= Math.abs(nz) ? (nx >= 0.0 ? 1 : 3) : (nz >= 0.0 ? 2 : 0);
         }

         this.fronts[k] = f;
         pads.add(new int[]{x0, z0, x0 + w, z0 + d, f});
         for (int x = x0; x < x0 + w; x++) {
            for (int z = z0; z < z0 + d; z++) {
               this.mark(x, z, PAD);
            }
         }
      }

      for (int[] p : pads) {
         int[] s = MarketLayout.step(p[4]);
         int lat = p[4] % 2 == 0 ? 0 : 1;
         for (int a = 1; a <= MarketLayout.FRONT_WALK; a++) {
            for (int l = -1; l <= (lat == 0 ? p[2] - p[0] : p[3] - p[1]); l++) {
               int x = lat == 0 ? p[0] + l : s[0] > 0 ? p[2] - 1 + a : p[0] - a;
               int z = lat == 0 ? (s[1] > 0 ? p[3] - 1 + a : p[1] - a) : p[1] + l;
               if ((this.at(x, z) & PAD) == 0) {
                  this.mark(x, z, WALK);
               }
            }
         }
      }

      // A single row round the square's edge (too few stalls for rows): a gravel path a block wide beside each stall, from
      // its front's walk back to the square's edge and the street there (the 39th list's 1k.33, the user's pick "Both").
      if (lay.pads().size() < MarketLayout.FEW_PADS) {
         for (int[] p : pads) {
            int[] s = MarketLayout.step(p[4]);
            boolean lat = p[4] % 2 == 0;
            int x = lat ? p[0] - 1 : s[0] > 0 ? p[2] : p[0] - 1;
            int z = lat ? (s[1] > 0 ? p[3] : p[1] - 1) : p[1] - 1;
            for (int k = 0; k < 64 && (this.at(x, z) & IN) != 0 && (this.at(x, z) & PAD) == 0; k++) {
               this.mark(x, z, WALK);
               x -= lat ? 0 : s[0];
               z -= lat ? s[1] : 0;
            }
         }
      }

      // The cross walks between stalls side by side, and the alley between two rows back to back.
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            if ((this.at(x, z) & (IN | PAD)) != IN) {
               continue;
            }

            if (this.padWithin(x, z, 1, 0, MarketLayout.SIDE_GAP) && this.padWithin(x, z, -1, 0, MarketLayout.SIDE_GAP)
               || this.padWithin(x, z, 0, 1, MarketLayout.SIDE_GAP) && this.padWithin(x, z, 0, -1, MarketLayout.SIDE_GAP)) {
               this.mark(x, z, CROSS);
            }
         }
      }

      // The centrepiece: a fountain (the user, 2026-11-16: "build a fountain in the center of the market square", no
      // building and no livestock pen there), in the middle the layout kept clear or, where the square's stalls were laid
      // on an outline a little different, the nearest place to it with a free block all round (off every stall, its front
      // walk and the walks between stalls), so no stall's front is shut in.
      int[] spot = this.fountainSpot(mx, mz);
      if (spot != null) {
         this.centre = new int[]{spot[0] + FOUNTAIN_SIZE / 2, spot[1] + FOUNTAIN_SIZE / 2};
         this.props.add(new Prop(FOUNTAIN, spot[0], spot[1], FOUNTAIN_SIZE, FOUNTAIN_SIZE, 0, 0));
         this.fill(spot[0] - 1, spot[1] - 1, FOUNTAIN_SIZE + 2, FOUNTAIN_SIZE + 2, CENTRE);
      }

      this.bunting(pads);
      this.goods(pads, seed);
      this.lone(CART, CART_W, CART_D, 1 + (int)(sq.getArea() / 1100.0), 4.0, 9.0, mx, mz, seed, 7);
      this.lone(WEIGH, WEIGH_SIZE, WEIGH_SIZE, 1, 10.0, 26.0, mx, mz, seed, 11);
      this.islands(mx, mz, seed);
      this.hitching(outline, 1 + (int)(sq.getArea() / 1200.0), seed);
      this.lamps(outline, seed);
      this.pave(mx, mz, seed);
   }

   private static double[] box(List<double[]> poly) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (double[] v : poly) {
         b[0] = Math.min(b[0], v[0]);
         b[1] = Math.min(b[1], v[1]);
         b[2] = Math.max(b[2], v[0]);
         b[3] = Math.max(b[3], v[1]);
      }

      return b;
   }

   /** Whether a pad stands within `n` cells of this one in the direction dx, dz. */
   private boolean padWithin(int x, int z, int dx, int dz, int n) {
      for (int k = 1; k <= n; k++) {
         if ((this.at(x + dx * k, z + dz * k) & PAD) != 0) {
            return true;
         }
      }

      return false;
   }

   /** How far (blocks) the fountain may stand off the square's middle. */
   static final int FOUNTAIN_REACH = 12;

   /** The fountain's north-west corner nearest the middle (mx, mz) with a free block all round it, or null. */
   private int[] fountainSpot(int mx, int mz) {
      int[] best = null;
      double near = Double.MAX_VALUE;
      for (int dx = -FOUNTAIN_REACH; dx <= FOUNTAIN_REACH; dx++) {
         for (int dz = -FOUNTAIN_REACH; dz <= FOUNTAIN_REACH; dz++) {
            double d = Fast.hypot(dx, dz);
            int x = mx + dx - FOUNTAIN_SIZE / 2;
            int z = mz + dz - FOUNTAIN_SIZE / 2;
            if (d < near && this.clear(x - 1, z - 1, FOUNTAIN_SIZE + 2, FOUNTAIN_SIZE + 2, PAD | WALK | CROSS | PROP)) {
               near = d;
               best = new int[]{x, z};
            }
         }
      }

      return best;
   }

   /** Whether the box is all inside the square's field, none of it in any of the flags `not`. */
   private boolean clear(int x0, int z0, int w, int d, int not) {
      for (int x = x0; x < x0 + w; x++) {
         for (int z = z0; z < z0 + d; z++) {
            int f = this.at(x, z);
            if ((f & FIELD) == 0 || (f & not) != 0) {
               return false;
            }
         }
      }

      return true;
   }

   private void fill(int x0, int z0, int w, int d, int bit) {
      for (int x = x0; x < x0 + w; x++) {
         for (int z = z0; z < z0 + d; z++) {
            this.mark(x, z, bit);
         }
      }
   }

   /**
    * Bunting over the aisles (the user's pick of 2026-11-16, after the Gemini pictures' strings of pennants over the streets):
    * every pad has two cells no stall form covers, whatever its front (the canopy keeps its first and last row or column
    * free, the booth its last column and row), and the one of them at its front is a pole's: north (east end, front row),
    * south and east (south-east corner), west (south-west corner). Where a pole looks across an aisle onto another pad's
    * pole, facing it, the two are strung together (a chain with a pennant of wool hung from it: ChunkLayout.marketDress).
    * Nothing but the aisle lies between: no pad, fountain or piece.
    */
   private void bunting(List<int[]> pads) {
      Map<Long, int[]> poles = new HashMap<>();
      for (int[] p : pads) {
         if (p[2] - p[0] != MarketLayout.PAD || p[3] - p[1] != MarketLayout.PAD) {
            continue;
         }

         int x = p[4] == 3 ? p[0] : p[2] - 1;
         int z = p[4] == 0 ? p[1] : p[3] - 1;
         if ((this.at(x, z) & (PROP | CENTRE)) == 0) {
            poles.put(key(x, z), new int[]{x, z, p[4]});
         }
      }

      for (int[] a : poles.values()) {
         // (Each pair once: from the pad whose front is north or west.)
         if (a[2] != 0 && a[2] != 3) {
            continue;
         }

         int[] s = MarketLayout.step(a[2]);
         for (int k = 2; k <= MarketLayout.AISLE + 2; k++) {
            int x = a[0] + s[0] * k;
            int z = a[1] + s[1] * k;
            int[] b = poles.get(key(x, z));
            if (b != null) {
               if (b[2] == (a[2] + 2) % 4) {
                  this.bunting.add(new int[]{a[0], a[1], x, z, a[2] % 2});
               }

               break;
            }

            if ((this.at(x, z) & IN) == 0 || (this.at(x, z) & (PAD | CENTRE | PROP | ISLE)) != 0) {
               break;
            }
         }
      }
   }

   /**
    * Hitching posts along the square's lane (the user's pick of 2026-11-16, after the pictures' posts with a rail, a trough and
    * hay): `count` of them, the rail's back toward the houses, a few blocks in from the streets' mouths (the outline's
    * corners), off every pad, walk, lamp and the fountain's ring, kept apart.
    */
   private void hitching(List<double[]> outline, int count, long seed) {
      List<int[]> spots = new ArrayList<>();
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            for (int f = 0; f < 4; f++) {
               int bw = f % 2 == 0 ? HITCH_W : HITCH_D;
               int bd = f % 2 == 0 ? HITCH_D : HITCH_W;
               // (The cells at the middle of the box's front and of its back.)
               int[] st = MarketLayout.step(f);
               int cx = x + (bw - 1) / 2;
               int cz = z + (bd - 1) / 2;
               int fx = f == 1 ? x + bw - 1 : f == 3 ? x : cx;
               int fz = f == 2 ? z + bd - 1 : f == 0 ? z : cz;
               int bx = fx - st[0] * (f % 2 == 1 ? bw - 1 : 0);
               int bz = fz - st[1] * (f % 2 == 0 ? bd - 1 : 0);
               if (this.edgeAt(fx, fz) - this.edgeAt(bx, bz) < 0.9 || this.edgeAt(bx, bz) < 2.0 || this.edgeAt(fx, fz) > MarketLayout.EDGE + 1.0) {
                  continue;
               }

               boolean fits = true;
               for (int dx = -1; dx <= bw && fits; dx++) {
                  for (int dz = -1; dz <= bd && fits; dz++) {
                     int fl = this.at(x + dx, z + dz);
                     boolean inside = dx >= 0 && dz >= 0 && dx < bw && dz < bd;
                     fits = (fl & (PAD | WALK | CROSS | CENTRE | PROP | ISLE)) == 0 && (!inside || (fl & IN) != 0 && this.edgeAt(x + dx, z + dz) >= 2.0);
                  }
               }

               double mouth = Double.MAX_VALUE;
               for (double[] v : outline) {
                  mouth = Math.min(mouth, Fast.hypot(v[0] - cx - 0.5, v[1] - cz - 0.5));
               }

               if (fits && mouth >= 6.0 && mouth <= 18.0) {
                  spots.add(new int[]{x, z, f});
               }
            }
         }
      }

      spots.sort((a, b) -> Long.compare(mix(seed + 13 + a[0] * 131L + a[1] * 7L + a[2]), mix(seed + 13 + b[0] * 131L + b[1] * 7L + b[2])));
      List<int[]> got = new ArrayList<>();
      for (int[] s : spots) {
         if (got.size() >= Math.min(count, 4)) {
            break;
         }

         int bw = s[2] % 2 == 0 ? HITCH_W : HITCH_D;
         int bd = s[2] % 2 == 0 ? HITCH_D : HITCH_W;
         boolean apart = true;
         for (int[] g : got) {
            apart &= Fast.hypot(g[0] - s[0], g[1] - s[1]) >= 14.0;
         }

         if (apart) {
            got.add(s);
            this.props.add(new Prop(HITCH, s[0], s[1], bw, bd, s[2], 0));
            this.fill(s[0], s[1], bw, bd, PROP);
         }
      }
   }

   /** Crates, barrels and sacks behind some of the stalls, in the alley, leaving the walk beside them free. */
   private void goods(List<int[]> pads, long seed) {
      for (int[] p : pads) {
         long h = mix(seed + p[0] * 31L + p[1] * 17L);
         if ((h & 3L) == 0L) {
            continue;
         }

         int[] s = MarketLayout.step(p[4]);
         // (Behind the pad, at some place along its back, against it: the first two of the alley's three rows.)
         int along = 1 + (int)((h >>> 8) % 4);
         int x;
         int z;
         if (s[1] != 0) {
            x = p[0] + along;
            z = s[1] > 0 ? p[1] - GOODS_SIZE : p[3];
         } else {
            z = p[1] + along;
            x = s[0] > 0 ? p[0] - GOODS_SIZE : p[2];
         }

         if (this.clear(x, z, GOODS_SIZE, GOODS_SIZE, PAD | PROP | CENTRE | WALK)) {
            this.props.add(new Prop(GOODS, x, z, GOODS_SIZE, GOODS_SIZE, 0, (int)((h >>> 20) % 3)));
            this.fill(x, z, GOODS_SIZE, GOODS_SIZE, PROP);
         }
      }
   }

   /**
    * `count` pieces of a w by d box set in free ground, from `near` to `far` blocks in from the square's edge, kept
    * apart: by the seed's scan of the square.
    */
   private void lone(String kind, int w, int d, int count, double near, double far, int mx, int mz, long seed, int salt) {
      List<int[]> spots = new ArrayList<>();
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            for (int turn = 0; turn < 2; turn++) {
               int bw = turn == 0 ? w : d;
               int bd = turn == 0 ? d : w;
               double e = this.edgeAt(x + bw / 2, z + bd / 2);
               if (e >= near && e <= far && this.clear(x, z, bw, bd, PAD | PROP | CENTRE | WALK | CROSS | ISLE) && this.clear(x - 1, z - 1, bw + 2, bd + 2, PAD | PROP | CENTRE | WALK)) {
                  spots.add(new int[]{x, z, turn});
               }
            }
         }
      }

      List<int[]> got = new ArrayList<>();
      spots.sort((a, b) -> Long.compare(mix(seed + salt + a[0] * 131L + a[1] * 7L + a[2]), mix(seed + salt + b[0] * 131L + b[1] * 7L + b[2])));
      for (int[] s : spots) {
         if (got.size() >= count) {
            break;
         }

         boolean apart = true;
         for (int[] g : got) {
            apart &= Fast.hypot(g[0] - s[0], g[1] - s[1]) >= 14.0;
         }

         int bw = s[2] == 0 ? w : d;
         int bd = s[2] == 0 ? d : w;
         if (apart && this.clear(s[0], s[1], bw, bd, PAD | PROP | CENTRE | WALK | CROSS | ISLE)) {
            got.add(s);
            this.props.add(new Prop(kind, s[0], s[1], bw, bd, s[2], 0));
            this.fill(s[0], s[1], bw, bd, PROP);
         }
      }
   }

   private double edgeAt(int x, int z) {
      int i = this.idx(x, z);
      return i < 0 ? 0.0 : this.edge[i];
   }

   /** Grass islands with a tree and a bench, toward the square's outer parts. */
   private void islands(int mx, int mz, long seed) {
      List<int[]> spots = new ArrayList<>();
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            double e = this.edgeAt(x + ISLAND / 2, z + ISLAND / 2);
            // (The trunk well inside its chunk: the game side grows a tree whole in its chunk or not at all.)
            if (e >= MarketLayout.EDGE + 1 && e <= 11.0 && ChunkWork.treeRoom(x + ISLAND / 2, z + ISLAND / 2) && this.clear(x - 1, z - 1, ISLAND + 2, ISLAND + 2, PAD | PROP | CENTRE | WALK | CROSS | ISLE)) {
               spots.add(new int[]{x, z});
            }
         }
      }

      spots.sort((a, b) -> Long.compare(mix(seed + 5 + a[0] * 131L + a[1] * 7L), mix(seed + 5 + b[0] * 131L + b[1] * 7L)));
      List<int[]> got = new ArrayList<>();
      for (int[] s : spots) {
         if (got.size() >= 2) {
            break;
         }

         boolean apart = true;
         for (int[] g : got) {
            apart &= Fast.hypot(g[0] - s[0], g[1] - s[1]) >= 16.0;
         }

         if (apart && this.clear(s[0] - 1, s[1] - 1, ISLAND + 2, ISLAND + 2, PAD | PROP | CENTRE | WALK | CROSS | ISLE)) {
            got.add(s);
            this.fill(s[0], s[1], ISLAND, ISLAND, ISLE);
            this.trees.add(new int[]{s[0] + ISLAND / 2, s[1] + ISLAND / 2});
            // (The bench on the island's south side, facing north to the tree.)
            this.props.add(new Prop(BENCH, s[0] + 1, s[1] + ISLAND, BENCH_W, 1, 0, 0));
            this.fill(s[0] + 1, s[1] + ISLAND, BENCH_W, 1, PROP);
         }
      }
   }

   /** Lamp posts along the lane's inner edge, kept apart and clear of the streets' mouths (the outline's corners). */
   private void lamps(List<double[]> outline, long seed) {
      List<int[]> cells = new ArrayList<>();
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            double e = this.edgeAt(x, z);
            int f = this.at(x, z);
            if ((f & IN) != 0 && e >= 2.0 && e < 3.0 && (f & (PAD | PROP | CENTRE | WALK | CROSS | ISLE)) == 0) {
               boolean corner = false;
               for (double[] v : outline) {
                  corner |= Fast.hypot(v[0] - x - 0.5, v[1] - z - 0.5) < 7.0;
               }

               if (!corner) {
                  cells.add(new int[]{x, z});
               }
            }
         }
      }

      cells.sort((a, b) -> Long.compare(mix(seed + 3 + a[0] * 131L + a[1] * 7L), mix(seed + 3 + b[0] * 131L + b[1] * 7L)));
      List<int[]> got = new ArrayList<>();
      for (int[] c : cells) {
         boolean apart = true;
         for (int[] g : got) {
            apart &= Fast.hypot(g[0] - c[0], g[1] - c[1]) >= LAMP_APART;
         }

         if (apart) {
            got.add(c);
            this.props.add(new Prop(LAMP, c[0], c[1], 1, 1, 0, 0));
         }
      }
   }

   /** The paving: edging, lane, dirt path walks, stone in patches, an apron round the centrepiece, grass on the islands. */
   private void pave(int mx, int mz, long seed) {
      for (int x = this.gx; x < this.gx + this.gw; x++) {
         for (int z = this.gz; z < this.gz + this.gd; z++) {
            int f = this.at(x, z);
            if ((f & IN) == 0) {
               continue;
            }

            double e = this.edgeAt(x, z);
            Material m;
            if ((f & ISLE) != 0) {
               m = Material.GRASS;
            } else if ((f & PAD) != 0) {
               m = Material.PAVING;
            } else if (e < 1.6) {
               m = Material.COBBLE;
            } else if (e < MarketLayout.EDGE) {
               m = Material.DIRT_PATH;
            } else if ((f & (WALK | CROSS)) != 0) {
               // (Dirt path, not gravel: the user's second list of 2026-11-19, 1m.42, "use dirt path blocks instead of gravel
               // for market square".)
               m = Material.DIRT_PATH;
            } else if (this.centre != null && (f & CENTRE) != 0) {
               int ring = Math.max(Math.abs(x - this.centre[0]), Math.abs(z - this.centre[1]));
               m = ring % 4 >= 2 ? Material.COBBLE : Material.PAVING;
            } else {
               // (Stone bricks with patches of cobble, in blocks of four.)
               long h = mix(seed + (x >> 2) * 1009L + (z >> 2) * 9176L);
               m = (h & 7L) < 2L ? Material.COBBLE : Material.PAVING;
            }

            this.paving.put(key(x, z), m);
         }
      }
   }
}
