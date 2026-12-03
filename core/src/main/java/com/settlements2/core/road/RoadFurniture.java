/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import java.util.ArrayList;
import java.util.List;

/**
 * Roads step 7 (docs/ROADS.md §7, §11.16; the user's R5 and picks of 2026-11-11): the roads' lamps and milestones.
 * Lamps the whole length of the royal roads, the towns' own T-20 (a dark oak fence post on a stone foot, a fence arm at
 * its top over the road and a lantern hung from it on a chain), every LAMP_APART blocks on alternating sides; milestones
 * (a chiseled stone brick foot, a stone brick wall post and a blank sign) every ROYAL_MILE blocks along royal roads and
 * TRADE_MILE along trade roads, on the right. No names, distances or text yet (the user: "just put everything without
 * names or text for now"). Worked out once from all the roads, as the BEWARE signs are (RoadSigns): each stands off the
 * bridges and clear of every other road, so it stands where it does whichever chunk asks; a chunk is given the pieces
 * whose post stands in it. Since the 36th list's 1h.40 (the rest of R5) lamps too at bridges' ends, across from the
 * welcome boards, by towns' gates on their gate roads, and (`roadside`) by the inns' lanes and the travellers' camps.
 */
public final class RoadFurniture {
   /** What a piece is. */
   public enum Kind {
      LAMP,
      MILESTONE,
      /** A junction's signpost (R18): a spruce post and a blank sign facing the crossing, as the towns' are without way signs. */
      SIGNPOST,
      /** A road's welcome board where it reaches a town (7c, the user's pick "Gate board"). */
      WELCOME,
      /** The 36th list's 1h.40 (the rest of R5): a lamp at a bridge's end, on the right of the traveller going onto it. */
      BRIDGE_LAMP,
      /** 1h.40: a lamp across the road from its welcome board (offered places, as the board's: the first free one built). */
      TOWN_LAMP,
      /** 1h.40: a lamp each side of a town's gate road, past the gate's kept way (offered places, the first free one built). */
      GATE_LAMP,
      /** 1h.40: a lamp each side of a roadside inn's lane where it leaves the road (RoadFurniture.roadside). */
      INN_LAMP,
      /** 1h.40: a lamp by a travellers' camp, on its side of the road (RoadFurniture.roadside). */
      CAMP_LAMP;

      /** Whether it is a lamp (the towns' T-20, RoadFurniture.lamp). */
      public boolean lamp() {
         return this == LAMP || this.ordinal() >= BRIDGE_LAMP.ordinal();
      }

      /** Whether it is one of several places offered for it, a chunk building the first free one (RoadFurniture.chosen). */
      public boolean offered() {
         return this == WELCOME || this == TOWN_LAMP || this == GATE_LAMP;
      }
   }

   /**
    * A piece's post at x, z (on the land there), beside the road's point toX, toZ, whose height is y there; `arm` the way
    * from the post toward the road (0 north, -z; 1 east, +x; 2 south, +z; 3 west, -x): a lamp's arm, a milestone's face.
    * A welcome board: toX, toZ the road's end at the town (it is built only where that end is on the town's ground), `arm`
    * the way its sign faces (toward the traveller coming in), `span` the way from its near post to its far one, away
    * from the road (-1 for the other pieces).
    */
   public record Piece(Kind kind, int x, int z, double toX, double toZ, double y, int arm, int span) {
      public Piece(Kind kind, int x, int z, double toX, double toZ, double y, int arm) {
         this(kind, x, z, toX, toZ, y, arm, -1);
      }
   }

