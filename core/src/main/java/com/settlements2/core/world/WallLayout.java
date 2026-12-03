/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;

/**
 * The walls as they are built (PLAN §8, M4's first form): each wall's built line cut into pieces, with a profile by
 * tier and ring (height, thickness), towers at the plan's towers and where the wall stops at water or a cliff, and
 * openings at the gates.
 * <ul>
 *    <li>Stone walls are level between towers (1.0's rule: the top only changes at a tower), standing on the ground
 *    plan.</li>
 *    <li>Palisades follow the ground: their top is a ten-block moving average of it (M4-9, after williamcwi's GDMC
 *    entry).</li>
 *    <li>Where a cliff already defends the town, no wall is built (M4-10, after the 2026 GDMC winner): the land
 *    outside drops six blocks within six. Water does not count: walls run along the shore (with water gates).</li>
 * </ul>
 */
public final class WallLayout {
   public enum Kind {
      STONE,
      PALISADE
   }

   /**
    * A straight piece of wall from a to b: half its thickness, its top (the walkway; merlons stand one higher on the
    * outer edge), the outward normal, and the length along the wall at a (for the rhythm of the merlons).
    */
   /**
    * A built stretch of wall: its ends, half its thickness, its top, the way out, how far along the wall it starts, its
    * kind, and from how many blocks above its foot it is timber (0: stone all the way; user, 2026-10-13: "sometimes
    * lower tier, like half wood and half stone").
    */
   public record Piece(double ax, double az, double bx, double bz, double half, int top, double ox, double oz, double along, Kind kind, int timber) {
      public Piece(double ax, double az, double bx, double bz, double half, int top, double ox, double oz, double along, Kind kind) {
         this(ax, az, bx, bz, half, top, ox, oz, along, kind, 0);
      }
   }

   /**
    * A wall's span over a river (the user's 0w.61, 2026-10-18, and their picks of 2026-11-02, "B: raised wall walk"):
    * where a stone wall stops at a river, a tower on each shore (a, b: their middles), the wall walk carried across
    * between them on arches, at the walk's height at each tower's door (walkA, walkB) and climbing SPAN_RISE over the
    * higher onto its deck, so boats pass under; half its width, the way out of the town (ox, oz), the water's surface,
    * and a covered timber gallery along it (cities and capitals).
    */
   public record Span(double ax, double az, double bx, double bz, double half, int walkA, int walkB, int deck, double ox, double oz, int water,
      boolean gallery) {
   }

   /**
    * A wall's span stands this many blocks over the higher wall walk: level with it since the 35th list's 1g.20 (the
    * user's pick "Keep raised walk, polish": a level deck; its 4 over (BR-14) humped a short span to a peak in its middle,
    * its gallery's roof with it). The arches under it keep the boats' way (8 and more over the water).
    */
   static final int SPAN_RISE = 0;
   /** The longest river gap a span crosses (blocks along the wall's line). */
   static final double SPAN_MAX = 64.0;

   /** A tower: its middle, radius and top (the floor of its roof platform); gate towers have a pointed roof. */
   public record Tower(double x, double z, double radius, int top, Kind kind, boolean roof) {
   }

   /** An opening at a gate: its middle, the wall's direction there, half its width, its height above the floor. */
   public record Gate(double x, double z, double dx, double dz, double half, int height, int floor, Kind kind) {
   }

   /**
    * A dock at a water gate: where its way leaves the wall's outer face (x, z), the way out (ox, oz), a path to `start`
    * blocks out (across the shore), the deck from there to `length`, the deck's height and half its width.
    */
   /**
    * A dock (M4): from its water gate's middle (x, z) out the way (ox, oz); the water from `start` to `length` blocks
    * out; its deck's height; half its width; the gate's floor and how far out the wall's face is (the path across the
    * shore runs down from the floor at the face to the deck, a block a block).
    */
   public record Dock(double x, double z, double ox, double oz, int start, int length, int deck, double half, int floor, int face, boolean main,
      int river) {
      /**
       * The same, `river` the river's width (blocks) straight out where it is one (0: the sea or a lake): there a quay
       * along the bank instead of a jetty out (the user's 34th list, 1f.1, "Quay along the bank ... short jetties out only
       * on the sea and lakes, never across a river"; ChunkLayout.docks).
       */
      public Dock(double x, double z, double ox, double oz, int start, int length, int deck, double half, int floor, int face, boolean main) {
         this(x, z, ox, oz, start, length, deck, half, floor, face, main, 0);
      }
   }

   /** Water narrower than this (blocks) straight out from a dock, a far bank beyond it, is a river (1f.1). */
   static final int RIVER_WIDE = 64;

   /**
    * The width of the water straight out from x, z along nx, nz, its near edge `from` blocks out, when a far bank
    * closes it within RIVER_WIDE (a river); 0 where none does (the sea, a lake).
    */
   static int riverWidth(TerrainSource terrain, double x, double z, double nx, double nz, int from) {
      for (int k = Math.max(0, from); k <= from + RIVER_WIDE; k++) {
         if (k > from && !terrain.water(x + nx * k, z + nz * k)) {
            return k - from;
         }
      }

      return 0;
   }

   /**
    * A dock as a river's: out past its quay's depth by a landing stage (RIVER_LANDING, where a wide enough river has
    * room: the jetty no further than a quarter across it), river its width. (The 35th list's 1g.24, the user's
    * screenshot "current state of docks": the jetty ended inside the quay along the bank, a notch in it.)
    */
   static Dock onRiver(Dock d, int river) {
      if (river <= 0) {
         return d;
      }

      // (Its walk at least GATE_WALK out of its water gate, level with its floor.)
      int deep = Math.max(2, Math.min(QUAY_DEEP, river / 3));
      int landing = Math.max(0, Math.min(RIVER_LANDING, river / 4 - deep));
      int length = Math.min(d.length(), Math.max(d.start() + deep + landing, GATE_WALK));
      return new Dock(d.x(), d.z(), d.ox(), d.oz(), d.start(), Math.max(length, d.start() + 1), d.deck(), d.half(), d.floor(), d.face(), d.main(), river);
   }

   /** A river quay's depth out from the bank (blocks). */
   public static final int QUAY_DEEP = 3;
   /** How far (blocks) a river's jetty reaches out past its quay, where the river is wide enough. */
   static final int RIVER_LANDING = 3;
   /** How far out of its water gate (blocks) a river's dock still reaches. */
   static final int GATE_WALK = 5;

   /**
    * A wall's height above the ground and its thickness, by kind and tier (PLAN §8's profile table), and whether its
    * upper half is timber.
    */
   public record Profile(int height, int thickness, Kind kind, boolean timber) {
      public Profile(int height, int thickness, Kind kind) {
         this(height, thickness, kind, false);
      }
   }

   public final List<Piece> pieces = new ArrayList<>();
   public final List<Tower> towers = new ArrayList<>();
   /** The walls' spans over rivers (0w.61). */
   public final List<Span> spans = new ArrayList<>();
   public final List<Gate> gates = new ArrayList<>();
   /** The plan's streets and roads, for the posterns (LIST-41 1o.13): where one runs on through a wall with no gate planned. */
   private List<List<double[]>> ways = List.of();
   /** Whether a postern is cut where a street runs on both sides of the outer wall and no gate is planned (the user's pick "Gate where it carries on", 2026-12-02; off only to measure it). */
   static final ThreadLocal<Boolean> POSTERNS = ThreadLocal.withInitial(() -> true);
   public final List<Dock> docks = new ArrayList<>();
   /** The main dock's finger quay and dock house (DockSlips.place), or null where the docks stay as they were. */
   public DockSlips.Place finger;

