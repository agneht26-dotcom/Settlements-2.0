/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.Territory;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;

/**
 * Ships moored by a settlement's docks (the user's 29th list, 1a.5: "reuse pillager ships to make ships near docks and
 * ports"; the picks of 2026-11-06 and 2026-11-07, docs/picks/core-2026-11-07-ships.json): Gemini's sloop, brigantine and
 * galleon templates, by the town's size (a market town the sloop, a town a brigantine or sloop, a city brigantines, a
 * capital a galleon first), their pirate flags and loot made the town's when built (the neoforge side, `TOWN`). Each lies
 * beside one of its docks, its length along the dock's way out and its bow to the sea, or straight off the dock's head,
 * clear of every dock, quay, finger pier and bridge, on water deep enough for its hull the whole way; a dock running more
 * than about 20 degrees off the world's axes gets none (the templates turn by quarter turns only). Villages and hamlets
 * get boats instead (ChunkLayout.docks).
 */
public final class Ships {
   /** A ship's template kind, its box's lowest corner, its water line's y less its ground layer, its quarter turns, its box. */
   public record Ship(String kind, int x, int y, int z, int turns, int w, int d) {
   }

   /** Marks a template id as a ship by a villagers' town: its flags and loot the town's, its hold pumped dry. */
   public static final String TOWN = "#ship";
   /** Marks a template id as a pirates' ship: its hold pumped dry only. */
   public static final String PIRATE = "#pirate";
   /** The ships' kinds, smallest first. */
   static final String SLOOP = "pirate_sloop";
   static final String BRIGANTINE = "pirate_brigantine";
   static final String GALLEON = "pirate_galleon";
   /** How far off the world's axes (the tangent) a dock may run and still have a ship beside it. */
   static final double SKEW = 0.364;
   /** Blocks kept clear either side of a dock's deck and its head, and of its quay and finger piers near the shore. */
   static final double DOCK_CLEAR = 8.0;
   static final double QUAY_CLEAR = 15.0;
   /** Blocks kept clear of a bridge's deck either side, and between two ships. */
   static final double BRIDGE_CLEAR = 8.0;
   static final int SHIP_GAP = 4;
   /** How far past a dock's head (blocks) a ship's stern may lie, and how far out to the side its hull's near edge. */
   static final int PAST_HEAD = 24;
   static final int SIDE_FAR = 16;

   private Ships() {
   }

   /** Whether `kind` is a ship with a hull (not a wharf piece or boat): the sloop, brigantine or galleon. */
   static boolean hull(String kind) {
      return SLOOP.equals(kind) || BRIGANTINE.equals(kind) || GALLEON.equals(kind);
   }

   /** The kinds a tier's ships are, the first ship's first; empty where the tier gets none. */
   static List<String> kinds(String tier) {
      return switch (tier) {
         case "market_town" -> List.of(SLOOP);
         case "town" -> List.of(BRIGANTINE, SLOOP);
         case "city" -> List.of(BRIGANTINE, BRIGANTINE, SLOOP);
         case "capital" -> List.of(GALLEON, BRIGANTINE, BRIGANTINE, SLOOP);
         default -> List.of();
      };
   }

