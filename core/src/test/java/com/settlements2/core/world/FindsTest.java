/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The user's 0w.24/0w.60 (`/s2 find`): a moated city's plan names its gatehouses, drawbridges, castle, landmarks and
 * wells; a river town's its bridges and docks; a village's its well or fountain and mill.
 */
class FindsTest {
   /** LIST-38 1j.3: a layout's name is taken with or without its hyphen or underscore, and every layout is found by it. */
   @Test
   void layoutNames() {
      assertEquals("river_split", Finds.archetype("riversplit"));
      assertEquals("river_split", Finds.archetype("river-split"));
      assertEquals("river_split", Finds.archetype("River_Split"));
      assertEquals("river_bend", Finds.archetype("riverbend"));
      assertEquals("harbour", Finds.archetype("harbour"));
      assertEquals("harbour", Finds.archetype("harbours"));
      assertEquals("castle_and_market", Finds.archetype("castle-and-market"));
      assertEquals("high_street", Finds.archetype("highstreet"));
      assertNull(Finds.archetype("castle"));
      assertNull(Finds.archetype("dock"));
      assertNull(Finds.archetype(null));
      for (String a : Finds.ARCHETYPES) {
         assertEquals(a, Finds.archetype(a.replace('_', '-')), a);
         assertEquals(a, Finds.archetype(a.replace("_", "")), a);
         assertTrue(!Finds.KINDS.contains(a), a + " must not clash with a structure kind");
      }
   }

   /** LIST-38 1j.14: a plan's finger quay is found as one dock house, at the middle of its box, named by its size. */
   @Test
   void dockHouses() {
      int seen = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (long seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            var found = Finds.of(build, "dock_house");
            DockSlips.Place p = build.walls.finger;
            assertEquals(p == null ? 0 : 1, found.size(), tier + " " + seed);
            assertTrue(Finds.KINDS.contains("dock_house"));
            if (p != null) {
               seen++;
               assertEquals(p.x() + p.w() / 2.0, found.get(0).x(), 1e-9);
               assertEquals(p.z() + p.d() / 2.0, found.get(0).z(), 1e-9);
               assertEquals("dock_town".equals(p.slips().house.id) ? "town dock" : "village dock house", found.get(0).name());
            }
         }
      }

      System.out.println("FindsTest: dock houses found: " + seen);
      assertTrue(seen > 0, "no coast town or city had a dock house");
   }

   /** LIST-38 1j.15: every moored hull (not the wharf's pieces) is found as a ship at its box's middle, a cove's too. */
   @Test
   void ships() {
      int seen = 0;
      int coves = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL, Tier.COVE}) {
         for (long seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            var found = Finds.of(build, "ship");
            int hulls = 0;
            for (Ships.Ship s : build.ships) {
               if (s.kind().equals("pirate_sloop") || s.kind().equals("pirate_brigantine") || s.kind().equals("pirate_galleon")) {
                  hulls++;
               }
            }

            assertEquals(hulls, found.size(), tier + " " + seed);
            for (Finds.Find f : found) {
               assertEquals("ship", f.kind());
               assertTrue(List.of("sloop", "brigantine", "galleon").contains(f.name()), f.name());
            }

            seen += found.size();
            coves += tier == Tier.COVE ? found.size() : 0;
         }
      }

      System.out.println("FindsTest: ships found: " + seen + ", in coves " + coves);
      assertTrue(seen > 0, "no ship in any coast plan");
   }

   @Test
   void plansNameTheirThings() {
      Map<String, Integer> all = new TreeMap<>();
      for (Object[] c : new Object[][]{{Tier.CITY, SyntheticTerrain.Kind.PLAINS, true}, {Tier.TOWN, SyntheticTerrain.Kind.RIVER, false},
         {Tier.VILLAGE, SyntheticTerrain.Kind.RIVER, false}, {Tier.VILLAGE, SyntheticTerrain.Kind.PLAINS, false}}) {
         SyntheticTerrain terrain = new SyntheticTerrain((SyntheticTerrain.Kind)c[1], 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, (Tier)c[0], 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land(), (Boolean)c[2]);
         Map<String, Integer> here = new TreeMap<>();
         for (Finds.Find f : Finds.of(build, null)) {
            here.merge(f.kind(), 1, Integer::sum);
            assertTrue(Finds.KINDS.contains(f.kind()), f.kind());
         }

         for (String k : Finds.KINDS) {
            assertTrue(Finds.of(build, k).size() == here.getOrDefault(k, 0), k);
         }

         System.out.println("FindsTest: " + c[0] + " " + c[1] + ": " + here);
         // (The 35th list's 1g.4: a village's animal pens found too.)
         // (Only round a hub since the 39th list's 1k.30: a shepherd's farmstead or a butcher's.)
         boolean hub = build.plan.plots().stream().anyMatch(p -> "shepherd".equals(p.landmark()) || "butcher".equals(p.landmark()));
         if (c[0] == Tier.VILLAGE && hub) {
            assertTrue(here.getOrDefault("pen", 0) > 0, "no animal pen in the " + c[1] + " village: " + here);
         }
         here.forEach((k, v) -> all.merge(k, v, Integer::sum));
      }

      for (String k : new String[]{"gatehouse", "drawbridge", "castle", "landmark", "well", "bridge"}) {
         assertTrue(all.getOrDefault(k, 0) > 0, "no " + k + ": " + all);
      }
   }
}
