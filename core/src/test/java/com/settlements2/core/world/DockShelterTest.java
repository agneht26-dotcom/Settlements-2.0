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
 * The procedural docks' junction shelter and pile ladders (the user's 1h.25, 36th list: "procedural docks should have a
 * roofed area for the joints/junctions, and a stair on some of the log pillars"; picks of 2026-11-18, the gabled roof over
 * the walk, and "ladders on pillars so players can climb it up to reach the dock platform from the water";
 * ChunkLayout.dockShelter, dockLadder): a jetty with a head has a roof over its walk where it meets the head, the walk
 * under it clear two high; ladders climb some piles from the bed to the deck, the rail open above them.
 */
class DockShelterTest {
   @Test
   void junctionsRoofedAndPilesLaddered() {
      int shelters = 0;
      int ladders = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.LAKESIDE})
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed : new int[]{3, 5, 7}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (WallLayout.Dock d : build.walls.docks) {
               if (d.river() > 0 || build.walls.finger != null && build.walls.docks.indexOf(d) == build.walls.finger.dock()) {
                  continue;
               }

               Map<Long, ChunkWork.Block> at = new HashMap<>();
               double ex = d.x() + d.ox() * d.length();
               double ez = d.z() + d.oz() * d.length();
               for (int cx = Math.floorDiv((int)Math.min(d.x(), ex) - 6, 16); cx <= Math.floorDiv((int)Math.max(d.x(), ex) + 6, 16); cx++) {
                  for (int cz = Math.floorDiv((int)Math.min(d.z(), ez) - 6, 16); cz <= Math.floorDiv((int)Math.max(d.z(), ez) + 6, 16); cz++) {
                     for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                        at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                     }
                  }
               }

               // The shelter: two rows before the head, a roof block over the walk's middle and the walk clear under it.
               int deep = d.main() ? ChunkLayout.MAIN_HEAD_DEEP : ChunkLayout.HEAD_DEEP;
               int headFrom = d.length() - deep;
               boolean big = tier != Tier.VILLAGE;
               boolean head = (big || d.main()) && d.length() - d.start() >= deep + 2;
               if (head && headFrom - ChunkLayout.SHELTER_BACK > d.start() + 1) {
                  double s = headFrom - 2 + 0.5;
                  int x = (int)Math.floor(d.x() + d.ox() * s);
                  int z = (int)Math.floor(d.z() + d.oz() * s);
                  int deck = ChunkLayout.jettyDeck(d, s);
                  boolean roofed = false;
                  for (int y = deck + 3; y <= deck + 8; y++) {
                     ChunkWork.Block k = at.get(GateStepTest.key(x, y, z));
                     roofed |= k != null && (k.material() == Material.DOCK || k.material() == Material.STAIR_WOOD);
                  }
                  boolean clear = at.get(GateStepTest.key(x, deck + 1, z)) == null && at.get(GateStepTest.key(x, deck + 2, z)) == null;
                  assertTrue(roofed, "a roof over the junction of " + d);
                  assertTrue(clear, "the walk under the shelter clear at " + x + " " + z + ": " + at.get(GateStepTest.key(x, deck + 1, z)));
                  shelters++;
               }

               // The ladders: from the bed to the deck beside each chosen pile over the water, no rail over the pile.
               if (Math.abs(d.ox()) < 0.99 && Math.abs(d.oz()) < 0.99) {
                  continue;
               }

               // (One up the pile at the middle of the seaward end.)
               {
                  double s = d.length() + 0.5;
                  int x = (int)Math.floor(d.x() + d.ox() * s);
                  int z = (int)Math.floor(d.z() + d.oz() * s);
                  if (real.water(x, z)) {
                     int deck = ChunkLayout.jettyDeck(d, d.length() - 0.5);
                     ChunkWork.Block top = at.get(GateStepTest.key(x, deck, z));
                     ChunkWork.Block pile = at.get(GateStepTest.key(x - (int)Math.round(d.ox()), deck - 1, z - (int)Math.round(d.oz())));
                     // (On its pile, or on the ground where the end stands on a bank.)
                     boolean held = pile != null && pile.material() == Material.DOCK_POST
                        || real.ground(x - (int)Math.round(d.ox()), z - (int)Math.round(d.oz())) >= deck - 1;
                     assertTrue(top != null && top.material() == Material.LADDER && held,
                        "a ladder up the end's pile at " + x + " " + z + " of " + d + ": " + top + " / " + pile);
                     ladders++;
                  }
               }

               for (int a = d.start(); a < d.length(); a++) {
                  for (boolean plus : new boolean[]{false, true}) {
                     if (!ChunkLayout.dockLadder(d, a, plus, ChunkLayout.ladderBefore(d, head))) {
                        continue;
                     }

                     double sign = plus ? 1.0 : -1.0;
                     double cx = d.x() + d.ox() * (a + 0.5) + sign * -d.oz() * (d.half() + 0.5);
                     double cz = d.z() + d.oz() * (a + 0.5) + sign * d.ox() * (d.half() + 0.5);
                     int x = (int)Math.floor(cx);
                     int z = (int)Math.floor(cz);
                     if (!real.water(x, z)) {
                        continue;
                     }

                     int deck = ChunkLayout.jettyDeck(d, a + 0.5);
                     ChunkWork.Block top = at.get(GateStepTest.key(x, deck, z));
                     ChunkWork.Block low = at.get(GateStepTest.key(x, real.ground(x, z) + 1, z));
                     assertTrue(top != null && top.material() == Material.LADDER && low != null && low.material() == Material.LADDER,
                        "a ladder from the bed to the deck at " + x + " " + z + " (row " + a + ") of " + d + ": " + top + " / " + low);
                     int px = (int)Math.floor(cx - sign * -d.oz());
                     int pz = (int)Math.floor(cz - sign * d.ox());
                     ChunkWork.Block rail = at.get(GateStepTest.key(px, deck + 1, pz));
                     assertTrue(rail == null || rail.material() != Material.TIMBER_RAIL, "the rail open over the ladder's pile at " + px + " " + pz);
                     ladders++;
                  }
               }
            }
         }
      }

      System.out.println("DockShelterTest: " + shelters + " junction shelters, " + ladders + " pile ladders");
      assertTrue(shelters > 0, "no dock with a head and a shelter");
      assertTrue(ladders > 0, "no pile ladders");
   }
}
