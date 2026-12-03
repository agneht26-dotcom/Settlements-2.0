/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * The changelog (assets/settlements2/changelog.md in the jar), every version's additions and fixes, the newest first:
 * headings in colour, bullets wrapped to the screen, scrolled with the mouse wheel.
 */
public final class ChangelogScreen extends Screen {
   private static final int LINE = 10;
   private final Screen parent;
   private final List<FormattedCharSequence> lines = new ArrayList<>();
   private final List<Integer> colours = new ArrayList<>();
   private int textWidth;
   private double scroll;

   ChangelogScreen(Screen parent) {
      super(Component.translatable("settlements2.screen.changelog"));
      this.parent = parent;
   }

   @Override
   protected void init() {
      this.lines.clear();
      this.colours.clear();
      this.textWidth = Math.min(420, this.width - 40);
      for (String entry : entries(read())) {
         int colour = 0xE0E0E0;
         String text = entry;
         if (entry.startsWith("### ")) {
            text = entry.substring(4);
            colour = 0xFFD27F;
         } else if (entry.startsWith("## ")) {
            text = entry.substring(3);
            colour = 0xFFFF55;
         } else if (entry.startsWith("# ")) {
            text = entry.substring(2);
            colour = 0xFFFFFF;
         } else if (entry.startsWith("- ")) {
            text = "• " + entry.substring(2);
         } else if (!entry.isEmpty() && !entry.startsWith(" ")) {
            colour = entry.equals("Added") || entry.equals("Changed") || entry.equals("Fixed") ? 0x7FD2FF : colour;
         }

         if (text.isEmpty()) {
            this.lines.add(FormattedCharSequence.EMPTY);
            this.colours.add(colour);
            continue;
         }

         for (FormattedCharSequence seq : this.font.split(Component.literal(text), this.textWidth)) {
            this.lines.add(seq);
            this.colours.add(colour);
         }
      }

      this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());
   }

   /** The file's lines, a bullet's wrapped lines (indented) joined to it. */
   private static List<String> entries(List<String> raw) {
      List<String> out = new ArrayList<>();
      for (String line : raw) {
         if (line.startsWith("  ") && !out.isEmpty() && out.get(out.size() - 1).startsWith("- ")) {
            out.set(out.size() - 1, out.get(out.size() - 1) + " " + line.strip());
         } else {
            out.add(line.stripTrailing());
         }
      }

      return out;
   }

   private static List<String> read() {
      ResourceLocation at = ResourceLocation.fromNamespaceAndPath("settlements2", "changelog.md");
      try (BufferedReader reader = Minecraft.getInstance().getResourceManager().getResourceOrThrow(at).openAsReader()) {
         return reader.lines().toList();
      } catch (IOException e) {
         return List.of("The changelog could not be read: " + e.getMessage());
      }
   }

   private int top() {
      return 30;
   }

   private int bottom() {
      return this.height - 36;
   }

   @Override
   public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
      super.render(g, mouseX, mouseY, partial);
      g.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
      int x = (this.width - this.textWidth) / 2;
      int y = this.top() - (int)this.scroll;
      g.enableScissor(0, this.top(), this.width, this.bottom());
      for (int i = 0; i < this.lines.size(); i++, y += LINE) {
         if (y + LINE >= this.top() && y <= this.bottom()) {
            g.drawString(this.font, this.lines.get(i), x, y, this.colours.get(i));
         }
      }

      g.disableScissor();
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
      int most = Math.max(0, this.lines.size() * LINE - (this.bottom() - this.top()));
      this.scroll = Math.max(0.0, Math.min(most, this.scroll - scrollY * LINE * 2));
      return true;
   }

   @Override
   public void onClose() {
      this.minecraft.setScreen(this.parent);
   }
}
