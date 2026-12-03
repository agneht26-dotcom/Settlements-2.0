/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin;

import com.settlements2.world.Decoration;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes which feature of the world's decoration is being placed (see {@link Decoration}). From 1.0. */
@Mixin(PlacedFeature.class)
public abstract class PlacedFeatureMixin {
   @Inject(method = "placeWithBiomeCheck", at = @At("HEAD"))
   private void settlements2$enter(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
      Decoration.enterFeature((PlacedFeature)(Object)this);
   }

   @Inject(method = "placeWithBiomeCheck", at = @At("RETURN"))
   private void settlements2$leave(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
      Decoration.leaveFeature();
   }
}
