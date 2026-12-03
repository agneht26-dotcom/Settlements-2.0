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
 * User, 2026-10-14: "dock gates are stil broken" (the door and leaf stepped down with the shore below the ground each
 * side, the dock ran off along the slanting wall with water between it and the gate). A water gate: square, its door
 * on its floor, level with the town inside it, the dock's deck straight out of it at the floor.
 */
class DockGateTest {
   private static long key(int x, int y, int z) {
      return ((long)x << 40) ^ ((long)(y & 0xFFFFF) << 20) ^ (z & 0xFFFFF);
   }

   private static String column(Map<Long, ChunkWork.Block> at, int x, int z) {
      StringBuilder b = new StringBuilder();
      for (int y = 58; y < 76; y++) {
         ChunkWork.Block k = at.get(key(x, y, z));
         if (k != null) {
            b.append(y).append(':').append(k.material()).append(' ');
         }
      }

      return b.toString();
   }

   @Test
   void waterGatesOpenLevelOntoTheirDocks() {
      int docks = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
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
               String what = kind + " " + tier + "/" + seed;
               for (WallLayout.Dock d : build.walls.docks) {
                  WallLayout.Gate gate = null;
                  for (WallLayout.Gate g : build.walls.gates) {
                     if (Math.hypot(g.x() - d.x(), g.z() - d.z()) < 1.0) {
                        gate = g;
                     }
                  }

                  assertTrue(gate != null, what + ": the dock at " + d.x() + ", " + d.z() + " starts at a gate");
                  int x0 = (int)Math.floor(d.x());
                  int z0 = (int)Math.floor(d.z());
                  Map<Long, ChunkWork.Block> at = new HashMap<>();
                  Map<Long, Integer> col = new HashMap<>();
                  for (int a = -1; a <= 1; a++) {
                     for (int b = -1; b <= 1; b++) {
                        ChunkWork w = build.chunk(Math.floorDiv(x0, 16) + a, Math.floorDiv(z0, 16) + b, real);
                        for (ChunkWork.Block k : w.blocks) {
                           at.put(key(k.x(), k.y(), k.z()), k);
                        }

                        for (ChunkWork.Column c : w.columns) {
                           col.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c.y());
                        }
                     }
                  }

                  int floor = gate.floor();
                  boolean door = false;
                  for (double s = -2.0; s <= 2.0; s += 1.0) {
                     for (double t = -1.0; t <= 1.0; t += 1.0) {
                        int x = (int)Math.floor(gate.x() + gate.dx() * t + d.ox() * s);
                        int z = (int)Math.floor(gate.z() + gate.dz() * t + d.oz() * s);
                        ChunkWork.Block k = at.get(key(x, floor + 1, z));
                        door |= k != null && k.material() == Material.DOOR_LOWER;
                     }
                  }

                  assertTrue(door, what + ": the water gate at " + gate.x() + ", " + gate.z() + " has a door on its floor " + floor);
                  // Out of the gate: the deck (or the shore's path) a block at most from the floor; in: the ground too.
                  for (int s : new int[]{-3, -4, 3, 4}) {
                     int x = (int)Math.floor(gate.x() + d.ox() * s);
                     int z = (int)Math.floor(gate.z() + d.oz() * s);
                     ChunkWork.Block deck = at.get(key(x, d.deck(), z));
                     Integer y = col.get(((long)x << 32) ^ (z & 0xffffffffL));
                     boolean level = deck != null && deck.material() == Material.DOCK && Math.abs(d.deck() - floor) <= 1 || y != null && Math.abs(y - floor) <= 1;
                     DockSlips.Place fp = build.walls.finger;
                     if (s > 0 && (fp == null || build.walls.docks.get(fp.dock()) != d)) {
                        // (Out of the gate the jetty steps down a block a row to its low deck, over the water too, a stair on
                        // each step: the 1j.20 ramp, ChunkLayout.jettyDeck.)
                        double along = (x + 0.5 - d.x()) * d.ox() + (z + 0.5 - d.z()) * d.oz();
                        int want = ChunkLayout.jettyDeck(d, along);
                        ChunkWork.Block plank = at.get(key(x, want, z));
                        level = plank != null && plank.material() == Material.DOCK || y != null && y == want;
                     }

                     if (fp != null && s > 0 && build.walls.docks.get(fp.dock()) == d) {
                        // (The finger quay's jetty steps down from the gate a block a row to its house's floor, a stair on
                        // each step: ChunkLayout.houseDeck.)
                        double along = (x + 0.5 - d.x()) * d.ox() + (z + 0.5 - d.z()) * d.oz();
                        int want = ChunkLayout.houseDeck(d, fp, along);
                        ChunkWork.Block plank = at.get(key(x, want, z));
                        level = plank != null && plank.material() == Material.DOCK || y != null && y == want;
                     }
                     assertTrue(level, what + ": " + (s < 0 ? "in" : "out") + " of the water gate at " + gate.x() + ", " + gate.z() + ", " + Math.abs(s)
                        + " blocks: ground " + y + ", deck " + (deck == null ? "none" : d.deck()) + ", floor " + floor + ", face " + d.face() + ", start " + d.start()
                        + ", blocks " + column(at, x, z) + ", moat " + build.walls.moat);
                  }

                  docks++;
               }
            }
         }
      }

      System.out.println("DockGateTest: " + docks + " docks");
      assertTrue(docks >= 4, docks + " docks");
   }
}
