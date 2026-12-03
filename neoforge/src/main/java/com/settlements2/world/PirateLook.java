/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * A pillagers' template in a pirates' cove in the pirates' look (core Prebuilt.COVE; the user's 29th list, 1a.41, the
 * pick "Pillager tower, pirate look"): its blocks swapped, climate by climate, for those of Gemini's pirate pieces
 * (spruce and dark oak with blackstone in normal lands, spruce over the deepslate in cold ones, birch and jungle over
 * the sandstone in hot ones), its pillagers' banner a plain black one.
 */
final class PirateLook extends StructureProcessor {
   private static final Map<String, String> NORMAL = Map.of(
      "dark_oak_log", "spruce_log",
      "deepslate_tile_stairs", "dark_oak_stairs",
      "deepslate_tile_slab", "dark_oak_slab",
      "deepslate_tiles", "dark_oak_planks",
      "cobbled_deepslate", "polished_blackstone",
      "dark_oak_fence", "spruce_fence",
      "dark_oak_door", "spruce_door");
   private static final Map<String, String> COLD = Map.of(
      "dark_oak_planks", "spruce_planks",
      "dark_oak_stairs", "spruce_stairs",
      "deepslate_bricks", "polished_blackstone",
      "dark_oak_fence", "spruce_fence");
   private static final Map<String, String> HOT = Map.of(
      "acacia_log", "jungle_log",
      "acacia_stairs", "jungle_stairs",
      "acacia_door", "jungle_door",
      "cut_sandstone", "birch_planks",
      "sandstone_wall", "acacia_fence");

   private final Map<String, String> swaps;

   /** For a template of `climate` ("normal", "cold" or "hot"). */
   PirateLook(String climate) {
      this.swaps = "cold".equals(climate) ? COLD : "hot".equals(climate) ? HOT : NORMAL;
   }

   @Override
   public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
      StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
      if (placed == null) {
         return null;
      }

      BlockState s = placed.state();
      ResourceLocation name = BuiltInRegistries.BLOCK.getKey(s.getBlock());
      if (name.getPath().endsWith("_wall_banner") && !name.getPath().equals("black_wall_banner")) {
         BlockState b = block("black_wall_banner").withPropertiesOf(s);
         return new StructureTemplate.StructureBlockInfo(placed.pos(), b, plain(placed.nbt()));
      }

      String to = this.swaps.get(name.getPath());
      if (to == null || !"minecraft".equals(name.getNamespace())) {
         return placed;
      }

      return new StructureTemplate.StructureBlockInfo(placed.pos(), block(to).withPropertiesOf(s), placed.nbt());
   }

   private static Block block(String name) {
      return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(name));
   }

   /** A banner's data without its patterns. */
   private static CompoundTag plain(CompoundTag nbt) {
      if (nbt == null) {
         return null;
      }

      CompoundTag c = nbt.copy();
      c.remove("patterns");
      c.remove("Patterns");
      return c;
   }

   @Override
   protected StructureProcessorType<?> getType() {
      // (Never written out: set by the mod at placing only.)
      return StructureProcessorType.NOP;
   }
}
