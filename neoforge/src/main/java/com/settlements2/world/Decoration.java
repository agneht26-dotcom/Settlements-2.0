/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.GroundPlan;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Settlements in the world's generation (1.0's Decoration): as each overworld chunk is decorated, first its share of
 * the settlements is built; then the world decorates it as usual, but on a settlement's ground (its town, fields and
 * the shaped land round it) no trees, plants, lakes, rocks, springs or surface features are placed (ores, caves and
 * snow still are).
 */
public final class Decoration {
   private static final GenerationStep.Decoration[] LEFT_OUT = {
      GenerationStep.Decoration.LAKES, GenerationStep.Decoration.LOCAL_MODIFICATIONS, GenerationStep.Decoration.SURFACE_STRUCTURES,
      GenerationStep.Decoration.FLUID_SPRINGS, GenerationStep.Decoration.VEGETAL_DECORATION
   };
   /**
    * The settlements of the chunk being decorated on this thread (null when there are none and no layer builds there;
    * empty when only a layer does).
    */
   private static final ThreadLocal<List<BuildPlan>> ACTIVE = new ThreadLocal<>();
   /** What keeps the world's trees and plants off the layers' ground in the chunk being decorated (null when none). */
   private static final ThreadLocal<List<Keeper>> KEEPERS = new ThreadLocal<>();
   /** The other mods' layers (Settlements 2.0: Roads), built into every overworld chunk after its settlements. */
   private static final List<Layer> LAYERS = new java.util.concurrent.CopyOnWriteArrayList<>();

   /**
    * Another mod's work built into the world's chunks as they are decorated (Settlements 2.0: Roads, docs/ROADS.md
    * §11.14): every overworld chunk, whether or not a settlement stands there, after the chunk's settlements.
    */
   public interface Layer {
      /**
       * Builds the layer's share of the chunk (`plans` the chunk's settlements, built already; empty when none). Returns
       * what keeps the world's trees and plants off its ground, or null when it has nothing here.
       */
      Keeper build(WorldGenLevel level, ChunkAccess chunk, List<BuildPlan> plans);
   }

   /** Whether a tree, plant or other left-out feature placed at x, z is kept off a layer's ground (`tree`: it grows a tree). */
   public interface Keeper {
      boolean blocked(double x, double z, boolean tree);
   }

   /** A layer added (once, at the mod's start). */
   public static void addLayer(Layer layer) {
      LAYERS.add(layer);
   }
   /** For each feature being placed on this thread, whether it is one left out on settlement ground. */
   private static final ThreadLocal<ArrayDeque<Boolean>> FEATURES = ThreadLocal.withInitial(ArrayDeque::new);
   /** Whether each feature being placed grows a tree (a few are let on fields). */
   private static final ThreadLocal<ArrayDeque<Boolean>> TREES = ThreadLocal.withInitial(ArrayDeque::new);
   /** Of the trees the world's generator would put on a settlement's fields, so many in a hundred are kept. */
   static final int FIELD_TREES = 12;
   private static volatile Set<PlacedFeature> leftOut;
   /** The generator leftOut was read from (a world opened later in the same game has its own features). */
   private static volatile Object leftOutOf;

   private Decoration() {
   }