   /** The ships by `walls`' docks (the main dock's first), at most one a dock and as many as the tier's kinds. */
   static List<Ship> plan(CityPlan plan, WallLayout walls, StreetLayout streets, TerrainSource terrain, int[] bounds, Territory owns) {
      if ("cove".equals(plan.tier())) {
         return cove(plan, terrain, bounds, owns);
      }

      List<String> kinds = kinds(plan.tier());
      List<Ship> ships = new ArrayList<>();
      if (kinds.isEmpty() || walls.docks.isEmpty()) {
         return ships;
      }

      List<WallLayout.Dock> docks = new ArrayList<>(walls.docks);
      // (A finger quay's ships lie in its slips (DockSlips, inSlips); the others keep off its house and wings.)
      int[] keep = null;
      List<String> rest = kinds;
      WallLayout.Dock fd = null;
      if (walls.finger != null) {
         fd = walls.docks.get(walls.finger.dock());
         keep = walls.finger.box(fd);
         docks.remove(fd);
         rest = new ArrayList<>();
         ships.addAll(inSlips(kinds, walls.finger, fd, walls, terrain, rest));
         // (No slip deep enough for a ship, on Free TerraForged's shallow shelf: the biggest ship anchors out past the quay
         // where the water is deep, its slips the rowing boats' (1m.45, the user's pick of 2026-11-20, "Boats in shallow
         // slips").)
         if (ships.isEmpty() && !rest.isEmpty()) {
            Ship out = anchorOut(rest.get(0), fd, keep, ships, terrain, bounds, owns);
            if (out != null) {
               ships.add(out);
               rest.remove(0);
            }
         }
      }

      docks.sort((a, b) -> Boolean.compare(b.main(), a.main()));
      // (Last the finger quay's own dock for a kind its slips had no room for, off its house and wings: a town whose only
      // dock it is, its wings cut short by the wall, kept no ship.)
      if (fd != null) {
         docks.add(fd);
      }

      int done = 0;
      for (WallLayout.Dock dock : docks) {
         if (done >= rest.size()) {
            break;
         }

         // (The tier's next kind, else a smaller one where it has no room.)
         int from = done;
         for (int k = from; k < rest.size(); k++) {
            Ship s = beside(dock, rest.get(k), walls.docks, streets.bridges, ships, terrain, bounds, keep);
            if (s != null) {
               ships.add(s);
               done++;
               break;
            }
         }
      }

      return ships;
   }

   /** A cove's ships after the first, at sea, by its place: two or three. */
   static final String[] COVE_SEA = {GALLEON, SLOOP, BRIGANTINE};
   /** How far out (blocks from its pieces on the water) its ships lie: the first from COVE_NEAR, the rest from COVE_OUT, to COVE_FAR. */
   static final int COVE_NEAR = 12;
   static final int COVE_OUT = 40;
   static final int COVE_FAR = 110;
   /** Blocks kept between a cove's ship and its pieces on the shore and water (pier, boardwalk, wreck, ...). */
   static final double COVE_CLEAR = 4.0;

   /**
    * A pirates' cove's ships (the user's 29th list, 1a.47, "put 1 ship near shore and put several ship on the ocean"; the
    * pick "2 to 3"): a brigantine (else a sloop) lying nearest the shore, toward the cove's pieces on the water, then two
    * or three more anchored out at sea, mixed sizes, each its bow out to sea, on water deep enough, clear of the cove's
    * pieces and of one another (SHIP_GAP and more), and on the cove's own land (`owns`, its territory in the atlas; null:
    * all): the world builds a chunk only for the settlements whose territory holds it, so a ship past it went unbuilt or
    * was cut (LIST-34 1f.27). Pirate ships as Gemini made them (Ships.PIRATE).
    */
   private static List<Ship> cove(CityPlan plan, TerrainSource terrain, int[] bounds, Territory owns) {
      List<Ship> ships = new ArrayList<>();
      double sx = 0.0;
      double sz = 0.0;
      int wet = 0;
      List<double[]> pieces = new ArrayList<>();
      for (CityPlan.Plot q : plan.plots()) {
         if (q.outline() != null && q.outline().size() >= 3) {
            pieces.add(Shapes.box(q.outline()));
         }

         if (Camps.COVE_WATER.contains(q.use()) && q.footprint() != null) {
            double[] box = Shapes.box(q.footprint());
            sx += (box[0] + box[2]) / 2.0;
            sz += (box[1] + box[3]) / 2.0;
            wet++;
         }
      }

      // (From the pieces on the water, out away from the cove's middle (its shacks inland).)
      if (wet == 0) {
         return ships;
      }

      double ox = sx / wet;
      double oz = sz / wet;
      double away = Fast.hypot(ox - plan.centreX(), oz - plan.centreZ());
      if (away == 0.0) {
         return ships;
      }

      double heading = Math.atan2(oz - plan.centreZ(), ox - plan.centreX());
      // (Out at sea, past the land the cove uses: BuildPlan grows its bounds over its ships.)
      int[] sea = {bounds[0] - COVE_FAR - 64, bounds[1] - COVE_FAR - 64, bounds[2] + COVE_FAR + 64, bounds[3] + COVE_FAR + 64};
      int many = 2 + (int)Math.floorMod((long)Math.floor(plan.centreX()) * 31L + (long)Math.floor(plan.centreZ()) * 17L, 2L);
      List<String> kinds = new ArrayList<>();
      kinds.add(BRIGANTINE);
      for (int i = 0; i < many; i++) {
         kinds.add(COVE_SEA[i]);
      }

      for (int k = 0; k < kinds.size(); k++) {
         Ship s = null;
         for (int r = k == 0 ? COVE_NEAR : COVE_OUT; s == null && r <= COVE_FAR; r += 6) {
            for (int turn = 0; s == null && turn <= 6; turn++) {
               double a = heading + (turn % 2 == 0 ? 1 : -1) * ((turn + 1) / 2) * Math.toRadians(15.0);
               for (String kind : k == 0 ? List.of(BRIGANTINE, SLOOP) : List.of(kinds.get(k), SLOOP)) {
                  s = s != null ? s : anchored(kind, ox + Math.cos(a) * r, oz + Math.sin(a) * r, Math.cos(a), Math.sin(a), pieces, ships, terrain, sea, owns);
               }
            }
         }

         if (s == null) {
            break;
         }

         ships.add(s);
      }

      wharf(ox, oz, heading, pieces, ships, terrain, sea, owns);
      return ships;
   }

