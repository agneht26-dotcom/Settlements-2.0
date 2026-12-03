/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.terrain.TerrainSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The land as the world generator will make it, read without generating chunks (safe on planning threads; 1.0's
 * Terrain): the ground (the bed under water) and the water over it. Two ways:
 * <ul>
 *    <li>fast (the default): the world's preliminary surface, as vanilla works it out for its aquifers: the height
 *    where the noise router's initial density (without jaggedness) turns solid, found by a few evaluations, at a
 *    threshold calibrated on the real ground at start; land under the sea level is water. Within five blocks of the
 *    sea level, where the estimate decides land or water and errs most, the height is refined on the router's final
 *    density (what the generator itself turns solid, without its cell interpolation): a few more evaluations, not a
 *    noise chunk. Off by a few blocks from the finished land elsewhere (no peaks' jaggedness, no caves); the builder
 *    reads the real ground in each chunk anyway.</li>
 *    <li>exact: the generator's base column, which sets up a noise chunk for every column (milliseconds each).</li>
 * </ul>
 * Plans read it through a {@link com.settlements2.core.terrain.RasterTerrain}.
 */
public final class NoiseTerrain implements TerrainSource {
   /** Vanilla's threshold for the preliminary surface (NoiseChunk). */
   private static final double SOLID = 0.390625;
   private final ServerLevel level;
   private final ChunkGenerator generator;
   private final RandomState random;
   private final DensityFunction initial;
   /** The router's final density: solid above 0 (before the generator's cell interpolation). */
   private final DensityFunction fin;
   private final boolean exact;
   private final int sea;
   private final int minY;
   private final int maxY;
   /** The density the surface is found at: calibrated on this world's real ground (see {@link #calibrate}). */
   private final double threshold;
   private final java.util.concurrent.atomic.AtomicInteger refined = new java.util.concurrent.atomic.AtomicInteger();
   /** Time spent reading the land (sample) and the biomes, summed over the threads (nanoseconds; logged with each plan). */
   private final java.util.concurrent.atomic.LongAdder landNanos = new java.util.concurrent.atomic.LongAdder();
   private final java.util.concurrent.atomic.LongAdder biomeNanos = new java.util.concurrent.atomic.LongAdder();
   /**
    * The biomes read, by quart position (the performance pass, 2026-11-25, "Biome read cache"): the atlas asks two
    * questions of one cell at each of its points, and a site's climate is asked again and again. 65,536 slots.
    */
   private final com.settlements2.core.terrain.QuartCache<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes =
      new com.settlements2.core.terrain.QuartCache<>(16);
   /**
    * Free TerraForged's rivers flow above the sea level, so the planner took them for land and planned the town across
    * them (user, 2026-10-14: "settlements generating on FTF rivers will try to leave the rivers alone so the rivers go
    * through settlements continuously, without getting blocked by structures"). With FTF installed a place in one of
    * its river biomes is read as water, RIVER_DEPTH deep, its surface at the land's height there; the planner then
    * keeps the town off it, opens the walls across it and bridges it, as for any river.
    */
   private final boolean rivers;
   static final int RIVER_DEPTH = 3;

   public NoiseTerrain(ServerLevel level, boolean exact) {
      this.level = level;
      this.generator = level.getChunkSource().getGenerator();
      this.random = level.getChunkSource().randomState();
      this.initial = this.random.router().initialDensityWithoutJaggedness();
      this.fin = this.random.router().finalDensity();
      this.exact = exact;
      this.sea = this.generator.getSeaLevel();
      this.minY = level.getMinBuildHeight();
      this.maxY = level.getMaxBuildHeight() - 1;
      this.threshold = exact ? SOLID : this.calibrate();
      this.rivers = net.neoforged.fml.ModList.get().isLoaded("freeterraforged");
   }

   /** Whether the biome at a place (on its surface) is a river (FTF's rivers; see {@link #rivers}). */
   private boolean river(int x, int y, int z) {
      return this.biome(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(y),
         net.minecraft.core.QuartPos.fromBlock(z), this.random.sampler()).is(net.minecraft.tags.BiomeTags.IS_RIVER);
   }

   /**
    * The initial density at the real ground's surface, over 64 places round the centre (the exact ground read
    * there): its median is where this world's land turns solid. Vanilla's own threshold puts the land 7 to 10 blocks
    * low and turns much lowland into water; this follows any terrain mod's router as well.
    */
   private double calibrate() {
      java.util.List<Double> at = new java.util.ArrayList<>();
      for (int i = 0; i < 8; i++) {
         for (int j = 0; j < 8; j++) {
            int x = (i - 4) * 500 + 123;
            int z = (j - 4) * 500 + 321;
            int y = this.generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, this.level, this.random) - 1;
            double below = this.density(x, y, z);
            double above = this.density(x, y + 1, z);
            if (!Double.isNaN(below) && !Double.isNaN(above)) {
               at.add((below + above) / 2.0);
            }
         }
      }

      if (at.isEmpty()) {
         return SOLID;
      }

      java.util.Collections.sort(at);
      return Math.max(-1.0, Math.min(1.0, at.get(at.size() / 2)));
   }

   /** The density threshold the fast land uses. */
   public double threshold() {
      return this.threshold;
   }

   @Override
   public int seaLevel() {
      return this.sea;
   }

   @Override
   public boolean forest(double x, double z) {
      // (The biome at the sea level + 8, as PlanService.style reads the climate.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea + 8), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.tags.BiomeTags.IS_FOREST) || biome.is(net.minecraft.tags.BiomeTags.IS_TAIGA)
         || biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE);
   }

   @Override
   public int climate(double x, double z) {
      // (The biome where forest() reads it, as PlanService.style reads a town's climate.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea + 8), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return com.settlements2.core.world.Style.Climate.of(biome.value().getBaseTemperature()).ordinal();
   }

   @Override
   public boolean ocean(double x, double z) {
      // (The biome at the sea level, as forest() reads it higher up: an ocean biome, deep or not.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN);
   }

   @Override
   public boolean riverWater(double x, double z) {
      // (The biome at the sea level, as ocean() reads it, the same cached read; then the land: a river biome's bank is no
      // river. LIST-40 1n.3, the user's pick "Rivers only": lakes and ponds are not counted.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.tags.BiomeTags.IS_RIVER) && this.water(x, z);
   }

   @Override
   public boolean beach(double x, double z) {
      // (The biome eight over the sea level, as forest() reads it (the same cached read): a beach, a snowy beach, a mod's
      // beach or a stony shore; LIST-40 1n.14, Atlas.COAST_BACK.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea + 8), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) || biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_BEACH)
         || biome.is(net.minecraft.world.level.biome.Biomes.STONY_SHORE);
   }

   @Override
   public boolean swamp(double x, double z) {
      // (The biome eight over the sea level, as forest() reads it: a swamp, a mangrove swamp or a mod's swamp; 1m.21.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea + 8), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.world.level.biome.Biomes.SWAMP) || biome.is(net.minecraft.world.level.biome.Biomes.MANGROVE_SWAMP)
         || biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_SWAMP);
   }

   /**
    * Free TerraForged's own wetland regions (1m.67, the user's screenshot of 2026-11-20: "dont put any strucutres or
    * settlements on freeterraforged wetland terrain regions"; their biomes are a beach's and a shallow sea's, so no biome
    * tells them): FTF's cell at the place, its terrain's category WETLAND, read by reflection (no build dependency on FTF):
    * ((FTFRandomState)randomState).generatorContext().lookup.lookup(x, z).terrain.getCategory(). False without FTF, in a
    * world not made by it, or when its classes changed (logged once, then off).
    */
   @Override
   public boolean wetland(double x, double z) {
      if (!this.rivers || Ftf.broken) {
         return false;
      }

      try {
         Object lookup = Ftf.lookup(this.random);
         if (lookup == null) {
            return false;
         }

         Object cell = Ftf.LOOKUP.invoke(lookup, (int)Math.floor(x), (int)Math.floor(z));
         Object terrain = cell == null ? null : Ftf.TERRAIN.get(cell);
         Object category = terrain == null ? null : Ftf.CATEGORY.invoke(terrain);
         return category instanceof Enum<?> e && "WETLAND".equals(e.name());
      } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
         Ftf.broken = true;
         com.settlements2.Settlements2.LOGGER.warn("Settlements 2: Free TerraForged's wetlands could not be read ({}); towns may stand near them", e.toString());
         return false;
      }
   }

   /**
    * Research for the user's pick of 2026-11-25 ("Keep + research FTF rivers"; the smoke run's -Ps2.riverProbe=N): at
    * places over 4000 blocks round the centre, on land at or over the sea level (where sampleNow asks for a river), the
    * river biome (read straight, not kept) against FTF's cell: its terrain a river's, a lake's or a wetland's (the
    * pre-check FTF's own biome search uses for river biomes: BiomeLocateCellOptimization.TargetFilter.canMatchRaw),
    * its riverMask and riverZone. Timed on separate places (each read cold), compared on a third set. Nothing planned
    * changes.
    */
   public String riverProbe(int n) {
      if (!this.rivers || Ftf.broken) {
         return "no Free TerraForged";
      }

      try {
         Class<?> terrainClass = Class.forName("etcodehome.freeterraforged.world.worldgen.cell.terrain.Terrain");
         java.lang.reflect.Method isRiver = terrainClass.getMethod("isRiver");
         java.lang.reflect.Method isWetland = terrainClass.getMethod("isWetland");
         java.lang.reflect.Method isLake = terrainClass.getMethod("isLake");
         Class<?> cellClass = Class.forName("etcodehome.freeterraforged.world.worldgen.cell.Cell");
         java.lang.reflect.Field mask = cellClass.getField("riverMask");
         java.lang.reflect.Field zone = cellClass.getField("riverZone");
         Object lookup = Ftf.lookup(this.random);
         if (lookup == null) {
            return "no FTF cell lookup";
         }

         java.util.Random r = new java.util.Random(20261125L);
         int[][] places = new int[3 * n][];
         int k = 0;
         while (k < places.length) {
            int x = r.nextInt(4000) - 2000;
            int z = r.nextInt(4000) - 2000;
            int ground = this.surface(x, z);
            if (Math.abs(ground - (this.sea - 1)) <= 5) {
               ground = this.refine(x, z, ground);
            }

            if (ground >= this.sea - 1) {
               places[k++] = new int[]{x, ground, z};
            }
         }

         long cellNs = 0L;
         for (int i = 0; i < n; i++) {
            int[] p = places[i];
            long t0 = System.nanoTime();
            Object cell = Ftf.LOOKUP.invoke(lookup, p[0], p[2]);
            Object terrain = Ftf.TERRAIN.get(cell);
            boolean allow = (Boolean)isRiver.invoke(terrain) || (Boolean)isWetland.invoke(terrain) || (Boolean)isLake.invoke(terrain);
            cellNs += System.nanoTime() - t0;
            k += allow ? 0 : 1;
         }

         long biomeNs = 0L;
         var source = this.generator.getBiomeSource();
         var sampler = this.random.sampler();
         for (int i = n; i < 2 * n; i++) {
            int[] p = places[i];
            long t0 = System.nanoTime();
            boolean river = source.getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(p[0]), net.minecraft.core.QuartPos.fromBlock(p[1]),
               net.minecraft.core.QuartPos.fromBlock(p[2]), sampler).is(net.minecraft.tags.BiomeTags.IS_RIVER);
            biomeNs += System.nanoTime() - t0;
            k += river ? 1 : 0;
         }

         int rivers = 0;
         int allowed = 0;
         int missed = 0;
         float maskTop = -1.0f;
         java.util.Map<String, int[]> zones = new java.util.TreeMap<>();
         float[] masks = new float[n];
         boolean[] riverAt = new boolean[n];
         for (int i = 2 * n; i < 3 * n; i++) {
            int[] p = places[i];
            boolean river = source.getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(p[0]), net.minecraft.core.QuartPos.fromBlock(p[1]),
               net.minecraft.core.QuartPos.fromBlock(p[2]), sampler).is(net.minecraft.tags.BiomeTags.IS_RIVER);
            Object cell = Ftf.LOOKUP.invoke(lookup, p[0], p[2]);
            Object terrain = Ftf.TERRAIN.get(cell);
            boolean allow = (Boolean)isRiver.invoke(terrain) || (Boolean)isWetland.invoke(terrain) || (Boolean)isLake.invoke(terrain);
            float m = mask.getFloat(cell);
            Object z = zone.get(cell);
            rivers += river ? 1 : 0;
            allowed += allow ? 1 : 0;
            missed += river && !allow ? 1 : 0;
            masks[i - 2 * n] = m;
            riverAt[i - 2 * n] = river;
            if (river) {
               maskTop = Math.max(maskTop, m);
            }

            zones.computeIfAbsent(String.valueOf(z), key -> new int[2])[river ? 0 : 1]++;
         }

         int maskFalse = 0;
         for (int i = 0; i < n; i++) {
            maskFalse += !riverAt[i] && masks[i] <= maskTop ? 1 : 0;
         }

         StringBuilder zs = new StringBuilder();
         zones.forEach((name, c) -> zs.append(' ').append(name).append(' ').append(c[0]).append('/').append(c[1]));
         return String.format("%d land places: river biome at %d; the cell's pre-check (river, lake or wetland terrain) lets %d through, "
            + "%d river biomes it would miss; riverMask of the river biomes up to %.3f, %d other places at or under it; riverZone "
            + "(river biome/other):%s; cold reads: cell lookup + pre-check %.1f us, biome read %.1f us each", n, rivers, allowed, missed,
            maskTop, maskFalse, zs, cellNs / 1000.0 / n, biomeNs / 1000.0 / n);
      } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
         return "failed: " + e;
      }
   }

   /** Free TerraForged's classes, looked up once (1m.67). */
   private static final class Ftf {
      static volatile boolean broken;
      static final Class<?> RANDOM_STATE;
      static final java.lang.reflect.Method CONTEXT;
      static final java.lang.reflect.Field LOOKUP_FIELD;
      static final java.lang.reflect.Method LOOKUP;
      static final java.lang.reflect.Field TERRAIN;
      static final java.lang.reflect.Method CATEGORY;

      static {
         Class<?> rs = null;
         java.lang.reflect.Method context = null;
         java.lang.reflect.Field field = null;
         java.lang.reflect.Method lookup = null;
         java.lang.reflect.Field terrain = null;
         java.lang.reflect.Method category = null;
         try {
            rs = Class.forName("etcodehome.freeterraforged.world.worldgen.FTFRandomState");
            context = rs.getMethod("generatorContext");
            field = Class.forName("etcodehome.freeterraforged.world.worldgen.GeneratorContext").getField("lookup");
            lookup = Class.forName("etcodehome.freeterraforged.world.worldgen.cell.heightmap.WorldLookup").getMethod("lookup", int.class, int.class);
            terrain = Class.forName("etcodehome.freeterraforged.world.worldgen.cell.Cell").getField("terrain");
            category = Class.forName("etcodehome.freeterraforged.world.worldgen.cell.terrain.Terrain").getMethod("getCategory");
         } catch (ReflectiveOperationException | LinkageError e) {
            broken = true;
         }

         RANDOM_STATE = rs;
         CONTEXT = context;
         LOOKUP_FIELD = field;
         LOOKUP = lookup;
         TERRAIN = terrain;
         CATEGORY = category;
      }

      /** The world's FTF cell lookup, or null (not an FTF world, or its context not made yet). */
      static Object lookup(RandomState random) throws ReflectiveOperationException {
         if (!RANDOM_STATE.isInstance(random)) {
            return null;
         }

         Object context = CONTEXT.invoke(random);
         return context == null ? null : LOOKUP_FIELD.get(context);
      }
   }

   @Override
   public boolean frozenOcean(double x, double z) {
      // (The biome at the sea level, as ocean() reads it: a frozen ocean, deep or not; 1a.15, 1a.48.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_OCEAN) || biome.is(net.minecraft.world.level.biome.Biomes.DEEP_FROZEN_OCEAN);
   }

   @Override
   public boolean barren(double x, double z) {
      // (LIST-41 1o.14: the biome at the sea level, as frozenOcean() reads it: a frozen ocean's icebergs (packed ice with no
      // water over it), ice spikes and mushroom fields, NeoForge's mushroom tag too so a modded variant counts.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.is(net.minecraft.world.level.biome.Biomes.FROZEN_OCEAN) || biome.is(net.minecraft.world.level.biome.Biomes.DEEP_FROZEN_OCEAN)
         || biome.is(net.minecraft.world.level.biome.Biomes.ICE_SPIKES) || biome.is(net.minecraft.world.level.biome.Biomes.MUSHROOM_FIELDS)
         || biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_MUSHROOM);
   }

   @Override
   public boolean cold(double x, double z) {
      // (The biome eight over the sea level, as PlanService.style reads a settlement's climate: snowy under 0.15; 1a.19.)
      var biome = this.biome(net.minecraft.core.QuartPos.fromBlock((int)Math.floor(x)),
         net.minecraft.core.QuartPos.fromBlock(this.sea + 8), net.minecraft.core.QuartPos.fromBlock((int)Math.floor(z)), this.random.sampler());
      return biome.value().getBaseTemperature() < 0.15f;
   }

   @Override
   public double height(double x, double z) {
      return this.sample(x, z)[0];
   }

   @Override
   public double waterSurface(double x, double z) {
      return this.sample(x, z)[1];
   }

   /** The biome at a quart position (kept in `biomes`), its reading time counted (biomeNanos). */
   private net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome(int qx, int qy, int qz, net.minecraft.world.level.biome.Climate.Sampler sampler) {
      return this.biomes.get(qx, qy, qz, (x, y, z) -> {
         long t0 = System.nanoTime();
         try {
            return this.generator.getBiomeSource().getNoiseBiome(x, y, z, sampler);
         } finally {
            this.biomeNanos.add(System.nanoTime() - t0);
         }
      });
   }

   /** Biomes {asked, read from the world} so far (the rest from the cache). */
   public long[] biomeCounts() {
      return this.biomes.counts();
   }

   /** Milliseconds spent reading the land and the biomes so far, summed over the threads. */
   public long[] readMillis() {
      return new long[]{this.landNanos.sum() / 1000000, this.biomeNanos.sum() / 1000000};
   }

   @Override
   public double[] sample(double x, double z) {
      long t0 = System.nanoTime();
      try {
         return this.sampleNow(x, z);
      } finally {
         this.landNanos.add(System.nanoTime() - t0);
      }
   }

   private double[] sampleNow(double x, double z) {
      int bx = (int)Math.floor(x);
      int bz = (int)Math.floor(z);
      if (this.exact) {
         return this.exact(bx, bz);
      }

      int ground = this.surface(bx, bz);
      if (Math.abs(ground - (this.sea - 1)) <= 5) {
         // Near the sea level the estimate decides land or water, and it errs most there (beaches, shallows,
         // river banks): refined on the final density.
         this.refined.incrementAndGet();
         ground = this.refine(bx, bz, ground);
      }

      if (this.rivers && ground >= this.sea - 1 && this.river(bx, ground, bz)) {
         return new double[]{ground - RIVER_DEPTH, ground};
      }

      return new double[]{ground, ground < this.sea - 1 ? this.sea - 1 : Double.NaN};
   }

   /**
    * The exact ground and water from one base column (as the generator's heightmaps would give them, for the price of
    * one): the top block, then down through any water to the bed.
    */
   private double[] exact(int x, int z) {
      net.minecraft.world.level.NoiseColumn column = this.generator.getBaseColumn(x, z, this.level, this.random);
      int y = this.maxY;
      while (y > this.minY && column.getBlock(y).isAir()) {
         y--;
      }

      int surface = y;
      while (y > this.minY && !column.getBlock(y).getFluidState().isEmpty()) {
         y--;
      }

      return new double[]{y, surface > y ? surface : Double.NaN};
   }

   /** Samples refined on the final density so far (near the sea level). */
   public int refinedReads() {
      return this.refined.get();
   }

   /**
    * The top y where the final density is solid, near an estimate: bracketed in steps of 6 (a few steps at most;
    * the estimate is kept if it gets nowhere), then bisected.
    */
   private int refine(int x, int z, int guess) {
      int lo = guess - 6;
      int hi = guess + 6;
      for (int k = 0; k < 4 && lo > this.minY && !this.solidFinal(x, lo, z); k++) {
         hi = lo;
         lo -= 6;
      }

      for (int k = 0; k < 4 && hi < this.maxY && this.solidFinal(x, hi, z); k++) {
         lo = hi;
         hi += 6;
      }

      if (!this.solidFinal(x, lo, z) || this.solidFinal(x, hi, z)) {
         return guess;
      }

      while (hi - lo > 1) {
         int mid = (lo + hi) >>> 1;
         if (this.solidFinal(x, mid, z)) {
            lo = mid;
         } else {
            hi = mid;
         }
      }

      return lo;
   }

   /**
    * The depths under the land (blocks) the final density is read at for a cave's mouth, the likeliest solid first (most
    * land is solid six under): air at all of them is a mouth (caveMouth).
    */
   private static final int[] MOUTH_PROBES = {6, 1, 3, 9};
   private final java.util.concurrent.atomic.AtomicInteger caveReads = new java.util.concurrent.atomic.AtomicInteger();

   /**
    * Whether block x, z opens into a cave (LIST-40 1n.6, the user: "leave the area surrounding the cave entrance empty(no
    * fields or strucures) with hede around and no roads going over the cave entrance"): the final density, which holds
    * the noise caves (the cave entrances, cheese and spaghetti caves; Free TerraForged's router keeps them), is air from a
    * block under `land` (the land with no caves, the plan's own height there) down to nine under it. One read where the
    * ground is solid six under, as nearly everywhere. The carvers' caves and ravines are not in the density: the builder
    * finds what this misses in the real chunk (ChunkLayout).
    */
   @Override
   public boolean caveMouth(double x, double z, double land) {
      long t0 = System.nanoTime();
      try {
         int top = (int)Math.round(land);
         if (Double.isNaN(land) || top < this.sea - 1 || top - MOUTH_PROBES[3] <= this.minY) {
            return false; // (at or under the sea's level the land is water)
         }

         int bx = (int)Math.floor(x);
         int bz = (int)Math.floor(z);
         for (int d : MOUTH_PROBES) {
            this.caveReads.incrementAndGet();
            if (this.solidFinal(bx, top - d, bz)) {
               return false;
            }
         }

         return true;
      } finally {
         this.landNanos.add(System.nanoTime() - t0);
      }
   }

   /** Final-density reads made for cave mouths so far (caveMouth; logged with each plan). */
   public int caveReads() {
      return this.caveReads.get();
   }

   private boolean solidFinal(int x, int y, int z) {
      return this.fin.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0.0;
   }

   /** The top solid y of the preliminary surface: bracketed from the sea level in steps of 16, then bisected. */
   private int surface(int x, int z) {
      return this.surface(x, z, this.threshold);
   }

   /**
    * For the smoke test's comparison: the exact ground, whether water stands on it, the preliminary surface at the
    * calibrated threshold and at vanilla's, and the calibrated one refined on the final density.
    */
   public int[] compare(int x, int z) {
      double[] exact = this.exact(x, z);
      int fast = this.surface(x, z, this.threshold);
      return new int[]{(int)exact[0], Double.isNaN(exact[1]) ? 0 : 1, fast, this.surface(x, z, SOLID), this.refine(x, z, fast)};
   }

   private int surface(int x, int z, double threshold) {
      int lo;
      int hi;
      if (this.solid(x, this.sea, z, threshold)) {
         lo = this.sea;
         hi = Math.min(this.maxY, this.sea + 16);
         while (hi < this.maxY && this.solid(x, hi, z, threshold)) {
            lo = hi;
            hi = Math.min(this.maxY, hi + 16);
         }
      } else {
         hi = this.sea;
         lo = Math.max(this.minY, this.sea - 16);
         while (lo > this.minY && !this.solid(x, lo, z, threshold)) {
            hi = lo;
            lo = Math.max(this.minY, lo - 16);
         }
      }

      while (hi - lo > 1) {
         int mid = (lo + hi) >>> 1;
         if (this.solid(x, mid, z, threshold)) {
            lo = mid;
         } else {
            hi = mid;
         }
      }

      return lo;
   }

   private boolean solid(int x, int y, int z, double threshold) {
      return this.density(x, y, z) > threshold;
   }

   private double density(int x, int y, int z) {
      return this.initial.compute(new DensityFunction.SinglePointContext(x, y, z));
   }
}