   /** Whether the block whose middle is at x, z stands on a wall or a tower (the finger quay keeps off them). */
   public boolean onWall(double x, double z) {
      for (Piece p : this.pieces) {
         if (Shapes.segment(x, z, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= p.half() + 0.5) {
            return true;
         }
      }

      for (Tower t : this.towers) {
         if (Fast.hypot(x - t.x(), z - t.z()) <= t.radius() + 0.5) {
            return true;
         }
      }

      return false;
   }
   /**
    * A barbican (user, 2026-10-14, the drawn design: "build it as drawn"): a walled court before a city's or capital's
    * square outer gate: its gate's middle (x, z), the wall's direction (dx, dz), the way out (ox, oz), half the court's
    * width, and how far out it runs from the wall's line (from, to).
    */
   public record Barbican(double x, double z, double dx, double dz, double ox, double oz, double half, double from, double to) {
   }

   public final List<Barbican> barbicans = new ArrayList<>();
   /** The walls on a grid, for ChunkLayout.walled's far points (WallIndex), made on the first ask. */
   volatile WallIndex index;
   /** Whether the outer wall has a moat (cities and capitals), and the pieces it follows (the outer wall, the barbicans). */
   public boolean moat;
   /**
    * The moat's water surface, one height all round (user, 2026-10-14: "moat water should be same height, while still
    * being 2 blocks under ground level"): MOAT_DROP under the lowest ground along the moat.
    */
   public int moatLevel = Integer.MIN_VALUE;
   public final List<Piece> moatPieces = new ArrayList<>();
   /** How far a barbican's court reaches out past the gatehouse's outer face (blocks). */
   static final double BARBICAN_LENGTH = 14.0;
   /** The stairs up onto the walls from inside (see {@link WallStairs}). */
   public final List<WallStairs.Flight> flights = new ArrayList<>();
   /** The pieces of the town's outer wall: never cut back (the town would stand open). */
   private final java.util.Set<Piece> outer = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
   /** Which of the plan's walls each piece and gate belongs to (by its place in the plan's list). */
   private final java.util.Map<Piece, Integer> pieceWall = new java.util.IdentityHashMap<>();
   private final java.util.Map<Gate, Integer> gateWall = new java.util.IdentityHashMap<>();

   /** A castle's wall (its curtain; the concentric inner ring of 2026-10-19 morning was taken out the same day). */
   public static boolean castleKind(String kind) {
      return "castle".equals(kind);
   }

   /** A heavy pillager palisade's thickness (logs). */
   static final int HEAVY_PALISADE = 3;

   /**
    * Whether this palisade is a heavy one (1.0's WallBuilder: "two in five" of the outposts and strongholds a palisade
    * three logs thick; here the pillager outposts and war camps). `h` is the plan's own hash (where it stands, its walls'
    * run), so every chunk agrees and all a site's palisades alike; villages' palisades are never heavy.
    */
   static boolean heavyPalisade(String wallKind, String tier, long h) {
      if (!"palisade".equals(wallKind) || !("outpost".equals(tier) || "war_camp".equals(tier))) {
         return false;
      }

      long k = (h + 0x632BE59BD9B4E019L) * 0xBF58476D1CE4E5B9L;
      return Math.floorMod(k ^ (k >>> 31), 5L) < 2;
   }

   /** A plan's own hash: where it stands and its walls' run (every chunk computes the same). */
   static long hash(CityPlan plan) {
      long h = (long)Math.floor(plan.centreX()) * 73856093L ^ (long)Math.floor(plan.centreZ()) * 19349663L;
      for (CityPlan.Wall wall : plan.walls()) {
         for (double[] v : wall.line()) {
            h = h * 31L + (long)Math.floor(v[0] * 7.0) * 83492791L + (long)Math.floor(v[1] * 7.0);
         }
      }

      return h;
   }

   /** Whether this plan's palisades are heavy ones (three thick). */
   static boolean heavy(CityPlan plan) {
      return heavyPalisade("palisade", plan.tier(), hash(plan));
   }

   /** The lowest a stone wall stands over its ground (1a.25). */
   public static final int MIN_STONE = 8;

   public static Profile profile(String wallKind, String tier) {
      if ("palisade".equals(wallKind)) {
         return new Profile(5, 1, Kind.PALISADE);
      }

      // Outer walls lower than they were (user, 2026-10-13: "outer walls could be less height"); inner rings and the
      // castle stand higher.
      // (Capitals' and cities' taller and thicker, the user's WL-1 and WL-3 of 2026-10-18: a capital's outer wall 12 high
      // and 6 thick, its inner ring 15, its castle 18; a city's 10 and 5, ring 12, castle 14.)
      // (No stone wall under MIN_STONE: the 29th list's 1a.25, "there snould be a minimum height for all walls, like 8,
      // this is cos there are some walls soo close to the ground"; the user's pick "Stone walls only": market towns' and
      // towns' were 6 and 7, palisades stay 5.)
      int outer = switch (tier) {
         case "city" -> 10;
         case "capital" -> 12;
         default -> MIN_STONE;
      };
      int thick = switch (tier) {
         case "city" -> 5;
         case "capital" -> 6;
         default -> 3;
      };
      return switch (wallKind) {
         case "ring" -> new Profile("capital".equals(tier) ? outer + 3 : outer + 2, thick, Kind.STONE);
         case "castle" -> new Profile("capital".equals(tier) ? 18 : Math.max(outer + 4, 12), Math.max(thick, 4), Kind.STONE);
         default -> new Profile(outer, thick, Kind.STONE);
      };
   }

   public static WallLayout of(CityPlan plan, GroundPlan ground, TerrainSource terrain) {
      return of(plan, ground, terrain, null);
   }

   /**
    * The same; `moatTown`: the atlas's word (Atlas.Site.moat, 0s.10: one or two moat towns a region, their land flattened
    * for it): a moat whatever the land, or none; null (a plan on its own, the tests): a moat where the land is flat
    * enough (flatMoat).
    */
   public static WallLayout of(CityPlan plan, GroundPlan ground, TerrainSource terrain, Boolean moatTown) {
      WallLayout layout = new WallLayout();
      List<List<double[]>> ways = new ArrayList<>(plan.streets());
      ways.addAll(plan.roads());
      layout.ways = ways;
      // Some market towns' and towns' outer walls are stone below and timber above (half of market towns, a third of
      // towns), picked from where the town stands and the run of its walls.
      long h = hash(plan);
      int roll = (int)Math.floorMod((h ^ (h >>> 29)) * 0x9E3779B97F4A7C15L >>> 17, 100L);
      int chance = switch (plan.tier()) {
         case "market_town" -> 50;
         case "town" -> 33;
         default -> 0;
      };
      for (CityPlan.Wall wall : plan.walls()) {
         layout.lines.add(wall.line());
         if (castleKind(wall.kind()) && wall.line().size() >= 3) {
            layout.castleLines.add(wall.line());
         }
      }

      for (CityPlan.Wall wall : plan.walls()) {
         Profile profile = profile(wall.kind(), plan.tier());
         if (heavyPalisade(wall.kind(), plan.tier(), h)) {
            profile = new Profile(profile.height(), HEAVY_PALISADE, profile.kind());
         }

         if ("outer".equals(wall.kind()) && roll < chance) {
            profile = new Profile(profile.height(), profile.thickness(), profile.kind(), true);
         }

         layout.add(wall, profile, ground, terrain, plan.tier());
         for (Piece p : layout.pieces) {
            layout.pieceWall.putIfAbsent(p, plan.walls().indexOf(wall));
         }

         for (Gate g : layout.gates) {
            layout.gateWall.putIfAbsent(g, plan.walls().indexOf(wall));
         }
      }

      // (A tower where two walls meet stands over the higher, all walls built: a castle's level wall joining the town's
      // wall where it steps down a slope stood 14 over the town wall's tower; never lower than it was, but see below: an
      // end tower on rising ground stood 8 over its wall.)
      layout.towers.replaceAll(t -> {
         if (t.kind() != Kind.STONE) {
            return t;
         }

         int top = layout.towerTop(t.x(), t.z(), t.radius(), t.top() - TOWER_RISE);
         return new Tower(t.x(), t.z(), t.radius(), Math.max(t.top(), top), t.kind(), t.roof());
      });
      layout.clearGateways();
      layout.mergeTowers();
      layout.capTowers();
      // (A dock whose walk a wall crosses out on the water is dropped: a castle grown to the shore, its wall bending back
      // over the water, ran across a city's main dock. From three past the wall's face: its own wall stands at its start.)
      // (A water gate inside a tower (its middle within the tower's round), all walls built, is dropped with its dock: its opening ran through the tower, which
      // has no gate leaf, so an open way with no door went through it; a regrown coast city's, DockGateTest COAST CITY/3,
      // 2026-11-12: the tower another wall's, laid after the docks were placed clear of this wall's own.)
      List<Dock> underTower = new ArrayList<>();
      for (Dock d : layout.docks) {
         for (Tower tw : layout.towers) {
            if (Fast.hypot(d.x() - tw.x(), d.z() - tw.z()) < tw.radius()) {
               underTower.add(d);
               break;
            }
         }
      }

      for (Dock d : underTower) {
         layout.docks.remove(d);
         layout.gates.removeIf(g -> Fast.hypot(g.x() - d.x(), g.z() - d.z()) < 1.0);
      }

      layout.docks.removeIf(d -> {
         for (Piece p : layout.pieces) {
            for (double t = d.start() + 3.0; t <= d.length(); t += 1.0) {
               double x = d.x() + d.ox() * (t + 0.5);
               double z = d.z() + d.oz() * (t + 0.5);
               if (Shapes.segment(x, z, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= p.half() + 0.5) {
                  return true;
               }
            }
         }

         for (Tower tw : layout.towers) {
            for (double t = d.start() + 3.0; t <= d.length(); t += 1.0) {
               if (Fast.hypot(d.x() + d.ox() * (t + 0.5) - tw.x(), d.z() + d.oz() * (t + 0.5) - tw.z()) <= tw.radius() + d.half() + 0.5) {
                  return true;
               }
            }
         }

         return false;
      });
      layout.mainDock(terrain);
      if (layout.docks.isEmpty() && ("hamlet".equals(plan.tier()) || "village".equals(plan.tier()))) {
         layout.landingStage(plan, ground, terrain);
      }
      // The finger quay with its dock house (DockSlips, the user's picks of 2026-11-13): settled once here, from the full
      // terrain, so every chunk draws the same one.
      layout.finger = DockSlips.place(plan.tier(), plan.archetype(), layout.docks, terrain, layout);
      // The moat round a city's or capital's outer wall (and its barbicans), and the pieces it keeps its distance from.
      layout.moat = (moatTown != null ? moatTown : "town".equals(plan.tier()) || big(plan.tier())) && plan.walls().stream().anyMatch(w -> "outer".equals(w.kind()));
      for (Piece p : layout.pieces) {
         if (layout.outer.contains(p)) {
            layout.moatPieces.add(p);
         }
      }

      // And the castle's wall where it is the town's edge (user, 2026-10-14: the moat "ends at the tower where an inner
      // wall meets the outer one": the stretch of the town's wall left to the castle's had none): its pieces whose
      // outer face looks out of the town.
      List<double[]> outerLine = null;
      for (CityPlan.Wall w : plan.walls()) {
         outerLine = "outer".equals(w.kind()) && w.line().size() >= 3 ? w.line() : outerLine;
      }

      for (Piece p : layout.pieces) {
         Integer wall = layout.pieceWall.get(p);
         if (outerLine == null || wall == null || layout.outer.contains(p) || p.kind() != Kind.STONE || !"castle".equals(plan.walls().get(wall).kind())) {
            continue;
         }

         double mx = (p.ax() + p.bx()) / 2.0 + p.ox() * (p.half() + 3.0);
         double mz = (p.az() + p.bz()) / 2.0 + p.oz() * (p.half() + 3.0);
         if (!Shapes.inside(outerLine, mx, mz)) {
            layout.moatPieces.add(p);
         }
      }

      // (Its water's level either way; a moat town's land is flattened for it, so it needs no flat land, only no more rise
      // along it than leaves the moat MOAT_DEEPEST deep at most: 0w.17.)
      boolean flat = layout.flatMoat(ground, terrain);
      layout.moat &= (moatTown != null ? layout.moatSpread <= MOAT_SPREAD : flat) && layout.moatLevel != Integer.MIN_VALUE;

      // Roofs on every tower of a big settlement (user, 2026-10-13: "all towers on big settlements should have roof",
      // big being towns and up); elsewhere only the gate towers have one.
      if ("town".equals(plan.tier()) || "city".equals(plan.tier()) || "capital".equals(plan.tier())) {
         layout.towers.replaceAll(t -> t.kind() == Kind.STONE && t.radius() >= 2.5 && !t.roof() ? new Tower(t.x(), t.z(), t.radius(), t.top(), t.kind(), true) : t);
      }

      layout.flights.addAll(WallStairs.lay(plan, ground, layout));
      return layout;
   }

   /** The index in the plan's walls of the wall a gate stands in, or null (Finds). */
   /** The index in the plan's walls of the wall a piece belongs to, or null (probes). */
   Integer wallOf(Piece p) {
      return this.pieceWall.get(p);
   }

   Integer wallOf(Gate g) {
      return this.gateWall.get(g);
   }

   /** Whether a piece is of the outer wall. */
   boolean isOuter(Piece p) {
      return this.outer.contains(p);
   }

   /**
    * A moat is at most this deep from the ground beside it to its bed (the user's 0w.17, 2026-10-18: "some moats are too
    * deep, max depth should be like 12 blocks"): its water lies MOAT_DROP under the lowest ground along it and is
    * MOAT_DEPTH deep, so the ground along it may rise at most MOAT_SPREAD over its lowest.
    */
   static final int MOAT_DEEPEST = 12;
   static final double MOAT_SPREAD = MOAT_DEEPEST - ChunkLayout.MOAT_DROP - ChunkLayout.MOAT_DEPTH;
   /** How far the ground along the moat's line rises over its lowest (flatMoat). */
   double moatSpread = Double.NaN;

   /** The most the ground may rise and fall along a moat, and between neighbouring samples 8 blocks apart. */
   static final double MOAT_FLAT = 6.0;
   static final double MOAT_STEP = 2.0;

   /**
    * Whether the land along the moat's line is flat enough for one (user, 2026-10-14: "if the terrain is not flat enough
    * don't spawn moats, this will make only small high tier settlements have moats; towns if flat enough can also have
    * moats"): the ground at the middle of the moat's band, every 8 blocks round the outer wall, within MOAT_FLAT and no
    * step over MOAT_STEP from one sample to the next.
    */
   private boolean flatMoat(GroundPlan ground, TerrainSource terrain) {
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      // (Looked at all round, a step or not: a moat town's water level is wanted whatever the land.)
      boolean steep = false;
      for (Piece p : this.moatPieces) {
         double len = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
         double prev = Double.NaN;
         double off = p.half() + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH / 2.0;
         for (double t = 0.0; t <= len; t += 4.0) {
            double x = p.ax() + (p.bx() - p.ax()) * t / Math.max(1e-9, len) + p.ox() * off;
            double z = p.az() + (p.bz() - p.az()) * t / Math.max(1e-9, len) + p.oz() * off;
            if (terrain.water(x, z)) {
               prev = Double.NaN;
               continue;
            }

            double h = ground.covers(x, z) ? ground.target(x, z) : terrain.height(x, z);
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
            steep |= !Double.isNaN(prev) && Math.abs(h - prev) > MOAT_STEP;

            prev = h;
         }
      }

      if (lo <= hi) {
         this.moatLevel = (int)Math.floor(lo) - ChunkLayout.MOAT_DROP;
         this.moatSpread = hi - Math.floor(lo);
      }

      return lo <= hi && hi - lo <= MOAT_FLAT && !steep;
   }

   /** The lowest and highest ground along a stretch, every two blocks (the ground plan where it covers, else the land). */
   /** A wall's piece whose ground climbs more than this a block along (and RUGGED_RISE or more in all) is left out. */
   static final double RUGGED = 0.5;
   static final double RUGGED_RISE = 6.0;
   /** Whether the 1k.24 rules are on, rugged ground and the parapets' steps (off only to measure them, RuggedWallTest). */
   static final ThreadLocal<Boolean> RUGGED_ON = ThreadLocal.withInitial(() -> true);
   /** Whether the pieces beside a planned gate are kept over a cliff or rugged ground (LIST-41 1o.13; off only to measure it). */
   static final ThreadLocal<Boolean> GATE_SIDES = ThreadLocal.withInitial(() -> true);

   /**
    * Whether a wall's piece a-b runs over rugged ground (the 39th list's 1k.24, the user's "the walls shouldnt step like
    * that, it shouldnt even make walls on such rugged terrain": a wall climbing a mountainside in tall steps): its ground
    * climbs RUGGED_RISE or more, more than RUGGED a block along. It is left out, as along a cliff; a stone wall ends in a
    * tower each side.
    */
   static boolean rugged(GroundPlan ground, TerrainSource terrain, double[] a, double[] b) {
      double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
      if (len < 1.0) {
         return false;
      }

      double[] range = groundRange(ground, terrain, a[0], a[1], b[0], b[1]);
      double rise = range[1] - range[0];
      return rise >= RUGGED_RISE && rise > RUGGED * len;
   }

   static double[] groundRange(GroundPlan ground, TerrainSource terrain, double ax, double az, double bx, double bz) {
      double len = Fast.hypot(bx - ax, bz - az);
      int n = Math.max(1, (int)Math.ceil(len / 2.0));
      double lo = Double.MAX_VALUE;
      double hi = -Double.MAX_VALUE;
      for (int k = 0; k <= n; k++) {
         double x = ax + (bx - ax) * k / n;
         double z = az + (bz - az) * k / n;
         double h = ground.covers(x, z) ? ground.target(x, z) : terrain.height(x, z);
         lo = Math.min(lo, h);
         hi = Math.max(hi, h);
      }

      return new double[]{lo, hi};
   }

   static boolean big(String tier) {
      return "city".equals(tier) || "capital".equals(tier);
   }

   /** Whether a gate of this wall gets a barbican: a square gate of a city's or capital's outer wall. */
   static boolean barbicanGate(String tier, CityPlan.Wall wall, double dx, double dz) {
      return big(tier) && "outer".equals(wall.kind()) && Math.max(Math.abs(dx), Math.abs(dz)) > 0.999;
   }

   /** A barbican's reach out from the wall's line, and half its width (as `add` builds it), for the ground plan. */
   static double[] barbicanSize(String tier) {
      Profile p = profile("outer", tier);
      double thick = p.thickness() / 2.0 + 1.0;
      double half = p.thickness() >= 4 ? 4.0 : 3.0;
      double radius = Math.max(3.0, thick + 1.0);
      return new double[]{thick + BARBICAN_LENGTH, half + radius};
   }

   /**
    * A barbican before a gate: side walls out from the gatehouse's towers, a front wall with its own gate, small towers
    * at the front corners; two thick and two lower than the wall. Left out if water lies in its court.
    */
   private void barbican(double[] at, double dx, double dz, double ox, double oz, double off, double thick, int wallTop, GroundPlan ground,
      TerrainSource terrain) {
      double to = thick + BARBICAN_LENGTH;
      for (double a = -off; a <= off; a += 2.0) {
         for (double o = thick; o <= to + 2.0; o += 2.0) {
            if (terrain.water(at[0] + dx * a + ox * o, at[1] + dz * a + oz * o)) {
               return;
            }
         }
      }

      int top = wallTop - 2;
      double lx = at[0] - dx * off;
      double lz = at[1] - dz * off;
      double rx = at[0] + dx * off;
      double rz = at[1] + dz * off;
      Piece left = new Piece(lx + ox * thick, lz + oz * thick, lx + ox * to, lz + oz * to, 1.0, top, -dx, -dz, 0.0, Kind.STONE, 0);
      Piece right = new Piece(rx + ox * thick, rz + oz * thick, rx + ox * to, rz + oz * to, 1.0, top, dx, dz, 0.0, Kind.STONE, 0);
      Piece front = new Piece(lx + ox * to, lz + oz * to, rx + ox * to, rz + oz * to, 1.0, top, ox, oz, 0.0, Kind.STONE, 0);
      for (Piece p : new Piece[]{left, right, front}) {
         this.pieces.add(p);
         this.outer.add(p);
      }

      double fx = at[0] + ox * to;
      double fz = at[1] + oz * to;
      int floor = (int)Math.round(ground.covers(fx, fz) ? ground.target(fx, fz) : terrain.height(fx, fz));
      double[] g = snap(new double[]{fx, fz}, dx, dz);
      this.gates.add(new Gate(g[0], g[1], dx, dz, 2.0, Math.max(3, Math.min(4, top - floor - 1)), floor, Kind.STONE));
      this.towers.add(new Tower(lx + ox * to, lz + oz * to, 2.5, top + 3, Kind.STONE, false));
      this.towers.add(new Tower(rx + ox * to, rz + oz * to, 2.5, top + 3, Kind.STONE, false));
      this.barbicans.add(new Barbican(at[0], at[1], dx, dz, ox, oz, off, thick, to));
   }

   /**
    * One tower where two overlap (user, 2026-10-14: "some wall junctions are generating 2 roofs at different heights
    * leading to an inaccessible door": where walls meet, each put a tower there): of two towers whose middles are
    * closer than their radii, the bigger (then the higher) stays.
    */
   /** A village's landing stage is this near the water from a street, and reaches out at most STAGE_REACH over it. */
   static final int STAGE_NEAR = 12;
   static final int STAGE_REACH = 8;

   /**
    * A village's or hamlet's landing stage (`docs/DOCKS.md`: "a landing stage: a short jetty ... a barrel or two"; built
    * as the docks are, see ChunkLayout.docks): from the point of its streets nearest the water (straight along an axis,
    * within STAGE_NEAR blocks, over no lot), a path down across the shore a block a block, then a jetty out until the
    * water is two deep (three blocks at least), at most STAGE_REACH; its deck a block over the water.
    */
   private void landingStage(CityPlan plan, GroundPlan ground, TerrainSource terrain) {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      double[] best = null;
      for (List<double[]> street : plan.streets()) {
         for (int i = 0; i + 1 < street.size(); i++) {
            double[] a = street.get(i);
            double[] b = street.get(i + 1);
            int n = Math.max(1, (int)Math.ceil(Fast.hypot(b[0] - a[0], b[1] - a[1]) / 2.0));
            for (int t = 0; t <= n; t++) {
               double px = Math.floor(a[0] + (b[0] - a[0]) * t / n) + 0.5;
               double pz = Math.floor(a[1] + (b[1] - a[1]) * t / n) + 0.5;
               if (terrain.water(px, pz)) {
                  continue;
               }

               for (int[] w : ways) {
                  for (int k = 1; k <= STAGE_NEAR && (best == null || k < best[4]); k++) {
                     double qx = px + w[0] * k;
                     double qz = pz + w[1] * k;
                     if (terrain.water(qx, qz)) {
                        best = new double[]{px, pz, w[0], w[1], k};
                        break;
                     }

                     if (ground.covers(qx, qz) && ground.kind(qx, qz) == GroundPlan.LOT) {
                        break;
                     }
                  }
               }
            }
         }
      }

      if (best == null) {
         return;
      }

      double x = best[0];
      double z = best[1];
      double nx = best[2];
      double nz = best[3];
      int from = (int)best[4] - 1;
      double water = terrain.waterSurface(x + nx * (from + 1), z + nz * (from + 1));
      int length = from + 1;
      while (length - from < STAGE_REACH) {
         double qx = x + nx * (length + 1);
         double qz = z + nz * (length + 1);
         if (!terrain.water(qx, qz) || length - from >= 3 && terrain.waterDepth(qx, qz) >= 2.0) {
            break;
         }

         length++;
      }

      int floor = (int)Math.round(ground.covers(x, z) ? ground.target(x, z) : terrain.height(x, z));
      int deck = (int)Math.round(water) + 1;
      // (The path down to it a block a block: not where the bank is steeper.)
      if (Double.isNaN(water) || length - from < 3 || floor - deck > from + 1) {
         return;
      }

      // (Its line along the block's middle: a jetty three wide; the path from the street never below the deck.)
      this.docks.add(onRiver(new Dock(x, z, nx, nz, from, length, deck, 1.5, Math.max(floor, deck), 0, false), riverWidth(terrain, x, z, nx, nz, from + 1)));
   }

   /** The main dock reaches out at most this far over the water. */
   static final int MAIN_REACH = 24;

   /**
    * The settlement's main dock (user, 2026-10-14: "if theres an open shore for the settlements then the biggest dock
    * should be the one nearest to the open shore"): of its docks the one with the most water round its end (a circle of
    * 32 blocks), reaching on out until the water is five deep and it is ten long over the water, at most MAIN_REACH; it
    * gets the biggest head (see ChunkLayout.docks). Only on the sea (the user's 0y.19, "only generate large docks on
    * oceans"): the water round its end counted where it is an ocean's; by a river or a lake every dock stays a jetty.
    */
   private void mainDock(TerrainSource terrain) {
      int best = -1;
      double most = -1.0;
      for (int i = 0; i < this.docks.size(); i++) {
         Dock d = this.docks.get(i);
         double ex = d.x() + d.ox() * d.length();
         double ez = d.z() + d.oz() * d.length();
         int wet = 0;
         for (int dx = -32; dx <= 32; dx += 4) {
            for (int dz = -32; dz <= 32; dz += 4) {
               wet += dx * dx + dz * dz <= 32 * 32 && terrain.water(ex + dx, ez + dz) && terrain.ocean(ex + dx, ez + dz) ? 1 : 0;
            }
         }

         if (wet > most) {
            most = wet;
            best = i;
         }
      }

      if (best < 0 || most <= 0.0) {
         return;
      }

      Dock d = this.docks.get(best);
      int length = d.length();
      while (length - d.start() < MAIN_REACH) {
         double qx = d.x() + d.ox() * (length + 1);
         double qz = d.z() + d.oz() * (length + 1);
         if (!terrain.water(qx, qz) || length - d.start() >= 10 && terrain.waterDepth(qx, qz) >= 5.0) {
            break;
         }

         length++;
      }

      this.docks.set(best, new Dock(d.x(), d.z(), d.ox(), d.oz(), d.start(), d.river() > 0 ? d.length() : length, d.deck(), d.half(), d.floor(), d.face(), true,
         d.river()));
   }

   private void mergeTowers() {
      List<Tower> kept = new ArrayList<>();
      List<Tower> order = new ArrayList<>(this.towers);
      order.sort((a, b) -> a.radius() != b.radius() ? Double.compare(b.radius(), a.radius()) : Integer.compare(b.top(), a.top()));
      for (Tower t : order) {
         boolean overlaps = false;
         for (Tower k : kept) {
            overlaps |= Fast.hypot(t.x() - k.x(), t.z() - k.z()) < t.radius() + k.radius() - 1.0;
         }

         if (!overlaps) {
            kept.add(t);
         }
      }

      // (Kept in their first order, so the layout stays the same from run to run; by identity: two walls' towers at one
      // corner, raised to the same top, are equal records, and every copy stayed.)
      java.util.Set<Tower> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
      keep.addAll(kept);
      this.towers.removeIf(t -> !keep.remove(t));
   }

   /** No other wall comes nearer a gate than this (blocks from the gate's middle). */
   static final double GATE_CLEAR = 10.0;

   /**
    * A clear way in at every gate (user, 2026-10-13: "gates where walls join leading to unreachable inside gate"; an
    * inner ring met the outer wall right at its gate): a piece of another wall (one not running along the gate's own
    * wall) is cut back to end GATE_CLEAR blocks from the gate, and a tower closes the cut end.
    */
   private void clearGateways() {
      for (Gate g : this.gates) {
         for (int k = 0; k < this.pieces.size(); k++) {
            Piece p = this.pieces.get(k);
            double vx = p.bx() - p.ax();
            double vz = p.bz() - p.az();
            double len = Fast.hypot(vx, vz);
            // (The gate's own wall is never cut, whichever way it runs: a water gate is square to the world, and a
            // slanting shore wall beside it was taken for another wall and cut back, leaving a breach; user,
            // 2026-10-14, "dock gates ... leave weird holes".)
            boolean own = this.gateWall.get(g) != null && this.gateWall.get(g).equals(this.pieceWall.get(p));
            if (len < 1e-9 || own || Math.abs((vx * g.dx() + vz * g.dz()) / len) > 0.85 || this.outer.contains(p)) {
               continue; // along the gate's own wall; or the town's outer wall, which is never opened
            }

            // Where the piece is within GATE_CLEAR of the gate: t1 < t < t2 along it.
            double fx = p.ax() - g.x();
            double fz = p.az() - g.z();
            double a = vx * vx + vz * vz;
            double b = 2.0 * (fx * vx + fz * vz);
            double c = fx * fx + fz * fz - GATE_CLEAR * GATE_CLEAR;
            double disc = b * b - 4.0 * a * c;
            if (disc <= 0.0) {
               continue;
            }

            double t1 = (-b - Math.sqrt(disc)) / (2.0 * a);
            double t2 = (-b + Math.sqrt(disc)) / (2.0 * a);
            if (t2 <= 0.0 || t1 >= 1.0) {
               continue;
            }

            this.pieces.remove(k);
            int at = k;
            if (t1 > 0.0 && t1 * len >= 2.0) {
               Piece cut = new Piece(p.ax(), p.az(), p.ax() + vx * t1, p.az() + vz * t1, p.half(), p.top(), p.ox(), p.oz(), p.along(), p.kind(), p.timber());
               this.pieceWall.put(cut, this.pieceWall.get(p));
               this.pieces.add(at++, cut);
               this.closeEnd(p, p.ax() + vx * t1, p.az() + vz * t1);
            }

            if (t2 < 1.0 && (1.0 - t2) * len >= 2.0) {
               Piece cut = new Piece(p.ax() + vx * t2, p.az() + vz * t2, p.bx(), p.bz(), p.half(), p.top(), p.ox(), p.oz(), p.along() + t2 * len, p.kind(),
                  p.timber());
               this.pieceWall.put(cut, this.pieceWall.get(p));
               this.pieces.add(at++, cut);
               this.closeEnd(p, p.ax() + vx * t2, p.az() + vz * t2);
            }

            k = at - 1;
         }
      }
   }

   /**
    * The spans of a stone wall over its river gaps (0w.61): each run of unbuilt line between built stretches whose line
    * lies on water for at least a third of its length, no longer than SPAN_MAX and nearly straight, from the end of the
    * built wall on one shore (a tower stands there: the wall stops) to its start on the other.
    */
   private void spans(CityPlan.Wall wall, List<double[]> line, boolean[] built, int first, TerrainSource terrain, String tier, double radius) {
      int m = line.size();
      int start = -1;
      for (int j = 0; j < m; j++) {
         if (built[j] && !built[(j + 1) % m]) {
            start = (j + 1) % m;
            break;
         }
      }

      if (start < 0) {
         return;
      }

      for (int k = 0; k < m; k++) {
         int j0 = (start + k) % m;
         if (built[j0] || !built[(j0 + m - 1) % m]) {
            continue;
         }

         // The run j0 .. j1 - 1 unbuilt, j1 built.
         int j1 = j0;
         double length = 0.0;
         while (!built[j1]) {
            double[] a = line.get(j1);
            double[] b = line.get((j1 + 1) % m);
            length += Fast.hypot(b[0] - a[0], b[1] - a[1]);
            j1 = (j1 + 1) % m;
         }

         double[] a = line.get(j0);
         double[] b = line.get(j1);
         double chord = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (length > SPAN_MAX || chord < 8.0 || chord < 0.8 * length) {
            continue;
         }

         int wet = 0;
         int n = (int)Math.ceil(chord);
         for (int t = 0; t <= n; t++) {
            wet += terrain.water(a[0] + (b[0] - a[0]) * t / n, a[1] + (b[1] - a[1]) * t / n) ? 1 : 0;
         }

         if (wet * 3 < n + 1) {
            continue;
         }

         // The walk's height at each end: the top of this wall's piece that ends (or starts) there.
         int walkA = Integer.MIN_VALUE;
         int walkB = Integer.MIN_VALUE;
         double nearA = 2.0;
         double nearB = 2.0;
         Piece out = null;
         for (int i = first; i < this.pieces.size(); i++) {
            Piece p = this.pieces.get(i);
            double da = Math.min(Fast.hypot(p.ax() - a[0], p.az() - a[1]), Fast.hypot(p.bx() - a[0], p.bz() - a[1]));
            double db = Math.min(Fast.hypot(p.ax() - b[0], p.az() - b[1]), Fast.hypot(p.bx() - b[0], p.bz() - b[1]));
            if (da < nearA) {
               nearA = da;
               walkA = p.top();
               out = p;
            }

            if (db < nearB) {
               nearB = db;
               walkB = p.top();
            }
         }

         double water = terrain.waterSurface((a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0);
         if (walkA == Integer.MIN_VALUE || walkB == Integer.MIN_VALUE || out == null || Double.isNaN(water)) {
            continue;
         }

         // (Its walk climbs a block every two between the towers' faces: walks further apart than that has no span.)
         if (Math.abs(walkA - walkB) > (chord - 2.0 * radius) / 2.0 - 1.0) {
            continue;
         }

         // (Out of the town: square to the span, on the side the wall's pieces face out.)
         double ux = (b[0] - a[0]) / chord;
         double uz = (b[1] - a[1]) / chord;
         double sign = Math.signum(-uz * out.ox() + ux * out.oz());
         boolean gallery = "city".equals(tier) || "capital".equals(tier);
         this.spans.add(new Span(a[0], a[1], b[0], b[1], out.half(), walkA, walkB, Math.max(walkA, walkB) + SPAN_RISE, -uz * (sign == 0 ? 1 : sign),
            ux * (sign == 0 ? 1 : sign), (int)Math.floor(water), gallery));
      }
   }

   /** A wall is cut back this many blocks from a bridge's sides where the bridge passes over its line (BR-12). */
   static final double BRIDGE_CLEAR = 2.0;

   /**
    * The walls give way to the bridges (BR-12, the user's pick of 2026-10-17; their screenshots "broken up bridge", walls
    * along a river cutting the raised bridges into pieces, and "wierd shaped bridge, walls shouldnt make or turn into
    * bridges"): where a bridge, raised over the ground, passes over a wall's line, the wall is cut back BRIDGE_CLEAR blocks
    * from its sides and a tower closes each cut end of a stone wall, so the bridge crosses whole between two towers.
    * Run once the bridges are laid out (StreetLayout); `roofs`: the towers roofed (towns and up).
    */
   void clearBridges(List<StreetLayout.Bridge> bridges, GroundPlan ground, TerrainSource terrain, boolean roofs) {
      // (No wall span where a street's bridge crosses its line: the bridge goes through the wall there, BR-12.)
      this.spans.removeIf(s -> {
         for (StreetLayout.Bridge bridge : bridges) {
            for (double[] q : bridge.line()) {
               if (Shapes.segment(q[0], q[1], new double[]{s.ax(), s.az()}, new double[]{s.bx(), s.bz()}) <= s.half() + bridge.half() + 2.0) {
                  return true;
               }
            }
         }

         return false;
      });
      int before = this.towers.size();
      for (StreetLayout.Bridge bridge : bridges) {
         for (int k = 0; k < this.pieces.size(); k++) {
            Piece p = this.pieces.get(k);
            double vx = p.bx() - p.ax();
            double vz = p.bz() - p.az();
            double len = Fast.hypot(vx, vz);
            if (len < 1e-9) {
               continue;
            }

            // Where along the piece the bridge passes over it, raised a block or more over the ground (its feet on the
            // ground are the street's own).
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            for (int i = 0; i < bridge.line().size(); i++) {
               double[] q = bridge.line().get(i);
               double land = ground.covers(q[0], q[1]) && !terrain.water(q[0], q[1]) ? ground.target(q[0], q[1]) : terrain.height(q[0], q[1]);
               if (bridge.heights()[i] - land < 1.0 && !terrain.water(q[0], q[1])) {
                  continue;
               }

               double t = ((q[0] - p.ax()) * vx + (q[1] - p.az()) * vz) / (len * len);
               double tc = Math.max(0.0, Math.min(1.0, t));
               double d = Fast.hypot(q[0] - p.ax() - vx * tc, q[1] - p.az() - vz * tc);
               if (d <= bridge.half() + p.half() + 0.5) {
                  lo = Math.min(lo, tc);
                  hi = Math.max(hi, tc);
               }
            }

            if (lo > hi) {
               continue;
            }

            double clear = (bridge.half() + BRIDGE_CLEAR) / len;
            double t1 = lo - clear;
            double t2 = hi + clear;
            boolean outerPiece = this.outer.contains(p);
            boolean moatPiece = this.moatPieces.remove(p);
            this.pieces.remove(k);
            int at = k;
            if (t1 > 0.0 && t1 * len >= 2.0) {
               Piece cut = new Piece(p.ax(), p.az(), p.ax() + vx * t1, p.az() + vz * t1, p.half(), p.top(), p.ox(), p.oz(), p.along(), p.kind(), p.timber());
               this.keep(p, cut, outerPiece, moatPiece);
               this.pieces.add(at++, cut);
               this.closeEnd(p, p.ax() + vx * t1, p.az() + vz * t1);
            }

            if (t2 < 1.0 && (1.0 - t2) * len >= 2.0) {
               Piece cut = new Piece(p.ax() + vx * t2, p.az() + vz * t2, p.bx(), p.bz(), p.half(), p.top(), p.ox(), p.oz(), p.along() + t2 * len, p.kind(),
                  p.timber());
               this.keep(p, cut, outerPiece, moatPiece);
               this.pieces.add(at++, cut);
               this.closeEnd(p, p.ax() + vx * t2, p.az() + vz * t2);
            }

            k = at - 1;
         }
      }

      if (this.towers.size() > before) {
         this.mergeTowers();
         if (roofs) {
            this.towers.replaceAll(t -> t.kind() == Kind.STONE && t.radius() >= 2.5 && !t.roof() ? new Tower(t.x(), t.z(), t.radius(), t.top(), t.kind(), true) : t);
         }
      }

      this.capTowers();
   }

   /** A cut piece keeps its whole's wall, and its place in the outer wall and the moat's. */
   private void keep(Piece whole, Piece cut, boolean outerPiece, boolean moatPiece) {
      this.pieceWall.put(cut, this.pieceWall.get(whole));
      if (outerPiece) {
         this.outer.add(cut);
      }

      if (moatPiece) {
         this.moatPieces.add(cut);
      }
   }

   /** A tower where a stone wall was cut back from a gate (palisades simply end). */
   private void closeEnd(Piece p, double x, double z) {
      if (p.kind() == Kind.STONE) {
         this.towers.add(new Tower(x, z, Math.max(2.5, p.half() + 2.0), p.top() + TOWER_RISE, Kind.STONE, false));
      }
   }

   /** A wall's walk stands at least this far over the highest land within OUTSIDE_REACH blocks outside it. */
   static final int OVER_OUTSIDE = 3;
   static final double OUTSIDE_REACH = 12.0;

   /**
    * The highest land (as it is built: the ground plan where it reaches, else the land) outside a stretch of wall, from
    * 3 to OUTSIDE_REACH blocks out along (ox, oz), at its ends and middle; not over water. -MAX_VALUE if none.
    */
   static double outsideHigh(GroundPlan ground, TerrainSource terrain, double ax, double az, double bx, double bz, double ox, double oz) {
      double best = -Double.MAX_VALUE;
      for (int k = 0; k <= 2; k++) {
         double x = ax + (bx - ax) * k / 2.0;
         double z = az + (bz - az) * k / 2.0;
         for (double d = 3.0; d <= OUTSIDE_REACH; d += 3.0) {
            double px = x + ox * d;
            double pz = z + oz * d;
            if (!terrain.water(px, pz)) {
               best = Math.max(best, ground.covers(px, pz) ? ground.target(px, pz) : terrain.height(px, pz));
            }
         }
      }

      return best;
   }

   /** A parapet's height above the ground along a cliff top (user, 2026-10-13: "a low parapet and some towers"). */
   static final int PARAPET = 3;
   /**
    * No stone tower more than a block over TOWER_RISE above the pieces it still stands on, once gateways are cleared,
    * towers merged and the walls cut for the bridges (an end tower by a bridge's cut stood 8 over the wall left beside
    * it, 2026-10-19); one with no piece near keeps its top.
    */
   private void capTowers() {
      this.towers.replaceAll(t -> {
         if (t.kind() != Kind.STONE) {
            return t;
         }

         int top = this.towerTop(t.x(), t.z(), t.radius(), t.top() - TOWER_RISE);
         return new Tower(t.x(), t.z(), t.radius(), Math.min(t.top(), top + 1), t.kind(), t.roof());
      });
   }

   /** A tower's platform stands this far above the walk beside it (user, 2026-10-13: "at least 5 blocks"); gate towers one more. */
   static final int TOWER_RISE = 5;

   /**
    * A tower's top: TOWER_RISE over the highest of the walls' pieces it stands on (user, 2026-10-14: "some wall tower roof
    * on high terrain generating inside he tower", and towers standing like tall pillars where a wall climbs a mountain:
    * a tower took the top of its whole stretch, its highest ground's, while the stretch's pieces step down with the
    * land, and a piece raised over the land outside could stand over its tower). `span` where no piece is near.
    */
   private int towerTop(double x, double z, double radius, int span) {
      int best = Integer.MIN_VALUE;
      for (Piece p : this.pieces) {
         if (Shapes.segment(x, z, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= radius + p.half() + 0.5) {
            best = Math.max(best, p.top());
         }
      }

      return (best == Integer.MIN_VALUE ? span : best) + TOWER_RISE;
   }
   /** A palisade has a log watchtower about every this many blocks. */
   static final double WATCH_EVERY = 48.0;
   /** A stretch along a cliff shorter than this is built as full wall (no flicker of parapet and wall). */
   static final double PARAPET_MIN = 24.0;

   private void add(CityPlan.Wall wall, Profile profile, GroundPlan ground, TerrainSource terrain, String tier) {
      List<double[]> line = wall.line();
      int m = line.size();
      if (m < 3) {
         return;
      }

      // Where this wall's pieces start (a gatehouse's own, thicker piece goes before them: it is laid out first).
      int first = this.pieces.size();

      // Which way is out: the line's winding (counter-clockwise, positive area: the inside is on the left, so out is
      // (dz, -dx) along each piece).
      double area = 0.0;
      for (int i = 0; i < m; i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % m);
         area += a[0] * b[1] - b[0] * a[1];
      }

      double out = area > 0.0 ? 1.0 : -1.0;
      int[] floor = new int[m];
      for (int i = 0; i < m; i++) {
         floor[i] = (int)Math.round(ground.covers(line.get(i)[0], line.get(i)[1]) ? ground.target(line.get(i)[0], line.get(i)[1])
            : terrain.height(line.get(i)[0], line.get(i)[1]));
      }

      // The pieces that are built: planned (the castle keeps all its wall). Along a big cliff (user, 2026-10-13: "a low
      // parapet and some towers, and a full wall if it's a big settlement"): cities and capitals build the full wall,
      // smaller towns a low crenellated parapet; a palisade is left out there.
      boolean big = "city".equals(tier) || "capital".equals(tier);
      boolean[] built = new boolean[m];
      boolean[] parapet = new boolean[m];
      double[] length = new double[m];
      // (The pieces beside a planned gate stay, over a cliff or rugged ground too: LIST-41 1o.13, the user's "missing gates,
      // fix that": a street ran through the stretch left out between two towers with no gate, its gate skipped with the
      // wall. Every opening a street passes through is a gate.)
      boolean[] gateSide = new boolean[m];
      if (GATE_SIDES.get()) {
         for (double[] g : wall.gates()) {
            int at = nearest(line, g);
            gateSide[at] = true;
            gateSide[(at + m - 1) % m] = true;
         }
      }

      // (The posterns, below, found on the planned pieces; their pieces stay too.)
      boolean[] planned = new boolean[m];
      for (int j = 0; j < m; j++) {
         planned[j] = wall.sections().get(j);
      }

      List<double[]> posterns = POSTERNS.get() && "outer".equals(wall.kind()) ? this.posterns(wall, line, planned) : List.of();
      for (double[] g : posterns) {
         gateSide[(int)g[2]] = true;
      }

      for (int j = 0; j < m; j++) {
         built[j] = wall.sections().get(j);
         double[] a = line.get(j);
         double[] b = line.get((j + 1) % m);
         length[j] = Fast.hypot(b[0] - a[0], b[1] - a[1]);
         if (built[j] && !castleKind(wall.kind()) && !(big && profile.kind() == Kind.STONE)) {
            double len = Math.max(1e-9, length[j]);
            double ox = (b[1] - a[1]) / len * out;
            double oz = -(b[0] - a[0]) / len * out;
            boolean cliff = defended(terrain, a, b, ox, oz, (floor[j] + floor[(j + 1) % m]) / 2.0);
            if (profile.kind() == Kind.STONE) {
               parapet[j] = cliff;
            } else {
               built[j] = !cliff || gateSide[j];
            }
         }

         // (Nor over rugged ground: RUGGED.)
         if (built[j] && !castleKind(wall.kind()) && RUGGED_ON.get() && !gateSide[j] && rugged(ground, terrain, line.get(j), line.get((j + 1) % m))) {
            built[j] = false;
         }
      }

      // A short run of cliff is walled in full.
      boolean[] keep = parapet.clone();
      for (int j = 0; j < m; j++) {
         if (!parapet[j]) {
            continue;
         }

         double run = length[j];
         for (int k = 1; k < m && parapet[(j + k) % m] && built[(j + k) % m]; k++) {
            run += length[(j + k) % m];
         }

         for (int k = 1; k < m && parapet[(j + m - k) % m] && built[(j + m - k) % m]; k++) {
            run += length[(j + m - k) % m];
         }

         keep[j] = run >= PARAPET_MIN;
      }

      parapet = keep;
      this.spurs(wall, line, built, terrain);

      // Towers split the wall into spans; each span's top is level (stone) or follows the ground (palisades).
      List<Integer> stops = new ArrayList<>();
      for (double[] t : wall.towers()) {
         stops.add(nearest(line, t));
      }

      for (int j = 0; j < m; j++) {
         // Where the wall stops (at water, a cliff, or the end of its own run along another wall) it ends in a tower;
         // so does a full wall where a cliff's parapet takes over.
         boolean was = built[(j + m - 1) % m];
         if (built[j] != was || built[j] && was && parapet[j] != parapet[(j + m - 1) % m]) {
            stops.add(j);
            if (profile.kind() == Kind.STONE) {
               this.towers.add(new Tower(line.get(j)[0], line.get(j)[1], towerRadius(profile), 0, Kind.STONE, false));
            }
         }
      }

      stops.sort(Integer::compare);
      int[] top = new int[m];
      if (profile.kind() == Kind.PALISADE) {
         // A moving average of the ground over about ten blocks along the line.
         double[] at = new double[m + 1];
         for (int i = 1; i <= m; i++) {
            double[] a = line.get(i - 1);
            double[] b = line.get(i % m);
            at[i] = at[i - 1] + Fast.hypot(b[0] - a[0], b[1] - a[1]);
         }

         for (int i = 0; i < m; i++) {
            double s = 0.0;
            int k = 0;
            for (int d = -m; d <= m; d++) {
               int q = Math.floorMod(i + d, m);
               double dist = Math.abs(at[i] - at[q]);
               dist = Math.min(dist, at[m] - dist);
               if (dist <= 5.0) {
                  s += floor[q];
                  k++;
               }
            }

            top[i] = (int)Math.round(s / Math.max(1, k)) + profile.height();
         }
      } else if (stops.isEmpty()) {
         int max = Integer.MIN_VALUE;
         for (int f : floor) {
            max = Math.max(max, f);
         }

         java.util.Arrays.fill(top, max + profile.height());
      } else {
         for (int s = 0; s < stops.size(); s++) {
            int from = stops.get(s);
            int to = s + 1 < stops.size() ? stops.get(s + 1) : stops.get(0) + m;
            int max = Integer.MIN_VALUE;
            for (int i = from; i <= to; i++) {
               max = Math.max(max, floor[i % m]);
            }

            for (int i = from; i < to; i++) {
               top[i % m] = max + profile.height();
            }
         }
      }

      // A parapet stands a few blocks above the higher end of its own piece, two thick.
      for (int j = 0; j < m; j++) {
         if (parapet[j]) {
            top[j] = Math.max(floor[j], floor[(j + 1) % m]) + PARAPET;
         }
      }

      // A palisade stands over the land outside it too (see OVER_OUTSIDE).
      for (int j = 0; j < m && profile.kind() == Kind.PALISADE; j++) {
         double[] a = line.get(j);
         double[] b = line.get((j + 1) % m);
         double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
         double high = outsideHigh(ground, terrain, a[0], a[1], b[0], b[1], (b[1] - a[1]) / len * out, -(b[0] - a[0]) / len * out);
         if (high > -Double.MAX_VALUE) {
            top[j] = Math.max(top[j], (int)Math.ceil(high) + OVER_OUTSIDE - 1);
         }
      }

      double along = 0.0;
      double[] alongAt = new double[m];
      for (int j = 0; j < m; j++) {
         double[] a = line.get(j);
         double[] b = line.get((j + 1) % m);
         double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
         alongAt[j] = along;
         if (built[j]) {
            double ox = (b[1] - a[1]) / len * out;
            double oz = -(b[0] - a[0]) / len * out;
            // A stone wall stands its profile's height over its own ground everywhere (user, 2026-10-14: "walls too
            // high for towns ... walls of the same tier should be of a similar height"): each piece is cut into steps
            // that rise a block at most, each as high over the highest ground under it as the profile says (the span's
            // one level, at its highest ground, stood far above the ground at the foot of a slope). A castle keeps its
            // level walls; parapets and palisades their own rules.
            int steps = 1;
            // (A cliff's parapet too since the 39th list's 1k.24: one level top a piece, it climbed a mountainside in steps of
            // four to six, "the walls shouldnt step like that"; now a block at most, PARAPET over its own ground.)
            boolean follow = profile.kind() == Kind.STONE && (!parapet[j] || RUGGED_ON.get()) && !castleKind(wall.kind());
            if (follow) {
               double[] range = groundRange(ground, terrain, a[0], a[1], b[0], b[1]);
               steps = Math.max(1, Math.min(32, (int)Math.ceil(range[1] - range[0])));
            }

            for (int q = 0; q < steps; q++) {
               double t0 = (double)q / steps;
               double t1 = (double)(q + 1) / steps;
               double sx0 = a[0] + (b[0] - a[0]) * t0;
               double sz0 = a[1] + (b[1] - a[1]) * t0;
               double sx1 = a[0] + (b[0] - a[0]) * t1;
               double sz1 = a[1] + (b[1] - a[1]) * t1;
               int pieceTop = follow ? (int)Math.round(groundRange(ground, terrain, sx0, sz0, sx1, sz1)[1]) + (parapet[j] ? PARAPET : profile.height()) : top[j];
               if (profile.kind() == Kind.STONE && !parapet[j]) {
                  // Higher than the land just outside (user, 2026-10-14: "walls should be higher than the nearby
                  // outside terrain"): a wall at the foot of a rise outside stood below the ground beyond it.
                  double high = outsideHigh(ground, terrain, sx0, sz0, sx1, sz1, ox, oz);
                  if (high > -Double.MAX_VALUE) {
                     pieceTop = Math.max(pieceTop, (int)Math.ceil(high) + OVER_OUTSIDE);
                  }
               }

               Piece piece = new Piece(sx0, sz0, sx1, sz1, parapet[j] ? 1.0 : profile.thickness() / 2.0, pieceTop, ox, oz, along + len * t0, profile.kind(),
                  profile.timber() && !parapet[j] ? (profile.height() + 1) / 2 : 0);
               this.pieces.add(piece);
               if ("outer".equals(wall.kind())) {
                  this.outer.add(piece);
               }
            }
         }

         along += len;
      }

      if (profile.kind() == Kind.STONE && !castleKind(wall.kind())) {
         this.spans(wall, line, built, first, terrain, tier, towerRadius(profile));
      }

      if (profile.kind() == Kind.PALISADE) {
         // Log watchtowers (1.0's palisades; the user, 2026-10-13: palisades redone): at a corner of the line about
         // every 48 blocks, three above the stakes, clear of the gates.
         double since = WATCH_EVERY / 2.0;
         for (int j = 0; j < m; j++) {
            double[] v = line.get(j);
            boolean clear = built[j] && built[(j + m - 1) % m];
            for (double[] g : wall.gates()) {
               clear &= Fast.hypot(g[0] - v[0], g[1] - v[1]) >= 12.0;
            }

            if (clear && since >= WATCH_EVERY) {
               this.towers.add(new Tower(v[0], v[1], 2.0, Math.max(top[j], top[(j + m - 1) % m]) + 3, Kind.PALISADE, false));
               since = 0.0;
            }

            since += length[j];
         }
      }

      if (profile.kind() == Kind.STONE) {
         // The plan's towers (those on a built stretch), TOWER_RISE higher than the wall beside them.
         for (int k = 0; k < this.towers.size(); k++) {
            Tower t = this.towers.get(k);
            if (t.top() == 0) {
               int i = nearest(line, new double[]{t.x(), t.z()});
               this.towers.set(k, new Tower(t.x(), t.z(), t.radius(), this.towerTop(t.x(), t.z(), t.radius(), Math.max(top[i], top[(i + m - 1) % m])), t.kind(),
                  false));
            }
         }

         // Along a parapet only every third of the plan's towers ("some towers").
         int alongCliff = 0;
         for (double[] t : wall.towers()) {
            int i = nearest(line, t);
            if (parapet[i] && parapet[(i + m - 1) % m] && alongCliff++ % 3 != 0) {
               continue;
            }

            if (built[i] || built[(i + m - 1) % m]) {
               this.towers.add(new Tower(t[0], t[1], towerRadius(profile), this.towerTop(t[0], t[1], towerRadius(profile), Math.max(top[i], top[(i + m - 1) % m])),
                  Kind.STONE, false));
            }
         }
      }

      List<double[]> keepAway = new ArrayList<>(wall.towers());
      keepAway.addAll(wall.gates());
      // (No docks on a pillagers' palisade: LIST-38 1j.12, the user 2026-11-14: "only pirate coves should get any version of
      // docks, there should be none in other pilager settlements." The cove's pier is its own piece, CampPlanner.)
      boolean pillagers = java.util.Arrays.stream(com.settlements2.core.city.archetype.Tier.values()).anyMatch(k -> k.pillager && k.id.equals(tier));
      if (!pillagers) {
         this.docks(line, built, top, out, profile, ground, terrain, keepAway);
      }

      // (Posterns, LIST-41 1o.13, the user's pick "Gate where it carries on": a street that runs on through the outer wall on
      // both sides with no gate planned within 6 blocks gets a small gate, a street wide; one that just ends at the wall
      // stays a dead end.)
      List<double[]> openings = new ArrayList<>(wall.gates());
      openings.addAll(posterns);
      for (double[] g : openings) {
         // (A postern's own piece is known: its end vertex is the one after it, whatever vertex lies nearest.)
         int i = posterns.contains(g) ? ((int)g[2] + 1) % m : nearest(line, g);
         if (!built[i] && !built[(i + m - 1) % m]) {
            continue;
         }

         if (posterns.contains(g)) {
            double[] pu = tangent(line, g);
            double[] pat = snap(g, pu[0], pu[1]);
            int pfloor = ground.covers(g[0], g[1]) ? (int)Math.round(ground.target(g[0], g[1])) : floor[i];
            this.gates.add(new Gate(pat[0], pat[1], pu[0], pu[1], 1.5, 4, pfloor, profile.kind()));
            if (profile.kind() == Kind.STONE) {
               int pTop = Math.max(top[i], top[(i + m - 1) % m]) + 2;
               this.towers.add(new Tower(pat[0] + pu[0] * 4.0, pat[1] + pu[1] * 4.0, 2.0, pTop, Kind.STONE, false));
               this.towers.add(new Tower(pat[0] - pu[0] * 4.0, pat[1] - pu[1] * 4.0, 2.0, pTop, Kind.STONE, false));
            }

            continue;
         }

         double[] u = tangent(line, g);
         // Wider than before (user, 2026-10-13: "the overall opening of the wall should be bigger"): 6 blocks, 8 in
         // thick walls; at least 4 high.
         int height = profile.kind() == Kind.PALISADE ? profile.height() : Math.max(4, Math.min(6, profile.height() - 2));
         double half = profile.kind() == Kind.PALISADE ? 3.0 : profile.thickness() >= 4 ? 4.0 : 3.0;
         double dx = u[0];
         double dz = u[1];
         double[] at = snap(g, dx, dz);
         // The floor read at the gate itself (the ground plan levels a pad there), not at the nearest corner.
         int gateFloor = ground.covers(g[0], g[1]) ? (int)Math.round(ground.target(g[0], g[1])) : floor[i];
         this.gates.add(new Gate(at[0], at[1], dx, dz, half, height, gateFloor, profile.kind()));
         if (profile.kind() == Kind.STONE) {
            // A gatehouse: a tower each side of the gateway, six above the wall, under a pointed roof; between them
            // the wall is a block thicker each side (user, 2026-10-13: "the wall segments where the gates are placed
            // could be slightly thicker than the wall"), and the towers stand as wide as it.
            int wallTop = Math.max(top[i], top[(i + m - 1) % m]);
            double thick = profile.thickness() / 2.0 + 1.0;
            double radius = Math.max(3.0, thick + 1.0);
            // (Half a block clear of the opening: user, 2026-10-14, "there are holes in the outer gate towers": the
            // opening cut through their shells.)
            double off = half + radius + 0.5;
            if (GATE_LOCAL.get() && !castleKind(wall.kind())) {
               // (The 1m list's 1m.20, the user 2026-11-19: "unusualy tall wall on a pillager settlement": a gate at the foot
               // of a stretch climbing a hill took the stretch's top, its highest ground's, and its towers stood 68 over
               // the gate's floor while the wall beside them steps down with the land, 10 high. Now the stepped wall's
               // own top by the gate, and never under the opening's.)
               int near = Integer.MIN_VALUE;
               for (int k = first; k < this.pieces.size(); k++) {
                  Piece p = this.pieces.get(k);
                  if (Shapes.segment(at[0], at[1], new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) <= off + radius) {
                     near = Math.max(near, p.top());
                  }
               }

               if (near != Integer.MIN_VALUE) {
                  wallTop = Math.min(wallTop, Math.max(near, gateFloor + height + 2));
               }
            }
            this.towers.add(new Tower(at[0] + dx * off, at[1] + dz * off, radius, wallTop + TOWER_RISE + 1, Kind.STONE, true));
            this.towers.add(new Tower(at[0] - dx * off, at[1] - dz * off, radius, wallTop + TOWER_RISE + 1, Kind.STONE, true));
            Piece gatehouse = new Piece(at[0] - dx * off, at[1] - dz * off, at[0] + dx * off, at[1] + dz * off, thick, wallTop, dz * out, -dx * out,
               alongAt[i] - off, Kind.STONE, profile.timber() ? (profile.height() + 1) / 2 : 0);
            this.pieces.add(first, gatehouse);
            if ("outer".equals(wall.kind())) {
               this.outer.add(gatehouse);
            }

            if (barbicanGate(tier, wall, dx, dz)) {
               this.barbican(at, dx, dz, dz * out, -dx * out, off, thick, wallTop, ground, terrain);
            }
         }
      }

      if (profile.kind() == Kind.STONE) {
         this.waterEnds(first, terrain, towerRadius(profile));
      }
   }

   /**
    * Where a street or road runs on through this wall on both sides (not ending at it), over a built piece, with no planned
    * gate within 6 blocks and no other postern within 6: the crossings, each once.
    */
   private List<double[]> posterns(CityPlan.Wall wall, List<double[]> line, boolean[] built) {
      List<double[]> out = new ArrayList<>();
      int m = line.size();
      for (List<double[]> way : this.ways) {
         for (int s = 0; s + 1 < way.size(); s++) {
            for (int j = 0; j < m; j++) {
               // (On a planned piece, or beside one: a crossing at a corner by a tower lies on either side's piece.)
               int base = built[j] ? j : built[(j + 1) % m] ? (j + 1) % m : built[(j + m - 1) % m] ? (j + m - 1) % m : -1;
               if (base < 0) {
                  continue;
               }

               double[] a = way.get(s);
               double[] b = way.get(s + 1);
               double[] c = line.get(j);
               double[] d = line.get((j + 1) % m);
               double rx = b[0] - a[0];
               double rz = b[1] - a[1];
               double sx = d[0] - c[0];
               double sz = d[1] - c[1];
               double den = rx * sz - rz * sx;
               if (Math.abs(den) < 1e-9) {
                  continue;
               }

               double t = ((c[0] - a[0]) * sz - (c[1] - a[1]) * sx) / den;
               double u = ((c[0] - a[0]) * rz - (c[1] - a[1]) * rx) / den;
               if (t < 0.0 || t > 1.0 || u < 0.0 || u > 1.0) {
                  continue;
               }

               double[] p = {a[0] + t * rx, a[1] + t * rz};
               double[] first = way.get(0);
               double[] last = way.get(way.size() - 1);
               if (Fast.hypot(first[0] - p[0], first[1] - p[1]) < 2.0 || Fast.hypot(last[0] - p[0], last[1] - p[1]) < 2.0) {
                  continue;
               }

               boolean near = false;
               for (double[] g : wall.gates()) {
                  near |= Fast.hypot(g[0] - p[0], g[1] - p[1]) <= 6.0;
               }

               for (double[] o : out) {
                  near |= Fast.hypot(o[0] - p[0], o[1] - p[1]) <= 6.0;
               }

               if (!near) {
                  out.add(new double[]{p[0], p[1], base});
               }
            }
         }
      }

      return out;
   }

   /** Whether a stone gatehouse takes the stepped wall's top by its gate (1m.20; off only to measure, GateTowerHeightTest). */
   static final ThreadLocal<Boolean> GATE_LOCAL = ThreadLocal.withInitial(() -> true);

   /** A wall's end tower at the water stands this far (blocks) clear of it round its foot where there is room (1k.16). */
   static final double WATER_END_CLEAR = 1.0;

   /**
    * The 39th list's 1k.16 (the user 2026-11-14: "when walls end near water, make them end at a wall tower"): wherever
    * this wall's stone line runs from dry land into the water (its built stretch stopping at a river or a lake), a tower
    * on the shore, its round on dry land, unless one stands there already. (The tower put where the wall stops stood on
    * the line's corner, often in the water, and a tower with a block over a river is left out: ChunkLayout.towers.)
    */
   private void waterEnds(int first, TerrainSource terrain, double radius) {
      List<double[]> ends = new ArrayList<>();
      for (int i = first; i < this.pieces.size(); i++) {
         Piece p = this.pieces.get(i);
         double len = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
         if (p.kind() != Kind.STONE || len < 1e-6) {
            continue;
         }

         double ux = (p.bx() - p.ax()) / len;
         double uz = (p.bz() - p.az()) / len;
         for (double s = 0.0; s <= len; s += 0.5) {
            double x = p.ax() + ux * s;
            double z = p.az() + uz * s;
            if (terrain.water(x, z)) {
               continue;
            }

            boolean ahead = terrain.water(x + ux, z + uz);
            boolean behind = terrain.water(x - ux, z - uz);
            if (!ahead && !behind || ends.stream().anyMatch(e -> Fast.hypot(e[0] - x, e[1] - z) < 6.0)) {
               continue;
            }

            ends.add(new double[]{x, z});
            if (this.towers.stream().anyMatch(t -> t.kind() == Kind.STONE && Fast.hypot(t.x() - x, t.z() - z) <= t.radius() + 3.0
               && dryRound(terrain, t.x(), t.z(), t.radius()))) {
               continue;
            }

            // (Back along the wall, away from the water, to the first place its round is dry: clear of it by
            // WATER_END_CLEAR where there is room, else just dry.)
            double wx = ahead ? -ux : ux;
            double wz = ahead ? -uz : uz;
            // (The wall's corner tower it overlaps, standing in the water, gives way to it: else the overlaps' merge
            // kept that one, mergeTowers.)
            boolean placed = false;
            for (double[] how : new double[][]{{WATER_END_CLEAR, radius + 3.0}, {0.0, radius + 3.0}, {0.0, 2.0 * radius + 3.0}}) {
               for (double back = 0.0; back <= how[1] && !placed; back += 0.5) {
                  double tx = x + wx * back;
                  double tz = z + wz * back;
                  if (dryRound(terrain, tx, tz, radius + how[0])) {
                     this.towers.removeIf(t -> t.kind() == Kind.STONE && !t.roof() && Fast.hypot(t.x() - tx, t.z() - tz) < t.radius() + radius - 1.0
                        && !dryRound(terrain, t.x(), t.z(), t.radius()));
                     this.towers.add(new Tower(tx, tz, radius, 0, Kind.STONE, false));
                     placed = true;
                  }
               }
            }
         }
      }
   }

   /** Whether no block's middle within r of x, z is water. */
   private static boolean dryRound(TerrainSource terrain, double x, double z, double r) {
      for (int bx = (int)Math.floor(x - r); bx <= (int)Math.floor(x + r); bx++) {
         for (int bz = (int)Math.floor(z - r); bz <= (int)Math.floor(z + r); bz++) {
            if (Fast.hypot(bx + 0.5 - x, bz + 0.5 - z) <= r && terrain.water(bx + 0.5, bz + 0.5)) {
               return false;
            }
         }
      }

      return true;
   }

   /** Water this many blocks outside a wall makes it a shore wall (with a water gate and a dock). */
   private static final double SHORE_REACH = 16.0;
   /** A water gate's floor stands at most this far above its dock's deck. */
   private static final int DOCK_DROP = 4;
   /** A water gate's wall runs straight (turning by less than about 25 degrees) this many blocks each side of it. */
   private static final int DOCK_STRAIGHT = 8;
   /** Every wall's line in the plan, for a water gate's way in (see docks). */
   private final List<List<double[]>> lines = new ArrayList<>();
   /** The castles' walls' lines (a lone gate's spur up to one is left out, `spurs`). */
   private final List<List<double[]>> castleLines = new ArrayList<>();
   /** For the benches, where set: each spur left out, " at x z (n long)". */
   static final ThreadLocal<List<String>> SPURS = new ThreadLocal<>();
   /** A lone gate's wall is left out up to this long (blocks), ending this near a castle's wall (the user's capital: ~100). */
   static final double SPUR_MAX = 160.0;
   static final double SPUR_CASTLE = 6.0;
   /** Blocks straight in from a water gate kept clear of every wall's line (its own elsewhere too). */
   private static final double DOCK_WAY_IN = 12.0;
   private static final double DOCK_TURN = 0.9;
   /** Wall running along water gets a water gate onto a dock every this many blocks (at least one per stretch). */
   private static final double DOCK_EVERY = 160.0;

   /**
    * A water gate's place squared to the world from a point of its wall's line (x, z, normal out, along): {the gate's
    * axis along the wall ax, az, its square place x, z, its way out nx, nz, the wall's depth the square way through}.
    */
   private static double[] squared(double[] p, double half) {
      double ax = Math.abs(p[4]) >= Math.abs(p[5]) ? Math.signum(p[4]) : 0.0;
      double az = ax == 0.0 ? Math.signum(p[5]) : 0.0;
      double[] square = snap(new double[]{p[0], p[1]}, ax, az);
      double nx = -az;
      double nz = ax;
      if (nx * p[2] + nz * p[3] < 0.0) {
         nx = -nx;
         nz = -nz;
      }

      return new double[]{ax, az, square[0], square[1], nx, nz, half / Math.max(0.5, nx * p[2] + nz * p[3])};
   }

   /**
    * Docks (user, 2026-10-13: "while building walls around water body shore, there should be enough opening with a
    * gate for a dock"): each stretch of built wall with water just outside, 16 blocks or more, gets a water gate (an
    * opening, with small towers on stone walls) where a street meets the wall inside, and a timber dock out over the
    * water, at least one block above it.
    */
   private void docks(List<double[]> line, boolean[] built, int[] top, double out, Profile profile, GroundPlan ground, TerrainSource terrain,
      List<double[]> keepAway) {
      int m = line.size();
      double half = profile.thickness() / 2.0;
      boolean[] shore = new boolean[m];
      int first = -1;
      for (int j = 0; j < m; j++) {
         double[] a = line.get(j);
         double[] b = line.get((j + 1) % m);
         double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
         double ox = (b[1] - a[1]) / len * out;
         double oz = -(b[0] - a[0]) / len * out;
         double mx = (a[0] + b[0]) / 2.0;
         double mz = (a[1] + b[1]) / 2.0;
         shore[j] = false;
         for (double o = 3.0; o <= SHORE_REACH && built[j] && !shore[j]; o += 3.0) {
            shore[j] = terrain.water(mx + ox * (half + o), mz + oz * (half + o));
         }
         if (!shore[j] && first < 0) {
            first = j;
         }
      }

      if (first < 0) {
         first = 0; // all along water: start anywhere
      }

      // Runs of shore pieces, walked from a piece that is not on the shore so that no run is split.
      List<int[]> runs = new ArrayList<>();
      int start = -1;
      for (int k = 1; k <= m; k++) {
         int j = (first + k) % m;
         if (shore[j] && start < 0) {
            start = j;
         }

         if ((!shore[j] || k == m) && start >= 0) {
            runs.add(new int[]{start, shore[j] ? j : (j + m - 1) % m});
            start = -1;
         }
      }

      for (int[] run : runs) {
         // The run's points every block, with their piece's outward normal and wall top.
         List<double[]> pts = new ArrayList<>();
         for (int j = run[0]; ; j = (j + 1) % m) {
            double[] a = line.get(j);
            double[] b = line.get((j + 1) % m);
            double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
            double ox = (b[1] - a[1]) / len * out;
            double oz = -(b[0] - a[0]) / len * out;
            for (double t = 0.0; t < len; t += 1.0) {
               pts.add(new double[]{a[0] + (b[0] - a[0]) * t / len, a[1] + (b[1] - a[1]) * t / len, ox, oz, (b[0] - a[0]) / len, (b[1] - a[1]) / len, top[j]});
            }

            if (j == run[1]) {
               break;
            }
         }

         if (pts.size() < 16) {
            continue;
         }

         int count = Math.max(1, (int)Math.floor(pts.size() / DOCK_EVERY));
         for (int d = 0; d < count; d++) {
            int target = (int)((d + 0.5) / count * pts.size());
            // The nearest point to the target, away from the run's ends, towers and gates, with water outside and a
            // street within eight blocks inside (failing that, anything but a lot).
            int best = -1;
            for (int pass = 0; pass < 2 && best < 0; pass++) {
            for (int off = 0; off < pts.size() / 2 && best < 0; off++) {
               for (int sign : new int[]{1, -1}) {
                  int k = target + off * sign;
                  if (k < 6 || k >= pts.size() - 6 || best >= 0) {
                     continue;
                  }

                  double[] p = pts.get(k);
                  boolean free = true;
                  for (double[] t : keepAway) {
                     free &= Fast.hypot(t[0] - p[0], t[1] - p[1]) >= 7.0; // clear of towers and gates
                  }

                  // On a straight stretch (user, 2026-10-14: "dock gates sometimes are not generating, and leave weird
                  // holes where they dont": a gate at a corner of its wall, squared to one arm, had the other arm in its
                  // way in, and that arm was cut back from it, leaving a breach).
                  for (int e = Math.max(0, k - DOCK_STRAIGHT); e <= Math.min(pts.size() - 1, k + DOCK_STRAIGHT) && free; e++) {
                     free = pts.get(e)[4] * p[4] + pts.get(e)[5] * p[5] >= DOCK_TURN;
                  }

                  // Its way in clear of every wall, its own too where it bends back (user, 2026-10-14: the dock
                  // gates' "weird holes": a wall standing across the way in).
                  for (double o = 2.0; o <= DOCK_WAY_IN && free; o += 1.0) {
                     double ix = p[0] - p[2] * (half + o);
                     double iz = p[1] - p[3] * (half + o);
                     for (List<double[]> other : this.lines) {
                        free &= Shapes.edge(ix, iz, other) > half + 1.5;
                     }
                  }

                  // And along the way it will run, square to the world (see below): a coast capital's water gate on a
                  // slanting wall had its slanting way in clear, but the square one ran into the castle's wall twelve in.
                  double[] sq = squared(p, half);
                  for (double o = 3.0; o <= DOCK_WAY_IN && free; o += 1.0) {
                     double ix = sq[2] - sq[4] * (sq[6] + o);
                     double iz = sq[3] - sq[5] * (sq[6] + o);
                     for (List<double[]> other : this.lines) {
                        free &= Shapes.edge(ix, iz, other) > half + 1.5;
                     }
                  }

                  // Nor where a wall (its own, bending back) runs beside the dock's way out: its blocks would stand on the
                  // dock (a coast town's water gate, 2026-10-15: the wall's timber over the deck four blocks out).
                  for (double o = 2.0; o <= SHORE_REACH && free; o += 1.0) {
                     for (double s = -2.0; s <= 2.0 && free; s += 2.0) {
                        double qx = p[0] + p[2] * (half + o) - p[3] * s;
                        double qz = p[1] + p[3] * (half + o) + p[2] * s;
                        for (List<double[]> other : this.lines) {
                           free &= Shapes.edge(qx, qz, other) > half + 1.5;
                        }
                     }
                  }

                  if (!free) {
                     continue;
                  }

                  boolean wet = false;
                  for (double o = 3.0; o <= SHORE_REACH && !wet; o += 1.0) {
                     wet = terrain.water(p[0] + p[2] * (half + o), p[1] + p[3] * (half + o));
                  }

                  boolean way = false;
                  for (double o = 2.0; o <= 8.0 && !way; o += 1.0) {
                     double ix = p[0] - p[2] * (half + o);
                     double iz = p[1] - p[3] * (half + o);
                     way = ground.covers(ix, iz) && (pass == 0 ? ground.kind(ix, iz) == GroundPlan.STREET : ground.kind(ix, iz) != GroundPlan.LOT);
                  }

                  // (Its own opening on dry ground: a wall running out across a river to a castle drawn round its building,
                  // CastleWalls, had its water gate over the river, no floor for its door.)
                  boolean dry = !terrain.water(p[0], p[1]) && !terrain.water(p[0] - p[2] * (half + 1.0), p[1] - p[3] * (half + 1.0));
                  if (wet && way && dry) {
                     best = k;
                  }
               }
            }
            }

            if (best < 0) {
               continue;
            }

            double[] p = pts.get(best);
            int floor = (int)Math.round(ground.covers(p[0], p[1]) ? ground.target(p[0], p[1]) : terrain.height(p[0], p[1]));
            int height = profile.kind() == Kind.PALISADE ? profile.height() : Math.min(4, profile.height() - 2);
            // Square to the world, whatever the shore wall's slant (user, 2026-10-14: "the path way to the docks should
            // come from a gate with door"): only a square gate is shut with a leaf and doors. The gate, its passage, its
            // towers and the dock all on the axes nearest the wall's (user, 2026-10-14: "dock gates are stil broken": the
            // dock ran out along the slanting wall's own way, missing the square gate with water between them).
            double[] sq = squared(p, half);
            double ax = sq[0];
            double az = sq[1];
            double[] square = {sq[2], sq[3]};
            double nx = sq[4];
            double nz = sq[5];
            // A path across the shore to the water, then the dock out until the water is three deep (at least six
            // blocks over the water, at most sixteen); straight out of the gate, from the wall's face (the slanting wall
            // is thicker the square way through it).
            double through = sq[6];
            double sx = square[0] + nx * (through + 0.5);
            double sz = square[1] + nz * (through + 0.5);
            // Its floor level with the town's ground inside it (the ground at the wall falls toward the water: a gate
            // on it stood blocks below the street behind).
            double ix = square[0] - nx * (through + 2.5);
            double iz = square[1] - nz * (through + 2.5);
            if (ground.covers(ix, iz) && ground.kind(ix, iz) != GroundPlan.WATER) {
               floor = (int)Math.round(ground.target(ix, iz));
            }

            // Where the shore falls away more than a block within four of the wall's face, the deck runs from the face
            // at the gate's floor, a jetty on posts over the falling bank (a gate was left a step of two over it).
            boolean falls = false;
            for (double k = 1.0; k <= 4.0 && !falls; k += 1.0) {
               double qx = sx + nx * k;
               double qz = sz + nz * k;
               double y = ground.covers(qx, qz) && ground.kind(qx, qz) != GroundPlan.WATER ? ground.target(qx, qz) : terrain.height(qx, qz);
               falls = !terrain.water(qx, qz) && floor - Math.round(y) > 1;
            }
            double water = Double.NaN;
            int from = -1;
            int wet = -1;
            int length = 0;
            for (int k = 1; k <= SHORE_REACH + 16; k++) {
               double qx = sx + nx * k;
               double qz = sz + nz * k;
               if (!terrain.water(qx, qz)) {
                  if (from >= 0) {
                     break; // the far shore
                  }

                  continue;
               }

               if (from < 0) {
                  from = falls ? 0 : Math.max(0, k - 1);
                  wet = k;
               }

               double w = terrain.waterSurface(qx, qz);
               water = Double.isNaN(water) ? w : Math.max(water, w);
               length = k;
               if (k - from >= 6 && w - terrain.height(qx, qz) >= 3.0 || k - from >= 16) {
                  break;
               }
            }

            // Only where the gate stands low over the water (user, 2026-10-14: "docks are generating without a proper
            // path leading to it, most were generating like 20 blocks under the nearest ground level"): on a high
            // bank there is neither water gate nor dock until the docks are redone with their stairs (M6).
            // A wall right at the water has its deck at the gate's floor, on posts (if that is not too high a pier);
            // further back the way down to the deck must not be steeper than a block a block.
            // (The user's 1j.20, 2026-11-14: the deck one block over the water. A jetty steps down a block a row from the
            // gate's floor, so where it would end before reaching the water's plank it reaches on out over the same water,
            // never onto the far shore.)
            if (from >= 0 && !Double.isNaN(water)) {
               int need = floor - ((int)Math.round(water) + 1) + 2;
               for (int k = length + 1; k <= Math.min(need, from + 16) && terrain.water(sx + nx * k, sz + nz * k); k++) {
                  water = Math.max(water, terrain.waterSurface(sx + nx * k, sz + nz * k));
                  length = k;
               }
            }
            int drop = Double.isNaN(water) ? 0 : floor - ((int)Math.round(water) + 1);
            if (from >= 0 && length - from >= 3 && !Double.isNaN(water) && (from <= 1 ? drop <= 2 * DOCK_DROP : drop <= Math.max(DOCK_DROP, from))) {
               this.gates.add(new Gate(square[0], square[1], ax, az, 1.5, height, floor, profile.kind()));
               if (profile.kind() == Kind.STONE) {
                  this.towers.add(new Tower(square[0] + ax * 3.5, square[1] + az * 3.5, 2.0, (int)p[6] + 2, Kind.STONE, false));
                  this.towers.add(new Tower(square[0] - ax * 3.5, square[1] - az * 3.5, 2.0, (int)p[6] + 2, Kind.STONE, false));
               }

               // The deck one above the water (the user's 1j.20, 2026-11-14: "the dock should generate just 1 block above the
               // water surface, there should be a ramp or stair from the gates to the now low sitting dock"): the way from
               // the gate's floor steps down a block a row, over the water too (ChunkLayout.docks), so the deck is the
               // water's plank wherever the jetty is long enough for it (its last two rows level).
               int deck = Math.max((int)Math.round(water) + 1, floor - Math.max(0, length - 2));
               // (From the gate itself: any water between the wall's face and the shore is decked over too.)
               // (Its river read from the water's own edge: from a falling bank's top it met the dry bank first and called
               // any water a river a block wide, its jetty cut to GATE_WALK, 1j.20.)
               int off = (int)Math.round(through + 0.5);
               this.docks.add(onRiver(new Dock(square[0], square[1], nx, nz, from + off, length + off, deck, 1.5, floor, off, false),
                  riverWidth(terrain, sx, sz, nx, nz, wet - 1)));
            }
         }
      }
   }

   private static double towerRadius(Profile p) {
      return Math.max(2.5, p.thickness() / 2.0 + 2.0);
   }

   /**
    * Whether the land outside (direction ox, oz) is a cliff that defends the town already (M4-10). Water does not:
    * walls are built along the shore (user, 2026-10-13), with water gates and docks.
    */
   static boolean defended(TerrainSource terrain, double x, double z, double ox, double oz, double floor) {
      // Only a big cliff (user, 2026-10-13: "the cliff wall rule should only affect bigger cliffs", not ravines): the
      // land at least 10 blocks down from 6 to 32 blocks out, all dry (a river's bed is not a cliff; a ravine rises
      // again on its far side).
      for (double d : new double[]{6.0, 10.0, 16.0, 24.0, 32.0}) {
         if (terrain.water(x + ox * d, z + oz * d) || terrain.height(x + ox * d, z + oz * d) > floor - 10.0) {
            return false;
         }
      }

      return true;
   }

   /**
    * A stretch of wall defended by a cliff along most of its length: the cliff test every 4 blocks along it, at least
    * four in five passing.
    */
   static boolean defended(TerrainSource terrain, double[] a, double[] b, double ox, double oz, double floor) {
      double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
      int n = Math.max(1, (int)Math.ceil(len / 4.0));
      int pass = 0;
      for (int k = 0; k <= n; k++) {
         double t = (double)k / n;
         pass += defended(terrain, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, ox, oz, floor) ? 1 : 0;
      }

      return pass * 5 >= (n + 1) * 4;
   }

   /**
    * A gate's middle moved along the wall onto a block edge where the wall runs along x or z (so a double door stands
    * in the middle of an opening an even number of blocks wide).
    */
   static double[] snap(double[] g, double dx, double dz) {
      if (Math.abs(dx) > 0.999) {
         return new double[]{Math.round(g[0]), g[1]};
      }

      if (Math.abs(dz) > 0.999) {
         return new double[]{g[0], Math.round(g[1])};
      }

      return new double[]{g[0], g[1]};
   }

   /**
    * The direction of a closed line at the point of it nearest p: along the piece there, or, at a corner, from the
    * corner before to the one after (a gate on a corner of the plan's wall).
    */
   static double[] tangent(List<double[]> line, double[] p) {
      int m = line.size();
      int best = 0;
      double bestT = 0.0;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < m; i++) {
         double[] a = line.get(i);
         double[] b = line.get((i + 1) % m);
         double vx = b[0] - a[0];
         double vz = b[1] - a[1];
         double l2 = vx * vx + vz * vz;
         double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((p[0] - a[0]) * vx + (p[1] - a[1]) * vz) / l2));
         double d = Fast.hypot(p[0] - a[0] - t * vx, p[1] - a[1] - t * vz);
         if (d < bestD - 1e-9) {
            bestD = d;
            best = i;
            bestT = t;
         }
      }

      double[] a;
      double[] b;
      if (bestT < 0.02 || bestT > 0.98) {
         int corner = bestT < 0.02 ? best : (best + 1) % m;
         a = line.get((corner + m - 1) % m);
         b = line.get((corner + 1) % m);
      } else {
         a = line.get(best);
         b = line.get((best + 1) % m);
      }

      double len = Math.max(1e-9, Fast.hypot(b[0] - a[0], b[1] - a[1]));
      return new double[]{(b[0] - a[0]) / len, (b[1] - a[1]) / len};
   }