   /** Gemini's wharf pieces (ground layer at the water line: their posts in it, their deck a block over it). */
   static final String WHARF = "pirate_wharf_straight";
   static final String WHARF_HEAD = "pirate_wharf_t_junction";
   static final String WHARF_CRANE = "pirate_wharf_crane_pier";
   /**
    * The plank walk from a wharf's land end back to the beach (LIST-34 1f.28, "docks are not connected to shore at all"):
    * no template (ChunkLayout.wharfWalk lays it); its y is the deck's, its box the rows from the wharf back to the first
    * dry one.
    */
   public static final String WHARF_WALK = "pirate_wharf_walk";
   /** How far back (blocks) from a wharf's land end the beach is looked for. */
   static final int WALK_MAX = 32;
   /** Rows the walk runs on past the first dry one (the world's shore may lie a little off the plan's; laid only where the beach is low). */
   static final int WALK_ONTO = 3;
   /** A wharf straight's deck over its ground layer (the water line). */
   static final int WHARF_DECK = 2;
   /** How far along the shore (blocks either way of the cove's pieces on the water) a wharf's root is looked for. */
   static final int WHARF_ALONG = 60;
   /** How far back toward the land (blocks) from the cove's pieces on the water its shore is looked for. */
   static final int WHARF_BACK = 120;

   /**
    * A cove's wharf (the pick "Yes, all of them", 1a.47): from the shore out to sea along the cove's way out (snapped to
    * the axes), two straight pieces end to end and a T head, the crane pier beside the first; rooted where the land meets
    * the water, along the shore either side of the cove's pieces on the water, nearest first, clear of them and of its
    * ships. Set as `ships` are (no ground work; Ships.PIRATE). None where no root holds it all.
    */
   private static void wharf(double ox, double oz, double heading, List<double[]> pieces, List<Ship> ships, TerrainSource terrain, int[] sea, Territory owns) {
      double dx = Math.cos(heading);
      double dz = Math.sin(heading);
      boolean alongX = Math.abs(dx) >= Math.abs(dz);
      int ax = alongX ? (int)Math.signum(dx) : 0;
      int az = alongX ? 0 : (int)Math.signum(dz);
      for (int off = 0; off <= WHARF_ALONG; off += 4) {
         for (int sign : off == 0 ? new int[]{1} : new int[]{1, -1}) {
            // (Along the shore: across the way out; then out to the first water a block deep, for the posts.)
            double rx = ox - az * off * sign;
            double rz = oz + ax * off * sign;
            for (int back = -WHARF_BACK; back <= 30; back++) {
               double qx = rx + ax * back;
               double qz = rz + az * back;
               if (terrain.waterDepth(qx, qz) >= 1.0 && terrain.waterDepth(qx - ax, qz - az) < 1.0) {
                  List<Ship> laid = lay(qx, qz, ax, az, pieces, ships, terrain, sea, owns);
                  if (laid != null) {
                     ships.addAll(laid);
                     return;
                  }

                  break;
               }
            }
         }
      }
   }