   /**
    * Lamps this many blocks apart along a royal road and a trade road, on alternating sides (the 39th list's 1k.19, the
    * user 2026-11-14: "lamp posts for royal and trade roads every 16 blocks alternating on sides"; R5's 32 on royal roads
    * only before).
    */
   static final double LAMP_APART = 16.0;
   /** Lamps this many blocks apart along a village's and a hamlet's road, sides alternating (the 39th list's 1k.18, the user 2026-11-14: "lamp posts every 32 blocks alternating on sides"). */
   static final double VILLAGE_LAMP_APART = 32.0;
   /** No lamp within this many blocks of another (the 39th list's 1k.31, the user's answer of 2026-11-14: "no another lamppost within 8 block radius"). */
   static final double LAMP_SPACE = 8.0;
   /** No lamp within this many blocks of a hub's plaza but its own (1k.31: "no lamp posts near 16 block of hubs, cos hubs signpost already have lamps"). */
   static final double HUB_DARK = 16.0;
   /** Milestones this many blocks apart along a royal road and a trade road (§7). */
   static final double ROYAL_MILE = 256.0;
   static final double TRADE_MILE = 512.0;
   /** How many points (a block each) a piece may move along its road to stand clear. */
   static final int SHIFT = 8;
   /** A lamp's height over its road (the towns' T-20, ChunkLayout.LAMP_HEIGHT): the arm at the top, the lantern two under. */
   public static final int LAMP_HEIGHT = 5;
   /** The ground under a piece may lie at most this far under the road (the foot built up to the road's height). */
   public static final int MOST_FILL = 3;
   /** Junctions nearer than this to one already furnished are left (two roads joining a road at one place). */
   static final double JUNCTIONS_APART = 24.0;
   /** How far along the road a junction's piece may move to stand clear of the roads meeting there. */
   static final int JUNCTION_SHIFT = 14;
   /** A welcome board this many points in from the road's end at the town (the end of the town's gate road). */
   static final int WELCOME_IN = 6;
   /**
    * Further places for it this many points on, in order: a chunk builds the first whose posts are off the town's
    * ground (the 4096 run's first board stood on its town's ground, the town going on past the road's end).
    */
   static final int[] WELCOME_ON = {0, 10, 20, 32, 48, 64, 96};
   /** Its two posts this many blocks apart (the middle one under the sign). */
   public static final int BOARD = 2;
   /** A junction's lamp is left where another lamp stands this near. */
   static final double LAMP_NEAR = 10.0;
   /** The ways of `arm`, {dx, dz}. */
   static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
   /** A bridge's lamp is looked for this many points on past its ramp's foot at most. */
   static final int BRIDGE_SHIFT = 6;
   /**
    * A gate road's lamps are offered this many points out from its gate end (its last point, GateStretch.WALL_GAP off the
    * wall): the first past the gate's kept way (ChunkLayout.GATE_WAY 14 from the wall, the user's "a pillar in front of"
    * gates of 2026-10-14), further out where the town's ground or its outside buildings stand.
    */
   static final int[] GATE_ON = {16, 22, 30, 40, 52};
   /** An inn's lamps stand this far either side of its lane's line, along the road. */
   static final double INN_FLANK = 6.0;

   private RoadFurniture() {
   }

   /** Every lamp, milestone and junction signpost of these roads (all of them: the other roads keep a piece off themselves). */
   public static List<Piece> of(List<RoadLine> lines) {
      return of(lines, RoadOptions.world());
   }

   /** As above by these settings (1h.10): the kinds switched off left out, the lamps and milestones as far apart as set. */
   public static List<Piece> of(List<RoadLine> lines, RoadOptions opts) {
      List<Piece> out = new ArrayList<>();
      for (RoadLine l : lines) {
         if (l.gate) {
            continue; // (a town's gate road paved as its road, 1h.37: none of its own)
         }

         if (l.cls == RoadClass.ROYAL) {
            along(lines, l, opts.lampApart(), Kind.LAMP, true, out);
            along(lines, l, opts.royalMile(), Kind.MILESTONE, false, out);
         } else if (l.cls == RoadClass.TRADE) {
            along(lines, l, opts.lampApart(), Kind.LAMP, true, out);
            along(lines, l, opts.tradeMile(), Kind.MILESTONE, false, out);
         } else if (l.cls == RoadClass.LANE || l.cls == RoadClass.TRACK) {
            along(lines, l, VILLAGE_LAMP_APART, Kind.LAMP, true, out);
         }
      }

      // (1h.15: the hubs' plazas keep every other piece off them, a junction's signpost and lamp too; their own instead.)
      List<RoadHubs.Hub> hubs = RoadHubs.of(lines, opts);
      junctions(lines, out, hubs);
      welcomes(lines, out);
      bridges(lines, out);
      gates(lines, out);
      out.removeIf(p -> RoadHubs.at(hubs, p.x(), p.z(), p.kind().lamp() ? HUB_DARK : 1.0) != null);
      spaced(out);
      for (RoadHubs.Hub h : hubs) {
         out.addAll(RoadHubs.pieces(lines, h));
      }

      // (1h.10: the kinds switched off, once all are placed, so the others stand where they would.)
      out.removeIf(p -> !opts.keeps(p.kind()));
      return out;
   }

