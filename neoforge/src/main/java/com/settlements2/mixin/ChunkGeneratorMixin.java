/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin;

import com.settlements2.world.Decoration;
import com.settlements2.world.VillageFilter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Settlements replace villages (their structure starts are never made), no other surface structure starts on a
 * settlement's land, and each overworld chunk builds its share of the settlements before it is decorated (see
 * {@link Decoration}). From 1.0.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
   @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
   private void settlements2$noVillages(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
      RandomState random, StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos chunkPos, SectionPos sectionPos,
      CallbackInfoReturnable<Boolean> cir) {
      if (VillageFilter.suppressed(entry.structure()) || VillageFilter.onSettlement(entry.structure(), (ChunkGenerator)(Object)this, chunkPos)) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
   private void settlements2$build(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
      Decoration.before(level, chunk);
   }

   @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
   private void settlements2$afterDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
      Decoration.after(level, chunk);
   }
}
