/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

/**
 * A castle treasury's chests and barrels (Castles v2 S4f3, the user's pick CR-33, "Treasure by the settlement's place"):
 * everywhere gold, iron and copper, emeralds and a diamond now and then; then what the town's place gives (a harbour's
 * sea treasure, a desert's gold and relics, the mountains' iron and gems, the snow's diamonds and furs, a forest's honey
 * and rare woods, the plains' grain and horse armour, a river's copper and clay, a jungle's cocoa and feathers). The
 * records room's chests (Material.LOOT_RECORDS) hold books, maps, paper and now and then an enchanted book. All by the
 * chest's place, so neighbouring chunks agree.
 */
final class Treasure {
   static final int HARBOUR = 0;
   static final int DESERT = 1;
   static final int MOUNTAINS = 2;
   static final int SNOW = 3;
   static final int FOREST = 4;
   static final int PLAINS = 5;
   static final int RIVER = 6;
   static final int JUNGLE = 7;

   private static final Item[] SHERDS = {Items.ARCHER_POTTERY_SHERD, Items.PRIZE_POTTERY_SHERD, Items.SKULL_POTTERY_SHERD,
      Items.ARMS_UP_POTTERY_SHERD, Items.BREWER_POTTERY_SHERD};
   private static final java.util.List<ResourceKey<Enchantment>> BOOKS = java.util.List.of(Enchantments.UNBREAKING,
      Enchantments.PROTECTION, Enchantments.SHARPNESS, Enchantments.EFFICIENCY, Enchantments.FORTUNE, Enchantments.POWER,
      Enchantments.LOOTING, Enchantments.FEATHER_FALLING);

   private Treasure() {
   }

   /** Fills a treasury chest or barrel (tier LOOT_TREASURY) or a records chest (LOOT_RECORDS) at pos. */
   static void fill(WorldGenLevel level, BlockPos pos, int tier, BuildPlan plan) {
      if (!(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest)) {
         return;
      }

      long h = Math.floorMod(pos.getX() * 73428767L ^ pos.getZ() * 912931L ^ pos.getY() * 43L, 1_000_003L);
      if (tier == Material.LOOT_RECORDS) {
         records(level, chest, h);
         return;
      }

      int roll = (int)(h % 60);
      // Everywhere: gold, iron and copper ingots, emeralds, a diamond now and then, and in one chest in four a block.
      chest.setItem(1, new ItemStack(Items.GOLD_INGOT, 4 + roll % 9));
      chest.setItem(3, new ItemStack(roll % 2 == 0 ? Items.IRON_INGOT : Items.COPPER_INGOT, 3 + roll % 7));
      chest.setItem(10, new ItemStack(Items.GOLD_NUGGET, 12 + roll % 24));
      chest.setItem(14, new ItemStack(Items.EMERALD, 3 + roll % 6));
      if (roll % 4 == 1) {
         chest.setItem(12, new ItemStack(roll % 3 == 0 ? Items.GOLD_BLOCK : roll % 3 == 1 ? Items.IRON_BLOCK : Items.COPPER_BLOCK));
      }

      int place = place(level, pos, plan);
      int diamondEvery = place == MOUNTAINS || place == SNOW ? 3 : 5;
      if (roll % diamondEvery == 0) {
         chest.setItem(22, new ItemStack(Items.DIAMOND, 1 + roll % 2 + (place == SNOW ? 1 : 0)));
      }

      int more = (int)(h / 60 % 60);
      switch (place) {
         case HARBOUR -> {
            chest.setItem(5, new ItemStack(Items.PRISMARINE_SHARD, 4 + more % 9));
            chest.setItem(7, new ItemStack(Items.NAUTILUS_SHELL, 1 + more % 3));
            chest.setItem(16, new ItemStack(more % 2 == 0 ? Items.SEA_LANTERN : Items.PRISMARINE_CRYSTALS, 2 + more % 4));
            chest.setItem(19, new ItemStack(Items.ENDER_PEARL, 1 + more % 3));
            if (more % 12 == 0) {
               chest.setItem(13, new ItemStack(Items.HEART_OF_THE_SEA));
            } else if (more % 59 == 7) {
               chest.setItem(13, new ItemStack(Items.TRIDENT));
            }
         }
         case DESERT -> {
            chest.setItem(5, new ItemStack(Items.GOLD_INGOT, 6 + more % 10));
            chest.setItem(7, new ItemStack(Items.LAPIS_LAZULI, 6 + more % 12));
            chest.setItem(16, new ItemStack(Items.CHISELED_SANDSTONE, 1 + more % 3));
            chest.setItem(19, new ItemStack(SHERDS[more % SHERDS.length]));
            if (more % 3 == 0) {
               chest.setItem(13, new ItemStack(Items.GOLD_BLOCK));
            }
         }
         case MOUNTAINS -> {
            chest.setItem(5, new ItemStack(Items.IRON_INGOT, 6 + more % 10));
            chest.setItem(7, new ItemStack(Items.EMERALD, 3 + more % 6));
            chest.setItem(16, new ItemStack(Items.AMETHYST_SHARD, 4 + more % 8));
            if (more % 4 == 0) {
               chest.setItem(19, new ItemStack(Items.AMETHYST_BLOCK, 1 + more % 2));
            }
         }
         case SNOW -> {
            chest.setItem(5, new ItemStack(Items.BLUE_ICE, 2 + more % 5));
            chest.setItem(7, new ItemStack(Items.LEATHER, 4 + more % 8));
            chest.setItem(16, new ItemStack(Items.RABBIT_HIDE, 3 + more % 6));
            if (more % 3 == 0) {
               chest.setItem(19, new ItemStack(Items.WHITE_BANNER)); // a polar bear's trophy
            }
         }
         case FOREST -> {
            chest.setItem(5, new ItemStack(Items.EMERALD, 4 + more % 8));
            chest.setItem(7, new ItemStack(more % 2 == 0 ? Items.HONEYCOMB : Items.HONEY_BOTTLE, 2 + more % 4));
            chest.setItem(16, new ItemStack(more % 3 == 0 ? Items.CHERRY_LOG : Items.DARK_OAK_LOG, 4 + more % 8));
            if (more % 3 == 1) {
               chest.setItem(19, new ItemStack(Items.SADDLE));
            }
         }
         case RIVER -> {
            chest.setItem(5, new ItemStack(Items.COPPER_INGOT, 6 + more % 12));
            chest.setItem(7, new ItemStack(Items.CLAY_BALL, 6 + more % 12));
            chest.setItem(16, new ItemStack(Items.GOLD_NUGGET, 8 + more % 16)); // panned from the river
         }
         case JUNGLE -> {
            chest.setItem(5, new ItemStack(Items.COCOA_BEANS, 6 + more % 12));
            chest.setItem(7, new ItemStack(Items.EMERALD, 3 + more % 6));
            chest.setItem(16, new ItemStack(Items.FEATHER, 4 + more % 8)); // a parrot's
            chest.setItem(19, new ItemStack(more % 2 == 0 ? Items.BAMBOO_MOSAIC : Items.BAMBOO_RAFT, 1 + (more % 2 == 0 ? more % 4 : 0)));
         }
         default -> {
            chest.setItem(5, new ItemStack(Items.GOLD_INGOT, 3 + more % 6));
            chest.setItem(7, new ItemStack(more % 2 == 0 ? Items.WHEAT : Items.BREAD, 6 + more % 10));
            if (more % 3 == 0) {
               chest.setItem(19, new ItemStack(more % 2 == 0 ? Items.IRON_HORSE_ARMOR : Items.GOLDEN_HORSE_ARMOR));
            }
         }
      }
   }

