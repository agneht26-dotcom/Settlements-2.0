/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stairs up onto the stone walls from the town side (user, 2026-10-13: "walls should have stairs from the ground level
 * so you can reach the top of the wall from inside, this was in Settlements 1.0"), one about every 48 blocks along a
 * wall, worked out once for the whole plan.
 * <ul>
 *    <li>A flight is two blocks wide and all stair blocks, a block up a step, from the ground to the walkway; at the
 *    top a landing of full blocks joins it to the walk (user: "make the entire stair made of stairs till the very
 *    top, the top should be made of blocks, and it should actually connect to the wall at the top").</li>
 *    <li>It climbs along the axis nearest the wall and keeps against the wall's inner face: where a slanting wall draws
 *    away or comes nearer, the next step stands a block sideways, so one of its two lanes always carries straight
 *    on.</li>
 *    <li>Nothing is built within two blocks of a flight or of the ground before its foot (user: "there should be gap
 *    between the stairs going up to wall platform and structures so mobs can easily path find onto the stairs"): a
 *    place with room is taken first; failing that the buildings in the way are cut back ({@link #clear}).</li>
 * </ul>
 */
public final class WallStairs {
   /** A flight about every this many blocks along a wall (1.0's spacing). */
   static final int EVERY = 48;
   /** Buildings keep this far from a flight and from the ground before its foot. */
   static final int GAP = 2;
   /** The ground kept clear before the foot, along the flight. */
   static final int APPROACH = 3;
   /** Two flights' feet are at least this far apart. */
   private static final double APART = 28.0;
   /** A building cut back for a flight keeps at least this share of its ground, or is left out. */
   private static final double KEEP = 0.5;
   /**
    * How far a flight keeps from a capital's castle gate: past its gatehouse's towers and the gate lodges either side
    * (`Castles.lodge`, the user's PN-5: "the wall stair ... moves further along").
    */
   static final double LODGED = 36.0;

   /**
    * A flight: its steps {x, z, y, lane, step} (a stair block each; lane 0 against the wall, 1 beside it), its landing
    * {x, z, y, lane} (full blocks level with the walk), the ground before its foot {x, z}, the way it climbs (0 north,
    * 1 east, 2 south, 3 west), whether it is of timber (small towns), and the way from the wall into the town.
    */
   public record Flight(List<int[]> steps, List<int[]> landing, List<int[]> foot, int facing, boolean timber, double ix, double iz) {
      /** {minX, minZ, maxX, maxZ} of its blocks. */
      public int[] box() {
         int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
         for (List<int[]> part : List.of(this.steps, this.landing)) {
            for (int[] c : part) {
               b[0] = Math.min(b[0], c[0]);
               b[1] = Math.min(b[1], c[1]);
               b[2] = Math.max(b[2], c[0]);
               b[3] = Math.max(b[3], c[1]);
            }
         }

         return b;
      }

      /** The blocks kept clear of buildings: the flight, its landing and the ground before its foot, and GAP round them. */
      Set<Long> zone() {
         Set<Long> zone = new HashSet<>();
         for (List<int[]> part : List.of(this.steps, this.landing, this.foot)) {
            for (int[] c : part) {
               for (int dx = -GAP; dx <= GAP; dx++) {
                  for (int dz = -GAP; dz <= GAP; dz++) {
                     zone.add(key(c[0] + dx, c[1] + dz));
                  }
               }
            }
         }

         return zone;
      }
   }

   private WallStairs() {
   }

   static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   private static final int STONE = 1;
   private static final int TOWER = 2;
   private static final int LOW = 4;

   /** The walls' blocks from above: each column's top and what stands there (a stone wall, a tower, a low parapet or a palisade). */
   private static Map<Long, int[]> raster(WallLayout walls) {
      Map<Long, int[]> at = new HashMap<>();
      for (WallLayout.Piece p : walls.pieces) {
         double reach = p.kind() == WallLayout.Kind.PALISADE ? 0.75 : p.half() + 0.25;
         double dx = p.bx() - p.ax();
         double dz = p.bz() - p.az();
         double len2 = dx * dx + dz * dz;
         int flags = p.kind() == WallLayout.Kind.STONE ? p.half() <= 1.0 ? LOW : STONE : 0;
         for (int x = (int)Math.floor(Math.min(p.ax(), p.bx()) - reach - 1); x <= (int)Math.ceil(Math.max(p.ax(), p.bx()) + reach); x++) {
            for (int z = (int)Math.floor(Math.min(p.az(), p.bz()) - reach - 1); z <= (int)Math.ceil(Math.max(p.az(), p.bz()) + reach); z++) {
               double px = x + 0.5;
               double pz = z + 0.5;
               double t = len2 == 0.0 ? 0.0 : ((px - p.ax()) * dx + (pz - p.az()) * dz) / len2;
               if (t < 0.0 || t > 1.0 || Fast.hypot(px - p.ax() - dx * t, pz - p.az() - dz * t) > reach) {
                  continue;
               }

               int[] cell = at.get(key(x, z));
               if (cell == null || p.top() > cell[0]) {
                  at.put(key(x, z), new int[]{p.top(), flags | (cell == null ? 0 : cell[1] & TOWER)});
               }
            }
         }
      }

      for (WallLayout.Tower t : walls.towers) {
         int r = (int)Math.ceil(t.radius()) + 1;
         for (int x = (int)Math.floor(t.x()) - r; x <= (int)Math.floor(t.x()) + r; x++) {
            for (int z = (int)Math.floor(t.z()) - r; z <= (int)Math.floor(t.z()) + r; z++) {
               if (Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) > t.radius()) {
                  continue;
               }

               int[] cell = at.get(key(x, z));
               at.put(key(x, z), new int[]{cell == null ? t.top() : Math.max(cell[0], t.top()), TOWER});
            }
         }
      }

      return at;
   }

   /** The plan's lots by chunk, for the ground as built (a lot's terrace) and the buildings in a flight's way. */
   private static final class Lots {
      final CityPlan plan;
      final GroundPlan ground;
      final Map<Long, List<Integer>> byChunk = new HashMap<>();
      /** A capital's castle gate, its lodges either side along the wall (PN-5): no flight within LODGED of it. */
      final List<double[]> lodged = new ArrayList<>();

      Lots(CityPlan plan, GroundPlan ground) {
         this.plan = plan;
         this.ground = ground;
         for (CityPlan.Wall w : plan.walls()) {
            if ("capital".equals(plan.tier()) && WallLayout.castleKind(w.kind()) && !w.gates().isEmpty()) {
               this.lodged.add(w.gates().get(0));
            }
         }

         for (int p = 0; p < plan.plots().size(); p++) {
            double[] b = Shapes.box(plan.plots().get(p).outline());
            for (int cx = Math.floorDiv((int)Math.floor(b[0]), 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(b[1]), 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
                  this.byChunk.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(p);
               }
            }
         }
      }

      List<Integer> near(int x, int z) {
         return this.byChunk.getOrDefault(key(Math.floorDiv(x, 16), Math.floorDiv(z, 16)), List.of());
      }

      /** The ground's height at a block as it is built: its lot's terrace, or the ground plan. */
      int height(int x, int z) {
         double px = x + 0.5;
         double pz = z + 0.5;
         if (!this.ground.ramp(px, pz)) {
            for (int p : this.near(x, z)) {
               if (Shapes.inside(this.plan.plots().get(p).outline(), px, pz)) {
                  int terrace = this.ground.terrace(p);
                  if (terrace != Integer.MIN_VALUE) {
                     return terrace;
                  }

                  break;
               }
            }
         }

         return (int)Math.round(this.ground.target(px, pz));
      }

      /** Whether a building (a main building or a shed) stands on any of the blocks. */
      boolean built(Set<Long> zone) {
         for (long k : zone) {
            int x = (int)(k >> 32);
            int z = (int)k;
            for (int p : this.near(x, z)) {
               CityPlan.Plot plot = this.plan.plots().get(p);
               if (plot.footprint() != null && Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
                  return true;
               }

               for (List<double[]> shed : plot.sheds()) {
                  if (Shapes.inside(shed, x + 0.5, z + 0.5)) {
                     return true;
                  }
               }
            }
         }

         return false;
      }
   }

   /** The flights of a plan's walls. */
   static List<Flight> lay(CityPlan plan, GroundPlan ground, WallLayout walls) {
      List<Flight> out = new ArrayList<>();
      if (walls.pieces.isEmpty()) {
         return out;
      }

      Map<Long, int[]> cells = raster(walls);
      Lots lots = new Lots(plan, ground);
      // Wood up to market towns, stone from towns up (user, 2026-10-13).
      boolean timber = "market_town".equals(plan.tier());
      // A wall's pieces follow each other, their length along the wall rising; a new wall starts again from nothing.
      int from = 0;
      for (int k = 1; k <= walls.pieces.size(); k++) {
         if (k == walls.pieces.size() || walls.pieces.get(k).along() < walls.pieces.get(k - 1).along()) {
            wall(walls.pieces.subList(from, k), walls, ground, cells, lots, timber, out);
            from = k;
         }
      }

      return out;
   }

   private static void wall(List<WallLayout.Piece> run, WallLayout walls, GroundPlan ground, Map<Long, int[]> cells, Lots lots, boolean timber, List<Flight> out) {
      WallLayout.Piece last = run.get(run.size() - 1);
      double end = last.along() + Fast.hypot(last.bx() - last.ax(), last.bz() - last.az());
      for (int mark = EVERY / 2; mark < end; mark += EVERY) {
         // On a slanting wall a flight only at every third mark (user, 2026-10-15: "less stairs that on sides of walls
         // that are diagonal, this is so stairs on walls are less wierd": a flight against a slanting face steps
         // sideways every few blocks).
         boolean slantOk = (mark - EVERY / 2) / EVERY % SLANT_EVERY == 0;
         // The flight nearest the mark that fits: first one that needs no building cut back, then any.
         Flight flight = null;
         for (int pass = 0; pass < 2 && flight == null; pass++) {
            for (int off = 0; off <= EVERY / 2 && flight == null; off += 2) {
               for (int sign : off == 0 ? new int[]{1} : new int[]{1, -1}) {
                  double a = mark + off * sign;
                  WallLayout.Piece p = at(run, a);
                  if (flight != null || p == null || p.kind() != WallLayout.Kind.STONE || p.half() <= 1.0 || !slantOk && slanting(p)) {
                     continue;
                  }

                  for (int dir : new int[]{1, -1}) {
                     Flight f = flight == null ? flight(p, a - p.along(), dir, walls, ground, cells, lots, timber) : null;
                     if (f != null && apart(f, out) && (pass == 1 || !lots.built(f.zone()))) {
                        flight = f;
                     }
                  }
               }
            }
         }

         if (flight != null) {
            out.add(flight);
         }
      }
   }

   /** On a slanting wall, a flight at every SLANT_EVERY-th mark only. */
   static final int SLANT_EVERY = 3;

   /** Whether a piece runs more than about 15 degrees off the nearest axis. */
   static boolean slanting(WallLayout.Piece p) {
      double dx = Math.abs(p.bx() - p.ax());
      double dz = Math.abs(p.bz() - p.az());
      double len = Fast.hypot(dx, dz);
      return len > 1e-6 && Math.min(dx, dz) / len > 0.26;
   }

   /** The piece of a wall's run that holds the point `a` blocks along the wall (null where the wall is not built). */
   private static WallLayout.Piece at(List<WallLayout.Piece> run, double a) {
      for (WallLayout.Piece p : run) {
         if (a >= p.along() && a <= p.along() + Fast.hypot(p.bx() - p.ax(), p.bz() - p.az())) {
            return p;
         }
      }

      return null;
   }

   private static boolean apart(Flight f, List<Flight> others) {
      int[] foot = f.steps().get(0);
      for (Flight o : others) {
         int[] other = o.steps().get(0);
         if (Fast.hypot(foot[0] - other[0], foot[1] - other[1]) < APART) {
            return false;
         }
      }

      return true;
   }

   /** A flight from `t0` blocks along a piece, climbing along the wall (dir 1) or back along it (-1); null if it does not fit. */
   private static Flight flight(WallLayout.Piece p, double t0, int dir, WallLayout walls, GroundPlan ground, Map<Long, int[]> cells, Lots lots, boolean timber) {
      double len = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
      if (len < 1e-6) {
         return null;
      }

      double ux = (p.bx() - p.ax()) / len;
      double uz = (p.bz() - p.az()) / len;
      double ix = -p.ox();
      double iz = -p.oz();
      int f = Math.abs(ux) >= Math.abs(uz) ? ux * dir >= 0.0 ? 1 : 3 : uz * dir >= 0.0 ? 2 : 0;
      int sx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int sz = f == 2 ? 1 : f == 0 ? -1 : 0;
      // Sideways, towards the wall.
      int qx = -sz;
      int qz = sx;
      if (qx * ix + qz * iz > 0.0) {
         qx = -qx;
         qz = -qz;
      }

      int x = (int)Math.floor(p.ax() + ux * t0 + ix * (p.half() + 0.75));
      int z = (int)Math.floor(p.az() + uz * t0 + iz * (p.half() + 0.75));
      // Against the wall's face: out of the wall, then up to it.
      for (int k = 0; k < 2 && cells.containsKey(key(x, z)); k++) {
         x -= qx;
         z -= qz;
      }

      for (int k = 0; k < 2 && !cells.containsKey(key(x + qx, z + qz)); k++) {
         x += qx;
         z += qz;
      }

      int[] wall = cells.get(key(x + qx, z + qz));
      if (cells.containsKey(key(x, z)) || wall == null || wall[1] != STONE) {
         return null;
      }

      // The gates and towers near enough to matter.
      List<WallLayout.Gate> gates = new ArrayList<>();
      for (WallLayout.Gate g : walls.gates) {
         if (Fast.hypot(g.x() - x, g.z() - z) < 64.0) {
            gates.add(g);
         }
      }

      List<WallLayout.Tower> towers = new ArrayList<>();
      for (WallLayout.Tower t : walls.towers) {
         if (Fast.hypot(t.x() - x, t.z() - z) < 64.0) {
            towers.add(t);
         }
      }

      int top = wall[0];
      // The ground before the foot: level with the foot, open, and kept clear.
      List<int[]> foot = new ArrayList<>();
      int g0 = lots.height(x - sx, z - sz);
      for (int back = 1; back <= APPROACH; back++) {
         for (int lane = 0; lane < 2; lane++) {
            int ax = x - sx * back - qx * lane;
            int az = z - sz * back - qz * lane;
            if (back <= 2 && (cells.containsKey(key(ax, az)) || !free(ax, az, lots, gates, towers) || Math.abs(lots.height(ax, az) - g0) > 1)) {
               return null;
            }

            foot.add(new int[]{ax, az});
         }
      }

      int rise = top - g0;
      if (rise < 2 || rise > 24) {
         return null;
      }

      List<int[]> steps = new ArrayList<>();
      List<int[]> landing = new ArrayList<>();
      for (int k = 0; k < rise + 2; k++) {
         if (k > 0) {
            x += sx;
            z += sz;
            // Still against the wall: a block sideways where it has come nearer or drawn away.
            if (cells.containsKey(key(x, z))) {
               x -= qx;
               z -= qz;
            } else if (!cells.containsKey(key(x + qx, z + qz))) {
               x += qx;
               z += qz;
            }
         }

         int[] beside = cells.get(key(x + qx, z + qz));
         if (beside == null || beside[1] != STONE || beside[0] != top) {
            return null;
         }

         boolean step = k < rise;
         int y = step ? g0 + 1 + k : top;
         for (int lane = 0; lane < 2; lane++) {
            int cx = x - qx * lane;
            int cz = z - qz * lane;
            if (cells.containsKey(key(cx, cz)) || !free(cx, cz, lots, gates, towers) || lots.height(cx, cz) > y - 1) {
               return null;
            }

            (step ? steps : landing).add(step ? new int[]{cx, cz, y, lane, k} : new int[]{cx, cz, y, lane});
         }
      }

      return new Flight(steps, landing, foot, f, timber, ix, iz);
   }

   /**
    * Ground a flight may stand on: the plan's own dry ground, off the ramps, clear of gateways and towers (and a capital's
    * gate lodges).
    */
   private static boolean free(int x, int z, Lots lots, List<WallLayout.Gate> gates, List<WallLayout.Tower> towers) {
      GroundPlan ground = lots.ground;
      double px = x + 0.5;
      double pz = z + 0.5;
      for (double[] g : lots.lodged) {
         if (Fast.hypot(px - g[0], pz - g[1]) <= LODGED) {
            return false;
         }
      }

      if (!ground.covers(px, pz) || ground.kind(px, pz) == GroundPlan.WATER || ground.ramp(px, pz)) {
         return false;
      }

      for (WallLayout.Gate g : gates) {
         if (Fast.hypot(px - g.x(), pz - g.z()) <= g.half() + 7.0) {
            return false;
         }
      }

      for (WallLayout.Tower t : towers) {
         if (Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 1.5) {
            return false;
         }
      }

      return true;
   }

   // ------------------------------------------------------------------ room round the flights

   /**
    * The plan with the buildings in the flights' way cut back: each is cut straight (along an axis, or along the wall)
    * so that no block of a flight's clear ground is left under it, keeping as much of it as can be; one that would
    * lose more than half, or be left under six blocks wide (a shed three), is left out. Landmarks are never left out.
    */
   static CityPlan clear(CityPlan plan, List<Flight> flights) {
      if (flights.isEmpty() || plan.plots().isEmpty()) {
         return plan;
      }

      Map<Long, List<Integer>> byChunk = new HashMap<>();
      for (int p = 0; p < plan.plots().size(); p++) {
         CityPlan.Plot plot = plan.plots().get(p);
         if (plot.footprint() == null && plot.sheds().isEmpty()) {
            continue;
         }

         double[] b = Shapes.box(plot.outline());
         for (int cx = Math.floorDiv((int)Math.floor(b[0]), 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
            for (int cz = Math.floorDiv((int)Math.floor(b[1]), 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
               byChunk.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(p);
            }
         }
      }

      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      boolean changed = false;
      for (Flight flight : flights) {
         Set<Long> zone = flight.zone();
         Set<Integer> near = new java.util.TreeSet<>();
         for (long k : zone) {
            near.addAll(byChunk.getOrDefault(key(Math.floorDiv((int)(k >> 32), 16), Math.floorDiv((int)k, 16)), List.of()));
         }

         for (int p : near) {
            CityPlan.Plot plot = plots.get(p);
            List<double[]> footprint = plot.footprint();
            if (footprint != null) {
               List<double[]> cut = cut(footprint, zone, flight, 6.0);
               if (cut == null && plot.landmark() != null) {
                  cut = cut(footprint, zone, flight, 0.0);
                  cut = cut == null ? footprint : cut;
               }

               footprint = cut;
            }

            List<List<double[]>> sheds = new ArrayList<>();
            for (List<double[]> shed : plot.sheds()) {
               List<double[]> cut = cut(shed, zone, flight, 3.0);
               if (cut != null) {
                  sheds.add(cut);
               }
            }

            if (footprint != plot.footprint() || !sheds.equals(plot.sheds())) {
               plots.set(p, new CityPlan.Plot(plot.use(), plot.landmark(), plot.crop(), plot.storeys(), plot.ward(), plot.outline(), plot.front(), plot.faces(),
                  footprint, sheds));
               changed = true;
            }
         }
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /**
    * A building's outline cut clear of a flight's ground: the outline itself if it stands on none of it; else the
    * biggest part left by one straight cut (west, east, north or south of the blocks in its way, or further from the
    * wall than they are); null if that is under `KEEP` of it or narrower than `width`.
    */
   static List<double[]> cut(List<double[]> outline, Set<Long> zone, Flight flight, double width) {
      double[] box = Shapes.box(outline);
      double minX = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double minZ = Double.MAX_VALUE;
      double maxZ = -Double.MAX_VALUE;
      double far = -Double.MAX_VALUE;
      for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
            if (!zone.contains(key(x, z)) || !Shapes.inside(outline, x + 0.5, z + 0.5)) {
               continue;
            }

            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x + 1.0);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z + 1.0);
            for (int c = 0; c < 4; c++) {
               far = Math.max(far, (x + (c & 1)) * flight.ix() + (z + (c >> 1)) * flight.iz());
            }
         }
      }

      if (far == -Double.MAX_VALUE) {
         return outline;
      }

      double whole = area(outline);
      List<double[]> best = null;
      double bestArea = 0.0;
      double[][] cuts = {{-1.0, 0.0, -minX}, {1.0, 0.0, maxX}, {0.0, -1.0, -minZ}, {0.0, 1.0, maxZ}, {flight.ix(), flight.iz(), far}};
      for (double[] c : cuts) {
         List<double[]> part = clip(outline, c[0], c[1], c[2]);
         double a = part.size() < 3 ? 0.0 : area(part);
         if (a > bestArea && a >= whole * KEEP && width(part) >= width) {
            best = part;
            bestArea = a;
         }
      }

      return best;
   }

   /** The part of a convex outline where nx * x + nz * z is at least c. */
   static List<double[]> clip(List<double[]> outline, double nx, double nz, double c) {
      List<double[]> out = new ArrayList<>();
      int n = outline.size();
      for (int i = 0; i < n; i++) {
         double[] a = outline.get(i);
         double[] b = outline.get((i + 1) % n);
         double da = a[0] * nx + a[1] * nz - c;
         double db = b[0] * nx + b[1] * nz - c;
         if (da >= 0.0) {
            out.add(a);
         }

         if (da >= 0.0 != db >= 0.0 && Math.abs(da - db) > 1e-12) {
            double t = da / (da - db);
            out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
         }
      }

      return out;
   }

   static double area(List<double[]> outline) {
      double s = 0.0;
      for (int i = 0; i < outline.size(); i++) {
         double[] a = outline.get(i);
         double[] b = outline.get((i + 1) % outline.size());
         s += a[0] * b[1] - b[0] * a[1];
      }

      return Math.abs(s) / 2.0;
   }

   /** A convex outline's width: across its narrowest way. */
   static double width(List<double[]> outline) {
      double best = Double.MAX_VALUE;
      int n = outline.size();
      for (int i = 0; i < n; i++) {
         double[] a = outline.get(i);
         double[] b = outline.get((i + 1) % n);
         double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (len < 1e-6) {
            continue;
         }

         double span = 0.0;
         for (double[] p : outline) {
            span = Math.max(span, Math.abs((p[0] - a[0]) * (b[1] - a[1]) - (p[1] - a[1]) * (b[0] - a[0])) / len);
         }

         best = Math.min(best, span);
      }

      return best == Double.MAX_VALUE ? 0.0 : best;
   }
}
