/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.32 (the user's screenshot "current state of pirate dock things", "look and improve the pirate
 * docks"): pirate coves on coasts and islands, seeds 1 to 4, built. Their pier and boardwalk fences join side to side
 * (none meets another only at a corner), the pier can be walked from its end to the shore (its crook blocked it), and
 * boats lie moored by them. `core/build/pirate-docks.txt`.
 */
class PirateDockTest {
   @Test
   void pierWalkableFencesJoined() throws Exception {
      int coves = 0;
      int piers = 0;
      int walkable = 0;
      int boats = 0;
      int rails = 0;
      int cornerOnly = 0;
      int cargo = 0;
      StringBuilder report = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.ISLAND}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.COVE, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            coves++;
            CityPlan.Plot pier = null;
            Set<Long> chunks = new HashSet<>();
            for (CityPlan.Plot p : build.plan.plots()) {
               if (!"camp".equals(p.ward()) || p.footprint() == null || !"pier".equals(p.use()) && !"walk".equals(p.use())) {
                  continue;
               }

               pier = "pier".equals(p.use()) ? p : pier;
               double[] box = Shapes.box(p.footprint());
               for (int cx = Math.floorDiv((int)box[0] - 2, 16); cx <= Math.floorDiv((int)box[2] + 2, 16); cx++) {
                  for (int cz = Math.floorDiv((int)box[1] - 2, 16); cz <= Math.floorDiv((int)box[3] + 2, 16); cz++) {
                     chunks.add(((long)cx << 32) | (cz & 0xffffffffL));
                  }
               }
            }

            Set<Long> planks = new HashSet<>();
            Set<Long> fence = new HashSet<>();
            Set<Long> solid = new HashSet<>();
            for (long c : chunks) {
               ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
               for (ChunkWork.Thing t : work.things) {
                  boats += t.kind() == ChunkWork.Thing.BOAT ? 1 : 0;
               }

               for (ChunkWork.Block b : work.blocks) {
                  long k = key3(b.x(), b.y(), b.z());
                  if (b.material() == Material.DOCK) {
                     planks.add(k);
                  } else if (b.material() == Material.TIMBER_RAIL) {
                     fence.add(k);
                  } else if (b.material() != Material.WATER && b.material() != Material.AIR) {
                     solid.add(k);
                  }
               }
            }

            for (long k : solid) {
               cargo += planks.contains(k - 1) ? 1 : 0;
            }

            for (long f : fence) {
               int[] p = unkey(f);
               if (!planks.contains(key3(p[0], p[1] - 1, p[2]))) {
                  continue;
               }

               rails++;
               boolean side = false;
               for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  long k = key3(p[0] + w[0], p[1], p[2] + w[1]);
                  side |= fence.contains(k) || solid.contains(k);
               }

               boolean corner = false;
               for (int[] w : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                  corner |= fence.contains(key3(p[0] + w[0], p[1], p[2] + w[1]));
               }

               if (!side && corner) {
                  cornerOnly++;
                  if (report.length() < 1500) {
                     report.append(String.format("  %s %d fence at %d %d %d joined at a corner only%n", kind, seed, p[0], p[1], p[2]));
                  }
               }
            }

            if (pier == null) {
               report.append(String.format("  %s %d: no pier%n", kind, seed));
               continue;
            }

            // (Walk the deck from the pier's end, block to block where nothing stands on the planks, to dry land.)
            piers++;
            int deck = pier.storeys();
            int half = com.settlements2.core.city.CampPlanner.PIER_LONG / 2;
            int[] from = Camps.pierBlock(pier, com.settlements2.core.city.CampPlanner.PIER_LONG - half - 2, 1);
            int[] shore = Camps.pierBlock(pier, -half, 0);
            int[] next = Camps.pierBlock(pier, -half + 1, 0);
            int lx = shore[0] - next[0];
            int lz = shore[1] - next[1];
            ArrayDeque<int[]> open = new ArrayDeque<>();
            Set<Long> seen = new HashSet<>();
            open.add(from);
            seen.add(key3(from[0], deck, from[1]));
            boolean ashore = false;
            while (!open.isEmpty() && !ashore) {
               int[] q = open.poll();
               for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  int x = q[0] + w[0];
                  int z = q[1] + w[1];
                  long head = key3(x, deck + 1, z);
                  if (fence.contains(head) || solid.contains(head)) {
                     continue;
                  }

                  // (Ashore: onto dry land, or off the decks into the shallows landward.)
                  if (!planks.contains(key3(x, deck, z)) && (!real.water(x, z) || w[0] == lx && w[1] == lz)) {
                     ashore = true;
                     break;
                  }

                  if (planks.contains(key3(x, deck, z)) && seen.add(key3(x, deck, z))) {
                     open.add(new int[]{x, z});
                  }
               }
            }

            walkable += ashore ? 1 : 0;
            if (!ashore) {
               report.append(String.format("  %s %d: the pier from %d %d %d cannot be walked ashore%n", kind, seed, from[0], deck, from[1]));
               if (seed == 1) {
                  for (int z = from[1] - 12; z <= from[1] + 12; z++) {
                     report.append("     ");
                     for (int x = from[0] - 40; x <= from[0] + 4; x++) {
                        long h = key3(x, deck + 1, z);
                        report.append(x == from[0] && z == from[1] ? '@' : seen.contains(key3(x, deck, z)) ? 'o' : fence.contains(h) ? 'F'
                           : solid.contains(h) ? 'S' : planks.contains(key3(x, deck, z)) ? '=' : real.water(x, z) ? '~' : '.');
                     }

                     report.append(System.lineSeparator());
                  }
               }
            }
         }
      }

      report.insert(0, String.format("%d coves, %d piers, %d walkable ashore; %d boats; %d things on the decks; %d dock fence blocks, %d joined at a corner only%n",
         coves, piers, walkable, boats, cargo, rails, cornerOnly));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "pirate-docks.txt"), report);
      System.out.print(report);
      assertTrue(piers > 0 && walkable == piers && boats >= 2 * piers && cargo > 0 && cornerOnly == 0, report.toString());
   }

   private static long key3(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }

   private static int[] unkey(long f) {
      int x = (int)(f >> 38);
      x = x >= (1 << 25) ? x - (1 << 26) : x;
      int z = (int)((f >> 12) & 0x3ffffff);
      z = z >= (1 << 25) ? z - (1 << 26) : z;
      return new int[]{x, (int)(f & 0xfff), z};
   }
}