   public static void before(WorldGenLevel level, ChunkAccess chunk) {
      ACTIVE.remove();
      KEEPERS.remove();
      FEATURES.get().clear();
      if (level.getLevel().dimension() != Level.OVERWORLD) {
         return;
      }

      int cx = chunk.getPos().x;
      int cz = chunk.getPos().z;
      List<BuildPlan> plans;
      try {
         plans = PlanService.forChunk(level.getLevel(), cx, cz);
      } catch (Exception e) {
         Settlements2.LOGGER.error("Settlements 2: could not plan for chunk {}", chunk.getPos(), e);
         return;
      }

      if (!plans.isEmpty() || !LAYERS.isEmpty()) {
         if (leftOut == null || leftOutOf != level.getLevel().getChunkSource().getGenerator()) {
            leftOut = leftOut(level);
         }
      }

      for (BuildPlan plan : plans) {
         try {
            ChunkBuilder.build(level, plan, cx, cz);
         } catch (Exception e) {
            Settlements2.LOGGER.error("Settlements 2: could not build chunk {}", chunk.getPos(), e);
         }
      }

      // (The layers after the settlements: a road gives way to a town's own ground, and is built over the fields it crosses.)
      List<Keeper> keepers = null;
      for (Layer layer : LAYERS) {
         try {
            Keeper k = layer.build(level, chunk, plans);
            if (k != null) {
               if (keepers == null) {
                  keepers = new java.util.ArrayList<>(2);
               }

               keepers.add(k);
            }
         } catch (Exception e) {
            Settlements2.LOGGER.error("Settlements 2: a layer ({}) could not build chunk {}", layer.getClass().getName(), chunk.getPos(), e);
         }
      }

      if (!plans.isEmpty() || keepers != null) {
         ACTIVE.set(plans);
         if (keepers != null) {
            KEEPERS.set(keepers);
         }
      }
   }

   /**
    * Whether a chunk is left uncarved: it lies on a settlement's ground (its town, fields, walls or the shaped land
    * round them), where a ravine or a carved cave would open under streets and walls.
    */
   public static boolean uncarved(net.minecraft.server.level.WorldGenRegion level, ChunkAccess chunk) {
      if (level.getLevel().dimension() != Level.OVERWORLD) {
         return false;
      }

      int cx = chunk.getPos().x;
      int cz = chunk.getPos().z;
      try {
         for (BuildPlan plan : PlanService.forChunk(level.getLevel(), cx, cz)) {
            if (plan.uses(cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15)) {
               return true;
            }
         }
      } catch (Exception e) {
         Settlements2.LOGGER.error("Settlements 2: could not plan for chunk {} (carving)", chunk.getPos(), e);
      }

      return false;
   }

   public static void after(WorldGenLevel level, ChunkAccess chunk) {
      ACTIVE.remove();
      KEEPERS.remove();
      FEATURES.get().clear();
   }

   public static void enterFeature(PlacedFeature feature) {
      Set<PlacedFeature> set = leftOut;
      FEATURES.get().push(ACTIVE.get() != null && (set != null && set.contains(feature) || grows(feature) || plants(feature)));
      TREES.get().push(ACTIVE.get() != null && grows(feature));
   }

   /** The kinds of feature that grow trees, whatever list they are placed from. */
   private static volatile Set<net.minecraft.world.level.levelgen.feature.Feature<?>> growing;

   /**
    * Whether a feature grows a tree or a huge mushroom (user, 2026-10-14: trees and huge mushrooms stood all over the
    * fields of a Free TerraForged world): told by its kind, since a generator like Free TerraForged decorates from its
    * own lists of features (its template trees and bushes among them), which are not the biomes' own.
    */
   private static boolean grows(PlacedFeature feature) {
      return grows(feature.feature().value().feature());
   }

