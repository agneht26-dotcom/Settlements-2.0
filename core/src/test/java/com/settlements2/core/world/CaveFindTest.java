/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.6 (the user: "leave the area surrounding the cave entrance empty(no fields or strucures) with hede around and
 * no roads going over the cave entrance"): the caves' mouths found as the plan is built (Caves.find). A town planned on
 * plains whose land has two mouths 7 across: one on a field outside the wall, one on a lot inside it. Planned on that
 * land through the planner's own wrappers (its pond filling), the field's mouth is found whole, block by block, and the
 * town's is not asked for (the town's ground is filled as before); with the switch off none is found.
 */
class CaveFindTest {
   /** The mouths' reach (blocks from their middle). */
   private static final int R = 3;

   @Test
   void mouthFoundOutsideTheWall() {
      SyntheticTerrain plain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      CityPlan first = SettlementPlanner.builtIn().plan(plain, 0, 0, Tier.TOWN, 3).blocks();
      List<double[]> wall = Caves.townWall(first);
      assertNotNull(wall, "the town has a wall");
      double[] field = null;
      double[] lot = null;
      for (CityPlan.Plot p : first.plots()) {
         double[] m = Shapes.centre(p.outline());
         boolean in = Shapes.inside(wall, m[0], m[1]);
         if (field == null && !in && "field".equals(p.use()) && Shapes.inside(p.outline(), m[0], m[1]) && Shapes.edge(m[0], m[1], wall) > 4 * R) {
            field = m;
         } else if (lot == null && in && p.footprint() != null && Shapes.inside(p.outline(), m[0], m[1]) && Shapes.edge(m[0], m[1], wall) > 2 * R) {
            lot = m;
         }
      }

      java.util.Map<String, Integer> uses = new java.util.TreeMap<>();
      for (CityPlan.Plot p : first.plots()) {
         double[] m = Shapes.centre(p.outline());
         uses.merge(p.use() + (Shapes.inside(wall, m[0], m[1]) ? "-in" : "-out"), 1, Integer::sum);
      }
      System.out.println("CaveFindTest: the town's lots, in and out of its wall: " + uses);
      assertNotNull(field, "a field outside the wall");
      assertNotNull(lot, "a lot inside the wall");
      Set<Long> outside = disc(field);
      Set<Long> inside = disc(lot);
      Set<Long> mouths = new HashSet<>(outside);
      mouths.addAll(inside);
      TerrainSource land = new CaveLand(plain, mouths);
      var settled = SettlementPlanner.builtIn().plan(land, 0, 0, Tier.TOWN, 3);
      BuildPlan on = BuildPlan.of(settled.blocks(), settled.land());
      BuildPlan off;
      Caves.ON.set(false);
      try {
         off = BuildPlan.of(settled.blocks(), settled.land());
      } finally {
         Caves.ON.set(true);
      }

      int found = 0;
      int foundInside = 0;
      for (long c : on.caves.cells) {
         found += outside.contains(c) ? 1 : 0;
         foundInside += inside.contains(c) ? 1 : 0;
      }

      // (And the styled copy the game builds from keeps them.)
      int styled = on.withStyle(Style.DEFAULT).caves.cells.size();
      System.out.println("CaveFindTest: field mouth " + outside.size() + " blocks, found " + found + " of them in " + on.caves.mouths.size()
         + " mouth(s), " + on.caves.cells.size() + " blocks in all; town lot mouth found " + foundInside + "; switch off: " + off.caves.cells.size()
         + " found; styled copy " + styled);
      assertEquals(outside.size(), found, "the field's mouth found whole");
      assertEquals(outside.size(), on.caves.cells.size(), "nothing else taken for a mouth");
      assertEquals(1, on.caves.mouths.size(), "one mouth");
      Caves.Mouth m = on.caves.mouths.get(0);
      assertTrue(Math.abs(m.x() - (Math.floor(field[0]) + 0.5)) < 0.01 && Math.abs(m.z() - (Math.floor(field[1]) + 0.5)) < 0.01, "its middle");
      assertTrue(m.radius() >= R && m.radius() <= R + 1.0, "its reach " + m.radius());
      assertEquals(0, foundInside, "inside the wall the town's ground, not asked");
      assertEquals(0, off.caves.cells.size(), "none with the switch off");
      assertEquals(on.caves.cells.size(), styled, "kept by the styled copy");
   }

   /** The blocks within R of the block holding point m. */
   private static Set<Long> disc(double[] m) {
      int cx = (int)Math.floor(m[0]);
      int cz = (int)Math.floor(m[1]);
      Set<Long> out = new HashSet<>();
      for (int dx = -R; dx <= R; dx++) {
         for (int dz = -R; dz <= R; dz++) {
            if (dx * dx + dz * dz <= R * R) {
               out.add(Caves.key(cx + dx, cz + dz));
            }
         }
      }

      return out;
   }

   /** The plains with caves' mouths opening at the given blocks (whatever the land's height asked with). */
   private static final class CaveLand implements TerrainSource {
      private final SyntheticTerrain land;
      private final Set<Long> mouths;

      CaveLand(SyntheticTerrain land, Set<Long> mouths) {
         this.land = land;
         this.mouths = mouths;
      }

      @Override
      public double height(double x, double z) {
         return this.land.height(x, z);
      }

      @Override
      public int seaLevel() {
         return this.land.seaLevel();
      }

      @Override
      public double waterSurface(double x, double z) {
         return this.land.waterSurface(x, z);
      }

      @Override
      public boolean forest(double x, double z) {
         return this.land.forest(x, z);
      }

      @Override
      public boolean ocean(double x, double z) {
         return this.land.ocean(x, z);
      }

      @Override
      public boolean caveMouth(double x, double z, double land) {
         return this.mouths.contains(Caves.key((int)Math.floor(x), (int)Math.floor(z)));
      }
   }
}
