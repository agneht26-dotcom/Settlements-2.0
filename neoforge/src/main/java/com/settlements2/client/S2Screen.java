/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * The mod's screen from the mods list's Config button: its settings (NeoForge's configuration screen) and the
 * changelog (user, 2026-10-14: "add a changelog settings in config option of the mod to see wats added or fixed in
 * every version, including the current one").
 */
public final class S2Screen extends Screen {
   private final ModContainer container;
   private final Screen parent;

   S2Screen(ModContainer container, Screen parent) {
      super(Component.translatable("settlements2.screen.title"));
      this.container = container;
      this.parent = parent;
   }

   @Override
   protected void init() {
      int x = this.width / 2 - 100;
      int y = this.height / 2 - 34;
      this.addRenderableWidget(Button.builder(Component.translatable("settlements2.screen.settings"),
         b -> this.minecraft.setScreen(new ConfigurationScreen(this.container, this))).bounds(x, y, 200, 20).build());
      this.addRenderableWidget(Button.builder(Component.translatable("settlements2.screen.changelog"),
         b -> this.minecraft.setScreen(new ChangelogScreen(this))).bounds(x, y + 24, 200, 20).build());
      this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).bounds(x, y + 56, 200, 20).build());
   }

   @Override
   public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
      super.render(g, mouseX, mouseY, partial);
      g.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 64, 0xFFFFFF);
      g.drawCenteredString(this.font, Component.literal(this.container.getModInfo().getVersion().toString()), this.width / 2, this.height / 2 - 52,
         0xA0A0A0);
   }

   @Override
   public void onClose() {
      this.minecraft.setScreen(this.parent);
   }
}