   /**
    * 1h.40 (the user's pick on the road types page, "Build the rest of R5": lamps by settlements' gates, bridges, inns and
    * camps on every road class): at each end of every bridge (its ramps and deck, Profile.bridged) of a royal road, a trade
    * road, a lane or a track, a lamp on the right of the traveller going onto it, just past the ramp's foot (so the two
    * ends' lamps stand on opposite sides). None on the pillagers' tracks (no lamps there, as in their camps: their fire is
    * their light), none where another lamp stands within LAMP_NEAR.
    */
   private static void bridges(List<RoadLine> lines, List<Piece> out) {
      for (RoadLine l : lines) {
         int n = l.size();
         if (l.gate || l.cls == RoadClass.PILLAGER) {
            continue;
         }

         for (int a = 0; a < n; a++) {
            if (!Profile.bridged(l.flag[a])) {
               continue;
            }

            int b = a;
            while (b + 1 < n && Profile.bridged(l.flag[b + 1])) {
               b++;
            }

            // (Onto it at a going along the line: its right is side 1; onto it at b coming back: the line's left.)
            lampOff(lines, l, a - 1, -1, 1, out);
            lampOff(lines, l, b + 1, 1, -1, out);
            a = b;
         }
      }
   }

   /** The first clear lamp beside point k of a line or on `way` from it (up to BRIDGE_SHIFT), unless one is lit near. */
   private static void lampOff(List<RoadLine> lines, RoadLine l, int k, int way, int side, List<Piece> out) {
      for (int s = 0; s <= BRIDGE_SHIFT; s++) {
         Piece p = at(lines, l, k + way * s, side, Kind.BRIDGE_LAMP);
         if (p != null) {
            if (!lit(out, p)) {
               out.add(p);
            }

            return;
         }
      }
   }

   /**
    * Lamps kept LAMP_SPACE apart (1k.31): a lamp built (not one of the places only offered, of which one is built) within
    * it of one before it in the list is left out; the list's order is the lamps' rank (along the roads first).
    */
   static void spaced(List<Piece> pieces) {
      List<Piece> kept = new ArrayList<>();
      pieces.removeIf(p -> {
         if (!p.kind().lamp() || p.kind().offered()) {
            return false;
         }

         for (Piece q : kept) {
            if (Fast.hypot(q.x() - p.x(), q.z() - p.z()) < LAMP_SPACE) {
               return true;
            }
         }

         kept.add(p);
         return false;
      });
   }

