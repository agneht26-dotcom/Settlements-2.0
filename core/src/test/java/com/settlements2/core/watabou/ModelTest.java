/*
 * Settlements 2 - tests for the Java port of watabou's TownGeneratorOS.
 * Licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import org.junit.jupiter.api.Test;

class ModelTest {
   /** A fingerprint of everything that was planned: patches, buildings, walls and roads. */
   private static long fingerprint(Model model) {
      long h = 1125899906842597L;
      for (Patch patch : model.patches) {
         for (Point v : patch.shape) {
            h = 31 * h + Double.hashCode(v.x);
            h = 31 * h + Double.hashCode(v.y);
         }

         if (patch.ward != null) {
            h = 31 * h + patch.ward.type().ordinal();
            for (Polygon building : patch.ward.geometry) {
               for (Point v : building) {
                  h = 31 * h + Double.hashCode(v.x);
                  h = 31 * h + Double.hashCode(v.y);
               }
            }
         }
      }

      for (Polygon road : model.arteries) {
         for (Point v : road) {
            h = 31 * h + Double.hashCode(v.x);
         }
      }

      return h;
   }

   @Test
   void sameSeedSameCity() {
      for (int size : new int[]{6, 15, 40}) {
         for (long seed = 1; seed <= 5; seed++) {
            assertEquals(fingerprint(new Model(size, seed)), fingerprint(new Model(size, seed)), "size " + size + " seed " + seed);
         }
      }
   }

   @Test
   void differentSeedsDifferentCities() {
      assertFalse(fingerprint(new Model(15, 1)) == fingerprint(new Model(15, 2)));
   }

   @Test
   void everySizeBuildsForManySeeds() {
      for (int size : new int[]{6, 10, 15, 24, 40}) {
         for (long seed = 1; seed <= 40; seed++) {
            Model model = new Model(size, seed * 7919);
            assertNotNull(model.border, "border");
            assertFalse(model.gates.isEmpty(), "gates");
            assertTrue(model.attempts < 100, "attempts " + model.attempts);
            int buildings = 0;
            for (Patch patch : model.patches) {
               if (patch.withinCity && patch.ward != null) {
                  buildings += patch.ward.geometry.size();
               }
            }

            assertTrue(buildings > size, "size " + size + " seed " + seed + " buildings " + buildings);
         }
      }
   }

   @Test
   void forcedFlagsAreHonoured() {
      Model model = new Model(24, 99, true, true, true);
      assertNotNull(model.plaza);
      assertNotNull(model.citadel);
      assertNotNull(model.wall);
      assertFalse(model.wall.towers.isEmpty());
   }
}
