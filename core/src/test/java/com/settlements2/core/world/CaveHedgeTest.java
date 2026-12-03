/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.6 (the user: "leave the area surrounding the cave entrance empty(no fields or strucures) with hede around and
 * no roads going over the cave entrance"): a cave's mouth in the fields left as it lies, a hedge round it. A town planned
 * on plains; two mouths 7 across in fields outside its wall: one the plan found (Caves, its land faked; the real ground
 * there left level, so only the plan's word keeps it), one only the real ground shows (12 deep, the plan's land knows
 * nothing of it: ChunkLayout.sunken). Built with the switch off, fields are laid over both; on, no column is laid within
 * Caves.KEEP of either mouth, and the ring a block past that is hedged (FIELD_HEDGE on its ground), nothing else moved.
 */
class CaveHedgeTest {
   /** The mouths' reach (blocks from their middle) and the real ground's mouth's depth. */
   private static final int R = 3;
   private static final int DEEP = 12;
   /** The mouths' fields lie this far out from the wall at least (past a moat's band: the moat is the town's works, dug as before). */
   private static final double FAR = 40.0;

   @Test
   void mouthsLeftOpenWithAHedge() {
      SyntheticTerrain plain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(plain, 0, 0, Tier.TOWN, 3);
      CityPlan plan = settled.blocks();
      List<double[]> wall = Caves.townWall(plan);
      assertNotNull(wall, "the town has a wall");
      // (Two fields' middles out in the fields, away from the roads and from each other.)
      List<double[]> at = new ArrayList<>();
      for (CityPlan.Plot p : plan.plots()) {
         double[] m = Shapes.centre(p.outline());
         if (at.size() >= 2 || !"field".equals(p.use()) || !Shapes.inside(p.outline(), m[0], m[1]) || Shapes.inside(wall, m[0], m[1])
            || Shapes.edge(m[0], m[1], wall) < FAR) {
            continue;
         }

         boolean clear = at.isEmpty() || Fast.hypot(m[0] - at.get(0)[0], m[1] - at.get(0)[1]) > 6 * R;
         for (List<double[]> r : plan.roads()) {
            clear &= Shapes.polyline(m[0], m[1], r) > R + Caves.KEEP + 4;
         }

         if (clear) {
            at.add(m);
         }
      }

      assertEquals(2, at.size(), "two fields outside the wall");
      Set<Long> planned = disc(at.get(0));
      Set<Long> sunk = disc(at.get(1));
      TerrainSource land = new CaveLand(settled.land(), planned);
      RealGround real = new RealGround() {
         public int ground(int x, int z) {
            return (int)Math.round(plain.height(x + 0.5, z + 0.5)) - (sunk.contains(Caves.key(x, z)) ? DEEP : 0);
         }

         public boolean water(int x, int z) {
            return plain.water(x + 0.5, z + 0.5);
         }
      };

      Map<Long, Integer> onHedge = new HashMap<>();
      Map<Long, int[]> on = this.lay(BuildPlan.of(plan, land), real, at, onHedge);
      Map<Long, int[]> off;
      Map<Long, Integer> offHedge = new HashMap<>();
      Caves.ON.set(false);
      try {
         off = this.lay(BuildPlan.of(plan, land), real, at, offHedge);
      } finally {
         Caves.ON.set(true);
      }

      Set<Long> keepA = grow(planned, Caves.KEEP);
      Set<Long> keepB = grow(sunk, Caves.KEEP);
      Set<Long> ringA = grow(keepA, 1);
      ringA.removeAll(keepA);
      Set<Long> ringB = grow(keepB, 1);
      ringB.removeAll(keepB);
      int[] offOver = {count(off, keepA), count(off, keepB)};
      int[] onOver = {count(on, keepA), count(on, keepB)};
      int ring = ringA.size() + ringB.size();
      int offRing = 0;
      int onRing = 0;
      int onRingLevel = 0;
      for (Set<Long> r : List.of(ringA, ringB)) {
         for (long k : r) {
            offRing += offHedge.containsKey(k) ? 1 : 0;
            onRing += onHedge.containsKey(k) ? 1 : 0;
            onRingLevel += onHedge.containsKey(k) && onHedge.get(k) == real.ground((int)(k >> 32), (int)k) + 1 ? 1 : 0;
         }
      }

      // (Elsewhere every column as it was.)
      int moved = 0;
      for (Map.Entry<Long, int[]> e : off.entrySet()) {
         long k = e.getKey();
         if (keepA.contains(k) || keepB.contains(k) || ringA.contains(k) || ringB.contains(k)) {
            continue;
         }

         int[] o = on.get(k);
         moved += o == null || o[0] != e.getValue()[0] || o[1] != e.getValue()[1] ? 1 : 0;
      }

      String said = "CaveHedgeTest: plan's mouth " + planned.size() + " blocks, " + keepA.size() + " kept round it: columns laid there off "
         + offOver[0] + ", on " + onOver[0] + "; real ground's mouth " + sunk.size() + " blocks (" + DEEP + " deep), " + keepB.size()
         + " kept: off " + offOver[1] + ", on " + onOver[1] + "; hedge on the rings' " + ring + " blocks: off " + offRing + ", on " + onRing
         + " (" + onRingLevel + " on their ground); other columns moved " + moved;
      System.out.println(said);
      assertTrue(offOver[0] > keepA.size() / 2 && offOver[1] > keepB.size() / 2, "before, the fields were laid over the mouths: " + said);
      assertEquals(0, onOver[0], "nothing laid by the plan's mouth: " + said);
      assertEquals(0, onOver[1], "nothing laid by the real ground's mouth: " + said);
      assertTrue(onRing >= ring * 9 / 10, "ring blocks hedged: " + said);
      assertTrue(onRingLevel >= onRing * 9 / 10, "the hedge on the ring's own ground: " + said);
      assertEquals(0, moved, "nothing else moved: " + said);
   }

   /**
    * The columns laid {y, top} in the chunks round the mouths, and (with `hedge`) the lowest FIELD_HEDGE block's y on each
    * column.
    */
   private Map<Long, int[]> lay(BuildPlan build, RealGround real, List<double[]> at, Map<Long, Integer> hedge) {
      Map<Long, int[]> out = new HashMap<>();
      Set<Long> chunks = new HashSet<>();
      for (double[] m : at) {
         int cx = Math.floorDiv((int)Math.floor(m[0]), 16);
         int cz = Math.floorDiv((int)Math.floor(m[1]), 16);
         for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
               chunks.add(Caves.key(cx + i, cz + j));
            }
         }
      }

      for (long c : chunks) {
         ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
         for (ChunkWork.Column col : work.columns) {
            out.put(Caves.key(col.x(), col.z()), new int[]{col.y(), col.top().ordinal()});
         }

         if (hedge != null) {
            for (ChunkWork.Block k : work.blocks) {
               if (k.material() == Material.FIELD_HEDGE) {
                  hedge.merge(Caves.key(k.x(), k.z()), k.y(), Math::min);
               }
            }
         }
      }

      return out;
   }

   private static int count(Map<Long, int[]> laid, Set<Long> cells) {
      int n = 0;
      for (long k : cells) {
         n += laid.containsKey(k) ? 1 : 0;
      }

      return n;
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

   /** The blocks within n (along each axis) of any of `cells`. */
   private static Set<Long> grow(Set<Long> cells, int n) {
      Set<Long> out = new HashSet<>();
      for (long k : cells) {
         int x = (int)(k >> 32);
         int z = (int)k;
         for (int dx = -n; dx <= n; dx++) {
            for (int dz = -n; dz <= n; dz++) {
               out.add(Caves.key(x + dx, z + dz));
            }
         }
      }

      return out;
   }

   /** A land with caves' mouths opening at the given blocks, all else as `land` gives it. */
   static final class CaveLand implements TerrainSource {
      private final TerrainSource land;
      private final Set<Long> mouths;

      CaveLand(TerrainSource land, Set<Long> mouths) {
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
      public double[] sample(double x, double z) {
         return this.land.sample(x, z);
      }

      @Override
      public double fineWaterSurface(double x, double z) {
         return this.land.fineWaterSurface(x, z);
      }

      @Override
      public double openWaterSurface(double x, double z) {
         return this.land.openWaterSurface(x, z);
      }

      @Override
      public boolean swamp(double x, double z) {
         return this.land.swamp(x, z);
      }

      @Override
      public boolean wetland(double x, double z) {
         return this.land.wetland(x, z);
      }

      @Override
      public boolean forest(double x, double z) {
         return this.land.forest(x, z);
      }

      @Override
      public int climate(double x, double z) {
         return this.land.climate(x, z);
      }

      @Override
      public boolean ocean(double x, double z) {
         return this.land.ocean(x, z);
      }

      @Override
      public boolean frozenOcean(double x, double z) {
         return this.land.frozenOcean(x, z);
      }

      @Override
      public boolean cold(double x, double z) {
         return this.land.cold(x, z);
      }

      @Override
      public boolean caveMouth(double x, double z, double land) {
         return this.mouths.contains(Caves.key((int)Math.floor(x), (int)Math.floor(z)));
      }
   }
}
