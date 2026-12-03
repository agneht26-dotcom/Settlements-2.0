/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Dock houses on Free TerraForged's shallow shelf (1m.45, the user's list of 2026-11-20: "dockhouses are not generating";
 * their pick of 2026-11-20, "Boats in shallow slips"): the sea a block deep for about 20 blocks out from the shore, a block
 * deeper every 18 or so (DockShelfProbe.shelf), no slip by the shore deep enough for a ship. The main docks get their
 * finger quay all the same, their shallow slips rowing boats (each in its chunk's work), and the tier's ships still lie
 * somewhere: in a slip deep enough, else anchored out where the water is deep.
 */
class DockShelfTest {
   private static RealGround real(TerrainSource terrain) {
      return new RealGround() {
         public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
         public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
      };
   }

   @Test
   void shelfDocksGetQuaysAndBoats() {
      int mains = 0;
      int quays = 0;
      int boats = 0;
      int kinds = 0;
      int ships = 0;
      List<String> missing = new ArrayList<>();
      // (Four of DockShelfProbe's twelve: before, only the market town's quay fitted; the capital's galleon was missing.)
      int[][] picks = {{0, 1}, {1, 2}, {2, 1}, {3, 2}};
      Tier[] tiers = {Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL};
      boolean galleon = false;
      for (int[] pick : picks) {
         Tier tier = tiers[pick[0]];
         {
            int seed = pick[1];
            SyntheticTerrain coast = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 1000.0);
            TerrainSource land = DockShelfProbe.shelf(coast, 18.0);
            var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            WallLayout walls = build.walls;
            mains += walls.docks.stream().anyMatch(WallLayout.Dock::main) ? 1 : 0;
            String run = tier + " seed " + seed;
            kinds += Ships.kinds(settled.blocks().tier()).size();
            RealGround real = real(land);
            for (Ships.Ship s : build.ships) {
               if (!Ships.SLOOP.equals(s.kind()) && !Ships.BRIGANTINE.equals(s.kind()) && !Ships.GALLEON.equals(s.kind())) {
                  continue;
               }

               ships++;
               galleon |= Ships.GALLEON.equals(s.kind());
               if (!Ships.GALLEON.equals(s.kind())) {
                  continue;
               }

               // (Each chunk the anchored galleon meets built with its part: ShipChunksTest's check.)
               for (int cx = Math.floorDiv(s.x(), 16); cx <= Math.floorDiv(s.x() + s.w() - 1, 16); cx++) {
                  for (int cz = Math.floorDiv(s.z(), 16); cz <= Math.floorDiv(s.z() + s.d() - 1, 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     if (work.isEmpty() || work.templates.stream().noneMatch(t -> t.prebuilt() && t.x() == s.x() && t.z() == s.z())) {
                        missing.add(run + " " + s.kind() + " chunk " + cx + "," + cz);
                     }
                  }
               }
            }

            if (walls.finger == null) {
               System.out.println("shelf " + run + ": no quay");
               continue;
            }

            quays++;
            WallLayout.Dock d = walls.docks.get(walls.finger.dock());
            List<int[]> laid = ChunkLayout.slipBoats(walls.finger, d, walls, build.ships);
            RealGround ground = real(land);
            int here = 0;
            for (int[] b : laid) {
               ChunkWork work = build.chunk(Math.floorDiv(b[0], 16), Math.floorDiv(b[1], 16), ground);
               boolean got = work.things.stream().anyMatch(t -> t.kind() == ChunkWork.Thing.BOAT && t.x() == b[0] && t.z() == b[1]);
               here += got ? 1 : 0;
               if (!got && ground.water(b[0], b[1])) {
                  missing.add(run + " boat " + b[0] + "," + b[1]);
               }
            }

            boats += here;
            for (DockWings.Wing w : walls.finger.wings()) {
               System.out.println("   wing " + w.side() + " slanted " + w.slanted() + " cols " + w.quay().size() + " kept " + ChunkLayout.wingColumns(walls, d, w) + " slips "
                  + w.slips().stream().map(q -> q.lo() + ".." + q.hi() + (q.ok() ? " ship" : "") + (q.boat() ? " boat" : "")).toList() + " slants "
                  + w.slantSlips().stream().map(q -> q.ok() ? "ok" : "no").toList());
            }
            System.out.println("shelf " + run + ": quay pushed " + walls.finger.push() + ", " + laid.size() + " slip boats (" + here + " built), ships "
               + build.ships.stream().map(Ships.Ship::kind).toList());
         }
      }

      System.out.println("SHELF: " + quays + " quays at " + mains + " towns with a main dock, " + boats + " slip boats, " + ships + " ships of " + kinds);
      assertTrue(mains > 0, "main docks were planned");
      assertTrue(quays == mains, "a finger quay at every main dock on the shelf: " + quays + " of " + mains);
      assertTrue(boats > 0, "rowing boats in the shallow slips");
      // (The ships anchor out where the water is deep: 20 of 30 before, every capital's galleon missing.)
      assertTrue(ships * 10 >= kinds * 8, "the tiers' ships on the shelf: " + ships + " of " + kinds);
      assertTrue(galleon, "the capital's galleon anchored out");
      assertTrue(missing.isEmpty(), "slip boats or ships' parts left out of their chunks' work: " + missing);
   }
}
