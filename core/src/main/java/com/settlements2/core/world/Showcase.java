/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * The goods shown in item frames and on armour stands (M5's decorations D-2 and D-3, the user's picks of 2026-10-15):
 * an item is its kind times 8 plus its tier. The tiers are mixed by how rich the ward is (the user: "Mixed tiers"):
 * leather or wood, chain or stone, iron, gold, diamond. An armour stand's set may carry a trim over that (Castles v2,
 * picks PN-15: "different trimmed armour sets"): from the 1024s up, 1 + its pattern times 16 + its material.
 */
public final class Showcase {
   public static final int SWORD = 0;
   public static final int AXE = 1;
   public static final int PICKAXE = 2;
   public static final int SHOVEL = 3;
   public static final int HOE = 4;
   public static final int HELMET = 5;
   public static final int CHESTPLATE = 6;
   public static final int LEGGINGS = 7;
   public static final int BOOTS = 8;
   public static final int BOW = 9;
   public static final int CROSSBOW = 10;
   public static final int SHIELD = 11;
   public static final int SHEARS = 12;
   /** A fishing rod (a fisherman's house: FK-5). */
   public static final int FISHING_ROD = 15;
   /** A saddle and a lead (a castle stables' tack room: step F3). */
   public static final int SADDLE = 16;
   public static final int LEAD = 17;
   /** A treasury's gem room and records room (step S4f2): gems in frames, maps and enchanted books. */
   public static final int EMERALD = 18;
   public static final int DIAMOND_GEM = 19;
   public static final int AMETHYST = 20;
   public static final int MAP = 21;
   public static final int BOOK = 22;
   /** An armour stand's whole set of armour, and the set with a sword in its hand. */
   public static final int ARMOUR = 13;
   public static final int ARMOUR_ARMED = 14;

   public static final int LEATHER = 0;
   public static final int CHAIN = 1;
   public static final int IRON = 2;
   public static final int GOLD = 3;
   public static final int DIAMOND = 4;

   /**
    * The frames' goods of the trades that show theirs (the shops' and workshops' numbers 0 to 2: the armour shop and the
    * armourer, the weapon shop and the weaponsmith, the tool shop and the toolsmith).
    */
   static final int[][] TRADE_GOODS = {{HELMET, CHESTPLATE, LEGGINGS, BOOTS}, {SWORD, BOW, SHIELD, AXE, CROSSBOW}, {PICKAXE, SHOVEL, AXE, HOE, SHEARS}};
   /** A guard room's frames. */
   static final int[] GUARD_GOODS = {BOW, SHIELD, SWORD};

   private Showcase() {
   }

   public static int item(int kind, int tier) {
      return kind * 8 + tier;
   }

   public static int kind(int item) {
      return (item & 1023) / 8;
   }

   public static int tier(int item) {
      return item & 7;
   }

   /** The item with a trim: its pattern (0 to 63) and material (0 to 15), by the game's lists in `Things`. */
   public static int trimmed(int item, int pattern, int material) {
      return (1 + pattern * 16 + material) << 10 | item & 1023;
   }

   /** 0 for an untrimmed item. */
   public static int trim(int item) {
      return item >>> 10;
   }

   public static int pattern(int item) {
      return (trim(item) - 1) / 16;
   }

   public static int material(int item) {
      return (trim(item) - 1) % 16;
   }

   /**
    * A tier by the ward from a roll of 0 to 99: poor wards leather and chain; the others mostly chain and iron, the odd
    * gold piece; rich wards mostly iron, some gold and the odd diamond piece.
    */
   static int tier(boolean rich, boolean poor, int roll) {
      if (poor) {
         return roll < 70 ? LEATHER : CHAIN;
      }

      if (rich) {
         return roll < 10 ? CHAIN : roll < 70 ? IRON : roll < 90 ? GOLD : DIAMOND;
      }

      return roll < 20 ? LEATHER : roll < 60 ? CHAIN : roll < 95 ? IRON : GOLD;
   }
}
