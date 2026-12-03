/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 * Settlements 2 extensions (marked "S2"): a site (terrain), several wall rings, rivers and bridges.
 */
package com.settlements2.core.watabou.building;

import com.settlements2.core.Fast;   // S2: Fast.hypot for Math.hypot (the performance pass, 2026-11-25)
import com.settlements2.core.city.Site;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import com.settlements2.core.watabou.geom.Segment;
import com.settlements2.core.watabou.geom.Voronoi;
import com.settlements2.core.watabou.util.Rnd;
import com.settlements2.core.watabou.wards.Castle;
import com.settlements2.core.watabou.wards.Farm;
import com.settlements2.core.watabou.wards.GateWard;
import com.settlements2.core.watabou.wards.Market;
import com.settlements2.core.watabou.wards.Ward;
import com.settlements2.core.watabou.wards.WardType;
import com.settlements2.core.watabou.wards.WaterWard;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * A whole city, in the original's units (about 2.75 blocks each): patches from a spiral of seeds, the wall round the
 * inner ones, the citadel, streets from the gates to the plaza and roads out, the wards and their buildings. A city
 * that comes out wrong is generated again from where the random sequence has got to.
 *
 * <p>S2: given a site, the city sits on its land: patches end at rivers (seeds mirrored across them), water patches
 * stay water, the city grows outward in order of how easy the land is to reach, the citadel takes high ground, the
 * walls can be several nested rings, streets avoid steep climbs and cross rivers only at a few bridges.
 */
public final class Model {
   /** S2: how to plan a city. Null flags are rolled as the original does. */
   public static final class Options {
      /** The original's sizes: small town 6, large town 10, small city 15, large city 24, metropolis 40. */
      public int patches = 15;
      public long seed = 1;
      /** S2: the settlement's tier id ("town", "city", ...; null off the planner): Landmarks keeps squares off gates' pads by it. */
      public String tier;
      public Boolean plaza;
      public Boolean citadel;
      public Boolean walls;
      /** The land; null plans on flat empty land as the original. */
      public Site site;
      /** Wall rings, outermost included (1 = the original's single wall). */
      public int rings = 1;
      /** At most this many bridges over each river. */
      public int bridges = 3;
      /** S2 (M2 recipes): how the seeds are laid out. */
      public SeedPattern seeds = SeedPattern.SPIRAL;
      /** GRID and AXIS: the direction of the grid or of the main street (radians, model space). */
      public double axisAngle = 0.0;
      /**
       * S2: how far the farmland reaches (times the city's radius) and the share of its patches farmed (user,
       * 2026-10-14: "market towns far fewer fields").
       */
      public double farmReach = 2.2;
      public double farmShare = 1.0;
      /**
       * S2: the share of the house and workshop lots on a street, a main street or a square made shops, and the rows
       * of stalls round a market square (user, 2026-10-14: "market-related settlements far more shops and stalls").
       */
      public double shopShare = 0.0;
      public int stallRows = 1;
      /** S2: half the thickness of the city's walls (blocks), to keep buildings clear of them. */
      public double wallHalf = 1.5;
      /** GRID: length over width of the walled rectangle; AXIS: how much harder growing across the street is. */
      public double aspect = 1.0;
      /** How the city grows over its land (site mode). */
      public Growth growth = Growth.DISTANCE;
      /** Growth: how much a climb costs (times grade squared). */
      public double slopeWeight = 30.0;
      /** Growth: how much more a step across a river costs. */
      public double riverCrossing = 3.0;
      /** The share of the city inside each ring, innermost first, ending with 1 (null: by ring count). */
      public double[] ringShares;
      /** Where the citadel goes (site mode). */
      public CitadelAt citadelAt = CitadelAt.HIGH_EDGE;
      /**
       * S2: the side of the castle's building the citadel must hold (blocks; 0: one patch, as the original): the user's
       * correction of 2026-10-19, one big building 100 to 250 across inside the castle walls, the walls grown round it.
       * An edge citadel grows into the land patches beside it until a square this wide fits `citadelYard` in from its
       * line (grown).
       */
      public double citadelSize = 0.0;
      /** S2: the yard between the citadel's line and its building (blocks; the wall's half thickness included). */
      public double citadelYard = 0.0;
      /**
       * S2: the nobles' mansion's room (blocks {across its front, deep}; null: none), the plain one's where the town has
       * its castle and the fortified one's where not (growMansion; Landmarks.mansion).
       */
      public double[] mansionPlain = null;
      public double[] mansionFortified = null;
      /**
       * S2: a pillagers' site planned as a villagers' town (the redesign, docs/PILLAGERS-REDESIGN.md: the fortress on a
       * market town's plan): its buildings' landmark names in the order they are placed, the centre first, each as many
       * times as it stands (PillagerKinds), in place of the villagers' landmarks (Landmarks.pillagers); null for every
       * villagers' town.
       */
      public List<String> pillagerKinds = null;
      /** S2: those buildings' rooms (blocks {across its front, deep}) by landmark name. */
      public Map<String, double[]> pillagerRooms = null;
      /**
       * S2: a pillagers' site's fort (the citadel's, the user's pick "B: walled fort ~150"): so many blocks square inside
       * its wall, by the market square (Landmarks.pillagerFort); 0 none.
       */
      public double pillagerFort = 0.0;
      /**
       * S2: the buildings inside that fort (landmark names, the keep first), short with it where it finds no room
       * (Fabric.pillagersShort); PillagerPlanner lays them out.
       */
      public List<String> pillagerFortKinds = List.of();
      /**
       * S2: the circle a grown citadel keeps inside {x, y, radius} (model units): the land its site always owns (the
       * territory's core), so its walls are never cut off by a neighbour's land; null: anywhere.
       */
      public double[] citadelKeep = null;
      /**
       * S2, 1m.69: the circle the city's wards (its walls) keep inside {x, y, radius} (model units): the atlas site's
       * Tier.wallReach, the land no lower neighbour's comes into; a patch reaching past it is no land for the city. Null:
       * anywhere.
       */
      public double[] townKeep = null;
      /** NECK: the direction of the neck of land (radians, model space). */
      public double neckAngle = 0.0;
      /** Directions (radians, model space) the roads arrive from: the outer wall's first gates face them. */
      public List<Double> approaches = new ArrayList<>();
      /** At most this many gates in the outer wall (0: as the original, every third entrance or so). */
      public int maxGates = 0;
      /** Streets: what a stretch already used costs (1 = no merging; 0.5 = streets merge into trees). */
      public double mergeDiscount = 1.0;
      /** Walls rounded as the original does (planned towns keep their straight sides and corners). */
      public boolean smoothWalls = true;
      /**
       * S2 (the 32nd list's 1d.10): whether a castle whose land is too wet may move to another start. Off when a city
       * whose moved castle failed its attempt is planned again (CityPlanner): as it was before 1d.10.
       */
      public boolean moveCastle = true;
      /** The inner city's ward mix by weight (null: the original's list). */
      public Map<WardType, Double> wardWeights;

      public Options patches(int n) {
         this.patches = n;
         return this;
      }

      public Options seed(long s) {
         this.seed = s;
         return this;
      }

      public Options flags(Boolean plaza, Boolean citadel, Boolean walls) {
         this.plaza = plaza;
         this.citadel = citadel;
         this.walls = walls;
         return this;
      }

      public Options site(Site s) {
         this.site = s;
         return this;
      }

      public Options rings(int r) {
         this.rings = r;
         return this;
      }
   }

   /** S2: seed layouts. SPIRAL is the original; GRID for planned towns; AXIS lines a main street with seeds. */
   public enum SeedPattern {
      SPIRAL,
      GRID,
      AXIS
   }

   /** S2: growth orders. DISTANCE: easiest to reach first; HEIGHT: from the top down (terraces); SHORE: along water. */
   public enum Growth {
      DISTANCE,
      HEIGHT,
      SHORE
   }

   /** S2: the least compactness of a citadel grown into the patches beside it (grown; one patch: 0.75). */
   static final double GROWN_COMPACT = 0.45;

   /** S2: a citadel's ground is chosen no higher than this over the city's mean (blocks; more counts against it). */
   public static final double CASTLE_RISE = 24.0;

   /**
    * S2: and a castle's land (castleLevel) never higher than this over it where any start tried is within it (blocks;
    * the user's pick of 2026-11-11, "allow like a 20 block diffrence in height, no more than that"). Only a choice past
    * it moves: the scores keep CASTLE_RISE (with 20 there too the steep capital's castle, 6 over its town, moved and its
    * town's lots stepped 97 times over 6 blocks, 4 before).
    */
   public static final double CASTLE_MOST = 20.0;

   /** S2: citadel places. HIGH_EDGE: high ground at the edge; CENTRE: the core patch itself; NECK: facing a direction. */
   public enum CitadelAt {
      HIGH_EDGE,
      CENTRE,
      NECK
   }

   public final int nPatches;
   public final Rnd rnd;
   public final boolean plazaNeeded;
   public final boolean citadelNeeded;
   public final boolean wallsNeeded;
   public final Site site;
   public final int ringCount;
   public final int maxBridges;
   /** S2: the options planned with. */
   /** S2: blocks of wall made straight along an axis either side of a gate. */
   public static final double GATE_STRAIGHT = 12.0;
   public final Options options;

   /** The order wards are handed out in (before a light shuffle); Slum for the rest. */
   public static final List<WardType> WARDS = List.of(
      WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.MERCHANT, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CATHEDRAL,
      WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN,
      WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.ADMINISTRATION, WardType.CRAFTSMEN,
      WardType.SLUM, WardType.CRAFTSMEN, WardType.SLUM, WardType.PATRICIATE, WardType.MARKET,
      WardType.SLUM, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.SLUM,
      WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.CRAFTSMEN, WardType.MILITARY, WardType.SLUM,
      WardType.CRAFTSMEN, WardType.PARK, WardType.PATRICIATE, WardType.MARKET, WardType.MERCHANT
   );

   public Topology topology;
   public List<Patch> patches;
   public List<Patch> waterbody = new ArrayList<>();
   /** Patches within the walls (or all city wards, without walls). */
   public List<Patch> inner;
   public Patch citadel;
   /** S2 (Q-E): how the citadel's start was chosen, for a trace (CastleWalls.note); empty where there was no choice. */
   public String citadelNote = "";
   /** S2: the patch two were joined into for the nobles' mansion (growMansion), the nobles' ward; null where none was. */
   public Patch mansion;
   public Patch plaza;
   public Point center;
   /** S2: the main street line of an AXIS town ({x, y, plot depth}), empty otherwise. */
   public List<double[]> axis = List.of();
   /** S2: the patch the city grew from. */
   public Patch core;
   public CurtainWall border;
   public CurtainWall wall;
   /** S2: the inner wall rings, innermost first (the outer wall is `wall`). */
   public List<CurtainWall> rings = new ArrayList<>();
   /** S2: the patches inside each ring, innermost first (the last is `inner`). */
   public List<List<Patch>> ringPatches = new ArrayList<>();
   public double cityRadius;
   /** Every entrance of the city: outer gates, castle gates and (S2) inner ring gates. */
   public List<Point> gates;
   /** Streets (inside) and roads (outside) joined, without repeated segments. */
   public List<Polygon> arteries;
   public List<Polygon> streets;
   public List<Polygon> roads;
   /** S2: the rivers in model units, each point {x, y, halfWidth}. */
   public List<List<double[]>> rivers = new ArrayList<>();
   /** S2: patch corners on a river's centre line (streets cross only at the bridges among them). */
   public Set<Point> riverVertices = new LinkedHashSet<>();
   /** S2: where streets and roads may cross a river. */
   public List<Point> bridges = new ArrayList<>();
   /** S2: the river corners of every bridge (a bridge can span the short edge across the river at its corner). */
   public Set<Point> bridgeCorners = new LinkedHashSet<>();
   /** S2: river segments by grid cell, for fast nearest-river queries. */
   private Map<Long, List<double[]>> riverGrid = new HashMap<>();
   private static final double RIVER_CELL = 16.0;
   /** S2: the patch edges found on a river (both directions), once the patches are made. */
   private Map<Point, Set<Point>> riverEdges;
   /** How many times it was generated again. */
   public int attempts;
   /** S2: print why streets fail (diagnostics only). */
   public static boolean DEBUG = false;
   /** S2: called with each failed attempt as it was when it failed (diagnostics only). */
   public static java.util.function.BiConsumer<Model, String> FAILURE_HOOK;
   /** S2: why the failed attempts failed (for diagnostics). */
   public final Map<String, Integer> failures = new java.util.TreeMap<>();
   /**
    * S2 (the 32nd list's 1d.10): whether this attempt moved its castle off its wet land to another start. If it fails,
    * CastleMoveFailed: the city is planned again from the start, a new Model with Options.moveCastle off, as it was
    * before 1d.10 (on a hard site the retries after a failed attempt can all fail: capital RIVER 2 plans on its first
    * attempt without the move; with it, its first attempt's moved castle left no street and the 200 after found no city).
    */
   private boolean castleMoved;

   /** S2 (1d.10): an attempt whose castle was moved failed; plan the city again with Options.moveCastle off. */
   public static final class CastleMoveFailed extends RuntimeException {
      CastleMoveFailed(String why) {
         super("castle moved, then: " + why, null, false, false);
      }
   }

   /** S2 (2026-11-12): no city after 200 attempts (its land too wet or cramped for so many districts). */
   public static final class NoCity extends IllegalStateException {
      NoCity(String why, Throwable cause) {
         super(why, cause);
      }
   }

   public Model(int nPatches, long seed) {
      this(new Options().patches(nPatches).seed(seed));
   }

   /** Flags left null are rolled as the original does. */
   public Model(int nPatches, long seed, Boolean plaza, Boolean citadel, Boolean walls) {
      this(new Options().patches(nPatches).seed(seed).flags(plaza, citadel, walls));
   }

   public Model(Options options) {
      this.options = options;
      this.rnd = new Rnd(options.seed);
      this.nPatches = options.patches > 0 ? options.patches : 15;
      this.site = options.site;
      this.ringCount = Math.max(1, options.rings);
      this.maxBridges = Math.max(1, options.bridges);
      boolean p = this.rnd.bool();
      boolean c = this.rnd.bool();
      boolean w = this.rnd.bool();
      this.plazaNeeded = options.plaza != null ? options.plaza : p;
      this.citadelNeeded = options.citadel != null ? options.citadel : c;
      this.wallsNeeded = options.walls != null ? options.walls : w;
      if (this.site != null) {
         this.rivers = this.site.riversInModel();
         this.indexRivers();
      }

      for (int attempt = 0; ; attempt++) {
         try {
            this.build();
            this.attempts = attempt;
            return;
         } catch (BuildError | IndexOutOfBoundsException | NullPointerException e) {
            this.failures.merge((this.castleMoved ? "moved: " : "") + (e instanceof BuildError ? e.getMessage() : e.getClass().getSimpleName()), 1, Integer::sum);
            if (FAILURE_HOOK != null) {
               FAILURE_HOOK.accept(this, e instanceof BuildError ? e.getMessage() : e.toString());
            }

            if (this.castleMoved) {
               throw new CastleMoveFailed(e instanceof BuildError ? e.getMessage() : e.toString());
            }

            if (attempt > 200) {
               // S2: its own kind, so a capital or a city its land cannot hold is planned a size smaller (SettlementPlanner).
               throw new NoCity("No city after 200 attempts " + this.failures, e);
            }
         }
      }
   }

