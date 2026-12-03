/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.world.Style;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * LIST-38 1j.17 (the user, 2026-11-14: "the road seams to have alot of slabs that are not necessory"): a slab only on the
 * lower block of a one-block step, none on a flat stretch, whether it lies at a whole or a half height.
 */
class RoadSlabTest {
   @Test
   void slabsOnlyAtOneBlockSteps() {
      int n = 80;
      double[] x = new double[n];
      double[] z = new double[n];
      double[] y = new double[n];
      double[] g = new double[n];
      for (int i = 0; i < n; i++) {
         x[i] = i + 0.5;
         z[i] = 8.5;
         // (Flat at a half height, up a block to another half height, up a half to a whole height, flat, down a block.)
         y[i] = i < 20 ? 64.5 : i < 40 ? 65.5 : i < 60 ? 66.0 : 65.0;
         g[i] = 64.0;
      }

      RoadLine line = new RoadLine(RoadClass.TRADE, x, z, y, g, new byte[n]);
      SyntheticWorld terrain = new SyntheticWorld(7L);
      RoadChunk.Land land = new RoadChunk.Land() {
         @Override
         public int ground(int px, int pz) {
            return 64;
         }

         @Override
         public boolean water(int px, int pz) {
            return false;
         }
      };
      Set<Integer> slabX = new TreeSet<>();
      int paved = 0;
      for (int cx = 0; cx < 5; cx++) {
         for (RoadChunk.Column c : RoadChunk.chunk(java.util.List.of(line), cx, 0, land, null, (px, pz) -> Style.Climate.TEMPERATE, terrain)) {
            if (c.kind() == RoadChunk.PAVED) {
               paved++;
               if (c.slab()) {
                  slabX.add(c.x());
               }
            }
         }
      }

      System.out.println("RoadSlabTest: paved " + paved + ", slabs at x " + slabX);
      assertTrue(paved > 100, "the road was drawn");
      // (The lower block of each step: up at 19 and 39, down at 60; none on the flat runs between them.)
      assertEquals(Set.of(19, 39, 60), slabX, "slabs only at the steps");
   }
}