   /** The wharf's pieces from its root (qx, qz) out along (ax, az), or null where one has no berth. */
   private static List<Ship> lay(double qx, double qz, int ax, int az, List<double[]> pieces, List<Ship> ships, TerrainSource terrain, int[] sea,
      Territory owns) {
      List<Ship> laid = new ArrayList<>();
      int turns = az > 0 ? 0 : ax < 0 ? 1 : az < 0 ? 2 : 3;
      double reach = 0.0;
      for (String kind : new String[]{WHARF, WHARF, WHARF_HEAD}) {
         Prebuilt.Entry e = Prebuilt.of(kind, Style.Climate.TEMPERATE).get(0);
         int len = e.sz();
         double mid = reach + len / 2.0;
         Ship s = piece(kind, e, qx + ax * mid, qz + az * mid, turns, pieces, ships, laid, terrain, sea, owns);
         if (s == null) {
            return null;
         }

         laid.add(s);
         reach += len;
      }

      // (The crane pier beside the first straight, either side.)
      Prebuilt.Entry c = Prebuilt.of(WHARF_CRANE, Style.Climate.TEMPERATE).get(0);
      Prebuilt.Entry st = Prebuilt.of(WHARF, Style.Climate.TEMPERATE).get(0);
      for (int side : new int[]{1, -1}) {
         double lat = side * (st.sx() / 2.0 + c.sx() / 2.0);
         double mid = c.sz() / 2.0;
         Ship s = piece(WHARF_CRANE, c, qx + ax * mid - az * lat, qz + az * mid + ax * lat, turns, pieces, ships, laid, terrain, sea, owns);
         if (s != null) {
            laid.add(s);
            break;
         }
      }

      Ship walk = walk(laid.get(0), ax, az, terrain);
      if (walk != null) {
         laid.add(walk);
      }

      return laid;
   }

   /**
    * The walk from wharf piece `root`'s land end (it runs out along (ax, az)) back over the water to the first dry row,
    * that row and WALK_ONTO more, as wide as the piece; null where no dry row is within WALK_MAX.
    */
   static Ship walk(Ship root, int ax, int az, TerrainSource terrain) {
      // (The row just behind the piece, and its middle across.)
      int ex = ax > 0 ? root.x() - 1 : ax < 0 ? root.x() + root.w() : 0;
      int ez = az > 0 ? root.z() - 1 : az < 0 ? root.z() + root.d() : 0;
      double mx = root.x() + root.w() / 2.0;
      double mz = root.z() + root.d() / 2.0;
      for (int n = 1; n <= WALK_MAX; n++) {
         int rx = ex - ax * (n - 1);
         int rz = ez - az * (n - 1);
         double cx = ax != 0 ? rx + 0.5 : mx;
         double cz = az != 0 ? rz + 0.5 : mz;
         if (terrain.waterDepth(cx, cz) <= 0.0) {
            int y = root.y() + WHARF_DECK;
            n += WALK_ONTO;
            rx -= ax * WALK_ONTO;
            rz -= az * WALK_ONTO;
            if (ax != 0) {
               return new Ship(WHARF_WALK, Math.min(rx, ex), y, root.z(), root.turns(), n, root.d());
            }

            return new Ship(WHARF_WALK, root.x(), y, Math.min(rz, ez), root.turns(), root.w(), n);
         }
      }

      return null;
   }

