/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The ground a settlement is built on (PLAN §7.13; 1.0's HeightField, extended): a target height on a grid every
 * two blocks over the settlement and a margin round it, and how strongly the land is shaped to it (1 in town, falling
 * to 0 round it; fields and the land beyond are left as they are). Worked out once, before anything is
 * built, from the plan and the land alone, so every chunk agrees.
 *
 * <ol>
 *    <li>The land is smoothed.</li>
 *    <li>Inside the walls each ward is levelled toward its mean (a plateau keeping a third of its relief); the
 *    citadel keeps its hill. Cut and fill stay within 32 blocks inside the walls and 12 outside.</li>
 *    <li>Plateau naturalising (M4-13, after williamcwi's GDMC entry): the town's ground is rounded to whole blocks
 *    and any small patch at its own height takes the height of the flat ground it borders most.</li>
 *    <li>Each lot of the town is one level terrace (its house and yard); a step between lots is a retaining wall.</li>
 *    <li>The streets between the lots are relaxed into smooth ramps from terrace to terrace.</li>
 *    <li>Round the town the shaping fades out over 16 blocks; fields keep the land as it is.</li>
 * </ol>
 * Water is left alone.
 */
public final class GroundPlan {
   public static final int STEP = 2;
   /** Whether streets are terraced (0y.9; off only to measure the change against the old ramps). */
   static final ThreadLocal<Boolean> TERRACES = ThreadLocal.withInitial(() -> true);
   /** Neighbouring lots stand at most this far apart where the land lets them (see relaxTerraces). */
   static final double LOT_STEP = 4.0;
   /** Lots across a street from each other are kept walkable apart over at most this many cells of street (see relaxTerraces). */
   static final int ACROSS = 6;
   /**
    * No lot is cut deeper than this under the highest of its own ground (the 38th list's 1j.28, "no sheer pits"; the user:
    * "move if deep, else terrace"): a lot that would be is not levelled at all, so its building is left out and its land
    * stays as it lies; cuts up to this keep their stone-walled terraces.
    */
   public static final double CUT_MAX = 8.0;
   /**
    * 1o.9 (the user's pick "Cap at 6, stepped wall"): a building lot is raised or sunk at most this far from the ground round
    * it (GroundPlan.dropFar leaves a building out where no such level is); a wall over LEDGE_FROM blocks is built in two steps.
    */
   public static final int LOT_REACH = 6;
   public static final int LEDGE_FROM = 4;
   /** Per-thread switch for the renders' "before": the 1o.7-1o.9 rules on (fields follow the land, lots capped and stepped). */
   public static final ThreadLocal<Boolean> FOLLOW_LAND = ThreadLocal.withInitial(() -> true);
   /** Per-thread switch for tests (on in the world): streetEnvelope after limitSteps, no step along a street over two blocks. */
   public static final ThreadLocal<Boolean> STREET_ENVELOPE = ThreadLocal.withInitial(() -> true);
   /** A field's most shift before the 1o.7 + 1o.8 answer (FOLLOW_LAND off). */
   static final int OLD_FIELD_SHIFT = 3;
   /** How far out from a lot's edge its streets are read (streetsRound, 1m.32). */
   static final double STREET_PROBE = 3.0;
   /** Per-thread switch for tests: a lot with no front level with the streets round it (1m.32). */
   static final ThreadLocal<Boolean> STREET_LEVEL = ThreadLocal.withInitial(() -> true);
   /** A castle's mound stands at most this far over its ward's mean. */
   static final double CASTLE_MOUND = 8.0;
   /** 1m.13: a castle's land this many cells (STEP blocks each) from water slopes down to it (shoreCaps). */
   static final int SHORE_EASE = 10;
   /** 1m.13: the slope, blocks up a block in from the water. */
   static final float SHORE_SLOPE = 0.75f;
   /** 1m.13: ground this near a wall's line or a building keeps its level. */
   static final double WALL_KEEP = 4.0;
   static final double FOOT_KEEP = 2.0;
   /** Per-thread switch for tests (on in the world). */
   public static final ThreadLocal<Boolean> CASTLE_SHORE = ThreadLocal.withInitial(() -> true);
   /**
    * LIST-40 1n.13 (the user's screenshots of 2026-11-26, "wierld block walls around castle that is too close to ocean,
    * fix these"): the shore slope held over the land round the castle too, its edge's cells and the water's (shoreCaps), so
    * the slope meets the land and the sea with no wall of the lawn's height at its edge or ridge of eased land beyond it.
    * Per-thread switch for tests (on in the world).
    */
   public static final ThreadLocal<Boolean> SHORE_RING = ThreadLocal.withInitial(() -> true);
   /** A moat town's band (see Builder.moatBed) reaches this far beyond the moat's outer berm (blocks). */
   static final double MOAT_MARGIN = 3.0;
   /** And is raised or cut at most this far from the land (blocks): beyond, the land stays as it is. */
   static final double MOAT_LIFT = 10.0;
   /** A castle's approach from the town reaches at most this far out from its gate (blocks). */
   static final double APPROACH_MAX = 64.0;
   /** A castle's way runs at least this far out from its gate where the room allows, past a street met sooner (LIST-38 1j.33). */
   static final double APPROACH_MIN = 24.0;
   /** And on to this far over the castle's land and open ground, where that reaches a street (`Builder.reach`, 1d.7). */
   static final double APPROACH_FAR = 128.0;
   /** The most a castle's way up outside its gate climbs a block (a block in two: its cart ramp, CA-11). */
   static final double APPROACH_SLOPE = 0.5;
   /** Cells round a way's own over which the street keeps to the way's slope (1k.27). */
   static final int RAMP_EASE = 6;
   /** A castle's way up is level with its gate this far out (blocks: its top landing, past the gatehouse). */
   static final double APPROACH_TOP = CastleWay.TOP;
   /** A castle way's bend runs at most this far on to the town's nearest street, joining it this far from the gate or more (1d.7). */
   static final double BEND_MAX = 96.0;
   static final double BEND_OFF = 20.0;
   /** And keeps this far off the castle's wall (its towers stand out past the line). */
   static final double BEND_CASTLE = 6.0;
   /** The straight way runs on as far as it can before it turns, its whole length at most this much over the shortest. */
   static final double BEND_SLACK = 16.0;
   /** Blocks round the plan's extent that are shaped (the fade). */
   private static final int MARGIN = 24;
   private static final int FADE_CELLS = 8;
   /** 1k.47: land cut at least this far down to a castle's platform is terraced (ChunkLayout.castleTerrace). */
   static final float CASTLE_CUT = 3.0f;
   /** 1k.47: how many cells out from a castle's ground its cut may run (32 blocks). */
   static final int CASTLE_REACH = 2 * FADE_CELLS;

   /** What a cell is: left alone, a street (town ground outside the lots), a town lot, farmland, water. */
   public static final byte NATURAL = 0;
   public static final byte STREET = 1;
   public static final byte LOT = 2;
   public static final byte FARM = 3;
   public static final byte WATER = 4;
   /** The street before a great building's front held at its level this far out (blocks: see Builder.landmarkPads). */
   static final double LANDMARK_PAD = 5.0;
   /** A template landmark's pad reaches this far either side of its front's middle (its door's place, blocks). */
   static final double TEMPLATE_PAD = 5.0;
   /** Landmarks that move with their neighbours like any lot (see relaxTerraces). */
   static final java.util.Set<String> SMALL_WORKS = java.util.Set.of("well", "latrine", "midden");

   /** Whether a plot is a great building's, held level with its street by relaxTerraces (not a market, a castle or a small work). */
   static boolean held(CityPlan.Plot plot) {
      String lm = plot.landmark();
      return lm != null && !"market".equals(lm) && !"citadel".equals(lm) && !SMALL_WORKS.contains(lm);
   }

   public final int minX;
   public final int minZ;
   public final int nx;
   public final int nz;
   private final float[] target;
   /** 1o.9: how many building lots' levels were moved into LOT_REACH of the ground round them, and how many were left out (no level there). */
   public int lotsCapped;
   public int lotsLeftOut;
   /** Of lotsLeftOut, how many were left out for standing more than LOT_REACH from a touching lot (the relaxation pass, 1o.9). */
   public int lotsLeftOutByPairs;
   /** 1k.47: per cell, the castle platform's height where the land is cut down to it (NaN elsewhere; null: no castle). */
   private float[] castleBase;
   /** 1m.13: the shore slope's cap on a castle's ground near water (NaN elsewhere; null when none). */
   private float[] shore;
   /** 1n.13: how fully the land holds to that slope (1 on the castle's land and its edge, easing off round it; null when none). */
   private float[] shoreHold;
   /** 1k.47: the cells of castleBase where the land is cut down CASTLE_CUT or more toward the platform, and a cell round them. */
   private boolean[] castleCuts;
   /** 1m.76: per cell, the level of a street's bank (Builder.banks), NaN elsewhere; null when the town has none. */
   private float[] bank;
   private final float[] weight;
   private final byte[] kind;
   /** Each plot's terrace height (Integer.MIN_VALUE: not a terrace: fields and the like). */
   private final int[] terrace;
   /** Cells of a ramp up into a raised castle: street, even where they cross a lot. */
   private final boolean[] ramp;
   /** Cells of a moat town's flattened band round its outer wall (Builder.moatBed), fields' ends among them. */
   private final boolean[] bed;
   /** The castles' ways up from the town to their gates (castle step G2: `CastleWay` dresses them). */
   private final List<Way> ways;
   /** The castles' ways' bends on to the town's streets, {from x, z, to x, z} (Builder.bend, 1d.7). */
   private final List<double[]> bends;
   /**
    * The farmland's own level (NaN where none): a field's the land smoothed, laid in one-block steps (FARM_STEP_CELLS), a
    * pen's its mean, one level (the user's 0w.30, "try to flatten the farmlands a bit, and try to flatten the animal pen
    * a lot", the pick "Stepped fields, pens flat", 2026-11-01).
    */
   private final float[] farm;
   /**
    * The pens' levelled ground (the 29th list's 1a.22, "expand the area for animal pen flatening, cos right now, the
    * animal pen fences are sitting outside the flattened area"): each cell of a pen, and of the free land round it to
    * APRON cells out, holds its pen's level (NaN elsewhere) and how far that level holds there, 1 through the pen and
    * its wall, falling to 0 over WEIGHT_CELLS to the levelled ground's edge; and each pen's level by its plot's outline
    * (the same list, whichever copy of the plan's plots: BuildPlan remakes some after the ground is planned).
    */
   private final float[] penLevel;
   private final float[] penWeight;
   private final java.util.Map<List<double[]>, Float> pens;
   /** How far the free land round a pen is levelled with it, and over how many cells its level eases into the land. */
   static final int APRON = 3;
   static final int WEIGHT_CELLS = 3;
   /** A road's cells (within this many blocks of it) are no pen's levelled ground. */
   static final double ROAD_CLEAR = 2.5;
   /** A field's land smoothed over this many cells before its steps; how far a field and a pen move the land at most. */
   static final int FARM_STEP_CELLS = 4;
   /** 1o.7 + 1o.8 (the user's pick "Follow, smoothed"): a field's ground is moved at most this far from the land (was 3). */
   public static final int FIELD_SHIFT = 1;
   public static final int PEN_SHIFT = 6;

   /**
    * A castle's way up from the town to its gate (castle step G, CA-11): from its gate's point (gx, gz) out (ox, oz),
    * its cart ramp's side along (ux, uz); level with the gate's floor to APPROACH_TOP out, then sloping evenly to the
    * height `end` at `length` out, where it meets the town's street. `inside`: the ramp inside the gate where the way
    * out could not take the whole climb (G2c), (ox, oz) pointing into the castle, level to `CastleWay.INSIDE_TOP`, then
    * sloping to the castle's platform.
    */
   public record Way(double gx, double gz, double ox, double oz, double ux, double uz, int floor, double length, double end, boolean inside) {
   }

   private GroundPlan(int minX, int minZ, int nx, int nz, float[] target, float[] weight, byte[] kind, int[] terrace, boolean[] ramp, boolean[] bed,
      List<Way> ways, List<double[]> bends, float[] farm, float[] penLevel, float[] penWeight, java.util.Map<List<double[]>, Float> pens) {
      this.minX = minX;
      this.minZ = minZ;
      this.nx = nx;
      this.nz = nz;
      this.target = target;
      this.weight = weight;
      this.kind = kind;
      this.terrace = terrace;
      this.ramp = ramp;
      this.bed = bed;
      this.ways = List.copyOf(ways);
      this.bends = List.copyOf(bends);
      this.farm = farm;
      this.penLevel = penLevel;
      this.penWeight = penWeight;
      this.pens = pens;
   }

   /** A pen's level (the mean of the land under it; see penLevel), NaN for a plot that is no pen out of town. */
   public double penLevel(CityPlan.Plot plot) {
      Float v = this.pens.get(plot.outline());
      return v == null ? Double.NaN : v;
   }

   /** The level of the pen whose levelled ground holds the nearest cell, NaN where none. */
   public double apronLevel(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      return i >= 0 && j >= 0 && i < this.nx && j < this.nz ? this.penLevel[i * this.nz + j] : Double.NaN;
   }

   /** How far a pen's level holds here (see penWeight): 1 through a pen and the ground just round its wall, 0 off it. */
   public double penWeight(double x, double z) {
      return this.bilinear(this.penWeight, x, z);
   }

   /** The farmland's own level here (see `farm`), or NaN where none (off its cells or by their edge). */
   public double farmLevel(double x, double z) {
      return this.bilinear(this.farm, x, z);
   }

   /** The castles' ways up to their gates. */
   public List<Way> ways() {
      return this.ways;
   }

   /** The castles' ways' bends on to the town's streets, {from x, z, to x, z} (1d.7). */
   public List<double[]> bends() {
      return this.bends;
   }

   /** Whether (x, z) is on a castle way's bend (its paving's width). */
   public boolean onBend(double x, double z) {
      for (double[] b : this.bends) {
         if (Shapes.segment(x, z, new double[]{b[0], b[1]}, new double[]{b[2], b[3]}) <= ChunkLayout.STREET_HALF) {
            return true;
         }
      }

      return false;
   }

   /** Whether the nearest cell is in a moat town's flattened band (level ground at the target height, whatever lot). */
   public boolean bed(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      return i >= 0 && j >= 0 && i < this.nx && j < this.nz && this.bed[i * this.nz + j];
   }

   /** A gate's pad (Builder.gatePad), for the planner: {half width in, reach in, half width out, reach out} in blocks. */
   public static double[] gatePad(String tier, boolean outer, boolean square, double climb) {
      return Builder.gatePad(tier, outer, square, climb);
   }

   /** Whether the nearest cell is on a ramp into a castle (a street at the target height, whatever lot it crosses). */
   public boolean ramp(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      return i >= 0 && j >= 0 && i < this.nx && j < this.nz && this.ramp[i * this.nz + j];
   }

   /**
    * 1m.76 (the user's screenshot of 2026-11-20, "the stairs generated when ground level changes are not good enough, they
    * are not connecting to the ground properly"; their pick of 2026-11-21, B, "Stone wall + flight"): where a street is
    * held over the lot beside it, the level of the bank between them, the lot's (the nearest cell's), the street standing
    * over it on a wall; NaN off a bank.
    */
   public double bank(double x, double z) {
      if (this.bank == null) {
         return Double.NaN;
      }

      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      return i >= 0 && j >= 0 && i < this.nx && j < this.nz ? this.bank[i * this.nz + j] : Double.NaN;
   }

   /** 1k.47: the castle platform's height where the land round a castle is cut down to it (nearest cell), else NaN. */
   /**
    * 1m.13 (the user's pick of 2026-11-20, "Slope it to the water"): the highest the ground of a castle's land may stand
    * at x, z, sloping down to the water beside it (Builder.shoreCaps), else NaN. Off every building and wall.
    */
   public double shore(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      return this.shore == null || i < 0 || j < 0 || i >= this.nx || j >= this.nz ? Double.NaN : this.shore[i * this.nz + j];
   }

   /**
    * 1n.13 (SHORE_RING): how fully the land at x, z holds to the shore's slope (shore): 1 on a castle's land and its edge,
    * easing off over the fade's reach round it; 0 where there is no slope.
    */
   public double shoreHold(double x, double z) {
      return this.shoreHold == null || !this.covers(x, z) ? 0.0 : this.bilinear(this.shoreHold, x, z);
   }

   public double castleCut(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      if (this.castleBase == null || i < 0 || j < 0 || i >= this.nx || j >= this.nz || !this.castleCuts[i * this.nz + j]) {
         return Double.NaN;
      }

      return this.castleBase[i * this.nz + j];
   }

   /** 1k.47: the castle platform's height near a castle (CASTLE_REACH, castleBase), cut or not, else NaN. */
   public double castleNear(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      if (this.castleBase == null || i < 0 || j < 0 || i >= this.nx || j >= this.nz) {
         return Double.NaN;
      }

      return this.castleBase[i * this.nz + j];
   }

   /** The kind of the nearest cell (NATURAL off the grid). */
   public byte kind(double x, double z) {
      int i = (int)Math.round((x - this.minX) / STEP);
      int j = (int)Math.round((z - this.minZ) / STEP);
      if (i < 0 || j < 0 || i >= this.nx || j >= this.nz) {
         return NATURAL;
      }

      return this.kind[i * this.nz + j];
   }

   /** The target height of the nearest cell. */
   public double cellTarget(int i, int j) {
      return this.target[i * this.nz + j];
   }

   /** The kind of grid cell i, j. */
   public byte cellKind(int i, int j) {
      return this.kind[i * this.nz + j];
   }

   /** Whether a plot's use is farmland (eased, not levelled). */
   public static boolean farmland(String use) {
      return "field".equals(use) || "orchard".equals(use) || "pasture".equals(use) || "vineyard".equals(use) || "woodlot".equals(use);
   }

   /** Lots left on the land as it lies (not levelled): the farmland's, and a pirate cove's water and cave pieces. */
   public static boolean natural(String use) {
      return farmland(use) || "pier".equals(use) || "walk".equals(use) || "wreck".equals(use) || "cave".equals(use) || "cavechest".equals(use);
   }

   /**
    * The target height between the grid points (blocks). (1m.76: by a bank the split is the nearest cell's, a wall: a bank's
    * block at the bank's level, the street's beside it from the street's cells alone, not drawn down toward the bank.)
    */
   public double target(double x, double z) {
      if (this.bank != null) {
         int i = (int)Math.round((x - this.minX) / STEP);
         int j = (int)Math.round((z - this.minZ) / STEP);
         if (i >= 0 && j >= 0 && i < this.nx && j < this.nz) {
            float b = this.bank[i * this.nz + j];
            return Float.isNaN(b) ? this.bilinearOffBanks(x, z) : b;
         }
      }

      return this.bilinear(this.target, x, z);
   }

   /** 1m.76: the target between the grid points from the corners that are no bank's (all of them where none is). */
   private double bilinearOffBanks(double x, double z) {
      double gx = Math.max(0.0, Math.min(this.nx - 1.000001, (x - this.minX) / STEP));
      double gz = Math.max(0.0, Math.min(this.nz - 1.000001, (z - this.minZ) / STEP));
      int i = (int)gx;
      int j = (int)gz;
      double fx = gx - i;
      double fz = gz - j;
      int[] cells = {i * this.nz + j, (i + 1) * this.nz + j, i * this.nz + j + 1, (i + 1) * this.nz + j + 1};
      double[] ws = {(1.0 - fx) * (1.0 - fz), fx * (1.0 - fz), (1.0 - fx) * fz, fx * fz};
      double sum = 0.0;
      double wsum = 0.0;
      for (int k = 0; k < 4; k++) {
         if (Float.isNaN(this.bank[cells[k]])) {
            sum += this.target[cells[k]] * ws[k];
            wsum += ws[k];
         }
      }

      return wsum > 1e-9 ? sum / wsum : this.bilinear(this.target, x, z);
   }

   /** How strongly the land is shaped to the target here (0: left as it is). */
   public double weight(double x, double z) {
      return this.bilinear(this.weight, x, z);
   }

   /** A plot's terrace height, or Integer.MIN_VALUE if it is not levelled. */
   public int terrace(int plot) {
      return this.terrace[plot];
   }

   /** Whether (x, z) lies on the grid (outside it the land is left alone). */
   public boolean covers(double x, double z) {
      return x >= this.minX && z >= this.minZ && x <= this.minX + (this.nx - 1) * STEP && z <= this.minZ + (this.nz - 1) * STEP;
   }

   /**
    * Whether the plan shapes or uses any land in the box [minX, maxX] x [minZ, maxZ]: town, streets, lots, fields or
    * the shaped margin (what another structure must not be built over).
    */
   public boolean uses(double minX, double minZ, double maxX, double maxZ) {
      int i0 = Math.max(0, (int)Math.floor((minX - this.minX) / STEP));
      int i1 = Math.min(this.nx - 1, (int)Math.ceil((maxX - this.minX) / STEP));
      int j0 = Math.max(0, (int)Math.floor((minZ - this.minZ) / STEP));
      int j1 = Math.min(this.nz - 1, (int)Math.ceil((maxZ - this.minZ) / STEP));
      for (int i = i0; i <= i1; i++) {
         for (int j = j0; j <= j1; j++) {
            int c = i * this.nz + j;
            byte k = this.kind[c];
            if (k == STREET || k == LOT || k == FARM || (k == NATURAL && this.weight[c] > 0.0f)) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Whether the town's own ground (streets, lots, its water: neither natural nor a field) lies within r blocks of x, z, so
    * that a wild tree standing there would spread its crown over it (the smoke run of 2026-11-14: a market town's streets
    * and lots under the crowns of 461 columns of oaks, birches and spruces from just off its edge, all within four blocks of
    * the natural ground; the trees on the ground itself were already left out).
    */
   public boolean builtWithin(double x, double z, double r) {
      // (A block's nearest cell centre is up to half a cell's diagonal from it.)
      double reach = r + STEP * Math.sqrt(0.5);
      int i0 = Math.max(0, (int)Math.floor((x - reach - this.minX) / STEP));
      int i1 = Math.min(this.nx - 1, (int)Math.ceil((x + reach - this.minX) / STEP));
      int j0 = Math.max(0, (int)Math.floor((z - reach - this.minZ) / STEP));
      int j1 = Math.min(this.nz - 1, (int)Math.ceil((z + reach - this.minZ) / STEP));
      for (int i = i0; i <= i1; i++) {
         for (int j = j0; j <= j1; j++) {
            byte k = this.kind[i * this.nz + j];
            double dx = this.minX + i * STEP - x;
            double dz = this.minZ + j * STEP - z;
            if (k != NATURAL && k != FARM && dx * dx + dz * dz <= reach * reach) {
               return true;
            }
         }
      }

      return false;
   }

   /** {minX, minZ, maxX, maxZ} in blocks. */
   public int[] bounds() {
      return new int[]{this.minX, this.minZ, this.minX + (this.nx - 1) * STEP, this.minZ + (this.nz - 1) * STEP};
   }

   private double bilinear(float[] a, double x, double z) {
      double gx = Math.max(0.0, Math.min(this.nx - 1.000001, (x - this.minX) / STEP));
      double gz = Math.max(0.0, Math.min(this.nz - 1.000001, (z - this.minZ) / STEP));
      int i = (int)gx;
      int j = (int)gz;
      double fx = gx - i;
      double fz = gz - j;
      double v00 = a[i * this.nz + j];
      double v10 = a[(i + 1) * this.nz + j];
      double v01 = a[i * this.nz + j + 1];
      double v11 = a[(i + 1) * this.nz + j + 1];
      return (v00 * (1.0 - fx) + v10 * fx) * (1.0 - fz) + (v01 * (1.0 - fx) + v11 * fx) * fz;
   }

   // ------------------------------------------------------------------ planning

   public static GroundPlan of(CityPlan plan, TerrainSource terrain) {
      return of(plan, terrain, false);
   }

   /** The same; `moatBed`: a moat town's (Atlas.Site.moat), its land round the outer wall flattened for the moat. */
   public static GroundPlan of(CityPlan plan, TerrainSource terrain, boolean moatBed) {
      return of(plan, terrain, moatBed, java.util.Map.of());
   }

   /** The same, the plots in `held` levelled at the heights given (a steep market's tiers, MarketTiers). */
   static GroundPlan of(CityPlan plan, TerrainSource terrain, boolean moatBed, java.util.Map<Integer, Integer> held) {
      double[] box = extent(plan);
      int minX = (int)Math.floor(box[0]) - MARGIN;
      int minZ = (int)Math.floor(box[1]) - MARGIN;
      int nx = (int)Math.ceil((box[2] + MARGIN - minX) / STEP) + 1;
      int nz = (int)Math.ceil((box[3] + MARGIN - minZ) / STEP) + 1;
      Builder builder = new Builder(plan, terrain, minX, minZ, nx, nz);
      builder.moatBed = moatBed;
      builder.held = held;
      return builder.build();
   }

   /** The extent of what is built: plots, walls, streets and squares (the roads out are clipped to it). */
   static double[] extent(CityPlan plan) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      List<List<double[]>> all = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         all.add(p.outline());
      }

      for (CityPlan.Wall w : plan.walls()) {
         all.add(w.line());
      }

      all.addAll(plan.streets());
      all.addAll(plan.squares());
      for (List<double[]> line : all) {
         double[] e = Shapes.box(line);
         b[0] = Math.min(b[0], e[0]);
         b[1] = Math.min(b[1], e[1]);
         b[2] = Math.max(b[2], e[2]);
         b[3] = Math.max(b[3], e[3]);
      }

      if (b[0] > b[2]) {
         return new double[]{plan.centreX() - 16, plan.centreZ() - 16, plan.centreX() + 16, plan.centreZ() + 16};
      }

      return b;
   }

   private static final class Builder {
      final CityPlan plan;
      final TerrainSource terrain;
      final int minX;
      final int minZ;
      final int nx;
      final int nz;
      final int n;
      final float[] natural;
      final boolean[] wet;
      final int[] plotOf;
      final boolean[] town;
      /**
       * Town cells that are town only for lying inside the outer wall (or a palisade): no plot, no square, no street
       * within reach, no house beside them. Levelled lawn, not paving (the 38th list's 1j.34, 1j.31, 1j.32: the wedge
       * a town's wall closes between its houses and its castle was one bare paved plateau with lamp posts).
       */
      final boolean[] lawn;
      final boolean[] farm;
      final int[] wardOf;
      final boolean[] ramp;
      /** Whether the land round the outer wall is flattened for a moat (see moatBed), and the cells it flattened. */
      boolean moatBed;
      /** Plots levelled at a height given them (MarketTiers), held there as a great building is. */
      java.util.Map<Integer, Integer> held = java.util.Map.of();
      final boolean[] bed;
      float bedLevel;
      final List<Way> ways = new ArrayList<>();
      final List<double[]> bends = new ArrayList<>();

      Builder(CityPlan plan, TerrainSource terrain, int minX, int minZ, int nx, int nz) {
         this.plan = plan;
         this.terrain = terrain;
         this.minX = minX;
         this.minZ = minZ;
         this.nx = nx;
         this.nz = nz;
         this.n = nx * nz;
         this.natural = new float[this.n];
         this.wet = new boolean[this.n];
         this.plotOf = new int[this.n];
         this.town = new boolean[this.n];
         this.lawn = new boolean[this.n];
         this.farm = new boolean[this.n];
         this.wardOf = new int[this.n];
         this.ramp = new boolean[this.n];
         this.bed = new boolean[this.n];
      }

      double x(int i) {
         return this.minX + i * STEP;
      }

      double z(int j) {
         return this.minZ + j * STEP;
      }

      GroundPlan build() {
         for (int i = 0; i < this.nx; i++) {
            for (int j = 0; j < this.nz; j++) {
               int c = i * this.nz + j;
               this.natural[c] = (float)this.terrain.height(this.x(i), this.z(j));
               this.wet[c] = this.terrain.water(this.x(i), this.z(j));
            }
         }

         this.classify();
         float[] smooth = this.blur(this.natural, 4);
         float[] t = this.plateaus(smooth);
         if (this.moatBed) {
            this.moatBed(t, smooth);
         }

         this.naturalise(t);
         int[] terrace = this.terraces(t);
         this.landmarkPads(t, terrace);
         if (TERRACES.get()) {
            this.streetTerraces(t, terrace);
         }
         this.relaxStreets(t);
         this.castleRamps(t);
         this.gatePads(t);
         this.bankLevel = this.banks(t);
         this.limitSteps(t);
         // (The band's lots and fields' ends back at its level: the terraces gave a lot reaching into the band its own
         // height. Its streets keep theirs: the ramps to the gates' bridges, and the gates' pads whatever lies under them
         // (the user's 0w.19, 0w.21: a field's end under a pad dropped the land off a drawbridge 3 blocks).)
         // (And its bare ground, which the streets' smoothing drew up toward the town's: once fields' ends filled most of
         // it, but since the pens stand near the wall (the 29th list's 1a.17) a hilly moat town's band rose 3 blocks along
         // a side and lost its moat.)
         for (int c = 0; c < this.n; c++) {
            if (this.bed[c] && !this.ramp[c]) {
               t[c] = this.bedLevel;
            }
         }

         // (A lot the street terraces cut too deep after all: dropped, its land back as it lies.)
         this.dropDeep(terrace);
         this.dropFar(terrace);
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && terrace[p] == Integer.MIN_VALUE && !this.bed[c] && !this.ramp[c] && !this.wet[c] && !natural(this.plan.plots().get(p).use())) {
               t[c] = this.natural[c];
            }
         }

         // (A town lot inside a citadel's (CastleSpare's, 1m.30): its cells are the citadel's, so its house stands at the
         // citadel's level, the ground it is built on, not the land's under its middle (the batch of 2026-11-20,
         // DoorLandingTest, RoughLandTest). Last, so nothing moves it again.)
         this.spareAtCitadel(terrace);
         float[] w = this.fade(t);
         byte[] kind = new byte[this.n];
         for (int c = 0; c < this.n; c++) {
            kind[c] = this.wet[c] ? WATER : this.ramp[c] ? STREET : this.farm[c] && !this.town[c] ? FARM : this.plotOf[c] >= 0 && this.town[c] ? LOT
               : this.town[c] && !this.lawn[c] ? STREET : NATURAL;
         }

         float[] penLevel = new float[this.n];
         float[] penWeight = new float[this.n];
         java.util.Map<List<double[]>, Float> pens = new java.util.IdentityHashMap<>();
         this.pens(w, penLevel, penWeight, pens);
         GroundPlan made = new GroundPlan(this.minX, this.minZ, this.nx, this.nz, t, w, kind, terrace, this.ramp, this.bed, this.ways, this.bends, this.farmLevels(),
            penLevel, penWeight, pens);
         made.lotsCapped = this.countOf(this.capped, terrace, false);
         made.lotsLeftOut = this.countOf(this.leftOut, terrace, true);
         made.lotsLeftOutByPairs = this.leftOutByPairs;
         made.castleBase = this.castleBase(t);
         made.bank = this.bankLevel;
         made.castleCuts = made.castleBase == null ? null : this.castleCuts(made.castleBase, t);
         made.shore = CASTLE_SHORE.get() ? this.shoreCaps() : null;
         made.shoreHold = made.shore == null ? null : this.shoreHold;
         return made;
      }

      /**
       * 1m.13 (the user's 2026-11-19 list, "castle terrain near water should be smoothed as well, it looks very blocky"; in
       * the save a castle's orchard lawn stood level at 80 to the sea at 62 on the land's own stone cliff; the user's pick of
       * 2026-11-20, "Slope it to the water"): per cell of a castle's land (its ward, its citadel lot) within SHORE_EASE of
       * water, off every building's footprint by FOOT_KEEP, every wall by WALL_KEEP and the ways' ramps, the cap a block
       * over the water's surface beside it and SHORE_SLOPE a block higher going in; null when there is none.
       */
      float[] shoreCaps() {
         List<List<double[]>> grounds = new ArrayList<>();
         for (CityPlan.Ward w : this.plan.wards()) {
            if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3) {
               grounds.add(w.outline());
            }
         }

         for (CityPlan.Plot p : this.plan.plots()) {
            if ("citadel".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
               grounds.add(p.outline());
            }
         }

         if (grounds.isEmpty()) {
            return null;
         }

         int[] dist = new int[this.n];
         float[] surface = new float[this.n];
         Arrays.fill(dist, Integer.MAX_VALUE);
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         for (int c = 0; c < this.n; c++) {
            if (this.wet[c] && !this.bed[c]) {
               double s = this.terrain.waterSurface(this.x(c / this.nz), this.z(c % this.nz));
               if (!Double.isNaN(s)) {
                  dist[c] = 0;
                  surface[c] = (float)s;
                  queue.add(c);
               }
            }
         }

         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (dist[c] >= SHORE_EASE) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && dist[nb] == Integer.MAX_VALUE) {
                  dist[nb] = dist[c] + 1;
                  surface[nb] = surface[c];
                  queue.add(nb);
               }
            }
         }

         // 1n.13 (SHORE_RING): how many cells each cell lies from the castle's land (its ward, its citadel lot), out to the
         // fade's reach. In the save the slope stopped at the ward's line: the land eased toward the castle's lawn beyond it
         // (the fade) stood as a ridge over the slope and in the sea, faced in stone (ChunkLayout.terraceFaces), and the
         // lawn's blocks at the line whose nearest cell lay outside it kept the lawn's height, a wall a block thick.
         boolean ring = SHORE_RING.get();
         int[] from = ring ? this.castleDistance() : null;
         float[] out = null;
         for (int c = 0; c < this.n; c++) {
            if (this.wet[c] && !ring || dist[c] >= SHORE_EASE || this.ramp[c] || this.bed[c]) {
               continue;
            }

            double x = this.x(c / this.nz);
            double z = this.z(c % this.nz);
            boolean on = false;
            for (int k = 0; k < grounds.size() && !on; k++) {
               on = Shapes.inside(grounds.get(k), x, z);
            }

            // (With the ring: the cells beside the castle's land, its edge, and the land and water round it out to the
            // fade's reach that are no other lot's or street's: their ground eases from the slope into the land.)
            boolean inside = on;
            if (ring && !on && from[c] != Integer.MAX_VALUE) {
               on = from[c] <= 1 || !this.town[c] || this.wet[c];
            }

            if (!on || this.kept(x, z)) {
               continue;
            }

            if (out == null) {
               out = new float[this.n];
               Arrays.fill(out, Float.NaN);
               this.shoreHold = ring ? new float[this.n] : null;
            }

            out[c] = surface[c] + 1.0f + Math.max(0, dist[c] - 1) * STEP * SHORE_SLOPE;
            if (ring) {
               // (Held fully on the castle's land and its edge, easing off over the fade's reach beyond: not the fade's own
               // weight, which is nought on the water's cells, so the blocks of the castle's land at the water's edge kept
               // most of the land's height, a column of it standing over the slope's foot.)
               double u = inside || from[c] <= 1 ? 1.0 : 1.0 - (from[c] - 1.0) / FADE_CELLS;
               this.shoreHold[c] = (float)(u <= 0.0 ? 0.0 : u * u * (3.0 - 2.0 * u));
            }
         }

         return out;
      }

      /** 1n.13: per cell, how fully the land holds to the shore's slope (shoreCaps, with SHORE_RING), else null. */
      float[] shoreHold;

      /**
       * 1n.13: per cell, how many cells it lies from the castle's land (its ward's cells, its citadel lot's; 0 on it), out
       * to FADE_CELLS; Integer.MAX_VALUE beyond.
       */
      int[] castleDistance() {
         int[] from = new int[this.n];
         Arrays.fill(from, Integer.MAX_VALUE);
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         for (int c = 0; c < this.n; c++) {
            if (this.wardOf[c] >= 0 && "castle".equals(this.plan.wards().get(this.wardOf[c]).type())
               || this.plotOf[c] >= 0 && "citadel".equals(this.plan.plots().get(this.plotOf[c]).landmark())) {
               from[c] = 0;
               queue.add(c);
            }
         }

         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (from[c] >= FADE_CELLS) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && from[nb] == Integer.MAX_VALUE) {
                  from[nb] = from[c] + 1;
                  queue.add(nb);
               }
            }
         }

         return from;
      }

      /** 1m.13: whether (x, z) lies on or by a building's footprint (FOOT_KEEP) or a wall's line (WALL_KEEP). */
      private boolean kept(double x, double z) {
         for (CityPlan.Plot p : this.plan.plots()) {
            List<double[]> f = p.footprint();
            if (f != null && f.size() >= 3 && (Shapes.inside(f, x, z) || Shapes.edge(x, z, f) < FOOT_KEEP)) {
               return true;
            }
         }

         for (CityPlan.Wall w : this.plan.walls()) {
            if (w.line().size() >= 2 && Shapes.edge(x, z, w.line()) < WALL_KEEP) {
               return true;
            }
         }

         return false;
      }

      /**
       * 1k.47 (the user's pick of 2026-11-16, "Dress the cut as terraces"): the cells round a castle's ground (its ward, its
       * citadel lot) out to CASTLE_REACH, not under its platform, each with the platform's height (the nearest castle
       * cell's); NaN elsewhere. Where the land there stands CASTLE_CUT or more over the ground eased toward the plan (the
       * fade blending a hill down to the platform in one steep bare slope), ChunkLayout.castleTerrace lays it in terraces.
       */
      float[] castleBase(float[] t) {
         float[] base = new float[this.n];
         Arrays.fill(base, Float.NaN);
         int[] dist = new int[this.n];
         Arrays.fill(dist, Integer.MAX_VALUE);
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         for (int c = 0; c < this.n; c++) {
            boolean castle = this.wardOf[c] >= 0 && "castle".equals(this.plan.wards().get(this.wardOf[c]).type())
               || this.plotOf[c] >= 0 && "citadel".equals(this.plan.plots().get(this.plotOf[c]).landmark());
            if (castle && this.town[c] && !this.wet[c]) {
               dist[c] = 0;
               base[c] = t[c];
               queue.add(c);
            }
         }

         boolean any = false;
         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (dist[c] >= CASTLE_REACH) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && dist[nb] == Integer.MAX_VALUE && !this.wet[nb]) {
                  dist[nb] = dist[c] + 1;
                  base[nb] = base[c];
                  queue.add(nb);
                  any = true;
               }
            }
         }

         for (int c = 0; c < this.n; c++) {
            if (dist[c] == 0 || dist[c] == Integer.MAX_VALUE || t[c] < base[c] - 1.0f) {
               base[c] = Float.NaN;
            }
         }

         return any ? base : null;
      }

      /**
       * 1k.47: the cells of `base` (castleBase) whose land stands CASTLE_CUT or more over the target, and the cells of
       * `base` beside them: whole patches, so the terraces do not come and go block by block.
       */
      boolean[] castleCuts(float[] base, float[] t) {
         boolean[] cut = new boolean[this.n];
         for (int c = 0; c < this.n; c++) {
            cut[c] = !Float.isNaN(base[c]) && this.natural[c] - t[c] >= CASTLE_CUT;
         }

         boolean[] grown = cut.clone();
         for (int c = 0; c < this.n; c++) {
            if (cut[c]) {
               for (int nb : this.neighbours(c)) {
                  if (nb >= 0 && !Float.isNaN(base[nb])) {
                     grown[nb] = true;
                  }
               }
            }
         }

         return grown;
      }

      /** The farmland's own levels (see GroundPlan.farm): fields smoothed, pens their mean; NaN elsewhere. */
      float[] farmLevels() {
         float[] out = new float[this.n];
         Arrays.fill(out, Float.NaN);
         float[] smooth = this.blur(this.natural, FARM_STEP_CELLS);
         List<CityPlan.Plot> plots = this.plan.plots();
         double[] sum = new double[plots.size()];
         int[] count = new int[plots.size()];
         for (int c = 0; c < this.n; c++) {
            if (this.farm[c] && !this.town[c] && !this.wet[c] && this.plotOf[c] >= 0) {
               sum[this.plotOf[c]] += this.natural[c];
               count[this.plotOf[c]]++;
            }
         }

         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (!this.farm[c] || this.town[c] || this.wet[c] || p < 0) {
               continue;
            }

            String use = plots.get(p).use();
            if ("field".equals(use)) {
               out[c] = smooth[c];
            } else if ("pasture".equals(use) && count[p] > 0) {
               out[c] = (float)(sum[p] / count[p]);
            }
         }

         return out;
      }

      /**
       * The pens' levelled ground (see GroundPlan.penLevel): a pen out of town (its cells farmland, not town, not water)
       * at the mean of the land under it, and with it the free land round it (no plot's, no town's, no water, no road's
       * within ROAD_CLEAR, outside the town's eased ground `fade`) to APRON cells out, the nearest pen's where two
       * reach; each cell's weight its distance in from the levelled ground's edge (another pen's ground an edge too)
       * over WEIGHT_CELLS, at most 1. A pen's wall stands on its level, and the land round it eases in beyond.
       */
      void pens(float[] fade, float[] level, float[] weight, java.util.Map<List<double[]>, Float> means) {
         Arrays.fill(level, Float.NaN);
         List<CityPlan.Plot> plots = this.plan.plots();
         double[] sum = new double[plots.size()];
         int[] count = new int[plots.size()];
         int[] owner = new int[this.n];
         Arrays.fill(owner, -1);
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && this.farm[c] && !this.town[c] && !this.wet[c] && "pasture".equals(plots.get(p).use())) {
               sum[p] += this.natural[c];
               count[p]++;
               owner[c] = p;
            }
         }

         for (int p = 0; p < plots.size(); p++) {
            if (count[p] > 0) {
               means.put(plots.get(p).outline(), (float)(sum[p] / count[p]));
            }
         }

         if (means.isEmpty()) {
            return;
         }

         boolean[] road = new boolean[this.n];
         for (List<double[]> r : this.plan.roads()) {
            this.along(r, ROAD_CLEAR, c -> road[c] = true);
         }

         int[] apron = owner.clone();
         int[] best = new int[this.n];
         Arrays.fill(best, Integer.MAX_VALUE);
         for (int i = 0; i < this.nx; i++) {
            for (int j = 0; j < this.nz; j++) {
               int c = i * this.nz + j;
               if (owner[c] < 0) {
                  continue;
               }

               for (int di = -APRON; di <= APRON; di++) {
                  for (int dj = -APRON; dj <= APRON; dj++) {
                     int a = i + di;
                     int b = j + dj;
                     int d2 = di * di + dj * dj;
                     if (a < 0 || b < 0 || a >= this.nx || b >= this.nz || d2 > APRON * APRON) {
                        continue;
                     }

                     int q = a * this.nz + b;
                     if (owner[q] < 0 && this.plotOf[q] < 0 && !this.town[q] && !this.wet[q] && !road[q] && fade[q] < 0.01f && d2 < best[q]) {
                        best[q] = d2;
                        apron[q] = owner[c];
                     }
                  }
               }
            }
         }

         for (int i = 0; i < this.nx; i++) {
            for (int j = 0; j < this.nz; j++) {
               int c = i * this.nz + j;
               if (apron[c] < 0) {
                  continue;
               }

               int near = (WEIGHT_CELLS + 1) * (WEIGHT_CELLS + 1);
               for (int di = -WEIGHT_CELLS; di <= WEIGHT_CELLS; di++) {
                  for (int dj = -WEIGHT_CELLS; dj <= WEIGHT_CELLS; dj++) {
                     int a = i + di;
                     int b = j + dj;
                     int d2 = di * di + dj * dj;
                     if (d2 < near && (a < 0 || b < 0 || a >= this.nx || b >= this.nz || apron[a * this.nz + b] != apron[c])) {
                        near = d2;
                     }
                  }
               }

               level[c] = means.get(plots.get(apron[c]).outline());
               weight[c] = (float)Math.min(1.0, Math.sqrt(near) / WEIGHT_CELLS);
            }
         }
      }

      /** Whether cell c lies in a lot of a building with a template (a pillagers' building, Prebuilt). */
      private boolean templateLot(int c) {
         if (this.plotOf[c] < 0) {
            return false;
         }

         CityPlan.Plot plot = this.plan.plots().get(this.plotOf[c]);
         return "landmark".equals(plot.use()) && plot.landmark() != null && Prebuilt.has(plot.landmark());
      }

      /** Which plot each cell is in, which walled ward, and which cells are town or farmland. */
      void classify() {
         Arrays.fill(this.plotOf, -1);
         Arrays.fill(this.wardOf, -1);
         List<CityPlan.Plot> plots = this.plan.plots();
         for (int p = 0; p < plots.size(); p++) {
            CityPlan.Plot plot = plots.get(p);
            boolean farmland = natural(plot.use());
            int index = p;
            this.fill(plot.outline(), c -> {
               if (this.plotOf[c] < 0) {
                  this.plotOf[c] = index;
               }

               if (farmland) {
                  this.farm[c] = true;
               } else {
                  this.town[c] = true;
               }
            });
         }

         List<CityPlan.Ward> wards = this.plan.wards();
         for (int k = 0; k < wards.size(); k++) {
            CityPlan.Ward ward = wards.get(k);
            if (ward.walled() && !"water".equals(ward.type())) {
               int index = k;
               this.fill(ward.outline(), c -> this.wardOf[c] = index);
            }
         }

         // Inside the outer wall (or a palisade) is town; so are the streets and squares near the houses.
         boolean[] before = this.town.clone();
         boolean[] walled = new boolean[this.n];
         for (CityPlan.Wall wall : this.plan.walls()) {
            if ("outer".equals(wall.kind()) || "palisade".equals(wall.kind())) {
               this.fill(wall.line(), c -> {
                  this.town[c] = true;
                  walled[c] = true;
               });
            }
         }

         boolean[] near = new boolean[this.n];
         for (List<double[]> sq : this.plan.squares()) {
            this.fill(sq, c -> {
               this.town[c] = true;
               near[c] = true;
            });
         }

         for (List<double[]> street : this.plan.streets()) {
            this.along(street, 3.0, c -> {
               if (!this.farm[c]) {
                  this.town[c] = true;
                  near[c] = true;
               }
            });
         }

         // The gaps between houses (the streets and lanes) are town too: two blocks round every town plot.
         boolean[] grown = this.town.clone();
         boolean[] beside = new boolean[this.n];
         for (int i = 0; i < this.nx; i++) {
            for (int j = 0; j < this.nz; j++) {
               int c = i * this.nz + j;
               if (!this.town[c] || this.plotOf[c] < 0) {
                  continue;
               }

               for (int di = -2; di <= 2; di++) {
                  for (int dj = -2; dj <= 2; dj++) {
                     int a = i + di;
                     int b = j + dj;
                     if (a >= 0 && b >= 0 && a < this.nx && b < this.nz && !this.farm[a * this.nz + b]) {
                        grown[a * this.nz + b] = true;
                        beside[a * this.nz + b] = true;
                     }
                  }
               }
            }
         }

         // (An outpost's open ground inside its palisade off the streets and the green is grass right up to its lots, not
         // a street four blocks round each: the 39th list's 1k.7, the user's "theres alot of wasted settlement path in
         // pillager outposts, remove those"; its buildings' ways in are their own paths, ChunkLayout.structurePath.)
         // (The 39th list's 1k.9, "trim extra settlement path for all pillager settlements": a fortress's and a citadel's
         // open ground too, inside their walls and out, their buildings' ways in their own paths (fortresses' streets 35% ->
         // 22% of their streets and lots, citadels' 39% -> 33%, as many buildings and doors joined; PillagerPathsTest). A
         // scout camp and a war camp keep their rings: they have no streets but them, and as lawn a war camp's ring left 23
         // of its 34 buildings no way in, a ring a cell wide the same. The pirates' sites as before.)
         String tier = this.plan.tier();
         boolean camp = "outpost".equals(tier) || "fortress".equals(tier) || "citadel".equals(tier);
         boolean wide = "fortress".equals(tier) || "citadel".equals(tier);
         for (int c = 0; c < this.n; c++) {
            this.lawn[c] = (walled[c] || wide) && !before[c] && !near[c] && (camp || !beside[c]) && this.plotOf[c] < 0 && this.wardOf[c] < 0;
         }

         System.arraycopy(grown, 0, this.town, 0, this.n);
         for (int c = 0; c < this.n; c++) {
            if (this.wet[c]) {
               this.town[c] = false;
               this.farm[c] = false;
            }
         }
      }

      interface Cell {
         void at(int c);
      }

      /** Calls back every cell whose middle lies inside the polygon. */
      void fill(List<double[]> poly, Cell f) {
         if (poly.size() < 3) {
            return;
         }

         double[] b = Shapes.box(poly);
         int i0 = Math.max(0, (int)Math.floor((b[0] - this.minX) / STEP));
         int i1 = Math.min(this.nx - 1, (int)Math.ceil((b[2] - this.minX) / STEP));
         int j0 = Math.max(0, (int)Math.floor((b[1] - this.minZ) / STEP));
         int j1 = Math.min(this.nz - 1, (int)Math.ceil((b[3] - this.minZ) / STEP));
         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               if (Shapes.inside(poly, this.x(i), this.z(j))) {
                  f.at(i * this.nz + j);
               }
            }
         }
      }

      /** Calls back every cell within `r` blocks of a polyline. */
      void along(List<double[]> line, double r, Cell f) {
         if (line.size() < 2) {
            return;
         }

         double[] b = Shapes.box(line);
         int i0 = Math.max(0, (int)Math.floor((b[0] - r - this.minX) / STEP));
         int i1 = Math.min(this.nx - 1, (int)Math.ceil((b[2] + r - this.minX) / STEP));
         int j0 = Math.max(0, (int)Math.floor((b[1] - r - this.minZ) / STEP));
         int j1 = Math.min(this.nz - 1, (int)Math.ceil((b[3] + r - this.minZ) / STEP));
         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               if (Shapes.polyline(this.x(i), this.z(j), line) <= r) {
                  f.at(i * this.nz + j);
               }
            }
         }
      }

      /** A box blur of radius r cells, twice (about a Gaussian), over dry cells only. */
      float[] blur(float[] a, int r) {
         float[] cur = a;
         for (int pass = 0; pass < 2; pass++) {
            float[] tmp = new float[this.n];
            for (int i = 0; i < this.nx; i++) {
               for (int j = 0; j < this.nz; j++) {
                  double s = 0.0;
                  int k = 0;
                  for (int d = -r; d <= r; d++) {
                     int ii = i + d;
                     if (ii >= 0 && ii < this.nx && !this.wet[ii * this.nz + j]) {
                        s += cur[ii * this.nz + j];
                        k++;
                     }
                  }

                  tmp[i * this.nz + j] = k == 0 ? cur[i * this.nz + j] : (float)(s / k);
               }
            }

            float[] out = new float[this.n];
            for (int i = 0; i < this.nx; i++) {
               for (int j = 0; j < this.nz; j++) {
                  double s = 0.0;
                  int k = 0;
                  for (int d = -r; d <= r; d++) {
                     int jj = j + d;
                     if (jj >= 0 && jj < this.nz && !this.wet[i * this.nz + jj]) {
                        s += tmp[i * this.nz + jj];
                        k++;
                     }
                  }

                  out[i * this.nz + j] = k == 0 ? tmp[i * this.nz + j] : (float)(s / k);
               }
            }

            cur = out;
         }

         return cur;
      }

      /** Ward plateaus inside the walls, the smoothed land elsewhere in town, fields eased, the rest as it is. */
      float[] plateaus(float[] smooth) {
         int wards = this.plan.wards().size();
         double[] sum = new double[wards];
         double[] max = new double[wards];
         Arrays.fill(max, -Double.MAX_VALUE);
         int[] count = new int[wards];
         for (int c = 0; c < this.n; c++) {
            if (this.wardOf[c] >= 0 && !this.wet[c]) {
               sum[this.wardOf[c]] += smooth[c];
               max[this.wardOf[c]] = Math.max(max[this.wardOf[c]], smooth[c]);
               count[this.wardOf[c]]++;
            }
         }

         // (Suburbs eased toward the land's wider lie, user, 2026-10-14: "stronger terrain adaptation for rougher terrains
         // like desert": dunes and broken slopes outside the walls stood as they were under each lot.)
         float[] wide = this.blur(this.natural, 10);

         float[] t = new float[this.n];
         for (int c = 0; c < this.n; c++) {
            double v;
            double limit;
            if (this.wet[c]) {
               v = this.natural[c];
               limit = 0.0;
            } else if (this.town[c] && this.wardOf[c] >= 0 && count[this.wardOf[c]] > 0) {
               CityPlan.Ward ward = this.plan.wards().get(this.wardOf[c]);
               double mean = sum[this.wardOf[c]] / count[this.wardOf[c]];
               if ("castle".equals(ward.type())) {
                  // The castle on a raised mound: one level platform, halfway from its mean to its highest ground
                  // (user, 2026-10-13: raised wards on a raised foundation, a proper path up to them), at most
                  // CASTLE_MOUND over its mean.
                  v = mean + Math.min(CASTLE_MOUND, (max[this.wardOf[c]] - mean) * 0.5);
               } else {
                  v = mean + (smooth[c] - mean) * 0.35;
               }

               limit = 32.0;
            } else if (this.town[c]) {
               v = wide[c] + (smooth[c] - wide[c]) * 0.5;
               limit = 12.0;
            } else {
               v = this.natural[c];
               limit = 0.0;
            }

            t[c] = (float)Math.max(this.natural[c] - limit, Math.min(this.natural[c] + limit, v));
         }

         return t;
      }

      /**
       * A moat town's ground round its outer wall (0s.10; the user, 2026-10-15: "flatten a good enough area" for a moat):
       * the band outside the wall where the moat and its berms lie, and MOAT_MARGIN beyond, at one height (the band's
       * middle height), as far as MOAT_LIFT from the land; town ground from then on (levelled, the land beyond faded into
       * it), the fields' ends there too (bed: ChunkLayout lays them as grass at that height). Water keeps its own.
       */
      void moatBed(float[] t, float[] smooth) {
         List<double[]> outer = null;
         for (CityPlan.Wall w : this.plan.walls()) {
            outer = "outer".equals(w.kind()) && w.line().size() >= 3 ? w.line() : outer;
         }

         if (outer == null) {
            return;
         }

         double band = WallLayout.profile("outer", this.plan.tier()).thickness() / 2.0 + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + MOAT_MARGIN;
         List<Integer> cells = new ArrayList<>();
         List<Float> heights = new ArrayList<>();
         for (int i = 0; i < this.nx; i++) {
            for (int j = 0; j < this.nz; j++) {
               int c = i * this.nz + j;
               if (this.wet[c] || Shapes.inside(outer, this.x(i), this.z(j)) || Shapes.edge(this.x(i), this.z(j), outer) > band) {
                  continue;
               }

               cells.add(c);
               heights.add(smooth[c]);
            }
         }

         if (cells.isEmpty()) {
            return;
         }

         java.util.Collections.sort(heights);
         float level = Math.round(heights.get(heights.size() / 2));
         this.bedLevel = level;
         for (int c : cells) {
            if (Math.abs(level - this.natural[c]) <= MOAT_LIFT) {
               t[c] = level;
               this.town[c] = true;
               this.bed[c] = true;
            }
         }
      }

      /**
       * Plateau naturalising (M4-13): the town's ground in whole blocks; a patch of fewer than 12 cells at its own
       * height takes the height of the neighbouring patch it shares the longest border with. Twice.
       */
      void naturalise(float[] t) {
         for (int c = 0; c < this.n; c++) {
            if (this.town[c]) {
               t[c] = Math.round(t[c]);
            }
         }

         int[] region = new int[this.n];
         for (int round = 0; round < 2; round++) {
            Arrays.fill(region, -1);
            int next = 0;
            for (int s = 0; s < this.n; s++) {
               if (!this.town[s] || region[s] >= 0) {
                  continue;
               }

               // Flood the patch at this height.
               List<Integer> cells = new ArrayList<>();
               ArrayDeque<Integer> queue = new ArrayDeque<>();
               queue.add(s);
               region[s] = next;
               while (!queue.isEmpty()) {
                  int c = queue.poll();
                  cells.add(c);
                  for (int nb : this.neighbours(c)) {
                     if (nb >= 0 && this.town[nb] && region[nb] < 0 && t[nb] == t[s]) {
                        region[nb] = next;
                        queue.add(nb);
                     }
                  }
               }

               next++;
               if (cells.size() >= 12) {
                  continue;
               }

               // The height it borders most.
               java.util.Map<Float, Integer> border = new java.util.HashMap<>();
               for (int c : cells) {
                  for (int nb : this.neighbours(c)) {
                     if (nb >= 0 && this.town[nb] && t[nb] != t[s]) {
                        border.merge(t[nb], 1, Integer::sum);
                     }
                  }
               }

               float best = t[s];
               int bestCount = 0;
               for (var e : border.entrySet()) {
                  if (e.getValue() > bestCount || e.getValue() == bestCount && e.getKey() < best) {
                     best = e.getKey();
                     bestCount = e.getValue();
                  }
               }

               for (int c : cells) {
                  if (Math.abs(best - this.natural[c]) <= 32.0) {
                     t[c] = best;
                  }
               }
            }
         }
      }

      int[] neighbours(int c) {
         int i = c / this.nz;
         int j = c % this.nz;
         return new int[]{i > 0 ? c - this.nz : -1, i < this.nx - 1 ? c + this.nz : -1, j > 0 ? c - 1 : -1, j < this.nz - 1 ? c + 1 : -1};
      }

      /** The value of a grid at the nearest dry cell to (x, z), or NaN off the grid or in the water. */
      double at(float[] t, double x, double z) {
         int i = (int)Math.round((x - this.minX) / STEP);
         int j = (int)Math.round((z - this.minZ) / STEP);
         if (i < 0 || j < 0 || i >= this.nx || j >= this.nz || this.wet[i * this.nz + j]) {
            return Double.NaN;
         }

         return t[i * this.nz + j];
      }

      /**
       * No cliffs in the streets (user, 2026-10-13: a proper path up to every raised ward, in every settlement):
       * neighbouring street cells differ by at most two blocks (one block a block, a slab or a stair), the street
       * pulled into a longer ramp where the relaxation left it steeper. Terraces stay as they are.
       */
      void limitSteps(float[] t) {
         List<Integer> free = new ArrayList<>();
         // (1k.27, the user: "castle gate path getting blocked by terrace smoothing, fix that": a street cell within
         // RAMP_EASE cells of a way's cells (a castle's approach, a ramp to a gate) is held to the streets beside it, the
         // lots at its sides not pulling it, and keeps to the way's own slope (a block a cell) from the way's height there,
         // so the street ahead of the way's foot eases up to its own level instead of rising into a mound over it.)
         int[] near = new int[this.n];
         float[] nearAt = new float[this.n];
         for (int c = 0; c < this.n; c++) {
            if (!this.ramp[c]) {
               continue;
            }

            int ci = c / this.nz;
            int cj = c % this.nz;
            for (int di = -RAMP_EASE; di <= RAMP_EASE; di++) {
               for (int dj = -RAMP_EASE; dj <= RAMP_EASE; dj++) {
                  int i = ci + di;
                  int j = cj + dj;
                  int d = Math.max(Math.abs(di), Math.abs(dj));
                  if (i >= 0 && j >= 0 && i < this.nx && j < this.nz && (near[i * this.nz + j] == 0 || d < near[i * this.nz + j])) {
                     near[i * this.nz + j] = d;
                     nearAt[i * this.nz + j] = t[c];
                  }
               }
            }
         }

         for (int c = 0; c < this.n; c++) {
            // (A great building's pad too: level where nothing presses on it, but no cliff at its edge to the streets
            // round it, two pads at different heights or a street hemmed in by lots.)
            // (1m.76: a bank keeps its lot's level, and bounds no street: the street stands over it on its wall.)
            if (this.town[c] && this.plotOf[c] < 0 && !this.wet[c] && !this.ramp[c] && !this.bank(c)) {
               free.add(c);
            }
         }

         for (int sweep = 0; sweep < 40; sweep++) {
            boolean changed = false;
            for (int c : free) {
               double lo = -Double.MAX_VALUE;
               double hi = Double.MAX_VALUE;
               // (The street's own neighbours apart: where it cannot meet both them and the lots beside it, a lot
               // ten over the next across one street (a castle's mound), it stays walkable along itself, the user's
               // 0v.5, "upper segments not getting propper paths", and the lot stands over it on its retaining wall.)
               double sLo = -Double.MAX_VALUE;
               double sHi = Double.MAX_VALUE;
               // (A terraced street's cells (streetTerraces) held to the streets beside them only: level across, a lot
               // over or under them on its retaining wall.)
               boolean held = (this.terraced != null && this.terraced[c]) || near[c] > 0;
               for (int nb : this.neighbours(c)) {
                  if (nb >= 0 && this.town[nb] && !this.wet[nb] && !(held && this.plotOf[nb] >= 0) && !this.bank(nb)) {
                     lo = Math.max(lo, t[nb] - 2.0);
                     hi = Math.min(hi, t[nb] + 2.0);
                     if (this.plotOf[nb] < 0) {
                        sLo = Math.max(sLo, t[nb] - 2.0);
                        sHi = Math.min(sHi, t[nb] + 2.0);
                     }
                  }
               }

               double v = lo <= hi ? Math.max(lo, Math.min(hi, t[c])) : sLo <= sHi ? Math.max(sLo, Math.min(sHi, (lo + hi) / 2.0)) : (lo + hi) / 2.0;
               v = Math.max(this.natural[c] - 32.0, Math.min(this.natural[c] + 32.0, v));
               if (near[c] > 0) {
                  v = Math.max(nearAt[c] - near[c], Math.min(nearAt[c] + near[c], v));
               }

               if (Math.abs(v - t[c]) > 1e-3) {
                  t[c] = (float)v;
                  changed = true;
               }
            }

            if (!changed) {
               break;
            }
         }

         this.streetEnvelope(t, free);
      }

      /**
       * After limitSteps' sweeps, which on a steep scarp whose lots are left out or capped (1o.9: lots within LOT_REACH of the
       * ground round them) can swing to and fro without settling, a street of 4 and 5 blocks a step between them
       * (StreetClimbTest, the core1201a build): each street cell set midway between the highest level at or under its own
       * and the lowest at or over it that keep it within two blocks of every street neighbour, walking the streets. Both
       * keep to two blocks a step, so their middle does; where the sweeps settled, both are the cell's own level.
       */
      void streetEnvelope(float[] t, List<Integer> free) {
         if (!STREET_ENVELOPE.get()) {
            return;
         }

         boolean[] in = new boolean[this.n];
         for (int c : free) {
            in[c] = true;
         }

         float[] under = this.envelope(t, free, in, true);
         float[] over = this.envelope(t, free, in, false);
         for (int c : free) {
            t[c] = (under[c] + over[c]) / 2.0F;
         }
      }

      /** `down`: the highest levels at or under t whose free neighbours differ by at most two blocks; else the lowest at or over it. */
      private float[] envelope(float[] t, List<Integer> free, boolean[] in, boolean down) {
         float[] e = t.clone();
         java.util.PriorityQueue<float[]> queue = new java.util.PriorityQueue<>((a, b) -> down ? Float.compare(a[0], b[0]) : Float.compare(b[0], a[0]));
         for (int c : free) {
            queue.add(new float[]{e[c], c});
         }

         while (!queue.isEmpty()) {
            float[] q = queue.poll();
            int c = (int)q[1];
            if (q[0] != e[c]) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb < 0 || !in[nb]) {
                  continue;
               }

               float bound = down ? e[c] + 2.0F : e[c] - 2.0F;
               if (down ? e[nb] > bound : e[nb] < bound) {
                  e[nb] = bound;
                  queue.add(new float[]{bound, nb});
               }
            }
         }

         return e;
      }

      /**
       * A level pad through every gate but a castle's (user, 2026-10-13: "nearby surroundings ground should be the same
       * height as the door sits on for the gates"; gates were found with a step under the door and terraced fill right
       * inside): level at the ground at the gate itself for 4 blocks either side of the wall (GATE_APRON outside a
       * town's or bigger settlement's outer gate), as wide as the opening and a block more each side, then easing back to
       * the planned ground at no more than a block in GATE_EASE. Its cells are street. The gate's floor (`WallLayout`) is read at the same spot, so the door stands on the pad.
       */
      /** Blocks of way per block of climb as a gate's pad eases back to the planned ground, and the most it takes. */
      static final double GATE_EASE = 2.0;
      /**
       * Level with the gate's floor this far either side of its wall's line: past the gatehouse (which reaches 5.5), so
       * the first step of the way up or down is on the street, where it gets its stair (user, 2026-10-15: "the stair ramp
       * from it is starting with 1 block and a stair making it not walkable"; it was 4, inside the gatehouse).
       */
      static final double GATE_LEVEL = 7.0;
      static final double GATE_EASE_MAX = 24.0;
      /** Blocks of level ground before a town's (or bigger settlement's) outer gate: the moat's berm and water, and 2. */
      static final double GATE_APRON = ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 6.0;

      /**
       * A gate's pad as gatePads lays it, for the planner to keep the great buildings' squares off (Landmarks.onGatePad):
       * {half its width inside the wall, its reach inside, half its width outside, its reach outside}, in blocks, where
       * the land climbs `climb` blocks between the gate and the square (the ease back at a block in GATE_EASE).
       * `outer`: an outer wall's gate; `square`: its wall along a world axis there (a city's or capital's barbican).
       */
      static double[] gatePad(String tier, boolean outer, boolean square, double climb) {
         double ease = Math.max(4.0, Math.min(GATE_EASE_MAX, climb * GATE_EASE));
         boolean apron = outer && ("town".equals(tier) || WallLayout.big(tier));
         double levelOut = apron ? Math.max(GATE_APRON, GATE_LEVEL) : GATE_LEVEL;
         double halfOut = 5.0;
         double reachOut = Math.max(GATE_LEVEL, levelOut) + ease;
         if (outer && square && WallLayout.big(tier)) {
            double[] size = WallLayout.barbicanSize(tier);
            halfOut = Math.max(halfOut, size[1] + 1.0);
            reachOut = size[0] + Math.max(5.0, GATE_APRON) + 1.0 + ease;
         }

         return new double[]{5.0, GATE_LEVEL + ease, halfOut, reachOut};
      }

      void gatePads(float[] t) {
         List<GateHouses.House> houses = GateHouses.of(this.plan);
         // (A pillagers' site's palisade is drawn round its buildings' lots after they are chosen, its gates where the roads
         // pass, so a lot by a road often stands by a gate: the pad took its columns nearest the road and about 1 site in 10
         // had a building with no room for its template. Their lots keep their own ground, but round a gatehouse's box.)
         boolean pillager = java.util.Arrays.stream(com.settlements2.core.city.archetype.Tier.values()).anyMatch(k -> k.pillager && k.id.equals(this.plan.tier()));
         for (CityPlan.Wall w : this.plan.walls()) {
            if ("castle".equals(w.kind()) || w.line().size() < 3) {
               continue;
            }

            for (double[] g : w.gates()) {
               double floor = this.at(t, g[0], g[1]);
               if (Double.isNaN(floor)) {
                  continue;
               }

               floor = Math.round(floor);
               double[] u = WallLayout.tangent(w.line(), g);
               double nx = -u[1];
               double nz = u[0];
               double half = 5.0;
               // (A spiked gatehouse's whole width level, and PAD more: GateHouses.)
               for (GateHouses.House h : houses) {
                  if (Fast.hypot(h.gx() - g[0], h.gz() - g[1]) < 1.0) {
                     half = Math.max(half, h.half() + GateHouses.PAD);
                  }
               }

               // Level for GATE_LEVEL blocks each side of the wall, and before the outer gates of towns and up for an apron as
               // deep as the moat's berm and water and 2 more (user, 2026-10-14: "uneven and not flat drawbridge"):
               // a moat's drawbridge, laid at the gate's floor, meets level ground at both ends.
               boolean apron = "outer".equals(w.kind()) && ("town".equals(this.plan.tier()) || WallLayout.big(this.plan.tier()));
               double levelOut = apron ? Math.max(GATE_APRON, GATE_LEVEL) : GATE_LEVEL;
               double reach = Math.max(GATE_LEVEL, levelOut) + GATE_EASE_MAX;
               // A barbican's court (cities' and capitals' square outer gates) is level with the gate out to its front
               // gate and a little past it; `outward` is the way out of the town.
               boolean barbican = WallLayout.barbicanGate(this.plan.tier(), w, u[0], u[1]);
               double[] size = WallLayout.barbicanSize(this.plan.tier());
               double outward = Shapes.inside(w.line(), g[0] + nx * 3.0, g[1] + nz * 3.0) ? -1.0 : 1.0;
               // (Its level runs on past the court's front gate as far as a town gate's apron: the moat runs round the court
               // and its drawbridge leaves from that gate; the user's 0w.19, 0w.21, a deck ending on the eased ground 2 off.)
               double court = size[0] + Math.max(5.0, GATE_APRON);
               if (barbican) {
                  reach = court + 1.0 + GATE_EASE_MAX;
               }
               int i0 = Math.max(0, (int)Math.floor((g[0] - reach - this.minX) / STEP) - 1);
               int i1 = Math.min(this.nx - 1, (int)Math.ceil((g[0] + reach - this.minX) / STEP) + 1);
               int j0 = Math.max(0, (int)Math.floor((g[1] - reach - this.minZ) / STEP) - 1);
               int j1 = Math.min(this.nz - 1, (int)Math.ceil((g[1] + reach - this.minZ) / STEP) + 1);
               for (int i = i0; i <= i1; i++) {
                  for (int j = j0; j <= j1; j++) {
                     int c = i * this.nz + j;
                     double rx = this.x(i) - g[0];
                     double rz = this.z(j) - g[1];
                     double out = (rx * nx + rz * nz) * outward;
                     double across = Math.abs(out);
                     double side = Math.abs(rx * u[0] + rz * u[1]);
                     if (barbican && out > 0.0 && side <= size[1] + 1.0) {
                        // In the court and to an apron past its front: level; beyond, easing back.
                        across = out <= court ? 0.0 : 4.0 + out - court;
                     } else if (side > half || across > reach) {
                        continue;
                     }

                     if (pillager && this.templateLot(c) && houses.stream().noneMatch(h -> h.inside(rx + g[0], rz + g[1], GateHouses.PAD))) {
                        continue;
                     }

                     // A gate on the shore opens onto a landing (user, 2026-10-13: "uneven terrain near gates reaching
                     // shore"): the pad reaches up to 6 blocks over the water, which the builder fills (not in rivers).
                     boolean landing = this.wet[c] || Double.isNaN(t[c]);
                     if (landing && across > 6.0) {
                        continue;
                     }

                     // Then easing back to the planned ground at most a block in GATE_EASE (user, 2026-10-14: "stairs
                     // that are too steep leading to and from the gate": a block a block, or more, where the land
                     // fell away fast).
                     double orig = landing ? floor : t[c];
                     double ease = Math.max(4.0, Math.min(GATE_EASE_MAX, Math.abs(orig - floor) * GATE_EASE));
                     double level = out > 0.0 && !(barbican && side <= size[1] + 1.0) ? levelOut : GATE_LEVEL;
                     double f = landing ? 0.0 : Math.max(0.0, Math.min(1.0, (across - level) / ease));
                     if (f >= 1.0) {
                        continue;
                     }

                     t[c] = (float)(floor + (orig - floor) * f);
                     this.wet[c] = false;
                     this.ramp[c] = true;
                     this.town[c] = true;
                  }
               }
            }
         }
      }

      /**
       * The way up to each castle's gate (castle step G1, CA-11; the user's G-layout, 2026-10-20: "the gate up at the
       * castle's level", the climb moved out of the bailey onto a grand stair with a cart ramp beside it): the gate's
       * floor is the castle's platform, a level pad through the wall (4 out to 3 in, as wide as the gate and a block
       * more each side), and the climb is the way out to the town (`approach`, at most a block in two). Where the land
       * outside falls away or rises faster than that, the gate stands partway and the rest is a ramp inside (the user's
       * "the inside ramp only ... where any climb is left"; user, 2026-10-13: the gate of a separately walled part on
       * higher ground was blocked by its platform's fill): rising evenly from the gate to the platform over up to twice
       * that climb (at most a block a block; `Squaring` keeps the first 16 blocks clear of buildings). Its cells are
       * street, whatever lot they cross.
       */
      void castleRamps(float[] t) {
         for (CityPlan.Wall w : this.plan.walls()) {
            if (!"castle".equals(w.kind()) || w.line().size() < 3) {
               continue;
            }

            List<double[]> line = w.line();
            for (double[] g : w.gates()) {
               double[] u = WallLayout.tangent(line, g);
               double nx = -u[1];
               double nz = u[0];
               if (!Shapes.inside(line, g[0] + nx * 4.0, g[1] + nz * 4.0)) {
                  nx = -nx;
                  nz = -nz;
                  if (!Shapes.inside(line, g[0] + nx * 4.0, g[1] + nz * 4.0)) {
                     continue;
                  }
               }

               double outside = this.at(t, g[0] - nx * 6.0, g[1] - nz * 6.0);
               double platform = -Double.MAX_VALUE;
               for (double d = 6.0; d <= 24.0; d += 2.0) {
                  double v = this.at(t, g[0] + nx * d, g[1] + nz * d);
                  if (!Double.isNaN(v) && Shapes.inside(line, g[0] + nx * d, g[1] + nz * d)) {
                     platform = Math.max(platform, v);
                  }
               }

               if (Double.isNaN(outside)) {
                  continue;
               }

               // The gate at the castle's level, unless the way out cannot take the whole climb at APPROACH_SLOPE: then
               // as far toward the town's level as it must be. (The way to the gate from the town is laid whether or
               // not the castle stands higher.)
               double level = platform == -Double.MAX_VALUE ? Math.round(outside) : Math.round(platform);
               double[] way = this.reach(t, g, -nx, -nz, level);
               if (way.length > 2 && this.bend(t, line, g, -nx, -nz, level)) {
                  way = this.reach(t, g, -nx, -nz, level);
               }

               double end = way[0] > 6.0 ? way[1] : outside;
               double take = way[0] > 6.0 ? Math.max(0.0, way[0] - APPROACH_TOP) * APPROACH_SLOPE : 1.0;
               double floor = Math.abs(end - level) <= take ? level : Math.round(end + Math.signum(level - end) * take);
               this.approach(t, g, u, -nx, -nz, floor);
               if (platform == -Double.MAX_VALUE) {
                  continue;
               }

               double climb = Math.abs(platform - floor) <= 1.0 ? 0.0 : platform - floor;
               double start = 3.0; // through the wall, level
               double length = climb == 0.0 ? 0.0
                  : Math.max(Math.abs(climb), Math.min(2.0 * Math.abs(climb), com.settlements2.core.city.fabric.Squaring.CASTLE_APPROACH - start));
               double half = 4.0 + 1.0;
               int i0 = Math.max(0, (int)Math.floor((Math.min(g[0] - nx * 4.0, g[0] + nx * (start + length)) - half - this.minX) / STEP) - 1);
               int i1 = Math.min(this.nx - 1, (int)Math.ceil((Math.max(g[0] - nx * 4.0, g[0] + nx * (start + length)) + half - this.minX) / STEP) + 1);
               int j0 = Math.max(0, (int)Math.floor((Math.min(g[1] - nz * 4.0, g[1] + nz * (start + length)) - half - this.minZ) / STEP) - 1);
               int j1 = Math.min(this.nz - 1, (int)Math.ceil((Math.max(g[1] - nz * 4.0, g[1] + nz * (start + length)) + half - this.minZ) / STEP) + 1);
               for (int i = i0; i <= i1; i++) {
                  for (int j = j0; j <= j1; j++) {
                     int c = i * this.nz + j;
                     double rx = this.x(i) - g[0];
                     double rz = this.z(j) - g[1];
                     double in = rx * nx + rz * nz;
                     double side = rx * u[0] + rz * u[1];
                     if (this.wet[c] || in < -4.0 || in > start + length || Math.abs(side) > half) {
                        continue;
                     }

                     double f = length == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, (in - start) / length));
                     t[c] = (float)(floor + climb * f);
                     this.ramp[c] = true;
                     this.town[c] = true;
                  }
               }

               if (climb != 0.0) {
                  // (The ramp inside, paved and dressed: castle step G2c, CastleWay.)
                  this.ways.add(new Way(g[0], g[1], nx, nz, u[0], u[1], (int)Math.round(floor), start + length, platform, true));
               }
            }
         }
      }

      /**
       * The way to a castle's gate from the town (user, 2026-10-14: "wards/building segments with different elevations
       * should have proper pathing to them"; a castle gate stood fifteen blocks over the ward below it, with nothing
       * but its own pad leading out, and a gate moved along the wall the castle shares with the town has no street to
       * it at all): straight out from the gate (ox, oz) to the first street that can be reached at a block up or down
       * for two along (at most APPROACH_MAX out, or as far as the dry land goes), level with the gate's floor to
       * APPROACH_TOP out, then sloping evenly to that street. As wide as the gate's pad (5 either side) to APPROACH_TOP,
       * then (castle step G2) the grand stair's lanes: from 5 on the stair's side to 9 on the cart ramp's, the ramp on
       * the side with fewer lots beside it (`CastleWay`). Its cells are street, whatever lot they cross (`Squaring`
       * keeps the first 32 blocks clear of buildings). Nothing is laid where a street already lies at the gate.
       */
      void approach(float[] t, double[] g, double[] u, double ox, double oz, double floor) {
         double[] way = this.reach(t, g, ox, oz, floor);
         double length = way[0];
         double end = way[1];
         if (length <= 6.0) {
            return;
         }

         // The cart ramp's side: the one with fewer lots beside the way.
         int[] lots = new int[2];
         for (double d = APPROACH_TOP; d <= length; d += STEP) {
            for (int k = 0; k < 2; k++) {
               double s = (k == 0 ? 1.0 : -1.0) * 7.0;
               int i = (int)Math.round((g[0] + ox * d + u[0] * s - this.minX) / STEP);
               int j = (int)Math.round((g[1] + oz * d + u[1] * s - this.minZ) / STEP);
               if (i >= 0 && j >= 0 && i < this.nx && j < this.nz && this.plotOf[i * this.nz + j] >= 0 && !this.ramp[i * this.nz + j]) {
                  lots[k]++;
               }
            }
         }

         double sign = lots[1] < lots[0] ? -1.0 : 1.0;
         double ux = u[0] * sign;
         double uz = u[1] * sign;
         double reach = CastleWay.EDGE + 1.5;
         int i0 = Math.max(0, (int)Math.floor((Math.min(g[0], g[0] + ox * length) - reach - this.minX) / STEP) - 1);
         int i1 = Math.min(this.nx - 1, (int)Math.ceil((Math.max(g[0], g[0] + ox * length) + reach - this.minX) / STEP) + 1);
         int j0 = Math.max(0, (int)Math.floor((Math.min(g[1], g[1] + oz * length) - reach - this.minZ) / STEP) - 1);
         int j1 = Math.min(this.nz - 1, (int)Math.ceil((Math.max(g[1], g[1] + oz * length) + reach - this.minZ) / STEP) + 1);
         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               int c = i * this.nz + j;
               double rx = this.x(i) - g[0];
               double rz = this.z(j) - g[1];
               double out = rx * ox + rz * oz;
               double side = rx * ux + rz * uz;
               // (The ramp's whole width and its kerb by the top landing too: a bigger castle's street on the green stood two
               // higher at the ramp's outer edge there, a drop with no step and no post for the top banner, Castles v2.)
               double far = CastleWay.EDGE + 1.5;
               if (this.wet[c] || out <= 4.0 || out > length || side < -5.0 || side > far) {
                  continue;
               }

               double f = length <= APPROACH_TOP ? 0.0 : Math.max(0.0, (out - APPROACH_TOP) / (length - APPROACH_TOP));
               t[c] = (float)(floor + (end - floor) * f);
               this.ramp[c] = true;
               this.town[c] = true;
            }
         }

         this.ways.add(new Way(g[0], g[1], ox, oz, ux, uz, (int)Math.round(floor), length, end, false));
      }

      /**
       * How far the way out from a castle's gate (ox, oz) runs from a floor: to the first street it reaches at
       * APPROACH_SLOPE, else as far as the dry land goes (at most APPROACH_MAX); {its length, the height at its end}.
       * Past APPROACH_MAX it runs on to APPROACH_FAR over the castle's own land and open ground only (no other lot, no
       * town wall crossed), and only when it reaches a street there (the user's 32nd list, 1d.7, "castle path not
       * connecting to the main path": a capital's avenue ended 64 out on its green, the plaza 10 beyond and lower).
       */
      double[] reach(float[] t, double[] g, double ox, double oz, double floor) {
         double length = 0.0;
         double end = floor;
         double[] capped = null;
         double[] first = null;
         for (double d = 6.0; d <= APPROACH_FAR; d += STEP) {
            int i = (int)Math.round((g[0] + ox * d - this.minX) / STEP);
            int j = (int)Math.round((g[1] + oz * d - this.minZ) / STEP);
            if (i < 0 || j < 0 || i >= this.nx || j >= this.nz || this.wet[i * this.nz + j] || Float.isNaN(t[i * this.nz + j])) {
               break;
            }

            int c = i * this.nz + j;
            if (d > APPROACH_MAX) {
               if (capped == null) {
                  capped = new double[]{length, end, 1.0};
               }

               if (this.plotOf[c] >= 0 && !this.castleWard(g[0] + ox * d, g[1] + oz * d) || this.wallBetween(g[0] + ox * 6.0, g[1] + oz * 6.0, g[0] + ox * d, g[1] + oz * d)) {
                  break;
               }
            }

            // (A way that has met its street runs on to APPROACH_MIN over what is free to it, the castle's land and street
            // ground, a slope it can take: LIST-38 1j.33, "very short castle gate path and entrance even though theres enough
            // space"; where it cannot, it ends at the first street, as before.)
            double take = d <= 6.0 ? 1.0 : Math.max(0.0, d - APPROACH_TOP) * APPROACH_SLOPE;
            if (first != null && (this.plotOf[c] >= 0 && !this.castleWard(g[0] + ox * d, g[1] + oz * d)
               || this.wallBetween(g[0] + ox * 6.0, g[1] + oz * 6.0, g[0] + ox * d, g[1] + oz * d)
               || d >= APPROACH_MIN && Math.abs(t[c] - floor) > take)) {
               return first;
            }

            length = d;
            end = t[c];
            // (A street at the gate's pad within a block: nothing laid, as before; else level to APPROACH_TOP first.)
            if (this.town[c] && this.plotOf[c] < 0 && !this.ramp[c] && Math.abs(t[c] - floor) <= take) {
               if (d >= APPROACH_MIN) {
                  return new double[]{length, end};
               }

               if (first == null) {
                  first = new double[]{length, end};
               }
            } else if (first != null && d >= APPROACH_MIN) {
               return new double[]{length, end};
            }
         }

         return first != null ? first : capped != null ? capped : new double[]{length, end};
      }

      /**
       * A castle way's bend (the user's 32nd list, 1d.7, "castle path not connecting to the main path", pick "Bend the
       * path", "from where the straight path ends, a second path leg turns and runs to the nearest street"): where the
       * way straight out of the gate reaches no street (`reach` capped: the gate faces away from the town), it ends at a
       * spot on its line (every 4 blocks from its top landing to APPROACH_MAX out, where its slope lets it stop) and a
       * street turns from there straight on to one of the town's streets (a street cell BEND_OFF or more from the gate
       * and in front of it, BEND_MAX at most): the farthest spot out whose leg does not run back toward the castle and
       * whose whole way is at most BEND_SLACK longer than the shortest (the castle's avenue kept as long as it can be),
       * else the shortest. Over the castle's own land and open ground only (no water, no field, no other lot,
       * BEND_CASTLE clear of the castle's wall, no town wall crossed but at its gate). Its cells become street
       * (`limitSteps` then gives it its steps on a slope; ChunkLayout paves it) and the way stops on it. Whether one was
       * laid.
       */
      boolean bend(float[] t, List<double[]> castle, double[] g, double ox, double oz, double level) {
         List<double[]> ends = new ArrayList<>();
         int r = (int)Math.ceil((APPROACH_MAX + BEND_MAX) / STEP);
         int gi = (int)Math.round((g[0] - this.minX) / STEP);
         int gj = (int)Math.round((g[1] - this.minZ) / STEP);
         for (int i = Math.max(0, gi - r); i <= Math.min(this.nx - 1, gi + r); i++) {
            for (int j = Math.max(0, gj - r); j <= Math.min(this.nz - 1, gj + r); j++) {
               int c = i * this.nz + j;
               double qx = this.x(i);
               double qz = this.z(j);
               if (this.town[c] && this.plotOf[c] < 0 && !this.ramp[c] && !this.wet[c] && Fast.hypot(qx - g[0], qz - g[1]) >= BEND_OFF
                  && (qx - g[0]) * ox + (qz - g[1]) * oz >= APPROACH_TOP) {
                  ends.add(new double[]{qx, qz});
               }
            }
         }

         List<double[]> tries = new ArrayList<>();
         for (double s = APPROACH_TOP + 4.0; s <= APPROACH_MAX; s += 4.0) {
            double px = g[0] + ox * s;
            double pz = g[1] + oz * s;
            double v = this.at(t, px, pz);
            if (Double.isNaN(v) || Math.abs(v - level) > Math.max(0.0, s - 3.0 - APPROACH_TOP) * APPROACH_SLOPE) {
               continue;
            }

            for (double[] q : ends) {
               double l = Fast.hypot(q[0] - px, q[1] - pz);
               if (l >= 8.0 && l <= BEND_MAX) {
                  tries.add(new double[]{s + l, px, pz, q[0], q[1]});
               }
            }
         }

         tries.sort((a, b) -> Double.compare(a[0], b[0]));
         double[] shortest = null;
         for (double[] k : tries) {
            if (this.bendClear(castle, k[1], k[2], k[3], k[4])) {
               shortest = k;
               break;
            }
         }

         if (shortest == null) {
            return false;
         }

         // (The farthest spot out within the slack, its leg not back toward the gate; by each spot its shortest leg.)
         double[] pick = shortest;
         double far = -1.0;
         for (double[] k : tries) {
            double s = (k[1] - g[0]) * ox + (k[2] - g[1]) * oz;
            if (k[0] > shortest[0] + BEND_SLACK) {
               break;
            }

            if (s > far && (k[3] - k[1]) * ox + (k[4] - k[2]) * oz >= 0.0 && this.bendClear(castle, k[1], k[2], k[3], k[4])) {
               far = s;
               pick = k;
            }
         }

         double[] p = {pick[1], pick[2]};
         double[] q = {pick[3], pick[4]};
         this.along(List.of(p, q), ChunkLayout.STREET_HALF, c -> {
            if (!this.wet[c]) {
               this.plotOf[c] = -1;
               this.town[c] = true;
            }
         });
         this.bends.add(new double[]{p[0], p[1], q[0], q[1]});
         return true;
      }

      /** Whether a bend's street from p to q (its paving's width) crosses only open ground and the castle's land (`bend`). */
      private boolean bendClear(List<double[]> castle, double px, double pz, double qx, double qz) {
         if (this.wallBetween(px, pz, qx, qz)) {
            return false;
         }

         List<CityPlan.Plot> plots = this.plan.plots();
         double l = Fast.hypot(qx - px, qz - pz);
         double ux = (qx - px) / l;
         double uz = (qz - pz) / l;
         // (Its last few blocks are on the street it joins.)
         for (double d = 0.0; d <= l - 4.0; d += 1.0) {
            for (double a = -ChunkLayout.STREET_HALF; a <= ChunkLayout.STREET_HALF; a += 1.0) {
               double x = px + ux * d - uz * a;
               double z = pz + uz * d + ux * a;
               int i = (int)Math.round((x - this.minX) / STEP);
               int j = (int)Math.round((z - this.minZ) / STEP);
               if (i < 0 || j < 0 || i >= this.nx || j >= this.nz || Shapes.inside(castle, x, z) || Shapes.edge(x, z, castle) < BEND_CASTLE) {
                  return false;
               }

               int c = i * this.nz + j;
               if (this.wet[c] || this.farm[c] && !this.town[c]) {
                  return false;
               }

               if (this.plotOf[c] >= 0) {
                  CityPlan.Plot p = plots.get(this.plotOf[c]);
                  if (!"castle".equals(p.ward()) && !"citadel".equals(p.landmark())) {
                     return false;
                  }
               }
            }
         }

         return true;
      }

      /** Whether (x, z) is on a castle's ward (walled or not: its green round the castle's wall is). */
      private boolean castleWard(double x, double z) {
         for (CityPlan.Ward w : this.plan.wards()) {
            if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3 && Shapes.inside(w.outline(), x, z)) {
               return true;
            }
         }

         return false;
      }

      /**
       * Whether a town wall (not the castle's) stands between two points, one inside its ring and the other not, with no
       * gate of its on the line between them (an old town's ring wall the way runs through at its gate).
       */
      private boolean wallBetween(double ax, double az, double bx, double bz) {
         for (CityPlan.Wall w : this.plan.walls()) {
            if ("castle".equals(w.kind()) || w.line().size() < 3 || Shapes.inside(w.line(), ax, az) == Shapes.inside(w.line(), bx, bz)) {
               continue;
            }

            boolean gated = false;
            for (double[] gate : w.gates()) {
               gated |= Shapes.segment(gate[0], gate[1], new double[]{ax, az}, new double[]{bx, bz}) <= 3.0;
            }

            if (!gated) {
               return true;
            }
         }

         return false;
      }

      /** Every town lot whose middle lies in a citadel's lot, not the castle's own: the citadel's terrace. */
      void spareAtCitadel(int[] terrace) {
         List<CityPlan.Plot> plots = this.plan.plots();
         for (int q = 0; q < plots.size(); q++) {
            CityPlan.Plot citadel = plots.get(q);
            if (!"citadel".equals(citadel.landmark()) || citadel.outline() == null || citadel.outline().size() < 3 || terrace[q] == Integer.MIN_VALUE) {
               continue;
            }

            for (int p = 0; p < plots.size(); p++) {
               CityPlan.Plot plot = plots.get(p);
               if (p == q || "citadel".equals(plot.landmark()) || "castle".equals(plot.ward()) || plot.outline() == null || plot.outline().size() < 3
                  || terrace[p] == Integer.MIN_VALUE) {
                  continue;
               }

               double[] mid = Shapes.centre(plot.outline());
               if (Shapes.inside(citadel.outline(), mid[0], mid[1])) {
                  terrace[p] = terrace[q];
               }
            }
         }
      }

      /** Each town plot one level terrace (level with its street); farmland plots stay eased. */
      int[] terraces(float[] t) {
         List<CityPlan.Plot> plots = this.plan.plots();
         double[] sum = new double[plots.size()];
         int[] count = new int[plots.size()];
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && !this.wet[c]) {
               sum[p] += t[c];
               count[p]++;
            }
         }

         int[] terrace = new int[plots.size()];
         for (int p = 0; p < plots.size(); p++) {
            CityPlan.Plot plot = plots.get(p);
            if (natural(plot.use())) {
               terrace[p] = Integer.MIN_VALUE;
               continue;
            }

            if (plot.front() != null && plot.front().size() == 2 && count[p] > 0) {
               // Level with its street (user, 2026-10-13: every building reachable by a proper path): the height of
               // the ground at the middle of its street side; the rest of the lot stands raised or sunk behind it.
               double fx = (plot.front().get(0)[0] + plot.front().get(1)[0]) / 2.0;
               double fz = (plot.front().get(0)[1] + plot.front().get(1)[1]) / 2.0;
               double front = this.at(t, fx, fz);
               terrace[p] = (int)Math.round(Double.isNaN(front) ? sum[p] / count[p] : front);
            } else if (count[p] > 0) {
               // (No front, a garden or a yard: level with the streets round it where any are, not its own mean: 1m.32,
               // the user 2026-11-19, "wierd terrain inside settlements, been seeing these alot currently"; a garden
               // stood 8-10 over the streets on three sides on stone retaining walls.)
               double streets = STREET_LEVEL.get() ? this.streetsRound(t, plot.outline(), p) : Double.NaN;
               terrace[p] = (int)Math.round(Double.isNaN(streets) ? sum[p] / count[p] : streets);
            } else {
               double[] c = Shapes.centre(plot.outline());
               terrace[p] = (int)Math.round(this.terrain.height(c[0], c[1]));
            }
         }

         for (java.util.Map.Entry<Integer, Integer> e : this.held.entrySet()) {
            if (e.getKey() < terrace.length && terrace[e.getKey()] != Integer.MIN_VALUE) {
               terrace[e.getKey()] = e.getValue();
            }
         }

         this.relaxTerraces(terrace);
         // (The lots too deep in the land dropped, the rest relaxed again without them, until none is: 1j.28.)
         for (int round = 0; round < 8 && this.dropDeep(terrace) + this.dropFar(terrace) > 0; round++) {
            this.relaxTerraces(terrace);
         }

         this.dropDeep(terrace);
         this.dropFar(terrace);
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && terrace[p] != Integer.MIN_VALUE && !this.wet[c]) {
               t[c] = terrace[p];
            }
         }

         return terrace;
      }

      /**
       * Drops (leaves unlevelled, its building out and its land as it lies) each house lot whose level lies more than
       * CUT_MAX under the highest of its own natural ground (the user's 1j.28: "move if deep, else terrace"; a lot cannot be
       * raised instead, its street's level would leave it). Great buildings (landmarks) too: none
       * is left sunk in a pit. Returns how many lots it dropped.
       */
      /** Whether a plot is the castle's (its ward's or its citadel), kept on its mound by dropDeep. */
      static boolean castle(CityPlan.Plot plot) {
         return "castle".equals(plot.ward()) || "citadel".equals(plot.landmark());
      }

      int dropDeep(int[] terrace) {
         double[] top = new double[terrace.length];
         Arrays.fill(top, -Double.MAX_VALUE);
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && !this.wet[c]) {
               top[p] = Math.max(top[p], this.natural[c]);
            }
         }

         // (Never the castle's: its citadel and its ward's lots are its mound, cut and raised on purpose; dropped, the castle
         // was not built and its wall stood round nothing, smoke core1114e's market_town 48.)
         List<CityPlan.Plot> plots = this.plan.plots();
         int dropped = 0;
         for (int p = 0; p < terrace.length; p++) {
            if (castle(plots.get(p)) || this.held.containsKey(p)) {
               continue;
            }

            if (terrace[p] != Integer.MIN_VALUE && top[p] - terrace[p] > CUT_MAX) {
               terrace[p] = Integer.MIN_VALUE;
               dropped++;
            }
         }

         return dropped;
      }

      /**
       * 1o.9 (the user: "some structure terrace adaptations are also making these wied blocky terrain": a treadwheel crane's
       * lot raised about 15 blocks on a sheer wall over a sandy slope; their answer "Cap at 6, stepped wall"): drops (leaves
       * its level moved into the reach, or where there is none left unlevelled, its building out and the slope natural) each
       * building lot whose level lies more than LOT_REACH over the lowest or under the highest of the natural ground round it (the cells just outside its outline: other lots', streets'
       * and open land's). Not the castle's, not a market tier's held level, not a small work or a spare garden that follows its
       * neighbours, no ramp's lot. Returns how many lots it moved or dropped.
       */
      int dropFar(int[] terrace) {
         if (!FOLLOW_LAND.get()) {
            return 0;
         }

         if (this.capped.length != terrace.length) {
            this.capped = new boolean[terrace.length];
            this.leftOut = new boolean[terrace.length];
         }

         double[] lo = new double[terrace.length];
         double[] hi = new double[terrace.length];
         Arrays.fill(lo, Double.MAX_VALUE);
         Arrays.fill(hi, -Double.MAX_VALUE);
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p < 0 || this.wet[c] || terrace[p] == Integer.MIN_VALUE) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && this.plotOf[nb] != p && !this.wet[nb]) {
                  lo[p] = Math.min(lo[p], this.natural[nb]);
                  hi[p] = Math.max(hi[p], this.natural[nb]);
               }
            }
         }

         List<CityPlan.Plot> plots = this.plan.plots();
         // (The markets and the great buildings that touch them are MarketTiers' business, its held levels: the steep market's
         // inn and guardhouse stand where its tiers are cut to meet them, MarketTiersTest.)
         boolean[] byMarket = new boolean[terrace.length];
         for (int m = 0; m < plots.size(); m++) {
            if (!"market".equals(plots.get(m).landmark()) || plots.get(m).outline() == null || plots.get(m).outline().size() < 3) {
               continue;
            }

            byMarket[m] = true;
            for (int q = 0; q < plots.size(); q++) {
               if (q != m && plots.get(q).outline() != null && plots.get(q).outline().size() >= 3 && (near(plots.get(q).outline(), plots.get(m).outline())
                  || near(plots.get(m).outline(), plots.get(q).outline()))) {
                  byMarket[q] = true;
               }
            }
         }

         double[] winLo = new double[terrace.length];
         double[] winHi = new double[terrace.length];
         Arrays.fill(winLo, Double.NaN);
         Arrays.fill(winHi, Double.NaN);
         int dropped = 0;
         for (int p = 0; p < terrace.length; p++) {
            if (terrace[p] == Integer.MIN_VALUE || byMarket[p] || castle(plots.get(p)) || this.held.containsKey(p) || this.follows(p) || lo[p] == Double.MAX_VALUE) {
               continue;
            }

            // (A level within LOT_REACH of all the ground round it, the lot's own nearest to it, where there is one; the building
            // left out where there is none: the ground round it spans more than twice the reach.)
            double floor = hi[p] - LOT_REACH;
            double ceil = lo[p] + LOT_REACH;
            if (Math.ceil(floor) > Math.floor(ceil)) {
               terrace[p] = Integer.MIN_VALUE;
               this.leftOut[p] = true;
               dropped++;
            } else {
               winLo[p] = Math.ceil(floor);
               winHi[p] = Math.floor(ceil);
               if (terrace[p] < floor || terrace[p] > ceil) {
                  terrace[p] = (int)Math.max(winLo[p], Math.min(winHi[p], terrace[p]));
                  this.capped[p] = true;
                  dropped++;
               }
            }
         }

         return dropped + this.relaxLots(terrace, winLo, winHi);
      }

      /** Pairs of building lots that touch (a corner within 1.5 blocks of the other's edge, as RoughLandTest reads them), not slivers. */
      private List<int[]> touching;

      /** How many lots relaxLots left out for standing more than LOT_REACH from a neighbour (kept to report how often). */
      int leftOutByPairs;

      private static double area(List<double[]> poly) {
         double s = 0.0;
         for (int i = 0; i < poly.size(); i++) {
            double[] a = poly.get(i);
            double[] b = poly.get((i + 1) % poly.size());
            s += a[0] * b[1] - b[0] * a[1];
         }

         return Math.abs(s) / 2.0;
      }

      /**
       * 1o.9 and RoughLandTest ("on a mountain's side lots are pulled toward each other"): after each lot has its window (dropFar), the
       * lots of a touching pair over LOT_REACH apart move a few rounds toward the mean of their touching neighbours, each kept inside
       * its own window (the others keep their level); where a touching pair
       * still stands more than LOT_REACH apart, the lot of the two with the narrower window (the bigger move if equal) is left out,
       * its building out and its slope natural. Returns how many lots it left out.
       */
      int relaxLots(int[] terrace, double[] winLo, double[] winHi) {
         List<CityPlan.Plot> plots = this.plan.plots();
         if (this.touching == null) {
            this.touching = new ArrayList<>();
            double[][] boxes = new double[terrace.length][];
            for (int p = 0; p < terrace.length; p++) {
               List<double[]> o = plots.get(p).outline();
               boxes[p] = o == null || o.size() < 3 || natural(plots.get(p).use()) || area(o) < 64.0 ? null : Shapes.box(o);
            }

            for (int p = 0; p < terrace.length; p++) {
               for (int q = p + 1; q < terrace.length; q++) {
                  if (boxes[p] == null || boxes[q] == null || boxes[p][0] > boxes[q][2] + 2 || boxes[q][0] > boxes[p][2] + 2 || boxes[p][1] > boxes[q][3] + 2
                     || boxes[q][1] > boxes[p][3] + 2) {
                     continue;
                  }

                  if (near(plots.get(p).outline(), plots.get(q).outline()) || near(plots.get(q).outline(), plots.get(p).outline())) {
                     this.touching.add(new int[]{p, q});
                  }
               }
            }
         }

         for (int round = 0; round < 6; round++) {
            double[] sum = new double[terrace.length];
            int[] count = new int[terrace.length];
            // (Only the lots of a touching pair over LOT_REACH apart move: the rest keep their level, the one they were given
            // with their street. Moving every lot toward its neighbours, as at first, set 121 of the hills city's 2029 lots a
            // block or two off their streets: each door's landing then lay in its street a step of two under or over it,
            // StreetTerraceTest, and a workshop raised beside a castle's way left a step of two at the way's foot,
            // CastleWayDitchTest; the core1201a build's slow tier.)
            boolean[] over = new boolean[terrace.length];
            for (int[] e : this.touching) {
               if (terrace[e[0]] != Integer.MIN_VALUE && terrace[e[1]] != Integer.MIN_VALUE) {
                  sum[e[0]] += terrace[e[1]];
                  sum[e[1]] += terrace[e[0]];
                  count[e[0]]++;
                  count[e[1]]++;
                  if (Math.abs(terrace[e[0]] - terrace[e[1]]) > LOT_REACH) {
                     over[e[0]] = true;
                     over[e[1]] = true;
                  }
               }
            }

            int[] next = terrace.clone();
            for (int p = 0; p < terrace.length; p++) {
               if (over[p] && terrace[p] != Integer.MIN_VALUE && !Double.isNaN(winLo[p]) && count[p] > 0) {
                  double mean = (sum[p] + terrace[p]) / (count[p] + 1);
                  next[p] = (int)Math.max(winLo[p], Math.min(winHi[p], Math.round(mean)));
               }
            }

            System.arraycopy(next, 0, terrace, 0, terrace.length);
         }

         int left = 0;
         for (int round = 0; round < 6; round++) {
            int before = left;
            for (int[] e : this.touching) {
               int a = e[0];
               int b = e[1];
               if (terrace[a] == Integer.MIN_VALUE || terrace[b] == Integer.MIN_VALUE || Math.abs(terrace[a] - terrace[b]) <= LOT_REACH) {
                  continue;
               }

               boolean ca = !Double.isNaN(winLo[a]);
               boolean cb = !Double.isNaN(winLo[b]);
               int drop = ca && cb ? winHi[a] - winLo[a] <= winHi[b] - winLo[b] ? a : b : ca ? a : cb ? b : -1;
               if (drop >= 0) {
                  terrace[drop] = Integer.MIN_VALUE;
                  this.leftOut[drop] = true;
                  left++;
               }
            }

            if (left == before) {
               break;
            }
         }

         this.leftOutByPairs += left;
         return left;
      }

      int countOf(boolean[] flags, int[] terrace, boolean gone) {
         int n = 0;
         for (int p = 0; p < flags.length && p < terrace.length; p++) {
            n += flags[p] && (terrace[p] == Integer.MIN_VALUE) == gone ? 1 : 0;
         }

         return n;
      }

      /** 1o.9: the lots whose level dropFar moved into the reach, and those it left out (kept to report how often). */
      boolean[] capped = new boolean[0];
      boolean[] leftOut = new boolean[0];

      /**
       * On steep land neighbouring lots pulled toward each other (user, 2026-10-14, asked about the mountains' cliffs
       * between lots: "relax terraces"): where two lots that touch stand more than LOT_STEP apart, each moves half the
       * excess toward the other, a lot never cut or filled past its ground's limits (32 inside the walls, 12 outside);
       * so the cliffs between terraces shrink, and a door may stand a step or two off its street (`ChunkLayout.steps`
       * builds the stairs). Gentle land is left as it was (no lots there are that far apart).
       */
      /** Whether plot p follows its neighbours' level (a small work, a landmark's spare garden: no building of its own to hold). */
      private boolean follows(int p) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         return plot.landmark() != null && SMALL_WORKS.contains(plot.landmark()) || "garden".equals(plot.use()) && plot.footprint() == null && !"park".equals(plot.ward());
      }

      /** Whether a corner of outline a stands within a block and a half of outline b's edge. */
      private static boolean near(List<double[]> a, List<double[]> b) {
         for (double[] v : a) {
            if (Shapes.edge(v[0], v[1], b) < 1.5) {
               return true;
            }
         }

         return false;
      }

      /**
       * The mean height of the streets just outside a lot's outline (cells STREET_PROBE blocks out from each block of its
       * edge, in town, on no plot, dry), or NaN with none round it.
       */
      double streetsRound(float[] t, List<double[]> outline, int self) {
         double sum = 0.0;
         int n = 0;
         double[] c = Shapes.centre(outline);
         for (int k = 0; k < outline.size(); k++) {
            double[] a = outline.get(k);
            double[] b = outline.get((k + 1) % outline.size());
            double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
            for (double s = 0.0; s <= len; s += STEP) {
               double x = a[0] + (b[0] - a[0]) * s / Math.max(1e-6, len);
               double z = a[1] + (b[1] - a[1]) * s / Math.max(1e-6, len);
               double dx = x - c[0];
               double dz = z - c[1];
               double d = Math.max(1e-6, Fast.hypot(dx, dz));
               int i = (int)Math.round((x + dx / d * STREET_PROBE - this.minX) / STEP);
               int j = (int)Math.round((z + dz / d * STREET_PROBE - this.minZ) / STEP);
               if (i < 0 || j < 0 || i >= this.nx || j >= this.nz) {
                  continue;
               }

               int q = i * this.nz + j;
               if (this.town[q] && this.plotOf[q] < 0 && !this.wet[q]) {
                  sum += t[q];
                  n++;
               }
            }
         }

         return n == 0 ? Double.NaN : sum / n;
      }

      void relaxTerraces(int[] terrace) {
         int plots = terrace.length;
         double[] lo = new double[plots];
         double[] hi = new double[plots];
         Arrays.fill(lo, -Double.MAX_VALUE);
         Arrays.fill(hi, Double.MAX_VALUE);
         java.util.Set<Long> pairs = new java.util.HashSet<>();
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p < 0 || terrace[p] == Integer.MIN_VALUE || this.wet[c]) {
               continue;
            }

            // (A small work's pad and a landmark's spare garden follow their neighbours, unbounded by their own ground: on a
            // scarp a latrine's trimmed pad stood more than 6 from the granary's beside it, and a tavern's garden from the
            // tavern, RoughLandTest after 1j.27; a cut too deep is dropped after, CUT_MAX.)
            if (!this.follows(p)) {
               double limit = this.wardOf[c] >= 0 ? 32.0 : 12.0;
               lo[p] = Math.max(lo[p], this.natural[c] - limit);
               hi[p] = Math.min(hi[p], this.natural[c] + limit);
            }
            for (int nb : this.neighbours(c)) {
               int q = nb >= 0 ? this.plotOf[nb] : -1;
               if (q >= 0 && q != p && terrace[q] != Integer.MIN_VALUE && !this.wet[nb]) {
                  pairs.add((long)Math.min(p, q) << 32 | Math.max(p, q));
               }
            }
         }

         // (Every lot is paired as well with every lot within a block and a half of it that shares no cell with it: a
         // latrine's small pad beside a granary had no cell on their common side, so nothing held it to the granary, 7 under
         // it, RoughLandTest after 1j.27; on the steep town replanned by the gateless-town fix a workshop stood 8 over the
         // washhouse beside it and a shop 8 under its neighbour the same way, 2026-11-29: it was only the lots that follow.)
         List<CityPlan.Plot> all = this.plan.plots();
         double[][] boxes = new double[plots][];
         for (int p = 0; p < plots; p++) {
            boxes[p] = terrace[p] == Integer.MIN_VALUE || all.get(p).outline() == null ? null : Shapes.box(all.get(p).outline());
         }

         for (int p = 0; p < plots; p++) {
            if (boxes[p] == null) {
               continue;
            }

            for (int q = p + 1; q < plots; q++) {
               if (boxes[q] == null || boxes[q][0] > boxes[p][2] + 1.5 || boxes[q][2] < boxes[p][0] - 1.5
                  || boxes[q][1] > boxes[p][3] + 1.5 || boxes[q][3] < boxes[p][1] - 1.5) {
                  continue;
               }

               // (But the castle's lots, its ward's and its citadel, only with a lot that follows, as before: the castle stands at
               // its own height, and held near every lot round it a test town's castle by the sea came 6 down, its shore's
               // slope standing in one-block ridges against the land behind, CastleShoreWallsTest thin walls 79 -> 121.)
               if (!this.follows(p) && !this.follows(q) && (castle(all.get(p)) || castle(all.get(q)))) {
                  continue;
               }

               if (near(all.get(p).outline(), all.get(q).outline()) || near(all.get(q).outline(), all.get(p).outline())) {
                  pairs.add((long)Math.min(p, q) << 32 | Math.max(p, q));
               }
            }
         }

         // Lots facing each other across a street (the user's 0v.5, "upper segments not getting propper paths leading to
         // them, so build a ramp connecting them": a ward's lots stood ten over the next ward's across their street, the
         // street a cliff): found through the street's cells, at most ACROSS cells; the street between climbs at most a
         // block a block (limitSteps), so they stand at most 2 a cell of street apart, less one.
         java.util.Map<Long, Integer> across = new java.util.HashMap<>();
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p < 0 || terrace[p] == Integer.MIN_VALUE || this.wet[c]) {
               continue;
            }

            boolean edge = false;
            for (int nb : this.neighbours(c)) {
               edge |= nb >= 0 && this.plotOf[nb] < 0 && this.town[nb] && !this.wet[nb];
            }

            if (!edge) {
               continue;
            }

            java.util.Map<Integer, Integer> seen = new java.util.HashMap<>();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            seen.put(c, 0);
            queue.add(c);
            while (!queue.isEmpty()) {
               int s = queue.poll();
               int d = seen.get(s);
               if (d >= ACROSS) {
                  continue;
               }

               for (int nb : this.neighbours(s)) {
                  if (nb < 0 || seen.containsKey(nb) || this.wet[nb]) {
                     continue;
                  }

                  int q = this.plotOf[nb];
                  if (q >= 0) {
                     if (q != p && d >= 1 && terrace[q] != Integer.MIN_VALUE) {
                        across.merge((long)Math.min(p, q) << 32 | Math.max(p, q), d + 1, Math::min);
                     }

                     continue;
                  }

                  if (this.town[nb]) {
                     seen.put(nb, d + 1);
                     queue.add(nb);
                  }
               }
            }
         }

         double[] level = new double[plots];
         for (int p = 0; p < plots; p++) {
            level[p] = terrace[p];
            // (A lot already past its limits keeps its level: it may only come nearer them.)
            lo[p] = Math.min(lo[p], level[p]);
            hi[p] = Math.max(hi[p], level[p]);
            // (A great building's lot stays level with its street, its neighbours moving instead: its way in is its
            // builder's need, the user's 0v.4, "make sure the important buildigns are not failing".)
            // (Not a market square or the castle's ward: no door to keep level, and a market held at its level stood
            // twenty under the workshops across its street on a scarp.)
            // (Nor the small works, a well, latrine or midden: a yard of their own, no way in to keep, and a latrine held 22
            // over a tavern across a short street made it a cliff on a scarp, StreetClimbTest, 2026-11-03. A steep market's
            // tiers are held at the heights MarketTiers gave them.)
            if (held(this.plan.plots().get(p)) || this.held.containsKey(p)) {
               lo[p] = level[p];
               hi[p] = level[p];
            }
         }

         List<long[]> list = new ArrayList<>();
         for (long k : pairs) {
            list.add(new long[]{k >> 32, k & 0xffffffffL, (long)(LOT_STEP * 10)});
         }

         for (java.util.Map.Entry<Long, Integer> e : across.entrySet()) {
            if (!pairs.contains(e.getKey())) {
               list.add(new long[]{e.getKey() >> 32, e.getKey() & 0xffffffffL, (long)(Math.max(LOT_STEP, 2.0 * e.getValue() - 1.0) * 10)});
            }
         }

         java.util.Map<Integer, List<Integer>> touch = new java.util.HashMap<>();
         for (long k : pairs) {
            touch.computeIfAbsent((int)(k >> 32), x -> new ArrayList<>()).add((int)(k & 0xffffffffL));
            touch.computeIfAbsent((int)(k & 0xffffffffL), x -> new ArrayList<>()).add((int)(k >> 32));
         }

         // (Across a street first, the lots that touch last: they keep the last word, LOT_STEP, as before.)
         list.sort((a, b) -> a[2] != b[2] ? Long.compare(b[2], a[2]) : a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
         for (int sweep = 0; sweep < 40; sweep++) {
            boolean changed = false;
            for (long[] pq : list) {
               int p = (int)pq[0];
               int q = (int)pq[1];
               int high = level[p] >= level[q] ? p : q;
               int low = high == p ? q : p;
               double excess = level[high] - level[low] - pq[2] / 10.0;
               if (excess <= 0.01) {
                  continue;
               }

               double down = Math.min(excess / 2.0, level[high] - lo[high]);
               double up = Math.min(excess / 2.0, hi[low] - level[low]);
               // (A pull across a street moves a lot only as far as the lots it touches let it: LOT_STEP from each, or
               // no further from one already past it.)
               if (!pairs.contains(pq[0] << 32 | pq[1])) {
                  for (int r : touch.getOrDefault(high, List.of())) {
                     down = Math.min(down, level[high] - level[r] + Math.max(LOT_STEP, level[r] - level[high]));
                  }

                  for (int r : touch.getOrDefault(low, List.of())) {
                     up = Math.min(up, level[r] - level[low] + Math.max(LOT_STEP, level[low] - level[r]));
                  }
               }

               if (down > 0.01 || up > 0.01) {
                  level[high] -= Math.max(0.0, down);
                  level[low] += Math.max(0.0, up);
                  changed = true;
               }
            }

            if (!changed) {
               break;
            }
         }

         for (int p = 0; p < plots; p++) {
            if (terrace[p] != Integer.MIN_VALUE) {
               terrace[p] = (int)Math.round(level[p]);
            }
         }
      }

      /** Town cells outside any plot (the streets and lanes) relaxed between the terraces: smooth ramps. */
      /** The street before each great building's front, held at its lot's level (see landmarkPads). */
      boolean[] padded;
      /** 1m.76: each bank cell's level (banks), NaN elsewhere; null when none. */
      float[] bankLevel;
      /** 1m.76: how far (cells) a bank reaches from the held street and from the lot below it. */
      static final int BANK_REACH = 2;
      /** 1m.76: the least drop (blocks) from a held street to the lot beside it that is walled (less is eased as before). */
      static final double BANK_DROP = 2.0;
      /**
       * 1m.76: a bank keeps this far (blocks) off a lot's front, its door's side (DoorPaths lays the door's path on to the
       * street and stops at a step of more than a block: across a bank it would end at the wall), the slope there its way
       * up as before, walled by the bank beside it (the pick's "walled flight"); and two cells off a great building's lot
       * (its doors and its way in anywhere round it).
       */
      static final double BANK_DOOR = 4.0;

      boolean bank(int c) {
         return this.bankLevel != null && !Float.isNaN(this.bankLevel[c]);
      }

      /**
       * 1m.76 (the user's screenshot of 2026-11-20 at -197676, 545603, "the stairs generated when ground level changes are
       * not good enough, they are not connecting to the ground properly"; their pick of 2026-11-21, B, "Stone wall +
       * flight", docs/picks/street-bank-2026-11-21.json): the open ground between a held street stretch (streetTerraces)
       * and a lot more than BANK_DROP under it was eased by limitSteps into a slope of a block a block, paved and laid in
       * stairs, its foot a lumpy face over the lot. Those cells (town, no plot, square, ramp, pad, lawn or moat band, off
       * the streets' and lanes' own ground, within BANK_REACH of both) are a bank now: at the lot's level, grass, the
       * street standing over it on a stone wall with a parapet (ChunkLayout). Their levels, or null where there is none.
       */
      float[] banks(float[] t) {
         if (this.terraced == null) {
            return null;
         }

         // (The streets' and lanes' own ground, a block past their paving: the street a bank is walled from, terraced or
         // eased; an eased street's verge beyond, sloping down to a lot below in stairs, is the bank's.)
         boolean[] band = new boolean[this.n];
         for (List<double[]> s : this.plan.streets()) {
            this.along(s, ChunkLayout.STREET_HALF + 1.0, c -> band[c] = true);
         }

         for (List<double[]> s : this.plan.lanes()) {
            this.along(s, ChunkLayout.LANE_HALF + 1.0, c -> band[c] = true);
         }

         boolean[] off = band.clone();

         for (List<double[]> sq : this.plan.squares()) {
            this.fill(sq, c -> off[c] = true);
         }

         List<CityPlan.Plot> plots = this.plan.plots();
         boolean[] great = new boolean[this.n];
         for (CityPlan.Plot p : plots) {
            if (p.landmark() != null && p.outline() != null) {
               this.fill(p.outline(), c -> great[c] = true);
            }

            if (p.front() != null && p.front().size() >= 2) {
               this.along(p.front(), BANK_DOOR, c -> off[c] = true);
            }
         }

         // (Off a castle way's bends on to the streets, and off the walls: their gates' floors and pads, their towers' feet.)
         for (double[] b : this.bends) {
            this.along(List.of(new double[]{b[0], b[1]}, new double[]{b[2], b[3]}), ChunkLayout.STREET_HALF + 2.0 * STEP, c -> off[c] = true);
         }

         // (Nor by a wall: its gates' floors and pads, its towers' feet.)
         for (CityPlan.Wall w : this.plan.walls()) {
            if (w.line().size() >= 2) {
               List<double[]> ring = new ArrayList<>(w.line());
               ring.add(w.line().get(0));
               this.along(ring, 8.0, c -> off[c] = true);
            }
         }

         boolean[] through = new boolean[this.n];
         boolean[] held = new boolean[this.n];
         boolean[] lots = new boolean[this.n];
         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            through[c] = this.town[c] && p < 0 && !this.wet[c] && !this.ramp[c] && !this.bed[c] && !this.lawn[c] && !this.terraced[c]
               && (this.padded == null || !this.padded[c]) && !off[c];
            held[c] = (this.terraced[c] || band[c]) && this.town[c] && p < 0 && !this.wet[c] && !this.ramp[c];
            lots[c] = p >= 0 && this.town[c] && !this.wet[c] && !this.farm[c] && !natural(plots.get(p).use()) && plots.get(p).landmark() == null;
         }

         // (Two cells off a great building's lot: its door may be on any side, its trail out to the street anywhere. And
         // three off a castle's way up: its floor runs on past its foot, CastleWay.PAST.)
         int[] greatDist = new int[this.n];
         this.flood(great, null, t, greatDist, new float[this.n], 2);

         int[] rampDist = new int[this.n];
         this.flood(this.ramp, null, t, rampDist, new float[this.n], 3);
         int[] heldDist = new int[this.n];
         float[] heldAt = new float[this.n];
         this.flood(held, through, t, heldDist, heldAt, BANK_REACH);
         int[] lotDist = new int[this.n];
         float[] lotAt = new float[this.n];
         this.flood(lots, through, t, lotDist, lotAt, BANK_REACH);
         float[] level = new float[this.n];
         Arrays.fill(level, Float.NaN);
         boolean any = false;
         for (int c = 0; c < this.n; c++) {
            if (through[c] && greatDist[c] > 2 && rampDist[c] > 3 && heldDist[c] <= BANK_REACH && lotDist[c] <= BANK_REACH && heldAt[c] - lotAt[c] > BANK_DROP) {
               level[c] = lotAt[c];
               t[c] = lotAt[c];
               any = true;
            }
         }

         return any ? level : null;
      }

      /**
       * From the cells of `from` out through those of `through` (any cell where null), a cell at a time to `reach`: each
       * cell's distance in cells from the nearest (Integer.MAX_VALUE beyond) and that cell's level in `t`.
       */
      void flood(boolean[] from, boolean[] through, float[] t, int[] dist, float[] at, int reach) {
         Arrays.fill(dist, Integer.MAX_VALUE);
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         for (int c = 0; c < this.n; c++) {
            if (from[c]) {
               dist[c] = 0;
               at[c] = t[c];
               queue.add(c);
            }
         }

         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (dist[c] >= reach) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && dist[nb] == Integer.MAX_VALUE && (through == null || through[nb])) {
                  dist[nb] = dist[c] + 1;
                  at[nb] = at[c];
                  queue.add(nb);
               }
            }
         }
      }

      /**
       * The street before each great building's front held level with its lot (the user's 0v.4: "make sure the important
       * buildigns are not failing"; their builders want a two-wide way in from a street within a block of their floor):
       * the street cells within LANDMARK_PAD blocks of the lot's street side (and a block past its ends), at its
       * terrace, kept there while the streets are eased between the terraces (ramps form round them) and their steps
       * limited.
       */
      void landmarkPads(float[] t, int[] terrace) {
         this.padded = new boolean[this.n];
         List<CityPlan.Plot> plots = this.plan.plots();
         for (int p = 0; p < plots.size(); p++) {
            CityPlan.Plot plot = plots.get(p);
            if (plot.landmark() == null || terrace[p] == Integer.MIN_VALUE || plot.front() == null || plot.front().size() < 2) {
               continue;
            }

            double[] a = plot.front().get(0);
            double[] b = plot.front().get(plot.front().size() - 1);
            double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
            if (len < 1.0) {
               continue;
            }

            // (The segment a block longer at each end. A template's door stands at its site's middle, Prebuilt.place: only
            // TEMPLATE_PAD blocks either side of the front's middle held, the rest of the street left to ease, 2026-11-03.)
            double ux = (b[0] - a[0]) / len;
            double uz = (b[1] - a[1]) / len;
            List<double[]> seg = List.of(new double[]{a[0] - ux, a[1] - uz}, new double[]{b[0] + ux, b[1] + uz});
            if (Prebuilt.has(plot.landmark()) && len > 2.0 * TEMPLATE_PAD) {
               double mx = (a[0] + b[0]) / 2.0, mz = (a[1] + b[1]) / 2.0;
               seg = List.of(new double[]{mx - ux * TEMPLATE_PAD, mz - uz * TEMPLATE_PAD}, new double[]{mx + ux * TEMPLATE_PAD, mz + uz * TEMPLATE_PAD});
            }
            for (int i = 0; i < this.nx; i++) {
               for (int j = 0; j < this.nz; j++) {
                  int c = i * this.nz + j;
                  if (!this.town[c] || this.plotOf[c] >= 0 || this.wet[c] || this.padded[c]) {
                     continue;
                  }

                  if (Shapes.polyline(this.x(i), this.z(j), seg) <= LANDMARK_PAD) {
                     t[c] = terrace[p];
                     this.padded[c] = true;
                  }
               }
            }
         }
      }

      /**
       * A stretch's lots stand at most this far apart before it is split between two of them (0y.9); each is then set at
       * the stretch's level (at most this far off its own), so its door meets the street with no pit or mound in it.
       */
      static final int STRETCH_SPREAD = ChunkLayout.LANDING_RISE;
      /** And a stretch without lots is split where the land along it climbs more than this. */
      static final double STRETCH_CLIMB = 6.0;
      /** Two lines meet (a crossing) where they come this near (blocks). */
      static final double CROSSING = 2.0;
      /** How far either side of its line a street's and a lane's cells are its own (blocks). */
      static final double STRETCH_STREET = ChunkLayout.STREET_HALF + 1.5;
      static final double STRETCH_LANE = ChunkLayout.LANE_HALF + 1.2;
      /** A stretch's level reaches no further than this from the land (blocks): beyond, the street is eased as before. */
      static final double STRETCH_LIFT = 12.0;
      /**
       * Two stretches meeting more than this apart (blocks) are joined by a ramp, eased as before, not a flight: a flight
       * of so many stairs finds no room between the lots (scarps through a town, StreetClimbTest). Nor is the street
       * terraced within GATE_FREE of a wall's gate (its apron and ease: the carts' way up, GateApproachTest).
       */
      static final int FLIGHT_MAX = 4;
      static final double GATE_FREE = GATE_APRON + GATE_EASE_MAX + 6.0;
      /** The street cells held at a stretch's level (see streetTerraces). */
      boolean[] terraced;

      /**
       * Terraced streets (the user's 0y.9, LIST-27: "the road system is a smooth ramp that is on the boundaries of a
       * segment ... we need a better path system"; their pick from the pictures, "C. Terraced streets": each street
       * stretch at one height, a flight of stairs where stretches meet): every street and lane cut at its crossings
       * into stretches; each stretch level at the middle height of the lots fronting it (so their doors' landings meet
       * it), cut again between two of its lots where they stand more than STRETCH_SPREAD apart, or, with no lots, where
       * the land climbs more than STRETCH_CLIMB; its cells held there (relaxStreets leaves them), the steps between
       * stretches drawn out to a flight by limitSteps (`ChunkLayout.steps` lays the stairs). The houses fronting a
       * stretch stand at its level (a block or two from where the terraces put them); the great buildings keep theirs
       * (their pads, landmarkPads).
       */
      void streetTerraces(float[] t, int[] terrace) {
         this.terraced = new boolean[this.n];
         List<List<double[]>> lines = new ArrayList<>();
         List<Double> halves = new ArrayList<>();
         for (List<double[]> s : this.plan.streets()) {
            lines.add(s);
            halves.add(STRETCH_STREET);
         }

         for (List<double[]> s : this.plan.lanes()) {
            lines.add(s);
            halves.add(STRETCH_LANE);
         }

         // The stretches: each line cut at its crossings.
         List<List<double[]>> pieces = new ArrayList<>();
         List<Double> half = new ArrayList<>();
         double[][] lineBoxes = new double[lines.size()][];
         for (int k = 0; k < lines.size(); k++) {
            lineBoxes[k] = Shapes.box(lines.get(k));
         }

         for (int k = 0; k < lines.size(); k++) {
            List<double[]> line = lines.get(k);
            if (line.size() < 2) {
               continue;
            }

            double length = length(line);
            List<Double> cuts = new ArrayList<>();
            for (int m = 0; m < lines.size(); m++) {
               List<double[]> other = lines.get(m);
               if (m == k || other.size() < 2 || lineBoxes[m][0] > lineBoxes[k][2] + CROSSING || lineBoxes[m][2] < lineBoxes[k][0] - CROSSING
                  || lineBoxes[m][1] > lineBoxes[k][3] + CROSSING || lineBoxes[m][3] < lineBoxes[k][1] - CROSSING) {
                  continue;
               }

               // (Another line's end on this one, this one's bend on another, and two lines crossing mid-segment.)
               for (double[] e : List.of(other.get(0), other.get(other.size() - 1))) {
                  if (Shapes.polyline(e[0], e[1], line) <= CROSSING) {
                     cuts.add(param(line, e[0], e[1]));
                  }
               }

               for (int i = 1; i < line.size() - 1; i++) {
                  if (Shapes.polyline(line.get(i)[0], line.get(i)[1], other) <= CROSSING) {
                     cuts.add(param(line, line.get(i)[0], line.get(i)[1]));
                  }
               }

               for (int i = 1; i < line.size(); i++) {
                  for (int j = 1; j < other.size(); j++) {
                     double[] x = cross(line.get(i - 1), line.get(i), other.get(j - 1), other.get(j));
                     if (x != null) {
                        cuts.add(param(line, x[0], x[1]));
                     }
                  }
               }
            }

            java.util.Collections.sort(cuts);
            double from = 0.0;
            for (double c : cuts) {
               if (c - from >= 2.0 * CROSSING && length - c >= 2.0 * CROSSING) {
                  pieces.add(cut(line, from, c));
                  half.add(halves.get(k));
                  from = c;
               }
            }

            pieces.add(cut(line, from, length));
            half.add(halves.get(k));
         }

         // Each lot to the stretch its street side is on (the nearest).
         List<CityPlan.Plot> plots = this.plan.plots();
         List<List<double[]>> fronting = new ArrayList<>();
         double[][] boxes = new double[pieces.size()][];
         for (int q = 0; q < pieces.size(); q++) {
            fronting.add(new ArrayList<>());
            boxes[q] = Shapes.box(pieces.get(q));
         }

         for (int p = 0; p < plots.size(); p++) {
            CityPlan.Plot plot = plots.get(p);
            if (terrace[p] == Integer.MIN_VALUE || plot.front() == null || plot.front().size() < 2) {
               continue;
            }

            double fx = (plot.front().get(0)[0] + plot.front().get(plot.front().size() - 1)[0]) / 2.0;
            double fz = (plot.front().get(0)[1] + plot.front().get(plot.front().size() - 1)[1]) / 2.0;
            int best = -1;
            double near = Double.MAX_VALUE;
            for (int q = 0; q < pieces.size(); q++) {
               double r = half.get(q) + 3.0;
               if (fx < boxes[q][0] - r || fx > boxes[q][2] + r || fz < boxes[q][1] - r || fz > boxes[q][3] + r) {
                  continue;
               }

               double d = Shapes.polyline(fx, fz, pieces.get(q));
               if (d <= r && d < near) {
                  near = d;
                  best = q;
               }
            }

            if (best >= 0) {
               fronting.get(best).add(new double[]{param(pieces.get(best), fx, fz), terrace[p], p});
            }
         }

         // Each stretch's parts: {from, to, level} along it (level NaN: its cells' middle height, found below).
         List<List<double[]>> parts = new ArrayList<>();
         for (int q = 0; q < pieces.size(); q++) {
            List<double[]> lots = fronting.get(q);
            lots.sort((a, b) -> Double.compare(a[0], b[0]));
            List<double[]> mine = new ArrayList<>();
            List<double[]> line = pieces.get(q);
            double length = length(line);
            if (lots.isEmpty()) {
               double a = this.at(t, line.get(0)[0], line.get(0)[1]);
               double b = this.at(t, line.get(line.size() - 1)[0], line.get(line.size() - 1)[1]);
               int k = Double.isNaN(a) || Double.isNaN(b) ? 1 : Math.max(1, (int)Math.ceil(Math.abs(b - a) / STRETCH_CLIMB));
               for (int i = 0; i < k; i++) {
                  mine.add(new double[]{length * i / k, length * (i + 1) / k, Double.NaN});
               }
            } else {
               int start = 0;
               double from = 0.0;
               double lo = lots.get(0)[1];
               double hi = lots.get(0)[1];
               for (int i = 1; i <= lots.size(); i++) {
                  if (i < lots.size() && Math.max(hi, lots.get(i)[1]) - Math.min(lo, lots.get(i)[1]) <= STRETCH_SPREAD) {
                     lo = Math.min(lo, lots.get(i)[1]);
                     hi = Math.max(hi, lots.get(i)[1]);
                     continue;
                  }

                  // (The lots start..i-1 as one part, cut halfway to the next lot's street side.)
                  List<Double> levels = new ArrayList<>();
                  for (int j = start; j < i; j++) {
                     levels.add(lots.get(j)[1]);
                  }

                  java.util.Collections.sort(levels);
                  double to = i < lots.size() ? (lots.get(i - 1)[0] + lots.get(i)[0]) / 2.0 : length;
                  double at = levels.get(levels.size() / 2);
                  mine.add(new double[]{from, to, at});
                  // (Its houses at its level; not a great building, whose street is held at its own.)
                  for (int j = start; j < i; j++) {
                     int p = (int)lots.get(j)[2];
                     if (plots.get(p).landmark() == null && Math.abs(terrace[p] - at) <= STRETCH_SPREAD) {
                        terrace[p] = (int)at;
                     }
                  }

                  from = to;
                  start = i;
                  if (i < lots.size()) {
                     lo = lots.get(i)[1];
                     hi = lots.get(i)[1];
                  }
               }
            }

            parts.add(mine);
         }

         // The cells: each to its stretch and the part it lies along. Where two stretches share cells (a crossing), the
         // street's over the lane's, then the longer's, so a level street runs on through it and the other steps at
         // its edge (not a trench across it).
         int[] piece = new int[this.n];
         Arrays.fill(piece, -1);
         float[] dist = new float[this.n];
         double[] lengths = new double[pieces.size()];
         for (int q = 0; q < pieces.size(); q++) {
            lengths[q] = length(pieces.get(q));
         }

         for (int q = 0; q < pieces.size(); q++) {
            int index = q;
            List<double[]> line = pieces.get(q);
            this.along(line, half.get(q), c -> {
               if (!this.town[c] || this.plotOf[c] >= 0 || this.wet[c] || this.padded[c] || this.bed[c]) {
                  return;
               }

               float d = (float)Shapes.polyline(this.x(c / this.nz), this.z(c % this.nz), line);
               int o = piece[c];
               boolean wins = o < 0 || half.get(index) > half.get(o) || half.get(index).equals(half.get(o)) && (lengths[index] > lengths[o] + 1e-6
                  || Math.abs(lengths[index] - lengths[o]) <= 1e-6 && d < dist[c]);
               if (wins) {
                  piece[c] = index;
                  dist[c] = d;
               }
            });
         }

         int[] part = new int[this.n];
         java.util.Map<Long, List<Float>> unset = new java.util.HashMap<>();
         for (int c = 0; c < this.n; c++) {
            if (piece[c] < 0) {
               continue;
            }

            double s = param(pieces.get(piece[c]), this.x(c / this.nz), this.z(c % this.nz));
            List<double[]> mine = parts.get(piece[c]);
            int k = 0;
            while (k < mine.size() - 1 && s > mine.get(k)[1]) {
               k++;
            }

            part[c] = k;
            if (Double.isNaN(mine.get(k)[2])) {
               unset.computeIfAbsent(((long)piece[c] << 32) | k, key -> new ArrayList<>()).add(t[c]);
            }
         }

         for (var e : unset.entrySet()) {
            List<Float> hs = e.getValue();
            java.util.Collections.sort(hs);
            parts.get((int)(e.getKey() >> 32)).get((int)(e.getKey() & 0xffffffffL))[2] = Math.round(hs.get(hs.size() / 2));
         }

         for (int c = 0; c < this.n; c++) {
            int p = this.plotOf[c];
            if (p >= 0 && terrace[p] != Integer.MIN_VALUE && !this.wet[c]) {
               t[c] = terrace[p];
            }
         }

         List<double[]> gates = new ArrayList<>();
         for (CityPlan.Wall w : this.plan.walls()) {
            if (!"castle".equals(w.kind()) && w.line().size() >= 3) {
               gates.addAll(w.gates());
            }
         }

         float[] level = new float[this.n];
         for (int c = 0; c < this.n; c++) {
            if (piece[c] < 0) {
               continue;
            }

            double at = parts.get(piece[c]).get(part[c])[2];
            boolean byGate = false;
            for (double[] g : gates) {
               byGate |= Fast.hypot(this.x(c / this.nz) - g[0], this.z(c % this.nz) - g[1]) <= GATE_FREE;
            }

            if (!Double.isNaN(at) && Math.abs(at - this.natural[c]) <= STRETCH_LIFT && !byGate) {
               level[c] = (float)at;
               this.terraced[c] = true;
            }
         }

         // (Where two stretches meet more than FLIGHT_MAX apart, the cells within that many blocks of the meeting let go,
         // to be eased between them.)
         boolean[] free = new boolean[this.n];
         for (int c = 0; c < this.n; c++) {
            if (!this.terraced[c]) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb < 0 || !this.terraced[nb] || Math.abs(level[nb] - level[c]) <= FLIGHT_MAX) {
                  continue;
               }

               int r = (int)Math.ceil(Math.abs(level[nb] - level[c]) / STEP);
               int i = c / this.nz;
               int j = c % this.nz;
               for (int a = Math.max(0, i - r); a <= Math.min(this.nx - 1, i + r); a++) {
                  for (int b = Math.max(0, j - r); b <= Math.min(this.nz - 1, j + r); b++) {
                     free[a * this.nz + b] = true;
                  }
               }
            }
         }

         for (int c = 0; c < this.n; c++) {
            this.terraced[c] &= !free[c];
            if (this.terraced[c]) {
               t[c] = level[c];
            }
         }
      }

      /** A polyline's length. */
      static double length(List<double[]> line) {
         double s = 0.0;
         for (int i = 1; i < line.size(); i++) {
            s += Fast.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
         }

         return s;
      }

      /** How far along a polyline its nearest point to (x, z) lies. */
      static double param(List<double[]> line, double x, double z) {
         double best = Double.MAX_VALUE;
         double at = 0.0;
         double s = 0.0;
         for (int i = 1; i < line.size(); i++) {
            double[] a = line.get(i - 1);
            double[] b = line.get(i);
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double len = Fast.hypot(dx, dz);
            double u = len == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / (len * len)));
            double d = Fast.hypot(x - (a[0] + dx * u), z - (a[1] + dz * u));
            if (d < best) {
               best = d;
               at = s + u * len;
            }

            s += len;
         }

         return at;
      }

      /** The part of a polyline from `from` to `to` along it. */
      static List<double[]> cut(List<double[]> line, double from, double to) {
         List<double[]> out = new ArrayList<>();
         double s = 0.0;
         for (int i = 1; i < line.size(); i++) {
            double[] a = line.get(i - 1);
            double[] b = line.get(i);
            double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
            if (len > 0.0 && s + len >= from && s <= to) {
               double v0 = Math.max(0.0, (from - s) / len);
               double v1 = Math.min(1.0, (to - s) / len);
               if (out.isEmpty()) {
                  out.add(new double[]{a[0] + (b[0] - a[0]) * v0, a[1] + (b[1] - a[1]) * v0});
               }

               out.add(new double[]{a[0] + (b[0] - a[0]) * v1, a[1] + (b[1] - a[1]) * v1});
            }

            s += len;
         }

         if (out.size() < 2) {
            return List.of(line.get(0), line.get(line.size() - 1));
         }

         return out;
      }

      /** Where segments a-b and c-d cross inside both (not at their ends), or null. */
      static double[] cross(double[] a, double[] b, double[] c, double[] d) {
         double rx = b[0] - a[0];
         double rz = b[1] - a[1];
         double sx = d[0] - c[0];
         double sz = d[1] - c[1];
         double den = rx * sz - rz * sx;
         if (Math.abs(den) < 1e-9) {
            return null;
         }

         double u = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / den;
         double v = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / den;
         return u > 0.01 && u < 0.99 && v > 0.01 && v < 0.99 ? new double[]{a[0] + rx * u, a[1] + rz * u} : null;
      }

      void relaxStreets(float[] t) {
         List<Integer> free = new ArrayList<>();
         for (int c = 0; c < this.n; c++) {
            if (this.town[c] && this.plotOf[c] < 0 && !this.wet[c] && (this.padded == null || !this.padded[c]) && (this.terraced == null || !this.terraced[c])) {
               free.add(c);
            }
         }

         for (int sweep = 0; sweep < 60; sweep++) {
            for (int c : free) {
               double s = 0.0;
               int k = 0;
               for (int nb : this.neighbours(c)) {
                  if (nb >= 0 && !this.wet[nb]) {
                     s += t[nb];
                     k++;
                  }
               }

               if (k > 0) {
                  double v = s / k;
                  t[c] = (float)Math.max(this.natural[c] - 32.0, Math.min(this.natural[c] + 32.0, v));
               }
            }
         }
      }

      /**
       * The weights: 1 in town, 0 elsewhere (fields too); and round the town the shaping fades out over
       * FADE_CELLS cells, the target there carrying the height of the nearest town cell out into the land.
       */
      float[] fade(float[] t) {
         float[] w = new float[this.n];
         int[] dist = new int[this.n];
         float[] source = new float[this.n];
         Arrays.fill(dist, Integer.MAX_VALUE);
         ArrayDeque<Integer> queue = new ArrayDeque<>();
         for (int c = 0; c < this.n; c++) {
            if (this.town[c]) {
               dist[c] = 0;
               source[c] = t[c];
               queue.add(c);
            }
         }

         while (!queue.isEmpty()) {
            int c = queue.poll();
            if (dist[c] >= FADE_CELLS) {
               continue;
            }

            for (int nb : this.neighbours(c)) {
               if (nb >= 0 && dist[nb] == Integer.MAX_VALUE && !this.wet[nb]) {
                  dist[nb] = dist[c] + 1;
                  source[nb] = source[c];
                  queue.add(nb);
               }
            }
         }

         for (int c = 0; c < this.n; c++) {
            if (this.wet[c]) {
               w[c] = 0.0f;
               continue;
            }

            if (this.town[c]) {
               w[c] = 1.0f;
               continue;
            }

            double r = 0.0;
            if (dist[c] != Integer.MAX_VALUE) {
               double u = 1.0 - (double)dist[c] / (FADE_CELLS + 1);
               r = u * u * (3.0 - 2.0 * u);
               t[c] = (float)(r * source[c] + (1.0 - r) * t[c]);
            }

            w[c] = (float)r;
         }

         return w;
      }
   }
}
