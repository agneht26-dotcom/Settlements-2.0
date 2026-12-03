/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Cave mouths on a settlement's ground filled (the user's 29th list, 1a.14: "fill any cave opeinings near a settlement";
 * their screenshot of 2026-10-31, a cave mouth in a field, its rows laid down into it). A village planned on plains; in
 * the world a hollow 3 by 3 and 4 deep lies in each of its fields' middles: every column over a hollow is laid within a
 * block of the field round it. And where no hollow is, the ground lies as before (no column moved). (Since LIST-40 1n.6
 * a deeper one, ChunkLayout.CAVE_DEEP and more, is a cave's mouth and is left open with a hedge round it: CaveHedgeTest.)
 */
class CaveMouthTest {
   @Test
   void caveMouthsInFieldsFilled() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.VILLAGE, 2);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      // (The shafts: one in the middle of each field strip far enough from its edge.)
      java.util.Set<Long> shaft = new java.util.HashSet<>();
      int fields = 0;
      for (CityPlan.Plot p : settled.blocks().plots()) {
         if (!"field".equals(p.use())) {
            continue;
         }
         double[] m = Shapes.centre(p.outline());
         if (Shapes.edge(m[0], m[1], p.outline()) < 3.5 || fields >= 8) {
            continue;
         }
         fields++;
         int x0 = (int)Math.floor(m[0]) - 1;
         int z0 = (int)Math.floor(m[1]) - 1;
         for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
               shaft.add(key(x0 + dx, z0 + dz));
            }
         }
      }
      assertTrue(fields > 0, "the village has fields");

      Map<Long, Integer> flat = this.lay(build, terrain, java.util.Set.of());
      Map<Long, Integer> holed = this.lay(build, terrain, shaft);
      int over = 0;
      int filled = 0;
      int moved = 0;
      for (Map.Entry<Long, Integer> e : flat.entrySet()) {
         Integer h = holed.get(e.getKey());
         if (h == null) {
            continue;
         }
         if (shaft.contains(e.getKey())) {
            over++;
            filled += Math.abs(h - e.getValue()) <= 1 ? 1 : 0;
         } else {
            moved += !h.equals(e.getValue()) ? 1 : 0;
         }
      }
      System.out.println("CaveMouthTest: " + fields + " fields, " + over + " columns over shafts, " + filled + " laid at the field's level, " + moved
         + " others moved");
      assertTrue(over > 0, "columns over the shafts were laid");
      assertTrue(filled == over, filled + " of " + over + " columns over a shaft at the field's level");
      assertTrue(moved <= over, moved + " columns elsewhere moved");
   }

   /** How deep the hollows are: a pit filled (ChunkLayout.PIT), not a cave's mouth (CAVE_DEEP). */
   private static final int HOLLOW = ChunkLayout.CAVE_DEEP - 1;

   /** The columns' laid heights, the world's ground HOLLOW lower over `shaft`. */
   private Map<Long, Integer> lay(BuildPlan build, SyntheticTerrain terrain, java.util.Set<Long> shaft) {
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)) - (shaft.contains(key(x, z)) ? HOLLOW : 0); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<Long, Integer> out = new HashMap<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            for (ChunkWork.Column c : build.chunk(cx, cz, real).columns) {
               out.put(key(c.x(), c.z()), c.y());
            }
         }
      }
      return out;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }
}
