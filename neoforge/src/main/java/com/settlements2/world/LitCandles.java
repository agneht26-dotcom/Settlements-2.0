/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Every candle and candle cake in a placed template lit (the user, 2026-10-29, 0y.16: "all the generated candles should
 * be lit"), except one standing in water, which cannot burn.
 */
final class LitCandles extends StructureProcessor {
   static final LitCandles INSTANCE = new LitCandles();

   private LitCandles() {
   }

   /** `s` lit when it is a dry candle or candle cake; else `s` as it is. */
   static BlockState lit(BlockState s) {
      if (!(s.getBlock() instanceof AbstractCandleBlock) || !s.hasProperty(AbstractCandleBlock.LIT)) {
         return s;
      }

      if (s.hasProperty(BlockStateProperties.WATERLOGGED) && s.getValue(BlockStateProperties.WATERLOGGED)) {
         return s;
      }

      return s.setValue(AbstractCandleBlock.LIT, true);
   }

   @Override
   public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
      StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
      if (placed == null) {
         return null;
      }

      BlockState s = lit(placed.state());
      return s == placed.state() ? placed : new StructureTemplate.StructureBlockInfo(placed.pos(), s, placed.nbt());
   }

   @Override
   protected StructureProcessorType<?> getType() {
      // (Never written out: set by the mod at placing only.)
      return StructureProcessorType.NOP;
   }
}
