/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Style;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * The settlement's planted trees as real Minecraft trees (the user's 34th list, 1f.16: "every wer u have put trees so far,
 * replace them with propper trees ... put trees that is already in minecraft ... remove the individual log and leave
 * block from the trees that is colliding or going inside the structure"; their picks of 2026-11-09,
 * docs/picks/list34-trees.json): the tree the biome grows, from its own list of features; where it grows none, the
 * climate's (oak, spruce in cold lands, acacia in hot).
 *
 * <p>Each tree is grown into a buffer by vanilla's own tree code (TreeFeature's doPlace) and set only if it stands wholly
 * in its trunk's chunk: a chunk built after this one would fell a tree reaching into it as it shapes its ground
 * (ChunkBuilder.shape). Of the few tries (the biome's trees by turns, a few growths each, then the climate's), the first
 * that fits is set; none fitting, none is. Its blocks only into air or what trees replace, and none under anything
 * built (a roof, an eave, an arch over it): what would collide or go inside a structure is left out, block by block.
 * The leaves are set persistent (they would decay with their distances unset, and a cut crown would).
 */
public final class VanillaTrees {
   /** How many growths of each tree are tried for one that fits its chunk. */
   private static final int GROWTHS = 3;
   /** How high over a tree's block something built still counts as over it (a roof, an eave). */
   private static final int COVER = 16;

   /** Trees set and not set (no try fitting its chunk) so far: the smoke run logs them. */
   public static final java.util.concurrent.atomic.AtomicInteger SET = new java.util.concurrent.atomic.AtomicInteger();
   public static final java.util.concurrent.atomic.AtomicInteger UNSET = new java.util.concurrent.atomic.AtomicInteger();

   private static volatile Method doPlace;
   private static volatile boolean tried;
   private static final Map<Biome, List<ConfiguredFeature<?, ?>>> BY_BIOME = new IdentityHashMap<>();

   private VanillaTrees() {
   }

   /**
    * Tree t (its trunk's foot at t.x, t.y, t.z) in chunk cx, cz, built after everything else of the chunk; whether one
    * fitting its chunk was set.
    */
   static boolean place(WorldGenLevel level, ChunkWork.Tree t, Style.Climate climate, int cx, int cz) {
      if (t.kind() != null) {
         return placeGarden(level, t, cx, cz);
      }

      Method grow = method();
      if (grow == null) {
         UNSET.incrementAndGet();
         return false;
      }

      BlockPos origin = new BlockPos(t.x(), t.y(), t.z());
      List<ConfiguredFeature<?, ?>> tries = new ArrayList<>(biomeTrees(level, level.getBiome(origin)));
      int first = tries.isEmpty() ? 0 : Math.floorMod(t.seed(), tries.size());
      List<ConfiguredFeature<?, ?>> order = new ArrayList<>();
      for (int k = 0; k < tries.size(); k++) {
         order.add(tries.get((first + k) % tries.size()));
      }

      ConfiguredFeature<?, ?> fallback = climateTree(level, climate);
      if (fallback != null) {
         order.add(fallback);
      }

      if (t.big() ? biggest(level, grow, order, origin, t.seed(), cx, cz) : grows(level, grow, order, origin, t.seed(), cx, cz)) {
         SET.incrementAndGet();
         return true;
      }

      UNSET.incrementAndGet();
      return false;
   }

   /**
    * A tree of one kind (`key`, a vanilla tree feature: a tree farm's own wood, a cherry, an azalea) with its trunk's foot
    * at `origin` in chunk cx, cz, as `place`; whether one fitting its chunk was set.
    */
   static boolean placeKind(WorldGenLevel level, BlockPos origin, ResourceKey<ConfiguredFeature<?, ?>> key, long seed, int cx, int cz) {
      Method grow = method();
      ConfiguredFeature<?, ?> feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOptional(key).orElse(null);
      return grow != null && feature != null && grows(level, grow, List.of(feature), origin, seed, cx, cz);
   }