   /** Whether a kind of feature grows a tree or a huge mushroom (see grows(PlacedFeature)). */
   private static boolean grows(net.minecraft.world.level.levelgen.feature.Feature<?> kind) {
      Set<net.minecraft.world.level.levelgen.feature.Feature<?>> set = growing;
      if (set == null) {
         set = Collections.newSetFromMap(new IdentityHashMap<>());
         set.add(net.minecraft.world.level.levelgen.feature.Feature.TREE);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.HUGE_RED_MUSHROOM);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.HUGE_BROWN_MUSHROOM);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.BAMBOO);
         for (String id : new String[]{"freeterraforged:template", "freeterraforged:bush"}) {
            net.minecraft.core.registries.BuiltInRegistries.FEATURE.getOptional(net.minecraft.resources.ResourceLocation.parse(id)).ifPresent(set::add);
         }

         growing = set;
      }

      return set.contains(kind);
   }

   /** The kinds of feature that scatter plants (grass, ferns, flowers, bushes, patches of them). */
   private static volatile Set<net.minecraft.world.level.levelgen.feature.Feature<?>> planting;

   /**
    * Whether a feature scatters plants (the user's 0t.26, 2026-10-16: "decorative grass generating in front of
    * landmarks"): told by its kind, like the trees (see grows), since a generator like Free TerraForged places its grass
    * and flowers from its own lists, which the biomes' left-out steps do not hold; on a settlement's ground they came up
    * on the lots after the build.
    */
   private static boolean plants(PlacedFeature feature) {
      return plants(feature.feature().value().feature());
   }

   /** Whether a kind of feature scatters plants (see plants(PlacedFeature)). */
   private static boolean plants(net.minecraft.world.level.levelgen.feature.Feature<?> kind) {
      Set<net.minecraft.world.level.levelgen.feature.Feature<?>> set = planting;
      if (set == null) {
         set = Collections.newSetFromMap(new IdentityHashMap<>());
         set.add(net.minecraft.world.level.levelgen.feature.Feature.RANDOM_PATCH);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.FLOWER);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.NO_BONEMEAL_FLOWER);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.SIMPLE_BLOCK);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.VEGETATION_PATCH);
         set.add(net.minecraft.world.level.levelgen.feature.Feature.BLOCK_COLUMN);
         planting = set;
      }

      return set.contains(kind);
   }

   public static void leaveFeature() {
      ArrayDeque<Boolean> stack = FEATURES.get();
      if (!stack.isEmpty()) {
         stack.pop();
      }

      ArrayDeque<Boolean> trees = TREES.get();
      if (!trees.isEmpty()) {
         trees.pop();
      }
   }

   /**
    * A feature of kind `kind` being placed at `pos` that is left out there (on a settlement's ground): one placed from a
    * left-out list, or inside one (FEATURES), or itself a tree, huge mushroom or plant, wherever it is placed from (the
    * user's 32nd list, 1d.9: "trees from dark forest biome getting placed inside castle walls"; Free TerraForged decorates
    * from its own compiled lists, so the dark forest's tree picker, a random selector placing its dark oaks and huge
    * mushrooms inside itself, was neither a left-out list's nor a tree, and the trees it placed stood in the castle's
    * baileys; told by the kind of what is placed, they are left out like any other).
    */
   public static boolean blocked(BlockPos pos, net.minecraft.world.level.levelgen.feature.Feature<?> kind) {
      List<BuildPlan> plans = ACTIVE.get();
      if (plans == null) {
         return false;
      }

      boolean grown = grows(kind);
      boolean filtered = grown || plants(kind);
      for (Boolean b : FEATURES.get()) {
         filtered |= b;
      }

      if (!filtered) {
         return false;
      }

      double x = pos.getX() + 0.5;
      double z = pos.getZ() + 0.5;
      // A few trees on the fields (user, 2026-10-14: "I asked you to reduce the number of trees on the farm field, now
      // there are none, so add a little bit"): of the trees placed on field ground, FIELD_TREES in a hundred stand.
      boolean tree = grown;
      for (Boolean b : TREES.get()) {
         tree |= b;
      }

      List<Keeper> keepers = KEEPERS.get();
      if (keepers != null) {
         for (Keeper k : keepers) {
            if (k.blocked(x, z, tree)) {
               return true;
            }
         }
      }

      // (A tree the felling cannot stump, Free TerraForged's template trees and bushes, huge mushrooms, bamboo, is left out
      // where its crown would hang over a town's streets and lots; a vanilla tree is felled there instead, see fell.)
      if (grown && kind != net.minecraft.world.level.levelgen.feature.Feature.TREE && overBuilt(plans, x, z)) {
         return true;
      }

      boolean few = tree && Math.floorMod((int)((pos.getX() * 73428767L ^ pos.getZ() * 912931L) >>> 7), 100) < FIELD_TREES;
      for (BuildPlan plan : plans) {
         // (A pillagers' site keeps the land's own trees and plants, off its buildings, walls and ways: the 35th list's
         // 1g.5, "dont remove natural things like trees and grass in pillager settlements"; it replaces 1a.37's few trees.)
         if (plan.pillagers() && plan.ground.covers(x, z)) {
            if (plan.pillagerWild(x, z, tree ? BuildPlan.WILD_TREES : BuildPlan.WILD_PLANTS)) {
               continue;
            }

            return true;
         }

         GroundPlan g = plan.ground;
         if (g.covers(x, z) && (g.kind(x, z) != GroundPlan.NATURAL || g.weight(x, z) > 0.01)) {
            // (A field's tree only where its crown stays off the streets and lots.)
            if (few && g.kind(x, z) == GroundPlan.FARM && !g.builtWithin(x, z, CROWN_REACH)) {
               continue;
            }

            return true;
         }
      }

      return false;
   }

   /** How near a settlement's ground (blocks) some trees are felled, and how many in a hundred there. */
   public static final int FELL_REACH = 16;
   public static final int FELL_SHARE = 40;
   /**
    * How near (blocks) a wild tree's trunk may come to a settlement's streets and lots: nearer, its crown would hang over
    * them, so it is always felled (GroundPlan.builtWithin; an oak's, birch's or spruce's crown reaches two to four).
    */
   public static final int CROWN_REACH = 5;
   /** Trees felled so far (the smoke run logs it). */
   public static final java.util.concurrent.atomic.AtomicInteger FELLED = new java.util.concurrent.atomic.AtomicInteger();

   /**
    * A tree near a settlement felled (user, 2026-10-14: "cut down trees near settlements"): of the trees the world's
    * generator would grow on the land within FELL_REACH of a settlement's ground (not on it: those are left out
    * already), FELL_SHARE in a hundred are not grown; a stump of the tree's own wood stands where it would have. Its
    * touches (the user's Choices picks of 2026-10-16): a stump one or two high (FT-1); near the town fresh, its top the
    * stripped log's cut face, farther off old, with moss or a mushroom on it and a root flare of rooted and coarse dirt
    * and moss round its foot (FT-6, FT-2); by one stump in four a fallen trunk three to five long, a few leaves left on it
    * and moss or a mushroom on top (FT-3); by one in eight a pile of logs (FT-4); by one in four a sapling of its kind
    * replanted beside it (FT-7). Only trees whose trunk is known (vanilla's tree configurations).
    */
   public static boolean fell(WorldGenLevel level, net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?, ?> feature,
      net.minecraft.util.RandomSource random, BlockPos pos) {
      List<BuildPlan> plans = ACTIVE.get();
      if (plans == null || !(feature.config() instanceof net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration tree)) {
         return false;
      }

      int roll = Math.floorMod((int)((pos.getX() * 341873128712L ^ pos.getZ() * 132897987541L) >>> 9), 100);
      // (Within CROWN_REACH of a town's streets and lots every tree is felled, not FELL_SHARE in a hundred: its crown
      // would hang over them. Where no stump fits, the tree is still left out.)
      boolean crown = overBuilt(plans, pos.getX() + 0.5, pos.getZ() + 0.5);
      if (!crown && (roll >= FELL_SHARE || !nearSettlement(plans, pos.getX() + 0.5, pos.getZ() + 0.5))) {
         return false;
      }

      BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
      net.minecraft.world.level.block.state.BlockState below = level.getBlockState(at.set(pos.getX(), pos.getY() - 1, pos.getZ()));
      if (!level.getBlockState(pos).isAir() || !below.isSolidRender(level, at)) {
         return crown; // (not on solid open ground: the tree grows, unless its crown would hang over the town)
      }

      net.minecraft.world.level.block.state.BlockState trunk = tree.trunkProvider.getState(random, pos);
      if (!trunk.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)) {
         return crown;
      }

      net.minecraft.world.level.block.state.BlockState upright = trunk.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
         net.minecraft.core.Direction.Axis.Y);
      int reach = settlementReach(plans, pos.getX() + 0.5, pos.getZ() + 0.5);
      boolean fresh = reach >= 0 && reach <= FELL_REACH / 3;
      int hash = Math.floorMod((int)((pos.getX() * 73856093L ^ pos.getZ() * 19349663L) >>> 4), 1000);
      // The stump (FT-1): one or two high; a fresh one's top the stripped log, an old one's moss or a mushroom (FT-6).
      int high = hash % 2 == 0 ? 2 : 1;
      net.minecraft.world.level.block.state.BlockState stripped = variant(trunk, "stripped_", "_log", "_log", upright);
      for (int k = 0; k < high; k++) {
         level.setBlock(at.set(pos.getX(), pos.getY() + k, pos.getZ()), fresh && k == high - 1 ? stripped : upright, 2);
      }

      if (!fresh && level.getBlockState(at.set(pos.getX(), pos.getY() + high, pos.getZ())).isAir()) {
         level.setBlock(at, hash % 3 == 0 ? (hash % 2 == 0 ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM).defaultBlockState()
            : Blocks.MOSS_CARPET.defaultBlockState(), 2);
      }

      int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      // The root flare round an old stump's foot (FT-2): rooted or coarse dirt in the ground, moss over some of it.
      for (int n = 0; n < 4 && !fresh; n++) {
         if ((hash >> n) % 2 == 0) {
            continue;
         }

         at.set(pos.getX() + ways[n][0], pos.getY() - 1, pos.getZ() + ways[n][1]);
         if (level.getBlockState(at).is(Blocks.GRASS_BLOCK) || level.getBlockState(at).is(Blocks.DIRT) || level.getBlockState(at).is(Blocks.PODZOL)) {
            level.setBlock(at, (n % 2 == 0 ? Blocks.ROOTED_DIRT : Blocks.COARSE_DIRT).defaultBlockState(), 2);
            BlockPos over = at.above();
            if (n == 0 && level.getBlockState(over).isAir()) {
               level.setBlock(over, Blocks.MOSS_CARPET.defaultBlockState(), 2);
            }
         }
      }

      // A fallen trunk (FT-3): three to five long beside the stump, along x or z, a few leaves left at its crown end and
      // moss or a mushroom on it.
      if (hash % 4 == 0) {
         boolean alongX = hash % 8 == 0;
         int length = 3 + hash % 3;
         int sx = alongX ? 1 : 2;
         int sz = alongX ? 2 : 1;
         if (room(level, at, pos, sx, sz, alongX, length, plans)) {
            net.minecraft.world.level.block.state.BlockState lying = trunk.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
               alongX ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
            for (int t = 0; t < length; t++) {
               level.setBlock(at.set(pos.getX() + sx + (alongX ? t : 0), pos.getY(), pos.getZ() + sz + (alongX ? 0 : t)), lying, 2);
            }

            net.minecraft.world.level.block.state.BlockState leaves = tree.foliageProvider.getState(random, pos);
            if (leaves.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
               leaves = leaves.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
               at.set(pos.getX() + sx + (alongX ? length - 1 : 0), pos.getY() + 1, pos.getZ() + sz + (alongX ? 0 : length - 1));
               if (level.getBlockState(at).isAir()) {
                  level.setBlock(at, leaves, 2);
               }
            }

            at.set(pos.getX() + sx + (alongX ? 1 : 0), pos.getY() + 1, pos.getZ() + sz + (alongX ? 0 : 1));
            if (level.getBlockState(at).isAir()) {
               level.setBlock(at, (hash % 3 == 1 ? Blocks.RED_MUSHROOM : Blocks.MOSS_CARPET).defaultBlockState(), 2);
            }
         }
      } else if (hash % 8 == 1) {
         // A pile of logs (FT-4): three side by side and two on them, cut to length.
         boolean alongX = hash % 16 == 1;
         int sx = alongX ? -1 : 2;
         int sz = alongX ? 2 : -1;
         if (room(level, at, pos, sx, sz, !alongX, 3, plans)) {
            net.minecraft.world.level.block.state.BlockState lying = trunk.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
               alongX ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
            for (int t = 0; t < 3; t++) {
               level.setBlock(at.set(pos.getX() + sx + (alongX ? 0 : t), pos.getY(), pos.getZ() + sz + (alongX ? t : 0)), lying, 2);
            }

            for (int t = 0; t < 2; t++) {
               level.setBlock(at.set(pos.getX() + sx + (alongX ? 0 : t), pos.getY() + 1, pos.getZ() + sz + (alongX ? t : 0)), lying, 2);
            }
         }
      }

      // A sapling of its kind replanted beside it (FT-7).
      if (hash % 4 == 2) {
         net.minecraft.world.level.block.state.BlockState sapling = variant(trunk, "", "_log", "_sapling", null);
         at.set(pos.getX() - 1, pos.getY(), pos.getZ() - 1);
         if (sapling != null && level.getBlockState(at).isAir() && sapling.canSurvive(level, at)) {
            level.setBlock(at, sapling, 2);
         }
      }

      FELLED.incrementAndGet();
      return true;
   }

   /** Whether a lying log `length` long starts at pos + (sx, sz), along x or z, on open, solid ground. */
   /**
    * Whether a fallen trunk's or a log pile's row is free: air on solid ground, and off every settlement's ground (a pile
    * laid where a building was still to be built was taken for a tree when the building went up, and the building's own
    * timber felled with it: the user's screenshot of 2026-10-18, "broken church in a village").
    */
   private static boolean room(WorldGenLevel level, BlockPos.MutableBlockPos at, BlockPos pos, int sx, int sz, boolean alongX, int length, List<BuildPlan> plans) {
      for (int t = 0; t < length; t++) {
         int x = pos.getX() + sx + (alongX ? t : 0);
         int z = pos.getZ() + sz + (alongX ? 0 : t);
         if (!level.getBlockState(at.set(x, pos.getY(), z)).isAir() || !level.getBlockState(at.set(x, pos.getY() - 1, z)).isSolidRender(level, at)
            || settlementReach(plans, x + 0.5, z + 0.5) < 0 && onGround(plans, x + 0.5, z + 0.5)) {
            return false;
         }
      }

      return true;
   }

   /** Whether a point is on a settlement's ground (its town, fields and shaped land). */
   private static boolean onGround(List<BuildPlan> plans, double x, double z) {
      for (BuildPlan plan : plans) {
         GroundPlan g = plan.ground;
         if (g.covers(x, z) && (g.kind(x, z) != GroundPlan.NATURAL || g.weight(x, z) > 0.01)) {
            return true;
         }
      }

      return false;
   }

   /**
    * A block of a log's family by its name: the log's id with `prefix` put before it and `from` at its end swapped for
    * `to` (oak_log: stripped_oak_log, oak_sapling); `fallback` where the world has no such block (a mod's other naming).
    */
   private static net.minecraft.world.level.block.state.BlockState variant(net.minecraft.world.level.block.state.BlockState log, String prefix, String from,
      String to, net.minecraft.world.level.block.state.BlockState fallback) {
      net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(log.getBlock());
      String path = id.getPath();
      if (!path.endsWith(from)) {
         return fallback;
      }

      net.minecraft.resources.ResourceLocation want = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(),
         prefix + path.substring(0, path.length() - from.length()) + to);
      return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(want).map(b -> {
         net.minecraft.world.level.block.state.BlockState s = b.defaultBlockState();
         return s.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)
            ? s.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.Y) : s;
      }).orElse(fallback);
   }

   /**
    * Off every settlement's ground but within FELL_REACH of one's (sampled round the block). A bandits' hideout fells
    * nothing round it (M8, P-11: hidden in the woods).
    */
   private static boolean nearSettlement(List<BuildPlan> plans, double x, double z) {
      return settlementReach(plans, x, z) >= 0;
   }

   /**
    * Whether a wild tree at x, z would spread its crown over a settlement's streets and lots (within CROWN_REACH of them).
    * Not a pillagers' site's (it keeps the land's trees, 1g.5) nor a bandits' hideout's (hidden in the woods).
    */
   static boolean overBuilt(List<BuildPlan> plans, double x, double z) {
      for (BuildPlan plan : plans) {
         if (!plan.pillagers() && !"hideout".equals(plan.plan.tier()) && plan.ground.builtWithin(x, z, CROWN_REACH)) {
            return true;
         }
      }

      return false;
   }

   /** How far (blocks, by FELL_REACH / 3) a settlement's ground is from a point off it, or -1 when none is in reach. */
   private static int settlementReach(List<BuildPlan> plans, double x, double z) {
      for (BuildPlan plan : plans) {
         GroundPlan g = plan.ground;
         if (g.covers(x, z) && (g.kind(x, z) != GroundPlan.NATURAL || g.weight(x, z) > 0.01)) {
            return -1;
         }
      }

      for (int r = FELL_REACH / 3; r <= FELL_REACH; r += FELL_REACH / 3) {
         for (int a = 0; a < 8; a++) {
            double sx = x + r * Math.cos(a * Math.PI / 4.0);
            double sz = z + r * Math.sin(a * Math.PI / 4.0);
            for (BuildPlan plan : plans) {
               if ("hideout".equals(plan.plan.tier())) {
                  continue;
               }

               GroundPlan g = plan.ground;
               if (g.covers(sx, sz) && (g.kind(sx, sz) != GroundPlan.NATURAL || g.weight(sx, sz) > 0.01)) {
                  return r;
               }
            }
         }
      }

      return -1;
   }

   /** How far under a settlement's ground an underground structure may reach (blocks). */
   public static final int STRUCTURE_DEPTH = 10;

   /**
    * Whether a piece of a structure is placed in the chunk being decorated (`chunk` its box): not a piece of an
    * underground structure (a mineshaft, a stronghold, a buried one) that reaches within STRUCTURE_DEPTH of a
    * settlement's ground there, whose corridors would open under its streets and houses (they are placed after the
    * settlement is built).
    */
   public static boolean keepsPiece(net.minecraft.world.level.levelgen.structure.Structure structure,
      net.minecraft.world.level.levelgen.structure.BoundingBox piece, net.minecraft.world.level.levelgen.structure.BoundingBox chunk) {
      List<BuildPlan> plans = ACTIVE.get();
      if (plans == null) {
         return true;
      }

      GenerationStep.Decoration step = structure.step();
      if (step != GenerationStep.Decoration.UNDERGROUND_STRUCTURES && step != GenerationStep.Decoration.UNDERGROUND_DECORATION
         && step != GenerationStep.Decoration.STRONGHOLDS) {
         return true;
      }

      int x0 = Math.max(piece.minX(), chunk.minX());
      int x1 = Math.min(piece.maxX(), chunk.maxX());
      int z0 = Math.max(piece.minZ(), chunk.minZ());
      int z1 = Math.min(piece.maxZ(), chunk.maxZ());
      for (int x = x0; x <= x1; x = x < x1 ? Math.min(x + 2, x1) : x1 + 1) {
         for (int z = z0; z <= z1; z = z < z1 ? Math.min(z + 2, z1) : z1 + 1) {
            for (BuildPlan plan : plans) {
               GroundPlan g = plan.ground;
               if (g.covers(x + 0.5, z + 0.5) && (g.kind(x + 0.5, z + 0.5) != GroundPlan.NATURAL || g.weight(x + 0.5, z + 0.5) > 0.01)
                  && piece.maxY() >= g.target(x + 0.5, z + 0.5) - STRUCTURE_DEPTH) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   /** Every placed feature of the left-out steps, in any biome. */
   private static synchronized Set<PlacedFeature> leftOut(WorldGenLevel level) {
      var generator = level.getLevel().getChunkSource().getGenerator();
      if (leftOut != null && leftOutOf == generator) {
         return leftOut;
      }

      Set<PlacedFeature> set = Collections.newSetFromMap(new IdentityHashMap<>());
      var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
      for (var biome : biomes.holders().toList()) {
         add(set, biome.value().getGenerationSettings());
         // (And the lists the world's generator decorates from, where they are its own: Free TerraForged compiles its own,
         // its trees swapped in by its own modifiers, such as the dark forest's "dark_forest_trees", 1d.9.)
         try {
            add(set, generator.getBiomeGenerationSettings(biome));
         } catch (RuntimeException e) {
            // (A biome its generator does not decorate.)
         }
      }

      leftOut = set;
      leftOutOf = generator;
      return set;
   }

   private static void add(Set<PlacedFeature> set, net.minecraft.world.level.biome.BiomeGenerationSettings settings) {
      List<HolderSet<PlacedFeature>> steps = settings.features();
      for (GenerationStep.Decoration step : LEFT_OUT) {
         if (step.ordinal() < steps.size()) {
            for (var holder : steps.get(step.ordinal())) {
               set.add(holder.value());
            }
         }
      }
   }
}
