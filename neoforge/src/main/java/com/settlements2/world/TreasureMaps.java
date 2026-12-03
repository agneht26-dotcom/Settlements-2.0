/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.ChunkWork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * The bandits' and pirates' maps (M8, P-11 and P-12; the user: "Buried chest + map"): while the world generates, a token
 * (paper marked with its target) goes in the chief's chest; when a player opens a container holding it, it becomes a
 * filled map with a red cross on the buried chest, as vanilla's explorer maps are made when their chest is first opened
 * (map data belongs to the server thread, not to a worldgen one).
 */
public final class TreasureMaps {
   /** The token's mark in its custom data. */
   static final String KEY = "settlements2_treasure";

   private TreasureMaps() {
   }

   /** The token for a map (see the class). */
   static ItemStack token(ChunkWork.TreasureMap m) {
      ItemStack paper = new ItemStack(Items.PAPER);
      CompoundTag target = new CompoundTag();
      target.putInt("x", m.tx());
      target.putInt("z", m.tz());
      target.putString("kind", m.kind());
      CompoundTag tag = new CompoundTag();
      tag.put(KEY, target);
      paper.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
      paper.set(DataComponents.ITEM_NAME, Component.literal(name(m.kind())));
      return paper;
   }

   /** Whether a stack is a map's token (see the class). */
   public static boolean isToken(ItemStack stack) {
      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      return stack.is(Items.PAPER) && data != null && data.contains(KEY);
   }

   private static String name(String kind) {
      return "pirates".equals(kind) ? "Pirates' Map" : "Bandits' Map";
   }

   /** The tokens in a container just opened (its slots and the player's) made maps. */
   public static void open(ServerLevel level, AbstractContainerMenu menu) {
      for (Slot slot : menu.slots) {
         ItemStack token = slot.getItem();
         if (!isToken(token)) {
            continue;
         }

         CompoundTag target = token.get(DataComponents.CUSTOM_DATA).copyTag().getCompound(KEY);
         BlockPos at = new BlockPos(target.getInt("x"), level.getSeaLevel(), target.getInt("z"));
         ItemStack map = MapItem.create(level, at.getX(), at.getZ(), (byte)1, true, true);
         MapItem.renderBiomePreviewMap(level, map);
         MapItemSavedData.addTargetDecoration(map, at, "+", MapDecorationTypes.RED_X);
         map.set(DataComponents.ITEM_NAME, Component.literal(name(target.getString("kind"))));
         slot.set(map);
      }
   }
}
