/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * How a settlement looks (M4): its climate's palette (the mod picks it from the biome at the site) and which of the
 * climate's three wall stones it builds with (from the site's seed, so neighbours differ). M5 adds cultures.
 */
public record Style(Climate climate, int walls) {
   public static final Style DEFAULT = new Style(Climate.TEMPERATE, 0);

   public enum Climate {
      TEMPERATE,
      COLD,
      HOT;

      /** The climate of a biome's base temperature: cold where it snows, hot in deserts, badlands and savannas. */
      public static Climate of(float temperature) {
         return temperature < 0.15f ? COLD : temperature >= 1.5f ? HOT : TEMPERATE;
      }
   }

   /**
    * The pillagers' strongholds' wall stone (M8: "dark stone wall (deepslate, blackstone)"; since 2026-11-04 Gemini's palette
    * per climate, Palette.DARK_STONE), past the three of each climate.
    */
   public static final int DARK = 3;

   public Style {
      walls = Math.floorMod(walls, 4);
   }
}