   /**
    * A garden's tree of its own kind (t.kind: the user's picks of 2026-11-19, docs/picks/garden-trees-2026-11-19.json),
    * grown whole in its chunk; one that does not fit stays a sapling of its kind (a flowering azalea bush for an azalea),
    * as the tree farms' do. Whether the tree was set.
    */
   private static boolean placeGarden(WorldGenLevel level, ChunkWork.Tree t, int cx, int cz) {
      BlockPos origin = new BlockPos(t.x(), t.y(), t.z());
      ResourceKey<ConfiguredFeature<?, ?>> key = ResourceKey.create(Registries.CONFIGURED_FEATURE,
         net.minecraft.resources.ResourceLocation.withDefaultNamespace(t.kind()));
      if (placeKind(level, origin, key, t.seed(), cx, cz)) {
         SET.incrementAndGet();
         return true;
      }

      UNSET.incrementAndGet();
      net.minecraft.world.level.block.Block sapling = switch (t.kind()) {
         case "cherry" -> net.minecraft.world.level.block.Blocks.CHERRY_SAPLING;
         case "azalea_tree" -> net.minecraft.world.level.block.Blocks.FLOWERING_AZALEA;
         case "spruce" -> net.minecraft.world.level.block.Blocks.SPRUCE_SAPLING;
         case "acacia" -> net.minecraft.world.level.block.Blocks.ACACIA_SAPLING;
         default -> net.minecraft.world.level.block.Blocks.OAK_SAPLING;
      };
      BlockState there = level.getBlockState(origin);
      BlockState state = sapling.defaultBlockState();
      if ((there.isAir() || there.is(BlockTags.REPLACEABLE_BY_TREES)) && state.canSurvive(level, origin)) {
         level.setBlock(origin, state, 2 | 16);
      }

      return false;
   }

   /** The first of `order`'s trees, a few growths each, standing wholly in chunk cx, cz, set; whether one was. */
   private static boolean grows(WorldGenLevel level, Method grow, List<ConfiguredFeature<?, ?>> order, BlockPos origin, long seed, int cx, int cz) {
      for (ConfiguredFeature<?, ?> feature : order) {
         if (!(feature.config() instanceof TreeConfiguration config) || !(feature.feature() instanceof TreeFeature tree)) {
            continue;
         }

         for (int g = 0; g < GROWTHS; g++) {
            Map<BlockPos, BlockState> grown = grow(grow, tree, config, level, origin, seed * 31L + g * 7919L);
            if (grown != null && fits(grown, cx, cz)) {
               set(level, grown);
               return true;
            }
         }
      }

      return false;
   }

   /**
    * The biggest (most logs, then most blocks) of all `order`'s trees, BIG_GROWTHS growths each, standing wholly in chunk
    * cx, cz, set; whether one was. A village green's old tree (the 35th list's 1g.17: the first growth that fitted was a
    * sapling's).
    */
   private static boolean biggest(WorldGenLevel level, Method grow, List<ConfiguredFeature<?, ?>> order, BlockPos origin, long seed, int cx, int cz) {
      Map<BlockPos, BlockState> best = null;
      long bestSize = -1;
      for (ConfiguredFeature<?, ?> feature : order) {
         if (!(feature.config() instanceof TreeConfiguration config) || !(feature.feature() instanceof TreeFeature tree)) {
            continue;
         }

         for (int g = 0; g < BIG_GROWTHS; g++) {
            Map<BlockPos, BlockState> grown = grow(grow, tree, config, level, origin, seed * 31L + g * 7919L);
            if (grown == null || !fits(grown, cx, cz)) {
               continue;
            }

            long logs = grown.values().stream().filter(s -> s.is(BlockTags.LOGS)).count();
            long size = logs * 10000L + grown.size();
            if (size > bestSize) {
               bestSize = size;
               best = grown;
            }
         }
      }

      if (best == null) {
         return false;
      }

      set(level, best);
      return true;
   }

   /** How many growths of each tree are tried for a big tree (ChunkWork.Tree.big). */
   private static final int BIG_GROWTHS = 8;

   /** A tree grown into a buffer (null: it does not grow there). */
   private static Map<BlockPos, BlockState> grow(Method grow, TreeFeature tree, TreeConfiguration config, WorldGenLevel level, BlockPos origin, long seed) {
      Map<BlockPos, BlockState> got = new LinkedHashMap<>();
      BiConsumer<BlockPos, BlockState> put = (p, s) -> got.put(p.immutable(), s);
      FoliagePlacer.FoliageSetter leaves = new FoliagePlacer.FoliageSetter() {
         @Override
         public void set(BlockPos p, BlockState s) {
            got.put(p.immutable(), s);
         }

         @Override
         public boolean isSet(BlockPos p) {
            return got.containsKey(p);
         }
      };

      try {
         boolean ok = (Boolean)grow.invoke(tree, level, RandomSource.create(seed), origin, put, put, leaves, config);
         return ok && !got.isEmpty() ? got : null;
      } catch (ReflectiveOperationException | RuntimeException e) {
         return null;
      }
   }

