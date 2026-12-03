/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Style;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * ChatGPT's tree farms grown (the user's 29th list, 1a.12: "tree farms landmarks should have grown trees as well, instead
 * of just saplngs"; 1a.1, "rarer trees in chatgpt tree farms. like azalea or cherry blossom"; their picks of 2026-11-10,
 * docs/picks/list29-1a12-1a1-tree-farms.json: "the tree farm structure should get like 2 cheryy blossoms, 2 azalea and 2
 * biome trees", and of the rest "most grown, some saplings").
 *
 * <p>Of a farm's sapling plots, those with most room to their chunk's sides first (equals shuffled by the farm's place:
 * the same in every chunk it crosses): two grow a cherry, two an azalea, two the biome's own tree (VanillaTrees.place),
 * the others the farm's own wood, but one in four of those
 * stays a sapling, freshly replanted. Each is a real tree grown by vanilla's code, set only where it stands wholly in its
 * chunk (VanillaTrees); one that does not fit stays a sapling, a cherry's or an azalea bush where it was to be one.
 */
public final class TreeFarms {
   /** The saplings a farm's plots may hold. */
   private static final Block[] SAPLINGS = {Blocks.OAK_SAPLING, Blocks.SPRUCE_SAPLING, Blocks.BIRCH_SAPLING, Blocks.JUNGLE_SAPLING,
      Blocks.ACACIA_SAPLING, Blocks.DARK_OAK_SAPLING, Blocks.CHERRY_SAPLING, Blocks.MANGROVE_PROPAGULE};

   private static final int CHERRY = 0;
   private static final int AZALEA = 1;
   private static final int BIOME = 2;
   private static final int OWN = 3;
   private static final int KEEP = 4;

   /** Plots grown and kept saplings so far: the smoke run logs them. */
   public static final java.util.concurrent.atomic.AtomicInteger GROWN = new java.util.concurrent.atomic.AtomicInteger();
   public static final java.util.concurrent.atomic.AtomicInteger KEPT = new java.util.concurrent.atomic.AtomicInteger();

   private TreeFarms() {
   }

   /** Whether a prebuilt template's id is a tree farm's. */
   static boolean is(String id) {
      return id.contains(":tree_farm_");
   }

   /**
    * The plots of the farm `template` (turned by `rotation`, its corner at `at`) in chunk cx, cz (`chunk`) grown, once the
    * farm is set.
    */
   static void grow(WorldGenLevel level, StructureTemplate template, Rotation rotation, BlockPos at, BoundingBox chunk, Style.Climate climate, int cx,
      int cz) {
      // (All the farm's plots, not only this chunk's: each plot's part is the same whichever chunk is built first.)
      StructurePlaceSettings whole = new StructurePlaceSettings().setRotation(rotation).setRotationPivot(BlockPos.ZERO);
      List<StructureTemplate.StructureBlockInfo> plots = new ArrayList<>();
      for (Block sapling : SAPLINGS) {
         plots.addAll(template.filterBlocks(at, whole, sapling));
      }

      if (plots.isEmpty()) {
         return;
      }

      plots.sort(Comparator.comparingInt((StructureTemplate.StructureBlockInfo i) -> i.pos().getX()).thenComparingInt(i -> i.pos().getZ())
         .thenComparingInt(i -> i.pos().getY()));
      List<Integer> order = new ArrayList<>();
      for (int k = 0; k < plots.size(); k++) {
         order.add(k);
      }

      // (The plots with most room to their chunk's sides first, shuffled among equals by the farm's place: a cherry's crown
      // is nine to eleven across and grows only where it stands wholly in its trunk's chunk.)
      java.util.Collections.shuffle(order, new java.util.Random(at.asLong() * 0x9E3779B97F4A7C15L));
      order.sort(Comparator.comparingInt(k -> -room(plots.get(k).pos())));
      int[] part = new int[plots.size()];
      for (int k = 0; k < order.size(); k++) {
         int plot = order.get(k);
         BlockPos p = plots.get(plot).pos();
         part[plot] = k < 2 ? CHERRY : k < 4 ? AZALEA : k < 6 ? BIOME : Math.floorMod(p.getX() * 73 + p.getZ() * 31, 4) == 0 ? KEEP : OWN;
      }

      for (int k = 0; k < plots.size(); k++) {
         BlockPos p = plots.get(k).pos();
         BlockState there = level.getBlockState(p);
         if (!chunk.isInside(p) || part[k] == KEEP || !there.is(BlockTags.SAPLINGS)) {
            if (chunk.isInside(p) && part[k] == KEEP) {
               KEPT.incrementAndGet();
            }

            continue;
         }

         long seed = p.asLong() * 31L + 17L;
         level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
         boolean grown = switch (part[k]) {
            case CHERRY -> VanillaTrees.placeKind(level, p, TreeFeatures.CHERRY, seed, cx, cz);
            case AZALEA -> VanillaTrees.placeKind(level, p, TreeFeatures.AZALEA_TREE, seed, cx, cz);
            case BIOME -> VanillaTrees.place(level, new ChunkWork.Tree(p.getX(), p.getY(), p.getZ(), (int)seed), climate, cx, cz);
            default -> own(there) != null && VanillaTrees.placeKind(level, p, own(there), seed, cx, cz);
         };
         if (grown) {
            GROWN.incrementAndGet();
         } else {
            KEPT.incrementAndGet();
            BlockState back = part[k] == CHERRY ? Blocks.CHERRY_SAPLING.defaultBlockState() : part[k] == AZALEA ? Blocks.AZALEA.defaultBlockState() : there;
            level.setBlock(p, back, 2);
         }
      }
   }

   /** How far (blocks) a place is from its chunk's nearest side. */
   private static int room(BlockPos p) {
      int x = Math.floorMod(p.getX(), 16);
      int z = Math.floorMod(p.getZ(), 16);
      return Math.min(Math.min(x, 15 - x), Math.min(z, 15 - z));
   }

   /** The tree a sapling grows into. */
   private static ResourceKey<ConfiguredFeature<?, ?>> own(BlockState sapling) {
      Block b = sapling.getBlock();
      return b == Blocks.OAK_SAPLING ? TreeFeatures.OAK
         : b == Blocks.SPRUCE_SAPLING ? TreeFeatures.SPRUCE
         : b == Blocks.BIRCH_SAPLING ? TreeFeatures.BIRCH
         : b == Blocks.JUNGLE_SAPLING ? TreeFeatures.JUNGLE_TREE_NO_VINE
         : b == Blocks.ACACIA_SAPLING ? TreeFeatures.ACACIA
         : b == Blocks.DARK_OAK_SAPLING ? TreeFeatures.DARK_OAK
         : b == Blocks.CHERRY_SAPLING ? TreeFeatures.CHERRY
         : b == Blocks.MANGROVE_PROPAGULE ? TreeFeatures.MANGROVE
         : null;
   }
}