   /** Whether a lamp of these pieces stands within LAMP_NEAR of p (not counting the places only offered: most stay unbuilt). */
   static boolean lit(List<Piece> pieces, Piece p) {
      for (Piece q : pieces) {
         if (q.kind().lamp() && !q.kind().offered() && Fast.hypot(q.x() - p.x(), q.z() - p.z()) < LAMP_NEAR) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1h.40: on a town's gate road paved as the road that joins it (RoadLine.gate, GateStretch), a lamp each side, offered
    * GATE_ON points out from its gate end; a chunk builds each side's first place off the town's ground (chosen). Its
    * road point toX, toZ is the gate end (the key of its places), `span` the side (1 right of the way out, 3 left).
    */
   private static void gates(List<RoadLine> lines, List<Piece> out) {
      for (RoadLine l : lines) {
         int n = l.size();
         if (!l.gate) {
            continue;
         }

         for (int side : new int[]{1, -1}) {
            for (int on : GATE_ON) {
               for (int s = 0; s <= 3; s++) {
                  // (The line runs from the joining road's end to the gate: out from the gate is down its points.)
                  Piece p = at(lines, l, n - 1 - on - s, side, Kind.GATE_LAMP);
                  if (p != null) {
                     out.add(new Piece(Kind.GATE_LAMP, p.x(), p.z(), l.x[n - 1], l.z[n - 1], p.y(), p.arm(), side == 1 ? 1 : 3));
                     break;
                  }
               }
            }
         }
      }
   }

   /**
    * 1h.40: the lamps of the roadside inns and the travellers' camps (Waystations, worked out once the roads are kept):
    * a lamp each side of an inn's lane where it leaves its royal road (INN_FLANK along the road from the lane's line, on
    * the inn's side), and one by each camp, on its side of its trade road, by the camp's middle. None where a lamp of
    * `pieces` (the roads' own, RoadFurniture.of) or another of these stands within LAMP_NEAR.
    */
   public static List<Piece> roadside(List<RoadLine> lines, List<Piece> pieces, List<Waystations.Site> inns, List<Waystations.Camp> camps) {
      return roadside(lines, pieces, inns, camps, RoadOptions.world());
   }

   /** As above by these settings: none with the lamps switched off (1h.10). */
   public static List<Piece> roadside(List<RoadLine> lines, List<Piece> pieces, List<Waystations.Site> inns, List<Waystations.Camp> camps, RoadOptions opts) {
      if (!opts.lamps()) {
         return new ArrayList<>();
      }

      List<Piece> all = new ArrayList<>(pieces);
      List<Piece> out = new ArrayList<>();
      for (Waystations.Site s : inns) {
         double[] foot = s.at(0.0, -s.back());
         double[] in = s.at(0.0, 10.0);
         for (double f : new double[]{INN_FLANK, -INN_FLANK}) {
            double[] to = s.at(f, -s.back());
            Piece p = beside(lines, RoadClass.ROYAL, to[0], to[1], in[0], in[1], Kind.INN_LAMP, f > 0.0 ? 1 : -1, s, foot);
            if (p != null && !lit(all, p)) {
               all.add(p);
               out.add(p);
            }
         }
      }

      out.removeIf(p -> beforeCamp(p, camps));
      all.removeIf(p -> beforeCamp(p, camps));
      for (Waystations.Camp c : camps) {
         int[] away = Waystations.away(c.way());
         int[] along = {away[1], -away[0]};
         // (By its far end, past its front, not before its middle: the 39th list's 1k.32, "no lamp post should generate right
         // in front of the raodside camp".)
         double half = com.settlements2.core.world.Camps.CAMP_ALONG - 1 + Waystations.Camp.CLEAR + 2.0;
         double mx = c.x() + along[0] * half + 0.5;
         double mz = c.z() + along[1] * half + 0.5;
         // (A few blocks in from its road-side edge: the side of the road it lies on.)
         Piece p = beside(lines, RoadClass.TRADE, mx, mz, mx + away[0] * 4.0, mz + away[1] * 4.0, Kind.CAMP_LAMP, 0, null, null);
         if (p != null && !lit(all, p) && !beforeCamp(p, camps)) {
            all.add(p);
            out.add(p);
         }
      }

      return out;
   }

   /** Whether p is a lamp on a travellers' camp or right before it (1k.32: none there). */
   public static boolean beforeCamp(Piece p, List<Waystations.Camp> camps) {
      if (!p.kind().lamp()) {
         return false;
      }

      for (Waystations.Camp c : camps) {
         if (c.fronts(p.x(), p.z())) {
            return true;
         }
      }

      return false;
   }

   /**
    * A lamp of `kind` beside the road of class `cls` nearest (x, z), on the side of it where (sx, sz) lies, moved along
    * the road until clear (an inn's away from its lane only, `away` the way along the lane's frame, and never on the
    * lane: more than its half and a block from the lane's line `foot`); null where no such road is near or no place clear.
    */
   private static Piece beside(List<RoadLine> lines, RoadClass cls, double x, double z, double sx, double sz, Kind kind, int away, Waystations.Site inn,
      double[] foot) {
      RoadLine l = null;
      double[] near = null;
      for (RoadLine o : lines) {
         if (o.cls != cls || o.gate) {
            continue;
         }

         double[] q = o.nearest(x, z, RoadChunk.half(cls) + RoadChunk.verge(cls) + 12.0);
         if (q != null && (near == null || q[0] < near[0])) {
            l = o;
            near = q;
         }
      }

      if (l == null) {
         return null;
      }

      int k = (int)near[1];
      int k1 = Math.min(l.size() - 1, k + 1);
      int k0 = Math.max(0, k1 - 2);
      double tx = l.x[k1] - l.x[k0];
      double tz = l.z[k1] - l.z[k0];
      // (Right of a way (tx, tz) is (-tz, tx).)
      int side = (sx - near[3]) * -tz + (sz - near[4]) * tx >= 0.0 ? 1 : -1;
      for (int s = 0; s <= JUNCTION_SHIFT; s++) {
         for (int sign : s == 0 ? new int[]{1} : new int[]{1, -1}) {
            Piece p = at(lines, l, k + s * sign, side, kind);
            if (p == null) {
               continue;
            }

            if (inn != null) {
               double[] u = inn.frame(p.x() + 0.5, p.z() + 0.5);
               double[] u0 = inn.frame(foot[0], foot[1]);
               if (Math.abs(u[0] - u0[0]) <= Waystations.LANE_HALF + 1.0 || Math.signum(u[0] - u0[0]) != away) {
                  continue;
               }
            }

            return p;
         }
      }

      return null;
   }

   /**
    * Step 7c (the user's pick "Gate board"): at each road's end that is not on another road (a junction, or where a merged
    * road bends off it), WELCOME_IN points in, on the right of the traveller coming in, past the verge: a board of two
    * posts BOARD apart, the far one away from the road, its sign facing the traveller. One per JUNCTIONS_APART (the
    * roads meeting at a town's gate road end). The ends at a town are told apart only where a chunk is built, by the
    * town's ground under the end (a road's end at a shore, wide water's, is on none).
    */
   private static void welcomes(List<RoadLine> lines, List<Piece> out) {
      List<double[]> done = new ArrayList<>();
      for (RoadLine l : lines) {
         int n = l.size();
         if (l.gate || l.cls == RoadClass.PILLAGER || n < 2 * (WELCOME_IN + SHIFT) + 2) {
            continue;
         }

         for (int e : new int[]{0, n - 1}) {
            double ex = l.x[e];
            double ez = l.z[e];
            boolean seen = false;
            for (double[] d : done) {
               seen |= Fast.hypot(d[0] - ex, d[1] - ez) < JUNCTIONS_APART;
            }

            if (seen || onMiddle(lines, l, ex, ez, RoadMerge.CLOSE + 2.0)) {
               continue;
            }

            // (The traveller comes in toward the end: along the line's way to the last point, against it to the first.)
            int in = e == 0 ? 1 : -1;
            int side = e == 0 ? -1 : 1;
            boolean any = false;
            for (int on : WELCOME_ON) {
               for (int s = 0; s <= SHIFT; s++) {
                  int k = e + in * (WELCOME_IN + on + s);
                  if (k < 1 || k > n - 2 || Math.abs(k - e) > n / 2) {
                     break;
                  }

                  Piece near = at(lines, l, k, side, Kind.WELCOME);
                  Piece board = near == null ? null : board(lines, l, near, k, -in);
                  if (board != null) {
                     out.add(new Piece(Kind.WELCOME, board.x(), board.z(), ex, ez, board.y(), board.arm(), board.span()));
                     any = true;
                     break;
                  }
               }
            }

            if (any) {
               done.add(new double[]{ex, ez});
               // (1h.40: a lamp across the road from the board, offered at the same places in turn; the first free one built.)
               for (int on : WELCOME_ON) {
                  for (int s = 0; s <= SHIFT; s++) {
                     int k = e + in * (WELCOME_IN + on + s);
                     if (k < 1 || k > n - 2 || Math.abs(k - e) > n / 2) {
                        break;
                     }

                     Piece lamp = at(lines, l, k, -side, Kind.TOWN_LAMP);
                     if (lamp != null) {
                        out.add(new Piece(Kind.TOWN_LAMP, lamp.x(), lamp.z(), ex, ez, lamp.y(), lamp.arm()));
                        break;
                     }
                  }
               }
            }
         }
      }
   }

   /**
    * The board standing at `near` (its near post) beside point k of a line, the traveller going `way` (+1 along the
    * line's points, -1 against): its sign facing them (the axis nearest), its far posts away from the road along the
    * other axis; null where those posts are not clear of every road.
    */
   private static Piece board(List<RoadLine> lines, RoadLine l, Piece near, int k, int way) {
      double fx = -(l.x[k + 1] - l.x[k - 1]) * way;
      double fz = -(l.z[k + 1] - l.z[k - 1]) * way;
      int face = Math.abs(fx) >= Math.abs(fz) ? fx >= 0.0 ? 1 : 3 : fz >= 0.0 ? 2 : 0;
      // (Across the facing, the way that leads off the road.)
      int span = (face + 1) % 4;
      double ox = near.x() + 0.5 - near.toX();
      double oz = near.z() + 0.5 - near.toZ();
      if (WAYS[span][0] * ox + WAYS[span][1] * oz < 0.0) {
         span = (face + 3) % 4;
      }

      for (int b = 1; b <= BOARD; b++) {
         double px = near.x() + WAYS[span][0] * b + 0.5;
         double pz = near.z() + WAYS[span][1] * b + 0.5;
         for (RoadLine o : lines) {
            double reach = o == l ? RoadChunk.half(l.cls) + RoadChunk.verge(l.cls) + 0.5 : RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5;
            if (o.nearest(px, pz, reach) != null) {
               return null;
            }
         }
      }

      return new Piece(Kind.WELCOME, near.x(), near.z(), near.toX(), near.toZ(), near.y(), face, span);
   }

   /** Whether a point lies within r of another road's middle (not its ends): a junction, a merged road's bend. */
   private static boolean onMiddle(List<RoadLine> lines, RoadLine l, double x, double z, double r) {
      for (RoadLine o : lines) {
         if (o == l) {
            continue;
         }

         double[] near = o.nearest(x, z, r);
         int k = near == null ? -1 : (int)near[1];
         if (k > Profile.HELD + 1 && k < o.size() - Profile.HELD - 2) {
            return true;
         }
      }

      return false;
   }

   /**
    * Step 7b (R18, "a lantern post and a signpost"): where a road ends on another road's middle (a lane's or a track's
    * T-junction, a merged road bending out), a signpost in the corner on the side the road comes in from, moved along the
    * road met until clear of both, and the towns' lamp across the road from it. Not where a pillagers' track joins (its
    * BEWARE sign is its post); one junction in JUNCTIONS_APART.
    */
   private static void junctions(List<RoadLine> lines, List<Piece> out, List<RoadHubs.Hub> hubs) {
      List<double[]> done = new ArrayList<>();
      for (RoadLine l : lines) {
         if (l.gate || l.cls == RoadClass.PILLAGER || l.size() < 2 * Profile.HELD + 4) {
            continue;
         }

         for (int e : new int[]{0, l.size() - 1}) {
            double ex = l.x[e];
            double ez = l.z[e];
            // The road met: the greatest whose middle (not its ends) this end lies on.
            RoadLine met = null;
            int at = -1;
            for (RoadLine o : lines) {
               if (o == l || o.size() < 2 * Profile.HELD + 6 || met != null && o.cls.ordinal() >= met.cls.ordinal()) {
                  continue;
               }

               double[] near = o.nearest(ex, ez, RoadChunk.half(o.cls) + 1.5);
               int k = near == null ? -1 : (int)near[1];
               if (k > Profile.HELD + 1 && k < o.size() - Profile.HELD - 2) {
                  met = o;
                  at = k;
               }
            }

            boolean seen = false;
            for (double[] d : done) {
               seen |= Fast.hypot(d[0] - ex, d[1] - ez) < JUNCTIONS_APART;
            }

            if (met == null || seen || RoadHubs.at(hubs, ex, ez, RoadHubs.APRON) != null) {
               continue;
            }

            done.add(new double[]{ex, ez});
            // (The side of the road met the joining road comes from: a point of it a few blocks back from the end.)
            int back = e == 0 ? Math.min(l.size() - 1, 6) : Math.max(0, l.size() - 7);
            double tx = met.x[at + 1] - met.x[at - 1];
            double tz = met.z[at + 1] - met.z[at - 1];
            int side = (l.x[back] - met.x[at]) * -tz + (l.z[back] - met.z[at]) * tx >= 0.0 ? 1 : -1;
            Piece post = near(lines, met, at, side, Kind.SIGNPOST);
            if (post != null) {
               out.add(new Piece(Kind.SIGNPOST, post.x(), post.z(), met.x[at], met.z[at], post.y(), post.arm()));
            }

            Piece lamp = near(lines, met, at, -side, Kind.LAMP);
            boolean lit = false;
            for (Piece p : out) {
               lit |= lamp != null && p.kind() == Kind.LAMP && Fast.hypot(p.x() - lamp.x(), p.z() - lamp.z()) < LAMP_NEAR;
            }

            if (lamp != null && !lit) {
               out.add(lamp);
            }
         }
      }
   }

   /** The first clear place for a piece beside point k of a road, or on along it either way up to JUNCTION_SHIFT; or null. */
   private static Piece near(List<RoadLine> lines, RoadLine l, int k, int side, Kind kind) {
      for (int s = 0; s <= JUNCTION_SHIFT; s++) {
         for (int sign : s == 0 ? new int[]{1} : new int[]{1, -1}) {
            Piece p = at(lines, l, k + s * sign, side, kind);
            if (p != null) {
               return p;
            }
         }
      }

      return null;
   }

   /**
    * The places offered for the same welcome board as `p` (the same road end), nearest the end first: a chunk builds the
    * first whose posts are free (`free`), worked out from the towns' plans alone so that every chunk chooses alike. So
    * too a town's lamp across from it, and each side's lamp of a gate road (the same gate end and side, `span`).
    */
   public static boolean chosen(List<Piece> pieces, Piece p, java.util.function.Predicate<Piece> free) {
      for (Piece q : pieces) {
         if (q.kind() == p.kind() && q.toX() == p.toX() && q.toZ() == p.toZ() && (p.kind() == Kind.WELCOME || q.span() == p.span()) && free.test(q)) {
            return q.equals(p);
         }
      }

      return false;
   }

   /** Those of these pieces whose posts stand in chunk cx, cz. */
   public static List<Piece> in(List<Piece> pieces, int cx, int cz) {
      List<Piece> out = new ArrayList<>();
      for (Piece p : pieces) {
         if (Math.floorDiv(p.x(), 16) == cx && Math.floorDiv(p.z(), 16) == cz) {
            out.add(p);
         }
      }

      return out;
   }

   /**
    * Pieces every `apart` blocks along a line, the first half that in (the line's ends are at towns and junctions); on
    * alternating sides or all on the right of the line's way; each moved on up to SHIFT points to stand clear.
    */
   private static void along(List<RoadLine> lines, RoadLine l, double apart, Kind kind, boolean alternate, List<Piece> out) {
      int n = l.size();
      double next = apart / 2.0;
      double run = 0.0;
      int count = 0;
      for (int k = 1; k < n - 1; k++) {
         run += Fast.hypot(l.x[k] - l.x[k - 1], l.z[k] - l.z[k - 1]);
         if (run < next) {
            continue;
         }

         next += apart;
         int side = alternate && count++ % 2 == 1 ? -1 : 1;
         for (int s = 0; s <= SHIFT && k + s < n - 1; s++) {
            Piece p = at(lines, l, k + s, side, kind);
            if (p != null) {
               out.add(p);
               break;
            }
         }
      }
   }

   /**
    * The piece at point k of a line, on its right (side 1) or left (-1) of the line's way, just off the paving (a lamp)
    * or past the verge (a milestone); null where it is not clear to stand: on or by a bridge, on this road's paving or
    * near another road.
    */
   static Piece at(List<RoadLine> lines, RoadLine l, int k, int side, Kind kind) {
      int n = l.size();
      if (k < 1 || k > n - 2 || Profile.bridged(l.flag[k - 1]) || Profile.bridged(l.flag[k]) || Profile.bridged(l.flag[k + 1])) {
         return null;
      }

      double tx = l.x[k + 1] - l.x[k - 1];
      double tz = l.z[k + 1] - l.z[k - 1];
      double t = Fast.hypot(tx, tz);
      if (t < 1e-9) {
         return null;
      }

      // (Right of a way (fx, fz) is (-fz, fx).)
      double half = RoadChunk.half(l.cls);
      double off = kind.lamp() ? half + 1.0 : half + RoadChunk.verge(l.cls) + 1.0;
      // (A road's lamp stands just off its paving, its arm over the edge; a milestone or a signpost past the verge.)
      int x = (int)Math.floor(l.x[k] - tz / t * off * side);
      int z = (int)Math.floor(l.z[k] + tx / t * off * side);
      double px = x + 0.5;
      double pz = z + 0.5;
      // (Its own road's paving: a lamp's post just off a 2-wide track whose middle is on a block's edge stands 1.5 from it,
      // the paving 1 each side: 1h.40's bridge lamps, so not half + 0.5.)
      for (RoadLine o : lines) {
         double reach = o == l ? half + 0.4 : RoadChunk.half(o.cls) + RoadChunk.verge(o.cls) + 1.5;
         if (o.nearest(px, pz, reach) != null) {
            return null;
         }
      }

      // (Off this road's bridges' ramps nearby too: a ramp stands high over the land beside it.)
      double[] own = l.nearest(px, pz, off + 2.0);
      if (own == null || Profile.bridged(l.flag[(int)own[1]])) {
         return null;
      }

      double dx = own[3] - px;
      double dz = own[4] - pz;
      int arm = Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
      return new Piece(kind, x, z, own[3], own[4], own[2], arm);
   }

   /**
    * The level a piece stands on: the higher of its ground and the road's top block beside it, a block more where the
    * road has a half step (a slab) there, so the lamp's lantern hangs as high over the walker as in town; -1 where the
    * ground lies more than MOST_FILL under the road (an embankment: no piece).
    */
   public static int floor(Piece p, int ground) {
      int road = (int)Math.floor(p.y());
      if (ground < road - MOST_FILL) {
         return -1;
      }

      return Math.max(ground, road) + (p.y() - road >= 0.5 ? 1 : 0);
   }

   /**
    * A lamp's blocks standing on `floor` over its ground (Settlements 2's palette makes them): the foot built up from the
    * ground to the floor, the T-20 post (a stone foot, three fence pillars and a cap at LAMP_HEIGHT), the arm a block
    * toward the road at the cap's height, its chain and the lantern under it.
    */
   public static List<ChunkWork.Block> lamp(Piece p, int ground, int floor) {
      List<ChunkWork.Block> out = new ArrayList<>();
      for (int y = ground + 1; y <= floor; y++) {
         out.add(new ChunkWork.Block(p.x(), y, p.z(), Material.LAMP_FOOT));
      }

      out.add(new ChunkWork.Block(p.x(), floor + 1, p.z(), Material.LAMP_FOOT));
      for (int k = 2; k <= LAMP_HEIGHT; k++) {
         out.add(new ChunkWork.Block(p.x(), floor + k, p.z(), k == LAMP_HEIGHT ? Material.LAMP_CAP : Material.LAMP_PILLAR));
      }

      int ax = p.x() + WAYS[p.arm()][0];
      int az = p.z() + WAYS[p.arm()][1];
      out.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT, az, Material.LAMP_POST));
      out.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT - 1, az, Material.CHAIN));
      out.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT - 2, az, Material.LANTERN_HANGING));
      return out;
   }
}
