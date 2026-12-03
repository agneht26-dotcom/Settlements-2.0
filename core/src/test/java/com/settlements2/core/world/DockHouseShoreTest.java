/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.46 (the user's screenshot "current state of docks (2)", 2026-11-14, and their answer "join the
 * wharf to the shore"; in the save the dock house's deck stood two under the bank beside it, a barrel and a slab the
 * only way up). The synthetic coasts' banks lie at the deck's height already, so each dock house here is sunk by SINK,
 * as in the save (its plans the test's own, on a map of 1001: PlanCache shares the others): the bank a block out of the
 * box (open, eased or street ground; lots, fields and walls are left) must then stand at most a block over the deck,
 * and the water a block out of the box beside land must be decked.
 */
class DockHouseShoreTest {
   /** How far the test sinks each dock house (the save's step was two). */
   private static final int SINK = 2;

   @Test
   void dockHousesStepOntoTheShore() {
      int houses = 0;
      int open = 0;
      int high = 0;
      int wet = 0;
      int decked = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1001.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               DockSlips.Place q = build.walls.finger;
               if (q == null) {
                  continue;
               }

               DockSlips.Place p = new DockSlips.Place(q.dock(), q.slips(), q.x(), q.y() - SINK, q.z(), q.turns(), q.w(), q.d(), q.river(), q.width(), q.reach(),
                  q.push(), q.first(), q.wings());

               houses++;
               RealGround flat = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               Set<Long> lots = new HashSet<>();
               Map<Long, Integer> y = new HashMap<>();
               Set<Long> docks = new HashSet<>();
               int deck = p.y() + 1;
               for (int cx = Math.floorDiv(p.x() - 2, 16); cx <= Math.floorDiv(p.x() + p.w() + 1, 16); cx++) {
                  for (int cz = Math.floorDiv(p.z() - 2, 16); cz <= Math.floorDiv(p.z() + p.d() + 1, 16); cz++) {
                     build.walls.finger = q;
                     for (ChunkWork.Column col : build.chunk(cx, cz, flat).columns) {
                        if (col.top() != Material.NATURAL && !col.top().snowFree()) {
                           lots.add(key(col.x(), col.z()));
                        }
                     }

                     build.walls.finger = p;
                     ChunkWork raised = build.chunk(cx, cz, flat);
                     for (ChunkWork.Column col : raised.columns) {
                        y.put(key(col.x(), col.z()), col.y());
                     }

                     for (ChunkWork.Block k : raised.blocks) {
                        if (k.y() == deck && k.material() == Material.DOCK) {
                           docks.add(key(k.x(), k.z()));
                        }
                     }
                  }
               }

               for (int x = p.x() - 1; x <= p.x() + p.w(); x++) {
                  for (int z = p.z() - 1; z <= p.z() + p.d(); z++) {
                     boolean ring = x == p.x() - 1 || x == p.x() + p.w() || z == p.z() - 1 || z == p.z() + p.d();
                     if (!ring || ChunkLayout.onWall(build.walls, x + 0.5, z + 0.5) || lots.contains(key(x, z))) {
                        continue;
                     }

                     if (flat.water(x, z)) {
                        if (!flat.water(x + 1, z) || !flat.water(x - 1, z) || !flat.water(x, z + 1) || !flat.water(x, z - 1)) {
                           wet++;
                           decked += docks.contains(key(x, z)) ? 1 : 0;
                        }

                        continue;
                     }

                     Integer top = y.get(key(x, z));
                     int h = top != null ? top : flat.ground(x, z);
                     open++;
                     high += h > deck + 1 ? 1 : 0;
                  }
               }
            }
         }
      }

      System.out.println("DockHouseShoreTest: " + houses + " dock houses, " + high + " of " + open + " bank blocks round them more than a step over the deck, "
         + decked + " of " + wet + " shore water blocks beside them decked");
      assertTrue(houses > 0 && open > 0, "no dock house with a bank");
      assertTrue(high == 0, high + " of " + open + " bank blocks round the dock houses more than a step over the deck");
      assertTrue(decked == wet, decked + " of " + wet + " shore water blocks beside the dock houses decked");
   }

   private static long key(int x, int z) {
      return (long)x << 32 ^ (z & 0xffffffffL);
   }
}
