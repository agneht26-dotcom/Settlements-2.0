/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Capitals and cities on drier land (capital 1 of the roads' 4096 world, -1222, -63, 2026-11-11: its land too wet, "Too
 * little land" 142 times, no city; the user's pick of 2026-11-12, "Both"): the atlas puts a capital where its land holds a
 * quarter water or less when the map has such a spot, and still places one where it has none.
 */
class BigWetTest {
   /** Flat land, every third cell water on diagonal stripes (a third everywhere, no drier patch) west of `wetTo`, dry beyond. */
   static TerrainSource land(double wetTo) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return 70.0;
         }

         @Override
         public int seaLevel() {
            return 63;
         }

         @Override
         public double waterSurface(double x, double z) {
            return x < wetTo && Math.floorMod(Math.floorDiv((long)Math.floor(x), Atlas.CELL) + Math.floorDiv((long)Math.floor(z), Atlas.CELL), 3) == 0
               ? 71.0 : Double.NaN;
         }
      };
   }

   /** The share of water over a site's judged square (as the atlas reads it: its cells' middles). */
   static double wet(TerrainSource t, Atlas.Site s, Atlas.Options o) {
      int r = (int)Math.ceil(Atlas.reach(s.tier()) * 0.55 / Atlas.CELL);
      int i = (int)Math.round((s.x() - (o.centreX - o.half)) / Atlas.CELL);
      int j = (int)Math.round((s.z() - (o.centreZ - o.half)) / Atlas.CELL);
      int wet = 0;
      int all = 0;
      for (int a = i - r; a <= i + r; a++) {
         for (int b = j - r; b <= j + r; b++) {
            all++;
            if (t.water(o.centreX - o.half + a * Atlas.CELL, o.centreZ - o.half + b * Atlas.CELL)) {
               wet++;
            }
         }
      }

      return wet / (double)all;
   }

   static Atlas.Options options() {
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      o.small = false;
      return o;
   }

   @Test
   void capitalOnDrierLand() {
      // The middle (where the capital is wanted, near the spawn) a third water, the east beyond x 1400 dry. (Before, the
      // capital stood in the wet middle: its nearness to the spawn outweighed the water.)
      Atlas.Options o = options();
      TerrainSource t = land(1400.0);
      List<Atlas.Site> capitals = Atlas.plan(t, 5L, o).sites.stream().filter(s -> s.tier() == Tier.CAPITAL).toList();
      assertEquals(1, capitals.size(), "one capital");
      double wet = wet(t, capitals.get(0), o);
      System.out.println("BigWetTest: the capital at " + (int)capitals.get(0).x() + ", " + (int)capitals.get(0).z() + ", its land " + wet + " water");
      assertTrue(wet <= Atlas.BIG_WET, "the capital on the drier land: " + wet);
   }

   @Test
   void capitalWhereAllIsWet() {
      // Water a third everywhere: no spot dry enough, the capital still placed (the drier spots only put first). (The
      // rule of LIST-40 1n.3 off: these stripes of water read as rivers meeting round every spot, which refuses a capital;
      // this test is of the wet land's rule, BIG_WET.)
      Atlas.Options o = options();
      TerrainSource t = land(Double.POSITIVE_INFINITY);
      Atlas.RIVER_MEETS.set(false);
      List<Atlas.Site> capitals;
      try {
         capitals = Atlas.plan(t, 5L, o).sites.stream().filter(s -> s.tier() == Tier.CAPITAL).toList();
      } finally {
         Atlas.RIVER_MEETS.remove();
      }

      assertEquals(1, capitals.size(), "one capital on the wet map");
      double wet = wet(t, capitals.get(0), o);
      System.out.println("BigWetTest: on the wet map the capital's land " + wet + " water");
      assertTrue(wet > Atlas.BIG_WET, "no drier spot on this map: " + wet);
   }
}
