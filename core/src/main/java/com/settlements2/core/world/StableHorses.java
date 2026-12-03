/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * A prebuilt castle's stable horses' names (0x.35, the user's pick: "saddled and named, all black; the king's and queen's
 * gold armour"): old riding names, a knight's horse's by its place, the king's and the queen's their own.
 */
public final class StableHorses {
   static final String[] KNIGHTS = {"Sable", "Raven", "Ebon", "Nightfall", "Thunder", "Shadow", "Onyx", "Brand", "Cinder", "Corbie",
      "Tempest", "Valour", "Warden", "Dusk", "Blackthorn", "Midnight", "Soot", "Rook", "Ember", "Gallant"};
   static final String[] KINGS = {"Sovereign", "Majesty", "Lionheart", "Regent"};
   static final String[] QUEENS = {"Grace", "Starlight", "Lady Rose", "Clemency"};

   private StableHorses() {
   }

   /** The name of the horse of that kind (ChunkWork.Thing's HORSE_*) standing at x, z; null for any other. */
   public static String name(int item, int x, int z) {
      String[] from = item == ChunkWork.Thing.HORSE_KING ? KINGS : item == ChunkWork.Thing.HORSE_QUEEN ? QUEENS
         : item == ChunkWork.Thing.HORSE_KNIGHT ? KNIGHTS : null;
      if (from == null) {
         return null;
      }

      int h = x * 73856093 ^ z * 19349663;
      return from[Math.floorMod(h ^ (h >>> 13), from.length)];
   }
}
