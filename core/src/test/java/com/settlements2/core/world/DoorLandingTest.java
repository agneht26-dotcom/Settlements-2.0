/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 0y.9 (the user, LIST-27: "there should be atleast 3 block ground near a structure door that is flat"): every ground
 * door's three blocks straight out stand level with its floor (the pick "3x3 at each door": ChunkLayout.landingAt).
 * Measures how many do (and how far off the others are).
 */
class DoorLandingTest {
   static final int LANDING = 3;

   @Test
   void landingsBeforeDoors() {
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.VILLAGE, Tier.CITY}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS}) {
            int[] r = measure(tier, kind, 3);
            System.out.println("DoorLandingTest " + tier + " " + kind + ": " + r[0] + " ground doors, " + r[1] + " with " + LANDING + " level blocks out, "
               + r[2] + " off by 1, " + r[3] + " off by more");
            // (Measured 2026-11-01 before the landings: 164 of 1040 doors in a city on hills opened onto a slope; after,
            // 31, the houses' street doors 13 of 457, where the street is more than LANDING_RISE off; with the terraced
            // streets and no landing edge over two, 2026-11-01: 20 of 458.)
            assertTrue(r[1] >= r[0] * 0.95, r[1] + " of " + r[0] + " doors with level ground out");
            assertTrue(r[5] >= r[4] * 0.95, r[5] + " of " + r[4] + " house street doors with a level landing");
         }
      }
   }

   /** {doors, level, off by one, off by more}. */
   static int[] measure(Tier tier, SyntheticTerrain.Kind kind, int seed) {
      SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
      var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
      Map<Long, Integer> ground = new HashMap<>();
      List<ChunkWork.Block> doors = new ArrayList<>();
      int[] b = build.bounds();
      for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
         for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
            ChunkWork work = build.chunk(cx, cz, real);
            for (ChunkWork.Column k : work.columns) {
               ground.put(DoorPaths.col(k.x(), k.z()), k.y());
            }

            for (ChunkWork.Block k : work.blocks) {
               if (k.material() == Material.DOOR_LOWER) {
                  doors.add(k);
               }
            }
         }
      }

      int[] r = new int[6];
      for (ChunkWork.Block d : doors) {
         int dx = d.facing() == 1 ? 1 : d.facing() == 3 ? -1 : 0;
         int dz = d.facing() == 2 ? 1 : d.facing() == 0 ? -1 : 0;
         int floor = d.y() - 1;
         // Which way is out: the side whose first block's ground is nearer the floor (prebuilt doors may face in).
         int best = Integer.MAX_VALUE;
         int out = 0;
         for (int sgn : new int[]{1, -1}) {
            Integer g = ground.get(DoorPaths.col(d.x() + dx * sgn, d.z() + dz * sgn));
            if (g != null && Math.abs(g - floor) < best) {
               best = Math.abs(g - floor);
               out = sgn;
            }
         }

         // (Only doors onto the ground: not balconies, walks or upper floors.)
         if (out == 0 || best > 2) {
            continue;
         }

         int worst = 0;
         boolean all = true;
         for (int s = 1; s <= LANDING; s++) {
            Integer g = ground.get(DoorPaths.col(d.x() + dx * out * s, d.z() + dz * out * s));
            if (g == null) {
               all = false;
               break;
            }

            worst = Math.max(worst, Math.abs(g - floor));
         }

         if (!all) {
            continue;
         }

         r[0]++;
         r[worst == 0 ? 1 : worst == 1 ? 2 : 3]++;
      }

      // Our houses' street doors themselves (the doors the houses are built with): their landings' blocks level with the floor.
      int houses = 0;
      int flat = 0;
      for (var e : build.landings.entrySet()) {
         int[] l = e.getValue();
         if (l.length == 0) {
            continue;
         }

         int worst = 0;
         boolean all = true;
         for (int s = 0; s < LANDING && all; s++) {
            Integer g = ground.get(DoorPaths.col(l[0] + l[2] * s, l[1] + l[3] * s));
            all = g != null;
            worst = g == null ? worst : Math.max(worst, Math.abs(g - l[4]));
         }

         if (all) {
            houses++;
            flat += worst == 0 ? 1 : 0;
         }
      }

      System.out.println("DoorLandingTest " + tier + " " + kind + ": our houses' street doors " + flat + " of " + houses + " level " + LANDING + " out");
      r[4] = houses;
      r[5] = flat;
      return r;
   }
}