   /** One wharf piece with its middle at (cx, cz), or null: over water (its posts' depth), clear of the cove and its ships. */
   private static Ship piece(String kind, Prebuilt.Entry e, double cx, double cz, int turns, List<double[]> pieces, List<Ship> ships, List<Ship> laid,
      TerrainSource terrain, int[] sea, Territory owns) {
      int w = turns % 2 == 0 ? e.sx() : e.sz();
      int d = turns % 2 == 0 ? e.sz() : e.sx();
      int x0 = (int)Math.round(cx - w / 2.0);
      int z0 = (int)Math.round(cz - d / 2.0);
      if (!owned(owns, x0, z0, w, d)) {
         return null;
      }

      for (double[] q : pieces) {
         if (x0 < q[2] + 2.0 && q[0] - 2.0 < x0 + w && z0 < q[3] + 2.0 && q[1] - 2.0 < z0 + d) {
            return null;
         }
      }

      for (Ship o : laid) {
         if (x0 < o.x() + o.w() && o.x() < x0 + w && z0 < o.z() + o.d() && o.z() < z0 + d) {
            return null;
         }
      }

      Integer y = berth(x0, z0, w, d, 1, List.of(), List.of(), ships, terrain, sea);
      return y == null ? null : new Ship(kind, x0, y - e.ground(), z0, turns, w, d);
   }

   /** Ship `kind` with its middle at (cx, cz) and its bow out along (dx, dz) (snapped to the axes) where that is a berth. */
   private static Ship anchored(String kind, double cx, double cz, double dx, double dz, List<double[]> pieces, List<Ship> ships, TerrainSource terrain,
      int[] bounds, Territory owns) {
      List<Prebuilt.Entry> forms = Prebuilt.of(kind, Style.Climate.TEMPERATE);
      if (forms.isEmpty()) {
         return null;
      }

      Prebuilt.Entry e = forms.get(0);
      boolean alongX = Math.abs(dx) >= Math.abs(dz);
      int turns = alongX ? (dx < 0 ? 1 : 3) : (dz > 0 ? 0 : 2);
      int w = turns % 2 == 0 ? e.sx() : e.sz();
      int d = turns % 2 == 0 ? e.sz() : e.sx();
      int x0 = (int)Math.round(cx - w / 2.0);
      int z0 = (int)Math.round(cz - d / 2.0);
      if (!owned(owns, x0, z0, w, d)) {
         return null;
      }

      for (double[] q : pieces) {
         if (x0 < q[2] + COVE_CLEAR && q[0] - COVE_CLEAR < x0 + w && z0 < q[3] + COVE_CLEAR && q[1] - COVE_CLEAR < z0 + d) {
            return null;
         }
      }

      // (The ships at sea apart by more than the gap: a fleet at anchor, not moored side by side.)
      for (Ship o : ships) {
         if (x0 < o.x() + o.w() + 3 * SHIP_GAP && o.x() < x0 + w + 3 * SHIP_GAP && z0 < o.z() + o.d() + 3 * SHIP_GAP && o.z() < z0 + d + 3 * SHIP_GAP) {
            return null;
         }
      }

      Integer y = berth(x0, z0, w, d, e.ground(), List.of(), List.of(), ships, terrain, bounds);
      return y == null ? null : new Ship(kind, x0, y - e.ground(), z0, turns, w, d);
   }

   /** How far past a finger quay's box (blocks) its biggest ship may anchor (anchorOut). */
   static final int ANCHOR_FAR = 96;

