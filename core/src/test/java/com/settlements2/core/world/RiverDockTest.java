/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.23 ("current state of docks, they still suck, i dont see propper connected fences, i dont see any
 * boats nearby, and i dont see any barrels or chests") and 1g.3 (boats, the user's pick "at the docks"): the docks of
 * towns and cities on rivers, seeds 1 to 4, built; their boats, chests and barrels, and the fence blocks along their
 * edges that join no other fence or post side to side but one at a corner only (a broken fence line).
 * `core/build/river-docks.txt`.
 */
class RiverDockTest {
   @Test
   void docksHaveBoatsCargoAndWholeFences() throws Exception {
      int docks = 0;
      int boats = 0;
      int chests = 0;
      int barrels = 0;
      int rails = 0;
      int cornerOnly = 0;
      int landings = 0;
      int wideRiver = 0;
      int boatsOnDeck = 0;
      StringBuilder report = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = CastleTemplateTest.real(terrain);
            Set<Long> chunks = new HashSet<>();
            for (WallLayout.Dock d : build.walls.docks) {
               docks++;
               // (1g.24: the jetty out past the quay where the river is wide enough.)
               int deep = Math.max(2, Math.min(WallLayout.QUAY_DEEP, d.river() / 3));
               if (d.river() >= 24) {
                  wideRiver++;
                  landings += d.length() - d.start() > deep ? 1 : 0;
               }

               for (int dx = -24; dx <= 24; dx += 8) {
                  for (int dz = -24; dz <= 24; dz += 8) {
                     chunks.add(key(Math.floorDiv((int)Math.floor(d.x()) + dx, 16), Math.floorDiv((int)Math.floor(d.z()) + dz, 16)));
                  }
               }
            }

            Set<Long> fence = new HashSet<>();
            Set<Long> solid = new HashSet<>();
            Set<Long> planks = new HashSet<>();
            Set<Long> chestAt = new HashSet<>();
            Set<Long> barrelAt = new HashSet<>();
            Set<Long> boatAt = new HashSet<>();
            for (long c : chunks) {
               ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
               for (ChunkWork.Thing t : work.things) {
                  if (t.kind() == ChunkWork.Thing.BOAT) {
                     boats++;
                     boatAt.add(key3(t.x(), t.y(), t.z()));
                  }
               }

               for (ChunkWork.Block b : work.blocks) {
                  if (b.material() == Material.DOCK) {
                     planks.add(key3(b.x(), b.y(), b.z()));
                  } else if (b.material() == Material.CHEST) {
                     chestAt.add(key3(b.x(), b.y() - 1, b.z()));
                  } else if (b.material() == Material.BARREL) {
                     barrelAt.add(key3(b.x(), b.y() - 1, b.z()));
                  }

                  if (b.material() == Material.TIMBER_RAIL) {
                     fence.add(key3(b.x(), b.y(), b.z()));
                  } else if (b.material() != Material.WATER) {
                     solid.add(key3(b.x(), b.y(), b.z()));
                  }
               }
            }

            boatsOnDeck += (int)boatAt.stream().filter(planks::contains).count();
            for (long f : boatAt) {
               if (planks.contains(f) && report.length() < 3000) {
                  int x = (int)(f >> 38);
                  x = x >= (1 << 25) ? x - (1 << 26) : x;
                  int z = (int)((f >> 12) & 0x3ffffff);
                  z = z >= (1 << 25) ? z - (1 << 26) : z;
                  int y = (int)(f & 0xfff);
                  report.append(String.format("  %s %d boat on a deck at %d %d %d%n", tier.id, seed, x, y, z));
                  for (int qz = z - 3; qz <= z + 3; qz++) {
                     report.append("     ");
                     for (int qx = x - 3; qx <= x + 3; qx++) {
                        report.append(qx == x && qz == z ? 'B' : boatAt.contains(key3(qx, y, qz)) ? 'b' : fence.contains(key3(qx, y + 1, qz)) ? 'F' : planks.contains(key3(qx, y, qz)) ? '=' : real.water(qx, qz) ? '~' : '.');
                     }

                     report.append(System.lineSeparator());
                  }
               }
            }
            // (Chests and barrels on the docks' planks only.)
            chests += (int)chestAt.stream().filter(planks::contains).count();
            barrels += (int)barrelAt.stream().filter(planks::contains).count();
            // (A fence block joined to nothing side to side, with another fence across a corner.)
            for (long f : fence) {
               int x = (int)(f >> 38);
               x = x >= (1 << 25) ? x - (1 << 26) : x;
               int z = (int)((f >> 12) & 0x3ffffff);
               z = z >= (1 << 25) ? z - (1 << 26) : z;
               int y = (int)(f & 0xfff);
               if (!planks.contains(key3(x, y - 1, z))) {
                  continue; // (a fence on land: a garden's, a paddock's)
               }

               rails++;
               boolean side = false;
               for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  long k = key3(x + w[0], y, z + w[1]);
                  side |= fence.contains(k) || solid.contains(k);
               }

               boolean corner = false;
               for (int[] w : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                  corner |= fence.contains(key3(x + w[0], y, z + w[1]));
               }

               if (!side && corner) {
                  cornerOnly++;
                  if (report.length() < 1500) {
                     report.append(String.format("  %s %d fence at %d %d %d joined at a corner only%n", tier.id, seed, x, y, z));
                     for (WallLayout.Dock d : build.walls.docks) {
                        if (Math.abs(d.x() - x) < 40 && Math.abs(d.z() - z) < 40) {
                           for (int[] w : new int[][]{{0, 0}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                              double rx = x + w[0] + 0.5 - d.x();
                              double rz = z + w[1] + 0.5 - d.z();
                              report.append(String.format("     dock o %.0f,%.0f half %.1f start %d len %d river %d: %+d%+d along %.1f across %.1f%n", d.ox(), d.oz(), d.half(), d.start(), d.length(), d.river(), w[0], w[1], rx * d.ox() + rz * d.oz(), -rx * d.oz() + rz * d.ox()));
                           }
                        }
                     }
                     for (int qz = z - 3; qz <= z + 3; qz++) {
                        report.append("     ");
                        for (int qx = x - 3; qx <= x + 3; qx++) {
                           long k = key3(qx, y, qz);
                           long u = key3(qx, y - 1, qz);
                           report.append(qx == x && qz == z ? '@' : fence.contains(k) ? 'F' : solid.contains(k) ? 'S' : planks.contains(u) ? '=' : solid.contains(u) ? '-' : real.water(qx, qz) ? '~' : '.');
                        }

                        report.append(System.lineSeparator());
                     }
                  }
               }
            }
         }
      }

      report.insert(0, String.format("%d docks: %d boats (%d on a deck), %d chests, %d barrels; %d dock fence blocks, %d joined at a corner only; %d of %d jetties on"
         + " rivers 24+ wide reach past the quay%n", docks, boats, boatsOnDeck, chests, barrels, rails, cornerOnly, landings, wideRiver));
      java.nio.file.Files.writeString(java.nio.file.Path.of("build", "river-docks.txt"), report);
      System.out.print(report);
      assertTrue(docks > 0 && boats >= docks && boatsOnDeck == 0 && chests > 0 && cornerOnly == 0 && landings == wideRiver, report.toString());
   }

   private static long key(int x, int z) {
      return ((long)x << 32) | (z & 0xffffffffL);
   }

   private static long key3(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }
}