   /**
    * A town's wall's gate with its wall built on one side only, that side's run going up to a castle's wall and no further
    * (SPUR_MAX at most), the other side not over water: the run left unbuilt, so the gate too (see `add`: a gate needs a
    * built stretch beside it). Where the town's wall was taken round a castle, a stretch from a town gate up to the old
    * castle line was left behind with its gatehouse, standing alone: the user's 33rd list, 1e.1, "some not connected and
    * not needed walls extending from the castle", pick "Remove them" (A, the gatehouse, and B, its wall up the hill).
    */
   private void spurs(CityPlan.Wall wall, List<double[]> line, boolean[] built, TerrainSource terrain) {
      int m = line.size();
      if (castleKind(wall.kind()) || this.castleLines.isEmpty()) {
         return;
      }

      for (double[] g : wall.gates()) {
         int i = nearest(line, g);
         int before = (i + m - 1) % m;
         if (built[i] == built[before]) {
            continue;
         }

         // (The open side left so by the plan (the town's wall taken round the castle), not a palisade's cliff, nor a river's
         // or a shore's gap: a gate there keeps its wall.)
         int open = built[i] ? before : i;
         double[] oa = line.get(open);
         double[] ob = line.get((open + 1) % m);
         if (wall.sections().get(open) || terrain.water((oa[0] + ob[0]) / 2.0, (oa[1] + ob[1]) / 2.0)) {
            if (SPURS.get() != null) {
               SPURS.get().add(String.format(" kept at %.0f %.0f (%s)", g[0], g[1], wall.sections().get(open) ? "cliff" : "water"));
            }

            continue;
         }

         // (The built run away from the gate, to its far end.)
         int dir = built[i] ? 1 : -1;
         int k = built[i] ? i : before;
         List<Integer> run = new ArrayList<>();
         double length = 0.0;
         while (built[k] && run.size() < m) {
            run.add(k);
            double[] a = line.get(k);
            double[] e = line.get((k + 1) % m);
            length += Fast.hypot(e[0] - a[0], e[1] - a[1]);
            k = (k + dir + m) % m;
         }

         int last = run.get(run.size() - 1);
         double[] end = dir > 0 ? line.get((last + 1) % m) : line.get(last);
         double toCastle = Double.MAX_VALUE;
         for (List<double[]> c : this.castleLines) {
            toCastle = Math.min(toCastle, Shapes.inside(c, end[0], end[1]) ? 0.0 : Shapes.edge(end[0], end[1], c));
         }

         if (run.size() == m || length > SPUR_MAX || toCastle > SPUR_CASTLE) {
            if (SPURS.get() != null) {
               SPURS.get().add(String.format(" kept at %.0f %.0f (%s, %.0f long, its end %.0f from the castle)", g[0], g[1], wall.kind(), length,
                  toCastle));
            }

            continue;
         }

         for (int s : run) {
            built[s] = false;
         }

         if (SPURS.get() != null) {
            SPURS.get().add(String.format(" LEFT OUT at %.0f %.0f (%s, %.0f long, its end %.0f from the castle)", g[0], g[1], wall.kind(), length,
               toCastle));
         }
      }
   }

   static int nearest(List<double[]> line, double[] p) {
      int best = 0;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         double d = Fast.hypot(line.get(i)[0] - p[0], line.get(i)[1] - p[1]);
         if (d < bestD) {
            bestD = d;
            best = i;
         }
      }

      return best;
   }
}