   /**
    * Ship `kind` anchored straight out past finger quay box `keep` of dock d (anchorOut's rule: on its line, else a beam or
    * two to a side), its stern from twice SHIP_GAP past the box out to ANCHOR_FAR, bow out to sea, on water deep enough for
    * its hull; or null.
    */
   static Ship anchorOut(String kind, WallLayout.Dock d, int[] keep, List<Ship> ships, TerrainSource terrain, int[] bounds, Territory owns) {
      List<Prebuilt.Entry> forms = Prebuilt.of(kind, Style.Climate.TEMPERATE);
      if (forms.isEmpty() || keep == null) {
         return null;
      }

      int ax = (int)Math.signum(d.ox());
      int az = (int)Math.signum(d.oz());
      if (Math.abs(ax) + Math.abs(az) != 1) {
         return null;
      }

      Prebuilt.Entry e = forms.get(0);
      double edge = ax > 0 ? keep[2] + 1.0 : ax < 0 ? keep[0] : az > 0 ? keep[3] + 1.0 : keep[1];
      double line = ax != 0 ? d.z() : d.x();
      List<double[]> pieces = List.of(new double[]{keep[0], keep[1], keep[2] + 1.0, keep[3] + 1.0});
      for (int g = 2 * SHIP_GAP; g <= ANCHOR_FAR; g += 2) {
         double mid = edge + (ax + az) * (g + e.sz() / 2.0);
         for (double side : new double[]{0.0, e.sx() + SHIP_GAP, -(e.sx() + SHIP_GAP)}) {
            double cx = ax != 0 ? mid : line + side;
            double cz = ax != 0 ? line + side : mid;
            Ship s = anchored(kind, cx, cz, ax, az, pieces, ships, terrain, bounds, owns);
            if (s != null) {
               return s;
            }
         }
      }

      return null;
   }

   /** Whether the box of w x d blocks from (x0, z0) lies in the territory `owns` (null: anywhere): its rim every few blocks. */
   static boolean owned(Territory owns, int x0, int z0, int w, int d) {
      if (owns == null) {
         return true;
      }

      for (int i = 0; i <= w + d; i += 4) {
         int a = Math.min(i, w);
         int b = Math.min(i, d);
         if (!owns.owns(x0 + a, z0, 0.0) || !owns.owns(x0 + a, z0 + d, 0.0) || !owns.owns(x0, z0 + b, 0.0) || !owns.owns(x0 + w, z0 + b, 0.0)) {
            return false;
         }
      }

      return owns.owns(x0 + w, z0 + d, 0.0);
   }

   /**
    * The ships in a finger quay's straight slips (step 4 of the dock wiring, the user's picks of 2026-11-13): the tier's
    * `kinds` in order, each in the first free slip as wide as its beam on a straight wing (a slanting wing's slips are
    * the rowing boats'), among the slips deep enough and within the wing's kept columns (ChunkLayout.wingColumns; all
    * with no `walls`), its stern a block off the quay's water edge, its bow out to sea, across the slip's middle, its whole
    * box on water deep enough for its hull. The kinds with no slip go into `left` (the other docks take them); a
    * boats-only quay takes none.
    */
   static List<Ship> inSlips(List<String> kinds, DockSlips.Place p, WallLayout.Dock d, WallLayout walls, TerrainSource terrain, List<String> left) {
      List<Ship> ships = new ArrayList<>();
      List<DockWings.Piece> slips = new ArrayList<>();
      if (!p.slips().boats && p.wings() != null) {
         int half = p.slips().house.half();
         for (DockWings.Wing w : p.wings()) {
            if (w.slanted()) {
               continue;
            }

            int reach = half + (walls == null ? w.quay().size() : ChunkLayout.wingColumns(walls, d, w));
            for (DockWings.Piece s : w.slips()) {
               if (s.ok() && Math.max(Math.abs(s.lo()), Math.abs(s.hi())) <= reach) {
                  slips.add(s);
               }
            }
         }
      }

      boolean[] used = new boolean[slips.size()];
      int ax = (int)Math.signum(d.ox());
      int az = (int)Math.signum(d.oz());
      int turns = az > 0 ? 0 : ax < 0 ? 1 : az < 0 ? 2 : 3;
      for (String kind : kinds) {
         List<Prebuilt.Entry> forms = Prebuilt.of(kind, Style.Climate.TEMPERATE);
         Ship got = null;
         for (int i = 0; i < slips.size() && got == null && !forms.isEmpty(); i++) {
            DockWings.Piece s = slips.get(i);
            if (!used[i] && s.hi() - s.lo() + 1 >= forms.get(0).sx()) {
               got = inSlip(kind, forms.get(0), s, d, turns, terrain);
               used[i] = got != null;
            }
         }

         if (got != null) {
            ships.add(got);
         } else {
            left.add(kind);
         }
      }

      return ships;
   }

