/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * User, 2026-10-14 16:00: "there shouldnt be walls over a river in the first place, cos i want the river to be
 * completely navigable for the player and also for the ai". Over a river's water, in the three blocks a boat needs,
 * nothing of a wall or a tower (bridges and docks may stand there; so may a wall's span over the river, 0w.61, its piers
 * a bridge's with open arches between).
 */
class RiverWallTest {
   private static final Set<Material> WALLS = EnumSet.of(Material.WALL, Material.WALL_DARK, Material.WALL_MOSSY, Material.WALKWAY, Material.TIMBER,
      Material.TIMBER_POST, Material.PALISADE, Material.GATE_LEAF, Material.GATE_FRAME, Material.PORTCULLIS, Material.LADDER);

   @Test
   void riversRunOpenThroughTheWalls() {
      int riverBlocks = 0;
      StringBuilder bad = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 4}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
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

               @Override
               public boolean river(int x, int z) {
                  return terrain.water(x + 0.5, z + 0.5);
               }
            };
            int[] b = build.bounds();
            for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
               for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
                  for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                     if (!real.river(k.x(), k.z()) || span(build, k.x(), k.z())) {
                        continue;
                     }

                     int surface = (int)Math.floor(terrain.waterSurface(k.x() + 0.5, k.z() + 0.5));
                     if (k.y() < surface || k.y() > surface + 3) {
                        continue;
                     }

                     riverBlocks++;
                     if (WALLS.contains(k.material()) && !pileLadder(build, k) && bad.length() < 1500) {
                        bad.append(String.format("%n  %s/%d: %s at %d %d %d", tier, seed, k.material(), k.x(), k.y(), k.z()));
                     }
                  }
               }
            }
         }
      }

      System.out.println("RiverWallTest: " + riverBlocks + " blocks just over the rivers");
      assertTrue(bad.length() == 0, "walls over a river:" + bad);
   }

   /**
    * Whether a block is a ladder up one of a jetty's piles or its seaward end's (ChunkLayout.docks, the user's 1h.25 of
    * 2026-11-18): just outside the deck's edge, or just past its end, by one block.
    */
   static boolean pileLadder(BuildPlan build, ChunkWork.Block k) {
      if (k.material() != Material.LADDER) {
         return false;
      }

      for (WallLayout.Dock d : build.walls.docks) {
         double rx = k.x() + 0.5 - d.x();
         double rz = k.z() + 0.5 - d.z();
         double along = rx * d.ox() + rz * d.oz();
         double across = Math.abs(-rx * d.oz() + rz * d.ox());
         if (along >= 0.0 && along < d.length() + 1.5 && across <= d.half() + 1.5) {
            return true;
         }
      }

      return false;
   }

   /** Whether a column lies under one of the walls' spans over a river (WallLayout.Span). */
   static boolean span(BuildPlan build, int x, int z) {
      for (WallLayout.Span s : build.walls.spans) {
         double len = Math.max(1e-9, Math.hypot(s.bx() - s.ax(), s.bz() - s.az()));
         double rx = x + 0.5 - s.ax();
         double rz = z + 0.5 - s.az();
         double u = (rx * (s.bx() - s.ax()) + rz * (s.bz() - s.az())) / len;
         if (u >= -0.5 && u <= len + 0.5 && Math.abs(rx * s.ox() + rz * s.oz()) <= s.half()) {
            return true;
         }
      }

      return false;
   }
}