   /**
    * The town's place, for its treasure: a harbour town by its plan; a town split or bent by a river a river town; else
    * by the land: a jungle, the hot climate a desert, the cold one snow, mountains and hills,
    * forests and taiga, and the plains for the rest.
    */
   static int place(WorldGenLevel level, BlockPos pos, BuildPlan plan) {
      String archetype = plan.plan.archetype();
      if ("harbour".equals(archetype)) {
         return HARBOUR;
      }

      if ("river_split".equals(archetype) || "river_bend".equals(archetype)) {
         return RIVER;
      }

      Holder<Biome> biome = level.getBiome(pos);
      if (biome.is(BiomeTags.IS_JUNGLE)) {
         return JUNGLE;
      }

      Style.Climate climate = plan.style == null ? Style.Climate.TEMPERATE : plan.style.climate();
      if (climate == Style.Climate.HOT) {
         return DESERT;
      }

      if (climate == Style.Climate.COLD) {
         return SNOW;
      }

      if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL)) {
         return MOUNTAINS;
      }

      return biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) ? FOREST : PLAINS;
   }

   /** The records room's chest: books, paper, maps, a book and quill, ink, and in one chest in three an enchanted book. */
   private static void records(WorldGenLevel level, RandomizableContainerBlockEntity chest, long h) {
      int roll = (int)(h % 60);
      chest.setItem(2, new ItemStack(Items.BOOK, 3 + roll % 6));
      chest.setItem(6, new ItemStack(Items.PAPER, 8 + roll % 16));
      chest.setItem(11, new ItemStack(Items.MAP, 1 + roll % 3));
      chest.setItem(15, new ItemStack(roll % 2 == 0 ? Items.WRITABLE_BOOK : Items.INK_SAC, 1 + roll % 2));
      if (roll % 3 == 0) {
         var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
         var which = enchantments.getHolder(BOOKS.get((int)(h / 60 % BOOKS.size())));
         if (which.isPresent()) {
            chest.setItem(13, EnchantedBookItem.createForEnchantment(new EnchantmentInstance(which.get(), 1 + roll % 3)));
         }
      }
   }
}