   private void build() {
      this.castleMoved = false;
      this.streets = new ArrayList<>();
      this.roads = new ArrayList<>();
      this.citadel = null;
      this.mansion = null;
      this.plaza = null;
      this.core = null;
      this.fabric = null;
      this.wall = null;
      this.rings = new ArrayList<>();
      this.ringPatches = new ArrayList<>();
      this.waterbody = new ArrayList<>();
      this.riverVertices = new LinkedHashSet<>();
      this.riverEdges = null;
      this.bridges = new ArrayList<>();
      this.bridgeCorners = new LinkedHashSet<>();
      this.buildPatches();
      this.optimizeJunctions();
      if (this.site != null && this.core != null) {
         // S2: the junction the streets meet at may have been merged away; and not on a river.
         this.center = this.core.shape.min(v -> v.length() + (this.riverVertices.contains(v) ? 1e6 : 0.0));
      }

      this.buildWalls();
      this.buildStreets();
      this.createWards();
      this.buildGeometry();
      if (this.site != null) {
         // S2: the wards cut into blocks and lots (M3).
         this.fabric = com.settlements2.core.city.fabric.Fabric.build(this);
         this.fabric.moved(this.keepBuildingsDry());
         // Walls stand on the bank or the shore, not in the water.
         List<CurtainWall> all = new ArrayList<>(this.walls());
         if (this.citadel != null && this.citadel.ward instanceof Castle castle) {
            all.add(castle.wall);
         }

         // S2: across a bay or an inlet (not a river) the wall follows the shore round the water.
         java.util.function.Predicate<Point> dry = p -> !this.site.water(p) && !this.site.water(new Point(p.x + 0.2, p.y))
            && !this.site.water(new Point(p.x - 0.2, p.y)) && !this.site.water(new Point(p.x, p.y + 0.2)) && !this.site.water(new Point(p.x, p.y - 0.2));
         for (CurtainWall w : all) {
            w.settle(dry, p -> this.site.waterKind(p) == com.settlements2.core.terrain.SiteAnalysis.WaterKind.RIVER);
         }

         // S2: where the castle's wall runs along the town's (the castle stands outside the town wall and shares a
         // stretch of it, its gate on that stretch), the castle's wall is the one built. Both were, on the same line,
         // and at the castle's gate only the castle's was made straight: the town's ran on through the gatehouse
         // (user, 2026-10-13: "gates and walls overlapping", a slanting wall into the gate). Only where the two
         // stand on the same line once settled: with water between them, each keeps its own bank.
         if (this.citadel != null && this.citadel.ward instanceof Castle castle) {
            for (CurtainWall w : this.walls()) {
               w.leaveTo(castle.wall, 0.5 / this.site.unit);
            }

            // Its gate off the corner where the town's wall leaves it, onto the stretch that faces the town.
            castle.wall.gatesOffJunctions(this.walls(), 18.0 / this.site.unit, 0.5 / this.site.unit);
         }

         for (CurtainWall w : all) {
            // S2: straight along the world's axes for 12 blocks either side of each gate (user, 2026-10-13: no
            // diagonal gates).
            w.squareGates(dry, GATE_STRAIGHT / this.site.unit);
         }

         // S2: buildings squared to the world (or to a wall they stand near inside), two blocks clear of the walls'
         // faces and towers as built, and not too small (user, 2026-10-13).
         List<com.settlements2.core.city.fabric.Squaring.Wall> walls = new ArrayList<>();
         for (CurtainWall w : all) {
            boolean castle = this.citadel != null && this.citadel.ward instanceof Castle c && c.wall == w;
            double half = castle ? Math.max(this.options.wallHalf, 2.0) : this.options.wallHalf;
            List<Point> towers = new ArrayList<>();
            for (Point t : w.towers) {
               if (!w.drowned(t)) {
                  towers.add(w.builtPosition(t));
               }
            }

            towers.addAll(w.bankTowers);
            for (Point g : w.gates) {
               if (!w.drowned(g)) {
                  towers.add(w.builtPosition(g)); // the gatehouse
               }
            }

            List<Point> gates = new ArrayList<>();
            for (Point g : w.gates) {
               if (!w.drowned(g)) {
                  gates.add(w.builtPosition(g));
               }
            }

            // Half a gate's width (blocks) as WallLayout builds it: 7 wide in thick walls, 5 in the rest.
            double gateHalf = 2.0 * half >= 4.0 ? 3.5 : 2.5;
            walls.add(new com.settlements2.core.city.fabric.Squaring.Wall(w.line(), w.lineSections(), half, towers, Math.max(2.5, half + 2.0) + 2.0, gates,
               gateHalf, castle));
         }

         this.squaring = com.settlements2.core.city.fabric.Squaring.apply(this.fabric.lots, this.site, walls);
         // S2: the bigger shop lots, last (Fabric.bigShops).
         com.settlements2.core.city.fabric.Fabric.bigShops(this.fabric, this.site);
         this.fabric.syncGeometry();
      }

      if (this.middleMoved && this.roads.isEmpty()) {
         // S2 (LIST-40's batch, the user's pick "Keep working first", docs/picks/gateless-town-2-2026-11-28.json): a middle
         // moved in off its gate (buildStreets) and still no road out of any gate. The RoadLotTest town at -1165, 198: a
         // river through it, its streets reached only the gate on the river, and its other gate only the land outside (its
         // street failed, it was walled up). Planned again; at the end, so the plans that fail later fail as before.
         throw new BuildError("No road out of a middle moved off its gate!");
      }
   }

   /** S2: this plan's middle was moved in off an outer gate (buildStreets). */
   private boolean middleMoved;

   // ------------------------------------------------------------------ patches

   private void buildPatches() {
      double sa = this.rnd.nextFloat() * 2.0 * Math.PI;
      List<Point> points = new ArrayList<>();
      for (int i = 0; i < this.nPatches * 8; i++) {
         double a = sa + Math.sqrt(i) * 5.0;
         double r = i == 0 ? 0.0 : 10.0 + i * (2.0 + this.rnd.nextFloat());
         points.add(new Point(Math.cos(a) * r, Math.sin(a) * r));
      }

      List<List<double[]>> axis = List.of();
      if (this.options.seeds == SeedPattern.GRID) {
         points = this.gridSeeds(points);
      } else if (this.options.seeds == SeedPattern.AXIS) {
         axis = List.of(this.axisLine());
         this.axis = axis.get(0);
      }

      // The main street first, then the rivers (whose seeds win where the two meet).
      if (!axis.isEmpty()) {
         List<double[]> line = axis.get(0);
         double half = line.get(0)[2];
         points = this.mirroredSeeds(points, axis, (x, y) -> new double[]{segmentsDistance(line, x, y), half});
      }

      if (this.site != null && !this.rivers.isEmpty()) {
         points = this.mirroredSeeds(points, this.rivers, this::nearestRiver);
      }

      Voronoi voronoi = Voronoi.build(points);
      // The central wards relaxed (S2: not a planned grid).
      for (int i = 0; i < (this.options.seeds == SeedPattern.GRID ? 0 : 3); i++) {
         List<Point> toRelax = new ArrayList<>();
         for (int j = 0; j < 3; j++) {
            toRelax.add(voronoi.points.get(j));
         }

         toRelax.add(voronoi.points.get(this.nPatches));
         // S2: seeds mirrored across a river or the main street stay where they are (they hold the patch edges on
         // its line).
         if (this.site != null && !this.rivers.isEmpty()) {
            toRelax.removeIf(this::onRiverSeed);
         }

         if (!axis.isEmpty()) {
            List<double[]> line = axis.get(0);
            toRelax.removeIf(p -> segmentsDistance(line, p.x, p.y) < 25.0);
         }

         voronoi = Voronoi.relax(voronoi, toRelax);
      }

      voronoi.points.sort((p1, p2) -> Double.compare(p1.length(), p2.length()));
      List<Voronoi.Region> regions = voronoi.partitioning();
      this.patches = new ArrayList<>();
      this.inner = new ArrayList<>();
      for (Voronoi.Region r : regions) {
         this.patches.add(Patch.fromRegion(r));
      }

      if (this.site == null) {
         int count = 0;
         for (Patch patch : this.patches) {
            if (count == 0) {
               this.center = patch.shape.min(Point::length);
               if (this.plazaNeeded) {
                  this.plaza = patch;
               }
            } else if (count == this.nPatches && this.citadelNeeded) {
               this.citadel = patch;
               this.citadel.withinCity = true;
            }

            if (count < this.nPatches) {
               patch.withinCity = true;
               patch.withinWalls = this.wallsNeeded;
               this.inner.add(patch);
            }

            count++;
         }

         this.ringPatches.add(this.inner);
      } else {
         this.sitePatches();
      }
   }

   /** S2, 1m.69: whether a patch reaches past the circle the city keeps inside (Options.townKeep). */
   private boolean pastKeep(Patch p) {
      double[] keep = this.options.townKeep;
      if (keep == null) {
         return false;
      }

      for (Point v : p.shape) {
         if (Fast.hypot(v.x - keep[0], v.y - keep[1]) > keep[2]) {
            return true;
         }
      }

      return false;
   }

   /** S2: the walled radius the spiral gives, roughly (model units). */
   private double spiralRadius() {
      return 10.0 + this.nPatches * 3.0;
   }

   /**
    * S2: a planned grid (slightly jittered, turned by the axis angle) over the core and its near countryside; the
    * spiral's seeds beyond it.
    */
   private List<Point> gridSeeds(List<Point> spiral) {
      double r = this.spiralRadius();
      double g = Math.sqrt(Math.PI * r * r / this.nPatches);
      double reach = r * 1.7;
      double cos = Math.cos(this.options.axisAngle);
      double sin = Math.sin(this.options.axisAngle);
      List<Point> out = new ArrayList<>();
      int k = (int)Math.ceil(reach / g);
      for (int u = -k; u <= k; u++) {
         for (int v = -k; v <= k; v++) {
            boolean middle = u == 0 && v == 0;
            double x = u * g + (middle ? 0.0 : (this.rnd.nextFloat() - 0.5) * g * 0.16);
            double y = v * g + (middle ? 0.0 : (this.rnd.nextFloat() - 0.5) * g * 0.16);
            Point p = new Point(x * cos - y * sin, x * sin + y * cos);
            if (p.length() <= reach) {
               out.add(p);
            }
         }
      }

      for (Point p : spiral) {
         if (p.length() > reach + g * 0.6) {
            out.add(p);
         }
      }

      return out;
   }

   /**
    * S2: the main street of an AXIS town, straight through the middle, {x, y, halfWidth} as rivers are; the
    * "half-width" sets how deep the plots along it are (about a third of a patch), so the cells beside it are long
    * burgage strips rather than slivers.
    */
   private List<double[]> axisLine() {
      double r = this.spiralRadius();
      double half = r * 2.2;
      double plots = Math.sqrt(Math.PI * r * r / this.nPatches) * 0.35;
      double cos = Math.cos(this.options.axisAngle);
      double sin = Math.sin(this.options.axisAngle);
      List<double[]> line = new ArrayList<>();
      for (double t = -half; t <= half + 1e-9; t += 2.0) {
         line.add(new double[]{t * cos, t * sin, plots});
      }

      return line;
   }

