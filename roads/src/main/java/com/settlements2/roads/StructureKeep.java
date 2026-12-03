/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.settlements2.core.Fast;
import com.settlements2.core.road.Network;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.world.VillageFilter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * The 36th list's 1h.16 (the user: "i also want better structure avoiding(havent seen it colliding with any, but want
 * to avoid roads colliding with any structures"; the pick "All structures", 32 blocks from the edge of each): where the
 * world will place its vanilla and modded surface structures near the roads' ways, foreseen before any chunk is made,
 * as the game places them (ChunkGenerator.createStructures): each structure set's spread placement and its chunk's
 * checks (frequency, exclusion zones), the set's weighted pick at that chunk, then the structure's own generation (its
 * biome, its ground, a jigsaw's pieces), with Settlements 2's own filter in place (VillageFilter: none on a settlement,
 * villages kept off them, as ChunkGeneratorMixin does). The boxes {minX, minZ, maxX, maxZ} of each start's pieces that
 * reach the ground (a jigsaw village's whole box is mostly empty land; buried and underground pieces are no road's
 * business), for RoadPlan to keep PlanCost.BAND off.
 */
final class StructureKeep {
   /** Blocks past a road's straight way that its route may swing (Route's box: max(256, half its length)) and a start's reach. */
   private static final double SWING = 256.0;
   private static final double REACH = 128.0;
   /** A piece reaching within this many blocks of the ground (or above it) is on the ground. */
   private static final int GROUND = 2;

   /**
    * The foreseen surface starts by chunk (ChunkPos.toLong) with their structure's key, and the ways' area: as chunks
    * are made, each new one's surface starts are checked against them (the only test that the foresight matches the
    * game: logged, `report`).
    */
   private static final java.util.Map<Long, String> FORESEEN = new java.util.concurrent.ConcurrentHashMap<>();
   private static volatile List<double[]> area = List.of();
   private static final AtomicInteger SEEN = new AtomicInteger();
   private static final AtomicInteger MATCHED = new AtomicInteger();
   private static final AtomicInteger MISSED = new AtomicInteger();
   private static final AtomicInteger ABSENT = new AtomicInteger();
   /**
    * The candidate chunks foreseen with no surface start (for the smoke runs' sample, `sample`): those whose placement
    * check passed (the structure's own generation, its biome or ground, failed), and those it did not.
    */
   private static final java.util.Set<Long> EMPTY_PASSED = java.util.concurrent.ConcurrentHashMap.newKeySet();
   private static final java.util.Set<Long> EMPTY_CHECKED = java.util.concurrent.ConcurrentHashMap.newKeySet();

   /** What was foreseen, for the log. */
   record Found(List<int[]> boxes, int candidates, int starts, int structures, long ms, List<String> skipped) {
   }

   private StructureKeep() {
   }

   /** The ground pieces' boxes of the structures foreseen near the network's roads, worked out on `threads` threads. */
   static Found boxes(ServerLevel level, Network network, TerrainSource land, int threads) {
      long t0 = System.nanoTime();
      ServerChunkCache cache = level.getChunkSource();
      ChunkGenerator generator = cache.getGenerator();
      ChunkGeneratorStructureState state = cache.getGeneratorState();
      RandomState random = cache.randomState();
      StructureTemplateManager templates = level.getServer().getStructureManager();
      long seed = state.getLevelSeed();
      // (The roads' straight ways, each with how far its route may swing off it.)
      List<double[]> ways = new ArrayList<>();
      double minX = Double.MAX_VALUE;
      double minZ = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double maxZ = -Double.MAX_VALUE;
      for (Network.Road road : network.roads) {
         List<Integer> chain = road.nodes();
         Network.Node a = network.nodes.get(chain.get(0));
         Network.Node b = network.nodes.get(chain.get(chain.size() - 1));
         double swing = Math.max(SWING, Fast.hypot(b.x() - a.x(), b.z() - a.z()) * 0.5) + REACH;
         for (int k = 0; k + 1 < chain.size(); k++) {
            Network.Node p = network.nodes.get(chain.get(k));
            Network.Node q = network.nodes.get(chain.get(k + 1));
            ways.add(new double[]{p.x(), p.z(), q.x(), q.z(), swing});
            minX = Math.min(minX, Math.min(p.x(), q.x()) - swing);
            minZ = Math.min(minZ, Math.min(p.z(), q.z()) - swing);
            maxX = Math.max(maxX, Math.max(p.x(), q.x()) + swing);
            maxZ = Math.max(maxZ, Math.max(p.z(), q.z()) + swing);
         }
      }

      List<int[]> boxes = Collections.synchronizedList(new ArrayList<>());
      List<String> skipped = new ArrayList<>();
      FORESEEN.clear();
      EMPTY_PASSED.clear();
      EMPTY_CHECKED.clear();
      SEEN.set(0);
      MATCHED.set(0);
      MISSED.set(0);
      ABSENT.set(0);
      area = ways;
      if (ways.isEmpty()) {
         return new Found(boxes, 0, 0, 0, 0L, skipped);
      }

      // (The candidate chunks, set by set: one a spread region, where its placement says a start goes.)
      List<Object[]> candidates = new ArrayList<>();
      for (Holder<StructureSet> set : state.possibleStructureSets()) {
         StructurePlacement placement = set.value().placement();
         if (!(placement instanceof RandomSpreadStructurePlacement spread)) {
            // (Concentric rings: the strongholds, underground. Other mods' own placements are not foreseen.)
            set.unwrapKey().ifPresent(k -> skipped.add(k.location().toString()));
            continue;
         }

         boolean surface = false;
         for (StructureSet.StructureSelectionEntry e : set.value().structures()) {
            surface |= e.structure().value().step() == GenerationStep.Decoration.SURFACE_STRUCTURES;
         }

         if (!surface) {
            continue;
         }

         int s = spread.spacing();
         int r0 = Math.floorDiv(Math.floorDiv((int)Math.floor(minX), 16), s);
         int r1 = Math.floorDiv(Math.floorDiv((int)Math.ceil(maxX), 16), s);
         int q0 = Math.floorDiv(Math.floorDiv((int)Math.floor(minZ), 16), s);
         int q1 = Math.floorDiv(Math.floorDiv((int)Math.ceil(maxZ), 16), s);
         for (int rx = r0; rx <= r1; rx++) {
            for (int rz = q0; rz <= q1; rz++) {
               ChunkPos c = spread.getPotentialStructureChunk(seed, rx * s, rz * s);
               if (near(ways, c.getMiddleBlockX(), c.getMiddleBlockZ())) {
                  candidates.add(new Object[]{set, c});
               }
            }
         }
      }

      AtomicInteger starts = new AtomicInteger();
      AtomicInteger kept = new AtomicInteger();
      ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
         Thread t = new Thread(r, "Settlements2-roads-structures");
         t.setDaemon(true);
         return t;
      });
      try {
         List<Future<?>> jobs = new ArrayList<>();
         for (Object[] cand : candidates) {
            @SuppressWarnings("unchecked")
            Holder<StructureSet> set = (Holder<StructureSet>)cand[0];
            ChunkPos c = (ChunkPos)cand[1];
            jobs.add(pool.submit(() -> {
               if (!set.value().placement().isStructureChunk(state, c.x, c.z)) {
                  EMPTY_CHECKED.add(c.toLong());
                  return;
               }

               StructureStart start = pick(level, generator, random, templates, seed, set.value(), c);
               if (start == null) {
                  EMPTY_PASSED.add(c.toLong());
                  return;
               }

               starts.incrementAndGet();
               if (start.getStructure().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
                  EMPTY_PASSED.add(c.toLong());
                  return;
               }

               FORESEEN.put(c.toLong(), key(level, start.getStructure()));

               boolean any = false;
               for (StructurePiece piece : start.getPieces()) {
                  BoundingBox b = piece.getBoundingBox();
                  int ground = (int)Math.floor(land.height((b.minX() + b.maxX()) / 2.0, (b.minZ() + b.maxZ()) / 2.0));
                  if (b.maxY() >= ground - GROUND) {
                     boxes.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()});
                     any = true;
                  }
               }

               kept.addAndGet(any ? 1 : 0);
            }));
         }

         for (Future<?> f : jobs) {
            try {
               f.get();
            } catch (java.util.concurrent.ExecutionException e) {
               // (One structure that cannot be foreseen, a mod's that needs the world itself: the rest still are.)
               Roads.LOGGER.debug("Settlements 2.0: Roads: a structure not foreseen", e.getCause());
            }
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      } finally {
         pool.shutdownNow();
      }

      return new Found(new ArrayList<>(boxes), candidates.size(), starts.get(), kept.get(), (System.nanoTime() - t0) / 1_000_000L, skipped);
   }

   /**
    * The start the game makes at chunk c for `set` (ChunkGenerator.createStructures: one structure, or a weighted pick
    * by the chunk's large-feature seed, the next on failure), or null for none; a structure Settlements 2 keeps off a
    * settlement fails there as in the game (ChunkGeneratorMixin).
    */
   private static StructureStart pick(ServerLevel level, ChunkGenerator generator, RandomState random, StructureTemplateManager templates, long seed,
      StructureSet set, ChunkPos c) {
      List<StructureSet.StructureSelectionEntry> list = set.structures();
      if (list.size() == 1) {
         return start(level, generator, random, templates, seed, list.get(0), c);
      }

      List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(list);
      WorldgenRandom rnd = new WorldgenRandom(new LegacyRandomSource(0L));
      rnd.setLargeFeatureSeed(seed, c.x, c.z);
      int total = 0;
      for (StructureSet.StructureSelectionEntry e : left) {
         total += e.weight();
      }

      while (!left.isEmpty()) {
         int j = rnd.nextInt(total);
         int k = 0;
         for (StructureSet.StructureSelectionEntry e : left) {
            j -= e.weight();
            if (j < 0) {
               break;
            }

            k++;
         }

         StructureSet.StructureSelectionEntry e = left.get(k);
         StructureStart s = start(level, generator, random, templates, seed, e, c);
         if (s != null) {
            return s;
         }

         left.remove(k);
         total -= e.weight();
      }

      return null;
   }

   /** One structure's start at chunk c as tryGenerateStructure makes it (no references yet: 0), or null if not valid. */
   private static StructureStart start(ServerLevel level, ChunkGenerator generator, RandomState random, StructureTemplateManager templates, long seed,
      StructureSet.StructureSelectionEntry entry, ChunkPos c) {
      if (VillageFilter.suppressed(entry.structure()) || VillageFilter.onSettlement(entry.structure(), generator, c)) {
         return null;
      }

      Structure structure = entry.structure().value();
      StructureStart s = structure.generate(level.registryAccess(), generator, generator.getBiomeSource(), random, templates, seed, c, 0, level,
         structure.biomes()::contains);
      return s.isValid() ? s : null;
   }

   private static String key(ServerLevel level, Structure structure) {
      var id = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getKey(structure);
      return id == null ? "?" : id.toString();
   }

   /** A new chunk near the roads' ways: its surface starts against those foreseen there (1h.16's check). */
   static void onChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
      if (!event.isNewChunk() || area.isEmpty() || !(event.getLevel() instanceof ServerLevel level)
         || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
         return;
      }

      ChunkPos pos = event.getChunk().getPos();
      if (!near(area, pos.getMiddleBlockX(), pos.getMiddleBlockZ())) {
         return;
      }

      String want = FORESEEN.get(pos.toLong());
      boolean found = false;
      for (var e : event.getChunk().getAllStarts().entrySet()) {
         if (!e.getValue().isValid() || e.getKey().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
            continue;
         }

         String got = key(level, e.getKey());
         int n = SEEN.incrementAndGet();
         if (got.equals(want)) {
            MATCHED.incrementAndGet();
            found = true;
         } else if (MISSED.incrementAndGet() <= 10) {
            Roads.LOGGER.info("Settlements 2.0: Roads: a structure not foreseen: {} at chunk {} (foreseen there: {})", got, pos, want);
         }

         if (n % 50 == 0) {
            report();
         }
      }

      if (want != null && !found && ABSENT.incrementAndGet() <= 10) {
         Roads.LOGGER.info("Settlements 2.0: Roads: a structure foreseen but not made: {} at chunk {}", want, pos);
      }
   }

   /**
    * 1h.16's check in the smoke runs (the chunks a smoke run makes are few, mostly the spawn's): about 30 foreseen
    * start chunks and 30 foreseen empty (20 whose placement check passed, 10 it did not), each made to its structure
    * starts (cheap: no terrain yet) and its surface starts compared with the foresight.
    */
   static void sample(ServerLevel level) {
      List<Long> yes = new ArrayList<>(FORESEEN.keySet());
      List<Long> passed = new ArrayList<>();
      List<Long> checked = new ArrayList<>();
      for (long c : EMPTY_PASSED) {
         if (!FORESEEN.containsKey(c)) {
            passed.add(c);
         }
      }

      for (long c : EMPTY_CHECKED) {
         if (!FORESEEN.containsKey(c) && !EMPTY_PASSED.contains(c)) {
            checked.add(c);
         }
      }

      Collections.sort(yes);
      Collections.sort(passed);
      Collections.sort(checked);
      long t0 = System.nanoTime();
      int right = 0;
      int other = 0;
      int none = 0;
      List<String> wrong = new ArrayList<>();
      List<Long> some = spaced(yes, 30);
      for (long c : some) {
         java.util.Set<String> got = surface(level, c);
         String want = FORESEEN.get(c);
         if (got.contains(want)) {
            right++;
         } else {
            other += got.isEmpty() ? 0 : 1;
            none += got.isEmpty() ? 1 : 0;
            wrong.add(new ChunkPos(c) + " foreseen " + want + ", made " + got);
         }
      }

      int empty = 0;
      int made = 0;
      List<Long> quiet = new ArrayList<>(spaced(passed, 20));
      quiet.addAll(spaced(checked, 10));
      for (long c : quiet) {
         java.util.Set<String> got = surface(level, c);
         if (got.isEmpty()) {
            empty++;
         } else {
            made++;
            wrong.add(new ChunkPos(c) + " foreseen empty, made " + got);
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: smoke: structure foresight checked on {} foreseen start chunks: {} right, {} another made, {} none made;"
         + " on {} chunks foreseen empty: {} empty, {} with a start; in {} ms{}", some.size(), right, other, none, quiet.size(), empty, made,
         (System.nanoTime() - t0) / 1_000_000L, wrong.isEmpty() ? "" : ": " + wrong);
   }

   /** At most n of a sorted list, spread over it. */
   private static List<Long> spaced(List<Long> all, int n) {
      if (all.size() <= n) {
         return all;
      }

      List<Long> out = new ArrayList<>(n);
      for (int k = 0; k < n; k++) {
         out.add(all.get((int)((long)k * all.size() / n)));
      }

      return out;
   }

   /** The surface structures the game starts in chunk c (made to its structure starts). */
   private static java.util.Set<String> surface(ServerLevel level, long c) {
      ChunkPos p = new ChunkPos(c);
      net.minecraft.world.level.chunk.ChunkAccess chunk = level.getChunk(p.x, p.z, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS, true);
      java.util.Set<String> out = new java.util.TreeSet<>();
      for (var e : chunk.getAllStarts().entrySet()) {
         if (e.getValue().isValid() && e.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES) {
            out.add(key(level, e.getKey()));
         }
      }

      return out;
   }

   /** The check so far, to the log. */
   static void report() {
      if (SEEN.get() > 0 || ABSENT.get() > 0) {
         Roads.LOGGER.info("Settlements 2.0: Roads: structures in new chunks by the roads' ways: {} seen, {} foreseen right, {} not foreseen, {} foreseen but not made",
            SEEN.get(), MATCHED.get(), MISSED.get(), ABSENT.get());
      }
   }

   /** Whether a point lies within a way's swing of it. */
   private static boolean near(List<double[]> ways, double x, double z) {
      for (double[] w : ways) {
         double dx = w[2] - w[0];
         double dz = w[3] - w[1];
         double l2 = dx * dx + dz * dz;
         double t = l2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - w[0]) * dx + (z - w[1]) * dz) / l2));
         if (Fast.hypot(x - w[0] - dx * t, z - w[1] - dz * t) <= w[4]) {
            return true;
         }
      }

      return false;
   }
}
