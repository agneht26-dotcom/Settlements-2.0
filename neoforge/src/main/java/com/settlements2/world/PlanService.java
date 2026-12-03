/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.Fast;
import com.settlements2.S2Config;
import com.settlements2.Settlements2;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.RasterTerrain;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.Style;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The settlements of the overworld (PLAN §3.2, M4's first form): the atlas is read once, when the first chunk asks
 * (sites by tier over the configured area round the world's centre); each site is then planned on a pool of threads,
 * nearest to the centre first, and a chunk waits only for the plans of the sites that may touch it. Plans are worked
 * out again from the world seed and the land each time the server starts (they come out the same).
 */
public final class PlanService {
   private static final Object LOCK = new Object();
   private static volatile State state;

   /** One world's planning: its sites' plans on a queue (PlanQueue: waited-for plans first, 1m.2; dropped when closing, 1m.1). */
   private record State(ServerLevel level, Atlas atlas, RasterTerrain terrain, com.settlements2.core.world.PlanQueue<BuildPlan> queue,
      AtomicInteger done, boolean newWorld) {
   }

   /** How long a wait for a plan is before it is logged (once a site, 1m.2). */
   private static final long SLOW_WAIT_S = 20L;

   private PlanService() {
   }

   /**
    * Plans beside the atlas's, made by another part of the mod (Roads step 9: the roadside inns, worked out from the roads
    * as saved): those that may touch a chunk, and whether any uses land in a box. Null when there are none.
    */
   public interface Extra {
      List<BuildPlan> forChunk(int cx, int cz);

      boolean uses(double minX, double minZ, double maxX, double maxZ);
   }

   private static volatile Extra extra;

   /** The plans beside the atlas's (Roads sets them; null: none). */
   public static void extra(Extra e) {
      extra = e;
   }

   /** The build plans touching a chunk of the overworld (empty elsewhere, or when the mod is off). */
   public static List<BuildPlan> forChunk(ServerLevel level, int cx, int cz) {
      if (level.dimension() != Level.OVERWORLD || !S2Config.ENABLED.get() || com.settlements2.Smoke.castlesOnly()) {
         return List.of();
      }

      State s = state(level);
      List<BuildPlan> out = new ArrayList<>();
      for (Atlas.Site site : s.atlas().forChunk(cx, cz)) {
         try {
            BuildPlan plan = await(s, site);
            if (plan != null && plan.touches(cx, cz)) {
               out.add(plan);
            }
         } catch (Exception e) {
            Settlements2.LOGGER.error("Settlements 2: no plan for {} {} at {}, {}", site.tier().id, site.id(), (int)site.x(), (int)site.z(), e);
         }
      }

      Extra e = extra;
      if (e != null) {
         for (BuildPlan plan : e.forChunk(cx, cz)) {
            if (plan != null && plan.touches(cx, cz)) {
               out.add(plan);
            }
         }
      }

      return out;
   }

   /**
    * Whether a settlement uses land in the box of blocks [minX, maxX] x [minZ, maxZ] of the world this generator
    * makes (the overworld's; false for any other, or before the atlas is read). Waits for the plans that may.
    */
   public static boolean uses(net.minecraft.world.level.chunk.ChunkGenerator generator, double minX, double minZ, double maxX, double maxZ) {
      State s = state;
      if (s == null || s.level().getChunkSource().getGenerator() != generator || !S2Config.ENABLED.get()) {
         return false;
      }

      for (Atlas.Site site : s.atlas().forBox(minX, minZ, maxX, maxZ)) {
         try {
            BuildPlan plan = await(s, site);
            if (plan != null && plan.uses(minX, minZ, maxX, maxZ)) {
               return true;
            }
         } catch (Exception e) {
            Settlements2.LOGGER.error("Settlements 2: no plan for {} {}", site.tier().id, site.id(), e);
         }
      }

      Extra e = extra;
      return e != null && e.uses(minX, minZ, maxX, maxZ);
   }

   /**
    * A settlement's style: its climate by the biomes round its site (nine places, the most common; cold where it
    * snows, hot in deserts, badlands and savannas), and one of the climate's three wall stones by its seed.
    */
   public static Style style(ServerLevel level, Atlas.Site site) {
      var generator = level.getChunkSource().getGenerator();
      var sampler = level.getChunkSource().randomState().sampler();
      int y = net.minecraft.core.QuartPos.fromBlock(generator.getSeaLevel() + 8);
      int[] votes = new int[3];
      for (int k = 0; k < 9; k++) {
         double r = k == 0 ? 0.0 : site.reach() * 0.3;
         double a = k * Math.PI / 4.0;
         int x = (int)Math.floor(site.x() + Math.cos(a) * r);
         int z = (int)Math.floor(site.z() + Math.sin(a) * r);
         float t = generator.getBiomeSource().getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), y, net.minecraft.core.QuartPos.fromBlock(z), sampler)
            .value().getBaseTemperature();
         votes[Style.Climate.of(t).ordinal()]++;
      }

      int best = 0;
      for (int c = 1; c < 3; c++) {
         if (votes[c] > votes[best]) {
            best = c;
         }
      }

      // (The pillagers' strongholds in the dark stone, M8.)
      return new Style(Style.Climate.values()[best], site.tier() == com.settlements2.core.city.archetype.Tier.FORTRESS
         || site.tier() == com.settlements2.core.city.archetype.Tier.CITADEL ? Style.DARK
         : (int)Math.floorMod(site.seed() >>> 11, 3L));
   }

   /** A site's build plan, waiting for it (null if it could not be planned, or before the atlas is read). */
   public static BuildPlan plan(Atlas.Site site) {
      State s = state;
      return s == null ? null : await(s, site);
   }

   /**
    * A site's plan, waited for: ahead of the plans no one waits for (1m.2), asked again where it was dropped as the world
    * closed (1m.1). A wait over SLOW_WAIT_S is logged, with the thread and the plans still to make.
    */
   private static BuildPlan await(State s, Atlas.Site site) {
      return s.queue().await(site.id(), work(s, site), SLOW_WAIT_S, () -> Settlements2.LOGGER.warn(
         "Settlements 2: {} waits over {} s for the plan of {} {} at {}, {} ({} plans not made yet{})", Thread.currentThread().getName(), SLOW_WAIT_S,
         site.tier().id, site.id(), (int)site.x(), (int)site.z(), s.queue().left(),
         s.level().getServer().isSameThread() ? "; the server thread: the game stands still meanwhile" : ""));
   }

   /** Whether the server is stopping (its world being saved): long jobs over every site (the Roads mod's) end early. */
   public static boolean closing() {
      State s = state;
      return s != null && s.queue().closing();
   }

   /** A site's build plan if it is planned already (null otherwise; never waits). */
   public static BuildPlan planned(Atlas.Site site) {
      State s = state;
      CompletableFuture<BuildPlan> f = s == null ? null : s.queue().get(site.id());
      return f != null && f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
   }

   /**
    * Whether a block column of the overworld is a settlement's castle ground (inside its castle wall or on the castle
    * green: `BuildPlan.castleLand`), from the plans made already (never waits: a castle's chunks are made from its plan,
    * so it is ready wherever there is one).
    */
   public static boolean castleLand(int x, int z) {
      State s = state;
      if (s == null) {
         return false;
      }

      for (Atlas.Site site : s.atlas().forChunk(x >> 4, z >> 4)) {
         BuildPlan plan = planned(site);
         if (plan != null && plan.castleLand(x, z)) {
            return true;
         }
      }

      return false;
   }

   /** Whether a site's planning is over without a plan (it failed): nothing will come of waiting for it. */
   public static boolean failed(Atlas.Site site) {
      State s = state;
      CompletableFuture<BuildPlan> f = s == null ? null : s.queue().get(site.id());
      return f != null && f.isDone() && (f.isCompletedExceptionally() || f.getNow(null) == null);
   }

   /** The atlas, read on first use (null before the overworld asks). */
   public static Atlas atlas() {
      State s = state;
      return s == null ? null : s.atlas();
   }

   /**
    * The land the settlements are planned on (read every 8 blocks, shared by the planning threads; null before the
    * overworld asks): Roads routes the roads between them over the same land.
    */
   public static RasterTerrain terrain() {
      State s = state;
      return s == null ? null : s.terrain();
   }

   /** Plans finished so far, and the number of sites. */
   public static int[] progress() {
      State s = state;
      return s == null ? new int[]{0, 0} : new int[]{s.done().get(), s.atlas().sites.size()};
   }

   /** The atlas and the planning, started for this server's overworld (and planning begun from the centre out). */
   public static void start(ServerLevel level) {
      state(level);
   }

   /** Whether this server's overworld is a new world (being made now), from when its atlas was read. */
   public static boolean newWorld() {
      State s = state;
      return s != null && s.newWorld();
   }

   /** Whether every site of the atlas has been planned (or failed): nothing is left to wait for. */
   public static boolean allPlanned() {
      State s = state;
      return s != null && s.done().get() >= s.atlas().sites.size();
   }

   /**
    * R17 (ROADS.md §11.7, the user: "wait for everything"): a new world's loading screen waits until every site in the
    * radius is planned, its bar ("Settlements: 120 of 264 planned") on the screen. Only while a new world is made: on
    * later starts the plans are made again in the background (they come out the same) and each chunk waits for its own
    * town's, as before. Not in the smoke run (it plans only the sites it asks for). Called on the server thread as the
    * overworld loads, before its spawn chunks, from the last of the load handlers (LOWEST), so every other mod's setup for
    * the level is done first (Worldgen Accelerator's GPU programs, for one).
    */
   public static void holdNewWorld(ServerLevel level) {
      if (level.dimension() != Level.OVERWORLD || !S2Config.ENABLED.get() || !S2Config.WAIT_WHILE_LOADING.get() || com.settlements2.Smoke.skipsHold()) {
         return;
      }

      State s = state(level);
      if (!s.newWorld()) {
         return;
      }

      com.settlements2.core.world.Loading.Stage stage = com.settlements2.core.world.Loading.stage("Settlements", "planned");
      if (stage.finished()) {
         return;
      }

      long t0 = System.nanoTime();
      int sites = s.atlas().sites.size();
      stage.note("").total(sites);
      // (Or the game is quit meanwhile: the server stops at once, not after the planning.)
      net.minecraft.server.MinecraftServer server = level.getServer();
      boolean ended = com.settlements2.core.world.Loading.hold(stage, () -> PlanService.allPlanned() || !server.isRunning(), () -> stage.done(s.done().get()),
         15L * 60L * 1000L, 15_000L, line -> Settlements2.LOGGER.info("Settlements 2: {}", line));
      if (ended && server.isRunning()) {
         Settlements2.LOGGER.info("Settlements 2: all {} settlements of the new world planned in {} s; the world goes on loading", sites,
            (System.nanoTime() - t0) / 1_000_000_000L);
      }
   }

   /**
    * The server is stopping (ServerStoppingEvent: its chunks are saved after this). 1m.1, the user's logs of 2026-11-19
    * ("its taking too long to close the world"): the pool was shut here, its queued plans never done, so a chunk being made
    * waited for its town's plan for ever and the world never closed (55,996 chunks "waiting to unload"). Now the plans a
    * chunk waits for are still made, the rest dropped (plan), and the pool is shut once the world is saved (stopped).
    */
   public static void stop() {
      FieldWater.clear();
      State s = state;
      if (s != null && s.queue().close()) {
         STOPPED_QUIETLY.set(0);
         long queued = s.queue().left();
         Settlements2.LOGGER.info("Settlements 2: the world is closing: {} plans not made yet, only those a chunk being made waits for are made", queued);
      }
   }

   /** The server has stopped, its world saved (ServerStoppedEvent): the planning ended, anyone still waiting let go. */
   public static void stopped() {
      NoSnow.close();
      synchronized (LOCK) {
         if (state != null) {
            state.queue().shutdown();
            state = null;
         }
      }

      com.settlements2.core.world.Loading.clear();
   }

   private static State state(ServerLevel level) {
      State s = state;
      if (s != null && s.level() == level) {
         return s;
      }

      synchronized (LOCK) {
         if (state != null && state.level() == level) {
            return state;
         }

         if (state != null) {
            state.queue().shutdown();
         }

         long t0 = System.nanoTime();
         NoSnow.open(level);
         // (A new world: its overworld not set up yet. Its loading screen is held while every site is planned, R17.)
         boolean newWorld = !level.getServer().getWorldData().overworldData().isInitialized();
         if (newWorld && S2Config.WAIT_WHILE_LOADING.get() && !com.settlements2.Smoke.skipsHold()) {
            com.settlements2.core.world.Loading.clear();
            com.settlements2.core.world.Loading.stage("Settlements", "planned").note("choosing the sites");
         }

         // The land read every 8 blocks (a model unit is 2.75 blocks; heights between are interpolated): a capital's
         // area is then about 26,000 samples.
         NoiseTerrain land = new NoiseTerrain(level, S2Config.EXACT_TERRAIN.get());
         RasterTerrain terrain = new RasterTerrain(land, 8.0);
         Atlas.Options o = new Atlas.Options();
         S2Config.into(o);
         double[] centre = centre(level);
         o.centreX = centre[0];
         o.centreZ = centre[1];
         // (The castles switch as the world is planned: saved with its atlas, which is planned again when it differs.)
         com.settlements2.core.world.CastleWalls.CASTLES = o.castles;
         // Read from the world when it was saved with it (made with the same settings), else planned and saved.
         Saved saved = level.getDataStorage().computeIfAbsent(Saved.FACTORY, Saved.NAME);
         Atlas atlas = Atlas.decode(saved.text, o);
         boolean read = atlas != null;
         if (atlas == null) {
            atlas = Atlas.plan(land, level.getSeed(), o);
            saved.text = atlas.encode(o);
            saved.setDirty();
         }

         // (Four at most while the game runs beside them; more while a new world's loading screen waits for them and
         // nothing else is working, R17: the cores less two, eight at most. The setting planThreads overrides both.)
         int cores = Runtime.getRuntime().availableProcessors();
         int threads = S2Config.PLAN_THREADS.get() > 0 ? S2Config.PLAN_THREADS.get()
            : newWorld && S2Config.WAIT_WHILE_LOADING.get() ? Math.max(1, Math.min(8, cores - 2)) : Math.max(1, Math.min(4, cores / 2));
         AtomicInteger n = new AtomicInteger();
         var queue = new com.settlements2.core.world.PlanQueue<BuildPlan>(threads, r -> {
            // A big stack: watabou's cutting recurses.
            Thread t = new Thread(null, r, "Settlements2-planner-" + n.incrementAndGet(), 64L << 20);
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
         });
         State fresh = new State(level, atlas, terrain, queue, new AtomicInteger(), newWorld);
         state = fresh;
         java.util.Map<Tier, Integer> count = new java.util.EnumMap<>(Tier.class);
         for (Atlas.Site site : atlas.sites) {
            count.merge(site.tier(), 1, Integer::sum);
         }

         long[] atlasRead = land.readMillis();
         long[] atlasBiomes = land.biomeCounts();
         Settlements2.LOGGER.info("Settlements 2: atlas of {} sites round {}, {} in {} ms {} ({}; {} planning threads{}; land reads {} ms, biome reads {} ms ({} of {} asked, the rest kept), all threads){}", atlas.sites.size(), (int)o.centreX, (int)o.centreZ,
            (System.nanoTime() - t0) / 1000000, count, read ? "read from the world" : "planned, saved with the world", threads, newWorld ? ", a new world" : "", atlasRead[0], atlasRead[1], atlasBiomes[1], atlasBiomes[0],
            atlas.refusals.isEmpty() ? "" : "; refused (of those apart from the sites so far): " + atlas.refusals);
         // (The kingdoms, 1h.3: where each capital stands, for the logs.)
         StringBuilder capitals = new StringBuilder();
         for (Atlas.Site site : atlas.sites) {
            if (site.tier() == com.settlements2.core.city.archetype.Tier.CAPITAL) {
               capitals.append(capitals.length() == 0 ? "" : "; ").append((int)site.x()).append(", ").append((int)site.z());
            }
         }

         Settlements2.LOGGER.info("Settlements 2: the kingdoms' capitals at {}", capitals.length() == 0 ? "none" : capitals);
         final Atlas planned = atlas;
         // Planning starts at once, nearest the player first (1m.2: the player's own town was among the last when a world
         // was opened again: the single player's saved place, else the centre, where the players begin). Not in the smoke run: it plans
         // only the sites it asks for and the chunks it draws need (its town planned at once, not after every site nearer
         // the centre: a city there waited about 400 s in the queue for a 104 s plan, the hot run 290 s for 8 s). The
         // smoke run that holds the loading screen (runHoldSmoke) plans them all, as the game does.
         List<Atlas.Site> order = new ArrayList<>(planned.sites);
         double[] first = player(level, o.centreX, o.centreZ);
         order.sort(Comparator.comparingDouble(site -> Fast.hypot(site.x() - first[0], site.z() - first[1])));
         for (Atlas.Site site : com.settlements2.Smoke.skipsHold() ? List.<Atlas.Site>of() : order) {
            plan(fresh, site);
         }

         return fresh;
      }
   }

   /** Plans stopped by the world's closing (one line logged for them all, see plan). */
   private static final java.util.concurrent.atomic.AtomicInteger STOPPED_QUIETLY = new java.util.concurrent.atomic.AtomicInteger();

   /**
    * Where the single player stood when the world was saved (in the overworld, from the world's own data, read before any
    * chunk is asked), else (x, z): the towns round it planned first on opening the world again (1m.2).
    */
   private static double[] player(ServerLevel level, double x, double z) {
      try {
         net.minecraft.nbt.CompoundTag tag = level.getServer().getWorldData().getLoadedPlayerTag();
         if (tag != null && (!tag.contains("Dimension") || "minecraft:overworld".equals(tag.getString("Dimension")))) {
            net.minecraft.nbt.ListTag pos = tag.getList("Pos", net.minecraft.nbt.Tag.TAG_DOUBLE);
            if (pos.size() == 3) {
               return new double[]{pos.getDouble(0), pos.getDouble(2)};
            }
         }
      } catch (RuntimeException e) {
         // (No saved player: a dedicated server, or a new world.)
      }

      return new double[]{x, z};
   }

   private static CompletableFuture<BuildPlan> plan(State s, Atlas.Site site) {
      return s.queue().plan(site.id(), work(s, site));
   }

   /** The making of a site's plan (on a planning thread), completing the future it is given. */
   private static java.util.function.Consumer<CompletableFuture<BuildPlan>> work(State s, Atlas.Site site) {
      return fresh -> {
         try {
            long t0 = System.nanoTime();
            // The land the planner analyses (a fifth beyond the site's reach) read first, several samples at once.
            double r = site.reach() * 1.2;
            s.terrain().prefetch(site.x() - r, site.z() - r, site.x() + r, site.z() + r);
            // Cut to its territory: its reach, the land shared with the neighbours whose reach overlaps it.
            // (No siege camp before a city's or capital's gate since the user's 34th list, 1f.11: the old war camp it used
            // went with the other old pillager camps, their "yes" of 2026-11-09.)
            // Built on the land it was planned on (its small ponds filled in).
            // (A moat town's walls get a moat, the land flattened for it; the other towns none: 0s.10, Atlas.moats.)
            // (A walled settlement whose castle would stand empty, no castle of any size on its land, planned again a size
            // smaller: CastleFit, 1m.4, the user's pick "Plan it a size smaller".)
            // (A sea site, the only villagers' town the atlas lets near the sea, planned as a harbour: LIST-40 1n.14.)
            var made = com.settlements2.core.world.CastleFit.plan(SettlementPlanner.builtIn(site.sea()), s.terrain(), site.x(), site.z(), site.tier(), site.seed(),
               st -> BuildPlan.of(st.blocks(s.atlas().territory(site)), st.land(), site.moat(), s.atlas().territory(site)).withStyle(style(s.level(), site)));
            var settlement = made.settlement();
            if (settlement.tier() != site.tier()) {
               // (A walled settlement its land could not hold, planned a size smaller: SettlementPlanner.smaller, 1m.3; or
               // its castle could not stand, 1m.4.)
               Settlements2.LOGGER.warn("Settlements 2: {} {} at {}, {} planned as a {}: {}", site.tier().id, site.id(),
                  (int)site.x(), (int)site.z(), settlement.tier().id, made.why() != null ? made.why() : "its land could not hold a " + site.tier().id);
            }

            // (A city's or capital's castle a town's, its own ground too wet for its own: the user's pick of 2026-11-05.)
            String smaller = com.settlements2.core.world.CastleWalls.smaller();
            BuildPlan build = made.build();
            fresh.complete(build);
            s.done().incrementAndGet();
            if (site.tier().walled()) {
               long[] read = s.terrain().source() instanceof NoiseTerrain n ? n.readMillis() : new long[2];
               long[] biomes = s.terrain().source() instanceof NoiseTerrain n ? n.biomeCounts() : new long[2];
               // (And the final-density reads for cave mouths, LIST-40 1n.6: Caves.find.)
               Settlements2.LOGGER.info("Settlements 2: planned {} {} at {}, {} in {} ms ({} land samples read so far, {} of them refined near the sea level, {} cave mouth reads; land reads {} ms, biome reads {} ms ({} of {} asked, the rest kept) so far, all threads)",
                  site.tier().id, site.id(), (int)site.x(), (int)site.z(), (System.nanoTime() - t0) / 1000000, s.terrain().samples(),
                  s.terrain().source() instanceof NoiseTerrain n ? n.refinedReads() : 0, s.terrain().source() instanceof NoiseTerrain n ? n.caveReads() : 0,
                  read[0], read[1], biomes[1], biomes[0]);
               // (A castle's wall planned with no building in it, Q-E's "missing castle" at a snow capital, 2026-11-04: told,
               // with why, so the next one seen in a world can be found. None in the 80 towns of CastleTownMap since.)
               if (smaller != null) {
                  Settlements2.LOGGER.info("Settlements 2: {} {}'s castle is a {}'s: its castle land too wet for its own", site.tier().id, site.id(),
                     smaller);
               }

               List<String> without = new java.util.ArrayList<>(com.settlements2.core.world.CastleWalls.prebuilt() ? build.castlesWithoutBuilding() : List.of());
               // (And a castle wall with no castle at all, the 33rd list's 1e.6.)
               without.addAll(build.castleWallsAlone());
               for (String why : without) {
                  Settlements2.LOGGER.warn("Settlements 2: {} {}'s castle has no building, {}", site.tier().id, site.id(), why);
               }

               // (Its castle's wall drawn again with the trace on, the trace written beside the log: why, 2026-11-05.)
               if (!without.isEmpty()) {
                  com.settlements2.core.world.CastleWalls.traceStart();
                  String trace;
                  try {
                     settlement.blocks(s.atlas().territory(site));
                  } finally {
                     trace = com.settlements2.core.world.CastleWalls.traceEnd();
                  }

                  try {
                     java.nio.file.Path out = java.nio.file.Paths.get("logs", "settlements2-castle-" + site.tier().id + "-" + site.id() + ".txt");
                     java.nio.file.Files.createDirectories(out.getParent());
                     java.nio.file.Files.writeString(out, trace);
                     Settlements2.LOGGER.warn("Settlements 2: {} {}'s castle traced into {}", site.tier().id, site.id(), out.toAbsolutePath());
                  } catch (java.io.IOException e) {
                     Settlements2.LOGGER.warn("Settlements 2: {} {}'s castle trace not written: {}", site.tier().id, site.id(), e.toString());
                  }
               }
            }
         } catch (Throwable e) {
            // (Leaving the world: the server closed the land's reader under the plans still running, FreeTerraForged's
            // "Cache is closed", logged as an error for each, a hundred and more on 2026-11-01. Nothing is lost: plans
            // live only while the world is open and are made afresh on the next start. One quiet line: Q-E.)
            // (While closing, a plan a chunk waits for is still made: its chunks get no town if it fails; told, 1m.1.)
            if (s.queue().isShutdown() || s.queue().closing()) {
               if (s.queue().waited(fresh)) {
                  Settlements2.LOGGER.warn("Settlements 2: the world closed while {} {} at {}, {} was planned for chunks being made: they get no town ({})",
                     site.tier().id, site.id(), (int)site.x(), (int)site.z(), e.toString());
               } else if (STOPPED_QUIETLY.getAndIncrement() == 0) {
                  Settlements2.LOGGER.info("Settlements 2: the world closed while planning; the plans still running stopped ({})", e.toString());
               }

               fresh.complete(null);
               return;
            }

            StringBuilder where = new StringBuilder();
            for (StackTraceElement frame : e.getStackTrace()) {
               if (where.length() > 900) {
                  break;
               }

               where.append(" at ").append(frame);
            }

            Settlements2.LOGGER.error("Settlements 2: planning {} {} at {}, {} failed: {}{}", site.tier().id, site.id(), (int)site.x(), (int)site.z(), e, where, e);
            fresh.complete(null);
            s.done().incrementAndGet();
         }
      };
   }

   /**
    * The atlas's centre: 0, 0, or with Free TerraForged installed its spawn (user, 2026-10-13: "make Settlements 2 use
    * the spawnpoint set by FreeTerraForged ... instead of the normal spawnpoint which is 0 0"). FTF puts its spawn in
    * vanilla's spawn search (its mixin on Climate.SpawnFinder), so the climate sampler's findSpawnPosition gives it: the
    * same from the seed on every start, and ready before the world's spawn is set.
    */
   static double[] centre(ServerLevel level) {
      if (!net.neoforged.fml.ModList.get().isLoaded("freeterraforged")) {
         return new double[]{0.0, 0.0};
      }

      // A world keeps the centre it was first planned round (kept with the world): its settlements never move.
      Centre kept = level.getDataStorage().get(Centre.FACTORY, Centre.NAME);
      if (kept != null) {
         Settlements2.LOGGER.info("Settlements 2: this world's settlements are round {}, {} (kept with the world)", (int)kept.x, (int)kept.z);
         return new double[]{kept.x, kept.z};
      }

      double[] c = {0.0, 0.0};
      if (level.getServer().getWorldData().overworldData().isInitialized()) {
         // A world from before the centre was kept: its settlements were planned round 0, 0.
         Settlements2.LOGGER.info("Settlements 2: an older world, its settlements stay round 0, 0");
      } else {
         try {
            spawnSearch(level);
            net.minecraft.core.BlockPos p = level.getChunkSource().randomState().sampler().findSpawnPosition();
            c = new double[]{p.getX(), p.getZ()};
            Settlements2.LOGGER.info("Settlements 2: FreeTerraForged's spawn at {}, {} is the centre of the settlements", p.getX(), p.getZ());
         } catch (Exception | LinkageError e) {
            Settlements2.LOGGER.warn("Settlements 2: FreeTerraForged's spawn could not be read; the settlements are round 0, 0", e);
         }
      }

      Centre fresh = new Centre(c[0], c[1]);
      fresh.setDirty();
      level.getDataStorage().set(Centre.NAME, fresh);
      return c;
   }

   /**
    * Free TerraForged finds its spawn from a "spawn search" (the preset's spawn type and search centre) that it only
    * sets as the server picks a new world's spawn: its hook in MinecraftServer.setInitialSpawn, which runs after the
    * level's load event, when the atlas is read. Without it its spawn finder fails (the user's log of 2026-10-13: "search
    * is null"). The hook reads nothing but the level, so it is run here first; FTF runs it again later, to the same end.
    */
   private static void spawnSearch(ServerLevel level) throws ReflectiveOperationException {
      for (java.lang.reflect.Method m : net.minecraft.server.MinecraftServer.class.getDeclaredMethods()) {
         Class<?>[] p = m.getParameterTypes();
         if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getName().contains("$freeterraforged$") && m.getName().endsWith("findSpawnPosition")
            && p.length == 5 && p[0] == ServerLevel.class) {
            m.setAccessible(true);
            m.invoke(null, level, null, false, false, null);
            return;
         }
      }

      throw new NoSuchMethodException("FreeTerraForged's spawn hook in MinecraftServer was not found");
   }

   /** The atlas of a world's settlements as text (Atlas.encode), saved with the world (data/settlements2_atlas.dat). */
   static final class Saved extends net.minecraft.world.level.saveddata.SavedData {
      static final String NAME = "settlements2_atlas";
      static final Factory<Saved> FACTORY = new Factory<>(Saved::new, (tag, registries) -> {
         Saved s = new Saved();
         s.text = tag.getString("atlas");
         return s;
      });
      String text = "";

      @Override
      public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
         tag.putString("atlas", this.text);
         return tag;
      }
   }

   /** The centre a world's settlements are planned round, saved with the world (data/settlements2_centre.dat). */
   static final class Centre extends net.minecraft.world.level.saveddata.SavedData {
      static final String NAME = "settlements2_centre";
      static final Factory<Centre> FACTORY = new Factory<>(() -> new Centre(0.0, 0.0),
         (tag, registries) -> new Centre(tag.getDouble("x"), tag.getDouble("z")));
      final double x;
      final double z;

      Centre(double x, double z) {
         this.x = x;
         this.z = z;
      }

      @Override
      public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
         tag.putDouble("x", this.x);
         tag.putDouble("z", this.z);
         return tag;
      }
   }
}
