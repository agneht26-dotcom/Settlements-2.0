/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.settlements2.core.Fast;
import com.settlements2.S2Config;
import com.settlements2.core.road.Network;
import com.settlements2.core.road.RoadClass;
import com.settlements2.core.road.RoadLine;
import com.settlements2.core.road.RoadMerge;
import com.settlements2.core.road.RoadPlan;
import com.settlements2.core.road.RoadStore;
import com.settlements2.core.terrain.RasterTerrain;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.Loading;
import com.settlements2.world.PlanService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The roads of the overworld (docs/ROADS.md §11.7 and §11.12): when a new world is made, after every settlement in the
 * radius is planned, the road network over the same area is planned and routed over the land with every settlement's
 * plan known (RoadPlan), its own bar on the loading screen ("Roads: 120 of 512 roads planned"), the screen held until it
 * is done (R17, the user: "wait for everything"), and saved with the world (RoadStore, data/settlements2_roads.dat). On
 * a later start the roads are read back and made again, the same to the bit; a world made before Roads was installed has
 * none (R11). Runs on the server thread as the overworld loads, before its spawn chunks; the routing itself on threads of
 * its own. Step 5 builds the roads into the chunks.
 */
public final class RoadService {
   private static volatile ServerLevel started;
   private static volatile ServerLevel planned;
   /** The world's roads once they are planned or read back (empty before; step 5 builds them). */
   private static volatile List<RoadLine> lines = List.of();
   /** The land as it will be with every settlement built (the roads' heights), once the towns are planned. */
   private static volatile com.settlements2.core.road.FutureGround future;
   /** The thread routing or remaking the roads (stopped with the server). */
   private static volatile Thread working;
   /** 1h.7: a new world's lighthouses and their tracks (found on the planning thread before its job completes). */
   private static volatile Lit lit = Lit.NONE;

   /** The lighthouses found for a new world and their tracks, one for each. */
   record Lit(List<com.settlements2.core.road.Lighthouses.Site> sites, List<RoadLine> tracks, List<com.settlements2.core.road.RoadsideDocks.Site> docks) {
      static final Lit NONE = new Lit(List.of(), List.of(), List.of());

      Lit(List<com.settlements2.core.road.Lighthouses.Site> sites, List<RoadLine> tracks) {
         this(sites, tracks, List.of());
      }
   }

   private RoadService() {
   }

   /**
    * The area the roads are planned over: Settlements 2's radius when it is installed (its config's "radius"; the roads
    * join its settlements), else this mod's own (R15).
    */
   public static int radius() {
      return net.neoforged.fml.ModList.get().isLoaded("settlements2") ? S2Config.RADIUS.get() : RoadsConfig.RADIUS.get();
   }

   /** The world's roads, smoothed and with their heights: empty until they are planned (a new world) or read back. */
   public static List<RoadLine> lines() {
      return lines;
   }

   /** The roads without the towns' gate stretches (GateStretch: no inns, camps or furniture of their own). */
   static List<RoadLine> trunks(List<RoadLine> all) {
      List<RoadLine> out = new ArrayList<>(all.size());
      for (RoadLine l : all) {
         if (!l.gate) {
            out.add(l);
         }
      }

      return out;
   }

   /** Early in the level's loading (HIGH): the towns' planning started and the Roads bar put up, under the Settlements bar. */
   public static void start(ServerLevel level) {
      if (started == level) {
         return;
      }

      started = level;
      lines = List.of();
      if (!S2Config.ENABLED.get()) {
         Roads.LOGGER.info("Settlements 2.0: Roads: Settlements 2 is switched off in its config, so there are no settlements to join");
         return;
      }

      // The towns first: started here (it is the same planning Settlements 2's own handler starts; whichever comes first
      // starts it), so the Roads bar is on the screen from the start, under the Settlements bar.
      PlanService.start(level);
      if (!PlanService.newWorld()) {
         // (An existing world keeps the roads it was made with, read back from it. A world made before Roads was
         // installed gets none, R11.)
         load(level);
         return;
      }

      if (S2Config.WAIT_WHILE_LOADING.get() && !com.settlements2.Smoke.skipsHold()) {
         Loading.stage("Roads", "roads planned").note("waiting for the settlements");
      }
   }

