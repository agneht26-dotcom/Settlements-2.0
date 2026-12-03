/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.List;

/**
 * What a settlement's plan makes its land cost a road between the settlements (docs/ROADS.md §11.12; the user's pick of
 * 2026-11-11 keeps every plan known before the roads are routed): its lots with buildings, yards and gardens, and
 * everything inside its walls, closed; its farm lots (fields, orchards, pastures, vineyards) dear but open (a village's
 * fields reach round it with no way out, and a town's fill its land: a road cuts across a field as real ones do); its own
 * streets, roads and lanes outside the walls at half price (a road between towns takes a village's street, a town's gate
 * road and its farm tracks); the rest of its land open. On cells of CELL blocks over the plan's bounds. The coarse search
 * is let through a closed lot at LOT_COARSE (its one sample a move would otherwise shut a village off), the fine one not.
 */
public final class PlanCost {
   /** Cells this many blocks across (Route's fine search). */
   static final double CELL = 4.0;
   /** A closed cell's factor for the coarse search (dear, so its line goes between the lots where it can). */
   static final double LOT_COARSE = 12.0;
   /** A farm lot's factor (a road across a field rather than far round it, but between fields where it can). */
   static final double FIELD = 4.0;
   /** Half the width of the plan's own ways stamped at half price (blocks). */
   static final double WAY_HALF = 3.0;

   static final byte OPEN = 0;
   static final byte CHEAP = 1;
   static final byte CLOSED = 2;
   static final byte FARM = 3;
   /** The lots a road may cross. */
   static final java.util.Set<String> FARM_USES = java.util.Set.of("field", "orchard", "pasture", "vineyard");

   /**
    * The 36th list's 1h.16 (the user: "roads going too close to settlements that doesnt need connecting, so it needs
    * better settlement avoiding"; picks of 2026-11-13, docs/picks/list36-roads-2026-11-13.json: "forbidden", "32
    * blocks", from the edge): blocks from the edge of a settlement's built ground (its closed cells: its house lots,
    * yards and walls; not its fields) closed to a road that does not join it (RoadPlan). A road that cannot be routed so
    * is routed with the band BAND_FACTOR times dear instead, so no road is lost.
    */
   public static final double BAND = 32.0;
   public static final double BAND_FACTOR = 3.0;
   /** The band's cells (blocks across): the plan's own, so 32 is 32 within a cell. */
   static final double HALO = CELL;

   final double x0;
   final double z0;
   final int w;
   final int h;
   final byte[] cells;
   /** The site whose plan this is (set by RoadPlan; -1 unknown). */
   int site = -1;
   /** 1h.16: the cells within about BAND of a closed cell, on HALO cells from (hx0, hz0). */
   private double hx0;
   private double hz0;
   private int hw;
   private int hh;
   private java.util.BitSet halo;

   private PlanCost(double x0, double z0, int w, int h) {
      this.x0 = x0;
      this.z0 = z0;
      this.w = w;
      this.h = h;
      this.cells = new byte[w * h];
   }

   /** 1m.72: blocks from each cell's middle to the nearest lot (fields aside) or walled inside, CLEAR_CAP at most. */
   private float[] clear;
   /** 1m.72: the clearance worked out this far out at most. */
   public static final double CLEAR_CAP = 10.0;
   /** 1m.72: a road's paving kept this much farther off a lot than its half width (its blocks' rounding). */
   static final double CLEAR_PAD = 1.0;
   /**
    * 1m.72: the factor where a road's paving would reach a lot: dear, not closed (a road from a gate road's end in a
    * suburb has no way out but its streets; closed, its fine search failed and the coarse line crossed the lots), dearer
    * than a field (FIELD), so the road goes round the outskirts where it can.
    */
   static final double SQUEEZE = 8.0;

