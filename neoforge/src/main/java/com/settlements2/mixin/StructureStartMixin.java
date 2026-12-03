/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.settlements2.world.Decoration;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No underground structure cuts up into a settlement's ground (user, 2026-10-14: "alot of floating blocks in desert
 * settlements"): the settlements are built before the world places its structures, and a badlands mineshaft's
 * corridors, a few blocks under the surface there, then carved air under the streets, lots and houses. A piece of an
 * underground structure reaching within {@link Decoration#STRUCTURE_DEPTH} of a settlement's ground is not placed in
 * that chunk.
 */
@Mixin(StructureStart.class)
public abstract class StructureStartMixin {
   @WrapWithCondition(method = "placeInChunk", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/level/levelgen/structure/StructurePiece;postProcess(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/core/BlockPos;)V"))
   private boolean settlements2$underSettlement(StructurePiece piece, WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
      RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
      return Decoration.keepsPiece(((StructureStart)(Object)this).getStructure(), piece.getBoundingBox(), box);
   }
}