   /**
    * Last in the level's loading (LOWEST, after every other mod's setup): waits for the towns (the same wait Settlements
    * 2's own last handler makes, whichever runs first), then plans the roads, the loading screen held.
    */
   public static void plan(ServerLevel level) {
      if (planned == level || started != level || !S2Config.ENABLED.get() || !PlanService.newWorld()) {
         return;
      }

      planned = level;
      lit = Lit.NONE;
      if (com.settlements2.Smoke.skipsHold()) {
         // (The plain smoke run plans only its own town: no roads. runHoldSmoke plans them all, as the game does.)
         return;
      }

      // (1h.10: the new world takes the settings as the config has them now, and keeps them, saved with its roads.)
      com.settlements2.core.road.RoadOptions.world(RoadsConfig.options());
      Roads.LOGGER.info("Settlements 2.0: Roads: this world's settings: {}", com.settlements2.core.road.RoadOptions.world().encode());

      boolean wait = S2Config.WAIT_WHILE_LOADING.get();
      Loading.Stage stage = wait ? Loading.stage("Roads", "roads planned") : null;
      PlanService.holdNewWorld(level);
      Atlas atlas = PlanService.atlas();
      RasterTerrain land = PlanService.terrain();
      hubsOffTowns(atlas);
      if (atlas == null || land == null) {
         if (stage != null) {
            stage.note("").finish();
         }

         return;
      }

      // (As many threads as the towns were planned on: the cores less two, eight at most, while the screen waits; four at
      // most beside the game when it does not. The setting planThreads overrides both.)
      int cores = Runtime.getRuntime().availableProcessors();
      int threads = S2Config.PLAN_THREADS.get() > 0 ? S2Config.PLAN_THREADS.get() : wait ? Math.max(1, Math.min(8, cores - 2)) : Math.max(1, Math.min(4, cores / 2));
      MinecraftServer server = level.getServer();
      AtomicInteger total = new AtomicInteger();
      AtomicInteger routed = new AtomicInteger();
      long t0 = System.nanoTime();
      CompletableFuture<RoadPlan> job = new CompletableFuture<>();
      Thread thread = new Thread(() -> {
         try {
            Network network = Network.plan(Network.places(atlas), land);
            total.set(network.roads.size());
            // (Each town's plan as it was built: every one is made by now while the screen waited; else waited for here.
            // The roads' heights over the land as it will be, each town's ground shaped as its plan shapes it.)
            List<com.settlements2.core.world.GroundPlan> grounds = new ArrayList<>();
            for (Atlas.Site s : atlas.sites) {
               // (The world closing: not every town planned for the roads now, 1m.1.)
               if (PlanService.closing()) {
                  throw new java.util.concurrent.CancellationException("the world closed while the roads were planned");
               }

               BuildPlan b = PlanService.plan(s);
               if (b != null) {
                  grounds.add(b.ground);
               }
            }

            future = new com.settlements2.core.road.FutureGround(land, grounds);
            // (1h.16, the pick "All structures": the world's own structures near the roads' ways foreseen, kept off.)
            StructureKeep.Found found = StructureKeep.boxes(level, network, land, threads);
            Roads.LOGGER.info("Settlements 2.0: Roads: {} structures foreseen near the roads' ways ({} starts of {} candidate chunks, {} ground boxes) in {} ms;"
               + " placements not foreseen: {}", found.structures(), found.starts(), found.candidates(), found.boxes().size(), found.ms(), found.skipped());
            RoadPlan routedPlan = RoadPlan.route(atlas, network, land, threads, id -> {
               BuildPlan b = PlanService.plan(atlas.sites.get(id));
               return b == null ? null : b.plan;
            }, routed, future, found.boxes());
            // (1h.7, the pick "Headlands": the lighthouses near the roads, each with its track from the nearest.)
            Lit lights = lighthouses(level, atlas, land, routedPlan, found.boxes(), threads);
            // (1h.5, the user's picks of 2026-11-18: the roadside docks by the sea or a wide river, each with its track.)
            Lit docks = docks(level, atlas, land, routedPlan, found.boxes(), threads, lights.sites());
            // (The 39th list's 1k.14: a road from each gate road that no road leaves, kept and saved with the tracks.)
            List<RoadLine> withSpurs = new ArrayList<>(lights.tracks());
            withSpurs.addAll(docks.tracks());
            List<RoadLine> gateSpurs = routedPlan.gateSpurs(threads);
            withSpurs.addAll(gateSpurs);
            Roads.LOGGER.info("Settlements 2.0: Roads: {} spurs from gate roads no road left", gateSpurs.size());
            lit = new Lit(lights.sites(), List.copyOf(withSpurs), docks.docks());
            job.complete(routedPlan);
         } catch (Throwable e) {
            job.completeExceptionally(e);
         }
      }, "Settlements2-roads-plan");
      thread.setDaemon(true);
      working = thread;
      thread.start();
      if (stage != null) {
         stage.note("");
         Loading.hold(stage, () -> job.isDone() || !server.isRunning(), () -> stage.total(total.get()).done(routed.get()), 15L * 60L * 1000L, 15_000L,
            line -> Roads.LOGGER.info("Settlements 2.0: {}", line));
         if (!server.isRunning()) {
            thread.interrupt();
            return;
         }
      }

      if (job.isDone()) {
         done(level, atlas, job, t0, threads, land);
      } else {
         // (Not waited for, or the wait gave up: kept and saved once it is done, on the server thread.)
         job.whenComplete((p, e) -> {
            if (server.isRunning()) {
               server.execute(() -> done(level, atlas, job, t0, threads, land));
            }
         });
      }
   }

