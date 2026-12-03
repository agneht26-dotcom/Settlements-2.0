/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything needed to build one settlement chunk by chunk (PLAN §3.3): its plan in blocks, the ground plan, the walls
 * and the streets' lamps and bridges, and an index of which lots touch each chunk. Worked out once from the plan and
 * the land; {@link #chunk} then lays out any chunk from it alone, so neighbouring chunks always agree.
 */
public final class BuildPlan {
   public final CityPlan plan;
   public final GroundPlan ground;
   public final WallLayout walls;
   /** The pillagers' spiked gatehouses on their palisades' gates (GateHouses). */
   public final List<GateHouses.House> gatehouses;
   public final StreetLayout streets;
   /** The palette's climate and wall stone (set by the mod; temperate by default). */
   public final Style style;
   /** Farm uses that the hot lands' big settlements grow less of (0t.25). */
   static final java.util.Set<String> FARM_USES = java.util.Set.of("field", "pasture", "orchard", "vineyard");
   /** The share of a big hot settlement's planned farm area that is built: the nearest farms, up to about half. */
   static final double FARM_SHARE = 0.5;
   private volatile double farCut = Double.NaN;
   /** The lots in a moat's way: not built (see {@link #moatPlots}). */
   public final java.util.Set<Integer> moatPlots;
   /** Each field's gates {x, z, facing, ...} where it is completely flat and fenced, or an empty array (ChunkLayout.fieldFence). */
   public final java.util.Map<CityPlan.Plot, double[]> fieldGates = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
   /** The sign posts by the main street crossings (towns and up: SignPosts). */
   public final List<SignPosts.Post> signs;
   /** The ships moored by the docks (Ships). */
   public final List<Ships.Ship> ships;
   /** The streams the plan's land missed (Streams.find, the user's "Keep streams open"): never filled in. */
   final java.util.Set<Long> streams;
   /**
    * The sea round the settlement (0k.22, barnacles): of each SEA_CELL-square cell over its land whose middle is an
    * ocean's water (TerrainSource.ocean: not a river's or a lake's), the key (BuildPlan.key of the cell) and the y of its
    * water's top block. Empty inland.
    */
   java.util.Map<Long, Integer> sea = java.util.Map.of();
   /** A steep market's tiers: each tier's plot to its market (MarketTiers), none elsewhere. */
   java.util.Map<Integer, MarketTiers.Market> marketTiers = java.util.Map.of();
   /**
    * The caves' mouths on the land outside the town's wall (Caves, LIST-40 1n.6, the user: "leave the area surrounding the
    * cave entrance empty(no fields or strucures) with hede around and no roads going over the cave entrance"): left as
    * they lie with a hedge round them (ChunkLayout.caveGround).
    */
   Caves caves = Caves.NONE;
   /** The sea's cells (BuildPlan.sea) are this many blocks square. */
   static final int SEA_CELL = 16;
   /** Each house's door, by plot, worked out once (by the first chunk that asks: Houses.door). */
   final java.util.concurrent.ConcurrentHashMap<Integer, Houses.Door> doors = new java.util.concurrent.ConcurrentHashMap<>();
   /** Each house's door landing, by plot (see ChunkLayout.landing), worked out once. */
   final java.util.concurrent.ConcurrentHashMap<Integer, int[]> landings = new java.util.concurrent.ConcurrentHashMap<>();
   /** The door path pass's blocks over the streets' verges, by plot (see DoorPaths), worked out once. */
   final java.util.concurrent.ConcurrentHashMap<Integer, List<long[]>> doorPaths = new java.util.concurrent.ConcurrentHashMap<>();
   /** The houses' backyards, by plot (see Yard), laid out once. */
   final java.util.concurrent.ConcurrentHashMap<Integer, Yard> yards = new java.util.concurrent.ConcurrentHashMap<>();
   /** The common ground's pieces (OC-1 to OC-4, `Commons`), worked out on the first ask. */
   private volatile List<Commons.Piece> commons;
   /** The castles (`Castles`), worked out on the first ask, and each one's rooms', keep's and well's blocks. */
   private volatile List<Castles> castles;
   final java.util.concurrent.ConcurrentHashMap<Long, List<ChunkWork.Block>> castleBlocks = new java.util.concurrent.ConcurrentHashMap<>();
   /** The great buildings' gardens, by plot (see Garden), laid out once. */
   final java.util.concurrent.ConcurrentHashMap<Integer, Garden> gardens = new java.util.concurrent.ConcurrentHashMap<>();
   /** The garden lots' gardens, by plot (see LotGarden, 1a.8), laid out once. */
   final java.util.concurrent.ConcurrentHashMap<Integer, LotGarden> lotGardens = new java.util.concurrent.ConcurrentHashMap<>();
   /** 1m.24: each croft lot's field beside it, by its plot's number (empty: none; ChunkLayout.croftField). */
   final java.util.concurrent.ConcurrentHashMap<Integer, java.util.Optional<com.settlements2.core.city.CityPlan.Plot>> crofts = new java.util.concurrent.ConcurrentHashMap<>();
   /** ChatGPT's landmarks, each built once (LandmarkLayout): every chunk it touches takes its part. */
   final java.util.concurrent.ConcurrentHashMap<Integer, LandmarkLayout.Built> landmarks = new java.util.concurrent.ConcurrentHashMap<>();
   /** The prebuilt landmarks' places (Prebuilt.place), worked out once per plot; empty where none fits. */
   final java.util.concurrent.ConcurrentHashMap<Integer, java.util.Optional<Prebuilt.Placed>> prebuilt = new java.util.concurrent.ConcurrentHashMap<>();
   /** Plot indices by chunk (key: chunkX << 32 ^ chunkZ). */
   private final Map<Long, int[]> plotsByChunk = new HashMap<>();
   private final int[] bounds;

   /**
    * The distance from the centre beyond which a farm is not built: in hot lands towns, cities and capitals farm about
    * half the land they planned (the user's 0t.25: "large desert settlements should have less farm lands"), the nearest
    * farms kept until half their area is reached and the farther ones left to the desert (a cut by distance alone kept
    * four fifths: the fields crowd round the walls); elsewhere no limit. Worked out once from the plan, so every chunk
    * agrees.
    */
   double farCut() {
      double cut = this.farCut;
      if (Double.isNaN(cut)) {
         cut = Double.POSITIVE_INFINITY;
         if (this.style != null && this.style.climate() == Style.Climate.HOT && Houses.PLINTH_TIERS.contains(this.plan.tier())) {
            java.util.List<double[]> farms = new java.util.ArrayList<>();
            double total = 0.0;
            for (CityPlan.Plot p : this.plan.plots()) {
               if (FARM_USES.contains(p.use())) {
                  double area = area(p.outline());
                  farms.add(new double[]{farDistance(p), area});
                  total += area;
               }
            }

            farms.sort(java.util.Comparator.comparingDouble(f -> f[0]));
            double kept = 0.0;
            for (double[] f : farms) {
               kept += f[1];
               if (kept >= total * FARM_SHARE) {
                  cut = f[0];
                  break;
               }
            }
         }

         this.farCut = cut;
      }

      return cut;
   }

   /** A ring's area (the shoelace formula). */
   private static double area(java.util.List<double[]> ring) {
      double a = 0.0;
      for (int i = 0; i < ring.size(); i++) {
         double[] p = ring.get(i);
         double[] q = ring.get((i + 1) % ring.size());
         a += p[0] * q[1] - q[0] * p[1];
      }

      return Math.abs(a) / 2.0;
   }

   private volatile java.util.Set<Integer> onRamps;

   /** 1o.18: per-thread switch for tests (on in the world): a house on a castle gate's path (its way and bends) is left a yard. */
   public static final ThreadLocal<Boolean> PATH_CLEAR = ThreadLocal.withInitial(() -> true);
   /** 1o.18: how far either side of the castle gate's path no house stands (blocks). */
   public static final double PATH_HALF = 2.5;

   /** Whether (x, z) is within PATH_HALF of a castle gate's way out (outside the gate) or a bend on from its end to a street. */
   boolean onGatePath(double x, double z) {
      for (GroundPlan.Way w : this.ground.ways()) {
         if (w.inside()) {
            continue;
         }

         double[] a = {w.gx(), w.gz()};
         double[] b = {w.gx() + w.ox() * w.length(), w.gz() + w.oz() * w.length()};
         if (Shapes.segment(x, z, a, b) < PATH_HALF) {
            return true;
         }

         for (double[] bend : this.ground.bends()) {
            if (Fast.hypot(bend[0] - b[0], bend[1] - b[1]) < 3.0 && Shapes.segment(x, z, new double[]{bend[0], bend[1]}, new double[]{bend[2], bend[3]}) < PATH_HALF) {
               return true;
            }
         }
      }

      return false;
   }

   /** Blocks a castle's way may run into a template landmark's square along its edge and leave it built (onRamp). */
   public static final double RAMP_EDGE = 3.0;

   /**
    * Whether house lot `p`'s building would stand on a castle's ramp or the way up to it, or within a block and a half of
    * it (the user's screenshots of 2026-10-16, "structures right in front of gate ramp": a house at the foot of the stair
    * up a castle's wall; `Squaring` keeps only the first 32 blocks of the way clear, and the way can run longer): such a
    * lot is left a yard. A landmark's lot too where the way crosses its footprint (CastleWayTest, 2026-10-31: a tavern on
    * a hilltop city castle's grand stair, 57 blocks out from the gate). Worked out once from the plan, so every chunk
    * agrees.
    */
   boolean onRamp(int p) {
      java.util.Set<Integer> s = this.onRamps;
      if (s == null) {
         s = new java.util.HashSet<>();
         for (int i = 0; i < this.plan.plots().size(); i++) {
            CityPlan.Plot plot = this.plan.plots().get(i);
            boolean landmark = !Houses.builds(plot) && plot.footprint() != null && (LandmarkBuilder.builds(plot) || Prebuilt.has(plot.landmark()));
            if (!Houses.builds(plot) && !landmark) {
               continue;
            }

            double[] box = Shapes.box(plot.footprint());
            boolean hit = false;
            for (int x = (int)Math.floor(box[0]) - 2; x <= (int)Math.ceil(box[2]) + 1 && !hit; x++) {
               for (int z = (int)Math.floor(box[1]) - 2; z <= (int)Math.ceil(box[3]) + 1 && !hit; z++) {
                  // (A template landmark only where the way runs farther into its square than RAMP_EDGE: its template is
                  // set on its own ground, which the way's cells are not (LandmarkSite), so a way along its edge leaves
                  // it room; a capital's inn with a castle's ramp two blocks into its side stood unbuilt, 2026-11-03.)
                  hit = this.ground.ramp(x + 0.5, z + 0.5)
                     && (Shapes.inside(plot.footprint(), x + 0.5, z + 0.5) && (!Prebuilt.has(plot.landmark()) || Shapes.edge(x + 0.5, z + 0.5, plot.footprint()) > RAMP_EDGE)
                     || !landmark && Shapes.edge(x + 0.5, z + 0.5, plot.footprint()) <= 1.5)
                     // (1o.18: and the whole way out of the gate and its bends on to the town's streets, a house on the paved path
                     // between the castle's gate and the town's paths.)
                     || PATH_CLEAR.get() && !landmark && Shapes.inside(plot.footprint(), x + 0.5, z + 0.5) && this.onGatePath(x + 0.5, z + 0.5);
               }
            }

            if (hit) {
               s.add(i);
            }
         }

         this.onRamps = s;
      }

      return s.contains(p);
   }

   /** A farm lot's distance from the settlement's centre (its outline's middle). */
   double farDistance(CityPlan.Plot p) {
      double[] box = Shapes.box(p.outline());
      return Fast.hypot((box[0] + box[2]) / 2.0 - this.plan.centreX(), (box[1] + box[3]) / 2.0 - this.plan.centreZ());
   }

   private BuildPlan(CityPlan plan, GroundPlan ground, WallLayout walls, StreetLayout streets, Style style, java.util.Set<Integer> moatPlots,
      List<SignPosts.Post> signs, java.util.Set<Long> streams, List<Ships.Ship> ships) {
      this.streams = streams;
      this.ships = ships;
      this.moatPlots = moatPlots;
      this.signs = signs;
      this.plan = plan;
      this.ground = ground;
      this.walls = walls;
      this.gatehouses = GateHouses.of(plan);
      this.streets = streets;
      this.style = style;
      int[] bounds = ground.bounds();
      // (Grown over the ships: a cove's lie out at sea, past its land.)
      for (Ships.Ship s : ships) {
         bounds[0] = Math.min(bounds[0], s.x());
         bounds[1] = Math.min(bounds[1], s.z());
         bounds[2] = Math.max(bounds[2], s.x() + s.w() - 1);
         bounds[3] = Math.max(bounds[3], s.z() + s.d() - 1);
      }
      this.bounds = bounds;
      Map<Long, List<Integer>> lists = new HashMap<>();
      for (int p = 0; p < plan.plots().size(); p++) {
         double[] b = Shapes.box(plan.plots().get(p).outline());
         for (int cx = Math.floorDiv((int)Math.floor(b[0]), 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
            for (int cz = Math.floorDiv((int)Math.floor(b[1]), 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
               lists.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(p);
            }
         }
      }

      for (var e : lists.entrySet()) {
         this.plotsByChunk.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
      }
   }

   public static BuildPlan of(CityPlan plan, TerrainSource terrain) {
      return of(plan, terrain, null);
   }

   /** The same; `moatTown`: the atlas's word on a moat (Atlas.Site.moat; see WallLayout.of), or null for the land's. */
   public static BuildPlan of(CityPlan plan, TerrainSource terrain, Boolean moatTown) {
      return of(plan, terrain, moatTown, null);
   }

   /** As of(plan, terrain, moatTown), its ships kept on the settlement's own land, `owns` (its atlas territory; null: anywhere). */
   public static BuildPlan of(CityPlan plan, TerrainSource terrain, Boolean moatTown, com.settlements2.core.city.Territory owns) {
      // (The tests build the same plans again and again: PlanCache, never in the game.)
      if (PlanCache.made(plan) && PlanCache.made(terrain)) {
         Object o = owns == null ? null : List.of(owns.x(), owns.z(), owns.reach(), owns.others() == null ? 0 : owns.others().size());
         List<Object> key = PlanCache.key("build", PlanCache.id(plan), PlanCache.id(terrain), String.valueOf(moatTown), String.valueOf(o));
         if (owns == null || owns.others() == null || owns.others().isEmpty()) {
            return PlanCache.get("build", key, () -> make(plan, terrain, moatTown, owns));
         }
      }

      return make(plan, terrain, moatTown, owns);
   }

   private static BuildPlan make(CityPlan plan, TerrainSource terrain, Boolean moatTown, com.settlements2.core.city.Territory owns) {
      // The roads come in at the outer gates' fronts; streets crossing the same water side by side share one bridge.
      // (The water along the lines read block by block once: Streams.cached.)
      terrain = Streams.cached(terrain);
      plan = frontRoads(plan);
      // (1m.71: and no lot in a gate road's way.)
      plan = clearGateRoads(plan);
      plan = StreetLayout.shareCrossings(plan, terrain);
      // The streams the plan's land missed are kept open: the houses on them left out (Streams).
      java.util.Set<Long> streams = Streams.find(plan, terrain);
      plan = offStreams(plan, streams);
      // LIST-40 1n.6: the caves' mouths outside the town's wall found (Caves), the houses on them left out and the roads
      // and lanes out there taken round them.
      Caves caves = Caves.find(plan, terrain);
      plan = caves.off(plan);
      boolean bed = Boolean.TRUE.equals(moatTown);
      GroundPlan ground = GroundPlan.of(plan, terrain, bed);
      // Parts of the town across water from the rest are joined by a street, which gets a bridge.
      List<List<double[]>> links = Links.find(ground, terrain);
      if (!links.isEmpty()) {
         plan = StreetLayout.shareCrossings(plan.withStreets(links), terrain);
         ground = GroundPlan.of(plan, terrain, bed);
      }

      // A steep market between great buildings too far apart in height for one level, in tiers joined by flights (the
      // user's pick of 2026-11-29, "Let the market step", MarketTiers); the ground levelled again with them.
      MarketTiers tiers = MarketTiers.split(plan, ground);
      java.util.Set<Integer> upperTiers = new java.util.HashSet<>();
      if (tiers != null) {
         plan = tiers.plan;
         ground = GroundPlan.of(plan, terrain, bed, tiers.held);
         for (MarketTiers.Market m : new java.util.HashSet<>(tiers.byPlot.values())) {
            for (int k = 1; k < m.tiers.length; k++) {
               upperTiers.add(m.tiers[k]);
            }
         }
      }

      // The stairs up onto the walls are laid out with them; the buildings in their way are cut back.
      WallLayout walls = WallLayout.of(plan, ground, terrain, moatTown);
      plan = WallStairs.clear(plan, walls.flights);
      plan = clearTowers(plan, walls);
      // The walls give way to the raised bridges, a tower each side (BR-12).
      StreetLayout streets = StreetLayout.of(plan, ground, terrain);
      walls.clearBridges(streets.bridges, ground, terrain, "town".equals(plan.tier()) || "city".equals(plan.tier()) || "capital".equals(plan.tier()));
      // The ships by the docks (1a.5).
      List<Ships.Ship> ships = Ships.plan(plan, walls, streets, terrain, ground.bounds(), owns);
      BuildPlan built = new BuildPlan(plan, ground, walls, streets, Style.DEFAULT, moatPlots(plan, walls), SignPosts.of(plan, ground, upperTiers), streams, ships);
      built.sea = sea(terrain, built.bounds);
      built.marketTiers = tiers == null ? java.util.Map.of() : tiers.byPlot;
      built.caves = caves;
      return built;
   }

   /** The sea round the land in bounds (minX, minZ, maxX, maxZ), a cell's width more each way (BuildPlan.sea). */
   private static java.util.Map<Long, Integer> sea(TerrainSource terrain, int[] bounds) {
      java.util.Map<Long, Integer> out = new HashMap<>();
      for (int i = Math.floorDiv(bounds[0], SEA_CELL) - 1; i <= Math.floorDiv(bounds[2], SEA_CELL) + 1; i++) {
         for (int j = Math.floorDiv(bounds[1], SEA_CELL) - 1; j <= Math.floorDiv(bounds[3], SEA_CELL) + 1; j++) {
            double x = i * SEA_CELL + SEA_CELL / 2.0;
            double z = j * SEA_CELL + SEA_CELL / 2.0;
            if (terrain.ocean(x, z) && terrain.water(x, z)) {
               double top = terrain.waterSurface(x, z);
               if (!Double.isNaN(top)) {
                  out.put(key(i, j), (int)Math.round(top));
               }
            }
         }
      }

      return out;
   }

   /**
    * The y of the sea's top water block at block x, z (BuildPlan.sea: its cell's, or the nearest sea cell's round it, a
    * cell either way), or Integer.MIN_VALUE where there is no sea.
    */
   public int seaTop(int x, int z) {
      if (this.sea.isEmpty()) {
         return Integer.MIN_VALUE;
      }

      int ci = Math.floorDiv(x, SEA_CELL);
      int cj = Math.floorDiv(z, SEA_CELL);
      Integer here = this.sea.get(key(ci, cj));
      if (here != null) {
         return here;
      }

      int best = Integer.MIN_VALUE;
      double near = Double.MAX_VALUE;
      for (int i = ci - 1; i <= ci + 1; i++) {
         for (int j = cj - 1; j <= cj + 1; j++) {
            Integer y = this.sea.get(key(i, j));
            double d = Fast.hypot(i * SEA_CELL + SEA_CELL / 2.0 - x, j * SEA_CELL + SEA_CELL / 2.0 - z);
            if (y != null && d < near) {
               near = d;
               best = y;
            }
         }
      }

      return best;
   }

   /**
    * The houses standing on a stream the plan's land missed left out, their lots kept as yards round the water (the
    * user's "Keep streams open", 2026-11-02). A landmark keeps its place (its lot held for it, 0w.56), the stream filled
    * under its foundation only; any other building (a pier, a dock, stilts) is built in its water as planned.
    */
   static CityPlan offStreams(CityPlan plan, java.util.Set<Long> streams) {
      if (streams.isEmpty()) {
         return plan;
      }

      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      boolean changed = false;
      for (int p = 0; p < plots.size(); p++) {
         CityPlan.Plot plot = plots.get(p);
         List<double[]> footprint = plot.footprint();
         // (Houses only: a cove's pier, a dock or a shack on stilts stands in its water on purpose.)
         if (!Houses.builds(plot)) {
            continue;
         }

         double[] box = Shapes.box(footprint);
         boolean wet = false;
         for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]) && !wet; x++) {
            for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]) && !wet; z++) {
               wet = streams.contains(Streams.key(x, z)) && Shapes.inside(footprint, x + 0.5, z + 0.5);
            }
         }

         if (wet) {
            plots.set(p, new CityPlan.Plot(plot.use(), plot.landmark(), plot.crop(), plot.storeys(), plot.ward(), plot.outline(), plot.front(), plot.faces(),
               null, plot.sheds()));
            changed = true;
         }
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /** Blocks kept clear round every stone tower's shell, as the planner keeps them round its own (Squaring.WALL_GAP). */
   static final double TOWER_GAP = 2.0;

   /**
    * Buildings cut back from the towers the wall layout adds (user, 2026-10-14: a house pressed against a gate tower, its
    * roof over the gate's court): the gatehouses' towers, the towers at cut wall ends, the docks' and barbicans' stand
    * where the planner did not know of them. A footprint reaching within TOWER_GAP of a tower's shell keeps its biggest
    * part beyond the tower's reach along one of the axes (at least half of it and 6 wide); else it is left out (the lot
    * stays a yard); a landmark's is cut however small, or kept.
    */
   static CityPlan clearTowers(CityPlan plan, WallLayout walls) {
      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      boolean changed = false;
      for (int p = 0; p < plots.size(); p++) {
         CityPlan.Plot plot = plots.get(p);
         List<double[]> footprint = plot.footprint();
         if (footprint == null || footprint.size() < 3) {
            continue;
         }

         double[] box = Shapes.box(footprint);
         for (WallLayout.Tower t : walls.towers) {
            double reach = t.radius() + TOWER_GAP;
            if (t.kind() != WallLayout.Kind.STONE || t.x() + reach < box[0] || t.x() - reach > box[2] || t.z() + reach < box[1] || t.z() - reach > box[3]) {
               continue;
            }

            boolean near = Shapes.inside(footprint, t.x(), t.z()) || Shapes.edge(t.x(), t.z(), footprint) < reach;
            if (!near) {
               continue;
            }

            double whole = WallStairs.area(footprint);
            List<double[]> best = null;
            double bestArea = 0.0;
            double[][] cuts = {{-1.0, 0.0, -(t.x() - reach)}, {1.0, 0.0, t.x() + reach}, {0.0, -1.0, -(t.z() - reach)}, {0.0, 1.0, t.z() + reach}};
            for (double[] c : cuts) {
               List<double[]> part = WallStairs.clip(footprint, c[0], c[1], c[2]);
               double a = part.size() < 3 ? 0.0 : WallStairs.area(part);
               boolean enough = plot.landmark() != null ? a > 0.0 : a >= whole * 0.5 && WallStairs.width(part) >= 6.0;
               if (enough && a > bestArea) {
                  best = part;
                  bestArea = a;
               }
            }

            footprint = best != null ? best : plot.landmark() != null ? footprint : null;
            changed = true;
            if (footprint == null) {
               break;
            }

            box = Shapes.box(footprint);
         }

         if (footprint != plot.footprint()) {
            plots.set(p, new CityPlan.Plot(plot.use(), plot.landmark(), plot.crop(), plot.storeys(), plot.ward(), plot.outline(), plot.front(), plot.faces(),
               footprint, plot.sheds()));
         }
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /**
    * A city's or capital's moat runs round its outer wall and its barbicans (`ChunkLayout.moat`): the lots outside the
    * wall within the moat's band or by a barbican's court (fields excepted) are not built: they stay in the ground plan
    * (taking them out of it moved other houses off their streets' level) but are laid as grass, and the moat runs
    * through them. Suburbs pressed against the wall broke the moat into pieces.
    */
   static java.util.Set<Integer> moatPlots(CityPlan plan, WallLayout walls) {
      java.util.Set<Integer> dropped = new java.util.HashSet<>();
      gateFronts(plan, walls, dropped);
      if (!walls.moat) {
         return dropped;
      }

      CityPlan.Wall wall = null;
      for (CityPlan.Wall w : plan.walls()) {
         if ("outer".equals(w.kind()) && w.line().size() >= 3) {
            wall = w;
         }
      }

      if (wall == null) {
         return dropped;
      }

      List<double[]> outer = wall.line();
      double band = WallLayout.profile("outer", plan.tier()).thickness() / 2.0 + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 1.5;
      double[] size = WallLayout.barbicanSize(plan.tier());
      List<double[][]> courts = new ArrayList<>();
      for (double[] g : wall.gates()) {
         double[] u = WallLayout.tangent(outer, g);
         if (WallLayout.barbicanGate(plan.tier(), wall, u[0], u[1])) {
            double nx = -u[1];
            double nz = u[0];
            double sign = Shapes.inside(outer, g[0] + nx * 3.0, g[1] + nz * 3.0) ? -1.0 : 1.0;
            courts.add(new double[][]{g, u, {nx * sign, nz * sign}});
         }
      }

      for (int i = 0; i < plan.plots().size(); i++) {
         CityPlan.Plot p = plan.plots().get(i);
         boolean drop = false;
         if (!GroundPlan.farmland(p.use())) {
            for (double[] v : p.outline()) {
               if (Shapes.inside(outer, v[0], v[1])) {
                  continue;
               }

               drop |= Shapes.edge(v[0], v[1], outer) < band;
               // (And by the castle's wall where it joins the moat, on its outer side, outside the castle.)
               for (WallLayout.Piece k : walls.moatPieces) {
                  if (walls.isOuter(k) || insideCastle(plan, v[0], v[1])) {
                     continue;
                  }

                  double dx = k.bx() - k.ax();
                  double dz = k.bz() - k.az();
                  double len2 = dx * dx + dz * dz;
                  double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((v[0] - k.ax()) * dx + (v[1] - k.az()) * dz) / len2));
                  double sx = k.ax() + dx * t;
                  double sz = k.az() + dz * t;
                  drop |= (v[0] - sx) * k.ox() + (v[1] - sz) * k.oz() >= -0.5 && Fast.hypot(v[0] - sx, v[1] - sz) < k.half() + ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 1.5;
               }
               for (double[][] k : courts) {
                  double rx = v[0] - k[0][0];
                  double rz = v[1] - k[0][1];
                  double along = Math.abs(rx * k[1][0] + rz * k[1][1]);
                  double out = rx * k[2][0] + rz * k[2][1];
                  drop |= along <= size[1] + band && out >= -1.0 && out <= size[0] + band;
               }
            }
         }

         if (drop) {
            dropped.add(i);
         }
      }

      return dropped;
   }

   /**
    * Whether a block column is the castle's ground (the 26th list's 0x.14, "no mob spawning like sheeps or cows inside the
    * castle"; the user's answer: no animals inside the walls or on the castle green): inside a castle's wall, or on its
    * ward's land round it (the green). The mod keeps the game's own animals from spawning there (`S2Events`); the
    * castle's horses in their stalls are the settlement's own and stay.
    */
   public boolean castleLand(int x, int z) {
      if (x < this.bounds[0] || z < this.bounds[1] || x > this.bounds[2] || z > this.bounds[3]) {
         return false;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      if (insideCastle(this.plan, px, pz)) {
         return true;
      }

      // (A castle template's blocks out past its wall, its gate's apron and bridge: the castle's too, P10c.)
      for (Castles c : this.castles()) {
         if (c.template != null && c.owns(x, z)) {
            return true;
         }
      }

      for (CityPlan.Ward w : this.plan.wards()) {
         if ("castle".equals(w.type()) && w.outline().size() >= 3 && Shapes.inside(w.outline(), px, pz)) {
            return true;
         }
      }

      return false;
   }

   /** Whether a point is inside a castle's wall. */
   static boolean insideCastle(CityPlan plan, double x, double z) {
      for (CityPlan.Wall w : plan.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3 && Shapes.inside(w.line(), x, z)) {
            return true;
         }
      }

      return false;
   }

   /** How far out in front of an outer gate the way is kept clear of lots, and how wide past the gate's sides. */
   static final double GATE_FRONT = 20.0;
   static final double GATE_FRONT_SIDE = 5.0;

   /**
    * No building in front of an outer gate (user, 2026-10-14: "no structure should be in front of the outer gates", and
    * again at 16:00: "i still see some structures generating right in front of a outer gate"): the lots reaching into
    * the strip before it (as wide as the gate's opening and GATE_FRONT_SIDE more each side, GATE_FRONT out, from a
    * barbican's front gate where there is one) are left unbuilt, as the moat's are. The strip is tested block by block
    * against each lot's outline (a lot only with a corner in it was dropped: a big lot across the strip stayed).
    */
   static void gateFronts(CityPlan plan, WallLayout walls, java.util.Set<Integer> dropped) {
      for (CityPlan.Wall wall : plan.walls()) {
         if (!"outer".equals(wall.kind()) || wall.line().size() < 3) {
            continue;
         }

         List<double[]> line = wall.line();
         for (double[] g : wall.gates()) {
            double[] u = WallLayout.tangent(line, g);
            double nx = -u[1];
            double nz = u[0];
            double sign = Shapes.inside(line, g[0] + nx * 3.0, g[1] + nz * 3.0) ? -1.0 : 1.0;
            nx *= sign;
            nz *= sign;
            // (Past a barbican: its court and its front gate stand out before the gate.)
            double reach = GATE_FRONT;
            for (WallLayout.Barbican b : walls.barbicans) {
               if (Fast.hypot(b.x() - g[0], b.z() - g[1]) < 6.0) {
                  reach = Math.max(reach, b.to() + GATE_FRONT);
               }
            }

            double wide = 4.0 + GATE_FRONT_SIDE;
            for (int i = 0; i < plan.plots().size(); i++) {
               CityPlan.Plot p = plan.plots().get(i);
               if (GroundPlan.farmland(p.use()) || p.landmark() != null || dropped.contains(i)) {
                  continue; // (fields, and the town's landmarks: a market may reach out to a gate)
               }

               double[] box = Shapes.box(p.outline());
               double far = reach + wide + 2.0;
               if (box[2] < g[0] - far || box[0] > g[0] + far || box[3] < g[1] - far || box[1] > g[1] + far) {
                  continue;
               }

               boolean in = false;
               for (double out = 0.5; out <= reach && !in; out += 1.0) {
                  for (double side = -wide; side <= wide && !in; side += 1.0) {
                     double px = g[0] + nx * out + u[0] * side;
                     double pz = g[1] + nz * out + u[1] * side;
                     in = !Shapes.inside(line, px, pz) && Shapes.inside(p.outline(), px, pz);
                  }
               }

               if (in) {
                  dropped.add(i);
               }
            }
         }
      }
   }

   /** A road starts out straight from an outer gate's front for this many blocks (with TO_TIP off; on, frontRun). */
   static final double FRONT = 14.0;
   /**
    * LIST-40 1n.9 (the user, 2026-11-26: "roads connecting to wall gates should connect at the tip or the wall pathway, not
    * onto the wall(right now its not even respecting the pathway coming from the wall gate"; the drawn reference's "Fixed",
    * docs/picks/list40-answers-2026-11-26.json, "Yes, as drawn"): a road runs straight out of its gate the whole length of
    * the gate's level path (GroundPlan's gate pad: a town's apron, a city's or a capital's barbican court and its apron,
    * and the least ease past them), and IN_LINE more in its line, before it turns. FRONT's 14 blocks ended halfway along a
    * town's 29-block path and inside a barbican's 46-block court: the road turned there, along the wall's face and into
    * the court's walls and towers, the path's tip left on its own. Per-thread switch for the tests (off: FRONT, as before).
    */
   public static final ThreadLocal<Boolean> TO_TIP = ThreadLocal.withInitial(() -> true);
   /** 1n.9: how far past the tip of a gate's path the road runs on in its line before it turns. */
   static final double IN_LINE = 6.0;
   /**
    * 1n.9: the one landmark a straight start out of a gate does not go round (a gate ward's well, which stood in the
    * gate's line in 4 of 16 cities and capitals, and in every way back to the planned road in 6 more): left out, its lot a
    * yard (clearGateRoads).
    */
   static final String GIVES_WAY = "well";

   /** 1n.9: how far a road from the gate at g of wall w (u its tangent there) runs straight out (TO_TIP off: FRONT). */
   static double frontRun(String tier, CityPlan.Wall w, double[] u) {
      if (!TO_TIP.get()) {
         return FRONT;
      }

      boolean outer = "outer".equals(w.kind());
      boolean barbican = outer && WallLayout.barbicanGate(tier, w, u[0], u[1]);
      return Math.max(FRONT, GroundPlan.gatePad(tier, outer, barbican, 0.0)[3] + IN_LINE);
   }
   /** How far along the planned road its point to go back onto past the gate's front is looked for. */
   static final double REJOIN = 60.0;
   /** Each block farther along the planned road weighs this much against the way back onto it. */
   static final double REJOIN_ON = 0.25;

   /**
    * The plan with every road that leaves an outer gate (or a palisade's) running straight out from the gate's front
    * for FRONT blocks before it turns (user, 2026-10-14: "the paths should connect to the front of the outer gates not
    * the side": a road leaving along the wall met its gate from the side), then straight back onto the planned road
    * (1m.71, the user's screenshot of 2026-11-20, "road connecting to wall gates are broken and obstructed by
    * structures", and their pick "A: Rejoin the road": it went on straight to the planned road's next point past FRONT,
    * up to ~6 blocks beside the road the gate ward's houses were laid along, through them): to its point nearest the
    * front (REJOIN_ON a block on along it), FRONT or more from the gate and not back toward the wall.
    */
   public static CityPlan frontRoads(CityPlan plan) {
      List<List<double[]>> roads = new ArrayList<>();
      boolean changed = false;
      for (List<double[]> road : plan.roads()) {
         List<double[]> out = road;
         for (CityPlan.Wall w : plan.walls()) {
            if (!"outer".equals(w.kind()) && !"palisade".equals(w.kind()) || w.line().size() < 3 || out.size() < 2) {
               continue;
            }

            for (double[] g : w.gates()) {
               for (int end = 0; end < 2; end++) {
                  double[] e = end == 0 ? out.get(0) : out.get(out.size() - 1);
                  if (Fast.hypot(e[0] - g[0], e[1] - g[1]) > 10.0) {
                     continue;
                  }

                  double[] u = WallLayout.tangent(w.line(), g);
                  double nx = u[1];
                  double nz = -u[0];
                  if (Shapes.inside(w.line(), g[0] + nx * 4.0, g[1] + nz * 4.0)) {
                     nx = -nx;
                     nz = -nz;
                  }

                  // The gate, straight out from it, then the road on from the first of its points beyond that.
                  List<double[]> rest = new ArrayList<>(out);
                  if (end == 1) {
                     java.util.Collections.reverse(rest);
                  }

                  // (1n.9: out to its path's tip and back onto the planned road clear of every landmark's lot; failing that, as
                  // before, FRONT out.)
                  List<double[]> fresh = null;
                  double tip = frontRun(plan.tier(), w, u);
                  if (tip > FRONT) {
                     fresh = fronted(plan, rest, g, nx, nz, tip, true);
                  }

                  if (fresh == null) {
                     fresh = fronted(plan, rest, g, nx, nz, FRONT, false);
                  }

                  if (fresh.size() >= 2) {
                     out = fresh;
                     changed = true;
                  }
               }
            }
         }

         roads.add(out);
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(), roads,
         plan.bridges(), plan.wards(), plan.quarters(), plan.plots(), plan.lanes(), plan.squares(), plan.trees());
   }

   /**
    * A road from the gate at g (rest: the planned road from it) run `run` straight out along (nx, nz), then back onto
    * the planned road at its point nearest the run's end (REJOIN_ON a block on along it), `run` or more from the gate
    * and not back toward the wall (1n.9, `tip`: anywhere past the path's tip, IN_LINE short of the run's end; the
    * planned road's end failing that, where Settlements 2.0: Roads joins it; null where every way back crosses a
    * landmark's lot, GroundPlan.ROAD_CLEAR either side).
    */
   private static List<double[]> fronted(CityPlan plan, List<double[]> rest, double[] g, double nx, double nz, double run, boolean tip) {
      double[] front = {g[0] + nx * run, g[1] + nz * run};
      double[] cum = GateRoads.cumulative(rest);
      double length = cum[cum.length - 1];
      double back = tip ? -IN_LINE : 0.0;
      List<double[]> ways = new ArrayList<>();
      for (double s = 0.0; s <= Math.min(run - FRONT + REJOIN, length); s += 1.0) {
         double[] q = GateRoads.at(rest, cum, s);
         if (Fast.hypot(q[0] - g[0], q[1] - g[1]) < run || (q[0] - front[0]) * nx + (q[1] - front[1]) * nz < back) {
            continue;
         }

         ways.add(new double[]{Fast.hypot(q[0] - front[0], q[1] - front[1]) + REJOIN_ON * s, s});
      }

      ways.sort(java.util.Comparator.comparingDouble(v -> v[0]));
      if (tip) {
         // The landmarks' lots near the gate, which the way out and back must keep off (a gate ward's well, often
         // standing in the gate's line, gives way: clearGateRoads).
         List<List<double[]>> keep = new ArrayList<>();
         double far = run + REJOIN + length;
         for (CityPlan.Plot p : plan.plots()) {
            if (p.landmark() != null && !p.landmark().isEmpty() && !GIVES_WAY.equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3
               && Fast.hypot(Shapes.centre(p.outline())[0] - g[0], Shapes.centre(p.outline())[1] - g[1]) < far) {
               keep.add(p.outline());
            }
         }

         ways.add(new double[]{Double.MAX_VALUE, length});

         for (double[] v : ways) {
            double[] q = GateRoads.at(rest, cum, v[1]);
            if (!crosses(keep, g, front) && !crosses(keep, front, q)) {
               List<double[]> fresh = new ArrayList<>();
               fresh.add(new double[]{g[0], g[1]});
               fresh.add(front);
               if (v[1] < length) {
                  fresh.addAll(GateRoads.cut(rest, cum, v[1], length));
               } else {
                  fresh.add(rest.get(rest.size() - 1));
               }

               return fresh;
            }
         }

         return null;
      }

      List<double[]> fresh = new ArrayList<>();
      fresh.add(new double[]{g[0], g[1]});
      fresh.add(front);
      if (!ways.isEmpty() && ways.get(0)[1] < length) {
         fresh.addAll(GateRoads.cut(rest, cum, ways.get(0)[1], length));
      } else {
         for (double[] q : rest) {
            if ((q[0] - g[0]) * nx + (q[1] - g[1]) * nz > run + 2.0 || Fast.hypot(q[0] - g[0], q[1] - g[1]) > run * 2.0) {
               fresh.add(q);
            }
         }
      }

      return fresh;
   }

   /** Whether the way from a to b comes within GroundPlan.ROAD_CLEAR of (or into) any of the rings. */
   private static boolean crosses(List<List<double[]>> rings, double[] a, double[] b) {
      double length = Fast.hypot(b[0] - a[0], b[1] - a[1]);
      for (List<double[]> ring : rings) {
         for (double t = 0.0; t <= length; t += 1.0) {
            double x = a[0] + (b[0] - a[0]) * (length == 0.0 ? 0.0 : t / length);
            double z = a[1] + (b[1] - a[1]) * (length == 0.0 ? 0.0 : t / length);
            if (Shapes.inside(ring, x, z) || Shapes.edge(x, z, ring) < GroundPlan.ROAD_CLEAR) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * 1m.71 (the user's pick "A: Rejoin the road": "the few lots still in its way left as grass"): the lots outside the
    * walls (fields, pastures and vineyards aside, which keep off the roads themselves; a woodlot's or an orchard's trees
    * stood on one) reaching into a gate road's band, GroundPlan.ROAD_CLEAR either side of its first GateRoads.END
    * blocks, are cut back to its edge (the biggest piece left, the lot's number kept); a building reaching within
    * ROAD_KEEP of the band is left out, its lot a yard. A landmark's building is never moved: a landmark whose building
    * reaches the band keeps its lot whole. (The roads pave no lot, BuildPlan.roadGround: a lot in the band broke it.)
    */
   static CityPlan clearGateRoads(CityPlan plan) {
      List<List<double[]>> walls = com.settlements2.core.road.GateStretch.walls(plan);
      List<List<double[]>> gateRoads = com.settlements2.core.road.GateStretch.gateRoads(plan);
      if (walls.isEmpty() || gateRoads.isEmpty()) {
         return plan;
      }

      org.locationtech.jts.geom.GeometryFactory f = new org.locationtech.jts.geom.GeometryFactory();
      org.locationtech.jts.geom.Geometry band = null;
      for (List<double[]> road : gateRoads) {
         double[] cum = GateRoads.cumulative(road);
         List<double[]> first = GateRoads.cut(road, cum, 0.0, Math.min(GateRoads.END, cum[cum.length - 1]));
         org.locationtech.jts.geom.Coordinate[] cs = new org.locationtech.jts.geom.Coordinate[first.size()];
         for (int i = 0; i < cs.length; i++) {
            cs[i] = new org.locationtech.jts.geom.Coordinate(first.get(i)[0], first.get(i)[1]);
         }

         if (cs.length < 2) {
            continue;
         }

         org.locationtech.jts.geom.Geometry b = f.createLineString(cs).buffer(GroundPlan.ROAD_CLEAR, 4);
         band = band == null ? b : band.union(b);
      }

      if (band == null) {
         return plan;
      }

      org.locationtech.jts.geom.Geometry keep = band.buffer(ROAD_KEEP, 4);
      double[] box = {band.getEnvelopeInternal().getMinX(), band.getEnvelopeInternal().getMinY(), band.getEnvelopeInternal().getMaxX(),
         band.getEnvelopeInternal().getMaxY()};
      List<CityPlan.Plot> plots = new ArrayList<>(plan.plots());
      boolean changed = false;
      for (int i = 0; i < plots.size(); i++) {
         CityPlan.Plot p = plots.get(i);
         if (GroundPlan.farmland(p.use()) && !"woodlot".equals(p.use()) && !"orchard".equals(p.use()) || p.outline() == null || p.outline().size() < 3) {
            continue;
         }

         double[] b = Shapes.box(p.outline());
         if (b[2] < box[0] || b[0] > box[2] || b[3] < box[1] || b[1] > box[3]) {
            continue;
         }

         // (Outside the walls only: inside, the gate's own street.)
         double[] mid = Shapes.centre(p.outline());
         boolean inside = false;
         for (List<double[]> w : walls) {
            inside |= Shapes.inside(w, mid[0], mid[1]);
         }

         org.locationtech.jts.geom.Polygon lot = polygon(f, p.outline());
         if (inside || lot == null || !lot.intersects(band)) {
            continue;
         }

         org.locationtech.jts.geom.Polygon foot = p.footprint() == null ? null : polygon(f, p.footprint());
         boolean drop = foot != null && foot.intersects(keep);
         // (1n.9: but a well, a yard where the road out runs straight to its gate path's tip.)
         boolean well = TO_TIP.get() && GIVES_WAY.equals(p.landmark());
         if (drop && p.landmark() != null && !well) {
            continue;
         }

         org.locationtech.jts.geom.Geometry rest = lot.difference(band);
         org.locationtech.jts.geom.Polygon biggest = null;
         for (int k = 0; k < rest.getNumGeometries(); k++) {
            if (rest.getGeometryN(k) instanceof org.locationtech.jts.geom.Polygon piece && (biggest == null || piece.getArea() > biggest.getArea())) {
               biggest = piece;
            }
         }

         if (biggest == null || biggest.getArea() < 1.0) {
            continue;
         }

         List<double[]> outline = new ArrayList<>();
         org.locationtech.jts.geom.Coordinate[] ring = biggest.getExteriorRing().getCoordinates();
         for (int k = 0; k + 1 < ring.length; k++) {
            outline.add(new double[]{ring[k].x, ring[k].y});
         }

         List<double[]> footprint = p.footprint();
         if (footprint != null && (drop || !biggest.contains(foot))) {
            footprint = null;
         }

         List<List<double[]>> sheds = new ArrayList<>();
         for (List<double[]> s : p.sheds() == null ? List.<List<double[]>>of() : p.sheds()) {
            org.locationtech.jts.geom.Polygon sp = polygon(f, s);
            if (footprint != null && sp != null && !sp.intersects(keep) && biggest.contains(sp)) {
               sheds.add(s);
            }
         }

         boolean gone = well && footprint == null;
         plots.set(i, new CityPlan.Plot(gone ? "yard" : p.use(), gone ? null : p.landmark(), p.crop(), p.storeys(), p.ward(), outline, p.front(), p.faces(),
            footprint, p.sheds() == null ? null : sheds));
         changed = true;
      }

      return !changed ? plan : new CityPlan(plan.archetype(), plan.tier(), plan.centreX(), plan.centreZ(), plan.unit(), plan.walls(), plan.streets(),
         plan.roads(), plan.bridges(), plan.wards(), plan.quarters(), plots, plan.lanes(), plan.squares(), plan.trees());
   }

   /** A building kept this far (blocks) off a gate road's band (clearGateRoads). */
   static final double ROAD_KEEP = 1.0;

   /** A ring as a polygon, or null if it is not one. */
   private static org.locationtech.jts.geom.Polygon polygon(org.locationtech.jts.geom.GeometryFactory f, List<double[]> ring) {
      if (ring == null || ring.size() < 3) {
         return null;
      }

      org.locationtech.jts.geom.Coordinate[] cs = new org.locationtech.jts.geom.Coordinate[ring.size() + 1];
      for (int k = 0; k < ring.size(); k++) {
         cs[k] = new org.locationtech.jts.geom.Coordinate(ring.get(k)[0], ring.get(k)[1]);
      }

      cs[ring.size()] = cs[0];
      org.locationtech.jts.geom.Polygon poly = f.createPolygon(cs);
      return poly.isValid() ? poly : null;
   }

   /** The same plan built in another style. */
   public BuildPlan withStyle(Style s) {
      BuildPlan styled = new BuildPlan(this.plan, this.ground, this.walls, this.streets, s, this.moatPlots, this.signs, this.streams, this.ships);
      styled.sea = this.sea;
      styled.caves = this.caves;
      styled.marketTiers = this.marketTiers;
      return styled;
   }

   static long key(int cx, int cz) {
      return ((long)cx << 32) ^ (cz & 0xffffffffL);
   }

   /** {minX, minZ, maxX, maxZ} in blocks: nothing is built outside. */
   /**
    * Whether the roads keep off block x, z (RoadBuilder.owned): its street, lot and water ground, and its walls' gates
    * (the 39th list's 1k.22, the user's "wall gate's middle part missing": a road ran its worn mouth through a market
    * town's gate, its columns there not the town's street, and cleared the arch, the passage and the gate's floor over
    * its own paving; the towers either side stood).
    */
   public boolean roadKeepsOff(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (this.ground.covers(px, pz)) {
         byte k = this.ground.kind(px, pz);
         if (k == GroundPlan.STREET || k == GroundPlan.WATER || k == GroundPlan.LOT && !this.roadTakesEdge(px, pz)) {
            return true;
         }
      }

      return GATE_KEPT.get() && this.inGate(x, z) || WALLS_KEPT.get() && this.onWalls(x, z);
   }

   /**
    * LIST-40 1n.1, 1n.2 and 1n.10 (the user's screenshots of 2026-11-26, "cuttof wall towers wer the road is reaching too
    * close, fix that", "cuttoff wall tower, fix that", "roads going over the moat, fix that"): whether block x, z lies on
    * the walls (a piece, a tower), on a moat (outside its wall, MOAT_BERM to its far bank) or within WALL_SPARE of them.
    * The roads keep off them (roadKeepsOff): a road passing close laid its paving on a tower's edge and cleared its
    * headroom through it, and one ran on over a moat. (The roads are routed off them too: PlanCost.WALL_KEEP, MOAT_KEEP.)
    */
   public boolean onWalls(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      WallIndex index = WallIndex.of(this.walls);
      for (WallLayout.Piece p : index.pieces(px, pz)) {
         if (nearest(px, pz, p)[2] <= p.half() + 0.5 + WALL_SPARE) {
            return true;
         }
      }

      for (WallLayout.Tower t : index.towers(px, pz)) {
         if (Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 0.5 + WALL_SPARE) {
            return true;
         }
      }

      for (WallLayout.Piece p : index.moat(px, pz)) {
         double[] q = nearest(px, pz, p);
         // (On the moat's side of the wall: out along the piece's outward way.)
         if (q[2] - p.half() <= ChunkLayout.MOAT_BERM + ChunkLayout.MOAT_WIDTH + 0.5 + WALL_SPARE && (px - q[0]) * p.ox() + (pz - q[1]) * p.oz() >= -0.5) {
            return true;
         }
      }

      return false;
   }

   /** 1n.1: blocks past a wall's, a tower's or a moat's own the roads keep off. */
   static final double WALL_SPARE = 1.0;
   /** 1n.1, 1n.2, 1n.10: whether roadKeepsOff counts the walls, their towers and moats (off only to measure the change). */
   public static final ThreadLocal<Boolean> WALLS_KEPT = ThreadLocal.withInitial(() -> true);

   /** {x, z, distance}: the point of a wall piece's middle line nearest x, z. */
   private static double[] nearest(double x, double z, WallLayout.Piece p) {
      double dx = p.bx() - p.ax();
      double dz = p.bz() - p.az();
      double len2 = dx * dx + dz * dz;
      double t = len2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - p.ax()) * dx + (z - p.az()) * dz) / len2));
      double qx = p.ax() + dx * t;
      double qz = p.az() + dz * t;
      return new double[]{qx, qz, Fast.hypot(x - qx, z - qz)};
   }

   /** A lot's edge strip this wide a road may pave over (1m.26), kept this far off its building. */
   static final double ROAD_EDGE = 3.0;

   /**
    * 1m.26 (the user: "paths from structures that are close to the road merging to the road, they dont look good, the road's
    * own blocks should take priority here"; the save showed a lot reaching into a road's line, its grass, fence gate and
    * path left in the road's band): a road paves a lot's outer ROAD_EDGE blocks, ROAD_EDGE or more off its building, on a
    * lot with no prebuilt template (whose place on the lot the plan alone does not tell: those lots kept whole).
    */
   private boolean roadTakesEdge(double px, double pz) {
      for (int p : this.plots(Math.floorDiv((int)Math.floor(px), 16), Math.floorDiv((int)Math.floor(pz), 16))) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         if (!Shapes.inside(plot.outline(), px, pz)) {
            continue;
         }

         if (plot.landmark() != null && Prebuilt.has(plot.landmark())) {
            return false;
         }

         List<double[]> ring = new ArrayList<>(plot.outline());
         ring.add(plot.outline().get(0));
         if (Shapes.polyline(px, pz, ring) > ROAD_EDGE) {
            return false;
         }

         if (plot.footprint() != null) {
            List<double[]> f = new ArrayList<>(plot.footprint());
            f.add(plot.footprint().get(0));
            if (Shapes.inside(plot.footprint(), px, pz) || Shapes.polyline(px, pz, f) < ROAD_EDGE) {
               return false;
            }
         }

         return true;
      }

      return false;
   }

   /**
    * What the settlements' ground is at a column, for the roads (RoadChunk.Town): KEPT on a lot, water or a wall's gate,
    * STREET on a street, SETTLED on its eased ground or fields, else FREE; the most kept of the settlements here.
    * (A gate KEPT, the 1m list's 1m.23, the user 2026-11-19: "missing gate blocks on town settlement": the gate's
    * passage is street ground, and the roads lay their worn mouths and gate stretches on street ground, clearing up to
    * the land's top over them: the arch and walk between the gate's towers went. 1k.22's roadKeepsOff alone missed it.)
    */
   public static int roadGround(List<BuildPlan> plans, int x, int z) {
      int best = com.settlements2.core.road.RoadChunk.FREE;
      double px = x + 0.5;
      double pz = z + 0.5;
      for (BuildPlan plan : plans) {
         if (GATE_KEPT.get() && plan.inGate(x, z)) {
            return com.settlements2.core.road.RoadChunk.KEPT;
         }

         GroundPlan g = plan.ground;
         if (!g.covers(px, pz)) {
            continue;
         }

         byte k = g.kind(px, pz);
         int t = k == GroundPlan.LOT || k == GroundPlan.WATER ? com.settlements2.core.road.RoadChunk.KEPT
            : k == GroundPlan.STREET ? com.settlements2.core.road.RoadChunk.STREET
            : k != GroundPlan.NATURAL || g.weight(px, pz) > 0.01 ? com.settlements2.core.road.RoadChunk.SETTLED : com.settlements2.core.road.RoadChunk.FREE;
         best = Math.max(best, t);
      }

      return best;
   }

   /** Whether roadKeepsOff counts the gates (off only to measure the change, GatePassageOwnedTest). */
   static final ThreadLocal<Boolean> GATE_KEPT = ThreadLocal.withInitial(() -> true);

   /**
    * Whether block x, z lies in one of its walls' gates: the opening and a block either side, through the wall's depth
    * (a gatehouse's too) and GATE_KEEP more each way.
    */
   public boolean inGate(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (WallLayout.Gate g : this.walls.gates) {
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (Math.abs(along) <= g.half() + 1.0 && Math.abs(across) <= ChunkLayout.GATE_DEPTH + GATE_KEEP) {
            return true;
         }
      }

      return false;
   }

   /** Blocks past a gate's depth either way that the roads keep off too. */
   static final double GATE_KEEP = 2.0;

   /**
    * Whether block x, z lies in one of the plan's buildings' footprints (a house's, a landmark's): its logs are the
    * building's, never a tree's (the user's screenshot of 2026-10-18, "broken church in a village").
    */
   public boolean inBuilding(int x, int z) {
      for (int p : this.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         if (plot.footprint() != null && Shapes.inside(plot.footprint(), x + 0.5, z + 0.5)) {
            return true;
         }
      }

      return false;
   }

   /** The castles inside the castle wards (`Castles`): from the plan alone, the same for every chunk. */
   /** In the world: each of its castles whose wall stands with no building in it, why and where (`Castles.noBuilding`). */
   public List<String> castlesWithoutBuilding() {
      List<String> out = new ArrayList<>();
      for (Castles c : this.castles()) {
         String why = c.noBuilding();
         if (why != null) {
            out.add(why);
         }
      }

      return out;
   }

   /**
    * Each castle wall of the plan standing with no castle at all, why and where (the user's 33rd list, 1e.6, "missing
    * castle (3)": a capital's castle wall and towers, copper-roofed, round bare ground, nothing logged). `Castles.of`
    * makes none where the plan has no citadel plot or that plot is not levelled, and `castlesWithoutBuilding` sees only
    * the castles it made.
    */
   public List<String> castleWallsAlone() {
      List<String> out = new ArrayList<>();
      if (!this.castles().isEmpty()) {
         return out;
      }

      CityPlan.Plot citadel = null;
      for (CityPlan.Plot p : this.plan.plots()) {
         if ("citadel".equals(p.landmark())) {
            citadel = p;
         }
      }

      for (CityPlan.Wall w : this.plan.walls()) {
         if (!WallLayout.castleKind(w.kind()) || w.line().size() < 3) {
            continue;
         }

         double[] m = Shapes.centre(w.line());
         String why = citadel == null ? "the plan has no citadel plot"
            : GroundPlan.natural(citadel.use()) ? "its citadel plot's use is " + citadel.use() + " (not levelled)" : "its citadel plot not levelled";
         out.add("at " + (int)m[0] + ", " + (int)m[1] + ": a castle wall with no castle: " + why + " (" + w.line().size() + " corners, "
            + this.plan.plots().size() + " plots)");
      }

      return out;
   }

   /** Whether a castle's template owns column (x, z) (`Castles.owns`: inside its wall's line, or under its blocks). */
   public boolean castleOwns(int x, int z) {
      for (Castles c : this.castles()) {
         if (c.owns(x, z)) {
            return true;
         }
      }

      return false;
   }

   List<Castles> castles() {
      List<Castles> c = this.castles;
      if (c == null) {
         // (Made once under a lock: two chunk threads making their own lists put a room's armour stands and frames in the
         // one whose blocks were made and read them from the other, so a room lost them; seen in CastleBuildTest under
         // the full suite's shared plans, 2026-11-13.)
         synchronized (this) {
            c = this.castles;
            if (c == null) {
               c = Castles.of(this.plan, this.walls, this.ground, this.style);
               this.castles = c;
            }
         }
      }

      return c;
   }

   /** A castle's blocks: room r's, or its keep's (KEEP), or its well's (WELL), made once. */
   List<ChunkWork.Block> castleBlocks(int castle, int r) {
      return this.castleBlocks.computeIfAbsent(castle * 10000L + r, k -> {
         Castles c = this.castles().get(castle);
         return r == Castles.KEEP_BLOCKS ? c.keepBlocks() : r == Castles.WELL_BLOCKS ? c.wellBlocks() : r == Castles.GATE_BLOCKS ? c.gateBlocks()
            : r == Castles.PALACE_BLOCKS ? c.palaceBlocks() : r == Castles.YARD_BLOCKS ? c.yardBlocks() : c.roomBlocks(r);
      });
   }

   /** The common ground's pieces (`Commons`): from the plan alone, the same for every chunk. */
   List<Commons.Piece> commons() {
      List<Commons.Piece> c = this.commons;
      if (c == null) {
         c = Commons.of(this.plan, this.signs);
         this.commons = c;
      }

      return c;
   }

   public int[] bounds() {
      return this.bounds.clone();
   }

   /** Whether the settlement builds anything in chunk cx, cz. */
   public boolean touches(int cx, int cz) {
      return cx * 16 + 15 >= this.bounds[0] && cz * 16 + 15 >= this.bounds[1] && cx * 16 <= this.bounds[2] && cz * 16 <= this.bounds[3];
   }

   /** Whether the settlement uses any land in the box (town, streets, lots, fields, the shaped margin, walls). */
   /** How far the world's plants (blocks) and trees keep from a pillagers' site's buildings, walls and ways (pillagerWild). */
   public static final double WILD_PLANTS = 1.0;
   public static final double WILD_TREES = 4.0;
   /** Half a pillagers' way's and wall's width (blocks), from its middle line. */
   private static final double WILD_WAY = 3.0;
   private Boolean pillagers;

   /** Whether the plan is a pillagers' site (any of the pillagers' tiers). */
   public boolean pillagers() {
      if (this.pillagers == null) {
         boolean p;
         try {
            p = com.settlements2.core.city.archetype.Tier.byId(this.plan.tier()).pillager;
         } catch (IllegalArgumentException e) {
            p = false;
         }

         this.pillagers = p;
      }

      return this.pillagers;
   }

   /**
    * Whether the world's own trees and plants grow at x, z on a pillagers' site (the user's 35th list, 1g.5: "actualy dont
    * remove natural things like trees and grass in pillager settlements"): anywhere on it but within `clear` blocks of a
    * building's footprint or shed, a wall or a way (street, road, lane), or on a square. Replaces 1a.37's few trees and
    * no plants inside fortresses' and citadels' walls.
    */
   public boolean pillagerWild(double x, double z, double clear) {
      if (!this.pillagers()) {
         return false;
      }

      int cx = Math.floorDiv((int)Math.floor(x), 16);
      int cz = Math.floorDiv((int)Math.floor(z), 16);
      java.util.Set<Integer> seen = new java.util.HashSet<>();
      for (int di = -1; di <= 1; di++) {
         for (int dj = -1; dj <= 1; dj++) {
            for (int p : this.plots(cx + di, cz + dj)) {
               if (!seen.add(p)) {
                  continue;
               }

               CityPlan.Plot plot = this.plan.plots().get(p);
               List<List<double[]>> built = new ArrayList<>(plot.sheds());
               if (plot.footprint() != null) {
                  built.add(plot.footprint());
               }

               for (List<double[]> b : built) {
                  if (b.size() >= 3 && (Shapes.inside(b, x, z) || Shapes.edge(x, z, b) < clear)) {
                     return false;
                  }
               }
            }
         }
      }

      for (CityPlan.Wall w : this.plan.walls()) {
         if (w.line().size() >= 2 && (w.line().size() >= 3 ? Shapes.edge(x, z, w.line()) : Shapes.polyline(x, z, w.line())) < WILD_WAY + clear) {
            return false;
         }
      }

      for (List<List<double[]>> ways : List.of(this.plan.streets(), this.plan.roads(), this.plan.lanes())) {
         for (List<double[]> way : ways) {
            if (way.size() >= 2 && Shapes.polyline(x, z, way) < WILD_WAY + clear) {
               return false;
            }
         }
      }

      for (List<double[]> sq : this.plan.squares()) {
         if (sq.size() >= 3 && Shapes.inside(sq, x, z)) {
            return false;
         }
      }

      return true;
   }

   public boolean uses(double minX, double minZ, double maxX, double maxZ) {
      if (maxX < this.bounds[0] || maxZ < this.bounds[1] || minX > this.bounds[2] || minZ > this.bounds[3]) {
         return false;
      }

      return this.ground.uses(minX, minZ, maxX, maxZ);
   }

   /** The plots that may touch a chunk. */
   public int[] plots(int cx, int cz) {
      return this.plotsByChunk.getOrDefault(key(cx, cz), new int[0]);
   }

   /** Lays out one chunk (see {@link ChunkLayout}). */
   public ChunkWork chunk(int cx, int cz, RealGround real) {
      return new ChunkLayout(this, cx, cz, real).build();
   }

   /**
    * What the plan put at x, z, in a line (`/s2 here`, the user's pick for LIST-38 1j.34/1j.35, 2026-11-14: "Both", fill
    * the likely causes of bare plazas and small foundations and add a command naming what is where the player stands):
    * the ground's kind, how strongly it is shaped and its height, the lot (its use, landmark, crop, ward, whether a
    * building stands on it), a square, the ward, a castle's ground.
    */
   public String here(double x, double z) {
      StringBuilder s = new StringBuilder();
      s.append(this.plan.tier()).append(' ').append(this.plan.archetype());
      if (this.ground.covers(x, z)) {
         byte k = this.ground.kind(x, z);
         String kind = k == GroundPlan.STREET ? "street" : k == GroundPlan.LOT ? "lot" : k == GroundPlan.FARM ? "field"
            : k == GroundPlan.WATER ? "water" : "natural";
         s.append("; ground ").append(kind).append(String.format(java.util.Locale.ROOT, " (shaped %.2f, height %.1f)",
            this.ground.weight(x, z), this.ground.target(x, z)));
         s.append(this.ground.ramp(x, z) ? ", a ramp" : "");
      } else {
         s.append("; off its ground");
      }

      int lots = 0;
      for (CityPlan.Plot q : this.plan.plots()) {
         if (q.outline().size() >= 3 && Shapes.inside(q.outline(), x, z)) {
            lots++;
            s.append("; lot ").append(q.use());
            if (q.landmark() != null && !q.landmark().isEmpty()) {
               s.append(" (").append(q.landmark()).append(')');
            }

            if (q.crop() != null && !q.crop().isEmpty()) {
               s.append(", crop ").append(q.crop());
            }

            s.append(", ward ").append(q.ward()).append(q.footprint() == null ? ", no building" : ", a building")
               .append(q.footprint() != null && Shapes.inside(q.footprint(), x, z) ? " (on its footprint)" : "");
         }
      }

      if (lots == 0) {
         s.append("; on no lot");
      }

      for (List<double[]> square : this.plan.squares()) {
         if (square.size() >= 3 && Shapes.inside(square, x, z)) {
            s.append("; in a square");
            break;
         }
      }

      for (CityPlan.Ward w : this.plan.wards()) {
         if (w.outline().size() >= 3 && Shapes.inside(w.outline(), x, z)) {
            s.append("; ward ").append(w.type()).append(w.walled() ? " (walled)" : "");
            break;
         }
      }

      if (this.castleOwns((int)Math.floor(x), (int)Math.floor(z))) {
         s.append("; a castle's ground");
      }

      return s.toString();
   }
}
