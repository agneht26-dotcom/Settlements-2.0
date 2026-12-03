/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

/**
 * The config's world switches (the user's picks of 2026-11-19, docs/picks/configs-2026-11-19.json: "Per-kind on/off",
 * "Castles on/off"): saved with the world's atlas, a world saved before them still read as it was; the kinds turned off
 * not placed; a city planned with the castles off has none.
 */
class WorldSwitchesTest {
   @Test
   void kindsOffAreSavedAndLeftOut() {
      SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, 3, 1600.0);
      Atlas.Options all = new Atlas.Options();
      all.half = 1500.0;
      Atlas plain = Atlas.plan(terrain, 42L, all);
      String text = plain.encode(all);
      assertEquals(6, text.split("\n")[0].split(" ").length, "all on: the header as before");
      assertNotNull(Atlas.decode(text, all), "all on: read back");
      // (A world saved before the switches: its six-field header read with them all on.)
      assertNotNull(Atlas.decode("9 0.0 0.0 1500.0 1.0 true\n", all), "an older world's header");

      Atlas.Options some = new Atlas.Options();
      some.half = 1500.0;
      some.off = EnumSet.of(Tier.VILLAGE, Tier.SCOUT_CAMP, Tier.OUTPOST);
      some.castles = false;
      Atlas fewer = Atlas.plan(terrain, 42L, some);
      String saved = fewer.encode(some);
      assertEquals("off=VILLAGE+SCOUT_CAMP+OUTPOST;castles=false", saved.split("\n")[0].split(" ")[6]);
      Atlas back = Atlas.decode(saved, some);
      assertNotNull(back, "read back with the same switches");
      assertEquals(fewer.sites, back.sites);
      assertNull(Atlas.decode(saved, all), "other switches: planned afresh");
      assertNull(Atlas.decode(text, some), "other switches: planned afresh");
      for (Atlas.Site s : fewer.sites) {
         assertFalse(some.off.contains(s.tier()), s.tier() + " was turned off");
      }

      long villages = plain.sites.stream().filter(s -> s.tier() == Tier.VILLAGE).count();
      assertTrue(villages > 0, "villages with all on");
      assertTrue(fewer.sites.stream().anyMatch(s -> s.tier() == Tier.HAMLET), "hamlets still placed");
   }

   @Test
   void castlesOffLeaveTheCityWithout() {
      CityPlanner planner = CityPlanner.builtIn();
      var with = planner.plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 6, 1200.0), 0, 0, Tier.CITY, 6, planner.recipe("concentric"));
      assertNotNull(with.model().citadel, "the same city with the castles on has its castle");
      CastleWalls.castlesHere(false);
      // (As in the game: the castles otherwise the prebuilt ones.)
      CastleWalls.prebuiltHere(true);
      try {
         SyntheticTerrain land = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 6, 1200.0);
         var p = planner.plan(land, 0, 0, Tier.CITY, 6, planner.recipe("concentric"));
         assertNull(p.model().citadel, "no castle in the city");
         CityPlan plan = p.blocks();
         assertFalse(plan.plots().isEmpty());
         assertTrue(plan.plots().stream().noneMatch(x -> "citadel".equals(x.landmark())), "no castle plot");
         assertTrue(plan.walls().stream().noneMatch(w -> "castle".equals(w.kind())), "no castle wall");
         // Built: the chunks across its middle, where the castle would have stood, build without it.
         BuildPlan build = BuildPlan.of(plan, land);
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
         };
         int cx = Math.floorDiv((int)Math.round(plan.centreX()), 16);
         int cz = Math.floorDiv((int)Math.round(plan.centreZ()), 16);
         int built = 0;
         for (int i = -4; i <= 4; i += 2) {
            for (int j = -4; j <= 4; j += 2) {
               assertNotNull(build.chunk(cx + i, cz + j, real));
               built++;
            }
         }

         assertEquals(25, built, "the city's middle built");
      } finally {
         CastleWalls.castlesHere(null);
         CastleWalls.prebuiltHere(false);
      }
   }

   @Test
   void roadsWithoutTheWalledKinds() {
      // (Every walled kind off: the roads' network has no royal or trade road to start from.)
      com.settlements2.core.terrain.SyntheticWorld land = new com.settlements2.core.terrain.SyntheticWorld(7L);
      Atlas.Options o = new Atlas.Options();
      o.half = 3000.0;
      o.off = EnumSet.of(Tier.CAPITAL, Tier.CITY, Tier.TOWN, Tier.MARKET_TOWN);
      o.castles = false;
      Atlas atlas = Atlas.plan(land, 7L, o);
      assertTrue(atlas.sites.stream().noneMatch(s -> o.off.contains(s.tier())));
      assertFalse(atlas.sites.isEmpty(), "villages, hamlets and pillagers still placed");
      var network = com.settlements2.core.road.Network.plan(com.settlements2.core.road.Network.places(atlas), land);
      assertNotNull(network, "the roads planned");
      System.out.println("WorldSwitchesTest: " + atlas.sites.size() + " sites without the walled kinds, " + network.edges.size() + " roads");
   }
}