   /**
    * LIST-40 1n.1, 1n.2 and 1n.10 (the user's screenshots of 2026-11-26, "cuttof wall towers wer the road is reaching too
    * close, fix that", "cuttoff wall tower, fix that", "roads going over the moat, fix that"): a road going round a walled
    * town (1m.72, 2026-11-25's "Roads go round") kept its paving CLEAR_PAD off the wall's line only, inside the wall's
    * own half and its towers' reach out of the line (a city's 5 and more), and over a moat (MOAT_BERM to its far bank,
    * 19 blocks out): it cut the towers open and ran across the moat. Now the wall's line counts WALL_KEEP farther (a
    * moat town's outer wall MOAT_KEEP), dear as a lot's edge (SQUEEZE). Per-thread switch for the tests (off: as before).
    */
   public static final ThreadLocal<Boolean> WALL_KEEP_ON = ThreadLocal.withInitial(() -> true);
   /** 1n.1/1n.2: blocks out from a wall's line a road keeps off: the biggest towers' reach (thickness / 2 + 2) and 2. */
   public static final double WALL_KEEP = 7.0;
   /** 1n.10: the same round a moat town's outer wall: the wall's half, the moat's berm and water (3 + 16) and 2. */
   public static final double MOAT_KEEP = 24.0;

   /** The plan's costs over its own bounds (its lots, roads and lanes, and 16 round them). */
   public static PlanCost of(CityPlan plan) {
      return of(plan, bounds(plan), false);
   }

   /** As of(plan), the outer wall of a moat town (`moat`, Atlas.Site.moat) kept MOAT_KEEP off (1n.10). */
   public static PlanCost of(CityPlan plan, boolean moat) {
      return of(plan, bounds(plan), moat);
   }

   /** {minX, minZ, maxX, maxZ} of a plan's lots, roads and lanes, and 16 round them. */
   public static int[] bounds(CityPlan plan) {
      double[] r = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      List<List<double[]>> all = new java.util.ArrayList<>(plan.roads());
      all.addAll(plan.lanes());
      all.addAll(plan.streets());
      for (CityPlan.Plot p : plan.plots()) {
         all.add(p.outline());
      }

      for (List<double[]> l : all) {
         for (double[] v : l) {
            r[0] = Math.min(r[0], v[0]);
            r[1] = Math.min(r[1], v[1]);
            r[2] = Math.max(r[2], v[0]);
            r[3] = Math.max(r[3], v[1]);
         }
      }

      if (r[0] > r[2]) {
         return new int[]{(int)plan.centreX() - 16, (int)plan.centreZ() - 16, (int)plan.centreX() + 16, (int)plan.centreZ() + 16};
      }

      return new int[]{(int)Math.floor(r[0]) - 16, (int)Math.floor(r[1]) - 16, (int)Math.ceil(r[2]) + 16, (int)Math.ceil(r[3]) + 16};
   }

   /**
    * Where roads between settlements may start at this settlement: the far end (from its middle) of each of its roads
    * (a town's gate roads, ended 100 past the gate by GateRoads), or of its streets and lanes when it has no roads (a
    * village, a hamlet).
    */
   public static List<double[]> ends(CityPlan plan) {
      List<List<double[]>> ways = !plan.roads().isEmpty() ? plan.roads() : !plan.streets().isEmpty() ? plan.streets() : plan.lanes();
      List<double[]> out = new java.util.ArrayList<>();
      for (List<double[]> way : ways) {
         if (way.isEmpty()) {
            continue;
         }

         double[] a = way.get(0);
         double[] b = way.get(way.size() - 1);
         out.add(Fast.hypot(a[0] - plan.centreX(), a[1] - plan.centreZ()) > Fast.hypot(b[0] - plan.centreX(), b[1] - plan.centreZ()) ? a : b);
      }

      return out;
   }

   /** The plan's costs over its bounds ({minX, minZ, maxX, maxZ}, blocks). */
   public static PlanCost of(CityPlan plan, int[] bounds) {
      return of(plan, bounds, false);
   }