   /**
    * 1h.7 (the user's pick "Headlands", docs/picks/list36-roads-2026-11-13.json): the lighthouses near the roads routed
    * (Lighthouses.find: off every town's ground, the structures and the roads) and each one's track from its door to the
    * nearest road (RoadPlan.spurs); one whose track is not found is left out.
    */
   private static Lit lighthouses(ServerLevel level, Atlas atlas, RasterTerrain land, RoadPlan plan, List<int[]> keep, int threads) {
      long t0 = System.nanoTime();
      for (int k = 0; k < com.settlements2.core.road.Lighthouses.WHY.length(); k++) {
         com.settlements2.core.road.Lighthouses.WHY.set(k, 0L);
      }

      List<RoadLine> routes = new ArrayList<>();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t != null && t.line != null) {
            routes.add(t.line);
         }
      }

      // (Off every pillagers' and pirates' site's land by Atlas.ROADSIDE_FOE_GAP, 1m.33; the docks too.)
      com.settlements2.core.road.Lighthouses.Found found = com.settlements2.core.road.Lighthouses.find(land, routes,
         b -> Roadside.free(atlas, new double[]{b[0], b[1], b[2], b[3]}, Roadside.TOWN_GAP) && !kept(keep, b, 8)
            && !atlas.nearFoe(new double[]{b[0], b[1], b[2], b[3]}, Atlas.ROADSIDE_FOE_GAP), com.settlements2.core.road.RoadOptions.world(),
         level.getSeed(), threads);
      long t1 = System.nanoTime();
      List<double[]> doors = new ArrayList<>();
      for (com.settlements2.core.road.Lighthouses.Site s : found.sites()) {
         doors.add(s.door());
      }

      List<RoadLine> tracks = plan.spurs(doors, com.settlements2.core.road.Lighthouses.TRACK_MAX * 1.5, threads);
      List<com.settlements2.core.road.Lighthouses.Site> sites = new ArrayList<>();
      List<RoadLine> made = new ArrayList<>();
      StringBuilder where = new StringBuilder();
      long blocks = 0L;
      for (int k = 0; k < found.sites().size(); k++) {
         if (tracks.get(k) != null) {
            com.settlements2.core.road.Lighthouses.Site s = found.sites().get(k);
            sites.add(s);
            made.add(tracks.get(k));
            blocks += Math.round(tracks.get(k).length());
            where.append(where.length() == 0 ? "" : "; ").append(s.x()).append(", ").append(s.z());
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: {} lighthouses on the headlands near the roads ({} places tried, {} headlands, {} far enough apart and clear,"
         + " {} with no track found; tracks {} blocks) in {} ms (the headlands {} ms): {}", sites.size(), found.tried(), found.headlands(), found.sites().size(),
         found.sites().size() - sites.size(), blocks, (System.nanoTime() - t0) / 1_000_000L, (t1 - t0) / 1_000_000L, where);
      java.util.concurrent.atomic.AtomicLongArray w = com.settlements2.core.road.Lighthouses.WHY;
      Roads.LOGGER.info("Settlements 2.0: Roads: lighthouse places looked at closely (each by the sea, and 8 round it): not by the sea {}, the middle wet or"
         + " low {}, the plot or its shore wet {}, rough {}, the sea on too few rays {}, an island {}, the land on two sides or more {}, no way in on land {},"
         + " headlands {}; rays meeting water: the sea {}, an ocean a little further out {}, a lake or river {}", w.get(0), w.get(1), w.get(2), w.get(3), w.get(4),
         w.get(5), w.get(6), w.get(7), w.get(8), w.get(9), w.get(10), w.get(11));
      return new Lit(List.copyOf(sites), List.copyOf(made));
   }

   /**
    * 1h.5 (the user's picks of 2026-11-18, docs/picks/roadside-docks-2026-11-18.json): the roadside docks near the roads
    * routed (RoadsideDocks.find: off every town's ground, the structures, the roads and the lighthouses) and each one's
    * track from its lane's foot to the nearest road (RoadPlan.spurs); one whose track is not found is left out.
    */
   private static Lit docks(ServerLevel level, Atlas atlas, RasterTerrain land, RoadPlan plan, List<int[]> keep, int threads,
      List<com.settlements2.core.road.Lighthouses.Site> lights) {
      long t0 = System.nanoTime();
      List<RoadLine> routes = new ArrayList<>();
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t != null && t.line != null) {
            routes.add(t.line);
         }
      }

      com.settlements2.core.road.RoadsideDocks.Found found = com.settlements2.core.road.RoadsideDocks.find(land, routes,
         b -> Roadside.free(atlas, new double[]{b[0], b[1], b[2], b[3]}, Roadside.TOWN_GAP) && !kept(keep, b, 8)
            && !com.settlements2.core.road.Lighthouses.meets(lights, new double[]{b[0], b[1], b[2], b[3]}, Roadside.TOWN_GAP)
            && !atlas.nearFoe(new double[]{b[0], b[1], b[2], b[3]}, Atlas.ROADSIDE_FOE_GAP),
         com.settlements2.core.road.RoadOptions.world(), level.getSeed());
      List<double[]> doors = new ArrayList<>();
      for (com.settlements2.core.road.RoadsideDocks.Site s : found.sites()) {
         doors.add(s.door());
      }

      List<RoadLine> tracks = plan.spurs(doors, com.settlements2.core.road.RoadsideDocks.TRACK_MAX * 1.5, threads);
      List<com.settlements2.core.road.RoadsideDocks.Site> sites = new ArrayList<>();
      List<RoadLine> made = new ArrayList<>();
      StringBuilder where = new StringBuilder();
      for (int k = 0; k < found.sites().size(); k++) {
         if (tracks.get(k) != null) {
            com.settlements2.core.road.RoadsideDocks.Site s = found.sites().get(k);
            sites.add(s);
            made.add(tracks.get(k));
            where.append(where.length() == 0 ? "" : "; ").append(s.x()).append(", ").append(s.z()).append(s.river() > 0 ? " (river " + s.river() + ")" : " (sea)");
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: {} roadside docks ({} road points looked out from, {} shores met, {} far enough apart and clear, {} with no"
         + " track found) in {} ms: {}", sites.size(), found.tried(), found.shores(), found.sites().size(), found.sites().size() - sites.size(),
         (System.nanoTime() - t0) / 1_000_000L, where);
      return new Lit(List.of(), List.copyOf(made), List.copyOf(sites));
   }

   /** Whether a box {minX, minZ, maxX, maxZ} comes within `gap` of a structure's kept box (StructureKeep). */
   private static boolean kept(List<int[]> keep, int[] b, int gap) {
      synchronized (keep) {
         for (int[] k : keep) {
            if (b[0] - gap <= k[2] && b[2] + gap >= k[0] && b[1] - gap <= k[3] && b[3] + gap >= k[1]) {
               return true;
            }
         }
      }

      return false;
   }

   /** The routed roads kept and saved with the world (on the server thread). */
   private static void done(ServerLevel level, Atlas atlas, CompletableFuture<RoadPlan> job, long t0, int threads, RasterTerrain land) {
      RoadPlan plan;
      try {
         plan = job.join();
      } catch (RuntimeException e) {
         Roads.LOGGER.error("Settlements 2.0: Roads: the roads could not be planned; this world has none", e.getCause() != null ? e.getCause() : e);
         return;
      }

      if (started != level) {
         return;
      }

      List<RoadLine> out = new ArrayList<>();
      int[] count = new int[RoadClass.values().length];
      long[] length = new long[RoadClass.values().length];
      int failed = 0;
      // (1h.16: the roads with no way round the settlements they do not join and the structures, and their routing time.)
      int near = 0;
      long nearNanos = 0L;
      long allNanos = 0L;
      // (By why, RoadPlan.Trunk.why: an end in a settlement's band, in a structure's, the search round failed; and by class.)
      int[] why = new int[4];
      long[] whyNanos = new long[4];
      int[] nearBy = new int[RoadClass.values().length];
      int tried = 0;
      int round = 0;
      long bandPoints = 0L;
      // (LIST-40 1n.16: the roads not found by why, an end shut in or too far to search even roughly; those found only on
      // rough cells, and those routed across wide water with no way round it found that WideWater ends at each shore: one
      // whose bridges carry it over all its water stays whole and is not counted.)
      int shut = 0;
      int far = 0;
      int roughly = 0;
      int across = 0;
      for (RoadPlan.Trunk t : plan.trunks) {
         if (t == null || t.line == null) {
            failed++;
            shut += t != null && t.lost == com.settlements2.core.road.Route.SHUT ? 1 : 0;
            far += t != null && t.lost == com.settlements2.core.road.Route.CAPPED ? 1 : 0;
            continue;
         }

         roughly += t.rough ? 1 : 0;
         if (t.across) {
            List<RoadLine> pieces = com.settlements2.core.road.WideWater.cut(List.of(t.line), future != null ? future : land);
            across += pieces.size() != 1 || pieces.get(0) != t.line ? 1 : 0;
         }

         near += t.near ? 1 : 0;
         nearNanos += t.near ? t.nanos : 0L;
         why[t.why]++;
         whyNanos[t.why] += t.nanos;
         nearBy[t.cls.ordinal()] += t.near ? 1 : 0;
         tried += t.tried ? 1 : 0;
         round += t.tried && !t.near ? 1 : 0;
         bandPoints += t.banded;
         allNanos += t.nanos;
         out.add(t.line);
         count[t.cls.ordinal()]++;
         length[t.cls.ordinal()] += Math.round(t.line.length());
      }

      // (Roads running side by side made one, step 4d: the lesser one cut there, bending into the greater; the lighthouses'
      // tracks with them, 1h.7.)
      Lit light = lit;
      List<RoadLine> withTracks = new ArrayList<>(out);
      withTracks.addAll(light.tracks());
      RoadMerge.Result merged = RoadMerge.merge(withTracks, future != null ? future : land);
      // (Built from the lines as saved, as a later start reads them: chunks made before and after a restart meet.)
      List<RoadLine> kept = RoadStore.saved(merged.lines());
      // (The 36th list's 1h.37, "Big road to the gate": each town's gate roads a royal or trade road joins, paved as that
      // road to the gate; built with the roads, but no road of their own.)
      List<com.settlements2.core.city.CityPlan> towns = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         if (PlanService.closing()) {
            return;
         }

         BuildPlan b = PlanService.plan(s);
         towns.add(b == null ? null : b.plan);
      }

      List<RoadLine> gates = RoadStore.saved(com.settlements2.core.road.GateStretch.all(towns, kept, future != null ? future : land));
      List<RoadLine> all = new ArrayList<>(kept);
      all.addAll(gates);
      long[] data = RoadStore.encode(plan, all, RoadStore.stamp(atlas));
      Store store = level.getDataStorage().computeIfAbsent(Store.FACTORY, Store.NAME);
      store.data = data;
      store.options = com.settlements2.core.road.RoadOptions.world().encode();
      store.lighthouses = com.settlements2.core.road.Lighthouses.encode(light.sites());
      store.docks = com.settlements2.core.road.RoadsideDocks.encode(light.docks());
      store.setDirty();
      lines = List.copyOf(all);
      long gateBlocks = 0L;
      for (RoadLine g : gates) {
         gateBlocks += Math.round(g.length());
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: {} gate roads paved as the roads joining them ({} blocks)", gates.size(), gateBlocks);
      Roads.LOGGER.info("Settlements 2.0: Roads: {} of {} roads had no way round 32 blocks off the settlements they do not join and the structures"
         + " (routed by them dear); their routing {} s of the roads' {} s (on all threads): an end in a settlement's band {} ({} s), in a structure's {} ({} s),"
         + " no way round found {} ({} s); by class {}; searched round the bands their dear route crossed {}, a way found {}; route points left in a band {}",
         near, out.size(), nearNanos / 1_000_000_000L, allNanos / 1_000_000_000L, why[1], whyNanos[1] / 1_000_000_000L, why[2], whyNanos[2] / 1_000_000_000L, why[3],
         whyNanos[3] / 1_000_000_000L, java.util.Arrays.toString(nearBy), tried, round, bandPoints);
      // (Step 9: the roadside inns and travellers' camps beside the roads as kept.)
      Roadside.start(level, trunks(lines), true, light.sites(), light.docks());
      StringBuilder by = new StringBuilder();
      for (RoadClass c : RoadClass.values()) {
         by.append(by.length() == 0 ? "" : ", ").append(c.name().toLowerCase()).append(' ').append(count[c.ordinal()]).append(" (").append(length[c.ordinal()])
            .append(" blocks)");
      }

      Runtime rt = Runtime.getRuntime();
      Roads.LOGGER.info("Settlements 2.0: Roads: {} roads between {} settlements planned in {} s on {} threads: {}; {} not found ({} with an end shut in, no way out;"
         + " {} too far to search even roughly; {} other); {} found only by a rough search; {} across wide water with no way round found, ended at each shore;"
         + " saved with the world ({} KB); {} land samples read so far; {} MB of memory in use of {} MB; check {}; {}; lines check {}",
         out.size(), atlas.sites.size(), (System.nanoTime() - t0) / 1_000_000_000L, threads, by, failed, shut, far, failed - shut - far, roughly, across,
         data.length * 8L / 1024L, land.samples(), (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20, Long.toHexString(check(out)), merged(merged),
         Long.toHexString(check(kept)));
      if (com.settlements2.Smoke.on()) {
         // (A later start's smoke remakes the roads from their routes alone, the lighthouses' tracks not among them, 1h.7:
         // its lines check is this one.)
         if (!light.tracks().isEmpty()) {
            Roads.LOGGER.info("Settlements 2.0: Roads: smoke: lines check without the {} lighthouse tracks {}", light.tracks().size(),
               Long.toHexString(check(RoadStore.saved(RoadMerge.merge(out, future != null ? future : land).lines()))));
         }

         draw(atlas, out, merged);
         List<RoadLine> raw = new ArrayList<>();
         for (RoadPlan.Trunk t : plan.trunks) {
            if (t != null && t.line != null) {
               raw.add(raw(t.route, t.cls));
            }
         }

         loopPictures(atlas, raw, out);
         joins(atlas, kept);
         crossings("before the merge", out, java.util.Set.of(), future != null ? future : land);
         crossings("as built", kept, java.util.Set.copyOf(kept.subList(kept.size() - merged.bends(), kept.size())), future != null ? future : land);
      }
   }

   /**
    * The smoke run: the roads' water crossings (step 6): the bridges (runs of Profile.WATER) by class and span, the
    * ramps steeper than a town bridge's (a held end too near the water), and the water crossed with no bridge (wider
    * than a town bridge, or a road ending in it: 6e's long bridges, ferries and causeways), by class and width.
    */
   private static void crossings(String when, List<RoadLine> roads, java.util.Set<RoadLine> bends, com.settlements2.core.terrain.TerrainSource land) {
      // (Each crossing with no bridge by why: at a line's end, in a merge's bend, next to a bridge's point, or else.)
      int[] why = new int[4];
      int[] widths = new int[5];
      List<String> where = new ArrayList<>();
      int[] bridges = new int[RoadClass.values().length];
      int[] spans = new int[5];
      int widest = 0;
      int steep = 0;
      int[] open = new int[RoadClass.values().length];
      int openWidest = 0;
      double[] openAt = null;
      double tooSteep = 1.0 / com.settlements2.core.world.StreetLayout.RAMP_RUN + 0.5 + 1e-6;
      for (RoadLine l : roads) {
         int i = 0;
         while (i < l.size()) {
            if (l.flag[i] == com.settlements2.core.road.Profile.WATER) {
               int j = i;
               while (j + 1 < l.size() && l.flag[j + 1] == com.settlements2.core.road.Profile.WATER) {
                  j++;
               }

               int wide = j - i + 1;
               bridges[l.cls.ordinal()]++;
               spans[wide <= 4 ? 0 : wide <= 8 ? 1 : wide <= 16 ? 2 : wide <= 32 ? 3 : 4]++;
               widest = Math.max(widest, wide);
               i = j + 1;
               continue;
            }

            if (l.flag[i] == com.settlements2.core.road.Profile.GROUND && land.water(l.x[i], l.z[i])) {
               int j = i;
               while (j + 1 < l.size() && l.flag[j + 1] == com.settlements2.core.road.Profile.GROUND && land.water(l.x[j + 1], l.z[j + 1])) {
                  j++;
               }

               open[l.cls.ordinal()]++;
               int w = j - i + 1;
               widths[w <= 1 ? 0 : w <= 4 ? 1 : w <= 16 ? 2 : w <= 64 ? 3 : 4]++;
               boolean end = i == 0 || j == l.size() - 1;
               boolean bend = bends.contains(l);
               boolean byBridge = !end && (l.flag[i - 1] != com.settlements2.core.road.Profile.GROUND || l.flag[j + 1] != com.settlements2.core.road.Profile.GROUND);
               int c = end ? 0 : bend ? 1 : byBridge ? 2 : 3;
               why[c]++;
               if (where.size() < 12 && w > 1) {
                  where.add((int)l.x[i] + ", " + (int)l.z[i] + " " + l.cls.name().toLowerCase() + " " + w + " wide " + new String[]{"at an end", "in a bend", "by a bridge", "mid-road"}[c]
                     + (end ? "" : " (flags " + l.flag[i - 1] + "/" + l.flag[j + 1] + ", " + i + " of " + l.size() + ")"));
               }

               if (j - i + 1 > openWidest) {
                  openWidest = j - i + 1;
                  openAt = new double[]{l.x[i], l.z[i]};
               }

               i = j + 1;
               continue;
            }

            i++;
         }

         for (int k = 1; k < l.size(); k++) {
            boolean ramp = com.settlements2.core.road.Profile.bridged(l.flag[k]) || com.settlements2.core.road.Profile.bridged(l.flag[k - 1]);
            steep += ramp && Math.abs(l.y[k] - l.y[k - 1]) > tooSteep ? 1 : 0;
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: smoke ({}): bridges royal {}, trade {}, lane {}, track {}; spans up to 4: {}, 5-8: {}, 9-16: {}, 17-32: {}, 33-64: {}; widest {};"
         + " {} ramp steps steeper than a town bridge's; water crossed with no bridge: royal {}, trade {}, lane {}, track {}, widest {} at {}", when, bridges[0], bridges[1], bridges[2],
         bridges[3], spans[0], spans[1], spans[2], spans[3], spans[4], widest, steep, open[0], open[1], open[2], open[3], openWidest,
         openAt == null ? "-" : (int)openAt[0] + ", " + (int)openAt[1]);
      Roads.LOGGER.info("Settlements 2.0: Roads: smoke ({}): no bridge, wide 1: {}, 2-4: {}, 5-16: {}, 17-64: {}, more: {}; at an end {}, in a bend {}, by a bridge {}, mid-road {}; {}",
         when, widths[0], widths[1], widths[2], widths[3], widths[4], why[0], why[1], why[2], why[3], String.join("; ", where));
   }

   /**
    * The smoke run: at each road end on a settlement's ground (a gate road's end), how far the road's height is from the
    * settlement's planned ground there (the road's heights come from the land as generated, the town's from its plan).
    */
   private static void joins(Atlas atlas, List<RoadLine> roads) {
      int[] by = new int[5];
      int ends = 0;
      double worst = 0.0;
      double[] at = null;
      for (RoadLine l : roads) {
         for (int i : new int[]{0, l.size() - 1}) {
            for (Atlas.Site site : atlas.sites) {
               BuildPlan b = PlanService.planned(site);
               if (b == null || !b.ground.covers(l.x[i], l.z[i]) || b.ground.kind(l.x[i], l.z[i]) == com.settlements2.core.world.GroundPlan.NATURAL
                  && b.ground.weight(l.x[i], l.z[i]) <= 0.01) {
                  continue;
               }

               double d = Math.abs((future != null ? future.height(l.x[i], l.z[i]) : b.ground.target(l.x[i], l.z[i])) - l.y[i]);
               ends++;
               by[d < 0.75 ? 0 : d < 1.75 ? 1 : d < 2.75 ? 2 : d < 4.75 ? 3 : 4]++;
               if (d > worst) {
                  worst = d;
                  at = new double[]{l.x[i], l.z[i]};
               }

               break;
            }
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: smoke: {} road ends on a settlement's ground: off its planned height by 0: {}, 1: {}, 2: {}, 3-4: {}, 5+: {};"
         + " worst {} at {}", ends, by[0], by[1], by[2], by[3], by[4], Math.round(worst * 10.0) / 10.0, at == null ? "-" : (int)at[0] + ", " + (int)at[1]);
   }

   /**
    * The smoke run's pictures of the roads: runs/hold/roads.png, the whole area, the roads by class (royal gold, trade
    * orange, lanes brown, tracks tan) over the settlements' own roads, streets and lanes (light grey: the gate roads the
    * roads between them start from) and the sites (walled ones larger, pillagers' red); and roads-merge-1..4.png, four of
    * the merged stretches close up (2 pixels a block), the roads as routed thin and dark under the roads as built.
    */
   static void draw(Atlas atlas, List<RoadLine> routed, RoadMerge.Result merged) {
      double half = atlas.half + 512.0;
      picture(atlas, null, merged.lines(), atlas.centreX - half, atlas.centreZ - half, 2.0 * half, Math.max(1.0, 2.0 * half / 2400.0), "roads.png");
      List<double[]> spots = merged.spots();
      for (int k = 0; k < Math.min(4, spots.size()); k++) {
         double[] at = spots.get(k * spots.size() / Math.min(4, spots.size()));
         picture(atlas, routed, merged.lines(), at[0] - 160.0, at[1] - 160.0, 320.0, 0.5, "roads-merge-" + (k + 1) + ".png");
      }
   }

   private static void picture(Atlas atlas, List<RoadLine> before, List<RoadLine> roads, double x0, double z0, double span, double s, String name) {
      int w = (int)Math.ceil(span / s);
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, w, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = img.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new java.awt.Color(0x6E8A5E));
      g.fillRect(0, 0, w, w);
      // The settlements' own ways.
      g.setColor(new java.awt.Color(0xD8D8CC));
      g.setStroke(new java.awt.BasicStroke((float)Math.max(1.0, 3.0 / s)));
      for (Atlas.Site site : atlas.sites) {
         BuildPlan b = PlanService.planned(site);
         if (b == null) {
            continue;
         }

         for (List<List<double[]>> ways : List.of(b.plan.roads(), b.plan.streets(), b.plan.lanes())) {
            for (List<double[]> way : ways) {
               java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
               for (int i = 0; i < way.size(); i++) {
                  double px = (way.get(i)[0] - x0) / s;
                  double pz = (way.get(i)[1] - z0) / s;
                  if (i == 0) {
                     path.moveTo(px, pz);
                  } else {
                     path.lineTo(px, pz);
                  }
               }

               g.draw(path);
            }
         }
      }

      if (before != null) {
         g.setColor(new java.awt.Color(0x303030));
         g.setStroke(new java.awt.BasicStroke(1.5f));
         for (RoadLine l : before) {
            g.draw(path(l, x0, z0, s));
         }
      }

      java.awt.Color[] colour = {new java.awt.Color(0xE8B020), new java.awt.Color(0xE07020), new java.awt.Color(0x8A5A30), new java.awt.Color(0xC8B080),
         new java.awt.Color(0x902020)};
      for (int pass = RoadClass.values().length - 1; pass >= 0; pass--) {
         for (RoadLine l : roads) {
            if (l.cls.ordinal() != pass) {
               continue;
            }

            g.setColor(before != null ? new java.awt.Color(colour[pass].getRed(), colour[pass].getGreen(), colour[pass].getBlue(), 170) : colour[pass]);
            // (Close up, as wide as the road; the whole area, wider for the greater classes.)
            g.setStroke(new java.awt.BasicStroke((float)(before != null ? l.cls.width / s : Math.max(1.5, (4 - pass) * 1.2))));
            g.draw(path(l, x0, z0, s));
         }
      }

      for (Atlas.Site site : atlas.sites) {
         int r = site.tier().walled() ? 6 : 3;
         g.setColor(site.tier().pillager ? java.awt.Color.RED : java.awt.Color.WHITE);
         g.fillOval((int)((site.x() - x0) / s) - r, (int)((site.z() - z0) / s) - r, 2 * r, 2 * r);
      }

      g.dispose();
      java.nio.file.Path out = java.nio.file.Paths.get(name);
      try {
         javax.imageio.ImageIO.write(img, "png", out.toFile());
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: the roads drawn into {} ({} blocks a pixel, from {}, {})", out.toAbsolutePath(), s, (int)x0, (int)z0);
      } catch (java.io.IOException e) {
         Roads.LOGGER.warn("Settlements 2.0: Roads: smoke: the roads picture not written: {}", e.toString());
      }
   }

   private static java.awt.geom.Path2D.Double path(RoadLine l, double x0, double z0, double s) {
      java.awt.geom.Path2D.Double path = new java.awt.geom.Path2D.Double();
      for (int i = 0; i < l.size(); i++) {
         double px = (l.x[i] - x0) / s;
         double pz = (l.z[i] - z0) / s;
         if (i == 0) {
            path.moveTo(px, pz);
         } else {
            path.lineTo(px, pz);
         }
      }

      return path;
   }

   /** An existing world's roads read back from it and made again (on a thread of their own). */
   private static void load(ServerLevel level) {
      Store store = level.getDataStorage().get(Store.FACTORY, Store.NAME);
      Atlas atlas = PlanService.atlas();
      RasterTerrain land = PlanService.terrain();
      hubsOffTowns(atlas);
      if (store == null || atlas == null || land == null) {
         Roads.LOGGER.info("Settlements 2.0: Roads: no roads were planned for this world (it was made before Roads was installed): it has none");
         return;
      }

      // (1h.10: the settings it was made with; a world saved before them, as the roads were then.)
      com.settlements2.core.road.RoadOptions.world(com.settlements2.core.road.RoadOptions.decode(store.options));
      Roads.LOGGER.info("Settlements 2.0: Roads: this world's settings, as saved: {}", com.settlements2.core.road.RoadOptions.world().encode());
      long r0 = System.nanoTime();
      RoadStore.Stored stored = RoadStore.read(store.data, RoadStore.stamp(atlas));
      if (stored == null) {
         Roads.LOGGER.warn("Settlements 2.0: Roads: the roads saved with this world are for other settlements (another radius or density) or an older"
            + " version of Roads: it has none");
         return;
      }

      // (The finished lines read at once, step 5: new chunks never wait for roads made again.)
      lines = List.copyOf(stored.lines());
      Roadside.start(level, trunks(lines), false, com.settlements2.core.road.Lighthouses.decode(store.lighthouses),
         com.settlements2.core.road.RoadsideDocks.decode(store.docks));
      // (The check over the roads without the gate stretches, as the first start's and the smoke's remade lines are.)
      List<RoadLine> trunks = trunks(lines);
      Roads.LOGGER.info("Settlements 2.0: Roads: {} lines to build read back from the world, and {} gate roads paved ({} KB) in {} ms; lines check {}",
         trunks.size(), lines.size() - trunks.size(), store.data.length * 8L / 1024L, (System.nanoTime() - r0) / 1_000_000L, Long.toHexString(check(trunks)));
      if (!com.settlements2.Smoke.on()) {
         return;
      }

      // (The smoke run only: the routes made again, for the self-crossing count and its close-ups and the check against the
      // first start's.)
      List<RoadStore.Saved> saved = stored.routes();
      Thread thread = new Thread(() -> {
         long t0 = System.nanoTime();
         // (Side by side, as many threads as the towns are planned on beside the game: one thread took 11.6 s for the
         // 30 roads of a 2048 world, the land read afresh.)
         int cores = Runtime.getRuntime().availableProcessors();
         int threads = S2Config.PLAN_THREADS.get() > 0 ? S2Config.PLAN_THREADS.get() : Math.max(1, Math.min(4, cores / 2));
         java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "Settlements2-roads-load");
            t.setDaemon(true);
            return t;
         });
         List<RoadLine> out = new ArrayList<>(saved.size());
         // (Over the land as it will be, every town's ground shaped, as the first start made them: each town's plan made
         // again or waited for.)
         List<com.settlements2.core.world.GroundPlan> grounds = new ArrayList<>();
         for (Atlas.Site s : atlas.sites) {
            if (PlanService.closing()) {
               pool.shutdownNow();
               return;
            }

            BuildPlan b = PlanService.plan(s);
            if (b != null) {
               grounds.add(b.ground);
            }
         }

         com.settlements2.core.road.FutureGround again = new com.settlements2.core.road.FutureGround(land, grounds);
         try {
            List<java.util.concurrent.Callable<RoadLine>> jobs = new ArrayList<>();
            for (RoadStore.Saved s : saved) {
               jobs.add(() -> RoadStore.line(s.route(), s.cls(), again));
            }

            for (java.util.concurrent.Future<RoadLine> f : pool.invokeAll(jobs)) {
               out.add(f.get());
            }
         } catch (Throwable e) {
            if (started == level) {
               Roads.LOGGER.error("Settlements 2.0: Roads: the roads saved with this world could not be made again", e);
            }

            return;
         } finally {
            pool.shutdownNow();
         }

         RoadMerge.Result merged = RoadMerge.merge(out, again);
         List<RoadLine> raw = new ArrayList<>();
         for (RoadStore.Saved s : saved) {
            raw.add(raw(s.route(), s.cls()));
         }

         loopPictures(atlas, raw, out);

         if (started == level) {
            Roads.LOGGER.info("Settlements 2.0: Roads: smoke: {} roads made again from their routes in {} ms; check {}; {}; lines check {}", out.size(),
               (System.nanoTime() - t0) / 1_000_000L, Long.toHexString(check(out)), merged(merged), Long.toHexString(check(RoadStore.saved(merged.lines()))));
         }
      }, "Settlements2-roads-load");
      thread.setDaemon(true);
      working = thread;
      thread.start();
   }

   /** A route as found, as a line with no heights (for the pictures). */
   private static RoadLine raw(List<double[]> route, RoadClass cls) {
      int n = route.size();
      double[] x = new double[n];
      double[] z = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = route.get(i)[0];
         z[i] = route.get(i)[1];
      }

      return new RoadLine(cls, x, z, new double[n], new double[n], new byte[n]);
   }

   /**
    * The smoke run: where a road crosses itself, logged and drawn close up (roads-loop-1..4.png), its route as found (dark)
    * under the road smoothed, over the settlements' own ways where their plans are made (a new world's: all of them).
    */
   private static void loopPictures(Atlas atlas, List<RoadLine> raw, List<RoadLine> out) {
      List<double[]> loops = loops(out);
      StringBuilder where = new StringBuilder();
      for (int k = 0; k < loops.size(); k++) {
         where.append(k == 0 ? ": " : "; ").append((int)loops.get(k)[0]).append(", ").append((int)loops.get(k)[1]).append(" (").append(
            RoadClass.values()[(int)loops.get(k)[2]].name().toLowerCase()).append(')');
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: smoke: {} places where a road crosses itself{}", loops.size(), where);
      for (int k = 0; k < Math.min(4, loops.size()); k++) {
         picture(atlas, raw, out, loops.get(k)[0] - 160.0, loops.get(k)[1] - 160.0, 320.0, 0.5, "roads-loop-" + (k + 1) + ".png");
      }
   }

   /**
    * Where a road crosses itself: a point within the road's width of a point of the same road 40 or more blocks back (one
    * spot a road per 64 blocks): {x, z, class}.
    */
   static List<double[]> loops(List<RoadLine> roads) {
      List<double[]> out = new ArrayList<>();
      for (RoadLine l : roads) {
         java.util.Map<Long, List<Integer>> grid = new java.util.HashMap<>();
         double last = -1e9;
         double along = 0.0;
         for (int i = 0; i < l.size(); i++) {
            along += i == 0 ? 0.0 : Fast.hypot(l.x[i] - l.x[i - 1], l.z[i] - l.z[i - 1]);
            int cx = (int)Math.floor(l.x[i] / 8.0);
            int cz = (int)Math.floor(l.z[i] / 8.0);
            boolean hit = false;
            for (int dx = -1; dx <= 1 && !hit; dx++) {
               for (int dz = -1; dz <= 1 && !hit; dz++) {
                  for (int j : grid.getOrDefault((long)(cx + dx) << 32 | (cz + dz) & 0xFFFFFFFFL, List.of())) {
                     if (i - j >= 40 && Fast.hypot(l.x[j] - l.x[i], l.z[j] - l.z[i]) < com.settlements2.core.road.RoadOptions.world().width(l.cls)) {
                        hit = true;
                        break;
                     }
                  }
               }
            }

            if (hit && along - last > 64.0) {
               out.add(new double[]{l.x[i], l.z[i], l.cls.ordinal()});
               last = along;
            }

            grid.computeIfAbsent((long)cx << 32 | cz & 0xFFFFFFFFL, k -> new ArrayList<>()).add(i);
         }
      }

      return out;
   }

   /** The merge's line for the log. */
   private static String merged(RoadMerge.Result m) {
      return m.stretches() + " stretches running beside another road made one (" + Math.round(m.cut()) + " blocks, " + m.bends() + " bends; " + m.shared()
         + " bridges beside a greater road's left out for it, " + m.left() + " kept: no ground beside it on a bank), " + m.lines().size() + " lines to build";
   }

   /** A check of the roads' every point and height, logged when they are planned and when they are read back: the same. */
   static long check(List<RoadLine> roads) {
      long h = 17L;
      for (RoadLine l : roads) {
         for (int i = 0; i < l.size(); i++) {
            h = 31L * h + Double.doubleToLongBits(l.x[i]);
            h = 31L * h + Double.doubleToLongBits(l.z[i]);
            h = 31L * h + Double.doubleToLongBits(l.y[i]);
         }
      }

      return h;
   }

   public static void stop() {
      int chunks = RoadBuilder.CHUNKS.getAndSet(0);
      if (chunks > 0) {
         Roads.LOGGER.info("Settlements 2.0: Roads: built into {} chunks ({} columns, {} bridge blocks, {} BEWARE signs of {} in these chunks and {} planned, {} lamps, {} milestones, {} signposts and {} welcome boards of {} planned, {} ms in all)", chunks,
            RoadBuilder.COLUMNS.getAndSet(0), RoadBuilder.BRIDGE_BLOCKS.getAndSet(0L), RoadBuilder.SIGNS.getAndSet(0), RoadBuilder.SIGNS_HERE.getAndSet(0), RoadBuilder.planned(lines), RoadBuilder.LAMPS.getAndSet(0), RoadBuilder.MILESTONES.getAndSet(0), RoadBuilder.SIGNPOSTS.getAndSet(0), RoadBuilder.WELCOMES.getAndSet(0), RoadBuilder.furnished(lines), RoadBuilder.NANOS.getAndSet(0L) / 1_000_000L);
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: signposts here {} (on a town, water or a bank {}, blocked {}); welcome boards here {} (the road's end on no town {}, posts on a town {}, the ground {}, blocked {})",
            RoadBuilder.WHY.get(0), RoadBuilder.WHY.get(6), RoadBuilder.WHY.get(7), RoadBuilder.WHY.get(1), RoadBuilder.WHY.get(2), RoadBuilder.WHY.get(3), RoadBuilder.WHY.get(4), RoadBuilder.WHY.get(5));
         for (int k = 0; k < 8; k++) {
            RoadBuilder.WHY.set(k, 0);
         }

         // (1h.40's lamps: those in the chunks made and those built, by kind.)
         StringBuilder lit = new StringBuilder();
         String[] kinds = {"bridges", "towns", "gates", "inns", "camps"};
         for (int k = 0; k < kinds.length; k++) {
            lit.append(k == 0 ? "" : ", ").append(kinds[k]).append(' ').append(RoadBuilder.LIT.getAndSet(2 * k + 1, 0)).append(" of ")
               .append(RoadBuilder.LIT.getAndSet(2 * k, 0));
         }

         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: lamps built by {}", lit);
         // (1h.17/20/21/22's edges: built of those in the chunks made, by kind.)
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: road edges built: hedges {} of {}, fences {} of {}, banners {} of {}",
            RoadBuilder.EDGES.getAndSet(1, 0), RoadBuilder.EDGES.getAndSet(0, 0), RoadBuilder.EDGES.getAndSet(3, 0), RoadBuilder.EDGES.getAndSet(2, 0),
            RoadBuilder.EDGES.getAndSet(5, 0), RoadBuilder.EDGES.getAndSet(4, 0));
         // (1h.15's hubs: those of all the roads, those found to fit so far, their parts built into the chunks made.)
         int[] why = com.settlements2.core.road.RoadHubs.why(lines);
         StringBuilder whys = new StringBuilder();
         for (int k = 0; k < why.length; k++) {
            whys.append(k == 0 ? "" : ", ").append(com.settlements2.core.road.RoadHubs.WHY[k]).append(' ').append(why[k]);
         }

         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: road hubs: {} at the royal and trade roads' junctions ({}); {} fit of {} reached, {} chunk parts built",
            RoadBuilder.hubs(lines).size(), whys, RoadBuilder.fitting(), RoadBuilder.reached(), RoadBuilder.HUB_PARTS.getAndSet(0));
      }

      int camps = RoadBuilder.CAMPS.getAndSet(0);
      if (camps > 0) {
         Roads.LOGGER.info("Settlements 2.0: Roads: travellers' camps built into {} chunks", camps);
      }

      Roadside.stop();

      Thread t = working;
      if (t != null) {
         t.interrupt();
      }

      working = null;
      started = null;
      planned = null;
      future = null;
      lines = List.of();
      com.settlements2.core.road.RoadOptions.world(null);
      com.settlements2.core.road.RoadHubs.keepOff = h -> false;
   }

   /** 1m.37: no road hub within RoadHubs.TOWN_GAP of a settlement's land; the roads merge there. */
   private static void hubsOffTowns(Atlas atlas) {
      com.settlements2.core.road.RoadHubs.keepOff = atlas == null ? h -> false : h -> {
         int[] b = h.plaza();
         return atlas.nearLand(new double[]{b[0], b[1], b[2] + 1, b[3] + 1}, com.settlements2.core.road.RoadHubs.TOWN_GAP);
      };
   }

   /** The world's road plan (RoadStore's numbers), saved with it: data/settlements2_roads.dat. */
   static final class Store extends net.minecraft.world.level.saveddata.SavedData {
      static final String NAME = "settlements2_roads";
      static final Factory<Store> FACTORY = new Factory<>(Store::new, (tag, registries) -> {
         Store s = new Store();
         s.data = tag.getLongArray("roads");
         s.options = tag.getString("options");
         s.lighthouses = tag.getIntArray("lighthouses");
         s.docks = tag.getIntArray("docks");
         return s;
      });
      long[] data = new long[0];
      /** 1h.10: the world's road settings (RoadOptions.encode); empty for a world saved before them. */
      String options = "";
      /** 1h.7: the world's lighthouses (Lighthouses.encode), found once as it was made; none for a world saved before them. */
      int[] lighthouses = new int[0];
      /** 1h.5: the world's roadside docks (RoadsideDocks.encode), found once as it was made; none for a world saved before them. */
      int[] docks = new int[0];

      @Override
      public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
         tag.putLongArray("roads", this.data);
         tag.putString("options", this.options);
         tag.putIntArray("lighthouses", this.lighthouses);
         tag.putIntArray("docks", this.docks);
         return tag;
      }
   }
}
