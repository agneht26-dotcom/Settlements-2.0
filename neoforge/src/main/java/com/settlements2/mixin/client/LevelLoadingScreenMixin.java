/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.mixin.client;

import com.settlements2.core.world.Loading;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a new world waits for its settlements and roads to be planned (R17, ROADS.md §11.7), the world-loading screen
 * shows a bar for each stage (Settlements, then Settlements 2.0: Roads), at its foot: the top is Worldgen Accelerator's.
 * The stages are read from the integrated server in the same game ({@link Loading}).
 */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin extends Screen {
   protected LevelLoadingScreenMixin(Component title) {
      super(title);
   }

   @Inject(method = "render", at = @At("TAIL"), require = 0)
   private void settlements2$stages(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo info) {
      if (!Loading.active()) {
         return;
      }

      List<Loading.Stage> stages = Loading.stages();
      int centre = this.width / 2;
      int width = Math.min(240, this.width - 32);
      int left = centre - width / 2;
      int y = this.height - 12 - stages.size() * 24;
      for (Loading.Stage stage : stages) {
         graphics.drawCenteredString(this.font, stage.line(), centre, y, stage.finished() ? 0xA0A0A0 : 0xE8D9B0);
         int top = y + 11;
         graphics.fill(left - 1, top - 1, left + width + 1, top + 6, 0xFF6B5A3E);
         graphics.fill(left, top, left + width, top + 5, 0xFF231C12);
         double f = stage.fraction();
         if (f >= 0.0) {
            graphics.fill(left, top, left + (int)(width * f), top + 5, stage.finished() ? 0xFF8A7A55 : 0xFFC9A44C);
         } else {
            // (Nothing counted yet, the sites being chosen or the roads waiting for the towns: a sweep shows it is working.)
            int sweep = (int)(System.nanoTime() / 15_000_000L % Math.max(1, width - 16));
            graphics.fill(left + sweep, top, left + sweep + 16, top + 5, 0xFFC9A44C);
         }

         y += 24;
      }
   }
}