   private static PlanCost of(CityPlan plan, int[] bounds, boolean moat) {
      double x0 = bounds[0] - CELL;
      double z0 = bounds[1] - CELL;
      int w = (int)Math.ceil((bounds[2] - x0) / CELL) + 2;
      int h = (int)Math.ceil((bounds[3] - z0) / CELL) + 2;
      PlanCost c = new PlanCost(x0, z0, w, h);
      for (CityPlan.Plot p : plan.plots()) {
         c.fill(p.outline(), FARM_USES.contains(p.use()) ? FARM : CLOSED);
      }

      // The plan's own ways at half price (over the lots they run between: a lane between two fields is narrower than a
      // cell), then everything inside the walls closed again (a road between towns goes round a walled town, not
      // through its streets; it starts and ends at the gate roads' ends outside).
      for (List<List<double[]>> ways : List.of(plan.roads(), plan.lanes(), plan.streets())) {
         for (List<double[]> way : ways) {
            c.stamp(way, WAY_HALF, CHEAP);
         }
      }

      for (CityPlan.Wall wall : plan.walls()) {
         if (wall.line() != null && wall.line().size() >= 3) {
            c.fill(wall.line(), CLOSED);
         }
      }

      // 1m.72: how far each cell is from a lot or a walled inside (the roads pave neither, BuildPlan.roadGround).
      c.clear = new float[w * h];
      java.util.Arrays.fill(c.clear, (float)CLEAR_CAP);
      for (CityPlan.Plot p : plan.plots()) {
         if (!FARM_USES.contains(p.use()) && p.outline() != null && p.outline().size() >= 3) {
            c.clearOf(p.outline());
         }
      }

      for (CityPlan.Wall wall : plan.walls()) {
         if (wall.line() != null && wall.line().size() >= 3) {
            // (1n.1, 1n.2, 1n.10: past its towers, and a moat town's outer wall past its moat.)
            double keep = !WALL_KEEP_ON.get() ? 0.0 : moat && "outer".equals(wall.kind()) ? MOAT_KEEP : WALL_KEEP;
            c.clearOf(wall.line(), keep);
         }
      }

      c.halo();
      return c;
   }

   /** 1m.72: the cells within CLEAR_CAP of the outline given their distance from it (0 inside), the nearer kept. */
   private void clearOf(List<double[]> outline) {
      this.clearOf(outline, 0.0);
   }

   /** As clearOf(outline), the outline counted `keep` blocks wider (1n.1: a wall's towers and moat). */
   private void clearOf(List<double[]> outline, double keep) {
      double minX = Double.MAX_VALUE;
      double minZ = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double maxZ = -Double.MAX_VALUE;
      for (double[] v : outline) {
         minX = Math.min(minX, v[0]);
         minZ = Math.min(minZ, v[1]);
         maxX = Math.max(maxX, v[0]);
         maxZ = Math.max(maxZ, v[1]);
      }

      double far = CLEAR_CAP + keep;
      int i0 = Math.max(0, (int)Math.floor((minX - far - this.x0) / CELL));
      int i1 = Math.min(this.w - 1, (int)Math.floor((maxX + far - this.x0) / CELL));
      int j0 = Math.max(0, (int)Math.floor((minZ - far - this.z0) / CELL));
      int j1 = Math.min(this.h - 1, (int)Math.floor((maxZ + far - this.z0) / CELL));
      for (int i = i0; i <= i1; i++) {
         for (int j = j0; j <= j1; j++) {
            double mx = this.x0 + (i + 0.5) * CELL;
            double mz = this.z0 + (j + 0.5) * CELL;
            double d = inside(outline, mx, mz) ? 0.0 : Math.max(0.0, edge(outline, mx, mz) - keep);
            if (d < this.clear[i * this.h + j]) {
               this.clear[i * this.h + j] = (float)d;
            }
         }
      }
   }

   /** The distance from x, z to the ring's nearest side. */
   private static double edge(List<double[]> ring, double x, double z) {
      double best = Double.MAX_VALUE;
      for (int k = 0; k < ring.size(); k++) {
         double[] a = ring.get(k);
         double[] b = ring.get((k + 1) % ring.size());
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
         best = Math.min(best, Fast.hypot(x - a[0] - dx * t, z - a[1] - dz * t));
      }

      return best;
   }

   /**
    * 1m.72: how far a point is at least from a lot or a walled inside (its cell's middle's distance less its own from
    * that middle; CLEAR_CAP off the cells or past it).
    */
   public double clearance(double x, double z) {
      int i = (int)Math.floor((x - this.x0) / CELL);
      int j = (int)Math.floor((z - this.z0) / CELL);
      if (this.clear == null || i < 0 || j < 0 || i >= this.w || j >= this.h) {
         return CLEAR_CAP;
      }

      double mx = this.x0 + (i + 0.5) * CELL;
      double mz = this.z0 + (j + 0.5) * CELL;
      return Math.max(0.0, this.clear[i * this.h + j] - Fast.hypot(x - mx, z - mz));
   }

