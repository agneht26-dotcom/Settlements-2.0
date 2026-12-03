/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The user's 1j.20 (2026-11-14): "the dock should generate just 1 block above the water surface, there should be a ramp or
 * stair from the gates to the now low sitting dock": along each jetty's middle the plank never steps more than a block a
 * row, never goes up, and ends at the dock's own deck (one over the water).
 */
class DockLowDeckTest {
   @Test
   void jettyDeckIsOneOverTheWater() {
      int docks = 0;
      int low = 0;
      int boats = 0;
      java.util.List<String> wrong = new java.util.ArrayList<>();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.LAKESIDE}) {
         for (int seed : new int[]{3, 5, 7}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            Map<Long, ChunkWork> work = new HashMap<>();
            for (int di = 0; di < build.walls.docks.size(); di++) {
               WallLayout.Dock d = build.walls.docks.get(di);
               if (build.walls.finger != null && build.walls.finger.dock() == di) {
                  continue;
               }

               docks++;
               int last = Integer.MIN_VALUE;
               int lastWater = Integer.MIN_VALUE;
               for (int along = d.face(); along < d.length(); along++) {
                  int x = (int)Math.floor(d.x() + d.ox() * (along + 0.5));
                  int z = (int)Math.floor(d.z() + d.oz() * (along + 0.5));
                  int cx = Math.floorDiv(x, 16);
                  int cz = Math.floorDiv(z, 16);
                  ChunkWork w = work.computeIfAbsent(((long)cx << 32) ^ (cz & 0xFFFFFFFFL), k -> build.chunk(cx, cz, real));
                  int y = Integer.MIN_VALUE;
                  if (real.water(x, z)) {
                     // (The deck is the lowest plank: the junction shelter's ridge is planks too, 1h.25.)
                     for (ChunkWork.Block b : w.blocks) {
                        if (b.x() == x && b.z() == z && b.material() == Material.DOCK) {
                           y = y == Integer.MIN_VALUE ? b.y() : Math.min(y, b.y());
                        }
                     }

                     lastWater = y == Integer.MIN_VALUE ? lastWater : y;
                  } else {
                     for (ChunkWork.Column c : w.columns) {
                        y = c.x() == x && c.z() == z ? c.y() : y;
                     }
                  }

                  if (y == Integer.MIN_VALUE) {
                     continue;
                  }

                  if (last != Integer.MIN_VALUE && (y > last || y < last - 1)) {
                     wrong.add("dock " + kind + " " + seed + " at " + x + " " + z + ": " + last + " to " + y);
                  }

                  last = y;
               }

               // The dock's boats (1j.19): on the water's surface block (the deck's height less one), never in a decked column.
               double ex = d.x() + d.ox() * d.length();
               double ez = d.z() + d.oz() * d.length();
               for (int cx = Math.floorDiv((int)Math.min(d.x(), ex) - 6, 16); cx <= Math.floorDiv((int)Math.max(d.x(), ex) + 6, 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.min(d.z(), ez) - 6, 16); cz <= Math.floorDiv((int)Math.max(d.z(), ez) + 6, 16); cz++) {
                     int fcx = cx;
                     int fcz = cz;
                     ChunkWork w = work.computeIfAbsent(((long)cx << 32) ^ (cz & 0xFFFFFFFFL), k -> build.chunk(fcx, fcz, real));
                     for (ChunkWork.Thing t : w.things) {
                        if (t.kind() != ChunkWork.Thing.BOAT) {
                           continue;
                        }

                        boats++;
                        boolean decked = w.blocks.stream().anyMatch(b -> b.x() == t.x() && b.z() == t.z() && b.material() == Material.DOCK);
                        assertTrue(!decked, kind + " " + seed + ": a boat at " + t.x() + " " + t.y() + " " + t.z() + " in a decked column " + w.blocks.stream().filter(b -> b.x() == t.x() && b.z() == t.z()).map(b -> b.material() + "@" + b.y()).toList() + ", docks " + build.walls.docks);
                        assertTrue(real.water(t.x(), t.z()), kind + " " + seed + ": a boat off the water at " + t.x() + " " + t.z());
                        assertTrue(build.walls.docks.stream().anyMatch(o -> o.deck() - 1 == t.y()), "boat height " + t.y() + " is no dock's water surface");
                     }
                  }
               }

               // A lake's or the sea's jetty reaches out far enough to step down to the water's plank (1j.20; a falling bank
               // made its water a river a block wide and cut it short).
               assertTrue(d.river() > 0 || d.floor() - d.deck() <= d.length() - d.face() - 2, kind + " " + seed + ": a jetty too short to reach the water's plank: " + d);
               if (d.floor() - d.deck() <= d.length() - d.face() - 2) {
                  low++;
                  assertTrue(lastWater == Integer.MIN_VALUE || lastWater == d.deck(), kind + " " + seed + ": jetty end at " + lastWater + ", deck " + d.deck());
               }
            }
         }
      }

      System.out.println("DockLowDeckTest: " + docks + " jetties, " + low + " ending on the low deck, " + boats + " boats on the water");
      assertTrue(wrong.isEmpty(), wrong.toString());
      assertTrue(docks > 0);
   }
}
