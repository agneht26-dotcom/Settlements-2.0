/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 * Follows its groundAt from TongDaWay (hello_luckyhuang, GPL-3.0, https://github.com/Hello-LuckyHuang/TongDaWayMod), modified for Settlements 2 in 2026.
 */
package com.settlements2.core.road;

import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.world.GroundPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The land as it will be once the settlements are built (docs/ROADS.md §4 step 1, "the future ground: the generator
 * heights plus the settlements' terrain plans", as TongDaWay's groundAt): the land as generated, shaped toward each
 * settlement's planned height by its weight there (as the settlements' builder shapes it), and dry where a settlement
 * fills its little ponds. A road's heights read from it meet a town's ways at the town's own height (the 4096 run of
 * 2026-11-11: of 276 road ends on a town's ground, 69 were 3 or more blocks off, the worst 18).
 */
public final class FutureGround implements TerrainSource {
   static final double CELL = 256.0;
   private final TerrainSource land;
   private final Map<Long, List<GroundPlan>> byCell = new HashMap<>();

   public FutureGround(TerrainSource land, List<GroundPlan> grounds) {
      this.land = land;
      for (GroundPlan g : grounds) {
         if (g == null) {
            continue;
         }

         double x1 = g.minX + (g.nx - 1) * (double)GroundPlan.STEP;
         double z1 = g.minZ + (g.nz - 1) * (double)GroundPlan.STEP;
         for (long i = (long)Math.floor(g.minX / CELL); i <= (long)Math.floor(x1 / CELL); i++) {
            for (long j = (long)Math.floor(g.minZ / CELL); j <= (long)Math.floor(z1 / CELL); j++) {
               this.byCell.computeIfAbsent(i << 32 | j & 0xFFFFFFFFL, k -> new ArrayList<>()).add(g);
            }
         }
      }
   }

   /** The settlement's ground shaping x, z (covering it, not left natural), or null. */
   private GroundPlan at(double x, double z) {
      List<GroundPlan> here = this.byCell.get((long)Math.floor(x / CELL) << 32 | (long)Math.floor(z / CELL) & 0xFFFFFFFFL);
      if (here == null) {
         return null;
      }

      for (GroundPlan g : here) {
         if (g.covers(x, z) && (g.kind(x, z) != GroundPlan.NATURAL || g.weight(x, z) > 0.01)) {
            return g;
         }
      }

      return null;
   }

   @Override
   public double height(double x, double z) {
      double h = this.land.height(x, z);
      GroundPlan g = this.at(x, z);
      if (g == null) {
         return h;
      }

      double w = Math.max(0.0, Math.min(1.0, g.weight(x, z)));
      return h + (g.target(x, z) - h) * w;
   }

   @Override
   public int seaLevel() {
      return this.land.seaLevel();
   }

   @Override
   public double waterSurface(double x, double z) {
      GroundPlan g = this.at(x, z);
      if (g != null && g.kind(x, z) != GroundPlan.WATER && g.kind(x, z) != GroundPlan.NATURAL) {
         return Double.NaN; // (filled in by the settlement)
      }

      return this.land.waterSurface(x, z);
   }

   @Override
   public double fineWaterSurface(double x, double z) {
      GroundPlan g = this.at(x, z);
      if (g != null && g.kind(x, z) != GroundPlan.WATER && g.kind(x, z) != GroundPlan.NATURAL) {
         return Double.NaN;
      }

      return this.land.fineWaterSurface(x, z);
   }

   @Override
   public boolean barren(double x, double z) {
      return this.land.barren(x, z);
   }

   @Override
   public boolean cold(double x, double z) {
      return this.land.cold(x, z);
   }

   /** The land's (LIST-40 1n.6: a settlement leaves a cave's mouth in its fields open). */
   @Override
   public boolean caveMouth(double x, double z, double land) {
      return this.land.caveMouth(x, z, land);
   }
}
