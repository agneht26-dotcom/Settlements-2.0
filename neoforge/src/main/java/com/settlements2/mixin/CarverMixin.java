/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin;

import com.settlements2.world.Decoration;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No ravines or carved caves through a settlement (user, 2026-10-13: "ravines still cut through settlements"; 1.0
 * filled them): a chunk on a settlement's ground is not carved. The planner reads the land from the world's noise and
 * never sees the carvers, so a ravine used to open under streets and walls.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class CarverMixin {
   @Inject(method = "applyCarvers", at = @At("HEAD"), cancellable = true)
   private void settlements2$noRavines(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager, StructureManager structureManager,
      ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo ci) {
      if (Decoration.uncarved(level, chunk)) {
         ci.cancel();
      }
   }
}
