/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.building.Patch;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** M2: cities planned on terrain (water left out, rivers, nested rings). */
class SiteModelTest {
   private static Model plan(SyntheticTerrain.Kind kind, long seed, int patches, int rings) {
      Site site = Site.analyse(new SyntheticTerrain(kind, seed, 900.0), 0, 0, patches, Site.DENSE_UNIT);
      return new Model(new Model.Options().patches(patches).seed(seed * 101).flags(true, true, true).site(site).rings(rings));
   }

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
               h = 31 * h + building.size();
               h = 31 * h + Double.hashCode(building.get(0).x);
            }
         }
      }

      for (CurtainWall wall : model.walls()) {
         for (Point v : wall.shape) {
            h = 31 * h + Double.hashCode(v.x);
         }

         h = 31 * h + wall.gates.size();
      }

      for (Polygon road : model.arteries) {
         for (Point v : road) {
            h = 31 * h + Double.hashCode(v.y);
         }
      }

      return h * 31 + model.bridges.size();
   }

   @Test
   void sameSiteAndSeedSameCity() {
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST,
         SyntheticTerrain.Kind.MOUNTAIN_VALLEY}) {
         for (long seed = 1; seed <= 3; seed++) {
            assertEquals(fingerprint(plan(kind, seed, 24, 2)), fingerprint(plan(kind, seed, 24, 2)), kind + " seed " + seed);
         }
      }
   }

   @Test
   void everyTerrainBuildsWithNestedRings() {
      for (SyntheticTerrain.Kind kind : SyntheticTerrain.Kind.values()) {
         for (long seed = 1; seed <= 4; seed++) {
            String what = kind + " seed " + seed;
            long t0 = System.nanoTime();
            Model model = plan(kind, seed, 24, 2);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            // (The tests run 14 side by side since 2026-10-19, each about 2.5 times slower on the shared CPU.)
            assertTrue(ms < 12500, what + " took " + ms + " ms");
            assertTrue(model.attempts < 100, what + " attempts " + model.attempts);
            assertEquals(2, model.walls().size(), what + " walls");
            assertFalse(model.gates.isEmpty(), what + " gates");

            // No wall outline runs away (a pinched area once looped a wall 100 000 times).
            for (CurtainWall wall : model.walls()) {
               assertTrue(wall.shape.size() < 200, what + " wall of " + wall.shape.size() + " corners");
               assertEquals(wall.shape.size(), Set.copyOf(wall.shape).size(), what + " wall repeats a corner");
            }

            // Every ring lies inside the next one out, and the inner patches are dry land.
            List<List<Patch>> rings = model.ringPatches;
            for (int k = 0; k + 1 < rings.size(); k++) {
               Set<Patch> outer = Collections.newSetFromMap(new IdentityHashMap<>());
               outer.addAll(rings.get(k + 1));
               for (Patch p : rings.get(k)) {
                  assertTrue(outer.contains(p), what + " ring " + k + " not inside ring " + (k + 1));
               }
            }

            for (Patch p : model.inner) {
               assertFalse(p.water, what + " water patch inside the walls");
            }
         }
      }
   }

   @Test
   void riversGetBridgesAndRiverCorners() {
      for (long seed = 1; seed <= 4; seed++) {
         Model model = plan(SyntheticTerrain.Kind.RIVER, seed, 24, 1);
         assertFalse(model.rivers.isEmpty(), "seed " + seed + " river found");
         assertFalse(model.riverVertices.isEmpty(), "seed " + seed + " patch corners on the river");
         assertFalse(model.bridges.isEmpty(), "seed " + seed + " bridges");
      }
   }

   @Test
   void dryLandHasNoRiverWork() {
      Model model = plan(SyntheticTerrain.Kind.PLAINS, 2, 24, 3);
      assertTrue(model.rivers.isEmpty());
      assertTrue(model.bridges.isEmpty());
      assertEquals(3, model.walls().size());
   }
}