   /**
    * 1m.72 (the user's pick "A: Keep width off lots"): as factor(x, z, step), but SQUEEZE at least where a road's paving
    * `half` either side of its middle would reach a lot or a walled inside, even on the plan's own ways (a lane between
    * lots is narrower than a road).
    */
   public double factor(double x, double z, double step, double half) {
      double f = this.factor(x, z, step);
      if (half > 0.0 && !Double.isInfinite(f) && this.clearance(x, z) < half + CLEAR_PAD) {
         return Math.max(f, SQUEEZE);
      }

      return f;
   }

   /** 1h.16: the band round the closed cells (made once, then only read, by many threads). */
   private void halo() {
      this.hx0 = this.x0 - BAND;
      this.hz0 = this.z0 - BAND;
      this.hw = (int)Math.ceil((this.w * CELL + 2.0 * BAND) / HALO) + 1;
      this.hh = (int)Math.ceil((this.h * CELL + 2.0 * BAND) / HALO) + 1;
      java.util.BitSet built = new java.util.BitSet(this.hw * this.hh);
      for (int i = 0; i < this.w; i++) {
         for (int j = 0; j < this.h; j++) {
            // (Its edge only: a closed cell beside one that is not, or at the cells' edge; the inside is closed anyway.)
            if (this.cells[i * this.h + j] == CLOSED && (i == 0 || j == 0 || i == this.w - 1 || j == this.h - 1
               || this.cells[(i - 1) * this.h + j] != CLOSED || this.cells[(i + 1) * this.h + j] != CLOSED
               || this.cells[i * this.h + j - 1] != CLOSED || this.cells[i * this.h + j + 1] != CLOSED)) {
               int a = (int)Math.floor((this.x0 + (i + 0.5) * CELL - this.hx0) / HALO);
               int b = (int)Math.floor((this.z0 + (j + 0.5) * CELL - this.hz0) / HALO);
               built.set(a * this.hh + b);
            }
         }
      }

      java.util.BitSet band = new java.util.BitSet(this.hw * this.hh);
      int r = (int)Math.ceil(BAND / HALO);
      for (int c = built.nextSetBit(0); c >= 0; c = built.nextSetBit(c + 1)) {
         int a = c / this.hh;
         int b = c % this.hh;
         for (int i = Math.max(0, a - r); i <= Math.min(this.hw - 1, a + r); i++) {
            for (int j = Math.max(0, b - r); j <= Math.min(this.hh - 1, b + r); j++) {
               if ((i - a) * (i - a) + (j - b) * (j - b) <= r * r) {
                  band.set(i * this.hh + j);
               }
            }
         }
      }

      this.halo = band;
   }

   /** 1h.16: whether a point lies within BAND of the plan's built ground (to a cell), or on it. */
   public boolean near(double x, double z) {
      if (this.halo == null) {
         return false;
      }

      int i = (int)Math.floor((x - this.hx0) / HALO);
      int j = (int)Math.floor((z - this.hz0) / HALO);
      return i >= 0 && j >= 0 && i < this.hw && j < this.hh && this.halo.get(i * this.hh + j) || this.closed(x, z);
   }

   /** {minX, minZ, maxX, maxZ}: the cells and the band round them (blocks). */
   double[] reach() {
      return new double[]{this.x0 - BAND, this.z0 - BAND, this.x0 + this.w * CELL + BAND, this.z0 + this.h * CELL + BAND};
   }

   /** Whether a point lies on the cells (else the plan says nothing there). */
   public boolean covers(double x, double z) {
      int i = (int)Math.floor((x - this.x0) / CELL);
      int j = (int)Math.floor((z - this.z0) / CELL);
      return i >= 0 && j >= 0 && i < this.w && j < this.h;
   }

   /** The cell's kind at a point: OPEN off the cells. */
   byte at(double x, double z) {
      int i = (int)Math.floor((x - this.x0) / CELL);
      int j = (int)Math.floor((z - this.z0) / CELL);
      return i < 0 || j < 0 || i >= this.w || j >= this.h ? OPEN : this.cells[i * this.h + j];
   }

