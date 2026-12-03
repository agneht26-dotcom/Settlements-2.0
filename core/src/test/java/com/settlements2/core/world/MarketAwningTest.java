/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The cloth awnings over the shop and house fronts round the market square (the user's Gemini pictures, 2026-11-16,
 * Houses.awning): towns and cities built; an awning is found by its fence posts (two high, wool straight over them: only
 * these awnings have them) and its cloth checked: each block laid once, two clear under it, no window beside it, no post
 * in line with a door (it would stand in the door's path), every block in its own chunk's work. Prints how many houses and
 * shops stand within 16 blocks of a square against how many have an awning.
 */
class MarketAwningTest {
   private static String key(int x, int y, int z) {
      return x + "," + y + "," + z;
   }

   private static boolean has(Map<String, List<ChunkWork.Block>> at, int x, int y, int z, Material m) {
      for (ChunkWork.Block k : at.getOrDefault(key(x, y, z), List.of())) {
         if (k.material() == m) {
            return true;
         }
      }

      return false;
   }

   @Test
   void awningsStandOverTheSquaresFronts() {
      Object[][] towns = {{Tier.TOWN, 1}, {Tier.TOWN, 4}, {Tier.CITY, 1}, {Tier.CITY, 2}, {Tier.CAPITAL, 1}};
      int awnings = 0;
      int withAwnings = 0;
      List<String> bad = new ArrayList<>();
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (Object[] t : towns) {
         Tier tier = (Tier)t[0];
         int seed = (Integer)t[1];
         String name = tier.id + " " + seed;
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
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
         int[] b = build.bounds();
         Map<String, List<ChunkWork.Block>> at = new HashMap<>();
         List<ChunkWork.Block> posts = new ArrayList<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               ChunkWork work = build.chunk(cx, cz, real);
               for (ChunkWork.Block k : work.blocks) {
                  assertTrue(Math.floorDiv(k.x(), 16) == cx && Math.floorDiv(k.z(), 16) == cz, name + ": a block in its own chunk");
                  at.computeIfAbsent(key(k.x(), k.y(), k.z()), q -> new ArrayList<>()).add(k);
                  if (k.material() == Material.TENT_POLE) {
                     posts.add(k);
                  }
               }
            }
         }

         Set<String> cloth = new HashSet<>();
         int ends = 0;
         for (ChunkWork.Block p : posts) {
            if (!has(at, p.x(), p.y() + 1, p.z(), Material.TENT_POLE) || !has(at, p.x(), p.y() + 2, p.z(), Material.TENT_CLOTH)
               || has(at, p.x(), p.y() - 1, p.z(), Material.TENT_POLE)) {
               continue;
            }

            ends++;
            // (No post in a door's way: no door straight out of it.)
            for (int[] d : dirs) {
               for (int k = 1; k <= 3; k++) {
                  if (has(at, p.x() + d[0] * k, p.y(), p.z() + d[1] * k, Material.DOOR_LOWER)) {
                     bad.add(name + ": a post in line with a door at " + p.x() + ", " + p.z());
                  }
               }
            }

            // The cloth round it, at the post's height + 2, within the awning's reach (2 out, 2 each side of the door).
            for (int dx = -5; dx <= 5; dx++) {
               for (int dz = -5; dz <= 5; dz++) {
                  if (Math.abs(dx) + Math.abs(dz) <= 6 && has(at, p.x() + dx, p.y() + 2, p.z() + dz, Material.TENT_CLOTH)) {
                     cloth.add(key(p.x() + dx, p.y() + 2, p.z() + dz));
                  }
               }
            }
         }

         for (String c : cloth) {
            String[] q = c.split(",");
            int x = Integer.parseInt(q[0]);
            int y = Integer.parseInt(q[1]);
            int z = Integer.parseInt(q[2]);
            // (One block each: no other block laid in the cloth's place.)
            if (at.get(c).size() != 1) {
               bad.add(name + ": " + at.get(c).size() + " blocks in the cloth's place at " + c + " " + at.get(c).stream().map(k -> k.material().name()).toList());
            }

            // (Two clear under it: air, a post, a lantern, a shutter standing against the wall; and the plinth's stairs along the
            // wall's foot, T-2, under the near row: a step the street runs past, not on.)
            for (int dy = 1; dy <= 2; dy++) {
               for (ChunkWork.Block u : at.getOrDefault(key(x, y - dy, z), List.of())) {
                  Material m = u.material();
                  if (m != Material.TENT_POLE && m != Material.LANTERN_HANGING && m != Material.SHUTTER && m != Material.WINDOW_SHUTTER
                     && !(m == Material.PLINTH && dy == 2)) {
                     bad.add(name + ": " + m + " under the cloth at " + x + ", " + (y - dy) + ", " + z);
                  }
               }
            }

            // (None beside a window in the wall: its block is a neighbour at the cloth's height.)
            for (int[] d : dirs) {
               if (has(at, x + d[0], y, z + d[1], Material.WINDOW)) {
                  bad.add(name + ": a window beside the cloth at " + c);
               }
            }
         }

         // Our houses and shops round a square (their middle within 16 blocks of its outline).
         int round = 0;
         for (int p = 0; p < build.plan.plots().size(); p++) {
            CityPlan.Plot plot = build.plan.plots().get(p);
            if (!Houses.builds(plot) || TradeBuildings.templated(build, p) || build.ground.terrace(p) == Integer.MIN_VALUE || plot.footprint() == null) {
               continue;
            }

            double[] c = Shapes.centre(plot.footprint());
            for (CityPlan.Plot m : build.plan.plots()) {
               if ("market".equals(m.landmark()) && !Shapes.inside(m.outline(), c[0], c[1]) && Shapes.edge(c[0], c[1], m.outline()) <= 16.0) {
                  round++;
                  break;
               }
            }
         }

         // (An awning has one or two end posts: the posts counted, so at least half as many awnings.)
         int mine = ends;
         System.out.println("MarketAwningTest: " + name + ": " + mine + " awning posts (" + cloth.size() + " cloth blocks) over " + round
            + " houses and shops within 16 blocks of a square");
         awnings += mine;
         withAwnings += mine > 0 ? 1 : 0;
      }

      System.out.println("MarketAwningTest: " + awnings + " awnings, " + withAwnings + " of " + towns.length + " towns have some");
      assertTrue(bad.isEmpty(), bad.toString());
      assertTrue(withAwnings >= towns.length - 1 && awnings > 0, "awnings over the squares' fronts: " + awnings);
   }
}
