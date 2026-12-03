/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import java.util.ArrayList;
import java.util.List;

/**
 * The 36th list's 1h.15, road hubs (the user's picks, docs/picks/list36-doubts-2026-11-12.json: "plaza, sign posts, lamps,
 * well but only on royal and trade roads"; then "the road hub in tongdaway sit on the middle of the road connections, as
 * a different roofed but open structure", and its own reused in our palettes): where a royal or a trade road joins the
 * middle of another royal or trade road, a square plaza at the road's height, paved as the road met, with TongDaWay's
 * crossroads pavilion in its middle (its well under the roof; the mod's hub_normal, hub_cold, hub_hot), a signpost at
 * each road's mouth into it and a lamp at each of its corners. The roads' own paving gives way to the plaza's on it.
 * Worked out from the roads alone, so every chunk finds the same ones. None where a bridge or a ford, a town's end of a
 * road or a town's gate road lies near, where the roads on it climb more than RISE, or within APART of another.
 */
public final class RoadHubs {
   /** A hub: its pavilion's lowest corner x, z (SIZE square), its plaza's top block's height, the class of the road met. */
   public record Hub(int x, int z, int y, RoadClass cls) {
      /** The plaza: minX, minZ, maxX, maxZ (all on it). */
      public int[] plaza() {
         return new int[]{this.x - APRON, this.z - APRON, this.x + SIZE - 1 + APRON, this.z + SIZE - 1 + APRON};
      }

      /** Whether column x, z lies on the plaza or within m of it. */
      public boolean on(double px, double pz, double m) {
         return px >= this.x - APRON - m && px < this.x + SIZE + APRON + m && pz >= this.z - APRON - m && pz < this.z + SIZE + APRON + m;
      }

      /** The middle of the plaza (and of the pavilion). */
      public double midX() {
         return this.x + SIZE / 2.0;
      }

      public double midZ() {
         return this.z + SIZE / 2.0;
      }
   }

   /** The pavilion's side (the template's, 12 by 12). */
   public static final int SIZE = 12;
   /** The plaza's paving round it. */
   public static final int APRON = 4;
   /** Hubs at least this far apart. */
   static final double APART = 96.0;
   /** No road's end this near the middle unless it is a junction (on another road's middle): a town's end. */
   static final double TOWN_END = 40.0;
   /** The roads on the plaza (and a block round it) lie within this of its height. */
   static final int RISE = 2;
   /** No hub within this of a settlement's land (1m.37). */
   public static final double TOWN_GAP = 32.0;

   /**
    * 1m.37 (the user's list of 2026-11-19 morning: "road hubs are failing to generate near settlements, so make it so that
    * junctions wont generate near settlements, if it did, dont try to generate a hub there, just merge the roads"): the
    * hubs left out, the roads merging there as at any junction (its signpost and lamp kept). Set by the Roads mod from the
    * world's atlas (Atlas.nearLand with TOWN_GAP); none by default.
    */
   public static volatile java.util.function.Predicate<Hub> keepOff = h -> false;

   private RoadHubs() {
   }

   /** Every hub of these roads. */
   public static List<Hub> of(List<RoadLine> lines) {
      return of(lines, RoadOptions.world());
   }

   /** As above by these settings: none with the hubs switched off (1h.10). */
   public static List<Hub> of(List<RoadLine> lines, RoadOptions opts) {
      List<Hub> out = new ArrayList<>();
      if (!opts.hubs()) {
         return out;
      }

      return find(lines, new int[WHY.length], keepOff);
   }

   /** As above, leaving out those `off` names (1m.37; tests pass their own, not the world's keepOff). */
   public static List<Hub> of(List<RoadLine> lines, RoadOptions opts, java.util.function.Predicate<Hub> off) {
      return opts.hubs() ? find(lines, new int[WHY.length], off) : new ArrayList<>();
   }

   /** The smoke log's reasons, counted over the junctions looked at (WHY's order). */
   public static final String[] WHY = {"junctions", "near another", "a bridge, ford or gate road on it", "steep", "a town's end near", "hubs", "a settlement near"};