   /** Whether a point is closed to a road (on a lot or inside the walls, not on the plan's own ways). */
   public boolean closed(double x, double z) {
      return this.at(x, z) == CLOSED;
   }

   /**
    * Route's factor at a point for a search on cells `step` apart: 0.5 on the plan's ways; closed within a cell of a
    * closed lot (a road is several blocks wide: its middle keeps a cell off), dear for the coarse search; FIELD on farm
    * lots.
    */
   public double factor(double x, double z, double step) {
      byte k = this.at(x, z);
      if (k == CHEAP) {
         return 0.5;
      }

      if (k == CLOSED || this.nearClosed(x, z)) {
         return step > CELL ? LOT_COARSE : Double.POSITIVE_INFINITY;
      }

      return k == FARM ? FIELD : 1.0;
   }

   /** Whether a cell next to the point's (of the eight round it) is closed. */
   private boolean nearClosed(double x, double z) {
      int ci = (int)Math.floor((x - this.x0) / CELL);
      int cj = (int)Math.floor((z - this.z0) / CELL);
      for (int i = Math.max(0, ci - 1); i <= Math.min(this.w - 1, ci + 1); i++) {
         for (int j = Math.max(0, cj - 1); j <= Math.min(this.h - 1, cj + 1); j++) {
            if (this.cells[i * this.h + j] == CLOSED) {
               return true;
            }
         }
      }

      return false;
   }

   /** The cells whose middles lie inside a closed outline set to `kind`. */
   private void fill(List<double[]> outline, byte kind) {
      double minX = Double.MAX_VALUE;
      double minZ = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double maxZ = -Double.MAX_VALUE;
      for (double[] v : outline) {
         minX = Math.min(minX, v[0]);
         minZ = Math.min(minZ, v[1]);
         maxX = Math.max(maxX, v[0]);
         maxZ = Math.max(maxZ, v[1]);
      }

      int i0 = Math.max(0, (int)Math.floor((minX - this.x0) / CELL));
      int i1 = Math.min(this.w - 1, (int)Math.floor((maxX - this.x0) / CELL));
      int j0 = Math.max(0, (int)Math.floor((minZ - this.z0) / CELL));
      int j1 = Math.min(this.h - 1, (int)Math.floor((maxZ - this.z0) / CELL));
      for (int i = i0; i <= i1; i++) {
         for (int j = j0; j <= j1; j++) {
            if (inside(outline, this.x0 + (i + 0.5) * CELL, this.z0 + (j + 0.5) * CELL)) {
               this.cells[i * this.h + j] = kind;
            }
         }
      }
   }

   /** The cells within `half` of a line (and the cell each point is in) set to `kind`, over lots too. */
   private void stamp(List<double[]> line, double half, byte kind) {
      int r = (int)Math.ceil(half / CELL);
      for (int k = 0; k < line.size(); k++) {
         double[] a = line.get(k);
         double[] b = k + 1 < line.size() ? line.get(k + 1) : a;
         int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / (CELL * 0.5)));
         for (int s = 0; s <= n; s++) {
            double x = a[0] + (b[0] - a[0]) * s / n;
            double z = a[1] + (b[1] - a[1]) * s / n;
            int ci = (int)Math.floor((x - this.x0) / CELL);
            int cj = (int)Math.floor((z - this.z0) / CELL);
            for (int i = Math.max(0, ci - r); i <= Math.min(this.w - 1, ci + r); i++) {
               for (int j = Math.max(0, cj - r); j <= Math.min(this.h - 1, cj + r); j++) {
                  double mx = this.x0 + (i + 0.5) * CELL;
                  double mz = this.z0 + (j + 0.5) * CELL;
                  if (Math.abs(mx - x) <= half + CELL * 0.5 && Math.abs(mz - z) <= half + CELL * 0.5) {
                     this.cells[i * this.h + j] = kind;
                  }
               }
            }
         }
      }
   }

   /** Even-odd ray test. */
   static boolean inside(List<double[]> poly, double x, double z) {
      boolean in = false;
      int n = poly.size();
      for (int i = 0, j = n - 1; i < n; j = i++) {
         double[] a = poly.get(i);
         double[] b = poly.get(j);
         if ((a[1] > z) != (b[1] > z) && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) {
            in = !in;
         }
      }

      return in;
   }
}