   /** S2: distance from (x, y) to a polyline. */
   private static double segmentsDistance(List<double[]> line, double x, double y) {
      double best = Double.MAX_VALUE;
      for (int i = 1; i < line.size(); i++) {
         double[] a = line.get(i - 1);
         double[] b = line.get(i);
         double dx = b[0] - a[0];
         double dy = b[1] - a[1];
         double len2 = dx * dx + dy * dy;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (y - a[1]) * dy) / len2));
         best = Math.min(best, Fast.hypot(x - a[0] - dx * t, y - a[1] - dy * t));
      }

      return best;
   }

   /**
    * S2: seeds near the lines (rivers, a main street) removed, and pairs mirrored across each line added in their
    * place, so patch edges lie on the line. `nearest` gives {distance to the nearest line, its half-width there}.
    */
   private List<Point> mirroredSeeds(List<Point> spiral, List<List<double[]>> lines, java.util.function.BiFunction<Double, Double, double[]> nearest) {
      List<Point> out = new ArrayList<>();
      for (Point p : spiral) {
         double[] d = nearest.apply(p.x, p.y);
         if (d[0] > d[1] + Math.max(2.5, this.spacing(spiral, p) * 0.5)) {
            out.add(p);
         }
      }

      for (List<double[]> river : lines) {
         double carried = 0.0;
         for (int i = 1; i < river.size(); i++) {
            double[] a = river.get(i - 1);
            double[] b = river.get(i);
            double len = Fast.hypot(b[0] - a[0], b[1] - a[1]);
            carried += len;
            Point here = new Point(b[0], b[1]);
            // Pairs about as far apart along the line as from it: thinner, they make ladders of sliver cells.
            double local = Math.max(5.0, Math.min(40.0, this.spacing(spiral, here)));
            double s = Math.max(local, 2.0 * Math.max(b[2] + 1.5, local * 0.5));
            if (carried < s || i + 1 >= river.size()) {
               continue;
            }

            carried = 0.0;
            // Tangent over a few points either side.
            double[] p0 = river.get(Math.max(0, i - 3));
            double[] p1 = river.get(Math.min(river.size() - 1, i + 3));
            double tx = p1[0] - p0[0];
            double ty = p1[1] - p0[1];
            double tl = Fast.hypot(tx, ty);
            if (tl < 1e-6) {
               continue;
            }

            double nx = -ty / tl;
            double ny = tx / tl;
            double d = Math.max(b[2] + 1.5, local * 0.5);
            for (int side : new int[]{1, -1}) {
               Point q = new Point(b[0] + nx * d * side, b[1] + ny * d * side);
               boolean clear = true;
               for (Point o : out) {
                  if (Point.distance(o, q) < Math.max(2.0, s * 0.3)) {
                     clear = false;
                     break;
                  }
               }

               if (clear) {
                  out.add(q);
               }
            }
         }
      }

      return out;
   }

   private boolean onRiverSeed(Point p) {
      double[] d = this.nearestRiver(p.x, p.y);
      return d[0] < d[1] + 25.0;
   }

   /** The spiral's local spacing at p: the distance to its nearest seed (other than p). */
   private double spacing(List<Point> spiral, Point p) {
      double best = Double.MAX_VALUE;
      for (Point q : spiral) {
         if (q != p) {
            best = Math.min(best, Point.distance(p, q));
         }
      }

      return best;
   }

   /** S2: every river segment entered in the grid cells its box (plus a margin) covers. */
   private void indexRivers() {
      this.riverGrid = new HashMap<>();
      double margin = 48.0;
      for (List<double[]> river : this.rivers) {
         for (int i = 1; i < river.size(); i++) {
            double[] a = river.get(i - 1);
            double[] b = river.get(i);
            double[] seg = {a[0], a[1], a[2], b[0], b[1], b[2]};
            int i0 = (int)Math.floor((Math.min(a[0], b[0]) - margin) / RIVER_CELL);
            int i1 = (int)Math.floor((Math.max(a[0], b[0]) + margin) / RIVER_CELL);
            int j0 = (int)Math.floor((Math.min(a[1], b[1]) - margin) / RIVER_CELL);
            int j1 = (int)Math.floor((Math.max(a[1], b[1]) + margin) / RIVER_CELL);
            for (int ci = i0; ci <= i1; ci++) {
               for (int cj = j0; cj <= j1; cj++) {
                  this.riverGrid.computeIfAbsent((long)ci << 32 | cj & 0xffffffffL, k -> new ArrayList<>()).add(seg);
               }
            }
         }
      }
   }

   /**
    * {distance to the nearest river centre line, that river's half-width there} in model units; beyond 48 units the
    * distance reported is only "far" (Double.MAX_VALUE).
    */
   public double[] nearestRiver(double x, double y) {
      double best = Double.MAX_VALUE;
      double half = 0.0;
      double px = x;
      double py = y;
      double tx = 1.0;
      double ty = 0.0;
      List<double[]> segs = this.riverGrid.get((long)(int)Math.floor(x / RIVER_CELL) << 32 | (int)Math.floor(y / RIVER_CELL) & 0xffffffffL);
      if (segs == null) {
         return new double[]{best, half, px, py, tx, ty};
      }

      for (double[] s : segs) {
         double dx = s[3] - s[0];
         double dy = s[4] - s[1];
         double len2 = dx * dx + dy * dy;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - s[0]) * dx + (y - s[1]) * dy) / len2));
         double ex = x - (s[0] + dx * t);
         double ey = y - (s[1] + dy * t);
         double d = Math.sqrt(ex * ex + ey * ey);
         if (d < best) {
            best = d;
            half = s[2] + (s[5] - s[2]) * t;
            px = s[0] + dx * t;
            py = s[1] + dy * t;
            double len = Math.sqrt(len2);
            if (len > 0.0) {
               tx = dx / len;
               ty = dy / len;
            }
         }
      }

      return new double[]{best, half, px, py, tx, ty};
   }

   /** S2: which bank of the nearest river a point is on (+1 or -1). */
   public int bank(Point p) {
      double[] r = this.nearestRiver(p.x, p.y);
      return r[4] * (p.y - r[3]) - r[5] * (p.x - r[2]) >= 0.0 ? 1 : -1;
   }

   /** S2: how far apart (model units) the river corners of one bridge may be. */
   private static final double BRIDGE_SPAN = 6.0;

   /** S2: whether streets may use the river edge a-b (both ends corners of a bridge, a short span). */
   public boolean bridgeEdge(Point a, Point b) {
      return this.bridgeCorners.contains(a) && this.bridgeCorners.contains(b) && Point.distance(a, b) < BRIDGE_SPAN;
   }

   /** S2: whether the edge a-b lies on a river's centre line. */
   public boolean riverEdge(Point a, Point b) {
      if (this.rivers.isEmpty()) {
         return false;
      }

      if (this.riverEdges != null) {
         Set<Point> to = this.riverEdges.get(a);
         return to != null && to.contains(b);
      }

      return this.riverEdgeGeometry(a, b);
   }

   private boolean riverEdgeGeometry(Point a, Point b) {
      double[] m = this.nearestRiver((a.x + b.x) / 2.0, (a.y + b.y) / 2.0);
      if (m[0] == Double.MAX_VALUE) {
         return false;
      }

      double tol = Math.max(1.5, m[1]);
      return m[0] < tol && this.nearestRiver(a.x, a.y)[0] < tol * 1.5 && this.nearestRiver(b.x, b.y)[0] < tol * 1.5;
   }

   /**
    * S2: water patches marked; the city grown from the central patch in order of how easy each patch is to reach
    * (distance, slope, crossing a river); the inner patches and the rings taken in that order; the citadel on high
    * ground at the edge.
    */
   private void sitePatches() {
      for (Patch patch : this.patches) {
         int wet = 0;
         int all = 0;
         Point c = patch.shape.centroid();
         List<Point> samples = new ArrayList<>(patch.shape);
         samples.add(c);
         samples.add(c);
         for (Point v : samples) {
            Point s = new Point(c.x + (v.x - c.x) * 0.7, c.y + (v.y - c.y) * 0.7);
            wet += this.site.water(s) ? 1 : 0;
            all++;
         }

         patch.water = wet * 2 > all;
      }

      Map<Point, Set<Point>> found = new HashMap<>();
      if (!this.rivers.isEmpty()) {
         for (Patch patch : this.patches) {
            for (int i = 0; i < patch.shape.size(); i++) {
               Point a = patch.shape.get(i);
               Point b = patch.shape.get((i + 1) % patch.shape.size());
               if (this.riverEdgeGeometry(a, b)) {
                  this.riverVertices.add(a);
                  this.riverVertices.add(b);
                  found.computeIfAbsent(a, k -> new HashSet<>()).add(b);
                  found.computeIfAbsent(b, k -> new HashSet<>()).add(a);
               }
            }
         }
      }

      this.riverEdges = found;

      Patch start = null;
      for (Patch patch : this.patches) {
         if (!patch.water) {
            start = patch;
            break;
         }
      }

      if (start == null) {
         throw new BuildError("No land");
      }

      this.center = start.shape.min(Point::length);
      this.core = start;
      boolean citadelInMiddle = this.citadelNeeded && this.options.citadelAt == CitadelAt.CENTRE;
      if (this.plazaNeeded && !citadelInMiddle) {
         this.plaza = start;
      }

      // Growth order: Dijkstra over neighbouring land patches.
      Map<Patch, List<Patch>> neighbours = this.landNeighbours();
      start.age = 0.0;
      PriorityQueue<Patch> queue = new PriorityQueue<>(Comparator.comparingDouble(pt -> pt.age));
      queue.add(start);
      Set<Patch> done = new HashSet<>();
      Map<Patch, Point> centroids = new HashMap<>();
      Map<Patch, Double> heights = new HashMap<>();
      for (Patch patch : this.patches) {
         Point c = patch.shape.centroid();
         centroids.put(patch, c);
         heights.put(patch, this.site.height(c));
      }

      Options o = this.options;
      double cos = Math.cos(o.axisAngle);
      double sin = Math.sin(o.axisAngle);
      double reachBlocks = this.spiralRadius() * this.site.unit;
      Point origin = centroids.get(start);
      while (!queue.isEmpty()) {
         Patch a = queue.poll();
         if (!done.add(a)) {
            continue;
         }

         for (Patch b : neighbours.getOrDefault(a, List.of())) {
            if (done.contains(b) || this.pastKeep(b)) {
               continue;
            }

            Point ca = centroids.get(a);
            Point cb = centroids.get(b);
            double dist = Point.distance(ca, cb);
            if (o.seeds == SeedPattern.AXIS) {
               // Along the main street is cheap, away from it dear.
               double along = (cb.x - ca.x) * cos + (cb.y - ca.y) * sin;
               double across = -(cb.x - ca.x) * sin + (cb.y - ca.y) * cos;
               dist = Fast.hypot(along, across * o.aspect);
            }

            double grade = Math.abs(heights.get(a) - heights.get(b)) / Math.max(1e-6, Point.distance(ca, cb) * this.site.unit);
            double cost = dist * (1.0 + o.slopeWeight * grade * grade) * (this.sharesRiverEdge(a, b) ? o.riverCrossing : 1.0);
            if (o.growth == Growth.SHORE) {
               // Along the shore first: a crescent round the water.
               cost *= 1.0 + 3.0 * Math.min(1.0, this.site.shore(cb) / (reachBlocks * 0.5));
            }

            double next = a.age + cost;
            if (o.growth == Growth.HEIGHT) {
               // From the top down, in terraces: how far below the top, then how far from it.
               next = heights.get(start) - heights.get(b) + 0.15 * Point.distance(cb, origin) * this.site.unit
                  + (this.sharesRiverEdge(a, b) ? 1000.0 : 0.0);
            }

            if (next < b.age) {
               b.age = next;
               queue.add(b);
            }
         }
      }

      if (o.seeds == SeedPattern.GRID) {
         // A planned town's walls are a rectangle: the grid cells by their larger offset along either axis.
         double stretch = Math.sqrt(Math.max(0.2, o.aspect));
         for (Patch patch : this.patches) {
            if (patch.age < Double.POSITIVE_INFINITY) {
               Point c = centroids.get(patch).subtract(origin);
               double u = c.x * cos + c.y * sin;
               double v = -c.x * sin + c.y * cos;
               patch.age = Math.max(Math.abs(u) / stretch, Math.abs(v) * stretch) + patch.age * 1e-4;
            }
         }

      }

      if (o.growth == Growth.HEIGHT || o.seeds == SeedPattern.GRID) {
         start.age = -1e9; // the core first, whatever the order above gives it
      }

      List<Patch> land = new ArrayList<>();
      for (Patch patch : this.patches) {
         if (!patch.water && patch.age < Double.POSITIVE_INFINITY) {
            land.add(patch);
         }
      }

      land.sort(Comparator.comparingDouble(pt -> pt.age));
      if (land.size() < this.nPatches + 2) {
         throw new BuildError("Too little land");
      }

      // CENTRE: the core patch is the citadel, with the city round it.
      Patch keep = citadelInMiddle ? start : null;
      if (keep != null) {
         land.remove(start);
         this.citadel = start;
         start.withinCity = true;
         if (o.citadelSize > 0.0) {
            this.growMiddle(start, land, neighbours, heights);
         }
      }

      int take = this.nPatches;
      if (o.seeds == SeedPattern.GRID) {
         // A planned town takes whole rows of its grid (its walls are a rectangle, not a notched one).
         double g = Math.sqrt(Math.PI * this.spiralRadius() * this.spiralRadius() / this.nPatches);
         double last = land.get(this.nPatches - 1).age;
         while (take < land.size() && land.get(take).age <= last + g * 0.3) {
            take++;
         }
      }

      List<Patch> chosen = this.withoutHoles(new ArrayList<>(land.subList(0, take)), land, neighbours, keep);
      for (Patch patch : chosen) {
         patch.withinCity = true;
         patch.withinWalls = this.wallsNeeded;
         this.inner.add(patch);
      }

      // The rings: the innermost holds the oldest share of the city, the outermost all of it.
      double[][] shares = {{1.0}, {0.4, 1.0}, {0.2, 0.5, 1.0}, {0.12, 0.3, 0.6, 1.0}};
      double[] share = o.ringShares != null ? o.ringShares : shares[Math.min(this.ringCount, 4) - 1];
      for (double f : share) {
         int count = Math.max(2, (int)Math.round(this.nPatches * f));
         List<Patch> first = new ArrayList<>(land.subList(0, Math.min(count, this.nPatches)));
         if (keep != null) {
            // Round a citadel in the middle, every ring takes its whole first layer.
            for (Patch n : neighbours.getOrDefault(keep, List.of())) {
               if (!first.contains(n)) {
                  first.add(n);
               }
            }
         }

         List<Patch> ring = f >= 1.0 ? this.inner : this.withoutHoles(first, land, neighbours, keep);
         if (!this.ringPatches.isEmpty() && ring.size() <= this.ringPatches.get(this.ringPatches.size() - 1).size() + 1) {
            continue;
         }

         this.ringPatches.add(ring);
      }

      for (int k = this.ringPatches.size() - 1; k >= 0; k--) {
         for (Patch patch : this.ringPatches.get(k)) {
            patch.ring = k;
         }
      }

      if (this.citadelNeeded && !citadelInMiddle) {
         // High ground just outside the city, joined to it; compact enough for a castle (NECK: facing the neck).
         Set<Patch> innerSet = new HashSet<>(this.inner);
         Patch best = null;
         double bestScore = Double.NEGATIVE_INFINITY;
         // (S2: every patch that may start a castle, with its score: a castle grown round its building, CASTLES.md step
         // B3, starts from the best of them that reaches the building's size.)
         List<Object[]> starts = new ArrayList<>();
         // S2: high ground, but not a peak far over the town (user, 2026-10-14, the mountains' castles: a ramp a hundred
         // blocks up a cliff): height past CASTLE_RISE over the city's mean counts against a patch.
         double cityMean = 0.0;
         for (Patch p : this.inner) {
            cityMean += heights.get(p);
         }

         cityMean /= Math.max(1, this.inner.size());
         double cap = cityMean + CASTLE_RISE;
         double most20 = cityMean + CASTLE_MOST;
         // (S2, Q-C (the user's pick of 2026-11-05, "Move the castle to the town's side of the river"): a town's castle starts
         // on land touching the town on its own side of a river, its gate corner off the river; only where none does, as
         // before (a city or capital always has its castle). City RIVER 2 in CastleTownMap had its castle alone across the
         // river, no way to it. Not for a pillagers' site's one-patch citadel (no castle size).)
         for (int pass = 0; pass < 2 && best == null; pass++) {
            boolean landOnly = pass == 0 && o.citadelSize > 0.0;
            for (Patch patch : land) {
               if (innerSet.contains(patch)) {
                  continue;
               }

               boolean touches = false;
               for (Patch n : neighbours.getOrDefault(patch, List.of())) {
                  touches |= innerSet.contains(n) && (!landOnly || this.onLand(patch, n));
               }

               if (!touches || patch.shape.compactness() < 0.75) {
                  continue;
               }

               // Its gate needs a corner with only the city round it (one shared edge is not enough).
               boolean gateable = false;
               for (Point v : patch.shape) {
                  if (landOnly && this.riverVertices.contains(v)) {
                     continue;
                  }

                  boolean inside = true;
                  for (Patch p : this.patchByVertex(v)) {
                     inside &= p == patch || innerSet.contains(p);
                  }

                  gateable |= inside;
               }

               if (!gateable) {
                  continue;
               }

               double far = o.growth == Growth.DISTANCE && o.seeds != SeedPattern.GRID ? patch.age : Point.distance(centroids.get(patch), origin);
               double h = heights.get(patch);
               double score = (h <= cap ? h : cap - (h - cap)) - far * 0.05 * this.site.unit;
               if (o.citadelAt == CitadelAt.NECK) {
                  // (S2: toward the peak, but no higher than CASTLE_RISE over the city either: past it, much against.)
                  Point c = centroids.get(patch).subtract(origin);
                  score = Math.cos(Math.atan2(c.y, c.x) - o.neckAngle) * 100.0 + Math.min(h, cap) * 0.1 - Math.max(0.0, h - cap) * 3.0;
               }

               starts.add(new Object[]{patch, score});
               if (score > bestScore) {
                  bestScore = score;
                  best = patch;
               }
            }

            // S2: a city or capital always has its castle (the user's CA-1): failing a compact gateable patch, the
            // highest touching one that can take a gate.
            if (best == null && o.citadelSize > 0.0) {
               for (Patch patch : land) {
                  if (innerSet.contains(patch)) {
                     continue;
                  }

                  boolean touches = false;
                  for (Patch n : neighbours.getOrDefault(patch, List.of())) {
                     touches |= innerSet.contains(n) && (!landOnly || this.onLand(patch, n));
                  }

                  boolean gateable = false;
                  for (Point v : patch.shape) {
                     if (landOnly && this.riverVertices.contains(v)) {
                        continue;
                     }

                     boolean inside = true;
                     for (Patch p : this.patchByVertex(v)) {
                        inside &= p == patch || innerSet.contains(p);
                     }

                     gateable |= inside;
                  }

                  // (S2: past CASTLE_MOST last, 2026-11-11.)
                  double h = heights.get(patch);
                  double sc = h <= most20 ? h : most20 - (h - most20);
                  if (touches && gateable) {
                     starts.add(new Object[]{patch, sc});
                  }

                  if (touches && gateable && sc > bestScore) {
                     bestScore = sc;
                     best = patch;
                  }
               }
            }

            if (!landOnly) {
               break;
            }
         }

         // S2: grown round its building (CASTLES.md steps B2, B3): from the best-scored start whose growth holds the
         // building's square; failing every one, the start that held the most (of the best START_TRIES).
         // (S2, Q-E (the user's pick of 2026-11-05, "Move it to dry ground"): the square held on dry ground, no water within
         // the yard of it (`dryRoom`); where the first that holds it is wet, the next starts tried (to DRY_TRIES) for one
         // that holds it dry; none, the choice as before. A lake or creeks across the castle's land had left no room for
         // any castle on it, its wall standing empty: 3 of 46 walled towns in the smoke world, a capital among them.)
         Object[] grown = null;
         if (best != null && o.citadelSize > 0.0) {
            starts.sort((a, b) -> Double.compare((Double)b[1], (Double)a[1]));
            double side = o.citadelSize / this.site.unit;
            double yard = o.citadelYard / this.site.unit;
            double most = -1.0;
            boolean held = false;
            Object[] dry = null;
            Patch dryBest = null;
            StringBuilder note = new StringBuilder(String.format("citadel: %d starts, side %.1f, yard %.1f (model units, %.1f blocks each)", starts.size(),
               side, yard, this.site.unit));
            // (S2, the user's pick of 2026-11-11, "allow like a 20 block diffrence in height, no more than that": each start's
            // castle judged by the level its land is given (castleLevel); one past CASTLE_MOST over the city's mean is taken
            // only where none of the starts tried is within it. The valley capital's castle had gone 43 up the mountain: no
            // start held its building, and of the eight the one that held the most stood the highest. By the land the
            // castle covers, not its first patch's middle: the steep capital's stood 34 over the city there, its castle's
            // land 6 over the town.)
            int tries = Math.min(DRY_TRIES, starts.size());
            Object[][] gs = new Object[tries][];
            boolean[] high = new boolean[tries];
            boolean lowMost = false;
            boolean lowDry = false;
            for (int k = 0; k < tries; k++) {
               gs[k] = this.grown((Patch)starts.get(k)[0], side, yard, innerSet, heights, cap);
               high[k] = this.castleLevel((Polygon)gs[k][0]) > most20;
               lowMost |= !high[k] && k < START_TRIES;
               lowDry |= !high[k];
            }

            for (int k = 0; k < tries; k++) {
               Object[] g = gs[k];
               boolean full = (Double)g[2] >= side - 1e-9;
               note.append(String.format("; start %d: score %.1f, room %.1f, dry %.1f", k, (Double)starts.get(k)[1], (Double)g[2],
                  full ? this.dryRoom((Polygon)g[0], yard) : -1.0));
               if (!held && k < START_TRIES && !(high[k] && lowMost)) {
                  if ((Double)g[2] > most + 1e-9) {
                     most = (Double)g[2];
                     grown = g;
                     best = (Patch)starts.get(k)[0];
                  }

                  held = full;
               }

               if (full && !(high[k] && lowDry) && this.dryRoom((Polygon)g[0], yard) >= side - 1e-9) {
                  dry = g;
                  dryBest = (Patch)starts.get(k)[0];
                  break;
               }

               // (None of the first START_TRIES holds it even wet: the most held of them, as before.)
               if (k >= START_TRIES - 1 && !held) {
                  break;
               }
            }

            // (S2, the user's 32nd list, 1d.10, pick "Move the castle" to the town's driest part: none of those holds it dry,
            // a capital's castle land a lake shore's, 37% water, no castle building on it, a town's or a market town's
            // neither: every other patch touching the town that can take a gate is tried too, compact or not, the
            // best-scored first, for one that holds it dry.)
            if (dry == null && this.options.moveCastle) {
               Set<Patch> tried = new HashSet<>();
               for (Object[] s0 : starts) {
                  tried.add((Patch)s0[0]);
               }

               List<Object[]> others = new ArrayList<>();
               for (Patch patch : land) {
                  if (innerSet.contains(patch) || tried.contains(patch)) {
                     continue;
                  }

                  boolean touches = false;
                  for (Patch n : neighbours.getOrDefault(patch, List.of())) {
                     touches |= innerSet.contains(n) && this.onLand(patch, n);
                  }

                  boolean gateable = false;
                  for (Point v : patch.shape) {
                     if (this.riverVertices.contains(v)) {
                        continue;
                     }

                     boolean inside = true;
                     for (Patch p : this.patchByVertex(v)) {
                        inside &= p == patch || innerSet.contains(p);
                     }

                     gateable |= inside;
                  }

                  if (touches && gateable) {
                     double h = heights.get(patch);
                     others.add(new Object[]{patch, h <= cap ? h : cap - (h - cap)});
                  }
               }

               others.sort((a, b) -> Double.compare((Double)b[1], (Double)a[1]));
               // (S2: past CASTLE_MOST only where none of them is within it, 2026-11-11.)
               int otherTries = Math.min(DRY_TRIES, others.size());
               Object[][] ogs = new Object[otherTries][];
               boolean lowOther = false;
               for (int k = 0; k < otherTries; k++) {
                  ogs[k] = this.grown((Patch)others.get(k)[0], side, yard, innerSet, heights, cap);
                  lowOther |= this.castleLevel((Polygon)ogs[k][0]) <= most20;
               }

               for (int k = 0; k < otherTries; k++) {
                  Object[] g = ogs[k];
                  if (lowOther && this.castleLevel((Polygon)g[0]) > most20) {
                     continue;
                  }

                  if ((Double)g[2] >= side - 1e-9 && this.dryRoom((Polygon)g[0], yard) >= side - 1e-9) {
                     dry = g;
                     dryBest = (Patch)others.get(k)[0];
                     this.castleMoved = true;
                     note.append(String.format("; moved: other start %d of %d holds it dry", k, others.size()));
                     break;
                  }
               }

               if (dry == null) {
                  note.append(String.format("; %d other starts, none dry", others.size()));
               }
            }

            if (dry != null) {
               grown = dry;
               best = dryBest;
            }

            this.citadelNote = note.append(dry != null ? "; a dry one taken" : "; none dry, as before").toString();
         }

         if (best != null) {
            this.citadel = best;
            this.citadel.withinCity = true;
            if (grown != null) {
               this.citadel.shape = (Polygon)grown[0];
               @SuppressWarnings("unchecked")
               List<Patch> taken = (List<Patch>)grown[1];
               this.patches.removeAll(taken);
            }
         }
      }

      this.growMansion();
   }

   /**
    * S2: what a mansion's room keeps from a street's line (blocks): the street's half (about 3) and the way round its
    * square; from the outer wall's line (Landmarks.WALL_KEEP, and the smoothed wall's line stands in from its patches'
    * corners); from an inner ring's (INNER_KEEP and the same). (With 6, 17 and 9, the square the plan found for it was
    * too small on the ground in 5 of 19 towns, 2026-11-03.)
    */
   static final double MANSION_STREET = 8.0;
   static final double MANSION_WALL = 22.0;
   static final double MANSION_RING = 11.0;

   /** S2: at most so many patches joined to the first for a mansion (growMansion). */
   static final int MANSION_JOINS = 3;
   /** S2: from so many of the patches nearest the middle a mansion's patch may start (growMansion). */
   static final int MANSION_STARTS = 10;

   /**
    * S2: room for the nobles' mansion (the user's picks of 2026-11-03, docs/picks/core-0y4-landmarks.json mansion_merge:
    * "inside only, make adjustments if it doesnt fit"): the plain one's where the town has its castle, the fortified
    * one's where not. The patch nearest the middle and levellest whose ground holds its square (on the world's axes,
    * clear of the streets and walls round it) is the mansion's: the nobles' ward (createWards), where its square is cut
    * first (Landmarks.mansion). Where no patch holds it, neighbours of one ring are joined to it along their one run of
    * shared corners (as a grown citadel's), each the one that widens its room most, up to MANSION_JOINS; the fewest
    * joined first. A town's wards hold about 49 x 50 at most (2026-11-03), a fortified mansion needs 66 x 62.
    */
   private void growMansion() {
      double[] room = this.citadel != null ? this.options.mansionPlain : this.options.mansionFortified;
      if (room == null || this.site == null) {
         return;
      }

      Patch middle = this.plaza != null ? this.plaza : this.core;
      Point centre = middle != null ? middle.shape.centroid() : new Point(0.0, 0.0);
      List<Patch> can = new ArrayList<>();
      for (Patch p : this.inner) {
         if (p != this.plaza && p != this.core && p != this.citadel && !p.water && p.shape.size() >= 3) {
            can.add(p);
         }
      }

      List<Patch> starts = new ArrayList<>(can);
      starts.sort(Comparator.comparingDouble(p -> Point.distance(p.shape.centroid(), centre)));
      List<Patch> bestSet = null;
      Polygon bestShape = null;
      double best = Double.MAX_VALUE;
      for (int k = 0; k < starts.size(); k++) {
         Patch start = starts.get(k);
         List<Patch> set = new ArrayList<>(List.of(start));
         Polygon shape = start.shape;
         int[] r = this.mansionRoom(shape, set, room);
         // (Grown only from the patches nearest the middle: every patch is tried alone.)
         for (int step = 0; r[0] == 0 && k < MANSION_STARTS && step < MANSION_JOINS; step++) {
            Patch pick = null;
            Polygon pickShape = null;
            int[] pickRoom = null;
            for (Patch q : can) {
               if (set.contains(q) || q.ring != start.ring) {
                  continue;
               }

               Polygon joined = joined(shape, q.shape);
               if (joined == null || joined.compactness() < GROWN_COMPACT) {
                  continue;
               }

               // (Never across a river, as a grown citadel's.)
               int onRiver = 0;
               for (Point v : q.shape) {
                  onRiver += shape.contains(v) && this.riverVertices.contains(v) ? 1 : 0;
               }

               if (onRiver >= 2) {
                  continue;
               }

               List<Patch> with = new ArrayList<>(set);
               with.add(q);
               int[] qr = this.mansionRoom(joined, with, room);
               if (pickRoom == null || qr[0] > pickRoom[0] || qr[0] == pickRoom[0] && qr[1] > pickRoom[1]) {
                  pick = q;
                  pickShape = joined;
                  pickRoom = qr;
               }
            }

            if (pick == null || pickRoom[0] == 0 && pickRoom[1] <= r[1]) {
               break;
            }

            set.add(pick);
            shape = pickShape;
            r = pickRoom;
         }

         if (r[0] == 0) {
            continue;
         }

         double lo = Double.MAX_VALUE;
         double hi = -Double.MAX_VALUE;
         for (Point v : shape) {
            double h = this.site.height(v);
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
         }

         double score = set.size() * 1000.0 + Point.distance(shape.centroid(), centre) + (hi - lo) * 0.3;
         if (score < best) {
            best = score;
            bestSet = set;
            bestShape = shape;
         }
      }

      if (bestSet == null) {
         return;
      }

      Patch first = bestSet.get(0);
      Set<Patch> gone = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
      gone.addAll(bestSet.subList(1, bestSet.size()));
      first.shape = bestShape;
      this.patches.removeIf(gone::contains);
      this.inner.removeIf(gone::contains);
      for (List<Patch> ring : this.ringPatches) {
         ring.removeIf(gone::contains);
      }

      this.mansion = first;
   }

   /**
    * S2: {1 where a square of `room` (blocks, either way round) stands in `shape` on the world's axes, else 0; the side
    * of the largest clear square (cells)}: clear MANSION_STREET from its streets' lines, MANSION_WALL from the outer
    * wall's (a side no other inner patch shares) and MANSION_RING from an inner ring's (a side shared with a patch of
    * another ring), on a grid of two blocks. `members`: the patches the shape is made of.
    */
   private int[] mansionRoom(Polygon shape, List<Patch> members, double[] room) {
      double unit = this.site.unit;
      int n = shape.size();
      double[] keep = new double[n];
      for (int i = 0; i < n; i++) {
         Point v0 = shape.get(i);
         Point v1 = shape.get((i + 1) % n);
         int ring = members.get(0).ring;
         for (Patch m : members) {
            ring = m.shape.findEdge(v0, v1) != -1 ? m.ring : ring;
         }

         Patch other = null;
         for (Patch q : this.inner) {
            if (!members.contains(q) && q.shape.findEdge(v1, v0) != -1) {
               other = q;
               break;
            }
         }

         keep[i] = (other == null ? MANSION_WALL : other.ring != ring ? MANSION_RING : MANSION_STREET) / unit;
      }

      double[] b = box(shape);
      double cell = 2.0 / unit;
      int nx = (int)Math.ceil((b[2] - b[0]) / cell);
      int ny = (int)Math.ceil((b[3] - b[1]) / cell);
      int w = (int)Math.ceil(room[0] / 2.0);
      int d = (int)Math.ceil(room[1] / 2.0);
      if (nx > 400 || ny > 400) {
         return new int[]{0, 0};
      }

      // (Cells clear of every side's keep, summed from the corner: a square fits where its sum is its area.)
      int[][] sum = new int[nx + 1][ny + 1];
      int[][] sq = new int[nx + 1][ny + 1];
      int most = 0;
      for (int i = 0; i < nx; i++) {
         for (int j = 0; j < ny; j++) {
            double x = b[0] + (i + 0.5) * cell;
            double y = b[1] + (j + 0.5) * cell;
            boolean ok = inside(shape, x, y);
            for (int e = 0; e < n && ok; e++) {
               ok = segment(x, y, shape.get(e), shape.get((e + 1) % n)) >= keep[e];
            }

            sum[i + 1][j + 1] = (ok ? 1 : 0) + sum[i][j + 1] + sum[i + 1][j] - sum[i][j];
            sq[i + 1][j + 1] = ok ? 1 + Math.min(Math.min(sq[i][j + 1], sq[i + 1][j]), sq[i][j]) : 0;
            most = Math.max(most, sq[i + 1][j + 1]);
         }
      }

      for (int[] wd : new int[][]{{w, d}, {d, w}}) {
         for (int i = 0; i + wd[0] <= nx; i++) {
            for (int j = 0; j + wd[1] <= ny; j++) {
               if (sum[i + wd[0]][j + wd[1]] - sum[i][j + wd[1]] - sum[i + wd[0]][j] + sum[i][j] == wd[0] * wd[1]) {
                  return new int[]{1, most};
               }
            }
         }
      }

      return new int[]{0, most};
   }

   /** S2: a point's distance to segment a-c. */
   private static double segment(double x, double y, Point a, Point c) {
      double dx = c.x - a.x;
      double dy = c.y - a.y;
      double len2 = dx * dx + dy * dy;
      double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a.x) * dx + (y - a.y) * dy) / len2));
      return Fast.hypot(x - (a.x + dx * t), y - (a.y + dy * t));
   }

   /**
    * S2: the citadel grown round the castle's building (the user's correction of 2026-10-19, "the castle is supposed to
    * be a big building insde the castle walls ... from 100x100 to 250x250 blocks", and their answer "the walls grow round
    * it"; docs/CASTLES.md step B2): it takes in the land patches beside it outside the city, one at a time, the one
    * that widens most the largest square standing `yard` in from its line (the building's room, square to the axes),
    * until that square is `side` wide or nothing more can join. A patch joins along one run of shared corners (two
    * patches touching at two places stay apart); the corners inside the run go, the rest are shared as before, so the
    * patches round it still meet it. The union stays compact (GROWN_COMPACT) and no wider than BOX_GROWTH times the
    * square and its yards; a join that gains no room is not made (two patches are tried together before giving up). It
    * returns {the union, the patches taken, the room}, changing nothing.
    */
   private Object[] grown(Patch start, double side, double yard, Set<Patch> inner, Map<Patch, Double> heights, double cap) {
      Polygon c = start.shape;
      double room = room(c, yard);
      double worth = worth(c, yard);
      double box = (side + 2.0 * yard) * BOX_GROWTH;
      List<Patch> taken = new ArrayList<>();
      for (int step = 0; step < 24 && room < side; step++) {
         // (One patch, the one that widens the room most, the more compact union among equals; failing any that widens
         // it, two together; failing those, the growth ends: no sprawl that gains no room.)
         Patch bestA = null;
         Patch bestB = null;
         Polygon bestShape = null;
         double bestScore = worth + 1e-6;
         List<Object[]> ones = this.joins(c, start, taken, yard, inner, heights, cap, box);
         for (Object[] one : ones) {
            double score = (Double)one[2] + ((Polygon)one[1]).compactness() * 1e-3;
            if ((Double)one[2] > worth + 1e-6 && score > bestScore) {
               bestScore = score;
               bestA = (Patch)one[0];
               bestShape = (Polygon)one[1];
            }
         }

         if (bestA == null) {
            for (Object[] one : ones) {
               List<Patch> also = new ArrayList<>(taken);
               also.add((Patch)one[0]);
               for (Object[] two : this.joins((Polygon)one[1], start, also, yard, inner, heights, cap, box)) {
                  double score = (Double)two[2] + ((Polygon)two[1]).compactness() * 1e-3;
                  if ((Double)two[2] > worth + 1e-6 && score > bestScore) {
                     bestScore = score;
                     bestA = (Patch)one[0];
                     bestB = (Patch)two[0];
                     bestShape = (Polygon)two[1];
                  }
               }
            }
         }

         if (bestA == null) {
            break;
         }

         c = bestShape;
         taken.add(bestA);
         if (bestB != null) {
            taken.add(bestB);
         }

         room = room(c, yard);
         worth = worth(c, yard);
      }

      return new Object[]{c, taken, room};
   }

   /**
    * S2: what a citadel's shape is worth to its growth: the room for its building, a yard in (a thousand to the unit);
    * while there is none (a small start, the spiral's core cell of an acropolis, 2026-10-19 ~21:00: it never grew), the
    * room before the yard is taken off.
    */
   static double worth(Polygon shape, double yard) {
      double r = room(shape, yard);
      return r > 1e-6 ? r * 1000.0 : room(shape, 0.0);
   }

   /**
    * S2: the citadel in the middle grown round its building (the user, 2026-10-19 ~21:00, an acropolis capital without a
    * castle: "keep it central, eat into the town"): it takes in the land patches round it (as an edge citadel does, but
    * before the city is chosen), and the city is then chosen round it; the taken patches' neighbours now neighbour it.
    */
   @SuppressWarnings("unchecked")
   private void growMiddle(Patch start, List<Patch> land, Map<Patch, List<Patch>> neighbours, Map<Patch, Double> heights) {
      Object[] g = this.grown(start, this.options.citadelSize / this.site.unit, this.options.citadelYard / this.site.unit, Set.of(), heights,
         Double.MAX_VALUE);
      List<Patch> taken = (List<Patch>)g[1];
      if (taken.isEmpty()) {
         return;
      }

      start.shape = (Polygon)g[0];
      Set<Patch> gone = new HashSet<>(taken);
      land.removeAll(gone);
      this.patches.removeAll(gone);
      List<Patch> around = new ArrayList<>();
      for (Patch t : taken) {
         for (Patch nb : neighbours.getOrDefault(t, List.of())) {
            if (nb != start && !gone.contains(nb) && !around.contains(nb)) {
               around.add(nb);
            }
         }
      }

      for (Patch nb : neighbours.getOrDefault(start, List.of())) {
         if (!gone.contains(nb) && !around.contains(nb)) {
            around.add(nb);
         }
      }

      for (Patch t : taken) {
         neighbours.remove(t);
      }

      for (Map.Entry<Patch, List<Patch>> e : neighbours.entrySet()) {
         List<Patch> l = new ArrayList<>();
         for (Patch nb : e.getValue()) {
            Patch q = gone.contains(nb) ? start : nb;
            if (q != e.getKey() && !l.contains(q)) {
               l.add(q);
            }
         }

         e.setValue(l);
      }

      neighbours.put(start, around);
      if (land.size() < this.nPatches + 2) {
         throw new BuildError("Too little land");
      }
   }

   /** S2: how many of the best-scored patches a castle grown round its building may start from. */
   static final int START_TRIES = 8;
   /** S2: the most citadel starts tried for one whose growth holds the building's square on dry ground (Q-E). */
   static final int DRY_TRIES = 16;

   /**
    * S2: the land patches that may join a citadel's shape (outside the city, dry, not too high, sharing one run of
    * corners; the union compact enough and not too wide): {patch, the union, the union's room}.
    */
   private List<Object[]> joins(Polygon c, Patch start, List<Patch> taken, double yard, Set<Patch> inner, Map<Patch, Double> heights, double cap, double box) {
      List<Object[]> got = new ArrayList<>();
      for (Patch p : this.patches) {
         // (Not up a mountain: no patch higher than a castle may stand, CASTLE_RISE over the city.)
         Double ph = heights.get(p);
         if (p == start || taken.contains(p) || p.water || inner.contains(p) || p.withinCity || ph != null && ph > cap) {
            continue;
         }

         boolean far = false;
         double[] keep = this.options.citadelKeep;
         for (Point v : p.shape) {
            far |= keep != null && Fast.hypot(v.x - keep[0], v.y - keep[1]) > keep[2];
         }

         // (Never across a river: the patches end at the rivers, and a castle's land joined over one had its castle
         // fall on the water, the user's screenshot of 2026-10-19 ~21:00.)
         int onRiver = 0;
         for (Point v : p.shape) {
            onRiver += c.contains(v) && this.riverVertices.contains(v) ? 1 : 0;
         }

         Polygon merged = far || onRiver >= 2 ? null : joined(c, p.shape);
         if (merged == null || merged.compactness() < GROWN_COMPACT) {
            continue;
         }

         double[] b = box(merged);
         if (Math.max(b[2] - b[0], b[3] - b[1]) > box) {
            continue;
         }

         got.add(new Object[]{p, merged, worth(merged, yard)});
      }

      return got;
   }

   /**
    * S2: how much wider than the building's square and its yards a grown citadel's box may get (wide: a join must widen
    * the building's room, so the ward does not sprawl; the room often lies in one lobe of several).
    */
   static final double BOX_GROWTH = 3.0;

   /**
    * S2: the side of the largest square, square to the axes, inside a polygon and at least `yard` in from its line
    * (model units; on a grid of a quarter of the yard).
    */
   static double room(Polygon shape, double yard) {
      double[] b = box(shape);
      double cell = Math.max(0.5, yard / 4.0);
      int nx = (int)Math.ceil((b[2] - b[0]) / cell);
      int ny = (int)Math.ceil((b[3] - b[1]) / cell);
      int[] prev = new int[nx + 1];
      int[] row = new int[nx + 1];
      int most = 0;
      Edges edges = ROOM_FAST.get() && Double.isFinite(yard) ? new Edges(shape, yard) : null;
      for (int j = 0; j < ny; j++) {
         if (edges != null) {
            edges.row(b[1] + (j + 0.5) * cell);
         }

         for (int i = 0; i < nx; i++) {
            double x = b[0] + (i + 0.5) * cell;
            double y = b[1] + (j + 0.5) * cell;
            boolean ok = inside(shape, x, y) && (edges != null ? edges.clear(x, y) : edge(shape, x, y) >= yard);
            row[i + 1] = ok ? 1 + Math.min(Math.min(prev[i + 1], row[i]), prev[i]) : 0;
            most = Math.max(most, row[i + 1]);
         }

         int[] t = prev;
         prev = row;
         row = t;
      }

      return most * cell;
   }

   /**
    * S2 (Q-E): `room` on dry ground: the side of the largest square inside a shape, `yard` in from its line, with no water
    * of the site's within `yard` of any of it (a grid cell's worth rough); `room` where there is no site.
    */
   private double dryRoom(Polygon shape, double yard) {
      if (this.site == null) {
         return room(shape, yard);
      }

      double[] b = box(shape);
      double cell = Math.max(0.5, yard / 4.0);
      int nx = (int)Math.ceil((b[2] - b[0]) / cell);
      int ny = (int)Math.ceil((b[3] - b[1]) / cell);
      // (The water counted over the box and a yard round it, summed so a cell's window is read at once.)
      int pad = (int)Math.ceil(yard / cell);
      int wx = nx + 2 * pad;
      int wy = ny + 2 * pad;
      int[][] sum = new int[wy + 1][wx + 1];
      for (int j = 0; j < wy; j++) {
         for (int i = 0; i < wx; i++) {
            Point q = new Point(b[0] + (i - pad + 0.5) * cell, b[1] + (j - pad + 0.5) * cell);
            int w = this.site.water(q) ? 1 : 0;
            sum[j + 1][i + 1] = w + sum[j][i + 1] + sum[j + 1][i] - sum[j][i];
         }
      }

      int[] prev = new int[nx + 1];
      int[] row = new int[nx + 1];
      int most = 0;
      Edges edges = ROOM_FAST.get() && Double.isFinite(yard) ? new Edges(shape, yard) : null;
      for (int j = 0; j < ny; j++) {
         if (edges != null) {
            edges.row(b[1] + (j + 0.5) * cell);
         }

         for (int i = 0; i < nx; i++) {
            double x = b[0] + (i + 0.5) * cell;
            double y = b[1] + (j + 0.5) * cell;
            // (The window of the yard round this cell, in the padded grid: cells i .. i + 2 pad, j .. j + 2 pad.)
            int wet = sum[j + 2 * pad + 1][i + 2 * pad + 1] - sum[j][i + 2 * pad + 1] - sum[j + 2 * pad + 1][i] + sum[j][i];
            boolean ok = wet == 0 && inside(shape, x, y) && (edges != null ? edges.clear(x, y) : edge(shape, x, y) >= yard);
            row[i + 1] = ok ? 1 + Math.min(Math.min(prev[i + 1], row[i]), prev[i]) : 0;
            most = Math.max(most, row[i + 1]);
         }

         int[] t = prev;
         prev = row;
         row = t;
      }

      return most * cell;
   }

   /**
    * S2: the level a castle on this land is given (GroundPlan's: its dry land's mean, raised half the way to its highest
    * ground but at most GroundPlan.CASTLE_MOUND, 8), from about 600 points of the land in it.
    */
   private double castleLevel(Polygon shape) {
      double[] r = shape.bounds();
      double step = Math.max((r[2] - r[0]) / 24.0, (r[3] - r[1]) / 24.0);
      double sum = 0.0;
      double max = -Double.MAX_VALUE;
      int n = 0;
      for (double x = r[0] + step / 2.0; x < r[2]; x += step) {
         for (double y = r[1] + step / 2.0; y < r[3]; y += step) {
            Point p = new Point(x, y);
            if (inside(shape, x, y) && !this.site.water(p)) {
               double h = this.site.height(p);
               sum += h;
               max = Math.max(max, h);
               n++;
            }
         }
      }

      if (n == 0) {
         return this.site.height(shape.centroid());
      }

      double mean = sum / n;
      return mean + Math.min(8.0, (max - mean) * 0.5);
   }

   /** S2: whether a point lies inside a polygon (even-odd). */
   private static boolean inside(Polygon shape, double x, double y) {
      boolean in = false;
      int n = shape.size();
      for (int i = 0, j = n - 1; i < n; j = i++) {
         Point a = shape.get(i);
         Point c = shape.get(j);
         if (a.y > y != c.y > y && x < (c.x - a.x) * (y - a.y) / (c.y - a.y) + a.x) {
            in = !in;
         }
      }

      return in;
   }

   /**
    * S2 (the CPU planning pass, the user's pick of 2026-11-25, "Faster citadel room"; docs/perf/profiles-2026-11-25.md):
    * room's and dryRoom's test whether a grid cell is at least the yard from the shape's line, edge(shape, x, y) >= yard,
    * which measured every edge at every cell (18% of planning in walled towns). Here a row keeps only the edges whose box,
    * widened by the yard and a hair, reaches it; a cell skips those whose widened box misses it and stops at the first
    * edge closer than the yard. The same answer: the distance is measured as edge does, and an edge left out lies
    * farther than the yard (by more than any rounding). Off (ROOM_FAST false): edge as before, for the test.
    */
   public static final ThreadLocal<Boolean> ROOM_FAST = ThreadLocal.withInitial(() -> true);

   private static final class Edges {
      private final double[] ax;
      private final double[] ay;
      private final double[] cx;
      private final double[] cy;
      private final double[] x0;
      private final double[] y0;
      private final double[] x1;
      private final double[] y1;
      private final int[] near;
      private final double yard;
      /** The yard and a hair (rounding is far smaller than a millionth of the shape's coordinates). */
      private final double reach;
      private final boolean none;
      private int count;

      Edges(Polygon shape, double yard) {
         int n = shape.size();
         this.ax = new double[n];
         this.ay = new double[n];
         this.cx = new double[n];
         this.cy = new double[n];
         this.x0 = new double[n];
         this.y0 = new double[n];
         this.x1 = new double[n];
         this.y1 = new double[n];
         this.near = new int[n];
         this.yard = yard;
         double big = 1.0;
         for (int i = 0; i < n; i++) {
            Point a = shape.get(i);
            Point c = shape.get((i + 1) % n);
            this.ax[i] = a.x;
            this.ay[i] = a.y;
            this.cx[i] = c.x;
            this.cy[i] = c.y;
            this.x0[i] = Math.min(a.x, c.x);
            this.y0[i] = Math.min(a.y, c.y);
            this.x1[i] = Math.max(a.x, c.x);
            this.y1[i] = Math.max(a.y, c.y);
            big = Math.max(big, Math.max(Math.abs(a.x), Math.abs(a.y)));
         }

         this.reach = yard + 1e-6 * big;
         // (A cell is always at least no distance from the line: edge(...) >= yard holds for any yard of 0 or less.)
         this.none = !(yard > 0.0);
      }

      /** The edges that can come within the yard of row y. */
      void row(double y) {
         this.count = 0;
         if (this.none) {
            return;
         }

         for (int k = 0; k < this.ax.length; k++) {
            if (y >= this.y0[k] - this.reach && y <= this.y1[k] + this.reach) {
               this.near[this.count++] = k;
            }
         }
      }

      /** Whether x, y (on the last row asked) is at least the yard from every edge. */
      boolean clear(double x, double y) {
         for (int m = 0; m < this.count; m++) {
            int k = this.near[m];
            if (x < this.x0[k] - this.reach || x > this.x1[k] + this.reach) {
               continue;
            }

            double dx = this.cx[k] - this.ax[k];
            double dy = this.cy[k] - this.ay[k];
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - this.ax[k]) * dx + (y - this.ay[k]) * dy) / len2));
            double ex = x - (this.ax[k] + dx * t);
            double ey = y - (this.ay[k] + dy * t);
            if (Math.sqrt(ex * ex + ey * ey) < this.yard) {
               return false;
            }
         }

         return true;
      }
   }

   /** S2: a point's distance to a polygon's line. */
   private static double edge(Polygon shape, double x, double y) {
      double best = Double.MAX_VALUE;
      int n = shape.size();
      for (int i = 0; i < n; i++) {
         Point a = shape.get(i);
         Point c = shape.get((i + 1) % n);
         double dx = c.x - a.x;
         double dy = c.y - a.y;
         double len2 = dx * dx + dy * dy;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - a.x) * dx + (y - a.y) * dy) / len2));
         double ex = x - (a.x + dx * t);
         double ey = y - (a.y + dy * t);
         best = Math.min(best, ex * ex + ey * ey);   // S2: squared, one square root at the end (the performance pass, 2026-11-25)
      }

      return Math.sqrt(best);
   }

   /** {minX, minY, maxX, maxY} of a polygon. */
   private static double[] box(Polygon p) {
      double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (Point v : p) {
         b[0] = Math.min(b[0], v.x);
         b[1] = Math.min(b[1], v.y);
         b[2] = Math.max(b[2], v.x);
         b[3] = Math.max(b[3], v.y);
      }

      return b;
   }

   /**
    * S2: two patches' shapes as one, where they share one unbroken run of corners (the same corner objects, both
    * shapes wound the same way, so the run goes opposite ways round them); null otherwise.
    */
   private static Polygon joined(Polygon a, Polygon b) {
      int n = a.size();
      int m = b.size();
      boolean[] shared = new boolean[n];
      int count = 0;
      for (int i = 0; i < n; i++) {
         for (Point q : b) {
            if (q == a.get(i)) {
               shared[i] = true;
               count++;
               break;
            }
         }
      }

      if (count < 2 || count >= n) {
         return null;
      }

      // The run's ends in a: `exit` (shared, the next not) and `entry` (shared, the one before not); one run only.
      int exit = -1;
      int entry = -1;
      int runs = 0;
      for (int i = 0; i < n; i++) {
         if (shared[i] && !shared[(i + 1) % n]) {
            exit = i;
            runs++;
         }

         if (shared[i] && !shared[(i - 1 + n) % n]) {
            entry = i;
         }
      }

      if (runs != 1) {
         return null;
      }

      Polygon out = new Polygon();
      // a's own corners from the run's exit round to its entry...
      for (int i = exit; ; i = (i + 1) % n) {
         out.add(a.get(i));
         if (i == entry) {
            break;
         }
      }

      // ...then b's own corners from the entry round to the exit (b runs the shared stretch the other way).
      int bEntry = -1;
      int bExit = -1;
      for (int j = 0; j < m; j++) {
         bEntry = b.get(j) == a.get(entry) ? j : bEntry;
         bExit = b.get(j) == a.get(exit) ? j : bExit;
      }

      if (bEntry < 0 || bExit < 0) {
         return null;
      }

      for (int j = (bEntry + 1) % m; j != bExit; j = (j + 1) % m) {
         for (Point q : a) {
            if (q == b.get(j)) {
               return null; // (b's own stretch meets a again: not one run)
            }
         }

         out.add(b.get(j));
      }

      return out.size() >= 3 ? out : null;
   }

   /**
    * S2: the set with every land patch it encloses added (one whose neighbours are all in the set or water, repeated
    * until none is left), in growth order: a city has no holes inside its walls.
    */
   private List<Patch> withoutHoles(List<Patch> set, List<Patch> land, Map<Patch, List<Patch>> neighbours, Patch keep) {
      Set<Patch> in = new HashSet<>(set);
      // `keep` (a citadel in the middle) counts as inside but is not taken.
      if (keep != null) {
         in.add(keep);
      }

      boolean added = true;
      while (added) {
         added = false;
         for (Patch p : land) {
            if (in.contains(p)) {
               continue;
            }

            List<Patch> around = neighbours.getOrDefault(p, List.of());
            boolean enclosed = !around.isEmpty();
            for (Patch n : around) {
               enclosed &= in.contains(n);
            }

            // Its non-land sides: water is fine; the edge of the sampled world is not (an open side).
            for (int i = 0; i < p.shape.size() && enclosed; i++) {
               Point a = p.shape.get(i);
               Point b = p.shape.get((i + 1) % p.shape.size());
               boolean shared = false;
               for (Patch n : around) {
                  shared |= n.shape.findEdge(b, a) != -1;
               }

               if (!shared) {
                  boolean wet = false;
                  for (Patch w : this.patches) {
                     wet |= w.water && w.shape.findEdge(b, a) != -1;
                  }

                  enclosed = wet;
               }
            }

            if (enclosed) {
               in.add(p);
               set.add(p);
               added = true;
            }
         }
      }

      set.sort(Comparator.comparingDouble(pt -> pt.age));
      return set;
   }

   /** S2: each land patch's land neighbours (sharing an edge). */
   private Map<Patch, List<Patch>> landNeighbours() {
      Map<Point, Map<Point, Patch>> edges = new HashMap<>();
      for (Patch patch : this.patches) {
         for (int i = 0; i < patch.shape.size(); i++) {
            Point a = patch.shape.get(i);
            Point b = patch.shape.get((i + 1) % patch.shape.size());
            edges.computeIfAbsent(a, k -> new HashMap<>()).put(b, patch);
         }
      }

      Map<Patch, List<Patch>> out = new HashMap<>();
      for (Patch patch : this.patches) {
         if (patch.water) {
            continue;
         }

         List<Patch> list = new ArrayList<>();
         for (int i = 0; i < patch.shape.size(); i++) {
            Point a = patch.shape.get(i);
            Point b = patch.shape.get((i + 1) % patch.shape.size());
            Patch other = edges.getOrDefault(b, Map.of()).get(a);
            if (other != null && !other.water && !list.contains(other)) {
               list.add(other);
            }
         }

         out.put(patch, list);
      }

      return out;
   }

   private boolean sharesRiverEdge(Patch a, Patch b) {
      for (int i = 0; i < a.shape.size(); i++) {
         Point v0 = a.shape.get(i);
         Point v1 = a.shape.get((i + 1) % a.shape.size());
         if (b.shape.findEdge(v1, v0) != -1 && this.riverEdge(v0, v1)) {
            return true;
         }
      }

      return false;
   }

   /** Replaces a patch by the parts it was split into (keeping its place and flags in every list). */
   public void replacePatch(Patch old, List<Patch> parts) {
      for (Patch part : parts) {
         part.withinCity = old.withinCity;
         part.withinWalls = old.withinWalls;
         part.water = old.water;
         part.age = old.age;
         part.ring = old.ring;
      }

      int at = this.patches.indexOf(old);
      if (at >= 0) {
         this.patches.remove(at);
         this.patches.addAll(at, parts);
      }

      List<List<Patch>> lists = new ArrayList<>(this.ringPatches);
      lists.add(this.inner);
      Set<List<Patch>> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
      for (List<Patch> list : lists) {
         if (!seen.add(list)) {
            continue;
         }

         int k = list.indexOf(old);
         if (k >= 0) {
            list.remove(k);
            list.addAll(k, parts);
         }
      }
   }

   // ------------------------------------------------------------------ walls

   private void buildWalls() {
      List<Point> reserved = this.citadel != null ? new ArrayList<>(this.citadel.shape) : new ArrayList<>();
      // S2: no gate on a river, and its corners stay where they are (on the centre line).
      reserved.addAll(this.riverVertices);
      // S2: no gate on a corner where an inner ring leaves the wall (user, 2026-10-13: "gates where walls join
      // leading to unreachable inside gate"): the rings' outlines are known before any wall is built.
      List<Polygon> ringShapes = new ArrayList<>();
      if (this.wallsNeeded && this.site != null) {
         for (int k = 0; k + 1 < this.ringPatches.size(); k++) {
            ringShapes.add(findCircumference(this.ringPatches.get(k)));
         }

         reserved.addAll(junctions(findCircumference(this.inner), ringShapes));
      }

      this.border = new CurtainWall(this.wallsNeeded, this, this.inner, reserved, this.options.approaches, this.options.maxGates);
      if (this.wallsNeeded) {
         this.wall = this.border;
         this.wall.buildTowers();
      }

      double radius = this.border.radius();
      List<Patch> kept = new ArrayList<>();
      for (Patch p : this.patches) {
         if (p.shape.distance(this.center) < radius * 3.0) {
            kept.add(p);
         }
      }

      this.patches = kept;
      this.gates = new ArrayList<>(this.border.gates);
      // S2: the inner rings, outermost first, each kept clear of the walls outside it.
      if (this.wallsNeeded && this.ringPatches.size() > 1) {
         List<Point> ringReserved = new ArrayList<>(reserved);
         ringReserved.addAll(this.border.shape);
         List<CurtainWall> built = new ArrayList<>();
         for (int k = this.ringPatches.size() - 2; k >= 0; k--) {
            List<Point> ringKept = new ArrayList<>(ringReserved);
            if (k < ringShapes.size()) {
               ringKept.addAll(junctions(ringShapes.get(k), ringShapes.subList(0, k)));
            }

            CurtainWall ring = new CurtainWall(true, this, this.ringPatches.get(k), ringKept);
            List<Polygon> outside = new ArrayList<>();
            outside.add(this.border.shape);
            for (CurtainWall w : built) {
               outside.add(w.shape);
            }

            ring.dropSharedSections(outside);
            ring.buildTowers();
            built.add(0, ring);
            ringReserved.addAll(ring.shape);
            this.gates.addAll(ring.gates);
         }

         this.rings = built;
      }

      if (this.citadel != null) {
         Castle castle = new Castle(this, this.citadel);
         castle.wall.buildTowers();
         this.citadel.ward = castle;
         // (A citadel in the middle is the spiral's small core cell, squarer than the edge patches.)
         // (S2: a citadel grown round its building, grown(), is the union of several patches: GROWN_COMPACT at least.)
         double compact = this.options.citadelSize > 0.0 ? GROWN_COMPACT : this.options.citadelAt == CitadelAt.CENTRE && this.site != null ? 0.6 : 0.75;
         if (this.citadel.shape.compactness() < compact) {
            if (DEBUG) {
               System.err.println("citadel compactness " + this.citadel.shape.compactness() + " corners " + this.citadel.shape.size()
                  + " gates " + castle.wall.gates.size() + " area " + this.citadel.shape.square());
            }

            throw new BuildError("Bad citadel shape!");
         }

         this.gates.addAll(castle.wall.gates);
         if (this.site != null && this.options.citadelAt == CitadelAt.CENTRE) {
            // The citadel in the middle: every street leads up to its gate.
            this.center = castle.wall.gates.get(0);
         }
      }

      if (this.site != null) {
         this.chooseBridges(radius);
      }
   }

   /**
    * S2: the corners of a wall's outline where another wall's outline leaves it (they share the corner, but not both
    * of the other's edges there): three walls meet there, and a gate would open onto a wall.
    */
   private static List<Point> junctions(Polygon shape, List<Polygon> others) {
      List<Point> out = new ArrayList<>();
      for (Point v : shape) {
         for (Polygon other : others) {
            int at = -1;
            for (int i = 0; i < other.size() && at < 0; i++) {
               at = other.get(i) == v ? i : -1;
            }

            if (at < 0) {
               continue;
            }

            Point before = other.get((at + other.size() - 1) % other.size());
            Point after = other.get((at + 1) % other.size());
            boolean alongBefore = shape.findEdge(before, v) != -1 || shape.findEdge(v, before) != -1;
            boolean alongAfter = shape.findEdge(v, after) != -1 || shape.findEdge(after, v) != -1;
            if (!alongBefore || !alongAfter) {
               out.add(v);
               break;
            }
         }
      }

      return out;
   }

   /**
    * S2: up to maxBridges crossings per river, well apart: first where the river runs through the city (a bridge
    * between two city patches, nearest the middle), then outside it for the roads.
    */
   private void chooseBridges(double radius) {
      List<Point> candidates = new ArrayList<>();
      Map<Point, Integer> cityAt = new HashMap<>();
      Map<Point, List<Point>> across = new HashMap<>();
      for (Point v : this.riverVertices) {
         // The corner and the river corners a short river edge away (where four cells meet at the river, Voronoi
         // leaves two corners joined by a short edge, each with a street edge into one bank only).
         List<Point> group = new ArrayList<>();
         group.add(v);
         for (Point u : this.riverEdges.getOrDefault(v, Set.of())) {
            if (Point.distance(u, v) < BRIDGE_SPAN) {
               group.add(u);
            }
         }

         // A bridge joins streets on both banks: edges off the river from the group into each.
         Set<Patch> touching = new HashSet<>();
         boolean plus = false;
         boolean minus = false;
         for (Point g : group) {
            for (Patch p : this.patchByVertex(g)) {
               touching.add(p);
               if (p.water) {
                  continue;
               }

               for (Point w : List.of(p.shape.prev(g), p.shape.next(g))) {
                  if (!this.riverEdge(g, w)) {
                     boolean side = this.bank(w) > 0;
                     plus |= side;
                     minus |= !side;
                  }
               }
            }
         }

         int city = 0;
         for (Patch p : touching) {
            city += p.withinCity && !p.water ? 1 : 0;
         }

         if (plus && minus && v.length() < radius * 2.5) {
            candidates.add(v);
            cityAt.put(v, city);
            across.put(v, group);
         }
      }

      // Inside the walls first (a city on both banks needs one), then where the city meets the river at its wall,
      // then outside for the roads.
      Set<Point> onWall = new HashSet<>(this.border.shape);
      candidates.sort(Comparator.comparingDouble(v -> (cityAt.get(v) >= 2 ? (onWall.contains(v) ? 5e5 : 0.0) : 1e6) + v.length()
         + this.nearestRiver(v.x, v.y)[1] * 4.0));
      int limit = this.maxBridges * Math.max(1, this.rivers.size());
      for (Point v : candidates) {
         if (this.bridges.size() >= limit) {
            break;
         }

         boolean apart = true;
         for (Point b : this.bridges) {
            apart &= Point.distance(b, v) > Math.max(25.0, radius * 0.45);
         }

         if (apart) {
            this.bridges.add(v);
            this.bridgeCorners.addAll(across.get(v));
         }
      }
   }

   /** The outline of a set of patches (their edges no other of them shares, chained). */
   public static Polygon findCircumference(List<Patch> wards) {
      if (wards.isEmpty()) {
         return new Polygon();
      }

      if (wards.size() == 1) {
         return new Polygon(wards.get(0).shape);
      }

      List<Point> a = new ArrayList<>();
      List<Point> b = new ArrayList<>();
      for (Patch w1 : wards) {
         w1.shape.forEdge((p, q) -> {
            boolean outerEdge = true;
            for (Patch w2 : wards) {
               if (w2.shape.findEdge(q, p) != -1) {
                  outerEdge = false;
                  break;
               }
            }

            if (outerEdge) {
               a.add(p);
               b.add(q);
            }
         });
      }

      // The outer edges chained into loops (S2; the original followed the first and could cycle forever on a vertex
      // where two parts of the area touch). A hole (a lake inside the city) is a loop turning the other way and is
      // left out; a second loop turning the same way means the area is in pieces, which is no shape for a wall.
      Map<Point, List<Integer>> from = new HashMap<>();
      for (int i = 0; i < a.size(); i++) {
         from.computeIfAbsent(a.get(i), k -> new ArrayList<>()).add(i);
      }

      List<Polygon> loops = new ArrayList<>();
      boolean[] used = new boolean[a.size()];
      for (int first = 0; first < a.size(); first++) {
         if (used[first]) {
            continue;
         }

         Polygon loop = new Polygon();
         int index = first;
         while (true) {
            used[index] = true;
            loop.add(a.get(index));
            Point next = b.get(index);
            if (next == a.get(first)) {
               break;
            }

            index = -1;
            for (int j : from.getOrDefault(next, List.of())) {
               if (!used[j]) {
                  index = j;
                  break;
               }
            }

            if (index < 0) {
               if (DEBUG) {
                  Map<Point, Map<Point, Integer>> seen = new HashMap<>();
                  int dupEdges = 0;
                  int dupVerts = 0;
                  int tiny = 0;
                  for (Patch w : wards) {
                     dupVerts += w.shape.size() - new HashSet<>(w.shape).size();
                     tiny += w.shape.size() < 3 ? 1 : 0;
                     for (int i = 0; i < w.shape.size(); i++) {
                        Point p = w.shape.get(i);
                        Point q = w.shape.get((i + 1) % w.shape.size());
                        if (seen.computeIfAbsent(p, k -> new HashMap<>()).merge(q, 1, Integer::sum) > 1) {
                           dupEdges++;
                        }
                     }
                  }

                  System.err.println("open circumference: wards=" + wards.size() + " outerEdges=" + a.size() + " dupEdges=" + dupEdges
                     + " dupVerts=" + dupVerts + " tiny=" + tiny + " loopSoFar=" + loop.size());
               }

               throw new BuildError("Open circumference");
            }
         }

         loops.add(loop);
      }

      Polygon result = loops.get(0);
      for (Polygon loop : loops) {
         if (Math.abs(loop.square()) > Math.abs(result.square())) {
            result = loop;
         }
      }

      if (new HashSet<>(result).size() != result.size()) {
         throw new BuildError("Bad walled area shape! (pinched)"); // two parts touching at a corner: a figure of eight
      }

      double sign = Math.signum(result.square());
      for (Polygon loop : loops) {
         if (loop != result && Math.signum(loop.square()) == sign) {
            throw new BuildError("Bad walled area shape! (in pieces)");
         }
      }

      return result;
   }

   /**
    * S2: whether two patches share an edge on land, not only edges along a river (Q-C: a castle's land across the river
    * from its town).
    */
   private boolean onLand(Patch a, Patch b) {
      int k = a.shape.size();
      for (int i = 0; i < k; i++) {
         Point p = a.shape.get(i);
         Point q = a.shape.get((i + 1) % k);
         if (b.shape.contains(p) && b.shape.contains(q) && !(this.riverVertices.contains(p) && this.riverVertices.contains(q))) {
            return true;
         }
      }

      return false;
   }

   public List<Patch> patchByVertex(Point v) {
      List<Patch> out = new ArrayList<>();
      for (Patch patch : this.patches) {
         if (patch.shape.containsPoint(v)) {
            out.add(patch);
         }
      }

      return out;
   }

   // ------------------------------------------------------------------ streets

   private void buildStreets() {
      this.topology = new Topology(this);
      // S2 (LIST-40's batch, the 1536 test world's market town at -1165, 198; the user's pick "Fix first, then build"): a town
      // grown off to one side of its site (a river beside it) had its middle, the core's corner nearest the site, on its
      // outer wall, at its one gate: no street (the gate was its own end), no road out (a way from the site through the
      // gate it stood on), and the roads between the towns found no way in. The middle is moved in to the nearest corner
      // off the walls the streets reach; the roads out leave away from it. Every other town as before: only a middle at an
      // outer gate (not the castle's: a middle castle's gate is every street's end), not one at another corner of the wall
      // (whose streets fail and the town is planned again, as before: moved, the 60-town probe's seed-3 towns changed).
      // (Such a plan planned again instead, e21a5542, ran the probe's coastal market town out of its 200 tries every time:
      // most of its plans have their middle at a gate, and it was planned a size smaller, with no castle.)
      Point movedFrom = null;
      if (this.site != null && this.plaza == null && this.border != null && this.border.gates.contains(this.center) && this.inner != null
         && !(this.citadel != null && this.citadel.ward instanceof Castle castle && castle.wall.gates.contains(this.center))) {
         Point in = null;
         double best = Double.MAX_VALUE;
         for (Patch patch : this.inner) {
            for (Point v : patch.shape) {
               double d = Point.distance(v, this.center);
               if (d < best && !this.border.shape.contains(v) && !this.riverVertices.contains(v) && this.topology.linked(v)) {
                  best = d;
                  in = v;
               }
            }
         }

         if (in != null) {
            movedFrom = this.center;
            this.center = in;
         }
      }

      this.middleMoved = movedFrom != null;

      for (Point gate : new ArrayList<>(this.gates)) {
         // Each gate to the nearest corner of the plaza, or to the central junction.
         // (S2: a corner streets can reach - not one on a river.)
         Point end = this.plaza != null
            ? this.plaza.shape.min(v -> this.topology.linked(v) ? Point.distance(v, gate) : Double.MAX_VALUE)
            : this.center;
         if (end == gate) {
            continue;
         }

         Polygon street = this.topology.buildPath(gate, end, this.topology.outer);
         if (street == null && this.site != null) {
            // S2: a gate no street can reach (hemmed in by a river or the walls) is walled up, if its wall has others.
            CurtainWall owner = this.border.gates.contains(gate) ? this.border : null;
            for (CurtainWall r : this.rings) {
               owner = r.gates.contains(gate) ? r : owner;
            }

            if (owner != null && owner.gates.size() > 1) {
               owner.gates.remove(gate);
               this.gates.remove(gate);
               this.topology.close(gate);
               continue;
            }
         }

         if (street == null) {
            if (DEBUG) {
               String kind = this.border.gates.contains(gate) ? "outer" : this.citadel != null && this.citadel.ward instanceof Castle c && c.wall.gates.contains(gate) ? "castle" : "ring";
               System.err.println("street failed from " + kind + " gate " + gate + " linked=" + this.topology.linked(gate) + " links="
                  + (this.topology.pt2node.get(gate) == null ? -1 : this.topology.pt2node.get(gate).links.size()) + " plaza=" + (this.plaza != null)
                  + " rings=" + this.rings.size() + " end linked=" + this.topology.linked(end)
                  + " reachableWithoutExclude=" + (this.topology.buildPath(gate, end, null) != null)
                  + " bridges=" + this.bridges.size() + "/" + this.bridgeCorners.size() + " banks " + (this.rivers.isEmpty() ? "-" : this.bank(gate) + "->" + this.bank(end))
                  + " river corners " + this.riverVertices.size());
               for (CurtainWall r : this.rings) {
                  StringBuilder sb = new StringBuilder("  ring gates:");
                  for (Point g : r.gates) {
                     sb.append(" ").append(this.topology.pt2node.get(g) == null ? -1 : this.topology.pt2node.get(g).links.size())
                        .append(this.topology.buildPath(g, end, this.topology.outer) != null ? "in" : "-")
                        .append(this.topology.buildPath(gate, g, this.topology.outer) != null ? "out" : "-");
                  }

                  System.err.println(sb);
               }
            }

            throw new BuildError("Unable to build a street!");
         }

         this.streets.add(street);
         this.topology.reuseLast(this.options.mergeDiscount);
         if (this.border.gates.contains(gate)) {
            // (S2: a middle moved in off the wall, above: out from it through the gate; where no way out runs so, out from
            // the site's middle through the gate, as every other town's.)
            Point[] dirs = movedFrom == null ? new Point[]{gate.norm(1000.0)}
               : new Point[]{gate.add(gate.subtract(this.center).norm(1000.0)), gate.norm(1000.0)};
            Polygon road = null;
            for (int k = 0; road == null && k < dirs.length; k++) {
               Point start = null;
               double dist = Double.POSITIVE_INFINITY;
               for (Point p : this.topology.node2pt.values()) {
                  double d = Point.distance(p, dirs[k]);
                  if (d < dist && this.topology.linked(p)) {
                     dist = d;
                     start = p;
                  }
               }

               road = start == null ? null : this.topology.buildPath(start, gate, this.topology.inner);
            }

            if (road != null) {
               this.roads.add(road);
            }
         }
      }

      this.tidyUpRoads();
      for (Polygon a : this.arteries) {
         Polygon smoothed = a.smoothVertexEq(3.0);
         for (int i = 1; i < a.size() - 1; i++) {
            // S2: bridges and river corners stay on the centre line.
            if (!this.riverVertices.contains(a.get(i))) {
               a.get(i).set(smoothed.get(i));
            }
         }
      }
   }

   private void tidyUpRoads() {
      List<Segment> segments = new ArrayList<>();
      for (List<Polygon> group : List.of(this.streets, this.roads)) {
         for (Polygon street : group) {
            Point v1 = street.get(0);
            for (int i = 1; i < street.size(); i++) {
               Point v0 = v1;
               v1 = street.get(i);
               // Segments along the plaza dropped.
               if (this.plaza != null && this.plaza.shape.containsPoint(v0) && this.plaza.shape.containsPoint(v1)) {
                  continue;
               }

               boolean exists = false;
               for (Segment seg : segments) {
                  if (seg.start == v0 && seg.end == v1) {
                     exists = true;
                     break;
                  }
               }

               if (!exists) {
                  segments.add(new Segment(v0, v1));
               }
            }
         }
      }

      this.arteries = new ArrayList<>();
      while (!segments.isEmpty()) {
         Segment seg = segments.remove(segments.size() - 1);
         boolean attached = false;
         for (Polygon a : this.arteries) {
            if (a.get(0) == seg.end) {
               a.add(0, seg.start);
               attached = true;
               break;
            } else if (a.last() == seg.start) {
               a.add(seg.end);
               attached = true;
               break;
            }
         }

         if (!attached) {
            this.arteries.add(Polygon.of(seg.start, seg.end));
         }
      }
   }

   private void optimizeJunctions() {
      List<Patch> toOptimize = new ArrayList<>(this.inner);
      if (this.citadel != null) {
         toOptimize.add(this.citadel);
      }

      List<Patch> wards2clean = new ArrayList<>();
      for (Patch w : toOptimize) {
         int index = 0;
         while (index < w.shape.size()) {
            Point v0 = w.shape.get(index);
            Point v1 = w.shape.get((index + 1) % w.shape.size());
            // S2: river corners stay on the river; only the tiny edge across it, where four cells meet at the river,
            // is merged to its middle (anything more could fold the thin cells along the banks).
            boolean r0 = this.riverVertices.contains(v0);
            boolean r1 = this.riverVertices.contains(v1);
            boolean merge = !r0 && !r1 ? Point.distance(v0, v1) < 8.0
               : r0 && r1 && Point.distance(v0, v1) < 3.0;
            if (v0 != v1 && merge) {
               for (Patch w1 : this.patchByVertex(v1)) {
                  if (w1 != w) {
                     w1.shape.set(w1.shape.indexOf(v1), v0);
                     wards2clean.add(w1);
                  }
               }

               v0.addEq(v1);
               v0.scaleEq(0.5);
               if (r1) {
                  this.mergeRiverVertex(v1, v0);
               }

               w.shape.remove(v1);
            }

            index++;
         }
      }

      // Repeated vertices removed.
      for (Patch w : wards2clean) {
         for (int i = 0; i < w.shape.size(); i++) {
            Point v = w.shape.get(i);
            int dup;
            while ((dup = indexOfFrom(w.shape, v, i + 1)) != -1) {
               w.shape.remove(dup);
            }
         }
      }

      // S2: a sliver collapsed to a line by the merges (next to a river) is gone.
      List<Patch> collapsed = new ArrayList<>();
      for (Patch w : this.patches) {
         if (w.shape.size() < 3) {
            collapsed.add(w);
         }
      }

      if (!collapsed.isEmpty()) {
         Set<Patch> gone = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
         gone.addAll(collapsed);
         this.patches.removeIf(gone::contains);
         this.inner.removeIf(gone::contains);
         for (List<Patch> ring : this.ringPatches) {
            ring.removeIf(gone::contains);
         }

         if (gone.contains(this.citadel) || gone.contains(this.plaza)) {
            throw new BuildError("Collapsed core patch");
         }
      }
   }

   /** S2: the river corner `from` merged into `into`, which takes over its river edges. */
   private void mergeRiverVertex(Point from, Point into) {
      this.riverVertices.remove(from);
      this.riverVertices.add(into);
      if (this.riverEdges == null) {
         return;
      }

      Set<Point> others = this.riverEdges.remove(from);
      if (others != null) {
         for (Point n : others) {
            Set<Point> back = this.riverEdges.get(n);
            if (back != null) {
               back.remove(from);
            }

            if (n != into) {
               this.riverEdges.computeIfAbsent(into, k -> new HashSet<>()).add(n);
               this.riverEdges.computeIfAbsent(n, k -> new HashSet<>()).add(into);
            }
         }
      }

      Set<Point> own = this.riverEdges.get(into);
      if (own != null) {
         own.remove(into);
      }
   }

   private static int indexOfFrom(List<Point> list, Point v, int from) {
      for (int i = from; i < list.size(); i++) {
         if (list.get(i) == v) {
            return i;
         }
      }

      return -1;
   }

   // ------------------------------------------------------------------ wards

   private void createWards() {
      // S2: water patches are water.
      for (Patch patch : this.patches) {
         if (patch.water) {
            patch.ward = new WaterWard(this, patch);
            this.waterbody.add(patch);
         }
      }

      List<Patch> unassigned = new ArrayList<>(this.inner);
      if (this.plaza != null) {
         this.plaza.ward = new Market(this, this.plaza);
         unassigned.remove(this.plaza);
      }

      // S2: the patch joined for the nobles' mansion is the nobles' ward (growMansion).
      if (this.mansion != null && this.mansion.ward == null && unassigned.contains(this.mansion)) {
         this.mansion.ward = WardType.PATRICIATE.create(this, this.mansion);
         unassigned.remove(this.mansion);
      }

      // Gate wards inside the city.
      for (Point gate : this.border.gates) {
         for (Patch patch : this.patchByVertex(gate)) {
            if (patch.withinCity && patch.ward == null && this.rnd.bool(this.wall == null ? 0.2 : 0.5)) {
               patch.ward = new GateWard(this, patch);
               unassigned.remove(patch);
            }
         }
      }

      List<WardType> wards = this.options.wardWeights != null ? this.wardList(unassigned.size()) : new ArrayList<>(WARDS);
      // (S2: a pillagers' site has no great church: its ward stood empty, its block lost to their buildings and tents,
      // Landmarks.pillagers. The list as long as before.)
      if (this.options.pillagerKinds != null) {
         wards.replaceAll(t -> t == WardType.CATHEDRAL ? WardType.CRAFTSMEN : t);
      }

      // Some shuffling.
      for (int i = 0; i < wards.size() / 10; i++) {
         int index = this.rnd.nextInt(0, wards.size() - 1);
         WardType tmp = wards.get(index);
         wards.set(index, wards.get(index + 1));
         wards.set(index + 1, tmp);
      }

      // The inner city's wards.
      while (!unassigned.isEmpty()) {
         WardType next = !wards.isEmpty() ? wards.remove(0) : WardType.SLUM;
         boolean wet = false;
         if (next == WardType.DOCKS) {
            // S2: docks only on the water; with none left, craftsmen.
            for (Patch patch : unassigned) {
               wet |= patch.ward == null && this.waterSides(patch) > 0;
            }
         }

         WardType type = next == WardType.DOCKS && !wet ? WardType.CRAFTSMEN : next;

         Patch bestPatch;
         if (!type.rated()) {
            do {
               bestPatch = this.rnd.pick(unassigned);
            } while (bestPatch.ward != null);
         } else {
            bestPatch = Rnd.min(unassigned, patch -> patch.ward == null ? type.rate(this, patch) : Double.POSITIVE_INFINITY);
         }

         bestPatch.ward = type.create(this, bestPatch);
         unassigned.remove(bestPatch);
      }

      // S2: the plain wards round the nobles' mansion's are the nobles' too (the 35th list's 1g.18, the user's screenshot
      // "mansions are not sitting in the middle and surrounded by rich, fancy,noble structures": its own ward was hardly
      // more than its grounds, the craftsmen's and the poor's houses all round it). The craftsmen's and the slums' wards
      // meeting it, at a side or a corner; the market, the great church, the castle and the other landmark wards stay as they are.
      if (this.mansion != null && this.mansion.ward != null && this.mansion.ward.type() == WardType.PATRICIATE) {
         Polygon m = this.mansion.shape;
         for (Patch patch : this.inner) {
            if (patch == this.mansion || patch.ward == null || patch.water
               || patch.ward.type() != WardType.CRAFTSMEN && patch.ward.type() != WardType.SLUM) {
               continue;
            }

            boolean beside = false;
            for (int i = 0; i < m.size() && !beside; i++) {
               beside = patch.shape.contains(m.get(i));
            }

            if (beside) {
               patch.ward = WardType.PATRICIATE.create(this, patch);
            }
         }
      }

      // Outskirts: gate wards outside the walls.
      if (this.wall != null) {
         for (Point gate : this.wall.gates) {
            if (!this.rnd.bool(1.0 / (this.nPatches - 5))) {
               for (Patch patch : this.patchByVertex(gate)) {
                  if (patch.ward == null) {
                     patch.withinCity = true;
                     patch.ward = new GateWard(this, patch);
                  }
               }
            }
         }
      }

      // The city's radius, and the countryside.
      this.cityRadius = 0.0;
      for (Patch patch : this.patches) {
         if (patch.withinCity) {
            for (Point v : patch.shape) {
               this.cityRadius = Math.max(this.cityRadius, v.length());
            }
         } else if (patch.ward == null) {
            patch.ward = this.rnd.bool(0.2) && patch.shape.compactness() >= 0.7 ? new Farm(this, patch) : new Ward(this, patch);
         }
      }
   }

   /** The landmark wards that go first (each placed by its rating), as in the original's list. */
   private static final List<WardType> FIRST = List.of(WardType.MERCHANT, WardType.CATHEDRAL, WardType.ADMINISTRATION, WardType.DOCKS,
      WardType.PATRICIATE, WardType.MILITARY);

   /**
    * S2: the recipe's ward mix for this many patches: each type's share of them (rounded, at least one if it has a
    * weight and there is room), the landmark wards first, the rest in a random order.
    */
   private List<WardType> wardList(int count) {
      Map<WardType, Double> weights = this.options.wardWeights;
      double total = 0.0;
      for (double w : weights.values()) {
         total += w;
      }

      List<WardType> first = new ArrayList<>();
      List<WardType> rest = new ArrayList<>();
      for (Map.Entry<WardType, Double> e : weights.entrySet()) {
         if (e.getKey() == WardType.DOCKS && this.waterbody.isEmpty() && this.rivers.isEmpty()) {
            continue;
         }

         int n = Math.max(e.getValue() > 0.0 ? 1 : 0, (int)Math.round(e.getValue() / total * count));
         for (int i = 0; i < n; i++) {
            (FIRST.contains(e.getKey()) ? first : rest).add(e.getKey());
         }
      }

      first.sort(Comparator.comparingInt(FIRST::indexOf));
      first.addAll(this.rnd.shuffle(rest));
      return first;
   }

   /** S2: how many sides of a patch face the sea, a lake or a river. */
   public int waterSides(Patch patch) {
      int wet = 0;
      for (int i = 0; i < patch.shape.size(); i++) {
         Point a = patch.shape.get(i);
         Point b = patch.shape.get((i + 1) % patch.shape.size());
         boolean water = this.riverEdge(a, b);
         for (Patch w : this.waterbody) {
            water |= w.shape.findEdge(b, a) != -1;
         }

         wet += water ? 1 : 0;
      }

      return wet;
   }

   /**
    * S2: whether the town lies on the sea: one of its water patches (a corner or its middle) on an ocean. A river's or a
    * lake's town is not (the user's picks of 2026-10-31: the harbour's offices, warehouses, cranes, ferry, lighthouse and
    * customs on the sea only).
    */
   public boolean onSea() {
      if (this.site == null) {
         return false;
      }

      for (Patch w : this.waterbody) {
         if (this.site.ocean(w.shape.centroid())) {
            return true;
         }

         for (Point q : w.shape) {
            if (this.site.ocean(q)) {
               return true;
            }
         }
      }

      return false;
   }

   /** S2: how many sides of a patch face open water: the sea or a lake (not a river). */
   public int openSides(Patch patch) {
      int open = 0;
      for (int i = 0; i < patch.shape.size(); i++) {
         Point a = patch.shape.get(i);
         Point b = patch.shape.get((i + 1) % patch.shape.size());
         boolean water = false;
         for (Patch w : this.waterbody) {
            water |= w.shape.findEdge(b, a) != -1;
         }

         open += water ? 1 : 0;
      }

      return open;
   }

   /** S2: the blocks and lots of the city's wards (site mode). */
   public com.settlements2.core.city.fabric.Fabric fabric;
   /** S2: how the buildings were squared (see Squaring). */
   public com.settlements2.core.city.fabric.Squaring squaring;
   /** S2: buildings moved off the water by the last check, and those it had to leave out. */
   public int buildingsMoved;
   public int buildingsDropped;

   /**
    * S2: the last check that nothing stands in the water. A building with any wet ground under it (or within the
    * shore margin) is moved - the shortest move that puts it on dry ground inside its patch without touching its
    * neighbours, towards the patch's middle first - or made smaller and moved; if nothing works it is left out.
    */
   private Map<Polygon, Polygon> keepBuildingsDry() {
      Map<Polygon, Polygon> replaced = new HashMap<>();
      this.buildingsMoved = 0;
      this.buildingsDropped = 0;
      for (Patch patch : this.patches) {
         if (patch.ward == null || patch.water || patch.ward.geometry.isEmpty()) {
            continue;
         }

         List<Polygon> kept = new ArrayList<>();
         List<Polygon> wet = new ArrayList<>();
         for (Polygon b : patch.ward.geometry) {
            (this.dryFootprint(b) ? kept : wet).add(b);
         }

         if (wet.isEmpty()) {
            continue;
         }

         Point middle = patch.shape.centroid();
         for (Polygon b : wet) {
            Polygon moved = this.moveToLand(b, patch, middle, kept);
            replaced.put(b, moved);
            if (moved != null) {
               kept.add(moved);
               this.buildingsMoved++;
            } else {
               this.buildingsDropped++;
            }
         }

         patch.ward.geometry = kept;
      }

      return replaced;
   }

   private boolean dryFootprint(Polygon b) {
      for (Point v : com.settlements2.core.city.Footprints.samples(b, 0.7, Ward.SHORE_MARGIN)) {
         if (this.site.water(v)) {
            return false;
         }
      }

      return true;
   }

   private Polygon moveToLand(Polygon b, Patch patch, Point middle, List<Polygon> kept) {
      Point c = b.center();
      double size = Math.sqrt(Math.abs(b.square()));
      double reach = Math.max(4.0, size * 1.5);
      // Directions: towards the patch's middle first, then all round.
      List<double[]> dirs = new ArrayList<>();
      double toMiddle = Math.atan2(middle.y - c.y, middle.x - c.x);
      for (int k = 0; k < 16; k++) {
         double a = toMiddle + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * Math.PI / 8.0;
         dirs.add(new double[]{Math.cos(a), Math.sin(a)});
      }

      for (double f : new double[]{1.0, 0.75, 0.5}) {
         Polygon base = f == 1.0 ? b : com.settlements2.core.city.Footprints.scaled(b, f);
         for (double d = 0.0; d <= reach; d += 0.5) {
            for (double[] dir : dirs) {
               Polygon cand = d == 0.0 ? base : com.settlements2.core.city.Footprints.moved(base, dir[0] * d, dir[1] * d);
               if (this.fits(cand, patch, kept)) {
                  return cand;
               }

               if (d == 0.0) {
                  break;
               }
            }
         }
      }

      return null;
   }

   private boolean fits(Polygon cand, Patch patch, List<Polygon> kept) {
      for (Point v : cand) {
         if (!com.settlements2.core.city.Footprints.inside(patch.shape, v.x, v.y)) {
            return false;
         }
      }

      if (!this.dryFootprint(cand)) {
         return false;
      }

      for (Polygon k : kept) {
         if (com.settlements2.core.city.Footprints.overlap(cand, k)) {
            return false;
         }
      }

      return true;
   }

   private void buildGeometry() {
      for (Patch patch : this.patches) {
         patch.ward.createGeometry();
      }
   }

   public Patch getNeighbour(Patch patch, Point v) {
      Point next = patch.shape.next(v);
      for (Patch p : this.patches) {
         if (p.shape.findEdge(next, v) != -1) {
            return p;
         }
      }

      return null;
   }

   public List<Patch> getNeighbours(Patch patch) {
      List<Patch> out = new ArrayList<>();
      for (Patch p : this.patches) {
         if (p != patch && p.shape.borders(patch.shape)) {
            out.add(p);
         }
      }

      return out;
   }

   /** In the city, and surrounded by city wards and water. */
   public boolean isEnclosed(Patch patch) {
      if (!patch.withinCity) {
         return false;
      }

      if (patch.withinWalls) {
         return true;
      }

      for (Patch p : this.getNeighbours(patch)) {
         if (!p.withinCity && !p.water) {
            return false;
         }
      }

      return true;
   }

   /** S2: every wall of the city, the outer one first, then the inner rings (innermost last). */
   /** S2: the city's buildings: every building of every ward (houses, landmarks, sheds, farmsteads, windmills). */
   public int buildingCount() {
      int n = 0;
      for (Patch patch : this.patches) {
         n += patch.ward == null ? 0 : patch.ward.geometry.size();
      }

      // S2: a market's stalls do not make the town big enough (1g.2: none of them counts; before, a market town's second row).
      n -= this.fabric == null ? 0 : this.fabric.extraStalls();
      // S2: nor do the stables and building sites set outside the walls.
      n -= this.fabric == null ? 0 : this.fabric.outsideWorks();
      // S2: and the houses given up to the bigger shop lots count as before (Fabric.bigShops: the town is no smaller).
      n += this.fabric == null ? 0 : this.fabric.joined;

      return n;
   }

   public List<CurtainWall> walls() {
      List<CurtainWall> out = new ArrayList<>();
      if (this.wall != null) {
         out.add(this.wall);
      }

      for (int k = this.rings.size() - 1; k >= 0; k--) {
         out.add(this.rings.get(k));
      }

      return out;
   }
}