   /** How many junctions were looked at and why each was left (WHY), for the smoke log. */
   public static int[] why(List<RoadLine> lines) {
      int[] why = new int[WHY.length];
      find(lines, why, keepOff);
      return why;
   }

   private static List<Hub> find(List<RoadLine> lines, int[] why, java.util.function.Predicate<Hub> off) {
      List<Hub> out = new ArrayList<>();
      for (RoadLine l : lines) {
         if (!major(l) || l.size() < 2 * Profile.HELD + 4) {
            continue;
         }

         for (int e : new int[]{0, l.size() - 1}) {
            double[] met = met(lines, l, l.x[e], l.z[e]);
            if (met == null) {
               continue;
            }

            int x = (int)Math.round(met[3]) - SIZE / 2;
            int z = (int)Math.round(met[4]) - SIZE / 2;
            int y = (int)Math.floor(Math.round(met[2] * 2.0) / 2.0);
            Hub h = new Hub(x, z, y, RoadClass.values()[(int)met[5]]);
            boolean near = false;
            for (Hub o : out) {
               near |= Fast.hypot(o.midX() - h.midX(), o.midZ() - h.midZ()) < APART;
            }

            why[0]++;
            int c = near ? 1 : off.test(h) ? 6 : clear(lines, h);
            why[c == 0 ? 5 : c]++;
            if (c == 0) {
               out.add(h);
            }
         }
      }

      return out;
   }

   /** A royal or a trade road (not a town's gate road). */
   private static boolean major(RoadLine l) {
      return !l.gate && (l.cls == RoadClass.ROYAL || l.cls == RoadClass.TRADE);
   }

   /**
    * The royal or trade road whose middle (not its ends) the point lies on, the greatest: {distance, index, y, x, z,
    * class ordinal} at its nearest point; or null.
    */
   private static double[] met(List<RoadLine> lines, RoadLine l, double x, double z) {
      double[] best = null;
      RoadLine by = null;
      for (RoadLine o : lines) {
         if (o == l || !major(o) || o.size() < 2 * Profile.HELD + 6 || by != null && o.cls.ordinal() >= by.cls.ordinal()) {
            continue;
         }

         double[] near = o.nearest(x, z, RoadChunk.half(o.cls) + 1.5);
         int k = near == null ? -1 : (int)near[1];
         if (k > Profile.HELD + 1 && k < o.size() - Profile.HELD - 2) {
            best = new double[]{near[0], near[1], near[2], near[3], near[4], o.cls.ordinal()};
            by = o;
         }
      }

      return best;
   }

   /** Whether a point lies on another road's middle (a junction's end). */
   private static boolean junction(List<RoadLine> lines, RoadLine l, double x, double z) {
      for (RoadLine o : lines) {
         if (o == l) {
            continue;
         }

         double[] near = o.nearest(x, z, RoadChunk.half(o.cls) + 1.5);
         int k = near == null ? -1 : (int)near[1];
         if (k > Profile.HELD + 1 && k < o.size() - Profile.HELD - 2) {
            return true;
         }
      }

      return false;
   }

   /** Whether the plaza is free: no bridge, ford or gate road on it, its roads level with it, no town's end near. */
   private static int clear(List<RoadLine> lines, Hub h) {
      for (RoadLine o : lines) {
         int n = o.size();
         for (int i = 0; i < n; i++) {
            if (h.on(o.x[i], o.z[i], 2.0)) {
               if (o.gate || Profile.bridged(o.flag[i]) || o.flag[i] == Profile.WATER) {
                  return 2;
               }

               if (Math.abs(o.y[i] - h.y()) > RISE + 0.5) {
                  return 3;
               }
            }
         }

         for (int e : new int[]{0, n - 1}) {
            if (Fast.hypot(o.x[e] - h.midX(), o.z[e] - h.midZ()) < TOWN_END && !junction(lines, o, o.x[e], o.z[e])) {
               return 4;
            }
         }
      }

      return 0;
   }

