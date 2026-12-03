/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.ColumnMask;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;

/**
 * No snow on the paved squares (the 36th list's 1h.13, "make sure theres no snow blocks in market sqaure"): every column
 * a settlement paves as a square (Material.PAVING: market squares and the other squares) is marked as it is built, the
 * marks saved with the world (data/settlements2_nosnow.dat), and BiomeSnowMixin keeps the world's snow off them, both the
 * snow the world lays as a chunk is made and the snow that falls later.
 */
public final class NoSnow {
   private static volatile Store store;

   private NoSnow() {
   }

   /** Opens the overworld's marks (on the server thread, as the overworld's planning starts). */
   static void open(ServerLevel overworld) {
      store = overworld.getDataStorage().computeIfAbsent(Store.FACTORY, Store.NAME);
   }

   /** Forgets the marks when the server stops (they are saved with the world). */
   static void close() {
      store = null;
   }

   /** Marks a square's, a street's or a road's column (in the overworld) as kept off snow (the Roads mod's too, 1k.11). */
   public static void mark(int x, int z) {
      Store s = store;
      if (s != null && s.mask.mark(x, z)) {
         s.setDirty();
      }
   }

   /** Whether snow is kept off the column at pos (the overworld's squares only). */
   public static boolean kept(LevelReader level, BlockPos pos) {
      Store s = store;
      if (s == null || !s.mask.has(pos.getX(), pos.getZ())) {
         return false;
      }

      Level world = level instanceof WorldGenLevel g ? g.getLevel() : level instanceof Level l ? l : null;
      return world != null && world.dimension() == Level.OVERWORLD;
   }

   static final class Store extends net.minecraft.world.level.saveddata.SavedData {
      static final String NAME = "settlements2_nosnow";
      static final Factory<Store> FACTORY = new Factory<>(() -> new Store(new ColumnMask()),
         (tag, registries) -> new Store(ColumnMask.decode(tag.getLongArray("columns"))));
      final ColumnMask mask;

      Store(ColumnMask mask) {
         this.mask = mask;
      }

      @Override
      public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
         tag.putLongArray("columns", this.mask.encode());
         return tag;
      }
   }
}
