/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Test;

/**
 * Ships by the docks (1a.5, Ships): towns and up by the sea or a lake get some; each hull's whole box over water as high
 * as its water line and as deep as its draft, clear of every dock and of the other ships, and in the chunks' templates.
 */
class ShipsTest {
   @Test
   void shipsByTheDocks() {
      int towns = 0;
      int ships = 0;
      StringBuilder seen = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.LAKESIDE, SyntheticTerrain.Kind.ISLAND}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, 1, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            towns++;
            ships += build.ships.size();
            seen.append(' ').append(tier.id).append('-').append(kind).append(": docks ").append(build.walls.docks.size()).append(" ships ").append(build.ships.size());
            assertTrue(build.ships.size() <= Ships.kinds(tier.id).size());
            for (Ships.Ship s : build.ships) {
               seen.append(" [").append(s.kind()).append(' ').append(s.x()).append(',').append(s.y()).append(',').append(s.z()).append(" t").append(s.turns()).append(']');
               Prebuilt.Entry e = Prebuilt.of(s.kind(), Style.Climate.TEMPERATE).get(0);
               for (int x = s.x(); x < s.x() + s.w(); x++) {
                  for (int z = s.z(); z < s.z() + s.d(); z++) {
                     double w = settled.land().waterSurface(x + 0.5, z + 0.5);
                     assertTrue(!Double.isNaN(w) && (int)Math.round(w) == s.y() + e.ground(), "water line at " + x + "," + z);
                     assertTrue(settled.land().waterDepth(x + 0.5, z + 0.5) >= e.ground(), "deep enough at " + x + "," + z);
                  }
               }
               for (Ships.Ship o : build.ships) {
                  assertTrue(o == s || s.x() + s.w() <= o.x() || o.x() + o.w() <= s.x() || s.z() + s.d() <= o.z() || o.z() + o.d() <= s.z(), "ships overlap");
               }
               // (In the chunk under its middle as a template, the town's.)
               int mx = s.x() + s.w() / 2;
               int mz = s.z() + s.d() / 2;
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               ChunkWork work = build.chunk(Math.floorDiv(mx, 16), Math.floorDiv(mz, 16), real);
               assertTrue(work.templates.stream().anyMatch(t -> t.prebuilt() && t.id().contains(Ships.TOWN) && t.x() == s.x() && t.z() == s.z()), "template in its chunk");
            }
         }
      }

      System.out.println("ShipsTest" + seen);
      assertTrue(ships >= towns / 3, ships + " ships in " + towns + " towns:" + seen);
   }

   @Test
   void villageBoats() {
      int docks = 0;
      int boats = 0;
      StringBuilder seen = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.HAMLET, Tier.VILLAGE}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.LAKESIDE, SyntheticTerrain.Kind.RIVER}) {
            for (int seed = 1; seed <= 2; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               assertTrue(build.ships.isEmpty(), "no ships by a " + tier.id);
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               java.util.Set<Long> chunks = new java.util.HashSet<>();
               for (WallLayout.Dock d : build.walls.docks) {
                  docks++;
                  int ex = (int)Math.floor(d.x() + d.ox() * d.length());
                  int ez = (int)Math.floor(d.z() + d.oz() * d.length());
                  for (int dx = -1; dx <= 1; dx++) {
                     for (int dz = -1; dz <= 1; dz++) {
                        chunks.add(((long)(Math.floorDiv(ex, 16) + dx) << 32) ^ ((Math.floorDiv(ez, 16) + dz) & 0xffffffffL));
                     }
                  }
               }
               int here = 0;
               for (long c : chunks) {
                  ChunkWork work = build.chunk((int)(c >> 32), (int)c, real);
                  for (ChunkWork.Thing t : work.things) {
                     if (t.kind() == ChunkWork.Thing.BOAT) {
                        here++;
                        assertTrue(terrain.water(t.x() + 0.5, t.z() + 0.5), "boat on water");
                     }
                  }
               }
               boats += here;
               seen.append(' ').append(tier.id).append('-').append(kind).append(seed).append(": docks ").append(build.walls.docks.size()).append(" boats ").append(here);
            }
         }
      }

      System.out.println("ShipsTest boats" + seen);
      assertTrue(docks == 0 || boats >= docks / 2, boats + " boats by " + docks + " docks:" + seen);
   }

   @Test
   void coveShips() {
      int coves = 0;
      int ships = 0;
      long owned = 0;
      int wharves = 0;
      int walks = 0;
      StringBuilder seen = new StringBuilder();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.ISLAND}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.COVE, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            coves++;
            ships += build.ships.size();
            // (On the cove's own land, its site's territory: every ship and wharf piece inside it, LIST-34 1f.27.)
            com.settlements2.core.city.Territory owns = com.settlements2.core.city.Territory.alone(0.0, 0.0, Tier.COVE.reach);
            BuildPlan kept = BuildPlan.of(settled.blocks(), settled.land(), null, owns);
            owned += kept.ships.stream().filter(s -> !s.kind().startsWith("pirate_wharf")).count();
            for (Ships.Ship s : kept.ships) {
               assertTrue(Ships.owned(owns, s.x(), s.z(), s.w(), s.d()), "on the cove's land: " + s);
            }
            seen.append(' ').append(kind).append(seed).append(": ").append(build.ships.size());
            boolean wharf = false;
            for (Ships.Ship s : build.ships) {
               seen.append(" [").append(s.kind()).append(' ').append(s.x()).append(',').append(s.z()).append(" t").append(s.turns()).append(']');
               wharf |= s.kind().equals(Ships.WHARF);
               if (Ships.WHARF_WALK.equals(s.kind())) {
                  // (The wharf joined to the shore, LIST-34 1f.28: its walk's landward row dry, the rest over water.)
                  walks++;
                  int lx = s.turns() == 3 ? s.x() : s.turns() == 1 ? s.x() + s.w() - 1 : s.x() + s.w() / 2;
                  int lz = s.turns() == 0 ? s.z() : s.turns() == 2 ? s.z() + s.d() - 1 : s.z() + s.d() / 2;
                  assertTrue(settled.land().waterDepth(lx + 0.5, lz + 0.5) <= 0.0, "the walk ends on the beach: " + s);
                  continue;
               }

               Prebuilt.Entry e = Prebuilt.of(s.kind(), Style.Climate.TEMPERATE).get(0);
               for (int x = s.x(); x < s.x() + s.w(); x++) {
                  for (int z = s.z(); z < s.z() + s.d(); z++) {
                     assertTrue(settled.land().waterDepth(x + 0.5, z + 0.5) >= e.ground(), "deep enough at " + x + "," + z);
                  }
               }
            }

            wharves += wharf ? 1 : 0;
         }
      }

      System.out.println("ShipsTest coves" + seen);
      assertTrue(ships >= coves, ships + " ships in " + coves + " coves:" + seen);
      System.out.println("ShipsTest coves on their own land: " + owned + " ships");
      assertTrue(owned >= coves, owned + " ships on their coves' land in " + coves + " coves");
      System.out.println("ShipsTest coves: " + wharves + " wharves, " + walks + " walks to the beach");
      assertTrue(walks * 4 >= wharves * 3, walks + " walks for " + wharves + " wharves");
   }
}