   /** Whether all of a grown tree stands in chunk cx, cz. */
   private static boolean fits(Map<BlockPos, BlockState> grown, int cx, int cz) {
      for (BlockPos p : grown.keySet()) {
         if (p.getX() >> 4 != cx || p.getZ() >> 4 != cz) {
            return false;
         }
      }

      return true;
   }

   /** A grown tree's blocks: into air or what trees replace, none under anything built; its leaves persistent. */
   private static void set(WorldGenLevel level, Map<BlockPos, BlockState> grown) {
      BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos();
      for (Map.Entry<BlockPos, BlockState> e : grown.entrySet()) {
         BlockPos p = e.getKey();
         BlockState state = e.getValue();
         BlockState was = level.getBlockState(p);
         // (The dirt under the trunk vanilla sets where the ground was grass: leave the ground as it is.)
         if (!was.isAir() && !was.is(BlockTags.REPLACEABLE_BY_TREES)) {
            continue;
         }

         if (covered(level, p, grown, up)) {
            continue;
         }

         if (state.hasProperty(BlockStateProperties.PERSISTENT)) {
            state = state.setValue(BlockStateProperties.PERSISTENT, true);
         }

         level.setBlock(p, state, 2 | 16);
      }
   }

   /** Whether something built stands over a block within COVER (a tree's own blocks and other trees' do not count). */
   private static boolean covered(WorldGenLevel level, BlockPos p, Map<BlockPos, BlockState> grown, BlockPos.MutableBlockPos up) {
      for (int k = 1; k <= COVER; k++) {
         up.set(p.getX(), p.getY() + k, p.getZ());
         if (grown.containsKey(up)) {
            continue;
         }

         BlockState s = level.getBlockState(up);
         if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.REPLACEABLE_BY_TREES) && s.getFluidState().isEmpty()) {
            return true;
         }
      }

      return false;
   }

   /** The trees a biome grows: every tree among its plants' features, nested selectors included, in their order. */
   private static List<ConfiguredFeature<?, ?>> biomeTrees(WorldGenLevel level, Holder<Biome> biome) {
      synchronized (BY_BIOME) {
         List<ConfiguredFeature<?, ?>> got = BY_BIOME.get(biome.value());
         if (got != null) {
            return got;
         }

         got = new ArrayList<>();
         List<HolderSet<PlacedFeature>> steps = biome.value().getGenerationSettings().features();
         int step = GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
         if (step < steps.size()) {
            for (Holder<PlacedFeature> placed : steps.get(step)) {
               for (ConfiguredFeature<?, ?> f : (Iterable<ConfiguredFeature<?, ?>>)placed.value().feature().value().getFeatures()::iterator) {
                  if (f.feature() == Feature.TREE && !got.contains(f)) {
                     got.add(f);
                  }
               }
            }
         }

         BY_BIOME.put(biome.value(), got);
         return got;
      }
   }

   /** The climate's tree where the biome grows none (the user's pick): oak, spruce in cold lands, acacia in hot. */
   private static ConfiguredFeature<?, ?> climateTree(WorldGenLevel level, Style.Climate climate) {
      ResourceKey<ConfiguredFeature<?, ?>> key = climate == Style.Climate.COLD ? TreeFeatures.SPRUCE : climate == Style.Climate.HOT ? TreeFeatures.ACACIA : TreeFeatures.OAK;
      return level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOptional(key).orElse(null);
   }

   /** TreeFeature's own growing (private in vanilla; NeoForge runs on its official names). */
   private static Method method() {
      Method m = doPlace;
      if (m == null && !tried) {
         tried = true;
         try {
            m = TreeFeature.class.getDeclaredMethod("doPlace", WorldGenLevel.class, RandomSource.class, BlockPos.class, BiConsumer.class, BiConsumer.class,
               FoliagePlacer.FoliageSetter.class, TreeConfiguration.class);
            m.setAccessible(true);
            doPlace = m;
         } catch (ReflectiveOperationException | RuntimeException e) {
            com.settlements2.Settlements2.LOGGER.warn("Settlements 2: vanilla trees cannot be grown here ({}); the settlements' trees are left out", e.toString());
            m = null;
         }
      }

      return m;
   }
}
