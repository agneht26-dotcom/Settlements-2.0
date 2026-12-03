/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The finger-pier quay of a settlement's main dock (the user's picks of 2026-11-13, docs/picks/docks-2026-11-13.json): the
 * dock house at its middle and the slips and finger piers either side of it, two slips a side, ships (or Minecraft boats)
 * lying in the slips. Measured in blocks across the dock's line from the house's middle block (1 and -1 the two sides)
 * and in the house's own rows along it (0 its landward edge). Worked out from the plan alone (tier, layout, the river's
 * width), so every chunk agrees.
 * <ul>
 * <li>Which house: harbour layouts always the town dock (after Age of Empires III's dock); river-bend and river-split layouts
 * on a river 60 or more wide (or the open water) the town dock; every other dock the village dock. Villages only on rivers
 * (by a lake or the sea, and hamlets, they keep the landing stage); market towns count as towns.</li>
 * <li>Village dock at a village: fingers every 12, 2 wide, 6 long. At a market town and up: every 16 and the first slip 20
 * wide (for their biggest ship).</li>
 * <li>Town dock: fingers every 18, 3 wide, 18 long; at cities and capitals a stone quay, stone fingers and a crane; at a
 * capital the first slip 21 wide (the galleon's).</li>
 * <li>Boats, not ships, on rivers under 60 wide, and at villages.</li>
 * </ul>
 */
public final class DockSlips {
   /** Rivers this wide or more (or the open water) take ships and the town dock at river layouts. */
   public static final int RIVER_SHIPS = 60;

   /**
    * The dock houses (prebuilt templates: `tools/claude/dock_village.py`, `tools/claude/dock_town.py`), facing the water:
    * across the dock's line `width` (the middle block the dock's line), `depth` rows out from the land; the quay joins
    * their sides on rows `quayFrom` to `quayTo`, and the fingers reach out from the row past it.
    */
   public enum House {
      VILLAGE("dock_village", 13, 13, 5, 7),
      TOWN("dock_town", 23, 23, 0, 3);

      public final String id;
      public final int width;
      public final int depth;
      public final int quayFrom;
      public final int quayTo;

      House(String id, int width, int depth, int quayFrom, int quayTo) {
         this.id = id;
         this.width = width;
         this.depth = depth;
         this.quayFrom = quayFrom;
         this.quayTo = quayTo;
      }

      /** Blocks from the house's middle block to its side edge. */
      public int half() {
         return this.width / 2;
      }
   }

   /** A slip's open water across, from `lo` to `hi` (both in, lo <= hi); its side (1, -1) and rank (0 next to the house). */
   public record Slip(int side, int rank, int lo, int hi) {
      public int width() {
         return this.hi - this.lo + 1;
      }
   }

   /** A finger pier across, from `lo` to `hi` (both in), `length` rows out from the quay's edge; stone or timber. */
   public record Finger(int side, int lo, int hi, int length, boolean stone) {
   }

   /** A ship's kind in a slip. */
   public record Berth(Slip slip, String kind) {
   }

   public final House house;
   /** A stone quay, stone fingers and a crane (cities and capitals at the town dock). */
   public final boolean stone;
   /** Minecraft boats in the slips, no ships. */
   public final boolean boats;
   /** Nearest the house first, side 1 before side -1 at each rank (the wide slip, where there is one, first). */
   public final List<Slip> slips;
   public final List<Finger> fingers;

   private DockSlips(House house, boolean stone, boolean boats, int apart, int fingerWide, int fingerLong, int wide) {
      this(house, stone, boats, apart, fingerWide, fingerLong, wide, SLIPS);
   }

   /** As above with `ranks` slips each side of the house. */
   private DockSlips(House house, boolean stone, boolean boats, int apart, int fingerWide, int fingerLong, int wide, int ranks) {
      this.house = house;
      this.stone = stone;
      this.boats = boats;
      List<Slip> slips = new ArrayList<>();
      List<Finger> fingers = new ArrayList<>();
      int[] at = {house.half() + 1, house.half() + 1};
      for (int rank = 0; rank < ranks; rank++) {
         for (int side : new int[]{1, -1}) {
            int i = side > 0 ? 0 : 1;
            int w = rank == 0 && side > 0 && wide > 0 ? wide : apart - fingerWide;
            int lo = at[i];
            int hi = lo + w - 1;
            slips.add(side > 0 ? new Slip(side, rank, lo, hi) : new Slip(side, rank, -hi, -lo));
            int flo = hi + 1;
            int fhi = hi + fingerWide;
            fingers.add(side > 0 ? new Finger(side, flo, fhi, fingerLong, stone) : new Finger(side, -fhi, -flo, fingerLong, stone));
            at[i] = fhi + 1;
         }
      }

      this.slips = List.copyOf(slips);
      this.fingers = List.copyOf(fingers);
   }

   /** The archetype of the Roads mod's roadside docks (1h.5): the village dock on the sea or a wide river. */
   public static final String ROADSIDE = "roadside_dock";

   /** Slips each side of the house. */
   public static final int SLIPS = 2;
   /**
    * After a dock house's id, then the settlement's colour: the mod recolours its banners and its cyan cloth (the flag)
    * in the town's colour and carries its piles down to the bed (ChunkBuilder.template).
    */
   public static final String MARK = "#dock";

   /**
    * The main dock's finger quay for a settlement of `tier` and `archetype` whose dock's water is `river` blocks wide (0:
    * the sea, a lake or water wider than WallLayout.Dock's measure); null where it keeps its old dock (hamlets, villages
    * off rivers, camps and the rest).
    */
   public static DockSlips of(String tier, String archetype, int river) {
      boolean narrow = river > 0 && river < RIVER_SHIPS;
      // (A roadside dock, the Roads mod's fisher hamlet by the sea or a wide river: the village dock with its boats, the
      // user's 1h.5, picks of 2026-11-18.)
      // (On a river under RIVER_SHIPS one slip and finger each side, the river's quarter kept: the user's answer of
      // 2026-11-18, "Smaller river dock".)
      if (ROADSIDE.equals(archetype)) {
         return new DockSlips(House.VILLAGE, false, true, 12, 2, 6, 0, narrow ? 1 : SLIPS);
      }

      switch (tier) {
         case "village":
            return river > 0 ? new DockSlips(House.VILLAGE, false, true, 12, 2, 6, 0) : null;
         case "market_town", "town", "city", "capital": {
            boolean riverLayout = "river_bend".equals(archetype) || "river_split".equals(archetype);
            if ("harbour".equals(archetype) || riverLayout && !narrow) {
               boolean stone = "city".equals(tier) || "capital".equals(tier);
               return new DockSlips(House.TOWN, stone, narrow, 18, 3, 18, "capital".equals(tier) ? 21 : 0);
            }

            return new DockSlips(House.VILLAGE, false, narrow, 16, 2, 6, 20);
         }
         default:
            return null;
      }
   }

   /** Blocks from the house's middle to the far edge of its outermost finger on `side`. */
   public int reach(int side) {
      int far = 0;
      for (Finger f : this.fingers) {
         if (f.side() == side) {
            far = Math.max(far, Math.max(Math.abs(f.lo()), Math.abs(f.hi())));
         }
      }

      return far;
   }

   /**
    * The tier's ships (`kinds`, the first ship's first: Ships.kinds) in the slips: each in the first free slip as wide as
    * its box (`width`), else the list's narrowest kind in the first free slip it fits (as Ships puts a smaller ship where a
    * dock has no room); none with boats.
    */
   public List<Berth> berths(List<String> kinds, ToIntFunction<String> width) {
      List<Berth> berths = new ArrayList<>();
      if (this.boats || kinds.isEmpty()) {
         return berths;
      }

      String narrowest = kinds.get(0);
      for (String kind : kinds) {
         narrowest = width.applyAsInt(kind) < width.applyAsInt(narrowest) ? kind : narrowest;
      }

      boolean[] used = new boolean[this.slips.size()];
      for (String kind : kinds) {
         String laid = kind;
         int s = this.free(used, width.applyAsInt(kind));
         if (s < 0) {
            laid = narrowest;
            s = this.free(used, width.applyAsInt(narrowest));
         }

         if (s >= 0) {
            used[s] = true;
            berths.add(new Berth(this.slips.get(s), laid));
         }
      }

      return berths;
   }

   /** The house's rows on the land (from its landward edge; the rest stand over the water). */
   public int landRows() {
      return this.house == House.TOWN ? 3 : 5;
   }

   /** The rows the house and quay reach out past the shore (the house's water rows or the fingers' ends, the further). */
   int reach() {
      return Math.max(this.house.depth - this.landRows(), this.house.quayTo + 1 - this.landRows() + this.fingerLength());
   }

   /** A river's width straight out from dock d's shore (blocks of water from its first water row; at most ACROSS_MAX). */
   static int across(WallLayout.Dock d, TerrainSource terrain) {
      int k = 0;
      while (k < ACROSS_MAX && terrain.water(cellX(d, d.start() + k, 0) + 0.5, cellZ(d, d.start() + k, 0) + 0.5)) {
         k++;
      }

      return k;
   }

   /** The rows from the quay's water edge out to the fingers' ends. */
   int fingerLength() {
      return this.fingers.isEmpty() ? 0 : this.fingers.get(0).length();
   }

   /**
    * Where the finger quay stands (step 2 of the dock wiring, 2026-11-13): the dock (its index in the walls' docks), its
    * house's box corner x, z (y its bottom layer, the water's top; its deck a block above) after `turns` quarter turns clockwise, w by
    * d; `slips` the quay; `river` its water a river (`width` across, measured straight out, at most ACROSS_MAX); `reach` the
    * rows out over the water from the bank the quay takes (the house's or the fingers', the further); `push` the rows the
    * house stands out past its place at the shore (shallow water: on longer piles, the jetty walking out to it); `first` the
    * dock's row of the house's land edge; `wings` its quay along the shore each side (DockWings).
    */
   public record Place(int dock, DockSlips slips, int x, int y, int z, int turns, int w, int d, boolean river, int width, int reach, int push, int first,
      List<DockWings.Wing> wings) {
      /** The share of a river's width the quay takes (0 on the sea or a lake). */
      public double across() {
         return this.river && this.width > 0 ? (double)this.reach / this.width : 0.0;
      }

      /** The house's and its wings' cells (quay, fingers, slips) at its dock `d`, in the world: {x0, z0, x1, z1}, ends in. */
      public int[] box(WallLayout.Dock d) {
         int half = this.slips.house.half();
         double r0 = this.first;
         double r1 = this.first + this.slips.house.depth - 1;
         double a0 = -half;
         double a1 = half;
         for (DockWings.Wing w : this.wings) {
            for (DockWings.Column c : w.quay()) {
               a0 = Math.min(a0, c.across());
               a1 = Math.max(a1, c.across());
               r0 = Math.min(r0, c.from());
               r1 = Math.max(r1, c.to());
            }

            for (List<DockWings.Piece> pieces : List.of(w.fingers(), w.slips())) {
               for (DockWings.Piece p : pieces) {
                  a0 = Math.min(a0, p.lo());
                  a1 = Math.max(a1, p.hi());
                  r0 = Math.min(r0, p.from());
                  r1 = Math.max(r1, p.from() + p.length() - 1);
               }
            }

            for (List<DockWings.Slant> boxes : List.of(w.slantFingers(), w.slantSlips())) {
               for (DockWings.Slant s : boxes) {
                  for (double t : new double[]{0.0, s.width()}) {
                     for (double n : new double[]{0.0, s.length()}) {
                        double a = s.across() + s.ua() * t + s.na() * n;
                        double r = s.row() + s.ur() * t + s.nr() * n;
                        a0 = Math.min(a0, Math.floor(a));
                        a1 = Math.max(a1, Math.ceil(a));
                        r0 = Math.min(r0, Math.floor(r));
                        r1 = Math.max(r1, Math.ceil(r));
                     }
                  }
               }
            }
         }

         int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
         for (double r : new double[]{r0, r1}) {
            for (double a : new double[]{a0, a1}) {
               int x = cellX(d, (int)r, (int)a);
               int z = cellZ(d, (int)r, (int)a);
               box[0] = Math.min(box[0], x);
               box[1] = Math.min(box[1], z);
               box[2] = Math.max(box[2], x);
               box[3] = Math.max(box[3], z);
            }
         }

         return box;
      }
   }

   /** How far round a dock (blocks) its water is read for a river or a lake (SiteAnalysis: a river is long and thin). */
   static final double KIND_REACH = 320.0;
   static final double KIND_STEP = 8.0;
   /** The share of a slip's cells that must be water deep enough: a boat's 1, a ship's 3, the galleon's 4. */
   static final double SLIP_WET = 0.9;
   /** A slip this wide or wider is the galleon's. */
   static final int GALLEON_SLIP = 17;
   /** The widest river measured (wider ones count as this). */
   static final int ACROSS_MAX = 256;
   /** The water this deep at the middle of a house's seaward face (its boats go out there), else it is pushed out. */
   static final double FACE_DEEP = 2.0;
   /** How many rows past the shore a house may be pushed out over shallow water. */
   static final int MAX_PUSH = 24;

   /**
    * The finger quay of a settlement of `tier` and `archetype` among its walls' `docks`, or null where it keeps its old
    * docks: the sea's main dock where there is one, else the first river dock (its water told from a lake's by
    * SiteAnalysis where it is too wide for Dock.river to measure) where the quay fits: straight along an axis, the
    * house's water rows and the slips over water. Worked out once a settlement from the full terrain (WallLayout.of).
    */
   public static Place place(String tier, String archetype, List<WallLayout.Dock> docks, TerrainSource terrain) {
      return place(tier, archetype, docks, terrain, null);
   }

   /** As place, the house kept off `walls` (null: no walls to keep off). */
   public static Place place(String tier, String archetype, List<WallLayout.Dock> docks, TerrainSource terrain, WallLayout walls) {
      if (of(tier, archetype, RIVER_SHIPS) == null && of(tier, archetype, 0) == null) {
         return null;
      }

      int pick = -1;
      for (int i = 0; i < docks.size(); i++) {
         if (docks.get(i).main()) {
            pick = i;
         }
      }

      List<Integer> order = new ArrayList<>();
      if (pick >= 0) {
         order.add(pick);
      } else {
         for (int i = 0; i < docks.size(); i++) {
            order.add(i);
         }
      }

      for (int i : order) {
         WallLayout.Dock d = docks.get(i);
         if (Math.abs(d.ox()) + Math.abs(d.oz()) != 1.0 || d.ox() != Math.rint(d.ox()) || d.oz() != Math.rint(d.oz())) {
            continue;
         }

         double wx = d.x() + d.ox() * (d.start() + 1.5);
         double wz = d.z() + d.oz() * (d.start() + 1.5);
         int width = d.river();
         boolean river = width > 0;
         if (!d.main() && !river && !terrain.ocean(wx, wz)
            && SiteAnalysis.of(terrain, wx, wz, KIND_REACH, KIND_STEP).waterAt(wx, wz) == SiteAnalysis.WaterKind.RIVER) {
            river = true;
            width = across(d, terrain);
         }

         if (!d.main() && !river && !ROADSIDE.equals(archetype)) {
            continue;
         }

         DockSlips s = of(tier, archetype, river ? width : 0);
         if (s == null) {
            continue;
         }

         Place p = s.fit(i, d, terrain, river, width, walls);
         if (p != null) {
            return p;
         }
      }

      return null;
   }

   /** The quay at dock `d` (index `i`) where it fits, else null. */
   Place fit(int i, WallLayout.Dock d, TerrainSource terrain, boolean river, int width) {
      return this.fit(i, d, terrain, river, width, null);
   }

   /** As fit, the house off `walls` where it would stand on one (or a tower) at the shore: pushed further out. */
   Place fit(int i, WallLayout.Dock d, TerrainSource terrain, boolean river, int width, WallLayout walls) {
      // The house straight at the shore, its wings along the shore each side (DockWings, the user's sketch of
      // 2026-11-13). Where the water at its seaward face is too shallow it stands further out on longer piles (the user's
      // answer of 2026-11-13, "push the quay out"): a row at a time, at most MAX_PUSH.
      int land = this.landRows();
      for (int push = 0; push <= MAX_PUSH; push++) {
         // (On a river the quay takes at most a quarter of its width, pushed-out rows counted: the user's pick of
         // 2026-11-13, "Keep a quarter", as 1g.24's quays.)
         if (river && 4 * (push + this.reach()) > width) {
            return null;
         }

         // (Rows along the dock: the house's landward edge `land` rows before the water, which starts `start` out.)
         int first = d.start() - land + push;
         double water = this.fits(d, terrain, first);
         if (Double.isNaN(water)) {
            continue;
         }

         // (Clear of the wall: its land edge past the wall's face, far enough out for the jetty to come down a block a
         // block from the gate's floor to the house's deck.)
         if (first < clear(d, (int)Math.round(water))) {
            continue;
         }

         // (Off the walls and their towers: a wall turning by the dock, or a tower, stood in the house; the advisor's
         // check of 2026-11-13.)
         if (walls != null && this.onWall(d, first, walls)) {
            continue;
         }

         // (Its wings with at least one open slip, else the old dock stays: one deep enough for rowing boats will do (1m.45,
         // the user's pick of 2026-11-20, "Boats in shallow slips": on Free TerraForged's shallow shelf no slip by the shore
         // is deep enough for a ship, and no dock house stood; its ships anchor out where the water is deep, Ships.plan).)
         List<DockWings.Wing> wings = DockWings.of(this, d, first, terrain);
         boolean open = wings.stream().anyMatch(w -> w.slips().stream().anyMatch(DockWings.Piece::boat) || w.slantSlips().stream().anyMatch(DockWings.Slant::ok));
         return open ? this.place(i, d, river, width, first, push, (int)Math.round(water), wings) : null;
      }

      return null;
   }

   /**
    * The first row a house whose bottom layer is at `water` may have its land edge on at dock d: past the wall's face, the
    * jetty stepping down from the gate a block a row (ChunkLayout.houseDeck) to the house's floor (water + 1) on the row
    * before it.
    */
   static int clear(WallLayout.Dock d, int water) {
      return d.face() + Math.max(1, top(d) - water);
   }

   /** The height dock d's walk starts at, at its wall's face: the gate's floor (its deck where that is higher). */
   public static int top(WallLayout.Dock d) {
      return Math.max(d.floor(), d.deck());
   }

   /**
    * The water's surface under the house with its land edge on row `first` where it stands there: at least half its
    * water rows over water (the rest on the bank, eased to its deck) and the middle of its seaward face FACE_DEEP deep for
    * the boats out of it; else NaN.
    */
   double fits(WallLayout.Dock d, TerrainSource terrain, int first) {
      double top = Double.NaN;
      int wet = 0;
      int all = 0;
      for (int r = this.landRows(); r < this.house.depth; r++) {
         for (int c = -this.house.half(); c <= this.house.half(); c++) {
            all++;
            double w = terrain.waterSurface(cellX(d, first + r, c) + 0.5, cellZ(d, first + r, c) + 0.5);
            if (!Double.isNaN(w)) {
               wet++;
               top = Double.isNaN(top) ? w : Math.max(top, w);
            }
         }
      }

      if (2 * wet < all) {
         return Double.NaN;
      }

      int face = first + this.house.depth - 1;
      for (int c = -this.house.half() / 3; c <= this.house.half() / 3; c++) {
         if (terrain.waterDepth(cellX(d, face, c) + 0.5, cellZ(d, face, c) + 0.5) < FACE_DEEP) {
            return Double.NaN;
         }
      }

      return top;
   }

   private Place place(int i, WallLayout.Dock d, boolean river, int width, int first, int push, int water, List<DockWings.Wing> wings) {
      int ox = (int)d.ox();
      int oz = (int)d.oz();
      // (The template's land side north, its water south: turned clockwise to face the dock's way out.)
      int turns = oz == 1 ? 0 : ox == -1 ? 1 : oz == -1 ? 2 : 3;
      int h = this.house.half();
      int x0 = Integer.MAX_VALUE;
      int z0 = Integer.MAX_VALUE;
      for (int r : new int[]{first, first + this.house.depth - 1}) {
         for (int c : new int[]{-h, h}) {
            x0 = Math.min(x0, cellX(d, r, c));
            z0 = Math.min(z0, cellZ(d, r, c));
         }
      }

      boolean odd = turns % 2 == 1;
      int reach = push + this.reach();
      // (Its bottom layer the water's top: its deck a block over the water, like a jetty's away from the wall.)
      return new Place(i, this, x0, water, z0, turns, odd ? this.house.depth : this.house.width, odd ? this.house.width : this.house.depth,
         river, width, reach, push, first, wings);
   }

   /** Whether a block of the house with its land edge on row `first` of dock d stands on `walls`. */
   boolean onWall(WallLayout.Dock d, int first, WallLayout walls) {
      for (int r = first; r < first + this.house.depth; r++) {
         for (int c = -this.house.half(); c <= this.house.half(); c++) {
            if (walls.onWall(cellX(d, r, c) + 0.5, cellZ(d, r, c) + 0.5)) {
               return true;
            }
         }
      }

      return false;
   }

   /** The block `row` along dock d and `across` it (from its line), x and z. */
   static int cellX(WallLayout.Dock d, int row, int across) {
      return (int)Math.floor(d.x() + d.ox() * (row + 0.5) - d.oz() * across);
   }

   static int cellZ(WallLayout.Dock d, int row, int across) {
      return (int)Math.floor(d.z() + d.oz() * (row + 0.5) + d.ox() * across);
   }

   private int free(boolean[] used, int width) {
      for (int s = 0; s < this.slips.size(); s++) {
         if (!used[s] && this.slips.get(s).width() >= width) {
            return s;
         }
      }

      return -1;
   }
}