   /**
    * The hub's signposts and lamps: a signpost at each road's mouth onto the plaza, on the right of the traveller coming
    * in, just past the road's paving, its sign toward the road; a lamp at each corner, its arm over the plaza. None where a
    * road runs (a mouth's post tried on the left then), none under the pavilion.
    */
   static List<RoadFurniture.Piece> pieces(List<RoadLine> lines, Hub h) {
      List<RoadFurniture.Piece> out = new ArrayList<>();
      int[] b = h.plaza();
      for (RoadLine o : lines) {
         if (o.gate) {
            continue;
         }

         for (int i = 1; i < o.size(); i++) {
            boolean was = h.on(o.x[i - 1], o.z[i - 1], 0.0);
            boolean is = h.on(o.x[i], o.z[i], 0.0);
            if (was == is) {
               continue;
            }

            int in = is ? i : i - 1;
            int outer = is ? i - 1 : i;
            double dx = o.x[outer] - o.x[in];
            double dz = o.z[outer] - o.z[in];
            double len = Fast.hypot(dx, dz);
            if (len == 0.0) {
               continue;
            }

            dx /= len;
            dz /= len;
            double off = RoadChunk.half(o.cls) + 1.5;
            for (int side : new int[]{1, -1}) {
               // (The traveller coming in heads -d; their right is (dz, -dx).)
               int px = (int)Math.floor(o.x[in] + side * dz * off - dx);
               int pz = (int)Math.floor(o.z[in] - side * dx * off - dz);
               if (px < b[0] || px > b[2] || pz < b[1] || pz > b[3] || under(h, px, pz) || onRoad(lines, px, pz)) {
                  continue;
               }

               out.add(new RoadFurniture.Piece(RoadFurniture.Kind.SIGNPOST, px, pz, o.x[in], o.z[in], h.y(), arm(o.x[in] - px - 0.5, o.z[in] - pz - 0.5)));
               break;
            }
         }
      }

      // (The corners' lamps, each arm along the plaza's side, turning round it.)
      int[][] corners = {{b[0], b[1], 1}, {b[2], b[1], 2}, {b[2], b[3], 3}, {b[0], b[3], 0}};
      for (int[] c : corners) {
         if (!onRoad(lines, c[0], c[1])) {
            int[] w = RoadFurniture.WAYS[c[2]];
            out.add(new RoadFurniture.Piece(RoadFurniture.Kind.LAMP, c[0], c[1], c[0] + w[0] + 0.5, c[1] + w[1] + 0.5, h.y(), c[2]));
         }
      }

      return out;
   }

   /** Whether column x, z lies under the pavilion or a block round it. */
   static boolean under(Hub h, int x, int z) {
      return x >= h.x() - 1 && x <= h.x() + SIZE && z >= h.z() - 1 && z <= h.z() + SIZE;
   }

   /** Whether a road's paving (and half a block) covers column x, z. */
   private static boolean onRoad(List<RoadLine> lines, int x, int z) {
      for (RoadLine o : lines) {
         if (o.nearest(x + 0.5, z + 0.5, RoadChunk.half(o.cls) + 0.5) != null) {
            return true;
         }
      }

      return false;
   }

   /** The way (0 north to 3 west) nearest to dx, dz. */
   private static int arm(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
   }

   /** The hub whose plaza (or a block round it, `m`) holds column x, z, or null. */
   public static Hub at(List<Hub> hubs, double x, double z, double m) {
      for (Hub h : hubs) {
         if (h.on(x, z, m)) {
            return h;
         }
      }

      return null;
   }

   /** The plaza's paving at column x, z: the road met's, unworn. */
   public static RoadChunk.Top paving(Hub h, com.settlements2.core.world.Style.Climate climate, int x, int z) {
      return RoadChunk.paving(h.cls() == RoadClass.ROYAL ? RoadClass.ROYAL : RoadClass.TRADE, climate, 0.0, x, z, false);
   }
}
