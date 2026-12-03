/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 * Follows its BiomeSnowMixin from TongDaWay (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod), modified for Settlements 2 in 2026.
 */
package com.settlements2.mixin;

import com.settlements2.world.NoSnow;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No snow on the settlements' paved squares (the 36th list's 1h.13; as TongDaWay's BiomeSnowMixin keeps it off its
 * roads): the world asks the biome whether snow may lie on a column both when a chunk is made (its freeze_top_layer) and
 * when it snows; on a marked square the answer is no.
 */
@Mixin(Biome.class)
public abstract class BiomeSnowMixin {
   @Inject(method = "shouldSnow", at = @At("HEAD"), cancellable = true)
   private void settlements2$noSnowOnSquares(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
      if (NoSnow.kept(level, pos)) {
         cir.setReturnValue(false);
      }
   }
}
