/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin;

import com.settlements2.world.Decoration;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Trees, plants, lakes and the like are not placed on a settlement's ground (see {@link Decoration}). From 1.0. */
@Mixin(ConfiguredFeature.class)
public abstract class ConfiguredFeatureMixin {
   @Inject(method = "place", at = @At("HEAD"), cancellable = true)
   private void settlements2$leaveOut(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
      if (Decoration.blocked(pos, ((ConfiguredFeature<?, ?>)(Object)this).feature()) || Decoration.fell(level, (ConfiguredFeature<?, ?>)(Object)this, random, pos)) {
         cir.setReturnValue(false);
      }
   }
}
