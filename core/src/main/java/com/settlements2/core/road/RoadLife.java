/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.road.RoadPosts.Post;
import java.util.ArrayList;
import java.util.List;

/**
 * LIST-38 1j.6 (the user's pick "Benches, Small campfires, TongDaWay roadside life"): now and then a bench or a small
 * campfire at a road's verge (RoadWeaver's, MIT), rarely a wayside shrine (no cross), a well, a cart or a picnic spot
 * (TongDaWay's, GPL-3.0), sparse and vintage. Worked out from the roads alone, as RoadFurniture's pieces are, so that every
 * chunk agrees: each stands past the verge with its whole footprint clear of every road, off the bridges, the hubs and the
 * other pieces. What the land is (water, a town's ground, a slope) is decided where it is built (RoadBuilder).
 */
public final class RoadLife {
   /** A spot as RoadFurniture's pieces are: its stand x, z, the road's point nearest, its height and the way to the road. */
   public record Spot(Post post, int x, int z, double toX, double toZ, double y, int arm) {
   }

   /** One spot about every this many blocks along a royal or trade road, and a lane. */
   static final double APART = 192.0;
   static final double LANE_APART = 288.0;
   /** The first spot is this far along a road at least, and a spot moves on up to SHIFT points to stand clear. */
   static final double FIRST = 64.0;
   static final int SHIFT = 12;
   /** Kept this far (blocks) from any other piece of the roads, and from another spot. */
   static final double NEAR_PIECE = 10.0;
   static final double NEAR_SPOT = 48.0;
   /** Of every 20 spots: a bench 7, a campfire 5, and 2 each of a shrine, a well, a cart and a picnic. */
   static final Post[] WHEEL = {Post.BENCH, Post.BENCH, Post.BENCH, Post.BENCH, Post.BENCH, Post.BENCH, Post.BENCH,
      Post.CAMPFIRE, Post.CAMPFIRE, Post.CAMPFIRE, Post.CAMPFIRE, Post.CAMPFIRE, Post.SHRINE, Post.SHRINE, Post.WELL, Post.WELL,
      Post.CART, Post.CART, Post.PICNIC, Post.PICNIC};

   private RoadLife() {
   }

   /** Every spot of these roads (the hubs' and the pieces `of` RoadFurniture kept clear of). */
   public static List<Spot> of(List<RoadLine> lines, List<RoadFurniture.Piece> pieces, List<RoadHubs.Hub> hubs) {
      List<Spot> out = new ArrayList<>();
      for (RoadLine l : lines) {
         if (l.gate || l.cls == RoadClass.PILLAGER || l.cls == RoadClass.TRACK || l.size() < 8) {
            continue;
         }

         double apart = l.cls == RoadClass.LANE ? LANE_APART : APART;
         long seed = mix(Double.doubleToLongBits(l.x[0]) * 31L + Double.doubleToLongBits(l.z[0]) + l.size());
         double next = FIRST + apart * 0.5 * unit(mix(seed));
         double run = 0.0;
         int count = 0;
         for (int k = 1; k < l.size() - 1; k++) {
            run += Fast.hypot(l.x[k] - l.x[k - 1], l.z[k] - l.z[k - 1]);
            if (run < next) {
               continue;
            }

            next += apart * (0.75 + 0.5 * unit(mix(seed + count)));
            long h = mix(seed * 7919L + count++);
            Post post = WHEEL[(int)Math.floorMod(h >>> 20, (long)WHEEL.length)];
            int first = (h >>> 11 & 1L) == 0L ? 1 : -1;
            Spot spot = null;
            for (int s = 0; s <= SHIFT && spot == null; s++) {
               for (int side : new int[]{first, -first}) {
                  spot = spot(lines, l, k + s, side, post, pieces, hubs, out);
                  if (spot != null) {
                     break;
                  }
               }
            }

            if (spot != null) {
               out.add(spot);
            }
         }
      }

      return out;
   }

   /** The spot for `post` at point k of a line on a side, or null where its footprint is not clear. */
   static Spot spot(List<RoadLine> lines, RoadLine l, int k, int side, Post post, List<RoadFurniture.Piece> pieces, List<RoadHubs.Hub> hubs, List<Spot> done) {
      // (Past the verge, as a milestone: the stand is the piece's block nearest the road.)
      RoadFurniture.Piece at = RoadFurniture.at(lines, l, k, side, RoadFurniture.Kind.MILESTONE);
      if (at == null) {
         return null;
      }

      for (int d = -4; d <= 4; d++) {
         int j = k + d;
         if (j >= 0 && j < l.size() && Profile.bridged(l.flag[j])) {
            return null;
         }
      }

      for (RoadFurniture.Piece p : pieces) {
         if (Fast.hypot(p.x() - at.x(), p.z() - at.z()) < NEAR_PIECE) {
            return null;
         }
      }

      for (Spot o : done) {
         if (Fast.hypot(o.x() - at.x(), o.z() - at.z()) < NEAR_SPOT) {
            return null;
         }
      }

      for (int[] c : RoadPosts.cells(post, at.x(), at.z(), at.arm())) {
         double px = c[0] + 0.5;
         double pz = c[1] + 0.5;
         if (RoadHubs.at(hubs, px, pz, 2.0) != null) {
            return null;
         }

         for (RoadLine o : lines) {
            double reach = RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 0.5;
            if (o.nearest(px, pz, reach) != null) {
               return null;
            }
         }
      }

      return new Spot(post, at.x(), at.z(), at.toX(), at.toZ(), at.y(), at.arm());
   }

   /** Those of these spots whose stand lies in chunk cx, cz. */
   public static List<Spot> in(List<Spot> spots, int cx, int cz) {
      List<Spot> out = new ArrayList<>();
      for (Spot s : spots) {
         if (Math.floorDiv(s.x(), 16) == cx && Math.floorDiv(s.z(), 16) == cz) {
            out.add(s);
         }
      }

      return out;
   }

   private static long mix(long v) {
      v ^= v >>> 33;
      v *= 0xff51afd7ed558ccdL;
      v ^= v >>> 33;
      v *= 0xc4ceb9fe1a85ec53L;
      v ^= v >>> 33;
      return v;
   }

   /** A number in [0, 1) from a hash. */
   private static double unit(long h) {
      return (h >>> 11) / (double)(1L << 53);
   }
}
