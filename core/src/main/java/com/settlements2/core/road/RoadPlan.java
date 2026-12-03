/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import com.settlements2.core.Fast;
import com.settlements2.core.city.Territory;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.Atlas;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The network's roads routed over the land (docs/ROADS.md §11.2 and §11.12, step 4): each road of the network whole,
 * with every settlement's plan known (the user's pick of 2026-11-11: a new world waits for every plan), from the end of
 * one of a settlement's own roads (a town's gate road) to one of the next's, or to the road it joins, over each plan's
 * PlanCost (lots and the walled insides closed, fields dear, its own ways at half price). A site with no plan given
 * keeps a ring of NOGO blocks inside its land's edge closed instead (step 4a, for the tests).
 * <p>
 * Level by level, royal roads first: the roads of one level are routed side by side, each over the land with the roads
 * of the levels above at half price (Route.Cost), so a trade road takes the royal road where it runs its way; a lane
 * that meets another lane is routed after it. The plan is the same whatever the number of threads. Junctions (the
 * network's T-junctions, on straight edges) are moved onto their road's routed line before the roads meeting them are
 * routed.
 */
public final class RoadPlan {
   /** Blocks inside the edge of any settlement's land that no road comes (the land's edge is the last stretch's). */
   public static final double NOGO = 64.0;
   /** The land kept out and the roads above are read on cells this many blocks across. */
   static final double CELL = 8.0;
   /** Room round the atlas's square the raster covers (a road may swing out past the outermost sites). */
   static final double PAD = 2048.0;

   /** One road routed: its network road, class, ends and line. */
   public static final class Trunk {
      public final int road;
      public final RoadClass cls;
      /** Where it starts and ends ({x, z}): on the edge of a settlement's land, or at a junction on another road. */
      public final double[] from;
      public final double[] to;
      /** The route's points before smoothing (what is saved with the world: the line is made again from them). */
      public final List<double[]> route;
      /** The road, smoothed, with its heights; null when no route was found. */
      public final RoadLine line;
      /** How long its routing took. */
      public final long nanos;
      /** 1h.16: routed with the band round the settlements it does not join dear, not closed (no way round them). */
      public boolean near;
      /**
       * Why (1h.16, for the log): 0 routed round; an end in a band, 1 a settlement's it does not join, 2 a structure's
       * (not searched round); 3 the search round them failed.
       */
      public int why;
      /** 1h.16: whether a way round the bands its dear route crossed was searched for; its route's points in a band. */
      public boolean tried;
      public int banded;
      /**
       * LIST-40 1n.16 (the game's log of 2026-11-26: "7 not found", no reason given), for the log: why no route was found,
       * Route.SHUT (an end shut in: no way out within its box, even across wide water) or Route.CAPPED (too far to search,
       * even on rough cells); Route.FOUND when it was. `rough`: found only on rough cells (Route.rough, its search across
       * wide water given up at the cap); `across`: no way round wide water found, so routed across it (RoadMerge ends it at
       * each shore where no bridge reaches).
       */
      public int lost;
      public boolean rough;
      public boolean across;

      Trunk(int road, RoadClass cls, double[] from, double[] to, List<double[]> route, RoadLine line, long nanos) {
         this.road = road;
         this.cls = cls;
         this.from = from;
         this.to = to;
         this.route = route;
         this.line = line;
         this.nanos = nanos;
      }
   }

   public final Network network;
   /** By network road (Network.roads' order). */
   public final Trunk[] trunks;
   /** Each junction node's point on the road it lies on (by node id; null for settlements' nodes). */
   public final double[][] at;
   /** 1n.4: a junction moved off a bridge (snap): the bank point on the other side of the bridge (by node id; else null). */
   private final double[][] bank;
   private final Atlas atlas;
   private final Map<Integer, Atlas.Site> sites = new HashMap<>();
   private final TerrainSource land;
   /** The land the roads' heights are read from: the future ground (FutureGround) when given, else `land`. */
   private final TerrainSource ground;
   /** 1h.16: the band round a settlement a road does not join closed, else (no way round) this factor; 1: none (for comparing). */
   private final double band;
   /** LIST-40 1n.4: junctions kept off the bridges of the roads they lie on (RoadMerge.SHARE_BRIDGES, read here on the caller's thread). */
   private final boolean offBridges;
   /**
    * LIST-41 1o.15 and 1o.17 (the user: "road un-necesorily splits and rejoins, fix that" and "the village is on the rightside,
    * but the road split from the left side, needing to cross, fix that", both the one lane of village #64 of the user's world
    * (112): its junction stood where the roads' straight edge passed the village, and the royal road it joins, routed
    * round hills, ran 700 blocks away from there: the lane ran along the royal road on the far side for 130 blocks, crossed
    * it, and joined it where the straight edge had said). A junction is put (snap) on the point of its road's routed line
    * nearest the far ends of the roads joining it there, not nearest the point the straight edge gave. Per-thread switch for
    * the tests (off: as before; read as the plan is made).
    */
   public static final ThreadLocal<Boolean> JOIN_NEAR = ThreadLocal.withInitial(() -> true);
   private final boolean joinNear;
   /**
    * LIST-40 1n.16 (the user: the game's log of 2026-11-26, "319 roads ... planned ...; 7 not found"): a road whose search
    * across wide water gave up at its cap is searched again on rough cells (Route.rough) rather than lost. Per-thread
    * switch for the tests (off: as before), read as the plan is made (the roads are routed on its own threads).
    */
   public static final ThreadLocal<Boolean> ROUGH_ON = ThreadLocal.withInitial(() -> true);
   private final boolean rough;
   private final double x0;
   private final double z0;
   private final int w;
   private final int h;
   /** Cells deeper than NOGO in the land of a settlement with no plan given. */
   private final BitSet nogo;
   /**
    * 1h.16 (the user's pick "All structures"): the cells within PlanCost.BAND of a vanilla or modded structure's ground
    * pieces (RoadPlan.route's `keep`), closed to every road (none joins a structure), else dear as the bands are.
    */
   private final BitSet keep;
   /** Each site's plan as a cost (by site id; null without a plan), and where its roads may start. */
   private final PlanCost[] costs;
   private final List<List<double[]>> starts = new ArrayList<>();
   /** Each site's gate roads' far ends (1k.14): empty without a plan or without gate roads. */
   private final List<List<double[]>> gateEnds = new ArrayList<>();
   /** Each site's ways those ends are of, in the same order (1m.27: a road joining one anywhere joins it). */
   private final List<List<List<double[]>>> gateWays = new ArrayList<>();
   /** Each site's gate roads out of its outer gates and its outer walls (1m.27, GateCut; empty without). */
   private final List<List<List<double[]>>> gateRoads = new ArrayList<>();
   private final List<List<List<double[]>>> gateWalls = new ArrayList<>();
   /** The plans' costs by the 256-block cells their bounds touch. */
   private final Map<Long, List<PlanCost>> byCell = new HashMap<>();
   /** Counted up as each road is routed (the loading screen's Roads bar); null when nobody watches. */
   private final java.util.concurrent.atomic.AtomicInteger routed;
   static final double PLAN_CELL = 256.0;
   /**
    * Roads of one class routed this many at a time, the longest first, each group's then at half price for the rest of
    * its class (roads of one class routed side by side could not see each other and braided along the same valley, 4d's
    * run at 4096). A constant, not the thread count: the same seed makes the same roads on any computer.
    */
   static final int GROUP = 8;
   /**
    * The royal roads one at a time: few and long (7 at 4096), they all fell in one group of 8, still could not see each
    * other, and braided and crossed 10-30 apart (4d's keepWorld run, roads-loop-1); in twos they still did (the same run
    * again: the loop by 2479, 3379 two royal roads).
    */
   static final int GROUP_ROYAL = 1;

   static int group(RoadClass cls) {
      return cls == RoadClass.ROYAL ? GROUP_ROYAL : GROUP;
   }

   private RoadPlan(Atlas atlas, Network network, TerrainSource land, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans,
      java.util.concurrent.atomic.AtomicInteger routed, TerrainSource ground, double band, List<int[]> keep) {
      this.band = band;
      this.offBridges = RoadMerge.SHARE_BRIDGES.get();
      this.joinNear = JOIN_NEAR.get();
      this.rough = ROUGH_ON.get();
      this.atlas = atlas;
      this.routed = routed;
      this.network = network;
      this.land = land;
      this.ground = ground == null ? land : ground;
      this.trunks = new Trunk[network.roads.size()];
      this.at = new double[network.nodes.size()][];
      this.bank = new double[network.nodes.size()][];
      for (Atlas.Site s : atlas.sites) {
         this.sites.put(s.id(), s);
      }

      this.x0 = atlas.centreX - atlas.half - PAD;
      this.z0 = atlas.centreZ - atlas.half - PAD;
      this.w = (int)Math.ceil(2.0 * (atlas.half + PAD) / CELL);
      this.h = this.w;
      this.nogo = new BitSet(this.w * this.h);
      this.keep = new BitSet(this.w * this.h);
      // (A cell is kept off if any of it may lie within BAND of a box: its middle within BAND and half a cell's diagonal.)
      double far = PlanCost.BAND + CELL * 0.75;
      for (int[] box : keep == null ? List.<int[]>of() : keep) {
         int i0 = Math.max(0, (int)Math.floor((box[0] - far - this.x0) / CELL));
         int i1 = Math.min(this.w - 1, (int)Math.floor((box[2] + 1 + far - this.x0) / CELL));
         int j0 = Math.max(0, (int)Math.floor((box[1] - far - this.z0) / CELL));
         int j1 = Math.min(this.h - 1, (int)Math.floor((box[3] + 1 + far - this.z0) / CELL));
         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               double mx = this.x0 + (i + 0.5) * CELL;
               double mz = this.z0 + (j + 0.5) * CELL;
               double dx = Math.max(0.0, Math.max(box[0] - mx, mx - (box[2] + 1)));
               double dz = Math.max(0.0, Math.max(box[1] - mz, mz - (box[3] + 1)));
               if (Fast.hypot(dx, dz) <= far) {
                  this.keep.set(i * this.h + j);
               }
            }
         }
      }
      this.costs = new PlanCost[atlas.sites.size()];
      for (Atlas.Site s : atlas.sites) {
         com.settlements2.core.city.CityPlan plan = plans == null ? null : plans.apply(s.id());
         this.starts.add(plan == null ? List.of() : starts(plan));
         this.gateEnds.add(plan == null || plan.roads().isEmpty() ? List.of() : PlanCost.ends(plan));
         List<List<double[]>> ways = new ArrayList<>();
         if (plan != null) {
            for (List<double[]> way : plan.roads()) {
               if (!way.isEmpty()) {
                  ways.add(way);
               }
            }
         }

         this.gateWays.add(ways);
         this.gateRoads.add(plan == null ? List.of() : GateStretch.gateRoads(plan));
         this.gateWalls.add(plan == null ? List.of() : GateStretch.walls(plan));
         if (plan != null) {
            // (A moat town's outer wall kept farther off: LIST-40 1n.10.)
            PlanCost c = PlanCost.of(plan, s.moat());
            c.site = s.id();
            this.costs[s.id()] = c;
            // (Over its band too, 1h.16: a road not joining it finds the land round it dear.)
            double[] reach = c.reach();
            for (long i = (long)Math.floor(reach[0] / PLAN_CELL); i <= (long)Math.floor(reach[2] / PLAN_CELL); i++) {
               for (long j = (long)Math.floor(reach[1] / PLAN_CELL); j <= (long)Math.floor(reach[3] / PLAN_CELL); j++) {
                  this.byCell.computeIfAbsent(i << 32 | j & 0xFFFFFFFFL, k -> new ArrayList<>()).add(c);
               }
            }

            // (Its plan says where a road may go in its land: no keep-out ring.)
            continue;
         }

         Territory t = atlas.territory(s);
         int i0 = Math.max(0, (int)Math.floor((t.x() - t.reach() - this.x0) / CELL));
         int i1 = Math.min(this.w - 1, (int)Math.ceil((t.x() + t.reach() - this.x0) / CELL));
         int j0 = Math.max(0, (int)Math.floor((t.z() - t.reach() - this.z0) / CELL));
         int j1 = Math.min(this.h - 1, (int)Math.ceil((t.z() + t.reach() - this.z0) / CELL));
         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               if (t.owns(this.x0 + (i + 0.5) * CELL, this.z0 + (j + 0.5) * CELL, NOGO)) {
                  this.nogo.set(i * this.h + j);
               }
            }
         }
      }
   }

   /**
    * Every road of the network routed over the land, on up to `threads` threads, keeping NOGO out of every settlement's
    * land (step 4a; for the tests: the roads with no plans known).
    */
   public static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads) {
      return route(atlas, network, land, threads, null);
   }

   /**
    * Every road routed with the settlements' plans known (by site id; null for a site with none, which keeps the
    * keep-out ring): from the end of one of a settlement's roads (PlanCost.ends: a town's gate road) to one of the next
    * settlement's, over each plan's PlanCost (lots closed, fields dear, its own ways at half price). The user's pick of
    * 2026-11-11: a new world waits for every plan, so all are known.
    */
   public static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans) {
      return route(atlas, network, land, threads, plans, null);
   }

   /** As above, `routed` counted up as each road is routed (null: not counted). */
   public static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans,
      java.util.concurrent.atomic.AtomicInteger routed) {
      return route(atlas, network, land, threads, plans, routed, null);
   }

   /**
    * As above, the roads' heights read from `ground` (null: the land): the future ground (FutureGround), so a road meets
    * a town's ways at the town's height. The routing itself reads the land as generated.
    */
   public static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans,
      java.util.concurrent.atomic.AtomicInteger routed, TerrainSource ground) {
      return route(atlas, network, land, threads, plans, routed, ground, PlanCost.BAND_FACTOR, List.of());
   }

   /**
    * As above, kept off `keep` (1h.16: the ground pieces' boxes {minX, minZ, maxX, maxZ} of the vanilla and modded
    * structures the world will place, as the Roads mod foresees them): no road within PlanCost.BAND of one, unless it has
    * no way round.
    */
   public static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans,
      java.util.concurrent.atomic.AtomicInteger routed, TerrainSource ground, List<int[]> keep) {
      return route(atlas, network, land, threads, plans, routed, ground, PlanCost.BAND_FACTOR, keep);
   }

   /** As above, `band` the factor round the settlements a road does not join (1h.16; 1 for none, the tests' comparison). */
   static RoadPlan route(Atlas atlas, Network network, TerrainSource land, int threads, java.util.function.IntFunction<com.settlements2.core.city.CityPlan> plans,
      java.util.concurrent.atomic.AtomicInteger routed, TerrainSource ground, double band, List<int[]> keep) {
      RoadPlan plan = new RoadPlan(atlas, network, land, plans, routed, ground, band, keep);
      // (The caller's Route.SPLIT_ON on the routing threads: a test's switch, LIST-40's batch.)
      boolean split = Route.SPLIT_ON.get();
      ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
         Thread t = new Thread(() -> {
            Route.SPLIT_ON.set(split);
            r.run();
         }, "Settlements2-roads");
         t.setDaemon(true);
         return t;
      });
      try {
         plan.routeAll(pool);
      } finally {
         pool.shutdownNow();
      }

      return plan;
   }

   private void routeAll(ExecutorService pool) {
      List<Network.Road> roads = this.network.roads;
      boolean[] done = new boolean[roads.size()];
      BitSet better = new BitSet(this.w * this.h);
      for (RoadClass cls : RoadClass.values()) {
         List<Integer> left = new ArrayList<>();
         for (int r = 0; r < roads.size(); r++) {
            if (roads.get(r).cls() == cls) {
               left.add(r);
            }
         }

         BitSet above = (BitSet)better.clone();
         while (!left.isEmpty()) {
            // (A wave: the roads whose ends are on roads routed already.)
            List<Integer> ready = new ArrayList<>();
            for (int r : left) {
               if (this.ready(r, done)) {
                  ready.add(r);
               }
            }

            if (ready.isEmpty()) {
               ready.addAll(left);
            }

            ready.sort((a, b) -> {
               int c = Double.compare(this.straight(b), this.straight(a));
               return c != 0 ? c : Integer.compare(a, b);
            });
            int size = group(cls);
            for (int g = 0; g < ready.size(); g += size) {
               List<Integer> group = ready.subList(g, Math.min(ready.size(), g + size));
               List<Callable<Trunk>> jobs = new ArrayList<>();
               for (int r : group) {
                  jobs.add(() -> this.routeOne(r, above));
               }

               try {
                  List<Future<Trunk>> got = pool.invokeAll(jobs);
                  for (int k = 0; k < group.size(); k++) {
                     int r = group.get(k);
                     this.trunks[r] = got.get(k).get();
                     done[r] = true;
                     this.snap(r);
                  }
               } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  throw new IllegalStateException("road planning stopped", e);
               } catch (ExecutionException e) {
                  throw new IllegalStateException("road planning failed", e.getCause());
               }

               // (This group's roads at half price for the rest of its class: the next take them where they run their way.)
               for (int r : group) {
                  if (this.trunks[r].line != null) {
                     this.stamp(above, this.trunks[r].line);
                  }
               }
            }

            left.removeAll(ready);
         }

         // This level's roads at half price for the levels below.
         for (Trunk t : this.trunks) {
            if (t != null && t.cls == cls && t.line != null) {
               this.stamp(better, t.line);
            }
         }
      }

      this.rejoin(pool);
   }

   /**
    * A village or hamlet whose road was not found reaches a road passing within this many blocks of its end by a way of its
    * own (LIST-38 1j.23).
    */
   static final double REJOIN_REACH = 480.0;

   /**
    * LIST-38 1j.23 (the user: "this hamlet settlement got no roads connected ,even though theres road going nearby, fix that."
    * and "village settlement that didnt get any roads connected, even though theres a nearby road."): each village's lane and
    * hamlet's track that no route was found for (its junction too far, closed off, or its search ending at the cap) is
    * routed again from its end to the nearest point of any road routed (the villagers' roads, not a pillagers' track)
    * within REJOIN_REACH, as the lighthouses' tracks are (spurs): the roads at half price, round wide water else across.
    * Side by side on the pool, each kept in its own slot, the same plan on any number of threads. No other road is changed.
    */
   void rejoin(ExecutorService pool) {
      List<RoadLine> lines = new ArrayList<>();
      BitSet roads = new BitSet(this.w * this.h);
      for (Trunk t : this.trunks) {
         if (t != null && t.line != null && t.cls != RoadClass.PILLAGER) {
            lines.add(t.line);
            this.stamp(roads, t.line);
         }
      }

      List<Integer> failed = new ArrayList<>();
      for (int r = 0; r < this.trunks.length; r++) {
         Trunk t = this.trunks[r];
         if (t != null && t.line == null && (t.cls == RoadClass.LANE || t.cls == RoadClass.TRACK)
            && this.network.nodes.get(this.network.roads.get(r).nodes().get(0)).site() >= 0) {
            failed.add(r);
         }
      }

      if (failed.isEmpty() || lines.isEmpty()) {
         return;
      }

      List<Callable<Trunk>> jobs = new ArrayList<>();
      for (int r : failed) {
         jobs.add(() -> {
            Trunk was = this.trunks[r];
            long t0 = System.nanoTime();
            double[] to = null;
            double best = REJOIN_REACH;
            for (RoadLine l : lines) {
               for (int i = 0; i < l.size(); i++) {
                  double d = Fast.hypot(l.x[i] - was.from[0], l.z[i] - was.from[1]);
                  if (d < best) {
                     best = d;
                     to = new double[]{l.x[i], l.z[i]};
                  }
               }
            }

            if (to == null) {
               return null;
            }

            Route.Cost cost = this.cost(roads, this.joined(r), false);
            List<double[]> route = Route.find(this.land, was.from, to, was.cls, cost, false, false, Route.CAP);
            if (route.isEmpty()) {
               route = Route.find(this.land, was.from, to, was.cls, cost, true, false, Route.CAP);
            }

            RoadLine line = RoadStore.line(route, was.cls, this.ground, this::clearOfLots);
            return line == null ? null : new Trunk(r, was.cls, was.from, to, route, line, System.nanoTime() - t0);
         });
      }

      try {
         List<Future<Trunk>> got = pool.invokeAll(jobs);
         for (int k = 0; k < failed.size(); k++) {
            Trunk t = got.get(k).get();
            if (t != null) {
               this.trunks[failed.get(k)] = t;
               this.snap(failed.get(k));
            }
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new IllegalStateException("road planning stopped", e);
      } catch (ExecutionException e) {
         throw new IllegalStateException("road planning failed", e.getCause());
      }
   }

   /**
    * A road's cost over the land: `above` the roads routed before it, `joined` the settlements it joins, the band round
    * the others `closed` or dear (1h.16).
    */
   private Route.Cost cost(BitSet above, java.util.Set<Integer> joined, boolean closed) {
      return this.cost(above, joined, closed, null);
   }

   /** As above; `ends` (a road between settlements: its two ends) makes its way past lots dearer away from them (squeezeAway). */
   private Route.Cost cost(BitSet above, java.util.Set<Integer> joined, boolean closed, double[][] ends) {
      return new Route.Cost() {
         @Override
         public double factor(double x, double z) {
            return this.factor(x, z, PlanCost.CELL);
         }

         @Override
         public double factor(double x, double z, double step) {
            return RoadPlan.this.factor(x, z, step, above, joined, closed, 0.0, ends);
         }

         @Override
         public double factor(double x, double z, double step, double half) {
            return RoadPlan.this.factor(x, z, step, above, joined, closed, half, ends);
         }
      };
   }

   /**
    * The user's pick "Roads go round" (2026-11-25, docs/picks/road-ends-2026-11-25.json; kingdoms put villages on every
    * side of a capital, and the 1536 test world's capital has one gate: a village's lane to it ran 145 blocks along its
    * suburb's lanes, its paving on the lots): how many times dearer a road's way past a settlement's lots (PlanCost.SQUEEZE,
    * or across a lot for the coarse search) is at x, z, the farther from the road's own ends the dearer. By its ends it
    * may squeeze out of a suburb as before (1m.72: a gate road's end in a suburb has no way out but its streets); past
    * that it leaves by the shortest way and goes round the suburbs to its gate.
    */
   static double squeezeAway(double x, double z, double[][] ends) {
      double d = Math.min(Fast.hypot(x - ends[0][0], z - ends[0][1]), Fast.hypot(x - ends[1][0], z - ends[1][1]));
      return 1.0 + Math.max(0.0, d - SQUEEZE_FREE) / SQUEEZE_GROW;
   }

   /** squeezeAway: blocks from a road's end where squeezing past lots costs as before. */
   static final double SQUEEZE_FREE = 32.0;
   /** squeezeAway: past SQUEEZE_FREE, squeezing costs once more again every so many blocks. */
   static final double SQUEEZE_GROW = 16.0;

   /** 1m.72: whether a road's paving `half` either side of x, z keeps off every plan's lots and walled insides. */
   private boolean clearOfLots(double x, double z, double half) {
      List<PlanCost> here = this.byCell.get((long)Math.floor(x / PLAN_CELL) << 32 | (long)Math.floor(z / PLAN_CELL) & 0xFFFFFFFFL);
      if (here != null) {
         for (PlanCost p : here) {
            if (p.covers(x, z) && p.clearance(x, z) < half) {
               return false;
            }
         }
      }

      return true;
   }

   /** The settlements a road joins: those of the nodes along it (1h.16). */
   private java.util.Set<Integer> joined(int r) {
      java.util.Set<Integer> out = new java.util.HashSet<>();
      for (int node : this.network.roads.get(r).nodes()) {
         int s = this.network.nodes.get(node).site();
         if (s >= 0) {
            out.add(s);
         }
      }

      return out;
   }

   /**
    * What the land costs a road at a point: closed where any plan closes it (or deep in the land of a site with no
    * plan); half price on a road of a level above, or on a plan's own ways; else the dearest a plan makes it (a field).
    * In the band round a settlement the road does not join (`joined`, 1h.16) closed (`closed`; for the coarse search
    * LOT_COARSE dear, so its line can be found and the fine search find the way past), on a road routed before it too;
    * else `band` times that, but on a road routed before it still half price (roads keep to one another).
    */
   private double factor(double x, double z, double step, BitSet above, java.util.Set<Integer> joined, boolean closed, double half, double[][] ends) {
      int c = this.cell(x, z);
      if (c >= 0 && this.nogo.get(c)) {
         return Double.POSITIVE_INFINITY;
      }

      double f = 1.0;
      boolean cheap = false;
      // (Near a structure, for every road: 1h.16.)
      boolean near = c >= 0 && this.keep.get(c);
      List<PlanCost> here = this.byCell.get((long)Math.floor(x / PLAN_CELL) << 32 | (long)Math.floor(z / PLAN_CELL) & 0xFFFFFFFFL);
      if (here != null) {
         for (PlanCost p : here) {
            if (p.covers(x, z)) {
               double g = p.factor(x, z, step, half);
               if (Double.isInfinite(g)) {
                  return g;
               }

               if (ends != null && g >= PlanCost.SQUEEZE) {
                  g *= squeezeAway(x, z, ends);
               }

               cheap |= g < 1.0;
               f = Math.max(f, g);
            }

            near |= this.band > 1.0 && joined != null && !joined.contains(p.site) && p.near(x, z);
         }
      }

      // (Closed even on a road routed before: a road keeping to one that runs to a settlement it does not join came within
      // the band of it, and branched off at its door. With the band dear, as before, half price on it.)
      if (near && closed) {
         return step > PlanCost.CELL ? f * PlanCost.LOT_COARSE : Double.POSITIVE_INFINITY;
      }

      if (c >= 0 && above.get(c)) {
         return 0.5;
      }

      double out = cheap ? 0.5 : f;
      return near ? out * this.band : out;
   }

   /** 1h.16: how many of a route's points lie in a band (of a structure, or of a settlement not in `joined`). */
   private int inBand(List<double[]> route, java.util.Set<Integer> joined) {
      int n = 0;
      for (double[] p : route) {
         n += this.banded(p[0], p[1], joined) > 0 ? 1 : 0;
      }

      return n;
   }

   /**
    * 1h.16: whether a point lies in the band of a settlement not in `joined` (1) or of a structure (2), as `factor` finds
    * it, or neither (0).
    */
   private int banded(double x, double z, java.util.Set<Integer> joined) {
      List<PlanCost> here = this.byCell.get((long)Math.floor(x / PLAN_CELL) << 32 | (long)Math.floor(z / PLAN_CELL) & 0xFFFFFFFFL);
      for (PlanCost p : here == null ? List.<PlanCost>of() : here) {
         if (joined != null && !joined.contains(p.site) && p.near(x, z)) {
            return 1;
         }
      }

      int c = this.cell(x, z);
      return c >= 0 && this.keep.get(c) ? 2 : 0;
   }

   /** A road's straight length, end node to end node (the network's places, before routing). */
   private double straight(int r) {
      List<Integer> chain = this.network.roads.get(r).nodes();
      Network.Node a = this.network.nodes.get(chain.get(0));
      Network.Node b = this.network.nodes.get(chain.get(chain.size() - 1));
      return Fast.hypot(b.x() - a.x(), b.z() - a.z());
   }

   /** Whether a road's ends are known: each a settlement, or a junction on a road routed already. */
   private boolean ready(int r, boolean[] done) {
      List<Integer> chain = this.network.roads.get(r).nodes();
      for (int node : new int[]{chain.get(0), chain.get(chain.size() - 1)}) {
         Integer on = this.network.on.get(node);
         if (this.network.nodes.get(node).site() < 0 && on != null && on != r && !done[on]) {
            return false;
         }
      }

      return true;
   }

   /**
    * A road routed over `strict` (1h.16: the band round the settlements it does not join closed), else over `cost`; both
    * with its way past the settlements' lots the dearer the farther from its ends (squeezeAway).
    */
   private Trunk routeOne(int r, BitSet above) {
      List<Integer> chain = this.network.roads.get(r).nodes();
      double[] from = this.end(chain.get(0), chain.get(1));
      double[] to = this.end(chain.get(chain.size() - 1), chain.get(chain.size() - 2));
      Trunk t = this.routeOne(r, above, from, to);
      // (1n.4: an end at a junction moved off a bridge whose road crosses water near it: routed from the other bank too,
      // the line with fewer bridged points kept (as many, the shorter). The bank nearer the far ends of the roads joining
      // there is the wrong one where a river runs aslant: in seed 3's 8192 world a lane coming from the east bank joined
      // a trade road on the west bank and crossed the river again on a bridge of its own, meeting the trade road's ramp.
      // The other bank is read here, never set: the plan is the same on any number of threads.)
      for (int e = 0; e < 2; e++) {
         double[] other = this.bank[chain.get(e == 0 ? 0 : chain.size() - 1)];
         if (other == null || t.line == null || !bridgedNear(t.line, e == 0)) {
            continue;
         }

         Trunk o = this.routeOne(r, above, e == 0 ? other : from, e == 0 ? to : other);
         if (o.line != null && better(o.line, t.line)) {
            t = o;
            from = e == 0 ? other : from;
            to = e == 0 ? to : other;
         }
      }

      if (this.routed != null) {
         this.routed.incrementAndGet();
      }

      return t;
   }

   /** 1n.4: whether a bridge or its ramps lie within RoadMerge.BRIDGE blocks of a line's start (else its end). */
   private static boolean bridgedNear(RoadLine line, boolean start) {
      double walked = 0.0;
      for (int k = 0; k < line.size() && walked <= RoadMerge.BRIDGE; k++) {
         int i = start ? k : line.size() - 1 - k;
         if (Profile.bridged(line.flag[i])) {
            return true;
         }

         if (k > 0) {
            int j = start ? i - 1 : i + 1;
            walked += Fast.hypot(line.x[i] - line.x[j], line.z[i] - line.z[j]);
         }
      }

      return false;
   }

   /** 1n.4: whether line a has fewer bridged points than b, or as many and is shorter. */
   private static boolean better(RoadLine a, RoadLine b) {
      int na = 0;
      int nb = 0;
      for (int k = 0; k < a.size(); k++) {
         na += Profile.bridged(a.flag[k]) ? 1 : 0;
      }

      for (int k = 0; k < b.size(); k++) {
         nb += Profile.bridged(b.flag[k]) ? 1 : 0;
      }

      return na != nb ? na < nb : a.length() < b.length();
   }

   /** One road routed between the points given (routeOne). */
   private Trunk routeOne(int r, BitSet above, double[] from, double[] to) {
      Network.Road road = this.network.roads.get(r);
      List<Integer> chain = road.nodes();
      double[][] ends = {from.clone(), to.clone()};
      Route.Cost strict = this.cost(above, this.joined(r), true, ends);
      Route.Cost cost = this.cost(above, this.joined(r), false, ends);
      long t0 = System.nanoTime();
      // (1h.16: the band dear first, as Route.find routes: round wide water, else across it, the coarse line where the fine
      // search fails. Most roads keep off the bands so; one whose route still crosses one is searched again with the band
      // closed, across wide water if its route had to be, and keeps the way round if one is found. An end in a band, of a
      // settlement it does not join or of a structure, has none: not searched for. The 4096 hold run of 2026-11-13: the
      // band closed first failed on 29 of 154 roads, most of them for wide water or a fine search failing anyway, each
      // opening all it could before the dear route was searched.)
      java.util.Set<Integer> joined = this.joined(r);
      int shutBy = Math.max(this.banded(from[0], from[1], joined), this.banded(to[0], to[1], joined));
      boolean across = false;
      int[] ended = {Route.FOUND};
      List<double[]> route = Route.find(this.land, from, to, road.cls(), cost, false, false, Route.CAP);
      if (route.isEmpty()) {
         across = true;
         route = Route.find(this.land, from, to, road.cls(), cost, true, false, Route.CAP, 256.0, ended);
      }

      // (1n.16: a search that gave up at its cap, again on rough cells; one shut in has no way at all.)
      boolean roughly = false;
      if (route.isEmpty() && ended[0] == Route.CAPPED && this.rough) {
         route = Route.rough(this.land, from, to, road.cls(), cost, ended);
         roughly = !route.isEmpty();
      }

      int in = this.band <= 1.0 ? 0 : this.inBand(route, joined);
      boolean tried = false;
      if (in > 0 && shutBy == 0) {
         tried = true;
         List<double[]> round = Route.find(this.land, from, to, road.cls(), strict, across, true, Route.ROUND_CAP);
         if (!round.isEmpty()) {
            route = round;
            in = this.inBand(round, joined);
         }
      }

      boolean near = in > 0;
      route = this.cutGateLoops(route, road.cls(), chain);
      if (!route.isEmpty()) {
         from = route.get(0);
         to = route.get(route.size() - 1);
      }

      RoadLine line = RoadStore.line(route, road.cls(), this.ground, this::clearOfLots);
      Trunk t = new Trunk(r, road.cls(), from, to, route, line, System.nanoTime() - t0);
      t.near = near;
      t.why = !near ? 0 : shutBy > 0 ? shutBy : 3;
      t.tried = tried;
      t.banded = in;
      t.lost = line == null ? ended[0] : Route.FOUND;
      t.rough = roughly && line != null;
      t.across = across && line != null;
      return t;
   }

   /**
    * The 36th list's 1h.7: the lighthouses' tracks, each from its door to the nearest point of the roads routed, a TRACK
    * routed as the roads are (on the roads at half price, the band round every settlement and structure dear; round wide
    * water, else across it), side by side on `threads`; null where no road lies within `reach` or no way is found.
    */
   public List<RoadLine> spurs(List<double[]> doors, double reach, int threads) {
      BitSet roads = new BitSet(this.w * this.h);
      List<RoadLine> lines = new ArrayList<>();
      for (Trunk t : this.trunks) {
         if (t != null && t.line != null) {
            this.stamp(roads, t.line);
            lines.add(t.line);
         }
      }

      Route.Cost cost = this.cost(roads, java.util.Set.of(), false);
      List<Callable<RoadLine>> jobs = new ArrayList<>();
      for (double[] door : doors) {
         jobs.add(() -> {
            double[] to = null;
            double best = reach;
            for (RoadLine l : lines) {
               for (int i = 0; i < l.size(); i++) {
                  double d = Fast.hypot(l.x[i] - door[0], l.z[i] - door[1]);
                  if (d < best) {
                     best = d;
                     to = new double[]{l.x[i], l.z[i]};
                  }
               }
            }

            if (to == null) {
               return null;
            }

            List<double[]> route = Route.find(this.land, door, to, RoadClass.TRACK, cost, false, false, Route.CAP);
            if (route.isEmpty()) {
               route = Route.find(this.land, door, to, RoadClass.TRACK, cost, true, false, Route.CAP);
            }

            return route.isEmpty() ? null : RoadStore.line(route, RoadClass.TRACK, this.ground);
         });
      }

      // (The caller's Route.SPLIT_ON on the routing threads: a test's switch, LIST-40's batch.)
      boolean split = Route.SPLIT_ON.get();
      ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
         Thread t = new Thread(() -> {
            Route.SPLIT_ON.set(split);
            r.run();
         }, "Settlements2-roads");
         t.setDaemon(true);
         return t;
      });
      try {
         List<RoadLine> out = new ArrayList<>();
         for (Future<RoadLine> f : pool.invokeAll(jobs)) {
            out.add(f.get());
         }

         return out;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new IllegalStateException("lighthouse tracks stopped", e);
      } catch (ExecutionException e) {
         throw new IllegalStateException("lighthouse tracks failed", e.getCause());
      } finally {
         pool.shutdownNow();
      }
   }

   /** A road this near a gate road's far end (or a road starting there) counts as leaving that gate. */
   static final double GATE_NEAR = 12.0;
   /** A gate road's spur reaches a road within this many blocks of its end. */
   static final double GATE_REACH = 1500.0;

   /**
    * The 39th list's 1k.14 (the user: "all settlement gate path should get 1 atleast 1 road connected to it"): the far end
    * of each of a walled settlement's gate roads (PlanCost.ends of a plan with roads) that no road routed leaves from or
    * passes within GATE_NEAR gets a spur of its settlement's road class (lane when it has none) to the nearest point of
    * the roads routed within GATE_REACH (the roads at half price, round wide water else across, as rejoin does). Side by
    * side on `threads`, each in its own slot, in the order of the sites and their ends: the same plan on any number of
    * threads. Roads and the plans are not changed; null entries are left out.
    */
   public List<RoadLine> gateSpurs(int threads) {
      List<RoadLine> lines = new ArrayList<>();
      BitSet roads = new BitSet(this.w * this.h);
      for (Trunk t : this.trunks) {
         if (t != null && t.line != null && t.cls != RoadClass.PILLAGER) {
            lines.add(t.line);
            this.stamp(roads, t.line);
         }
      }

      List<double[]> ends = new ArrayList<>();
      List<Integer> owner = new ArrayList<>();
      for (Atlas.Site s : this.atlas.sites) {
         // (A pillagers' site has its own tracks.)
         if (Network.classOf(s.tier()) == null) {
            continue;
         }

         List<double[]> es = this.gateEnds.get(s.id());
         for (int k = 0; k < es.size(); k++) {
            double[] e = es.get(k);
            if (!leaves(e, lines) && !joins(this.gateWays.get(s.id()).get(k), lines)) {
               ends.add(e);
               owner.add(s.id());
            }
         }
      }

      if (ends.isEmpty() || lines.isEmpty()) {
         return new ArrayList<>();
      }

      List<Callable<RoadLine>> jobs = new ArrayList<>();
      for (int k = 0; k < ends.size(); k++) {
         double[] from = ends.get(k);
         int site = owner.get(k);
         jobs.add(() -> {
            double[] to = null;
            double best = GATE_REACH;
            for (RoadLine l : lines) {
               for (int i = 0; i < l.size(); i++) {
                  double d = Fast.hypot(l.x[i] - from[0], l.z[i] - from[1]);
                  if (d < best) {
                     best = d;
                     to = new double[]{l.x[i], l.z[i]};
                  }
               }
            }

            if (to == null) {
               return null;
            }

            RoadClass cls = Network.classOf(this.sites.get(site).tier());
            Route.Cost cost = this.cost(roads, java.util.Set.of(site), false);
            List<double[]> route = Route.find(this.land, from, to, cls, cost, false, false, Route.CAP);
            if (route.isEmpty()) {
               route = Route.find(this.land, from, to, cls, cost, true, false, Route.CAP);
            }

            return RoadStore.line(route, cls, this.ground, this::clearOfLots);
         });
      }

      // (The caller's Route.SPLIT_ON on the routing threads: a test's switch, LIST-40's batch.)
      boolean split = Route.SPLIT_ON.get();
      ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
         Thread t = new Thread(() -> {
            Route.SPLIT_ON.set(split);
            r.run();
         }, "Settlements2-roads");
         t.setDaemon(true);
         return t;
      });
      try {
         List<RoadLine> out = new ArrayList<>();
         for (Future<RoadLine> f : pool.invokeAll(jobs)) {
            RoadLine l = f.get();
            if (l != null) {
               out.add(l);
            }
         }

         return out;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new IllegalStateException("gate spurs stopped", e);
      } catch (ExecutionException e) {
         throw new IllegalStateException("gate spurs failed", e.getCause());
      } finally {
         pool.shutdownNow();
      }
   }

   /** Whether a road of `lines` starts or ends, or has a point, within GATE_NEAR of a gate road's end. */
   static boolean leaves(double[] end, List<RoadLine> lines) {
      for (RoadLine l : lines) {
         for (int i = 0; i < l.size(); i++) {
            if (Fast.hypot(l.x[i] - end[0], l.z[i] - end[1]) <= GATE_NEAR) {
               return true;
            }
         }
      }

      return false;
   }

   /** Per-thread switch for tests (on in the world): 1m.27's gate-road-only starts. */
   public static final ThreadLocal<Boolean> GATE_STARTS = ThreadLocal.withInitial(() -> true);
   /** Per-thread switch for tests (on in the world): LIST-40 1n.1's gate fronts for a walled town with no road out. */
   public static final ThreadLocal<Boolean> GATE_FRONTS = ThreadLocal.withInitial(() -> true);
   /** How far out from an outer gate a walled town with no road out has its roads start (blocks): past a moat's band. */
   static final double GATE_OUT = 32.0;

   /**
    * Where roads start at a walled town whose plan has no road out of its gates (LIST-40 1n.1: in RoadWallTest a market
    * town on the new coast-and-rivers atlas had none, so its roads started at its streets' far ends inside the wall, and a
    * trade road ran 111 blocks over the wall and its moat to reach one): GATE_OUT out from each outer gate, away from the
    * town's middle. Empty with no outer wall or gate.
    */
   static List<double[]> gateFronts(com.settlements2.core.city.CityPlan plan) {
      List<double[]> out = new ArrayList<>();
      for (com.settlements2.core.city.CityPlan.Wall w : plan.walls()) {
         if (!"outer".equals(w.kind()) || w.gates() == null) {
            continue;
         }

         for (double[] g : w.gates()) {
            double dx = g[0] - plan.centreX();
            double dz = g[1] - plan.centreZ();
            double d = Fast.hypot(dx, dz);
            if (d > 1e-6) {
               out.add(new double[]{g[0] + dx / d * GATE_OUT, g[1] + dz / d * GATE_OUT});
            }
         }
      }

      return out;
   }

   /**
    * Where roads between settlements may start at a settlement (1m.27, spot 2, "roads not connecting to the wall gates": in
    * the save two royal roads ended in a town's outer fields, at the far ends of its hamlets' ways, with no paving on to a
    * gate; of 97 roads out of 12 walled test towns 58 were such ways, not gate roads): a walled town's gate roads' far ends
    * only, where GateStretch paves on to the gate; else every road's far end (PlanCost.ends).
    */
   static List<double[]> starts(com.settlements2.core.city.CityPlan plan) {
      List<List<double[]>> gates = GATE_STARTS.get() ? GateStretch.gateRoads(plan) : List.of();
      if (gates.isEmpty()) {
         // (LIST-41 1o.11, the user: "roads not connecting to wall gates, fix that", a walled town by the sea whose road ended
         // short of its gate while the gate's own path ran on to the beach: a town with roads of its streets' but none out of a
         // gate had its roads start at those streets' far ends. Now from its outer gates' fronts whenever no gate road is
         // planned, as when it has no road at all, LIST-40 1n.1.)
         List<double[]> fronts = GATE_FRONTS.get() && (GATE_STARTS.get() || plan.roads().isEmpty()) ? gateFronts(plan) : List.of();
         return !fronts.isEmpty() ? fronts : PlanCost.ends(plan);
      }

      List<double[]> out = new ArrayList<>();
      for (List<double[]> g : gates) {
         out.add(g.get(g.size() - 1));
      }

      return out;
   }

   /** 1m.27: whether a road of `lines` ends within GATE_NEAR of any point of a town's way (a road cut by GateCut joins it so). */
   static boolean joins(List<double[]> way, List<RoadLine> lines) {
      if (way.size() < 2) {
         return false;
      }

      for (RoadLine l : lines) {
         for (int k : new int[]{0, l.size() - 1}) {
            if (l.size() > 0 && GateStretch.onLine(l.x[k], l.z[k], way)[2] <= GATE_NEAR) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * 1m.27 (GateCut): the route cut at either end where it comes back past the gate road it starts at, unless a junction
    * of its own (another road joining it) lies on the part cut off.
    */
   private List<double[]> cutGateLoops(List<double[]> route, RoadClass cls, List<Integer> chain) {
      if (route.size() < 2) {
         return route;
      }

      List<double[]> r = route;
      for (int side = 0; side < 2; side++) {
         int node = side == 0 ? chain.get(0) : chain.get(chain.size() - 1);
         int site = this.network.nodes.get(node).site();
         if (site >= 0 && !this.gateRoads.get(site).isEmpty()) {
            GateCut.Cut c = GateCut.cut(r, RoadStore.line(r, cls, this.ground), this.gateRoads.get(site), this.gateWalls.get(site));
            if (c != null && !this.junctionBefore(r, c.from(), chain)) {
               r = c.route();
            }
         }

         r = new ArrayList<>(r);
         java.util.Collections.reverse(r);
      }

      return r;
   }

   /** Whether a junction of the chain (its inner nodes) lies nearest a point of the route before index `from`. */
   private boolean junctionBefore(List<double[]> route, int from, List<Integer> chain) {
      for (int k = 1; k + 1 < chain.size(); k++) {
         int node = chain.get(k);
         Network.Node n = this.network.nodes.get(node);
         double[] at = this.at[node] != null ? this.at[node] : new double[]{n.x(), n.z()};
         int best = 0;
         double bd = Double.MAX_VALUE;
         for (int q = 0; q < route.size(); q++) {
            double d = Fast.hypot(route.get(q)[0] - at[0], route.get(q)[1] - at[1]);
            if (d < bd) {
               bd = d;
               best = q;
            }
         }

         if (best < from) {
            return true;
         }
      }

      return false;
   }

   /** Where a road starts at a node, heading for the next: the edge of a settlement's land, or the junction's point. */
   private double[] end(int node, int next) {
      Network.Node n = this.network.nodes.get(node);
      if (n.site() < 0) {
         return this.at[node] != null ? this.at[node] : new double[]{n.x(), n.z()};
      }

      // (With its plan known: the end of its road nearest the next node.)
      List<double[]> ends = this.starts.get(n.site());
      if (!ends.isEmpty()) {
         Network.Node m = this.network.nodes.get(next);
         double[] best = ends.get(0);
         for (double[] e : ends) {
            if (Fast.hypot(e[0] - m.x(), e[1] - m.z()) < Fast.hypot(best[0] - m.x(), best[1] - m.z())) {
               best = e;
            }
         }

         return best.clone();
      }

      return gate(this.atlas, this.network, node, next);
   }

   /** A site's plan as a road's cost (null without one), for the tests. */
   public PlanCost cost(int site) {
      return this.costs[site];
   }

   /**
    * Where a road from a settlement's node leaves its land, heading for the next node: from the atlas and the network
    * alone (the next node where the network put it, not where routing moved it), so a town's last stretch can be routed
    * as soon as its own plan is made, whether or not the roads between the towns are routed yet.
    */
   public static double[] gate(Atlas atlas, Network network, int node, int next) {
      Network.Node n = network.nodes.get(node);
      Network.Node m = network.nodes.get(next);
      return ring(atlas.territory(atlas.sites.get(n.site())), m.x(), m.z());
   }

   /** The last point of a settlement's land on the way from its middle toward a point (4 blocks a step). */
   static double[] ring(Territory t, double towardX, double towardZ) {
      double dx = towardX - t.x();
      double dz = towardZ - t.z();
      double d = Fast.hypot(dx, dz);
      if (d < 1e-6) {
         return new double[]{t.x(), t.z()};
      }

      double ux = dx / d;
      double uz = dz / d;
      double last = 0.0;
      for (double s = 4.0; s <= t.reach(); s += 4.0) {
         if (!t.owns(t.x() + ux * s, t.z() + uz * s, 0.0)) {
            break;
         }

         last = s;
      }

      return new double[]{t.x() + ux * last, t.z() + uz * last};
   }

   /** The junctions along a routed road moved onto its line (the nearest point); left where they were with no line. */
   private void snap(int r) {
      List<Integer> chain = this.network.roads.get(r).nodes();
      RoadLine line = this.trunks[r].line;
      for (int k = 1; k + 1 < chain.size(); k++) {
         int node = chain.get(k);
         Network.Node n = this.network.nodes.get(node);
         if (line == null) {
            this.at[node] = new double[]{n.x(), n.z()};
            continue;
         }

         int best = 0;
         double bd = Double.MAX_VALUE;
         // (1o.15/1o.17: nearest the far ends of the roads joining here, when there are any; else nearest the node's point.)
         List<double[]> far = this.joinNear ? this.farEnds(node, r) : List.of();
         for (int i = 0; i < line.size(); i++) {
            double d = 0.0;
            for (double[] f : far) {
               d += Fast.hypot(f[0] - line.x[i], f[1] - line.z[i]);
            }

            if (far.isEmpty()) {
               d = (line.x[i] - n.x()) * (line.x[i] - n.x()) + (line.z[i] - n.z()) * (line.z[i] - n.z());
            }

            if (d < bd) {
               bd = d;
               best = i;
            }
         }

         if (this.offBridges && this.nearBridge(line, best)) {
            // (1n.4: off its bridge and ramps, on the bank toward the roads joining there: a road joining on the bridge ran
            // under its deck, and one joining on the wrong bank crossed the same water again on a bridge of its own.)
            int a = best;
            while (a >= 0 && this.nearBridge(line, a)) {
               a--;
            }

            int b = best;
            while (b < line.size() && this.nearBridge(line, b)) {
               b++;
            }

            int pick = -1;
            double pd = Double.MAX_VALUE;
            for (int c : new int[]{a, b}) {
               double d = c < 0 || c >= line.size() ? Double.MAX_VALUE : this.joining(node, r, line.x[c], line.z[c]);
               if (d < pd) {
                  pd = d;
                  pick = c;
               }
            }

            int other = pick == a ? b : a;
            this.bank[node] = pick >= 0 && other >= 0 && other < line.size() ? new double[]{line.x[other], line.z[other]} : null;
            best = pick >= 0 ? pick : best;
         } else {
            this.bank[node] = null;
         }

         this.at[node] = new double[]{line.x[best], line.z[best]};
      }
   }

   /** 1o.15/1o.17: the points ({x, z}) of the far ends of the roads other than r that end at junction `node`. */
   private List<double[]> farEnds(int node, int r) {
      List<double[]> out = new ArrayList<>();
      for (int q = 0; q < this.network.roads.size(); q++) {
         List<Integer> chain = this.network.roads.get(q).nodes();
         if (q == r || chain.get(0) != node && chain.get(chain.size() - 1) != node) {
            continue;
         }

         // (Where the road really starts there: a settlement's gate road's tip nearest the junction, not its middle.)
         out.add(this.end(chain.get(0) == node ? chain.get(chain.size() - 1) : chain.get(0), node));
      }

      return out;
   }

   /**
    * 1n.4: how far x, z is from the far ends of the roads ending at junction `node` of road r (added up); from the
    * junction's own point where none does.
    */
   private double joining(int node, int r, double x, double z) {
      double sum = 0.0;
      boolean any = false;
      for (int q = 0; q < this.network.roads.size(); q++) {
         List<Integer> chain = this.network.roads.get(q).nodes();
         if (q == r || chain.get(0) != node && chain.get(chain.size() - 1) != node) {
            continue;
         }

         Network.Node far = this.network.nodes.get(chain.get(0) == node ? chain.get(chain.size() - 1) : chain.get(0));
         sum += Fast.hypot(far.x() - x, far.z() - z);
         any = true;
      }

      Network.Node n = this.network.nodes.get(node);
      return any ? sum : Fast.hypot(n.x() - x, n.z() - z);
   }

   /**
    * LIST-40 1n.4: whether point i of a road lies on a bridge or its ramps, or within the width of the widest road (and a
    * block) of one: a road joining there would run under its deck.
    */
   private boolean nearBridge(RoadLine line, int i) {
      int reach = RoadClass.ROYAL.width + 1;
      for (int k = Math.max(0, i - reach); k <= Math.min(line.size() - 1, i + reach); k++) {
         if (Profile.bridged(line.flag[k])) {
            return true;
         }
      }

      return false;
   }

   /** The cells within a road's half width (and one cell) of its line. */
   private void stamp(BitSet set, RoadLine line) {
      int r = (int)Math.ceil((RoadOptions.world().width(line.cls) * 0.5 + CELL) / CELL);
      int lastI = Integer.MIN_VALUE;
      int lastJ = Integer.MIN_VALUE;
      for (int k = 0; k < line.size(); k++) {
         int ci = (int)Math.floor((line.x[k] - this.x0) / CELL);
         int cj = (int)Math.floor((line.z[k] - this.z0) / CELL);
         if (ci == lastI && cj == lastJ) {
            continue;
         }

         lastI = ci;
         lastJ = cj;
         for (int i = Math.max(0, ci - r); i <= Math.min(this.w - 1, ci + r); i++) {
            for (int j = Math.max(0, cj - r); j <= Math.min(this.h - 1, cj + r); j++) {
               set.set(i * this.h + j);
            }
         }
      }
   }

   /** The raster cell of a point, or -1 off it. */
   private int cell(double x, double z) {
      int i = (int)Math.floor((x - this.x0) / CELL);
      int j = (int)Math.floor((z - this.z0) / CELL);
      return i < 0 || j < 0 || i >= this.w || j >= this.h ? -1 : i * this.h + j;
   }

   /** Whether a point lies in a cell kept off for a structure (1h.16; for the tests). */
   boolean byStructure(double x, double z) {
      int c = this.cell(x, z);
      return c >= 0 && this.keep.get(c);
   }

   /** Whether a point is deeper than NOGO in some settlement's land (for the tests). */
   public boolean kept(double x, double z) {
      int c = this.cell(x, z);
      return c >= 0 && this.nogo.get(c);
   }
}
