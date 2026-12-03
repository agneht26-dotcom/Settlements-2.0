/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-13: "crops fields could be planted depending on the appropriate biome" (three climates): warm wheat,
 * melons and cactus rows; normal wheat, carrots, potatoes, beetroot and pumpkins; cold potatoes, beetroot, carrots and
 * sweet berry bushes.
 */
class FieldTest {
   @Test
   void fieldsArePloughedAndSownByTheClimate() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, 3);
      BuildPlan base = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         @Override
         public int ground(int x, int z) {
            return (int)Math.round(terrain.height(x + 0.5, z + 0.5));
         }

         @Override
         public boolean water(int x, int z) {
            return terrain.water(x + 0.5, z + 0.5);
         }
      };
      // (With the balks' and fallow strips' meadow and flowers in every climate, FarmlandDress since 2026-11-16.)
      Map<Style.Climate, Set<Integer>> grown = Map.of(
         Style.Climate.TEMPERATE, Set.of(Material.CROP_GRAIN, Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_VINE,
            Material.CROP_FRUIT, Material.CROP_HIVE, Material.CROP_FLOWER, Material.CROP_SAPLING, Material.CROP_GRAPE, Material.CROP_CANE, Material.CROP_MEADOW),
         Style.Climate.HOT, Set.of(Material.CROP_GRAIN, Material.CROP_VINE, Material.CROP_FRUIT, Material.CROP_BUSH, Material.CROP_COCOA_POST,
            Material.CROP_COCOA, Material.CROP_CANE, Material.CROP_SAPLING, Material.CROP_GRAPE, Material.CROP_FLOWER, Material.CROP_MEADOW),
         Style.Climate.COLD, Set.of(Material.CROP_ROOTS_A, Material.CROP_ROOTS_B, Material.CROP_ROOTS_C, Material.CROP_BUSH, Material.CROP_HIVE,
            Material.CROP_FLOWER, Material.CROP_SAPLING, Material.CROP_MEADOW));
      for (Style.Climate climate : Style.Climate.values()) {
         BuildPlan build = base.withStyle(new Style(climate, 0));
         int[] b = build.bounds();
         int sown = 0;
         int holes = 0;
         int cane = 0;
         java.util.Set<Long> water = new java.util.HashSet<>();
         Set<Integer> kinds = new TreeSet<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               Map<Long, ChunkWork.Column> columns = new HashMap<>();
               for (ChunkWork.Column c : work.columns) {
                  columns.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c);
               }

               for (ChunkWork.Block k : work.blocks) {
                  if (k.material() == Material.WATER) {
                     water.add(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                  }

                  // (The planks over an irrigation ditch, FarmlandDress since 2026-11-16: they hold the water beside them.)
                  if (k.material() == Material.DOCK) {
                     water.add(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                  }
               }

               for (ChunkWork.Block k : work.blocks) {
                  if (build.ground.kind(k.x() + 0.5, k.z() + 0.5) == GroundPlan.LOT) {
                     continue; // a backyard's kitchen garden or well (YardTest)
                  }

                  if (build.ground.kind(k.x() + 0.5, k.z() + 0.5) == GroundPlan.STREET) {
                     continue; // a square's fountain (Commons, 1k.38), not a field's
                  }

                  if (k.material() == Material.WATER && columns.containsKey(((long)k.x() << 32) ^ (k.z() & 0xffffffffL))
                     && columns.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL)).top() == Material.GRAVEL) {
                     continue; // a moat's water (on its gravel bed), not a watering hole
                  }

                  if (k.material() == Material.WATER) {
                     // A watering hole: dug one into the field, the land round it as high. (A cane field's channel, 0y.45,
                     // runs on along x: not a hole.)
                     // (Holes on their nine-block grid, hot fields only; a channel's blocks on every fourth row.)
                     boolean channel = Math.floorMod(k.z(), 4) == 1 && (climate != Style.Climate.HOT || Math.floorMod(k.x(), 9) != 4 || Math.floorMod(k.z(), 9) != 4);
                     holes += channel || ditch(build, k.x(), k.z()) ? 0 : 1;
                     ChunkWork.Column bed = columns.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                     // (Since 2026-11-01 on the field's stepped ground, not the land's: 0w.30.)
                     assertTrue(bed != null && bed.y() == k.y() - 1 && Math.abs(real.ground(k.x(), k.z()) - k.y()) <= GroundPlan.FIELD_SHIFT, climate + ": the watering hole at " + k.x() + " " + k.z());
                     // (The ground round it as laid: its columns in this chunk; a side in the next chunk is that chunk's to lay.)
                     boolean held = true;
                     for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        ChunkWork.Column n = columns.get(((long)(k.x() + d[0]) << 32) ^ ((k.z() + d[1]) & 0xffffffffL));
                        // (Or the next block of a cane field's channel, water at the same level: 0y.45.)
                        held &= n == null || n.y() >= k.y() || water.contains(((long)(k.x() + d[0]) << 32) ^ ((k.z() + d[1]) & 0xffffffffL));
                     }

                     assertTrue(held, climate + ": the water at " + k.x() + " " + k.z() + " would run out");
                  }

                  if (k.material() != Material.CROP) {
                     continue;
                  }

                  sown++;
                  int crop = k.facing() & 15;
                  kinds.add(crop);
                  ChunkWork.Column under = columns.get(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
                  String where = climate + ": the crop at " + k.x() + " " + k.y() + " " + k.z();
                  assertTrue(under != null && !real.water(k.x(), k.z()), where + " stands on a field's dry ground");
                  // On the land as it lies, ploughed (bushes, cactus, hives, flowers and cocoa on unploughed ground); since
                  // 2026-11-01 in steps, FIELD_SHIFT at most off it (the user's 0w.30, "Stepped fields, pens flat").
                  assertTrue(Math.abs(real.ground(k.x(), k.z()) - under.y()) <= GroundPlan.FIELD_SHIFT, where + ": the land moved " + (under.y() - real.ground(k.x(), k.z())));
                  boolean unploughed = crop == Material.CROP_BUSH || crop == Material.CROP_HIVE || crop == Material.CROP_FLOWER
                     || crop == Material.CROP_COCOA_POST || crop == Material.CROP_COCOA || crop == Material.CROP_CANE || crop == Material.CROP_SAPLING
                     // (And a vineyard's grapes.)
                     || crop == Material.CROP_GRAPE;
                  // (A balk's or a fallow strip's meadow and flowers, FarmlandDress since 2026-11-16: grass, or coarse dirt in
                  // the hot lands.)
                  boolean balk = (crop == Material.CROP_MEADOW || crop == Material.CROP_FLOWER) && (under.top() == Material.GRASS || under.top() == Material.YARD_COARSE);
                  if (!balk) {
                     assertEquals(unploughed ? Material.GRASS : Material.FARMLAND, under.top(), where + ": its ground");
                  }
                  if (crop == Material.CROP_CANE) {
                     // Sugar cane, two high, beside a watering hole of the same chunk (user, 2026-10-14: "sugar cane by water").
                     cane++;
                     assertTrue(k.y() == under.y() + 1 || k.y() == under.y() + 2, where + ": cane stands one or two up");
                     assertTrue(water.contains(((long)(k.x() + 1) << 32) ^ (k.z() & 0xffffffffL)) || water.contains(((long)(k.x() - 1) << 32) ^ (k.z() & 0xffffffffL))
                        || water.contains(((long)k.x() << 32) ^ ((k.z() + 1) & 0xffffffffL)) || water.contains(((long)k.x() << 32) ^ ((k.z() - 1) & 0xffffffffL)),
                        where + ": cane with no water beside it; next: " + java.util.stream.Stream.of(new int[]{1, 0}, new int[]{-1, 0}, new int[]{0, 1}, new int[]{0, -1})
                           .map(n -> (k.x() + n[0]) + "," + (k.z() + n[1]) + "=" + columns.get(((long)(k.x() + n[0]) << 32) ^ ((k.z() + n[1]) & 0xffffffffL)) + " "
                              + work.blocks.stream().filter(o -> o.x() == k.x() + n[0] && o.z() == k.z() + n[1]).map(o -> o.material() + "@" + o.y()).toList())
                           .toList());
                  } else if (crop == Material.CROP_COCOA || crop == Material.CROP_COCOA_POST) {
                     // A post three high; a pod hangs in the air two or three up beside it.
                     assertTrue(k.y() > under.y() && k.y() <= under.y() + 8, where + " stands or hangs over the ground");
                  } else if (crop == Material.CROP_HIVE) {
                     // A hive on the ground or on its log bench (0w.28, 2026-10-31).
                     assertTrue(k.y() == under.y() + 1 || k.y() == under.y() + 2, where + ": a hive on the ground or its bench");
                  } else {
                     assertEquals(k.y() - 1, under.y(), where + " stands on the ground");
                  }
               }
            }
         }

         assertTrue(sown > 500, climate + ": " + sown + " blocks of crops");
         // Only a hot settlement's fields are watered (the others need none).
         assertTrue(climate == Style.Climate.HOT ? holes > 10 : holes == 0, climate + ": " + holes + " watering holes");
         // (Sugar cane by the holes where it is hot only: the cane fields of 0y.45 are out of the Core release since
         // 2026-11-12, docs/backup/cash-crops-2026-11-12/.)
         assertTrue(climate == Style.Climate.HOT ? cane > 10 : cane == 0, climate + ": " + cane + " blocks of sugar cane");
         assertTrue(grown.get(climate).containsAll(kinds), climate + " grows " + kinds);
         assertTrue(kinds.size() >= 2, climate + " grows " + kinds);
      }
   }

   /** Whether a field's water is its strip's irrigation ditch (FarmlandDress since 2026-11-16), not a watering hole. */
   private static boolean ditch(BuildPlan build, int x, int z) {
      for (com.settlements2.core.city.CityPlan.Plot p : build.plan.plots()) {
         if ("field".equals(p.use()) && p.outline() != null && Shapes.inside(p.outline(), x + 0.5, z + 0.5)) {
            FarmlandDress.Cell c = FarmlandDress.cell(FarmlandDress.frame(p.outline()), x + 0.5, z + 0.5);
            return c == FarmlandDress.Cell.DITCH || c == FarmlandDress.Cell.BRIDGE;
         }
      }

      return false;
   }
}