   /** Ship `kind` (template e, turned `turns`) in slip s of dock d (see inSlips), or null where it does not lie there. */
   private static Ship inSlip(String kind, Prebuilt.Entry e, DockWings.Piece s, WallLayout.Dock d, int turns, TerrainSource terrain) {
      int x0 = Integer.MAX_VALUE;
      int z0 = Integer.MAX_VALUE;
      int x1 = Integer.MIN_VALUE;
      int z1 = Integer.MIN_VALUE;
      for (int r : new int[]{s.from(), s.from() + s.length() - 1}) {
         for (int a : new int[]{s.lo(), s.hi()}) {
            x0 = Math.min(x0, DockSlips.cellX(d, r, a));
            z0 = Math.min(z0, DockSlips.cellZ(d, r, a));
            x1 = Math.max(x1, DockSlips.cellX(d, r, a));
            z1 = Math.max(z1, DockSlips.cellZ(d, r, a));
         }
      }

      int w = turns % 2 == 0 ? e.sx() : e.sz();
      int dd = turns % 2 == 0 ? e.sz() : e.sx();
      int bx;
      int bz;
      if (turns % 2 == 1) {
         bx = d.ox() > 0 ? x0 + 1 : x1 - w;
         bz = (int)Math.round((z0 + z1 + 1) / 2.0 - dd / 2.0);
      } else {
         bz = d.oz() > 0 ? z0 + 1 : z1 - dd;
         bx = (int)Math.round((x0 + x1 + 1) / 2.0 - w / 2.0);
      }

      double surface = terrain.waterSurface(bx + w / 2.0, bz + dd / 2.0);
      if (Double.isNaN(surface)) {
         return null;
      }

      for (int x = bx; x < bx + w; x++) {
         for (int z = bz; z < bz + dd; z++) {
            if (!terrain.water(x + 0.5, z + 0.5) || terrain.waterDepth(x + 0.5, z + 0.5) < e.ground()) {
               return null;
            }
         }
      }

      int y = (int)Math.round(surface);
      return new Ship(kind, bx, y - e.ground(), bz, turns, w, dd);
   }

   /** Ship `kind`'s nearest berth by `dock`, or null where there is none. */
   private static Ship beside(WallLayout.Dock dock, String kind, List<WallLayout.Dock> docks, List<StreetLayout.Bridge> bridges, List<Ship> ships,
      TerrainSource terrain, int[] bounds, int[] keep) {
      List<Prebuilt.Entry> forms = Prebuilt.of(kind, Style.Climate.TEMPERATE);
      if (forms.isEmpty() || Math.min(Math.abs(dock.ox()), Math.abs(dock.oz())) > SKEW * Math.max(Math.abs(dock.ox()), Math.abs(dock.oz()))) {
         return null;
      }

      Prebuilt.Entry e = forms.get(0);
      boolean alongX = Math.abs(dock.ox()) >= Math.abs(dock.oz());
      int ax = alongX ? (int)Math.signum(dock.ox()) : 0;
      int az = alongX ? 0 : (int)Math.signum(dock.oz());
      // (The bow, at the template's +z unturned, to the sea: a quarter turn clockwise takes +z to -x.)
      int turns = az > 0 ? 0 : ax < 0 ? 1 : az < 0 ? 2 : 3;
      int w = turns % 2 == 0 ? e.sx() : e.sz();
      int d = turns % 2 == 0 ? e.sz() : e.sx();
      int length = e.sz();
      int beam = e.sx();
      // (Beside the dock nearest first, then straight off its head.)
      for (int side = 0; side <= SIDE_FAR; side++) {
         for (int sign : side == 0 ? new int[]{0} : new int[]{1, -1}) {
            double lateral = side == 0 ? 0.0 : sign * (dock.half() + side + beam / 2.0);
            for (int stern = side == 0 ? dock.length() + 4 : dock.start(); stern <= dock.length() + PAST_HEAD; stern += 2) {
               double mid = stern + length / 2.0;
               // (Across: the dock's way turned a quarter, (-oz, ox), snapped to the axes as the ship is.)
               double cx = dock.x() + ax * mid - az * lateral;
               double cz = dock.z() + az * mid + ax * lateral;
               int x0 = (int)Math.round(cx - w / 2.0);
               int z0 = (int)Math.round(cz - d / 2.0);
               if (keep != null && x0 <= keep[2] + SHIP_GAP && keep[0] < x0 + w + SHIP_GAP && z0 <= keep[3] + SHIP_GAP && keep[1] < z0 + d + SHIP_GAP) {
                  continue;
               }

               Integer y = berth(x0, z0, w, d, e.ground(), docks, bridges, ships, terrain, bounds);
               if (y != null) {
                  return new Ship(kind, x0, y - e.ground(), z0, turns, w, d);
               }
            }
         }
      }

      return null;
   }

   /** The water line's y where box {x0, z0, w, d} is a berth (see Ships), or null. */
   private static Integer berth(int x0, int z0, int w, int d, int draft, List<WallLayout.Dock> docks, List<StreetLayout.Bridge> bridges, List<Ship> ships,
      TerrainSource terrain, int[] bounds) {
      if (x0 < bounds[0] || z0 < bounds[1] || x0 + w - 1 > bounds[2] || z0 + d - 1 > bounds[3]) {
         return null;
      }

      for (Ship s : ships) {
         if (x0 < s.x() + s.w() + SHIP_GAP && s.x() < x0 + w + SHIP_GAP && z0 < s.z() + s.d() + SHIP_GAP && s.z() < z0 + d + SHIP_GAP) {
            return null;
         }
      }

      double surface = terrain.waterSurface(x0 + w / 2.0, z0 + d / 2.0);
      if (Double.isNaN(surface)) {
         return null;
      }

      // (A coarse pass every third block first: most berths fail at once.)
      for (int step : new int[]{3, 1}) {
         for (int x = x0; x < x0 + w; x += step) {
            for (int z = z0; z < z0 + d; z += step) {
               if (!open(x + 0.5, z + 0.5, surface, draft, docks, bridges, terrain)) {
                  return null;
               }
            }
         }
      }

      return (int)Math.round(surface);
   }

   /** Whether column (x, z) holds a ship's hull: water as high as `surface`, `draft` deep, clear of docks and bridges. */
   private static boolean open(double x, double z, double surface, int draft, List<WallLayout.Dock> docks, List<StreetLayout.Bridge> bridges,
      TerrainSource terrain) {
      double w = terrain.waterSurface(x, z);
      if (Double.isNaN(w) || Math.abs(w - surface) > 0.6 || terrain.waterDepth(x, z) < draft) {
         return false;
      }

      for (WallLayout.Dock k : docks) {
         double rx = x - k.x();
         double rz = z - k.z();
         double along = rx * k.ox() + rz * k.oz();
         double across = Math.abs(-rx * k.oz() + rz * k.ox());
         if (along >= -2.0 && along <= k.length() + 2.0 && across <= k.half() + DOCK_CLEAR
            || along >= -2.0 && along <= k.start() + ChunkLayout.FINGER_LEN + 4.0 && across <= QUAY_CLEAR) {
            return false;
         }
      }

      for (StreetLayout.Bridge b : bridges) {
         if (Shapes.polyline(x, z, b.line()) <= b.half() + BRIDGE_CLEAR) {
            return false;
         }
      }

      return true;
   }
}
